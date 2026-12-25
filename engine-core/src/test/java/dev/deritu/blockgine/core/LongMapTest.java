package dev.deritu.blockgine.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class LongMapTest {
    @Test
    void itSaysTheSameAsTheOneOfJava() {
        Random random = new Random(3);
        LongMap<Integer> ours = new LongMap<>();
        Map<Long, Integer> java = new HashMap<>();
        assertTrue(ours.isEmpty());
        for (int i = 0; i < 20000; i++) {
            long key = LongMap.key(random.nextInt(200) - 100, random.nextInt(200) - 100);
            ours.put(key, i);
            java.put(key, i);
        }
        assertEquals(java.size(), ours.size());
        for (int x = -110; x < 110; x++) for (int z = -110; z < 110; z++) assertEquals(java.get(LongMap.key(x, z)), ours.get(LongMap.key(x, z)));
        assertNotEquals(LongMap.key(-1, 0), LongMap.key(0, -1));
        assertThrows(NullPointerException.class, () -> ours.put(1, null));
    }
}
