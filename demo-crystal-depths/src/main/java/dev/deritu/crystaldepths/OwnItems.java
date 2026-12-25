package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.SaveStore;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * How many times this player got each own item of each game, on this computer. {@link Collection} and {@link Records} are for the items of Minecraft,
 * which are the same everywhere, so nothing of a game gets into them.
 */
final class OwnItems {
    private static final String SLOT = "own-items";
    private static final int GAMES = 64, KEY = 120, MOST = 1_000_000;

    private static final class Game {
        /** A larger number was played later. */
        long played;
        /** By {@link Items#key}. */
        Map<String, Integer> got = new TreeMap<>();
    }

    private static final class File {
        Map<String, Game> games;
    }

    private final SaveStore saves;
    private final Map<String, Game> games = new LinkedHashMap<>();
    private Items items = Items.USUAL;
    private Game playing = new Game();
    /** Whether what happens is kept. It is not while a level is tried in the editor. */
    private boolean keeps;

    OwnItems(SaveStore saves) {
        this.saves = saves;
        File file = saves.load(SLOT, File.class);
        if (file == null || file.games == null) return;
        file.games.forEach((key, from) -> {
            if (from == null || from.got == null || key.length() > KEY || games.size() == GAMES) return;
            Game game = new Game();
            game.played = from.played;
            from.got.forEach((name, many) -> {
                if (many != null && many > 0 && game.got.size() < Items.MOST && name.equals(Items.key(name)) && name.length() <= GameItem.MAX_NAME) game.got.put(name, Math.min(many, MOST));
            });
            if (!game.got.isEmpty()) games.put(key, game);
        });
    }

    /** A match begins, or one without own items. {@code key} says which game it is of, as in {@link FeatBook}. */
    void begin(String key, Items items, boolean keeps) {
        this.items = items;
        this.keeps = keeps && !items.own().isEmpty() && key.length() <= KEY;
        Game known = this.keeps ? games.get(key) : null;
        playing = known == null ? new Game() : known;
        if (!this.keeps) return;
        playing.played = games.values().stream().mapToLong(game -> game == playing ? 0 : game.played).max().orElse(0) + 1;
        games.put(key, playing);
        while (games.size() > GAMES) games.remove(games.entrySet().stream().min(Comparator.comparingLong(game -> game.getValue().played)).orElseThrow().getKey());
    }

    /** Those of the match, in the order of their author. */
    List<Goods> all() {
        return items.own();
    }

    private static String key(Goods goods) {
        return goods.id.substring(Items.OWN.length());
    }

    /** How many times this player got it. */
    int got(Goods goods) {
        return playing.got.getOrDefault(key(goods), 0);
    }

    /** How many different ones, of those that the game still has. */
    int count() {
        return (int) all().stream().filter(goods -> got(goods) > 0).count();
    }

    /** Returns whether it is the first time. */
    boolean add(Goods goods) {
        if (goods == null || goods.own == null) return false;
        int before = got(goods);
        if (before == 0 && playing.got.size() >= Items.MOST) playing.got.keySet().removeIf(name -> items.find(Items.OWN + name) == null);
        playing.got.put(key(goods), Math.min(MOST, before + 1));
        if (keeps) save();
        return before == 0;
    }

    private void save() {
        File file = new File();
        file.games = new HashMap<>();
        for (Map.Entry<String, Game> each : new ArrayList<>(games.entrySet())) {
            Game copy = new Game();
            copy.played = each.getValue().played;
            copy.got = new TreeMap<>(each.getValue().got);
            if (!copy.got.isEmpty()) file.games.put(each.getKey(), copy);
        }
        saves.saveLater(SLOT, file);
    }
}
