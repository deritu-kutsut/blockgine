package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.render.Heaven;
import dev.deritu.blockgine.render.LightRig;
import dev.deritu.blockgine.render.Particles;
import dev.deritu.blockgine.render.RenderQueue;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.joml.Vector3f;

/** What the weather does around the camera on one computer, besides what the shaders draw: drops on the floor, lightning, and their sounds. */
public final class Downpour {
    /** The sounds that a game has to know. */
    public static final String RAIN = "rain", ABOVE = "rain above", THUNDER = "thunder", STRIKE = "lightning";
    /** Drops in each second at their most, and how far from the middle of what is seen. */
    private static final float DROPS = 150, REACH = 13;
    private static final float SHOWN = 0.5f, SECONDS_PER_METRE = 1 / 40f;
    private static final Particles.Kind SPLASH = new Particles.Kind("splash", 0xFF7C9BE6, 0xFF7C9BE6, 0.35f);

    /** Where the sounds go. */
    public interface Ear {
        void play(String sound, float volume, float pitch, float x, float z);
    }

    private static final class Bolt {
        final float x, y, z;
        final float[] positions, normals, uvs;
        final int[] indices;
        float age, thunder;

        private static void way(List<float[]> pieces, Random random, float x, float y, float z, int many, float up, float aside, float wide) {
            for (int i = 0; i < many; i++) {
                float nx = x + (random.nextFloat() - 0.5f) * 1.8f + aside, ny = y + up, nz = z + (random.nextFloat() - 0.5f) * 1.8f + aside * 0.5f;
                pieces.add(new float[] {x, y, z, nx, ny, nz, wide});
                x = nx;
                y = ny;
                z = nz;
            }
        }

        Bolt(float x, float y, float z, Random random) {
            this.x = x;
            this.y = y;
            this.z = z;
            List<float[]> pieces = new ArrayList<>();
            way(pieces, random, x, y, z, 30, 1.6f, 0, 0.09f);
            // Two arms that go down and end in the air.
            for (int from : new int[] {7, 13}) {
                float[] at = pieces.get(from);
                way(pieces, random, at[3], at[4], at[5], 6, -1.1f, random.nextBoolean() ? 0.8f : -0.8f, 0.05f);
            }
            // Two crossed strips for each piece, so that it is seen from everywhere.
            positions = new float[pieces.size() * 24];
            normals = new float[positions.length];
            uvs = new float[pieces.size() * 16];
            indices = new int[pieces.size() * 12];
            int at = 0, next = 0;
            for (float[] p : pieces) for (int side = 0; side < 2; side++) {
                float wx = side == 0 ? p[6] : 0, wz = side == 0 ? 0 : p[6];
                float[] corners = {p[0] - wx, p[1], p[2] - wz, p[0] + wx, p[1], p[2] + wz, p[3] + wx, p[4], p[5] + wz, p[3] - wx, p[4], p[5] - wz};
                for (int corner : new int[] {0, 1, 2, 0, 2, 3}) indices[next++] = at / 3 + corner;
                for (int i = 0; i < 12; i++) {
                    normals[at] = i % 3 == 1 ? 1 : 0;
                    positions[at++] = corners[i];
                }
            }
        }
    }

    private final Heaven heaven;
    private final Random random = new Random();
    private final List<Bolt> bolts = new ArrayList<>();
    private float drops, sound;

    public Downpour(Heaven heaven) {
        this.heaven = heaven;
    }

    /** Lightning falls there, or on the roof over it. */
    public void strike(float x, float y, float z) {
        if (!Float.isFinite(x + y + z) || bolts.size() >= 8) return;
        float top = heaven.roofs == null ? Roofs.NONE : heaven.roofs.at(x, z);
        bolts.add(new Bolt(x, top == Roofs.NONE ? y : top, z, random));
        heaven.strike();
    }

    /** {@code eye} is the middle of what is seen, and over {@code ceiling} nothing is drawn. {@code particles} and {@code ear} may be null. */
    public void update(float seconds, Vector3f eye, float ceiling, Particles particles, Ear ear) {
        for (int i = bolts.size() - 1; i >= 0; i--) {
            Bolt bolt = bolts.get(i);
            float away = (float) Math.hypot(bolt.x - eye.x, bolt.z - eye.z), late = 0.1f + away * SECONDS_PER_METRE;
            if (ear != null && bolt.age == 0 && away < 22) ear.play(STRIKE, 0.5f * (1 - away / 30), 1, bolt.x, bolt.z);
            bolt.age += seconds;
            if (ear != null && bolt.thunder == 0 && bolt.age >= late) {
                bolt.thunder = 1;
                ear.play(THUNDER, Math.max(0.35f, 1 - away / 60), 0.8f + random.nextFloat() * 0.2f, bolt.x, bolt.z);
            }
            if (bolt.age > Math.max(SHOWN, late)) bolts.remove(i);
        }
        if (heaven.rain < 0.02f) return;
        Roofs roofs = heaven.roofs;
        drops += seconds * DROPS * heaven.rain;
        for (; drops >= 1; drops--) {
            float x = eye.x + (random.nextFloat() * 2 - 1) * REACH, z = eye.z + (random.nextFloat() * 2 - 1) * REACH, top = roofs == null ? Roofs.NONE : roofs.at(x, z);
            if (particles == null || top == Roofs.NONE || top > ceiling || Math.abs(top - eye.y) > 12) continue;
            particles.still(x, top + 0.1f, z, 0.09f + random.nextFloat() * 0.05f, 0.22f, SPLASH);
        }
        if (ear == null || (sound -= seconds) > 0) return;
        sound = 0.16f + random.nextFloat() * 0.12f;
        boolean under = roofs != null && roofs.at(eye.x, eye.z) > eye.y + 1.5f;
        float x = eye.x + (random.nextFloat() * 2 - 1) * 8, z = eye.z + (random.nextFloat() * 2 - 1) * 8;
        // As loud as Minecraft plays them.
        if (under) ear.play(ABOVE, 0.12f * heaven.rain, 0.5f, x, z);
        else ear.play(RAIN, 0.2f * heaven.rain, 1, x, z);
    }

    /** The bolts that are seen now. */
    public void draw(RenderQueue queue) {
        for (Bolt bolt : bolts) if (bolt.age < SHOWN) queue.add(null, bolt.positions, bolt.normals, bolt.uvs, bolt.indices, 0xFFD6E0FF, 1, 1, 0);
    }

    /** The place where the last bolt shines, as one more lamp, or nothing. */
    public void light(LightRig lights) {
        float flash = heaven.flash();
        if (flash <= 0) return;
        for (Bolt bolt : bolts) if (bolt.age < SHOWN) lights.points.add(new LightRig.Point(bolt.x, bolt.y + 3, bolt.z, 26, 1.6f * flash, 1.8f * flash, 2.2f * flash));
    }

    /** For tests. */
    public int bolts() {
        return bolts.size();
    }
}
