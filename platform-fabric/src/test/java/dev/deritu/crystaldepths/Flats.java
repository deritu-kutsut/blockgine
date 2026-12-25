package dev.deritu.crystaldepths;

import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.VertexBatch;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.joml.Vector3f;

/** Finds faces that lie on the same plane and cover each other, which flicker because the depth cannot tell which one is in front. */
final class Flats {
    /** Closer than this along their normal, two faces are in the same place for the depth of a far camera. */
    static final float NEAR = 0.00008f;
    /** Square metres below which nobody sees it. */
    private static final double SMALLEST = 2e-5;
    private static final float CELL = 1;

    private record Triangle(int source, int layer, String look, Vector3f a, Vector3f b, Vector3f c, Vector3f normal, Vector3f lit) {}

    private record Plane(int nx, int ny, int nz, long d) {}

    private record Cell(int x, int y, int z) {}

    /** Two sources whose faces cover each other, how much of them and where it is seen. */
    static final class Clash {
        double area;
        int pairs;
        Vector3f at, normal;
        boolean opposite;

        @Override
        public String toString() {
            return String.format("%.5f m2 in %d pairs%s, as at %.3f %.4f %.3f facing %.2f %.2f %.2f", area, pairs, opposite ? " back to back" : "", at.x, at.y, at.z, normal.x, normal.y, normal.z);
        }
    }

    private final List<String> names = new ArrayList<>();
    private final List<Triangle> triangles = new ArrayList<>();
    private final Map<Cell, List<Triangle>> near = new HashMap<>();

    void add(String name, RenderQueue queue) {
        int source = names.size();
        names.add(name);
        queue.batches().forEach((key, batch) -> {
            ByteBuffer v = batch.vertices(), indices = batch.indices();
            for (int i = 0; i < batch.indexCount(); i += 3) {
                Vector3f[] p = new Vector3f[3];
                int first = indices.getInt(i * 4) * VertexBatch.VERTEX_SIZE;
                for (int k = 0; k < 3; k++) {
                    int at = indices.getInt(i * 4 + k * 4) * VertexBatch.VERTEX_SIZE;
                    p[k] = new Vector3f(v.getFloat(at), v.getFloat(at + 4), v.getFloat(at + 8));
                }
                Vector3f normal = new Vector3f(p[1]).sub(p[0]).cross(new Vector3f(p[2]).sub(p[0]));
                if (normal.length() < 1e-7f) continue;
                normal.normalize();
                Vector3f lit = new Vector3f(v.get(first + 24), v.get(first + 25), v.get(first + 26)).normalize();
                Triangle t = new Triangle(source, v.get(first + VertexBatch.LAYER) & 255, key + "/" + Integer.toHexString(v.getInt(first + 20)), p[0], p[1], p[2], normal, lit);
                triangles.add(t);
                Vector3f low = new Vector3f(p[0]).min(p[1]).min(p[2]), high = new Vector3f(p[0]).max(p[1]).max(p[2]);
                for (int x = cell(low.x - 0.01f); x <= cell(high.x + 0.01f); x++) for (int y = cell(low.y - 0.01f); y <= cell(high.y + 0.01f); y++) for (int z = cell(low.z - 0.01f); z <= cell(high.z + 0.01f); z++) {
                    near.computeIfAbsent(new Cell(x, y, z), k -> new ArrayList<>()).add(t);
                }
            }
        });
    }

    private static int cell(float at) {
        return (int) Math.floor(at / CELL);
    }

    /** By the names of the sources. {@code self} also compares each one with itself. */
    Map<String, Clash> clashes(boolean self) {
        Map<String, Clash> found = new TreeMap<>();
        near.forEach((cell, group) -> {
            Map<Plane, List<Triangle>> planes = new HashMap<>();
            for (Triangle t : group) {
                Vector3f n = t.normal;
                float side = n.x + n.y * 1.013f + n.z * 1.027f < 0 ? -1 : 1;
                double d = (n.x * t.a.x + (double) n.y * t.a.y + (double) n.z * t.a.z) * side;
                long slot = (long) Math.floor(d / NEAR);
                // In both of the slots around it, so that no neighbour is missed.
                for (long s = slot; s <= slot + 1; s++) planes.computeIfAbsent(new Plane(Math.round(n.x * side * 200), Math.round(n.y * side * 200), Math.round(n.z * side * 200), s), k -> new ArrayList<>()).add(t);
            }
            java.util.Set<Long> done = new java.util.HashSet<>();
            for (List<Triangle> flat : planes.values()) {
                for (int i = 0; i < flat.size(); i++) for (int j = i + 1; j < flat.size(); j++) {
                    Triangle s = flat.get(i), t = flat.get(j);
                    if (s == t || s.layer != t.layer || !self && s.source == t.source) continue;
                    if (Math.abs(new Vector3f(t.a).sub(s.a).dot(s.normal)) > NEAR || Math.abs(new Vector3f(t.b).sub(s.a).dot(s.normal)) > NEAR) continue;
                    List<Vector3f> shared = overlap(s, t);
                    if (shared == null) continue;
                    Vector3f middle = new Vector3f();
                    shared.forEach(middle::add);
                    middle.div(shared.size());
                    // The cell that has its middle counts it.
                    if (!new Cell(cell(middle.x), cell(middle.y), cell(middle.z)).equals(cell) || !done.add((long) System.identityHashCode(s) << 32 ^ System.identityHashCode(t))) continue;
                    boolean opposite = s.lit.dot(t.lit) < 0;
                    if (s.look.equals(t.look) && !opposite && s.source == t.source && same(s, t)) continue;
                    if (opposite ? hidden(middle, s.lit, 1) && hidden(middle, s.lit, -1) : hidden(middle, s.lit, 1)) continue;
                    String a = names.get(s.source), b = names.get(t.source);
                    Clash clash = found.computeIfAbsent((a.compareTo(b) < 0 ? a + " | " + b : b + " | " + a) + (opposite ? " (back)" : ""), k -> new Clash());
                    clash.area += area(shared);
                    clash.pairs++;
                    clash.opposite = opposite;
                    clash.at = middle;
                    clash.normal = s.lit;
                }
            }
        });
        found.values().removeIf(clash -> clash.area < SMALLEST);
        return found;
    }

    private static boolean same(Triangle s, Triangle t) {
        return s.a.equals(t.a) && s.b.equals(t.b) && s.c.equals(t.c);
    }

    /** Whether what is just beyond that side is inside of something: the first face on the way shows its back. */
    private boolean hidden(Vector3f at, Vector3f normal, int side) {
        Vector3f from = new Vector3f(normal).mul(side * 0.002f).add(at), way = new Vector3f(normal).mul(side).add(0.0131f, 0.0077f, 0.0043f).normalize();
        float least = Float.MAX_VALUE;
        boolean back = false;
        Cell last = null;
        for (float far = 0; far < 12 && least > far - 2; far += 0.05f) {
            Cell cell = new Cell(cell(from.x + way.x * far), cell(from.y + way.y * far), cell(from.z + way.z * far));
            if (cell.equals(last)) continue;
            last = cell;
            for (Triangle t : near.getOrDefault(cell, List.of())) {
                float d = org.joml.Intersectionf.intersectRayTriangle(from, way, t.a, t.b, t.c, 1e-9f);
                if (d <= 0 || d >= least) continue;
                least = d;
                back = t.lit.dot(way) > 0;
            }
        }
        return back;
    }

    /** What both cover, or null. */
    private static List<Vector3f> overlap(Triangle s, Triangle t) {
        List<Vector3f> left = new ArrayList<>(Arrays.asList(s.a, s.b, s.c));
        Vector3f[] c = {t.a, t.b, t.c};
        for (int i = 0; i < 3; i++) {
            Vector3f edge = new Vector3f(c[(i + 1) % 3]).sub(c[i]), in = new Vector3f(t.normal).cross(edge).normalize();
            List<Vector3f> next = new ArrayList<>();
            for (int k = 0; k < left.size(); k++) {
                Vector3f p = left.get(k), q = left.get((k + 1) % left.size());
                float dp = new Vector3f(p).sub(c[i]).dot(in) - 1e-4f, dq = new Vector3f(q).sub(c[i]).dot(in) - 1e-4f;
                if (dp >= 0) next.add(p);
                if (dp >= 0 != dq >= 0) next.add(new Vector3f(p).lerp(q, dp / (dp - dq)));
            }
            left = next;
            if (left.size() < 3) return null;
        }
        return area(left) < 1e-6 ? null : left;
    }

    private static double area(List<Vector3f> shape) {
        Vector3f sum = new Vector3f();
        for (int i = 1; i + 1 < shape.size(); i++) sum.add(new Vector3f(shape.get(i)).sub(shape.get(0)).cross(new Vector3f(shape.get(i + 1)).sub(shape.get(0))));
        return sum.length() / 2;
    }
}
