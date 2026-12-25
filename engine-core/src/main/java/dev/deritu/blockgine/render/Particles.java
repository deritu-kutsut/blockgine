package dev.deritu.blockgine.render;

import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.minecraft.ParticleSheet;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Short-lived sparks. Only a visual: the game rules never look at them. */
public final class Particles {
    private static final int LIMIT = 1200, STREAMS = 900;

    /**
     * What they look like. {@code sprite} is one of {@link ParticleSheet#NAMES}, or empty for a plain spark. Each one gets a colour between {@code from}
     * and {@code to}, which tints its picture, and {@code glow} goes from 0, lit as everything else, to 1, seen in the dark.
     */
    public record Kind(String sprite, int from, int to, float glow) {
        public static Kind plain(int color) {
            return new Kind("", color, color, 1);
        }
    }

    private static final class Spark {
        float x, y, z, vx, vy, vz, size, life, age, gravity, chance;
        int color;
        Kind kind;
        /** The piece of another picture that it shows instead of its sprite, or null. */
        ModelData.Texture picture;
        float[] piece;
        /** Whether it began over the floor of the level, where it bounces. Those from a pit or a pool do not come up there. */
        boolean bounces;
    }

    private final List<Spark> sparks = new ArrayList<>();
    private final Random random = new Random(3);
    /** The pictures of Minecraft. While it is null, all of them are plain sparks. */
    public ParticleSheet sheet;

    private Spark add(float x, float y, float z, float size, float seconds, float gravity, Kind kind) {
        Spark s = new Spark();
        s.x = x;
        s.y = y;
        s.bounces = y >= 0;
        s.z = z;
        s.size = size;
        s.life = Math.max(0.01f, seconds);
        s.gravity = gravity;
        s.kind = kind;
        s.chance = random.nextFloat();
        s.color = kind.from == kind.to ? kind.from : between(kind.from, kind.to, random.nextFloat());
        sparks.add(s);
        return s;
    }

    private static int between(int from, int to, float share) {
        int out = 0xFF;
        for (int shift = 16; shift >= 0; shift -= 8) out = out << 8 | Math.round((from >> shift & 255) * (1 - share) + (to >> shift & 255) * share);
        return out;
    }

    public void burst(float x, float y, float z, int count, float speed, float size, float seconds, float gravity, int color) {
        burst(x, y, z, count, speed, size, seconds, gravity, Kind.plain(color));
    }

    public void burst(float x, float y, float z, int count, float speed, float size, float seconds, float gravity, Kind kind) {
        for (int i = 0; i < count && sparks.size() < LIMIT; i++) thrown(x, y, z, speed, size, seconds, gravity, kind);
    }

    private Spark thrown(float x, float y, float z, float speed, float size, float seconds, float gravity, Kind kind) {
        double angle = random.nextDouble() * Math.PI * 2, up = random.nextDouble() * 1.6 - 0.4;
        float v = speed * (0.4f + random.nextFloat() * 0.6f);
        Spark s = add(x, y, z, size * (0.6f + random.nextFloat() * 0.8f), seconds * (0.6f + random.nextFloat() * 0.6f), gravity, kind);
        s.vx = (float) (Math.cos(angle) * v);
        s.vz = (float) (Math.sin(angle) * v);
        s.vy = (float) (up * v);
        return s;
    }

    /** One that goes along with something, always as fast. They leave room for the bursts of the game too. */
    public void blown(float x, float y, float z, Vector3f speed, float size, float seconds, Kind kind) {
        if (sparks.size() >= STREAMS) return;
        Spark s = add(x, y, z, size * (0.7f + random.nextFloat() * 0.6f), seconds, 0, kind);
        s.vx = speed.x;
        s.vy = speed.y;
        s.vz = speed.z;
    }

    /** A single one that stays where it is. */
    public void still(float x, float y, float z, float size, float seconds, Kind kind) {
        if (sparks.size() < LIMIT) add(x, y, z, size, seconds, 0, kind);
    }

    /** Pieces of a model that breaks, with its own pictures. {@code color} is for a model without any. */
    public void crumbs(float x, float y, float z, int count, float speed, float size, float seconds, float gravity, BakedMesh from, int color) {
        List<BakedMesh.Part> parts = from.parts.stream().filter(part -> part.indexCount() > 0 && from.model.materials.get(part.material()).texture() >= 0).toList();
        for (int i = 0; i < count && sparks.size() < LIMIT; i++) {
            Spark s = thrown(x, y, z, speed, size, seconds, gravity, new Kind("", color, color, 0));
            if (parts.isEmpty()) continue;
            BakedMesh.Part part = parts.get(random.nextInt(parts.size()));
            ModelData.Material material = from.model.materials.get(part.material());
            // Around the middle of a triangle there is always something of the picture.
            int first = part.firstIndex() + random.nextInt(part.indexCount() / 3) * 3;
            float u = 0, v = 0;
            for (int k = 0; k < 3; k++) {
                u += from.rest[from.indices[first + k] * BakedMesh.STRIDE + 6] / 3;
                v += from.rest[from.indices[first + k] * BakedMesh.STRIDE + 7] / 3;
            }
            s.picture = from.model.textures.get(material.texture());
            s.piece = new float[] {u - 0.125f, v - 0.125f, u + 0.125f, v + 0.125f};
            s.color = 0xFF000000 | Math.round(material.red() * 255) << 16 | Math.round(material.green() * 255) << 8 | Math.round(material.blue() * 255);
        }
    }

    /** Sparks that go up from a disc and open a little. They leave room for the bursts of the game. */
    public void stream(float x, float y, float z, int count, float spread, float speed, float size, float seconds, float rise, int color) {
        stream(x, y, z, count, spread, speed, size, seconds, rise, Kind.plain(color));
    }

    public void stream(float x, float y, float z, int count, float spread, float speed, float size, float seconds, float rise, Kind kind) {
        for (int i = 0; i < count && sparks.size() < STREAMS; i++) {
            double angle = random.nextDouble() * Math.PI * 2, away = Math.sqrt(random.nextDouble()) * spread, open = random.nextDouble() * speed * 0.35;
            Spark s = add(x + (float) (Math.cos(angle) * away), y, z + (float) (Math.sin(angle) * away), size * (0.6f + random.nextFloat() * 0.8f), seconds * (0.6f + random.nextFloat() * 0.6f), -rise, kind);
            s.vx = (float) (Math.cos(angle) * open);
            s.vz = (float) (Math.sin(angle) * open);
            s.vy = speed * (0.6f + random.nextFloat() * 0.4f);
        }
    }

    public void update(float seconds) {
        sparks.removeIf(s -> (s.age += seconds) >= s.life);
        for (Spark s : sparks) {
            s.vy -= s.gravity * seconds;
            s.x += s.vx * seconds;
            s.y += s.vy * seconds;
            s.z += s.vz * seconds;
            if (s.bounces && s.y < 0.05f) {
                s.y = 0.05f;
                s.vy = -s.vy * 0.4f;
            }
        }
    }

    /** Without a camera to face, all of them are plain sparks. */
    public void draw(RenderQueue queue) {
        for (Spark s : sparks) plain(queue, s);
    }

    private static void plain(RenderQueue queue, Spark s) {
        queue.spark(s.x, s.y, s.z, s.size * (1 - s.age / s.life), s.color, 1);
    }

    /** With the pictures of Minecraft, as {@code camera} sees them at {@code time}. */
    public void draw(RenderQueue queue, Camera camera, float time) {
        Matrix4f view = camera.view(time);
        Vector3f right = view.getRow(0, new Vector3f()), up = view.getRow(1, new Vector3f()), at = new Vector3f(), side = new Vector3f(), high = new Vector3f();
        for (Spark s : sparks) {
            float age = s.age / s.life, size = s.size;
            float[] frame = s.piece != null ? s.piece : sheet == null ? null : sheet.frame(s.kind.sprite, age, s.chance);
            if (frame == null) {
                plain(queue, s);
                continue;
            }
            if (s.piece != null || sheet.steady(s.kind.sprite)) size *= 1 - age * age * 0.7f;
            queue.sprite(s.piece != null ? s.picture : sheet.texture, at.set(s.x, s.y, s.z), right.mul(size, side), up.mul(size, high), frame, s.color, s.kind.glow);
        }
    }

    public int count() {
        return sparks.size();
    }
}
