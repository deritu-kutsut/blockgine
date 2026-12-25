package dev.deritu.blockgine.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import dev.deritu.blockgine.editor.EditorView;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.scene.Entity;

/** The part of {@link SelfTest} that joins a button and a gate: it chooses the signal, looks at who uses it, gives it another name and takes that back. */
final class SignalsTour extends Tour {
    private int step;
    private int button, gate;

    SignalsTour(BuildingTour.Hands hands) {
        super(hands);
    }

    @Override
    boolean next() {
        EditorView editor = hands.app().editor();
        switch (step++) {
            case 0 -> {
                hands.doing("the signals of the editor");
                press("Levels");
            }
            case 4 -> press("New free level");
            case 10 -> {
                editor.editor().change(() -> {
                    Entity sends = editor.editor().scene().create("button"), hears = editor.editor().scene().create("gate");
                    sends.transform.position.set(5, 0, 6);
                    sends.add(new Trigger()).signal = "tour bridge";
                    hears.transform.position.set(9, 0, 6);
                    hears.add(new Mover());
                    button = sends.id();
                    gate = hears.id();
                });
                editor.editor().select(editor.editor().scene().entity(gate));
                editor.camera().target.set(7, 0, 6);
                editor.camera().distance = 14;
            }
            case 14 -> scroll("On");
            case 18 -> {
                press("On");
                hands.type("tour");
            }
            case 20 -> key(InputConstants.KEY_DOWN);
            case 22 -> hands.picture("signals-choose");
            case 24 -> key(InputConstants.KEY_RETURN);
            case 28 -> {
                if (!on().equals("tour bridge")) hands.wrong("the signal was not chosen: " + on());
                editor.editor().select(editor.editor().scene().entity(button));
            }
            case 32 -> hands.picture("signals-links");
            case 34 -> press("Signals");
            case 36 -> press("tour bridge");
            case 40 -> write("Rename tour bridge", "tour gate");
            case 46 -> {
                hands.picture("signals-renamed");
                if (!on().equals("tour gate")) hands.wrong("the gate did not get the new name: " + on());
                press("Undo");
            }
            case 50 -> {
                if (!on().equals("tour bridge")) hands.wrong("one undo did not take the name back: " + on());
                key(InputConstants.KEY_S, InputConstants.MOD_CONTROL);
                editor.editor().select(null);
            }
            case 56 -> {
                return false;
            }
            default -> { }
        }
        return true;
    }

    /** It may be under what is seen of the panel. */
    private void scroll(String label) {
        EditorView editor = hands.app().editor();
        if (editor.shows(label)) return;
        hands.move(hands.width() - 20, hands.height() / 2);
        editor.scroll(-1);
        step--;
    }

    private String on() {
        return hands.app().editor().editor().scene().entity(gate).get(Mover.class).on;
    }
}
