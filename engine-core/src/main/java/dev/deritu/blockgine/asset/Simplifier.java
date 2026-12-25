package dev.deritu.blockgine.asset;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Makes coarser versions of a mesh out of its own vertices: again and again, the one that is missed least goes to one of its neighbours, and the
 * triangles in between disappear. How much each is missed comes from the planes, images and normals of all the triangles that were there (the
 * quadrics of Garland, Heckbert and Hoppe). The same mesh always gives the same result.
 */
final class Simplifier {
    /** Each version has at most half the triangles of the one before, until it is this wrong, as a share of the size of the model, or this small. */
    private static final float WORST = 0.06f;
    private static final int LEVELS = 6, FEWEST = 120;
    /** Vertices with more triangles than this stay: a check of all its neighbours would take too long. */
    private static final int CROWD = 64;
    /** Numbers of a quadric, and of the one with images and normals: five attributes with four numbers each. */
    private static final int PLANE = 11, FIVE = 5, LOOK = 11 + FIVE * 4;
    /** How much a normal that is wrong counts, against a place that is. */
    private static final float NORMAL = 0.015f;
    private static final byte LOCKED = 0, INSIDE = 1, BORDER = 2, SEAM = 3;

    private final BakedMesh mesh;
    private final ModelData.Primitive[] primitive;
    /** Of each vertex of the mesh, the number of its primitive and the first of its vertices there. */
    private final int[] owner, first;
    /** The different vertices, each with its number in the mesh, and the different places. */
    private int[] vertex, place;
    private float[] at, look, planes, looks;
    private int places;
    /** Three vertices for each triangle, and its part of the mesh. */
    private int[] corners, part;
    private int triangles;
    private float extent;

    /** The triangles around each place: numbers of {@link #corners}. */
    private int[] start, around;
    /** For each place, the vertices that would go and where: two of each along a seam. */
    private int[] goes, to;
    private float worst;

    private Simplifier(BakedMesh mesh) {
        this.mesh = mesh;
        primitive = mesh.model.primitives.toArray(ModelData.Primitive[]::new);
        owner = new int[mesh.vertexCount];
        first = new int[primitive.length];
        int filled = 0;
        for (int i = 0; i < primitive.length; i++) {
            first[i] = filled;
            Arrays.fill(owner, filled, filled += primitive[i].vertexCount(), i);
        }
    }

    /** From the finest to the coarsest, all of them with fewer triangles than the mesh. */
    static List<BakedMesh.Level> levels(BakedMesh mesh) {
        for (float value : mesh.rest) if (!Float.isFinite(value)) return List.of();
        float side = Math.max(mesh.max.x - mesh.min.x, Math.max(mesh.max.y - mesh.min.y, mesh.max.z - mesh.min.z));
        return side > 0 && Float.isFinite(side) ? new Simplifier(mesh).make(side) : List.of();
    }

    private List<BakedMesh.Level> make(float side) {
        extent = side;
        join();
        neighbours();
        measure();
        List<BakedMesh.Level> levels = new ArrayList<>();
        int whole = mesh.indices.length / 3, last = whole;
        for (int i = 0; i < LEVELS; i++) {
            int goal = last / 2;
            if (goal < FEWEST) break;
            while (triangles > goal && pass(goal)) neighbours();
            // One that saves little is not worth its memory.
            if (triangles > last * 0.7f) break;
            levels.add(level());
            last = triangles;
        }
        return List.copyOf(levels);
    }

    private BakedMesh.Level level() {
        int[] indices = new int[triangles * 3];
        boolean[] seen = new boolean[mesh.vertexCount];
        List<BakedMesh.Part> parts = new ArrayList<>();
        int count = 0;
        for (int i = 0; i < indices.length; i++) {
            indices[i] = vertex[corners[i]];
            if (!seen[indices[i]]) count++;
            seen[indices[i]] = true;
        }
        for (int from = 0, i = 1; i <= triangles; i++) {
            if (i < triangles && part[i] == part[from]) continue;
            parts.add(new BakedMesh.Part(mesh.parts.get(part[from]).material(), from * 3, (i - from) * 3));
            from = i;
        }
        int[] used = new int[count];
        for (int v = 0, n = 0; v < seen.length; v++) if (seen[v]) used[n++] = v;
        return new BakedMesh.Level(indices, List.copyOf(parts), worst * extent, used);
    }

    // ---- The mesh ----

    private boolean samePlace(int a, int b) {
        ModelData.Primitive p = primitive[owner[a]], q = primitive[owner[b]];
        int i = a * BakedMesh.STRIDE, j = b * BakedMesh.STRIDE;
        // What hangs from another node goes its own way.
        return p.node() == q.node() && p.skin() == q.skin() && mesh.rest[i] == mesh.rest[j] && mesh.rest[i + 1] == mesh.rest[j + 1] && mesh.rest[i + 2] == mesh.rest[j + 2];
    }

    private boolean same(int a, int b) {
        ModelData.Primitive p = primitive[owner[a]], q = primitive[owner[b]];
        if (p.material() != q.material() || !samePlace(a, b)) return false;
        for (int k = 3; k < BakedMesh.STRIDE; k++) if (mesh.rest[a * BakedMesh.STRIDE + k] != mesh.rest[b * BakedMesh.STRIDE + k]) return false;
        int i = a - first[owner[a]], j = b - first[owner[b]];
        if (p.tangents() != null && q.tangents() != null && p.tangents()[i * 4 + 3] != q.tangents()[j * 4 + 3]) return false;
        for (int k = 0; p.skin() >= 0 && k < 4; k++) if (p.joints()[i * 4 + k] != q.joints()[j * 4 + k] || p.weights()[i * 4 + k] != q.weights()[j * 4 + k]) return false;
        if (p.shapes() == null && q.shapes() == null) return true;
        if (p != q) return false;
        for (ModelData.Shape shape : p.shapes()) for (int k = 0; k < 3; k++) if (shape.positions()[i * 3 + k] != shape.positions()[j * 3 + k]) return false;
        return true;
    }

    private int hash(int v, int numbers) {
        int hash = 17;
        // 0 and -0 are the same place.
        for (int k = 0; k < numbers; k++) hash = hash * 31 + Float.floatToIntBits(mesh.rest[v * BakedMesh.STRIDE + k] + 0f);
        hash *= 0x9E3779B9;
        return hash ^ hash >>> 15;
    }

    /** Files repeat vertices, some of them all. */
    private void join() {
        int count = mesh.vertexCount, size = Integer.highestOneBit(Math.max(4, count)) * 4;
        int[] table = new int[size], number = new int[count], kept = new int[count];
        Arrays.fill(table, -1);
        int found = 0;
        for (int v = 0; v < count; v++) {
            int slot = hash(v, BakedMesh.STRIDE) & size - 1;
            while (table[slot] >= 0 && !same(kept[table[slot]], v)) slot = slot + 1 & size - 1;
            if (table[slot] < 0) {
                kept[found] = v;
                table[slot] = found++;
            }
            number[v] = table[slot];
        }
        vertex = Arrays.copyOf(kept, found);
        place = new int[found];
        Arrays.fill(table, -1);
        int[] firsts = new int[found];
        for (int v = 0; v < found; v++) {
            int slot = hash(vertex[v], 3) & size - 1;
            while (table[slot] >= 0 && !samePlace(vertex[firsts[table[slot]]], vertex[v])) slot = slot + 1 & size - 1;
            if (table[slot] < 0) {
                firsts[places] = v;
                table[slot] = places++;
            }
            place[v] = table[slot];
        }
        at = new float[places * 3];
        for (int p = 0; p < places; p++) {
            int v = vertex[firsts[p]] * BakedMesh.STRIDE;
            at[p * 3] = (mesh.rest[v] - mesh.min.x) / extent;
            at[p * 3 + 1] = (mesh.rest[v + 1] - mesh.min.y) / extent;
            at[p * 3 + 2] = (mesh.rest[v + 2] - mesh.min.z) / extent;
        }
        corners = new int[mesh.indices.length];
        part = new int[corners.length / 3];
        for (int n = 0; n < mesh.parts.size(); n++) {
            BakedMesh.Part of = mesh.parts.get(n);
            for (int i = of.firstIndex(); i < of.firstIndex() + of.indexCount(); i += 3) {
                int a = number[mesh.indices[i]], b = number[mesh.indices[i + 1]], c = number[mesh.indices[i + 2]];
                if (place[a] == place[b] || place[b] == place[c] || place[c] == place[a]) continue;
                corners[triangles * 3] = a;
                corners[triangles * 3 + 1] = b;
                corners[triangles * 3 + 2] = c;
                part[triangles++] = n;
            }
        }
        start = new int[places + 1];
        around = new int[triangles * 3];
        goes = new int[places * 2];
        to = new int[places * 2];
    }

    private static int next(int corner) {
        return corner % 3 == 2 ? corner - 2 : corner + 1;
    }

    private static int before(int corner) {
        return corner % 3 == 0 ? corner + 2 : corner - 1;
    }

    private int placeOf(int corner) {
        return place[corners[corner]];
    }

    private void neighbours() {
        Arrays.fill(start, 0);
        for (int i = 0; i < triangles * 3; i++) start[placeOf(i) + 1]++;
        for (int p = 0; p < places; p++) start[p + 1] += start[p];
        int[] filled = goes;
        System.arraycopy(start, 0, filled, 0, places);
        for (int i = 0; i < triangles * 3; i++) around[filled[placeOf(i)]++] = i;
    }

    /** The corner at a place whose triangle comes from, or goes to, another place: -1 without any and -2 with several. */
    private int edge(int p, int other, boolean leaves) {
        int found = -1;
        for (int i = start[p]; i < start[p + 1]; i++) {
            int corner = around[i];
            if (placeOf(leaves ? next(corner) : before(corner)) != other) continue;
            if (found >= 0) return -2;
            found = corner;
        }
        return found;
    }

    // ---- What is missed ----

    /** The plane {@code a x + b y + c z + d = 0} with a weight. The last number is the area that all of them have. */
    private static void add(float[] to, int q, double a, double b, double c, double d, double weight, double area) {
        to[q] += (float) (a * a * weight);
        to[q + 1] += (float) (b * b * weight);
        to[q + 2] += (float) (c * c * weight);
        to[q + 3] += (float) (a * b * weight);
        to[q + 4] += (float) (a * c * weight);
        to[q + 5] += (float) (b * c * weight);
        to[q + 6] += (float) (a * d * weight);
        to[q + 7] += (float) (b * d * weight);
        to[q + 8] += (float) (c * d * weight);
        to[q + 9] += (float) (d * d * weight);
        to[q + 10] += (float) area;
    }

    private static double missed(float[] of, int q, double x, double y, double z) {
        return of[q] * x * x + of[q + 1] * y * y + of[q + 2] * z * z + 2 * (of[q + 3] * x * y + of[q + 4] * x * z + of[q + 5] * y * z) + 2 * (of[q + 6] * x + of[q + 7] * y + of[q + 8] * z) + of[q + 9];
    }

    private void measure() {
        // How far the image goes for each metre, so that both are wrong by the same.
        double shape = 0, image = 0;
        float[] rest = mesh.rest;
        for (int t = 0; t < triangles; t++) {
            shape += Math.sqrt(squared(cross(placeOf(t * 3), placeOf(t * 3 + 1), placeOf(t * 3 + 2)))) / 2;
            int a = vertex[corners[t * 3]] * BakedMesh.STRIDE + 6, b = vertex[corners[t * 3 + 1]] * BakedMesh.STRIDE + 6, c = vertex[corners[t * 3 + 2]] * BakedMesh.STRIDE + 6;
            image += Math.abs((rest[b] - rest[a]) * (rest[c + 1] - rest[a + 1]) - (rest[c] - rest[a]) * (rest[b + 1] - rest[a + 1])) / 2;
        }
        float stretch = image > 1e-9 ? (float) Math.min(1e3, Math.sqrt(shape / image)) : 0;
        look = new float[vertex.length * FIVE];
        for (int v = 0; v < vertex.length; v++) {
            int from = vertex[v] * BakedMesh.STRIDE;
            for (int k = 0; k < 3; k++) look[v * FIVE + k] = rest[from + 3 + k] * NORMAL;
            look[v * FIVE + 3] = rest[from + 6] * stretch;
            look[v * FIVE + 4] = rest[from + 7] * stretch;
        }
        planes = new float[places * PLANE];
        looks = new float[vertex.length * LOOK];
        double[] one = new double[4];
        for (int t = 0; t < triangles; t++) {
            int p = placeOf(t * 3), q = placeOf(t * 3 + 1), r = placeOf(t * 3 + 2);
            double[] n = cross(p, q, r);
            double length = Math.sqrt(squared(n)), area = length / 2;
            if (!(length > 1e-18)) continue;
            for (int k = 0; k < 3; k++) n[k] /= length;
            double d = -(n[0] * at[p * 3] + n[1] * at[p * 3 + 1] + n[2] * at[p * 3 + 2]);
            for (int k = 0; k < 3; k++) add(planes, placeOf(t * 3 + k) * PLANE, n[0], n[1], n[2], d, area, area);
            for (int k = 0; k < 3; k++) edgeOf(t * 3 + k, n, area);
            double[] u = {at[q * 3] - at[p * 3], at[q * 3 + 1] - at[p * 3 + 1], at[q * 3 + 2] - at[p * 3 + 2]}, w = {at[r * 3] - at[p * 3], at[r * 3 + 1] - at[p * 3 + 1], at[r * 3 + 2] - at[p * 3 + 2]};
            double uu = squared(u), ww = squared(w), uw = u[0] * w[0] + u[1] * w[1] + u[2] * w[2], under = uu * ww - uw * uw;
            if (!(under > 1e-24)) continue;
            for (int m = 0; m < FIVE; m++) {
                // Each attribute grows in one direction along the triangle.
                double s = look[corners[t * 3] * FIVE + m], su = look[corners[t * 3 + 1] * FIVE + m] - s, sw = look[corners[t * 3 + 2] * FIVE + m] - s;
                double alongU = (su * ww - sw * uw) / under, alongW = (sw * uu - su * uw) / under;
                for (int k = 0; k < 3; k++) one[k] = u[k] * alongU + w[k] * alongW;
                one[3] = s - (one[0] * at[p * 3] + one[1] * at[p * 3 + 1] + one[2] * at[p * 3 + 2]);
                for (int k = 0; k < 3; k++) {
                    int to = corners[t * 3 + k] * LOOK;
                    add(looks, to, one[0], one[1], one[2], one[3], area, m == 0 ? area : 0);
                    for (int j = 0; j < 4; j++) looks[to + PLANE + m * 4 + j] += (float) (one[j] * area);
                }
            }
        }
    }

    /** Borders and seams must keep their line: a wall stands on them, which weighs more where there is nothing else. */
    private void edgeOf(int corner, double[] normal, double area) {
        int p = placeOf(corner), q = placeOf(next(corner));
        if (start[p + 1] - start[p] > CROWD) return;
        int back = edge(p, q, false);
        boolean border = back == -1;
        if (!border && back >= 0 && corners[back] == corners[corner] && corners[before(back)] == corners[next(corner)]) return;
        double x = at[q * 3] - at[p * 3], y = at[q * 3 + 1] - at[p * 3 + 1], z = at[q * 3 + 2] - at[p * 3 + 2], length = Math.sqrt(x * x + y * y + z * z);
        if (!(length > 1e-12)) return;
        double a = (y * normal[2] - z * normal[1]) / length, b = (z * normal[0] - x * normal[2]) / length, c = (x * normal[1] - y * normal[0]) / length;
        double d = -(a * at[p * 3] + b * at[p * 3 + 1] + c * at[p * 3 + 2]), weight = length * length * (border ? 10 : 1);
        add(planes, p * PLANE, a, b, c, d, weight, 0);
        add(planes, q * PLANE, a, b, c, d, weight, 0);
    }

    private double[] cross(int p, int q, int r) {
        return cross(at[p * 3], at[p * 3 + 1], at[p * 3 + 2], q, r);
    }

    private double[] cross(double x, double y, double z, int q, int r) {
        double x1 = at[q * 3] - x, y1 = at[q * 3 + 1] - y, z1 = at[q * 3 + 2] - z, x2 = at[r * 3] - x, y2 = at[r * 3 + 1] - y, z2 = at[r * 3 + 2] - z;
        return new double[] {y1 * z2 - z1 * y2, z1 * x2 - x1 * z2, x1 * y2 - y1 * x2};
    }

    private static double squared(double[] v) {
        return v[0] * v[0] + v[1] * v[1] + v[2] * v[2];
    }

    /** The square of how wrong the mesh is when a vertex goes to another one, as a share of its size. */
    private double wrong(int from, int to) {
        int p = place[from], q = place[to];
        double x = at[q * 3], y = at[q * 3 + 1], z = at[q * 3 + 2], area = Math.max(1e-20, planes[p * PLANE + 10]);
        double sum = Math.max(0, missed(planes, p * PLANE, x, y, z)) / area;
        int l = from * LOOK;
        double seen = missed(looks, l, x, y, z), weight = looks[l + 10];
        for (int m = 0; m < FIVE; m++) {
            int g = l + PLANE + m * 4;
            double s = look[to * FIVE + m];
            seen += s * (s * weight - 2 * (looks[g] * x + looks[g + 1] * y + looks[g + 2] * z + looks[g + 3]));
        }
        if (weight > 0) sum += Math.max(0, seen) / weight;
        return sum + moved(from, to);
    }

    /** Two that follow other bones, or other shape keys, come apart when the model moves. */
    private double moved(int from, int to) {
        int a = vertex[from], b = vertex[to], i = a - first[owner[a]], j = b - first[owner[b]];
        ModelData.Primitive p = primitive[owner[a]], q = primitive[owner[b]];
        double sum = 0;
        if (p.skin() >= 0) {
            float apart = 0;
            for (int k = i * 4; k < i * 4 + 4; k++) {
                float other = 0;
                for (int m = j * 4; m < j * 4 + 4; m++) if (q.joints()[m] == p.joints()[k]) other += q.weights()[m];
                apart += Math.max(0, p.weights()[k] - other);
            }
            double x = at[place[from] * 3] - at[place[to] * 3], y = at[place[from] * 3 + 1] - at[place[to] * 3 + 1], z = at[place[from] * 3 + 2] - at[place[to] * 3 + 2];
            sum += apart * apart * (x * x + y * y + z * z) / 4;
        }
        if (p.shapes() == null || q.shapes() == null) return sum;
        double most = 0;
        for (int s = 0; s < Math.min(p.shapes().length, q.shapes().length); s++) {
            float[] m = p.shapes()[s].positions(), n = q.shapes()[s].positions();
            double x = m[i * 3] - n[j * 3], y = m[i * 3 + 1] - n[j * 3 + 1], z = m[i * 3 + 2] - n[j * 3 + 2];
            most = Math.max(most, x * x + y * y + z * z);
        }
        return sum + most / 4 / ((double) extent * extent);
    }

    // ---- Taking vertices away ----

    /** What kind of place it is, and with {@code out} the edges along which a border or a seam goes on. */
    private byte kind(int p, int[] out) {
        int from = start[p], end = start[p + 1], one = -1, other = -1, borders = 0, seams = 0;
        if (from == end || end - from > CROWD) return LOCKED;
        for (int i = from; i < end; i++) {
            int corner = around[i], v = corners[corner];
            if (one < 0 || v == one) one = v;
            else if (other < 0 || v == other) other = v;
            else return LOCKED;
            int far = placeOf(next(corner)), back = edge(p, far, false);
            if (back == -2 || edge(p, far, true) == -2) return LOCKED;
            if (back == -1) {
                if (borders++ > 0) return LOCKED;
                out[0] = corner;
            } else if (corners[back] != v || corners[before(back)] != corners[next(corner)]) {
                if (seams == 2) return LOCKED;
                out[seams * 2] = corner;
                out[seams++ * 2 + 1] = back;
            }
            int near = placeOf(before(corner));
            if (edge(p, near, false) == -2) return LOCKED;
            if (edge(p, near, true) == -1) out[4] = corner;
        }
        if (other < 0 && seams == 0) return borders == 0 ? INSIDE : BORDER;
        return other >= 0 && seams == 2 && borders == 0 ? SEAM : LOCKED;
    }

    private double best;

    private void consider(int p, int from, int into, int alsoFrom, int alsoInto) {
        double wrong = wrong(from, into);
        if (alsoFrom >= 0) wrong = Math.max(wrong, wrong(alsoFrom, alsoInto));
        if (!(wrong < best)) return;
        best = wrong;
        goes[p * 2] = from;
        to[p * 2] = into;
        goes[p * 2 + 1] = alsoFrom;
        to[p * 2 + 1] = alsoInto;
    }

    /** Takes away vertices that are not neighbours, the least missed first. Returns whether there may be more to take. */
    private boolean pass(int goal) {
        long[] order = new long[places];
        int count = 0;
        int[] edges = new int[5];
        for (int p = 0; p < places; p++) {
            edges[4] = -1;
            byte kind = kind(p, edges);
            best = Double.POSITIVE_INFINITY;
            if (kind == INSIDE) for (int i = start[p]; i < start[p + 1]; i++) consider(p, corners[around[i]], corners[next(around[i])], -1, -1);
            if (kind == BORDER && edges[4] >= 0) {
                consider(p, corners[edges[0]], corners[next(edges[0])], -1, -1);
                consider(p, corners[edges[4]], corners[before(edges[4])], -1, -1);
            }
            if (kind == SEAM) for (int s = 0; s < 4; s += 2) {
                int a = edges[s], b = edges[s + 1];
                if (corners[a] != corners[b]) consider(p, corners[a], corners[next(a)], corners[b], corners[before(b)]);
            }
            if (best < WORST * WORST) order[count++] = (long) Float.floatToIntBits((float) best) << 32 | p;
        }
        if (count == 0) return false;
        Arrays.sort(order, 0, count);
        // Not much worse than the ones that would be enough, so that the next pass finds better ones.
        float limit = Float.intBitsToFloat((int) (order[Math.min(count - 1, (triangles - goal) / 2)] >>> 32)) * 2.25f;
        boolean[] still = new boolean[places];
        int[] seen = new int[places];
        int gone = 0, turn = 0;
        for (int i = 0; i < count && triangles - gone > goal; i++) {
            float wrong = Float.intBitsToFloat((int) (order[i] >>> 32));
            int p = (int) order[i], q = place[to[p * 2]];
            if (wrong > limit) break;
            if (still[p] || still[q] || !fits(p, q, seen, ++turn)) continue;
            for (int k = start[p]; k < start[p + 1]; k++) {
                int corner = around[k];
                still[placeOf(next(corner))] = still[placeOf(before(corner))] = true;
                if (placeOf(next(corner)) == q || placeOf(before(corner)) == q) gone++;
            }
            for (int k = start[p]; k < start[p + 1]; k++) corners[around[k]] = corners[around[k]] == goes[p * 2] ? to[p * 2] : to[p * 2 + 1];
            still[p] = still[q] = true;
            for (int k = 0; k < PLANE; k++) planes[q * PLANE + k] += planes[p * PLANE + k];
            for (int s = 0; s < 2; s++) for (int k = 0; goes[p * 2 + s] >= 0 && k < LOOK; k++) looks[to[p * 2 + s] * LOOK + k] += looks[goes[p * 2 + s] * LOOK + k];
            worst = Math.max(worst, (float) Math.sqrt(wrong));
        }
        int kept = 0;
        for (int t = 0; t < triangles; t++) {
            if (placeOf(t * 3) == placeOf(t * 3 + 1) || placeOf(t * 3 + 1) == placeOf(t * 3 + 2) || placeOf(t * 3 + 2) == placeOf(t * 3)) continue;
            System.arraycopy(corners, t * 3, corners, kept * 3, 3);
            part[kept++] = part[t];
        }
        triangles = kept;
        return gone > triangles / 1000;
    }

    /** Whether nothing folds nor turns over when a place goes to a neighbour. */
    private boolean fits(int p, int q, int[] seen, int turn) {
        int shared = 0, common = 0;
        for (int i = start[p]; i < start[p + 1]; i++) {
            int a = placeOf(next(around[i])), b = placeOf(before(around[i]));
            seen[a] = seen[b] = turn;
            if (a == q || b == q) {
                shared++;
                continue;
            }
            double[] was = cross(p, a, b), is = cross(q, a, b);
            double along = was[0] * is[0] + was[1] * is[1] + was[2] * is[2];
            if (along <= 0.25 * Math.sqrt(squared(was) * squared(is))) return false;
        }
        // Both may only share the neighbours of the triangles between them.
        for (int i = start[q]; i < start[q + 1]; i++) {
            int a = placeOf(next(around[i])), b = placeOf(before(around[i]));
            if (seen[a] == turn && a != p) {
                common++;
                seen[a] = 0;
            }
            if (seen[b] == turn && b != p) {
                common++;
                seen[b] = 0;
            }
        }
        return common == shared;
    }
}
