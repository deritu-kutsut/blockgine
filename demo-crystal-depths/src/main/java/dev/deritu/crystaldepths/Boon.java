package dev.deritu.crystaldepths;

import java.util.Locale;

/** What a hero can get better at with experience, see {@link Growth}. The saves have their {@link #id}s, and what {@link #each} means is in {@link CrystalDepthsGame}. */
enum Boon {
    VITALITY("Vitality", "+{0} health", "golden_apple", 10),
    SWIFTNESS("Swiftness", "Walks {0}% faster", "sugar", 4),
    RESERVE("Reserve", "+{0} mana", "lapis_lazuli", 15),
    CLARITY("Clarity", "+{0} mana each second", "amethyst_shard", 2),
    STRONG_ARM("Strong arm", "Blows hurt {0}% more", "iron_sword", 7),
    STEADY_HAND("Steady hand", "Arrows and what is thrown hurt {0}% more", "arrow", 10),
    MASTERY("Mastery", "Abilities hurt {0}% more", "enchanted_book", 12),
    HASTE("Quick recovery", "Abilities rest {0}% less", "clock", 10),
    THICK_SKIN("Thick skin", "Wounds take {0}% less", "leather", 4),
    DRAIN("Life drain", "+{0} health for each enemy that you defeat", "ghast_tear", 3);

    /** How many times each one can be chosen. */
    static final int MOST = 3;

    final String id = name().toLowerCase(Locale.ROOT), title, text, item;
    /** What each time adds. */
    final int each;

    Boon(String title, String text, String item, int each) {
        this.title = title;
        this.text = text;
        this.item = item;
        this.each = each;
    }
}
