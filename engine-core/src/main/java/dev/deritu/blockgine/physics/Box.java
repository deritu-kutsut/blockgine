package dev.deritu.blockgine.physics;

/**
 * A box that may be turned {@code yaw} radians around the vertical line through its centre. The sides are the ones before turning.
 * With {@code lean} it is turned in any way, and the sides are those of the smallest upright box around it, without a yaw. Null if it stands straight.
 */
public record Box(float minX, float minY, float minZ, float maxX, float maxY, float maxZ, float yaw, Lean lean) {
    private static final float QUARTER = (float) Math.PI / 2;

    public Box {
        if (!(minX <= maxX && minY <= maxY && minZ <= maxZ)) throw new IllegalArgumentException("Inverted box");
        if (!Float.isFinite(yaw)) throw new IllegalArgumentException("Box without a direction");
    }

    public Box(float minX, float minY, float minZ, float maxX, float maxY, float maxZ, float yaw) {
        this(minX, minY, minZ, maxX, maxY, maxZ, yaw, null);
    }

    public Box(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
        this(minX, minY, minZ, maxX, maxY, maxZ, 0);
    }

    /** One that turns with a matrix, whose scale does not count. The offset, before turning, goes from the place of the matrix to the centre of its base. */
    public static Box turned(org.joml.Matrix4f world, float offsetX, float offsetY, float offsetZ, float width, float height, float depth) {
        org.joml.Vector3f centre = new org.joml.Vector3f(offsetX, offsetY + height / 2, offsetZ), at = world.getTranslation(new org.joml.Vector3f());
        org.joml.Matrix4f turn = Lean.turn(world);
        turn.transformDirection(centre).add(at);
        return Lean.box(turn, centre.x, centre.y, centre.z, width, height, depth);
    }

    public static Box centered(float x, float y, float z, float width, float height, float depth) {
        return new Box(x - width / 2, y, z - depth / 2, x + width / 2, y + height, z + depth / 2);
    }

    /** Quarter turns only swap the sides, so the most common walls stay exact and fast. */
    private static Box centered(float x, float y, float z, float width, float height, float depth, float yaw) {
        float quarters = Math.round(yaw / QUARTER), rest = yaw - quarters * QUARTER;
        boolean swap = Math.floorMod((int) quarters, 2) == 1;
        float w = swap ? depth : width, d = swap ? width : depth;
        return new Box(x - w / 2, y, z - d / 2, x + w / 2, y + height, z + d / 2, Math.abs(rest) < 1e-4f ? 0 : rest);
    }

    public float centerX() {
        return (minX + maxX) / 2;
    }

    public float centerZ() {
        return (minZ + maxZ) / 2;
    }

    public boolean overlaps(Box o) {
        if (lean != null) return lean.meets(o);
        if (o.lean != null) return o.lean.meets(this);
        return minY < o.maxY && maxY > o.minY && over(o);
    }

    /** The same with one that is not turned, by its sides. */
    public boolean overlaps(float x0, float y0, float z0, float x1, float y1, float z1) {
        if (!(minY < y1 && maxY > y0)) return false;
        if (lean != null) return minX < x1 && maxX > x0 && minZ < z1 && maxZ > z0 && lean.meets(x0, y0, z0, x1, y1, z1);
        return yaw == 0 ? minX < x1 && maxX > x0 && minZ < z1 && maxZ > z0 : exit(new Box(x0, y0, z0, x1, y1, z1)) != null;
    }

    /** The same without looking at the height. */
    public boolean over(Box o) {
        if (lean != null) return lean.over(o);
        if (o.lean != null) return o.lean.over(this);
        if (yaw == 0 && o.yaw == 0) return minX < o.maxX && maxX > o.minX && minZ < o.maxZ && maxZ > o.minZ;
        return exit(o) != null;
    }

    /** The shortest way, {x, z}, to take the other box out of this one without going up or down. Null if they are apart. */
    public float[] exit(Box o) {
        if (lean != null) return lean.exit(o);
        if (o.lean != null) {
            float[] back = o.lean.exit(this);
            return back == null ? null : new float[] {-back[0], -back[1]};
        }
        float dx = o.centerX() - centerX(), dz = o.centerZ() - centerZ(), least = Float.MAX_VALUE;
        float[] best = null;
        for (int i = 0; i < 4; i++) {
            // Two convex shapes are apart if some side of one of them has the other on its far side.
            float angle = i < 2 ? yaw : o.yaw, cos = (float) Math.cos(angle), sin = (float) Math.sin(angle);
            float x = i % 2 == 0 ? cos : sin, z = i % 2 == 0 ? -sin : cos;
            float apart = dx * x + dz * z, inside = reach(x, z) + o.reach(x, z) - Math.abs(apart);
            if (inside <= 0) return null;
            if (inside >= least) continue;
            least = inside;
            float sign = apart < 0 ? -1 : 1;
            best = new float[] {x * sign * inside, z * sign * inside};
        }
        return best;
    }

    /** Half of its shadow over a direction of the floor. */
    private float reach(float x, float z) {
        float cos = (float) Math.cos(yaw), sin = (float) Math.sin(yaw);
        return Math.abs(cos * x - sin * z) * (maxX - minX) / 2 + Math.abs(sin * x + cos * z) * (maxZ - minZ) / 2;
    }

    public Box move(float x, float y, float z) {
        return new Box(minX + x, minY + y, minZ + z, maxX + x, maxY + y, maxZ + z, yaw, lean == null ? null : lean.move(x, y, z));
    }

    /** Turned around a vertical line. */
    public Box turn(float angle, float pivotX, float pivotZ) {
        if (angle == 0) return this;
        if (lean != null) return lean.turn(angle, pivotX, pivotZ);
        float cos = (float) Math.cos(angle), sin = (float) Math.sin(angle), x = centerX() - pivotX, z = centerZ() - pivotZ;
        return centered(pivotX + x * cos + z * sin, minY, pivotZ - x * sin + z * cos, maxX - minX, maxY - minY, maxZ - minZ, yaw + angle);
    }

    /** One of the eight corners, from 0 to 7: a bit for each side. */
    public org.joml.Vector3f corner(int number) {
        if (lean != null) return lean.corner(number);
        org.joml.Vector3f at = new org.joml.Vector3f((number & 1) == 0 ? minX : maxX, (number & 2) == 0 ? minY : maxY, (number & 4) == 0 ? minZ : maxZ);
        return yaw == 0 ? at : at.sub(centerX(), 0, centerZ()).rotateY(yaw).add(centerX(), 0, centerZ());
    }

    /** The highest of it over a square of the floor, {@code half} metres to each side, or minus infinity when it is not there. */
    public float top(float x, float z, float half) {
        if (lean == null) return maxY;
        Lean.Top top = new Lean.Top();
        return lean.top(x - half, z - half, x + half, z + half, false, top) ? (float) top.height : Float.NEGATIVE_INFINITY;
    }

    /** The same from below. */
    public float bottom(float x, float z, float half) {
        if (lean == null) return minY;
        Lean.Top top = new Lean.Top();
        return lean.top(x - half, z - half, x + half, z + half, true, top) ? (float) top.height : Float.POSITIVE_INFINITY;
    }

    /** Whether what stands on it there can walk, or slides down. */
    public boolean walkable(float x, float z, float half) {
        if (lean == null) return true;
        Lean.Top top = new Lean.Top();
        return lean.top(x - half, z - half, x + half, z + half, false, top) && top.walkable();
    }
}
