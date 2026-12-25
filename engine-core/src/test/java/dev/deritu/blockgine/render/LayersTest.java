package dev.deritu.blockgine.render;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ModelData;
import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.Set;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class LayersTest {
    /** Some nodes with the same square of one metre. */
    private static BakedMesh squares(int nodes) {
        ModelData model = new ModelData("squares");
        model.materials.add(new ModelData.Material("plain", 1, 1, 1, 1, -1, 0, false, 1, 0));
        for (int i = 0; i < nodes; i++) {
            model.nodes.add(new ModelData.Node("node " + i, -1, new Vector3f(), new Quaternionf(), new Vector3f(1)));
            model.primitives.add(new ModelData.Primitive(i, -1, 0, new float[] {0, 0, 0, 0, 0, 1, 1, 0, 1, 1, 0, 0}, new float[] {0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0},
                    new float[8], new int[] {0, 1, 2, 0, 2, 3}, null, null));
        }
        return new BakedMesh(model);
    }

    private static Set<Integer> layers(RenderQueue queue) {
        VertexBatch batch = queue.batches().get(RenderQueue.PLAIN);
        ByteBuffer vertices = batch.vertices();
        Set<Integer> found = new HashSet<>();
        for (int i = 0; i < batch.vertexCount(); i++) found.add(vertices.get(i * VertexBatch.VERTEX_SIZE + VertexBatch.LAYER) & 255);
        return found;
    }

    @Test
    void whatTouchesHasAnotherLayer() {
        Layers layers = new Layers();
        BakedMesh one = squares(1), three = squares(3);
        assertEquals(0, layers.of(three, new Matrix4f()));
        assertEquals(3, layers.of(one, new Matrix4f().translation(0.5f, 0, 0)));
        assertEquals(4, layers.of(three, new Matrix4f().translation(1, 0, 0)), "their edges are in the same place");
        assertEquals(0, layers.of(one, new Matrix4f().translation(3, 0, 0)), "far away it may be the same again");
        // Across the border of its squares.
        assertEquals(0, layers.of(one, new Matrix4f().translation(7.5f, 0, 40)));
        assertEquals(1, layers.of(one, new Matrix4f().translation(8.2f, 0, 40)));
        for (int i = 0; i < 200; i++) {
            int layer = layers.of(three, new Matrix4f());
            assertTrue(layer >= 0 && layer + 3 <= RenderQueue.FEW, "too many are still in their place: " + layer);
        }
    }

    @Test
    void eachNodeAndEachModelHasItsOwn() {
        RenderQueue moving = new RenderQueue(), still = new RenderQueue();
        moving.add(squares(3), new Matrix4f());
        moving.add(squares(2), new Matrix4f());
        assertEquals(Set.of(64, 65, 66, 67, 68), layers(moving));
        moving.clear();
        moving.add(squares(2), new Matrix4f());
        assertEquals(Set.of(64, 65), layers(moving), "the same in every frame");
        Layers layers = new Layers();
        still.add(squares(2), new Matrix4f(), -1, -1, layers);
        still.add(squares(1), new Matrix4f(), -1, -1, layers);
        assertEquals(Set.of(1, 2, 3), layers(still));
        for (int i = 0; i < 80; i++) moving.add(squares(3), new Matrix4f());
        assertTrue(layers(moving).stream().allMatch(layer -> layer >= 64 && layer < 128));
    }

    @Test
    void whatIsPaintedIsOverAll() {
        RenderQueue queue = new RenderQueue();
        for (int i = 0; i < 100; i++) queue.ring(0, 0, 0, 0, 1, -1, 1);
        queue.strip(0, 0, 0, 0, 0, 1, 1, -1, 1);
        assertTrue(layers(queue).stream().allMatch(layer -> layer >= 128 && layer < 192));
        assertEquals(64, layers(queue).size());
    }
}
