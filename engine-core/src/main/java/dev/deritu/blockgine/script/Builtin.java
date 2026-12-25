package dev.deritu.blockgine.script;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** What a script can call without writing it. The first ones only count and join, and the others need the level. */
public enum Builtin {
    LENGTH(1, 1), ROUND(1, 2), FLOOR(1, 1), CEIL(1, 1), ABS(1, 1), SQRT(1, 1), SIN(1, 1), COS(1, 1), MIN(1, 8), MAX(1, 8), RANDOM(0, 2), PICK(1, 1), TEXT(1, 1),
    NUMBER(1, 1), CONTAINS(2, 2), REMOVE(2, 2), TIME(0, 0),
    SHOW(1, 2), SOUND(1, 2), PARTICLES(2, 3), SPAWN(2, 2), DROP(2, 3), GIVE(2, 3), HEAL(2, 2), HURT(2, 2), MOVE(4, 5), TURN(2, 3), POSITION(1, 1), DISTANCE(2, 2),
    HEALTH(1, 1), ALIVE(1, 1), PLAYERS(0, 1), ENEMIES(0, 1), CUTSCENE(1, 1),
    TALK(2, 2), TASK(1, 1), STARTTASK(1, 1), NEXTTASK(1, 1), ENDTASK(1, 1), HAS(2, 3), TAKE(2, 3),
    HOUR(0, 0), SETHOUR(1, 2), WEATHER(0, 0), SETWEATHER(1, 2),
    TEAM(1, 1), POINTS(1, 1), SCORE(2, 2);

    private static final Map<String, Builtin> NAMES = new HashMap<>();

    static {
        for (Builtin each : values()) NAMES.put(each.word(), each);
    }

    public final int least, most;

    Builtin(int least, int most) {
        this.least = least;
        this.most = most;
    }

    public String word() {
        return name().toLowerCase(Locale.ROOT);
    }

    static Builtin of(String word) {
        return NAMES.get(word);
    }

    /** These came when there were already scripts, which may have something of their own with that name. Theirs counts. */
    boolean mayBeOwn() {
        return compareTo(TALK) >= 0;
    }

    boolean needsLevel() {
        return compareTo(TIME) > 0;
    }
}
