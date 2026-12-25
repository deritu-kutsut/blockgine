package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Enemies that jump, let themselves fall, climb and swim to get to somebody. See {@link Strides}. */
class StridesTest {
    private static final float STEP = 1 / 30f;

    /** Forty metres of nothing with some floors in it, all of blocks, and a hero that only looks. */
    static final class Place {
        final Scene scene = new Scene();
        final BlockGrid grid = scene.create("blocks").add(new BlockGrid());

        Place(float x, float y, float z) {
            grid.swimAndClimb = true;
            Level.area(scene, 0, 20, -10, 5, 60, 40).height = 40;
            FreeLevels.put(scene, "start", x, y, z, 0);
            Goal goal = scene.create("goal").add(new Goal());
            goal.kind = Goal.SURVIVE;
            goal.seconds = 600;
        }

        /** Its top is at that height. */
        Place floor(int x0, int z0, int x1, int z1, int y) {
            return fill(x0, y - 1, z0, x1, y, z1, "minecraft:stone");
        }

        Place fill(int x0, int y0, int z0, int x1, int y1, int z1, String block) {
            for (int x = x0; x < x1; x++) for (int y = y0; y < y1; y++) for (int z = z0; z < z1; z++) grid.set(x, y, z, block);
            return this;
        }

        Foe foe(String mob, float x, float y, float z) {
            Entity entity = scene.create(mob);
            entity.transform.position.set(x, y, z);
            MobFoes.fill(entity, mob);
            Foe foe = entity.get(Foe.class);
            foe.damage = 0;
            MobFoes.agile(foe, mob);
            return foe;
        }
    }

    /** What was seen of the enemies in a match. */
    static final class Seen {
        final CrystalDepthsGame game;
        final Scene level;
        final Set<String> did = new HashSet<>();
        float lowest = Float.MAX_VALUE;

        Progress saved;

        Seen(Scene scene) {
            this(scene, new Progress());
        }

        Seen(Scene scene, Progress from) {
            level = scene;
            game = new CrystalDepthsGame(Level.serializer().read(Level.serializer().write(scene)), "the file", from, p -> saved = new com.google.gson.Gson().fromJson(new com.google.gson.Gson().toJson(p), Progress.class));
            game.join(1, "Ana");
        }

        List<EntityState> foes() {
            return game.entities().stream().filter(e -> e.type().startsWith(Foe.TYPE)).toList();
        }

        EntityState hero() {
            return game.entities().stream().filter(e -> e.id() == 1).findFirst().orElseThrow();
        }

        void tick() {
            game.tick(STEP);
            for (EntityState foe : foes()) {
                did.add(foe.animation());
                lowest = Math.min(lowest, foe.y());
            }
        }

        /** Seconds until all of them are next to the hero, or -1. */
        float until(float seconds, float near) {
            for (int i = 0; i < seconds * 30; i++) {
                tick();
                EntityState hero = hero();
                if (foes().size() < level.all(Foe.class).size()) return -1;
                if (foes().stream().allMatch(e -> Math.hypot(e.x() - hero.x(), e.z() - hero.z()) < near && Math.abs(e.y() - hero.y()) < 1.5f)) return i / 30f;
            }
            return -1;
        }
    }

    private static Seen reaches(Place place, float seconds, String... does) {
        Seen seen = new Seen(place.scene);
        float took = seen.until(seconds, 2.6f);
        assertTrue(took >= 0, "they stay at " + seen.foes() + " after " + seen.did);
        for (String name : does) assertTrue(seen.did.contains(name), name + " is not in " + seen.did);
        // The same level with the enemies of before.
        for (Foe foe : place.scene.all(Foe.class)) {
            foe.jump = foe.drop = 0;
            foe.climbs = "Ladders";
            foe.water = "Floats";
        }
        return seen;
    }

    private static Place gap() {
        Place place = new Place(12, 0, 5).floor(0, 2, 5, 8, 0).floor(7, 2, 15, 8, 0);
        place.foe("zombie", 2, 0, 5);
        return place;
    }

    @Test
    void itJumpsOverAGapAndOneOfBeforeDoesNot() {
        Place place = gap();
        assertTrue(reaches(place, 15, "jump").lowest > -0.1f);
        Seen before = new Seen(place.scene);
        assertEquals(-1, before.until(10, 2.6f));
        assertFalse(before.did.contains("jump"));
    }

    @Test
    void itJumpsUpALedgeAndLetsItselfFall() {
        Place up = new Place(12, 1, 5).floor(0, 2, 6, 8, 0).floor(6, 2, 15, 8, 1);
        up.foe("husk", 2, 0, 5);
        reaches(up, 15, "jump");
        Place down = new Place(12, 0, 5).floor(0, 2, 6, 8, 3).floor(6, 2, 15, 8, 0);
        down.foe("iron_golem", 2, 3, 5);
        reaches(down, 15);
        // From higher than it wants.
        Place high = new Place(12, 0, 5).floor(0, 2, 6, 8, 5).floor(6, 2, 15, 8, 0);
        high.foe("zombie", 2, 5, 5);
        assertEquals(-1, new Seen(high.scene).until(10, 2.6f));
    }

    @Test
    void itClimbsALadderAndASpiderAnyWall() {
        Place ladder = new Place(12, 4, 5).floor(0, 2, 7, 8, 0).fill(7, -1, 2, 15, 4, 8, "minecraft:stone").fill(6, 0, 4, 7, 4, 6, "minecraft:ladder[facing=west]");
        ladder.foe("zombie", 2, 0, 5);
        reaches(ladder, 25, "climb");
        Place wall = new Place(12, 4, 5).floor(0, 2, 7, 8, 0).fill(7, -1, 2, 15, 4, 8, "minecraft:stone");
        wall.foe("spider", 2, 0, 5);
        reaches(wall, 25, "climb");
        Place none = new Place(12, 4, 5).floor(0, 2, 7, 8, 0).fill(7, -1, 2, 15, 4, 8, "minecraft:stone").fill(6, 0, 4, 7, 4, 6, "minecraft:ladder[facing=west]");
        none.foe("wolf", 2, 0, 5);
        assertEquals(-1, new Seen(none.scene).until(10, 2.6f));
    }

    private static Place pool(String mob) {
        Place place = new Place(12, 0, 5).fill(-1, -5, 1, 16, 0, 9, "minecraft:stone").fill(4, -4, 1, 9, 0, 9, "minecraft:water");
        place.foe(mob, 2, 0, 5);
        return place;
    }

    @Test
    void itSwimsOrGoesAroundOrStaysDry() {
        reaches(pool("drowned"), 20, "swim");
        reaches(pool("zombie"), 20, "swim");
        Seen dry = new Seen(pool("iron_golem").scene);
        assertEquals(-1, dry.until(10, 2.6f));
        assertTrue(dry.lowest > -0.1f && !dry.did.contains("swim"), dry.lowest + " " + dry.did);
        // With a bridge there is a way.
        Place bridge = pool("iron_golem");
        bridge.fill(4, -1, 1, 9, 0, 4, "minecraft:stone");
        Seen around = reaches(bridge, 25);
        assertTrue(around.lowest > -0.1f && !around.did.contains("swim"));
    }

    @Test
    void theDrownedDivesAfterWhoIsBelow() {
        Place place = new Place(6.5f, -3.9f, 5).fill(-1, -5, 1, 16, 0, 9, "minecraft:stone").fill(4, -4, 2, 9, 0, 8, "minecraft:water");
        place.foe("drowned", 2, 0, 5);
        Seen seen = new Seen(place.scene);
        // The hero goes down again and again.
        float deepest = 0;
        for (int i = 0; i < 300; i++) {
            seen.game.input(1, new InputCommand(i + 1, 0, 0, 0, 0), STEP);
            seen.tick();
            deepest = Math.min(deepest, seen.foes().getFirst().y());
        }
        assertTrue(seen.did.contains("swim"));
        assertTrue(Math.abs(seen.foes().getFirst().y() - seen.hero().y()) < 1, seen.foes() + " " + seen.hero());
    }

    /** They wait for each other at a ladder and at a gap, and all of them get there. */
    @Test
    void aGroupDoesNotBlockItself() {
        Place ladder = new Place(12, 4, 5).floor(-8, 0, 7, 10, 0).fill(7, -1, 0, 20, 4, 10, "minecraft:stone").fill(6, 0, 4, 7, 4, 6, "minecraft:ladder[facing=west]");
        for (int i = 0; i < 10; i++) ladder.foe("zombie", -6 + i % 5 * 1.5f, 0, 2 + i / 5 * 3);
        Seen seen = new Seen(ladder.scene);
        float took = seen.until(60, 5);
        assertTrue(took >= 0, "" + seen.foes());
        System.out.println("ten up a ladder in " + took + " s");
        Place gap = new Place(12, 0, 5).floor(-8, 2, 5, 8, 0).floor(7, 0, 20, 10, 0);
        for (int i = 0; i < 10; i++) gap.foe("zombie", -6 + i % 5 * 1.5f, 0, 3.5f + i / 5 * 3);
        seen = new Seen(gap.scene);
        took = seen.until(40, 5);
        assertTrue(took >= 0, "" + seen.foes());
        assertTrue(seen.lowest > -0.5f, "nobody falls: " + seen.lowest);
        System.out.println("ten over a gap in " + took + " s");
    }

    /** One without any way looks from the edge, goes back to its place after a while and stays there. */
    @Test
    void oneThatCannotGetThereWaitsWithoutTrembling() {
        Place place = new Place(16, 0, 5).floor(0, 2, 6, 8, 0).floor(14, 2, 19, 8, 0);
        place.foe("zombie", 2, 0, 5);
        Seen seen = new Seen(place.scene);
        float furthest = 0;
        for (int i = 0; i < 150; i++) {
            seen.tick();
            furthest = Math.max(furthest, seen.foes().getFirst().x());
        }
        assertTrue(furthest > 4.5f, "it goes to the edge: " + furthest);
        for (int i = 0; i < 300; i++) seen.tick();
        EntityState at = seen.foes().getFirst();
        assertTrue(Math.abs(at.x() - 2) < 0.6f, "it is back: " + at);
        int turns = 0;
        for (int i = 0; i < 300; i++) {
            EntityState was = seen.foes().getFirst();
            seen.tick();
            EntityState now = seen.foes().getFirst();
            if (!now.animation().equals("idle") || Math.abs(now.x() - was.x()) > 0.001f || Math.abs(now.yaw() - was.yaw()) > 0.01f) turns++;
        }
        assertTrue(turns < 5, "it trembles in " + turns + " ticks");
        assertTrue(seen.lowest > -0.1f);
    }

    /** Whatever the floor is like and wherever the hero runs, nobody falls out of the level by itself. */
    @Test
    void nobodyFallsIntoTheVoidOrTheLava() {
        String[] mobs = {"zombie", "spider", "drowned", "slime", "iron_golem", "wolf", "enderman"};
        int jumps = 0;
        for (int seed = 0; seed < 25; seed++) {
            Random random = new Random(seed);
            Place place = new Place(20, 0, 5).floor(17, 2, 23, 8, 0);
            List<float[]> tops = new ArrayList<>();
            for (int i = 0; i < 24; i++) {
                int x = random.nextInt(36), z = random.nextInt(-6, 14), y = random.nextInt(-3, 4), wide = random.nextInt(2, 7), deep = random.nextInt(2, 7);
                if (x < 23 && x + wide > 17 && z < 8 && z + deep > 2) continue;
                place.fill(x, y - 1, z, x + wide, y, z + deep, "minecraft:stone");
                tops.add(new float[] {x + wide / 2f, y, z + deep / 2f});
            }
            // Under it all there is something that burns.
            place.fill(-5, -12, -10, 45, -11, 22, "minecraft:stone").fill(-5, -11, -10, 45, -9, 22, "minecraft:lava");
            for (int i = 0; i < Math.min(8, tops.size()); i++) {
                float[] at = tops.get(i);
                if (place.grid.get(Math.round(at[0]), (int) at[1], Math.round(at[2])) == null) place.foe(mobs[random.nextInt(mobs.length)], at[0], at[1], at[2]);
            }
            Seen seen = new Seen(place.scene);
            float x = 0, z = 0;
            java.util.Map<Integer, List<String>> past = new java.util.HashMap<>();
            Set<Integer> fell = new HashSet<>();
            for (int i = 0; i < 900; i++) {
                if (i % 15 == 0) {
                    float a = random.nextFloat() * 7;
                    x = (float) Math.sin(a);
                    z = (float) Math.cos(a);
                }
                EntityState hero = seen.hero();
                if (hero.x() + x < 17.5f || hero.x() + x > 22.5f) x = 0;
                if (hero.z() + z < 2.5f || hero.z() + z > 7.5f) z = 0;
                seen.game.input(1, new InputCommand(i + 1, x, z, 0, 0), STEP);
                seen.tick();
                for (EntityState foe : seen.foes()) past.computeIfAbsent(foe.id(), k -> new ArrayList<>()).add(String.format("%n%d %.2f %.2f %.2f %.2f %s", i, foe.x(), foe.y(), foe.z(), foe.yaw(), foe.animation()));
                for (EntityState foe : seen.foes()) if (foe.y() < -7 && fell.add(foe.id())) fail(place.scene.entity(Integer.parseInt(foe.type().substring(6))).name + " level " + seed + ", tick " + i + ": " + foe + past.get(foe.id()).subList(Math.max(0, i - 34), Math.max(0, i - 10)));
            }
            if (seen.did.contains("jump")) jumps++;
        }
        assertTrue(jumps > 12, "levels with jumps: " + jumps);
    }

    /** It bends first, for as long as a player needs to see it, and a save made in the air has it where it stood. */
    @Test
    void aJumpIsSeenComingAndASaveNeverLeavesItOverTheHole() {
        Place place = gap();
        Seen seen = new Seen(place.scene);
        int bent = 0;
        boolean air = false;
        for (int i = 0; i < 300; i++) {
            seen.tick();
            EntityState foe = seen.foes().getFirst();
            if (!foe.animation().equals("jump")) continue;
            if (foe.y() < 0.01f && !air) bent++;
            else if (!air) {
                air = true;
                assertTrue(foe.x() < 5.6f, "" + foe);
                for (int j = 0; j < 4; j++) seen.tick();
                seen.game.keep();
                assertTrue(seen.foes().getFirst().y() > 0.3f);
                break;
            }
        }
        assertTrue(air && bent >= 9, bent + " ticks before it goes");
        Seen again = new Seen(place.scene, seen.saved);
        EntityState foe = again.foes().getFirst();
        assertEquals(0, foe.y(), 0.05f);
        assertTrue(foe.x() < 5.5f && foe.x() > 4, "" + foe);
        assertTrue(again.until(15, 2.6f) >= 0);
    }

    /** What moves is never where it was when it would land: it only jumps where nothing does. A gate that opens is a way as soon as it does. */
    @Test
    void platformsGatesWindsAndBoxes() {
        Place raft = new Place(16, 0, 5).floor(0, 2, 5, 8, 0).floor(13, 2, 19, 8, 0);
        Entity platform = raft.scene.create("platform");
        platform.transform.position.set(7, -0.3f, 5);
        platform.add(new dev.deritu.blockgine.scene.BoxCollider(3, 0.3f, 3));
        var mover = platform.add(new dev.deritu.blockgine.logic.Mover());
        mover.moveX = 4;
        mover.seconds = 2;
        mover.loop = true;
        for (int i = 0; i < 4; i++) raft.foe("zombie", 1 + i, 0, 3 + i);
        Seen seen = new Seen(raft.scene);
        for (int i = 0; i < 1800; i++) seen.tick();
        System.out.println("with a raft: " + seen.did + " " + seen.lowest + " " + seen.foes().stream().map(e -> e.x()).toList());
        assertEquals(4, seen.foes().size());
        assertTrue(seen.lowest > -0.5f, "" + seen.lowest);

        Place gate = new Place(12, 0, 5).floor(0, 2, 15, 8, 0).fill(6, 0, 2, 7, 4, 4, "minecraft:stone").fill(6, 0, 6, 7, 4, 8, "minecraft:stone");
        Entity door = gate.scene.create("gate");
        door.transform.position.set(6.5f, 0, 5);
        door.add(new dev.deritu.blockgine.scene.BoxCollider(1, 4, 2));
        var opens = door.add(new dev.deritu.blockgine.logic.Mover());
        opens.moveY = -4.2f;
        opens.on = "open";
        var timer = gate.scene.create("timer").add(new dev.deritu.blockgine.logic.Timer());
        timer.every = 8;
        timer.times = 1;
        timer.signal = "open";
        gate.foe("zombie", 2, 0, 5);
        seen = new Seen(gate.scene);
        assertEquals(-1, seen.until(7, 2.6f));
        assertTrue(seen.until(12, 2.6f) >= 0, seen.foes() + " " + seen.did);

        // A wind that blows them into the hole: with it there is no way, and without it there is.
        for (float push : new float[] {0, -14}) {
            Place wind = gap();
            Entity blows = wind.scene.create("wind");
            blows.transform.position.set(6, -2, 5);
            var air = blows.add(new dev.deritu.blockgine.logic.Push());
            air.width = 1.8f;
            air.depth = 8;
            air.height = 6;
            air.pushX = push;
            seen = new Seen(wind.scene);
            float took = seen.until(12, 2.6f);
            assertEquals(push == 0, took >= 0, push + " " + took);
            assertEquals(1, seen.foes().size());
            assertTrue(seen.lowest > -0.5f, "" + seen.lowest);
        }
    }

    @Test
    void helpersFollowOverAGapAndTheOnesOfBeforeAreBroughtOver() {
        for (boolean agile : new boolean[] {true, false}) {
            Place place = new Place(2, 0, 5).floor(0, 2, 6, 8, 0).floor(8, 2, 14, 8, 0);
            GameAbility calls = OwnAbilitiesTest.ability("Calls", GameAbility.Shape.AROUND, a -> {
                a.rest = 50;
                a.agile = agile;
            }, OwnAbilitiesTest.effect(GameAbility.Does.CALL, e -> {
                e.calls = "zombie";
                e.howMany = 1;
                e.seconds = 40;
            }));
            place.scene.create("ability").add(calls);
            HeroKind hero = place.scene.create("hero").add(new HeroKind());
            hero.name = "Tester";
            hero.first = "Calls";
            Goal goal = place.scene.all(Goal.class).getFirst();
            goal.jump = 1.6f;
            Seen seen = new Seen(place.scene);
            Set<String> did = new HashSet<>();
            int sequence = 0;
            for (int i = 0; i < 420; i++) {
                float x = seen.hero().x();
                int buttons = i == 10 ? CrystalDepthsGame.SPIN : 0;
                if (x > 5.2f && x < 5.7f && i > 60) buttons |= CrystalDepthsGame.JUMP;
                seen.game.input(1, new InputCommand(++sequence, i > 60 && x < 12 ? 1 : 0, 0, 0, buttons), STEP);
                seen.tick();
                seen.game.entities().stream().filter(e -> e.type().startsWith(Look.ALLY)).forEach(e -> did.add(e.animation()));
            }
            assertTrue(seen.hero().x() > 11, "" + seen.hero());
            EntityState ally = seen.game.entities().stream().filter(e -> e.type().startsWith(Look.ALLY)).findFirst().orElseThrow();
            assertTrue(ally.x() > 8, agile + " " + ally);
            assertEquals(agile, did.contains("jump"), "" + did);
        }
    }

    /** The level of the examples does show it: each of them comes to somebody who only stands there. */
    @Test
    void theExampleShowsAJumpAClimbAndASwim() {
        Scene level = Samples.NOWHERE_TO_HIDE.make();
        level.all(Foe.class).forEach(foe -> foe.damage = 0);
        Seen seen = new Seen(level);
        Set<Integer> came = new HashSet<>();
        for (int i = 0; i < 600; i++) {
            seen.tick();
            EntityState hero = seen.hero();
            for (EntityState foe : seen.foes()) if (Math.hypot(foe.x() - hero.x(), foe.z() - hero.z()) < 3 && Math.abs(foe.y() - hero.y()) < 1) came.add(foe.id());
        }
        // How long the first look at the whole level takes, for each kind.
        var world = Level.physics(level);
        for (String mob : List.of("husk", "drowned", "spider")) {
            Foe foe = level.all(Foe.class).stream().filter(each -> each.entity().name.equals(mob)).findFirst().orElseThrow().checked();
            Ways ways = new Ways(world, Gait.of(foe));
            Ways.Trail trail = ways.trail(6000);
            int ticks = 0;
            long before = System.nanoTime();
            for (; !trail.known(); ticks++) {
                ways.work(100);
                trail.follow(new org.joml.Vector3f(0, 0, -3));
            }
            System.out.printf("%s: %d hundreds of steps, %.1f ms%n", mob, ticks, (System.nanoTime() - before) / 1e6);
            assertTrue(ticks < 1000, mob + " " + ticks);
        }
        assertEquals(6, came.size(), seen.foes().toString());
        assertTrue(seen.did.containsAll(Set.of("jump", "climb", "swim")), "" + seen.did);
    }

    /** Sixty of them in a level of ledges, gaps, ladders and water, after somebody who does not stop. Printed, and with a limit that only something wrong goes over. */
    @Test
    void sixtyOfThemCostLittle() {
        for (boolean agile : new boolean[] {false, true, false, true}) {
            Place place = new Place(20, 0, 5).floor(0, -14, 40, 24, 0);
            for (int x = 4; x < 36; x += 8) for (int z = -10; z < 20; z += 8) {
                if ((x + z) % 16 == 2) place.fill(x, 0, z, x + 3, 2, z + 3, "minecraft:stone").fill(x - 1, 0, z, x, 2, z + 1, "minecraft:ladder[facing=west]");
                else place.fill(x, -1, z, x + 2, 0, z + 5, "minecraft:air");
            }
            place.fill(16, -4, 12, 26, -3, 20, "minecraft:stone").fill(16, -3, 12, 26, 0, 20, "minecraft:water");
            String[] mobs = {"zombie", "spider", "drowned", "slime", "wolf", "husk"};
            for (int i = 0; i < 60; i++) {
                Foe foe = place.foe(mobs[i % 6], 1 + i % 10 * 0.9f, 0, -13 + i / 10 * 0.9f);
                if (agile) continue;
                foe.jump = foe.drop = 0;
                foe.climbs = "Ladders";
                foe.water = "Floats";
            }
            Seen seen = new Seen(place.scene);
            long[] took = new long[900];
            for (int i = 0; i < took.length; i++) {
                float turn = i / 60f;
                seen.game.input(1, new InputCommand(i + 1, (float) Math.sin(turn), (float) Math.cos(turn), 0, 0), STEP);
                long before = System.nanoTime();
                seen.game.tick(STEP);
                took[i] = System.nanoTime() - before;
            }
            java.util.Arrays.sort(took);
            double usual = java.util.Arrays.stream(took).average().orElseThrow() / 1e6, worst = took[took.length * 99 / 100] / 1e6;
            System.out.printf("60 enemies, agile %s: %.2f ms in a tick, 99 of 100 under %.2f ms, worst %.2f, left %d%n", agile, usual, worst, took[took.length - 1] / 1e6, seen.foes().size());
            assertTrue(usual < 15, usual + " ms");
        }
    }

    private static int format(java.nio.file.Path folder, Scene level, Scene foes, Scene abilities) throws Exception {
        var projects = new dev.deritu.blockgine.project.Projects(folder, "test", () -> "x");
        var game = projects.create("Moves", "The gates", Level.serializer().write(level));
        for (var each : java.util.Map.of(dev.deritu.blockgine.project.Projects.FOES, foes, dev.deritu.blockgine.project.Projects.ABILITIES, abilities).entrySet()) {
            if (each.getValue().entities().isEmpty()) continue;
            java.nio.file.Path file = game.folder().resolve(each.getKey());
            java.nio.file.Files.createDirectories(file.getParent());
            java.nio.file.Files.writeString(file, Level.serializer().write(each.getValue()));
        }
        try (var zip = new java.util.zip.ZipFile(projects.share(game, List.of(), (path, bytes) -> {}).toFile())) {
            String manifest = new String(zip.getInputStream(zip.getEntry("game.json")).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            return com.google.gson.JsonParser.parseString(manifest).getAsJsonObject().get("format").getAsInt();
        }
    }

    /** Only a game with something of this asks for a version that knows it. The rest is written as before, to the letter. */
    @Test
    void onlyAGameThatNeedsThemAsksForThisVersion(@org.junit.jupiter.api.io.TempDir java.nio.file.Path folder) throws Exception {
        Scene none = new Scene();
        int number = 0;
        for (String with : List.of("", "jump", "drop", "climbs", "water")) {
            Scene level = Level.blank(1), foes = new Scene();
            Foe foe = level.create("one: \"jump\": 3").add(new Foe());
            foe.moves = "charge, \"water\": {";
            GameFoe own = foes.create("own").add(new GameFoe());
            own.name = "own";
            assertFalse(Level.serializer().write(level).contains("climbs") || Level.serializer().write(foes).contains("climbs"));
            assertEquals(1, format(folder.resolve("" + number++), level, none, none), with);
            assertEquals(5, format(folder.resolve("" + number++), level, foes, none), with);
            if (with.isEmpty()) continue;
            foe.jump = own.jump = with.equals("jump") ? 1 : 0;
            foe.drop = own.drop = with.equals("drop") ? 1 : 0;
            foe.climbs = own.climbs = with.equals("climbs") ? "Walls" : "Ladders";
            foe.water = own.water = with.equals("water") ? "Swims" : "Floats";
            assertEquals(8, format(folder.resolve("" + number++), level, none, none), with);
            assertEquals(8, format(folder.resolve("" + number++), Level.blank(1), foes, none), with);
        }
        Scene abilities = new Scene();
        GameAbility calls = abilities.create("calls").add(new GameAbility());
        calls.name = "Calls";
        calls.does.add(OwnAbilitiesTest.effect(GameAbility.Does.CALL, e -> {}));
        assertEquals(7, format(folder.resolve("" + number++), Level.blank(1), none, abilities));
        calls.agile = true;
        assertEquals(8, format(folder.resolve("" + number), Level.blank(1), none, abilities));
    }

    /** What a file says may be anything. */
    @Test
    void wildValuesDoNoHarm() {
        Foe foe = new Foe();
        foe.jump = Float.NaN;
        foe.drop = 1e30f;
        foe.climbs = null;
        foe.water = "lava, please";
        Foe made = foe.checked();
        assertEquals(List.of(0f, Gait.MOST_DROP, "Ladders", "Floats"), List.of(made.jump, made.drop, made.climbs, made.water));
        assertNull(Gait.of(new Foe().checked()));
        GameFoe own = new GameFoe();
        own.jump = 99;
        assertTrue(own.impossible().stream().anyMatch(limit -> limit.field().equals("jump")));
        assertEquals(Gait.MOST_JUMP, own.checked().jump);
    }

    /** The check knows with the same ways: one that cannot come is told. */
    @Test
    void theCheckKnowsWhoCanCome() {
        String stranded = "With what it can do, this enemy never gets to where the players come into its room: look at how high it jumps, how far it drops, what it climbs and what it does in water";
        Place high = new Place(12, 0, 5).floor(-6, 2, 6, 8, 4).floor(6, 2, 15, 8, 0);
        Foe foe = high.foe("zombie", -4, 4, 5);
        assertEquals(List.of(stranded), told(high.scene));
        foe.shoots = true;
        assertEquals(List.of(), told(high.scene));
        foe.shoots = false;
        foe.drop = 5;
        assertEquals(List.of(), told(high.scene));
        // One of before, that only walks: as always.
        foe.jump = foe.drop = 0;
        assertEquals(List.of(), told(high.scene));

        // Between four walls.
        Scene closed = Level.blank(2);
        Entity spider = closed.create("spider");
        spider.transform.position.set(9, 0, 9);
        Foe inside = spider.add(new Foe());
        for (int i = 0; i < 4; i++) {
            Entity wall = closed.create("wall");
            wall.transform.position.set(9 + (i == 0 ? 4 : i == 1 ? -4 : 0), 0, 9 + (i == 2 ? 4 : i == 3 ? -4 : 0));
            wall.add(new dev.deritu.blockgine.scene.BoxCollider(i < 2 ? 1 : 9, 3, i < 2 ? 9 : 1));
        }
        assertEquals(List.of(), told(closed));
        inside.jump = 1;
        assertEquals(List.of(stranded), told(closed));
        inside.climbs = "Walls";
        inside.drop = 4;
        assertEquals(List.of(), told(closed));
    }

    private static List<String> told(Scene scene) {
        return WayCheck.of(scene, Rooms.of(scene), List.of()).stream().map(problem -> problem.text()).sorted((a, b) -> b.compareTo(a)).toList();
    }
}
