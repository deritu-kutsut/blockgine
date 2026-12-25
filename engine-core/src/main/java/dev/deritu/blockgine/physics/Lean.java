package dev.deritu.blockgine.physics;

import java.util.Arrays;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The real shape of a {@link Box} that leans: a centre, half of each side and the directions of the three sides. The box itself
 * has then the sides of the smallest upright one around it, so whoever only looks at those is sure not to miss it. Its answers
 * come from sums and products, never from an angle, so they are the same on every computer.
 */
public final class Lean {
    /** Two shapes that are less than this inside each other only touch. Less than what a body keeps from a wall. */
    static final float TOUCH = 5e-4f;
    private static final double[] UPRIGHT = {1, 0, 0, 0, 1, 0, 0, 0, 1};

    private final double x, y, z;
    private final double[] half;
    /** Three numbers for each side. */
    private final double[] axes;

    private Lean(double x, double y, double z, double[] half, double[] axes) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.half = half;
        this.axes = axes;
    }

    /** What is over a piece of the floor: how high it gets there, and where the face looks that holds a body at that height. */
    static final class Top {
        double height, normalX, normalY, normalZ;
        private final double[] from = new double[36], to = new double[36];

        boolean walkable() {
            return normalY >= PhysicsWorld.FLATTEST;
        }
    }

    /** The three directions of a matrix without its scale, square to each other also when what carries it stretches them. A mirrored one stays mirrored. */
    static Matrix4f turn(Matrix4f world) {
        Vector3f a = world.getColumn(0, new Vector3f()), b = world.getColumn(1, new Vector3f()), c = world.getColumn(2, new Vector3f()).normalize();
        a.normalize().sub(new Vector3f(c).mul(a.dot(c))).normalize();
        Vector3f up = new Vector3f(c).cross(a);
        if (up.dot(b) < 0) up.negate();
        // Something flat looks in no way.
        if (!up.isFinite() || !(b.lengthSquared() > 0)) return new Matrix4f().rotation(world.getNormalizedRotation(new org.joml.Quaternionf()));
        return new Matrix4f().setColumn(0, new org.joml.Vector4f(a, 0)).setColumn(1, new org.joml.Vector4f(up, 0)).setColumn(2, new org.joml.Vector4f(c, 0));
    }

    /** A box with its centre and its sides turned as the matrix says, whose scale does not count. Upright when it does not lean. */
    static Box box(Matrix4f turn, float x, float y, float z, float width, float height, float depth) {
        Vector3f a = turn.getColumn(0, new Vector3f()).normalize(), b = turn.getColumn(1, new Vector3f()).normalize(), c = turn.getColumn(2, new Vector3f()).normalize();
        double[] axes = {a.x, a.y, a.z, b.x, b.y, b.z, c.x, c.y, c.z}, half = {width / 2.0, height / 2.0, depth / 2.0};
        double[] reach = new double[3];
        for (int i = 0; i < 3; i++) for (int side = 0; side < 3; side++) reach[i] += half[side] * Math.abs(axes[side * 3 + i]);
        return new Box((float) (x - reach[0]), (float) (y - reach[1]), (float) (z - reach[2]), (float) (x + reach[0]), (float) (y + reach[1]), (float) (z + reach[2]), 0,
                new Lean(x, y, z, half, axes));
    }

    /** The whole box turned around a vertical line. */
    Box turn(float angle, double pivotX, double pivotZ) {
        double cos = Math.cos(angle), sin = Math.sin(angle), dx = x - pivotX, dz = z - pivotZ;
        double[] turned = new double[9], reach = new double[3];
        for (int side = 0; side < 3; side++) {
            double ax = axes[side * 3], az = axes[side * 3 + 2];
            turned[side * 3] = ax * cos + az * sin;
            turned[side * 3 + 1] = axes[side * 3 + 1];
            turned[side * 3 + 2] = az * cos - ax * sin;
            for (int i = 0; i < 3; i++) reach[i] += half[side] * Math.abs(turned[side * 3 + i]);
        }
        double cx = pivotX + dx * cos + dz * sin, cz = pivotZ - dx * sin + dz * cos;
        return new Box((float) (cx - reach[0]), (float) (y - reach[1]), (float) (cz - reach[2]), (float) (cx + reach[0]), (float) (y + reach[1]), (float) (cz + reach[2]), 0, new Lean(cx, y, cz, half, turned));
    }

    Lean move(double dx, double dy, double dz) {
        return new Lean(x + dx, y + dy, z + dz, half, axes);
    }

    /** One of the eight corners, from 0 to 7: a bit for each side. */
    public Vector3f corner(int number) {
        double[] at = {x, y, z};
        for (int side = 0; side < 3; side++) for (int i = 0; i < 3; i++) at[i] += ((number >> side & 1) == 0 ? -1 : 1) * half[side] * axes[side * 3 + i];
        return new Vector3f((float) at[0], (float) at[1], (float) at[2]);
    }

    /** Turns a point, or only a direction, to see the box from its own sides, with its centre at 0. */
    Vector3f local(Vector3f v, boolean point) {
        double dx = point ? v.x - x : v.x, dy = point ? v.y - y : v.y, dz = point ? v.z - z : v.z;
        return new Vector3f((float) (dx * axes[0] + dy * axes[1] + dz * axes[2]), (float) (dx * axes[3] + dy * axes[4] + dz * axes[5]), (float) (dx * axes[6] + dy * axes[7] + dz * axes[8]));
    }

    /** The way back, for a direction. */
    Vector3f world(Vector3f v) {
        return new Vector3f((float) (v.x * axes[0] + v.y * axes[3] + v.z * axes[6]), (float) (v.x * axes[1] + v.y * axes[4] + v.z * axes[7]), (float) (v.x * axes[2] + v.y * axes[5] + v.z * axes[8]));
    }

    float half(int side) {
        return (float) half[side];
    }

    /** Whether an upright box is inside of it. */
    boolean meets(float x0, float y0, float z0, float x1, float y1, float z1) {
        return apart(((double) x0 + x1) / 2, ((double) y0 + y1) / 2, ((double) z0 + z1) / 2, ((double) x1 - x0) / 2, ((double) y1 - y0) / 2, ((double) z1 - z0) / 2, UPRIGHT, null);
    }

    boolean meets(Box o) {
        return apart(o, null);
    }

    /** The shortest way, {x, z}, to take a box out of this one without going up or down. Null if they are apart. */
    float[] exit(Box o) {
        double[] way = {0, 0, Double.MAX_VALUE};
        return apart(o, way) && way[2] < Double.MAX_VALUE ? new float[] {(float) way[0], (float) way[1]} : null;
    }

    private boolean apart(Box o, double[] way) {
        if (o.lean() != null) return apart(o.lean().x, o.lean().y, o.lean().z, o.lean().half[0], o.lean().half[1], o.lean().half[2], o.lean().axes, way);
        double[] sides = UPRIGHT;
        if (o.yaw() != 0) {
            double cos = Math.cos(o.yaw()), sin = Math.sin(o.yaw());
            sides = new double[] {cos, 0, -sin, 0, 1, 0, sin, 0, cos};
        }
        return apart(((double) o.minX() + o.maxX()) / 2, ((double) o.minY() + o.maxY()) / 2, ((double) o.minZ() + o.maxZ()) / 2,
                ((double) o.maxX() - o.minX()) / 2, ((double) o.maxY() - o.minY()) / 2, ((double) o.maxZ() - o.minZ()) / 2, sides, way);
    }

    /**
     * Two boxes are apart if they are along some side of one of them, or along what is square to a side of each. True when they are
     * not. {@code way} gets the shortest one out along the floor: x, z and its length.
     */
    private boolean apart(double ox, double oy, double oz, double hx, double hy, double hz, double[] sides, double[] way) {
        double dx = ox - x, dy = oy - y, dz = oz - z;
        for (int i = 0; i < 15; i++) {
            double ax, ay, az;
            if (i < 3) {
                ax = axes[i * 3];
                ay = axes[i * 3 + 1];
                az = axes[i * 3 + 2];
            } else if (i < 6) {
                ax = sides[i * 3 - 9];
                ay = sides[i * 3 - 8];
                az = sides[i * 3 - 7];
            } else {
                int a = (i - 6) / 3 * 3, b = (i - 6) % 3 * 3;
                ax = axes[a + 1] * sides[b + 2] - axes[a + 2] * sides[b + 1];
                ay = axes[a + 2] * sides[b] - axes[a] * sides[b + 2];
                az = axes[a] * sides[b + 1] - axes[a + 1] * sides[b];
                double length = Math.sqrt(ax * ax + ay * ay + az * az);
                // The same side in both, which was looked at already.
                if (length < 1e-6) continue;
                ax /= length;
                ay /= length;
                az /= length;
            }
            double between = dx * ax + dy * ay + dz * az;
            double inside = reach(half[0], half[1], half[2], axes, ax, ay, az) + reach(hx, hy, hz, sides, ax, ay, az) - Math.abs(between);
            if (inside <= TOUCH) return false;
            if (way == null) continue;
            double flat = Math.sqrt(ax * ax + az * az), most = inside / flat;
            if (flat < 1e-3 || most >= way[2]) continue;
            double sign = between < 0 ? -most / flat : most / flat;
            way[0] = ax * sign;
            way[1] = az * sign;
            way[2] = most;
        }
        return true;
    }

    /** Half of a shadow over a direction. */
    private static double reach(double hx, double hy, double hz, double[] sides, double ax, double ay, double az) {
        return hx * Math.abs(sides[0] * ax + sides[1] * ay + sides[2] * az) + hy * Math.abs(sides[3] * ax + sides[4] * ay + sides[5] * az) + hz * Math.abs(sides[6] * ax + sides[7] * ay + sides[8] * az);
    }

    /** Whether some of it is over or under another box. */
    boolean over(Box o) {
        double[] sides = UPRIGHT;
        double ox = ((double) o.minX() + o.maxX()) / 2, oz = ((double) o.minZ() + o.maxZ()) / 2, hx = ((double) o.maxX() - o.minX()) / 2, hy = 0, hz = ((double) o.maxZ() - o.minZ()) / 2;
        if (o.lean() != null) {
            sides = o.lean().axes;
            ox = o.lean().x;
            oz = o.lean().z;
            hx = o.lean().half[0];
            hy = o.lean().half[1];
            hz = o.lean().half[2];
        } else if (o.yaw() != 0) {
            double cos = Math.cos(o.yaw()), sin = Math.sin(o.yaw());
            sides = new double[] {cos, 0, -sin, 0, 1, 0, sin, 0, cos};
        }
        // The shadow of a box has the shadows of its sides as sides.
        for (int i = 0; i < 6; i++) {
            double[] from = i < 3 ? axes : sides;
            int at = i % 3 * 3;
            double ax = -from[at + 2], az = from[at], length = Math.sqrt(ax * ax + az * az);
            if (length < 1e-6) continue;
            ax /= length;
            az /= length;
            if (reach(half[0], half[1], half[2], axes, ax, 0, az) + reach(hx, hy, hz, sides, ax, 0, az) - Math.abs((ox - x) * ax + (oz - z) * az) <= TOUCH) return false;
        }
        return true;
    }

    /** The highest of it over a piece of the floor, in {@code out}, or the lowest when it is looked at from below. False if nothing of it is there. */
    boolean top(double x0, double z0, double x1, double z1, boolean below, Top out) {
        double best = Double.NEGATIVE_INFINITY, up = below ? -1 : 1;
        for (int side = 0; side < 3; side++) {
            double sign = axes[side * 3 + 1] * up < 0 ? -1 : 1, normalY = axes[side * 3 + 1] * sign * up;
            // A wall ends where some other face begins.
            if (normalY < 1e-6) continue;
            int a = (side + 1) % 3, b = (side + 2) % 3;
            double[] from = out.from, to = out.to;
            for (int corner = 0; corner < 4; corner++) {
                double u = (corner == 1 || corner == 2 ? 1 : -1) * half[a], v = (corner >= 2 ? 1 : -1) * half[b], w = sign * half[side];
                from[corner * 3] = x + axes[side * 3] * w + axes[a * 3] * u + axes[b * 3] * v;
                from[corner * 3 + 1] = y + axes[side * 3 + 1] * w + axes[a * 3 + 1] * u + axes[b * 3 + 1] * v;
                from[corner * 3 + 2] = z + axes[side * 3 + 2] * w + axes[a * 3 + 2] * u + axes[b * 3 + 2] * v;
            }
            int count = cut(from, to, 4, 0, 1, x0);
            count = cut(to, from, count, 0, -1, -x1);
            count = cut(from, to, count, 2, 1, z0);
            count = cut(to, from, count, 2, -1, -z1);
            for (int i = 0; i < count; i++) {
                double height = from[i * 3 + 1] * up;
                // Over an edge, the flattest of both faces is the one that holds.
                if (height < best - 1e-3 || height <= best + 1e-3 && normalY <= out.normalY) {
                    if (height > best) best = height;
                    continue;
                }
                best = Math.max(best, height);
                out.normalX = axes[side * 3] * sign;
                out.normalY = normalY;
                out.normalZ = axes[side * 3 + 2] * sign;
            }
        }
        out.height = best * up;
        return best > Double.NEGATIVE_INFINITY;
    }

    /** What is left of a polygon on one side of a plane. */
    private static int cut(double[] from, double[] to, int count, int axis, int sign, double limit) {
        int left = 0;
        for (int i = 0; i < count; i++) {
            int a = i * 3, b = (i + 1) % count * 3;
            double here = from[a + axis] * sign - limit, next = from[b + axis] * sign - limit;
            if (here >= 0) {
                System.arraycopy(from, a, to, left, 3);
                left += 3;
            }
            if (here >= 0 == next >= 0) continue;
            double t = here / (here - next);
            for (int k = 0; k < 3; k++) to[left + k] = from[a + k] + (from[b + k] - from[a + k]) * t;
            left += 3;
        }
        return left / 3;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Lean l && x == l.x && y == l.y && z == l.z && Arrays.equals(half, l.half) && Arrays.equals(axes, l.axes);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(half) * 31 + Double.hashCode(x + y * 31 + z * 961);
    }
}
