package dev.deritu.blockgine.net;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * What a player looks like to the others. {@code png} is a picture of 64 x 64 that this class has written, and {@code slim} is for thin arms. The
 * pictures come from strangers, so only the plainest kind of PNG is read, by this class alone, and what is used or passed on is always written again.
 */
public record PlayerSkin(byte[] png, boolean slim) {
    /** {@code MAX} is what a picture takes that cannot be made smaller. A guest may only send small messages, so it goes in parts. */
    public static final int SIDE = 64, MAX = 17_000, PART = 3000;
    private static final int ROW = SIDE * 4;
    private static final byte[] SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 26, '\n'};
    private static final int IHDR = 0x49484452, IDAT = 0x49444154, IEND = 0x49454E44;
    /** Eight bits for each of red, green, blue and alpha, without interlacing. */
    private static final byte[] KIND = {8, 6, 0, 0, 0};
    /** Away from the threads of the match and of the screen. It goes away when there is nothing to read. */
    private static final ThreadPoolExecutor READER = new ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), Thread.ofPlatform().daemon().name("Blockgine skins").factory());

    static {
        READER.allowCoreThreadTimeOut(true);
    }

    /** From the pixels in ARGB, or null when it is not one of 64 x 64. */
    public static PlayerSkin of(int[] argb, boolean slim) {
        if (argb.length != SIDE * SIDE) return null;
        int[] pixels = argb.clone();
        solid(pixels);
        return new PlayerSkin(write(pixels), slim);
    }

    /** The same picture written again, or null when it is not exactly as it has to be. */
    static PlayerSkin read(byte[] png, boolean slim) {
        int[] pixels = pixels(png);
        return pixels == null ? null : of(pixels, slim);
    }

    /** Reads it in a thread of its own. It never fails: what is not a skin gives null. */
    static CompletableFuture<PlayerSkin> later(byte[] png, boolean slim) {
        return CompletableFuture.supplyAsync(() -> read(png, slim), READER);
    }

    /** As Minecraft does: nobody has holes in the body, which would hide them, and what is not seen has no colour. */
    private static void solid(int[] pixels) {
        for (int i = 0; i < pixels.length; i++) {
            int x = i % SIDE, y = i / SIDE;
            boolean body = x < 32 && y < 16 || y >= 16 && y < 32 || x >= 16 && x < 48 && y >= 48;
            if (body) pixels[i] |= 0xFF000000;
            else if (pixels[i] >>> 24 == 0) pixels[i] = 0;
        }
    }

    private static byte[] write(int[] pixels) {
        ByteBuffer raw = ByteBuffer.allocate(SIDE * (ROW + 1));
        for (int i = 0; i < pixels.length; i++) {
            if (i % SIDE == 0) raw.put((byte) 0);
            raw.putInt(pixels[i] << 8 | pixels[i] >>> 24);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(SIGNATURE);
        chunk(out, IHDR, ByteBuffer.allocate(13).putInt(SIDE).putInt(SIDE).put(KIND).array(), 13);
        byte[] small = new byte[MAX];
        try (Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION)) {
            deflater.setInput(raw.array());
            deflater.finish();
            chunk(out, IDAT, small, deflater.deflate(small));
        }
        chunk(out, IEND, small, 0);
        return out.toByteArray();
    }

    private static void chunk(ByteArrayOutputStream out, int type, byte[] data, int length) {
        byte[] named = ByteBuffer.allocate(4 + length).putInt(type).put(data, 0, length).array();
        CRC32 sum = new CRC32();
        sum.update(named);
        out.writeBytes(ByteBuffer.allocate(4).putInt(length).array());
        out.writeBytes(named);
        out.writeBytes(ByteBuffer.allocate(4).putInt((int) sum.getValue()).array());
    }

    /** Null for anything else than a header of 64 x 64, its pixels and the end, with nothing before, between or after. */
    private static int[] pixels(byte[] png) {
        if (png.length > MAX || png.length < SIGNATURE.length) return null;
        ByteBuffer in = ByteBuffer.wrap(png);
        byte[] first = new byte[SIGNATURE.length];
        in.get(first);
        if (!java.util.Arrays.equals(first, SIGNATURE)) return null;
        // One byte more than there may be, to see whether there is more.
        byte[] raw = new byte[SIDE * (ROW + 1) + 1];
        int filled = 0;
        try (Inflater inflater = new Inflater()) {
            for (int number = 0; ; number++) {
                if (in.remaining() < 12) return null;
                int length = in.getInt(), at = in.position();
                if (length < 0 || length > in.remaining() - 8) return null;
                CRC32 sum = new CRC32();
                sum.update(png, at, 4 + length);
                int type = in.getInt(), data = in.position();
                in.position(data + length);
                if (in.getInt() != (int) sum.getValue()) return null;
                if (number == 0) {
                    if (type != IHDR || length != 13 || !ByteBuffer.wrap(png, data, 13).equals(ByteBuffer.allocate(13).putInt(SIDE).putInt(SIDE).put(KIND).flip())) return null;
                } else if (type == IDAT) {
                    if (inflater.finished()) return null;
                    inflater.setInput(png, data, length);
                    for (int got; (got = inflater.inflate(raw, filled, raw.length - filled)) > 0; ) filled += got;
                    if (inflater.needsDictionary() || inflater.getRemaining() > 0) return null;
                } else {
                    if (type != IEND || length != 0 || in.hasRemaining() || !inflater.finished() || filled != raw.length - 1) return null;
                    return unfiltered(raw);
                }
            }
        } catch (DataFormatException e) {
            return null;
        }
    }

    private static int[] unfiltered(byte[] raw) {
        byte[] before = new byte[ROW], row = new byte[ROW];
        int[] pixels = new int[SIDE * SIDE];
        for (int y = 0; y < SIDE; y++) {
            int start = y * (ROW + 1), filter = raw[start];
            if (filter < 0 || filter > 4) return null;
            for (int i = 0; i < ROW; i++) {
                int left = i < 4 ? 0 : row[i - 4] & 255, up = before[i] & 255, corner = i < 4 ? 0 : before[i - 4] & 255;
                row[i] = (byte) (raw[start + 1 + i] + switch (filter) {
                    case 1 -> left;
                    case 2 -> up;
                    case 3 -> (left + up) / 2;
                    case 4 -> nearest(left, up, corner);
                    default -> 0;
                });
            }
            ByteBuffer colors = ByteBuffer.wrap(row);
            for (int x = 0; x < SIDE; x++) pixels[y * SIDE + x] = Integer.rotateRight(colors.getInt(), 8);
            byte[] old = before;
            before = row;
            row = old;
        }
        return pixels;
    }

    private static int nearest(int left, int up, int corner) {
        int guess = left + up - corner, a = Math.abs(guess - left), b = Math.abs(guess - up), c = Math.abs(guess - corner);
        return a <= b && a <= c ? left : b <= c ? up : corner;
    }

    /** The messages that carry it, in order. */
    List<Message.Skin> parts(int player) {
        List<Message.Skin> parts = new ArrayList<>();
        for (int from = 0; from < png.length; from += PART) {
            parts.add(new Message.Skin(player, slim, png.length, from, java.util.Arrays.copyOfRange(png, from, Math.min(png.length, from + PART))));
        }
        return parts;
    }

    /** Puts the parts together. Those that are out of place are lost, with all that was before them. */
    static final class Parts {
        private Message.Skin first;
        private byte[] png;
        private int filled;

        /** The whole picture, which nobody has looked at yet, or null while something is missing. */
        byte[] add(Message.Skin part) {
            if (part.offset() == 0) {
                first = part;
                png = new byte[part.size()];
                filled = 0;
            }
            if (first == null || part.player() != first.player() || part.slim() != first.slim() || part.size() != png.length || part.offset() != filled) {
                first = null;
                png = null;
                return null;
            }
            System.arraycopy(part.bytes(), 0, png, filled, part.bytes().length);
            filled += part.bytes().length;
            if (filled < png.length) return null;
            byte[] whole = png;
            first = null;
            png = null;
            return whole;
        }
    }
}
