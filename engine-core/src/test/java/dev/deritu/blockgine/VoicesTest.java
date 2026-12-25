package dev.deritu.blockgine;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.audio.Voices;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class VoicesTest {
    private final Set<Integer> heard = new HashSet<>();
    private final Voices<Integer> voices = new Voices<>(5, heard::contains);

    private boolean play(int sound, String name, int alike) {
        if (!voices.room(name, alike)) return false;
        voices.add(name, sound);
        return heard.add(sound);
    }

    @Test
    void aFightIsNotANoise() {
        for (int i = 0; i < 3; i++) assertTrue(play(i, "hit", 3));
        assertFalse(play(3, "hit", 3), "there are three already");
        assertTrue(play(4, "cave", 1));
        assertFalse(play(5, "cave", 1), "a long one never goes over itself");
        assertTrue(play(6, "step", 3));
        assertFalse(play(7, "door", 3), "five in total");
        // Whatever ended leaves its place.
        heard.remove(1);
        assertTrue(play(8, "hit", 3));
        heard.clear();
        for (int i = 10; i < 15; i++) assertTrue(play(i, "sound " + i, 1));
    }

    @Test
    void allOfThemStop() {
        play(1, "hit", 3);
        play(2, "cave", 1);
        Set<Integer> stopped = new HashSet<>();
        voices.stop(stopped::add);
        assertEquals(Set.copyOf(List.of(1, 2)), stopped);
        voices.stop(sound -> fail("it had already stopped"));
        assertTrue(voices.room("cave", 1));
    }
}
