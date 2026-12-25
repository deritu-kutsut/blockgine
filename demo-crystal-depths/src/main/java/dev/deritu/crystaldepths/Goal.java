package dev.deritu.crystaldepths;

import dev.deritu.blockgine.logic.SignalUser;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Later;
import dev.deritu.blockgine.scene.Parts;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** How a level is won and lost, and what the players start with. A level has one at most; without it, only the crystal of the altar wins. {@link Quest} plays the kinds that are neither the crystal nor a signal. */
public final class Goal extends Component implements SignalUser {
    static final String SURVIVE = "Survive", WAVES = "Waves", COLLECT = "Collect", RACE = "Race", DEFEND = "Defend";
    /** Those of one team against another: falls of the rivals, their flag, and a place to stay in. {@link #RACE} and {@link #COLLECT} are too when there are teams. */
    static final String FALLS = "Falls", FLAGS = "Flags", HOLD = "Hold a place";
    /** What {@link #kind} may say. With a capital, because other words of the editor are the same. */
    static final List<String> KINDS = List.of(SURVIVE, WAVES, COLLECT, RACE, DEFEND, FALLS, FLAGS, HOLD);
    static final int MOST_GROUPS = 60, MOST_OF_ONE = 50, MOST_WAVES = 100, MOST_THINGS = 20, MOST_COLLECTED = 1_000_000, MOST_POINTS = 10_000;
    static final float LONGEST = 3600, HIGHEST = 4;

    /** Enemies that come together. Those with the same number are one wave, and the waves go in the order of their numbers. */
    public static final class Wave {
        public int wave = 1;
        /** One that comes with the game, one that the game made, or the name of an object of the level that is an enemy. */
        public String enemy = "minion";
        public int howMany = 3;

        int many() {
            return Math.clamp(howMany, 0, MOST_OF_ONE);
        }

        int number() {
            return Math.clamp(wave, 1, MOST_WAVES);
        }
    }

    /** Something that each player begins with. */
    public static final class Thing {
        public String item = "";
        public int howMany = 1;

        int many() {
            return Math.clamp(howMany, 0, MOST_OF_ONE);
        }
    }

    /** One of the sides of a match, see {@link Contest}. */
    public static final class Team {
        /** Nothing for the name of its colour. */
        public String name = "";
        /** One of {@link Sides#COLORS}. */
        public String color = "";
    }

    /** Any of these signals wins the level. With one, the altar is not needed. */
    public String win = "";
    /** Any of these signals loses it. */
    public String lose = "";
    /** What the players read as their task, or nothing for the usual texts. */
    public String text = "";
    /** Falls that the team can take before it loses. With 0 they never end. */
    public int lives;
    /** What each player has when the level starts from the beginning and nothing comes from the level before. */
    public int coins, potions = 2;
    /** They begin with the sword that the chest gives. */
    public boolean sword;
    /** The players get experience from the enemies, and improvements with it, as in the depths. */
    public boolean experience;
    /** Which ones the players may choose, one of {@link Difficulty#LIMITS}, or nothing for all. */
    @Later
    public String difficulty = "";
    /** From where the level is seen: one of {@link Angle#NAMES}, or nothing for the first one. */
    @Later
    public String view = "";
    /** Metres that the players jump. With 0 they do not. */
    @Later
    public float jump;
    /** Nobody attacks: enemies are only in the way, and no room waits for them. */
    @Later
    public boolean noFighting;
    /** What the players do to an enemy they do to each other too. */
    @Later
    public boolean friendlyFire;
    /** What has to be done: one of {@link #KINDS}, or nothing for the crystal of the altar and the signals. */
    @Later
    public String kind = "";
    /** How long to hold out, or how long there is for the rest. With 0 there is no limit. */
    @Later
    public float seconds;
    /** What to collect: an item, {@code coins} or {@code potions}. Empty: whatever the level has to pick up. */
    @Later
    public String item = "";
    /** How many of those. With 0, all that the level has. */
    @Later
    public int count;
    /** Seconds before each wave. */
    @Later
    public float rest = 5;
    /** What each player has at the start besides the usual. */
    @Later
    @Parts(name = "Thing", of = Thing.class, most = MOST_THINGS)
    public List<Thing> carries = new ArrayList<>();
    /** The sides, or nobody for all together. {@link Contest} plays a level with them. */
    @Later
    @Parts(name = "Team", of = Team.class, most = Sides.MOST)
    public List<Team> teams = new ArrayList<>();
    /** The team that has so many wins. With 0, the one that has more when the time ends. */
    @Later
    public int points;
    @Later
    @Parts(name = "Group", of = Wave.class, most = MOST_GROUPS)
    public List<Wave> waves = new ArrayList<>();

    /** The goal of a level, or null. */
    static Goal of(Scene level) {
        List<Goal> goals = level.all(Goal.class);
        if (goals.size() > 1) throw new IllegalArgumentException("The level has two goals");
        return goals.isEmpty() ? null : goals.getFirst();
    }

    /** What players have when they begin this level with nothing from before. */
    static Progress start(Scene level) {
        Progress progress = new Progress();
        Goal goal = of(level);
        if (goal == null) return progress;
        progress.coins = goal.coins;
        progress.potions = goal.potions;
        progress.sword = goal.sword;
        return progress.fromTheStart().checked();
    }

    /** True if a signal can win, so the altar may be missing. */
    boolean winsBySignal() {
        return !SignalUser.names(win).isEmpty();
    }

    boolean canLose() {
        if (sides()) return !SignalUser.names(lose).isEmpty();
        return lives() > 0 || !SignalUser.names(lose).isEmpty() || is(SURVIVE) || is(WAVES) || is(DEFEND) || limited();
    }

    /** One of {@link #KINDS}, or nothing. */
    String kind() {
        for (String each : KINDS) if (each.equalsIgnoreCase(Foe.text(kind).strip())) return each;
        return "";
    }

    boolean is(String wanted) {
        return kind().equals(wanted);
    }

    /** Whether there is one team against another. */
    boolean sides() {
        return !teams.isEmpty();
    }

    int points() {
        return Math.clamp(points, 0, MOST_POINTS);
    }

    /** Whether something else than the crystal and the signals wins. */
    boolean special() {
        return !kind().isEmpty();
    }

    float seconds() {
        return Foe.limit(seconds, 0, LONGEST, 0);
    }

    float jump() {
        return Foe.limit(jump, 0, HIGHEST, 0);
    }

    float rest() {
        return Foe.limit(rest, 0, 120, 5);
    }

    /** Whether the team loses when the time ends. */
    boolean limited() {
        return !sides() && seconds() > 0 && (is(COLLECT) || is(RACE));
    }

    /** Whether the team wins when the time ends. Every victory then takes the same, so what counts are the falls. */
    boolean timed() {
        return is(SURVIVE) || is(DEFEND) && seconds() > 0;
    }

    /** Whether the enemies of {@link #waves} come. */
    boolean fights() {
        return (is(SURVIVE) || is(WAVES) || is(DEFEND)) && waves.stream().anyMatch(wave -> wave != null && wave.many() > 0);
    }

    /** The names of the enemies of each wave, in their order. */
    List<List<String>> armies() {
        TreeMap<Integer, List<String>> all = new TreeMap<>();
        if (fights()) for (Wave wave : waves) if (wave != null) for (int i = 0; i < wave.many(); i++) all.computeIfAbsent(wave.number(), key -> new ArrayList<>()).add(Foe.text(wave.enemy).strip());
        return List.copyOf(all.values());
    }

    /** Whether the editor has to show a field. */
    boolean uses(String field) {
        return switch (field) {
            case "seconds" -> sides() || special() && !is(WAVES);
            case "points" -> sides() && !is(COLLECT) && !is(RACE);
            case "lives" -> !sides();
            case "item", "count" -> is(COLLECT);
            case "rest", "waves" -> is(SURVIVE) || is(WAVES) || is(DEFEND);
            default -> true;
        };
    }

    /** The falls that the team can take, or 0 without a limit. The file may say anything. */
    int lives() {
        return sides() ? 0 : Math.clamp(lives, 0, 999);
    }

    @Override
    public List<String> hears() {
        return SignalUser.names(win, lose);
    }

    @Override
    public void rename(Map<String, String> names) {
        win = SignalUser.renamed(win, names);
        lose = SignalUser.renamed(lose, names);
    }
}
