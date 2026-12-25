package dev.deritu.blockgine.blocks;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The names of blocks after a piece of a level turns or is seen in a mirror. */
public final class BlockTurn {
    private static final Pattern SIDE = Pattern.compile("north|east|south|west"), LEFT = Pattern.compile("left|right");

    private BlockTurn() {}

    /** A quarter clockwise, as seen from above. */
    public static String quarter(String name) {
        return changed(name, false);
    }

    /** With east and west the other way round. */
    public static String mirror(String name) {
        return changed(name, true);
    }

    private static String changed(String name, boolean mirror) {
        if (name.indexOf('[') < 0) return name;
        Block block = Block.of(name);
        Map<String, String> state = new TreeMap<>();
        block.state.forEach((property, value) -> state.put(sides(property, mirror), switch (property) {
            case "axis" -> mirror ? value : value.equals("x") ? "z" : value.equals("z") ? "x" : value;
            case "rotation" -> value.matches("\\d{1,2}") ? "" + (mirror ? 16 - Integer.parseInt(value) & 15 : Integer.parseInt(value) + 4 & 15) : value;
            // The corners of stairs, the hinges of doors and the halves of large chests.
            case "shape", "hinge", "type" -> mirror ? LEFT.matcher(sides(value, true)).replaceAll(found -> found.group().equals("left") ? "right" : "left") : sides(value, false);
            default -> sides(value, mirror);
        }));
        return Block.name(name.substring(0, name.indexOf('[')), state);
    }

    private static String sides(String text, boolean mirror) {
        Matcher found = SIDE.matcher(text);
        String to = found.replaceAll(side -> {
            int at = Block.SIDES.indexOf(side.group());
            return Block.SIDES.get(mirror ? at % 2 == 0 ? at : at + 2 & 3 : at + 1 & 3);
        });
        if (to.equals(text)) return text;
        // Rails name them in this order.
        return List.of("south_north", "west_east", "east_south", "west_south", "east_north", "west_north").contains(to) ? to.substring(to.indexOf('_') + 1) + "_" + to.substring(0, to.indexOf('_')) : to;
    }
}
