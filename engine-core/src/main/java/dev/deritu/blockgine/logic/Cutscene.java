package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.scene.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A scene that everybody watches: where the camera goes, what is said, when it is dark, and the sounds and signals of each moment. The
 * server decides when it runs, see {@link LevelLogic}, and {@link CutsceneTrack} says what is seen at a time.
 */
public final class Cutscene extends Component implements SignalUser {
    /** More of them in one level, or of steps in one of them, are refused. */
    public static final int MAX = 64, MAX_STEPS = 100;
    /** The latest that something may begin, and how long one step may last. */
    public static final float MAX_TIME = 300, MAX_SECONDS = 60;
    public static final int MAX_TEXT = 200, MAX_NAME = 40, MAX_PICTURE = 100;
    /** Of the view, in degrees from the top to the bottom. */
    public static final float MIN_VIEW = 10, MAX_VIEW = 100;
    /** Farther from its object there is no level. */
    public static final float FAR = 10_000;

    public enum Kind { CAMERA, TEXT, FADE, SOUND, SIGNAL }

    /** How the camera comes to a point from the one before. */
    public enum Ease {
        /** At the same speed, and through the point without a stop. */
        EVEN,
        /** Slowly at the beginning and at the end. */
        SMOOTH,
        /** Slowly at the beginning. */
        START,
        /** Slowly at the end. */
        END,
        /** It does not come: it is there at once. */
        CUT;

        float at(float t) {
            return switch (this) {
                case EVEN -> t;
                case SMOOTH -> t * t * (3 - 2 * t);
                case START -> t * t;
                case END -> t * (2 - t);
                case CUT -> 0;
            };
        }
    }

    /** Something that happens at a time. Each kind only uses some of the fields. */
    public static final class Step {
        public Kind kind = Kind.CAMERA;
        /** Seconds from the beginning. The camera is at its point then, and the others begin. */
        public float time;
        /** How long a text is there, or how long it takes to be dark or to see again. */
        public float seconds;
        /** Where the camera is and the point that it looks at, from the object of the scene and turned with it. */
        public float x, y, z, lookX, lookY, lookZ;
        /** How much the camera sees, in degrees from the top to the bottom. */
        public float view = 35;
        public Ease ease = Ease.SMOOTH;
        /** What is said, the name of the sound, or the signals. */
        public String text = "";
        /** Who says it, and the item or the picture beside the words. */
        public String who = "", picture = "";
        /** Whether it becomes dark, or it can be seen again. */
        public boolean dark = true;

        public Step() {}

        public Step(Kind kind, float time) {
            this.kind = kind;
            this.time = time;
            if (kind == Kind.TEXT) seconds = 4;
            if (kind == Kind.FADE) seconds = 1;
        }

        public Step copy() {
            Step copy = new Step(kind, time);
            copy.seconds = seconds;
            copy.x = x;
            copy.y = y;
            copy.z = z;
            copy.lookX = lookX;
            copy.lookY = lookY;
            copy.lookZ = lookZ;
            copy.view = view;
            copy.ease = ease;
            copy.text = text;
            copy.who = who;
            copy.picture = picture;
            copy.dark = dark;
            return copy;
        }

        /** When it is over. */
        public float end() {
            return kind == Kind.TEXT || kind == Kind.FADE ? time + seconds : time;
        }
    }

    /** The signals that start it. Without them only a script does. */
    public String on = LevelLogic.START;
    /** The signals that go out when it ends, also when the players skip it. */
    public String atEnd = "";
    /** Whether the players only see it one time. After that only its signals go out. */
    public boolean once = true;
    public List<Step> steps = new ArrayList<>();

    /** The steps in the order in which they happen. Those of the same time keep theirs. */
    public List<Step> ordered() {
        return steps.stream().sorted((a, b) -> Float.compare(a.time, b.time)).toList();
    }

    /** The first ones begin first. */
    public void sort() {
        steps = new ArrayList<>(ordered());
    }

    /** Every signal of its steps, in the order in which they go out. */
    List<Step> signals() {
        return ordered().stream().filter(step -> step.kind == Kind.SIGNAL).toList();
    }

    /** Brings what came from a file to what is possible. Throws IllegalArgumentException when it is too much, or not a number. */
    public void check(String owner) {
        if (steps == null) steps = new ArrayList<>();
        if (steps.size() > MAX_STEPS) throw new IllegalArgumentException(owner + " has more than " + MAX_STEPS + " steps");
        steps = new ArrayList<>(steps.stream().filter(Objects::nonNull).toList());
        for (Step step : steps) {
            if (step.kind == null) throw new IllegalArgumentException(owner + " has a step of no known kind");
            if (step.ease == null) step.ease = Ease.SMOOTH;
            step.time = within(step.time, 0, MAX_TIME, owner);
            step.seconds = within(step.seconds, 0, MAX_SECONDS, owner);
            step.x = within(step.x, -FAR, FAR, owner);
            step.y = within(step.y, -FAR, FAR, owner);
            step.z = within(step.z, -FAR, FAR, owner);
            step.lookX = within(step.lookX, -FAR, FAR, owner);
            step.lookY = within(step.lookY, -FAR, FAR, owner);
            step.lookZ = within(step.lookZ, -FAR, FAR, owner);
            step.view = within(step.view, MIN_VIEW, MAX_VIEW, owner);
            step.text = shorter(step.text, MAX_TEXT);
            step.who = shorter(step.who, MAX_NAME);
            step.picture = shorter(step.picture, MAX_PICTURE);
        }
    }

    private static float within(float value, float least, float most, String owner) {
        if (!Float.isFinite(value)) throw new IllegalArgumentException(owner + " has a step with a number that is not one");
        return Math.clamp(value, least, most);
    }

    static String shorter(String text, int most) {
        return text == null ? "" : text.length() <= most ? text : text.substring(0, text.offsetByCodePoints(0, text.codePointCount(0, most) - (Character.isSurrogatePair(text.charAt(most - 1), text.charAt(most)) ? 1 : 0)));
    }

    @Override
    public List<String> sends() {
        List<String> names = new ArrayList<>();
        for (Step step : signals()) names.addAll(SignalUser.names(step.text));
        names.addAll(SignalUser.names(atEnd));
        return names;
    }

    @Override
    public List<String> hears() {
        return SignalUser.names(on);
    }

    @Override
    public void rename(Map<String, String> names) {
        on = SignalUser.renamed(on, names);
        atEnd = SignalUser.renamed(atEnd, names);
        for (Step step : steps) if (step.kind == Kind.SIGNAL) step.text = SignalUser.renamed(step.text, names);
    }
}
