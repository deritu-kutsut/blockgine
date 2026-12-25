package dev.deritu.blockgine.fabric;

import java.util.Map;
import java.util.TreeMap;

/** Which stretches of a large piece of memory are free. */
final class Ranges {
    private final long size;
    /** The size of each free stretch, by where it begins. Two of them never touch. */
    private final TreeMap<Long, Long> free = new TreeMap<>();

    Ranges(long size) {
        this.size = size;
        free.put(0L, size);
    }

    /** Where there is room for so many bytes, or -1. */
    long take(long bytes) {
        if (bytes < 1) throw new IllegalArgumentException("Nothing to keep: " + bytes);
        for (Map.Entry<Long, Long> stretch : free.entrySet()) {
            long at = stretch.getKey(), room = stretch.getValue();
            if (room < bytes) continue;
            free.remove(at);
            if (room > bytes) free.put(at + bytes, room - bytes);
            return at;
        }
        return -1;
    }

    /** Gives back what {@link #take} gave. */
    void give(long at, long bytes) {
        Map.Entry<Long, Long> before = free.floorEntry(at), after = free.ceilingEntry(at);
        if (at < 0 || bytes < 1 || at + bytes > size || before != null && before.getKey() + before.getValue() > at || after != null && at + bytes > after.getKey()) {
            throw new IllegalStateException("It was already free: " + at + " and " + bytes + " more");
        }
        if (after != null && at + bytes == after.getKey()) bytes += free.remove(after.getKey());
        if (before != null && before.getKey() + before.getValue() == at) free.put(before.getKey(), before.getValue() + bytes);
        else free.put(at, bytes);
    }

    /** Whether all of it is free. */
    boolean empty() {
        Long all = free.get(0L);
        return all != null && all == size;
    }
}
