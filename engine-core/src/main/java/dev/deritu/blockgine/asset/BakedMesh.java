package dev.deritu.blockgine.asset;

import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** One interleaved vertex array per model, ready for the GPU, with the triangles sorted by material. */
public final class BakedMesh {
    /** Position, normal and texture coordinates. */
    public static final int STRIDE = 8;

    public record Part(int material, int firstIndex, int indexCount) {}

    /**
     * The same model with fewer triangles, out of the same vertices. {@code error} is about how many metres it is wrong, and {@code used} has the
     * vertices that it needs, in their order.
     */
    public record Level(int[] indices, List<Part> parts, float error, int[] used) {}

    /** Models with fewer triangles than the first are cheap already, and those with more than the second would take too long. */
    public static final int SIMPLIFIED_FROM = 2000, SIMPLIFIED_TO = 2_000_000;

    public final ModelData model;
    public final int[] indices;
    public final int vertexCount;
    public final List<Part> parts = new ArrayList<>();
    /** The number of the node of each vertex, among those that have something to show. Two nodes may have faces in the same place. */
    public final byte[] layers;
    public final int layerCount;
    /** The model in its rest pose. */
    public final float[] rest;
    /** Four numbers for each vertex in the rest pose, as in {@link ModelData.Primitive#tangents}, or null when nothing has a normal map. */
    public final float[] tangents;
    private List<Level> levels = List.of();
    public final Vector3f min = new Vector3f(Float.POSITIVE_INFINITY), max = new Vector3f(Float.NEGATIVE_INFINITY);

    public BakedMesh(ModelData model) {
        this.model = model;
        int vertices = 0, count = 0;
        for (ModelData.Primitive primitive : model.primitives) {
            vertices += primitive.vertexCount();
            count += primitive.indices().length;
        }
        vertexCount = vertices;
        indices = new int[count];
        int at = 0;
        for (int material = 0; material < model.materials.size(); material++) {
            int first = at, base = 0;
            for (ModelData.Primitive primitive : model.primitives) {
                if (primitive.material() == material) for (int index : primitive.indices()) indices[at++] = base + index;
                base += primitive.vertexCount();
            }
            if (at > first) parts.add(new Part(material, first, at - first));
        }
        layers = new byte[vertexCount];
        List<Integer> shown = new ArrayList<>();
        int filled = 0;
        for (ModelData.Primitive primitive : model.primitives) {
            if (!shown.contains(primitive.node())) shown.add(primitive.node());
            java.util.Arrays.fill(layers, filled, filled += primitive.vertexCount(), (byte) (shown.indexOf(primitive.node()) % 63));
        }
        layerCount = Math.max(1, shown.size());
        rest = new float[vertexCount * STRIDE];
        Matrix4f[] world = new Matrix4f[model.nodes.size()];
        for (int node : model.evaluationOrder()) {
            ModelData.Node data = model.nodes.get(node);
            Matrix4f local = new Matrix4f().translationRotateScale(data.translation(), data.rotation(), data.scale());
            world[node] = data.parent() < 0 ? local : new Matrix4f(world[data.parent()]).mul(local);
        }
        float[][] shapes = new float[model.nodes.size()][];
        model.shapes.forEach((node, weights) -> shapes[node] = weights);
        tangents = model.primitives.stream().anyMatch(p -> p.tangents() != null) ? new float[vertexCount * 4] : null;
        deform(world, shapes, rest, tangents, 0);
        for (int i = 0; i < rest.length; i += STRIDE) {
            min.min(new Vector3f(rest[i], rest[i + 1], rest[i + 2]));
            max.max(new Vector3f(rest[i], rest[i + 1], rest[i + 2]));
        }
    }

    private static float[] shaped(ModelData.Primitive p, float[] base, float[] weights, boolean normals) {
        float[] out = base;
        for (int k = 0; p.shapes() != null && weights != null && k < p.shapes().length; k++) {
            float[] more = normals ? p.shapes()[k].normals() : p.shapes()[k].positions();
            float weight = weights[k];
            if (weight == 0 || more == null) continue;
            if (out == base) out = base.clone();
            for (int i = 0; i < out.length; i++) out[i] += more[i] * weight;
        }
        return out;
    }

    /**
     * Makes the versions of {@link #levels}, which may take a second for a heavy model, so no frame should wait for it. Small models have none, nor
     * those of pixel art: they are blocks and items, where each face counts.
     */
    public BakedMesh simplify() {
        int triangles = indices.length / 3;
        if (triangles < SIMPLIFIED_FROM || triangles > SIMPLIFIED_TO || model.textures.stream().anyMatch(ModelData.Texture::crisp)) return this;
        synchronized (model) {
            if (model.levels == null) model.levels = Simplifier.levels(this);
            levels = model.levels;
        }
        return this;
    }

    /** From the finest to the coarsest, without the whole model, which is always number 0 for whoever asks for a level. */
    public List<Level> levels() {
        return levels;
    }

    /** The triangles of a level. */
    public int[] indices(int level) {
        return level == 0 ? indices : levels.get(level - 1).indices;
    }

    public List<Part> parts(int level) {
        return level == 0 ? parts : levels.get(level - 1).parts;
    }

    /** Writes the vertices for the given node matrices: skinned parts follow their bones and rigid parts their node. {@code shapes} has the weights of the shape keys of each node. */
    public void deform(Matrix4f[] world, float[][] shapes, float[] out) {
        deform(world, shapes, out, null, 0);
    }

    /** The same for the vertices that a level needs. {@code turned} gets the {@link #tangents}, and may be null. */
    public void deform(Matrix4f[] world, float[][] shapes, float[] out, float[] turned, int level) {
        int[] used = level == 0 ? null : levels.get(level - 1).used;
        int base = 0, n = 0;
        Matrix3f normalMatrix = new Matrix3f();
        Vector3f v = new Vector3f();
        for (ModelData.Primitive p : model.primitives) {
            int end = base + p.vertexCount(), from = base;
            base = end;
            float[] along = turned == null ? null : p.tangents();
            float[] weightsOfShapes = shapes[p.node()], uvs = p.uvs();
            float[] positions = shaped(p, p.positions(), weightsOfShapes, false), normals = shaped(p, p.normals(), weightsOfShapes, true);
            if (p.skin() < 0) {
                Matrix4f matrix = world[p.node()];
                matrix.normal(normalMatrix);
                float side = matrix.determinant3x3() < 0 ? -1 : 1;
                for (int vertex; (vertex = used == null ? n : n < used.length ? used[n] : end) < end; n++) {
                    int i = vertex - from, at = vertex * STRIDE;
                    matrix.transformPosition(v.set(positions[i * 3], positions[i * 3 + 1], positions[i * 3 + 2]));
                    out[at] = v.x;
                    out[at + 1] = v.y;
                    out[at + 2] = v.z;
                    normalMatrix.transform(v.set(normals[i * 3], normals[i * 3 + 1], normals[i * 3 + 2])).normalize();
                    out[at + 3] = v.x;
                    out[at + 4] = v.y;
                    out[at + 5] = v.z;
                    out[at + 6] = uvs[i * 2];
                    out[at + 7] = uvs[i * 2 + 1];
                    if (along == null) continue;
                    matrix.transformDirection(v.set(along[i * 4], along[i * 4 + 1], along[i * 4 + 2]));
                    turned[vertex * 4] = v.x;
                    turned[vertex * 4 + 1] = v.y;
                    turned[vertex * 4 + 2] = v.z;
                    turned[vertex * 4 + 3] = along[i * 4 + 3] * side;
                }
                continue;
            }
            ModelData.Skin skin = model.skins.get(p.skin());
            float[][] bones = new float[skin.joints().length][16];
            for (int i = 0; i < bones.length; i++) new Matrix4f(world[skin.joints()[i]]).mul(skin.inverseBind()[i]).get(bones[i]);
            int[] joints = p.joints();
            float[] weights = p.weights();
            for (int vertex; (vertex = used == null ? n : n < used.length ? used[n] : end) < end; n++) {
                int i = vertex - from, at = vertex * STRIDE;
                float x = positions[i * 3], y = positions[i * 3 + 1], z = positions[i * 3 + 2];
                float nx = normals[i * 3], ny = normals[i * 3 + 1], nz = normals[i * 3 + 2];
                float px = 0, py = 0, pz = 0, qx = 0, qy = 0, qz = 0;
                float tx = 0, ty = 0, tz = 0, sx = along == null ? 0 : along[i * 4], sy = along == null ? 0 : along[i * 4 + 1], sz = along == null ? 0 : along[i * 4 + 2];
                for (int k = i * 4; k < i * 4 + 4; k++) {
                    float w = weights[k];
                    if (w == 0) continue;
                    float[] m = bones[joints[k]];
                    px += w * (m[0] * x + m[4] * y + m[8] * z + m[12]);
                    py += w * (m[1] * x + m[5] * y + m[9] * z + m[13]);
                    pz += w * (m[2] * x + m[6] * y + m[10] * z + m[14]);
                    qx += w * (m[0] * nx + m[4] * ny + m[8] * nz);
                    qy += w * (m[1] * nx + m[5] * ny + m[9] * nz);
                    qz += w * (m[2] * nx + m[6] * ny + m[10] * nz);
                    if (along == null) continue;
                    tx += w * (m[0] * sx + m[4] * sy + m[8] * sz);
                    ty += w * (m[1] * sx + m[5] * sy + m[9] * sz);
                    tz += w * (m[2] * sx + m[6] * sy + m[10] * sz);
                }
                float length = (float) Math.sqrt(qx * qx + qy * qy + qz * qz);
                if (length < 1e-8f) length = 1;
                out[at] = px;
                out[at + 1] = py;
                out[at + 2] = pz;
                out[at + 3] = qx / length;
                out[at + 4] = qy / length;
                out[at + 5] = qz / length;
                out[at + 6] = uvs[i * 2];
                out[at + 7] = uvs[i * 2 + 1];
                if (along == null) continue;
                turned[vertex * 4] = tx;
                turned[vertex * 4 + 1] = ty;
                turned[vertex * 4 + 2] = tz;
                turned[vertex * 4 + 3] = along[i * 4 + 3];
            }
        }
    }
}
