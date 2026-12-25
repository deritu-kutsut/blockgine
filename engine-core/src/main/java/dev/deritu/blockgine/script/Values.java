package dev.deritu.blockgine.script;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * The values of a script: a {@link Double} that is a real number, a {@link String}, a {@link Boolean}, a {@link ScriptList}, a
 * {@link Thing}, or null, which is <i>nothing</i>. None of them can change.
 */
public final class Values {
    /** Letters of one text. */
    public static final int MAX_TEXT = 2000;
    /** How much one value may hold: about one for each number and for each eight letters. */
    static final int MAX_WEIGHT = 4000;

    private Values() {}

    static int weight(Object value) {
        return value instanceof ScriptList list ? list.weight : value instanceof String text ? 1 + text.length() / 8 : 1;
    }

    static double finite(double number) {
        if (!Double.isFinite(number)) throw ScriptException.of("This number is not possible");
        // There is only one zero.
        return number + 0.0;
    }

    public static double number(Object value) {
        if (value instanceof Double number) return number;
        throw ScriptException.of("This needs a number");
    }

    public static String string(Object value) {
        if (value instanceof String text) return text;
        throw ScriptException.of("This needs a text");
    }

    static boolean bool(Object value) {
        if (value instanceof Boolean yes) return yes;
        throw ScriptException.of("This needs true or false");
    }

    static ScriptList list(Object value) {
        if (value instanceof ScriptList list) return list;
        throw ScriptException.of("This needs a list");
    }

    static String limited(String text) {
        if (text.length() > MAX_TEXT) throw ScriptException.of("A text has at most {0} letters", MAX_TEXT);
        return text;
    }

    /** As a person would write it. */
    public static String text(Object value) {
        StringBuilder out = new StringBuilder();
        write(value, out);
        return out.toString();
    }

    private static void write(Object value, StringBuilder out) {
        switch (value) {
            case null -> out.append("nothing");
            case Double number -> out.append(Math.abs(number) < 1e15 ? number == Math.rint(number) ? String.valueOf(number.longValue()) : BigDecimal.valueOf(number).setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() : number.toString());
            case ScriptList list -> {
                out.append('[');
                for (int i = 0; i < list.size() && out.length() <= MAX_TEXT; i++) {
                    if (i > 0) out.append(", ");
                    write(list.get(i), out);
                }
                out.append(']');
            }
            case Thing thing -> out.append(thing.kind() == Thing.Kind.PLAYER ? thing.key() : "enemy " + thing.key());
            default -> out.append(value);
        }
        if (out.length() > MAX_TEXT) limited(out.toString());
    }

    /** Some values as one text of a save. */
    static String save(Object... values) {
        StringBuilder out = new StringBuilder();
        for (Object value : values) save(value, out);
        return out.toString();
    }

    private static void save(Object value, StringBuilder out) {
        switch (value) {
            case null -> out.append('_');
            case Double number -> out.append('n').append(number).append(';');
            case Boolean yes -> out.append(yes ? 'y' : 'f');
            case String text -> out.append('t').append(text.length()).append(':').append(text);
            case Thing thing -> out.append(thing.kind() == Thing.Kind.PLAYER ? 'p' : 'e').append(thing.key().length()).append(':').append(thing.key());
            case ScriptList list -> {
                out.append('l').append(list.size()).append(':');
                for (int i = 0; i < list.size(); i++) save(list.get(i), out);
            }
            default -> throw new IllegalStateException("Not a value: " + value.getClass());
        }
    }

    /** The values of an edited file, or null when they are not {@code count} good ones. */
    static Object[] read(String text, int count) {
        if (text == null) return null;
        try {
            Reader reader = new Reader(text);
            Object[] values = new Object[count];
            for (int i = 0; i < count; i++) values[i] = reader.next(0);
            return reader.at == text.length() ? values : null;
        } catch (IllegalArgumentException | IndexOutOfBoundsException | ScriptException e) {
            return null;
        }
    }

    private static final class Reader {
        final String text;
        int at;

        Reader(String text) {
            this.text = text;
        }

        String until(char end) {
            int to = text.indexOf(end, at);
            if (to < 0 || to - at > 40) throw new IllegalArgumentException();
            String found = text.substring(at, to);
            at = to + 1;
            return found;
        }

        String letters(int max) {
            int length = Integer.parseInt(until(':'));
            if (length < 0 || length > max) throw new IllegalArgumentException();
            at += length;
            return text.substring(at - length, at);
        }

        Object next(int depth) {
            if (depth > ScriptList.MAX_DEPTH) throw new IllegalArgumentException();
            return switch (text.charAt(at++)) {
                case '_' -> null;
                case 'y' -> true;
                case 'f' -> false;
                case 'n' -> finite(Double.parseDouble(until(';')));
                case 't' -> letters(MAX_TEXT);
                case 'p' -> new Thing(Thing.Kind.PLAYER, letters(Thing.MAX_KEY));
                case 'e' -> new Thing(Thing.Kind.ENEMY, letters(Thing.MAX_KEY));
                case 'l' -> {
                    int size = Integer.parseInt(until(':'));
                    if (size < 0 || size > ScriptList.MAX) throw new IllegalArgumentException();
                    List<Object> values = new ArrayList<>();
                    for (int i = 0; i < size; i++) values.add(next(depth + 1));
                    yield ScriptList.of(values);
                }
                default -> throw new IllegalArgumentException();
            };
        }
    }
}
