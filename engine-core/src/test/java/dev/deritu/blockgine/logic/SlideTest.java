package dev.deritu.blockgine.logic;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.script.ScriptException;
import dev.deritu.blockgine.script.Thing;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** The ways that scripts give, in the match and as its guests hear of them. */
class SlideTest {
    private static final float TICK = 1 / 30f;

    /** A match with one player next to a platform, who hears {@code far} ticks late. */
    private static final class Match implements LevelLogic.Host, ScriptWorld {
        final PhysicsWorld world = new PhysicsWorld();
        final Body player = new Body(0.8f, 1.8f);
        final LevelLogic logic;
        int far;

        Match(String text, boolean loop) {
            Scene scene = new Scene();
            Entity platform = scene.create("platform");
            platform.add(new BoxCollider(4, 0.4f, 4)).followTurn = true;
            Mover mover = platform.add(new Mover());
            mover.on = "go";
            mover.off = "back";
            mover.moveZ = 3;
            mover.seconds = 1;
            mover.loop = loop;
            scene.create("script").add(new Script()).text = text;
            player.manual = true;
            player.position.set(3, 0, 0);
            logic = new LevelLogic(scene, world, this);
        }

        EntityState tick() {
            logic.tick(TICK, List.of(player));
            return state();
        }

        EntityState state() {
            return logic.states().getFirst();
        }

        @Override
        public int delay(Body body) {
            return far;
        }

        @Override
        public ScriptWorld scripts() {
            return this;
        }

        @Override
        public void hurt(Body body, float damage) {}

        @Override
        public void message(Entity entity) {}

        @Override
        public void signal(String name) {}

        @Override
        public void happened(String name, Entity entity) {}

        @Override
        public List<Thing> players() {
            return List.of();
        }

        @Override
        public Body body(Thing thing) {
            return null;
        }

        @Override
        public float health(Thing thing) {
            return 0;
        }

        @Override
        public void show(String text, float seconds) {}

        @Override
        public void sound(String name, Vector3f at) {}

        @Override
        public void particles(String name, Vector3f at, int count) {}

        @Override
        public void failed(Entity entity, ScriptException why) {
            throw why;
        }

        @Override
        public boolean hurt(Thing thing, float amount) {
            return false;
        }

        @Override
        public boolean heal(Thing thing, float amount) {
            return false;
        }
    }

    /** The ticks until it moves for the first time. */
    private static int begins(Match match) {
        for (int i = 1; i < 60; i++) if (match.tick().x() != 0) return i;
        return -1;
    }

    @Test
    void itOnlyWaitsForWhoIsFarAwayAndNextToIt() {
        String text = "on start\n  move(\"platform\", 0 - 5, 0, 0, 2)\nend\n";
        Match alone = new Match(text, false), late = new Match(text, false), away = new Match(text, false), very = new Match(text, false);
        late.far = 9;
        away.far = 9;
        away.player.position.set(30, 0, 0);
        very.far = 1000;
        int now = begins(alone);
        assertEquals(now, begins(away));
        assertEquals(now + 9, begins(late));
        assertEquals(now + MovingPart.MOST_CHANGE, begins(very));
    }

    /** What goes somewhere else all the time never waits, says nothing and arrives where it should. */
    @Test
    void whatMovesInEveryTickBeginsAtOnce() {
        for (String seconds : new String[] {"0", "2"}) {
            String text = "on start\n  while true\n    move(\"platform\", 0 - time(), 0, 0, " + seconds + ")\n    wait 0.01 seconds\n  end\nend\n";
            Match alone = new Match(text, false), late = new Match(text, false);
            late.far = 9;
            Set<String> said = new HashSet<>();
            for (int i = 0; i < 150; i++) {
                EntityState a = alone.tick(), b = late.tick();
                if (i > 4) said.add(b.animation());
                // Those of two seconds hardly begin each time, and the first of them waited for a tick.
                assertEquals(a.x(), b.x(), 0.01f, seconds + " in " + i);
            }
            assertEquals(Set.of("solid"), said);
        }
    }

    /** Two moves that come soon one after the other both happen, in their order, although both wait. */
    @Test
    void nothingIsLeftOut() {
        Match match = new Match("on start\n  move(\"platform\", 0 - 2, 0, 0, 0.26)\n  wait 0.3 seconds\n  move(\"platform\", 0, 1, 0, 0.3)\nend\n", false);
        match.far = 15;
        float least = 0;
        for (int i = 0; i < 60; i++) least = Math.min(least, match.tick().x());
        assertEquals(-2, least, 0.05f);
        assertEquals(0, match.state().x());
        assertEquals(1, match.state().y());
    }

    /** At any moment, while it waits too, a match that is saved goes on to the same place, and the guests hear the same of it. */
    @Test
    void aSavedMatchGoesOn() {
        String text = "on start\n  move(\"platform\", 0 - 5, 2, 0, 2)\n  turn(\"platform\", 90, 3)\n  wait 1 second\n  move(\"platform\", 0, 1, 0, 2)\nend\n";
        for (int moment = 1; moment < 100; moment += 3) {
            Match first = new Match(text, false), second = new Match(text, false);
            first.far = second.far = moment % 2 == 0 ? 9 : 0;
            for (int i = 0; i < moment; i++) first.tick();
            Gson gson = new Gson();
            second.logic.restore(gson.fromJson(gson.toJson(first.logic.save()), LevelLogic.State.class));
            assertEquals(first.state().x(), second.state().x(), 1e-5f, "at " + moment);
            for (int i = 0; i < 180; i++) {
                EntityState a = first.tick(), b = second.tick();
                if (first.far == 0) assertEquals(a, b, "at " + moment + " after " + i);
            }
            assertEquals(1, second.state().y(), 1e-5f, "at " + moment);
            assertEquals(0, second.state().x(), 1e-5f, "at " + moment);
            assertEquals(Math.PI / 2, second.state().yaw(), 1e-5, "at " + moment);
        }
    }

    /** It is said when it begins and when it ends, and nothing else of it changes. */
    @Test
    void itTravelsOnce() {
        Match match = new Match("on start\n  move(\"platform\", 0 - 5, 2, 0, 2)\nend\n", false);
        match.far = 9;
        List<String> said = new ArrayList<>();
        for (int i = 0; i < 120; i++) {
            String now = match.tick().animation();
            if (said.isEmpty() || !said.getLast().equals(now)) said.add(now);
        }
        // That it is going to begin, that it goes, and nothing more.
        assertEquals(3, said.size(), said.toString());
        assertEquals("solid", said.getLast());
        assertTrue(said.stream().allMatch(one -> one.length() < 80), said.toString());
    }

    private static MovingPart guest(boolean loop) {
        Scene scene = new Scene();
        Entity platform = scene.create("platform");
        platform.add(new BoxCollider(4, 0.4f, 4)).followTurn = true;
        Mover mover = platform.add(new Mover());
        mover.on = "go";
        mover.moveZ = 3;
        mover.seconds = 1;
        mover.loop = loop;
        return MovingPart.of(scene, new PhysicsWorld()).getFirst();
    }

    @Test
    void aGuestBelievesNoNonsense() {
        String good = "m 0 0 0 5 0 0 2.0 1 0 1 0 0 1.0";
        MovingPart part = guest(false);
        part.copy(new EntityState(part.id, MovingPart.TYPE, 0, 0, 0, 0, 0, "solid " + good, 0, 0));
        assertNotNull(part.shift);
        for (String bad : List.of("m", "x " + good, good + " ", good + " m", "m NaN 0 0 5 0 0 2 0", "m 0 0 0 1e30 0 0 2 0", "m 0 0 0 5 0 0 0 0", "m 0 0 0 5 0 0 -1 0", "m 0 0 0 5 0 0 Infinity 0", "m 0 0 0 5 0 0 1e9 0",
                "m 0 0 0 5 0 0 2 4", "m 0 0 0 5 0 0 2 -1", "m 0 0 0 5 0 0 2 99999999999", "m 0 0 0 5 0 0 2 1", "m 0 0 0 5 0 0 2 1 -4 1 0 0 1", "m 0 0 0 5 0 0 2 1 9999 1 0 0 1", "m 0 0 0 5 0 0 2 2 5 1 0 0 1 2 1 0 0 1", (good + " ").repeat(100), "\uFFFF ".repeat(50))) {
            part.copy(new EntityState(part.id, MovingPart.TYPE, 0, 0, 0, 0, 0, "solid " + good, 0, 0));
            part.copy(new EntityState(part.id, MovingPart.TYPE, 0, 0, 0, 0, 1e6f, "solid " + bad, 0, 0));
            assertNull(part.shift, bad);
            assertNull(part.spin, bad);
        }
    }

    /** A signal starts what a script left somewhere else: until it moves nobody knows from where, and that is no reason to fail. */
    @Test
    void aSignalAfterAScript() {
        Match match = new Match("on start\n  move(\"platform\", 0 - 2, 0, 0, 1)\n  wait 2 seconds\n  send \"go\"\nend\n", false);
        match.far = 10;
        MovingPart part = guest(false);
        PartsAhead ahead = new PartsAhead(new PhysicsWorld(), List.of(part));
        for (int i = 0; i < 150; i++) {
            part.copy(match.tick());
            ahead.news(7, match.player);
            ahead.begin(match.player, TICK);
            for (int k = 0; k < 8; k++) ahead.step(match.player, TICK);
            assertTrue(part.offset.isFinite() && part.offset.length() < 5, "at " + i + ": " + part.offset);
        }
        assertEquals(3, part.offset.z, 1e-4f);
    }

    /**
     * Whatever a match says, or somebody makes of it, a guest goes on from there without an end or a place that is none. And from what an honest one says they get to where the match
     * will be, with signals and scripts at the same time, as long as neither changes its mind.
     */
    @Test
    void aGuestGoesOnAsTheMatch() {
        Random random = new Random(5);
        String[] words = {"m", "t", "0", "5", "-20000", "3600", "0.05", "1", "2", "3", "30", "1e4", "NaN", ""};
        int compared = 0;
        for (int game = 0; game < 200; game++) {
            StringBuilder text = new StringBuilder("on start\n");
            for (int i = 0; i < 4; i++) {
                text.append(random.nextBoolean() ? "  move(\"platform\", 0 - " + random.nextInt(8) + ", " + random.nextInt(3) + ", 0, " : "  turn(\"platform\", " + random.nextInt(180) + ", ").append(random.nextInt(1, 30) / 10f).append(")\n");
                if (random.nextInt(8) > 0) text.append("  wait ").append(random.nextInt(3, 20) / 10f).append(" seconds\n");
                if (game % 4 == 0 && random.nextBoolean()) text.append(random.nextBoolean() ? "  send \"go\"\n" : "  send \"back\"\n");
            }
            Match match = new Match(text + "end\n", game % 5 == 0);
            match.far = 10;
            PhysicsWorld world = new PhysicsWorld();
            MovingPart part = guest(game % 5 == 0);
            PartsAhead ahead = new PartsAhead(world, List.of(part));
            Body body = new Body(0.8f, 1.8f);
            List<EntityState> truth = new ArrayList<>();
            for (int i = 0; i < 240; i++) truth.add(match.tick());
            boolean lies = game % 2 == 1, told = true;
            // One that came right after another was not announced, so there it is only guessed.
            for (int i = 1; i < truth.size(); i++) told &= Math.abs(truth.get(i).x() - truth.get(i - 1).x()) + Math.abs(truth.get(i).y() - truth.get(i - 1).y()) + Math.abs(truth.get(i).yaw() - truth.get(i - 1).yaw()) == 0 || truth.get(i - 1).animation().length() > 5;
            if (told && !lies && game % 5 != 0 && !text.toString().contains("send")) compared++;
            for (int i = 0; i + 8 < truth.size(); i++) {
                EntityState now = truth.get(i);
                if (lies && random.nextInt(4) == 0) {
                    StringBuilder says = new StringBuilder(random.nextBoolean() ? "solid" : "open");
                    for (int k = random.nextInt(20); k > 0; k--) says.append(' ').append(words[random.nextInt(words.length)]);
                    now = new EntityState(now.id(), now.type(), now.x(), now.y(), now.z(), now.yaw(), random.nextInt(-10, 1_000_000), random.nextBoolean() ? now.animation() : says.toString(), random.nextInt(), random.nextInt(2));
                }
                part.copy(now);
                // Only what is close to the hero is worked out.
                body.position.set(now.x(), now.y() + 1, now.z());
                ahead.news(7, body);
                ahead.begin(null, TICK);
                for (int k = 0; k < 8; k++) ahead.step(null, TICK);
                assertTrue(part.offset.isFinite() && Float.isFinite(part.turn), text.toString());
                // The mover that goes at the same time as a script is only guessed.
                boolean known = told && !lies && game % 5 != 0 && !text.toString().contains("send") && i > 1;
                EntityState then = truth.get(i + 8);
                if (known) assertTrue(part.offset.distance(then.x(), then.y(), then.z()) < 0.02f && Math.abs(part.turn - then.yaw()) < 0.02f, game + " at " + i + ": " + part.offset + " " + part.turn + " and not " + then + " from " + now + "\n" + text);
            }
        }
        assertTrue(compared > 15, "only " + compared);
    }
}
