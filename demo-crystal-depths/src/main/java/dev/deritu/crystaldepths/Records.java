package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.minecraft.Mobs;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * What this player did in all the matches, with everybody. Like the {@link Collection} it has its own save on this computer. {@link Deeds} counts,
 * from what the server says.
 */
final class Records {
    private static final String SLOT = "statistics";
    /** Every number of the file is under this one, where a double still counts one by one. */
    private static final double MOST = 1e15;
    /** An enemy that looks like no mob of Minecraft. */
    static final String OTHER = "other";

    /** One depth, from 0. {@code best} is in seconds, or 0. */
    static final class Depth {
        int cleared, falls;
        float best;
        /** The same on easy and on hard. */
        float easy, hard;

        float best(Difficulty on) {
            return on == Difficulty.EASY ? easy : on == Difficulty.HARD ? hard : best;
        }

        private void best(Difficulty on, float seconds) {
            if (on == Difficulty.EASY) easy = seconds;
            else if (on == Difficulty.HARD) hard = seconds;
            else best = seconds;
        }

        private Depth checked() {
            cleared = Math.max(0, cleared);
            falls = Math.max(0, falls);
            for (Difficulty on : Difficulty.values()) best(on, Float.isFinite(best(on)) ? Math.max(0, best(on)) : 0);
            return this;
        }

        private Depth copy() {
            Depth copy = new Depth();
            copy.cleared = cleared;
            copy.falls = falls;
            for (Difficulty on : Difficulty.values()) copy.best(on, best(on));
            return copy;
        }
    }

    /** What was done as one of the kinds of the depths. */
    static final class Hero {
        double cleared, kills, falls;

        private Hero checked() {
            Hero hero = new Hero();
            hero.cleared = number(cleared);
            hero.kills = number(kills);
            hero.falls = number(falls);
            return hero;
        }
    }

    private static final class File {
        Map<String, Double> counts;
        /** By the mob, by the item without its namespace and by the depth. */
        Map<String, Double> enemies, items;
        Map<String, Depth> depths;
        /** By the name of the kind. */
        Map<String, Hero> heroes;
        Set<String> themes, effects;
    }

    private final SaveStore saves;
    private final double[] counts = new double[Tally.values().length];
    private final Map<String, Double> enemies = new TreeMap<>(), items = new TreeMap<>();
    private final Map<Integer, Depth> depths = new TreeMap<>();
    private final Map<String, Hero> heroes = new TreeMap<>();
    private final Set<String> themes = new TreeSet<>(), effects = new TreeSet<>();
    private boolean changed;

    Records(SaveStore saves) {
        this.saves = saves;
        File file = saves.load(SLOT, File.class);
        if (file == null) return;
        // Whatever the file says, only what the game knows and with numbers that make sense.
        for (Tally tally : Tally.values()) counts[tally.ordinal()] = file.counts == null ? 0 : number(file.counts.get(tally.name()));
        if (file.enemies != null) file.enemies.forEach((name, many) -> {
            if (number(many) >= 1 && (name.equals(OTHER) || name.equals(Mobs.kind(name)))) enemies.put(name, number(many));
        });
        if (file.items != null) file.items.forEach((name, many) -> {
            if (number(many) >= 1 && Goods.of(name) != null) items.put(Goods.of(name).name(), number(many));
        });
        if (file.depths != null) file.depths.forEach((name, depth) -> {
            if (depth != null && name.matches("[0-9]{1,2}")) depths.put(Integer.parseInt(name), depth.checked());
        });
        if (file.heroes != null) file.heroes.forEach((name, hero) -> {
            if (hero != null && HeroKind.find(HeroKind.ALL, name) != null) heroes.put(name, hero.checked());
        });
        if (file.themes != null) for (Theme theme : Theme.values()) if (file.themes.contains(theme.id)) themes.add(theme.id);
        if (file.effects != null) for (Status status : Status.values()) if (file.effects.contains(status.id)) effects.add(status.id);
    }

    private static double number(Double value) {
        return value == null || !Double.isFinite(value) ? 0 : Math.clamp(value, 0, MOST);
    }

    double get(Tally tally) {
        return counts[tally.ordinal()];
    }

    /** Another one, or one that is only kept when it is the most, see {@link Tally#most}. */
    void add(Tally tally, double amount) {
        double before = counts[tally.ordinal()], now = tally.most ? Math.max(before, number(amount)) : number(before + number(amount));
        if (now == before) return;
        counts[tally.ordinal()] = now;
        changed = true;
    }

    void add(Tally tally) {
        add(tally, 1);
    }

    /** One of {@link Mobs}, or null. Its looks, such as a frozen zombie, count as the same. */
    void enemy(String mob) {
        String kind = mob == null ? null : Mobs.kind(mob);
        enemies.merge(kind == null ? OTHER : kind, 1.0, Double::sum);
        add(Tally.KILLS);
    }

    void item(Goods goods) {
        if (goods == null) return;
        items.merge(goods.name(), 1.0, Double::sum);
        add(Tally.FOUND);
    }

    private Depth depth(int depth) {
        changed = true;
        return depths.computeIfAbsent(Math.clamp(depth, 0, Progress.MAX_DEPTH), number -> new Depth());
    }

    void cleared(int number, float seconds, Difficulty on, String theme) {
        Depth depth = depth(number);
        depth.cleared++;
        if (Float.isFinite(seconds) && seconds > 0 && (depth.best(on) == 0 || seconds < depth.best(on))) depth.best(on, seconds);
        if (theme != null) themes.add(theme);
        add(Tally.CLEARED);
    }

    void fell(int depth) {
        depth(depth).falls++;
    }

    /** In one of the depths, as this kind. */
    private Hero hero(HeroKind kind) {
        changed = true;
        return heroes.computeIfAbsent(kind.name, name -> new Hero());
    }

    void cleared(HeroKind kind) {
        hero(kind).cleared++;
    }

    void defeated(HeroKind kind) {
        hero(kind).kills++;
    }

    void fell(HeroKind kind) {
        hero(kind).falls++;
    }

    /** Null when nothing was done as that one. */
    Hero of(HeroKind kind) {
        return heroes.get(kind.name);
    }

    /** With how many of them a depth was cleared. */
    int heroKinds() {
        return (int) heroes.values().stream().filter(hero -> hero.cleared > 0).count();
    }

    void felt(Status status) {
        changed |= effects.add(status.id);
    }

    /** How many kinds of enemies, not counting those of the levels of others. */
    int kinds() {
        return enemies.size() - (enemies.containsKey(OTHER) ? 1 : 0);
    }

    int themes() {
        return themes.size();
    }

    int effects() {
        return effects.size();
    }

    /** The deepest one that was cleared, from 1, or 0. */
    int deepest() {
        int deepest = 0;
        for (Map.Entry<Integer, Depth> depth : depths.entrySet()) if (depth.getValue().cleared > 0) deepest = depth.getKey() + 1;
        return deepest;
    }

    Map<Integer, Depth> depths() {
        return depths;
    }

    /** The most first. */
    static List<Map.Entry<String, Double>> sorted(Map<String, Double> counted) {
        return counted.entrySet().stream().sorted(Comparator.comparingDouble((Map.Entry<String, Double> one) -> -one.getValue()).thenComparing(Map.Entry::getKey)).toList();
    }

    Map<String, Double> enemies() {
        return enemies;
    }

    Map<String, Double> items() {
        return items;
    }

    /** Writes it if there is anything new. What another thread writes never changes. */
    void save() {
        if (!changed) return;
        changed = false;
        File file = new File();
        file.counts = new TreeMap<>();
        Arrays.stream(Tally.values()).filter(tally -> get(tally) > 0).forEach(tally -> file.counts.put(tally.name(), get(tally)));
        file.enemies = new TreeMap<>(enemies);
        file.items = new TreeMap<>(items);
        file.depths = new TreeMap<>();
        depths.forEach((number, depth) -> file.depths.put("" + number, depth.copy()));
        file.heroes = new TreeMap<>();
        heroes.forEach((name, hero) -> file.heroes.put(name, hero.checked()));
        file.themes = new TreeSet<>(themes);
        file.effects = new TreeSet<>(effects);
        saves.saveLater(SLOT, file);
    }
}
