package dev.deritu.crystaldepths;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntConsumer;

/** What is chosen in a window without a mouse. It is known by its name, because the places change from one frame to the next. */
final class Focus {
    /**
     * Something that can be chosen, in pixels of the screen. {@code press} is null for what a click in its middle does. {@code slide} moves its
     * value one step, or is null. {@code show} brings one of a long list into view, or is null for what is always there, and {@code far} is out of
     * sight now.
     */
    record Spot(String name, float x, float y, float width, float height, Runnable press, IntConsumer slide, Runnable show, boolean far) {
        float middleX() {
            return x + width / 2;
        }

        float middleY() {
            return y + height / 2;
        }
    }

    private Spot last;
    /** The names that were there the last time, to know whether it is still the same window. */
    private Set<String> around = Set.of();
    /** Whether the arrows change the value of a slider, as in Minecraft after Enter. */
    boolean grabbed;

    void clear() {
        last = null;
        grabbed = false;
    }

    boolean on() {
        return last != null;
    }

    /** The last one that was chosen, where it was. */
    Spot last() {
        return last;
    }

    /** Finds the chosen one again. When it went away it is the nearest one in the same window, and in another window it is null. */
    Spot find(List<Spot> spots) {
        if (last == null) return null;
        Spot now = null, near = null;
        boolean same = false;
        for (Spot spot : spots) {
            if (spot.name.equals(last.name)) now = spot;
            same |= around.contains(spot.name);
            if (!spot.far && (near == null || far(spot, last) < far(near, last))) near = spot;
        }
        if (now == null) {
            grabbed = false;
            now = same ? near : null;
        }
        choose(now, spots);
        return now;
    }

    private static float far(Spot a, Spot b) {
        return Math.abs(a.middleX() - b.middleX()) + Math.abs(a.middleY() - b.middleY());
    }

    void choose(Spot spot, List<Spot> spots) {
        last = spot;
        if (spot == null) grabbed = false;
        if (around.size() != spots.size() || spot != null && !around.contains(spot.name)) {
            around = new HashSet<>();
            for (Spot each : spots) around.add(each.name);
        }
    }

    /** The next one to a side, or null. One of a long list may go to those of the list that are out of sight. */
    static Spot beside(Spot from, List<Spot> spots, int dx, int dy) {
        Spot best = null;
        float least = Float.POSITIVE_INFINITY;
        for (Spot to : spots) {
            if (to.name.equals(from.name) || to.far && from.show == null) continue;
            float along = dx != 0 ? (to.middleX() - from.middleX()) * dx : (to.middleY() - from.middleY()) * dy;
            // Whatever is mostly at the same height is not above it nor under it.
            float touch = dx != 0 ? Math.min(from.width, to.width) / 2 : Math.min(from.height, to.height) / 2;
            if (along < Math.max(1, touch)) continue;
            // First what is straight ahead, even a little further.
            float aside = dx != 0 ? gap(from.y, from.height, to.y, to.height) : gap(from.x, from.width, to.x, to.width);
            float middle = Math.abs(dx != 0 ? to.middleY() - from.middleY() : to.middleX() - from.middleX());
            float away = along + aside * 4 + middle * 0.3f;
            if (away >= least) continue;
            least = away;
            best = to;
        }
        return best;
    }

    /** How far two pieces of a line are from each other, or 0 when they touch. */
    private static float gap(float a, float long1, float b, float long2) {
        return Math.max(0, Math.max(a, b) - Math.min(a + long1, b + long2));
    }

    /** The next one in the order of the window, and after the last one the first. */
    static Spot next(Spot from, List<Spot> spots, int step) {
        if (spots.isEmpty()) return null;
        int at = -1;
        for (int i = 0; i < spots.size(); i++) if (from != null && spots.get(i).name.equals(from.name)) at = i;
        return spots.get(at < 0 ? step > 0 ? 0 : spots.size() - 1 : Math.floorMod(at + step, spots.size()));
    }
}
