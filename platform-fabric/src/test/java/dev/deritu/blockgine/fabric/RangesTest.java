package dev.deritu.blockgine.fabric;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class RangesTest {
    @Test
    void nothingIsGivenTwiceAndAllOfItComesBack() {
        Random random = new Random(7);
        Ranges ranges = new Ranges(1 << 16);
        boolean[] used = new boolean[1 << 16];
        List<long[]> taken = new ArrayList<>();
        int refused = 0;
        for (int i = 0; i < 20000; i++) {
            if (random.nextInt(5) < 3) {
                long size = 1 + random.nextInt(3000), at = ranges.take(size);
                if (at < 0) {
                    refused++;
                    continue;
                }
                for (int k = (int) at; k < at + size; k++) {
                    assertFalse(used[k]);
                    used[k] = true;
                }
                taken.add(new long[] {at, size});
            } else if (!taken.isEmpty()) {
                long[] old = taken.remove(random.nextInt(taken.size()));
                for (int k = (int) old[0]; k < old[0] + old[1]; k++) used[k] = false;
                ranges.give(old[0], old[1]);
            }
        }
        assertTrue(refused > 0);
        assertFalse(ranges.empty());
        for (long[] old : taken) ranges.give(old[0], old[1]);
        assertTrue(ranges.empty());
        assertEquals(0, ranges.take(1 << 16));
        assertEquals(-1, ranges.take(1));
    }

    @Test
    void whatIsFreeCannotBeGivenBack() {
        Ranges ranges = new Ranges(100);
        assertEquals(0, ranges.take(40));
        ranges.give(0, 40);
        assertThrows(IllegalStateException.class, () -> ranges.give(0, 40));
        assertThrows(IllegalStateException.class, () -> ranges.give(90, 20));
    }
}
