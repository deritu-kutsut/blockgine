package dev.deritu.blockgine.minecraft;

import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ModelData;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Draws models into a small picture without a graphics card, with the lights of the inventory of Minecraft. Each pixel is sampled several times. */
final class Raster {
    private static final Vector3f[] SIDE = lights(new Matrix4f().rotateYXZ(1.0821041f, 3.2375858f, 0).rotateYXZ(-0.3926991f, 2.3561945f, 0));
    /** The same upside down, because Minecraft only turns over the others. */
    private static final Vector3f[] FRONT = lights(new Matrix4f().scale(1, -1, 1).rotateY(-0.3926991f).rotateX(2.3561945f));

    private final int size, samples, side;
    private final int[] colors;
    private final float[] depths;

    private record Triangle(float[] corners, float[] uvs, Sprite sprite, int color, float light, float depth) {}

    Raster(int size, int samples) {
        this.size = size;
        this.samples = samples;
        side = size * samples;
        colors = new int[side * side];
        depths = new float[side * side];
        Arrays.fill(depths, Float.NEGATIVE_INFINITY);
    }

    private static Vector3f[] lights(Matrix4f turn) {
        return new Vector3f[] {turn.transformDirection(new Vector3f(0.2f, 1, -0.7f).normalize()), turn.transformDirection(new Vector3f(-0.2f, 1, 0.7f).normalize())};
    }

    private static float light(Vector3f normal, Vector3f[] lights) {
        return Math.min(1, 0.4f + 0.6f * (Math.max(0, normal.dot(lights[0])) + Math.max(0, normal.dot(lights[1]))));
    }

    /**
     * {@code matrix} leaves the model in a cube of one metre around the origin, which is looked at from +Z. {@code vertices} are those of the mesh
     * or of a pose of it. {@code front} has the lights of flat items instead of those of blocks. {@code images} are the textures that are already decoded.
     */
    void draw(BakedMesh mesh, float[] vertices, Matrix4f matrix, boolean front, Map<ModelData.Texture, Sprite> images) {
        Map<ModelData.Texture, Sprite> decoded = new HashMap<>();
        List<Triangle> clear = new ArrayList<>();
        Matrix3f turn = matrix.normal(new Matrix3f());
        Vector3f p = new Vector3f(), n = new Vector3f();
        for (BakedMesh.Part part : mesh.parts) {
            ModelData.Material material = mesh.model.materials.get(part.material());
            ModelData.Texture texture = mesh.model.textures.get(material.texture());
            Sprite sprite = images.get(texture);
            if (sprite == null) sprite = decoded.computeIfAbsent(texture, t -> Sprite.read(t.name(), t.bytes()));
            boolean solid = true;
            for (int color : sprite.pixels) solid &= color >>> 24 > 250 || !Sprite.seen(color);
            int color = Math.round(material.red() * 255) << 16 | Math.round(material.green() * 255) << 8 | Math.round(material.blue() * 255);
            for (int i = part.firstIndex(); i < part.firstIndex() + part.indexCount(); i += 3) {
                int first = mesh.indices[i] * BakedMesh.STRIDE;
                turn.transform(n.set(vertices[first + 3], vertices[first + 4], vertices[first + 5])).normalize();
                if (n.z <= 1e-4f) continue;
                float[] corners = new float[9], uvs = new float[6];
                for (int k = 0; k < 3; k++) {
                    int at = mesh.indices[i + k] * BakedMesh.STRIDE;
                    matrix.transformPosition(p.set(vertices[at], vertices[at + 1], vertices[at + 2]));
                    corners[k * 3] = (p.x + 0.5f) * side;
                    corners[k * 3 + 1] = (0.5f - p.y) * side;
                    corners[k * 3 + 2] = p.z;
                    uvs[k * 2] = vertices[at + 6];
                    uvs[k * 2 + 1] = vertices[at + 7];
                }
                Triangle triangle = new Triangle(corners, uvs, sprite, color, light(n, front ? FRONT : SIDE), corners[2] + corners[5] + corners[8]);
                draw(triangle, false);
                if (!solid) clear.add(triangle);
            }
        }
        // What lets see through goes over the rest, from the back to the front.
        clear.sort(Comparator.comparingDouble(Triangle::depth));
        for (Triangle triangle : clear) draw(triangle, true);
    }

    private void draw(Triangle t, boolean clear) {
        float[] c = t.corners, uv = t.uvs;
        float area = (c[3] - c[0]) * (c[7] - c[1]) - (c[6] - c[0]) * (c[4] - c[1]);
        if (!(Math.abs(area) > 1e-6f)) return;
        int left = Math.clamp((int) Math.floor(Math.min(c[0], Math.min(c[3], c[6]))), 0, side), right = Math.clamp((int) Math.ceil(Math.max(c[0], Math.max(c[3], c[6]))), 0, side);
        int top = Math.clamp((int) Math.floor(Math.min(c[1], Math.min(c[4], c[7]))), 0, side), bottom = Math.clamp((int) Math.ceil(Math.max(c[1], Math.max(c[4], c[7]))), 0, side);
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                float px = x + 0.5f, py = y + 0.5f;
                float b = ((px - c[0]) * (c[7] - c[1]) - (c[6] - c[0]) * (py - c[1])) / area, d = ((c[3] - c[0]) * (py - c[1]) - (px - c[0]) * (c[4] - c[1])) / area;
                float a = 1 - b - d;
                if (a < -1e-5f || b < -1e-5f || d < -1e-5f) continue;
                float z = a * c[2] + b * c[5] + d * c[8];
                int at = y * side + x;
                if (z < depths[at]) continue;
                int color = t.sprite.at(a * uv[0] + b * uv[2] + d * uv[4], a * uv[1] + b * uv[3] + d * uv[5]);
                if (!Sprite.seen(color) || color >>> 24 > 250 == clear) continue;
                depths[at] = z;
                colors[at] = over(color, t.color, t.light, colors[at]);
            }
        }
    }

    /** Puts a colour over another one. */
    static int over(int color, int tint, float light, int under) {
        if (color >>> 24 == 0) return under;
        float alpha = color >>> 24 > 250 ? 1 : (color >>> 24) / 255f, below = (under >>> 24) / 255f * (1 - alpha), all = alpha + below;
        int out = Math.round(all * 255) << 24;
        for (int shift = 0; shift < 24; shift += 8) {
            float lit = (color >> shift & 255) * (tint >> shift & 255) / 255f * light;
            out |= Math.round((lit * alpha + (under >> shift & 255) * below) / all) << shift;
        }
        return out;
    }

    /** The finished picture. */
    int[] pixels() {
        int[] out = new int[size * size];
        for (int i = 0; i < out.length; i++) {
            int a = 0, r = 0, g = 0, b = 0;
            for (int k = 0; k < samples * samples; k++) {
                int color = colors[(i / size * samples + k / samples) * side + i % size * samples + k % samples], alpha = color >>> 24;
                a += alpha;
                r += (color >> 16 & 255) * alpha;
                g += (color >> 8 & 255) * alpha;
                b += (color & 255) * alpha;
            }
            if (a > 0) out[i] = a / (samples * samples) << 24 | r / a << 16 | g / a << 8 | b / a;
        }
        return out;
    }

    byte[] png() {
        return Sprite.encode(size, size, pixels());
    }
}
