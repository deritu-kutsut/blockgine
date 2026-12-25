package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.Slide;
import java.util.List;
import java.util.Map;

/** The sky of a level: its hour, its weather, its clouds and its wind. Without one a level has the light that it always had. */
public final class Sky extends Component implements SignalUser {
    /** When the sun comes up and goes down. */
    public static final float DAWN = 6, DUSK = 18;

    /** From 0, midnight, to 24. At 12 the sun is at its highest. */
    @Slide(from = 0, to = 24)
    public float hour = 12;
    /** Minutes that a whole day takes. With 0 the hour stays. */
    public float dayMinutes;
    /** One of {@link Weather#NAMES}. */
    public String weather = Weather.CLEAR.word();
    /** How strong the wind is, from 0 to 1. */
    @Slide(from = 0, to = 1)
    public float wind = 0.4f;
    public boolean clouds = true;
    /** The signals that go out when the sun comes up and when it goes down. */
    public String dawn = "", dusk = "";

    /** The one of a level, or null. */
    public static Sky of(Scene level) {
        List<Sky> all = level.all(Sky.class);
        return all.isEmpty() ? null : all.getFirst();
    }

    public Weather falls() {
        Weather known = Weather.of(weather);
        return known == null ? Weather.CLEAR : known;
    }

    @Override
    public List<String> sends() {
        return SignalUser.names(dawn, dusk);
    }

    @Override
    public void rename(Map<String, String> names) {
        dawn = SignalUser.renamed(dawn, names);
        dusk = SignalUser.renamed(dusk, names);
    }
}
