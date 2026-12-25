package dev.deritu.blockgine.minecraft;

import dev.deritu.blockgine.asset.AssetException;
import dev.deritu.blockgine.asset.Images;
import dev.deritu.blockgine.asset.ModelData;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/** A decoded image, 0xAARRGGBB from the top left, with the file that the renderer gets. */
final class Sprite {
    private static final int MAX_PIXELS = 4096 * 4096;
    private static final long SIGNATURE = 0x89504E470D0A1A0AL;
    /** What Minecraft shows for a texture that does not exist. */
    static final Sprite MISSING = of("missing", 2, 2, new int[] {0xFFF800F8, 0xFF000000, 0xFF000000, 0xFFF800F8});

    final int width, height;
    final int[] pixels;
    final ModelData.Texture texture;
    private Boolean opaque;

    private Sprite(int width, int height, int[] pixels, ModelData.Texture texture) {
        this.width = width;
        this.height = height;
        this.pixels = pixels;
        this.texture = texture;
    }

    static Sprite of(String name, int width, int height, int[] pixels) {
        return new Sprite(width, height, pixels, new ModelData.Texture(name, encode(width, height, pixels)));
    }

    static Sprite read(String name, byte[] file) {
        try {
            return decode(new ModelData.Texture(name, file));
        } catch (IOException | DataFormatException | RuntimeException e) {
            throw new AssetException(name + ": damaged image", e);
        }
    }

    /** A piece of it. */
    Sprite part(int x, int y, int w, int h) {
        int[] out = new int[w * h];
        for (int row = 0; row < h; row++) System.arraycopy(pixels, (y + row) * width + x, out, row * w, w);
        return of(texture.name(), w, h, out);
    }

    /** Images one over another, each with its colour. The result is as large as the largest. */
    static Sprite over(List<Sprite> layers, List<Integer> colors) {
        int width = 1, height = 1;
        StringBuilder name = new StringBuilder();
        for (Sprite layer : layers) {
            width = Math.max(width, layer.width);
            height = Math.max(height, layer.height);
            name.append(name.isEmpty() ? "" : "+").append(layer.texture.name());
        }
        int[] out = new int[width * height];
        for (int i = 0; i < layers.size(); i++) {
            for (int at = 0; at < out.length; at++) {
                out[at] = Raster.over(layers.get(i).at((at % width + 0.5f) / width, (at / width + 0.5f) / height), colors.get(i), 1, out[at]);
            }
        }
        return of(name.toString(), width, height, out);
    }

    /** The colour at a place from 0 to 1. Outside, the image repeats. */
    int at(float u, float v) {
        return pixels[Math.floorMod((int) Math.floor(v * height), height) * width + Math.floorMod((int) Math.floor(u * width), width)];
    }

    /** Whether nothing is seen through it. */
    boolean opaque() {
        if (opaque == null) opaque = java.util.Arrays.stream(pixels).allMatch(color -> color >>> 24 == 255);
        return opaque;
    }

    /** Below this Minecraft does not draw a pixel. */
    static boolean seen(int color) {
        return color >>> 24 >= 26;
    }

    /**
     * Java's own reader brightens grey images and forgets their transparent colour, and Minecraft has more than a hundred of them.
     * It still reads the interlaced ones.
     */
    private static Sprite decode(ModelData.Texture texture) throws IOException, DataFormatException {
        ByteBuffer in = ByteBuffer.wrap(texture.bytes());
        if (in.getLong() != SIGNATURE) throw new IOException("Not a PNG");
        in.position(16);
        int width = in.getInt(), height = in.getInt(), depth = in.get(), type = in.get();
        boolean interlaced = in.getShort() == 0 && in.get() != 0;
        if (width < 1 || height < 1 || (long) width * height > MAX_PIXELS) throw new IOException("Size not supported");
        int[] pixels = new int[width * height];
        if (interlaced) {
            Images.read(texture.bytes(), MAX_PIXELS, 0).getRGB(0, 0, width, height, pixels, 0, width);
            return new Sprite(width, height, pixels, texture);
        }
        int channels = switch (type) {
            case 0, 3 -> 1;
            case 2 -> 3;
            case 4 -> 2;
            case 6 -> 4;
            default -> throw new IOException("Unknown kind of pixel");
        };
        if (depth != 1 && depth != 2 && depth != 4 && depth != 8 && depth != 16 || depth < 8 && channels > 1) throw new IOException("Unknown depth");
        int step = Math.max(1, channels * depth / 8), line = (width * channels * depth + 7) / 8;
        byte[] palette = null, clear = null, raw = new byte[Math.multiplyExact(line + 1, height)];
        Inflater inflater = new Inflater();
        try {
            int got = 0;
            in.position(8);
            while (in.remaining() >= 12) {
                int length = in.getInt(), kind = in.getInt();
                if (length < 0 || length > in.remaining() - 4) throw new IOException("Damaged");
                if (kind == 0x49444154) { // IDAT
                    inflater.setInput(texture.bytes(), in.position(), length);
                    for (int n; got < raw.length && (n = inflater.inflate(raw, got, raw.length - got)) > 0;) got += n;
                } else if (kind == 0x504C5445 || kind == 0x74524E53) { // PLTE, tRNS
                    byte[] data = new byte[length];
                    in.get(in.position(), data);
                    if (kind == 0x504C5445) palette = data;
                    else clear = data;
                }
                in.position(in.position() + length + 4);
            }
            if (got < raw.length) throw new IOException("Not all of the pixels came");
        } finally {
            inflater.end();
        }
        for (int y = 0; y < height; y++) {
            int row = y * (line + 1), filter = raw[row];
            for (int i = 1; i <= line && filter != 0; i++) {
                int left = i > step ? raw[row + i - step] & 255 : 0, up = y > 0 ? raw[row + i - line - 1] & 255 : 0;
                int corner = i > step && y > 0 ? raw[row + i - line - 1 - step] & 255 : 0;
                raw[row + i] += (byte) switch (filter) {
                    case 1 -> left;
                    case 2 -> up;
                    case 3 -> (left + up) / 2;
                    case 4 -> {
                        int a = Math.abs(up - corner), b = Math.abs(left - corner), c = Math.abs(left + up - 2 * corner);
                        yield a <= b && a <= c ? left : b <= c ? up : corner;
                    }
                    default -> throw new IOException("Unknown filter");
                };
            }
            for (int x = 0; x < width; x++) pixels[y * width + x] = pixel(raw, row + 1, x, depth, type, channels, palette, clear);
        }
        return new Sprite(width, height, pixels, texture);
    }

    private static int pixel(byte[] raw, int row, int x, int depth, int type, int channels, byte[] palette, byte[] clear) {
        if (type == 3) {
            int index = sample(raw, row, x, depth);
            int color = (palette[index * 3] & 255) << 16 | (palette[index * 3 + 1] & 255) << 8 | palette[index * 3 + 2] & 255;
            return (clear != null && index < clear.length ? clear[index] << 24 : 0xFF000000) | color;
        }
        int[] c = new int[4];
        boolean isClear = clear != null && channels % 2 == 1;
        for (int i = 0; i < channels; i++) {
            int value = sample(raw, row, x * channels + i, depth);
            if (isClear) isClear = value == ((clear[i * 2] & 255) << 8 | clear[i * 2 + 1] & 255);
            c[i] = depth == 16 ? value >> 8 : value * 255 / ((1 << depth) - 1);
        }
        int alpha = channels % 2 == 0 ? c[channels - 1] : isClear ? 0 : 255;
        return channels < 3 ? alpha << 24 | c[0] * 0x10101 : alpha << 24 | c[0] << 16 | c[1] << 8 | c[2];
    }

    private static int sample(byte[] raw, int row, int i, int depth) {
        if (depth == 16) return (raw[row + i * 2] & 255) << 8 | raw[row + i * 2 + 1] & 255;
        if (depth == 8) return raw[row + i] & 255;
        int bit = i * depth;
        return (raw[row + bit / 8] & 255) >> 8 - depth - bit % 8 & (1 << depth) - 1;
    }

    static byte[] encode(int width, int height, int[] pixels) {
        ByteBuffer raw = ByteBuffer.allocate((width * 4 + 1) * height);
        for (int y = 0; y < height; y++) {
            raw.put((byte) 0);
            for (int x = 0; x < width; x++) raw.putInt(Integer.rotateLeft(pixels[y * width + x], 8));
        }
        Deflater deflater = new Deflater(Deflater.BEST_SPEED);
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        try {
            deflater.setInput(raw.array());
            deflater.finish();
            byte[] buffer = new byte[8192];
            while (!deflater.finished()) data.write(buffer, 0, deflater.deflate(buffer));
        } finally {
            deflater.end();
        }
        ByteBuffer out = ByteBuffer.allocate(data.size() + 57).putLong(SIGNATURE);
        chunk(out, 0x49484452, ByteBuffer.allocate(13).putInt(width).putInt(height).put((byte) 8).put((byte) 6).array());
        chunk(out, 0x49444154, data.toByteArray());
        chunk(out, 0x49454E44, new byte[0]);
        return out.array();
    }

    private static void chunk(ByteBuffer out, int kind, byte[] data) {
        out.putInt(data.length);
        int from = out.position();
        out.putInt(kind).put(data);
        CRC32 crc = new CRC32();
        crc.update(out.array(), from, data.length + 4);
        out.putInt((int) crc.getValue());
    }
}
