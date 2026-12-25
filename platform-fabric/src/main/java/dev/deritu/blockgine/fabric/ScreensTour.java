package dev.deritu.blockgine.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import dev.deritu.blockgine.editor.EditorView;
import dev.deritu.blockgine.editor.ScreenDesign;
import dev.deritu.blockgine.ui.UiDesign;
import java.util.HashSet;
import java.util.Set;

/** The part of {@link SelfTest} that designs a HUD: it starts from the normal one, changes a text, drags a picture, plays with it and goes back to the normal one. */
final class ScreensTour extends Tour {
    private static final String TEXT = "tour purse";
    /** Steps that a match has to begin. */
    private static final int PATIENCE = 300;
    private int step, waited;
    private double[] before;
    /** The elements from before the one that this adds, whose name is in the language of the player. */
    private Set<Integer> old = Set.of();

    ScreensTour(BuildingTour.Hands hands) {
        super(hands);
    }

    @Override
    boolean next() {
        EditorView editor = hands.app().editor();
        switch (step++) {
            case 0 -> {
                hands.doing("the screens of the game");
                if (!editor.shows("Screens of the game")) press("Levels");
            }
            case 4 -> press("Screens of the game");
            case 8 -> {
                hands.picture("screens-none");
                press("Start from the normal one");
            }
            case 14 -> {
                hands.picture("screens-hud");
                if (editor.shows("Warning 1")) hands.wrong("the normal HUD has a warning");
                press("Moment after");
            }
            case 18 -> {
                hands.picture("screens-begins");
                press("Element Coins");
            }
            case 22 -> write("Text", TEXT);
            case 26 -> {
                old = ids();
                press("+ Item icon");
            }
            case 30 -> {
                before = box();
                // It is in the middle of the window, which is in the middle of its place.
                hands.move(hands.width() / 2, (editor.find("Try it").y + hands.height()) / 2 - hands.height() * 0.02f);
                hands.button(LEFT, true);
            }
            case 32 -> hands.move(hands.width() / 2 - 30, (editor.find("Try it").y + hands.height()) / 2 - hands.height() * 0.06f);
            case 34 -> {
                hands.picture("screens-drag");
                hands.button(LEFT, false);
            }
            case 38 -> {
                double[] now = box();
                if (before == null || now == null || now[0] >= before[0] || now[1] >= before[1]) hands.wrong("the mouse did not move the picture");
                press("Looks like");
            }
            case 42 -> {
                hands.picture("screens-looks");
                key(InputConstants.KEY_ESCAPE);
            }
            case 46 -> press("Try it");
            case 48 -> {
                if (hands.app().view() == null && waited++ < PATIENCE) step--;
            }
            case 90 -> {
                hands.picture("screens-played");
                if (hands.app().session() == null) {
                    hands.wrong("the HUD is not tried in a match");
                    return false;
                }
                hands.app().action("leave");
            }
            case 96 -> press("Title");
            case 100 -> press("Start from the normal one");
            case 104 -> {
                hands.picture("screens-title");
                press("Try it");
            }
            case 108 -> {
                hands.picture("screens-trial");
                key(InputConstants.KEY_ESCAPE);
            }
            // The rest of the test has the screens of always.
            case 112 -> press("Warnings");
            case 114 -> press("Back to the normal one");
            case 118 -> press("HUD");
            case 120 -> press("Warnings");
            case 122 -> press("Back to the normal one");
            case 126 -> key(InputConstants.KEY_S, InputConstants.MOD_CONTROL);
            case 134 -> {
                if (editor.editor().unsaved()) hands.wrong("the screens were not saved");
                press("Back");
            }
            case 140 -> {
                if (!editor.shows("Screens of the game")) hands.wrong("the editor did not go back to the level");
                return false;
            }
            default -> { }
        }
        return true;
    }

    private Set<Integer> ids() {
        UiDesign design = design();
        return design == null ? Set.of() : new HashSet<>(design.ids());
    }

    /** Of the picture of an item that was added, or null. */
    private double[] box() {
        UiDesign design = design();
        if (design != null) for (int id : design.ids()) if (!old.contains(id)) return design.box(id);
        return null;
    }

    /** The only screen that the game has by then, or null. */
    private UiDesign design() {
        for (ScreenDesign file : hands.app().editor().editor().scene().all(ScreenDesign.class)) {
            if (!file.text.isEmpty()) return UiDesign.read(file.text);
        }
        return null;
    }
}
