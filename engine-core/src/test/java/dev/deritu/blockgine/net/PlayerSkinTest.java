package dev.deritu.blockgine.net;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** Pictures of strangers: what is a skin gets through, written again, and nothing else does. */
class PlayerSkinTest {
    private static int[] noise(long seed) {
        return new Random(seed).ints(64 * 64).toArray();
    }

    private static byte[] deflated(byte[] raw) {
        Deflater deflater = new Deflater();
        deflater.setInput(raw);
        deflater.finish();
        byte[] out = new byte[raw.length + 1000];
        return Arrays.copyOf(out, deflater.deflate(out));
    }

    private static byte[] chunk(String type, byte[] data) {
        byte[] named = ByteBuffer.allocate(4 + data.length).put(type.getBytes()).put(data).array();
        CRC32 sum = new CRC32();
        sum.update(named);
        return ByteBuffer.allocate(12 + data.length).putInt(data.length).put(named).putInt((int) sum.getValue()).array();
    }

    private static byte[] header(int width, int height, int depth, int color, int laced) {
        return chunk("IHDR", ByteBuffer.allocate(13).putInt(width).putInt(height).put((byte) depth).put((byte) color).put(new byte[2]).put((byte) laced).array());
    }

    private static byte[] png(byte[]... chunks) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(new byte[] {(byte) 137, 80, 78, 71, 13, 10, 26, 10});
        for (byte[] chunk : chunks) out.writeBytes(chunk);
        return out.toByteArray();
    }

    @Test
    void whatIsReadIsWhatWasDrawn() throws Exception {
        int[] pixels = noise(1);
        PlayerSkin skin = PlayerSkin.of(pixels, true);
        assertTrue(skin.png().length <= PlayerSkin.MAX, "even one that cannot be made smaller");
        BufferedImage seen = ImageIO.read(new ByteArrayInputStream(skin.png()));
        int[] shown = seen.getRGB(0, 0, 64, 64, null, 0, 64);
        for (int i = 0; i < shown.length; i++) {
            int x = i % 64, y = i / 64;
            // Every place of the first layer is solid, as Minecraft makes it.
            boolean body = x < 32 && y < 16 || y >= 16 && y < 32 || x >= 16 && x < 48 && y >= 48;
            assertEquals(body ? pixels[i] | 0xFF000000 : pixels[i] >>> 24 == 0 ? 0 : pixels[i], shown[i], x + ", " + y);
        }
        PlayerSkin again = PlayerSkin.read(skin.png(), true);
        assertArrayEquals(skin.png(), again.png());
        assertNotSame(skin.png(), again.png());
        assertNull(PlayerSkin.of(new int[64 * 32], false));
        assertTrue(Arrays.stream(read(PlayerSkin.of(new int[64 * 64], false))).anyMatch(color -> color == 0xFF000000), "nobody hides behind an empty skin");
    }

    private static int[] read(PlayerSkin skin) throws Exception {
        return ImageIO.read(new ByteArrayInputStream(skin.png())).getRGB(0, 0, 64, 64, null, 0, 64);
    }

    /** ImageIO chooses the filters, and mixes the five of them. */
    @Test
    void filtersAreUndone() throws Exception {
        byte[] raw = new byte[64 * 257];
        new Random(5).nextBytes(raw);
        for (int y = 0; y < 64; y++) raw[y * 257] = (byte) (y % 5);
        byte[] file = png(header(64, 64, 8, 6, 0), chunk("IDAT", deflated(raw)), chunk("IEND", new byte[0]));
        int[] expected = ImageIO.read(new ByteArrayInputStream(file)).getRGB(0, 0, 64, 64, null, 0, 64);
        assertArrayEquals(read(PlayerSkin.of(expected, false)), read(PlayerSkin.read(file, false)));
    }

    @Test
    void nothingElseIsASkin() throws Exception {
        byte[] good = header(64, 64, 8, 6, 0), pixels = chunk("IDAT", deflated(new byte[64 * 257])), end = chunk("IEND", new byte[0]);
        assertNotNull(PlayerSkin.read(png(good, pixels, end), false));
        byte[] whole = deflated(new byte[64 * 257]), wrongFilter = new byte[64 * 257];
        wrongFilter[257] = 5;
        assertNotNull(PlayerSkin.read(png(good, chunk("IDAT", Arrays.copyOf(whole, 9)), chunk("IDAT", Arrays.copyOfRange(whole, 9, whole.length)), end), false));
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB), "jpg", jpeg);
        byte[] broken = png(good, pixels, end);
        broken[broken.length - 30] ^= 1;
        List<byte[]> bad = List.of(new byte[0], new byte[8], jpeg.toByteArray(), broken, png(), png(end), png(good, end), png(good, pixels),
                png(header(64, 32, 8, 6, 0), pixels, end), png(header(65, 64, 8, 6, 0), pixels, end), png(header(-1, 64, 8, 6, 0), pixels, end),
                png(header(Integer.MAX_VALUE, Integer.MAX_VALUE, 8, 6, 0), pixels, end), png(header(64, 64, 16, 6, 0), pixels, end),
                png(header(64, 64, 8, 2, 0), pixels, end), png(header(64, 64, 8, 6, 1), pixels, end), png(pixels, good, end),
                png(good, good, pixels, end), png(good, pixels, pixels, end), png(good, pixels, end, end), png(good, pixels, chunk("IEND", new byte[1])),
                // Text, colours and whatever else may hide something, or make a reader work.
                png(good, chunk("tEXt", "a\0b".getBytes()), pixels, end), png(good, chunk("zTXt", new byte[9]), pixels, end), png(good, chunk("iCCP", new byte[9]), pixels, end), png(good, pixels, chunk("tIME", new byte[7]), end),
                // Too little, too much, and 16 MB in a few bytes.
                png(good, chunk("IDAT", deflated(new byte[64 * 257 - 1])), end), png(good, chunk("IDAT", deflated(new byte[64 * 257 + 1])), end), png(good, chunk("IDAT", deflated(new byte[16 << 20])), end),
                png(good, chunk("IDAT", Arrays.copyOf(whole, whole.length - 1)), end), png(good, chunk("IDAT", Arrays.copyOf(whole, whole.length + 1)), end),
                png(good, chunk("IDAT", deflated(wrongFilter)), end), Arrays.copyOf(png(good, pixels, end), PlayerSkin.MAX + 1),
                ByteBuffer.wrap(png(good, pixels, end)).putInt(8, -1).array(), ByteBuffer.wrap(png(good, pixels, end)).putInt(8, Integer.MAX_VALUE).array());
        for (int i = 0; i < bad.size(); i++) assertNull(PlayerSkin.read(bad.get(i), false), "number " + i);
        Random random = new Random(3);
        byte[] fine = PlayerSkin.of(noise(2), false).png();
        for (int i = 0; i < 3000; i++) {
            byte[] changed = fine.clone();
            changed[random.nextInt(changed.length)] ^= (byte) (1 + random.nextInt(255));
            assertNull(PlayerSkin.read(changed, false));
        }
    }

    @Test
    void messagesAreSmallAndInOrder() {
        PlayerSkin skin = PlayerSkin.of(noise(4), true);
        List<Message.Skin> parts = skin.parts(7);
        PlayerSkin.Parts together = new PlayerSkin.Parts();
        byte[] whole = null;
        for (Message.Skin part : parts) {
            byte[] data = part.encode();
            assertTrue(data.length < TcpConnection.CLIENT_LIMIT, "a guest may send no more");
            Message.Skin arrived = (Message.Skin) Message.decode(data);
            assertEquals(7, arrived.player());
            assertTrue(arrived.slim());
            assertNull(whole);
            whole = together.add(arrived);
        }
        assertArrayEquals(skin.png(), whole);
        // Repeated, in another order or without the first.
        for (int[] order : new int[][] {{0, 0, 1}, {1, 2, 3}, {0, 2, 1}, {0, 1, 1, 2, 3, 4, 5}}) {
            for (int i : order) assertNull(together.add(parts.get(i)));
        }
        for (byte[] bad : List.of(new Message.Skin(1, false, PlayerSkin.MAX + 1, 0, new byte[9]).encode(), new Message.Skin(1, false, 9, 5, new byte[5]).encode(),
                new Message.Skin(1, false, 9, 9, new byte[0]).encode(), new Message.Skin(1, false, 0, 0, new byte[0]).encode(), new Message.Skin(1, false, 9000, 0, new byte[PlayerSkin.PART + 1]).encode())) {
            assertThrows(IllegalArgumentException.class, () -> Message.decode(bad));
        }
    }
}
