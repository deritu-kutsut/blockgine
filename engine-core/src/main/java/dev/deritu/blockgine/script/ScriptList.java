package dev.deritu.blockgine.script;

import java.util.Arrays;
import java.util.List;

/** A list of a script. It never changes, so nothing can hold itself, and it knows how much is inside. */
public final class ScriptList {
    public static final int MAX = 1000;
    static final int MAX_DEPTH = 8;
    public static final ScriptList EMPTY = new ScriptList(new Object[0]);

    private final Object[] values;
    final int weight, depth;

    private ScriptList(Object[] values) {
        if (values.length > MAX) throw ScriptException.of("A list has at most {0} values", MAX);
        long weight = 1;
        int depth = 1;
        for (Object value : values) {
            weight += Values.weight(value);
            if (value instanceof ScriptList list) depth = Math.max(depth, list.depth + 1);
        }
        if (weight > Values.MAX_WEIGHT) throw ScriptException.of("This list is too large");
        if (depth > MAX_DEPTH) throw ScriptException.of("Too many lists inside of lists");
        this.values = values;
        this.weight = (int) weight;
        this.depth = depth;
    }

    public static ScriptList of(List<?> values) {
        return new ScriptList(values.toArray());
    }

    static ScriptList own(Object[] values) {
        return new ScriptList(values);
    }

    public int size() {
        return values.length;
    }

    /** {@code index} begins at 0 here, and at 1 in a script. */
    public Object get(int index) {
        return values[index];
    }

    ScriptList with(int index, Object value) {
        Object[] next = values.clone();
        next[index] = value;
        return new ScriptList(next);
    }

    ScriptList without(int index) {
        Object[] next = new Object[values.length - 1];
        System.arraycopy(values, 0, next, 0, index);
        System.arraycopy(values, index + 1, next, index, next.length - index);
        return new ScriptList(next);
    }

    ScriptList and(ScriptList other) {
        if (values.length + other.values.length > MAX) throw ScriptException.of("A list has at most {0} values", MAX);
        Object[] next = Arrays.copyOf(values, values.length + other.values.length);
        System.arraycopy(other.values, 0, next, values.length, other.values.length);
        return new ScriptList(next);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ScriptList list && Arrays.equals(values, list.values);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(values);
    }
}
