package dev.deritu.blockgine.blocks;

import dev.deritu.blockgine.scene.BlockGrid;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Buildings that people bring from Minecraft: the {@code .nbt} files that a structure block saves, and the {@code .schem} ones of the building mods, in their versions 2 and 3. */
public final class StructureFile {
    /** What was read, and how many blocks were left out because their names make no sense. */
    public record Read(BlockPiece piece, int skipped) {}

    /** Larger files are not opened at all. */
    public static final int MAX_FILE = 32 << 20;
    private static final Set<String> UNUSED = Set.of("nbt", "entities", "Entities", "BlockEntities", "TileEntities", "Biomes", "BiomeData", "Metadata", "Offset");

    private StructureFile() {}

    /** Whether the name of a file is one of these. */
    public static boolean is(String name) {
        return name.toLowerCase(java.util.Locale.ROOT).matches(".*\\.(nbt|schem)");
    }

    /** Throws IllegalArgumentException, with the reason, when it cannot be read. */
    public static Read read(byte[] file) {
        if (file.length > MAX_FILE) throw new IllegalArgumentException("The file is too large");
        try {
            Map<String, Object> root = Nbt.read(file, UNUSED);
            if (root.get("Schematic") instanceof Map<?, ?> inner) root = map(inner);
            return root.containsKey("Width") ? schematic(root) : structure(root);
        } catch (ClassCastException | NullPointerException | IndexOutOfBoundsException | java.util.NoSuchElementException e) {
            throw new IllegalArgumentException("Damaged file", e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return (Map<String, Object>) value;
    }

    private static int number(Object value) {
        return ((Number) value).intValue();
    }

    private static Read structure(Map<String, Object> root) {
        List<?> size = (List<?>) root.get("size"), palette = (List<?>) (root.get("palettes") instanceof List<?> several ? several.getFirst() : root.get("palette"));
        BlockPiece.Builder piece = new BlockPiece.Builder(number(size.get(0)), number(size.get(1)), number(size.get(2)));
        String[] names = new String[palette.size()];
        for (int i = 0; i < names.length; i++) {
            Map<String, Object> block = map(palette.get(i));
            Map<String, String> state = new HashMap<>();
            // The names changed in Minecraft 26: these are the new one and the old one.
            Object id = block.containsKey("id") ? block.get("id") : block.get("Name");
            if (block.getOrDefault("properties", block.get("Properties")) instanceof Map<?, ?> properties) properties.forEach((key, value) -> state.put((String) key, (String) value));
            names[i] = Block.name((String) id, state);
        }
        int skipped = 0;
        for (Object each : (List<?>) root.get("blocks")) {
            Map<String, Object> block = map(each);
            List<?> at = (List<?>) block.get("pos");
            int x = number(at.get(0)), y = number(at.get(1)), z = number(at.get(2));
            if (x < 0 || y < 0 || z < 0 || x >= piece.width || y >= piece.height || z >= piece.depth) throw new IllegalArgumentException("Damaged file");
            if (!put(piece, (y * piece.depth + z) * piece.width + x, names[number(block.get("state"))])) skipped++;
        }
        return new Read(piece.build(), skipped);
    }

    private static Read schematic(Map<String, Object> root) {
        // Version 3 has its blocks in a box of their own.
        Map<String, Object> blocks = root.get("Blocks") instanceof Map<?, ?> inner ? map(inner) : root;
        BlockPiece.Builder piece = new BlockPiece.Builder(number(root.get("Width")) & 0xFFFF, number(root.get("Height")) & 0xFFFF, number(root.get("Length")) & 0xFFFF);
        Map<Integer, String> names = new HashMap<>();
        map(blocks.get("Palette")).forEach((name, number) -> names.put(number(number), Block.of(name).name()));
        byte[] data = (byte[]) (blocks.containsKey("Data") ? blocks.get("Data") : blocks.get("BlockData"));
        int cells = piece.width * piece.height * piece.depth, at = 0, skipped = 0;
        for (int cell = 0; cell < cells; cell++) {
            int number = 0, shift = 0;
            for (byte part = -1; part < 0; shift += 7) {
                if (shift > 28) throw new IllegalArgumentException("Damaged file");
                part = data[at++];
                number |= (part & 127) << shift;
            }
            String name = names.get(number);
            if (name == null) throw new IllegalArgumentException("Damaged file");
            if (!put(piece, cell, name)) skipped++;
        }
        return new Read(piece.build(), skipped);
    }

    private static boolean put(BlockPiece.Builder piece, int cell, String name) {
        String id = name.startsWith("minecraft:") ? name.substring(10) : name;
        if (Set.of("air", "cave_air", "void_air", "structure_void").contains(id)) return true;
        if (!BlockGrid.isName(name)) return false;
        piece.set(cell, name);
        return true;
    }
}
