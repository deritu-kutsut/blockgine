package dev.deritu.blockgine.editor;

import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import org.joml.Vector3f;

/**
 * The first steps of somebody new, who does them for real in a level: a small window over the scene says what to do, a frame shows where, and each step
 * notices by itself when it is done, whichever way it was. The game says which steps there are and remembers how far they went.
 */
public final class Guide {
    /** {@code text} is already in the language of the player. {@code where} is the English name of a button or a line, a place of the scene, or null. */
    public record Step(String title, Function<Eyes, String> text, Function<Eyes, Object> where, Predicate<Eyes> done) {}

    /** What the game keeps of them, also when the editor closes. */
    public interface Keeper {
        List<Step> steps();

        /** Whether the game that is open is the one of the steps. They are never done in another. */
        boolean here();

        /** True only the first time that it is asked. */
        boolean offer();

        /** The number of the step, or how many there are after the last one. */
        int at();

        /** False after somebody closed them. */
        boolean open();

        void keep(int at, boolean open);

        /** Something that no scene shows, such as {@link #PLAYED}. */
        void saw(String what);

        boolean seen(String what);

        /** Opens the game of the steps, in the place of what is open. When they were finished it begins again, in another level. */
        void start();
    }

    public static final String PLAYED = "played", SHARED = "shared";
    /** Seconds that a step says that it is done before the next one takes its place. */
    static final float PAUSE = 2.5f;
    private static final float LINE = 30, ROW = 36, PAD = 20, WIDE = 660;

    private final EditorView view;
    private final Keeper keeper;
    private Boolean offering;
    /** The step that is being looked at, or below 0, and in which scene. */
    private int looking = -1;
    private SceneEditor in;
    private float waits = -1;
    private final Eyes eyes = new Eyes();

    Guide(EditorView view, Keeper keeper) {
        this.view = view;
        this.keeper = keeper;
    }

    /** What a step can see of the editor. */
    public final class Eyes {
        private final Vector3f target = new Vector3f();
        private float yaw, pitch, distance;
        /** Where each object was when it was seen first. */
        private final Map<Integer, Vector3f> places = new HashMap<>();
        private int before;
        private boolean moved;

        private Eyes() {}

        private void begin() {
            target.set(view.camera().target);
            yaw = view.camera().yaw;
            pitch = view.camera().pitch;
            distance = view.camera().distance;
            places.clear();
            moved = false;
            look();
            before = scene().entities().stream().mapToInt(Entity::id).max().orElse(0);
        }

        private void look() {
            for (Entity entity : scene().entities()) {
                Vector3f at = places.get(entity.id()), now = SceneEditor.position(entity);
                if (at == null) places.put(entity.id(), now);
                else if (at.distance(now) > 0.01f) moved = true;
            }
        }

        public String tr(String english, Object... values) {
            return view.tr(english, values);
        }

        public Scene scene() {
            return view.editor().scene();
        }

        public Entity selected() {
            return view.editor().selected();
        }

        /** Whether the camera looks from another side than when the step began. */
        public boolean turned() {
            return Math.abs(view.camera().yaw - yaw) + Math.abs(view.camera().pitch - pitch) > 0.1f;
        }

        /** Whether it looks at another place, or from closer or further away. */
        public boolean went() {
            return view.camera().target.distance(target) > 0.5f || Math.abs(view.camera().distance - distance) > 0.5f;
        }

        /** Whether there is something that was not there when the step began. */
        public boolean placed() {
            return scene().entities().stream().anyMatch(entity -> entity.id() > before);
        }

        /** Whether some object went to another place since the step began. */
        public boolean moved() {
            return moved;
        }

        /** Whether everything is on the disk. */
        public boolean saved() {
            return !view.editor().unsaved() && !view.writing();
        }

        public boolean seen(String what) {
            return keeper.seen(what);
        }

        /** Whether a click on the scene would place something. */
        public boolean placing() {
            return view.placing();
        }

        /** The first of these buttons or lines that is on screen, or null. */
        public String first(String... labels) {
            // The pieces are not there while somebody builds.
            if (view.building() && labels[0].startsWith("+ ")) return "Build";
            for (String label : labels) if (view.shows(label)) return label;
            return null;
        }
    }

    /** Whether there is a step on screen. */
    boolean open() {
        return keeper.here() && keeper.open();
    }

    /** The button of the editor: goes on where they were left. */
    void begin() {
        if (keeper.here() && keeper.at() < keeper.steps().size()) keeper.keep(keeper.at(), true);
        else view.leaveFor(keeper::start);
    }

    void saw(String what) {
        if (keeper.here()) keeper.saw(what);
    }

    void update(float seconds) {
        if (!open() || keeper.at() >= keeper.steps().size() || !view.inLevel()) return;
        if (looking != keeper.at() || in != view.editor()) {
            // Another level has other objects with the same numbers.
            if (looking != keeper.at()) waits = -1;
            looking = keeper.at();
            in = view.editor();
            eyes.begin();
        }
        eyes.look();
        if (waits >= 0) {
            // Not in the middle of what the hand is doing.
            if (!view.busy() && (waits -= seconds) < 0) go(looking + 1);
        } else if (keeper.steps().get(looking).done().test(eyes)) {
            waits = PAUSE;
        }
    }

    private void go(int step) {
        waits = -1;
        keeper.keep(Math.clamp(step, 0, keeper.steps().size()), true);
        looking = -1;
    }

    /** At the top of the scene, where the first room of a level is not behind it. */
    void draw(UiPainter painter, float left, float top, float room) {
        if (offering == null) offering = !open() && keeper.offer();
        if (offering) {
            window(painter, left, top, room, null, view.tr("First steps"), "", view.tr("Is this your first time here? Make a small level step by step, in a game of its own: nothing of yours changes. You find this again in Levels, on the right."), "No, thanks", () -> offering = false, "Start", this::begin, () -> offering = false);
            return;
        }
        if (!open() || !view.inLevel()) return;
        int at = keeper.at(), all = keeper.steps().size();
        if (at >= all) {
            window(painter, left, top, room, null, view.tr("First steps"), "", view.tr("That was all. This game is yours: go on with it, or make another one in My games. Rest the pointer on any value or button to read what it does."), "Previous", () -> go(all - 1), "Close", this::leave, this::leave);
            return;
        }
        // Until the first look nobody knows what was there before.
        if (looking != at) return;
        Step step = keeper.steps().get(at);
        boolean done = waits >= 0;
        Object where = done ? null : step.where().apply(eyes);
        window(painter, left, top, room, where instanceof Vector3f place ? view.seen(place) : null, view.tr("First steps") + "  " + view.tr("{0} of {1}", at + 1, all), view.tr(step.title()), done ? null : step.text().apply(eyes), at == 0 ? null : "Previous", () -> go(at - 1), done ? "Next step" : "Skip step", () -> go(at + 1), this::leave);
        if (done || !view.blinks()) return;
        if (where instanceof String label) view.frame(painter, label);
        else if (where instanceof Vector3f place) view.frame(painter, place);
    }

    private void leave() {
        keeper.keep(keeper.at(), false);
        view.message(view.tr("The first steps wait in Levels, on the right"));
    }

    /** {@code text} is null for a step that is done, and {@code free} is what must not be behind it, if there is anything. */
    private void window(UiPainter painter, float left, float top, float room, Vector3f free, String head, String title, String text, String back, Runnable goBack, String next, Runnable goNext, Runnable close) {
        float unit = view.unit(), pad = PAD * unit, line = LINE * unit, row = ROW * unit, w = Math.min(WIDE * unit, room - 2 * pad), inner = w - 2 * pad;
        List<String> lines = new ArrayList<>(title.isEmpty() ? List.of() : Skin.wrap(painter, title, line, inner));
        int heads = lines.size();
        lines.addAll(Skin.wrap(painter, text == null ? view.tr("Done!") : text, line, inner));
        float h = pad * 3 + row * 2 + lines.size() * line, x = left + pad, y = top + pad, around = 2 * row;
        if (free != null && free.x > x - around && free.x < x + w + around && free.y < y + h + around) x = left + room - w - pad;
        Skin.popup(painter, x, y, w, h, view.edge());
        // A click here is not for the scene behind.
        view.quiet("First steps window", x, y, w, h, () -> { });
        y += pad;
        painter.text(head, x + pad, y, inner - row, row, line, GuiColors.GRAY, false, 0, 1);
        view.cross(painter, "Leave the first steps", x + w - pad - row, y, row, row, close);
        y += row + pad / 2;
        for (int i = 0; i < lines.size(); i++) painter.text(lines.get(i), x + pad, y + i * line, inner, line, line, i < heads ? GuiColors.YELLOW : text == null ? GuiColors.GREEN : GuiColors.WHITE, false, 0, 0);
        y += lines.size() * line + pad / 2;
        float half = (inner - pad) / 2;
        if (back != null) view.button(painter, back, x + pad, y, half, row, false, goBack);
        view.button(painter, next, x + pad * 2 + half, y, half, row, false, goNext);
    }
}
