package dev.deritu.blockgine.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import dev.deritu.blockgine.editor.EditorView;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.MovingPart;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Placed;
import java.util.List;
import java.util.Map;

/** The part of {@link SelfTest} that makes a blueprint of a button with its gate, places it twice, changes it, and plays with it and with a ramp. */
final class BlueprintTour extends Tour {
    private int step;
    private float highest;
    private String chosen;

    BlueprintTour(BuildingTour.Hands hands) {
        super(hands);
    }

    @Override
    boolean next() {
        EditorView editor = hands.app().editor();
        switch (step++) {
            case 0 -> {
                hands.doing("blueprints");
                press("Levels");
            }
            case 4 -> press("New free level");
            case 10 -> {
                editor.camera().target.set(7, 0, 7);
                editor.camera().yaw = 0.3f;
                editor.camera().pitch = 0.95f;
                editor.camera().distance = 20;
                choose("button");
            }
            case 14, 26, 152, 182 -> press("+ " + chosen);
            case 20 -> point(8, 0, 9);
            case 22 -> {
                click(LEFT);
                choose("gate");
            }
            case 30 -> point(11, 0, 9);
            case 32 -> click(LEFT);
            // One thing after another with the mouse is in the tour of the blocks.
            case 34 -> {
                editor.editor().selectAll(editor.editor().scene().entities().stream().filter(entity -> entity.name.equals("button") || entity.name.equals("gate")).toList());
            }
            case 36 -> write("Blueprint", "my door");
            case 38 -> press("Make blueprint");
            // The list of what can be placed is read again from time to time.
            case 150 -> {
                hands.picture("blueprint-made");
                if (!placed(1)) return false;
                choose("my door");
            }
            case 154 -> point(9.5f, 0, 5);
            case 156 -> hands.picture("blueprint-placing");
            case 158 -> click(LEFT);
            case 162 -> {
                hands.picture("blueprint-placed");
                if (!placed(2)) return false;
                Entity second = editor.editor().selected();
                List<Mover> gates = gates();
                if (second == null || gates.size() != 2 || gates.getFirst().on.equals(gates.getLast().on)) hands.wrong("both doors have the same signal");
                press("Edit blueprint");
            }
            case 170 -> {
                hands.picture("blueprint-inside");
                Mover gate = gates().getFirst();
                editor.editor().change(() -> {
                    gate.moveY = -3;
                    gate.entity().get(BoxCollider.class).height += 1;
                });
            }
            case 172 -> key(InputConstants.KEY_S, InputConstants.MOD_CONTROL);
            case 174 -> press("Back");
            case 180 -> {
                if (gates().size() != 2 || gates().stream().anyMatch(gate -> gate.moveY != -3)) hands.wrong("what changed in the blueprint did not change in the level");
                editor.editor().select(null);
                choose("ramp");
            }
            case 184 -> point(6, 0, 2);
            case 190 -> hands.picture("ramp-placing");
            case 192 -> click(LEFT);
            case 196 -> {
                Entity ramp = editor.editor().selected();
                if (ramp == null || !ramp.name.equals("ramp")) {
                    hands.wrong("the ramp was not placed");
                    return false;
                }
                // Ahead of the hero, who walks up it.
                editor.editor().change(() -> {
                    ramp.transform.position.set(6, ramp.transform.position.y, 7.5f);
                    ramp.transform.rotation.rotateLocalY((float) Math.PI);
                });
                editor.editor().select(ramp);
                // The tour before this one may have left them on.
                try {
                    press("Solids off");
                } catch (IllegalArgumentException e) {
                    hands.app().editor().find("Solids on");
                }
            }
            case 204 -> hands.picture("ramp-solid");
            case 206 -> {
                press("Solids on");
                editor.editor().select(null);
                hands.doing("playing with blueprints");
                press("Play");
            }
            case 240 -> {
                hands.picture("blueprint-play");
                if (hands.app().session() == null) {
                    hands.wrong("the level with blueprints does not start");
                    return false;
                }
                hands.key(InputConstants.KEY_W, 0, true);
            }
            case 310 -> {
                hands.key(InputConstants.KEY_W, 0, false);
                hands.picture("ramp-walked");
                if (!(highest > 2)) hands.wrong("the hero did not walk up the ramp: the highest place was " + highest);
                Map<Integer, EntityState> all = hands.app().session().client().entities();
                if (!all.containsKey(MovingPart.FIRST_ID)) hands.wrong("the gates of the blueprints are not in the match");
            }
            case 316 -> hands.app().action("leave");
            case 330 -> {
                return false;
            }
            default -> {
                if (step == 255 || step == 262 || step == 269) hands.picture("ramp-walk-" + step);
                var session = hands.app().session();
                EntityState hero = step < 240 || session == null ? null : session.client().entities().get(session.client().player());
                if (hero != null) highest = Math.max(highest, hero.y());
            }
        }
        return true;
    }

    /** Looks for something in the palette. Its button is there once that is drawn. */
    private void choose(String piece) {
        write("Search", piece);
        chosen = piece;
    }

    private List<Mover> gates() {
        return hands.app().editor().editor().scene().all(Mover.class).stream().filter(mover -> mover.entity().name.equals("gate")).toList();
    }

    private boolean placed(int wanted) {
        int there = hands.app().editor().editor().scene().all(Placed.class).size();
        if (there != wanted) hands.wrong("there are " + there + " placed blueprints, and not " + wanted);
        return there == wanted;
    }
}
