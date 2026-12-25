package dev.deritu.blockgine.minecraft;

import dev.deritu.blockgine.asset.ModelData;
import java.util.List;

/**
 * The sun, the moon, the clouds, the rain and the snow of the Minecraft that is running, all in one picture. sky.glsl knows the places:
 * the clouds at the left, and then the rain, the snow, the sun and under it the eight faces of the moon.
 */
public final class SkySheet {
    private static final String FOLDER = "textures/environment/";
    private static final int WIDTH = 512, HEIGHT = 256, DISC = 32;
    /** From the night of the full moon on. */
    private static final List<String> MOONS = List.of("full_moon", "waning_gibbous", "third_quarter", "waning_crescent", "new_moon", "waxing_crescent", "first_quarter", "waxing_gibbous");
    private static final System.Logger LOG = System.getLogger("Blockgine");

    private SkySheet() {}

    /** What cannot be read is clear. Without Minecraft all of it is. */
    public static ModelData.Texture read(MinecraftFiles files) {
        int[] pixels = new int[WIDTH * HEIGHT];
        put(files, "clouds", pixels, 0, 0, 256, 256);
        put(files, "rain", pixels, 256, 0, 64, 256);
        put(files, "snow", pixels, 320, 0, 64, 256);
        put(files, "celestial/sun", pixels, 384, 0, DISC, DISC);
        for (int i = 0; i < MOONS.size(); i++) put(files, "celestial/moon/" + MOONS.get(i), pixels, 384 + i % 4 * DISC, DISC + i / 4 * DISC, DISC, DISC);
        return new ModelData.Texture("sky", Sprite.encode(WIDTH, HEIGHT, pixels), true);
    }

    /** Packs have it in any size, and here it always takes the same place. */
    private static void put(MinecraftFiles files, String name, int[] pixels, int x, int y, int width, int height) {
        byte[] png = files.read(FOLDER + name + ".png");
        if (png == null) return;
        try {
            Sprite sprite = Sprite.read(name, png);
            for (int row = 0; row < height; row++) for (int column = 0; column < width; column++) pixels[(y + row) * WIDTH + x + column] = sprite.at((column + 0.5f) / width, (row + 0.5f) / height);
        } catch (RuntimeException e) {
            // A resource pack may bring anything.
            LOG.log(System.Logger.Level.WARNING, "The sky has no " + name, e);
        }
    }
}
