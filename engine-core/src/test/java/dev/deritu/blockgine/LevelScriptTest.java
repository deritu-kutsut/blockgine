package dev.deritu.blockgine;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.deritu.blockgine.logic.LevelLogic;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.logic.ScriptWorld;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import dev.deritu.blockgine.script.ScriptException;
import dev.deritu.blockgine.script.Thing;
import java.util.ArrayList;
import java.util.List;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** Scripts inside of a level, with a game that writes down what they do. */
class LevelScriptTest {
    private static final float TICK = 1 / 30f;
    private static final Gson GSON = new GsonBuilder().serializeSpecialFloatingPointValues().create();
    private static final Thing ANA = new Thing(Thing.Kind.PLAYER, "Ana");

    private static final class Play implements LevelLogic.Host, ScriptWorld {
        final Scene scene;
        final PhysicsWorld world = new PhysicsWorld();
        final Body player = new Body(0.8f, 1.8f);
        final List<String> log = new ArrayList<>();
        final LevelLogic logic;
        float health = 10;

        Play(Scene scene) {
            this.scene = scene;
            world.addStatic(new Box(-50, -1, -50, 50, 0, 50));
            player.manual = true;
            logic = new LevelLogic(scene, world, this);
        }

        Play run(float seconds) {
            for (int i = 0; i < Math.round(seconds / TICK); i++) logic.tick(TICK, List.of(player));
            return this;
        }

        Play again() {
            Play next = new Play(new SceneSerializer().read(new SceneSerializer().write(scene)));
            next.logic.restore(GSON.fromJson(GSON.toJson(logic.save()), LevelLogic.State.class));
            return next;
        }

        EntityState part(int index) {
            return logic.states().get(index);
        }

        public void hurt(Body body, float damage) {}

        public void message(Entity entity) {}

        public void signal(String name) {
            log.add("> " + name);
        }

        public void happened(String name, Entity entity) {}

        public ScriptWorld scripts() {
            return this;
        }

        public List<Thing> players() {
            return List.of(ANA);
        }

        public Body body(Thing thing) {
            return thing.equals(ANA) ? player : null;
        }

        public float health(Thing thing) {
            return thing.equals(ANA) ? health : 0;
        }

        public boolean hurt(Thing thing, float amount) {
            health -= amount;
            return true;
        }

        public boolean heal(Thing thing, float amount) {
            health += amount;
            return true;
        }

        public void show(String text, float seconds) {
            log.add(text);
        }

        public void sound(String name, Vector3f at) {
            log.add("sound " + name + (at == null ? "" : " " + at.x));
        }

        public void particles(String name, Vector3f at, int count) {
            log.add(count + " " + name + " " + at.x);
        }

        public void failed(Entity entity, ScriptException why) {
            log.add(entity.name + ": " + why.getMessage());
        }
    }

    private final Scene scene = new Scene();

    private Entity at(String name, float x, float y, float z) {
        Entity entity = scene.create(name);
        entity.transform.position.set(x, y, z);
        return entity;
    }

    private Script script(String name, String text) {
        Script script = at(name, 0, 0, 0).add(new Script());
        script.text = text;
        return script;
    }

    @Test
    void hearsAndSendsAsAllTheOthers() {
        Trigger trigger = at("hall", 5, 0, 0).add(new Trigger());
        trigger.signal = "in";
        script("rules", "on signal \"in\"\nsend \"Gate, bell\"\nshow(players(\"hall\"))\nshow(players(\"HALL\") == players())\nend\non start\nshow(players(\"hall\"))\nend");
        Play play = new Play(scene).run(0.2f);
        play.player.position.set(5, 0, 0);
        play.run(0.2f);
        assertEquals(List.of("> start", "[]", "> in", "[Ana]", "true", "> gate", "> bell"), play.log);
    }

    @Test
    void movesAndTurnsWhatHasAMover() {
        Entity lift = at("lift", 3, 0, 0);
        lift.add(new Mover());
        BoxCollider box = lift.add(new BoxCollider());
        box.width = box.depth = 2;
        box.height = 1;
        at("stone", 0, 0, 0);
        script("rules", "on start\nmove(\"lift\", 0, 4, 0, 2)\nturn(\"lift\", 90, 1)\nwait 3\nshow(position(\"lift\"))\nmove(\"lift\", 0, 1, 0, 0)\nwait 2\nmove(\"stone\", 1, 1, 1)\nend");
        Play play = new Play(scene);
        play.player.position.set(3, 1, 0);
        play.run(1);
        assertEquals(2, play.part(0).y(), 0.2f);
        assertTrue(play.player.position.y > 2.7f, "who is on top goes up with it: " + play.player.position);
        play = play.again();
        assertEquals(2, play.part(0).y(), 0.2f, "it is half way after coming back too");
        play.run(3);
        assertEquals(Math.PI / 2, play.part(0).yaw(), 0.01f);
        assertEquals(List.of("[3, 4, 0]"), play.log);
        assertEquals(1, play.part(0).y(), 0.01f);
        play = play.again();
        assertEquals(1, play.part(0).y(), 0.01f);
        play.run(2);
        assertEquals(List.of("rules: Line 8: stone needs a Mover to be moved by a script"), play.log);
        assertEquals(List.of("rules: Line 8: stone needs a Mover to be moved by a script"), play.again().run(1).log);
    }

    @Test
    void namesOfTheSameGroupComeFirst() {
        for (int i = 0; i < 2; i++) {
            Entity group = at("group", i * 10, 0, 0);
            Entity lamp = scene.create("lamp"), rules = scene.create("rules " + i);
            lamp.parent(group);
            rules.parent(group);
            lamp.transform.position.set(1, 0, 0);
            rules.add(new Script()).text = "on start\nsound(\"minecraft:block.bell.use\", \"lamp\")\nend";
        }
        assertEquals(List.of("sound minecraft:block.bell.use 1.0", "sound minecraft:block.bell.use 11.0"), new Play(scene).run(0.04f).log.subList(1, 3));
    }

    @Test
    void whatIsWrongStopsOnlyThatScript() {
        script("typo", "on start");
        script("slow", "on start\nwhile true\nend\nend");
        script("lost", "on start\nsound(\"a\", \"nowhere\")\nend");
        script("far", "on start\nparticles(\"flame\", [0, 0, 1000000])\nend");
        script("fine", "on start\nparticles(\"flame\", [1, 0, 0], 3)\nhurt(players()[1], 4)\nheal(players()[1], 1)\nshow(health(players()[1]))\nshow(distance([0, 0, 0], [3, 4, 0]))\nend");
        script("other", "on start\nshow(spawn(\"minion\", [0, 0, 0]))\nend");
        Play play = new Play(scene).run(0.5f);
        assertEquals(List.of("> start", "typo: Line 1: What begins here has no end", "slow: Line 2: This goes on for too long without a wait", "lost: Line 2: There is no object called nowhere",
                "far: Line 2: This number goes from -10000 to 10000", "3 flame 1.0", "7", "5", "other: Line 2: This game cannot do that"), play.log);
    }

    @Test
    void manyScriptsShareTheTime() {
        // Each one stays below its own limit, and together they are above that of the level.
        for (int i = 0; i < 40; i++) script("busy " + i, "let n = 0\nevery 0.1 seconds\nfor i from 1 to 1000\nn += 1\nend\nif n == 5000\nsend \"done " + i + "\"\nend\nend");
        long before = System.nanoTime();
        Play play = new Play(scene).run(6);
        System.out.println("40 busy scripts: " + (System.nanoTime() - before) / 180 / 1000 + " microseconds in each tick");
        assertEquals(40, play.log.stream().filter(text -> text.startsWith("> done")).count(), play.log.toString());
    }

    @Test
    void aFloodDoesNotReachTheOthers() {
        script("loud", "every 0.1 seconds\nfor i from 1 to 100\nsound(\"a\")\nend\nend");
        script("eager", "every 0.1 seconds\nfor i from 1 to 100\nheal(players()[1], 1)\nend\nend");
        script("chatty", "every 0.1 seconds\nfor i from 1 to 100\nsend \"x\" + i\nend\nend");
        Play play = new Play(scene).run(2);
        assertTrue(play.log.stream().filter("sound a"::equals).count() <= 32 + 60 * 2);
        assertTrue(play.health < 1000, "" + play.health);
        assertTrue(play.log.contains("eager: Line 3: Too many things at the same time"), play.log.toString());
        assertEquals(1, play.log.stream().filter(text -> text.contains("Line")).count());
        for (int i = 0; i < Script.MAX; i++) script("more", "");
        assertThrows(IllegalArgumentException.class, () -> new Play(scene));
    }
}
