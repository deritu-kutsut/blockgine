package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.deritu.blockgine.input.InputMap;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.scene.Scene;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Jumping: how high, who may, the same here and on the server, over gaps and onto ledges, and what the check says of them. */
class JumpTest {
    /** Islands over nothing, from west to east. Each one is {@code gap} metres after the last, and {@code up} higher. */
    static Scene islands(float jump, float gap, float up) {
        Scene scene = new Scene();
        float x = 0;
        for (int i = 0; i < 5; i++) {
            FreeLevels.wall(scene, x, i * up - 1, 0, x + 5, i * up, 5);
            x += 5 + gap;
        }
        Level.area(scene, 0, x / 2, -2, 2.5f, x + 4, 12).height = 20;
        FreeLevels.put(scene, "start", 2, 0, 2.5f, 0);
        Goal goal = QuestTest.goal(scene, "Race");
        goal.jump = jump;
        goal.view = "Side";
        var end = scene.create("end");
        end.transform.position.set(x - gap - 2, 4 * up, 2.5f);
        end.add(new Checkpoint());
        return scene;
    }

    private static final class One {
        final PhysicsWorld world = new PhysicsWorld();
        final Body body = PlayerMotion.body();
        final PlayerMotion.Dodge dodge = new PlayerMotion.Dodge();
        final PlayerMotion.Skills skills = new PlayerMotion.Skills();

        One(float metres) {
            world.addStatic(new dev.deritu.blockgine.physics.Box(-5, -1, -5, 5, 0, 5));
            skills.jump = PlayerMotion.jump(metres);
        }

        int step(float x, int buttons) {
            return PlayerMotion.step(world, body, dodge, skills, 1, new InputCommand(1, x, 0, 0, buttons), 1 / 30f);
        }
    }

    @Test
    void asHighAsItSays() {
        for (float metres : new float[] {0.5f, 1.5f, 4}) {
            One one = new One(metres);
            one.step(0, 0);
            float top = 0;
            assertEquals(PlayerMotion.JUMPED, one.step(0, CrystalDepthsGame.JUMP));
            for (int i = 0; i < 60; i++) {
                top = Math.max(top, one.body.position.y);
                assertEquals(0, one.step(0, one.body.position.y > 0.2f ? CrystalDepthsGame.JUMP : 0), "not in the air");
            }
            assertEquals(metres, top, 0.03f);
            assertEquals(0, one.body.position.y, 0.001f);
        }
        One none = new One(0);
        none.step(0, 0);
        for (int i = 0; i < 10; i++) assertEquals(0, none.step(0, CrystalDepthsGame.JUMP));
        assertEquals(0, none.body.position.y, 0.001f);
    }

    @Test
    void theEdgeForgivesALittleAndOneButtonDoesBoth() {
        One one = new One(1.5f);
        one.body.position.set(4.9f, 0, 0);
        // The body is over the edge until it is 5.4 metres away.
        while (one.body.position.x <= 5.4f) one.step(1, 0);
        one.step(1, 0);
        assertTrue(one.body.position.y < 0);
        assertEquals(PlayerMotion.JUMPED, one.step(1, CrystalDepthsGame.JUMP | CrystalDepthsGame.DODGE), "a moment late");
        assertFalse(one.dodge.active());
        assertEquals(PlayerMotion.DODGED, one.step(1, CrystalDepthsGame.JUMP | CrystalDepthsGame.DODGE), "in the air the same button dodges");
        One late = new One(1.5f);
        late.body.position.set(4.9f, 0, 0);
        while (late.body.position.x <= 5.4f) late.step(1, 0);
        for (int i = 0; i < 4; i++) late.step(1, 0);
        assertEquals(0, late.step(1, CrystalDepthsGame.JUMP));
    }

    @Test
    void theOthersSeeWhatThePlayerSees() {
        for (Lagged.Net net : new Lagged.Net[] {new Lagged.Net(0, 0, 0), new Lagged.Net(100, 25, 0), new Lagged.Net(200, 50, 0)}) {
            Lagged match = new Lagged(QuestTest.hall0(1.5f));
            match.join(net);
            float[] most = new float[2];
            match.run(12, new Lagged.Guest() {
                EntityState before;
                int ticks;

                @Override
                public void before(GameClient client) {
                    before = client.entities().get(client.player());
                }

                @Override
                public float[] input(GameClient client, EntityState me) {
                    ticks++;
                    if (ticks > 60 && before != null) most[0] = Math.max(most[0], Lagged.apart(before, me));
                    most[1] = Math.max(most[1], me.y());
                    return new float[] {(float) Math.sin(ticks / 20f), 0.3f * (float) Math.cos(ticks / 13f), ticks % 25 == 0 ? CrystalDepthsGame.JUMP : 0};
                }
            });
            assertTrue(most[0] < 0.05f, net + ": corrected " + most[0]);
            assertEquals(1.5f, most[1], 0.05f);
        }
    }

    @Test
    void botsJumpFromIslandToIsland() {
        for (Scene level : new Scene[] {islands(1.5f, 2.6f, 0), islands(1.5f, 1.5f, 1.2f), islands(1.5f, 1.8f, -1)}) for (int players = 1; players <= 2; players++) {
            float[] end = QuestTest.bots(level, players, 60);
            assertEquals(1, end[0], "after " + end[1] + " with " + players);
        }
    }

    private static boolean reached(Scene level) {
        return LevelCheck.of(level, Level.serializer(), List.of(), model -> true, model -> List.of(), sound -> true).stream().noneMatch(problem -> problem.text().contains("cannot reach"));
    }

    @Test
    void theCheckKnowsHowFarTheyJump() {
        assertTrue(reached(islands(1.5f, 2.6f, 0)));
        assertTrue(reached(islands(1.5f, 1.5f, 1.2f)));
        assertFalse(reached(islands(0, 1.5f, 1.2f)), "without a jump nobody gets up");
        assertFalse(reached(islands(1.5f, 1.5f, 2.6f)), "too high");
        assertFalse(reached(islands(1.5f, 12, 0)), "too far");
        assertFalse(reached(islands(0, 6, 0)));
    }

    @Test
    void theKeyIsThatOfTheDodgeOnlyWhereNobodyJumps() {
        InputMap input = DepthsApp.bind(new InputMap());
        input.press("key.space");
        assertTrue(input.pressed("dodge"));
        assertFalse(input.pressed("jump"));
        input.releaseAll();
        DepthsApp.jumping(input, true);
        input.press("key.space");
        assertFalse(input.pressed("dodge"));
        assertTrue(input.pressed("jump"));
        assertEquals("pad.a", input.pads("jump").iterator().next());
        assertEquals(Set.of("key.shift"), input.inputs("dodge"));
        input.choose("dodge", false, "key.n");
        DepthsApp.jumping(input, false);
        assertEquals(Set.of("key.n"), input.inputs("dodge"), "what the player chose stays");
    }
}
