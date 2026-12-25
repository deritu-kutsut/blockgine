package dev.deritu.blockgine.input;

import java.util.Map;
import java.util.regex.Pattern;

/** The names of the inputs. They come from the platform and from files, so nothing else may look like one. */
public final class Keys {
    private static final Pattern VALID = Pattern.compile("(?:key|mouse|pad|stick)\\.[a-z0-9]+(?:\\.[a-z0-9]+){0,4}");
    private static final int MOST = 50;

    /** The buttons of a gamepad are not called the same by everybody. */
    public enum Style { LETTERS, SHAPES, NINTENDO }

    private static final Map<String, String[]> PAD = Map.ofEntries(Map.entry("pad.a", new String[] {"A", "Cross", "B"}), Map.entry("pad.b", new String[] {"B", "Circle", "A"}), Map.entry("pad.x", new String[] {"X", "Square", "Y"}), Map.entry("pad.y", new String[] {"Y", "Triangle", "X"}),
            Map.entry("pad.lb", new String[] {"LB", "L1", "L"}), Map.entry("pad.rb", new String[] {"RB", "R1", "R"}), Map.entry("pad.lt", new String[] {"LT", "L2", "ZL"}), Map.entry("pad.rt", new String[] {"RT", "R2", "ZR"}),
            Map.entry("pad.l3", new String[] {"LS", "L3", "LS"}), Map.entry("pad.r3", new String[] {"RS", "R3", "RS"}), Map.entry("pad.back", new String[] {"View", "Create", "-"}), Map.entry("pad.start", new String[] {"Menu", "Options", "+"}),
            Map.entry("pad.p1", new String[] {"P1", "P1", "P1"}), Map.entry("pad.p2", new String[] {"P2", "P2", "P2"}), Map.entry("pad.p3", new String[] {"P3", "P3", "P3"}), Map.entry("pad.p4", new String[] {"P4", "P4", "P4"}));
    private static final Map<String, String> WORDS = Map.ofEntries(Map.entry("pad.up", "Cross up"), Map.entry("pad.down", "Cross down"), Map.entry("pad.left", "Cross left"), Map.entry("pad.right", "Cross right"),
            Map.entry("stick.up", "Stick up"), Map.entry("stick.down", "Stick down"), Map.entry("stick.left", "Stick left"), Map.entry("stick.right", "Stick right"),
            Map.entry("mouse.left", "Click"), Map.entry("mouse.right", "Right click"), Map.entry("mouse.middle", "Middle click"));

    private Keys() {}

    /** Whether this may be an input. Escape and the button of the pause are always of the engine. */
    public static boolean valid(String input) {
        return input != null && input.length() <= MOST && VALID.matcher(input).matches() && !input.equals("key.escape") && !input.equals("pad.start");
    }

    public static boolean ofPad(String input) {
        return input.startsWith("pad.") || input.startsWith("stick.");
    }

    /** What is written on a button of a gamepad, or null when it has a word that can be translated: see {@link #word}. */
    public static String written(String input, Style style) {
        String[] names = PAD.get(input);
        // The shapes have names, which each language says its way.
        return names == null || style == Style.SHAPES && names[1].length() > 2 ? null : names[style.ordinal()];
    }

    /** What an input is called in English when it is not written on it, or null for a key. */
    public static String word(String input, Style style) {
        String[] names = PAD.get(input);
        return names != null ? names[style.ordinal()] : WORDS.get(input);
    }

    /** Without a platform that knows the keyboard: {@code key.page.up} is Page up. */
    public static String plain(String input) {
        if (input.isEmpty()) return "Not bound";
        String word = word(input, Style.LETTERS);
        if (word != null) return word;
        String name = input.substring(input.indexOf('.') + 1).replace('.', ' ');
        if (input.startsWith("mouse.")) return "Mouse " + name;
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }
}
