package dev.deritu.blockgine.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import dev.deritu.crystaldepths.DepthsApp;
import dev.deritu.crystaldepths.DepthsBot;
import dev.deritu.crystaldepths.GameItem;
import dev.deritu.crystaldepths.Items;
import dev.deritu.blockgine.editor.EditorView;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.scene.Entity;
import java.util.Map;
import org.joml.Vector3f;

/** The part of {@link SelfTest} that makes a weapon in the items of the game, places it in a level, picks it up and beats an enemy with it. */
final class ItemsTour extends Tour {
    private static final String NAME = "Moon Hammer";
    private int step;
    private String chosen;
    private boolean had, beaten;

    ItemsTour(BuildingTour.Hands hands) {
        super(hands);
    }

    @Override
    boolean next() {
        EditorView editor = hands.app().editor();
        switch (step++) {
            case 0 -> {
                hands.doing("items of the game");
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
            case 12 -> press("Items of the game");
            case 16 -> {
                hands.picture("items-empty");
                choose("hammer");
            }
            case 20, 104, 118 -> press("+ " + chosen);
            case 24 -> point(editor.camera().target.x, 0, editor.camera().target.z);
            case 26 -> click(LEFT);
            case 30 -> {
                Entity made = editor.editor().selected();
                if (made == null || made.get(GameItem.class) == null) {
                    hands.wrong("the hammer was not made");
                    return false;
                }
                write("Name", NAME);
            }
            case 32 -> write("Damage", "900");
            case 34 -> write("Effect", "freezing");
            case 36 -> hands.picture("items-hammer");
            case 38 -> key(InputConstants.KEY_S, InputConstants.MOD_CONTROL);
            case 40 -> press("Back");
            // The list of what can be placed is read again from time to time.
            case 100 -> choose(NAME);
            case 106 -> point(6, 0, 10);
            case 108 -> hands.picture("items-placing");
            case 110 -> click(LEFT);
            case 114 -> {
                if (editor.editor().selected() == null) hands.wrong("the hammer was not placed");
                // In the reach of whoever starts, who looks the other way.
                else editor.editor().change(() -> editor.editor().selected().transform.position.set(6, 0.5f, 9.5f));
                editor.editor().select(null);
                choose("minion");
            }
            case 122 -> point(6, 0, 4);
            case 124 -> click(LEFT);
            case 128 -> {
                hands.picture("items-placed");
                hands.doing("fighting with an own item");
            }
            case 130 -> press("Play");
            case 160 -> {
                hands.picture("items-found");
                if (hands.app().session() == null) {
                    hands.wrong("the level with an own item does not start");
                    return false;
                }
                hold();
            }
            case 166 -> hands.picture("items-held");
            case 180 -> hands.picture("items-fight");
            case 320 -> {
                hands.app().input().release("mouse.left");
                hands.picture("items-fought");
                if (!had) hands.wrong("the hero never had the hammer in the hand");
                if (!beaten) hands.wrong("the enemy is still there");
                hands.app().key("key.i", false);
            }
            case 326 -> hands.picture("items-bag");
            case 328 -> hands.app().key("key.i", false);
            case 332 -> hands.app().action("leave");
            case 346 -> {
                return false;
            }
            default -> {
                if (step > 166 && step < 320) fight();
            }
        }
        return true;
    }

    /** Looks for something in the palette. Its button is there once that is drawn. */
    private void choose(String piece) {
        write("Search", piece);
        chosen = piece;
    }

    /** The slot at hand with the hammer. */
    private void hold() {
        var client = hands.app().session().client();
        for (int slot = 0; slot < 9; slot++) {
            if (!own(client.stats(), slot)) continue;
            hands.app().key("key." + (slot + 1), false);
            return;
        }
        hands.wrong("the hero did not pick up the hammer");
    }

    /** The hammer is the only one of the game. */
    private static boolean own(Map<String, Float> stats, int slot) {
        return Items.isOwn(Math.round(stats.getOrDefault("bag" + slot, 0f)));
    }

    /** Waits for the enemy and hits it, with the pointer on it. */
    private void fight() {
        DepthsApp app = hands.app();
        if (app.session() == null || app.view() == null) return;
        var client = app.session().client();
        EntityState me = client.entities().get(client.player()), enemy = client.entities().values().stream().filter(DepthsBot::enemy).findFirst().orElse(null);
        if (me == null) return;
        had |= own(client.stats(), Math.round(client.stats().getOrDefault("held", 0f)));
        if (enemy == null || enemy.health() <= 0) {
            beaten |= had;
            if (step % 8 == 0) app.input().release("mouse.left");
            return;
        }
        Vector3f at = app.view().camera.project(new Vector3f(enemy.x(), enemy.y() + 0.5f, enemy.z()), hands.width(), hands.height());
        app.pointer(at.x, at.y);
        if (Math.hypot(enemy.x() - me.x(), enemy.z() - me.z()) < 3.5f && step % 8 != 0) app.input().press("mouse.left");
        else app.input().release("mouse.left");
    }
}
