package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.LocalConnection;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.List;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** A level with ramps, as it is played. */
class RampTest {
    private static final float STEP = 1 / 30f;

    static Entity ramp(Scene scene, float x, float y, float z, float yaw, float degrees, float length, float width) {
        Entity entity = scene.create("ramp");
        entity.transform.position.set(x, y, z);
        entity.transform.rotation.rotationY(yaw).rotateX((float) -Math.toRadians(degrees));
        BoxCollider box = entity.add(new BoxCollider(width, 0.5f, length));
        box.offsetY = -0.5f;
        box.offsetZ = length / 2;
        box.lean = true;
        return entity;
    }

    /** One room of 32 metres. From x 16 on it is three metres higher, and a ramp of 30 degrees goes there along the wall in the north. */
    private static Scene level() {
        Scene scene = Level.blank(1);
        FreeLevels.wall(scene, 16, 0, -4, 32, 3, 20);
        ramp(scene, 16 - 3 / (float) Math.tan(Math.toRadians(30)), 0, 0, (float) Math.PI / 2, 30, 6, 2);
        for (Spawner spawner : scene.all(Spawner.class)) if (spawner.kind.equals("altar") || spawner.kind.equals("chest")) spawner.entity().transform.position.y = 3;
        return scene;
    }

    private static EntityState first(List<EntityState> all, String type) {
        return all.stream().filter(e -> e.type().equals(type)).findFirst().orElseThrow(() -> new AssertionError(type + " is not in " + all));
    }

    /** The way of the enemies goes round by the ramp, up and down, and not over one that is too steep. */
    @Test
    void theWayGoesUpTheRamp() {
        for (boolean steep : new boolean[] {false, true}) {
            Scene scene = level();
            if (steep) {
                scene.entities().stream().filter(e -> e.name.equals("ramp")).findFirst().orElseThrow().remove();
                ramp(scene, 16 - 3 / (float) Math.tan(Math.toRadians(50)), 0, 0, (float) Math.PI / 2, 50, 3.9f, 2);
            }
            PhysicsWorld world = Level.physics(scene);
            Ways ways = new Ways(world, 0.8f, 1.8f);
            for (Vector3f[] both : new Vector3f[][] {{new Vector3f(4, 0, 14), new Vector3f(24, 3, 14)}, {new Vector3f(24, 3, 14), new Vector3f(4, 0, 14)}}) {
                Ways.Trail trail = ways.trail(20_000);
                while (!trail.known()) {
                    ways.work(5000);
                    trail.follow(both[1]);
                }
                Body body = new Body(0.8f, 1.8f);
                body.position.set(both[0]);
                world.move(body, STEP);
                if (steep && both[0].y == 0) {
                    ways.work(100);
                    assertNull(trail.from(body.position));
                    continue;
                }
                for (int i = 0; body.position.distance(both[1]) > 0.6f; i++) {
                    assertTrue(i < 30 * 30, "it stays at " + body.position);
                    ways.work(100);
                    Vector3f next = trail.from(body.position);
                    if (next == null) next = both[1];
                    Vector3f way = new Vector3f(next).sub(body.position).mul(1, 0, 1);
                    if (way.length() > 3 * STEP) way.normalize(3);
                    else way.div(STEP);
                    body.velocity.x = way.x;
                    body.velocity.z = way.z;
                    world.move(body, STEP);
                    if (!steep && body.position.x > 11.5f && body.position.x < 15 && body.position.z < 1) assertTrue(body.onGround);
                }
            }
        }
    }

    /** An enemy goes up to a hero who only stands there. */
    @Test
    void anEnemyComesUp() {
        Scene scene = Level.free();
        FreeLevels.wall(scene, 0, 0, 7, 12, 3, 12);
        ramp(scene, 1.8f, 0, 7 - 3 / (float) Math.tan(Math.toRadians(30)), 0, 30, 6, 2);
        FreeLevels.put(scene, "warrior", 9, 0, 3, 0);
        scene.all(Spawner.class).stream().filter(s -> s.kind.equals("start")).findFirst().orElseThrow().entity().transform.position.set(9, 3, 9);
        CrystalDepthsGame game = new CrystalDepthsGame(scene, new Progress(), p -> {});
        game.join(1, "Ana");
        float highest = 0;
        for (int i = 0; i < 30 * 25 && highest < 2.99f; i++) {
            game.tick(STEP);
            highest = Math.max(highest, first(game.entities(), "warrior").y());
        }
        assertEquals(3, highest, 0.01f);
    }

    /** Up, down, sideways and dodging, with latency: the client never has to correct what it shows. */
    @Test
    void theClientPredictsRampsLikeTheServer() {
        Scene scene = level();
        // Wide enough to turn and dodge on it.
        scene.entities().stream().filter(e -> e.name.equals("ramp")).forEach(e -> e.get(BoxCollider.class).width = 5);
        String file = Level.serializer().write(scene);
        long[] now = {0};
        GameServer server = new GameServer(new CrystalDepthsGame(Level.serializer().read(file), new Progress(), p -> {}), 30, DepthsAssets.open(), List.of());
        LocalConnection[] pair = LocalConnection.pair(() -> now[0], 80, 20);
        server.accept(pair[0]);
        GameClient client = new GameClient(pair[1], CrystalDepthsGame.VERSION, "Ana", "", new HeroPredictor(() -> Level.serializer().read(file)), null);
        float[][] ways = {{9, 0}, {21, 0}, {13, 0.4f}, {13, -0.4f}, {21, 0.3f}, {21, 3}, {8, 3}, {8, 0}, {20, -0.5f}};
        float highest = 0, worst = 0;
        int next = 0, ticks = 0;
        for (; next < ways.length && ticks < 30 * 60; ticks++) {
            now[0] += 33;
            server.tick();
            EntityState before = client.entities().get(client.player());
            client.poll();
            EntityState me = client.entities().get(client.player());
            client.advance(STEP);
            if (me == null) continue;
            if (before != null) worst = Math.max(worst, new Vector3f(before.x(), before.y(), before.z()).distance(me.x(), me.y(), me.z()));
            highest = Math.max(highest, me.y());
            float dx = ways[next][0] - me.x(), dz = ways[next][1] - me.z(), far = (float) Math.hypot(dx, dz);
            if (far < 0.4f) next++;
            else client.input(dx / far, dz / far, 0, ticks % 50 == 0 ? CrystalDepthsGame.DODGE : 0);
        }
        assertEquals(ways.length, next, "it did not get to " + (next < ways.length ? ways[next][0] + " " + ways[next][1] : "") + ", worst " + worst + ", it is at " + client.entities().get(client.player()));
        assertEquals(3, highest, 0.01f);
        assertTrue(worst < 1e-3f, "worst correction " + worst);
    }

    /** What the server and each client build from the same file is the same to the last bit. */
    @Test
    void eachSideBuildsTheSameBoxes() {
        Scene scene = level();
        String file = Level.serializer().write(scene);
        for (BoxCollider box : scene.all(BoxCollider.class)) assertEquals(box.box(), Level.serializer().read(file).entity(box.entity().id()).get(BoxCollider.class).box());
    }
}
