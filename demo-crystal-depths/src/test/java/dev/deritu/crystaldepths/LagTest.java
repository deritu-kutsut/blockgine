package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.MovingPart;
import dev.deritu.blockgine.logic.Pushable;
import dev.deritu.blockgine.logic.PushedBox;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.logic.Timer;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.List;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** What a guest sees when the news of the match are late. With {@code -Dblockgine.lagtest=true} in {@code JAVA_TOOL_OPTIONS} it says all that it measures. */
class LagTest {
    private static void say(String line) {
        if (Boolean.getBoolean("blockgine.lagtest")) System.out.println(line);
    }

    private static final Lagged.Net[] NETS = {new Lagged.Net(0, 0, 0), new Lagged.Net(50, 12, 0), new Lagged.Net(100, 25, 0), new Lagged.Net(200, 50, 0), new Lagged.Net(50, 12, 250)};

    /** One large room, and a platform of six metres that the player begins on. */
    static Scene platform(String kind) {
        Scene scene = new Scene();
        FreeLevels.wall(scene, -20, -6, -20, 52, 0, 40);
        Level.area(scene, 0, 6, 0, 6, 20, 12).height = 9;
        Level.area(scene, 1, 40, 0, 6, 12, 12).height = 9;
        FreeLevels.put(scene, "altar", 45, 0, 6, 0).add(new BoxCollider(2, 1.2f, 2));
        Entity entity = scene.create("platform");
        entity.transform.position.set(3, 0.2f, 6);
        BoxCollider box = entity.add(new BoxCollider(6, 0.4f, 6));
        Mover mover = entity.add(new Mover());
        mover.loop = true;
        mover.seconds = 3;
        float top = 0.6f;
        switch (kind) {
            case "flat" -> mover.moveX = 6;
            case "vertical" -> mover.moveY = 4;
            case "turning" -> {
                mover.turn = 200;
                box.followTurn = true;
            }
            case "leaning" -> {
                mover.moveX = 6;
                mover.moveY = 1.5f;
                entity.transform.position.y = 1.5f;
                entity.transform.rotation.rotationZ((float) Math.toRadians(20));
                box.lean = true;
                top = 2;
            }
            // It goes round while it goes away and comes back, and carries another one that goes up on it.
            case "carried" -> {
                mover.moveX = 5;
                mover.turn = 90;
                entity.remove(box);
                Entity below = entity;
                entity = scene.create("on it");
                entity.parent(below);
                box = entity.add(new BoxCollider(6, 0.4f, 6));
                box.followTurn = true;
                Mover own = entity.add(new Mover());
                own.loop = true;
                own.seconds = 2.3f;
                own.moveY = 1.5f;
            }
            // It waits below for somebody.
            case "called" -> {
                mover.loop = false;
                mover.on = "go";
                mover.off = "back";
                mover.moveY = 4;
                mover.moveX = 3;
                mover.seconds = 2;
                Timer timer = scene.create("timer").add(new Timer());
                timer.signal = "go";
                timer.every = 6;
                Timer other = scene.create("timer").add(new Timer());
                other.signal = "back";
                other.every = 9;
            }
            case "script", "half way", "spun", "both", "often" -> {
                mover.on = "never";
                mover.loop = false;
                box.followTurn = true;
                Script script = scene.create("script").add(new Script());
                script.text = "on start\n  while true\n" + switch (kind) {
                    case "script" -> "    move(\"platform\", 5, 2, 0, 2)\n    wait 3 seconds\n    move(\"platform\", 0, 0, 0, 2)\n    wait 3 seconds\n";
                    // It turns back in the middle, where it goes the fastest.
                    case "half way" -> "    move(\"platform\", 6, 2, 0, 3)\n    wait 1.5 seconds\n    move(\"platform\", 0, 0, 0, 2)\n    wait 4 seconds\n";
                    case "spun" -> "    turn(\"platform\", 90, 2)\n    wait 3 seconds\n    turn(\"platform\", 0, 2)\n    wait 3 seconds\n";
                    case "both" -> "    move(\"platform\", 5, 0, 0, 2)\n    turn(\"platform\", 40, 2)\n    wait 3 seconds\n    move(\"platform\", 0, 0, 0, 2)\n    turn(\"platform\", 0, 2)\n    wait 3 seconds\n";
                    // A new place in every tick.
                    default -> "    let x = 2.5 - 2.5 * cos(time() * 57)\n    move(\"platform\", x, 0, 0, 0)\n    wait 0.01 seconds\n";
                } + "  end\nend\n";
            }
            default -> throw new AssertionError(kind);
        }
        FreeLevels.put(scene, "start", 4.5f, top, 7, 0);
        return scene;
    }

    /** What went wrong at most, in metres. */
    static final class Ride implements Lagged.Guest {
        final MovingPart part;
        final Lagged match;
        /** The place that was shown when each command was given, in the world and on the platform. */
        private final List<Vector3f[]> guesses = new ArrayList<>();
        private EntityState before;
        private final List<Vector3f> shown = new ArrayList<>();
        /** From the place the server gives after the same command, on the platform that is on the screen, of one correction, and between how it goes from one frame to the next and to the one after. */
        float off, slides, corrected, jerk, floorJerk;
        double offs;
        int count, from = 60;

        Ride(Lagged match, Scene scene) {
            this.match = match;
            part = MovingPart.of(scene, null).getLast();
        }

        private Vector3f on(EntityState me, EntityState platform) {
            return part.matrix(platform).invert().transformPosition(new Vector3f(me.x(), me.y(), me.z()));
        }

        @Override
        public void before(GameClient client) {
            before = client.entities().get(client.player());
        }

        @Override
        public float[] input(GameClient client, EntityState me) {
            if (before != null && guesses.size() > from) corrected = Math.max(corrected, Lagged.apart(before, me));
            int then = guesses.size() - 1 - client.pendingInputs();
            if (then > from) {
                EntityState real = client.latest().stream().filter(e -> e.id() == client.player()).findFirst().orElseThrow();
                EntityState platform = client.latest().stream().filter(e -> e.id() == part.id).findFirst().orElseThrow();
                float far = guesses.get(then)[0].distance(real.x(), real.y(), real.z());
                off = Math.max(off, far);
                offs += far;
                count++;
                slides = Math.max(slides, guesses.get(then)[1].distance(on(real, platform)));
            }
            int second = guesses.size() / 30 % 8;
            return second == 4 ? new float[] {-0.2f, 0} : second == 5 ? new float[] {0.2f, 0} : second == 6 ? new float[] {0, -0.2f} : second == 7 ? new float[] {0, 0.2f} : new float[] {0, 0};
        }

        @Override
        public void frame(GameClient client) {
            EntityState me = client.entities().get(client.player());
            // Once for each command.
            if (match.frame % 2 != 0) return;
            guesses.add(new Vector3f[] {new Vector3f(match.predictors.getFirst().place()), on(me, client.entities().get(part.id)), new Vector3f(me.x(), me.y(), me.z()), at(client.entities().get(part.id))});
            int n = guesses.size() - 1;
            if (n > from) floorJerk = Math.max(floorJerk, turn(n, 3));
            if (n < from + 2 || n / 30 % 8 == 4 || n / 30 % 8 == 5 || n / 30 % 8 == 6 || n / 30 % 8 == 7 || n % 240 < 5) return;
            jerk = Math.max(jerk, turn(n, 2));
        }

        private static Vector3f at(EntityState state) {
            return new Vector3f(state.x(), state.y(), state.z());
        }

        /** How much more or less it went since the last command than since the one before. */
        private float turn(int n, int what) {
            Vector3f b = guesses.get(n - 1)[what];
            return new Vector3f(guesses.get(n - 2)[what]).add(guesses.get(n)[what]).sub(b).sub(b).length();
        }

        @Override
        public String toString() {
            return String.format(java.util.Locale.ROOT, "off %.3f (mean %.3f), slides %.3f, corrected %.3f, jerk %.3f, platform %.3f", off, offs / count, slides, corrected, jerk, floorJerk);
        }
    }

    static Ride ride(Scene scene, Lagged.Net net, float seconds) {
        Lagged match = new Lagged(scene);
        match.join(net);
        Ride ride = new Ride(match, scene);
        match.run(seconds, ride);
        return ride;
    }

    /** Goes over the platform again and again, from one side of the floor to the other, and is seen from the outside too. */
    static final class Crossing implements Lagged.Guest {
        final Lagged match;
        final List<Vector3f> thought = new ArrayList<>(), shown = new ArrayList<>(), truth = new ArrayList<>();
        float trueJerk;
        private EntityState before;
        private float way = 1;
        private int turned;
        final float pace;
        /** Metres: from what the server says, of one correction, up or down at once, and more or less than the last time along the floor. */
        float off, corrected, jerk;
        double offs;
        int count;

        Crossing(Lagged match, float pace) {
            this.match = match;
            this.pace = pace;
        }

        @Override
        public void before(GameClient client) {
            before = client.entities().get(client.player());
        }

        @Override
        public float[] input(GameClient client, EntityState me) {
            if (before != null && thought.size() > 30) corrected = Math.max(corrected, Lagged.apart(before, me));
            int then = thought.size() - 1 - client.pendingInputs();
            if (then > 30) {
                EntityState real = client.latest().stream().filter(e -> e.id() == client.player()).findFirst().orElseThrow();
                float far = thought.get(then).distance(real.x(), real.y(), real.z());
                off = Math.max(off, far);
                offs += far;
                count++;
            }
            if (me.z() > 13 && way > 0 || me.z() < -1 && way < 0) {
                way = -way;
                turned = thought.size();
            }
            return new float[] {0, way * pace};
        }

        @Override
        public void frame(GameClient client) {
            if (match.frame % 2 != 0) return;
            EntityState me = client.entities().get(client.player());
            thought.add(new Vector3f(match.predictors.getFirst().place()));
            shown.add(new Vector3f(me.x(), me.y(), me.z()));
            int n = shown.size() - 1;
            if (n < 30 || n - turned < 4) return;
            Vector3f b = shown.get(n - 1), c = new Vector3f(shown.get(n - 2)).add(shown.get(n)).sub(b).sub(b);
            jerk = Math.max(jerk, (float) Math.hypot(c.x, c.z));
            EntityState real = match.real(client.player());
            truth.add(new Vector3f(real.x(), real.y(), real.z()));
            int m = truth.size() - 1;
            if (m < 2 || n - turned < 30) return;
            c.set(truth.get(m - 2)).add(truth.get(m)).sub(truth.get(m - 1)).sub(truth.get(m - 1));
            trueJerk = Math.max(trueJerk, (float) Math.hypot(c.x, c.z));
        }

        @Override
        public String toString() {
            return String.format(java.util.Locale.ROOT, "off %.3f (mean %.3f), corrected %.3f, jerk %.3f of %.3f", off, offs / count, corrected, jerk, trueJerk);
        }
    }

    /** Stands where it is, and looks at another hero who is on the platform too. */
    static final class Watcher implements Lagged.Guest {
        final Lagged match;
        final Ride ride;
        final int other;
        private final List<Vector3f> seen = new ArrayList<>();
        /** How far the other one goes over the platform that is seen, while they stand still on the real one, and the most that they go more or less than in the frame before. */
        float slides, jerk;

        Watcher(Lagged match, Scene scene, int other) {
            this.match = match;
            this.other = other;
            ride = new Ride(match, scene);
        }

        @Override
        public float[] input(GameClient client, EntityState me) {
            return new float[] {0, 0};
        }

        @Override
        public void frame(GameClient client) {
            EntityState shown = client.entities().get(other);
            if (shown == null || match.frame < 200) return;
            EntityState real = match.real(other);
            slides = Math.max(slides, ride.on(shown, client.entities().get(ride.part.id)).distance(ride.on(real, match.real(ride.part.id))));
            seen.add(new Vector3f(shown.x(), shown.y(), shown.z()));
            int n = seen.size() - 1;
            if (n > 1) jerk = Math.max(jerk, new Vector3f(seen.get(n - 2)).add(seen.get(n)).sub(seen.get(n - 1)).sub(seen.get(n - 1)).length());
        }

        @Override
        public String toString() {
            return String.format(java.util.Locale.ROOT, "slides %.3f, jerk %.3f", slides, jerk);
        }
    }

    @Test
    void theOthersStandOnThePlatformToo() {
        for (String kind : new String[] {"flat", "leaning", "vertical", "turning", "carried"}) for (Lagged.Net net : NETS) {
            Scene scene = platform(kind);
            Lagged match = new Lagged(scene);
            match.join(net);
            match.join(net);
            match.run(1, (client, me) -> new float[] {0, 0}, (client, me) -> new float[] {0, 0});
            Watcher watcher = new Watcher(match, scene, match.clients.get(1).player());
            match.run(20, watcher, (client, me) -> new float[] {0, 0});
            say("SEEN " + kind + ", " + net + ": " + watcher);
            assertTrue(watcher.slides < 0.01f && watcher.jerk < 0.02f, kind + ", " + net + ": " + watcher);
        }
    }

    /** A large floor with a box, and the players begin {@code before} metres to the west of it, or on it. */
    static Scene box(float before) {
        Scene scene = new Scene();
        FreeLevels.wall(scene, -20, -6, -20, 52, 0, 40);
        Level.area(scene, 0, 6, 0, 6, 20, 12).height = 9;
        Level.area(scene, 1, 40, 0, 6, 12, 12).height = 9;
        FreeLevels.put(scene, "altar", 45, 0, 6, 0).add(new BoxCollider(2, 1.2f, 2));
        FreeLevels.put(scene, "start", 6 - before, before == 0 ? 1 : 0, 6, 0);
        Entity box = scene.create("box");
        box.transform.position.set(6, 0, 6);
        Pushable pushable = box.add(new Pushable());
        pushable.width = 2;
        pushable.height = 1;
        return scene;
    }

    /** What one player sees of a box and of everybody around it. */
    static final class Look implements Lagged.Guest {
        final Lagged match;
        final java.util.function.IntFunction<float[]> way;
        private final java.util.Map<Integer, List<Vector3f>> seen = new java.util.TreeMap<>();
        /** The most that each one goes more or less than in the tick before, how far they slide over the box that is seen, and how deep they are in it. */
        final java.util.Map<Integer, Float> jerk = new java.util.TreeMap<>(), slides = new java.util.TreeMap<>(), inside = new java.util.TreeMap<>();
        int tick;

        Look(Lagged match, java.util.function.IntFunction<float[]> way) {
            this.match = match;
            this.way = way;
        }

        @Override
        public float[] input(GameClient client, EntityState me) {
            return way.apply(tick++);
        }

        @Override
        public void frame(GameClient client) {
            if (tick < 30 || match.frame % 2 != 0) return;
            EntityState box = client.entities().get(PushedBox.FIRST_ID), realBox = match.real(PushedBox.FIRST_ID);
            for (EntityState e : client.entities().values()) {
                if (e != box && !e.type().startsWith(dev.deritu.crystaldepths.Look.HERO)) continue;
                List<Vector3f> way = seen.computeIfAbsent(e.id(), id -> new ArrayList<>());
                way.add(new Vector3f(e.x(), 0, e.z()));
                int n = way.size() - 1;
                if (n > 1) jerk.merge(e.id(), new Vector3f(way.get(n - 2)).add(way.get(n)).sub(way.get(n - 1)).sub(way.get(n - 1)).length(), Math::max);
                if (e == box) continue;
                EntityState real = match.real(e.id());
                float dx = Math.abs(e.x() - box.x()), dz = Math.abs(e.z() - box.z());
                if (Math.abs(real.y() - realBox.y() - 1) < 0.02f && Math.abs(e.y() - box.y() - 1) < 0.02f) slides.merge(e.id(), (float) Math.hypot(e.x() - box.x() - real.x() + realBox.x(), e.z() - box.z() - real.z() + realBox.z()), Math::max);
                else if (e.y() < box.y() + 0.9f) inside.merge(e.id(), Math.max(0, 1.4f - Math.max(dx, dz)), Math::max);
            }
        }

        private static String all(java.util.Map<Integer, Float> values) {
            StringBuilder out = new StringBuilder();
            values.forEach((id, value) -> out.append(out.isEmpty() ? "" : " ").append(id == PushedBox.FIRST_ID ? "box" : "" + id).append(String.format(java.util.Locale.ROOT, ":%.3f", value)));
            return out.toString();
        }

        @Override
        public String toString() {
            return "jerk " + all(jerk) + (slides.isEmpty() ? "" : ", slides " + all(slides)) + (inside.isEmpty() ? "" : ", inside " + all(inside));
        }
    }

    /** Each one sees all of it, and the third only looks. */
    private static Look[] pushing(String kind, Lagged.Net net) {
        Lagged match = new Lagged(box(kind.equals("on it") ? 0 : 3));
        Look[] looks = new Look[3];
        float[] still = {0, 0};
        // There and back, twice.
        java.util.function.IntFunction<float[]> pushes = switch (kind) {
            case "on it" -> t -> t < 30 ? new float[] {-1, 0} : t < 120 ? new float[] {1, 0} : t < 140 ? new float[] {0, 0} : t < 170 ? new float[] {1, 0} : still;
            default -> t -> t < 20 ? still : t < 120 ? new float[] {1, 0} : t < 140 ? new float[] {0, 0} : t < 170 ? new float[] {1, 0} : still;
        }, other = switch (kind) {
            case "on it" -> t -> still;
            case "together" -> t -> t < 25 ? still : t < 150 ? new float[] {0.7f, 0} : still;
            // Round to the other side, and against each other.
            case "against" -> t -> t < 15 ? new float[] {0, 1} : t < 60 ? new float[] {1, 0} : t < 75 ? new float[] {0, -1} : t < 160 ? new float[] {-1, 0} : still;
            // Along another side.
            default -> t -> t < 15 ? new float[] {0, 1} : t < 45 ? new float[] {0.75f, 0} : t < 160 ? new float[] {0.3f, -0.7f} : still;
        };
        for (int i = 0; i < 3; i++) match.join(net);
        match.run(0.5f, (client, me) -> still, (client, me) -> still, (client, me) -> still);
        for (int i = 0; i < 3; i++) looks[i] = new Look(match, i == 0 ? pushes : i == 1 ? other : t -> kind.equals("on it") && t < 30 ? new float[] {0, 1} : still);
        match.run(8, looks);
        EntityState real = match.real(PushedBox.FIRST_ID);
        assertTrue(kind.equals("against") || real.x() > 8, "it was not pushed: " + real);
        for (GameClient client : match.clients) assertTrue(Lagged.apart(real, client.entities().get(PushedBox.FIRST_ID)) < 0.02f);
        return looks;
    }

    @Test
    void aBoxThatSeveralPush() {
        for (String kind : new String[] {"on it", "together", "against", "aside"}) for (Lagged.Net net : NETS) {
            Look[] looks = pushing(kind, net);
            for (int i = 0; i < 3; i++) {
                assertTrue(looks[i].slides.values().stream().allMatch(far -> far < 0.1f), kind + ", " + net + ": " + looks[i]);
                assertTrue(net.stall() > 0 || looks[i].jerk.get(PushedBox.FIRST_ID) < 0.25f, kind + ", " + net + ": " + looks[i]);
                assertTrue(looks[i].jerk.get(i + 1) < 0.3f, kind + ", " + net + ": " + looks[i]);
                say("BOX " + kind + ", " + net + ", " + new String[] {"who pushes: ", "the other:  ", "who looks:  "}[i] + looks[i]);
            }
        }
    }

    /** How smoothly somebody who runs is seen: for each frame, how far they go next to what they go in truth. */
    static final class Smooth implements Lagged.Guest {
        final Lagged match;
        final java.util.function.ToIntFunction<GameClient> who;
        private EntityState last;
        private float lastTick;
        /** Frames, those in which they stand, those of twice as much as in truth or more, the most of it in one and how far behind they are, in ticks. */
        int frames, stops, leaps, row, longest;
        float most;
        double behind;

        Smooth(Lagged match, java.util.function.ToIntFunction<GameClient> who) {
            this.match = match;
            this.who = who;
        }

        @Override
        public float[] input(GameClient client, EntityState me) {
            return new float[] {0, 0};
        }

        @Override
        public void frame(GameClient client) {
            EntityState now = client.entities().get(who.applyAsInt(client));
            if (now == null || match.frame < 60) return;
            float pace = (client.shownTick() - lastTick) * 2, gone = last == null ? 0 : Lagged.apart(now, last) / (PlayerMotion.SPEED / 60);
            lastTick = client.shownTick();
            if (last != null && now.animation().equals("run") && last.animation().equals("run")) {
                frames++;
                behind += match.now * 0.03 - client.shownTick();
                if (gone < 0.1f) {
                    stops++;
                    longest = Math.max(longest, ++row);
                } else row = 0;
                if (gone > 2) leaps++;
                most = Math.max(most, gone);
            }
            last = now;
        }

        @Override
        public String toString() {
            return String.format(java.util.Locale.ROOT, "%d frames, %d still (%d in a row), %d of twice as far or more, at most %.1f times, %.0f ms late", frames, stops, longest, leaps, most, behind / frames * 1000 / 30);
        }
    }

    private static final Lagged.Net[] LINES = {new Lagged.Net(0, 0, 0), new Lagged.Net(50, 12, 0), new Lagged.Net(100, 25, 0), new Lagged.Net(100, 60, 0), new Lagged.Net(200, 50, 0), new Lagged.Net(100, 120, 0),
            new Lagged.Net(50, 12, 120), new Lagged.Net(50, 12, 250), new Lagged.Net(50, 12, 450)};

    /** Somebody who runs round a square at one speed. */
    static Smooth running(Lagged.Net net) {
        return running(net, new Lagged.Net(0, 0, 0));
    }

    /** How late the last command of who runs was heard, in commands, at the end. */
    private static int late;

    private static Smooth running(Lagged.Net net, Lagged.Net theirs) {
        Scene scene = box(3);
        scene.remove(scene.all(Pushable.class).getFirst().entity());
        Lagged match = new Lagged(scene);
        match.join(net);
        match.join(theirs);
        int[] tick = {0};
        Smooth smooth = new Smooth(match, client -> match.clients.get(1).player());
        match.run(42, smooth, (client, me) -> {
            float way = tick[0]++ / 60f;
            // They rest a little now and then.
            if (tick[0] % 200 > 180) return new float[] {0, 0};
            return new float[] {(float) Math.cos(way), (float) Math.sin(way)};
        });
        late = match.clients.get(1).pendingInputs();
        return smooth;
    }

    @Test
    void theOthersRunSmoothly() {
        for (Lagged.Net net : LINES) {
            Smooth smooth = running(net);
            say("RUN " + net + ": " + smooth);
            assertTrue(smooth.most < 1.8f, net + ": " + smooth);
        }
    }

    /** The commands of the one who runs come in heaps, and are not heard at once, nor late for ever. */
    @Test
    void whoHasABadLineDoesNotLeap() {
        for (int stall : new int[] {0, 120, 250, 450, 1000}) {
            Smooth smooth = running(new Lagged.Net(0, 0, 0), new Lagged.Net(50, 12, stall));
            say("RUN theirs is 50 ms +12, stalls of " + stall + ": " + smooth + ", " + late + " commands not heard");
            assertTrue(smooth.most < 2.1f, "stalls of " + stall + ": " + smooth);
            assertTrue(late < 12, "stalls of " + stall + ": " + late + " commands not heard");
        }
    }

    /** An enemy who goes after somebody. */
    @Test
    void enemiesComeSmoothly() {
        for (Lagged.Net net : LINES) {
            Scene scene = box(3);
            scene.remove(scene.all(Pushable.class).getFirst().entity());
            FreeLevels.put(scene, "minion", 14, 0, 6, 0);
            Lagged match = new Lagged(scene);
            match.join(net);
            match.join(new Lagged.Net(0, 0, 0));
            Smooth smooth = new Smooth(match, client -> client.entities().values().stream().filter(DepthsBot::enemy).mapToInt(EntityState::id).findFirst().orElse(-1));
            int[] tick = {0};
            match.run(30, smooth, (client, me) -> {
                float way = tick[0]++ / 90f;
                return new float[] {-0.3f * (float) Math.sin(way), 0.3f * (float) Math.cos(way)};
            });
            say("RUN enemy, " + net + ": " + smooth);
            assertTrue(smooth.frames > 200 && smooth.most < 1.2f, net + ": " + smooth);
        }
    }

    /** What goes through the line in a second, and the garbage of a frame. */
    @Test
    void whatItCosts() {
        for (String kind : new String[] {"none", "flat", "turning", "box"}) for (int round = 0; round < 2; round++) for (Lagged.Net net : new Lagged.Net[] {NETS[0], NETS[1], NETS[3]}) {
            Scene scene = platform("flat");
            if (kind.equals("none")) scene.all(Mover.class).getFirst().entity().remove();
            else if (kind.equals("turning")) scene = platform(kind);
            else if (kind.equals("box")) scene = box(3);
            Lagged match = new Lagged(scene);
            match.join(net);
            Lagged.Guest guest = (client, me) -> new float[] {0.2f * (float) Math.sin(match.frame / 60f), 0};
            match.run(5, guest);
            long sent = match.sent(0), garbage = match.garbage;
            match.run(20, guest);
            double garbagePerFrame = (match.garbage - garbage) / 1200.0 / 1024;
            if (round == 1) say(String.format(java.util.Locale.ROOT, "RUN cost %s, %s: %.2f KB/s, %.1f KB per frame", kind, net, (match.sent(0) - sent) / 20.0 / 1024, garbagePerFrame));
            assertTrue(round == 0 || garbagePerFrame < 20, kind + ", " + net + ": " + garbagePerFrame + " KB of garbage per frame");
        }
    }

    @Test
    void whoGetsOnAndOff() {
        for (String kind : new String[] {"flat", "vertical", "turning", "called"}) for (Lagged.Net net : NETS) {
            Scene scene = platform(kind);
            Entity entity = scene.all(Mover.class).getFirst().entity();
            // Low enough to step on it.
            entity.transform.position.y = -0.1f;
            Lagged match = new Lagged(scene);
            match.join(net);
            Crossing crossing = new Crossing(match, 0.6f);
            match.run(60, crossing);
            say("OFF " + kind + ", " + net + ": " + crossing);
            // The edge of one that turns fast throws whoever is there.
            boolean turns = kind.equals("turning");
            assertTrue(crossing.corrected < (turns ? 0.3f : 0.13f) && crossing.jerk < (turns ? 0.35f : 0.2f) && crossing.offs / crossing.count < 0.04, kind + ", " + net + ": " + crossing);
        }
    }

    @Test
    void theHeroGoesWithThePlatform() {
        for (String kind : new String[] {"flat", "leaning", "vertical", "turning", "carried", "called", "script"}) for (Lagged.Net net : NETS) {
            Ride ride = ride(platform(kind), net, 24);
            String what = "RIDE " + kind + ", " + net + ": " + ride;
            say(what);
            assertTrue(ride.slides < 0.03f && ride.corrected < 0.03f && ride.jerk < 0.02f && ride.floorJerk < 0.02f, what);
            assertTrue(ride.off < 0.25f && ride.offs / ride.count < 0.08, what);
        }
    }

    /** Metres in a tick, a little over how fast the one that turns back in the middle goes there. */
    private static final float STOP = 0.115f;

    /** Whoever stands on what a script moves knows it in time. One that turns back in the middle stops at once from {@link #STOP}, and that is no fault. */
    @Test
    void aScriptMovesThePlatform() {
        List<String> wrong = new ArrayList<>();
        for (String kind : new String[] {"half way", "spun", "both", "often"}) for (Lagged.Net net : NETS) {
            Scene scene = platform(kind);
            Lagged match = new Lagged(scene);
            match.join(net);
            Ride ride = new Ride(match, scene);
            match.run(24, ride);
            String what = "RIDE " + kind + ", " + net + ": " + ride + ", " + match.sent(0) / 24 + " bytes a second";
            say(what);
            // What goes somewhere else in every tick is not said before, and neither is anything while nothing gets through.
            boolean often = kind.equals("often");
            float off = often ? net.latency() * 0.002f + 0.05f : 0.2f, jerk = kind.equals("half way") ? STOP : often ? 0.045f : 0.02f;
            if (ride.slides > 0.03f || ride.off > (net.stall() > 0 ? 0.8f : off) || ride.corrected > 0.03f || ride.jerk > jerk || ride.floorJerk > jerk || match.sent(0) / 24 > 1700) wrong.add(what);
        }
        assertEquals(List.of(), wrong);
    }

    /** A box on it goes with it on the screen, and somebody who only looks sees no more than before. */
    @Test
    void aBoxGoesWithTheScript() {
        List<String> wrong = new ArrayList<>();
        for (String kind : new String[] {"script", "half way"}) for (Lagged.Net net : NETS) {
            Scene scene = platform(kind);
            Entity box = scene.create("box");
            box.transform.position.set(1.4f, 0.6f, 4.4f);
            Pushable pushable = box.add(new Pushable());
            pushable.width = pushable.height = 1;
            Lagged match = new Lagged(scene);
            match.join(net);
            match.run(1, (client, me) -> new float[] {0, 0});
            Watcher watcher = new Watcher(match, scene, PushedBox.FIRST_ID);
            match.run(20, watcher);
            String what = "BOX " + kind + ", " + net + ": " + watcher;
            say(what);
            if (watcher.slides > 0.02f || watcher.jerk > (kind.equals("script") ? 0.02f : STOP / 2)) wrong.add(what);
        }
        assertEquals(List.of(), wrong);
    }

    /** Whoever joins at any moment of a move, or comes back, sees the platform go on from there and not from somewhere else. */
    @Test
    void joiningInTheMiddleOfAScript() {
        Lagged.Net host = new Lagged.Net(0, 0, 0), far = new Lagged.Net(100, 25, 0);
        float worst = 0, jerk = 0;
        for (int moment = 0; moment < 12; moment++) {
            Scene scene = platform("half way");
            Lagged match = new Lagged(scene);
            Lagged.Guest stands = (client, me) -> new float[] {0, 0};
            match.join(host);
            boolean returns = moment % 2 == 1;
            if (returns) match.join(far);
            for (int i = 0; i < 10 + moment * 20; i++) match.run(1 / 60f, returns ? new Lagged.Guest[] {stands, stands} : new Lagged.Guest[] {stands});
            GameClient guest = returns ? match.back(1, far) : match.join(far);
            List<Vector3f> seen = new ArrayList<>();
            for (int i = 0; i < 480; i++) {
                match.run(1 / 60f, stands, stands);
                EntityState part = guest.entities().get(MovingPart.FIRST_ID), me = guest.entities().get(guest.player());
                // The first news settle how late this line is.
                if (part == null || me == null || seen.size() < 90 && seen.add(new Vector3f(me.x(), me.y(), me.z())) && seen.size() < 90) continue;
                seen.add(new Vector3f(part.x(), part.y(), part.z()));
                int n = seen.size() - 1;
                worst = Math.max(worst, Math.abs(me.y() - part.y() - 0.4f));
                if (n > 93) jerk = Math.max(jerk, new Vector3f(seen.get(n - 2)).add(seen.get(n)).sub(seen.get(n - 1)).sub(seen.get(n - 1)).length());
            }
        }
        say("JOIN: over it " + worst + ", jerk " + jerk);
        assertTrue(worst < 0.03f && jerk < STOP / 2, worst + " " + jerk);
    }

    /** Nothing goes through for two seconds and a half, and then all of it at once: whoever stands on something that goes on by itself sees nothing of it. */
    @Test
    void aLongCut() {
        for (String kind : new String[] {"flat", "leaning", "vertical"}) {
            Ride ride = ride(platform(kind), new Lagged.Net(50, 12, 2500), 40);
            say("CUT " + kind + ": " + ride);
            assertTrue(ride.slides < 0.03f && ride.corrected < 0.03f && ride.jerk < 0.02f && ride.floorJerk < 0.02f, kind + ": " + ride);
        }
    }

    /** Many fall or are taken on a platform in a long match, and nobody remembers them for ever. */
    @Test
    void whoIsGoneFromAPlatformIsForgotten() throws ReflectiveOperationException {
        Scene scene = platform("flat");
        Foe foe = FreeLevels.put(scene, "minion", 4.5f, 0.6f, 8.4f, 0).add(new Foe());
        foe.entity().remove(foe.entity().get(Spawner.class));
        foe.speed = 0;
        foe.damage = 0;
        foe.health = 10;
        Lagged match = new Lagged(scene);
        match.join(new Lagged.Net(100, 0, 0));
        Lagged.Guest guest = (client, me) -> new float[] {0, 0};
        var field = HeroPredictor.class.getDeclaredField("riders");
        field.setAccessible(true);
        java.util.Map<?, ?> riders = (java.util.Map<?, ?>) field.get(match.predictors.getFirst());
        match.run(4, guest);
        int id = match.game.entities().stream().filter(DepthsBot::enemy).findFirst().orElseThrow().id();
        assertTrue(riders.containsKey(id), "it is seen where the platform is");
        match.run(12, (client, me) -> new float[] {0, 0, match.frame % 40 < 20 ? CrystalDepthsGame.ATTACK : 0});
        assertTrue(match.game.entities().stream().noneMatch(DepthsBot::enemy), "it fell: " + match.game.entities());
        assertFalse(riders.containsKey(id));
    }

    /** A rival pushes a guest with a shield. What the guest sees goes on from there, and ends where the server has it. */
    @Test
    void aRivalPushesSmoothly() {
        for (Lagged.Net net : NETS) {
            Scene level = TeamsTest.hall(Goal.FALLS, goal -> goal.points = 50);
            QuestTest.put(level, 0, 0, HeroKind.made("Guardian", "", "shield", 1000, 1, 500, 50, 1, 1, Ability.BASH, null, "stone_sword"));
            Lagged match = new Lagged(level);
            GameClient pushed = match.join(net), rival = match.join(new Lagged.Net(20, 5, 0));
            int[] tick = {0};
            float[] most = {0}, went = {0};
            EntityState[] last = {null, null};
            match.run(26, new Lagged.Guest() {
                @Override
                public float[] input(GameClient client, EntityState me) {
                    return new float[] {0, 0, client.stats().containsKey("gather") ? Orders.order(Orders.TEAM, Orders.READY, 0) : 0};
                }

                @Override
                public void frame(GameClient client) {
                    EntityState me = client.entities().get(client.player());
                    if (client.stats().containsKey("gather")) return;
                    if (last[0] != null && client.stats().getOrDefault("respawn", 0f) <= 0 && me.health() > 0) {
                        most[0] = Math.max(most[0], Lagged.apart(last[0], me));
                        went[0] += Lagged.apart(last[0], me);
                    }
                    last[0] = me;
                }
            }, (client, me) -> {
                if (client.stats().containsKey("gather")) return new float[] {0, 0, Orders.order(Orders.TEAM, Orders.READY, 0)};
                EntityState other = client.entities().get(pushed.player());
                float x = other.x() - me.x(), z = other.z() - me.z(), far = (float) Math.hypot(x, z);
                // Three seconds of rest at the end.
                if (tick[0]++ > 22 * 30) return new float[] {0, 0, 0};
                return new float[] {far > 0.5f ? x / far : 0, far > 0.5f ? z / far : 0, far < 3 && tick[0] % 40 < 20 ? CrystalDepthsGame.SPIN : 0};
            });
            EntityState real = match.real(pushed.player()), seen = pushed.entities().get(pushed.player());
            say("pushed by a rival, " + net + ": " + went[0] + " m, the largest step " + most[0] + ", ends " + Lagged.apart(real, seen) + " m away");
            assertTrue(went[0] > 0.5f, net + ": nobody pushed");
            assertTrue(Lagged.apart(real, seen) < 0.05f, net + ": it ends somewhere else");
            // What the push itself is in the first tick of the match. It would be two metres if the news were only believed.
            assertTrue(most[0] < 0.5f, net + ": it leaps " + most[0]);
        }
    }
}
