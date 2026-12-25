package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.render.Cutaway;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** What is seen of a level that is not a row, and what may hide the hero in it. */
class FreeViewTest {
    private static final String LOOKS = "hero:1.0.0.0.0.0";

    private static EntityState at(int id, String type, float x, float y, float z, float yaw) {
        return new EntityState(id, type, x, y, z, yaw, 0, "idle", 0, 1);
    }

    private static DepthsView view(Scene level) {
        return new DepthsView(DepthsAssets.open(), level, AudioOutput.SILENT);
    }

    /** Long enough for the camera to get there. */
    private static void look(DepthsView view, EntityState... states) {
        Map<Integer, EntityState> all = new HashMap<>();
        for (EntityState state : states) all.put(state.id(), state);
        for (int i = 0; i < 60; i++) view.update(all, 1, 0.05f);
    }

    /** Whatever stands between the camera and the hero is left out, from every side and at every distance. */
    @Test
    void nothingHidesTheHero() {
        Scene level = FreeLevels.tower();
        PhysicsWorld world = Level.physics(level);
        DepthsView view = view(level);
        int hidden = 0;
        for (int turn = 0; turn < 8; turn++) {
            for (int zoom = 0; zoom < 3; zoom++) {
                for (float[] p : new float[][] {{1, 0, 1}, {11, 0, 11}, {21, 0, 1}, {27, 0, 19}, {14, 0, 7}, {27, 0, 21}, {21.5f, FreeLevels.UP, 18.5f}, {13, FreeLevels.UP, 1}}) {
                    look(view, at(1, LOOKS, p[0], p[1], p[2], 0));
                    Vector3f eye = view.camera().position();
                    for (float up : new float[] {0.8f, 1, 1.6f}) {
                        Vector3f body = new Vector3f(p[0], p[1] + up, p[2]), way = new Vector3f(body).sub(eye);
                        float whole = way.length();
                        way.div(whole);
                        for (float t = 0; t < whole - 0.1f; t += 0.05f) {
                            Vector3f on = new Vector3f(eye).fma(t, way);
                            if (world.free(Box.centered(on.x, on.y, on.z, 0.01f, 0.01f, 0.01f))) continue;
                            hidden++;
                            assertTrue(view.cutaway().hides(eye, on), "turn " + turn + " zoom " + zoom + ": the hero at " + body + " is behind " + on);
                        }
                    }
                }
                view.zoom();
            }
            view.turn(1);
        }
        assertTrue(hidden > 1000, "only " + hidden);
    }

    @Test
    void theFloorAndTheWallsBehindStay() {
        Cutaway cut = new Cutaway(new Vector3f(0, 1, 0), 2, 4.4f);
        Vector3f eye = new Vector3f(0, 17, 12);
        assertFalse(cut.hides(eye, new Vector3f(0, 0, 1)), "the floor in front");
        assertFalse(cut.hides(eye, new Vector3f(0, 0.2f, 0.5f)), "what is left of a wall");
        assertFalse(cut.hides(eye, new Vector3f(0, 2, -1)), "the wall behind");
        assertFalse(cut.hides(eye, new Vector3f(6, 2, 2)), "one at the side");
        assertTrue(cut.hides(eye, new Vector3f(0, 2, 0.8f)));
        assertTrue(cut.hides(eye, new Vector3f(9, 4.6f, -9)), "over the ceiling, everywhere");
        assertFalse(new Cutaway(new Vector3f(0, 1, 0), 0, Float.POSITIVE_INFINITY).hides(eye, new Vector3f(0, 2, 0.8f)));
    }

    @Test
    void theWallsBetweenTheRoomsOfARowOpenToo() {
        DepthsView view = view(Level.build());
        look(view, at(1, LOOKS, 3, 0, 6, 0));
        // The one on the right is between the camera and whoever walks beside it.
        assertNotNull(view.cutaway());
        assertTrue(new Vector3f(3, view.cutaway().hero().y, 6).distance(view.cutaway().hero()) < 0.01f);
        assertTrue(new Vector3f(4, 0.8f, 5.5f).distance(view.camera().target) < 0.01f, "as always");
        view.turn(1);
        look(view, at(1, LOOKS, 3, 0, 6, 0));
        assertNotNull(view.cutaway());
        for (int i = 0; i < 7; i++) view.turn(1);
        look(view, at(1, LOOKS, 3, 0, 6, 0));
        assertTrue(new Vector3f(4, 0.8f, 5.5f).distance(view.camera().target) < 0.01f);
    }

    @Test
    void onlyWhatIsNearIsDrawn() {
        Scene level = new Scene();
        Level.area(level, 0, 0, 0, 0, 20, 20);
        String tile = DepthsAssets.id("models/floor_tile_large.blocks").toString();
        for (int x = 0; x < 40; x++) for (int z = 0; z < 40; z++) {
            var piece = level.create("tile");
            piece.transform.position.set(x * 8, 0, z * 8);
            piece.add(new ModelRenderer(tile));
        }
        DepthsView view = view(level);
        look(view, at(1, LOOKS, 160, 0, 160, 0));
        List<RenderQueue> still = view.still();
        assertSame(still, view.still());
        int seen = 0, all = 0, near = 0;
        for (int i = 0; i < still.size(); i++) {
            int vertices = still.get(i).batches().values().stream().mapToInt(batch -> batch.vertexCount()).sum();
            all += vertices;
            if (view.visible(i)) seen += vertices;
            if (view.visible(i)) near++;
        }
        assertTrue(still.size() > 150 && near < 20, near + " of " + still.size());
        assertTrue(seen > 0 && seen < all / 8, seen + " of " + all);
    }

    @Test
    void aDoorInTheWayGoesIntoTheFloor() {
        DepthsView view = view(FreeLevels.tower());
        EntityState door = at(502, "door", 26, 0, 20, 0);
        look(view, at(1, LOOKS, 26, 0, 24, 0), door);
        float up = highest(view);
        look(view, at(1, LOOKS, 26, 0, 18.5f, 0), door);
        assertTrue(up > 3.9f && highest(view) < 2.4f, "only the hero is that high: " + highest(view) + " of " + up);
    }

    private static float highest(DepthsView view) {
        float most = 0;
        for (var batch : view.draw().batches().values()) for (int i = 0; i < batch.vertexCount(); i++) most = Math.max(most, batch.vertices().getFloat(i * dev.deritu.blockgine.render.VertexBatch.VERTEX_SIZE + 4));
        return most;
    }

    private static final class Paper implements UiPainter {
        final List<Line> lines = new ArrayList<>();
        final List<Integer> rects = new ArrayList<>();
        final List<String> texts = new ArrayList<>();

        public void rect(float x, float y, float w, float h, float radius, int color) {
            rects.add(color);
        }

        public void ellipse(float x, float y, float w, float h, int color) {}

        public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
            texts.add(text);
        }

        public void lines(List<Line> more, float x, float y, float w, float h) {
            lines.addAll(more);
        }

        public void image(String image, float x, float y, float w, float h, int tint) {}
    }

    @Test
    void theMapShowsWhereSomebodyHasBeen() {
        MiniMap map = new MiniMap(Rooms.of(FreeLevels.tower()));
        List<EntityState> all = List.of(at(1, LOOKS, 14, 0, 4, 0), at(2, LOOKS, 3, 0, 6, 0), at(500, "door", 12, 0, 6, 0));
        Paper paper = new Paper();
        map.draw(paper, 1280, 2, Map.of("visited0", 1f), all, 1, dots -> {}, new Sight());
        assertEquals(2, paper.lines.size(), "the first room and its door");
        paper = new Paper();
        map.draw(paper, 1280, 2, Map.of("visited0", 3f), all, 1, dots -> {}, new Sight());
        assertEquals(6, paper.lines.size(), "both boxes of the L and three doors");
        paper = new Paper();
        map.draw(paper, 1280, 2, Map.of(), List.of(), 1, dots -> {}, new Sight());
        assertTrue(paper.lines.isEmpty() && paper.rects.isEmpty(), "before the first news");
    }
}
