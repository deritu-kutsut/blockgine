package dev.deritu.blockgine.blocks;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/** What the name of a block of a grid says, such as {@code minecraft:oak_stairs[facing=east]}, without Minecraft: a server on its own has none. */
public final class Block {
    /** Clockwise as seen from above. */
    static final List<String> SIDES = List.of("north", "east", "south", "west");
    static final int[] X = {0, 1, 0, -1}, Z = {-1, 0, 1, 0};
    private static final Pattern PANE = Pattern.compile("(.*_)?(glass_pane|bars)"), MULTIFACE = Pattern.compile("vine|glow_lichen|sculk_vein|resin_clump");
    private static final Pattern AIR = Pattern.compile("(cave_|void_)?air|structure_void|light|barrier|moving_piston");
    private static final Pattern SEA = Pattern.compile("(tall_)?seagrass|kelp(_plant)?|bubble_column");
    static final Pattern TALL = Pattern.compile("(?!.*trapdoor).*_door|tall_grass|large_fern|sunflower|lilac|rose_bush|peony|pitcher_plant|tall_seagrass|small_dripleaf");

    /** How the look of a block depends on those around it. */
    enum Link { NONE, FENCE, GATE, PANE, WALL, STAIRS, TALL, SNOWY, WIRE, RAIL, MULTIFACE, CHORUS }

    /** Without {@code minecraft:}. */
    public final String id;
    public final Map<String, String> state;
    final Link link;
    private float[][] boxes;
    private Boolean full;
    private final Map<Map<String, String>, Block> others = new HashMap<>();

    private Block(String id, Map<String, String> state) {
        this.id = id;
        this.state = state;
        link = id.endsWith("_fence") ? Link.FENCE : id.endsWith("_fence_gate") ? Link.GATE : PANE.matcher(id).matches() ? Link.PANE : id.endsWith("_wall") ? Link.WALL
                : id.endsWith("_stairs") ? Link.STAIRS : TALL.matcher(id).matches() ? Link.TALL : Set.of("grass_block", "podzol", "mycelium").contains(id) ? Link.SNOWY
                : id.equals("redstone_wire") ? Link.WIRE : id.equals("rail") ? Link.RAIL : MULTIFACE.matcher(id).matches() ? Link.MULTIFACE : id.equals("chorus_plant") ? Link.CHORUS : Link.NONE;
    }

    public static Block of(String name) {
        int open = name.indexOf('[');
        String id = open < 0 ? name : name.substring(0, open);
        Map<String, String> state = new TreeMap<>();
        if (open >= 0) for (String property : name.substring(open + 1, name.length() - 1).split(",")) {
            int equals = property.indexOf('=');
            if (equals > 0) state.put(property.substring(0, equals), property.substring(equals + 1));
        }
        return new Block(id.startsWith("minecraft:") ? id.substring(10) : id, state);
    }

    /** The name again, with its properties in alphabetical order. */
    public static String name(String id, Map<String, String> state) {
        StringBuilder text = new StringBuilder(id.indexOf(':') < 0 ? "minecraft:" : "").append(id);
        if (!state.isEmpty()) text.append(new TreeMap<>(state).toString().replace("{", "[").replace("}", "]").replace(" ", ""));
        return text.toString();
    }

    public String name() {
        return name(id, state);
    }

    /** The same with more in its state. */
    Block with(Map<String, String> more) {
        return others.computeIfAbsent(more, key -> {
            Map<String, String> all = new TreeMap<>(state);
            all.putAll(key);
            return new Block(id, all);
        });
    }

    String state(String property, String usual) {
        return state.getOrDefault(property, usual);
    }

    /** The place in {@link #SIDES} of the side that it looks to. What does not say it looks south, also when it is drawn. */
    int facing() {
        int side = SIDES.indexOf(state("facing", "south"));
        return side < 0 ? 2 : side;
    }

    /** Whether there is nothing to see. */
    public boolean air() {
        return AIR.matcher(id).matches();
    }

    /** Water also around plants of the sea and in blocks that are under it. */
    public boolean wet() {
        return id.equals("water") || SEA.matcher(id).matches() || state("waterlogged", "").equals("true");
    }

    /** How high its liquid is, from 0 to 1, when there is none over it: a source, 14 of 16, each step of a flow, and what falls, all. */
    public float depth() {
        if (!id.equals("water") && !id.equals("lava")) return 14 / 16f;
        String level = state("level", "0");
        return level.matches("[1-7]") ? (8 - Integer.parseInt(level)) / 9f : level.equals("0") ? 14 / 16f : 1;
    }

    /** Whether somebody climbs up it by going against it. */
    public boolean climbs() {
        return id.equals("ladder") || id.equals("vine") || id.equals("scaffolding");
    }

    /** What is solid of it, from 0 to 1 and up to 1.5: the lowest corner and then the highest one. */
    public float[][] boxes() {
        if (boxes == null) boxes = BlockShapes.of(this);
        return boxes;
    }

    /** Whether it is solid and fills its place. */
    public boolean full() {
        if (full == null) full = boxes() == BlockShapes.FULL;
        return full;
    }
}
