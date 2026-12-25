package dev.deritu.blockgine;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import dev.deritu.blockgine.ui.Bindings;
import dev.deritu.blockgine.ui.LienzoImporter;
import dev.deritu.blockgine.ui.UiDocument;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.ui.UiView;
import java.util.ArrayList;
import java.util.List;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class WorldTest {
    private static PhysicsWorld room() {
        PhysicsWorld world = new PhysicsWorld();
        world.addStatic(new Box(-10, -1, -10, 10, 0, 10));
        world.addStatic(new Box(3, 0, -10, 4, 4, 10));
        return world;
    }

    @Test
    void bodiesLandSlideAndNeverCrossWalls() {
        PhysicsWorld world = room();
        Body body = new Body(0.8f, 1.8f);
        body.position.set(0, 3, 0);
        world.add(body);
        for (int i = 0; i < 60; i++) world.step(1 / 30f);
        assertTrue(body.onGround);
        assertEquals(0, body.position.y, 1e-4);
        body.velocity.set(500, 0, 2);
        world.step(1 / 30f);
        assertTrue(body.blocked);
        assertEquals(3 - 0.4f, body.position.x, 0.01);
        assertTrue(body.position.z > 0, "it slides along the wall");
    }

    @Test
    void stepsTriggersRaysAndPushing() {
        PhysicsWorld world = room();
        world.addStatic(new Box(1, 0, -1, 2, 0.3f, 1));
        Body body = new Body(0.8f, 1.8f);
        List<Body> entered = new ArrayList<>();
        world.add(body);
        world.addTrigger(new Box(1, 0, -1, 2, 2, 1), entered::add);
        for (int i = 0; i < 20; i++) {
            body.velocity.x = 2;
            world.step(1 / 30f);
        }
        assertEquals(0.3f, body.position.y, 1e-3, "it climbed the step");
        assertEquals(1, entered.size());
        PhysicsWorld.Hit hit = world.raycast(new Vector3f(0, 1, 5), new Vector3f(1, 0, 0), 20);
        assertEquals(3, hit.distance(), 1e-4);
        assertEquals(new Vector3f(-1, 0, 0), hit.normal());
        assertNull(world.raycast(new Vector3f(0, 1, 5), new Vector3f(1, 0, 0), 2));
        Body other = new Body(0.8f, 1.8f);
        other.position.set(-5, 0, 0);
        Body third = new Body(0.8f, 1.8f);
        third.position.set(-5, 0, 0);
        world.add(other);
        world.add(third);
        for (int i = 0; i < 5; i++) world.step(1 / 30f);
        assertTrue(Math.abs(other.position.x - third.position.x) > 0.79f);
    }

    /** Turned like JOML does, so models and solid boxes agree. */
    @Test
    void turnedBoxesMatchTheirMatrixAndStopBodies() {
        java.util.Random random = new java.util.Random(4);
        for (int i = 0; i < 20000; i++) {
            float yaw = random.nextFloat() * 14 - 7;
            Box still = Box.centered(1, 0, 2, 1 + random.nextFloat() * 4, 2, 1 + random.nextFloat() * 4), box = still.turn(yaw, 0.5f, -1);
            Vector3f point = new Vector3f(random.nextFloat() * 14 - 7, 1, random.nextFloat() * 14 - 7);
            Vector3f back = new Vector3f(point).sub(0.5f, 0, -1).rotateY(-yaw).add(0.5f, 0, -1);
            float edge = Math.min(Math.min(back.x - still.minX(), still.maxX() - back.x), Math.min(back.z - still.minZ(), still.maxZ() - back.z));
            if (Math.abs(edge) < 0.01f) continue;
            Box dot = Box.centered(point.x, 1, point.z, 0.001f, 0.1f, 0.001f);
            assertEquals(edge > 0, box.overlaps(dot), box + " " + point);
            Box body = Box.centered(point.x, 0, point.z, 0.8f, 1.8f, 0.8f);
            float[] exit = box.exit(body);
            assertEquals(box.overlaps(body), body.overlaps(box));
            if (exit != null) assertFalse(box.overlaps(body.move(exit[0] * 1.001f, 0, exit[1] * 1.001f)) && box.exit(body.move(exit[0] * 1.001f, 0, exit[1] * 1.001f))[0] > 0.01f);
        }
        assertEquals(new Box(-1, 0, -2, 1, 1, 2), Box.centered(0, 0, 0, 4, 1, 2).turn((float) Math.PI / 2, 0, 0), "a quarter turn stays exact");
    }

    @Test
    void bodiesSlideAlongTurnedWallsAndNeverCrossThem() {
        for (float yaw : new float[] {0.2f, 0.785f, 1.2f, -0.6f}) {
            PhysicsWorld world = new PhysicsWorld();
            world.addStatic(new Box(-50, -1, -50, 50, 0, 50));
            Box wall = Box.centered(4, 0, 0, 1, 3, 40).turn(yaw, 4, 0);
            world.addStatic(wall);
            for (float speed : new float[] {3, 60}) {
                Body body = new Body(0.8f, 1.8f);
                world.add(body);
                body.position.set(-2, 0, 0);
                float before = body.position.z;
                for (int i = 0; i < 120; i++) {
                    body.velocity.set(speed, body.velocity.y, 0);
                    world.step(1 / 30f);
                    assertFalse(wall.overlaps(body.box()), "inside the wall");
                    Vector3f side = new Vector3f(body.position).sub(4, 0, 0).rotateY(-yaw);
                    if (Math.abs(side.z) < 20) assertTrue(side.x < 0, "crossed " + yaw + " " + side);
                }
                assertTrue(Math.abs(body.position.z - before) > 1, "it follows the wall");
                world.remove(body);
            }
            PhysicsWorld.Hit hit = world.raycast(new Vector3f(-10, 1, 0), new Vector3f(1, 0, 0), 50);
            assertEquals(14 - 0.5f / (float) Math.cos(yaw), hit.distance(), 1e-3f);
            assertEquals(0, hit.normal().distance(new Vector3f(-1, 0, 0).rotateY(yaw)), 1e-4f);
        }
    }

    static class Health extends Component {
        int value = 5;
        transient int started;

        @Override
        protected void start() {
            started++;
        }
    }

    @Test
    void scenesRoundTrip() {
        SceneSerializer serializer = new SceneSerializer().register("health", Health.class);
        Scene scene = new Scene();
        Entity parent = scene.create("parent");
        parent.transform.position.set(1, 2, 3);
        parent.add(new ModelRenderer("a:b.glb"));
        Entity child = scene.spawn("child", 1, 0, 0, e -> e.add(new Health()).value = 9);
        child.parent(parent);
        child.add(new BoxCollider(2, 1, 2));
        String json = serializer.write(scene);
        Scene copy = serializer.read(json);
        assertEquals(json, serializer.write(copy));
        assertEquals(9, copy.entity(child.id()).get(Health.class).value);
        assertEquals(new Box(1, 2, 2, 3, 3, 4), copy.entity(child.id()).get(BoxCollider.class).box());
        copy.update(0.1f);
        copy.update(0.1f);
        assertEquals(1, copy.entity(child.id()).get(Health.class).started);
        copy.remove(copy.entity(parent.id()));
        assertTrue(copy.entities().isEmpty(), "children go with their parent");
        assertThrows(IllegalArgumentException.class, () -> serializer.read(json.replace("\"health\"", "\"java.lang.Runtime\"")));
        assertThrows(IllegalArgumentException.class, () -> parent.parent(child));
    }

    @Test
    void lienzoDesignsBecomeLiveInterfaces() {
        String design = """
                {"title":"T","width":1000,"height":500,"canvas_match":1,"background":[0,0,0,0],"elements":[
                 {"id":1,"name":"Bar","kind":"Slider","x":900,"y":0,"w":100,"h":50,"anchor_min":[1,1],"anchor_max":[1,1],"fill":[255,0,0,255],
                  "targets":{"blockgine":{"bind":"hp","text":"HP {name}"}}},
                 {"id":2,"name":"Box","kind":"Panel","x":0,"y":0,"w":1000,"h":500,"anchor_min":[0,0],"anchor_max":[1,1],"targets":{"blockgine":{"visible":"open"}}},
                 {"id":3,"name":"Go","kind":"Button","parent":2,"x":400,"y":200,"w":200,"h":100,"rot":10,"targets":{"blockgine":{"action":"go"}}}]}""";
        LienzoImporter.Result result = LienzoImporter.convert(design);
        assertEquals(1, result.warnings().size());
        UiDocument document = UiDocument.read(result.document().write());
        boolean[] open = {false};
        Bindings bindings = new Bindings().number("hp", () -> 0.25f).text("name", () -> "42").flag("open", () -> open[0]);
        assertEquals(List.of(), document.validate(bindings));
        assertEquals(3, document.validate(new Bindings().text("hp", () -> "")).size());
        UiView view = new UiView(document, bindings);
        view.layout(2000, 1000);
        assertEquals(new UiView.Rect(1800, 0, 200, 100), view.box("Bar"));
        view.layout(3000, 500);
        assertEquals(new UiView.Rect(2900, 0, 100, 50), view.box("Bar"), "it stays in its corner on a wide screen");
        List<String> drawn = new ArrayList<>();
        view.draw(new UiPainter() {
            public void rect(float x, float y, float w, float h, float radius, int color) {
                drawn.add("rect " + w + " " + Integer.toHexString(color));
            }

            public void ellipse(float x, float y, float w, float h, int color) {}

            public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
                drawn.add(text);
            }

            public void lines(java.util.List<Line> lines, float x, float y, float w, float h) {}

            public void image(String image, float x, float y, float w, float h, int tint) {}
        }, 0, 0);
        assertEquals(List.of("rect 100.0 ff00c4cc", "rect 25.0 ffff0000", "HP 42"), drawn);
        assertNull(view.click(1500, 250), "hidden buttons do not click");
        open[0] = true;
        assertEquals("go", view.click(1500, 250));
    }

    @Test
    void damagedScenesAreRejectedWithOneKindOfError() {
        var serializer = new dev.deritu.blockgine.scene.SceneSerializer();
        for (String text : new String[] {"", "[]", "{", "{\"format\":1}", "{\"format\":1,\"entities\":[{}]}",
                "{\"format\":1,\"entities\":[{\"id\":1,\"name\":\"a\",\"position\":[1],\"rotation\":[],\"scale\":[1,1,1],\"components\":[]}]}"}) {
            assertThrows(IllegalArgumentException.class, () -> serializer.read(text), text);
        }
    }

    /** Each entity hangs from the one before: a small file that took minutes to open. */
    @Test
    void aHostileChainIsRefusedAtOnce() {
        for (boolean backwards : new boolean[] {false, true}) {
            StringBuilder json = new StringBuilder("{\"format\":1,\"entities\":[");
            for (int i = 1; i <= 40_000; i++) {
                int parent = backwards ? i + 1 : i - 1;
                json.append(i == 1 ? "" : ",").append("{\"id\":").append(i).append(",\"name\":\"\",\"position\":[0,0,0],\"rotation\":[0,0,0,1],\"scale\":[1,1,1],\"components\":[]");
                if (parent >= 1 && parent <= 40_000) json.append(",\"parent\":").append(parent);
                json.append('}');
            }
            String chain = json.append("]}").toString();
            var error = assertTimeoutPreemptively(java.time.Duration.ofSeconds(10), () -> assertThrows(IllegalArgumentException.class, () -> new dev.deritu.blockgine.scene.SceneSerializer().read(chain)));
            assertEquals("The entities hang from too many others", error.getMessage());
        }
    }
}
