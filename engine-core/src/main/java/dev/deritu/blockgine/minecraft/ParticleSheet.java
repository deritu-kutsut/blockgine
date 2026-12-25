package dev.deritu.blockgine.minecraft;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.deritu.blockgine.asset.ModelData;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The particles of the Minecraft that is running, all in one picture, so that any number of them is a single draw call. */
public final class ParticleSheet {
    /** Those that can be chosen, by the names that Minecraft gives them. */
    public static final List<String> NAMES = List.of("angry_villager", "ash", "bubble", "campfire_cosy_smoke", "cherry_leaves", "cloud", "crit", "damage_indicator", "dragon_breath", "dust", "effect", "enchant", "enchanted_hit",
            "end_rod", "explosion", "falling_water", "firework", "flame", "glow", "gust", "happy_villager", "heart", "instant_effect", "lava", "note", "poof", "portal", "sculk_soul", "smoke",
            "snowflake", "sonic_boom", "soul", "soul_fire_flame", "splash", "spore_blossom_air", "sweep_attack", "totem_of_undying", "white_ash", "witch");
    /** The pictures of these are not an animation: each particle takes one and keeps it. */
    private static final Set<String> VARIED = Set.of("cherry_leaves", "enchant", "portal", "splash");
    /** The pictures of a pack in high resolution are made smaller. */
    private static final int LARGEST = 64;
    private static final System.Logger LOG = System.getLogger("Blockgine");

    /** Pixel art with clear pixels. */
    public final ModelData.Texture texture;
    /** The left, top, right and bottom of each picture inside the {@link #texture}, from 0 to 1. */
    private final Map<String, float[][]> frames;

    private ParticleSheet(ModelData.Texture texture, Map<String, float[][]> frames) {
        this.texture = texture;
        this.frames = frames;
    }

    /** Null when there is no Minecraft. It reads more than a hundred files, so not while drawing. */
    public static ParticleSheet read(MinecraftFiles files) {
        Map<String, Sprite> sprites = new LinkedHashMap<>();
        Map<String, List<String>> lists = new HashMap<>();
        for (String name : NAMES) {
            byte[] file = files.read("particles/" + name + ".json");
            if (file == null) continue;
            try {
                List<String> list = new ArrayList<>();
                for (JsonElement each : JsonParser.parseString(new String(file, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("textures")) {
                    String picture = each.getAsString().replaceFirst("^minecraft:", "");
                    if (!sprites.containsKey(picture)) {
                        byte[] image = files.read("textures/particle/" + picture + ".png");
                        if (image == null) continue;
                        sprites.put(picture, small(Sprite.read(picture, image)));
                    }
                    list.add(picture);
                }
                if (!list.isEmpty()) lists.put(name, list);
            } catch (RuntimeException e) {
                // A resource pack may bring anything.
                LOG.log(System.Logger.Level.WARNING, "Cannot show the particle " + name, e);
            }
        }
        if (lists.isEmpty()) return null;
        // In rows, the tallest first.
        List<Map.Entry<String, Sprite>> order = new ArrayList<>(sprites.entrySet());
        order.sort(Comparator.comparingInt(entry -> -entry.getValue().height));
        int width = 256, height = 0, x = 0, y = 0;
        Map<String, int[]> places = new HashMap<>();
        for (Map.Entry<String, Sprite> entry : order) {
            Sprite sprite = entry.getValue();
            if (x + sprite.width > width) {
                x = 0;
                y = height;
            }
            places.put(entry.getKey(), new int[] {x, y});
            height = Math.max(height, y + sprite.height);
            x += sprite.width;
        }
        int[] pixels = new int[width * height];
        for (Map.Entry<String, Sprite> entry : order) {
            Sprite sprite = entry.getValue();
            int[] at = places.get(entry.getKey());
            for (int row = 0; row < sprite.height; row++) System.arraycopy(sprite.pixels, row * sprite.width, pixels, (at[1] + row) * width + at[0], sprite.width);
        }
        Map<String, float[][]> frames = new HashMap<>();
        for (Map.Entry<String, List<String>> entry : lists.entrySet()) {
            frames.put(entry.getKey(), entry.getValue().stream().map(picture -> {
                Sprite sprite = sprites.get(picture);
                int[] at = places.get(picture);
                // A little inside, or its edge would show the picture next to it.
                float in = 0.01f;
                return new float[] {(at[0] + in) / width, (at[1] + in) / pixels.length * width, (at[0] + sprite.width - in) / width, (at[1] + sprite.height - in) / pixels.length * width};
            }).toArray(float[][]::new));
        }
        return new ParticleSheet(new ModelData.Texture("particles", Sprite.of("particles", width, height, pixels).texture.bytes(), true), frames);
    }

    private static Sprite small(Sprite sprite) {
        int width = Math.min(LARGEST, sprite.width), height = Math.min(LARGEST, sprite.height);
        if (width == sprite.width && height == sprite.height) return sprite;
        int[] pixels = new int[width * height];
        for (int i = 0; i < pixels.length; i++) pixels[i] = sprite.at((i % width + 0.5f) / width, (i / width + 0.5f) / height);
        return Sprite.of(sprite.texture.name(), width, height, pixels);
    }

    /** What a particle shows, or null when there is no such one. {@code age} goes from 0 to 1, and {@code chance} is a number of its own in the same range. */
    public float[] frame(String name, float age, float chance) {
        float[][] all = frames.get(name);
        return all == null ? null : all[Math.clamp((int) ((VARIED.contains(name) ? chance : age) * all.length), 0, all.length - 1)];
    }

    /** Whether it is a single picture, which gets smaller while it goes out. The others already do that in theirs. */
    public boolean steady(String name) {
        return frames.get(name).length == 1 || VARIED.contains(name);
    }
}
