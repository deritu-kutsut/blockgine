package dev.deritu.blockgine.minecraft;

import dev.deritu.blockgine.asset.ModelData;

/**
 * The shine of what is enchanted, over the picture of an item: the texture of Minecraft, moved, turned and added as its shader does. On models the
 * shaders of the engine do the same, with a number in each vertex: {@link #ITEM}, {@link #ENTITY} or {@link #ARMOUR}, by how large the texture is.
 */
public final class Glint {
    public static final String FILE = "textures/misc/enchanted_glint_item.png", ARMOUR_FILE = "textures/misc/enchanted_glint_armor.png";
    /** For what has pictures of items or blocks, for what has the one of an entity, such as a trident, and for what is worn. */
    public static final int ITEM = 1, ENTITY = 2, ARMOUR = 3;
    /** How often it repeats, its turn, and the part of its texture that an item of 16 pixels covers in the atlas of Minecraft. */
    private static final float SCALE = 8, TURN = 0.17453292f, COVERS = 1 / 64f;

    private final Sprite picture;

    /** Makes a whole model shine. */
    public static ModelData on(ModelData model) {
        model.materials.replaceAll(m -> new ModelData.Material(m.name(), m.red(), m.green(), m.blue(), m.alpha(), m.texture(), m.emissive(), m.doubleSided(), m.roughness(), m.metallic(),
                m.name().contains("textures/entity/") ? ENTITY : ITEM, m.maps()));
        return model;
    }

    /** How far the texture has moved, to the right and down, with the speed of the options of Minecraft. */
    public static float[] moved(long millis, double speed) {
        long time = (long) (millis * speed * 8);
        return new float[] {-(time % 110_000) / 110_000f, time % 30_000 / 30_000f};
    }

    /** Without that file nothing shines. */
    public Glint(MinecraftFiles files) {
        byte[] png = files.read(FILE);
        Sprite read = null;
        try {
            if (png != null) read = Sprite.read(FILE, png);
        } catch (RuntimeException e) {
            // A resource pack may bring anything.
        }
        picture = read;
    }

    /**
     * The pixels of a square icon, 0xAARRGGBB, with the shine that they have at a moment. {@code speed} and {@code strength} are the options of
     * Minecraft, 0.5 and 0.75 for whoever never changed them.
     */
    public int[] over(int[] icon, int size, long millis, double speed, double strength) {
        int[] out = icon.clone();
        if (picture == null || size < 1 || icon.length != size * size) return out;
        float[] moved = moved(millis, speed);
        float right = moved[0], down = moved[1], cos = (float) Math.cos(TURN) * SCALE * COVERS, sin = (float) Math.sin(TURN) * SCALE * COVERS, bright = (float) Math.clamp(strength, 0, 1);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int below = icon[y * size + x];
                if (below >>> 24 == 0) continue;
                float u = (x + 0.5f) / size, v = (y + 0.5f) / size;
                out[y * size + x] = add(below, right + u * cos - v * sin, down + u * sin + v * cos, bright);
            }
        }
        return out;
    }

    /** What shines is added after being multiplied by itself, so that only its brightest lines are seen. */
    private int add(int below, float u, float v, float bright) {
        float x = u * picture.width - 0.5f, y = v * picture.height - 0.5f;
        int left = (int) Math.floor(x), top = (int) Math.floor(y), out = below & 0xFF000000;
        x -= left;
        y -= top;
        int a = pixel(left, top), b = pixel(left + 1, top), c = pixel(left, top + 1), d = pixel(left + 1, top + 1);
        for (int shift = 0; shift <= 16; shift += 8) {
            float light = ((a >> shift & 255) * (1 - x) + (b >> shift & 255) * x) * (1 - y) + ((c >> shift & 255) * (1 - x) + (d >> shift & 255) * x) * y;
            light *= bright / 255;
            out |= Math.min(255, Math.round((below >> shift & 255) + light * light * 255)) << shift;
        }
        return out;
    }

    private int pixel(int x, int y) {
        return picture.pixels[Math.floorMod(y, picture.height) * picture.width + Math.floorMod(x, picture.width)];
    }
}
