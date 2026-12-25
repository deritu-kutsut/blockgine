package dev.deritu.crystaldepths;

import dev.deritu.blockgine.physics.Body;
import java.util.List;
import java.util.Locale;

/**
 * What a kind of enemy can do besides walking: how high it jumps, from how high it drops, what it climbs and what it does in water. {@link Ways} looks for
 * its way with these numbers, and {@link Strides} takes it there with the same ones. Null is an enemy that moves as they all did before there was this.
 */
record Gait(float width, float height, float speed, float jump, float drop, Climbs climbs, Water water) {
    enum Climbs { LADDERS, WALLS, NEVER }

    /** {@code FLOATS} and {@code SWIMS} both cross it, but only the second one dives after somebody, and as fast as it walks. */
    enum Water { FLOATS, SWIMS, SINKS, AVOIDS }

    /** What {@link Foe#climbs} and {@link Foe#water} may say. The first one is how it always was. */
    static final List<String> CLIMBS = List.of("Ladders", "Walls", "Never"), WATERS = List.of("Floats", "Swims", "Sinks", "Avoids");
    /** Metres. */
    static final float MOST_JUMP = 4, MOST_DROP = 12;
    /** The slowest and the fastest through the air, in metres in each second: whoever walks slowly takes a run. */
    private static final float SLOWEST = 4, FASTEST = 8;
    /** How much of the height of one that sinks a liquid would have to hold. */
    private static final float HEAVY = 1.5f;

    /** What {@link #jump} and the others say in words, or the first word for any other. */
    static String word(List<String> words, String said) {
        for (String word : words) if (word.equalsIgnoreCase(Foe.text(said).strip())) return word;
        return words.getFirst();
    }

    /** Of a {@link Foe#checked} one. Null when nothing of this was asked for, or when it stays where it is. */
    static Gait of(Foe foe) {
        return foe == null ? null : of(foe.width, foe.height, foe.speed, foe.jump, foe.drop, foe.climbs, foe.water);
    }

    /** Of an own one, before it is known how large its model is. */
    static Gait of(GameFoe foe) {
        return of(foe.width > 0 ? foe.width : 0.8f, foe.height > 0 ? foe.height : 1.8f, foe.speed, foe.jump, foe.drop, foe.climbs, foe.water);
    }

    static Gait of(float width, float height, float speed, float jump, float drop, String climbs, String water) {
        Climbs up = Climbs.valueOf(word(CLIMBS, climbs).toUpperCase(Locale.ROOT));
        Water in = Water.valueOf(word(WATERS, water).toUpperCase(Locale.ROOT));
        if (speed <= 0 || jump <= 0 && drop <= 0 && up == Climbs.LADDERS && in == Water.FLOATS) return null;
        // Whole numbers, so that those that hardly differ share their ways.
        return new Gait(width, height, Math.round(Math.clamp(speed, SLOWEST, FASTEST)), jump, drop, up, in);
    }

    /** How fast a jump begins. */
    float up(float metres) {
        return PlayerMotion.jump(metres);
    }

    /** What the physics have to know of a body that moves like this. */
    void give(Body body) {
        body.climbs = true;
        body.ladders = climbs != Climbs.NEVER;
        body.draught = water == Water.SINKS ? HEAVY : 0.5f;
        body.careful = true;
    }
}
