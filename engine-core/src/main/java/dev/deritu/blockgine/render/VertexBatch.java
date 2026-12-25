package dev.deritu.blockgine.render;

import dev.deritu.blockgine.asset.BakedMesh;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.joml.Matrix4fc;
import org.joml.Vector3fc;

/** Triangles that share a texture, in the vertex format of the engine's shader. */
public final class VertexBatch {
    /** Position (3 floats), texture (2 floats), colour (4 bytes), normal (3 signed bytes), glow (1 signed byte), roughness, metal, layer and which glint. */
    public static final int VERTEX_SIZE = 32;
    /** Where the glow is in a vertex. */
    public static final int GLOW = 27;
    /** Where the layer is in a vertex. Of two faces in the same place, the one with the higher layer is seen. */
    public static final int LAYER = 30;
    /** Where the glint of what is enchanted is in a vertex: 0, or one of {@link dev.deritu.blockgine.minecraft.Glint}, in two bits. The other six say how far the wind moves it. */
    public static final int GLINT = 31;
    /**
     * Bytes that each vertex has apart when its material has more images: the tangent (3 signed bytes), the strength of the normal map in 32 parts,
     * negative where the image is mirrored, the colour of its own light (3 bytes), and 1 for the roughness and 2 for the metal of the image, with
     * how strong its occlusion is in the other six bits.
     */
    public static final int DETAIL_SIZE = 8;
    private static final int DULL = surface(1, 0);
    private static final int[] QUAD = {0, 1, 2, 0, 2, 3};
    private ByteBuffer vertices = buffer(1024 * VERTEX_SIZE), indices = buffer(4096 * 4);
    private int vertexCount, indexCount, idle;
    private boolean polished;
    /** Null without more images. */
    private ByteBuffer details;
    /** Of a model that stays and has levels, which one is seen, and where the triangles of each one end, after those of the one before. */
    private Detail detail;
    private int[] ends;

    private static ByteBuffer buffer(int size) {
        return ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
    }

    /** How many times it has been emptied since there was something in it. */
    int idle() {
        return idle;
    }

    void clear() {
        idle = indexCount == 0 ? idle + 1 : 0;
        vertices.clear();
        indices.clear();
        if (details != null) details.clear();
        detail = null;
        ends = null;
        vertexCount = indexCount = 0;
        polished = false;
    }

    /** Whether something here reflects what is around it. The matt blocks of Minecraft do not. */
    public boolean polished() {
        return polished;
    }

    private void shines(int surface) {
        polished |= (surface & 255) < 252 || (surface >> 8 & 255) > 0;
    }

    private void reserve(int moreVertices, int moreIndices) {
        vertices = grown(vertices, moreVertices * VERTEX_SIZE);
        indices = grown(indices, moreIndices * 4);
    }

    private static ByteBuffer grown(ByteBuffer old, int more) {
        if (old.remaining() >= more) return old;
        ByteBuffer larger = buffer(Math.max(old.capacity() * 2, old.position() + more));
        return larger.put(old.flip());
    }

    static int surface(float roughness, float metallic) {
        return Math.round(Math.clamp(roughness, 0, 1) * 255) | Math.round(Math.clamp(metallic, 0, 1) * 255) << 8;
    }

    /** What the vertices of a material with more images have apart. */
    record Images(float[] tangents, float scale, boolean mirrored, int light, int uses) {}

    void add(BakedMesh mesh, int level, BakedMesh.Part part, int[] remap, float[] source, Matrix4fc m, int color, float glow, int surface, int layer, int from, int many, Images images) {
        triangles(mesh, mesh.indices(level), part, remap, source, m, color, glow, surface, layer, from, many, images);
        indexCount += part.indexCount();
    }

    /** All the levels of a model that stays. Nothing else goes in this batch. */
    void add(BakedMesh mesh, Detail detail, BakedMesh.Part part, int[] remap, Matrix4fc m, int color, float glow, int surface, int layer, int from, int many, Images images) {
        add(mesh, 0, part, remap, mesh.rest, m, color, glow, surface, layer, from, many, images);
        this.detail = detail;
        ends = new int[mesh.levels().size() + 1];
        ends[0] = indexCount;
        for (int level = 1; level < ends.length; level++) {
            for (BakedMesh.Part same : mesh.parts(level)) {
                if (same.material() == part.material()) triangles(mesh, mesh.indices(level), same, remap, mesh.rest, m, color, glow, surface, layer, from, many, images);
            }
            ends[level] = indices.position() / 4;
        }
    }

    private void triangles(BakedMesh mesh, int[] order, BakedMesh.Part part, int[] remap, float[] source, Matrix4fc m, int color, float glow, int surface, int layer, int from, int many, Images images) {
        reserve(part.indexCount(), part.indexCount());
        shines(surface);
        // With 1 the roughness of the image counts, and nobody knows it here.
        polished |= images != null && (images.uses & 1) != 0;
        if (images != null) details = grown(details == null ? buffer(1024 * DETAIL_SIZE) : details, part.indexCount() * DETAIL_SIZE);
        byte shine = (byte) (Math.clamp(glow, 0, 1) * 127);
        for (int i = part.firstIndex(); i < part.firstIndex() + part.indexCount(); i++) {
            int index = order[i];
            if (remap[index] < 0) {
                remap[index] = vertexCount++;
                int at = index * BakedMesh.STRIDE;
                float x = source[at], y = source[at + 1], z = source[at + 2], nx = source[at + 3], ny = source[at + 4], nz = source[at + 5];
                put(m.m00() * x + m.m10() * y + m.m20() * z + m.m30(), m.m01() * x + m.m11() * y + m.m21() * z + m.m31(),
                        m.m02() * x + m.m12() * y + m.m22() * z + m.m32(), source[at + 6], source[at + 7], color,
                        m.m00() * nx + m.m10() * ny + m.m20() * nz, m.m01() * nx + m.m11() * ny + m.m21() * nz,
                        m.m02() * nx + m.m12() * ny + m.m22() * nz, shine, surface | from + (layer + mesh.layers[index]) % many << 16);
                if (images != null) put(images, index, m);
            }
            indices.putInt(remap[index]);
        }
    }

    private void put(Images images, int index, Matrix4fc m) {
        float x = 0, y = 0, z = 0, strength = 0;
        if (images.tangents != null) {
            float a = images.tangents[index * 4], b = images.tangents[index * 4 + 1], c = images.tangents[index * 4 + 2];
            x = m.m00() * a + m.m10() * b + m.m20() * c;
            y = m.m01() * a + m.m11() * b + m.m21() * c;
            z = m.m02() * a + m.m12() * b + m.m22() * c;
            // A negative strength is the image upside down and mirrored: the same with the tangent the other way.
            float length = (float) Math.sqrt(x * x + y * y + z * z), scale = length > 1e-9f ? 127 / length * Math.signum(images.scale) : 0;
            x *= scale;
            y *= scale;
            z *= scale;
            strength = Math.clamp(Math.abs(images.scale) * 32, 1, 127) * (images.tangents[index * 4 + 3] < 0 != images.mirrored ? -1 : 1);
        }
        details.put((byte) Math.round(x)).put((byte) Math.round(y)).put((byte) Math.round(z)).put((byte) Math.round(strength))
                .put((byte) (images.light >> 16)).put((byte) (images.light >> 8)).put((byte) images.light).put((byte) images.uses);
    }

    void add(float[] positions, float[] normals, float[] uvs, int[] order, int color, float glow, int surface, byte[] sways) {
        int count = positions.length / 3;
        // The graphics card would read whatever is in the memory after the last one.
        for (int index : order) java.util.Objects.checkIndex(index, count);
        reserve(count, order.length);
        shines(surface);
        byte shine = (byte) (Math.clamp(glow, 0, 1) * 127);
        for (int i = 0; i < count; i++) {
            put(positions[i * 3], positions[i * 3 + 1], positions[i * 3 + 2], uvs[i * 2], uvs[i * 2 + 1], color, normals[i * 3], normals[i * 3 + 1], normals[i * 3 + 2], shine, sways == null ? surface : surface | sways[i] << 26);
        }
        for (int index : order) indices.putInt(vertexCount + index);
        vertexCount += count;
        indexCount += order.length;
    }

    /** One flat triangle. */
    void triangle(float[] corners, int color, float nx, float ny, float nz, float glow, int layer) {
        reserve(3, 3);
        for (int i = 0; i < 9; i += 3) {
            put(corners[i], corners[i + 1], corners[i + 2], 0.5f, 0.5f, color, nx, ny, nz, (byte) (Math.clamp(glow, 0, 1) * 127), DULL | layer << 16);
            indices.putInt(vertexCount++);
        }
        indexCount += 3;
    }

    /** A rectangle with its middle and half of its sides. {@code uv} is the part of the picture that it shows, from its upper left corner to the lower right one. */
    void quad(Vector3fc at, Vector3fc right, Vector3fc up, float[] uv, int color, float glow) {
        reserve(4, 6);
        for (int i = 0; i < 4; i++) {
            boolean east = i == 1 || i == 2, low = i < 2;
            float x = east ? 1 : -1, y = low ? -1 : 1;
            // It faces whoever looks, so it takes the light of the floor.
            put(at.x() + right.x() * x + up.x() * y, at.y() + right.y() * x + up.y() * y, at.z() + right.z() * x + up.z() * y, uv[east ? 2 : 0], uv[low ? 3 : 1], color,
                    0, 1, 0, (byte) (Math.clamp(glow, 0, 1) * 127), DULL);
        }
        for (int corner : QUAD) indices.putInt(vertexCount + corner);
        vertexCount += 4;
        indexCount += 6;
    }

    /** A face with four corners, in order around it. {@code uv} has the two numbers of each one. */
    public void face(float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3, float[] uv, int color, float nx, float ny, float nz, float glow,
                     float roughness) {
        reserve(4, 6);
        byte shine = (byte) (Math.clamp(glow, 0, 1) * 127);
        int surface = surface(roughness, 0);
        put(x0, y0, z0, uv[0], uv[1], color, nx, ny, nz, shine, surface);
        put(x1, y1, z1, uv[2], uv[3], color, nx, ny, nz, shine, surface);
        put(x2, y2, z2, uv[4], uv[5], color, nx, ny, nz, shine, surface);
        put(x3, y3, z3, uv[6], uv[7], color, nx, ny, nz, shine, surface);
        for (int corner : QUAD) indices.putInt(vertexCount + corner);
        vertexCount += 4;
        indexCount += 6;
    }

    private void put(float x, float y, float z, float u, float v, int color, float nx, float ny, float nz, byte glow, int surface) {
        float scale = 127 / Math.max(1e-6f, (float) Math.sqrt(nx * nx + ny * ny + nz * nz));
        vertices.putFloat(x).putFloat(y).putFloat(z).putFloat(u).putFloat(v)
                .put((byte) (color >> 16)).put((byte) (color >> 8)).put((byte) color).put((byte) (color >>> 24))
                .put((byte) (nx * scale)).put((byte) (ny * scale)).put((byte) (nz * scale)).put(glow)
                .put((byte) surface).put((byte) (surface >> 8)).put((byte) (surface >> 16)).put((byte) (surface >> 24));
    }

    public int vertexCount() {
        return vertexCount;
    }

    public int indexCount() {
        return indexCount;
    }

    /** Ready to read, from the first vertex to the last. */
    public ByteBuffer vertices() {
        return vertices.duplicate().order(ByteOrder.nativeOrder()).flip();
    }

    /** 32-bit indices, with all the triangles of each model that stays. */
    public ByteBuffer indices() {
        return indices.duplicate().order(ByteOrder.nativeOrder()).flip().limit(indexCount * 4);
    }

    /** The same followed by those of the coarser levels, which {@link #end} counts. */
    public ByteBuffer allIndices() {
        return indices.duplicate().order(ByteOrder.nativeOrder()).flip();
    }

    /** {@link #DETAIL_SIZE} bytes for each vertex, or null when no material of this batch has more images. */
    public ByteBuffer details() {
        return details == null ? null : details.duplicate().order(ByteOrder.nativeOrder()).flip();
    }

    /** What says the level that is seen, or null when there is only one. */
    public Detail detail() {
        return detail;
    }

    /** Where the indices of a level end. They begin at the end of the level before. */
    public int end(int level) {
        return level < 0 ? 0 : ends[level];
    }
}
