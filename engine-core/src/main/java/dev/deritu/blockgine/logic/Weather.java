package dev.deritu.blockgine.logic;

import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** What falls from the {@link Sky}. The numbers go from 0 to 1: how much rain, snow and lightning there is, and how much of the sun is covered. */
public enum Weather {
    CLEAR(0, 0, 0, 0), RAIN(1, 0, 0, 0.75f), STORM(1, 0, 1, 1), SNOW(0, 1, 0, 0.7f);

    /** As levels and scripts write them. */
    public static final List<String> NAMES = Stream.of(values()).map(Weather::word).toList();

    final float rain, snow, storm, cover;

    Weather(float rain, float snow, float storm, float cover) {
        this.rain = rain;
        this.snow = snow;
        this.storm = storm;
        this.cover = cover;
    }

    public String word() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Null when there is no such weather. */
    public static Weather of(String word) {
        for (Weather each : values()) if (word != null && each.word().equalsIgnoreCase(word.strip())) return each;
        return null;
    }
}
