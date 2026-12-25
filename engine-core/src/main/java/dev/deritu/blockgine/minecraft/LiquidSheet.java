package dev.deritu.blockgine.minecraft;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.physics.Volume;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.VertexBatch;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.joml.Vector3f;

/**
 * The water and the lava of the Minecraft that is running, all their moving pictures in one, and how boxes of them are drawn: only the sides that face the
 * camera, without those between two boxes, and from the furthest box to the closest one, because they are seen through.
 */
public final class LiquidSheet {
    private static final int WATER = 0x3F76E4;
    /** Pictures of packs in high resolution are made smaller, and longer animations are cut. */
    private static final int LARGEST = 64, MOST_FRAMES = 64, MOST_ORDER = 512;
    /** Faces of a frame. */
    private static final int MOST_FACES = 6000;
    private static final float TICK = 0.05f, INSET = 0.02f;
    private static final System.Logger LOG = System.getLogger("Blockgine");

    /** One picture that moves, in a column of the {@link #texture}. {@code order} are its frames and {@code until} the second when each one ends. */
    private record Strip(float left, float width, float frame, int[] order, float[] until) {
        float top(float time) {
            float now = time % until[until.length - 1];
            int at = 0;
            while (at < order.length - 1 && until[at] <= now) at++;
            return order[at] * frame;
        }
    }

    /** Pixel art, with the four pictures side by side. */
    public final ModelData.Texture texture;
    /** Still water, water that flows, still lava and lava that flows. */
    private final Strip[] strips;

    /** Those that touch the one that is being drawn. */
    private final List<Volume> around = new ArrayList<>();
    private final List<Volume> shown = new ArrayList<>();
    private final Vector3f eye = new Vector3f();
    private final float[] uv = new float[8];
    private int faces;

    private LiquidSheet(ModelData.Texture texture, Strip[] strips) {
        this.texture = texture;
        this.strips = strips;
    }

    private record Loaded(Sprite sprite, int side, int[] order, float[] until) {}

    /** It reads files, so not while drawing. Without Minecraft, or without one of its pictures, that one is of a single colour. */
    public static LiquidSheet read(MinecraftFiles files) {
        String[] names = {"water_still", "water_flow", "lava_still", "lava_flow"};
        Loaded[] all = new Loaded[names.length];
        int width = 0, height = 1;
        for (int i = 0; i < names.length; i++) {
            Loaded made = null;
            try {
                made = load(files, "textures/block/" + names[i] + ".png");
            } catch (RuntimeException e) {
                // A resource pack may bring anything.
                LOG.log(System.Logger.Level.WARNING, "Cannot show " + names[i], e);
            }
            all[i] = made != null ? made : new Loaded(Sprite.of(names[i], 1, 1, new int[] {i < 2 ? 0xB4C0C0C0 : 0xFFD96415}), 1, new int[1], new float[] {1});
            width += all[i].sprite.width;
            height = Math.max(height, all[i].sprite.height);
        }
        int[] pixels = new int[width * height];
        Strip[] strips = new Strip[names.length];
        int x = 0;
        for (int i = 0; i < names.length; i++) {
            Sprite sprite = all[i].sprite;
            for (int row = 0; row < sprite.height; row++) System.arraycopy(sprite.pixels, row * sprite.width, pixels, row * width + x, sprite.width);
            strips[i] = new Strip((float) x / width, (float) sprite.width / width, (float) all[i].side / height, all[i].order, all[i].until);
            x += sprite.width;
        }
        return new LiquidSheet(new ModelData.Texture("liquids", Sprite.encode(width, height, pixels), true), strips);
    }

    private static Loaded load(MinecraftFiles files, String path) {
        byte[] file = files.read(path);
        if (file == null) return null;
        Sprite sprite = Sprite.read(path, file);
        int count = Math.clamp(sprite.height / sprite.width, 1, MOST_FRAMES), side = Math.min(LARGEST, sprite.width);
        if (side != sprite.width || sprite.height != count * sprite.width) {
            int[] pixels = new int[side * side * count];
            for (int i = 0; i < pixels.length; i++) pixels[i] = sprite.pixels[Math.min(sprite.height - 1, i / side * sprite.width / side) * sprite.width + i % side * sprite.width / side];
            sprite = Sprite.of(path, side, side * count, pixels);
        }
        List<int[]> frames = new ArrayList<>();
        int usual = 1;
        byte[] meta = files.read(path + ".mcmeta");
        if (meta != null) {
            JsonObject json = JsonParser.parseString(new String(meta, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject animation = json.has("animation") ? json.getAsJsonObject("animation") : new JsonObject();
            if (animation.has("frametime")) usual = Math.clamp(animation.get("frametime").getAsInt(), 1, 1200);
            JsonArray list = animation.has("frames") ? animation.getAsJsonArray("frames") : new JsonArray();
            for (JsonElement each : list) {
                if (frames.size() == MOST_ORDER) break;
                JsonObject own = each.isJsonObject() ? each.getAsJsonObject() : null;
                int index = own == null ? each.getAsInt() : own.get("index").getAsInt();
                if (index >= 0 && index < count) frames.add(new int[] {index, own != null && own.has("time") ? Math.clamp(own.get("time").getAsInt(), 1, 1200) : usual});
            }
        }
        if (frames.isEmpty()) for (int i = 0; i < count; i++) frames.add(new int[] {i, usual});
        int[] order = new int[frames.size()];
        float[] until = new float[order.length];
        for (int i = 0; i < order.length; i++) {
            order[i] = frames.get(i)[0];
            until[i] = (i == 0 ? 0 : until[i - 1]) + frames.get(i)[1] * TICK;
        }
        return new Loaded(sprite, side, order, until);
    }

    /** How far the surface is from its usual height. It never goes over it, or it would come out of a pool that is full. */
    public static float wave(float x, float z, float time, boolean lava) {
        float t = lava ? time * 0.35f : time;
        return -0.045f + 0.025f * (float) Math.sin(x * 1.3f + t * 1.7f) + 0.02f * (float) Math.sin(z * 1.9f - t * 1.3f + x * 0.7f);
    }

    /** Draws the liquids among some volumes that are not further than {@code reach} from the target of the camera, as they are at {@code time}. */
    public void draw(RenderQueue queue, List<Volume> volumes, Camera camera, float time, float reach) {
        shown.clear();
        Vector3f target = camera.target;
        for (int i = 0; i < volumes.size(); i++) {
            Volume v = volumes.get(i);
            if (!v.enabled || !v.kind.liquid() || !(v.box.maxX() > v.box.minX() && v.box.maxY() > v.box.minY() && v.box.maxZ() > v.box.minZ())) continue;
            if (v.box.minX() < target.x + reach && v.box.maxX() > target.x - reach && v.box.minZ() < target.z + reach && v.box.maxZ() > target.z - reach) shown.add(v);
        }
        if (shown.isEmpty()) return;
        eye.set(camera.position());
        // Few of them change places from one frame to the next, and most levels have few.
        for (int i = 1; i < shown.size(); i++) {
            Volume v = shown.get(i);
            int at = i;
            while (at > 0 && closer(shown.get(at - 1), v)) shown.set(at, shown.get(--at));
            shown.set(at, v);
        }
        // Too much of it is not seen as far, because the last ones to be drawn are the closest.
        while (reach > 1 && most(target, reach) > MOST_FACES) {
            faces = 0;
            for (int i = 0; i < shown.size(); i++) draw(null, shown.get(i), target, time, reach);
            if (faces <= MOST_FACES) break;
            reach = (float) Math.floor(reach * Math.clamp(Math.sqrt((double) MOST_FACES / faces), 0.5, 0.98));
        }
        VertexBatch batch = queue.liquid(texture);
        faces = 0;
        for (int i = 0; i < shown.size(); i++) draw(batch, shown.get(i), target, time, reach);
    }

    /** At least as many faces as there may be. */
    private double most(Vector3f target, float reach) {
        double sum = 0;
        for (int i = 0; i < shown.size(); i++) {
            var b = shown.get(i).box;
            double x = blocks(b.minX(), b.maxX(), target.x, reach), y = blocks(b.minY(), b.maxY(), target.y, reach), z = blocks(b.minZ(), b.maxZ(), target.z, reach);
            sum += x * z + x * y + y * z;
        }
        return sum;
    }

    private static double blocks(float from, float to, float target, float reach) {
        return Math.max(0, Math.min(to, target + reach) - Math.max(from, target - reach)) + 2;
    }

    /** Whether one is in front of another. Between two boxes that are apart there is a plane, and the one on the side of the eye is the closest. */
    private boolean closer(Volume one, Volume other) {
        var a = one.box;
        var b = other.box;
        if (a.minX() >= b.maxX() && eye.x > b.maxX() || a.maxX() <= b.minX() && eye.x < b.minX()) return true;
        if (a.minY() >= b.maxY() && eye.y > b.maxY() || a.maxY() <= b.minY() && eye.y < b.minY()) return true;
        if (a.minZ() >= b.maxZ() && eye.z > b.maxZ() || a.maxZ() <= b.minZ() && eye.z < b.minZ()) return true;
        if (b.minX() >= a.maxX() && eye.x > a.maxX() || b.maxX() <= a.minX() && eye.x < a.minX()) return false;
        if (b.minY() >= a.maxY() && eye.y > a.maxY() || b.maxY() <= a.minY() && eye.y < a.minY()) return false;
        if (b.minZ() >= a.maxZ() && eye.z > a.maxZ() || b.maxZ() <= a.minZ() && eye.z < a.minZ()) return false;
        return away(one) < away(other);
    }

    private float away(Volume v) {
        float x = Math.clamp(eye.x, v.box.minX(), v.box.maxX()) - eye.x, y = Math.clamp(eye.y, v.box.minY(), v.box.maxY()) - eye.y, z = Math.clamp(eye.z, v.box.minZ(), v.box.maxZ()) - eye.z;
        return x * x + y * y + z * z;
    }

    private boolean covered(float x, float y, float z) {
        for (int i = 0; i < around.size(); i++) {
            var b = around.get(i).box;
            if (x > b.minX() && x < b.maxX() && y > b.minY() && y < b.maxY() && z > b.minZ() && z < b.maxZ()) return true;
        }
        return false;
    }

    private void draw(VertexBatch batch, Volume v, Vector3f target, float time, float reach) {
        var b = v.box;
        if (!(b.minX() < target.x + reach && b.maxX() > target.x - reach && b.minZ() < target.z + reach && b.maxZ() > target.z - reach)) return;
        boolean lava = v.kind == Volume.Kind.LAVA, flows = Math.hypot(v.push.x, v.push.z) > 0.05;
        around.clear();
        for (int i = 0; i < shown.size(); i++) {
            Volume other = shown.get(i);
            var o = other.box;
            if (other != v && other.kind == v.kind && o.minX() < b.maxX() + 0.02f && o.maxX() > b.minX() - 0.02f && o.minY() < b.maxY() + 0.02f && o.maxY() > b.minY() - 0.02f
                    && o.minZ() < b.maxZ() + 0.02f && o.maxZ() > b.minZ() - 0.02f) around.add(other);
        }
        // From inside only the surface is seen: the others would be in the same place as the walls and the floor that hold it.
        boolean inside = eye.x > b.minX() && eye.x < b.maxX() && eye.y > b.minY() && eye.y < b.maxY() && eye.z > b.minZ() && eye.z < b.maxZ();
        float x0 = Math.max(b.minX(), target.x - reach), x1 = Math.min(b.maxX(), target.x + reach), z0 = Math.max(b.minZ(), target.z - reach), z1 = Math.min(b.maxZ(), target.z + reach);
        // Nobody sees the end of one that is much deeper than that, and it may have none.
        float low = Math.max(b.minY(), target.y - reach), high = Math.min(b.maxY(), target.y + reach);
        float deep = Math.min(0.06f, (b.maxY() - b.minY()) / 2) / 0.09f;
        if (!inside) {
            if (eye.y < b.minY()) flat(batch, v, x0, x1, z0, z1, b.minY(), time, 0, lava, flows, -1);
            if (eye.x < b.minX()) side(batch, v, true, b.minX(), z0, z1, low, high, -1, time, deep, lava);
            if (eye.x > b.maxX()) side(batch, v, true, b.maxX(), z0, z1, low, high, 1, time, deep, lava);
            if (eye.z < b.minZ()) side(batch, v, false, b.minZ(), x0, x1, low, high, -1, time, deep, lava);
            if (eye.z > b.maxZ()) side(batch, v, false, b.maxZ(), x0, x1, low, high, 1, time, deep, lava);
        }
        if (inside || eye.y > b.maxY()) flat(batch, v, x0, x1, z0, z1, b.maxY(), time, deep, lava, flows, 1);
    }

    /** The surface, or what is below, in squares of one block. */
    private void flat(VertexBatch batch, Volume v, float x0, float x1, float z0, float z1, float y, float time, float deep, boolean lava, boolean flows, int up) {
        Strip strip = strips[(lava ? 2 : 0) + (flows ? 1 : 0)];
        float top = strip.top(time), sin = 0, cos = 0;
        if (flows) {
            // As Minecraft turns the picture of water that flows.
            double angle = Math.atan2(v.push.z, v.push.x) - Math.PI / 2;
            sin = (float) Math.sin(angle) * 0.25f;
            cos = (float) Math.cos(angle) * 0.25f;
        }
        for (float x = x0; x < x1 - 1e-4f;) {
            float nextX = Math.min(x1, (float) Math.floor(x + 1.0001f));
            for (float z = z0; z < z1 - 1e-4f;) {
                float nextZ = Math.min(z1, (float) Math.floor(z + 1.0001f));
                if (!covered((x + nextX) / 2, y + 0.01f * up, (z + nextZ) / 2) && faces++ < MOST_FACES && batch != null) {
                    float fx = (float) Math.floor(x + 1e-4f), fz = (float) Math.floor(z + 1e-4f);
                    for (int i = 0; i < 4; i++) {
                        float u = (i == 1 || i == 2 ? nextX : x) - fx, w = (i > 1 ? nextZ : z) - fz;
                        if (flows) {
                            float du = (u - 0.5f) * 2, dw = (w - 0.5f) * 2, turned = 0.5f + du * cos + dw * sin;
                            w = 0.5f - du * sin + dw * cos;
                            u = turned;
                        }
                        put(strip, top, i, u, w);
                    }
                    batch.face(x, y + deep * wave(x, z, time, lava), z, nextX, y + deep * wave(nextX, z, time, lava), z, nextX, y + deep * wave(nextX, nextZ, time, lava), nextZ, x, y + deep * wave(x, nextZ, time, lava), nextZ,
                            uv, color(lava), 0, up, 0, lava ? 1 : 0, lava ? 1 : 0.15f);
                }
                if (!(nextZ > z)) break;
                z = nextZ;
            }
            // Very far away the numbers have no room for one more block.
            if (!(nextX > x)) break;
            x = nextX;
        }
    }

    /** A side in pieces of one block, from the surface down. {@code across} is one that looks along X. */
    private void side(VertexBatch batch, Volume v, boolean across, float at, float from, float to, float low, float high, int out, float time, float deep, boolean lava) {
        Strip strip = strips[lava ? 3 : 1];
        float frame = strip.top(time), top = v.box.maxY();
        for (float a = from; a < to - 1e-4f;) {
            float b = Math.min(to, (float) Math.floor(a + 1.0001f)), left = a - (float) Math.floor(a + 1e-4f), right = b - (float) Math.floor(a + 1e-4f);
            for (float y = high; y > low + 1e-4f;) {
                float next = Math.max(low, (float) Math.ceil(y - 1.0001f)), floor = (float) Math.ceil(y - 1e-4f) - 1;
                float middle = (a + b) / 2, beyond = at + 0.01f * out;
                if (!covered(across ? beyond : middle, (y + next) / 2, across ? middle : beyond) && faces++ < MOST_FACES && batch != null) {
                    float ya = y, yb = y;
                    // Its edge goes with the surface, unless there is more of it over that place.
                    if (y == top && !covered(across ? at - 0.01f * out : middle, top + 0.01f, across ? middle : at - 0.01f * out)) {
                        ya += deep * wave(across ? at : a, across ? a : at, time, lava);
                        yb += deep * wave(across ? at : b, across ? b : at, time, lava);
                    }
                    float upper = (1 - (y - floor)) / 2, lower = (1 - (next - floor)) / 2;
                    put(strip, frame, 0, left / 2, upper);
                    put(strip, frame, 1, right / 2, upper);
                    put(strip, frame, 2, right / 2, lower);
                    put(strip, frame, 3, left / 2, lower);
                    if (across) batch.face(at, ya, a, at, yb, b, at, next, b, at, next, a, uv, color(lava), out, 0, 0, lava ? 1 : 0, lava ? 1 : 0.15f);
                    else batch.face(a, ya, at, b, yb, at, b, next, at, a, next, at, uv, color(lava), 0, 0, out, lava ? 1 : 0, lava ? 1 : 0.15f);
                }
                if (!(next < y)) break;
                y = next;
            }
            if (!(b > a)) break;
            a = b;
        }
    }

    /** {@code u} and {@code v} go from 0 to 1 inside of a frame. */
    private void put(Strip strip, float top, int corner, float u, float v) {
        uv[corner * 2] = strip.left + strip.width * Math.clamp(u, INSET, 1 - INSET);
        uv[corner * 2 + 1] = top + strip.frame * Math.clamp(v, INSET, 1 - INSET);
    }

    private static int color(boolean lava) {
        return 0xFF000000 | (lava ? 0xFFFFFF : WATER);
    }
}
