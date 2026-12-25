package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.input.Pad;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.UiPainter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The cameras of a level: where they are, what the pointer shows with each one, and a match with the mouse, with a gamepad and with the bot. */
class AngleTest {
    private static final String LOOKS = "hero:1.0.0.0.0.0";
    private static final int W = 1280, H = 720;

    @TempDir
    Path folder;
    private DepthsApp app;
    private final Pad.State held = new Pad.State();
    private boolean padded;
    private final List<String> texts = new java.util.ArrayList<>();

    @AfterEach
    void close() {
        if (app != null) app.close();
    }

    private static EntityState at(int id, String type, float x, float y, float z, float yaw) {
        return new EntityState(id, type, x, y, z, yaw, 0, "idle", 0, 1);
    }

    private static DepthsView view(Scene level, Angle angle) {
        QuestTest.goal(level, "").view = Angle.NAMES.get(angle.ordinal()).toLowerCase();
        return new DepthsView(DepthsAssets.open(), level, AudioOutput.SILENT);
    }

    private static void look(DepthsView view, EntityState... states) {
        Map<Integer, EntityState> all = new HashMap<>();
        for (EntityState state : states) all.put(state.id(), state);
        for (int i = 0; i < 80; i++) view.update(all, 1, 0.05f);
    }

    @Test
    void nothingHidesTheHero() {
        for (Angle angle : List.of(Angle.BEHIND, Angle.SIDE)) {
            Scene level = FreeLevels.tower();
            PhysicsWorld world = Level.physics(level);
            DepthsView view = view(level, angle);
            assertSame(angle, view.angle);
            for (int zoom = 0; zoom < 3; zoom++) {
                for (float[] p : new float[][] {{1, 0, 1}, {11, 0, 11}, {21, 0, 1}, {27, 0, 19}, {14, 0, 7}, {27, 0, 21}, {21.5f, FreeLevels.UP, 18.5f}, {13, FreeLevels.UP, 1}}) {
                    for (int turn = 0; turn < 8; turn++) {
                        view.turn(1);
                        look(view, at(1, LOOKS, p[0], p[1], p[2], 0));
                        Vector3f eye = view.camera().position();
                        if (angle == Angle.BEHIND) assertTrue(world.free(Box.centered(eye.x, eye.y, eye.z, 0.05f, 0.05f, 0.05f)), "the camera is in a wall at " + eye);
                        for (float up : new float[] {0.8f, 1, 1.6f}) {
                            Vector3f body = new Vector3f(p[0], p[1] + up, p[2]), way = new Vector3f(body).sub(eye);
                            float whole = way.length();
                            way.div(whole);
                            for (float t = 0.05f; t < whole - 0.1f; t += 0.05f) {
                                Vector3f on = new Vector3f(eye).fma(t, way);
                                if (world.free(Box.centered(on.x, on.y, on.z, 0.01f, 0.01f, 0.01f))) continue;
                                assertTrue(view.cutaway().hides(eye, on), angle + " turn " + turn + " zoom " + zoom + ": the hero at " + body + " is behind " + on);
                            }
                        }
                    }
                }
                view.zoom();
            }
        }
    }

    /** Behind the hero no wall has to be cut: the camera is on his side of it. */
    @Test
    void theCameraBehindTheHeroStaysInTheRoom() {
        DepthsView view = view(QuestTest.hall(), Angle.BEHIND);
        look(view, at(1, LOOKS, 15, 0, 15, 0));
        Vector3f eye = view.camera().position();
        assertEquals(15, eye.x, 0.1f);
        assertTrue(eye.z < 9.5f && eye.y > 3, "at his back, who looks to the south: " + eye);
        look(view, at(1, LOOKS, 15, 0, 1, 0));
        eye = view.camera().position();
        assertTrue(eye.z > -1 && eye.y > 2.5f, "" + eye);
        assertTrue(view.camera().pitch > Angle.BEHIND.pitch + 0.1f, "it looks from higher where there is no room");
        // It comes back when there is.
        look(view, at(1, LOOKS, 15, 0, 20, 0));
        assertEquals(Angle.BEHIND.pitch, view.camera().pitch, 0.02f);
        assertEquals(Angle.BEHIND.zoom[1], view.camera().distance, 0.1f);
        // Who watches sees what the hero does.
        for (int i = 0; i < 100; i++) view.trail(2, 0.05f);
        look(view, at(1, LOOKS, 15, 0, 15, 0));
        assertEquals(0, Math.IEEEremainder(view.camera().yaw - 2 - Math.PI, 2 * Math.PI), 0.02);
    }

    @Test
    void thePointerAimsTheSameWithEveryCamera() {
        for (Angle angle : Angle.values()) {
            DepthsView view = view(QuestTest.hall(), angle);
            EntityState me = at(1, LOOKS, 15, 0, 15, 0.5f);
            look(view, me);
            for (float yaw = -3; yaw < 3.1f; yaw += 0.5f) {
                Vector3f on = view.camera().project(new Vector3f(15 + 4 * (float) Math.sin(yaw), 0.9f, 15 + 4 * (float) Math.cos(yaw)), W, H);
                if (on == null || on.y > H * 2) continue;
                float aim = angle.aim(view.camera(), on.x, on.y, W, H, 2, me, List.of(), e -> false);
                if (angle == Angle.SIDE) {
                    if (Math.abs(Math.sin(yaw)) > 0.2) assertEquals(Math.signum(Math.sin(yaw)) * Math.PI / 2, aim, 0.001, "from the side at " + yaw);
                } else assertEquals(0, Math.IEEEremainder(yaw - aim, 2 * Math.PI), 0.02, angle + " at " + yaw);
            }
            // The sky says a direction too, except from above, where none is seen.
            float sky = angle.aim(view.camera(), W / 2f, 1, W, H, 2, me, List.of(), e -> false);
            assertTrue(Float.isFinite(sky));
            if (angle == Angle.BEHIND) assertEquals(0, Math.IEEEremainder(0.5f - sky, 2 * Math.PI), 0.02, "ahead");
        }
        // One that is a little farther than the hero is hit too.
        DepthsView view = view(QuestTest.hall(), Angle.SIDE);
        EntityState me = at(1, LOOKS, 15, 0, 15, 0), enemy = at(2, "minion", 18, 0, 13, 0);
        look(view, me);
        Vector3f on = view.camera().project(new Vector3f(18, 0.9f, 13), W, H);
        assertEquals(Math.atan2(3, -2), Angle.SIDE.aim(view.camera(), on.x, on.y, W, H, 2, me, List.of(me, enemy), DepthsBot::enemy), 0.01);
        // What the pointer shows over the hero is over him.
        on = view.camera().project(new Vector3f(17, 3, 15), W, H);
        assertTrue(new Vector3f(17, 3, 15).distance(Angle.SIDE.place(view.camera(), on.x, on.y, W, H, me, 0)) < 0.02f);
    }

    // ---- A match ----

    private void play(Angle angle) throws Exception {
        play(angle, level -> {});
    }

    private void play(Angle angle, java.util.function.Consumer<Scene> more) throws Exception {
        Scene level = QuestTest.hall();
        more.accept(level);
        Goal goal = QuestTest.goal(level, "Survive");
        goal.seconds = 600;
        goal.view = Angle.NAMES.get(angle.ordinal());
        Files.writeString(Files.createDirectories(folder.resolve("project/scenes")).resolve("one.scene.json"), Level.serializer().write(level));
        app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder, "Ana", "en_us", () -> {});
        app.pad(state -> {
            if (!padded) return false;
            System.arraycopy(held.down, 0, state.down, 0, held.down.length);
            state.leftX = held.leftX;
            state.leftY = held.leftY;
            state.rightX = held.rightX;
            state.rightY = held.rightY;
            return true;
        });
        frames(1);
        app.action("levels");
        app.action("level play");
        for (int i = 0; i < 400 && app.view() == null; i++) {
            frames(1);
            Thread.sleep(2);
        }
        assertNotNull(app.view());
        app.pointer(W / 2f, H / 2f);
        frames(20);
    }

    private void frames(int count) {
        for (int i = 0; i < count; i++) {
            app.frame(0.034f, W, H);
            texts.clear();
            app.drawInterface(new UiPainter() {
                public void rect(float x, float y, float w, float h, float radius, int color) {}

                public void ellipse(float x, float y, float w, float h, int color) {}

                public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
                    texts.add(text);
                }

                public void lines(List<Line> lines, float x, float y, float w, float h) {}

                public void image(String image, float x, float y, float w, float h, int tint) {}
            });
        }
    }

    private EntityState hero() {
        return app.session().client().entities().get(app.session().client().player());
    }

    /** Walks with a key and returns how far it came, first ahead of the camera and then to its right. */
    private float[] walk(String key) {
        EntityState from = hero();
        float sin = (float) Math.sin(app.view().camera().yaw), cos = (float) Math.cos(app.view().camera().yaw);
        app.input().press(key);
        frames(15);
        app.input().release(key);
        frames(10);
        float x = hero().x() - from.x(), z = hero().z() - from.z();
        return new float[] {-x * sin - z * cos, x * cos - z * sin};
    }

    @Test
    void aMatchBehindTheHero() throws Exception {
        play(Angle.BEHIND);
        float yaw = app.view().camera().yaw;
        frames(20);
        assertEquals(yaw, app.view().camera().yaw, 0.01, "in the middle nothing turns");
        app.pointer(W * 0.95f, H / 2f);
        frames(15);
        app.pointer(W / 2f, H / 2f);
        frames(20);
        assertTrue(app.view().camera().yaw < yaw - 0.8f, "to the right");
        float[] ahead = walk("key.w"), right = walk("key.d");
        assertTrue(ahead[0] > 1.5f && Math.abs(ahead[1]) < 0.2f, ahead[0] + " " + ahead[1]);
        assertTrue(right[1] > 1.5f && Math.abs(right[0]) < 0.2f, right[0] + " " + right[1]);
        assertEquals(0, Math.IEEEremainder(hero().yaw() - app.view().camera().yaw - Math.PI, 2 * Math.PI), 0.1, "he looks where the camera does");
        EntityState before = hero();
        app.input().press("key.w");
        app.input().press("key.space");
        frames(8);
        app.input().release("key.space");
        app.input().release("key.w");
        assertTrue(Math.hypot(hero().x() - before.x(), hero().z() - before.z()) > 2, "a dodge");
        yaw = app.view().camera().yaw;
        app.key("key.x", false);
        frames(30);
        assertEquals(yaw - Math.PI / 4, app.view().camera().yaw, 0.02, "the key looks to that side too");
        // The right stick turns it, and he aims ahead.
        padded = true;
        yaw = app.view().camera().yaw;
        held.rightX = -1;
        frames(10);
        held.rightX = 0;
        frames(20);
        assertTrue(app.view().camera().yaw > yaw + 0.6f, "to the left");
        assertEquals(0, Math.IEEEremainder(hero().yaw() - app.view().camera().yaw - Math.PI, 2 * Math.PI), 0.1);
        // A window stops it.
        padded = false;
        app.action("resume");
        app.key("key.i", false);
        frames(2);
        yaw = app.view().camera().yaw;
        app.pointer(W - 5, H / 2f);
        frames(20);
        assertEquals(yaw, app.view().camera().yaw, 0.01, "not from a window");
    }

    @Test
    void aMatchFromTheSide() throws Exception {
        play(Angle.SIDE);
        assertEquals(0, app.view().camera().yaw);
        float x = hero().x();
        float[] right = walk("key.d");
        assertTrue(right[1] > 1.5f && hero().x() > x + 1.5f);
        app.pointer(W * 0.9f, H * 0.2f);
        frames(5);
        assertEquals(Math.PI / 2, hero().yaw(), 0.05);
        app.pointer(W * 0.1f, H * 0.5f);
        frames(5);
        assertEquals(-Math.PI / 2, hero().yaw(), 0.05);
        app.key("key.x", false);
        frames(20);
        assertEquals(0, app.view().camera().yaw, 0.001, "it does not turn");
        padded = true;
        held.leftX = 1;
        frames(15);
        assertEquals(Math.PI / 2, hero().yaw(), 0.05, "ahead of who walks");
        held.leftX = 0;
        held.rightX = -1;
        frames(10);
        assertEquals(-Math.PI / 2, hero().yaw(), 0.05);
    }

    /** The scene has its own camera, and the one of the game is afterwards where it was. */
    @Test
    void aSceneInTheMiddleOfAMatch() throws Exception {
        for (Angle angle : List.of(Angle.BEHIND, Angle.SIDE)) for (boolean pad : new boolean[] {false, true}) {
            padded = pad;
            play(angle, level -> {
                var scene = level.create("scene").add(new dev.deritu.blockgine.logic.Cutscene());
                scene.on = "now";
                var step = new dev.deritu.blockgine.logic.Cutscene.Step(dev.deritu.blockgine.logic.Cutscene.Kind.CAMERA, 0);

                step.x = 3;
                step.y = 9;
                step.z = 3;
                step.lookX = 20;
                step.view = 70;
                scene.steps.add(step);
                var last = step.copy();
                last.time = 2;
                scene.steps.add(last);
                var clock = level.create("clock").add(new dev.deritu.blockgine.logic.Timer());
                clock.signal = "now";
                clock.every = 2;
                clock.times = 1;
            });
            for (int i = 0; i < 200 && app.view().scene() == null; i++) frames(1);
            assertNotNull(app.view().scene());
            frames(3);
            EntityState before = hero();
            assertEquals(Math.toRadians(70), app.view().camera().fov, 0.01f, "the camera of the scene");
            // The pointer, the stick and the keys do nothing meanwhile.
            app.pointer(W - 5, H / 2f);
            held.rightX = pad ? 1 : 0;
            held.leftX = pad ? 1 : 0;
            app.input().press("key.w");
            frames(25);
            assertEquals(before.x(), hero().x(), 0.05f);
            assertEquals(before.z(), hero().z(), 0.05f);
            app.pointer(W / 2f, H / 2f);
            held.rightX = held.leftX = 0;
            app.input().release("key.w");
            for (int i = 0; i < 200 && app.view().scene() != null; i++) frames(1);
            assertNull(app.view().scene());
            frames(2);
            assertEquals(angle.fov, app.view().camera().fov, 0.01f);
            assertEquals(angle.pitch, app.view().camera().pitch, 0.05f, angle + "");
            double off = angle == Angle.BEHIND ? Math.IEEEremainder(app.view().camera().yaw - before.yaw() - Math.PI, 2 * Math.PI) : app.view().camera().yaw;
            assertEquals(0, off, 0.1, angle + " with the pad " + pad);
            assertTrue(Math.hypot(app.view().camera().target.x - hero().x(), app.view().camera().target.z - hero().z()) < 1);
            close();
            app = null;
        }
    }

    /** In front of somebody who talks the pointer and the stick choose an answer, and do not turn the camera. */
    @Test
    void aTalkInTheMiddleOfAMatch() throws Exception {
        for (Angle angle : List.of(Angle.BEHIND, Angle.SIDE)) for (boolean pad : new boolean[] {false, true}) {
            padded = pad;
            play(angle, level -> {
                var who = level.create("Mira");
                who.transform.position.set(15, 0, 16.5f);
                var talker = who.add(new dev.deritu.blockgine.logic.Talker());
                talker.name = "Mira";
                var line = new dev.deritu.blockgine.logic.Talker.Line(1, "Good morning");
                line.begins = true;
                line.answers.add(new dev.deritu.blockgine.logic.Talker.Answer("Bye", 0));
                line.answers.add(new dev.deritu.blockgine.logic.Talker.Answer("Later", 0));
                talker.lines.add(line);
            });
            float yaw = app.view().camera().yaw;
            app.input().press("key.e");
            frames(2);
            app.input().release("key.e");
            for (int i = 0; i < 60 && !texts.contains("Later"); i++) frames(1);
            assertTrue(texts.contains("Later"), "the talk is open");
            EntityState before = hero();
            app.pointer(W - 5, H * 0.8f);
            held.rightX = held.leftX = pad ? 1 : 0;
            frames(20);
            assertEquals(yaw, app.view().camera().yaw, 0.01, angle + " with the pad " + pad);
            assertEquals(before.x(), hero().x(), 0.05f, angle + " with the pad " + pad);
            assertEquals(before.yaw(), hero().yaw(), 0.05f);
            held.rightX = held.leftX = 0;
            app.pointer(W / 2f, H / 2f);
            close();
            app = null;
        }
    }

    @Test
    void theBotTurnsTheCameraBehindIt() throws Exception {
        play(Angle.BEHIND);
        app.autoplay();
        frames(150);
        double off = Math.IEEEremainder(hero().yaw() - app.view().camera().yaw - Math.PI, 2 * Math.PI);
        assertEquals(0, off, 0.6);
        assertNull(app.view().scene());
    }
}
