package dev.deritu.blockgine.core;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class FrameTimesTest {
    @Test
    void theSlowOnesAreFound() {
        FrameTimes times = new FrameTimes();
        assertEquals(0, times.under(0.99));
        for (int i = 0; i < 989; i++) times.add(0.0162f);
        for (int i = 0; i < 10; i++) times.add(0.0402f);
        times.add(0.4f);
        times.add(0);
        times.add(-1);
        times.add(Float.NaN);
        assertEquals(1000, times.count());
        assertEquals(16.5f, times.under(0.5));
        assertEquals(40.5f, times.under(0.99));
        assertEquals(400, times.under(1), 0.01f);
        assertEquals(400, times.worst(), 0.01f);
        assertEquals(11, times.over(34));
        assertEquals(1, times.over(100));
        assertEquals(1, times.over(250));
        assertEquals(989 * 0.0162 + 0.402 + 0.4, times.seconds(), 0.001);
    }
}
