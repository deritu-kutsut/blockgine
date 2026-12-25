package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.net.EntityState;
import java.util.Random;
import java.util.function.Consumer;

/**
 * The hour and the weather of a match. The server has the one that counts, and tells it to all as one more {@link EntityState}, so that
 * whoever joins late sees the same: x is the hour since the first midnight, y the rain, z the snow, the speed how much is covered, and the health the storm.
 */
public final class SkyClock {
    public static final String TYPE = "sky";
    public static final int ID = 2990;
    /** The moon has eight faces, one for each day, and after this many hours everything is as at the start. */
    public static final int AROUND = 24 * 8 * 100;
    /** Seconds between two bolts of a storm. */
    private static final float LEAST = 5, MOST = 14;

    private final Sky sky;
    private final Random random;
    private double hour;
    /** Hours that a change still has to go, and the seconds that it has for them. */
    private double ahead;
    private float aheadSeconds;
    private Weather weather;
    private float rain, snow, storm, cover;
    /** Seconds that the change of the weather still has. */
    private float softly;
    private float bolt;

    SkyClock(Sky sky, long seed) {
        this.sky = sky;
        random = new Random(seed);
        hour = around(sky.hour);
        weather = sky.falls();
        rain = weather.rain;
        snow = weather.snow;
        storm = weather.storm;
        cover = weather.cover;
        bolt = LEAST;
    }

    private static double around(double hour) {
        return Double.isFinite(hour) ? (hour % AROUND + AROUND) % AROUND : Sky.DAWN;
    }

    /** From 0 to 24. */
    public float hour() {
        return (float) (hour % 24);
    }

    public Weather weather() {
        return weather;
    }

    /** Goes on to that hour, which is tomorrow when it is past. */
    void hour(float to, float seconds) {
        ahead = ((to - hour) % 24 + 24) % 24;
        // As good as there. Another day for less than a second of it would surprise.
        if (ahead < 0.001 || ahead > 23.999) ahead = 0;
        aheadSeconds = Math.max(0, seconds);
    }

    void weather(Weather to, float seconds) {
        weather = to;
        softly = Math.max(0, seconds);
    }

    void change(SkyChange change) {
        float seconds = Math.clamp(change.seconds, 0, SkyChange.LONGEST);
        if (Weather.of(change.weather) instanceof Weather to) weather(to, seconds);
        if (change.toHour >= 0) hour(Math.min(24, change.toHour), seconds);
    }

    /** {@code goesOn} is false while the match waits: then only what somebody asked for changes. {@code strike} is told when lightning falls. */
    void tick(float seconds, boolean goesOn, Consumer<String> send, Runnable strike) {
        double before = hour;
        if (ahead > 0) {
            double step = aheadSeconds <= seconds ? ahead : ahead * seconds / aheadSeconds;
            ahead -= step;
            aheadSeconds -= seconds;
            hour += step;
        } else if (goesOn && sky.dayMinutes > 0) {
            // A day in less than a second would only flicker.
            hour += seconds * 24.0 / Math.max(1, sky.dayMinutes * 60);
        }
        if (hour != before) {
            if (passed(before, hour, Sky.DAWN)) send.accept(sky.dawn);
            if (passed(before, hour, Sky.DUSK)) send.accept(sky.dusk);
            hour = around(hour);
        }
        float share = softly <= seconds ? 1 : seconds / softly;
        softly = Math.max(0, softly - seconds);
        rain += (weather.rain - rain) * share;
        snow += (weather.snow - snow) * share;
        storm += (weather.storm - storm) * share;
        cover += (weather.cover - cover) * share;
        if (!goesOn || storm < 0.5f || (bolt -= seconds) > 0) return;
        bolt = LEAST + random.nextFloat() * (MOST - LEAST);
        strike.run();
    }

    private static boolean passed(double from, double to, float at) {
        return Math.floor((from - at) / 24) < Math.floor((to - at) / 24);
    }

    int pick(int of) {
        return random.nextInt(of);
    }

    /** Where a bolt falls next to somebody: not on them, and not so far that nobody sees it. */
    float[] near(float x, float z) {
        double way = random.nextDouble() * 2 * Math.PI, far = 12 + random.nextDouble() * 24;
        return new float[] {x + (float) (Math.cos(way) * far), z + (float) (Math.sin(way) * far)};
    }

    EntityState state() {
        // In steps that nobody sees, so that a slow day does not send news in every tick.
        return new EntityState(ID, TYPE, Math.round(hour * 256) / 256f, rain, snow, 0, cover, weather.word(), 0, storm);
    }

    /** How it is half way, as plain data. */
    public record State(double hour, double ahead, float aheadSeconds, String weather, float rain, float snow, float storm, float cover, float softly) {}

    State save() {
        return new State(hour, ahead, aheadSeconds, weather.word(), rain, snow, storm, cover, softly);
    }

    void restore(State was) {
        if (!Double.isFinite(was.hour)) return;
        hour = around(was.hour);
        ahead = Double.isFinite(was.ahead) ? Math.clamp(was.ahead, 0, 24) : 0;
        aheadSeconds = limit(was.aheadSeconds, SkyChange.LONGEST);
        Weather known = Weather.of(was.weather);
        if (known != null) weather = known;
        rain = limit(was.rain, 1);
        snow = limit(was.snow, 1);
        storm = limit(was.storm, 1);
        cover = limit(was.cover, 1);
        softly = limit(was.softly, SkyChange.LONGEST);
    }

    private static float limit(float value, float most) {
        return Float.isNaN(value) ? 0 : Math.clamp(value, 0, most);
    }
}
