package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.render.Camera;
import java.util.List;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** What is seen of a {@link Cutscene} at each time. It never changes, so the editor makes another one after a change. */
public final class CutsceneTrack {
    /** Letters that appear in one second, as if somebody said them. */
    public static final float TYPED = 30;
    /** The camera cannot look straight up or down, because it would not know where its upper side is. */
    private static final float STEEPEST = 1.5f;

    /** Where the camera is, what it looks at, and how much it sees in radians. */
    public static final class Pose {
        public final Vector3f eye = new Vector3f(), look = new Vector3f();
        public float view;

        /** Puts a camera there. */
        public void set(Camera camera) {
            float x = eye.x - look.x, y = eye.y - look.y, z = eye.z - look.z, far = (float) Math.sqrt(x * x + y * y + z * z);
            camera.fov = view;
            if (far < 0.05f) {
                // It looks at itself. It keeps its direction, or it would jump.
                camera.distance = 0.05f;
                Vector3f back = camera.position().sub(camera.target);
                camera.target.set(eye).sub(back);
                return;
            }
            if (x * x + z * z > 1e-6f) camera.yaw = (float) Math.atan2(x, z);
            camera.pitch = Math.clamp((float) Math.asin(Math.clamp(y / far, -1, 1)), -STEEPEST, STEEPEST);
            camera.distance = far;
            // From the eye, because the pitch may not be the one that was asked for.
            Vector3f back = camera.position().sub(camera.target);
            camera.target.set(eye).sub(back);
        }
    }

    /** One point, with its speed there for each of the seven numbers: the eye, what it looks at, and the view. */
    private record Point(float time, Cutscene.Ease ease, float[] at, float[] speed) {}

    private static final int NUMBERS = 7;

    private final Point[] points;
    private final List<Cutscene.Step> texts, fades, sounds;
    private final float length;

    public CutsceneTrack(Cutscene scene) {
        this(scene, scene.entity() == null ? new Matrix4f() : scene.entity().worldMatrix());
    }

    CutsceneTrack(Cutscene scene, Matrix4f place) {
        List<Cutscene.Step> steps = scene.ordered(), cameras = of(steps, Cutscene.Kind.CAMERA);
        points = new Point[cameras.size()];
        for (int i = 0; i < points.length; i++) {
            Cutscene.Step step = cameras.get(i);
            Vector3f eye = place.transformPosition(new Vector3f(step.x, step.y, step.z)), look = place.transformPosition(new Vector3f(step.lookX, step.lookY, step.lookZ));
            points[i] = new Point(step.time, step.ease, new float[] {eye.x, eye.y, eye.z, look.x, look.y, look.z, (float) Math.toRadians(step.view)}, new float[NUMBERS]);
        }
        for (int i = 0; i < points.length; i++) {
            for (int from = 0; from < NUMBERS; from += 3) speed(i, from, Math.min(NUMBERS, from + 3));
        }
        texts = of(steps, Cutscene.Kind.TEXT);
        fades = of(steps, Cutscene.Kind.FADE);
        sounds = of(steps, Cutscene.Kind.SOUND);
        float end = 0;
        for (Cutscene.Step step : steps) end = Math.max(end, step.end());
        length = end;
    }

    private static List<Cutscene.Step> of(List<Cutscene.Step> steps, Cutscene.Kind kind) {
        return steps.stream().filter(step -> step.kind == kind).toList();
    }

    /** The speed at a point is the one between its neighbours, so the way has no corners. Before and after a stop it is none, or the camera would swing over it. */
    private void speed(int i, int from, int to) {
        Point here = points[i];
        Point before = i == 0 || here.ease == Cutscene.Ease.CUT ? here : points[i - 1], after = i + 1 == points.length || points[i + 1].ease == Cutscene.Ease.CUT ? here : points[i + 1];
        float seconds = after.time - before.time;
        if (seconds < 1e-3f || before != here && same(before, here, from, to) || after != here && same(here, after, from, to)) return;
        for (int n = from; n < to; n++) here.speed[n] = (after.at[n] - before.at[n]) / seconds;
    }

    private static boolean same(Point a, Point b, int from, int to) {
        for (int n = from; n < to; n++) if (Math.abs(a.at[n] - b.at[n]) > 1e-4f) return false;
        return true;
    }

    /** Seconds until all of it is over. */
    public float length() {
        return length;
    }

    /** False when the scene does not move the camera, and then the one of the game goes on. */
    public boolean pose(float time, Pose out) {
        if (points.length == 0) return false;
        int next = 0;
        while (next < points.length && points[next].time <= time) next++;
        Point a = points[Math.max(0, next - 1)], b = points[Math.min(points.length - 1, next)];
        float[] now = NOW.get();
        if (a == b || next == 0 || b.ease == Cutscene.Ease.CUT) {
            System.arraycopy(next == 0 ? b.at : a.at, 0, now, 0, NUMBERS);
        } else {
            float seconds = b.time - a.time, t = b.ease.at(Math.clamp((time - a.time) / seconds, 0, 1)), t2 = t * t, t3 = t2 * t;
            for (int n = 0; n < NUMBERS; n++) {
                now[n] = (2 * t3 - 3 * t2 + 1) * a.at[n] + (t3 - 2 * t2 + t) * seconds * a.speed[n] + (3 * t2 - 2 * t3) * b.at[n] + (t3 - t2) * seconds * b.speed[n];
            }
        }
        out.eye.set(now[0], now[1], now[2]);
        out.look.set(now[3], now[4], now[5]);
        out.view = Math.clamp(now[6], (float) Math.toRadians(Cutscene.MIN_VIEW), (float) Math.toRadians(Cutscene.MAX_VIEW));
        return true;
    }

    /** It is asked for in every frame, so it does not make another one each time. */
    private static final ThreadLocal<float[]> NOW = ThreadLocal.withInitial(() -> new float[NUMBERS]);

    /** How dark it is, from 0 to 1. */
    public float dark(float time) {
        float dark = 0;
        for (Cutscene.Step fade : fades) {
            if (fade.time > time) break;
            float goal = fade.dark ? 1 : 0;
            dark += (goal - dark) * (fade.seconds <= 0 ? 1 : Math.min(1, (time - fade.time) / fade.seconds));
        }
        return dark;
    }

    /** What is said at a time, or null. The last one that began wins. */
    public Cutscene.Step text(float time) {
        Cutscene.Step now = null;
        for (Cutscene.Step text : texts) {
            if (text.time > time) break;
            if (time < text.end()) now = text;
        }
        return now;
    }

    /** How many letters of a text can be read. */
    public static int typed(Cutscene.Step text, float time) {
        return Math.max(0, (int) ((time - text.time) * TYPED));
    }

    /** The sounds that begin after a time and until another one. */
    public List<Cutscene.Step> sounds(float after, float until) {
        for (Cutscene.Step sound : sounds) {
            if (sound.time > after && sound.time <= until) return sounds.stream().filter(step -> step.time > after && step.time <= until).toList();
        }
        return List.of();
    }
}
