package dev.deritu.crystaldepths;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * An attack of a boss besides its blow. Each one shows where it will hit for {@link #warning} seconds: who is there sees it on the floor, and
 * its name is the animation of the boss meanwhile, so the clients and the bot know it without any other message.
 */
enum Move {
    /** A circle around it. */
    SLAM(1, 1.3f, 0, 4.5f, 0, 0),
    /** A line that no wall stops. */
    SONIC(1.1f, 1.3f, 3, 13, 15, 1.8f),
    /** A line that follows its victim until a moment before, and that columns stop. */
    BEAM(1.5f, 1.2f, 3, 14, 16, 1.2f),
    /** It runs along a line, and what it ends against leaves it stunned. */
    CHARGE(0.9f, 1.2f, 4, 13, 12, 2.4f),
    /** They come out of the floor one after another, or all around when somebody is close. */
    FANGS(0.8f, 0.8f, 0, 12, 0, 0),
    /** Several shots at once. */
    VOLLEY(0.7f, 0.6f, 3, 14, 0, 0),
    /** Clouds where the players are, which stay for a while. */
    BREATH(0.8f, 0.5f, 2, 13, 0, 0),
    /** Nobody sees far for some seconds. It hurts nobody. */
    DARKNESS(0.8f, 0, 0, 16, 0, 0),
    // From here on only the enemies of a game have them, see GameFoe: a list of moves with one of these names says what it always said.
    /** The usual one, from close. */
    BLOW(0.6f, 1, 0, 1.8f, 0, 0),
    /** One at whoever it goes for. */
    SHOT(0.6f, 1, 0, 10, 0, 0),
    /** Many at once, all around. */
    RING(1, 0.6f, 0, 10, 0, 0),
    /** It jumps to where somebody was when it began, and hits all around there. */
    LEAP(0.9f, 1.2f, 3, 10, 0, 0),
    /** Circles on the floor under the players and next to them. */
    CIRCLES(1, 1, 0, 12, 0, 0),
    /** Others come to help it. */
    SUMMON(1.2f, 0, 0, 30, 0, 0),
    /** Health for itself and for those near it. */
    HEAL(1, 0, 0, 30, 0, 0),
    /** The same with something that stops most of each wound for a while. */
    SHIELD(0.8f, 0, 0, 30, 0, 0);

    /** Seconds before the blow in which a line stays where it is. */
    static final float AIMED = 0.5f;
    static final float CHARGE_SPEED = 15, DARK_SECONDS = 7;

    final float warning, damage;
    /** From how far it is used. */
    final float near, far;
    /** Of a line, or 0. */
    final float length, width;
    final String animation = name().toLowerCase(Locale.ROOT);

    Move(float warning, float damage, float near, float far, float length, float width) {
        this.warning = warning;
        this.damage = damage;
        this.near = near;
        this.far = far;
        this.length = length;
        this.width = width;
    }

    private static final Move[] ALL = values();
    /** How many of them any enemy with a list of moves may have. */
    private static final int LISTED = BLOW.ordinal();
    /** The seconds of a leap in the air. */
    static final float FLIGHT = 0.6f;
    static final List<String> IDS = java.util.Arrays.stream(ALL).map(move -> move.animation).toList();

    /** Null when it is the name of something else. */
    static Move of(String animation) {
        for (Move move : ALL) if (move.animation.equals(animation)) return move;
        return null;
    }

    /** Those of a list with commas. What is not one is left out. */
    static List<Move> list(String names) {
        List<Move> moves = new ArrayList<>();
        for (String name : names.toLowerCase(Locale.ROOT).split(",")) {
            Move move = of(name.strip());
            if (move != null && move.ordinal() < LISTED && !moves.contains(move)) moves.add(move);
        }
        return moves;
    }

    boolean line() {
        return length > 0;
    }

    /** Whether something solid in between is in its way. */
    boolean blocked() {
        return this == BEAM || this == CHARGE || this == VOLLEY || this == BLOW || this == SHOT || this == LEAP;
    }

    /** Whether it still turns to its victim, so many seconds before the blow. */
    boolean follows(float left) {
        return this == VOLLEY || this == BLOW || this == SHOT || (this == BEAM || this == CHARGE) && left > AIMED;
    }

    /** Whether it takes health from the players. */
    boolean hurts() {
        return damage > 0;
    }

    /** Whether it has to be next to somebody. */
    boolean close() {
        return this == BLOW || this == SLAM;
    }

    /** Whether it is for those on its side, wherever the players are. */
    boolean helps() {
        return this == SUMMON || this == HEAL || this == SHIELD;
    }

    /** Whether a line from a place, towards {@code yaw}, touches somebody at {@code dx, dz} from there who is so wide. */
    boolean touches(float yaw, float dx, float dz, float reach, float wide) {
        float sin = (float) Math.sin(yaw), cos = (float) Math.cos(yaw), along = dx * sin + dz * cos, side = Math.abs(dx * cos - dz * sin);
        return along > 0 && along < reach + wide / 2 && side < width / 2 + wide / 2;
    }
}
