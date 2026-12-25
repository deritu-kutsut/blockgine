package dev.deritu.crystaldepths;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * How hard the enemies are. {@link #NORMAL} changes nothing of what a game says. What a level does by itself, such as its spikes, its lava and its
 * holes, is the same in all of them.
 */
public enum Difficulty {
    EASY("easy", "Easy", 0.8f, 0.6f, 1.3f, 1.5f, 1.5f, 0.45f),
    NORMAL("normal", "Normal", 1, 1, 1, 1, 1, 0.6f),
    HARD("hard", "Hard", 1.25f, 1.45f, 0.8f, 0.6f, 0.75f, 0.7f);

    private static final Difficulty[] ALL = values();
    /** What {@link Goal#difficulty} may say. Nothing leaves the choice to the players. */
    static final List<String> LIMITS = List.of("easy", "normal", "hard", "easy or normal", "normal or hard");
    /** The part of the health that each player more gives to an enemy, at most. */
    static final float MOST_COMPANY = 0.7f;

    /** As saves and levels say it. */
    final String id;
    /** What the players read, before its translation. */
    final String title;
    /** Next to normal: the health of the enemies, how much they hurt, how long they warn, how often there is a potion and how much it heals. */
    final float health, damage, warning, potions, heals;
    /** The part of its health that an enemy has more for each player after the first. */
    final float company;

    Difficulty(String id, String title, float health, float damage, float warning, float potions, float heals, float company) {
        this.id = id;
        this.title = title;
        this.health = health;
        this.damage = damage;
        this.warning = warning;
        this.potions = potions;
        this.heals = heals;
        this.company = company;
    }

    /** Normal for what is none of them, as in the saves from before there were any. */
    static Difficulty of(String id) {
        for (Difficulty one : ALL) if (one.id.equals(id)) return one;
        return NORMAL;
    }

    /** What the server says of its match. It says nothing of a normal one. */
    static Difficulty of(Map<String, Float> stats) {
        return at(stats, "difficulty");
    }

    /** The easiest one of this level until now, to which its time belongs. */
    static Difficulty ofRecord(Map<String, Float> stats) {
        return at(stats, "record");
    }

    private static Difficulty at(Map<String, Float> stats, String name) {
        float value = stats.getOrDefault(name, 0f);
        return value < 0 ? EASY : value > 0 ? HARD : NORMAL;
    }

    float stat() {
        return ordinal() - NORMAL.ordinal();
    }

    Difficulty easier(Difficulty other) {
        return ordinal() < other.ordinal() ? this : other;
    }

    /** Those that a level lets the players choose, the easiest first. */
    static List<Difficulty> allowed(Goal goal) {
        String limit = goal == null || goal.difficulty == null ? "" : goal.difficulty.strip();
        List<Difficulty> some = LIMITS.contains(limit) ? Arrays.stream(ALL).filter(one -> List.of(limit.split(" or ")).contains(one.id)).toList() : List.of();
        return some.isEmpty() ? List.of(ALL) : some;
    }

    /** This one, or the closest that is allowed. */
    Difficulty within(List<Difficulty> allowed) {
        return ALL[Math.clamp(ordinal(), allowed.getFirst().ordinal(), allowed.getLast().ordinal())];
    }

    /** The one that a button goes to. */
    Difficulty next(List<Difficulty> allowed) {
        return allowed.get((allowed.indexOf(within(allowed)) + 1) % allowed.size());
    }

    /** The one under this one, or null without any. */
    Difficulty lower(List<Difficulty> allowed) {
        int at = allowed.indexOf(this);
        return at < 1 ? null : allowed.get(at - 1);
    }
}
