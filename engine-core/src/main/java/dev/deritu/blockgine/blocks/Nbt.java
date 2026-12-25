package dev.deritu.blockgine.blocks;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/** Reads the binary format in which Minecraft saves its things: compounds are maps, lists are lists, and numbers and arrays are those of Java. */
final class Nbt {
    private static final int MAX_BYTES = 64 << 20, MAX_DEPTH = 64, MAX_VALUES = 6_000_000;
    private final DataInputStream in;
    private final ByteArrayInputStream left;
    private final Set<String> skipped;
    private int values;

    private Nbt(byte[] bytes, Set<String> skipped) {
        left = new ByteArrayInputStream(bytes);
        in = new DataInputStream(left);
        this.skipped = skipped;
    }

    /** The compound of a file, without what has one of the {@code skipped} names. Throws IllegalArgumentException when it is not one. */
    static Map<String, Object> read(byte[] file, Set<String> skipped) {
        try {
            byte[] bytes = file;
            if (file.length > 2 && file[0] == 0x1F && file[1] == (byte) 0x8B) {
                // A small file can say that it has any size inside.
                try (GZIPInputStream zip = new GZIPInputStream(new ByteArrayInputStream(file))) {
                    bytes = zip.readNBytes(MAX_BYTES + 1);
                }
            }
            if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("The file is too large");
            Nbt nbt = new Nbt(bytes, skipped);
            if (nbt.in.readByte() != 10) throw new IOException("It does not begin with a compound");
            nbt.in.readUTF();
            return nbt.compound(0, true);
        } catch (IOException e) {
            throw new IllegalArgumentException("Damaged file", e);
        }
    }

    private Map<String, Object> compound(int depth, boolean keep) throws IOException {
        Map<String, Object> all = keep ? new HashMap<>() : null;
        for (int type; (type = in.readByte()) != 0; ) {
            String name = in.readUTF();
            boolean wanted = keep && !skipped.contains(name);
            Object value = value(type, depth + 1, wanted);
            if (wanted) all.put(name, value);
        }
        return all;
    }

    /** How many come, when so many of {@code size} bytes can still be in the file. */
    private int count(int size) throws IOException {
        int count = in.readInt();
        if (count < 0 || (long) count * size > left.available()) throw new IOException("Wrong length");
        return count;
    }

    private Object value(int type, int depth, boolean keep) throws IOException {
        if (depth > MAX_DEPTH) throw new IOException("Too deep");
        if (keep && ++values > MAX_VALUES) throw new IllegalArgumentException("The file is too large");
        return switch (type) {
            case 1 -> in.readByte();
            case 2 -> in.readShort();
            case 3 -> in.readInt();
            case 4 -> in.readLong();
            case 5 -> in.readFloat();
            case 6 -> in.readDouble();
            case 7 -> {
                byte[] bytes = new byte[count(1)];
                in.readFully(bytes);
                yield bytes;
            }
            case 8 -> in.readUTF();
            case 9 -> {
                int of = in.readByte(), count = in.readInt();
                // Each one takes a byte at least.
                if (count > 0 && (of == 0 || count > left.available())) throw new IOException("Wrong length");
                List<Object> list = new ArrayList<>(keep ? Math.clamp(count, 0, 1024) : 0);
                for (int i = 0; i < count; i++) {
                    Object value = value(of, depth + 1, keep);
                    if (keep) list.add(value);
                }
                yield list;
            }
            case 10 -> compound(depth, keep);
            case 11 -> {
                int[] numbers = new int[count(4)];
                for (int i = 0; i < numbers.length; i++) numbers[i] = in.readInt();
                yield numbers;
            }
            case 12 -> {
                long[] numbers = new long[count(8)];
                for (int i = 0; i < numbers.length; i++) numbers[i] = in.readLong();
                yield numbers;
            }
            default -> throw new IOException("Unknown kind of value " + type);
        };
    }
}
