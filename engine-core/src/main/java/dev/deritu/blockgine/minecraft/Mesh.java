package dev.deritu.blockgine.minecraft;

import dev.deritu.blockgine.asset.AssetException;
import dev.deritu.blockgine.asset.ModelData;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Collects the faces of one node. Clear pixels are cut out of the geometry instead of left to the transparency of the texture,
 * so the shape is right for every renderer, for the shadows and for the rays.
 */
final class Mesh {
    static final int MAX_QUADS = 60_000;
    /** Images with more pixels on a side are cut in bigger steps: a pack in high resolution would make a million triangles. */
    private static final int MAX_CELLS = 64;
    /** Faces in the same place, such as the grass over the side of its block, would flicker. */
    private static final float APART = 0.0004f;

    private static final int[][] WINDING = {{0, 1, 2, 0, 2, 3}, {0, 2, 1, 0, 3, 2}};

    private record Look(Sprite sprite, int color, float glow, int glint) {}

    /** Everything in Minecraft is matt. Only these blocks, which look polished in their pictures, reflect a little of what is around them. */
    private enum Shine {
        MATT(1, 0), GLASSY(0.2f, 0), METAL(0.5f, 0.35f);

        private static final Pattern GLASS = Pattern.compile("block/(.*_)?(ice|glass|amethyst_block|amethyst_cluster|amethyst_bud|budding_amethyst|water_still|water_flow)(_|$|\\.)"),
                POLISHED = Pattern.compile("block/(iron|gold|netherite|copper|raw_gold)_block(_|$|\\.)");
        final float roughness, metallic;

        Shine(float roughness, float metallic) {
            this.roughness = roughness;
            this.metallic = metallic;
        }

        static Shine of(String picture) {
            return GLASS.matcher(picture).find() ? GLASSY : POLISHED.matcher(picture).find() ? METAL : MATT;
        }
    }

    /** Where a plane passes: its axis, how far it is, and a square of it. */
    private record Place(int axis, long away, int x, int y, int z) {}

    /** A face that is already there. {@code rank} says how many are under it. */
    private record Flat(Vector3f[] corners, Vector3f normal, int rank) {}

    private static final class Part {
        float[] positions = new float[48], normals = new float[48], uvs = new float[32];
        int quads;
        int[] indices = new int[24];
        /** One number for each vertex, or null when the wind moves none of them. */
        byte[] sways;
    }

    /** How much the faces that come next shine by themselves, from 0 to 1, such as a torch or the eyes of a spider. */
    float glow;
    /** The {@link Glint} of the faces that come next, or 0. */
    int glint;
    /** How the wind moves the faces that come next, and how high the floor of their block is. */
    Sway sway = Sway.NONE;
    float floor;
    private final Map<Look, Part> parts = new LinkedHashMap<>();
    private final Map<Place, List<Flat>> places = new HashMap<>();
    private int quads;

    int quads() {
        return quads;
    }

    /** How many pixels of an image are cut at once. */
    static int step(Sprite sprite) {
        return Math.max(1, (Math.max(sprite.width, sprite.height) + MAX_CELLS - 1) / MAX_CELLS);
    }

    /**
     * A parallelogram: {@code a} shows the point ({@code u1}, {@code v1}) of the image, {@code b} the point ({@code u1}, {@code v2}) and {@code d} the
     * point ({@code u2}, {@code v1}), from 0 to 1. {@code out} is the side that is seen. {@code color} tints the image, 0xRRGGBB.
     */
    void face(Sprite sprite, int color, boolean cut, Vector3f a, Vector3f b, Vector3f d, float u1, float v1, float u2, float v2, Vector3f out) {
        Vector3f down = new Vector3f(b).sub(a), right = new Vector3f(d).sub(a), normal = new Vector3f(down).cross(right);
        if (!normal.isFinite()) throw new AssetException("A face is too far");
        if (normal.lengthSquared() < 1e-16f) return;
        normal.normalize();
        boolean turned = normal.dot(out) < 0;
        if (turned) normal.negate();
        Vector3f from = new Vector3f(normal).mul(APART * rank(a, down, right, normal)).add(a);
        Part part = parts.computeIfAbsent(new Look(sprite, color & 0xFFFFFF, glow, glint), k -> new Part());
        int[] x = lines(u1, u2, sprite.width, step(sprite)), y = lines(v1, v2, sprite.height, step(sprite));
        int columns = x.length - 1, rows = y.length - 1;
        boolean[] seen = new boolean[columns * rows];
        boolean all = true;
        for (int row = 0; row < rows && cut; row++) {
            for (int column = 0; column < columns; column++) {
                int px = Math.min((x[column] + x[column + 1]) / 2, sprite.width - 1), py = Math.min((y[row] + y[row + 1]) / 2, sprite.height - 1);
                all &= seen[row * columns + column] = Sprite.seen(sprite.pixels[py * sprite.width + px]);
            }
        }
        if (all) {
            quad(part, from, right, down, normal, turned, 0, 0, 1, 1, u1, v1, u2, v2);
            return;
        }
        // Each rectangle grows to the right and then down.
        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                if (!seen[row * columns + column]) continue;
                int endColumn = column + 1, endRow = row + 1;
                while (endColumn < columns && seen[row * columns + endColumn]) endColumn++;
                while (endRow < rows && full(seen, endRow * columns + column, endRow * columns + endColumn)) endRow++;
                for (int i = row; i < endRow; i++) Arrays.fill(seen, i * columns + column, i * columns + endColumn, false);
                float s1 = share(x[column], u1, u2, sprite.width, 0), s2 = share(x[endColumn], u1, u2, sprite.width, 1);
                float t1 = share(y[row], v1, v2, sprite.height, 0), t2 = share(y[endRow], v1, v2, sprite.height, 1);
                quad(part, from, right, down, normal, turned, s1, t1, s2, t2, u1, v1, u2, v2);
                column = endColumn - 1;
            }
        }
    }

    /** A flat image with the thickness of one pixel of an item: both sides, and the edges of what is seen. */
    void extrude(Sprite sprite, int color, Matrix4f place) {
        float near = 8.5f / 16, far = 7.5f / 16;
        plate(sprite, color, place, 0, 0, near, 0, 1, near, 1, 0, near, 0, 0, 1, 1, 0, 0, 1);
        plate(sprite, color, place, 0, 0, far, 0, 1, far, 1, 0, far, 0, 0, 1, 1, 0, 0, -1);
        int step = step(sprite), columns = (sprite.width + step - 1) / step, rows = (sprite.height + step - 1) / step;
        for (int side = 0; side < 4; side++) {
            boolean flat = side < 2;
            int out = side % 2 == 0 ? -1 : 1, lines = flat ? rows : columns, length = flat ? columns : rows;
            for (int line = 0; line < lines; line++) {
                for (int from = 0; from < length; from++) {
                    int to = from;
                    while (to < length && edge(sprite, step, flat ? to : line, flat ? line : to, flat ? 0 : out, flat ? out : 0)) to++;
                    if (to == from) continue;
                    float w = sprite.width / (float) step, h = sprite.height / (float) step, at = line + (out > 0 ? 1 : 0);
                    if (flat) {
                        float a = from / w, b = Math.min(1, to / w), y = Math.min(1, at / h), v = line / h, v2 = Math.min(1, (line + 1) / h);
                        plate(sprite, color, place, a, y, far, a, y, near, b, y, far, a, v, b, v2, 0, -out, 0);
                    } else {
                        float a = from / h, b = Math.min(1, to / h), x = Math.min(1, at / w), u = line / w, u2 = Math.min(1, (line + 1) / w);
                        plate(sprite, color, place, x, a, far, x, b, far, x, a, near, u, a, u2, b, out, 0, 0);
                    }
                    from = to;
                }
            }
        }
    }

    private static boolean edge(Sprite sprite, int step, int x, int y, int outX, int outY) {
        return seen(sprite, step, x, y) && !seen(sprite, step, x + outX, y + outY);
    }

    private static boolean seen(Sprite sprite, int step, int x, int y) {
        int px = x * step + step / 2, py = y * step + step / 2;
        return px >= 0 && py >= 0 && px < sprite.width && py < sprite.height && Sprite.seen(sprite.pixels[py * sprite.width + px]);
    }

    /** A face of the flat image, with Y down as its pixels. */
    private void plate(Sprite sprite, int color, Matrix4f place, float ax, float ay, float az, float bx, float by, float bz, float dx, float dy, float dz,
                       float u1, float v1, float u2, float v2, float nx, float ny, float nz) {
        face(sprite, color, nz != 0, place.transformPosition(new Vector3f(ax, 1 - ay, az)), place.transformPosition(new Vector3f(bx, 1 - by, bz)),
                place.transformPosition(new Vector3f(dx, 1 - dy, dz)), u1, v1, u2, v2, place.transformDirection(new Vector3f(nx, ny, nz)));
    }

    private static boolean full(boolean[] seen, int from, int to) {
        for (int i = from; i < to; i++) if (!seen[i]) return false;
        return true;
    }

    /** How many faces it has to be over: those on its plane that look the same way and cover a part of it, or that are exactly there and look the other way. */
    private int rank(Vector3f a, Vector3f down, Vector3f right, Vector3f normal) {
        Vector3f[] corners = {a, new Vector3f(a).add(down), new Vector3f(a).add(down).add(right), new Vector3f(a).add(right)};
        Vector3f low = new Vector3f(a), high = new Vector3f(a);
        for (Vector3f corner : corners) {
            low.min(corner);
            high.max(corner);
        }
        // Not quite the same, so that a face at 45 degrees always chooses the same axis.
        float x = Math.abs(normal.x), y = Math.abs(normal.y) * 1.01f, z = Math.abs(normal.z) * 1.02f;
        int axis = x > y && x > z ? 0 : y > z ? 1 : 2;
        long away = Math.round(normal.dot(a) * (normal.get(axis) < 0 ? -1 : 1) * 1024.0);
        int rank = 0;
        List<List<Flat>> own = new ArrayList<>();
        for (int cx = cell(low.x); cx <= cell(high.x); cx++) for (int cy = cell(low.y); cy <= cell(high.y); cy++) for (int cz = cell(low.z); cz <= cell(high.z); cz++) {
            for (long d = away - 1; d <= away + 1; d++) {
                List<Flat> there = places.get(new Place(axis, d, cx, cy, cz));
                if (there == null) continue;
                for (Flat flat : there) {
                    float lean = flat.normal.dot(normal);
                    if (flat.rank < rank || Math.abs(lean) < 0.99999f || Math.abs(new Vector3f(flat.corners[0]).sub(a).dot(normal)) > APART * 0.75f) continue;
                    if (lean > 0 ? covers(corners, flat.corners, normal) : same(corners, flat.corners)) rank = flat.rank + 1;
                }
            }
            own.add(places.computeIfAbsent(new Place(axis, away, cx, cy, cz), k -> new ArrayList<>()));
        }
        Flat flat = new Flat(corners, normal, rank);
        for (List<Flat> list : own) list.add(flat);
        return rank;
    }

    /** In squares of two blocks. Those of a face that is too large do not matter so much. */
    private static int cell(float at) {
        return (int) Math.floor(Math.clamp(at, -100_000, 100_000) / 2);
    }

    private static boolean same(Vector3f[] a, Vector3f[] b) {
        for (Vector3f p : a) {
            boolean found = false;
            for (Vector3f q : b) found |= p.distanceSquared(q) < 1e-7f;
            if (!found) return false;
        }
        return true;
    }

    /** Whether two parallelograms on a plane share more than an edge: no side of either has the other one beyond it. */
    private static boolean covers(Vector3f[] a, Vector3f[] b, Vector3f normal) {
        for (int i = 0; i < 4; i++) {
            Vector3f[] of = i < 2 ? a : b;
            Vector3f across = new Vector3f(of[i % 2 + 1]).sub(of[i % 2]).cross(normal).normalize();
            float lowA = Float.MAX_VALUE, highA = -Float.MAX_VALUE, lowB = Float.MAX_VALUE, highB = -Float.MAX_VALUE;
            for (int k = 0; k < 4; k++) {
                float p = across.dot(a[k]), q = across.dot(b[k]);
                lowA = Math.min(lowA, p);
                highA = Math.max(highA, p);
                lowB = Math.min(lowB, q);
                highB = Math.max(highB, q);
            }
            if (Math.min(highA, highB) - Math.max(lowA, lowB) < 0.0005f) return false;
        }
        return true;
    }

    /** Where the pixels of an image begin inside a stretch of it. */
    private static int[] lines(float from, float to, int size, int step) {
        int low = Math.clamp(Math.round(Math.min(from, to) * size * 64) / 64, 0, size - 1);
        int high = Math.clamp((int) Math.ceil(Math.round(Math.max(from, to) * size * 64) / 64.0), low + 1, size);
        int first = low / step, count = (high + step - 1) / step - first;
        int[] lines = new int[count + 1];
        for (int i = 0; i <= count; i++) lines[i] = Math.clamp((long) (first + i) * step, low, high);
        return lines;
    }

    /** How far along the face a pixel begins. A face that shows one single line of pixels has no other answer than its {@code end}. */
    private static float share(int pixel, float from, float to, int size, float end) {
        return from == to ? end : Math.clamp(((float) pixel / size - from) / (to - from), 0, 1);
    }

    private static byte[] sways(Part part) {
        int all = part.positions.length / 3;
        if (part.sways == null) part.sways = new byte[all];
        else if (part.sways.length < all) part.sways = Arrays.copyOf(part.sways, all);
        return part.sways;
    }

    private void quad(Part part, Vector3f a, Vector3f right, Vector3f down, Vector3f n, boolean turned,
                      float s1, float t1, float s2, float t2, float u1, float v1, float u2, float v2) {
        if (s1 == s2 || t1 == t2) return;
        if (++quads > MAX_QUADS) throw new AssetException("Too many faces");
        int at = part.quads++;
        if (at * 12 == part.positions.length) {
            part.positions = Arrays.copyOf(part.positions, at * 24);
            part.normals = Arrays.copyOf(part.normals, at * 24);
            part.uvs = Arrays.copyOf(part.uvs, at * 16);
            part.indices = Arrays.copyOf(part.indices, at * 12);
        }
        for (int i = 0; i < 4; i++) {
            float s = i < 2 ? s1 : s2, t = i == 0 || i == 3 ? t1 : t2;
            int p = at * 12 + i * 3;
            if (sway != Sway.NONE) sways(part)[at * 4 + i] = (byte) sway.at(a.y + right.y * s + down.y * t - floor);
            part.positions[p] = a.x + right.x * s + down.x * t;
            part.positions[p + 1] = a.y + right.y * s + down.y * t;
            part.positions[p + 2] = a.z + right.z * s + down.z * t;
            part.normals[p] = n.x;
            part.normals[p + 1] = n.y;
            part.normals[p + 2] = n.z;
            part.uvs[at * 8 + i * 2] = u1 + (u2 - u1) * s;
            part.uvs[at * 8 + i * 2 + 1] = v1 + (v2 - v1) * t;
        }
        for (int i = 0; i < 6; i++) part.indices[at * 6 + i] = at * 4 + WINDING[turned == s1 < s2 == t1 < t2 ? 1 : 0][i];
    }

    /** Whoever gets the faces with the same picture, colour and light. */
    interface Taker {
        void take(Sprite sprite, int color, float glow, float roughness, float metallic, float[] positions, float[] normals, float[] uvs, int[] indices, byte[] sways);
    }

    void each(Taker taker) {
        parts.forEach((look, part) -> {
            Shine shine = Shine.of(look.sprite.texture.name());
            if (part.quads > 0) taker.take(look.sprite, look.color, look.glow, shine.roughness, shine.metallic, Arrays.copyOf(part.positions, part.quads * 12), Arrays.copyOf(part.normals, part.quads * 12),
                    Arrays.copyOf(part.uvs, part.quads * 8), Arrays.copyOf(part.indices, part.quads * 6), part.sways == null ? null : Arrays.copyOf(part.sways, part.quads * 4));
        });
    }

    /** Puts the faces in a node of a model. Images that the model already has are not repeated. */
    void addTo(ModelData model, int node) {
        parts.forEach((look, part) -> {
            if (part.quads == 0) return;
            int texture = 0;
            while (texture < model.textures.size() && model.textures.get(texture) != look.sprite.texture) texture++;
            if (texture == model.textures.size()) model.add(look.sprite.texture);
            Shine shine = Shine.of(look.sprite.texture.name());
            var material = new ModelData.Material(look.sprite.texture.name(), (look.color >> 16 & 255) / 255f, (look.color >> 8 & 255) / 255f,
                    (look.color & 255) / 255f, 1, texture, look.glow, false, shine.roughness, shine.metallic, look.glint);
            int index = model.materials.indexOf(material);
            if (index < 0) {
                index = model.materials.size();
                model.materials.add(material);
            }
            model.primitives.add(new ModelData.Primitive(node, -1, index, Arrays.copyOf(part.positions, part.quads * 12), Arrays.copyOf(part.normals, part.quads * 12),
                    Arrays.copyOf(part.uvs, part.quads * 8), Arrays.copyOf(part.indices, part.quads * 6), null, null));
        });
    }
}
