package dev.deritu.crystaldepths;

import dev.deritu.blockgine.logic.PushedBox;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import org.joml.Vector3f;

/** How the bot takes a box to a button: along straight lines, each one pushed from behind, on one floor. */
final class Haul {
    private static final float CELL = 0.5f;
    /** Places that it looks at, and what turning costs next to one more step. */
    private static final int MOST = 6000, TURN = 6;
    private static final int[][] SIDES = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};

    /** A straight way of the box: to a place, pushed to one side. */
    private record Line(Vector3f to, int side) {}

    private record State(int x, int z, int side) {}

    private record Step(State state, float y, int cost) {}

    final PushedBox box;
    private final Box button;
    private final PhysicsWorld world;
    private List<Line> lines = List.of();
    /** Whether the bot is behind the box and goes on. */
    private boolean pushing;

    Haul(PushedBox box, Box button, PhysicsWorld world) {
        this.box = box;
        this.button = button;
        this.world = world;
        plan();
    }

    boolean possible() {
        return !lines.isEmpty();
    }

    /** Whether the box is on the button. */
    boolean done() {
        return button.overlaps(box.crate.body.box());
    }

    private float half() {
        return box.crate.body.width / 2;
    }

    /** Where to stand to push from a place to a side. */
    private Vector3f behind(Vector3f at, int side) {
        float back = half() + PlayerMotion.body().width / 2 + 0.1f;
        return new Vector3f(at.x - SIDES[side][0] * back, at.y, at.z - SIDES[side][1] * back);
    }

    private boolean stands(Vector3f at) {
        Body body = PlayerMotion.body();
        body.position.set(at.x, at.y + 0.05f, at.z);
        return world.free(body.box()) && !world.free(body.box().move(0, -0.3f, 0));
    }

    private void plan() {
        lines = List.of();
        pushing = false;
        // Where it is now there will be nothing once it has moved.
        box.crate.solid(false);
        try {
            look();
        } finally {
            box.crate.solid(true);
        }
    }

    private void look() {
        Vector3f start = new Vector3f(box.crate.body.position);
        Map<State, State> from = new HashMap<>();
        Map<State, Integer> costs = new HashMap<>();
        PriorityQueue<Step> open = new PriorityQueue<>(Comparator.comparingInt(Step::cost));
        for (int side = 0; side < 4; side++) open.add(new Step(new State(0, 0, side), start.y, 0));
        while (!open.isEmpty() && costs.size() < MOST) {
            Step step = open.remove();
            State state = step.state;
            if (costs.containsKey(state)) continue;
            costs.put(state, step.cost);
            Vector3f at = place(start, state, step.y);
            float half = half();
            if (new Box(at.x - half, at.y, at.z - half, at.x + half, at.y + box.crate.body.height, at.z + half).overlaps(new Box(button.minX() + 0.1f, button.minY(), button.minZ() + 0.1f, button.maxX() - 0.1f, button.maxY(), button.maxZ() - 0.1f))) {
                List<Line> found = new ArrayList<>();
                for (State s = state; s != null; s = from.get(s)) {
                    if (s.x == 0 && s.z == 0) break;
                    if (found.isEmpty() || found.getFirst().side != s.side) found.addFirst(new Line(place(start, s, step.y), s.side));
                }
                lines = found;
                return;
            }
            for (int side = 0; side < 4; side++) {
                State next = new State(state.x + SIDES[side][0], state.z + SIDES[side][1], side);
                Vector3f to = place(start, next, step.y);
                if (costs.containsKey(next) || !stands(behind(at, side)) || !world.vacant(box.crate, to)) continue;
                // Somewhere with a floor, which may be a little lower.
                if (world.vacant(box.crate, new Vector3f(to).sub(0, 0.3f, 0))) continue;
                if (from.putIfAbsent(next, state) != null) continue;
                open.add(new Step(next, step.y, step.cost + 1 + (side == state.side ? 0 : TURN)));
            }
        }
    }

    private static Vector3f place(Vector3f start, State state, float y) {
        return new Vector3f(start.x + state.x * CELL, y, start.z + state.z * CELL);
    }

    /** Where to go now, or null when there is nothing left to do or no way. {@link #pushing} says whether it is in a straight line. */
    Vector3f next(Vector3f here) {
        Vector3f at = box.crate.body.position;
        while (!lines.isEmpty() && left(at, lines.getFirst()) < 0.06f) {
            lines = lines.subList(1, lines.size());
            pushing = false;
        }
        if (lines.isEmpty()) return null;
        Line line = lines.getFirst();
        // Somebody else moved it.
        float aside = line.side % 2 == 0 ? Math.abs(at.z - line.to.z) : Math.abs(at.x - line.to.x);
        if (aside > 0.2f) {
            plan();
            if (lines.isEmpty()) return null;
            line = lines.getFirst();
        }
        Vector3f behind = behind(at, line.side);
        float dx = here.x - behind.x, dz = here.z - behind.z;
        float along = dx * SIDES[line.side][0] + dz * SIDES[line.side][1], off = Math.abs(dx * SIDES[line.side][1]) + Math.abs(dz * SIDES[line.side][0]);
        if (off > (pushing ? 0.4f : 0.2f) || along < (pushing ? -0.8f : -0.25f) || along > 0.3f) {
            pushing = false;
            return behind;
        }
        pushing = true;
        return new Vector3f(here).add(SIDES[line.side][0], 0, SIDES[line.side][1]);
    }

    private static float left(Vector3f at, Line line) {
        return (line.to.x - at.x) * SIDES[line.side][0] + (line.to.z - at.z) * SIDES[line.side][1];
    }

    boolean pushing() {
        return pushing;
    }
}
