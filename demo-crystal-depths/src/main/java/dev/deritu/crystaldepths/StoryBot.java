package dev.deritu.crystaldepths;

import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Plays The Drowned Bell for whoever wants to see it whole: the tests and {@code -Pstory} of the self test. {@link DepthsBot} fights, walks and talks.
 * It neither dives far nor waits for a raft, so this takes its hands at the places of each level where a person has to. After moving anything in
 * {@link DrownedBell}, {@link #script} is where the coordinates are.
 */
final class StoryBot {
    /** Something to do by hand once {@code ready} says so. {@code act} runs in each tick until it is true. */
    private record Task(String name, BooleanSupplier ready, BooleanSupplier act) {}

    /** Seconds to get to a bell with an enemy behind. */
    private static final int HURRY = 9;

    private final Supplier<Scene> level;
    /** The signals that went out, in their order. */
    private final Supplier<List<String>> gone;
    private final Map<String, Integer> when = new HashMap<>();
    private final Deque<Task> tasks = new ArrayDeque<>();
    private GameClient client;
    private DepthsBot bot;
    /** What is done in the middle of a fight. */
    private final Deque<Task> urgent = new ArrayDeque<>();
    private boolean busy;
    private Items items;
    private float bells = Float.NaN;
    private int ticks;
    /** Where it was when it last got somewhere, the ticks since then, and those that it goes to a side. */
    private float wasX, wasZ;
    private int still, around, sides;
    /** What it did by hand, for whoever writes a diary. */
    String done = "";

    StoryBot(GameClient client, Supplier<Scene> level, Supplier<List<String>> gone) {
        this.level = level;
        this.gone = gone;
        join(client);
    }

    /** Goes on in another match, which began where the last one was left. */
    void join(GameClient client) {
        this.client = client;
        DepthsBot before = bot;
        bot = new DepthsBot(client, level);
        bot.talks = true;
        // It remembers which keys open nothing.
        if (before != null) bot.tried.putAll(before.tried);
    }

    DepthsBot bot() {
        return bot;
    }

    EntityState me() {
        return client.entities().get(client.player());
    }

    boolean idle() {
        return tasks.isEmpty();
    }

    /** Leaves what it was going to do. */
    void forget() {
        tasks.clear();
        urgent.clear();
        busy = false;
    }

    void tick() {
        ticks++;
        for (String signal : gone.get()) when.putIfAbsent(signal, ticks);
        EntityState me = me();
        if (me == null) return;
        Map<String, Float> stats = client.stats();
        boolean free = me.health() > 0 && !stats.containsKey("scene") && !stats.containsKey("talk") && !stats.containsKey("choose");
        Task now = urgent.peek();
        if (free && now != null && now.ready.getAsBoolean()) {
            if (!now.act.getAsBoolean()) return;
            done = now.name;
            urgent.remove();
        }
        Task task = tasks.peek();
        if (free && task != null && (busy || quiet() && task.ready.getAsBoolean())) {
            busy = true;
            if (task.act.getAsBoolean()) {
                done = task.name;
                tasks.remove();
                busy = false;
            }
            return;
        }
        bot.tick();
    }

    boolean sent(String signal) {
        return when.containsKey(signal);
    }

    /** Seconds since a signal went out for the first time, or less than 0. */
    private float since(String signal) {
        return sent(signal) ? (ticks - when.get(signal)) / (float) DepthsSession.TICK_RATE : -1;
    }

    boolean has(String item) {
        if (items == null) items = Items.of(level.get());
        for (int slot = 0; slot < 50; slot++) if (items.find(item) != null && DepthsBot.at(client.stats(), slot, items) == items.find(item)) return true;
        return false;
    }

    /** Nobody to fight close by. */
    private boolean quiet() {
        EntityState me = me();
        return client.entities().values().stream().noneMatch(e -> DepthsBot.enemy(e) && Math.hypot(e.x() - me.x(), e.z() - me.z()) < 13 && Math.abs(e.y() - me.y()) < 2);
    }

    boolean near(float x, float z, float far) {
        return me() != null && Math.hypot(me().x() - x, me().z() - z) < far;
    }

    /** Walks or swims there in a straight line, and to a side for a while when something is in the way. */
    boolean to(float x, float z, int buttons) {
        float dx = x - me().x(), dz = z - me().z(), far = (float) Math.hypot(dx, dz);
        if (far < 0.5f || Math.hypot(me().x() - wasX, me().z() - wasZ) > 0.3f) {
            wasX = me().x();
            wasZ = me().z();
            still = 0;
            if (far < 0.5f) around = 0;
        } else if (++still > 2 * DepthsSession.TICK_RATE) {
            still = 0;
            // Each time further, once to each side.
            sides++;
            around = Math.min(3, 1 + sides / 2) * DepthsSession.TICK_RATE / 2;
        }
        if (around > 0) {
            around--;
            float sign = sides % 2 == 0 ? 1 : -1;
            client.input(dz / far * sign, -dx / far * sign, (float) Math.atan2(dx, dz), buttons);
            return false;
        }
        // A current pushes all the time, so it does not slow down before the last step.
        float most = Math.max(0.25f, far);
        client.input(dx / most, dz / most, (float) Math.atan2(dx, dz), buttons);
        return far < 0.2f;
    }

    void act(String name, BooleanSupplier ready, BooleanSupplier act) {
        tasks.add(new Task(name, ready, act));
    }

    /** Goes from one point to the next: x, z, and 1 to dive on the way there. */
    void way(String name, BooleanSupplier ready, float[]... points) {
        int[] at = {0};
        act(name, ready, () -> {
            float[] point = points[at[0]];
            if (to(point[0], point[1], point.length > 2 && point[2] > 0 ? CrystalDepthsGame.DIVE : 0)) at[0]++;
            return at[0] == points.length;
        });
    }

    /** The last thing to do is not needed any more after a signal. Otherwise it would go back to do it in the middle of a fight. */
    private void unlessSent(String signal) {
        Task task = tasks.removeLast();
        act(task.name, () -> sent(signal) || task.ready.getAsBoolean(), () -> sent(signal) || task.act.getAsBoolean());
    }

    /** Something to do with a key where it is, until a signal. */
    private void until(String name, String signal, int buttons) {
        act(name, () -> true, () -> {
            client.input(0, 0, 0, buttons == CrystalDepthsGame.INTERACT ? use() : buttons);
            return sent(signal);
        });
    }

    /** Pushes the stone of the boathouse along the way, and again when somebody took it back with the lever meanwhile. */
    private void stone(BooleanSupplier ready, float[]... points) {
        int[] at = {0}, spent = {0};
        act("the stone on the plate", ready, () -> {
            EntityState stone = client.entities().values().stream().filter(e -> e.type().equals("crate")).findFirst().orElse(null);
            if (stone != null && stone.x() > 63.5f) return to(66.5f, 8, 0);
            if (++spent[0] > 6 * DepthsSession.TICK_RATE) at[0] = spent[0] = 0;
            // Around it, not through it.
            if (at[0] == 0 && me().x() > 59.5f && me().z() < 9.4f) to(me().x(), 9.6f, 0);
            else if (to(points[at[0]][0], points[at[0]][1], 0) && at[0] < points.length - 1) at[0]++;
            return false;
        });
    }

    /** The key to use things, a few times each second. */
    int use() {
        return ticks % 10 == 0 ? CrystalDepthsGame.INTERACT : 0;
    }

    /** Runs to an echo bell some seconds after a signal, whoever is behind, and rings it. It gives up after a while. */
    private void ring(String after, float seconds, float x, float z) {
        int[] spent = {0};
        urgent.add(new Task("a bell", () -> since(after) > seconds && Math.abs(me().y() - bellsAt()) < 1, () -> {
            if (to(x, z, near(x, z, 0.5f) ? use() : 0) && spent[0] < HURRY * DepthsSession.TICK_RATE - 25) spent[0] = HURRY * DepthsSession.TICK_RATE - 25;
            return ++spent[0] > HURRY * DepthsSession.TICK_RATE;
        }));
    }

    /** How high the echo bells of the level are. */
    private float bellsAt() {
        if (Float.isNaN(bells)) bells = level.get().entities().stream().filter(e -> e.name.equals("rope") && e.parent() != null).findFirst().map(e -> e.worldMatrix().m31()).orElse(0f);
        return bells;
    }

    /** Waits at the edge for the moving platform of a level, stands in its middle and leaves it on the other side. */
    private void ride(BooleanSupplier ready, float wait, float z, float from, float off, float out) {
        float[] height = {Float.NaN};
        boolean[] on = {false};
        act("the platform", ready, () -> {
            if (Float.isNaN(height[0])) height[0] = level.get().entities().stream().filter(e -> e.name.equals("platform")).findFirst().orElseThrow().transform.position.y;
            float y = height[0];
            EntityState raft = client.entities().values().stream().filter(e -> e.type().equals("part") && Math.abs(e.y() - y) < 0.05f).findFirst().orElse(null);
            if (raft == null) return false;
            boolean there = Math.abs(me().x() - raft.x()) < 1.2f && Math.abs(me().z() - raft.z()) < 1.4f;
            // Whoever falls into the water comes back to the edge, and tries again.
            if (me().y() < y - 0.6f) on[0] = false;
            on[0] |= there;
            if (me().x() > off) return to(out, z, 0);
            if (on[0]) to(raft.x() > off - 3 || me().x() > raft.x() + 0.5f ? out : raft.x(), z, 0);
            else to(me().x() > wait - 0.3f && Math.abs(me().z() - z) < 0.4f && raft.x() < from ? raft.x() : wait, z, 0);
            return false;
        });
    }

    static float[] at(float x, float z) {
        return new float[] {x, z};
    }

    private static float[] dive(float x, float z) {
        return new float[] {x, z, 1};
    }

    /**
     * What a person has to do in a level, from 1 to 4, that the bot cannot. The {@code first} player solves it, and all of them have to get through.
     * {@code shells}: it takes the third shell back to Marta, who only gives something for all of them.
     */
    StoryBot script(int number, boolean first, boolean shells) {
        BooleanSupplier always = () -> true;
        switch (number) {
            case 1 -> {
                if (!first) break;
                way("to the pool", () -> ticks > 25 * DepthsSession.TICK_RATE, at(20.5f, 8), at(20.5f, 12.5f), dive(20.5f, 13.5f));
                until("the key", "harbour key", CrystalDepthsGame.DIVE);
                way("out of the pool", always, at(20.5f, 12), at(20.5f, 8));
                stone(() -> sent("in the boathouse"), at(59.3f, 9.6f), at(59.3f, 8), at(65.5f, 8));
                way("the first shell", () -> near(90, 8, 3) || since("room 3 cleared") > 25 && me().x() > 73, at(76, 8), at(84, 8), at(91.5f, 7), dive(92, 1.6f), at(92, -1), at(92, -4), at(92, 0), at(92, 3), dive(92.5f, 8.5f));
            }
            case 2 -> {
                if (first) {
                    way("under the wall", () -> sent("room 1 cleared"), at(33, 4.6f), at(30.5f, 4.6f), at(30.5f, 0), dive(30.5f, -9), at(30.5f, -12), at(28.6f, -15.5f));
                    until("the sluice", "sluice", CrystalDepthsGame.INTERACT);
                    way("back", always, at(30.5f, -12), at(30.5f, -9), dive(30.5f, -0.5f), at(30.5f, 4.6f), at(36, 4.6f));
                    way("the second shell", always, at(36, 0), dive(36, -9), at(36, -12), at(39.5f, -14.5f), at(36, -12), at(36, -9), dive(36, -0.5f), at(36, 4.6f));
                }
                // First it picks up what the enemies left on this side.
                ride(() -> since("room 3 cleared") > 12 && me().x() < 86, 83.5f, 8, 87, 94.2f, 96);
            }
            case 3 -> tower(first);
            case 4 -> {
                if (first) {
                    way("into the crypt", () -> sent("room 1 cleared"), at(22, 8), at(27, 8));
                    way("the north stone", () -> sent("in the crypt"), at(29.5f, 6), at(29.5f, 1), at(31.5f, 1), at(31.5f, 6.5f), at(30.2f, 6.5f), at(30.2f, 7.5f), at(41.5f, 7.5f), at(41.3f, 8.9f), at(42.5f, 8.9f), at(42.5f, 3.6f), at(40, 8));
                    way("the south stone", always, at(29.5f, 10), at(29.5f, 14.9f), at(31.5f, 14.9f), at(31.5f, 9.5f), at(30.2f, 9.5f), at(30.2f, 8.5f), at(41.5f, 8.5f), at(41.3f, 7.1f), at(42.5f, 7.1f), at(42.5f, 12.4f), at(42.5f, 8), at(48, 8), at(54, 8));
                }
                if (shells) {
                    way("the third shell", () -> near(55, 8, 3) && sent("crypt open"), at(56, 8), at(61, 8), dive(67.5f, 7.5f), dive(67.5f, 1), at(67.5f, -2), at(66, -6), at(67.5f, -2), at(67.5f, 0.6f), dive(67.5f, 7.5f), at(61, 8), at(56, 8));
                    way("back to Marta", always, at(48, 8), at(27, 8), at(20, 8), at(14.5f, 7.2f));
                    way("down again", () -> has("Pearl Charm"), at(20, 8), at(27, 8), at(48, 8), at(55, 8));
                }
                way("the long hall", () -> near(55, 8, 3) && sent("crypt open"), at(56, 8), at(61, 8), dive(67.5f, 7.5f), dive(67.5f, 1), at(67.5f, -2), at(66, -6), at(67.5f, -2), at(67.5f, 0.6f), dive(67.5f, 7.5f), dive(74, 8), at(82, 8));
                if (!first) break;
                // The bot turns back for what lies on the other side of the water, and does not dare to swim there.
                ring("bell hall", 5, 102.5f, -3.9f);
                ring("listener angry", 7, 118.5f, 20.9f);
                ring("listener desperate", 7, 102.5f, 19.9f);
                way("on to the bell", () -> since("room 2 cleared") > 20, at(74, 8), at(82, 8), at(94, 8), at(99, 8));
                unlessSent("bell hall");
                way("the bell", () -> sent("listener down"), at(121, 8), at(125.2f, 8));
                until("the rope", "bell rang", CrystalDepthsGame.INTERACT);
            }
            default -> { }
        }
        return this;
    }

    private void tower(boolean first) {
        BooleanSupplier always = () -> true;
        if (first) {
            way("to the ice", () -> since("room 1 cleared") > 14 && has("Bell Hammer"), at(9, -11), at(13, -15.6f));
            until("the hammer on the ice", "wind free", CrystalDepthsGame.INTERACT);
        }
        way("the first wind", () -> since("wind free") > 2, at(13, -15), at(13, -20), at(13, -25));
        way("the pad to the ledge", () -> since("room 2 cleared") > 6, at(7.5f, -27), at(7.5f, -29.2f), at(6.5f, -33.6f));
        if (first) until("the first vane", "vane one", CrystalDepthsGame.INTERACT);
        way("the second wind", () -> sent("vane one"), at(12, -33), at(17, -35), at(17, -41));
        // Where the last one fell may be behind the lightning rod.
        act("round the rod", () -> since("room 3 cleared") > 12 && me().x() < 22, () -> me().x() > 13.6f || to(me().z() < -44 && me().x() > 10.2f ? 10 : me().z() < -44 ? me().x() : 14, -43.7f, 0) && me().x() > 13.6f);
        ride(() -> since("room 3 cleared") > 12 && me().x() < 22, 21.3f, -46, 24.2f, 34.3f, 37);
        way("to the second vane", always, at(43.5f, -46.8f));
        if (first) until("the second vane", "vane two", CrystalDepthsGame.INTERACT);
        way("the third wind", () -> sent("vane two"), at(39, -49), at(39, -52), at(39, -57));
        if (first) {
            ring("on the top", 10, 30.5f, -64.4f);
            ring("gale angry", 6, 45.5f, -64.4f);
            ring("gale angry", 27, 30.5f, -64.4f);
        }
        // Whoever falls in the last fight is down here again.
        for (int i = 0; i < 9; i++) way("up again", () -> sent("gale angry") && me().y() < 13, at(39, -46), at(39, -49), at(39, -52), at(39, -57));
    }

    @Override
    public String toString() {
        return bot + " " + tasks.stream().map(Task::name).toList();
    }
}
