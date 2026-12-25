package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Which advancements this player has, on this computer: the ones of the depths, and those of each game of the editor that was played. Of the last
 * ones it keeps all that the levels said of them, to show them without the game.
 */
final class FeatBook {
    private static final String SLOT = "advancements";
    private static final int GAMES = 64, EACH = 64, NAME = 60, TEXT = 160;

    /** One of a game. {@code level} is where it was seen, and {@code after} the title of the one before it. */
    static final class Made {
        String title = "", text = "", item = "", frame = "", after = "", level = "";
        boolean earned;

        /** With values that fit on the screen, whatever a file or another computer says. */
        private Made checked() {
            title = clean(title, NAME);
            text = clean(text, TEXT);
            after = clean(after, NAME);
            level = clean(level, NAME);
            item = Goods.of(clean(item, 100)) == null ? "minecraft:amethyst_shard" : clean(item, 100);
            frame = Feat.Frame.of(frame).name().toLowerCase(java.util.Locale.ROOT);
            return this;
        }

        private Made copy() {
            Made copy = new Made();
            copy.title = title;
            copy.text = text;
            copy.item = item;
            copy.frame = frame;
            copy.after = after;
            copy.level = level;
            copy.earned = earned;
            return copy;
        }
    }

    static final class Game {
        String name = "";
        /** A larger number was played later. */
        long played;
        List<Made> made = new ArrayList<>();

        Made made(String title) {
            for (Made one : made) if (one.title.equals(title)) return one;
            return null;
        }
    }

    private static final class File {
        Set<String> earned;
        Map<String, Game> games;
    }

    private final SaveStore saves;
    private final Set<String> earned = new TreeSet<>();
    private final Map<String, Game> games = new LinkedHashMap<>();
    /** The one on screen, or null in the depths. */
    private Game playing;
    /** Whether what happens is kept. It is not while a level is tried in the editor. */
    private boolean keeps;

    FeatBook(SaveStore saves) {
        this.saves = saves;
        File file = saves.load(SLOT, File.class);
        if (file == null) return;
        if (file.earned != null) for (Feat feat : Feat.ALL) if (file.earned.contains(feat.id())) earned.add(feat.id());
        if (file.games == null) return;
        for (Map.Entry<String, Game> one : file.games.entrySet()) {
            Game from = one.getValue(), game = new Game();
            if (from == null || from.made == null || one.getKey().length() > 2 * NAME || games.size() == GAMES) continue;
            game.name = clean(from.name, NAME);
            game.played = from.played;
            for (Made made : from.made) if (made != null && game.made.size() < EACH && !clean(made.title, NAME).isEmpty() && game.made(clean(made.title, NAME)) == null) game.made.add(made.checked());
            if (!game.made.isEmpty()) games.put(one.getKey(), game);
        }
    }

    private static String clean(String text, int letters) {
        String clean = text == null ? "" : ScriptNews.clean(text);
        return clean.length() > letters ? clean.substring(0, letters).strip() : clean;
    }

    boolean has(Feat feat) {
        return earned.contains(feat.id());
    }

    int count() {
        return earned.size();
    }

    /** Returns whether it was new. */
    boolean earn(Feat feat) {
        if (!earned.add(feat.id())) return false;
        save();
        return true;
    }

    /** A match in the depths begins, or one that has none. */
    void begin() {
        playing = null;
    }

    /**
     * A level of somebody begins. {@code key} says which game it is of, the same for all its levels. What the level had when it was played before and
     * has no longer goes away, unless the player earned it.
     */
    void begin(String key, String name, String level, Scene scene, boolean keeps) {
        this.keeps = keeps;
        List<Made> now = new ArrayList<>();
        for (Advancement one : scene.all(Advancement.class)) {
            if (clean(one.title, NAME).isEmpty() || now.size() == Advancement.MOST) continue;
            Made made = new Made();
            made.title = one.title;
            made.text = one.text;
            made.item = one.item;
            made.frame = one.frame;
            made.after = one.after;
            made.level = level;
            now.add(made.checked());
        }
        Game known = games.get(key);
        playing = known != null && keeps ? known : new Game();
        playing.name = clean(name, NAME);
        String here = clean(level, NAME);
        playing.made.removeIf(made -> !made.earned && made.level.equals(here));
        for (Made made : now) {
            Made before = playing.made(made.title);
            if (before != null) {
                made.earned = before.earned;
                playing.made.set(playing.made.indexOf(before), made);
            } else if (playing.made.size() < EACH) {
                playing.made.add(made);
            }
        }
        if (!keeps) return;
        if (playing.made.isEmpty()) {
            if (games.remove(key) != null) save();
            return;
        }
        playing.played = games.values().stream().mapToLong(game -> game == playing ? 0 : game.played).max().orElse(0) + 1;
        games.put(key, playing);
        while (games.size() > GAMES) games.remove(games.entrySet().stream().min(Comparator.comparingLong(game -> game.getValue().played)).orElseThrow().getKey());
        save();
    }

    /** The server says that this one was reached. Returns it when it is new, and otherwise null. */
    Made earn(Advancement one) {
        Made made = playing == null || one == null ? null : playing.made(clean(one.title, NAME));
        if (made == null || made.earned) return null;
        made.earned = true;
        if (keeps) save();
        return made;
    }

    /** The one on screen first, and then those played last. */
    List<Game> games() {
        List<Game> all = new ArrayList<>(games.values());
        if (playing != null && !playing.made.isEmpty() && !all.contains(playing)) all.add(playing);
        all.sort(Comparator.comparing((Game game) -> game != playing).thenComparing(game -> -game.played));
        return all;
    }

    private void save() {
        File file = new File();
        file.earned = new TreeSet<>(earned);
        file.games = new HashMap<>();
        games.forEach((key, game) -> {
            Game copy = new Game();
            copy.name = game.name;
            copy.played = game.played;
            for (Made made : game.made) copy.made.add(made.copy());
            file.games.put(key, copy);
        });
        saves.saveLater(SLOT, file);
    }
}
