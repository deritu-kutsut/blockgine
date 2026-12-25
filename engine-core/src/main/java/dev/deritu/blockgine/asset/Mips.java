package dev.deritu.blockgine.asset;

/** The smaller versions of an image, each half as large as the one before, for what is seen from far away. */
public final class Mips {
    /** What the pixels are: a colour, which is averaged as light, a normal map, or the numbers of occlusion, roughness and metal. */
    public enum Kind { COLOR, NORMALS, SURFACE }

    private static final float[] LINEAR = new float[256];
    /** The way back, by the root of the light, so that the dark ones are far enough apart. */
    private static final byte[] SCREEN = new byte[4096];

    static {
        for (int i = 0; i < 256; i++) LINEAR[i] = (float) Math.pow(i / 255.0, 2.2);
        for (int i = 0; i < SCREEN.length; i++) SCREEN[i] = (byte) Math.round(Math.pow((double) i / (SCREEN.length - 1), 2 / 2.2) * 255);
    }

    private Mips() {}

    /** How many versions there are, with the image itself. The last one has one pixel on its shorter side. */
    public static int levels(int width, int height) {
        return 32 - Integer.numberOfLeadingZeros(Math.min(width, height));
    }

    /**
     * All the versions of an image, 0xAARRGGBB, from the largest. The first one is the image, except that a normal map keeps in its alpha how much
     * was lost: 255 where all the normals of a pixel look the same way, as in the image itself, and less where they do not. See {@code roughened} in scene.glsl.
     */
    public static int[][] of(int[] pixels, int width, int height, Kind kind) {
        int[][] out = new int[levels(width, height)][];
        out[0] = kind == Kind.NORMALS ? opaque(pixels) : pixels;
        for (int level = 1; level < out.length; level++) {
            out[level] = half(out[level - 1], width >> level - 1, height >> level - 1, kind);
        }
        return out;
    }

    /** The alpha of a normal map says nothing in a file, and some use it for something else. */
    public static int[] opaque(int[] pixels) {
        int[] out = new int[pixels.length];
        for (int i = 0; i < out.length; i++) out[i] = 0xFF000000 | pixels[i];
        return out;
    }

    private static int bits(double value) {
        return (int) Math.clamp(Math.round(value), 0, 255);
    }

    /** Adds one pixel of the level before to four sums. */
    private static void add(int pixel, Kind kind, float weight, float[] sums) {
        int a = pixel >>> 24, r = pixel >> 16 & 255, g = pixel >> 8 & 255, b = pixel & 255;
        switch (kind) {
            case COLOR -> {
                sums[0] += LINEAR[r] * weight;
                sums[1] += LINEAR[g] * weight;
                sums[2] += LINEAR[b] * weight;
            }
            case NORMALS -> {
                // As long as the average that it stands for.
                float x = r - 128, y = g - 128, z = b - 128, lost = 1 - a / 255f, scale = weight * (1 - lost * lost) / Math.max(1e-6f, (float) Math.sqrt(x * x + y * y + z * z));
                sums[0] += x * scale;
                sums[1] += y * scale;
                sums[2] += z * scale;
            }
            case SURFACE -> {
                sums[0] += r * weight;
                // The highlight grows with the square, so a polished spot counts less than a rough one.
                sums[1] += g * g * weight;
                sums[2] += b * weight;
            }
        }
        sums[3] += a * weight;
    }

    private static int pixel(float[] n, Kind kind) {
        return switch (kind) {
            case COLOR -> bits(n[3]) << 24 | color(n[0]) << 16 | color(n[1]) << 8 | color(n[2]);
            case NORMALS -> {
                float length = (float) Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]), scale = length > 1e-4f ? 127 / length : 0;
                // A little matters much, so the root is kept.
                int whole = bits((1 - Math.sqrt(Math.clamp(1 - length, 0, 1))) * 255);
                yield whole << 24 | bits(128 + n[0] * scale) << 16 | bits(128 + n[1] * scale) << 8 | (scale == 0 ? 255 : bits(128 + n[2] * scale));
            }
            case SURFACE -> bits(n[3]) << 24 | bits(n[0]) << 16 | bits(Math.sqrt(n[1])) << 8 | bits(n[2]);
        };
    }

    private static int color(float light) {
        return SCREEN[(int) (Math.sqrt(Math.min(light, 1)) * (SCREEN.length - 1) + 0.5)] & 255;
    }

    /** Each new pixel is the average of the piece that it covers, which is not two pixels wide when a side is odd. */
    private static int[] half(int[] from, int width, int height, Kind kind) {
        int w = Math.max(1, width / 2), h = Math.max(1, height / 2);
        int[] out = new int[w * h];
        float[] sums = new float[4];
        for (int y = 0; y < h; y++) {
            float top = (float) y * height / h, bottom = (float) (y + 1) * height / h;
            for (int x = 0; x < w; x++) {
                float left = (float) x * width / w, right = (float) (x + 1) * width / w, all = (right - left) * (bottom - top);
                java.util.Arrays.fill(sums, 0);
                for (int v = (int) top; v < Math.min(height, bottom); v++) {
                    float tall = Math.min(bottom, v + 1) - Math.max(top, v);
                    for (int u = (int) left; u < Math.min(width, right); u++) add(from[v * width + u], kind, tall * (Math.min(right, u + 1) - Math.max(left, u)) / all, sums);
                }
                out[y * w + x] = pixel(sums, kind);
            }
        }
        return out;
    }
}
