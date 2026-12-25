package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.editor.EditorHost.Problem;
import dev.deritu.blockgine.logic.Counter;
import dev.deritu.blockgine.logic.Hazard;
import dev.deritu.blockgine.logic.Liquid;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.Push;
import dev.deritu.blockgine.logic.Pushable;
import dev.deritu.blockgine.logic.PushedBox;
import dev.deritu.blockgine.logic.Relay;
import dev.deritu.blockgine.logic.ServerComponent;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.logic.Teleporter;
import dev.deritu.blockgine.logic.Timer;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class WayCheckTest {
    private static final String BLOCKED = "The players cannot reach it from where they start", UNBEATEN = "The players cannot fight it, so its room is never cleared",
            SOLID = "The players start inside something solid", VOID = "The players start with no floor below, and only fall";
    private static final String NO_BOX = "Neither the players nor a box can get onto it", HELD = "No box can be pushed onto it, so it stays down only while a player stands on it",
            CORNERED = "Pushed into a corner, this box never gets to {0} again, and no signal takes it back: give it one in Reset",
            DIVE = "The only way here is under water for more than the {0} seconds that the air lasts, even if they swim and dodge without a rest: it takes their health";
    private static final float STEP = 1 / 30f;
    /** One room of 32 x 24 metres, from z -4 to 20. The players start at 2.5, 6 and the altar is at 27, 8. */
    private Scene scene = Level.blank(1);

    private Entity put(String name, float x, float y, float z, Component... components) {
        Entity entity = scene.create(name);
        entity.transform.position.set(x, y, z);
        for (Component component : components) entity.add(component);
        return entity;
    }

    private Entity wall(float x) {
        return put("wall", x, 0, 8, new BoxCollider(1, 5, 24));
    }

    private static Trigger trigger(String signal) {
        Trigger trigger = new Trigger();
        trigger.signal = signal;
        return trigger;
    }

    private static Mover mover(String on, float x, float y, float z) {
        Mover mover = new Mover();
        mover.on = on;
        mover.moveX = x;
        mover.moveY = y;
        mover.moveZ = z;
        return mover;
    }

    private static Teleporter teleporter(String to) {
        Teleporter teleporter = new Teleporter();
        teleporter.to = to;
        return teleporter;
    }

    private Entity spawner(String kind) {
        return scene.all(Spawner.class).stream().filter(s -> s.kind.equals(kind)).findFirst().orElseThrow().entity();
    }

    private List<Problem> check() {
        return WayCheck.of(scene, Rooms.of(scene), List.of());
    }

    private void clear() {
        assertEquals(List.of(), check());
    }

    private void blames(String text, Entity... entities) {
        List<Problem> found = check();
        assertEquals(List.of(entities).stream().map(e -> text + " " + e.name + " " + e.id()).toList(), found.stream().map(p -> p.text() + " " + (p.entity() == null ? "" : p.entity().name + " " + p.entity().id())).toList());
        assertTrue(found.stream().noneMatch(Problem::error));
    }

    /** Takes out the floor between two places of the room. */
    private void gap(float from, float to) {
        for (Entity entity : List.copyOf(scene.entities())) if (entity.name.equals("Floor 0")) entity.remove();
        put("west", from / 2, -1, 8, new BoxCollider(from, 1, 24));
        put("east", (to + 32) / 2, -1, 8, new BoxCollider(32 - to, 1, 24));
        // Taking the crystal does not look at the height: from closer, somebody who falls under it has it.
        spawner("altar").transform.position.x = 31;
    }

    private Entity liquid(float x, float y, float width, float height, boolean lava) {
        Liquid liquid = new Liquid();
        liquid.lava = lava;
        liquid.width = width;
        liquid.height = height;
        liquid.depth = 24;
        return put("liquid", x, y, 8, liquid);
    }

    private Entity push(float x, float width, float height, float pushX, float pushY, boolean pad) {
        Push push = new Push();
        push.pad = pad;
        push.width = width;
        push.height = height;
        push.depth = 24;
        push.pushX = pushX;
        push.pushY = pushY;
        return put("push", x, 0, 8, push);
    }

    @Test
    void theySwimOutOfAPit() {
        gap(8, 16);
        put("bottom", 12, -4, 8, new BoxCollider(8, 1, 24));
        blames(BLOCKED, spawner("altar"));
        Entity water = liquid(12, -3, 8, 2.6f, false);
        clear();
        // Its surface is too far below the edge.
        water.get(Liquid.class).height = 1.5f;
        blames(BLOCKED, spawner("altar"));
        water.get(Liquid.class).height = 2.6f;
        water.get(Liquid.class).on = "flood";
        blames(BLOCKED, spawner("altar"));
        put("lever", 4, 0, 6, trigger("flood"));
        clear();
    }

    /** Under a wall that goes into the water, but not under one that goes to the bottom of it. */
    @Test
    void theyDiveUnderAWall() {
        gap(8, 16);
        put("bottom", 12, -5, 8, new BoxCollider(70, 1, 70));
        liquid(12, -4, 8, 3.8f, false);
        Entity wall = put("wall", 12, -2, 8, new BoxCollider(1, 8, 110));
        clear();
        wall.transform.position.y = -4;
        blames(BLOCKED, spawner("altar"));
    }

    @Test
    void theyClimbLadders() {
        wall(12);
        blames(BLOCKED, spawner("altar"));
        BlockGrid grid = new BlockGrid();
        for (int y = 0; y < 5; y++) grid.set(11, y, 8, "minecraft:ladder[facing=west]");
        Entity ladder = put("ladder", 0, 0, 0, grid);
        blames(BLOCKED, spawner("altar"));
        ladder.get(BlockGrid.class).swimAndClimb = true;
        clear();
    }

    @Test
    void padsAndWindsTakeThemOver() {
        wall(12);
        Entity pad = push(9, 1, 0.3f, 4, 16, true);
        clear();
        pad.get(Push.class).pushY = 8;
        blames(BLOCKED, spawner("altar"));
        pad.remove();
        Entity wind = push(9, 2, 5, 0, 4, false);
        clear();
        wind.get(Push.class).pushY = 0;
        blames(BLOCKED, spawner("altar"));
    }

    /** They get over a hole on a box that fell into it, and nobody climbs one from the floor. */
    @Test
    void aBoxIsAFloorToo() {
        gap(12, 18);
        put("bottom", 15, -3, 8, new BoxCollider(6, 1, 24));
        blames(BLOCKED, spawner("altar"));
        Pushable size = new Pushable();
        size.width = size.height = 2;
        Entity box = put("box", 7, 0, 6, size);
        clear();
        // Far too low in there.
        size.height = 1;
        blames(BLOCKED, spawner("altar"));
        size.height = 2;
        // Nobody gets behind it.
        box.transform.position.x = 1.6f;
        put("start", 6, 0, 6, new Spawner("start"));
        blames(BLOCKED, spawner("altar"));
        // A wind may take it anywhere, and that nobody follows.
        put("end", 20, 0, 6, new Pushable());
        push(2, 1, 1, 3, 0, false);
        blames("Not everything is within reach without this box, and where it can be pushed to nobody knows: play the level to the end", box);
    }

    private Entity plate(float x, float z, String leave) {
        Trigger trigger = trigger("down");
        trigger.leave = leave;
        trigger.repeat = true;
        trigger.width = trigger.depth = 1;
        trigger.height = 0.5f;
        return put("plate", x, 0, z, trigger);
    }

    /** A wall that goes away while something is on the plate, with what leads to it. */
    private Entity gate(String off) {
        Entity gate = wall(20);
        gate.add(mover("down", 0, -5.2f, 0)).off = off;
        return gate;
    }

    @Test
    void aPlateThatNoBoxGetsTo() {
        gate("");
        // Low enough for the box alone, which goes in as far as an arm.
        put("window", 12, 1.2f, 6, new BoxCollider(1, 4, 3));
        for (float z : new float[] {4, 8}) put("side", 14, 0, z, new BoxCollider(5, 5, 1));
        put("back", 17, 0, 6, new BoxCollider(1, 5, 5));
        Entity plate = plate(12.6f, 6, ""), box = put("box", 7, 0, 6, new Pushable());
        box.get(Pushable.class).reset = "back";
        clear();
        plate.transform.position.x = 15;
        blames(NO_BOX, plate);
        box.remove();
        blames(BLOCKED, plate);
        // With a hand on it, a box is no use.
        put("box", 7, 0, 6, new Pushable());
        plate.get(Trigger.class).use = true;
        blames(BLOCKED, plate);
    }

    @Test
    void aPlateThatNobodyHoldsDown() {
        gate("up");
        Entity plate = plate(15, 6, "up"), box = put("box", 7, 0, 6, new Pushable());
        box.get(Pushable.class).reset = "back";
        box.get(Pushable.class).width = 1.5f;
        clear();
        // As wide as a player, and not as a box.
        put("side", 12, 0, 1, new BoxCollider(1, 5, 9.1f));
        Entity side = put("side", 12, 0, 13.5f, new BoxCollider(1, 5, 14.1f));
        blames(HELD, plate);
        side.transform.position.z = 14.3f;
        clear();
        side.transform.position.z = 13.5f;
        // Nothing behind the gate, so nobody minds.
        for (String kind : List.of("altar", "chest")) spawner(kind).transform.position.x = 17;
        clear();
        for (String kind : List.of("altar", "chest")) spawner(kind).transform.position.x = 27;
        // Without a box nobody asked for one: there may be two players.
        box.remove();
        clear();
    }

    @Test
    void aBoxThatIsLostInACorner() {
        gate("up");
        Entity plate = plate(15, 6, "up"), box = put("box", 7, 0, 6, new Pushable());
        blames(CORNERED, box);
        assertEquals(List.of("plate"), check().getFirst().values());
        box.get(Pushable.class).reset = "back";
        clear();
        box.get(Pushable.class).reset = "";
        // Another one does it too.
        Entity other = put("box", 7, 0, 10, new Pushable());
        clear();
        other.remove();
        // Down once is enough, but the box may be lost before.
        plate.get(Trigger.class).leave = "";
        clear();
        // Along all the walls runs something that takes it away from there.
        plate.get(Trigger.class).leave = "up";
        for (float x : new float[] {1.5f, 17.5f}) push(x, 3, 1, 0, 0, false);
        clear();
    }

    /** Two posts stop a box as a corner does, but they are thinner than it, so somebody still pushes it from beside them. */
    @Test
    void aCornerOfPostsLetsItOut() {
        gate("up");
        plate(15, 6, "up");
        Entity box = put("box", 7, 0, 6, new Pushable());
        for (int side = -1; side <= 1; side += 2) {
            put("post", 7 + 2 * side, 0, 6, new BoxCollider(0.2f, 3, 0.2f));
            put("post", 7, 0, 6 + 2 * side, new BoxCollider(0.2f, 3, 0.2f));
            for (int end = -1; end <= 1; end += 2) put("post", 7 + 1.6f * side, 0, 6 + 1.6f * end, new BoxCollider(0.2f, 3, 0.2f));
        }
        clear();
        // Without them it goes on to the walls, where there is no beside.
        for (Entity post : List.copyOf(scene.entities())) if (post.name.equals("post")) post.remove();
        blames(CORNERED, box);
    }

    /** The same with the real rules: from that corner nobody gets it out, whatever they do. */
    @Test
    void theCornerIsReallyTheEnd() {
        gate("up");
        plate(15, 6, "up");
        Entity box = put("box", 7, 0, 6, new Pushable());
        blames(CORNERED, box);
        CrystalDepthsGame game = new CrystalDepthsGame(scene, new Progress(), p -> {});
        game.join(1, "Ana");
        Random random = new Random(5);
        Vector3f corner = null;
        for (int i = 0; i < 9000; i++) {
            EntityState me = game.entities().stream().filter(e -> e.id() == 1).findFirst().orElseThrow(), crate = game.entities().stream().filter(e -> e.type().equals(PushedBox.TYPE)).findFirst().orElseThrow();
            // Behind it, then against the wall of the west, and from the side against the one of the south.
            float x = 0, z = 0;
            if (i < 3000) {
                boolean west = crate.x() > 1.02f + (i < 1500 ? 0 : 5);
                float toX = west ? crate.x() + 1.2f : crate.x(), toZ = west ? crate.z() : crate.z() + 1.2f;
                boolean behind = west ? me.x() > crate.x() + 0.8f && Math.abs(me.z() - crate.z()) < 0.2f : me.z() > crate.z() + 0.8f && Math.abs(me.x() - crate.x()) < 0.2f;
                if (behind) {
                    x = west ? -1 : 0;
                    z = west ? 0 : -1;
                } else {
                    boolean around = west ? me.x() < crate.x() + 1 : me.z() < crate.z() + 1;
                    float goX = around ? crate.x() + 1.2f : toX, goZ = around ? crate.z() + 1.2f : toZ;
                    float far = Math.max(0.1f, (float) Math.hypot(goX - me.x(), goZ - me.z()));
                    x = (goX - me.x()) / far;
                    z = (goZ - me.z()) / far;
                }
            } else {
                if (corner == null) corner = new Vector3f(crate.x(), crate.y(), crate.z());
                float dx = crate.x() - me.x(), dz = crate.z() - me.z(), far = Math.max(0.1f, (float) Math.hypot(dx, dz)), angle = (i / 20 * 37 % 360) * 0.01745f;
                x = i / 20 % 2 == 0 ? dx / far : (float) Math.sin(angle);
                z = i / 20 % 2 == 0 ? dz / far : (float) Math.cos(angle);
                assertTrue(corner.distance(crate.x(), crate.y(), crate.z()) < 0.05f, "tick " + i + ": " + crate);
            }
            game.input(1, new InputCommand(i, x, z, (float) Math.atan2(x, z), 0), STEP);
            game.tick(STEP);
            game.drainEvents();
        }
        assertTrue(corner.x < 1.2f && corner.z < -2.5f, "it never got to the corner: " + corner);
    }

    /** A tunnel full of water that goes west from the room, under a roof with an end at each side, to an island with something on it. */
    private Entity tunnel(float roof) {
        for (Entity entity : List.copyOf(scene.entities())) if (entity.name.equals("Wall")) entity.remove();
        put("bottom", -60, -5, 6, new BoxCollider(120, 1, 6));
        for (float z : new float[] {3, 9}) put("side", -60, -5, z, new BoxCollider(120, 12, 1));
        Liquid water = new Liquid();
        water.width = 118;
        water.height = 3.8f;
        water.depth = 6;
        put("water", -60, -4, 6, water);
        put("roof", -2 - roof / 2, -1.2f, 6, new BoxCollider(roof, 8, 6));
        put("island", -118, -1, 6, new BoxCollider(4, 1, 6));
        return put("key", -118, 0, 6, new Pickup());
    }

    @Test
    void aDiveLongerThanTheirAir() {
        Entity key = tunnel(60);
        clear();
        List.copyOf(scene.entities()).stream().filter(e -> e.name.equals("roof")).forEach(Entity::remove);
        Entity roof = put("roof", -52, -1.2f, 6, new BoxCollider(100, 8, 6));
        blames(DIVE, key);
        assertEquals(List.of(15), check().getFirst().values());
        // What lies in the middle of it counts as well, as somebody has to come back.
        Pickup pearl = new Pickup();
        Entity middle = put("pearl", -50, -4, 6, pearl);
        blames(DIVE, key);
        middle.remove();
        // Somewhere to breathe on the way.
        roof.get(BoxCollider.class).width = 48;
        roof.transform.position.x = -26;
        Entity rest = put("roof", -77, -1.2f, 6, new BoxCollider(50, 8, 6));
        clear();
        rest.get(BoxCollider.class).width = 54;
        blames(DIVE, key);
        // Under a higher part of the roof there is air, over the water.
        Entity water = scene.all(Liquid.class).getFirst().entity();
        rest.transform.position.y = -0.7f;
        water.get(Liquid.class).height = 3;
        roof.transform.position.y = -1.4f;
        clear();
        // Water that somebody lets out, and one that takes them along.
        roof.get(BoxCollider.class).width = 100;
        roof.transform.position.x = -52;
        rest.remove();
        blames(DIVE, key);
        water.get(Liquid.class).off = "out";
        clear();
        water.get(Liquid.class).off = "";
        water.get(Liquid.class).currentX = -5;
        clear();
        water.get(Liquid.class).currentX = 0;
        // A bubble that a lift takes through it.
        put("lift", -10, -4, 6, new BoxCollider(2, 0.3f, 2), mover("", -80, 0, 0));
        clear();
    }

    /** With the real rules: whoever swims it as fast as it goes runs out of air. */
    @Test
    void theirAirReallyEnds() {
        tunnel(100);
        put("start", -0.6f, 0, 6, new Spawner("start"));
        CrystalDepthsGame game = new CrystalDepthsGame(scene, new Progress(), p -> {});
        game.join(1, "Ana");
        boolean drowned = false;
        float far = 0;
        for (int i = 0; i < 1200 && !drowned; i++) {
            // Down to where the roof lets them through, and then as fast as they go.
            game.input(1, new InputCommand(i, -1, 0, -1.5708f, CrystalDepthsGame.DODGE | CrystalDepthsGame.DIVE), STEP);
            game.tick(STEP);
            drowned = game.drainEvents().stream().anyMatch(event -> event.name().equals("drown"));
            far = -game.entities().stream().filter(e -> e.id() == 1).findFirst().orElseThrow().x();
        }
        assertTrue(drowned && far > 40 && far < 76, drowned + " at " + far);
    }

    /** Whoever pushes at random in random levels never takes a box where the check says that it cannot be. */
    @Test
    void noBoxGetsFurtherThanItSays() {
        int seeds = 150;
        Queue<String> wrong = new ConcurrentLinkedQueue<>();
        Queue<Integer> moved = new ConcurrentLinkedQueue<>(), known = new ConcurrentLinkedQueue<>();
        IntStream.range(0, seeds).parallel().forEach(seed -> {
            try {
                if (new WayCheckTest().pushes(seed, known)) moved.add(seed);
            } catch (AssertionError | RuntimeException e) {
                wrong.add("level " + seed + ": " + e);
            }
        });
        assertEquals(List.of(), List.copyOf(wrong));
        System.out.println("Boxes moved in " + moved.size() + " of " + seeds + " random levels, and the check knew where in " + known.size());
        assertTrue(moved.size() > seeds / 2 && known.size() > seeds / 3, "it would never find anything");
    }

    private boolean pushes(int seed, Queue<Integer> known) {
        Random random = new Random(seed);
        scene = Level.blank(2);
        if (seed % 3 == 0) {
            for (Entity entity : List.copyOf(scene.entities())) if (entity.name.equals("Floor 0")) entity.remove();
            for (float x = 1.5f; x < 20; x += 3) for (float z = 1.5f; z < 16; z += 3) if (random.nextInt(4) > 0 || x < 8 && z > 4 && z < 8) put("tile", x, -1 - random.nextInt(4) * 0.17f, z, new BoxCollider(2.2f + random.nextFloat(), 1, 2.2f + random.nextFloat()));
            put("deep", 10, -5, 8, new BoxCollider(24, 1, 20));
        }
        List<Entity> boxes = new ArrayList<>();
        for (int i = 0; i < 1 + seed % 2; i++) {
            Pushable size = new Pushable();
            size.width = 0.5f + random.nextFloat() * 1.5f;
            size.height = 0.5f + random.nextFloat() * 1.5f;
            size.sinks = random.nextBoolean();
            size.speed = 4;
            boxes.add(put("crate", 6 + 4 * i, 0.2f, 6, size));
        }
        for (int i = 0; i < 10; i++) {
            float x = random.nextFloat() * 20, z = random.nextFloat() * 16, width = 0.2f + random.nextFloat() * 4, depth = 0.2f + random.nextFloat() * 4;
            if (Math.abs(z - 6) < depth + 1.2f && x - width < 12) continue;
            Entity entity = put("block", x, 0, z, new BoxCollider(width, 0.1f + random.nextFloat() * 1.5f, depth));
            if (seed % 5 == 0 && random.nextInt(4) == 0) {
                entity.get(BoxCollider.class).followTurn = true;
                entity.transform.yaw(random.nextFloat() * 6);
            }
            if (seed % 4 == 0 && random.nextInt(3) == 0) {
                Mover mover = entity.add(mover(random.nextBoolean() ? "" : "down", random.nextFloat() * 6 - 3, random.nextFloat() * 4 - 2, random.nextFloat() * 6 - 3));
                mover.loop = random.nextBoolean();
                mover.seconds = 0.5f + random.nextFloat() * 3;
                mover.turn = random.nextInt(3) == 0 ? 90 : 0;
            }
        }
        if (seed % 7 == 0) {
            Liquid water = new Liquid();
            water.width = 4;
            water.depth = 6;
            water.height = 1 + random.nextFloat() * 2;
            water.currentX = random.nextFloat() * 3 - 1.5f;
            put("water", 12, 0, 8, water);
        }
        List<Entity> plates = new ArrayList<>();
        for (int i = 0; i < 6; i++) plates.add(plate(random.nextFloat() * 18 + 1, random.nextFloat() * 14 + 1, ""));
        WayCheck way = WayCheck.walked(scene);
        if (way == null) return false;
        if (!way.wild()) known.add(seed);
        CrystalDepthsGame game = new CrystalDepthsGame(scene, new Progress(), p -> {});
        game.join(1, "Ana");
        List<Vector3f> last = new ArrayList<>();
        for (int i = 0; i < boxes.size(); i++) last.add(new Vector3f());
        float x = 0, z = 0;
        int after = 0;
        boolean moved = false;
        for (int i = 0; i < 4000; i++) {
            EntityState me = game.entities().stream().filter(e -> e.id() == 1).findFirst().orElseThrow();
            List<EntityState> crates = game.entities().stream().filter(e -> e.type().equals(PushedBox.TYPE)).toList();
            if (i % 15 == 0) {
                if (i % 300 == 0) after = random.nextInt(crates.size());
                EntityState crate = crates.get(after);
                float angle = random.nextFloat() * 6.2832f, dx = crate.x() - me.x(), dz = crate.z() - me.z(), far = (float) Math.hypot(dx, dz);
                boolean at = far > 0.1f && random.nextInt(3) > 0;
                x = at ? dx / far : (float) Math.sin(angle);
                z = at ? dz / far : (float) Math.cos(angle);
            }
            game.input(1, new InputCommand(i, x, z, (float) Math.atan2(x, z), 0), STEP);
            game.tick(STEP);
            game.drainEvents();
            crates = game.entities().stream().filter(e -> e.type().equals(PushedBox.TYPE)).toList();
            me = game.entities().stream().filter(e -> e.id() == 1).findFirst().orElseThrow();
            for (int b = 0; b < crates.size(); b++) {
                EntityState crate = crates.get(b);
                Vector3f at = new Vector3f(crate.x(), crate.y(), crate.z());
                // Only where it stands: in the air nobody asks.
                boolean stands = last.get(b).y == at.y && crate.verticalSpeed() == 0;
                // Nor on somebody, who will not stay there.
                float near = boxes.get(b).get(Pushable.class).width / 2 + 0.45f;
                stands &= me.y() >= at.y || Math.abs(me.x() - at.x) > near || Math.abs(me.z() - at.z) > near;
                moved |= i > 60 && last.get(b).distance(at) > 0.001f;
                last.set(b, at);
                if (stands) assertTrue(way.taken(boxes.get(b), at.x, at.y, at.z), "tick " + i + ": box " + b + " " + at);
            }
            if (me.y() >= -Rooms.DEEP && !way.wild()) assertTrue(way.been(me.x(), me.y(), me.z()), "tick " + i + ": " + me);
        }
        return moved;
    }

    @Test
    void whatShipsIsAllWithinReach() {
        scene = Level.build();
        clear();
        for (int rooms = 1; rooms <= Rooms.MAX; rooms++) {
            scene = Level.blank(rooms);
            clear();
        }
    }

    @Test
    void aScriptTakesAPlatformOverAHole() {
        gap(12, 18);
        put("platform", 13, -0.5f, 6, new BoxCollider(2, 0.5f, 2), mover("nobody", 0, 0, 0));
        Script script = new Script();
        put("rules", 0, 0, 0, script);
        script.text = "every 9 seconds\n  move(\"platform\", 4, 0, 0)\n  wait 4 seconds\n  move(\"platform\", 0, 0, 0)\nend";
        clear();
        script.text = script.text.replace("4, 0, 0", "0, 0, 1");
        blames(BLOCKED, spawner("altar"));
    }

    @Test
    void aWallAcrossARoom() {
        wall(15);
        Entity chest = spawner("chest"), altar = spawner("altar");
        chest.transform.position.x = 5;
        blames(BLOCKED, altar);
        // What is behind the same wall is the same problem.
        chest.transform.position.x = 22;
        blames(BLOCKED, altar);
        // Two walls are two.
        wall(20);
        chest.transform.position.x = 30;
        put("button", 17.5f, 0, 6, trigger("nothing"));
        blames(BLOCKED, altar);
        scene = Level.blank(3);
        Entity one = put("wall", 10, 0, 8, new BoxCollider(1, 5, 16)), door = spawner("door");
        blames(BLOCKED, door);
        put("wall", 48, 0, 8, new BoxCollider(1, 5, 24));
        blames(BLOCKED, door, spawner("altar"));
        // A hole as wide as a player is enough, and it need not be in line with the cells.
        one.transform.position.z = 8.93f;
        blames(BLOCKED, spawner("altar"));
        one.transform.position.z = 8.4f;
        blames(BLOCKED, door, spawner("altar"));
    }

    @Test
    void villagersAndTablesBehindAWall() {
        Entity villager = put("villager", 5, 0, 6, new Merchant(), new BoxCollider(0.8f, 1.8f, 0.8f)), table = put("table", 8, 0, 6, new Enchanter(), new BoxCollider(1, 1, 1));
        clear();
        wall(15);
        spawner("chest").transform.position.x = spawner("altar").transform.position.x = 10;
        clear();
        villager.transform.position.x = 24;
        blames(BLOCKED, villager);
        villager.transform.position.x = 5;
        table.transform.position.x = 24;
        blames(BLOCKED, table);
        // A hand gets through as far as in the match.
        table.transform.position.x = 15 + CrystalDepthsGame.INTERACT_RANGE - 1.2f;
        clear();
    }

    @Test
    void aTurnedWall() {
        Entity wall = wall(15);
        BoxCollider box = wall.get(BoxCollider.class);
        box.followTurn = true;
        box.depth = 60;
        wall.transform.yaw(0.5f);
        blames(BLOCKED, spawner("altar"));
        box.depth = 14;
        clear();
    }

    @Test
    void aGateWithItsButtonBehind() {
        Entity gate = wall(15), button = put("button", 20, 0, 6, trigger("open"));
        gate.add(mover("open", 0, -5.2f, 0));
        blames(BLOCKED, button);
        button.transform.position.x = 8;
        clear();
        button.get(Trigger.class).use = true;
        clear();
        // Out of the reach of the arm, and over the head.
        button.transform.position.y = 2;
        blames(BLOCKED, button);
        // The line of the gate is enough.
        assertEquals(List.of(), WayCheck.of(scene, Rooms.of(scene), List.of(new Problem("told", List.of(), false, gate), new Problem("told", List.of(), false, button))));
    }

    @Test
    void aGapInTheFloor() {
        gap(12, 18);
        blames(BLOCKED, spawner("altar"));
        Entity platform = put("platform", 13, -0.5f, 6, new BoxCollider(2, 0.5f, 2), mover("", 4, 0, 0));
        platform.get(Mover.class).loop = true;
        clear();
        platform.get(Mover.class).on = "never";
        blames(BLOCKED, spawner("altar"));
        platform.remove();
        put("bridge", 15, -0.3f, 6, new BoxCollider(7, 0.3f, 0.1f));
        clear();
        // A dodge crosses this one.
        scene = Level.blank(1);
        gap(12, 14.4f);
        clear();
    }

    @Test
    void aTeleporterOverAWall() {
        wall(15);
        Entity from = put("from", 8, 0, 6, teleporter("to")), to = put("to", 20, 0, 6);
        clear();
        from.get(Teleporter.class).on = "power";
        blames(BLOCKED, spawner("altar"));
        Entity button = put("button", 8, 0, 14, trigger("power"));
        clear();
        button.transform.position.x = 20;
        blames(BLOCKED, button);
        // Only on this side.
        from.get(Teleporter.class).on = "";
        to.transform.position.x = 4;
        button.transform.position.x = 5;
        blames(BLOCKED, spawner("altar"));
    }

    @Test
    void steps() {
        Entity high = put("high", 24, 0, 8, new BoxCollider(16, 0.35f, 24));
        for (String kind : List.of("altar", "chest")) spawner(kind).transform.position.y = 0.35f;
        clear();
        high.get(BoxCollider.class).height = 0.5f;
        blames(BLOCKED, spawner("altar"));
        put("step", 15, 0, 6, new BoxCollider(2, 0.25f, 2));
        clear();
        // Low ceilings.
        high.get(BoxCollider.class).height = 0;
        Entity ceiling = put("ceiling", 15, 1.7f, 8, new BoxCollider(1, 3, 24));
        blames(BLOCKED, spawner("altar"));
        ceiling.transform.position.y = 1.8f;
        clear();
    }

    /** A plank whose upper face goes from a place up by {@code degrees} toward {@code yaw}. */
    private Entity ramp(float x, float y, float z, float yaw, float degrees, float length, float width) {
        BoxCollider box = new BoxCollider(width, 0.5f, length);
        box.offsetY = -0.5f;
        box.offsetZ = length / 2;
        box.lean = true;
        Entity entity = put("ramp", x, y, z, box);
        entity.transform.rotation.rotationY(yaw).rotateX((float) -Math.toRadians(degrees));
        return entity;
    }

    @Test
    void ramps() {
        put("high", 24, 0, 8, new BoxCollider(16, 2, 24));
        for (String kind : List.of("altar", "chest")) spawner(kind).transform.position.y = 2;
        blames(BLOCKED, spawner("altar"));
        for (float degrees : new float[] {10, 26, 45}) {
            float length = 2 / (float) Math.sin(Math.toRadians(degrees));
            Entity ramp = ramp(16 - length * (float) Math.cos(Math.toRadians(degrees)), 0, 6, (float) Math.PI / 2, degrees, length, 1.5f);
            clear();
            // Too steep, but as high.
            ramp.remove();
            ramp = ramp(16 - 2 / (float) Math.tan(Math.toRadians(50)), 0, 6, (float) Math.PI / 2, 50, 2 / (float) Math.sin(Math.toRadians(50)), 1.5f);
            blames(BLOCKED, spawner("altar"));
            // One that ends before the platform, on both sides of what a step is.
            ramp.remove();
            ramp = ramp(10, 0, 6, (float) Math.PI / 2, 20, 1.7f / (float) Math.sin(Math.toRadians(20)), 1.5f);
            clear();
            ramp.remove();
            ramp = ramp(10, 0, 6, (float) Math.PI / 2, 15, 1.3f / (float) Math.sin(Math.toRadians(15)), 1.5f);
            blames(BLOCKED, spawner("altar"));
            ramp.remove();
        }
        // It is also a roof, and under its low end nobody fits.
        scene = Level.blank(1);
        BoxCollider roof = ramp(8, 2.6f, 8, (float) Math.PI / 2, -30, 6, 24).get(BoxCollider.class);
        blames(BLOCKED, spawner("altar"));
        roof.entity().transform.rotation.rotationY((float) Math.PI / 2);
        clear();
    }

    @Test
    void aWallOfBlocks() {
        BlockGrid grid = put("grid", 0, 0, 0).add(new BlockGrid());
        for (int z = -4; z < 20; z++) for (int y = 0; y < 3; y++) grid.set(15, y, z, "minecraft:stone_bricks");
        blames(BLOCKED, spawner("altar"));
        // A door that is open, and one that is not.
        for (String half : List.of("lower", "upper")) grid.set(15, half.equals("lower") ? 0 : 1, 6, null);
        clear();
        grid.set(15, 0, 6, "minecraft:oak_door[facing=east]");
        blames(BLOCKED, spawner("altar"));
        grid.set(15, 0, 6, "minecraft:poppy");
        clear();
        grid.set(15, 0, 6, "minecraft:oak_fence");
        blames(BLOCKED, spawner("altar"));
        // Over the wall by its stairs, which nobody jumps.
        for (int x = 12; x < 15; x++) for (int y = 0; y <= x - 12; y++) grid.set(x, y, 8, y == x - 12 ? "minecraft:stone_stairs[facing=east]" : "minecraft:stone");
        clear();
        for (int x = 12; x < 15; x++) grid.set(x, x - 12, 8, "minecraft:stone");
        blames(BLOCKED, spawner("altar"));
    }

    @Test
    void blockedStarts() {
        Entity start = put("start", 5, 0, 6, new Spawner("start"));
        clear();
        Entity crate = put("crate", 5, 0, 6, new BoxCollider(2, 2, 2));
        blames(SOLID, start);
        crate.remove();
        start.transform.position.y = -0.2f;
        clear();
        // Closed in. The rules do put them there.
        start.transform.position.y = 0;
        for (int i = 0; i < 4; i++) put("side", 5 + (i == 0 ? 1.5f : i == 1 ? -1.5f : 0), 0, 6 + (i == 2 ? 1.5f : i == 3 ? -1.5f : 0), new BoxCollider(2, 3, 2));
        blames(BLOCKED, spawner("altar"));

        scene = Level.blank(1);
        for (Entity entity : List.copyOf(scene.entities())) if (entity.name.equals("Floor 0")) entity.remove();
        List<Problem> found = check();
        assertEquals(List.of(VOID), found.stream().map(Problem::text).toList());
        assertTrue(found.getFirst().error() && found.getFirst().entity() == null);
        // Something may catch them.
        put("lift", 2.5f, -9, 6, new BoxCollider(40, 1, 4), mover("", 0, 8, 0));
        clear();
    }

    @Test
    void aChainOfSignals() {
        Entity first = wall(10), second = wall(15), third = wall(20), key = put("key", 5, 0, 5);
        first.add(mover("one", 0, -5.2f, 0));
        second.add(mover("two", 0, 6, 0));
        third.add(mover("four", 0, 0, 30)).passable = true;
        Pickup pickup = key.add(new Pickup());
        pickup.signal = "one";
        Counter counter = new Counter();
        counter.on = "a";
        counter.signal = "two";
        put("a", 12.5f, 0, 6, trigger("a"));
        put("counter", 0, 0, 0, counter);
        Timer timer = new Timer();
        timer.on = "b";
        timer.signal = "three";
        put("b", 17.5f, 0, 6, trigger("b"));
        put("timer", 0, 0, 0, timer);
        Relay relay = new Relay();
        relay.on = "three, one, room 0 cleared";
        relay.signal = "four";
        put("relay", 0, 0, 0, relay);
        clear();
        relay.on = "three, never";
        blames(BLOCKED, spawner("altar"));
        relay.on = "three";
        pickup.on = "four";
        blames(BLOCKED, scene.entities().stream().filter(e -> e.name.equals("a")).findFirst().orElseThrow());
        // Code of others may send anything.
        put("plugin", 0, 0, 0, new Plugin());
        clear();
    }

    private static final class Plugin extends Component implements ServerComponent {
        @Override
        public void tick(float seconds, Consumer<String> send) {}
    }

    @Test
    void enemiesAndItems() {
        scene = Level.blank(2);
        Entity foe = put("foe", 10, 9, 8, new Foe()), door = spawner("door");
        // On a tower they still come down, and fighting does not look at the height.
        put("tower", 10, 8, 8, new BoxCollider(2, 1, 2));
        clear();
        foe.transform.position.set(-60, 0, 8);
        put("island", -60, -1, 8, new BoxCollider(6, 1, 6));
        // It might come and fall, unless it is closed in.
        clear();
        for (int i = 0; i < 4; i++) put("side", -60 + (i == 0 ? 3 : i == 1 ? -3 : 0), 0, 8 + (i == 2 ? 3 : i == 3 ? -3 : 0), new BoxCollider(i < 2 ? 1 : 7, 3, i < 2 ? 7 : 1));
        blames(UNBEATEN, foe);
        foe.get(Foe.class).on = "never";
        clear();
        foe.get(Foe.class).on = "start";
        blames(BLOCKED, foe);
        // Without a floor it falls, and that counts.
        foe.get(Foe.class).on = "";
        foe.transform.position.z = 40;
        clear();
        Entity item = put("item", -20, 0, 8, new Pickup());
        blames(BLOCKED, item);
        // The rules use the usual radius then, and never more than ten metres.
        item.get(Pickup.class).radius = Float.NaN;
        blames(BLOCKED, item);
        item.get(Pickup.class).radius = Float.POSITIVE_INFINITY;
        blames(BLOCKED, item);
        item.transform.position.x = -8;
        clear();
        // Unlike a blow, a hand looks at the height.
        item.transform.position.set(8, 3.5f, 8);
        item.get(Pickup.class).radius = 1.2f;
        blames(BLOCKED, item);
        item.transform.position.y = 2.9f;
        clear();
        // A door that nobody needs.
        item.remove();
        foe.remove();
        put("wall", 18, 0, 8, new BoxCollider(1, 5, 16));
        blames(BLOCKED, door);
        put("from", 8, 0, 6, teleporter("altar"));
        clear();
    }

    @Test
    void whoFallsComesBackBehindTheDoor() {
        scene = Level.blank(2);
        put("wall", 18, 0, 8, new BoxCollider(1, 5, 16));
        Entity hazard = put("fire", 8, 0, 6, new Hazard());
        clear();
        hazard.get(Hazard.class).damage = 0;
        blames(BLOCKED, spawner("door"));
    }

    @Test
    void hostileNumbersAndSizes() {
        float[] numbers = {Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.MAX_VALUE, -Float.MAX_VALUE, 1e9f, -1e9f, 1e-30f, 19_999, 0};
        assertTimeoutPreemptively(Duration.ofSeconds(60), () -> {
            Random random = new Random(3);
            for (int round = 0; round < 150; round++) {
                scene = Level.blank(1 + round % 2);
                for (int i = 0; i < 6; i++) {
                    BoxCollider box = new BoxCollider(number(random, numbers), number(random, numbers), number(random, numbers));
                    box.followTurn = random.nextBoolean();
                    Mover mover = mover(random.nextBoolean() ? "" : "a", number(random, numbers), number(random, numbers), number(random, numbers));
                    mover.turn = number(random, numbers);
                    Trigger trigger = trigger("a");
                    trigger.width = number(random, numbers);
                    trigger.offsetY = number(random, numbers);
                    Pickup item = new Pickup();
                    item.radius = number(random, numbers);
                    Foe foe = new Foe();
                    foe.width = number(random, numbers);
                    Pushable pushed = new Pushable();
                    pushed.width = number(random, numbers);
                    pushed.height = number(random, numbers);
                    pushed.speed = number(random, numbers);
                    Liquid water = new Liquid();
                    water.width = number(random, numbers);
                    water.height = number(random, numbers);
                    water.currentX = number(random, numbers);
                    Component[] all = {box, mover, trigger, item, foe, teleporter("altar"), new Spawner("start"), pushed, water};
                    Entity entity = put("odd", number(random, numbers), number(random, numbers), number(random, numbers), all[random.nextInt(all.length)]);
                    if (random.nextBoolean() && entity.get(BoxCollider.class) == null) entity.add(box);
                    if (random.nextInt(4) == 0) entity.transform.scale.set(number(random, numbers));
                    if (random.nextInt(4) == 0) entity.transform.yaw(number(random, numbers));
                }
                Rooms rooms;
                try {
                    rooms = Rooms.of(scene);
                } catch (IllegalArgumentException e) {
                    continue;
                }
                long before = System.nanoTime();
                assertNotNull(WayCheck.of(scene, rooms, List.of()));
                assertTrue(System.nanoTime() - before < 5_000_000_000L, "round " + round);
            }
        });
    }

    private static float number(Random random, float[] numbers) {
        return random.nextInt(3) > 0 ? random.nextFloat() * 30 : numbers[random.nextInt(numbers.length)];
    }

    @Test
    void itIsFastAndSaysWhenALevelIsTooLarge() {
        Map<String, Scene> levels = new LinkedHashMap<>();
        levels.put("shipped", Level.build());
        levels.put("8 rooms", Level.blank(8));
        levels.put("20 rooms", Level.blank(20));
        scene = Level.blank(1);
        for (Entity entity : List.copyOf(scene.entities())) if (entity.name.equals("Wall")) entity.remove();
        put("ground", 0, -1, 0, new BoxCollider(200, 1, 200));
        levels.put("field of 200 m", scene);
        scene = Level.blank(1);
        for (Entity entity : List.copyOf(scene.entities())) if (entity.name.equals("Wall")) entity.remove();
        for (int i = 0; i < 5000; i++) put("crate", 40 + i % 100 * 2, -1 + i % 7 * 0.2f, i / 100 * 2, new BoxCollider(1.5f, 1, 1.5f));
        put("ground", 0, -2, 0, new BoxCollider(500, 1, 500));
        put("far", 0, 0, 5000, trigger("a"));
        levels.put("5000 crates", scene);
        scene = Level.blank(1);
        for (Entity entity : List.copyOf(scene.entities())) if (entity.name.equals("Wall")) entity.remove();
        put("ground", 0, -1, 0, new BoxCollider(1e30f, 1, 1e30f));
        put("far", 0, 0, 1e30f, trigger("a"));
        levels.put("endless", scene);
        scene = Level.blank(20);
        gate("");
        plate(15, 6, "");
        for (int i = 0; i < 60; i++) {
            Pushable box = new Pushable();
            box.reset = "back";
            put("box", 5 + i * 10, 0, 10, box);
        }
        levels.put("20 rooms with 60 boxes", scene);
        scene = Level.blank(1);
        tunnel(60);
        put("lake", 150, -5, 0, new BoxCollider(200, 1, 200));
        Liquid lake = new Liquid();
        lake.width = lake.depth = 200;
        lake.height = 3.8f;
        put("lake", 150, -4, 0, lake);
        put("ice", 150, -0.2f, 0, new BoxCollider(196, 1, 196));
        levels.put("lake of 200 m under ice", scene);
        levels.forEach((name, level) -> {
            boolean whole = !name.equals("5000 crates") && !name.equals("endless");
            long least = Long.MAX_VALUE, first = 0;
            for (int i = 0; i < 6; i++) {
                long before = System.nanoTime();
                List<Problem> found = WayCheck.of(level, Rooms.of(level), List.of());
                long time = System.nanoTime() - before;
                if (i == 0) first = time;
                least = Math.min(least, time);
                assertEquals(whole ? List.of() : List.of("The level is too large to know whether the players reach everything: play it to the end"), found.stream().map(Problem::text).toList(), name);
            }
            if (whole && !name.contains("boxes")) assertNotNull(WayCheck.walked(level), name);
            System.out.println("Way of " + name + ": " + first / 1_000_000 + " ms the first time, " + least / 1_000_000 + " ms later");
            // Far more than it takes, for slow computers.
            assertTrue(least < 3_000_000_000L, name + " takes " + least / 1_000_000 + " ms");
        });
    }

    @Test
    void theAbyssOfARowIsWhereItWas() {
        Rooms rooms = Rooms.of(Level.build());
        assertTrue(rooms.fell(new Vector3f(50, -12.1f, 6)) && !rooms.fell(new Vector3f(50, -11.9f, 6)));
        assertEquals(-12, rooms.floor() - Rooms.DEEP);
    }

    // ---- Against the real thing ----

    /** Whoever plays at random in random levels never gets where the check says that nobody can. This is what makes "cannot be reached" true. */
    @Test
    void nobodyGetsFurtherThanItSays() {
        // After changing the rules or the check, try thousands once.
        int seeds = 100;
        Queue<String> wrong = new ConcurrentLinkedQueue<>();
        long apart = IntStream.range(100, 100 + seeds).parallel().filter(seed -> {
            try {
                return new WayCheckTest().play(seed);
            } catch (AssertionError | RuntimeException e) {
                wrong.add("level " + seed + ": " + e);
                return true;
            }
        }).count();
        assertEquals(List.of(), List.copyOf(wrong));
        System.out.println(apart + " of " + seeds + " random levels have something out of reach");
        assertTrue(apart > 0, "it would never find anything");
    }

    /** Returns whether the check found something out of reach. */
    private boolean play(int seed) {
        List<String> names = List.of("a", "b", "c", "d");
        Random random = new Random(seed);
        scene = Level.blank(2);
        for (Entity entity : List.copyOf(scene.entities())) if (entity.name.equals("Floor 0") && seed % 3 > 0) entity.remove();
        if (seed % 3 > 0) {
            for (float x = 1.5f; x < 20; x += 3) {
                for (float z = 1.5f; z < 16; z += 3) if (random.nextInt(3) > 0 || x < 4 && z > 4 && z < 8) put("tile", x, -1 + random.nextInt(4) * 0.17f, z, new BoxCollider(2 + random.nextFloat(), 1, 2 + random.nextFloat()));
            }
        }
        for (int i = 0; i < 14; i++) {
            float x = random.nextFloat() * 20, z = random.nextFloat() * 16;
            if (Math.abs(x - 2.5f) < 3 && Math.abs(z - 6) < 3) continue;
            BoxCollider box = new BoxCollider(0.2f + random.nextFloat() * 4, 0.1f + random.nextFloat() * 1.5f, 0.2f + random.nextFloat() * 4);
            box.followTurn = true;
            Entity entity = put("box", x, random.nextInt(4) == 0 ? random.nextFloat() * 2 : 0, z, box);
            if (random.nextInt(3) == 0) entity.transform.yaw(random.nextFloat() * 6);
            if (random.nextInt(3) == 0) {
                Mover mover = entity.add(mover(random.nextInt(4) == 0 ? "" : names.get(random.nextInt(4)), random.nextFloat() * 8 - 4, random.nextFloat() * 6 - 3, random.nextFloat() * 8 - 4));
                mover.loop = random.nextBoolean();
                mover.passable = random.nextInt(4) == 0;
                mover.turn = random.nextBoolean() ? random.nextFloat() * 360 : 0;
                mover.off = random.nextInt(3) == 0 ? "a" : "";
                mover.seconds = 0.5f + random.nextFloat() * 3;
                if (random.nextInt(4) == 0) entity.parent(List.copyOf(scene.entities()).get(scene.entities().size() - 2));
            }
        }
        for (String signal : List.of("a", "b")) {
            Trigger trigger = trigger(signal);
            trigger.repeat = true;
            put(signal, random.nextFloat() * 18 + 1, 0, random.nextFloat() * 14 + 1, trigger);
        }
        if (seed % 4 == 0) {
            put("from", random.nextFloat() * 18 + 1, 0, random.nextFloat() * 14 + 1, teleporter("to"));
            put("to", random.nextFloat() * 38 + 1, random.nextFloat() * 3, random.nextFloat() * 14 + 1);
            // Sometimes on something that moves.
            if (random.nextBoolean()) scene.all(Teleporter.class).getFirst().target().parent(scene.all(BoxCollider.class).getLast().entity());
        }
        // Their signals open things too, so the players only get further with them if the check knows how.
        for (int i = random.nextInt(5); i > 0; i--) {
            Foe foe = new Foe();
            foe.signal = names.get(random.nextInt(4));
            foe.on = random.nextInt(4) == 0 ? names.get(random.nextInt(4)) : "";
            foe.damage = random.nextInt(3) * 5;
            foe.shoots = random.nextInt(4) == 0;
            foe.boss = random.nextInt(4) == 0;
            foe.speed = random.nextFloat() * 15;
            foe.health = 1;
            if (random.nextInt(3) == 0) {
                foe.width = random.nextFloat() * 4;
                foe.height = random.nextFloat() * 4;
            }
            put("foe", random.nextFloat() * 38 + 1, random.nextInt(3) * 1.5f, random.nextFloat() * 14 + 1, foe);
        }
        if (random.nextInt(12) == 0) put("golem", random.nextFloat() * 38 + 1, 0, random.nextFloat() * 14 + 1, new Spawner("golem"));
        for (int i = random.nextInt(5); i > 0; i--) {
            Pickup key = new Pickup();
            key.signal = names.get(random.nextInt(4));
            key.on = random.nextInt(4) == 0 ? names.get(random.nextInt(4)) : "";
            key.radius = random.nextFloat() * 2;
            key.again = random.nextInt(3);
            put("key", random.nextFloat() * 38 + 1, random.nextFloat() * 4, random.nextFloat() * 14 + 1, key);
        }
        if (seed % 2 == 0) {
            for (int i = 0; i < 5; i++) {
                float x = random.nextFloat() * 20, z = random.nextFloat() * 16;
                Entity ramp = ramp(x, random.nextInt(3) * 0.5f, z, random.nextFloat() * 6, random.nextFloat() * 85 - 20, 1 + random.nextFloat() * 5, 0.5f + random.nextFloat() * 3);
                if (Math.abs(x - 2.5f) < 7 && Math.abs(z - 6) < 7) ramp.remove();
                else if (random.nextInt(3) == 0) ramp.transform.rotation.rotateZ(random.nextFloat() * 2 - 1);
            }
        }
        WayCheck way = WayCheck.walked(scene);
        CrystalDepthsGame game = new CrystalDepthsGame(scene, new Progress(), p -> {});
        game.join(1, "Ana");
        // Whatever has a line, by what the server calls it. Nobody may take it, defeat it or set it off.
        Map<String, Entity> blamed = new HashMap<>();
        for (Problem problem : check()) if (problem.entity() instanceof Entity entity && !problem.text().equals(SOLID)) blamed.put((entity.get(Foe.class) != null ? Foe.TYPE : entity.get(Pickup.class) != null ? Pickup.TYPE : "") + entity.id(), entity);
        float x = 0, z = 0;
        int buttons = 0;
        for (int i = 0; i < 2500; i++) {
            if (i % 12 == 0) {
                float angle = random.nextFloat() * 6.2832f;
                x = (float) Math.sin(angle);
                z = (float) Math.cos(angle);
                buttons = List.of(0, CrystalDepthsGame.DODGE, CrystalDepthsGame.SPIN, CrystalDepthsGame.ATTACK).get(random.nextInt(4));
            }
            game.input(1, new InputCommand(i, x, z, (float) Math.atan2(x, z), buttons), STEP);
            Set<String> before = new HashSet<>();
            for (EntityState e : game.entities()) if (blamed.containsKey(e.type())) before.add(e.type());
            game.tick(STEP);
            String when = "tick " + i + ": ";
            for (EntityState e : game.entities()) {
                if (e.health() > 0) before.remove(e.type());
            }
            assertEquals(Set.of(), before, when + "taken or defeated");
            for (var event : game.drainEvents()) assertFalse(event.name().equals("trigger") && blamed.containsKey("" + event.entity()), when + event);
            EntityState me = game.entities().stream().filter(e -> e.id() == 1).findFirst().orElseThrow();
            if (me.y() < -Rooms.DEEP) continue;
            assertTrue(way == null || way.been(me.x(), me.y(), me.z()), when + me);
        }
        return !blamed.isEmpty();
    }

    /** What lets through does it only away from its own place: carried by another one it is as solid as any, and takes players along. */
    @Test
    void whatLetsThroughIsStillALiftOnAnother() {
        gap(12, 18);
        Entity cart = put("cart", 13, -3, 6, new BoxCollider(1, 1, 1), mover("", 4, 0, 0));
        cart.get(Mover.class).loop = true;
        blames(BLOCKED, spawner("altar"));
        Entity deck = put("deck", 0, 2.5f, 0, new BoxCollider(2, 0.5f, 2), mover("never", 0, 5, 0));
        deck.get(Mover.class).passable = true;
        deck.parent(cart);
        clear();
        deck.get(Mover.class).on = "";
        clear();
    }

    /** The physics puts whoever appears inside something on top of it, also when it only passes by. */
    @Test
    void whoAppearsInsideSomethingThatMoves() {
        put("high", 24, 0, 8, new BoxCollider(16, 3, 24));
        for (String kind : List.of("altar", "chest")) spawner(kind).transform.position.y = 3;
        Entity cart = put("cart", 8, 0, 6, new BoxCollider(2, 3, 2), mover("", 4, 0, 0));
        cart.get(Mover.class).loop = true;
        blames(BLOCKED, spawner("altar"));
        cart.get(Mover.class).moveX = -7;
        put("bridge", 10, 2.5f, 6, new BoxCollider(16, 0.5f, 2));
        clear();
    }

    @Test
    void enemiesOfAnySize() {
        scene = Level.blank(2);
        Foe foe = new Foe();
        foe.signal = "open";
        Entity entity = put("foe", -60, 0, 8, foe);
        put("island", -60, -1, 8, new BoxCollider(6, 1, 6));
        for (int i = 0; i < 4; i++) put("side", -60 + (i == 0 ? 3 : i == 1 ? -3 : 0), 0.5f, 8 + (i == 2 ? 3 : i == 3 ? -3 : 0), new BoxCollider(i < 2 ? 1 : 7, 3, i < 2 ? 7 : 1));
        blames(UNBEATEN, entity);
        // A golem takes all the others with it.
        Entity golem = put("golem", 10, 0, 8, new Spawner("golem"));
        clear();
        golem.remove();
        // Under the wall.
        foe.height = 0.4f;
        clear();
        foe.height = 1.8f;
        // Asleep in a later room without a floor it falls too, and its signal goes out.
        entity.transform.position.set(200, 0, 0);
        put("gate", 10, 0, 8, new BoxCollider(1, 5, 16), mover("open", 0, -5.2f, 0));
        clear();
        put("tile", 200, -1, 0, new BoxCollider(3, 1, 3));
        // Later it walks, and off the tile.
        blames(BLOCKED, spawner("door"));
    }

    /** And the other way round: a real player walks where the check says. */
    @Test
    void aPlayerWalksTheWayThatItFound() {
        scene = Level.blank(1);
        for (int i = 0; i < 3; i++) put("wall", 8 + i * 5, 0, i % 2 == 0 ? 6 : 10, new BoxCollider(1, 5, 20));
        put("step", 20, 0, 8, new BoxCollider(2, 0.3f, 24));
        clear();
        WayCheck way = WayCheck.walked(scene);
        // Over points of half a metre, so that the walk is not a copy of the one of the check.
        Map<List<Integer>, List<Integer>> from = new HashMap<>();
        ArrayDeque<List<Integer>> next = new ArrayDeque<>(List.of(List.of(5, 12)));
        from.put(next.getFirst(), null);
        List<Integer> goal = List.of(49, 16);
        while (!next.isEmpty() && !from.containsKey(goal)) {
            List<Integer> at = next.poll();
            for (int side = 0; side < 4; side++) {
                List<Integer> to = List.of(at.get(0) + (side == 0 ? 1 : side == 1 ? -1 : 0), at.get(1) + (side == 2 ? 1 : side == 3 ? -1 : 0));
                if (!way.been(to.get(0) / 2f, 0, to.get(1) / 2f) || from.containsKey(to)) continue;
                from.put(to, at);
                next.add(to);
            }
        }
        List<List<Integer>> path = new ArrayList<>();
        for (List<Integer> at = goal; at != null; at = from.get(at)) path.add(at);
        Collections.reverse(path);
        assertTrue(path.size() > 60, "it goes around the walls: " + path.size());
        PhysicsWorld world = Level.physics(scene);
        Body body = PlayerMotion.body();
        body.position.set(new Vector3f(2.5f, 0, 6));
        PlayerMotion.Dodge dodge = new PlayerMotion.Dodge();
        for (List<Integer> point : path) {
            float x = point.get(0) / 2f, z = point.get(1) / 2f, far = 9;
            for (int i = 0; i < 30 && far > 0.12f; i++) {
                float dx = x - body.position.x, dz = z - body.position.z;
                far = (float) Math.hypot(dx, dz);
                float speed = Math.min(1, far / (PlayerMotion.SPEED * STEP)) / Math.max(far, 1e-6f);
                PlayerMotion.apply(world, body, dodge, new InputCommand(i, dx * speed, dz * speed, 0, 0), STEP);
            }
            assertTrue(far < 0.35f, "stuck at " + body.position + " on the way to " + point);
        }
    }
}
