package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.input.InputMap;
import dev.deritu.blockgine.input.Keys;
import java.util.Map;
import java.util.TreeMap;

/** The keys and buttons that the player chose, for Crystal Depths and for each game of a plugin. Only what is not as the game made it is kept. */
final class Controls {
    static final String FILE = "controls", OWN = "crystal-depths";
    private static final int MOST = 500, NAME = 200;

    /** Null is what the game chose, and an empty text is nothing. */
    static final class Choice {
        String key, pad;
    }

    static final class Saved {
        Map<String, Map<String, Choice>> games = new TreeMap<>();
    }

    private final SaveStore saves;
    private final Map<String, Map<String, Choice>> games = new TreeMap<>();

    /** A file that cannot be read leaves everything as it was made. What is wrong in one that can be is left out, and the rest is used. */
    Controls(SaveStore saves) {
        this.saves = saves;
        Saved saved = saves.load(FILE, Saved.class);
        if (saved == null || saved.games == null) return;
        saved.games.forEach((game, actions) -> {
            if (actions == null || game.length() > NAME || games.size() >= MOST) return;
            Map<String, Choice> good = new TreeMap<>();
            actions.forEach((action, choice) -> {
                if (choice == null || action.length() > NAME || good.size() >= MOST) return;
                Choice checked = new Choice();
                checked.key = checked(choice.key, false);
                checked.pad = checked(choice.pad, true);
                if (checked.key != null || checked.pad != null) good.put(action, checked);
            });
            if (!good.isEmpty()) games.put(game, good);
        });
    }

    private static String checked(String input, boolean pad) {
        return input != null && (input.isEmpty() || Keys.valid(input) && Keys.ofPad(input) == pad) ? input : null;
    }

    /** Before or after the game says its actions: what the player chose goes first. */
    void apply(InputMap input, String game) {
        games.getOrDefault(game, Map.of()).forEach((action, choice) -> {
            if (choice.key != null) input.choose(action, false, choice.key);
            if (choice.pad != null) input.choose(action, true, choice.pad);
        });
    }

    /** What was chosen for actions that the game does not have now stays, because another version of it may. */
    void keep(InputMap input, String game) {
        Map<String, Choice> kept = games.computeIfAbsent(game, k -> new TreeMap<>());
        for (String action : input.actions()) {
            Choice choice = new Choice();
            choice.key = input.chosen(action, false);
            choice.pad = input.chosen(action, true);
            if (choice.key == null && choice.pad == null) kept.remove(action);
            else kept.put(action, choice);
        }
        if (kept.isEmpty()) games.remove(game);
        Saved saved = new Saved();
        // Another thread writes it, and only what is never changed again may go there.
        games.forEach((name, actions) -> saved.games.put(name, new TreeMap<>(actions)));
        saves.saveLater(FILE, saved);
    }
}
