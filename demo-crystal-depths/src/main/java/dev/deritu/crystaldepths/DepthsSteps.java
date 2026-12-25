package dev.deritu.crystaldepths;

import dev.deritu.blockgine.editor.Guide;
import dev.deritu.blockgine.editor.Guide.Eyes;
import dev.deritu.blockgine.editor.Guide.Step;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.SignalUser;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.Scene;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.joml.Vector3f;

/** The first steps in the editor, over {@link Level#first}: from moving the camera to a game that can be sent to a friend. */
final class DepthsSteps {
    /** What is remembered of them, with the other settings. */
    static final class State {
        /** The game that was made for them, by its id. */
        String game;
        /** The game that was chosen before they began, to go back to it. */
        String before;
        int at;
        boolean open, offered;
        Set<String> seen = new HashSet<>();

        State copy() {
            State copy = new State();
            copy.game = game;
            copy.before = before;
            copy.at = at;
            copy.open = open;
            copy.offered = offered;
            copy.seen = new HashSet<>(seen);
            return copy;
        }

        /** The file may say anything. */
        State checked() {
            return checked(ALL.size());
        }

        /** The same for steps of which there are so many. */
        State checked(int steps) {
            at = Math.clamp(at, 0, steps);
            if (seen == null) seen = new HashSet<>();
            seen.removeIf(Objects::isNull);
            return this;
        }
    }

    /** The middle of the opening to the other half, and of that half. */
    private static final Vector3f OPENING = new Vector3f(6, 0, 0), BEYOND = new Vector3f(6, 0, -8), HERE = new Vector3f(3, 0, 5);
    static final List<Step> ALL = List.of(
            new Step("Move the camera", eyes -> eyes.tr("Hold the right button of the mouse over the level and drag to turn. Then move with W A S D, or go closer and further away with the wheel."), eyes -> null, eyes -> eyes.turned() && eyes.went()),
            new Step("Place something", eyes -> eyes.placing() ? eyes.tr("Now click on the floor, where you want it.") : eyes.tr("Everything that you can place is in the list Add, on the left. Write {0} in Search and click on it.", piece(eyes, "barrel")),
                    eyes -> eyes.placing() ? HERE : eyes.first("+ barrel", "Search"), Eyes::placed),
            new Step("Move it", eyes -> eyes.selected() == null ? eyes.tr("Click on an object of the level to select it.") : eyes.tr("Drag one of the coloured arrows, or the point where they meet. Ctrl+Z takes back whatever you do."),
                    eyes -> eyes.selected() == null ? null : eyes.selected().worldMatrix().getTranslation(new Vector3f()), Eyes::moved),
            new Step("A second room", eyes -> eyes.placing() ? eyes.tr("Click in the middle of the dark floor, behind the opening of the wall.") : eyes.tr("The dark floor is not a room yet, so no enemy would wake up there. Look for {0} in the list and place it on that floor.", piece(eyes, "room")),
                    eyes -> eyes.placing() ? BEYOND : eyes.first("+ room", "Search"), eyes -> eyes.scene().all(Area.class).stream().map(area -> area.order).distinct().count() > 1),
            new Step("A gate that opens", DepthsSteps::gate, DepthsSteps::gateAt, eyes -> opens(eyes.scene())),
            new Step("An enemy", eyes -> eyes.placing() ? eyes.tr("Place it in the second room, away from the gate.") : eyes.tr("Look for {0} and place one in the second room. Those under Enemies are ready to fight.", piece(eyes, "minion")),
                    eyes -> eyes.placing() ? BEYOND : eyes.first("+ minion", "Search"), eyes -> hasEnemy(eyes.scene())),
            new Step("Save", eyes -> eyes.tr("A star in the button Save says that there is something to save. Press it, or Ctrl+S."), eyes -> eyes.first("Save *", "Save"), Eyes::saved),
            new Step("Play it", eyes -> eyes.tr("Press Play. Step on the button, go through the gate and defeat the enemy. Esc and then Leave bring you back here."), eyes -> eyes.first("Play"), eyes -> eyes.seen(Guide.PLAYED)),
            new Step("Share it", eyes -> eyes.first("Share game") == null ? eyes.tr("Open Levels, on the right. What is selected stays so.") : eyes.tr("Press Share. It makes one file with the whole game, and your friends drop it on the window of Blockgine."),
                    eyes -> eyes.first("Share game", "Levels"), eyes -> eyes.seen(Guide.SHARED)));

    private DepthsSteps() {}

    private static boolean hasEnemy(Scene scene) {
        return !scene.all(Foe.class).isEmpty() || scene.all(Spawner.class).stream().anyMatch(spawner -> LevelCheck.ENEMIES.contains(Foe.text(spawner.kind)));
    }

    /** What moves when some other object says so. A button also moves by its own signal, which opens nothing. */
    private static boolean opens(Scene scene) {
        for (Mover mover : scene.all(Mover.class)) {
            List<String> waits = SignalUser.names(mover.on);
            if (scene.entities().stream().anyMatch(other -> other != mover.entity() && SignalUser.sentBy(other).stream().anyMatch(waits::contains))) return true;
        }
        return false;
    }

    /** The first that has the model of the piece, and whether there is one. */
    private static Entity piece(Scene scene, String model) {
        for (ModelRenderer look : scene.all(ModelRenderer.class)) if (look.model != null && look.model.endsWith("/" + model + ".blocks")) return look.entity();
        return null;
    }

    private static String gate(Eyes eyes) {
        if (eyes.placing()) return piece(eyes.scene(), "button") == null ? eyes.tr("Place it in the room where the players start.") : eyes.tr("Place it in the opening of the wall.");
        if (piece(eyes.scene(), "button") == null) return eyes.tr("A button sends a signal, and whatever waits for that name answers. Look for {0} and place it in the first room.", piece(eyes, "button"));
        if (piece(eyes.scene(), "wall_gated") == null) return eyes.tr("Now look for {0}. It waits for the signal of the last button by itself.", piece(eyes, "gate"));
        return eyes.tr("The gate does not wait for the button. Select the gate, click on the value of On, under Mover, and choose the signal of the button in the list.");
    }

    private static Object gateAt(Eyes eyes) {
        Entity button = piece(eyes.scene(), "button"), gate = piece(eyes.scene(), "wall_gated");
        if (eyes.placing()) return button == null ? HERE : OPENING;
        if (button != null && gate != null) return (eyes.selected() == gate ? button : gate).worldMatrix().getTranslation(new Vector3f());
        return button == null ? eyes.first("+ button", "Search") : eyes.first("+ gate", "Search");
    }

    /** The name of a piece as the list writes it, apart from the words around it. */
    private static String piece(Eyes eyes, String name) {
        return "\"" + eyes.tr(name) + "\"";
    }
}
