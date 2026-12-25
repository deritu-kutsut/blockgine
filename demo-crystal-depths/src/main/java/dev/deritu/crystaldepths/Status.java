package dev.deritu.crystaldepths;

import java.util.Locale;

/** What lasts for a while on a hero or an enemy. All but fire are effects of Minecraft, with its names, its pictures and its colours. */
enum Status {
    SPEED(0x33EBFF, false), SLOWNESS(0x8BAFE0, true), STRENGTH(0xFFC700, false), WEAKNESS(0x484D48, true), REGENERATION(0xCD5CAB, false), POISON(0x87A363, true), WITHER(0x736156, true),
    HUNGER(0x587653, true), FREEZING(0x9EEEEE, true), FIRE_RESISTANCE(0xFF9900, false), RESISTANCE(0x9146F0, false), FIRE(0xFF9900, true);

    /** Those of Instant Health and Instant Damage, which do not last. */
    static final int HEALTH = 0xF82423, DAMAGE = 0xA9656A;
    /** What a level counts in {@link #stat}. */
    static final int LEVEL = 10_000;

    final int color;
    final boolean harmful;
    final String id = name().toLowerCase(Locale.ROOT);
    /** In the numbers that each player gets: its level times {@link #LEVEL} and the seconds left. */
    final String stat = "status " + id;

    Status(int color, boolean harmful) {
        this.color = 0xFF000000 | color;
        this.harmful = harmful;
    }

    /** Null when there is none. */
    static Status of(String id) {
        for (Status status : values()) if (status.id.equals(id)) return status;
        return null;
    }

    /** The name of its picture. Fire has none among the effects. */
    String picture() {
        return this == FIRE ? ItemTexts.icon(Goods.of("fire_charge")) : "gui:mob_effect/" + id;
    }
}
