package dev.deritu.crystaldepths;

import dev.deritu.blockgine.logic.SignalUser;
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
 * An ability that somebody made for the heroes of a game: a {@link Shape}, which says whom it reaches, and a few {@link Effect}s, which say what happens to
 * them. They are kept once for all the levels of a game, see {@link DepthsAssets#abilities}, and a {@link HeroKind} names two at most. The rules are in
 * {@link CrystalDepthsGame}, and the way of those that take the hero somewhere in {@link PlayerMotion}, because the client predicts it.
 */
public final class GameAbility extends Component implements Skill, SignalUser {
    static final int MAX_NAME = 32, MAX_TEXT = 120, MOST_EFFECTS = 6;
    /** Those that one hero may have at once. */
    static final int MOST_HELPERS = 3;

    /** Whom it reaches. */
    enum Shape {
        /** All around the hero. */
        AROUND,
        /** In front, within the arc of a blow. */
        AHEAD,
        /** All along a line in front, up to a wall. */
        LINE,
        /** Something flies, and reaches whoever it hits, or all around where it ends. */
        THROWN,
        /** Around the place where the pointer is, for a moment or for a while. */
        POINTER,
        /** The hero runs ahead, and reaches those in the way. */
        DASH,
        /** The hero jumps, and reaches those around where it lands. */
        LEAP,
        /** The hero appears further ahead, and reaches those around there. */
        BLINK;

        final String animation = name().toLowerCase(Locale.ROOT);

        static Shape of(String name) {
            for (Shape shape : values()) if (shape.animation.equals(Foe.text(name).strip().toLowerCase(Locale.ROOT))) return shape;
            return AROUND;
        }
    }

    /** What happens to whoever it reaches. */
    enum Does { HURT, HEAL, PUSH, PULL, STATUS, STUN, SHIELD, CALL, SIGNAL }

    /** With a capital, because a sound may have the same name. */
    static final List<String> SHAPES = names(Shape.values()), DOES = names(Does.values());
    /** Metres of a dash or a leap in a second, and the least time that one takes. */
    static final float RUNS = 13, QUICKEST = 0.12f;
    /** Who can be called: a small list, because each one has to get through a door. */
    static final List<String> HELPERS = List.of("wolf", "fox", "cat", "ocelot", "goat", "pig", "sheep", "chicken", "bee", "allay", "armadillo", "axolotl", "frog", "snow_golem", "villager", "zombie", "skeleton", "spider", "creeper", "slime", "blaze", "vex");

    /** What the players read. The heroes of all levels know it by its name. */
    public String name = "";
    public String text = "";
    /** The item of Minecraft that stands for it. */
    public String item = "minecraft:blaze_powder";
    /** Of mana, and seconds until the next time. */
    public float cost = 25, rest = 5;
    /** Seconds before it happens. */
    public float prepare;
    public String shape = "Around";
    /** Metres that it gets, and of the circle that it reaches. */
    public float range = 6, radius = 3;
    /** Of a line. */
    public float width = 1.5f;
    /** How many fly at once, what they look like, and their metres in a second. */
    public int howMany = 1;
    public String throwsItem = "minecraft:fire_charge";
    public float speed = 18;
    /** Metres that the hero jumps up. */
    public float height;
    /** Away from the pointer, and without anything that hurts on the way. */
    public boolean back, safe;
    /** Seconds that the circle stays, once a second. */
    public float stays;
    /** Whoever it calls jumps, climbs and swims as its mob does, see {@link MobFoes#gait}. Those of before only walk. */
    @Later
    public boolean agile;
    @Parts(name = "Effect", of = Effect.class, most = MOST_EFFECTS)
    public List<Effect> does = new ArrayList<>();
    /** Of Minecraft, or empty for those of its shape. */
    public String particles = "", sound = "";

    /** Its place in the match, see {@link OwnAbilities}. */
    transient int number;

    /** One thing that it does. What counts depends on its kind, see {@link #uses}. */
    public static final class Effect {
        /** One of {@link Does}. */
        public String kind = "Hurt";
        /** Health that it takes, gives or stops, or that a helper takes with each blow. */
        public float amount = 20;
        /** Of a push. */
        public float metres = 2;
        /** One of {@link Status}: a bad one is for the enemies, and a good one for the hero and the companions. */
        public String status = "slowness";
        public int level = 1;
        public float seconds = 4;
        /** Not the companions. */
        public boolean onlyMe;
        /** One of {@link #HELPERS}, and how many of them. */
        public String calls = "wolf";
        public int howMany = 1;
        public String signal = "";

        Does does() {
            for (Does each : Does.values()) if (each.name().equalsIgnoreCase(Foe.text(kind).strip())) return each;
            return Does.HURT;
        }

        /** Null when there is none like that. */
        Status status() {
            return Status.of(Foe.text(status).strip().toLowerCase(Locale.ROOT));
        }

        /** The mob that it calls, as {@link #HELPERS} has it. */
        String helper() {
            return Foe.text(calls).strip().toLowerCase(Locale.ROOT).replace("minecraft:", "").replace(' ', '_');
        }

        /** Whether it is for those of the side of the hero. */
        boolean friendly() {
            Does does = does();
            return does == Does.HEAL || does == Does.SHIELD || does == Does.STATUS && status() != null && !status().harmful;
        }

        boolean uses(String field) {
            Does does = does();
            return switch (field) {
                case "kind" -> true;
                case "amount" -> does == Does.HURT || does == Does.HEAL || does == Does.SHIELD || does == Does.CALL;
                case "metres" -> does == Does.PUSH || does == Does.PULL;
                case "status", "level" -> does == Does.STATUS;
                case "seconds" -> does == Does.STATUS || does == Does.STUN || does == Does.SHIELD || does == Does.CALL;
                case "onlyMe" -> friendly();
                case "calls", "howMany" -> does == Does.CALL;
                case "signal" -> does == Does.SIGNAL;
                default -> false;
            };
        }

        private static float longest(Does does) {
            return does == Does.STUN ? 5 : does == Does.STATUS ? 60 : 30;
        }

        Effect checked() {
            Effect usual = new Effect(), made = new Effect();
            Does does = does();
            made.kind = does.name();
            made.amount = Foe.limit(amount, 0, 1000, usual.amount);
            made.metres = Foe.limit(metres, 0.5f, 8, usual.metres);
            made.status = status() == null ? "" : status().id;
            made.level = Math.clamp(level, 1, Statuses.MOST);
            made.seconds = Foe.limit(seconds, 0.5f, longest(does), usual.seconds);
            made.onlyMe = onlyMe;
            made.calls = HELPERS.contains(helper()) ? helper() : usual.calls;
            made.howMany = Math.clamp(howMany, 1, MOST_HELPERS);
            made.signal = Foe.text(signal);
            return made;
        }

        List<GameFoe.Limit> impossible() {
            List<GameFoe.Limit> all = new ArrayList<>();
            limit(all, "amount", amount, 0, 1000);
            limit(all, "metres", metres, 0.5f, 8);
            limit(all, "level", level, 1, Statuses.MOST);
            limit(all, "seconds", seconds, 0.5f, longest(does()));
            limit(all, "howMany", howMany, 1, MOST_HELPERS);
            return all;
        }

        private void limit(List<GameFoe.Limit> all, String field, float value, float least, float most) {
            if (uses(field)) GameFoe.beyond(all, field, value, least, most);
        }
    }

    Shape shape() {
        return Shape.of(shape);
    }

    /** Whether a value means something with its shape. */
    boolean uses(String field) {
        Shape shape = shape();
        return switch (field) {
            case "range" -> shape != Shape.AROUND;
            case "radius" -> shape != Shape.AHEAD && shape != Shape.LINE && shape != Shape.DASH;
            case "width" -> shape == Shape.LINE || shape == Shape.DASH;
            case "howMany", "throwsItem", "speed" -> shape == Shape.THROWN;
            case "height" -> shape == Shape.LEAP;
            case "back", "safe" -> shape == Shape.DASH || shape == Shape.LEAP;
            case "stays" -> shape == Shape.POINTER;
            case "agile" -> does != null && does.stream().anyMatch(effect -> effect.does() == Does.CALL);
            default -> true;
        };
    }

    private static float furthest(Shape shape) {
        return switch (shape) {
            case AHEAD -> 6;
            case DASH, LEAP, BLINK -> 10;
            case POINTER -> 12;
            default -> 20;
        };
    }

    /** Without a circle, what flies only reaches what it hits. */
    private static float smallest(Shape shape) {
        return shape == Shape.THROWN ? 0 : 0.8f;
    }

    /** A copy with values that a match can stand, because the file may say anything. */
    GameAbility checked() {
        GameAbility usual = new GameAbility(), made = new GameAbility();
        Shape shape = shape();
        made.name = HeroKind.shorter(ScriptNews.clean(Foe.text(name)), MAX_NAME);
        made.text = HeroKind.shorter(ScriptNews.clean(Foe.text(text)), MAX_TEXT);
        Goods picture = Goods.of(Foe.text(item).strip()), flies = Goods.of(Foe.text(throwsItem).strip());
        made.item = picture == null ? usual.item : picture.id;
        made.cost = Foe.limit(cost, 0, 1000, usual.cost);
        made.rest = Foe.limit(rest, 0.3f, 120, usual.rest);
        made.prepare = Foe.limit(prepare, 0, 5, 0);
        made.shape = shape.name();
        made.range = Foe.limit(range, 1, furthest(shape), usual.range);
        made.radius = Foe.limit(radius, smallest(shape), 8, usual.radius);
        made.width = Foe.limit(width, 0.5f, 6, usual.width);
        made.howMany = Math.clamp(howMany, 1, 9);
        made.throwsItem = flies == null ? usual.throwsItem : flies.id;
        made.speed = Foe.limit(speed, 4, 30, usual.speed);
        made.height = shape == Shape.LEAP ? Foe.limit(height, 0, 4, 0) : 0;
        made.back = uses("back") && back;
        made.safe = uses("safe") && safe;
        made.stays = shape == Shape.POINTER ? Foe.limit(stays, 0, 20, 0) : 0;
        if (does != null) for (Effect effect : does) if (effect != null && made.does.size() < MOST_EFFECTS) made.does.add(effect.checked());
        made.agile = agile;
        made.particles = Foe.text(particles).strip();
        String heard = ScriptNews.sound(Foe.text(sound).strip());
        made.sound = heard == null ? "" : heard;
        return made;
    }

    List<GameFoe.Limit> impossible() {
        List<GameFoe.Limit> all = new ArrayList<>();
        Shape shape = shape();
        GameFoe.beyond(all, "cost", cost, 0, 1000);
        GameFoe.beyond(all, "rest", rest, 0.3f, 120);
        GameFoe.beyond(all, "prepare", prepare, 0, 5);
        limit(all, "range", range, 1, furthest(shape));
        limit(all, "radius", radius, smallest(shape), 8);
        limit(all, "width", width, 0.5f, 6);
        limit(all, "howMany", howMany, 1, 9);
        limit(all, "speed", speed, 4, 30);
        limit(all, "height", height, 0, 4);
        limit(all, "stays", stays, 0, 20);
        return all;
    }

    private void limit(List<GameFoe.Limit> all, String field, float value, float least, float most) {
        if (uses(field)) GameFoe.beyond(all, field, value, least, most);
    }

    boolean does(Does wanted) {
        for (Effect effect : does) if (effect.does() == wanted) return true;
        return false;
    }

    /** Whether something of it is for the enemies. */
    boolean fights() {
        for (Effect effect : does) if (!effect.friendly() && effect.does() != Does.SIGNAL) return true;
        return false;
    }

    // ---- As any other ability. Only for a checked one ----

    @Override
    public int number() {
        return number;
    }

    @Override
    public String id() {
        return name;
    }

    @Override
    public String title() {
        return name;
    }

    @Override
    public String text() {
        return text;
    }

    @Override
    public String item() {
        return item;
    }

    @Override
    public float cost() {
        return cost;
    }

    @Override
    public float rest() {
        return rest;
    }

    @Override
    public float prepare() {
        return prepare;
    }

    @Override
    public float speed() {
        Shape shape = shape();
        return shape == Shape.DASH || shape == Shape.LEAP ? range / seconds() : 0;
    }

    /** A high jump takes as long as it takes to come down again. */
    @Override
    public float seconds() {
        Shape shape = shape();
        if (shape != Shape.DASH && shape != Shape.LEAP) return 0;
        return Math.max(Math.max(QUICKEST, range / RUNS), PlayerMotion.air(height));
    }

    @Override
    public float blink() {
        return shape() == Shape.BLINK ? range : 0;
    }

    @Override
    public float height() {
        return height;
    }

    @Override
    public boolean back() {
        return back;
    }

    @Override
    public boolean safe() {
        return safe;
    }

    // ---- Signals ----

    @Override
    public List<String> sends() {
        Set<String> all = new LinkedHashSet<>();
        for (Effect effect : does) if (effect.does() == Does.SIGNAL) all.addAll(SignalUser.names(effect.signal));
        return List.copyOf(all);
    }

    @Override
    public void rename(Map<String, String> names) {
        for (Effect effect : does) effect.signal = SignalUser.renamed(effect.signal, names);
    }

    private static List<String> names(Enum<?>[] all) {
        List<String> names = new ArrayList<>();
        for (Enum<?> each : all) names.add(each.name().charAt(0) + each.name().substring(1).toLowerCase(Locale.ROOT));
        return List.copyOf(names);
    }
}
