package dev.deritu.blockgine.logic;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.blocks.GridSolids;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.physics.Volume;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Liquids, zones that push and boxes with signals and with what moves. */
class VolumesTest {
    private static final float TICK = 1 / 30f;

    private final Scene scene = new Scene();
    private final PhysicsWorld world = new PhysicsWorld();
    private final Body player = new Body(0.8f, 1.8f);
    private final List<String> log = new ArrayList<>();
    private LevelLogic logic;

    private Entity at(String name, float x, float y, float z) {
        Entity entity = scene.create(name);
        entity.transform.position.set(x, y, z);
        return entity;
    }

    private void start() {
        world.addStatic(new Box(-50, -1, -50, 50, 0, 50));
        player.manual = player.pushes = player.climbs = true;
        logic = new LevelLogic(scene, world, new LevelLogic.Host() {
            public void hurt(Body body, float damage) {}

            public void message(Entity entity) {}

            public void signal(String name) {
                log.add(name);
            }

            public void happened(String name, Entity entity) {}
        });
    }

    private void run(float seconds, float x) {
        for (float t = 0; t < seconds; t += TICK) {
            player.velocity.x = x;
            player.velocity.z = 0;
            world.move(player, TICK);
            logic.tick(TICK, List.of(player));
            world.step(TICK);
        }
    }

    @Test
    void aBoxHoldsAButtonDownAndASignalPutsItBack() {
        Pushable box = at("box", 2, 0, 0).add(new Pushable());
        box.reset = "again";
        box.then = "back";
        Trigger button = at("button", 5, 0, 0).add(new Trigger());
        button.width = button.depth = 0.5f;
        button.signal = "down";
        button.leave = "up";
        button.repeat = true;
        start();
        run(1.3f, 5.5f);
        run(1, -5.5f);
        assertTrue(log.contains("down") && !log.contains("up"), "" + log);
        // Somebody is in its place: it waits.
        player.position.set(2, 0, 0);
        logic.send("again", 0);
        run(0.5f, 0);
        assertFalse(log.contains("back"));
        player.position.set(0, 0, 3);
        run(0.2f, 0);
        assertTrue(log.contains("back") && log.contains("up"), "" + log);
        EntityState state = logic.states().getLast();
        assertEquals(PushedBox.TYPE, state.type());
        assertEquals(2, state.x(), 0);
    }

    @Test
    void theClientKnowsWhatIsOnAndWhereItIsCarried() {
        Entity raft = at("raft", 0, 0, 0);
        Mover mover = raft.add(new Mover());
        mover.turn = 90;
        mover.moveY = 2;
        Entity hanging = at("wind", 3, 0, 0);
        hanging.parent(raft);
        Push push = hanging.add(new Push());
        push.on = "blow";
        push.followTurn = true;
        push.pushX = 4;
        Liquid lake = at("lake", 20, 0, 0).add(new Liquid());
        lake.off = "dry";
        start();
        PhysicsWorld other = new PhysicsWorld();
        List<MovingPart> parts = MovingPart.of(scene, other);
        LevelVolumes copy = new LevelVolumes(scene, other, parts);
        run(0.1f, 0);
        logic.send("blow", 0);
        logic.send("dry", 0);
        run(2, 0);
        for (EntityState state : logic.states()) {
            copy.copy(state);
            for (MovingPart part : parts) if (part.id == state.id()) part.copy(state);
        }
        copy.follow();
        Volume wind = copy.all.stream().filter(one -> one.zone == push).findFirst().orElseThrow().volume, real = world.volumes().stream().filter(v -> v.kind == Volume.Kind.WIND).findFirst().orElseThrow();
        assertTrue(wind.enabled);
        assertEquals(real.box, wind.box);
        assertEquals(2, wind.box.minY(), 0.01f);
        assertEquals(-4, wind.push.z, 0.01f);
        assertFalse(copy.all.stream().filter(one -> one.zone == lake).findFirst().orElseThrow().volume.enabled);
    }

    @Test
    void aPlankThatLeansRidesWithWhoStandsOnIt() {
        Entity lift = at("lift", 0, 0.5f, 0);
        lift.transform.rotation.rotateZ((float) Math.toRadians(15));
        lift.add(new BoxCollider(6, 0.3f, 6)).lean = true;
        Mover mover = lift.add(new Mover());
        mover.turn = 180;
        mover.moveY = 3;
        mover.seconds = 3;
        mover.on = "go";
        start();
        player.position.set(1.5f, 3, 0);
        run(1, 0);
        float over = player.position.y;
        assertTrue(over > 1.1f, "" + over);
        logic.send("go", 0);
        run(4, 0);
        assertEquals(over + 3, player.position.y, 0.05f);
        assertEquals(-1.5f, player.position.x, 0.1f);
    }

    @Test
    void blocksOnlyWorkWhereTheGridSaysSo() {
        BlockGrid grid = at("blocks", 0, 0, 0).add(new BlockGrid());
        for (int x = 0; x < 4; x++) for (int y = 0; y < 3; y++) for (int z = 0; z < 4; z++) grid.set(x, y, z, "minecraft:water");
        grid.set(6, 0, 0, "minecraft:lava");
        grid.set(8, 0, 0, "minecraft:ladder[facing=west]");
        assertTrue(GridSolids.volumes(grid).isEmpty(), "the levels from before");
        grid.swimAndClimb = true;
        Scene read = new SceneSerializer().read(new SceneSerializer().write(scene));
        List<Volume> volumes = GridSolids.volumes(read.all(BlockGrid.class).getFirst());
        assertEquals(4, volumes.size());
        assertEquals(new Box(0, 0, 0, 4, 2, 4), volumes.stream().filter(v -> v.kind == Volume.Kind.WATER && v.box.minY() == 0).findFirst().orElseThrow().box);
        assertEquals(2.875f, (float) volumes.stream().filter(v -> v.kind == Volume.Kind.WATER).mapToDouble(v -> v.box.maxY()).max().orElseThrow(), 1e-5f);
        assertTrue(volumes.stream().anyMatch(v -> v.kind == Volume.Kind.LAVA && v.harm > 0));
        assertTrue(volumes.stream().anyMatch(v -> v.kind == Volume.Kind.LADDER));
    }

    /** Each one is where the other has to go. */
    @Test
    void twoBoxesThatTookEachOthersPlaceGoBackTogether() {
        for (float x : new float[] {2, 6}) at("box " + x, x, 0, 3).add(new Pushable()).reset = "again";
        start();
        List<PushedBox> boxes = logic.boxes;
        boxes.get(0).crate.put(50, 0, 3);
        boxes.get(1).crate.put(2, 0, 3);
        boxes.get(0).crate.put(6, 0, 3);
        run(0.1f, 0);
        logic.send("again", 0);
        run(0.5f, 0);
        assertEquals(2, boxes.get(0).crate.body.position.x, 0);
        assertEquals(6, boxes.get(1).crate.body.position.x, 0);
    }

    /** Somebody who builds a level leaves it a hair inside of the floor, from where it comes out as soon as the match begins. */
    @Test
    void aBoxThatBeginsAHairInsideTheFloorGoesBackToo() {
        at("box", 2, -0.002f, 3).add(new Pushable()).reset = "again";
        start();
        PushedBox box = logic.boxes.getFirst();
        run(0.1f, 0);
        box.crate.put(8, 0, 3);
        logic.send("again", 0);
        run(0.5f, 0);
        assertEquals(2, box.crate.body.position.x, 0);
        assertEquals(0, box.crate.body.position.y, 0.001f);
    }

    /** Who arrives stands there, and does not go on flying as the pad before threw them. */
    @Test
    void aTeleporterEndsTheFlight() {
        Teleporter teleporter = at("in", 0, 0, 0).add(new Teleporter());
        Entity out = at("out", 20, 0, 0);
        teleporter.to = out.name;
        start();
        player.flung.set(20, 0, 0);
        run(2, 0);
        assertEquals(20, player.position.x, 0.05f);
    }
}
