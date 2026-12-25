package dev.deritu.blockgine.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import dev.deritu.crystaldepths.DepthsBot;
import dev.deritu.crystaldepths.Foe;
import dev.deritu.crystaldepths.GameFoe;
import dev.deritu.blockgine.editor.EditorView;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.scene.Entity;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** The part of {@link SelfTest} that makes a boss in the enemies of the game, places it in a level and lets the bot beat it, with a picture of each attack before it hits. */
final class FoesTour extends Tour {
    private static final String NAME = "Iron Widow";
    /** Steps of the fight. */
    private static final int BEGINS = 160, MOST = 1200;
    private int step;
    private String chosen;
    private int fallen;
    private final Set<String> seen = new HashSet<>();

    FoesTour(BuildingTour.Hands hands) {
        super(hands);
    }

    @Override
    boolean next() {
        EditorView editor = hands.app().editor();
        switch (step++) {
            case 0 -> {
                hands.doing("enemies of the game");
                press("Levels");
            }
            case 4 -> press("New free level");
            case 10 -> {
                editor.camera().target.set(7, 0, 7);
                editor.camera().yaw = 0.3f;
                editor.camera().pitch = 0.95f;
                editor.camera().distance = 20;
                press("Levels");
            }
            case 12 -> press("Enemies of the game");
            case 16 -> choose("own boss");
            case 20, 104 -> press("+ " + chosen);
            case 24 -> point(editor.camera().target.x, 0, editor.camera().target.z);
            case 26 -> click(LEFT);
            case 30 -> {
                Entity made = editor.editor().selected();
                if (made == null || made.get(GameFoe.class) == null) {
                    hands.wrong("the boss was not made");
                    return false;
                }
                write("Name", NAME);
            }
            case 32 -> write("Health", "700");
            // Whoever watches wants to see all of it before the hero falls.
            case 34 -> editor.editor().change(() -> {
                for (GameFoe.Attack attack : editor.editor().selected().get(GameFoe.class).moves) attack.damage = 3;
            });
            case 36 -> press("Move 3");
            case 38 -> hands.picture("enemies-boss");
            case 40 -> key(InputConstants.KEY_S, InputConstants.MOD_CONTROL);
            case 42 -> press("Back");
            // The list of what can be placed is read again from time to time.
            case 100 -> choose(NAME);
            case 106 -> point(6, 0, 4);
            case 108 -> hands.picture("enemies-placing");
            case 110 -> click(LEFT);
            case 114 -> {
                Entity placed = editor.editor().selected();
                if (placed == null || placed.get(Foe.class) == null) hands.wrong("the boss was not placed");
            }
            case 128 -> {
                hands.picture("enemies-placed");
                hands.doing("fighting with an own boss");
            }
            case 130 -> press("Play");
            case BEGINS -> {
                if (hands.app().session() == null) {
                    hands.wrong("the level with an own boss does not start");
                    return false;
                }
                hands.app().autoplay();
            }
            default -> {
                if (step > BEGINS && fallen == 0) fight();
                if (fallen > 0 && step == fallen + 20) hands.picture("enemies-fallen");
                if (fallen > 0 && step == fallen + 24) hands.app().action("leave");
                if (fallen > 0 && step == fallen + 40) return false;
            }
        }
        return true;
    }

    /** Looks for something in the palette. Its button is there once that is drawn. */
    private void choose(String piece) {
        write("Search", piece);
        chosen = piece;
    }

    /** A picture of each attack the first time, while it is only a warning. */
    private void fight() {
        List<EntityState> enemies = hands.app().session().client().entities().values().stream().filter(DepthsBot::enemy).toList();
        for (EntityState enemy : enemies) {
            String kind = enemy.animation().contains(" ") ? enemy.animation().substring(0, enemy.animation().indexOf(' ')).toLowerCase(Locale.ROOT) : "";
            if (enemy.health() > 0 && !kind.isEmpty() && seen.add(kind)) hands.picture("enemies-" + kind);
        }
        boolean over = enemies.stream().noneMatch(enemy -> enemy.health() > 0);
        if (!over && step < BEGINS + MOST) return;
        fallen = step;
        if (!over) hands.wrong("the bot did not beat the boss");
        // A slow computer does not draw each of them.
        if (seen.size() < 2) hands.wrong("the boss only did " + seen);
    }
}
