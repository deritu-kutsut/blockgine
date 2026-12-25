package dev.deritu.blockgine.blocks;

import dev.deritu.blockgine.scene.BlockGrid;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/** A box of blocks that is in no grid yet, such as what was copied or came in a file. {@code cells} are the places in {@code names}, along x, then z and then y, and 0 is nothing. */
public record BlockPiece(int width, int height, int depth, List<String> names, short[] cells) {
    /** More at once would freeze the editor. */
    public static final int MAX_CELLS = 1 << 23;

    public static BlockPiece of(BlockGrid grid, int x0, int y0, int z0, int x1, int y1, int z1) {
        int width = x1 - x0 + 1, height = y1 - y0 + 1, depth = z1 - z0 + 1;
        if ((long) width * height * depth > MAX_CELLS) throw new IllegalArgumentException("That is too large");
        BlockGrid.Frozen from = grid.freeze();
        short[] cells = new short[width * height * depth];
        int at = 0;
        for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) cells[at++] = (short) from.number(x, y, z);
        return new BlockPiece(width, height, depth, from.names(), cells);
    }

    public String get(int x, int y, int z) {
        return names.get(cells[(y * depth + z) * width + x]);
    }

    public int blocks() {
        int count = 0;
        for (short cell : cells) if (cell != 0) count++;
        return count;
    }

    /** Puts its blocks into a grid. What is nothing here leaves what there was. */
    public void put(BlockGrid grid, int x0, int y0, int z0) {
        int at = 0;
        for (int y = 0; y < height; y++) for (int z = 0; z < depth; z++) for (int x = 0; x < width; x++, at++) if (cells[at] != 0) grid.set(x0 + x, y0 + y, z0 + z, names.get(cells[at]));
    }

    /** A quarter clockwise, as seen from above. */
    public BlockPiece quarter() {
        short[] turned = new short[cells.length];
        int at = 0;
        for (int y = 0; y < height; y++) for (int z = 0; z < depth; z++) for (int x = 0; x < width; x++) turned[(y * width + x) * depth + depth - 1 - z] = cells[at++];
        return renamed(depth, width, turned, BlockTurn::quarter);
    }

    /** With east and west the other way round. */
    public BlockPiece mirror() {
        short[] turned = new short[cells.length];
        int at = 0;
        for (int y = 0; y < height; y++) for (int z = 0; z < depth; z++) for (int x = 0; x < width; x++) turned[(y * depth + z) * width + width - 1 - x] = cells[at++];
        return renamed(width, depth, turned, BlockTurn::mirror);
    }

    private BlockPiece renamed(int width, int depth, short[] cells, UnaryOperator<String> to) {
        List<String> names = new ArrayList<>(Arrays.asList((String) null));
        for (int i = 1; i < this.names.size(); i++) names.add(to.apply(this.names.get(i)));
        return new BlockPiece(width, height, depth, names, cells);
    }

    /** Builds one, block by block. */
    static final class Builder {
        final int width, height, depth;
        private final short[] cells;
        private final List<String> names = new ArrayList<>(Arrays.asList((String) null));
        private final Map<String, Short> numbers = new HashMap<>();

        /** The size comes from a file: it is looked at before there is room for it. */
        Builder(int width, int height, int depth) {
            int most = BlockGrid.REACH * 2;
            if (width < 1 || height < 1 || depth < 1 || width > most || height > most || depth > most || (long) width * height * depth > MAX_CELLS) throw new IllegalArgumentException("Wrong size of the structure");
            this.width = width;
            this.height = height;
            this.depth = depth;
            cells = new short[width * height * depth];
        }

        void set(int cell, String name) {
            Short number = numbers.get(name);
            if (number == null) {
                if (names.size() > Short.MAX_VALUE) throw new IllegalArgumentException("Too many different blocks");
                numbers.put(name, number = (short) names.size());
                names.add(name);
            }
            cells[cell] = number;
        }

        BlockPiece build() {
            return new BlockPiece(width, height, depth, names, cells);
        }
    }
}
