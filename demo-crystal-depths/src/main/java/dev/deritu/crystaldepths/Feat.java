package dev.deritu.crystaldepths;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * The advancements of the depths. Each one is reached when a number of {@link Records} gets to {@code needs}, so all of them follow from what the
 * server said. The file has their {@code id}s, which do not change.
 */
record Feat(String id, String after, Frame frame, String item, String title, String text, int needs, ToDoubleFunction<Records> has) {
    /** As in Minecraft: what the way leads to, what has to be looked for and what is hard. */
    enum Frame {
        TASK, GOAL, CHALLENGE;

        /** Those of a file or a server may be anything. */
        static Frame of(String name) {
            for (Frame frame : values()) if (frame.name().equalsIgnoreCase(name == null ? "" : name.strip())) return frame;
            return TASK;
        }

        /** The beginning of the name of its pictures. */
        String look() {
            return "gui:advancements/" + name().toLowerCase(java.util.Locale.ROOT) + "_frame_";
        }
    }

    /** A tree of its own. {@code background} is one of those of Minecraft. */
    record Page(String title, String background, String root) {}

    static final List<Page> PAGES = List.of(new Page("The depths", "stone", "down"), new Page("Battle", "nether", "swing"), new Page("Riches", "adventure", "bag"), new Page("Life below", "end", "taste"));
    static final List<Feat> ALL = new ArrayList<>();
    /** Seconds in which a depth is a fast one, and metres from which an enemy is far. */
    static final float FAST = 120, FAR = 10;
    private static final int KINDS = 20;

    static {
        feat("down", "", Frame.TASK, "amethyst_shard", "The Way Down", "Enter one of the depths", Tally.MATCHES, 1);
        feat("first", "down", Frame.TASK, "amethyst_cluster", "The First Crystal", "Clear a depth", Tally.CLEARED, 1);
        feat("third", "first", Frame.TASK, "lantern", "Losing the Daylight", "Clear depth 3", Records::deepest, 3);
        feat("eighth", "third", Frame.GOAL, "map", "Where Maps End", "Clear depth 8", Records::deepest, 8);
        feat("fifteenth", "eighth", Frame.CHALLENGE, "bedrock", "The Floor of Everything", "Clear depth 15", Records::deepest, 15);
        feat("themes", "third", Frame.CHALLENGE, "painting", "One of Each", "Clear a depth of every kind, from the caves to the city", Records::themes, Theme.values().length);
        feat("clean", "first", Frame.GOAL, "feather", "Still on Your Feet", "Clear a depth without anybody falling", Tally.CLEAN, 1);
        feat("fast", "clean", Frame.CHALLENGE, "clock", "No Time to Look Around", "Clear a depth in less than two minutes", Tally.FAST, 1);
        feat("daily", "first", Frame.GOAL, "sunflower", "The Same Stairs for All", "Clear a depth of the dungeon of the day", Tally.DAILY, 1);
        feat("heroes", "first", Frame.CHALLENGE, "armor_stand", "In Their Boots", "Clear a depth with every kind of hero", Records::heroKinds, HeroKind.ALL.size());
        feat("treasure", "down", Frame.TASK, "chest", "Worth the Detour", "Make a hidden treasure appear", Tally.TREASURES, 1);

        feat("swing", "", Frame.TASK, "iron_sword", "One Less", "Defeat an enemy", Tally.KILLS, 1);
        feat("hundred", "swing", Frame.GOAL, "bone_block", "Thinning Them Out", "Defeat 100 enemies", Tally.KILLS, 100);
        feat("thousand", "hundred", Frame.CHALLENGE, "wither_skeleton_skull", "The Dark Is Afraid of You", "Defeat 1000 enemies", Tally.KILLS, 1000);
        feat("kinds", "hundred", Frame.GOAL, "spyglass", "Field Notes", "Defeat 20 kinds of enemies", Records::kinds, KINDS);
        feat("crowd", "swing", Frame.GOAL, "iron_axe", "Three for One", "Defeat three enemies at the same time", Tally.CROWD, 3);
        feat("far", "swing", Frame.GOAL, "spectral_arrow", "It Never Saw You", "Defeat an enemy that is more than ten metres away", Tally.FAR, 1);
        feat("boss", "swing", Frame.TASK, "goat_horn", "Twice Your Size", "Defeat a boss", Tally.BOSSES, 1);
        feat("untouched", "boss", Frame.CHALLENGE, "diamond_chestplate", "Not a Scratch", "Defeat a boss without being hurt since it woke up", Tally.UNTOUCHED, 1);
        feat("level", "swing", Frame.GOAL, "experience_bottle", "Learning on the Way", "Reach level 10 in one run", Tally.LEVEL, 10);
        feat("block", "swing", Frame.TASK, "shield", "Good Wood", "Stop a blow with a shield", Tally.BLOCKED, 1);
        feat("totem", "block", Frame.GOAL, "totem_of_undying", "One More Try", "Let a totem save your life", Tally.TOTEMS, 1);

        feat("bag", "", Frame.TASK, "bundle", "Something in the Bag", "Pick up an item", Tally.FOUND, 1);
        feat("fifty", "bag", Frame.TASK, "bookshelf", "A Shelf Full", "Pick up 50 different items", records -> records.items().size(), 50);
        feat("cupboard", "fifty", Frame.GOAL, "chiseled_bookshelf", "The Whole Cupboard", "Pick up 300 different items", records -> records.items().size(), 300);
        feat("museum", "cupboard", Frame.CHALLENGE, "ender_chest", "Room for One More", "Pick up 1000 different items", records -> records.items().size(), 1000);
        feat("deal", "bag", Frame.TASK, "emerald", "A Fair Price", "Trade with a villager", Tally.DEALS, 1);
        feat("deals", "deal", Frame.GOAL, "bell", "They Know Your Name", "Trade 25 times", Tally.DEALS, 25);
        feat("coins", "deal", Frame.GOAL, "gold_block", "Heavy Pockets", "Have 1000 coins at once", Tally.COINS, 1000);
        feat("enchant", "bag", Frame.TASK, "enchanting_table", "Words on Steel", "Enchant an item at a table", Tally.ENCHANTED, 1);
        feat("shining", "enchant", Frame.CHALLENGE, "enchanted_book", "No Torch Needed", "Hold something enchanted, with all your armor enchanted too", Tally.SHINING, 1);
        feat("dressed", "bag", Frame.TASK, "iron_chestplate", "From Head to Toe", "Wear something in the four places of the armor", Tally.DRESSED, 1);
        feat("netherite", "dressed", Frame.CHALLENGE, "netherite_chestplate", "Darker Than the Walls", "Wear a whole armor of netherite", Tally.NETHERITE, 1);

        feat("taste", "", Frame.TASK, "potion", "A Strange Taste", "Feel an effect", Records::effects, 1);
        feat("mixed", "taste", Frame.GOAL, "brewing_stand", "Too Many Bottles", "Feel three effects at the same time", Tally.MIXED, 3);
        feat("effects", "mixed", Frame.CHALLENGE, "dragon_breath", "A Bit of Everything", "Feel every effect at some time", Records::effects, Status.values().length);
        feat("offering", "taste", Frame.TASK, "soul_lantern", "Stronger Than Yesterday", "Buy an upgrade at a shrine", Tally.OFFERINGS, 1);
        feat("friends", "taste", Frame.TASK, "player_head", "Better Company", "Go down with somebody else", Tally.FRIENDS, 2);
        feat("shared", "friends", Frame.GOAL, "cake", "Half of the Crystal", "Clear a depth together", Tally.SHARED, 1);
        feat("own", "taste", Frame.GOAL, "crafting_table", "Built and Beaten", "Win a level of one of your games", Tally.OWN, 1);
    }

    private static void feat(String id, String after, Frame frame, String item, String title, String text, Tally tally, int needs) {
        feat(id, after, frame, item, title, text, records -> records.get(tally), needs);
    }

    private static void feat(String id, String after, Frame frame, String item, String title, String text, ToDoubleFunction<Records> has, int needs) {
        ALL.add(new Feat(id, after, frame, item, title, text, needs, has));
    }

    /** How far it is, up to {@link #needs}. */
    int reached(Records records) {
        return (int) Math.min(needs, has.applyAsDouble(records));
    }
}
