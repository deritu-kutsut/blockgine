package dev.deritu.crystaldepths;

import dev.deritu.blockgine.logic.SignalUser;
import dev.deritu.blockgine.minecraft.MobFiles;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Later;
import dev.deritu.blockgine.scene.Parts;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A kind of enemy that somebody made for a game. They are kept once for all its levels, see {@link DepthsAssets#foes}, and a level only says which one
 * is where, in {@link Foe#kind}. {@link OwnFoes} puts them in the level that is played. The attacks are those of {@link Move}, with values of their own.
 */
public final class GameFoe extends Component implements SignalUser {
    static final int MAX_NAME = 32, MOST_MOVES = 12, MOST_PHASES = 5, MOST_WEAKNESSES = 9;
    /** What a {@link Weakness} may be about: how it is hit, and then what lasts on it. */
    static final String BLOWS = "blows", SHOTS = "shots", ABILITIES = "abilities";
    static final List<String> AGAINST = List.of(BLOWS, SHOTS, ABILITIES, "fire", "poison", "wither", "freezing", "slowness", "weakness");
    /** What {@link Attack#kind} may say. With a capital, because a sound may have the same name. */
    static final List<String> KINDS = Move.IDS.stream().map(id -> Character.toUpperCase(id.charAt(0)) + id.substring(1)).toList();
    /** The enemies that come with the game and that others can call. */
    static final List<String> HELPERS = List.of("minion", "warrior", "mage");

    /** What the players read, as it is written here. Levels, scripts and other enemies know it by its name. */
    public String name = "";
    /** A model: a mob of Minecraft or one of the game. {@code size} is next to the usual one. */
    public String look = MobFiles.model("zombie");
    public float size = 1;
    public float health = 60;
    /** Metres in each second. */
    public float speed = 3.2f;
    /** Metres that it jumps, and metres that it lets itself fall, to get to somebody. With 0 in both, and the first word in the others, it goes as they all did before. See {@link Gait}. */
    @Later
    public float jump, drop;
    /** One of {@link Gait#CLIMBS} and one of {@link Gait#WATERS}. */
    @Later
    public String climbs = "Ladders", water = "Floats";
    /** Shows its health at the top of the screen. */
    public boolean boss;
    /** The room that it takes, or 0 for the one of its model. */
    public float width, height;
    public String holds = "";
    /** Each point stops as much of a wound as one of what players wear. */
    public int armor;
    public int coins = 8;
    /** Items that it leaves, as {@code own sword, bread 3}, and how often, from 0 to 1. */
    public String drops = "";
    public float chance = 1;
    @Parts(name = "Move", of = Attack.class, most = MOST_MOVES)
    public List<Attack> moves = new ArrayList<>();
    @Parts(name = "Phase", of = Phase.class, most = MOST_PHASES)
    public List<Phase> phases = new ArrayList<>();
    @Parts(name = "Weakness", of = Weakness.class, most = MOST_WEAKNESSES)
    public List<Weakness> weaknesses = new ArrayList<>();

    /** The numbers that are not possible, each one as its field, the least and the most. */
    record Limit(String field, float least, float most) {}

    /** One of its attacks. What counts depends on its kind, see {@link #uses}. */
    public static final class Attack {
        /** The name of a {@link Move}. */
        public String kind = "Blow";
        public float damage = 10;
        /** Seconds in which it is seen coming, and after it until the next one. */
        public float windup = 0.6f, rest = 1.5f;
        /** Metres: from where it is used, and how far it gets. */
        public float range = 1.8f;
        /** Metres of each circle on the floor. */
        public float radius = 2;
        /** Shots, circles, or others that come. */
        public int howMany = 5;
        /** The item that it shoots, or empty for a spark. */
        public String ammo = "";
        /** Who comes. */
        public String calls = "";
        /** How many of those may be there at once, or how many times it can do it. */
        public int limit = 3;
        /** That it gives back. */
        public float health = 40;
        /** Left on who is hit: one of {@link GameItem#HITS}. */
        public String effect = "";
        /** That the effect or the shield lasts. */
        public float seconds = 4;
        /** It has it since that {@link Phase} begins, or always with 0, and until that one begins. */
        public int sincePhase, untilPhase;

        Move move() {
            String clean = Foe.text(kind).strip().toLowerCase(Locale.ROOT);
            Move move = Move.of(clean);
            return move == null ? Move.BLOW : move;
        }

        boolean uses(String field) {
            Move move = move();
            return switch (field) {
                case "kind", "windup", "rest", "sincePhase", "untilPhase" -> true;
                case "damage" -> move.hurts();
                case "effect" -> move.hurts();
                case "range" -> move != Move.SUMMON && move != Move.DARKNESS;
                case "radius" -> move == Move.LEAP || move == Move.CIRCLES;
                case "howMany" -> Set.of(Move.VOLLEY, Move.RING, Move.CIRCLES, Move.SUMMON).contains(move);
                case "ammo" -> Set.of(Move.SHOT, Move.VOLLEY, Move.RING).contains(move);
                case "calls" -> move == Move.SUMMON;
                case "limit" -> move.helps();
                case "health" -> move == Move.HEAL;
                case "seconds" -> move == Move.SHIELD || uses("effect") && !Foe.text(effect).isBlank();
                default -> false;
            };
        }

        /** Less than this and nobody could get out of the way. */
        private static float quickest(Move move) {
            return move == Move.BLOW || move == Move.SHOT ? 0.3f : 0.5f;
        }

        private static float furthest(Move move) {
            return switch (move) {
                case BLOW -> 8;
                case SLAM -> 9;
                case LEAP -> 14;
                default -> 20;
            };
        }

        private static float closest(Move move) {
            return switch (move) {
                case BLOW -> 0.8f;
                case SLAM -> 1.5f;
                default -> 3;
            };
        }

        private static int many(Move move) {
            return switch (move) {
                case VOLLEY -> 9;
                case RING -> 24;
                case CIRCLES -> 8;
                default -> 4;
            };
        }

        Attack checked() {
            Attack usual = new Attack(), made = new Attack();
            Move move = move();
            made.kind = move.animation;
            made.damage = move.hurts() ? Foe.limit(damage, 0, 1000, usual.damage) : 0;
            made.windup = Foe.limit(windup, quickest(move), 10, usual.windup);
            made.rest = Foe.limit(rest, 0.3f, 60, usual.rest);
            made.range = uses("range") ? Foe.limit(range, closest(move), furthest(move), move.far) : move.far;
            made.radius = Foe.limit(radius, 0.8f, 6, usual.radius);
            made.howMany = Math.clamp(howMany, 1, many(move));
            made.ammo = uses("ammo") ? Foe.text(ammo).strip() : "";
            made.calls = uses("calls") ? Foe.text(calls).strip() : "";
            made.limit = Math.clamp(limit, 1, 8);
            made.health = Foe.limit(health, 1, 1000, usual.health);
            String left = Foe.text(effect).strip().toLowerCase(Locale.ROOT);
            made.effect = uses("effect") && GameItem.HITS.contains(left) ? left : "";
            made.seconds = Foe.limit(seconds, 0.5f, 30, usual.seconds);
            made.sincePhase = Math.clamp(sincePhase, 0, MOST_PHASES);
            made.untilPhase = Math.clamp(untilPhase, 0, MOST_PHASES);
            return made;
        }

        List<Limit> impossible() {
            List<Limit> all = new ArrayList<>();
            Move move = move();
            limit(all, "damage", damage, 0, 1000);
            limit(all, "windup", windup, quickest(move), 10);
            limit(all, "rest", rest, 0.3f, 60);
            limit(all, "range", range, closest(move), furthest(move));
            limit(all, "radius", radius, 0.8f, 6);
            limit(all, "howMany", howMany, 1, many(move));
            limit(all, "limit", limit, 1, 8);
            limit(all, "health", health, 1, 1000);
            limit(all, "seconds", seconds, 0.5f, 30);
            return all;
        }

        private void limit(List<Limit> all, String field, float value, float least, float most) {
            if (uses(field)) beyond(all, field, value, least, most);
        }

        /** Whether it has it in a phase, where 0 is the beginning. */
        boolean in(int phase) {
            return phase >= sincePhase && (untilPhase == 0 || phase < untilPhase);
        }

        /** What it leaves on who is hit. Only for a {@link #checked} one. */
        List<Brew.Dose> doses() {
            Status status = Status.of(effect);
            return status == null ? List.of() : List.of(new Brew.Dose(status, 1, seconds));
        }

        /** The animation of the enemy meanwhile, which is all that travels: the clients have the same list. */
        String animation(int index) {
            return kind + " " + index;
        }
    }

    /** What changes when it has lost some of its health. */
    public static final class Phase {
        /** The part of its health, from 0 to 1, under which it begins. */
        public float below = 0.5f;
        /** How fast it is from then on, next to its usual speed. */
        public float speed = 1.3f;
        /** What it says to the players. */
        public String text = "";
        public String signal = "";

        Phase checked() {
            Phase usual = new Phase(), made = new Phase();
            made.below = Foe.limit(below, 0.01f, 0.99f, usual.below);
            made.speed = Foe.limit(speed, 0, 3, usual.speed);
            made.text = ScriptNews.clean(Foe.text(text));
            made.signal = Foe.text(signal);
            return made;
        }
    }

    /** How much of one kind of wound it takes: less than 1 when it resists it, and more when it is what beats it. */
    public static final class Weakness {
        /** One of {@link #AGAINST}. */
        public String against = "fire";
        public float takes = 2;

        /** Whoever has nothing else can always hit it. */
        private static float least(String against) {
            return against.equals(BLOWS) ? 0.1f : 0;
        }

        String against() {
            return Foe.text(against).strip().toLowerCase(Locale.ROOT);
        }

        Weakness checked() {
            Weakness made = new Weakness();
            made.against = against();
            made.takes = Foe.limit(takes, least(made.against), 5, 1);
            return made;
        }
    }

    static void beyond(List<Limit> all, String field, float value, float least, float most) {
        if (!(value >= least && value <= most)) all.add(new Limit(field, least, most));
    }

    /** A copy with values that a match can stand, because the file may say anything. */
    GameFoe checked() {
        GameFoe usual = new GameFoe(), made = new GameFoe();
        made.name = HeroKind.shorter(ScriptNews.clean(Foe.text(name)), MAX_NAME);
        made.look = Foe.text(look).strip();
        made.size = Foe.limit(size, 0.2f, 5, usual.size);
        made.health = Foe.limit(health, 1, 10_000, usual.health);
        made.speed = Foe.limit(speed, 0, 10, usual.speed);
        made.jump = Foe.limit(jump, 0, Gait.MOST_JUMP, usual.jump);
        made.drop = Foe.limit(drop, 0, Gait.MOST_DROP, usual.drop);
        made.climbs = Gait.word(Gait.CLIMBS, climbs);
        made.water = Gait.word(Gait.WATERS, water);
        made.boss = boss;
        made.width = Foe.limit(width, 0, 6, 0);
        made.height = Foe.limit(height, 0, 10, 0);
        made.holds = Foe.text(holds).strip();
        made.armor = Math.clamp(armor, 0, Powers.MAX_ARMOR);
        made.coins = Math.clamp(coins, 0, 10_000);
        made.drops = Foe.text(drops);
        made.chance = Foe.limit(chance, 0, 1, usual.chance);
        if (moves != null) for (Attack move : moves) if (move != null && made.moves.size() < MOST_MOVES) made.moves.add(move.checked());
        if (phases != null) for (Phase phase : phases) if (phase != null && made.phases.size() < MOST_PHASES) made.phases.add(phase.checked());
        if (weaknesses != null) for (Weakness weakness : weaknesses) {
            if (weakness == null || !AGAINST.contains(weakness.against()) || made.weakness(weakness.against()) != null) continue;
            made.weaknesses.add(weakness.checked());
        }
        // Whoever comes to one of these expects a fight.
        if (made.moves.isEmpty()) made.moves.add(new Attack().checked());
        return made;
    }

    List<Limit> impossible() {
        List<Limit> all = new ArrayList<>();
        beyond(all, "size", size, 0.2f, 5);
        beyond(all, "health", health, 1, 10_000);
        beyond(all, "speed", speed, 0, 10);
        beyond(all, "jump", jump, 0, Gait.MOST_JUMP);
        beyond(all, "drop", drop, 0, Gait.MOST_DROP);
        beyond(all, "width", width, 0, 6);
        beyond(all, "height", height, 0, 10);
        beyond(all, "armor", armor, 0, Powers.MAX_ARMOR);
        beyond(all, "coins", coins, 0, 10_000);
        beyond(all, "chance", chance, 0, 1);
        for (Phase phase : phases) beyond(all, "below", phase.below, 0.01f, 0.99f);
        for (Phase phase : phases) beyond(all, "speed", phase.speed, 0, 3);
        for (Weakness weakness : weaknesses) beyond(all, "takes", weakness.takes, Weakness.least(weakness.against()), 5);
        return all;
    }

    private Weakness weakness(String against) {
        for (Weakness weakness : weaknesses) if (weakness.against.equals(against)) return weakness;
        return null;
    }

    /** What is left of a wound of that kind, or of the time of what lasts. Only for a {@link #checked} one. */
    float takes(String against) {
        Weakness weakness = weakness(against);
        return weakness == null ? 1 : weakness.takes;
    }

    /** Of what is left after its armour. */
    float stops() {
        return 1 - Powers.ARMOR * armor;
    }

    /**
     * The attack that an animation of the server means, or null when it is none of this one: {@code slam 2} is the third of the list, a slam. Only for a
     * {@link #checked} one.
     */
    Attack doing(String animation) {
        int space = animation.lastIndexOf(' '), index = space < 0 || space + 3 < animation.length() ? -1 : Ware.number(animation.substring(space + 1));
        if (space < 0 || index < 0 || index >= moves.size()) return null;
        Attack move = moves.get(index);
        return animation.startsWith(move.kind) && move.kind.length() == space ? move : null;
    }

    @Override
    public List<String> sends() {
        Set<String> all = new LinkedHashSet<>();
        for (Phase phase : phases) all.addAll(SignalUser.names(phase.signal));
        return List.copyOf(all);
    }

    @Override
    public void rename(Map<String, String> names) {
        for (Phase phase : phases) phase.signal = SignalUser.renamed(phase.signal, names);
    }
}
