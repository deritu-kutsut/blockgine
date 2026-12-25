package dev.deritu.blockgine.blocks;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.scene.BlockGrid;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;

class StructureFileTest {
    private static byte[] file(Map<String, Object> root) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            out.writeByte(10);
            out.writeUTF("");
            write(out, root);
        }
        return bytes.toByteArray();
    }

    private static int type(Object value) {
        return value instanceof Short ? 2 : value instanceof Integer ? 3 : value instanceof byte[] ? 7 : value instanceof String ? 8 : value instanceof List<?> ? 9 : 10;
    }

    private static void write(DataOutputStream out, Object value) throws IOException {
        switch (value) {
            case Short number -> out.writeShort(number);
            case Integer number -> out.writeInt(number);
            case String text -> out.writeUTF(text);
            case byte[] bytes -> {
                out.writeInt(bytes.length);
                out.write(bytes);
            }
            case List<?> list -> {
                out.writeByte(list.isEmpty() ? 0 : type(list.getFirst()));
                out.writeInt(list.size());
                for (Object each : list) write(out, each);
            }
            case Map<?, ?> map -> {
                for (var entry : map.entrySet()) {
                    out.writeByte(type(entry.getValue()));
                    out.writeUTF((String) entry.getKey());
                    write(out, entry.getValue());
                }
                out.writeByte(0);
            }
            default -> throw new IllegalArgumentException();
        }
    }

    private static Map<String, Object> structure(int width, int height, int depth) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("size", List.of(width, height, depth));
        root.put("palette", List.of(Map.of("id", "minecraft:stone"), Map.of("Name", "minecraft:oak_stairs", "Properties", Map.of("facing", "east")), Map.of("Name", "minecraft:air"), Map.of("Name", "Not A Block")));
        root.put("blocks", List.of(Map.of("pos", List.of(0, 0, 0), "state", 0), Map.of("pos", List.of(1, 1, 2), "state", 1), Map.of("pos", List.of(1, 0, 0), "state", 2), Map.of("pos", List.of(0, 1, 0), "state", 3)));
        return root;
    }

    private static Map<String, Object> schematic(byte[] data) {
        Map<String, Object> root = new LinkedHashMap<>(Map.of("Width", (short) 2, "Height", (short) 1, "Length", (short) 2));
        root.put("Palette", Map.of("minecraft:stone", 0, "minecraft:oak_log[axis=x]", 300));
        root.put("BlockData", data);
        return root;
    }

    @Test
    void readsBothKinds() throws IOException {
        StructureFile.Read read = StructureFile.read(file(structure(2, 2, 3)));
        assertEquals(1, read.skipped());
        assertEquals(2, read.piece().blocks());
        assertEquals("minecraft:oak_stairs[facing=east]", read.piece().get(1, 1, 2));
        assertNull(read.piece().get(0, 1, 0));
        byte[] data = {0, (byte) 172, 2, 0, 0};
        BlockPiece second = StructureFile.read(file(schematic(data))).piece();
        assertEquals("minecraft:oak_log[axis=x]", second.get(1, 0, 0));
        assertEquals("minecraft:stone", second.get(1, 0, 1));
        // The third version.
        Map<String, Object> third = schematic(data);
        third.put("Blocks", Map.of("Palette", third.remove("Palette"), "Data", third.remove("BlockData")));
        assertArrayEquals(second.cells(), StructureFile.read(file(Map.of("Schematic", third))).piece().cells());
    }

    private static void refused(byte[] file) {
        assertThrows(IllegalArgumentException.class, () -> StructureFile.read(file));
    }

    @Test
    void hostileFilesAreRefused() throws IOException {
        refused(new byte[0]);
        refused(new byte[] {10});
        refused(file(Map.of()));
        for (int[] size : new int[][] {{0, 1, 1}, {-5, 1, 1}, {1 << 30, 1 << 30, 4}, {1024, 1024, 1024}, {1, 1, 1}}) refused(file(structure(size[0], size[1], size[2])));
        refused(file(schematic(new byte[] {0, 0})));
        refused(file(schematic(new byte[] {-1, -1, -1, -1, -1, -1, 1})));
        refused(file(schematic(new byte[] {0, 0, 0, 9})));
        // A list that says it has two thousand million things, and compounds without end.
        refused(new byte[] {10, 0, 0, 9, 0, 1, 'a', 10, 127, -1, -1, -1});
        refused(new byte[] {10, 0, 0, 9, 0, 1, 'a', 0, 127, -1, -1, -1});
        refused(new byte[] {10, 0, 0, 7, 0, 1, 'a', 127, -1, -1, -1});
        byte[] deep = new byte[400_000];
        for (int i = 0; i < deep.length; i += 4) deep[i] = 10;
        refused(deep);
        // A small file that would take the whole memory.
        ByteArrayOutputStream bomb = new ByteArrayOutputStream();
        try (GZIPOutputStream out = new GZIPOutputStream(bomb)) {
            byte[] part = new byte[1 << 20];
            for (int i = 0; i < 200; i++) out.write(part);
        }
        refused(bomb.toByteArray());
        // Whatever is broken in a good file, it is read or refused.
        ByteArrayOutputStream plain = new ByteArrayOutputStream();
        plain.write(new byte[] {10, 0, 0});
        write(new DataOutputStream(plain), structure(2, 2, 3));
        byte[] good = plain.toByteArray();
        Random random = new Random(5);
        for (int i = 0; i < 20_000; i++) {
            byte[] broken = Arrays.copyOf(good, random.nextInt(3) == 0 ? random.nextInt(good.length) : good.length);
            for (int j = 0; j < 3 && broken.length > 0; j++) broken[random.nextInt(broken.length)] = (byte) random.nextInt(256);
            try {
                StructureFile.read(broken);
            } catch (IllegalArgumentException e) {
                // As it must be.
            }
        }
    }

    @Test
    void piecesTurnAndGoBack() {
        BlockGrid grid = new BlockGrid();
        grid.set(0, 0, 0, "minecraft:oak_stairs[facing=north,shape=inner_left]");
        grid.set(2, 1, 1, "minecraft:rail[shape=south_east]");
        BlockPiece piece = BlockPiece.of(grid, 0, 0, 0, 2, 1, 1), turned = piece.quarter();
        assertEquals(List.of(2, 2, 3), List.of(turned.width(), turned.height(), turned.depth()));
        // What was in the corner of north and west goes to the one of north and east.
        assertEquals("minecraft:oak_stairs[facing=east,shape=inner_left]", turned.get(1, 0, 0));
        assertEquals("minecraft:rail[shape=south_west]", turned.get(0, 1, 2));
        BlockPiece round = turned.quarter().quarter().quarter();
        assertEquals(piece.get(0, 0, 0), round.get(0, 0, 0));
        assertArrayEquals(piece.cells(), round.cells());
        assertEquals("minecraft:oak_stairs[facing=north,shape=inner_right]", piece.mirror().get(2, 0, 0));
        assertEquals("minecraft:rail[shape=south_west]", piece.mirror().get(0, 1, 1));
    }
}
