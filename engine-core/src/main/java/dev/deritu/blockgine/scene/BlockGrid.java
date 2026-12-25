package dev.deritu.blockgine.scene;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Blocks of Minecraft in a grid of one metre, each with its name and, if it has one, its state: {@code minecraft:oak_log[axis=x]}. The
 * block 0, 0, 0 goes from the place of the entity to one metre east, up and south of it. The grid only moves with its entity: it neither
 * turns nor grows.
 */
public final class BlockGrid extends Component {
    /** The side of a section, the part of the grid that is drawn and changed at once. */
    public static final int SECTION = 16;
    /** How far a block may be from the origin, along each axis. */
    public static final int REACH = 512;
    private static final int CELLS = SECTION * SECTION * SECTION, MAX_SECTIONS = 4096, MAX_NAMES = 4096;
    private static final Pattern NAME = Pattern.compile("[a-z0-9_.-]{1,64}:[a-z0-9_./-]{1,64}(\\[[a-z0-9_=,]{1,200}])?");

    /** A section by its place, in sections and not in blocks. */
    public record Section(int x, int y, int z) implements Comparable<Section> {
        @Override
        public int compareTo(Section o) {
            return y != o.y ? Integer.compare(y, o.y) : z != o.z ? Integer.compare(z, o.z) : Integer.compare(x, o.x);
        }
    }

    /** Everything, as it is saved: the names, and then each section as runs of the same block. */
    private String blocks = "";
    /** Whether players swim in its water, burn in its lava, and climb its ladders, vines and scaffolding. Null is no, because in the levels from before all of that was only a picture. */
    public Boolean swimAndClimb;

    private transient Names names;
    private transient Map<Section, Cells> sections;
    private transient Map<Section, Integer> versions;
    private transient int changes, saved;
    private transient Frozen frozen;

    /** The names by their numbers, which never change. The grids that come from the same one share them. */
    private static final class Names {
        final List<String> all = new ArrayList<>(Arrays.asList((String) null));
        final Map<String, Integer> numbers = new HashMap<>();
    }

    /** The blocks of a section. Those that somebody else reads are copied before they change. */
    private static final class Cells {
        short[] at;
        int filled;
        boolean shared;

        Cells(short[] at) {
            this.at = at;
            for (short cell : at) if (cell != 0) filled++;
        }
    }

    /**
     * The grid as it was at a moment. It never changes, any thread may read it, and it shares with the grid all that has not changed since, so it
     * costs very little. A block is a number, its place in {@code names}, and 0 is nothing. {@code family} is the same for all those of a grid and
     * of what is undone in it: between them the numbers mean the same.
     */
    public record Frozen(Object family, List<String> names, Map<Section, short[]> sections) {
        /** The number of a block. */
        public int number(int x, int y, int z) {
            short[] cells = sections.get(section(x, y, z));
            return cells == null ? 0 : cells[cell(x, y, z)];
        }

        /** The name of a block, or null. */
        public String get(int x, int y, int z) {
            return names.get(number(x, y, z));
        }

        public int blocks() {
            int count = 0;
            for (short[] cells : sections.values()) for (short cell : cells) if (cell != 0) count++;
            return count;
        }

        /** Whether both have the same blocks. */
        public boolean same(Frozen o) {
            if (o == this) return true;
            if (!o.sections.keySet().equals(sections.keySet())) return false;
            for (var entry : sections.entrySet()) {
                short[] a = entry.getValue(), b = o.sections.get(entry.getKey());
                if (o.family == family) {
                    if (!Arrays.equals(a, b)) return false;
                } else for (int i = 0; i < CELLS; i++) if (!java.util.Objects.equals(names.get(a[i]), o.names.get(b[i]))) return false;
            }
            return true;
        }
    }

    /** What is in the grid now, for whoever needs it after it changes. */
    public Frozen freeze() {
        open();
        if (frozen != null) return frozen;
        Map<Section, short[]> all = new LinkedHashMap<>();
        sections.forEach((at, cells) -> {
            cells.shared = true;
            all.put(at, cells.at);
        });
        return frozen = new Frozen(names, Collections.unmodifiableList(Arrays.asList(names.all.toArray(String[]::new))), Collections.unmodifiableMap(all));
    }

    /** Goes back to what {@link #freeze} gave, also that of another grid. */
    public void restore(Frozen from) {
        names = (Names) from.family;
        sections = new TreeMap<>();
        versions = new HashMap<>();
        from.sections.forEach((at, cells) -> {
            Cells kept = new Cells(cells);
            kept.shared = true;
            sections.put(at, kept);
            versions.put(at, 1);
        });
        changes = 1;
        saved = 0;
        frozen = from;
    }

    /** The name of the block, or null when there is none. */
    public String get(int x, int y, int z) {
        open();
        Cells cells = sections.get(section(x, y, z));
        return names.all.get(cells == null ? 0 : cells.at[cell(x, y, z)]);
    }

    /** Puts a block, or takes it away with null. Returns whether anything changed. */
    public boolean set(int x, int y, int z, String name) {
        if (Math.abs(x) > REACH || Math.abs(y) > REACH || Math.abs(z) > REACH) throw new IllegalArgumentException("Too far from the origin of the grid");
        open();
        Section at = section(x, y, z);
        Cells cells = sections.get(at);
        if (cells == null && name == null) return false;
        short number = name == null ? 0 : number(name);
        if (cells == null) {
            if (sections.size() == MAX_SECTIONS) throw new IllegalArgumentException("The grid is too large");
            sections.put(at, cells = new Cells(new short[CELLS]));
        }
        int cell = cell(x, y, z);
        if (cells.at[cell] == number) return false;
        if (cells.shared) cells.at = cells.at.clone();
        cells.shared = false;
        cells.filled += (number == 0 ? 0 : 1) - (cells.at[cell] == 0 ? 0 : 1);
        cells.at[cell] = number;
        versions.put(at, ++changes);
        frozen = null;
        if (cells.filled == 0) sections.remove(at);
        return true;
    }

    /** The sections with something in them, always in the same order. */
    public Set<Section> sections() {
        open();
        return sections.keySet();
    }

    /** A number that changes with every change of the section, even when it becomes empty. */
    public int version(Section section) {
        open();
        return versions.getOrDefault(section, 0);
    }

    /** The same for the whole grid. */
    public int version() {
        open();
        return changes;
    }

    public static Section section(int x, int y, int z) {
        return new Section(Math.floorDiv(x, SECTION), Math.floorDiv(y, SECTION), Math.floorDiv(z, SECTION));
    }

    /** The place of a block in its section: first along x, then along z and then up. */
    public static int cell(int x, int y, int z) {
        return (Math.floorMod(y, SECTION) * SECTION + Math.floorMod(z, SECTION)) * SECTION + Math.floorMod(x, SECTION);
    }

    /** Whether a block can have this name. */
    public static boolean isName(String name) {
        return NAME.matcher(name).matches();
    }

    private short number(String name) {
        Integer known = names.numbers.get(name);
        if (known != null) return known.shortValue();
        if (!NAME.matcher(name).matches()) throw new IllegalArgumentException("Not a block: " + name);
        if (names.all.size() > MAX_NAMES) throw new IllegalArgumentException("Too many different blocks");
        names.numbers.put(name, names.all.size());
        names.all.add(name);
        return (short) (names.all.size() - 1);
    }

    @Override
    protected void saving() {
        if (sections == null || saved == changes) return;
        saved = changes;
        // Names that no block uses any more are left out.
        Map<Integer, Integer> used = new HashMap<>();
        List<String> out = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        for (var entry : sections.entrySet()) {
            Section at = entry.getKey();
            ByteArrayOutputStream runs = new ByteArrayOutputStream();
            short[] cells = entry.getValue().at;
            for (int i = 0, next; i < CELLS; i = next) {
                next = i + 1;
                while (next < CELLS && cells[next] == cells[i]) next++;
                int number = cells[i] == 0 ? 0 : used.computeIfAbsent((int) cells[i], n -> {
                    out.add(names.all.get(n));
                    return out.size();
                });
                write(runs, next - i);
                write(runs, number);
            }
            text.append('\n').append(at.x).append(' ').append(at.y).append(' ').append(at.z).append(' ').append(Base64.getEncoder().withoutPadding().encodeToString(runs.toByteArray()));
        }
        blocks = out.isEmpty() ? "" : String.join(" ", out) + text;
    }

    /** Reads the text the first time that it is needed. Throws IllegalArgumentException when it is damaged. */
    private void open() {
        if (sections != null) return;
        Names readNames = new Names();
        Map<Section, Cells> read = new TreeMap<>();
        if (blocks != null && !blocks.isEmpty()) {
            String[] lines = blocks.split("\n");
            for (String name : lines[0].split(" ")) {
                if (!NAME.matcher(name).matches()) throw new IllegalArgumentException("Not a block: " + name);
                readNames.numbers.putIfAbsent(name, readNames.all.size());
                readNames.all.add(name);
            }
            if (readNames.all.size() > MAX_NAMES + 1 || lines.length > MAX_SECTIONS + 1) throw new IllegalArgumentException("The grid is too large");
            for (int i = 1; i < lines.length; i++) {
                String[] words = lines[i].split(" ");
                if (words.length != 4) throw new IllegalArgumentException("Damaged grid");
                Section at = new Section(Integer.parseInt(words[0]), Integer.parseInt(words[1]), Integer.parseInt(words[2]));
                int most = REACH / SECTION;
                if (at.x < -most || at.x > most || at.y < -most || at.y > most || at.z < -most || at.z > most) throw new IllegalArgumentException("Too far from the origin of the grid");
                Cells cells = new Cells(cells(Base64.getDecoder().decode(words[3]), readNames.all.size()));
                if (read.put(at, cells) != null) throw new IllegalArgumentException("Damaged grid");
                if (cells.filled == 0) read.remove(at);
            }
        }
        names = readNames;
        versions = new HashMap<>();
        sections = read;
    }

    private static short[] cells(byte[] runs, int names) {
        short[] cells = new short[CELLS];
        int[] at = {0};
        int filled = 0;
        while (at[0] < runs.length) {
            int length = read(runs, at), number = read(runs, at);
            if (length < 1 || length > CELLS - filled || number >= names) throw new IllegalArgumentException("Damaged grid");
            Arrays.fill(cells, filled, filled += length, (short) number);
        }
        if (filled != CELLS) throw new IllegalArgumentException("Damaged grid");
        return cells;
    }

    private static void write(ByteArrayOutputStream out, int value) {
        for (; value > 127; value >>= 7) out.write(value & 127 | 128);
        out.write(value);
    }

    /** No number here needs more than two bytes. */
    private static int read(byte[] in, int[] at) {
        int first = in[at[0]++];
        if (first >= 0) return first;
        if (at[0] == in.length || in[at[0]] < 0) throw new IllegalArgumentException("Damaged grid");
        return first & 127 | in[at[0]++] << 7;
    }
}
