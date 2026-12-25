package dev.deritu.blockgine.minecraft;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The light of {@code scene.glsl}, repeated here, over the real pictures of Minecraft. */
class LightTest {
    private static String shader(String path) throws IOException {
        try (InputStream in = LightTest.class.getResourceAsStream("/assets/blockgine/" + path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static byte[] minecraft(String path) {
        try (InputStream in = LightTest.class.getResourceAsStream("/assets/minecraft/" + path)) {
            return in == null ? null : in.readAllBytes();
        } catch (IOException e) {
            return null;
        }
    }

    private static double exposed(double light) {
        double over = Math.clamp(light - 0.8, 0, 0.4);
        return Math.min(light, 1.2) - over * over / 0.8;
    }

    private static double shaded(double x, double y, double z) {
        return x * x * 0.325 + y * y * (y > 0 ? 1 : 0.218) + z * z * 0.612;
    }

    /** From a channel of a texture to the one on the screen, for a matt surface. */
    private static double seen(int channel, double light, double shade) {
        return 255 * Math.pow(Math.min(Math.pow(channel / 255.0, 2.2) * exposed(light), 1) * shade, 1 / 2.2);
    }

    @Test
    void theShaderHasTheseNumbers() throws IOException {
        String scene = shader("shaders/include/scene.glsl");
        assertTrue(scene.contains("dot(normal * normal, vec3(0.325, normal.y > 0.0 ? 1.0 : 0.218, 0.612))"));
        assertTrue(scene.contains("clamp(light - 0.8, 0.0, 0.4)") && scene.contains("min(light, vec3(1.2)) - over * over / 0.8"));
        assertTrue(scene.contains("vec3(0.04 * (1.0 - roughness))"), "a matt surface reflects nothing");
        assertTrue(shader("shaders/core/scene.fsh").contains("lit(albedo,") && shader("raytracing/compose.comp").contains("lit(base.rgb,"), "both renderers");
    }

    /** {@link dev.deritu.blockgine.render.Cutaway} has the same numbers, and its tests say what they do. */
    @Test
    void bothRenderersOpenTheSameHole() throws IOException {
        String scene = shader("shaders/include/scene.glsl");
        assertTrue(scene.contains("(flatly - 0.2) / nearer") && scene.contains("(axis.y - 0.7) / way.y") && scene.contains("(Eye.y - Ceiling.x) / -way.y"));
        assertTrue(shader("shaders/core/scene.fsh").contains("opening(normalize(worldPosition - Eye.xyz)") && shader("raytracing/trace.comp").contains("opening(way,"));
    }

    /** {@link Glint} makes the icons, and the shaders the models. */
    @Test
    void theGlintIsTheOneOfTheIcons() throws IOException {
        String scene = shader("shaders/include/scene.glsl");
        assertTrue(scene.contains("kind > 2.5 ? 0.16 : kind > 1.5 ? 0.5 : 0.125") && scene.contains("0.98480775") && scene.contains("0.17364818"));
        assertEquals(Math.cos(0.17453292), 0.98480775, 1e-6);
        assertEquals(Math.sin(0.17453292), 0.17364818, 1e-6);
        assertEquals(1, Glint.ITEM);
        assertEquals(2, Glint.ENTITY);
        assertEquals(3, Glint.ARMOUR);
        assertTrue(shader("shaders/core/scene.fsh").contains("glinted(color,") && shader("raytracing/compose.comp").contains("glinted(color,"), "both renderers");
        // With the speed of the options at the most, a turn takes 13.75 seconds to one side and 3.75 down.
        assertArrayEquals(new float[] {-0.5f, 0.5f}, new float[] {Glint.moved(6875, 1)[0], Glint.moved(1875, 1)[1]}, 1e-4f);
        assertArrayEquals(new float[] {0, 0}, Glint.moved(123_456, 0), 0);
    }

    @Test
    void fullLightShowsTheColoursOfMinecraft() {
        double[][] sides = {{0, 1, 0, 1}, {0, 0, 1, 0.8}, {0, 0, -1, 0.8}, {1, 0, 0, 0.6}, {-1, 0, 0, 0.6}, {0, -1, 0, 0.5}};
        for (String block : List.of("stone", "grass_block_side", "oak_planks", "diamond_block", "deepslate_bricks", "white_wool")) {
            Sprite sprite = Sprite.read(block, minecraft("textures/block/" + block + ".png"));
            for (int pixel : sprite.pixels) {
                for (int shift = 0; shift <= 16; shift += 8) {
                    int channel = pixel >> shift & 255;
                    for (double[] s : sides) for (double light : new double[] {1.2, 3}) assertEquals(channel * s[3], seen(channel, light, shaded(s[0], s[1], s[2])), 1, block);
                }
            }
        }
    }

    @Test
    void lightNeverGoesBackAndTheDarkIsNotBlack() {
        for (double light = 0; light < 2; light += 0.01) assertTrue(exposed(light + 0.01) >= exposed(light) - 1e-9);
        assertEquals(0.5, exposed(0.5), 1e-9);
        // The floor of the dungeon far from any lamp, in the shade.
        assertTrue(seen(255, 0.19, 1) > 100);
    }

    @Test
    void everyParticleIsInMinecraft() {
        ParticleSheet sheet = ParticleSheet.read(LightTest::minecraft);
        for (String name : ParticleSheet.NAMES) assertNotNull(sheet.frame(name, 0, 0), name);
        Sprite all = Sprite.read("sheet", sheet.texture.bytes()), flame = Sprite.read("flame", minecraft("textures/particle/flame.png"));
        assertTrue(all.width * all.height <= 256 * 512, all.width + " x " + all.height);
        float[] uv = sheet.frame("flame", 0, 0);
        for (int i = 0; i < flame.pixels.length; i++) {
            float x = (i % flame.width + 0.5f) / flame.width, y = (i / flame.width + 0.5f) / flame.height;
            assertEquals(flame.pixels[i], all.at(uv[0] + (uv[2] - uv[0]) * x, uv[1] + (uv[3] - uv[1]) * y));
        }
    }
}
