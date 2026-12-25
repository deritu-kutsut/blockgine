package dev.deritu.crystaldepths;

import java.util.List;
import java.util.Locale;

/**
 * What a potion or an arrow of Minecraft has inside, with its names. Only those that do something in these rules, and with the times of
 * a dungeon, where a room lasts less than a minute. The order is part of the number of an item, see {@link Ware}: a new one goes at the end.
 */
enum Brew {
    HEALING(50), STRONG_HEALING(90), HARMING(-40), STRONG_HARMING(-70),
    REGENERATION(Status.REGENERATION, 1, 25), LONG_REGENERATION(Status.REGENERATION, 1, 50), STRONG_REGENERATION(Status.REGENERATION, 2, 15),
    SWIFTNESS(Status.SPEED, 1, 45), LONG_SWIFTNESS(Status.SPEED, 1, 90), STRONG_SWIFTNESS(Status.SPEED, 2, 30),
    STRENGTH(Status.STRENGTH, 1, 45), LONG_STRENGTH(Status.STRENGTH, 1, 90), STRONG_STRENGTH(Status.STRENGTH, 2, 30),
    FIRE_RESISTANCE(Status.FIRE_RESISTANCE, 1, 60), LONG_FIRE_RESISTANCE(Status.FIRE_RESISTANCE, 1, 120),
    TURTLE_MASTER(new Dose(Status.SLOWNESS, 4, 15), new Dose(Status.RESISTANCE, 3, 15)), STRONG_TURTLE_MASTER(new Dose(Status.SLOWNESS, 5, 15), new Dose(Status.RESISTANCE, 4, 15)),
    POISON(Status.POISON, 1, 16), LONG_POISON(Status.POISON, 1, 32), STRONG_POISON(Status.POISON, 2, 10),
    SLOWNESS(Status.SLOWNESS, 1, 20), LONG_SLOWNESS(Status.SLOWNESS, 1, 40), STRONG_SLOWNESS(Status.SLOWNESS, 4, 10),
    WEAKNESS(Status.WEAKNESS, 1, 25), LONG_WEAKNESS(Status.WEAKNESS, 1, 50);

    record Dose(Status status, int level, float seconds) {}

    /** The ones for drinking, for throwing and for an arrow. */
    static final List<Brew> DRUNK = List.of(HEALING, STRONG_HEALING, REGENERATION, LONG_REGENERATION, STRONG_REGENERATION, SWIFTNESS, LONG_SWIFTNESS, STRONG_SWIFTNESS, STRENGTH, LONG_STRENGTH,
            STRONG_STRENGTH, FIRE_RESISTANCE, LONG_FIRE_RESISTANCE, TURTLE_MASTER, STRONG_TURTLE_MASTER),
            THROWN = List.of(HEALING, STRONG_HEALING, REGENERATION, SWIFTNESS, STRENGTH, HARMING, STRONG_HARMING, POISON, STRONG_POISON, SLOWNESS, STRONG_SLOWNESS, WEAKNESS),
            SHOT = List.of(HARMING, STRONG_HARMING, POISON, LONG_POISON, STRONG_POISON, SLOWNESS, LONG_SLOWNESS, STRONG_SLOWNESS, WEAKNESS, LONG_WEAKNESS);

    /** Health that it gives at once, or takes when it is less than 0. */
    final float health;
    final List<Dose> doses;
    final String id = name().toLowerCase(Locale.ROOT);
    /** Minecraft calls the long and the strong ones the same. */
    final String kind = id.replaceFirst("^(long|strong)_", "");

    Brew(float health) {
        this.health = health;
        doses = List.of();
    }

    Brew(Status status, int level, float seconds) {
        this(new Dose(status, level, seconds));
    }

    Brew(Dose... doses) {
        health = 0;
        this.doses = List.of(doses);
    }

    /** Null when there is none. */
    static Brew of(String id) {
        for (Brew brew : values()) if (brew.id.equals(id)) return brew;
        return null;
    }

    static boolean fits(Goods goods) {
        return switch (goods.name()) {
            case "potion", "splash_potion", "lingering_potion", "tipped_arrow" -> true;
            default -> false;
        };
    }

    /** For enemies, and not for the players. */
    boolean harmful() {
        return health < 0 || !doses.isEmpty() && doses.stream().allMatch(dose -> dose.status.harmful);
    }

    /** Coins over those of the same thing with nothing inside. */
    int worth() {
        return this == HEALING ? 0 : id.equals(kind) ? 2 : 5;
    }

    int color() {
        return 0xFF000000 | (health > 0 ? Status.HEALTH : health < 0 ? Status.DAMAGE : doses.getLast().status.color);
    }
}
