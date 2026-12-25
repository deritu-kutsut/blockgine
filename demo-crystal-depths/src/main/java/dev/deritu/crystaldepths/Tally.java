package dev.deritu.crystaldepths;

/** What {@link Records} counts of a player. The files have these names, so they do not change. */
enum Tally {
    SECONDS, MATCHES, CLEARED, KILLS, BOSSES, DEALT, TAKEN, BLOCKED, TOTEMS, DEATHS, FOUND, TREASURES, SOLD, DEALS, ENCHANTED, OFFERINGS, COINS(true),
    /** Only for the advancements: clean and fast depths, bosses that never hurt the player, enemies from far away and at once, and what was worn or felt. */
    CLEAN, FAST, DAILY, SHARED, UNTOUCHED, FAR, CROWD(true), DRESSED, NETHERITE, SHINING, MIXED(true), FRIENDS(true), OWN,
    /** The highest level of a hero in one run. */
    LEVEL(true);

    /** The most at a time, and not all together. */
    final boolean most;

    Tally() {
        this(false);
    }

    Tally(boolean most) {
        this.most = most;
    }
}
