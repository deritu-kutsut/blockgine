package dev.deritu.blockgine.editor;

import dev.deritu.blockgine.logic.Cutscene;
import dev.deritu.blockgine.logic.Cutscene.Ease;
import dev.deritu.blockgine.logic.Cutscene.Kind;
import dev.deritu.blockgine.logic.Cutscene.Step;
import dev.deritu.blockgine.logic.CutsceneTrack;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.ui.CutsceneOverlay;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** The time line of a {@link Cutscene} in the editor: its steps, the camera at any moment, and the scene as the players see it. */
final class CutsceneView {
    /** In thirds of a pixel of Minecraft, as the other panels. */
    private static final float TEXT = 30, ROW = 36, LANE = 33, PAD = 9, GAP = 6, NAMES = 210, EDGE = 9, POINT = 12;
    /** Seconds: what a drag goes in, the shortest line that is shown, and what goes after the last camera point. */
    private static final float TICK = 0.1f, SHORTEST = 8, AFTER = 2;
    /** Two camera points closer than this are the same moment. */
    private static final float SAME = 0.05f;
    private static final Kind[] KINDS = Kind.values();
    private static final String[] NAME = {"Camera", "Text", "Fade", "Sound", "Signal"}, EASES = {"Evenly", "Smoothly", "Slow start", "Slow end", "At once"};
    private static final int[] COLORS = {GuiColors.DARK_AQUA, GuiColors.DARK_BLUE, GuiColors.DARK_GRAY, GuiColors.DARK_GREEN, GuiColors.DARK_PURPLE};

    private enum Drag { NONE, TIME, STEP, END }

    private final EditorView view;
    final int entity;
    /** Where the camera of the editor was, to leave it there. */
    private final Camera before = new Camera();
    private final CutsceneOverlay overlay = new CutsceneOverlay();
    private final CutsceneTrack.Pose pose = new CutsceneTrack.Pose();
    private float time, scroll;
    /** Which step has its values on the right, or below 0 for those of the scene. */
    private int chosen = -1;
    /** Whether the view shows what the scene does, and whether it runs without the panels. */
    private boolean watching, playing;
    private Drag drag = Drag.NONE;
    private Object begun;
    /** Seconds between the pointer and the beginning of what it drags. */
    private float held;
    /** How many seconds the line shows. While something is dragged it stays, or it would run away from the pointer. */
    private float span = SHORTEST;
    private CutsceneTrack track;
    private int trackOf = -1;

    CutsceneView(EditorView view, int entity) {
        this.view = view;
        this.entity = entity;
        copy(view.camera(), before);
    }

    private static void copy(Camera from, Camera to) {
        to.target.set(from.target);
        to.yaw = from.yaw;
        to.pitch = from.pitch;
        to.distance = from.distance;
        to.fov = from.fov;
    }

    /** The scene, or null when an undo or somebody took it away. */
    Cutscene scene() {
        Entity owner = view.editor().scene().entity(entity);
        return owner == null ? null : owner.get(Cutscene.class);
    }

    private CutsceneTrack track(Cutscene scene) {
        if (track == null || trackOf != view.editor().revision()) track = new CutsceneTrack(scene);
        trackOf = view.editor().revision();
        return track;
    }

    private Step step(Cutscene scene) {
        return chosen >= 0 && chosen < scene.steps.size() ? scene.steps.get(chosen) : null;
    }

    // ---- The camera ----

    boolean playing() {
        return playing;
    }

    void update(float seconds) {
        Cutscene scene = scene();
        if (scene == null) return;
        CutsceneTrack track = track(scene);
        if (playing) {
            time += seconds;
            if (time >= track.length()) stop();
        }
        if (watching && track.pose(time, pose)) pose.set(view.camera());
    }

    /** From the beginning when it is at the end. */
    private void play() {
        Cutscene scene = scene();
        if (scene == null || scene.steps.isEmpty()) return;
        if (time >= track(scene).length() - SAME) time = 0;
        if (!watching) copy(view.camera(), before);
        playing = watching = true;
    }

    void stop() {
        playing = false;
        free(true);
    }

    /** The camera belongs to the editor again: where it was, or where the scene left it. */
    void free(boolean back) {
        if (!watching) return;
        watching = false;
        Camera camera = view.camera();
        if (back) {
            copy(before, camera);
            return;
        }
        Vector3f eye = camera.position();
        camera.fov = before.fov;
        // What turns around its target needs one that is not on its nose, and the editor only looks down.
        camera.distance = Math.clamp(camera.distance, 3, 150);
        camera.pitch = Math.clamp(camera.pitch, 0.05f, 1.55f);
        camera.target.add(eye.sub(camera.position()));
    }

    void close() {
        end();
        free(true);
    }

    /** Puts the camera of the editor in the point of a step. */
    private static void take(Cutscene scene, Step step, Camera camera) {
        Matrix4f back = scene.entity().worldMatrix().invert();
        Vector3f eye = back.transformPosition(camera.position()), look = back.transformPosition(new Vector3f(camera.target));
        step.x = round(eye.x);
        step.y = round(eye.y);
        step.z = round(eye.z);
        step.lookX = round(look.x);
        step.lookY = round(look.y);
        step.lookZ = round(look.z);
        step.view = Math.clamp(Math.round(Math.toDegrees(camera.fov)), Cutscene.MIN_VIEW, Cutscene.MAX_VIEW);
    }

    private static float round(float value) {
        return Math.round(value * 100) / 100f;
    }

    // ---- The steps ----

    private void add(Cutscene scene, Step step) {
        if (scene.steps.size() >= Cutscene.MAX_STEPS) {
            view.message(view.tr("A scene has up to {0} steps", Cutscene.MAX_STEPS));
            return;
        }
        view.editor().change(() -> {
            scene.steps.add(step);
            sorted(scene, step);
        });
    }

    private void add(Kind kind) {
        Cutscene scene = scene();
        Step step = new Step(kind, Math.min(time, Cutscene.MAX_TIME));
        if (kind == Kind.CAMERA) {
            take(scene, step, view.camera());
            // The next one of a way, without having to move the time first.
            if (scene.steps.stream().anyMatch(other -> other.kind == Kind.CAMERA && Math.abs(other.time - step.time) < SAME)) {
                step.time = Math.min(Cutscene.MAX_TIME, (float) scene.steps.stream().filter(other -> other.kind == Kind.CAMERA).mapToDouble(other -> other.time).max().orElse(0) + AFTER);
            }
            free(false);
        } else if (kind == Kind.TEXT) {
            // Only one can be read at a time.
            for (Step other : scene.ordered()) if (other.kind == Kind.TEXT && other.time <= step.time && step.time < other.end()) step.time = Math.min(Cutscene.MAX_TIME, other.end());
        } else if (kind == Kind.FADE) {
            step.dark = track(scene).dark(step.time) < 0.5f;
        }
        add(scene, step);
        time = step.time;
    }

    /** Puts the steps in their order, and keeps one chosen. */
    private void sorted(Cutscene scene, Step step) {
        scene.sort();
        chosen = scene.steps.indexOf(step);
    }

    /** Before or after its neighbour: they change their times, or their places when they are at the same one. */
    private void swap(int way) {
        Cutscene scene = scene();
        Step step = step(scene);
        int other = chosen + way;
        if (step == null || other < 0 || other >= scene.steps.size()) return;
        view.editor().change(() -> {
            Step next = scene.steps.get(other);
            float at = step.time;
            step.time = next.time;
            next.time = at;
            scene.steps.set(other, step);
            scene.steps.set(chosen, next);
            chosen = other;
        });
        time = step.time;
    }

    private void delete() {
        Cutscene scene = scene();
        Step step = step(scene);
        if (step == null) return;
        view.editor().change(() -> scene.steps.remove(step));
        chosen = Math.min(chosen, scene.steps.size() - 1);
    }

    /** What was copied, also for the scene of another object or of another level. */
    private void paste() {
        if (view.copiedStep == null) {
            view.message(view.tr("Nothing copied yet"));
            return;
        }
        Step step = view.copiedStep.copy();
        step.time = Math.min(time, Cutscene.MAX_TIME);
        add(scene(), step);
    }

    private void copyStep() {
        Step step = step(scene());
        if (step == null) return;
        view.copiedStep = step.copy();
        view.message(view.tr("Copied. Ctrl+V puts it at the time of the line"));
    }

    // ---- Input ----

    /** Where the time line begins. Over it are the view and the panels. */
    float top() {
        return view.height() - (ROW + 6 * LANE + 3 * PAD) * view.unit();
    }

    private float left() {
        return NAMES * view.unit();
    }

    private float wide() {
        return view.width() - left() - 2 * PAD * view.unit();
    }

    private float at(float seconds) {
        return left() + seconds / span * wide();
    }

    private float seconds(float x) {
        return (x - left()) / wide() * span;
    }

    private static float tick(float seconds, float most) {
        return Math.clamp(Math.round(seconds / TICK) * TICK, 0, most);
    }

    private void go(float seconds) {
        if (!watching) copy(view.camera(), before);
        watching = true;
        time = tick(seconds, span);
    }

    /** The left button on the line itself. */
    private void hold(Drag kind, float from) {
        drag = kind;
        held = seconds(view.mouseX()) - from;
        if (kind != Drag.TIME) begun = view.editor().begin();
    }

    /** The left button on the view: it chooses the camera point that is there. */
    void press() {
        Cutscene scene = scene();
        if (scene == null || watching) return;
        Matrix4f place = scene.entity().worldMatrix();
        for (int i = 0; i < scene.steps.size(); i++) {
            Step step = scene.steps.get(i);
            if (step.kind != Kind.CAMERA) continue;
            Vector3f on = view.camera().project(place.transformPosition(new Vector3f(step.x, step.y, step.z)), view.width(), view.height());
            if (on == null || Math.hypot(on.x - view.mouseX(), on.y - view.mouseY()) > POINT * view.unit() + 3) continue;
            chosen = i;
            time = step.time;
            return;
        }
    }

    void drag() {
        Cutscene scene = drag == Drag.NONE ? null : scene();
        if (scene == null) return;
        float now = seconds(view.mouseX()) - held;
        if (drag == Drag.TIME) {
            go(now);
            return;
        }
        Step step = step(scene);
        if (step == null) return;
        if (drag == Drag.STEP) step.time = tick(now, Math.min(span, Cutscene.MAX_TIME));
        else step.seconds = Math.max(TICK, tick(now - step.time, Cutscene.MAX_SECONDS));
        if (drag == Drag.STEP) time = step.time;
        view.editor().touch();
    }

    void end() {
        Cutscene scene = scene();
        Step step = scene == null ? null : step(scene);
        if (begun != null) {
            if (step != null) sorted(scene, step);
            view.editor().end(begun);
        }
        begun = null;
        drag = Drag.NONE;
    }

    boolean dragging() {
        return begun != null;
    }

    void scroll(float amount) {
        scroll -= amount * 3 * (ROW + GAP) * view.unit();
    }

    /** Returns false for the keys that are of the editor. */
    boolean key(String key, boolean control) {
        // It went away, and the panels close before they are drawn.
        if (scene() == null) return false;
        if (playing) {
            stop();
            return true;
        }
        if (control) {
            switch (key) {
                case "key.c" -> copyStep();
                case "key.v" -> paste();
                case "key.d" -> {
                    copyStep();
                    if (step(scene()) != null) paste();
                }
                case "key.z", "key.y", "key.s" -> {
                    return false;
                }
                default -> { }
            }
            return true;
        }
        switch (key) {
            case "key.escape" -> view.closeCutscene();
            case "key.space" -> play();
            case "key.delete" -> delete();
            case "key.left" -> go(time - TICK);
            case "key.right" -> go(time + TICK);
            case "key.a", "key.d", "key.w", "key.s" -> {
                free(false);
                return false;
            }
            default -> { }
        }
        return true;
    }

    // ---- What is seen ----

    /** What the players see over the world, in the part of the screen without panels. */
    void overlay(UiPainter painter, float x, float y, float w, float h, String hint) {
        Cutscene scene = scene();
        if (scene != null && watching) overlay.draw(painter, track(scene), time, x, y, w, h, Math.max(1, Math.round(view.edge())), view::said, hint);
    }

    /** The way of the camera and what it looks at from each point, unless it is seen from there. */
    void path() {
        Cutscene scene = scene();
        if (scene == null || watching) return;
        path(view, scene, track(scene));
        CutsceneTrack track = track(scene);
        if (!track.pose(time, pose)) return;
        view.link(pose.eye, pose.look, GuiColors.WHITE);
        view.point(pose.eye, GuiColors.WHITE);
        if (step(scene) instanceof Step step && step.kind == Kind.CAMERA) view.point(scene.entity().worldMatrix().transformPosition(new Vector3f(step.x, step.y, step.z)), GuiColors.YELLOW);
    }

    static void path(EditorView view, Cutscene scene, CutsceneTrack track) {
        List<Step> points = scene.ordered().stream().filter(step -> step.kind == Kind.CAMERA).toList();
        Matrix4f place = scene.entity().worldMatrix();
        CutsceneTrack.Pose pose = new CutsceneTrack.Pose();
        Vector3f last = null;
        for (int i = 0; i < points.size(); i++) {
            Step step = points.get(i);
            Vector3f eye = place.transformPosition(new Vector3f(step.x, step.y, step.z));
            for (int part = 1; last != null && step.ease != Ease.CUT && part <= 12; part++) {
                float from = points.get(i - 1).time;
                track.pose(Math.min(from + (step.time - from) * part / 12, step.time), pose);
                view.link(last, pose.eye, GuiColors.AQUA);
                last = new Vector3f(pose.eye);
            }
            last = eye;
            view.link(eye, place.transformPosition(new Vector3f(step.lookX, step.lookY, step.lookZ)), GuiColors.alpha(GuiColors.YELLOW, 0x70));
            view.point(eye, GuiColors.AQUA);
        }
    }

    void draw(UiPainter painter, float bar, float side) {
        Cutscene scene = scene();
        if (scene == null) return;
        if (chosen >= scene.steps.size()) chosen = scene.steps.size() - 1;
        float unit = view.unit(), pad = PAD * unit, row = ROW * unit, bottom = top();
        view.panel(painter, 0, bar, side, bottom);
        view.panel(painter, view.width() - side, bar, side, bottom);
        view.panel(painter, 0, bottom, view.width(), view.height());
        steps(painter, scene, pad, bar + pad, side - 2 * pad, row, bottom);
        values(painter, scene, view.width() - side + pad, bar + pad, side - 2 * pad, row, bottom);
        line(painter, scene, pad, bottom + pad, row);
    }

    /** The list on the left, with what can be added over it. */
    private void steps(UiPainter painter, Cutscene scene, float x, float y, float w, float row, float bottom) {
        float unit = view.unit(), gap = GAP * unit, half = (w - gap) / 2;
        view.heading(painter, view.tr("Scene of {0}", scene.entity().name), x, y, w);
        y += row + gap;
        for (int i = 0; i < KINDS.length; i++) {
            Kind kind = KINDS[i];
            // The camera is what begins a scene, so it has a line of its own.
            float left = i == 0 || i % 2 == 1 ? x : x + half + gap;
            view.button(painter, "+ " + NAME[i], left, y, i == 0 ? w : half, row, false, () -> add(kind));
            if (i % 2 == 0) y += row + gap;
        }
        view.button(painter, "Earlier", x, y, half, row, false, () -> swap(-1));
        view.button(painter, "Later", x + half + gap, y, half, row, false, () -> swap(1));
        y += row + gap;
        int rows = Math.max(1, (int) ((bottom - y - gap) / row)), all = scene.steps.size() + 1;
        int first = view.scrolled(all, rows, row);
        for (int i = first; i < Math.min(all, first + rows); i++) {
            int index = i - 1;
            Step step = index < 0 ? null : scene.steps.get(index);
            view.line(painter, fit(painter, step == null ? view.tr("The scene itself") : clock(step.time) + "  " + title(step), w - 12 * unit), x, y, w, row, chosen == index, () -> choose(index));
            y += row;
        }
        view.bar(painter, x + w + PAD * unit - 6 * unit, y - Math.min(rows, all) * row, rows * row, first, rows, all);
    }

    private void choose(int index) {
        Cutscene scene = scene();
        chosen = index;
        scroll = 0;
        if (step(scene) instanceof Step step) time = step.time;
    }

    private String title(Step step) {
        String name = view.tr(NAME[step.kind.ordinal()]);
        return switch (step.kind) {
            case TEXT -> step.text.isBlank() ? name : view.said(step.text);
            case SOUND, SIGNAL -> step.text.isBlank() ? name : step.text;
            case FADE -> view.tr(step.dark ? "To black" : "From black");
            case CAMERA -> name;
        };
    }

    private static String clock(float seconds) {
        return String.format(Locale.ROOT, "%d:%04.1f", (int) (Math.round(seconds * 10) / 600), Math.round(seconds * 10) % 600 / 10f);
    }

    /** The values of the chosen step, or those of the scene. */
    private void values(UiPainter painter, Cutscene scene, float x, float top, float w, float row, float bottom) {
        float unit = view.unit(), gap = GAP * unit, start = top + row + gap, y = start - scroll;
        Step step = step(scene);
        view.heading(painter, step == null ? view.tr("The scene itself") : view.tr(NAME[step.kind.ordinal()]), x, top, w);
        List<EditorView.Property> list = step == null ? scene(scene) : step(scene, step);
        y = view.rows(painter, list, x, y, w, row, gap, start, bottom - gap);
        if (step != null && step.kind == Kind.CAMERA) {
            // How it comes from the point before.
            if (EditorView.inside(y, row, start, bottom - gap)) {
                float label = w * 0.4f;
                painter.text(view.tr("It comes"), x, y, label, row, TEXT * unit, GuiColors.GRAY, false, 0, 1);
                view.button(painter, EASES[step.ease.ordinal()], x + label, y, w - label, row, false, () -> view.editor().change(() -> step.ease = Ease.values()[(step.ease.ordinal() + 1) % EASES.length]));
            }
            y += row + gap;
            y = button(painter, "Take this view", x, y, w, row, start, bottom, () -> {
                view.editor().change(() -> take(scene, step, view.camera()));
                free(false);
            });
            y = button(painter, "See from here", x, y, w, row, start, bottom, () -> go(step.time));
        }
        // The box only shows a part of a long one.
        if (step != null && step.kind == Kind.TEXT && !step.text.isBlank()) for (String part : Skin.wrap(painter, view.said(step.text), TEXT * unit, w)) {
            if (EditorView.inside(y, row, start, bottom - gap)) painter.text(part, x, y, w, row, TEXT * unit, GuiColors.GRAY, false, 0, 1);
            y += 30 * unit;
        }
        if (step != null) y = button(painter, "Delete step", x, y, w, row, start, bottom, this::delete);
        else for (String part : Skin.wrap(painter, view.tr("It starts with any of its signals, or when a script calls it. Its other signals go out at the end, also when it is skipped"), TEXT * unit, w)) {
            if (EditorView.inside(y, row, start, bottom - gap)) painter.text(part, x, y, w, row, TEXT * unit, GuiColors.GRAY, false, 0, 1);
            y += 30 * unit;
        }
        scroll = Math.clamp(scroll, 0, Math.max(0, y + scroll - bottom + gap));
        view.offer(painter, x, w, row);
    }

    private float button(UiPainter painter, String label, float x, float y, float w, float row, float start, float bottom, Runnable action) {
        float gap = GAP * view.unit();
        if (EditorView.inside(y, row, start, bottom - gap)) view.button(painter, label, x, y, w, row, false, action);
        return y + row + gap;
    }

    private List<EditorView.Property> scene(Cutscene scene) {
        String id = "scene " + entity + "/";
        return List.of(view.signal(id + "on", "On", Signals.Way.HEARS, () -> scene.on, text -> scene.on = text), view.signal(id + "atEnd", "At end", Signals.Way.SENDS, () -> scene.atEnd, text -> scene.atEnd = text),
                new EditorView.Property(id + "once", "Once", () -> "" + scene.once, text -> {
                    scene.once = text.equals("true");
                    return true;
                }, -1));
    }

    private List<EditorView.Property> step(Cutscene scene, Step step) {
        String id = "scene " + entity + "/" + chosen + "/";
        List<EditorView.Property> list = new ArrayList<>();
        list.add(EditorView.number(id + "time", "Time", () -> step.time, v -> {
            step.time = Math.clamp(v, 0, Cutscene.MAX_TIME);
            sorted(scene, step);
            time = step.time;
        }, 0.5f));
        switch (step.kind) {
            case CAMERA -> {
                list.add(far(id + "x", "Position X", () -> step.x, v -> step.x = v));
                list.add(far(id + "y", "Position Y", () -> step.y, v -> step.y = v));
                list.add(far(id + "z", "Position Z", () -> step.z, v -> step.z = v));
                list.add(far(id + "lookX", "Looks at X", () -> step.lookX, v -> step.lookX = v));
                list.add(far(id + "lookY", "Looks at Y", () -> step.lookY, v -> step.lookY = v));
                list.add(far(id + "lookZ", "Looks at Z", () -> step.lookZ, v -> step.lookZ = v));
                list.add(EditorView.number(id + "view", "Field of view", () -> step.view, v -> step.view = Math.clamp(v, Cutscene.MIN_VIEW, Cutscene.MAX_VIEW), 5));
            }
            case TEXT -> {
                list.add(EditorView.text(id + "text", "Text", () -> step.text, text -> step.text = cut(text, Cutscene.MAX_TEXT)));
                list.add(EditorView.text(id + "who", "Said by", () -> step.who, text -> step.who = cut(text, Cutscene.MAX_NAME)));
                list.add(new EditorView.Property(id + "picture", "Picture", () -> step.picture, text -> {
                    step.picture = cut(text, Cutscene.MAX_PICTURE);
                    return true;
                }, 0, view.choices(scene, "picture")));
                list.add(lasts(id, step));
            }
            case FADE -> {
                list.add(new EditorView.Property(id + "dark", "To black", () -> "" + step.dark, text -> {
                    step.dark = text.equals("true");
                    return true;
                }, -1));
                list.add(lasts(id, step));
            }
            case SOUND -> list.add(new EditorView.Property(id + "sound", "Sound", () -> step.text, text -> {
                step.text = cut(text, Cutscene.MAX_TEXT);
                return true;
            }, 0, view.choices(scene, "sound")));
            case SIGNAL -> list.add(view.signal(id + "signal", "Signal", Signals.Way.SENDS, () -> step.text, text -> step.text = cut(text, Cutscene.MAX_TEXT)));
        }
        return list;
    }

    private static EditorView.Property far(String key, String label, java.util.function.Supplier<Float> get, java.util.function.Consumer<Float> set) {
        return EditorView.number(key, label, get, v -> set.accept(Math.clamp(v, -Cutscene.FAR, Cutscene.FAR)), 0.5f);
    }

    private static EditorView.Property lasts(String id, Step step) {
        return EditorView.number(id + "seconds", "Seconds", () -> step.seconds, v -> step.seconds = Math.clamp(v, 0, Cutscene.MAX_SECONDS), 0.5f);
    }

    static String cut(String text, int most) {
        return text.codePointCount(0, text.length()) <= most && text.length() <= most ? text : text.substring(0, Character.isLowSurrogate(text.charAt(most)) ? most - 1 : most);
    }

    /** The beginning of a text that is too long. In a list, many of them that come and go cannot be read. */
    private String fit(UiPainter painter, String text, float width) {
        float size = TEXT * view.unit();
        if (painter.textWidth(text, size, false) <= width) return text;
        int end = text.length();
        while (end > 1 && painter.textWidth(text.substring(0, end) + "\u2026", size, false) > width) end = text.offsetByCodePoints(end, -1);
        return text.substring(0, end).stripTrailing() + "\u2026";
    }

    /** One line for each kind, under a ruler with the time. */
    private void line(UiPainter painter, Cutscene scene, float x, float y, float row) {
        float unit = view.unit(), lane = LANE * unit, length = track(scene).length(), names = left() - 2 * x, size = TEXT * unit;
        if (drag == Drag.NONE) span = Math.min(Cutscene.MAX_TIME + Cutscene.MAX_SECONDS, Math.max(SHORTEST, length * 1.15f + 1));
        float button = 240 * unit;
        view.button(painter, "Play scene", x, y, button, row, false, this::play);
        view.button(painter, watching ? "Look around" : "Look through", x + button + x, y, button, row, watching, () -> {
            if (watching) free(true);
            else go(time);
        });
        view.button(painter, "Done", view.width() - x - button, y, button, row, false, view::closeCutscene);
        boolean told = view.told();
        float free = view.width() - 3 * button - 5 * x;
        // The keys only when they fit: they are in the guide too.
        String hint = told ? view.message() : view.tr("Space: play   Drag the time or a step   Ctrl+C and Ctrl+V: copy   Del: delete   Esc: done");
        List<String> lines = Skin.wrap(painter, hint, size, free);
        painter.text(lines.getFirst() + (lines.size() > 1 ? "\u2026" : ""), x * 3 + 2 * button, y, free, row, size, told ? GuiColors.YELLOW : GuiColors.GRAY, false, 1, 1);
        y += row + PAD * unit;
        float edge = view.edge(), right = at(span);
        painter.text(clock(time) + " / " + clock(length), x, y, names + x, lane, size, GuiColors.WHITE, false, 0, 1);
        float each = every(wide() / span, 90 * unit);
        for (int i = 0; i * each <= span; i++) {
            float mark = at(i * each);
            painter.rect(mark, y + lane * 0.7f, edge, lane * 5.3f, 0, GuiColors.alpha(GuiColors.GRAY, 0x40));
            if (i > 0 && mark + 60 * unit < right) painter.text(each < 1 ? String.format(Locale.ROOT, "%.1f", i * each) : "" + Math.round(i * each), mark + 2 * edge, y, 80 * unit, lane, size, GuiColors.GRAY, false, 0, 1);
        }
        view.quiet("Time line", left(), y, right - left(), lane, () -> {
            hold(Drag.TIME, seconds(view.mouseX()));
            go(seconds(view.mouseX()));
        });
        y += lane;
        for (int kind = 0; kind < KINDS.length; kind++) {
            float top = y + kind * lane;
            painter.text(view.tr(NAME[kind]), x, top, names, lane, size, GuiColors.GRAY, false, 0, 1);
            painter.rect(left(), top + lane - edge / 3, right - left(), Math.max(1, edge / 3), 0, GuiColors.alpha(GuiColors.GRAY, 0x40));
            for (int i = 0; i < scene.steps.size(); i++) if (scene.steps.get(i).kind == KINDS[kind]) block(painter, scene, i, top, lane, right);
        }
        float now = at(Math.min(time, span));
        painter.rect(now - edge / 2, y - lane, edge, lane * 6, 0, GuiColors.WHITE);
    }

    /** How many seconds there are between the marks, so that their numbers fit. */
    private static float every(float second, float least) {
        for (float each : new float[] {0.5f, 1, 2, 5, 10, 20, 30, 60}) if (each * second >= least) return each;
        return 120;
    }

    private void block(UiPainter painter, Cutscene scene, int index, float top, float lane, float right) {
        Step step = scene.steps.get(index);
        float unit = view.unit(), edge = view.edge(), least = 2 * EDGE * unit, x = at(step.time);
        boolean lasts = step.end() > step.time || step.kind == Kind.TEXT || step.kind == Kind.FADE;
        // A moment is a mark in its middle, and the others go from one time to the other.
        float w = lasts ? Math.max(least, at(step.end()) - x) : least, from = lasts ? x : x - least / 2;
        w = Math.min(w, right - from);
        if (w <= 0) return;
        String label = "Step " + (index + 1);
        Skin.framed(painter, from, top + edge / 2, w, lane - edge, edge, index == chosen || view.pointed(from, top, w, lane) ? GuiColors.WHITE : GuiColors.BLACK, COLORS[step.kind.ordinal()]);
        if (w > 60 * unit) painter.text(fit(painter, title(step), w - 4 * edge), from + 2 * edge, top, w - 4 * edge, lane, TEXT * unit, GuiColors.WHITE, false, 0, 1);
        view.quiet(label, from, top, w, lane, () -> {
            choose(index);
            hold(Drag.STEP, step.time);
        });
        if (lasts && w >= least) view.quiet(label + " end", from + w - EDGE * unit * 0.8f, top, EDGE * unit * 1.6f, lane, () -> {
            choose(index);
            hold(Drag.END, step.end());
        });
    }
}
