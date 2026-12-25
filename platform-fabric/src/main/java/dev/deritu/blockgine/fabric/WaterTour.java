package dev.deritu.blockgine.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import dev.deritu.crystaldepths.Spawner;
import dev.deritu.blockgine.editor.EditorView;
import dev.deritu.blockgine.logic.PushedBox;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.scene.Entity;
import org.joml.Vector3f;

/** The part of {@link SelfTest} that places water, lava, a wind, a jump pad, a ladder and a box to push, and then plays with them. */
final class WaterTour extends Tour {
    private static final String[] PIECES = {"box to push", "jump pad", "water", "lava", "wind", "ladder"};
    /** Where each one goes, from the start: ahead, to the right, to the left, and the others out of the way. */
    private static final float[][] PLACES = {{0, -1.6f}, {3, 0}, {-3.6f, 0}, {4, -4.5f}, {0, 4}, {-3, -6}};
    private int step, piece;
    private float highest, air = 1;
    private Vector3f start;
    private EntityState box;

    WaterTour(BuildingTour.Hands hands) {
        super(hands);
    }

    @Override
    boolean next() {
        EditorView editor = hands.app().editor();
        watch();
        switch (step++) {
            case 0 -> {
                hands.doing("water, boxes and pads");
                press("Levels");
            }
            case 4 -> press("New free level");
            case 10 -> {
                start = editor.editor().scene().all(Spawner.class).stream().filter(each -> each.kind.equals("start")).findFirst().orElseThrow().entity().worldMatrix().getTranslation(new Vector3f());
                editor.camera().target.set(start);
                editor.camera().yaw = 0.3f;
                editor.camera().pitch = 0.95f;
                editor.camera().distance = 18;
            }
            // One piece after another, as a person does.
            case 12 -> write("Search", PIECES[piece]);
            case 16 -> press("+ " + PIECES[piece]);
            case 20 -> point(start.x + PLACES[piece][0], 0, start.z + PLACES[piece][1]);
            case 22 -> click(LEFT);
            case 24 -> {
                Entity made = editor.editor().selected();
                if (made == null || !made.name.equals(PIECES[piece])) {
                    hands.wrong("it was not placed: " + PIECES[piece]);
                    return false;
                }
                float x = start.x + PLACES[piece][0], z = start.z + PLACES[piece][1];
                editor.editor().change(() -> made.transform.position.set(x, 0, z));
                if (++piece < PIECES.length) step = 12;
            }
            // Its box and the arrow of its push are seen.
            case 30 -> editor.editor().select(named("jump pad"));
            case 34 -> {
                hands.picture("water-editor");
                editor.editor().select(named("water"));
            }
            case 38 -> {
                hands.picture("water-selected");
                editor.editor().select(null);
                hands.doing("playing with water, boxes and pads");
                press("Play");
            }
            case 80 -> {
                hands.picture("water-play");
                if (hands.app().session() == null) {
                    hands.wrong("the level with water does not start");
                    return false;
                }
                box = state(PushedBox.FIRST_ID);
                hands.key(InputConstants.KEY_W, 0, true);
            }
            case 95 -> hands.picture("water-pushing");
            case 104 -> {
                hands.key(InputConstants.KEY_W, 0, false);
                EntityState now = state(PushedBox.FIRST_ID);
                if (box == null || now == null || !(now.z() < box.z() - 0.5f)) hands.wrong("the box did not move: from " + box + " to " + now);
                hands.key(InputConstants.KEY_S, 0, true);
            }
            case 115 -> {
                hands.key(InputConstants.KEY_S, 0, false);
                highest = 0;
                hands.key(InputConstants.KEY_D, 0, true);
            }
            case 126, 131, 136 -> hands.picture("water-pad-" + step);
            case 152 -> {
                hands.key(InputConstants.KEY_D, 0, false);
                if (!(highest > 1.5f)) hands.wrong("the pad threw nobody: the highest place was " + highest);
                hands.key(InputConstants.KEY_A, 0, true);
            }
            case 204 -> {
                hands.key(InputConstants.KEY_A, 0, false);
                air = 1;
            }
            case 216 -> {
                hands.picture("water-swimming");
                hands.key(InputConstants.KEY_B, 0, true);
            }
            case 262 -> {
                hands.picture("water-diving");
                hands.key(InputConstants.KEY_B, 0, false);
                if (!(air < 1)) hands.wrong("nobody was under water: the hero is at " + state(0));
            }
            case 268 -> hands.app().action("leave");
            case 282 -> {
                return false;
            }
            default -> { }
        }
        return true;
    }

    /** Of the match, also between two steps. */
    private void watch() {
        var session = hands.app().session();
        if (step <= 80 || session == null) return;
        // It turns back by itself, and then W would not be straight ahead.
        if (hands.app().view() != null) hands.app().view().camera.yaw = 0;
        EntityState hero = state(0);
        if (hero != null) highest = Math.max(highest, hero.y());
        air = Math.min(air, session.client().stats().getOrDefault("air", 1f));
    }

    /** What is on screen with a number, or the own hero with 0. */
    private EntityState state(int id) {
        var client = hands.app().session().client();
        return client.entities().get(id == 0 ? client.player() : id);
    }

    private Entity named(String name) {
        return hands.app().editor().editor().scene().entities().stream().filter(entity -> entity.name.equals(name)).findFirst().orElse(null);
    }
}
