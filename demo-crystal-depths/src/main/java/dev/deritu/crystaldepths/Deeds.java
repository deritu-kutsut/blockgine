package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.minecraft.MobFiles;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.Scene;
import java.util.Map;

/**
 * Follows what the server says of this player in a match, and writes it in {@link Records} and {@link FeatBook}. It decides nothing of the match.
 */
final class Deeds {
    /** Seconds between two saves, and between two looks at the advancements when nothing happened. */
    private static final float SAVE = 30, LOOK = 1;
    /** Enemies that fall within these seconds fell together. */
    private static final float TOGETHER = 0.3f;
    private static final int ARMOR = 0b11110, ALL = ARMOR | 1;

    final Records records;
    final FeatBook book;
    final FeatToast toasts;
    private Scene level;
    /** Which level this is: one of the depths, one of a game of this computer, or one of somebody else. */
    private boolean depths, own, daily, keeps, on;
    /** {@code known}: the first numbers of the match came. */
    private boolean known, entered, won, awake, hurt;
    private float dealt, deals, spells, sinceSave, sinceLook, sinceKill;
    private int fallen;

    Deeds(SaveStore saves, FeatToast toasts) {
        records = new Records(saves);
        book = new FeatBook(saves);
        this.toasts = toasts;
    }

    /** {@code own}: it is a level of a game of this computer. {@code keeps} is false while a level is tried in the editor, where anything can be made. */
    void begin(Scene level, boolean own, boolean daily, boolean keeps) {
        this.level = level;
        this.own = own;
        this.daily = daily;
        this.keeps = keeps;
        depths = known = entered = won = awake = false;
        hurt = on = true;
        dealt = deals = spells = 0;
        sinceKill = Float.POSITIVE_INFINITY;
        fallen = 0;
        toasts.clear();
    }

    void end() {
        if (!on) return;
        on = false;
        level = null;
        records.save();
    }

    private static float stat(Map<String, Float> stats, String name) {
        float value = stats.getOrDefault(name, 0f);
        return Float.isFinite(value) ? value : 0;
    }

    /** {@code me} is the entity of this player, among {@code entities}. */
    void event(GameEvent event, int me, Map<Integer, EntityState> entities, Map<String, Float> stats) {
        if (!on) return;
        if (event.name().equals(Advancement.EVENT)) {
            Entity entity = level.entity(event.entity());
            FeatBook.Made made = book.earn(entity == null ? null : entity.get(Advancement.class));
            if (made != null) toasts.add(Feat.Frame.of(made.frame), Goods.of(made.item), made.title);
        }
        if (!keeps) return;
        if (event.name().equals("death") && event.amount() == me) defeated(entities.get(event.entity()), entities.get(me));
        if (event.name().equals("treasure")) records.add(Tally.TREASURES);
        if (event.name().equals("upgrade")) records.add(Tally.OFFERINGS);
        if (event.entity() != me) return;
        switch (event.name()) {
            case "hurt" -> {
                hurt = true;
                records.add(Tally.TAKEN, event.amount());
            }
            case "fallen" -> {
                records.add(Tally.DEATHS);
                if (depths) {
                    records.fell((int) stat(stats, "depth"));
                    records.fell(kind(entities.get(me)));
                }
            }
            case "block" -> records.add(Tally.BLOCKED);
            case "totem" -> records.add(Tally.TOTEMS);
            case "sell" -> records.add(Tally.SOLD, event.amount());
            case "pick" -> records.item(Goods.at((int) event.amount()));
            default -> { }
        }
        sinceLook = LOOK;
    }

    private void defeated(EntityState enemy, EntityState me) {
        if (enemy == null) return;
        Foe foe = foe(enemy.type());
        records.enemy(mob(enemy.type(), foe));
        if (depths) records.defeated(kind(me));
        fallen = sinceKill <= TOGETHER ? fallen + 1 : 1;
        if (fallen == 1) sinceKill = 0;
        records.add(Tally.CROWD, fallen);
        if (me != null && Math.hypot(enemy.x() - me.x(), enemy.z() - me.z()) > Feat.FAR) records.add(Tally.FAR);
        if (!(foe == null ? enemy.type().equals("golem") : foe.boss)) return;
        records.add(Tally.BOSSES);
        // Only in the depths, because a level may have one that does nothing.
        if (depths && !hurt) records.add(Tally.UNTOUCHED);
        hurt = true;
    }

    private Foe foe(String type) {
        if (!type.startsWith(Foe.TYPE)) return null;
        for (Foe foe : level.all(Foe.class)) if (type.equals(Foe.TYPE + foe.entity().id())) return foe;
        return null;
    }

    /** The mob of Minecraft that an enemy looks like, or null. */
    private static String mob(String type, Foe foe) {
        ModelRenderer look = foe == null ? null : foe.entity().get(ModelRenderer.class);
        if (look != null && look.model != null) return MobFiles.mob(look.model);
        return switch (type) {
            case "minion" -> "zombie";
            case "warrior" -> "wither_skeleton";
            case "mage" -> "evoker";
            case "golem" -> "iron_golem";
            default -> null;
        };
    }

    /** {@code me} is the entity of this player. */
    void update(int me, Map<Integer, EntityState> entities, Map<String, Float> stats, ClientBag bag, float seconds) {
        if (!on || !keeps || stats.isEmpty()) return;
        depths = stat(stats, "depths") > 0;
        boolean over = stat(stats, "won") > 0 || stat(stats, "lost") > 0;
        if (!over) records.add(Tally.SECONDS, seconds);
        sinceKill += seconds;
        // Whoever comes back to a match, or comes late, did not do now what the first numbers say.
        if (known) {
            records.add(Tally.DEALT, stat(stats, "dealt") - dealt);
            records.add(Tally.DEALS, stat(stats, "deals") - deals);
            records.add(Tally.ENCHANTED, stat(stats, "enchanted") - spells);
        } else {
            won = stat(stats, "won") > 0;
        }
        known = true;
        dealt = stat(stats, "dealt");
        deals = stat(stats, "deals");
        spells = stat(stats, "enchanted");
        // A boss that wakes up has not hurt anybody yet.
        boolean boss = stat(stats, "boss") >= 0 && stats.containsKey("boss");
        if (boss && !awake) hurt = false;
        awake = boss;
        if (stat(stats, "won") > 0 && !won) won(entities, stats, me);
        won = stat(stats, "won") > 0;
        sinceSave += seconds;
        sinceLook += seconds;
        if (sinceLook < LOOK) return;
        sinceLook = 0;
        if (depths && !entered) records.add(Tally.MATCHES);
        entered |= depths;
        look(entities, bag, stats);
        for (Feat feat : Feat.ALL) {
            if (book.has(feat) || feat.reached(records) < feat.needs() || !book.earn(feat)) continue;
            toasts.add(feat.frame(), Goods.of(feat.item()), feat.title());
            sinceSave = SAVE;
        }
        if (sinceSave < SAVE) return;
        sinceSave = 0;
        records.save();
    }

    /** Which one of the depths this player is. */
    private static HeroKind kind(EntityState me) {
        Look look = me == null ? null : Look.of(me.type());
        return look == null || look.kind() >= HeroKind.ALL.size() ? HeroKind.usual() : HeroKind.ALL.get(look.kind());
    }

    private void won(Map<Integer, EntityState> entities, Map<String, Float> stats, int me) {
        if (own) records.add(Tally.OWN);
        sinceLook = LOOK;
        sinceSave = SAVE;
        if (!depths) return;
        float time = stat(stats, "time");
        Scenery scenery = level.all(Scenery.class).stream().findFirst().orElse(null);
        Theme theme = scenery == null ? null : theme(scenery.theme);
        records.cleared((int) stat(stats, "depth"), time, Difficulty.ofRecord(stats), theme == null ? null : theme.id);
        // Who had not chosen yet was none of them.
        if (!stats.containsKey("choose")) records.cleared(kind(entities.get(me)));
        if (stat(stats, "falls") == 0) records.add(Tally.CLEAN);
        if (time > 0 && time < Feat.FAST) records.add(Tally.FAST);
        if (daily) records.add(Tally.DAILY);
        if (heroes(entities) > 1) records.add(Tally.SHARED);
    }

    private static Theme theme(String id) {
        for (Theme theme : Theme.values()) if (theme.id.equals(id)) return theme;
        return null;
    }

    private static int heroes(Map<Integer, EntityState> entities) {
        int heroes = 0;
        for (EntityState state : entities.values()) if (state.type().startsWith(Look.HERO)) heroes++;
        return heroes;
    }

    /** What has no event of its own. */
    private void look(Map<Integer, EntityState> entities, ClientBag bag, Map<String, Float> stats) {
        records.add(Tally.FRIENDS, heroes(entities));
        if (depths) records.add(Tally.LEVEL, stat(stats, "level"));
        records.add(Tally.COINS, stat(stats, "coins"));
        int lasting = 0;
        for (Status status : Status.values()) {
            if (StatusBar.level(stats, status) == 0) continue;
            lasting++;
            records.felt(status);
        }
        records.add(Tally.MIXED, lasting);
        int worn = 0, netherite = 0;
        for (int i = 0; i < 4; i++) {
            Goods goods = bag.goods(Orders.WORN + i);
            if (goods != null) worn++;
            if (goods != null && goods.name().startsWith("netherite_")) netherite++;
        }
        if (worn == 4 && records.get(Tally.DRESSED) == 0) records.add(Tally.DRESSED);
        if (netherite == 4 && records.get(Tally.NETHERITE) == 0) records.add(Tally.NETHERITE);
        if ((bag.look().enchanted() & ALL) == ALL && records.get(Tally.SHINING) == 0) records.add(Tally.SHINING);
    }
}
