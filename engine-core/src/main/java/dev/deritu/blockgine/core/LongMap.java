package dev.deritu.blockgine.core;

/**
 * A map whose keys are numbers of 64 bits, for what is asked thousands of times in a tick. One of Java makes an object for each question and, with keys made
 * of two coordinates, puts many of them in the same place, where looking for one makes more objects. Nothing can be taken out of it.
 */
public final class LongMap<V> {
    private long[] keys = new long[64];
    private Object[] values = new Object[64];
    private int size;

    private static int place(long key, int length) {
        key *= 0x9E3779B97F4A7C15L;
        return (int) (key ^ key >>> 32) & length - 1;
    }

    /** Two coordinates as one key. */
    public static long key(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    /** Null when there is none. */
    @SuppressWarnings("unchecked")
    public V get(long key) {
        for (int at = place(key, keys.length); values[at] != null; at = at + 1 & keys.length - 1) if (keys[at] == key) return (V) values[at];
        return null;
    }

    /** {@code value} is never null. */
    public void put(long key, V value) {
        java.util.Objects.requireNonNull(value);
        int at = place(key, keys.length);
        while (values[at] != null && keys[at] != key) at = at + 1 & keys.length - 1;
        boolean fresh = values[at] == null;
        keys[at] = key;
        values[at] = value;
        if (fresh && ++size * 2 > keys.length) grow();
    }

    @SuppressWarnings("unchecked")
    private void grow() {
        long[] oldKeys = keys;
        Object[] oldValues = values;
        keys = new long[oldKeys.length * 2];
        values = new Object[keys.length];
        size = 0;
        for (int i = 0; i < oldKeys.length; i++) if (oldValues[i] != null) put(oldKeys[i], (V) oldValues[i]);
    }

    public int size() {
        return size;
    }

    public boolean isEmpty() {
        return size == 0;
    }
}
