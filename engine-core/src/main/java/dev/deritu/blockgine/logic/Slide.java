package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.PhysicsWorld;
import java.util.ArrayList;
import java.util.List;
import org.joml.Vector3f;

/**
 * A way that a script gave a part, on top of that of its mover: metres, or in x how many radians. The match has one of each for every part. A guest reads them
 * in the state of the part, see {@link #write}, and goes on with them as the match does.
 */
final class Slide {
    /** The most that wait to begin at once, and the longest text of a part. Whatever is over that is not said, and the guest guesses. */
    static final int MOST = 3, LETTERS = 400;
    /** As far as a script may take something, in metres or radians, with some to spare, and the most seconds. */
    private static final float FAR = 20_000, LONGEST = 3600;
    /** Metres or radians that something may be off its way, for the rounding. */
    private static final float ROUND = 2e-3f;

    /** One that begins later, in that tick. */
    record Next(int tick, Vector3f to, float seconds) {}

    final Vector3f from = new Vector3f(), to = new Vector3f();
    float seconds = 1, progress = 1;
    /** Whether the guests hear of the one that is on. */
    boolean told;
    final List<Next> next = new ArrayList<>();

    Vector3f now() {
        return from.lerp(to, MovingPart.smooth(progress), new Vector3f());
    }

    void start(Vector3f goal, float time) {
        from.set(now());
        to.set(goal);
        seconds = Math.max(0.05f, time);
        progress = 0;
    }

    /** Begins with what waited for this tick. */
    boolean begin(int tick) {
        boolean began = false;
        while (!next.isEmpty() && next.getFirst().tick <= tick) {
            Next now = next.removeFirst();
            start(now.to, now.seconds);
            told = began = true;
        }
        return began;
    }

    /** One tick of {@code this}, which is {@code shift} or {@code spin} of a part whose mover has it at {@code way} and {@code turned}, in steps as small as those of a mover. */
    void go(MovingPart part, PhysicsWorld world, Slide shift, Slide spin, Vector3f way, float turned, float time, Iterable<Body> others) {
        if (progress == 1) return;
        float length = from.distance(to) * (this == spin ? part.reach() : 1);
        float step = Math.min(time / seconds, MovingPart.MAX_STEPS * 0.4f / 1.5f / Math.max(1, length));
        int parts = MovingPart.steps(length * step);
        for (int i = 0; i < parts && progress != 1; i++) {
            float before = progress;
            progress = Math.min(1, before + step / parts);
            if (part.move(world, shift.now().add(way), turned + spin.now().x, others)) continue;
            progress = before;
            return;
        }
    }

    void set(Slide other) {
        from.set(other.from);
        to.set(other.to);
        seconds = other.seconds;
        progress = other.progress;
        told = other.told;
        next.clear();
        next.addAll(other.next);
    }

    // ---- For the guests ----

    /** Something of it is worth saying. */
    boolean speaks() {
        return told && progress < 1 || !next.isEmpty();
    }

    /** It goes on in a way that nobody is told of. */
    boolean secret() {
        return !told && progress < 1;
    }

    /**
     * Nothing in it changes until one begins or ends, so it only travels then: where this one goes from and to, in how many seconds, and the same for those that
     * wait, with the ticks from one to the next. How far it is follows from where the part is, and the ticks until the first one begins go apart.
     */
    void write(StringBuilder out, char name) {
        if (!speaks()) return;
        out.append(' ').append(name);
        write(out, from);
        write(out, to);
        out.append(' ').append(seconds).append(' ').append(next.size());
        for (int i = 0; i < next.size(); i++) {
            Next one = next.get(i);
            out.append(' ').append(one.tick - next.getFirst().tick);
            write(out, one.to);
            out.append(' ').append(one.seconds);
        }
    }

    private static void write(StringBuilder out, Vector3f at) {
        out.append(' ').append(at.x).append(' ').append(at.y).append(' ').append(at.z);
    }

    /** Reads it from {@code words[at]}, after its name, and returns where it ends, or throws if it is not one. The first that waits begins in the tick 0. */
    int read(String[] words, int at) {
        from.set(number(words[at++], FAR), number(words[at++], FAR), number(words[at++], FAR));
        to.set(number(words[at++], FAR), number(words[at++], FAR), number(words[at++], FAR));
        seconds = time(words[at++]);
        progress = 1;
        told = true;
        next.clear();
        int count = Integer.parseInt(words[at++]), before = 0;
        if (count < 0 || count > MOST) throw new IllegalArgumentException("Too many");
        for (int i = 0; i < count; i++) {
            int tick = Integer.parseInt(words[at++]);
            if (tick < before || tick > 2 * MovingPart.MOST_CHANGE) throw new IllegalArgumentException("Too late");
            before = tick;
            Vector3f goal = new Vector3f(number(words[at++], FAR), number(words[at++], FAR), number(words[at++], FAR));
            next.add(new Next(tick, goal, time(words[at++])));
        }
        return at;
    }

    private static float number(String word, float most) {
        float value = Float.parseFloat(word);
        if (!(Math.abs(value) <= most)) throw new IllegalArgumentException("Out of range");
        return value;
    }

    private static float time(String word) {
        float value = number(word, LONGEST);
        if (value < 0.05f) throw new IllegalArgumentException("Too fast");
        return value;
    }

    /** Works out how far it is when it has the part at {@code x}, {@code y} and {@code z}. False if that is not on its way. */
    boolean find(float x, float y, float z) {
        float dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z, length = dx * dx + dy * dy + dz * dz;
        progress = length < 1e-8f ? 1 : MovingPart.rough(((x - from.x) * dx + (y - from.y) * dy + (z - from.z) * dz) / (double) length);
        float gone = MovingPart.smooth(progress);
        return Math.abs(from.x + dx * gone - x) < ROUND && Math.abs(from.y + dy * gone - y) < ROUND && Math.abs(from.z + dz * gone - z) < ROUND;
    }
}
