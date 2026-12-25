package dev.deritu.blockgine.asset;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.fabric.Exhibits;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.render.Detail;
import dev.deritu.blockgine.render.ModelInstance;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.VertexBatch;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.joml.Intersectionf;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** The coarser versions of heavy models, and when each one is seen. */
class DetailTest {
    private static final BakedMesh VASE = new BakedMesh(Exhibits.read(Exhibits.vase(80, 100))).simplify();

    private static Vector3f at(BakedMesh mesh, int v) {
        return new Vector3f(mesh.rest[v * 8], mesh.rest[v * 8 + 1], mesh.rest[v * 8 + 2]);
    }

    private static float far(BakedMesh mesh, int[] triangles, Vector3f from) {
        Vector3f close = new Vector3f();
        float least = Float.MAX_VALUE;
        for (int i = 0; i < triangles.length; i += 3) {
            Intersectionf.findClosestPointOnTriangle(at(mesh, triangles[i]), at(mesh, triangles[i + 1]), at(mesh, triangles[i + 2]), from, close);
            least = Math.min(least, close.distance(from));
        }
        return least;
    }

    @Test
    void eachLevelHasHalfTheTrianglesAndIsAsWrongAsItSays() {
        assertTrue(VASE.levels().size() >= 4, "levels " + VASE.levels().size());
        int before = VASE.indices.length;
        float worst = 0;
        for (BakedMesh.Level level : VASE.levels()) {
            assertTrue(level.indices().length <= before * 0.7f);
            before = level.indices().length;
            float far = 0;
            for (int v = 0; v < VASE.vertexCount; v += 23) far = Math.max(far, far(VASE, level.indices(), at(VASE, v)));
            for (int i = 0; i + 2 < level.indices().length; i += 3 * (1 + level.indices().length / 1500)) {
                Vector3f middle = at(VASE, level.indices()[i]).add(at(VASE, level.indices()[i + 1])).add(at(VASE, level.indices()[i + 2])).div(3);
                far = Math.max(far, far(VASE, VASE.indices, middle));
            }
            System.out.printf("  %d triangles, says %.4f m, is %.4f m%n", level.indices().length / 3, level.error(), far);
            assertTrue(level.error() >= worst);
            worst = level.error();
            assertTrue(far <= level.error() * 2, "it is " + far + " wrong and says " + level.error());
        }
    }

    /** The edges of a mesh by the places at their ends, with how many triangles go each way. */
    private static Map<List<Vector3f>, Integer> edges(BakedMesh mesh, int[] indices, List<BakedMesh.Part> parts, boolean materials) {
        Map<List<Vector3f>, Integer> edges = new HashMap<>();
        for (int p = 0; p < parts.size(); p++) {
            Map<List<Vector3f>, Integer> into = materials ? new HashMap<>() : edges;
            for (int i = parts.get(p).firstIndex(); i < parts.get(p).firstIndex() + parts.get(p).indexCount(); i += 3) {
                for (int k = 0; k < 3; k++) into.merge(List.of(at(mesh, indices[i + k]), at(mesh, indices[i + (k + 1) % 3])), 1, Integer::sum);
            }
            if (materials) edges.putAll(into);
        }
        return edges;
    }

    @Test
    void nothingOpensAndTheOutlineStays() {
        for (int level = 0; level <= VASE.levels().size(); level++) {
            var edges = edges(VASE, VASE.indices(level), VASE.parts(level), false);
            List<Vector3f> open = new ArrayList<>();
            for (var edge : edges.entrySet()) {
                assertEquals(1, edge.getValue(), "two triangles on the same side in level " + level);
                if (!edges.containsKey(edge.getKey().reversed())) open.add(edge.getKey().get(0));
            }
            assertTrue(open.size() >= 6);
            // Only the mouth and the foot are open: the seam of the image and the line between both materials are whole.
            for (Vector3f at : open) assertTrue(at.y < 1e-4f || at.y > 2 - 1e-4f, "a hole at " + at + " in level " + level);
        }
    }

    @Test
    void theImageDoesNotCrossItsSeam() {
        BakedMesh.Level last = VASE.levels().getLast();
        for (BakedMesh.Part part : last.parts()) for (int i = part.firstIndex(); i < part.firstIndex() + part.indexCount(); i += 3) {
            float least = 9, most = -9;
            for (int k = 0; k < 3; k++) {
                float u = VASE.rest[last.indices()[i + k] * 8 + 6];
                least = Math.min(least, u);
                most = Math.max(most, u);
            }
            // The image goes six times around.
            assertTrue(most - least < 2.5f, "a triangle has " + (most - least) + " images");
        }
        assertEquals(List.of(0, 1), last.parts().stream().map(BakedMesh.Part::material).toList());
    }

    @Test
    void theSameModelIsAlwaysTheSame() {
        BakedMesh again = new BakedMesh(Exhibits.read(Exhibits.vase(80, 100))).simplify();
        assertEquals(VASE.levels().size(), again.levels().size());
        for (int i = 0; i < again.levels().size(); i++) assertArrayEquals(VASE.levels().get(i).indices(), again.levels().get(i).indices());
    }

    @Test
    void smallModelsAndPixelArtStayWhole() {
        assertTrue(new BakedMesh(Exhibits.read(Exhibits.vase(20, 40))).simplify().levels().isEmpty());
        ModelData model = Exhibits.read(Exhibits.vase(80, 100));
        model.textures.set(0, new ModelData.Texture("a", model.textures.getFirst().bytes(), true));
        assertTrue(new BakedMesh(model).simplify().levels().isEmpty());
    }

    @Test
    void whatBendsMovesLikeTheWholeModel() {
        ModelInstance instance = ModelInstance.playing(VASE, "sway");
        instance.animator.update(1);
        float[] whole = VASE.rest.clone();
        VASE.deform(instance.animator.world(), instance.animator.shapes(), whole);
        assertNotEquals(whole[1000 * 8], VASE.rest[1000 * 8]);
        for (int level = 1; level <= VASE.levels().size(); level++) {
            float[] some = VASE.rest.clone();
            VASE.deform(instance.animator.world(), instance.animator.shapes(), some, null, level);
            Set<Integer> used = new HashSet<>();
            for (int index : VASE.indices(level)) {
                used.add(index);
                for (int k = 0; k < 8; k++) assertEquals(whole[index * 8 + k], some[index * 8 + k]);
            }
            assertEquals(used.size(), VASE.levels().get(level - 1).used().length);
        }
    }

    private static int triangles(RenderQueue queue) {
        return queue.batches().values().stream().mapToInt(VertexBatch::indexCount).sum() / 3;
    }

    @Test
    void fartherModelsHaveFewerTrianglesAndDoNotFlicker() {
        RenderQueue queue = new RenderQueue();
        ModelInstance instance = new ModelInstance(VASE);
        Camera camera = new Camera();
        camera.pitch = 0;
        instance.draw(queue, new Matrix4f(), -1, 0);
        assertEquals(16000, triangles(queue), "nobody said from where");
        int last = 16000, changes = 0;
        List<Integer> out = new ArrayList<>();
        for (camera.distance = 2; camera.distance < 110; camera.distance *= 1.01f) {
            queue.clear();
            queue.seenFrom(camera);
            instance.draw(queue, new Matrix4f(), -1, 0);
            assertTrue(triangles(queue) <= last);
            if (triangles(queue) != last) {
                changes++;
                out.add(last);
                // A step back and forth, as when the camera trembles.
                int now = triangles(queue);
                for (int i = 0; i < 10; i++) {
                    camera.distance *= i % 2 == 0 ? 0.9f : 1 / 0.9f;
                    queue.clear();
                    queue.seenFrom(camera);
                    instance.draw(queue, new Matrix4f(), -1, 0);
                    assertEquals(now, triangles(queue), "it flickers at " + camera.distance);
                }
            }
            last = triangles(queue);
        }
        assertTrue(changes >= 3, "seen " + out);
        assertTrue(last < 2500, "from far " + last);
    }

    @Test
    void whatStaysHasAllItsLevelsForTheRenderer() {
        RenderQueue queue = new RenderQueue();
        queue.add(VASE, new Matrix4f(), -1, -1, 0);
        queue.add(VASE, new Matrix4f().translation(0, 0, -60), -1, -1, 0);
        assertEquals(4, queue.batches().size(), "two materials for each");
        assertEquals(32000, triangles(queue), "rays see all of it");
        Camera camera = new Camera();
        camera.pitch = 0;
        camera.distance = 3;
        Detail.Eye eye = new Detail.Eye();
        eye.set(camera);
        List<Integer> seen = new ArrayList<>();
        queue.batches().forEach((key, batch) -> {
            int level = batch.detail().seen(eye);
            seen.add(level);
            var all = batch.allIndices();
            assertEquals(batch.end(VASE.levels().size()) * 4, all.remaining());
            for (int i = 0; i < all.remaining() / 4; i++) assertTrue(all.getInt(i * 4) >= 0 && all.getInt(i * 4) < batch.vertexCount());
            BakedMesh.Part part = VASE.parts(1).get(seen.size() % 2 == 1 ? 0 : 1);
            assertEquals(part.indexCount(), batch.end(1) - batch.end(0));
            for (int i = 0; i < part.indexCount(); i++) {
                int v = all.getInt((batch.end(0) + i) * 4) * VertexBatch.VERTEX_SIZE;
                assertEquals(VASE.rest[VASE.indices(1)[part.firstIndex() + i] * 8 + 1], batch.vertices().getFloat(v + 4), 1e-6f);
            }
            assertNotNull(queue.images(key), "the renderer finds its image");
        });
        assertEquals(seen.get(0), seen.get(1), "both materials of a model change together");
        assertTrue(seen.get(2) > seen.get(0), "levels " + seen);
    }
}
