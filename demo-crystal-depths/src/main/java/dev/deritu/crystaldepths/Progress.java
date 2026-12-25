package dev.deritu.crystaldepths;

import com.google.gson.annotations.JsonAdapter;
import dev.deritu.blockgine.logic.TaskBook;
import dev.deritu.blockgine.logic.Tasks;
import java.util.BitSet;
import java.util.List;

/** What survives between games. {@code room} is the first room that is not cleared yet. */
public final class Progress {
    static final int MAX_LEVEL = 5, MAX_DEPTH = 99, MAX_COINS = 1_000_000, MAX_SCENES = 500, MAX_SCENE = 60;

    /** With areas, where rooms have no order to follow: one bit for each room where somebody has been, and for each one without enemies left. {@code room} is then the newest. */
    long visited, cleared;
    public int format = 1, room, coins, potions = 2;
    /** {@code sword}: the chest of this level is open. Before there were items, that was having its sword. */
    public boolean sword, won;
    /** The {@link Bag} of the owner as text, or null for the one of a new hero. */
    String bag;
    /** The items that the owner ever had: four in each hexadecimal digit, by their number. */
    String found = "";
    /** Whose coins, potions, bag and collection these are, or null for the first who comes. */
    String owner;
    /** The {@link Moment.Hero#key} of the owner. */
    String ownerKey;
    /** The {@link Moment.Hero#hero} and the {@link Moment.Hero#growth} of the owner. */
    String hero, growth;
    /** The {@link Moment.Hero#heard} of the owner, or null. */
    List<String> heard;
    /** How far the team is with the tasks of its game, also from one level to the next, or null. */
    @JsonAdapter(value = Moment.Reader.class, nullSafe = false)
    List<TaskBook.Was> tasks;
    /** Whoever comes new to this run chooses what kind of hero to be. Not in the runs from before there were kinds. */
    public boolean heroes;
    /** What the others have, to find it when they come back. */
    @JsonAdapter(value = Moment.Reader.class, nullSafe = false)
    List<Moment.Hero> friends = List.of();
    /** What the villagers of this level have already sold and bought, see {@link Stocks}, or null. */
    String trades;
    /** How many times the dungeon was finished before this run. Each time it is another one, and harder: see {@link Dungeons}. */
    public int depth;
    /** The deepest that this player ever was. */
    public int deepest;
    /** What the dungeons under the first one come from, or null in a game from before there were any. */
    public Long seed;
    /** Bought at the shrines, from 0 to {@link #MAX_LEVEL}. */
    public int might, vigor, spirit;
    /** The scenes that the players saw already, see {@link CrystalDepthsGame#sceneKey}. Another try or another depth does not repeat them. */
    List<String> scenes = List.of();
    /** Of this run. */
    public float seconds;
    public int falls;
    /** Seconds of the fastest run, or 0. */
    public float best;
    /** The fewest falls of a victory where the time is always the same, see {@link Goal#timed}, or null. */
    Integer fewest, fewestEasy, fewestHard;
    /** The same on easy and on hard. */
    float bestEasy, bestHard;
    /** The {@link Difficulty#id} that the players chose, or null for normal. A level may not let them, and then it comes back in the next one. */
    String difficulty;
    /** The easiest one of this level until now, or null for the same. */
    String easiest;
    /** What the players had when they entered a level that can be lost, to try it again. Null in the others. */
    public Progress entered;
    /** How the level was half way, to go on from there, or null to begin at the door of {@link #room}. */
    @JsonAdapter(value = Moment.Reader.class, nullSafe = false)
    Moment moment;

    /** Whether the owner ever had this item, by its {@link Goods#number}. */
    public boolean found(int number) {
        int digit = found == null || number < 1 || number / 4 >= found.length() ? 0 : Character.digit(found.charAt(number / 4), 16);
        return digit > 0 && (digit >> number % 4 & 1) != 0;
    }

    public int foundCount() {
        return bits(found).cardinality();
    }

    /** Seconds of the fastest run on this difficulty, or 0. */
    float best(Difficulty on) {
        return on == Difficulty.EASY ? bestEasy : on == Difficulty.HARD ? bestHard : best;
    }

    void best(Difficulty on, float seconds) {
        if (on == Difficulty.EASY) bestEasy = seconds;
        else if (on == Difficulty.HARD) bestHard = seconds;
        else best = seconds;
    }

    /** The fewest falls on this difficulty, or null. */
    Integer fewest(Difficulty on) {
        return on == Difficulty.EASY ? fewestEasy : on == Difficulty.HARD ? fewestHard : fewest;
    }

    void fewest(Difficulty on, Integer falls) {
        if (on == Difficulty.EASY) fewestEasy = falls;
        else if (on == Difficulty.HARD) fewestHard = falls;
        else fewest = falls;
    }

    static String text(BitSet found) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < found.length(); i += 4) {
            int digit = 0;
            for (int bit = 0; bit < 4; bit++) if (found.get(i + bit)) digit |= 1 << bit;
            text.append(Character.forDigit(digit, 16));
        }
        return text.toString();
    }

    /** Only numbers of items, whatever the file says. */
    static BitSet bits(String text) {
        BitSet bits = new BitSet();
        if (text == null) return bits;
        for (int number = 1; number <= Goods.all().size() && number / 4 < text.length(); number++) {
            int digit = Character.digit(text.charAt(number / 4), 16);
            if (digit >= 0 && (digit >> number % 4 & 1) != 0) bits.set(number);
        }
        return bits;
    }

    /** The same purse, bag and upgrades at the beginning of a level, with its chest closed. */
    Progress fromTheStart() {
        Progress p = copy();
        p.won = false;
        if (p.bag == null) p.bag = Bag.start(p.sword).text();
        p.sword = false;
        p.room = p.falls = 0;
        p.visited = p.cleared = 0;
        p.seconds = 0;
        p.easiest = null;
        p.trades = null;
        p.heard = null;
        p.friends = Moment.some(p.friends).stream().map(Moment.Hero::fresh).toList();
        p.entered = null;
        p.moment = null;
        return p;
    }

    /** What a match begins with: after a victory, the next depth. The loot stays. */
    Progress begun() {
        if (!won) return copy();
        Progress p = fromTheStart();
        p.depth = Math.min(MAX_DEPTH, p.depth + 1);
        return p;
    }

    /** The same without what happened since the last room. */
    Progress fromTheRoom() {
        Progress p = copy();
        p.moment = null;
        return p;
    }

    static boolean has(long bits, int room) {
        return (bits >> room & 1) != 0;
    }

    /** Leaves out the rooms that a level does not have. Everybody was in the first one. */
    void known(Rooms rooms) {
        for (int room = 0; room < Long.SIZE; room++) {
            if (rooms.free() && rooms.exists(room)) continue;
            visited &= ~(1L << room);
            cleared &= ~(1L << room);
        }
        if (!rooms.free()) return;
        visited |= 1;
        if (!has(visited, room)) room = 0;
    }

    /** Repairs values from an edited file. The game looks at {@link #moment} itself, because it needs the level. */
    Progress checked() {
        room = Math.clamp(room, 0, Rooms.MAX_FREE - 1);
        coins = Math.clamp(coins, 0, MAX_COINS);
        potions = Math.clamp(potions, 0, CrystalDepthsGame.MAX_POTIONS);
        depth = Math.clamp(depth, 0, MAX_DEPTH);
        deepest = Math.clamp(deepest, depth, MAX_DEPTH);
        might = Math.clamp(might, 0, MAX_LEVEL);
        vigor = Math.clamp(vigor, 0, MAX_LEVEL);
        spirit = Math.clamp(spirit, 0, MAX_LEVEL);
        falls = Math.clamp(falls, 0, 1_000_000);
        seconds = Float.isFinite(seconds) ? Math.max(0, seconds) : 0;
        for (Difficulty on : Difficulty.values()) {
            best(on, Float.isFinite(best(on)) ? Math.max(0, best(on)) : 0);
            if (fewest(on) != null) fewest(on, Math.clamp(fewest(on), 0, 1_000_000));
        }
        difficulty = difficulty == null ? null : Difficulty.of(difficulty).id;
        easiest = easiest == null ? null : Difficulty.of(easiest).id;
        bag = bag == null ? Bag.start(sword).text() : Bag.checked(bag);
        found = text(bits(found));
        if (hero != null && hero.length() > HeroKind.MAX_NAME) hero = null;
        growth = Growth.read(growth).text();
        trades = Stocks.read(trades).text();
        tasks = Moment.some(tasks).stream().limit(Tasks.MAX).toList();
        scenes = Moment.some(scenes).stream().filter(name -> name.length() <= MAX_SCENE).distinct().limit(MAX_SCENES).toList();
        friends = Moment.some(friends).stream().filter(hero -> hero.name() != null).limit(CrystalDepthsGame.MAX_ABSENT).toList();
        // It never has another one inside, whatever the file says.
        if (entered != null) entered = entered.fromTheStart().checked();
        return this;
    }

    Progress copy() {
        Progress p = new Progress();
        p.room = room;
        p.visited = visited;
        p.cleared = cleared;
        p.coins = coins;
        p.potions = potions;
        p.sword = sword;
        p.won = won;
        p.bag = bag;
        p.found = found;
        p.owner = owner;
        p.ownerKey = ownerKey;
        p.hero = hero;
        p.growth = growth;
        p.heroes = heroes;
        p.heard = heard;
        p.tasks = tasks;
        p.trades = trades;
        p.friends = friends;
        p.scenes = scenes;
        p.depth = depth;
        p.deepest = deepest;
        p.seed = seed;
        p.might = might;
        p.vigor = vigor;
        p.spirit = spirit;
        p.seconds = seconds;
        p.falls = falls;
        p.best = best;
        p.fewest = fewest;
        p.fewestEasy = fewestEasy;
        p.fewestHard = fewestHard;
        p.bestEasy = bestEasy;
        p.bestHard = bestHard;
        p.difficulty = difficulty;
        p.easiest = easiest;
        p.entered = entered == null ? null : entered.copy();
        p.moment = moment;
        return p;
    }
}
