package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

/** What the window of the abilities shows in the middle. */
class AbilityStageTest {
    private static final float FRAME = 1 / 60f;
    private final Camera camera = new Camera();
    private final Scene document = new Scene();
    private int revision;

    private AbilityStage stage(Executor worker) {
        AbilityStage stage = new AbilityStage(DepthsAssets.open(), new Things(), worker, new Sight());
        stage.frame(camera);
        return stage;
    }

    private Entity ability(GameAbility made) {
        revision++;
        Entity entity = document.create("one");
        entity.add((GameAbility) Level.serializer().copy(made));
        return entity;
    }

    private void run(AbilityStage stage, Entity chosen, float seconds, Runnable each) {
        for (int i = 0; i < seconds / FRAME; i++) {
            stage.show(chosen, revision, camera, FRAME);
            stage.still();
            stage.draw();
            each.run();
        }
    }

    /** All that the palette has is seen, twice, with its particles, and nobody falls nor goes away. */
    @Test
    void eachOneIsUsedAgainAndAgain() {
        AbilityStage stage = stage(Runnable::run);
        for (var item : AbilityShelf.items(from -> (GameAbility) Level.serializer().copy(from), text -> text)) {
            Entity entity = document.create(item.name());
            item.fill().accept(entity);
            revision++;
            GameAbility ability = entity.get(GameAbility.class);
            List<AbilityStage.Take> takes = new ArrayList<>();
            int[] most = {0};
            float[] far = {0};
            run(stage, entity, 0.6f, () -> {});
            run(stage, entity, 17, () -> {
                if (!takes.contains(stage.take)) takes.add(stage.take);
                most[0] = Math.max(most[0], stage.view.particles.count());
                for (var state : stage.take.game().entities()) if (state.id() == 1) far[0] = Math.max(far[0], Math.abs(state.x()));
            });
            assertTrue(takes.size() >= 2, item.name() + " " + takes.size());
            assertTrue(takes.stream().allMatch(take -> take.of() == entity), item.name());
            assertTrue(most[0] > 5, item.name() + " leaves " + most[0]);
            if (ability.shape().ordinal() >= GameAbility.Shape.DASH.ordinal()) assertEquals(ability.range, far[0], 1.2f, item.name());
            else assertTrue(far[0] < 0.2f, item.name());
        }
    }

    /** A change is on screen in a moment, also one that makes no sense, and with nothing chosen the hero only waits. */
    @Test
    void aChangeIsSeenAtOnce() {
        AbilityStage stage = stage(Runnable::run);
        run(stage, null, 1, () -> {});
        assertNull(stage.take.ability());
        GameAbility made = new GameAbility();
        made.does.add(new GameAbility.Effect());
        Entity one = ability(made);
        run(stage, one, 0.4f, () -> {});
        assertEquals(GameAbility.Shape.AROUND, stage.take.ability().shape());
        one.get(GameAbility.class).shape = "Line";
        revision++;
        run(stage, one, 0.4f, () -> {});
        assertEquals(GameAbility.Shape.LINE, stage.take.ability().shape());
        GameAbility wild = one.get(GameAbility.class);
        for (String shape : GameAbility.SHAPES) {
            wild.shape = shape;
            wild.name = "";
            wild.range = wild.radius = wild.width = wild.prepare = wild.speed = Float.NaN;
            wild.stays = 1e30f;
            wild.howMany = Integer.MAX_VALUE;
            wild.does.getFirst().kind = "Call";
            wild.does.getFirst().calls = "nobody";
            wild.does.getFirst().seconds = Float.POSITIVE_INFINITY;
            revision++;
            run(stage, one, 3, () -> {});
            assertTrue(shape.equalsIgnoreCase(stage.take.ability().shape().name()), shape);
        }
    }

    /** Opening the window waits for nothing, and a frame makes no more garbage than one of a match. */
    @Test
    void itIsLight() throws Exception {
        var pool = Executors.newSingleThreadExecutor();
        try {
            AbilityStage stage = stage(pool);
            Entity one = ability(OwnAbilitiesTest.ability("Rain", GameAbility.Shape.POINTER, a -> a.stays = 5, OwnAbilitiesTest.effect(GameAbility.Does.HURT, e -> { })));
            long begins = System.nanoTime();
            stage.show(one, revision, camera, FRAME);
            stage.still();
            stage.draw();
            assertTrue(System.nanoTime() - begins < 50_000_000, "it waits for its view");
            for (int i = 0; i < 2000 && (stage.take == null || stage.take.ability() == null); i++) {
                run(stage, one, FRAME, () -> {});
                Thread.sleep(5);
            }
            assertNotNull(stage.take);
            run(stage, one, 20, () -> {});
            var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            long before = threads.getCurrentThreadAllocatedBytes(), slowest = 0, since = System.nanoTime();
            int frames = 1200;
            for (int i = 0; i < frames; i++) {
                long from = System.nanoTime();
                run(stage, one, FRAME, () -> {});
                slowest = Math.max(slowest, System.nanoTime() - from);
            }
            long each = (threads.getCurrentThreadAllocatedBytes() - before) / frames;
            System.out.println("Stage: " + each / 1024 + " KB and " + (System.nanoTime() - since) / frames / 1000 + " us in a frame, the slowest " + slowest / 1000 + " us");
            assertTrue(each < 200_000, each + " bytes in a frame");
        } finally {
            pool.shutdownNow();
        }
    }
}
