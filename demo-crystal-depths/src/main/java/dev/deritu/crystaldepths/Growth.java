package dev.deritu.crystaldepths;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The experience of a hero in this run, and the improvements chosen with it. Each level gives one to choose among {@link #OFFERS}, whenever the player
 * wants. Which ones they are follows only from the seed of the run and how many were chosen, so nobody gets others by coming back.
 */
final class Growth {
    static final int OFFERS = 3, MOST_LEVEL = 15;
    /** What the first level takes, and how much more each one after it. */
    private static final int FIRST = 40, MORE = 15;
    private static final Boon[] BOONS = Boon.values();
    /** Longer than any text of this. */
    private static final int MAX_TEXT = 400;
    private static final String[] OFFER = {"offer0", "offer1", "offer2"}, HAS = new String[BOONS.length];

    static {
        for (Boon boon : BOONS) HAS[boon.ordinal()] = "boon " + boon.id;
    }

    private final int[] has = new int[BOONS.length];
    private int experience;
    /** Those of the game, which may leave some improvements without a use. */
    GameRules rules = GameRules.USUAL;

    /** Experience for a level, all together. */
    static int needs(int level) {
        return level * FIRST + level * (level - 1) / 2 * MORE;
    }

    int level() {
        int level = 0;
        while (level < MOST_LEVEL && experience >= needs(level + 1)) level++;
        return level;
    }

    /** How much of the way to the next level is done, from 0 to 1. */
    float part() {
        int level = level();
        return level == MOST_LEVEL ? 1 : (experience - needs(level)) / (float) (needs(level + 1) - needs(level));
    }

    /** Returns true when it reached another level. */
    boolean gain(int more) {
        int before = level();
        experience = Math.clamp((long) experience + Math.max(0, more), 0, needs(MOST_LEVEL));
        return level() > before;
    }

    int times(Boon boon) {
        return has[boon.ordinal()];
    }

    /** What it adds in all. */
    float sum(Boon boon) {
        return times(boon) * boon.each;
    }

    /** The same as something to multiply by. Exactly 1 without any. */
    float more(Boon boon) {
        return times(boon) == 0 ? 1 : 1 + sum(boon) / 100;
    }

    float less(Boon boon) {
        return times(boon) == 0 ? 1 : 1 - sum(boon) / 100;
    }

    int chosen() {
        int all = 0;
        for (int one : has) all += one;
        return all;
    }

    /** Levels whose improvement is still to be chosen. */
    int waiting() {
        int waiting = level() - chosen(), left = 0;
        for (Boon boon : BOONS) if (rules.has(boon)) left += Boon.MOST - times(boon);
        return Math.min(waiting, left);
    }

    /** What there is to choose from now. Less than three when there are no more. */
    List<Boon> offer(long seed) {
        List<Boon> left = new ArrayList<>(), offer = new ArrayList<>();
        for (Boon boon : BOONS) if (times(boon) < Boon.MOST && rules.has(boon)) left.add(boon);
        for (int i = 0; i < OFFERS && !left.isEmpty(); i++) offer.add(left.remove(Math.floorMod(Enchanting.mix(seed, chosen() * OFFERS + i), left.size())));
        return offer;
    }

    /** Takes one of those that {@link #offer} has now. {@code taken}: how many the player had when they chose, so that a late order does not choose from the next ones. */
    Boon choose(long seed, int index, int taken) {
        if (waiting() <= 0 || taken != chosen()) return null;
        List<Boon> offer = offer(seed);
        if (index < 0 || index >= offer.size()) return null;
        Boon boon = offer.get(index);
        has[boon.ordinal()]++;
        return boon;
    }

    void stats(Map<String, Float> out, long seed) {
        out.put("level", (float) level());
        out.put("experience", part());
        for (Boon boon : BOONS) if (times(boon) > 0) out.put(HAS[boon.ordinal()], (float) times(boon));
        if (waiting() <= 0) return;
        out.put("boons", (float) waiting());
        List<Boon> offer = offer(seed);
        for (int i = 0; i < offer.size(); i++) out.put(OFFER[i], offer.get(i).ordinal() + 1f);
    }

    /** What the numbers of the server offer. */
    static List<Boon> offered(Map<String, Float> stats) {
        List<Boon> offer = new ArrayList<>();
        for (String name : OFFER) {
            int number = stats.getOrDefault(name, 0f).intValue();
            if (number >= 1 && number <= BOONS.length) offer.add(BOONS[number - 1]);
        }
        return offer;
    }

    static int times(Map<String, Float> stats, Boon boon) {
        return stats.getOrDefault(HAS[boon.ordinal()], 0f).intValue();
    }

    static int chosen(Map<String, Float> stats) {
        int all = 0;
        for (Boon boon : BOONS) all += times(stats, boon);
        return all;
    }

    /** The experience, and then the name and the times of each improvement. Null when there is nothing. */
    String text() {
        if (experience == 0) return null;
        StringBuilder text = new StringBuilder().append(experience);
        for (Boon boon : BOONS) if (times(boon) > 0) text.append(';').append(boon.id).append(' ').append(times(boon));
        return text.toString();
    }

    /** From a file that anybody may have edited: never more than its experience gives. */
    static Growth read(String text) {
        return read(text, GameRules.USUAL);
    }

    static Growth read(String text, GameRules rules) {
        Growth growth = new Growth();
        growth.rules = rules;
        if (text == null) return growth;
        String[] parts = text.substring(0, Math.min(text.length(), MAX_TEXT)).split(";", -1);
        growth.gain(Ware.number(parts[0]));
        for (int i = 1; i < parts.length; i++) {
            String[] words = parts[i].split(" ");
            for (Boon boon : BOONS) {
                if (words.length != 2 || !boon.id.equals(words[0]) || growth.times(boon) > 0) continue;
                growth.has[boon.ordinal()] = Math.clamp(Ware.number(words[1]), 0, Math.min(Boon.MOST, growth.waiting()));
            }
        }
        return growth;
    }
}
