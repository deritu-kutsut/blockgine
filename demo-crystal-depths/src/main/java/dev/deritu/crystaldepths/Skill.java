package dev.deritu.crystaldepths;

/**
 * What a hero has on one of its two buttons: an {@link Ability} of always, or a {@link GameAbility} that a game made. {@link PlayerMotion}, the screens and
 * the bots only ask here. Its cost is paid in {@link PlayerMotion.Skills} and nowhere else.
 */
interface Skill {
    /** How it travels in the stats: from 1 those of always, and from {@link OwnAbilities#FIRST} those of a game. */
    int number();

    /** What a {@link HeroKind} calls it. */
    String id();

    String title();

    String text();

    /** The item that stands for it. */
    String item();

    /** Of mana, and the seconds until it can be done again. */
    float cost();

    float rest();

    /** Seconds before it happens, in which the hero walks slowly and does nothing else. */
    default float prepare() {
        return 0;
    }

    /** Metres per second and seconds of those that take the hero somewhere, or 0. */
    float speed();

    float seconds();

    /** Metres to appear ahead, or 0. */
    default float blink() {
        return 0;
    }

    /** Metres to jump up on the way, or 0. */
    default float height() {
        return 0;
    }

    /** Whether it goes away from the pointer, and whether nothing can hurt on the way. */
    default boolean back() {
        return false;
    }

    default boolean safe() {
        return false;
    }

    /** Whether it takes the hero somewhere. Those begin in {@link PlayerMotion}, as a dodge does. */
    default boolean moves() {
        return speed() > 0 || blink() > 0;
    }
}
