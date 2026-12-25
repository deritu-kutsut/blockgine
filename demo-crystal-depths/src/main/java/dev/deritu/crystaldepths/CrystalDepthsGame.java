package dev.deritu.crystaldepths;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.logic.Cutscene;
import dev.deritu.blockgine.logic.Downpour;
import dev.deritu.blockgine.logic.LevelLogic;
import dev.deritu.blockgine.logic.MovingPart;
import dev.deritu.blockgine.logic.Pushable;
import dev.deritu.blockgine.logic.ScriptWorld;
import dev.deritu.blockgine.logic.SignalUser;
import dev.deritu.blockgine.logic.SkyClock;
import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.Tasks;
import dev.deritu.blockgine.minecraft.Mobs;
import dev.deritu.blockgine.minecraft.ParticleSheet;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.net.NetGame;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.physics.Volume;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.script.ScriptException;
import dev.deritu.blockgine.script.Thing;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.joml.Vector3f;

/** The rules of Crystal Depths. Only the server runs them, also in single player. */
public final class CrystalDepthsGame implements NetGame {
    public static final String VERSION = "crystal-depths 0.22.0";
    public static final int ATTACK = 1, SPIN = 2, POTION = 4, INTERACT = 8, DODGE = 16, SECOND = 1 << 24, DIVE = 1 << 26, JUMP = 1 << 27;
    public static final int MAX_POTIONS = 9;
    private static final float POTION_HEALS = 40;
    private static final System.Logger LOG = System.getLogger("Blockgine/CrystalDepths");
    /** Seconds under water without breathing, how much each second without air takes, between two wounds of a liquid, and that lava leaves somebody burning. */
    static final float AIR = 15, DROWNS = 10, SOAK_BEAT = 0.5f, LAVA_BURNS = 4;
    /** How high the eyes are. */
    static final float EYES = 1.55f;
    static final int PLAYING = 0, WON = 1, LOST = 2;
    static final float SPIN_COST = 30, SPIN_RADIUS = 3.2f, SLAM_RADIUS = 4.5f, INTERACT_RANGE = 2.6f;
    /** What the shrines sell, in the order of {@link #level}. */
    static final List<String> SHRINES = List.of("shrine_might", "shrine_vigor", "shrine_spirit");
    static final int FIRST_DOOR = 500, FIRST_BARREL = 700, MAX_BARRELS = 200;
    /** What a level may have of its own. Together with all the rest it still fits in a message, see {@link dev.deritu.blockgine.net.Message#MAX_ENTITIES}. */
    static final int MAX_FOES = 200, MAX_ITEMS = 200;
    /** How scripts and saves call the enemies of the waves, before their number. */
    private static final String WAVE = "wave ";
    /** Those of the waves that are there at once. The others wait. */
    private static final int MOST_OF_WAVES = 40;
    /** With something to defend, how near a player has to be for an enemy to go for them instead. */
    private static final float DISTRACTS = 4;
    /** Enemies that others called and that are there at once, of all of them together. */
    private static final int MAX_HELPERS = 40;
    /** What is left of a wound behind a shield. */
    private static final float SHIELDED = 0.4f;
    /** How near those go that have to touch somebody, and the seconds that a text of a boss stays. */
    private static final float CLOSE = 2.5f, SAYS = 5;
    private static final int MAX_SHOTS = 500, MAX_LOOT = 1000, MAX_SIGNALS = 100;
    /** Things of the players in the air, and items that fall from enemies and barrels before the floor is full. */
    private static final int MAX_THROWN = 100, MAX_MARKS = 100, MAX_GOODS = 80;
    /** The furthest that a level may put something, the same as {@link dev.deritu.blockgine.scene.SceneSerializer} takes for a value. */
    private static final float FURTHEST = 1_000_000;
    private static final int PRICE = 20, MIGHT = 5, VIGOR = 20, SPIRIT = 3, NOVA = 10;
    /** Seconds to follow one blow with the next, how much more the third one and the one all around hurt, and the seconds of a blow that upgrades count for one. */
    private static final float COMBO_SECONDS = 0.9f, FINISHER = 1.8f, SPIN_POWER = 1.75f, USUAL_BLOW = 0.45f;
    /** What the abilities of {@link Ability} take from an enemy, before the upgrades, and the metres that they reach. */
    static final float VOLLEY_DAMAGE = 14, FIREBALL_DAMAGE = 42, BASH_DAMAGE = 18, LEAP_DAMAGE = 15, LEAP_RADIUS = 2.8f, CRY_RADIUS = 5, RETREAT_RADIUS = 4, STAND_RADIUS = 7;
    static final float CRY_SECONDS = 7, STAND_SECONDS = 6;
    /** Circles and helpers of all the players at once, and the seconds between two times that a circle does its thing. */
    private static final int MAX_ZONES = 16, MAX_ALLIES = 12;
    private static final float ZONE_BEAT = 1;
    /** Of those that a hero calls: metres from which they go for an enemy, how fast they are, and seconds between two blows. */
    private static final float ALLY_SEES = 9, ALLY_SPEED = 5, ALLY_REST = 1;
    /** Half of the arc in which an ability reaches those in front, and how fast a push is. */
    private static final float AHEAD = 1.05f, PUSHES = 12;
    /** Metres that a rival is pushed and seconds that they are stunned at most. */
    private static final float FURTHEST_PUSH = 5, LONGEST_STUN = 1.5f;
    /** Metres from which a thing on the floor is taken. */
    private static final float TAKE = 1.2f;
    static final float THROW_SPEED = 14, ARROW_SPEED = 22, TOTEM_HEALTH = 40;
    /** Seconds between two beats of what lasts, for a hero and for an enemy. */
    private static final float HERO_BEAT = 1, ENEMY_BEAT = 0.5f;
    /** Health in each second, for each level: what regeneration gives, and what poison, the wither and fire take from a hero and from an enemy. */
    private static final float REGENERATES = 2, POISONS = 2, WITHERS = 3, BURNS = 3, POISONS_ENEMY = 4, WITHERS_ENEMY = 6, BURNS_ENEMY = 6;
    /** Health that thorns take for each level of all that is worn, and what a level of looting adds to the coins and to the luck of an enemy leaving something. */
    private static final float THORNS = 2, LOOTS = 0.2f, FINDS = 0.1f;
    /** What the numbers of villagers and tables begin with, between those of the shrines and of the barrels. */
    /** What the entity of somebody to talk to is called, before the number of its object. */
    static final String TALKER = "talker:";
    static final int FIRST_MERCHANT = 620, FIRST_TABLE = FIRST_MERCHANT + Orders.MERCHANTS, FIRST_TALKER = FIRST_BARREL + MAX_BARRELS;
    /** Seconds of play between two saves half way, the most that a crash can take. */
    static final float SAVE_SECONDS = 10;
    /** Players who left and are remembered. */
    static final int MAX_ABSENT = 16;
    /** Metres. Something further than this from where it began, or a player that much higher than the entrance, comes from a damaged save. */
    private static final float ASTRAY = 1000;
    /** The first moment of a scene cannot skip it: whoever presses the key then wanted something else. */
    static final float NO_SKIP = 0.5f;
    /** Ticks without news of a player after which the others do not wait for them. */
    private static final int SILENT = 60;
    /** So many falls so near each other are being stuck, and for how long the players are told that they may lower the difficulty. */
    static final int STUCK_FALLS = 3;
    static final float STUCK_RADIUS = 14, STUCK_SECONDS = 20;
    /**
     * With a companion on their feet, a fallen player may wait this long for them instead of the time that the game says, which is still how soon they can
     * choose to go back to the door. Raising takes these seconds next to them, without fighting, and gives this part of the health.
     */
    /** Seconds between two places where somebody may come back to. */
    private static final float STANDS = 0.5f;
    static final float HELP_SECONDS = 12, RAISE_SECONDS = 2.5f, RAISE_RANGE = 2.2f, RAISED_HEALTH = 0.5f;
    /** Seconds that nothing hurts who has just been raised, and who has just come back from a broken connection, or until they attack. */
    private static final float SAFE_RAISED = 1.5f, SAFE_BACK = 2;
    /** Ticks until coming back gives those seconds again. */
    private static final int SAFE_AGAIN = 600;
    /** Seconds that the key for raising counts after a command, because the commands of a guest do not come evenly. */
    private static final float HELD = 0.2f;
    /** The furthest from a player that a mark of theirs may be, in metres. */
    private static final float MARK_RANGE = 60;

    /** What an enemy is made of. {@code potion} is how often it drops one, {@code goods} how often an item, and {@code foe} is null for those that come with the game. */
    record Kind(String type, float health, float damage, float speed, float range, float windup, float cooldown, int coins, float potion, float goods,
                        boolean shoots, boolean boss, float width, float height, Foe foe, int entity, Nature nature) {
        static final Kind MINION = new Kind("minion", 40, 8, 3.2f, 1.6f, 0.4f, 1.3f, 5, 0.35f, 0.5f, false, false, 0.8f, 1.8f, null, 0, Nature.of("zombie"));
        static final Kind WARRIOR = new Kind("warrior", 90, 16, 2.6f, 2, 0.55f, 1.8f, 12, 1, 0.8f, false, false, 0.8f, 1.8f, null, 0, Nature.of("wither_skeleton"));
        static final Kind MAGE = new Kind("mage", 50, 12, 2.8f, 9, 0.5f, 2.2f, 10, 0.35f, 0.8f, true, false, 0.8f, 1.8f, null, 0, Nature.of("evoker"));
        /** Its slam, its anger and what happens when it falls are only its own. */
        static final Kind GOLEM = new Kind("golem", 500, 28, 2.4f, 3.4f, 0.6f, 2.2f, 100, 0.35f, 1, false, true, 1.8f, 3, null, 0, Nature.of("iron_golem"));

        static Kind of(Spawner spawner) {
            return switch (spawner.kind.toLowerCase(java.util.Locale.ROOT)) {
                case "minion" -> MINION;
                case "warrior" -> WARRIOR;
                case "mage" -> MAGE;
                case "golem" -> GOLEM;
                default -> throw new IllegalArgumentException("There is no enemy called " + spawner.kind);
            };
        }

        static Kind of(Foe made) {
            Foe foe = made.checked();
            // Without coins its author wants it to leave nothing.
            return new Kind(Foe.TYPE + made.entity().id(), foe.health, foe.damage, foe.speed, foe.range, foe.windup, foe.cooldown, foe.coins, 0, foe.coins > 0 ? 0.5f : 0,
                    foe.shoots, foe.boss, foe.width, foe.height, foe, made.entity().id(), Nature.of(made));
        }
    }

    /** Something that waits for a signal. {@code left} are enemies of rooms left behind, that only have their own signal to give. */
    private record Ambush(Component what, Set<String> on, boolean boss, boolean left) {}

    /** Anything the clients see. */
    private class Actor {
        final int id;
        final String type;
        final Body body;
        float yaw, health = 1;
        String animation;
        int animationStart = tick;
        /** Until then the animation is not replaced by idle or run. */
        float busy;
        /** What lasts for a while on a hero or an enemy. */
        final Statuses statuses = new Statuses();

        Actor(int id, String type, Body body, String animation) {
            this.id = id;
            this.type = type;
            this.body = body;
            this.animation = animation;
        }

        /** The way to this one for those that go as a {@link Gait} says. Null while nobody does. */
        private Map<Ways, Ways.Trail> strides;

        Ways.Trail to(Ways ways) {
            if (strides == null) strides = new HashMap<>();
            return strides.computeIfAbsent(ways, key -> key.trail(POINTS));
        }

        void animate(String name, boolean restart) {
            if (name.equals(animation) && !restart) return;
            animation = name;
            animationStart = tick;
        }

        void act(String name, float seconds) {
            animate(name, true);
            busy = seconds;
        }

        String type() {
            return type;
        }

        EntityState state(float shownHealth) {
            Vector3f p = body.position;
            return new EntityState(id, type(), p.x, p.y, p.z, yaw, body.velocity.y, animation, animationStart, shownHealth);
        }
    }

    /** Whom or what the enemies go for. */
    private abstract class Prey extends Actor {
        /** The ways that lead there, by the size of who comes. */
        final Map<Ways, Ways.Trail> trails = new HashMap<>();
        /** How much further from its middle it is hit than a hero. */
        final float wide;

        Prey(int id, String type, Body body, String animation, float wide) {
            super(id, type, body, animation);
            this.wide = wide;
        }

        /** Where somebody goes to get there. */
        Vector3f at(Enemy who) {
            return body.position;
        }

        Ways.Trail trail(Ways ways, Enemy who) {
            return trails.computeIfAbsent(ways, key -> key.trail(POINTS));
        }
    }

    /** One of the things to defend. The clients know its place from the level, and its health from the stats. */
    private final class Post extends Prey {
        final Quest.Ward ward;
        /** Where there is room around it, and a way to each one. It may be solid, and then nobody walks to its middle. */
        final List<Vector3f> sides = new ArrayList<>();
        final List<Map<Ways, Ways.Trail>> around = new ArrayList<>();

        Post(Quest.Ward ward) {
            super(0, "guarded", ward.body, "idle", ward.body.width / 2 - 0.4f);
            this.ward = ward;
            Body foot = new Body(0.8f, 1.8f);
            for (int i = 0; i < 8; i++) {
                float turn = (float) Math.PI * 2 * i / 8, away = body.width / 2 * (i % 2 == 0 ? 1 : 1.3f) + 0.7f;
                foot.position.set(body.position).add((float) Math.sin(turn) * away, 0.05f, (float) Math.cos(turn) * away);
                if (!world.free(foot.box()) || !stands(foot)) continue;
                sides.add(new Vector3f(foot.position));
                around.add(new HashMap<>());
            }
        }

        /** A little around it, because its solid box stops a shot, and up to where shots fly. */
        boolean touches(Body shot) {
            return Box.centered(body.position.x, body.position.y, body.position.z, body.width + 0.5f, Math.max(2, body.height), body.width + 0.5f).overlaps(shot.box());
        }

        @Override
        Vector3f at(Enemy who) {
            return sides.isEmpty() ? body.position : sides.get(who.id % sides.size());
        }

        @Override
        Ways.Trail trail(Ways ways, Enemy who) {
            return sides.isEmpty() ? super.trail(ways, who) : around.get(who.id % sides.size()).computeIfAbsent(ways, key -> key.trail(POINTS));
        }
    }

    private final class Player extends Prey implements Story.Hero {
        final Story.Mind mind = new Story.Mind();
        /** Seconds in which they do not see far. */
        float dark;
        float mana = 100, attackCooldown, potionCooldown, respawn, strike = -1, idle, comboTime;
        int coins, potions, combo;
        /** What this one did in the match, for the statistics on its computer: health taken from enemies and bargains closed. */
        float dealt;
        int deals;
        boolean spinning, finisher;
        /** What they are, and what they got better at. */
        HeroKind kind = kinds.getFirst();
        Growth growth = new Growth();
        /** What they were in the level before, for the next one when this has nothing to choose. */
        String called;
        /** Has not said yet what kind of hero to be. Meanwhile they stand at the entrance, and the match is not for them. */
        boolean choosing;
        final PlayerMotion.Skills skills = new PlayerMotion.Skills();
        /** Whom the shield already ran over, and the seconds in which the enemies near only go for this one. */
        final Set<Actor> bashed = new HashSet<>();
        float stand;
        /** Metres to where the pointer was, or 0, and what a shield of an ability still stops and for how long. */
        float pointed, guard, guardLeft;
        /** The one that is on its way. Another weapon in the hand does not change it. */
        Powers.Blow blow = Powers.FIST;
        /** What gives that blow, or null for the bare hand. */
        Ware weapon;
        Bag bag;
        BitSet found = new BitSet();
        final PlayerMotion.Dodge dodge = new PlayerMotion.Dodge();
        int lastButtons;
        /** Where they are in this tick. */
        int room;

        final String name;
        /** What scripts call them: their name, that somebody else may have too. */
        final Thing thing;
        String key = "";
        /** Ticks until they hear of something and the match hears what they do about it. */
        int delay;
        /** Nobody is at the controls: the connection broke. */
        boolean away;
        /** Seconds in which nothing hurts them. */
        float safe;
        /** The rival who hurt them last, and the seconds in which a fall is still because of that one. */
        int hurtBy;
        float hurtLeft;
        /** Since they fell: the seconds, how much of being raised is done, in seconds, and for how long more somebody is at it. */
        float down, raise, helped;
        /** Whoever is raising them. */
        int helper;
        /** What they lost with the fall, and whether they fell out of the level or asked to go back to the door. */
        int lost;
        /** The tick when a broken connection last gave them some seconds. */
        int safeAt = -SAFE_AGAIN;
        boolean out, asked;
        /** Wants to skip the scene that is on. */
        boolean skips;
        /** The tick of their last command. Whoever does not answer has no say. */
        int heard = tick;

        /** Seconds of air left under water, and until a liquid hurts again. */
        float air = AIR, soaked, drowned;
        /** Since the last wound, and while nothing hurts after one that always takes the same, see {@link GameRules#even}. */
        float calm = GameRules.CALM, mercy;
        /** Where they stood some moments ago, before whatever made them fall, or null. The other one is from later, and takes its place. */
        Vector3f stood, stands;
        float standing;

        Player(int id, String name) {
            super(id, Look.HERO, PlayerMotion.body(), "idle", 0);
            skills.all = abilities;
            this.name = name;
            thing = named(name);
            growth.rules = rules;
            PlayerMotion.follow(rules, goal, body, skills);
            be(kind);
        }

        @Override
        public Body body() {
            return body;
        }

        @Override
        public Story.Mind mind() {
            return mind;
        }

        @Override
        public int coins() {
            return coins;
        }

        @Override
        public int has(String item) {
            String common = common(item);
            Ware ware = common == null ? item(item, goods) : null;
            return common != null ? common.equals("coin") ? coins : potions : ware == null ? 0 : bag.carried(ware.goods());
        }

        @Override
        public void take(String item, int count) {
            String common = common(item);
            Ware ware = common == null ? item(item, goods) : null;
            if ("coin".equals(common)) coins = Math.max(0, coins - count);
            else if (common != null) potions = Math.max(0, potions - count);
            else if (ware != null) bag.lose(ware.goods(), count);
        }

        /** What does not fit falls on the floor. */
        @Override
        public void give(String item, int count) {
            String common = common(item);
            Ware ware = common == null ? item(item, goods) : null;
            if ("coin".equals(common)) pay(count);
            else if (common != null) {
                if (!rules.potions) return;
                int more = Math.min(count, MAX_POTIONS - potions);
                potions += more;
                if (more > 0) event("potion", this, more);
            } else if (ware != null) {
                int most = ware.goods().stack;
                for (int left = Math.min(count, Orders.BAG * most); left > 0; left -= most) CrystalDepthsGame.this.give(this, ware, Math.min(left, most));
            }
        }

        @Override
        public void pay(int more) {
            if (!rules.coins) return;
            int before = coins;
            coins = Math.clamp((long) coins + more, 0, Progress.MAX_COINS);
            if (coins > before) event("coin", this, coins - before);
        }

        /** With all its health and its mana. */
        void be(HeroKind kind) {
            this.kind = kind;
            for (int i = 0; i < skills.has.length; i++) skills.has[i] = kind.ability(i);
            skills.stop();
            learned();
            health = maxHealth();
            mana = maxMana();
        }

        /** After each improvement. The spin rests as a blow. */
        void learned() {
            for (int i = 0; i < skills.has.length; i++) skills.again[i] = skills.has[i] == null || skills.has[i] == Ability.SPIN ? 0 : skills.has[i].rest() * growth.less(Boon.HASTE);
        }

        float maxHealth() {
            return kind.health + VIGOR * progress.vigor + growth.sum(Boon.VITALITY) + (bag == null ? 0 : bag.health());
        }

        float maxMana() {
            return kind.mana + growth.sum(Boon.RESERVE);
        }

        /** Mana in each second. */
        float recovery() {
            return (kind.recovery + growth.sum(Boon.CLARITY) + SPIRIT * progress.spirit) * (statuses.has(Status.HUNGER) ? 0.5f : 1);
        }

        float pace() {
            return kind.speed * growth.more(Boon.SWIFTNESS) * statuses.speed() * bag.pace();
        }

        /** What an ability takes from an enemy. */
        float power(float damage) {
            return (damage + MIGHT * progress.might) * statuses.strength() * growth.more(Boon.MASTERY);
        }

        /** Whether nothing reaches them, for as long as it lasts. */
        boolean slips() {
            return dodge.active() || skills.slips();
        }

        void carry(String bag, String found) {
            this.bag = Bag.read(bag, goods);
            this.found = Progress.bits(found);
            for (int slot = 0; slot < Orders.SLOTS; slot++) if (this.bag.many(slot) > 0 && this.bag.at(slot).own == null) this.found.set(this.bag.at(slot).number);
        }

        @Override
        String type() {
            return bag.look().of(kinds.indexOf(kind)).type();
        }

        @Override
        public boolean alive() {
            return health > 0;
        }

        /** Alive and at the controls, with a hero. The others are neither hurt nor chased, and take nothing. */
        boolean here() {
            return alive() && !away && !choosing;
        }
    }

    private final class Enemy extends Actor {
        final Kind kind;
        /** Its entity in the level, or 0. */
        final int from;
        /** What scripts call it, the same after a save. */
        final Thing thing;
        final int room;
        float maxHealth, cooldown = 0.6f, windup = -1, sidestep, sideSign = 1, asleep = 1.3f, dead = -1;
        boolean active, enraged;
        final List<Move> moves;
        /** What it warns of, until the blow, or null when it is its usual one. */
        Move move;
        /** Seconds left of running along its line, and whom it already ran over. */
        float dash;
        final Set<Prey> run = new HashSet<>();
        /** What the own item in its hand leaves on who is hit. */
        final List<Brew.Dose> held;
        /** What a game says of it, or null. All below is only for those. */
        final GameFoe own;
        /** How many of its phases began, and how fast it is since the last one. */
        int phase;
        float pace = 1;
        /** What it warns of or is doing, and the last one that it began. */
        GameFoe.Attack using, last;
        final int[] used;
        /** The key of who called it, or null. */
        String caller;
        /** Seconds left of a shield, and of a leap with its way. */
        float shield, leap, leapX, leapZ;
        /** Seconds left of being pushed. */
        float pushed, pushX, pushZ;
        /** Seconds until a liquid hurts it again. */
        float soaked;
        /** The level of looting of the last weapon that hit it. */
        int looting;
        /** Who hurt it last, or null. What burns it later is also of that one. */
        Player by;
        /** One of a wave, that knows where the players are. */
        final boolean hunts;
        /** Where it goes first to get around what is in the way, or null, and the seconds until it looks again. */
        Vector3f turnAt;
        float look;
        /** Null for one that only walks, as they all did. */
        Strides strides;

        Enemy(int id, Kind kind, int from, int room, String key) {
            super(id, kind.type, new Body(kind.width, kind.height), "sleep");
            body.climbs = true;
            this.from = from;
            thing = new Thing(Thing.Kind.ENEMY, key);
            hunts = key.startsWith(WAVE);
            this.kind = kind;
            this.room = room;
            held = kind.foe == null ? List.of() : Powers.leaves(goods.find(kind.foe.holds));
            moves = kind == Kind.GOLEM ? List.of(Move.SLAM) : kind.foe == null ? List.of() : Move.list(kind.foe.moves);
            maxHealth = health = kind.health * (1 + 0.35f * progress.depth) * difficulty.health;
            own = kind.foe == null ? null : foes.find(kind.foe.kind);
            used = new int[own == null ? 0 : own.moves.size()];
        }

        /** Where a save has it: one in the air, where it jumped from. */
        Vector3f stands() {
            return strides == null ? body.position : strides.safe();
        }
    }

    private final class Shot extends Actor {
        final float damage;
        /** What it leaves on whoever it hits. */
        final List<Brew.Dose> gives;
        float life = 3;

        Shot(int id, String type, float damage, List<Brew.Dose> gives) {
            super(id, type, new Body(0.4f, 0.4f), "idle");
            this.damage = damage;
            this.gives = gives;
            body.gravity = false;
            body.solid = false;
        }
    }

    /** A circle on the floor that hurts after a moment, and some of them for a while. */
    private final class Mark extends Actor {
        final float radius, damage;
        float delay, life, beat;
        /** Who made it, or null, and what it leaves on who it hits. */
        Enemy by;
        List<Brew.Dose> gives = List.of();

        Mark(String type, Vector3f at, float radius, float damage, float delay, float life) {
            super(nextId++, type, new Body(radius * 2, 0.1f), "warning");
            this.radius = radius;
            this.damage = damage;
            this.delay = delay;
            this.life = life;
            body.position.set(at);
        }
    }

    /** Something that a player threw, or an arrow. */
    private final class Thrown extends Actor {
        final Player owner;
        final Powers.Toss toss;
        /** What an own item leaves on whoever it hits. */
        final List<Brew.Dose> leaves;
        float life = 1.2f;
        /** The ability of a game that threw it, or null, and whether it is the first of those that it threw. */
        GameAbility cast;
        boolean first;

        Thrown(int id, Player owner, Ware ware, Powers.Toss toss) {
            super(id, Look.THROWN + ware.code(), new Body(0.4f, 0.4f), "idle");
            this.owner = owner;
            this.toss = toss;
            leaves = Powers.leaves(ware.goods());
            body.gravity = false;
            body.solid = false;
        }

        /** From the floor up, or it would fly over whoever is short. */
        boolean touches(Actor other) {
            return other.body.box().over(body.box()) && other.body.position.y < body.position.y + 0.4f && other.body.position.y + other.body.height > body.position.y - 0.9f;
        }
    }

    /** Where an ability of a game goes on for a while. */
    private final class Zone extends Actor {
        final Player owner;
        final GameAbility cast;
        float life, beat = ZONE_BEAT;

        Zone(Player owner, GameAbility cast, Vector3f at) {
            super(nextId++, Look.ZONE + cast.number(), new Body(cast.radius * 2, 0.1f), "idle");
            this.owner = owner;
            this.cast = cast;
            life = cast.stays;
            body.position.set(at);
        }
    }

    /** Somebody that an ability of a game called. Nobody goes for it, and it leaves by itself. */
    private final class Ally extends Actor {
        final Player owner;
        final GameAbility cast;
        final GameAbility.Effect effect;
        float life, rest = ALLY_REST / 2;
        /** Null for one that only walks. */
        Strides strides;
        /** Whether it is with its hero, and not after an enemy. */
        boolean alone;

        Vector3f stands() {
            return strides == null ? body.position : strides.safe();
        }

        Ally(Player owner, GameAbility cast, GameAbility.Effect effect, Body body) {
            super(nextId++, Look.ALLY + effect.calls, body, "idle");
            this.owner = owner;
            this.cast = cast;
            this.effect = effect;
            life = effect.seconds;
            body.climbs = true;
            body.solid = false;
        }
    }

    private final class Loot extends Actor {
        /** How many coins, or how many of the item. */
        int coins;
        /** Null when it is something of the game. */
        final Ware ware;
        /** Whoever dropped it, until they step away, and how many of these were already in some bag: nobody collects them twice. */
        Player shy;
        int old;
        float age;

        Loot(int id, String type, int coins) {
            super(id, type, new Body(0.5f, 0.5f), "idle");
            this.coins = coins;
            ware = goods.ware(type, Look.DROP);
            body.solid = false;
        }
    }

    /** Made in the editor. It stays where it was put, and the clients only know of it while it can be taken. */
    private final class Item extends Actor {
        final int from;
        final Pickup gift;
        final boolean key;
        /** Only its signal is left. */
        final boolean empty;
        /** Seconds until it is there, 0 while it is, or less than 0 when it never comes back. */
        float away;

        Item(int id, Pickup made, boolean onlySignal) {
            super(id, Pickup.TYPE + made.entity().id(), new Body(0.5f, 0.5f), "idle");
            from = made.entity().id();
            gift = made.checked(CrystalDepthsGame.this.goods);
            key = !gift.sends().isEmpty();
            empty = onlySignal;
            if (onlySignal) {
                gift.coins = gift.potions = 0;
                gift.item = "";
                gift.health = 0;
            }
            body.position.set(place(made.entity()));
            yaw = turned(made.entity());
        }

        /** An item with nothing at all can be taken too, but one that gives something waits for whoever can use it. */
        boolean usefulTo(Player player) {
            Goods goods = gift.goods(CrystalDepthsGame.this.goods);
            if (gift.coins > 0 || key || gift.potions == 0 && gift.health == 0 && goods == null) return true;
            return goods != null && player.bag.room(Ware.of(goods)) > 0 || gift.potions > 0 && player.potions < MAX_POTIONS || gift.health > 0 && player.health < player.maxHealth();
        }

        boolean reachedBy(Player player) {
            // From the closest point of the height of the player, or things on a shelf would be taken from below.
            float up = body.position.y - Math.clamp(body.position.y, player.body.position.y, player.body.position.y + player.body.height);
            return Math.hypot(distance(player.body, body), up) <= gift.radius;
        }
    }

    private final class Door extends Actor {
        final PhysicsWorld.Collider collider;

        Door(int id, float x, float y, float z, float yaw, PhysicsWorld.Collider collider) {
            super(id, "door", new Body(1, 1), "closed");
            this.collider = collider;
            this.yaw = yaw;
            body.position.set(x, y, z);
        }

        void open() {
            collider.enabled = false;
            animate("open", false);
        }
    }

    /** Breaks with one blow. The clients know that it is gone because it is no longer sent. */
    private final class Barrel extends Actor {
        final int from;
        final PhysicsWorld.Collider collider;

        Barrel(int id, int from, Vector3f at, PhysicsWorld.Collider collider) {
            super(id, "barrel", new Body(1.4f, 2), "idle");
            this.from = from;
            this.collider = collider;
            body.position.set(at);
        }
    }

    /** Sells one kind of upgrade once its room is quiet. */
    private final class Shrine extends Actor {
        final int room, kind;

        Shrine(int kind, int room, Vector3f at) {
            super(610 + kind, SHRINES.get(kind), new Body(1, 1), "idle");
            this.kind = kind;
            this.room = room;
            body.position.set(at);
        }
    }

    /** Trades once its room is quiet. */
    private final class Trader extends Actor {
        final int from, index, room;
        final List<Trades.Offer> offers;

        Trader(int index, Merchant made) {
            super(FIRST_MERCHANT + index, Merchant.TYPE + made.entity().id(), new Body(0.8f, 1.8f), "idle");
            from = made.entity().id();
            this.index = index;
            room = rooms.of(made.entity());
            offers = Trades.of(made, goods);
            body.position.set(place(made.entity()));
            yaw = turned(made.entity());
        }

        int stock(int offer) {
            return Math.max(0, offers.get(offer).stock() - stocks.taken(from, offer));
        }
    }

    /** Enchants once its room is quiet. */
    /** Somebody to talk to. */
    private final class Speaker extends Actor {
        final Talker who;
        final int room;

        Speaker(int index, Talker who) {
            super(FIRST_TALKER + index, TALKER + who.entity().id(), new Body(0.8f, 1.8f), "idle");
            this.who = who;
            room = rooms.of(who.entity());
            body.position.set(place(who.entity()));
            yaw = turned(who.entity());
        }
    }

    private final class Table extends Actor {
        final int index, room;
        final Enchanter gift;

        Table(int index, Enchanter made) {
            super(FIRST_TABLE + index, Enchanter.TYPE + made.entity().id(), new Body(1, 1), "idle");
            this.index = index;
            room = rooms.of(made.entity());
            gift = made.checked();
            body.position.set(place(made.entity()));
            yaw = turned(made.entity());
        }
    }

    /** Of a level with areas: further up or down than this is another floor, and a hand does not get there. */
    private static final float STOREY = 2.5f;
    /** Of the same levels: steps that enemies may try in a tick to find their way, points of each way, ticks between two looks at a level that moves, and seconds between two decisions of an enemy. */
    private static final int STEPS = 300, POINTS = 6000, CHANGES = 60;
    /** The same for all those that jump, climb or swim together, and how many kinds of them have a way of their own. Any more only walk. */
    private static final int HOPS = 2000, IDLE = 60, MAX_GAITS = 16;
    private static final float LOOK = 0.25f;
    static final int VISITED_BITS = 20;

    private final Scene level;
    private final PhysicsWorld world;
    /** By the width of those who walk. */
    private final Map<Float, Ways> ways = new TreeMap<>();
    private final Map<Gait, Ways> gaits = new LinkedHashMap<>();
    /** The enemies that take room, for those that wait for each other. Made in each tick. */
    private final List<Body> crowd = new ArrayList<>();
    private final boolean moves;
    private final LevelLogic logic;
    private final boolean liquids, lava;
    /** Enemies, treasures and items that wait for a signal. */
    private final List<Ambush> ambushes = new ArrayList<>();
    /** Signals of enemies and items that did not go out yet, see {@link #announce}. */
    private final List<String> announced = new ArrayList<>();
    private int cleared;
    /** With areas, instead of the one before: the cleared rooms whose signal went out. */
    private long told;
    private final Map<Integer, Player> players = new LinkedHashMap<>();
    private final List<Enemy> enemies = new ArrayList<>();
    private final List<Shot> shots = new ArrayList<>();
    private final List<Mark> marks = new ArrayList<>();
    private final List<Thrown> thrown = new ArrayList<>();
    private final List<Zone> zones = new ArrayList<>();
    private final List<Ally> allies = new ArrayList<>();
    private final List<Loot> loot = new ArrayList<>();
    private final List<Item> items = new ArrayList<>();
    /** By their number in {@link Rooms#doors()}: in a row, the room that each one closes. */
    private final Map<Integer, Door> doors = new TreeMap<>();
    private final List<Barrel> barrels = new ArrayList<>();
    private final Shrine[] shrines = new Shrine[SHRINES.size()];
    private final List<Trader> traders = new ArrayList<>();
    private final List<Table> tables = new ArrayList<>();
    private final List<Speaker> speakers = new ArrayList<>();
    private final Story story;
    /** Nobody else can come, so the match waits while the player talks. */
    boolean alone;
    private final Stocks stocks;
    private final List<GameEvent> events = new ArrayList<>();
    private final Random random = new Random(11);
    private final Rooms rooms;
    private final Progress progress;
    private final Consumer<Progress> save;
    /** Null in the levels that only the crystal wins. */
    private final Goal goal;
    /** What the whole game is like. The level brings it. */
    private final GameRules rules;
    /** Whether nobody attacks, and whether the players hurt each other. */
    private final boolean peace, rivals;
    /** What it asks for besides signals, or null, and what the enemies go for then. */
    private final Quest quest;
    /** One team against another, or null where all are together. */
    private final Contest contest;
    private final List<Post> posts = new ArrayList<>();
    private final List<Advancement> advancements;
    /** What the players can be here, and whether the enemies give experience. */
    private final List<HeroKind> kinds;
    private final OwnAbilities abilities;
    /** The items of this game, with its own ones. */
    private final Items goods;
    private final OwnFoes foes;
    /** What the chest has for each player, or nothing when it is what it always had. */
    private List<Items.Thing> inside = List.of();
    private final boolean grows;
    /** What the last save had. */
    private Progress stored;
    /** The hash of the file of the level. Null when it is not known, and then only the room is saved. */
    private String file;
    /** Something worth a save happened in this tick. */
    private boolean unsaved;
    private float sinceSaved;
    /** Of a level that goes on: everything waits for the first player, or the platforms would leave without them. */
    private boolean frozen;
    private final boolean resumed;
    /** Players who left, and those of the save who did not come back yet. The host is the first. */
    private final List<Moment.Hero> absent = new ArrayList<>();
    /** Nobody has the coins and the bag of the save yet: they are for the first who comes. */
    private boolean unclaimed;
    /** Either may be missing: the altar only where a signal wins. */
    private Actor chest, altar;
    private boolean crystalShown;
    private Difficulty difficulty;
    /** Where the enemies felled somebody the last time, and how many times around there. */
    private final Vector3f stuckAt = new Vector3f();
    private int stuck;
    private float stuckLeft;
    private int tick, nextId = 100_000, state = PLAYING;
    /** How many enemies came that the level does not have. */
    private int called;

    /** {@code save} is called each time a room is cleared and when the game is won or lost. */
    public CrystalDepthsGame(Scene level, Progress start, Consumer<Progress> save) {
        this(level, null, start, save);
    }

    /**
     * Goes on where {@code start} was, also half way through the level if it was this one. A save that cannot be used loses only
     * that, and the players begin at the door of their room.
     */
    static CrystalDepthsGame open(AssetDatabase assets, Progress start, Consumer<Progress> save) {
        String file = AssetDatabase.hash(assets.read(ResourceId.parse(Level.SCENE)));
        try {
            CrystalDepthsGame game = new CrystalDepthsGame(DepthsAssets.level(assets), file, start, save);
            // Or every match would leave the same things.
            game.random.setSeed(System.nanoTime());
            return game;
        } catch (RuntimeException e) {
            if (start.moment == null) throw e;
            LOG.log(System.Logger.Level.WARNING, "The level cannot go on from the middle", e);
            return new CrystalDepthsGame(DepthsAssets.level(assets), file, start.fromTheRoom(), save);
        }
    }

    /** {@code file} is the hash of the file of the level. With it, {@code save} is also called every {@link #SAVE_SECONDS}. */
    CrystalDepthsGame(Scene level, String file, Progress start, Consumer<Progress> save) {
        this(level, file, start, save, Items.of(level), OwnFoes.of(level));
    }

    /** With the items and the enemies of a game that the level does not have in it, for {@link LevelCheck}. */
    CrystalDepthsGame(Scene level, String file, Progress start, Consumer<Progress> save, Items things, OwnFoes others) {
        goods = things;
        foes = others;
        this.level = level;
        rules = GameRules.of(level);
        this.save = save;
        this.file = file;
        rooms = Rooms.of(level);
        // A finished game goes on with the next one.
        progress = start.begun().checked();
        progress.room = Math.min(progress.room, rooms.last());
        Moment moment = progress.moment == null || !progress.moment.of(file) ? null : progress.moment;
        progress.moment = null;
        stocks = Stocks.read(progress.trades);
        resumed = frozen = moment != null;
        progress.known(rooms);
        goal = Goal.of(level);
        peace = goal != null && goal.noFighting;
        rivals = goal != null && goal.friendlyFire;
        difficulty = Difficulty.of(progress.difficulty).within(difficulties());
        // It may go on with another one than it was left with, and before there were any it was a normal one.
        progress.easiest = difficulty.easier(progress.easiest != null ? Difficulty.of(progress.easiest) : progress.seconds > 0 ? Difficulty.NORMAL : difficulty).id;
        abilities = OwnAbilities.of(level);
        kinds = HeroKind.of(level, progress.seed != null);
        grows = !rules.experience.equals(GameRules.NEVER) && (progress.seed != null || goal != null && goal.experience);
        advancements = Advancement.of(level);
        if (goal == null || !goal.canLose()) progress.entered = null;
        else if (progress.entered == null) progress.entered = progress.fromTheStart();
        stored = progress.copy();
        stored.moment = moment;
        Set<Integer> standing = moment == null ? Set.of() : new HashSet<>(Moment.some(moment.barrels()));
        world = Level.physics(level);
        int barrel = FIRST_BARREL;
        for (Spawner spawner : level.all(Spawner.class)) {
            int room = rooms.of(spawner.entity());
            still(spawner.entity());
            Vector3f at = spawner.entity().worldMatrix().getTranslation(new Vector3f());
            BoxCollider box = spawner.entity().get(BoxCollider.class);
            PhysicsWorld.Collider collider = box == null ? null : world.addStatic(box.box());
            switch (spawner.kind) {
                case "door" -> {
                    if (collider == null) throw new IllegalArgumentException("The door of room " + (rooms.free() ? room : room + 1) + " needs a collider");
                    int number = rooms.door(spawner.entity(), 0);
                    Rooms.Door made = rooms.doors().get(number);
                    Door door = new Door(FIRST_DOOR + number, at.x, rooms.free() ? at.y : 0, at.z, made.yaw(), collider);
                    if (behind(made.behind()) || rooms.free() && behind(made.ahead())) door.open();
                    doors.put(number, door);
                }
                case "start" -> { }
                case "chest" -> {
                    if (chest != null) throw new IllegalArgumentException("The level has two chests");
                    chest = new Actor(600, "chest", new Body(1, 1), progress.sword ? "open" : "closed");
                    chest.body.position.set(at);
                    inside = goods.list(spawner.gives);
                    if (rooms.free()) chest.yaw = turned(spawner.entity());
                }
                case "altar" -> {
                    if (altar != null) throw new IllegalArgumentException("The level has two altars");
                    altar = new Actor(601, "altar", new Body(1, 1), "idle");
                    altar.body.position.set(at);
                    if (rooms.free()) altar.yaw = turned(spawner.entity());
                }
                case "barrel" -> {
                    if (collider == null) throw new IllegalArgumentException("The barrel " + spawner.entity().name + " needs a collider");
                    if (barrel == FIRST_BARREL + MAX_BARRELS) throw new IllegalArgumentException("More than " + MAX_BARRELS + " barrels");
                    int id = barrel++;
                    // Rooms that were left behind stay empty.
                    if (moment == null ? behind(room) : !standing.contains(spawner.entity().id())) collider.enabled = false;
                    else barrels.add(new Barrel(id, spawner.entity().id(), at, collider));
                }
                case "shrine_might", "shrine_vigor", "shrine_spirit" -> {
                    int kind = SHRINES.indexOf(spawner.kind);
                    if (shrines[kind] != null) throw new IllegalArgumentException("The level has two shrines called " + spawner.kind);
                    shrines[kind] = new Shrine(kind, room, at);
                    if (rooms.free()) shrines[kind].yaw = turned(spawner.entity());
                }
                default -> {
                    Kind kind = spawner.kind.equals("treasure") ? null : Kind.of(spawner);
                    if (moment != null || behind(room)) continue;
                    prepare(spawner, spawner.hears(), kind == Kind.GOLEM, false);
                }
            }
        }
        List<Foe> foes = level.all(Foe.class).stream().filter(foe -> !OwnFoes.onlySays(foe.entity())).toList();
        if (foes.size() > MAX_FOES) throw new IllegalArgumentException("More than " + MAX_FOES + " enemies");
        for (Foe foe : foes) {
            still(foe.entity());
            single(foe);
            place(foe.entity());
            if (moment == null) prepare(foe, foe.hears(), foe.boss, behind(rooms.of(foe.entity())));
        }
        List<Pickup> pickups = level.all(Pickup.class);
        if (pickups.size() > MAX_ITEMS) throw new IllegalArgumentException("More than " + MAX_ITEMS + " items");
        for (Pickup pickup : pickups) {
            still(pickup.entity());
            single(pickup);
            place(pickup.entity());
            // What it gives was already taken or left there. A key stays, or it could be lost for good.
            if (moment == null && (!behind(rooms.of(pickup.entity())) || !pickup.sends().isEmpty())) prepare(pickup, pickup.hears(), false, false);
        }
        List<Merchant> merchants = level.all(Merchant.class);
        if (merchants.size() > Orders.MERCHANTS) throw new IllegalArgumentException("More than " + Orders.MERCHANTS + " villagers");
        for (Merchant merchant : merchants) {
            still(merchant.entity());
            single(merchant);
            traders.add(new Trader(traders.size(), merchant));
        }
        List<Enchanter> enchanters = level.all(Enchanter.class);
        if (enchanters.size() > Orders.TABLES) throw new IllegalArgumentException("More than " + Orders.TABLES + " enchanting tables");
        for (Enchanter enchanter : enchanters) {
            still(enchanter.entity());
            single(enchanter);
            tables.add(new Table(tables.size(), enchanter));
        }
        quest = Quest.of(level, goal, goods, new Quested());
        contest = Contest.of(level, goal, goods, new Contested());
        if (quest != null) for (Quest.Ward ward : quest.wards) posts.add(new Post(ward));
        if (goal != null) for (List<String> army : goal.armies()) for (String name : army) if (soldier(name) == null) throw new IllegalArgumentException("There is no enemy called " + name);
        story = new Story(level, progress.tasks, moment == null ? null : moment.signals(), new Story.Rules() {
            @Override
            public java.util.Collection<Player> heroes() {
                return players.values();
            }

            @Override
            public void send(String signals) {
                logic.send(signals, 0);
            }

            @Override
            public void scene(Entity object) {
                logic.show(object);
            }

            @Override
            public void changed(Tasks.Task task, int index, int step) {
                advanced(task, index, step);
            }

            @Override
            public void store() {
                CrystalDepthsGame.this.store();
            }
        });
        for (Talker talker : story.talkers) {
            still(talker.entity());
            single(talker);
            speakers.add(new Speaker(speakers.size(), talker));
        }
        if (altar == null && (goal == null || !goal.winsBySignal() && !goal.special() && !(goal.sides() && goal.points() + goal.seconds() > 0))) throw new IllegalArgumentException("The level lacks the altar, where the crystal appears");
        logic = new LevelLogic(level, world, new LevelLogic.Host() {
            @Override
            public void hurt(Body body, float damage) {
                for (Player player : players.values()) if (player.body == body) CrystalDepthsGame.this.hurt(player, damage);
            }

            @Override
            public void hurt(Body body, float damage, dev.deritu.blockgine.logic.Hazard by) {
                for (Player player : players.values()) if (player.body == body && !(by.burns && player.statuses.has(Status.FIRE_RESISTANCE))) CrystalDepthsGame.this.hurt(player, damage);
            }

            @Override
            public int team(Body body) {
                if (contest != null) for (Player player : players.values()) if (player.body == body) return contest.of(player.id);
                return 0;
            }

            @Override
            public int delay(Body body) {
                for (Player player : players.values()) if (player.body == body && !player.away) return player.delay;
                return 0;
            }

            @Override
            public void message(Entity entity) {
                happened("message", entity);
            }

            @Override
            public void signal(String name) {
                for (Ambush ambush : List.copyOf(ambushes)) {
                    if (!ambush.on.contains(name)) continue;
                    ambushes.remove(ambush);
                    Enemy enemy = appear(ambush);
                    if (ambush.what instanceof Spawner spawner && spawner.kind.equals("treasure")) happened("treasure", spawner.entity());
                    if (enemy == null) continue;
                    wake(enemy);
                    event("summon", enemy, 0);
                }
                story.signal(name);
                for (Advancement advancement : advancements) if (SignalUser.names(advancement.on).contains(name)) happened(Advancement.EVENT, advancement.entity());
                if (goal == null) return;
                if (SignalUser.names(goal.win).contains(name)) win(anyone());
                else if (SignalUser.names(goal.lose).contains(name)) lose(anyone());
            }

            @Override
            public void happened(String name, Entity entity) {
                Vector3f p = entity.worldMatrix().getTranslation(new Vector3f());
                events.add(new GameEvent(name, entity.id(), p.x, p.y, p.z, 0));
            }

            @Override
            public void lightning(float x, float y, float z) {
                events.add(new GameEvent(Downpour.STRIKE, 0, x, y, z, 0));
            }

            @Override
            public boolean seen(Cutscene scene) {
                return progress.scenes.contains(sceneKey(level, scene));
            }

            @Override
            public void shown(Cutscene scene) {
                for (Player player : players.values()) player.skips = false;
                String key = sceneKey(level, scene);
                if (!scene.once || progress.scenes.contains(key) || progress.scenes.size() >= Progress.MAX_SCENES) return;
                List<String> all = new ArrayList<>(progress.scenes);
                all.add(key);
                progress.scenes = List.copyOf(all);
                store();
            }

            @Override
            public ScriptWorld scripts() {
                return new Scripted();
            }

            @Override
            public long seed() {
                // As with what enemies leave: another one in each match, but not in the tests.
                return file == null ? 11 : System.nanoTime();
            }
        });
        moves = logic.states().stream().anyMatch(state -> !state.type().equals(SkyClock.TYPE));
        lava = world.has(Volume.Kind.LAVA);
        liquids = lava || world.has(Volume.Kind.WATER);
        if (moment != null) {
            told = progress.cleared;
            restore(level, moment);
        } else {
            if (progress.owner != null) absent.add(new Moment.Hero(progress.owner, 0, 0, 0, 0, 0, 0, progress.coins, progress.potions, false, progress.bag, progress.found, null, progress.ownerKey, progress.hero, progress.growth, null, progress.heard));
            progress.friends.stream().map(Moment.Hero::belongings).forEach(absent::add);
        }
        unclaimed = absent.isEmpty();
    }

    /** How a save remembers a scene: by its name, so that every boss of a kind has one for all the dungeons. Those of a level that share a name are told apart by their number. */
    static String sceneKey(Scene level, Cutscene scene) {
        String name = scene.entity().name.strip();
        boolean alone = level.all(Cutscene.class).stream().filter(other -> other.entity().name.strip().equals(name)).count() == 1;
        String key = alone ? name : name + " #" + scene.entity().id();
        return key.length() > Progress.MAX_SCENE ? key.substring(key.length() - Progress.MAX_SCENE) : key;
    }

    /** The signals that went out, in their order. */
    List<String> gone() {
        return story.gone();
    }

    /** Whether a room was left empty before the match began. */
    private boolean behind(int room) {
        return rooms.free() ? Progress.has(progress.cleared, room) : room < progress.room;
    }

    /**
     * The level as it is between two ticks. Left out on purpose, because they last less than a blink or start again by themselves:
     * shots and what is thrown in the air, pushes on an enemy, who dropped what, blows, dodges, abilities and warnings half way, the rests between two actions of a player, speeds, animations, the luck
     * of what comes next, and the ids of things that no level file has. What each player did is counted on their computer ({@link Deeds}). Doors, chest, shrines and what they gave are in {@link Progress}.
     */
    Moment moment() {
        return new Moment(VERSION, file, cleared, List.copyOf(announced), ambushes.stream().map(a -> new Moment.Waiting(a.what.entity().id(), a.left)).toList(),
                enemies.stream().map(e -> new Moment.Enemy(e.from, e.room, e.stands().x, e.stands().y, e.stands().z, e.yaw, e.health, e.maxHealth,
                        Math.max(0, e.cooldown), Math.max(0, e.asleep), e.active, e.enraged, e.dead, e.thing.key(), e.from != 0 ? null : e.kind.foe == null ? e.kind.type : "#" + e.kind.entity, e.statuses.text(),
                        e.own == null && e.caller == null && e.shield <= 0 ? null : new Moment.Own(e.phase, e.caller, Arrays.stream(e.used).boxed().toList(), Math.max(0, e.shield)))).toList(),
                // Those that never come back are simply not there.
                items.stream().filter(i -> i.away >= 0).map(i -> new Moment.Item(i.from, i.away, i.empty)).toList(),
                loot.stream().map(l -> new Moment.Loot(l.type, l.coins, l.body.position.x, l.body.position.y, l.body.position.z, l.old > 0 ? l.old : null)).toList(),
                barrels.stream().map(b -> b.from).toList(), heroes(), logic.save(), called, story.gone(), quest == null ? null : quest.save(), difficulty == Difficulty.NORMAL ? null : difficulty.id, contest == null ? null : contest.save());
    }

    /** Those who are here and those who left, first the one who has been here the longest. */
    private List<Moment.Hero> heroes() {
        List<Moment.Hero> heroes = new ArrayList<>();
        for (Player player : players.values()) heroes.add(remember(player));
        heroes.addAll(absent);
        return heroes;
    }

    private Moment.Hero remember(Player player) {
        Vector3f p = player.body.position;
        // What was about to happen will not, so it was not paid.
        return new Moment.Hero(player.name, p.x, p.y, p.z, player.yaw, player.health, player.mana + player.skills.owed(), player.coins, player.potions, stands(player.body), player.bag.text(), Progress.text(player.found), player.statuses.text(), player.key,
                player.choosing ? "" : kinds.size() == 1 ? player.called : player.kind.name, player.growth.text(), player.air < AIR ? player.air : null, player.mind.heard(), skilled(player), contest == null ? null : contest.did(player.id));
    }

    private boolean stands(Body body) {
        return !world.free(body.box().move(0, -0.1f, 0));
    }

    /** Puts everything where it was. The file may have been edited, so each value has to be possible in this level and the rest is ignored. */
    private void restore(Scene level, Moment moment) {
        // First what is solid.
        logic.restore(moment.logic());
        cleared = Math.clamp(moment.cleared(), 0, progress.room == rooms.last() ? rooms.last() + 1 : progress.room);
        Moment.some(moment.announced()).stream().limit(MAX_SIGNALS).forEach(announced::add);
        called = Math.max(0, moment.called());
        if (quest != null) quest.restore(moment.quest());
        if (contest != null) contest.restore(moment.contest());
        // Each thing of the level is only once: either waiting, or there.
        Set<Integer> used = new HashSet<>();
        for (Moment.Waiting waiting : Moment.some(moment.waiting())) {
            Component what = made(level, waiting.entity());
            List<String> heard = what instanceof SignalUser user ? SignalUser.heard(user) : List.of();
            if (heard.isEmpty() || !used.add(waiting.entity())) continue;
            prepare(what, heard, what instanceof Foe foe ? foe.boss : what instanceof Spawner spawner && spawner.kind.equalsIgnoreCase("golem"), waiting.left());
        }
        for (Moment.Enemy was : Moment.some(moment.enemies())) restore(level, was, used, difficulty.health / Difficulty.of(moment.difficulty()).health);
        for (Moment.Item was : Moment.some(moment.items())) {
            if (!(made(level, was.entity()) instanceof Pickup pickup) || !used.add(was.entity())) continue;
            Item item = new Item(nextId++, pickup, was.empty());
            item.away = Foe.limit(was.away(), 0, item.gift.again, 0);
            items.add(item);
        }
        for (Moment.Loot was : Moment.some(moment.loot()).stream().limit(MAX_LOOT).toList()) {
            Vector3f at = new Vector3f(was.x(), was.y(), was.z());
            if ("crystal".equals(was.type())) {
                showCrystal();
                // Anywhere else it could be out of reach.
                if (crystalShown && at.distance(altar.body.position) < ASTRAY) loot.getLast().body.position.set(at);
            } else if (at.isFinite() && ("coin".equals(was.type()) && rules.coins || "potion".equals(was.type()) && rules.potions)) {
                drop(was.type(), Math.clamp(was.coins(), 0, 10_000), at).body.position.set(at);
            } else if (at.isFinite() && was.type() != null && goods.ware(was.type(), Look.DROP) instanceof Ware ware) {
                Loot item = drop(Look.DROP + ware.code(), Math.clamp(was.coins(), 1, ware.goods().stack), at);
                item.body.position.set(at);
                item.old = was.old() == null ? 0 : Math.clamp(was.old(), 0, item.coins);
            }
        }
        Moment.some(moment.heroes()).stream().filter(hero -> hero.name() != null).limit(MAX_ABSENT).forEach(absent::add);
        events.clear();
    }

    /** {@code harder} is how much more health it has than in the save, when that was of another difficulty. */
    private void restore(Scene level, Moment.Enemy was, Set<Integer> used, float harder) {
        Component what = made(level, was.entity());
        boolean called = was.entity() == 0;
        if (called && calledNow() >= MAX_FOES) return;
        String key = !called ? "" + was.entity() : was.key() != null && was.key().matches("(called|wave) \\d{1,9}") ? was.key() : "called " + ++this.called;
        if (called && enemies.stream().anyMatch(enemy -> enemy.thing.key().equals(key))) return;
        if (!called && (!(what instanceof Foe || what instanceof Spawner spawner && !spawner.kind.equals("treasure")) || !used.add(was.entity()))) return;
        Kind kind = called ? was.kind() == null ? Kind.MINION : kind(was.kind(), was.kind().matches("#\\d{1,9}") ? level.entity(Integer.parseInt(was.kind().substring(1))) : null) : what instanceof Foe foe ? Kind.of(foe) : Kind.of((Spawner) what);
        if (kind == null) return;
        int room = called ? Math.clamp(was.room(), 0, rooms.last()) : rooms.of(what.entity());
        Vector3f home = called ? rooms.entrance(room) : place(what.entity()), at = new Vector3f(was.x(), was.y(), was.z());
        Enemy enemy = enemy(kind, was.entity(), room, at, Float.isFinite(was.yaw()) ? was.yaw() : 0, key);
        // Inside a wall nobody could defeat it, and the door would stay closed.
        if (!(at.distance(home) < ASTRAY) || !world.free(enemy.body.box())) enemy.body.position.set(home);
        if (enemy.strides != null) {
            if (!called) enemy.strides.home(home);
            enemy.strides.moved();
        }
        enemy.maxHealth = Foe.limit(was.maxHealth() * harder, enemy.maxHealth, enemy.maxHealth * (1 + Difficulty.MOST_COMPANY * (maxPlayers() - 1)), enemy.maxHealth);
        enemy.health = Foe.limit(was.health() * harder, Float.MIN_VALUE, enemy.maxHealth, enemy.maxHealth);
        enemy.active = was.active();
        enemy.enraged = was.enraged() && !enemy.moves.isEmpty();
        enemy.asleep = Foe.limit(was.asleep(), 0, enemy.asleep, 0);
        enemy.cooldown = Foe.limit(was.cooldown(), 0, kind.cooldown + Math.max(kind.windup, Move.BEAM.warning), 0);
        enemy.statuses.read(was.statuses());
        if (was.own() != null) {
            // One of the level keeps its signal, whatever the file says.
            enemy.caller = called && was.own().caller() != null && was.own().caller().matches("(called |wave )?\\d{1,9}") ? was.own().caller() : null;
            enemy.shield = Foe.limit(was.own().shield(), 0, 30, 0);
            if (enemy.own != null) {
                enemy.phase = Math.clamp(was.own().phase(), 0, enemy.own.phases.size());
                if (enemy.phase > 0) enemy.pace = enemy.own.phases.get(enemy.phase - 1).speed;
                List<Integer> times = Moment.some(was.own().used());
                for (int i = 0; i < Math.min(times.size(), enemy.used.length); i++) enemy.used[i] = Math.clamp(times.get(i), 0, 1000);
                enemy.cooldown = Foe.limit(was.cooldown(), 0, 70, 0);
            }
        }
        if (enemy.active) enemy.animate("idle", true);
        if (!(was.dead() >= 0)) return;
        enemy.health = 0;
        enemy.dead = was.dead();
        enemy.animate("death", true);
        world.remove(enemy.body);
    }

    /** What an entity puts in the level by itself: an enemy, a treasure or an item. Null for the rest. */
    private static Component made(Scene level, int id) {
        Entity entity = level.entity(id);
        if (entity == null || OwnFoes.onlySays(entity)) return null;
        if (entity.get(Foe.class) != null) return entity.get(Foe.class);
        if (entity.get(Pickup.class) != null) return entity.get(Pickup.class);
        Spawner spawner = entity.get(Spawner.class);
        return spawner != null && Set.of("minion", "warrior", "mage", "golem", "treasure").contains(spawner.kind.toLowerCase(java.util.Locale.ROOT)) ? spawner : null;
    }

    /** The rooms where somebody has been, one bit each, from what a client knows. */
    static long visited(Map<String, Float> stats) {
        long all = 0;
        for (int part = 0; part * VISITED_BITS < Rooms.MAX_FREE && stats.get("visited" + part) instanceof Float bits; part++) all |= (long) bits.floatValue() << part * VISITED_BITS;
        return all;
    }

    /** The signal of a room without enemies left. */
    static String clearedSignal(int room) {
        return "room " + room + " cleared";
    }

    static void still(Entity entity) {
        if (MovingPart.carrier(entity) != null || Pushable.carrier(entity) != null) throw new IllegalArgumentException(entity.name + " already has its own motion and cannot have a mover");
    }

    private static void single(Component part) {
        Entity entity = part.entity();
        int things = 0;
        for (Class<? extends Component> each : List.of(Foe.class, Pickup.class, Merchant.class, Enchanter.class, Talker.class)) if (entity.get(each) != null) things++;
        if (entity.get(Spawner.class) != null || things > 1) throw new IllegalArgumentException(entity.name + " can only be one thing: an enemy, an item or a piece of the game");
    }

    static Vector3f place(Entity entity) {
        Vector3f at = entity.worldMatrix().getTranslation(new Vector3f());
        if (!(Math.abs(at.x) <= FURTHEST && Math.abs(at.y) <= FURTHEST && Math.abs(at.z) <= FURTHEST)) throw new IllegalArgumentException(entity.name + " has no valid position");
        return at;
    }

    static float turned(Entity entity) {
        float yaw = Entity.yaw(entity.worldMatrix());
        return Float.isFinite(yaw) ? yaw : 0;
    }

    /** Puts something in the level, now or when its signal goes out. */
    private void prepare(Component what, List<String> on, boolean boss, boolean left) {
        Ambush ambush = new Ambush(what, new HashSet<>(on), boss && !left, left);
        if (on.isEmpty()) appear(ambush);
        else ambushes.add(ambush);
    }

    /** Returns the enemy, or null if it is something else. */
    private Enemy appear(Ambush ambush) {
        Entity entity = ambush.what.entity();
        switch (ambush.what) {
            case Foe foe -> {
                if (!ambush.left) return enemy(Kind.of(foe), entity.id(), rooms.of(entity), place(entity), turned(entity));
                // It was defeated before the game was saved, and what its signal opened is closed again.
                announce(foe.signal);
            }
            case Pickup pickup -> items.add(new Item(nextId++, pickup, behind(rooms.of(entity))));
            case Spawner spawner -> {
                Vector3f at = entity.worldMatrix().getTranslation(new Vector3f());
                if (!spawner.kind.equals("treasure")) return enemy(Kind.of(spawner), entity.id(), rooms.of(entity), at, rooms.free() ? turned(entity) : (float) -Math.PI / 2);
                if (rules.coins) drop("coin", 30, at);
                if (rules.potions) drop("potion", 0, at);
                leave(goods.list(spawner.gives), at);
            }
            default -> throw new IllegalStateException();
        }
        return null;
    }

    private Enemy enemy(Kind kind, int from, int room, Vector3f at, float yaw) {
        return enemy(kind, from, room, at, yaw, from != 0 ? "" + from : "called " + ++called);
    }

    private Enemy enemy(Kind kind, int from, int room, Vector3f at, float yaw, String key) {
        Enemy enemy = new Enemy(nextId++, kind, from, room, key);
        enemy.body.position.set(at);
        enemy.yaw = yaw;
        enemy.strides = strides(Gait.of(kind.foe), enemy.body);
        enemies.add(enemy);
        world.add(enemy.body);
        return enemy;
    }

    /** Sends the signals of an enemy or an item. */
    private void announce(String signals) {
        SignalUser.names(signals).stream().distinct().limit(MAX_SIGNALS).forEach(announced::add);
    }

    /** The logic hears a name once per tick, so when two enemies fall together the second one waits, or a counter would miss it. */
    private void send() {
        // Before the first player the logic does not run, and would put them together.
        if (announced.isEmpty() || players.isEmpty()) return;
        Set<String> now = new HashSet<>();
        announced.removeIf(name -> {
            if (!now.add(name)) return false;
            logic.send(name, 0);
            return true;
        });
    }

    public boolean won() {
        return state == WON;
    }

    /** Won or lost: nothing changes the result any more. */
    public boolean over() {
        return state != PLAYING;
    }

    /** Where the end of a match is seen when a signal decides it. Null without players. */
    private Player anyone() {
        return players.values().stream().filter(Player::alive).findFirst().orElse(players.isEmpty() ? null : players.values().iterator().next());
    }

    private void win(Actor at) {
        if (over()) return;
        // With teams the points say who did.
        if (contest != null) contest.end();
        state = WON;
        progress.won = true;
        progress.entered = null;
        if (contest != null) {
            // There is no record of a match against others.
            write(null);
            logic.close();
            int winner = contest.end();
            logic.send(winner == 0 ? "draw" : "team " + winner + " won", 0);
            if (at != null) event("match over", at, winner);
            return;
        }
        Difficulty record = Difficulty.of(progress.easiest);
        if (progress.best(record) <= 0 || progress.seconds < progress.best(record)) progress.best(record, progress.seconds);
        if (goal != null && goal.timed()) progress.fewest(record, progress.fewest(record) == null ? progress.falls : Math.min(progress.fewest(record), progress.falls));
        write(null);
        logic.close();
        if (at != null) event("victory", at, 0);
    }

    /** What is saved is the beginning of the level, with what the players had when they entered. */
    private void lose(Actor at) {
        if (over()) return;
        state = LOST;
        Progress again = progress.entered.copy();
        for (Difficulty on : Difficulty.values()) {
            again.best(on, progress.best(on));
            again.fewest(on, progress.fewest(on));
        }
        again.difficulty = progress.difficulty;
        // What was seen stays seen.
        List<Moment.Hero> friends = new ArrayList<>();
        boolean owned = false;
        for (Moment.Hero hero : heroes()) {
            if (!owned && (again.owner == null || again.owner.equals(hero.name()) && (again.ownerKey == null || again.ownerKey.equals(hero.key())))) {
                owned = true;
                again.owner = hero.name();
                again.ownerKey = hero.key();
                again.found = hero.found();
                again.hero = hero.hero();
                continue;
            }
            Moment.Hero was = again.friends.stream().filter(friend -> friend.of(hero.name(), hero.key())).findFirst().orElse(null);
            friends.add(new Moment.Hero(hero.name(), 0, 0, 0, 0, 0, 0, was == null ? again.coins : was.coins(), was == null ? again.potions : was.potions(), false,
                    // Who had not chosen yet had nothing of their own.
                    was == null || "".equals(was.hero()) ? kind(hero.hero()).bag(false, goods).text() : was.bag(), hero.found(), null, hero.key(), hero.hero(), was == null ? null : was.growth(), null, was == null ? null : was.heard()));
        }
        again.friends = friends;
        again.scenes = progress.scenes;
        save.accept(again);
        logic.close();
        if (at != null) event("defeat", at, 0);
    }

    @Override
    public String version() {
        return VERSION;
    }

    @Override
    public int maxPlayers() {
        return 4;
    }

    @Override
    public void join(int id, String name) {
        join(id, name, "");
    }

    @Override
    public void join(int id, String name, String key) {
        Player player = new Player(id, name);
        player.key = key;
        player.coins = rules.coins ? progress.coins : 0;
        player.potions = rules.potions ? progress.potions : 0;
        Moment.Hero was = absent.stream().filter(hero -> hero.of(name, key)).findFirst().orElse(null);
        if (contest != null) contest.join(id, was == null ? null : was.did());
        player.carry(unclaimed ? progress.bag : Bag.start(progress.sword, goods).text(), unclaimed ? progress.found : "");
        place(player);
        // Not again to whoever goes on where they were.
        boolean fresh = (begins(player.bag.text(), false) || begins(player.bag.text(), true)) && !(unclaimed && (resumed || progress.seconds > 0));
        if (was != null) {
            absent.remove(was);
            restore(player, was);
        } else {
            // Whoever goes on with a save from before names came to it was what it says.
            if (unclaimed) become(player, progress.hero, progress.growth);
            if (unclaimed) player.mind.heard(progress.heard);
            player.choosing |= progress.heroes && kinds.size() > 1 && (progress.hero == null || !unclaimed);
            // With only one kind nobody is asked, and it brings its own things.
            if (!player.choosing && (progress.hero == null || !unclaimed) && (begins(player.bag.text(), false) || begins(player.bag.text(), true))) equip(player, unclaimed);
            if (fresh) provide(player);
            if (resumed && contest == null) beside(player);
        }
        if (contest != null) player.safe = Contest.SAFE;
        unclaimed = false;
        // What the bag of this game has no room for lies next to them.
        if (rules.bag()) player.bag.spilled().forEach((ware, count) -> leave(ware, count, player.body.position, null, MAX_LOOT));
        players.put(id, player);
        frozen = false;
    }

    /** What a save calls a hero, or the first one. */
    private HeroKind kind(String name) {
        HeroKind kind = HeroKind.find(kinds, name);
        return kind == null ? kinds.getFirst() : kind;
    }

    /** From a save. {@code hero} is as in {@link Moment.Hero}. */
    private void become(Player player, String hero, String growth) {
        player.growth = Growth.read(grows ? growth : null, rules);
        player.be(kind(hero));
        player.called = "".equals(hero) ? null : hero;
        player.choosing = progress.heroes && kinds.size() > 1 && "".equals(hero);
    }

    /** What the goal gives to whoever begins with nothing from before. */
    private void provide(Player player) {
        if (goal == null) return;
        for (Goal.Thing thing : goal.carries) {
            Ware ware = thing == null || thing.many() == 0 ? null : item(Foe.text(thing.item).strip(), goods);
            if (ware == null) continue;
            player.bag.add(ware, thing.many());
            got(player, ware.goods());
        }
    }

    private boolean begins(String bag, boolean sword) {
        return Bag.start(sword).text().equals(bag) || Bag.start(sword, goods).text().equals(bag);
    }

    /** The things of its kind instead of those of always, with the sword if the level gave it. The {@code owner} has them again after losing. */
    private void equip(Player player, boolean owner) {
        player.carry(player.kind.bag(progress.sword || begins(player.bag.text(), true), goods).text(), Progress.text(player.found));
        if (!owner || progress.entered == null) return;
        String entered = progress.entered.bag;
        if (begins(entered, false) || begins(entered, true)) progress.entered.bag = player.kind.bag(begins(entered, true), goods).text();
    }

    /** What {@link Orders#TEAM} asks for. False when it cannot be. */
    private boolean team(Player player, int from, int to) {
        // Whoever plays on the computer of the match has no key.
        boolean host = player.id == host();
        if (from == Orders.READY || from == Orders.NOT_READY) return !player.choosing && contest.ready(player.id, from == Orders.READY);
        if (from == Orders.BEGIN) return host && contest.start();
        List<Player> meant = players.values().stream().filter(other -> (other.id & 63) == to).toList();
        if (meant.size() != 1 || !contest.move(player.id, meant.getFirst().id, from, host)) return false;
        Player moved = meant.getFirst();
        event("team", moved, from);
        contest.drop(moved.id);
        moved.strike = -1;
        moved.hurtLeft = 0;
        if (moved.alive()) comeBack(moved);
        store();
        return true;
    }

    /** Who runs the match, or 0 where nobody of those who play does. */
    private int host() {
        return players.values().stream().filter(player -> player.key == null || player.key.isEmpty()).mapToInt(player -> player.id).findFirst().orElse(0);
    }

    /** Whether these two help each other. */
    private boolean mates(Player one, Player other) {
        return contest == null || contest.of(one.id) == contest.of(other.id);
    }

    /** Whether what the first one does hurts the other. */
    private boolean foes(Player one, Player other) {
        return one != other && !peace && (rivals || contest != null && contest.rivals(one.id, other.id));
    }

    /** Whether anybody may hurt another player here. */
    private boolean fights() {
        return rivals || contest != null;
    }

    private List<Contest.Hero> contestants() {
        return players.values().stream().filter(Player::here).map(player -> new Contest.Hero(player.id, player.body)).toList();
    }

    /** The answer of a player who had to choose. Another number, or another moment, changes nothing. */
    private void choose(Player player, int number) {
        if (!player.choosing || number >= kinds.size()) {
            event("refuse", player, 0);
            return;
        }
        player.choosing = false;
        player.be(kinds.get(number));
        boolean owner = player == players.values().iterator().next();
        Bag before = Bag.read(player.bag.text(), goods);
        // What everybody begins with goes, and what the chest or a task gave meanwhile stays.
        if (!before.spend(Goods.of("stone_sword"), 1) || progress.sword) before.spend(Goods.of("diamond_sword"), 1);
        before.spend(Goods.of("bread"), Math.min(3, before.count(Goods.of("bread"))));
        equip(player, owner);
        for (int slot = 0; slot < Orders.SLOTS; slot++) if (before.many(slot) > 0) give(player, before.ware(slot), before.many(slot));
        player.safe = SAFE_RAISED;
        // Whoever loses this level begins it again as what they chose.
        if (progress.entered != null && owner) progress.entered.hero = player.kind.name;
        event("chosen", player, number);
        store();
    }

    /** One of the improvements that the experience gives. */
    private void improve(Player player, int index, int taken) {
        float before = player.maxHealth();
        Boon boon = grows ? player.growth.choose(boons(), index, taken) : null;
        if (boon == null) {
            event("refuse", player, 0);
            return;
        }
        player.learned();
        if (player.alive()) player.health += player.maxHealth() - before;
        event("improved", player, boon.ordinal());
        store();
    }

    /** What the improvements that are offered follow from. */
    private long boons() {
        return progress.seed == null ? 0 : progress.seed;
    }

    /** Everybody who is here gets the same, whoever gave the last blow. What a golem or a script calls gives nothing, or there would be no end to it. */
    private void teach(Enemy enemy) {
        if (!grows || enemy.from == 0 || over()) return;
        for (Player player : players.values()) {
            if (!player.away && !player.choosing && player.growth.gain(Math.clamp(Math.round(enemy.kind.health / 10), 1, 50))) event("level up", player, player.growth.level());
        }
    }

    /** Nobody plays yet: all of them still have to say what they want to be. */
    private boolean waiting() {
        if (players.isEmpty()) return false;
        for (Player player : players.values()) if (!player.choosing) return false;
        return true;
    }

    /** Whoever opens a match again goes on as the first player of the save, also with another name. */
    void host(String name) {
        if (absent.isEmpty()) return;
        absent.addFirst(absent.removeFirst().called(name));
    }

    /** The one who fell comes back as after any fall. */
    private void restore(Player player, Moment.Hero was) {
        player.coins = rules.coins ? Math.clamp(was.coins(), 0, Progress.MAX_COINS) : 0;
        player.potions = rules.potions ? Math.clamp(was.potions(), 0, MAX_POTIONS) : 0;
        player.carry(was.bag(), was.found());
        player.mind.heard(was.heard());
        become(player, was.hero(), was.growth());
        if (!(was.health() > 0)) return;
        player.health = Math.min(was.health(), player.maxHealth());
        player.mana = Foe.limit(was.mana(), 0, player.maxMana(), player.maxMana());
        player.statuses.read(was.statuses());
        if (was.air() != null) player.air = Foe.limit(was.air(), 0, AIR, AIR);
        if (was.skilled() != null) restore(player, was.skilled());
        if (Float.isFinite(was.yaw())) player.yaw = was.yaw();
        Vector3f p = player.body.position, door = new Vector3f(p);
        p.set(was.x(), was.y(), was.z());
        if (p.isFinite() && Math.abs(p.y - door.y) < ASTRAY && world.free(player.body.box()) && (!was.standing() || stands(player.body))) {
            logic.arrive(player.body);
            return;
        }
        // The platform under them left while they were away.
        p.set(door);
        if (contest == null) beside(player);
    }

    /** Next to somebody who is safe, or at the entrance as always. */
    private void beside(Player player) {
        Player other = players.values().stream().filter(p -> p.alive() && stands(p.body)).findFirst().orElse(null);
        if (other == null) return;
        Vector3f p = player.body.position;
        for (float side : new float[] {1.2f, -1.2f, 0}) {
            p.set(other.body.position).add(0, 0, side);
            if (world.free(player.body.box()) && stands(player.body)) return;
        }
    }

    /** Remembers from time to time where somebody stands, but not where something hurts. */
    private static void stand(Player player, float seconds) {
        if (player.calm < STANDS || (player.standing += seconds) < STANDS) return;
        player.standing = 0;
        Vector3f old = player.stood;
        player.stood = player.stands;
        player.stands = (old == null ? new Vector3f() : old).set(player.body.position);
    }

    /** Where the rules of the game say that somebody comes back after a fall. */
    private void comeBack(Player player) {
        if (contest != null) {
            place(player);
            player.safe = Contest.SAFE;
            return;
        }
        if (rules.comesBack.equals(GameRules.THERE) && player.stood != null) {
            player.body.still();
            player.body.position.set(player.stood);
            if (world.free(player.body.box()) && stands(player.body)) return;
        }
        place(player, rules.comesBack.equals(GameRules.START) ? 0 : progress.room, quest == null || rules.comesBack.equals(GameRules.START) ? null : quest.back());
    }

    private void place(Player player) {
        if (contest != null) {
            place(player, 0, contest.back(player.id, contestants()));
            return;
        }
        place(player, progress.room, quest == null ? null : quest.back());
    }

    private void place(Player player, int room, Entity last) {
        player.body.still();
        player.yaw = last == null ? rooms.facing(room) : turned(last);
        Vector3f at = last == null ? rooms.entrance(room) : place(last), p = player.body.position;
        if (last != null) {
            // Something may have carried it to another place.
            Vector3f ahead = logic.now(last, new Vector3f(at).add((float) Math.sin(player.yaw), 0, (float) Math.cos(player.yaw)));
            at = logic.now(last, at);
            player.yaw = (float) Math.atan2(ahead.x - at.x, ahead.z - at.z);
        }
        int turn = (player.id - 1) % 4;
        if (!rooms.free() && last == null) {
            p.set(at).add(0, 0, turn * 1.2f);
            return;
        }
        // Side by side, for as long as the room is wide enough there.
        float side = (turn + 1) / 2 * (turn % 2 == 0 ? 1.2f : -1.2f), x = (float) Math.sin(player.yaw), z = (float) Math.cos(player.yaw);
        for (float back : new float[] {0, 1.2f}) {
            p.set(at).add(z * side - x * back, 0, -x * side - z * back);
            if (world.free(player.body.box()) && stands(player.body)) return;
        }
        p.set(at);
    }

    @Override
    public void leave(int id) {
        // The last one takes the light away: nothing is saved without players.
        if (players.size() == 1) keep();
        Player player = players.remove(id);
        if (player == null) return;
        if (absent.size() == MAX_ABSENT) absent.removeFirst();
        absent.add(remember(player));
        if (contest != null) contest.leave(id);
    }

    /** They wait where they were, and nothing hurts them. What they had in hand stops: a blow half way would be one that nobody gave. */
    @Override
    public void away(int id, boolean away) {
        Player player = players.get(id);
        if (player == null || player.away == away) return;
        player.away = away;
        player.mind.end();
        player.strike = -1;
        player.lastButtons = 0;
        // Not each time, or stopping again and again would be a shield.
        if (!away && tick - player.safeAt >= SAFE_AGAIN) {
            player.safe = SAFE_BACK;
            player.safeAt = tick;
        }
        if (away && player.alive()) player.animate("idle", false);
    }

    @Override
    public void delay(int id, int ticks) {
        Player player = players.get(id);
        if (player != null) player.delay = ticks;
    }

    @Override
    public boolean together(int from, int to) {
        return contest == null || contest.of(from) == contest.of(to);
    }

    @Override
    public boolean mark(int id, int entity, float x, float y, float z) {
        Player player = players.get(id);
        if (player == null || !(player.body.position.distance(x, y, z) <= MARK_RANGE)) return false;
        return entity == 0 || enemies.stream().anyMatch(enemy -> enemy.id == entity && enemy.dead < 0);
    }

    /** The fallen one that this player can raise from where they are, or null. */
    private Player fallen(Player player) {
        Player near = null;
        if (over() || !player.here() || !rules.companionsRaise) return null;
        for (Player other : players.values()) {
            if (other.alive() || other.out || !mates(player, other) || reach(player.body, other.body) > RAISE_RANGE || Math.abs(player.body.position.y - other.body.position.y) > STOREY) continue;
            if (near == null || distance(player.body, other.body) < distance(player.body, near.body)) near = other;
        }
        return near;
    }

    /** Whether somebody could still come for a fallen player. */
    private boolean hope(Player player) {
        return rules.companionsRaise && !player.out && players.values().stream().anyMatch(other -> other != player && mates(player, other) && other.here());
    }

    private void raise(Player player) {
        player.health = player.maxHealth() * RAISED_HEALTH;
        player.busy = 0;
        player.safe = SAFE_RAISED;
        earn(player, player.lost);
        player.animate("idle", true);
        player.body.flung.zero();
        // Where they lie may have closed, or left.
        if (!world.free(player.body.box())) {
            if (contest == null) beside(player);
            else place(player);
        }
        progress.falls--;
        if (goal != null && goal.lives() > 0) {
            stored.falls = progress.falls;
            save.accept(stored.copy());
        }
        event("raised", player, player.helper);
    }

    @Override
    public void input(int id, InputCommand command, float seconds) {
        Player player = players.get(id);
        if (player == null) return;
        player.heard = tick;
        if (logic.scene() != null) {
            watch(player, command, seconds);
            return;
        }
        if (!player.alive()) {
            if (command.button(INTERACT) && (player.lastButtons & INTERACT) == 0 && player.down >= rules.secondsDown) player.asked = true;
            player.lastButtons = command.buttons();
            return;
        }
        if (contest != null && Orders.what(command.buttons()) == Orders.TEAM && ((command.buttons() ^ player.lastButtons) & Orders.WHOLE) != 0 && !team(player, Orders.from(command.buttons()), Orders.to(command.buttons()))) event("refuse", player, 0);
        if (contest != null && contest.gathering() && !player.choosing) {
            player.lastButtons = command.buttons();
            move(player, PlayerMotion.still(command, player.yaw), seconds);
            return;
        }
        if (player.choosing) {
            if (Orders.what(command.buttons()) == Orders.HERO && ((command.buttons() ^ player.lastButtons) & Orders.WHOLE) != 0) choose(player, Orders.from(command.buttons()));
            player.lastButtons = command.buttons();
            move(player, PlayerMotion.still(command, player.yaw), seconds);
            return;
        }
        if (player.mind.talking()) {
            converse(player, command, seconds);
            return;
        }
        if (Orders.pointed(command.buttons()) > 0) player.pointed = Orders.pointed(command.buttons());
        int happened = move(player, command, seconds);
        if ((happened & PlayerMotion.DODGED) != 0) {
            player.strike = -1;
            player.act("dodge", PlayerMotion.DODGE_SECONDS);
            event("dodge", player, 0);
        }
        if ((happened & PlayerMotion.BEGAN) != 0) begin(player);
        boolean moving = command.moveX() != 0 || command.moveZ() != 0;
        player.yaw = PlayerMotion.yaw(player.dodge, player.skills, command);
        player.idle = moving ? 0 : player.idle + seconds;
        int before = player.lastButtons, fresh = command.buttons() & ~before;
        player.lastButtons = command.buttons();
        // After the end nobody fights, drinks or buys. Moving goes on, or the prediction would be wrong while the news travel; the clients stop by themselves.
        if (over()) {
            if (player.busy <= 0) player.animate(player.idle < 0.08f ? "run" : "idle", false);
            return;
        }
        run(player, (happened & PlayerMotion.ENDED) != 0);
        if ((happened & PlayerMotion.PREPARES) != 0) prepare(player);
        if ((happened & PlayerMotion.READY) != 0 && !player.skills.running.moves()) cast(player, player.skills.running);
        if (command.button(ATTACK) || command.button(SPIN) || command.button(SECOND)) player.safe = 0;
        obey(player, command.buttons(), before);
        Player friend = command.button(INTERACT) && !command.button(ATTACK) && !player.dodge.active() && !player.skills.active() ? fallen(player) : null;
        if (friend != null) {
            friend.helped = HELD;
            friend.helper = player.id;
            if (player.busy <= 0) player.act("interact", 0.4f);
            fresh &= ~INTERACT;
        }
        // Attacks repeat while held, and so do the abilities that rest, as those that move the hero do in PlayerMotion. The spin and all the others need a new press.
        if (player.dodge.active() || player.skills.active() || player.skills.preparing != null) {
            // Nothing else until it ends.
        } else if (command.button(ATTACK) && player.attackCooldown <= 0) {
            use(player, (fresh & ATTACK) != 0);
        } else {
            for (int i = 0; i < player.skills.has.length && player.attackCooldown <= 0; i++) {
                Skill ability = player.skills.has[i];
                // Those of a game may do more than fighting.
                if (ability == null || ability.moves() || ability.prepare() > 0 || peace && ability instanceof Ability) continue;
                player.skills.mana = player.mana;
                if (ability == Ability.SPIN ? (fresh & (i == 0 ? SPIN : SECOND)) != 0 && player.skills.pays(i) : player.skills.ready(i, command)) cast(player, i);
            }
        }
        if ((fresh & POTION) != 0 && player.potions > 0 && player.potionCooldown <= 0 && player.health < player.maxHealth()) {
            player.potions--;
            player.potionCooldown = 1;
            player.health = Math.min(player.maxHealth(), player.health + POTION_HEALS * difficulty.heals);
            event("drink", player, 40);
        }
        if ((fresh & INTERACT) != 0 && canOpen(player)) {
            progress.sword = true;
            chest.animate("open", false);
            player.act("interact", 0.4f);
            event("chest", chest, 0);
            for (Player other : players.values()) treasure(other);
            store();
        } else if ((fresh & INTERACT) != 0) {
            Speaker speaker = speaker(player);
            if (speaker != null && story.begin(player, speaker.who)) {
                event("talk", speaker, player.id);
                return;
            }
            buy(player);
        }
        if ((fresh & INTERACT) != 0) logic.use(player.body);
        if (player.busy <= 0) player.animate(player.idle < 0.08f ? "run" : "idle", false);
    }

    // ---- Conversations and tasks ----

    /** Whoever talks does nothing else: they answer, or go away. */
    private void converse(Player player, InputCommand command, float seconds) {
        int buttons = command.buttons(), before = player.lastButtons;
        player.lastButtons = buttons;
        move(player, resting() ? PlayerMotion.still(command, player.yaw) : new InputCommand(command.sequence(), command.moveX(), command.moveZ(), command.aim(), 0), seconds);
        player.animate("idle", false);
        if (over()) {
            player.mind.end();
        } else if (Orders.what(buttons) == Orders.ANSWER && ((buttons ^ before) & Orders.WHOLE) != 0) {
            if (!story.answer(player, Orders.from(buttons), Orders.to(buttons))) event("refuse", player, 0);
        }
    }

    /** Whether the match waits for the conversation of the only one who can be in it. */
    private boolean resting() {
        if (!alone || players.size() != 1) return false;
        return players.values().iterator().next().mind.talking();
    }

    /** Who would talk to this player now, or null: the closest one, with nothing else closer and no fight in the room. */
    private Speaker speaker(Player player) {
        Speaker near = null;
        for (Speaker speaker : speakers) {
            if (!player.alive() || reach(player.body, speaker.body) > INTERACT_RANGE || near != null && distance(player.body, speaker.body) >= distance(player.body, near.body)) continue;
            if (enemies.stream().noneMatch(enemy -> enemy.room == speaker.room && enemy.active && enemy.dead < 0) && story.speaks(player, speaker.who)) near = speaker;
        }
        // Whoever stands next to a button must not keep it: once they said what is new, it goes first.
        if (near == null || logic.usable(player.body) && !player.mind.marked(speakers.indexOf(near))) return null;
        Actor other = shrine(player);
        if (other == null) other = seller(player);
        return other != null && distance(player.body, other.body) < distance(player.body, near.body) ? null : near;
    }

    /** A task of the team began, came to another step or is done. */
    private void advanced(Tasks.Task task, int index, int step) {
        events.add(new GameEvent("task", index, 0, 0, 0, step));
        if (step >= 0) return;
        logic.send(task.signal, 0);
        for (Player player : players.values()) {
            if (task.coins > 0) player.pay(task.coins);
            if (!task.item.isBlank()) player.give(task.item, task.count);
        }
    }

    /** Whether a task means this enemy with a name: its object, or what kind it is. */
    private boolean means(Enemy enemy, String name) {
        String wanted = name.strip().toLowerCase(java.util.Locale.ROOT).replace("minecraft:", "");
        // Any of them.
        if (wanted.isEmpty()) return true;
        Entity made = enemy.kind.foe == null ? null : story.level.entity(enemy.kind.entity);
        if (made == null) return wanted.equals(enemy.kind.type);
        if (enemy.own != null && OwnFoes.key(name).equals(OwnFoes.key(enemy.own.name))) return true;
        return wanted.equals(made.name.strip().toLowerCase(java.util.Locale.ROOT)) || Nature.isMob(made, wanted.replace(' ', '_'));
    }

    /** What a level calls an item, or null. Everything that conversations and tasks give and take comes through here. */
    static Ware item(String name, Items goods) {
        Goods found = named(name, goods);
        return found == null ? null : Ware.of(found);
    }

    /** The mana is in both: the prediction of the client has only the second. */
    private int move(Player player, InputCommand command, float seconds) {
        player.skills.mana = player.mana;
        player.skills.grace = PlayerMotion.GRACE * player.recovery();
        int happened = PlayerMotion.step(world, player.body, player.dodge, player.skills, player.pace(), command, seconds);
        player.mana = player.skills.mana;
        return happened;
    }

    // ---- Abilities ----

    /** One of those that leave the hero where it is. */
    private void cast(Player player, int slot) {
        Skill skill = player.skills.has[slot];
        player.skills.mana = player.mana;
        player.skills.spend(slot);
        player.mana = player.skills.mana;
        player.attackCooldown = 0.5f;
        player.strike = -1;
        if (!(skill instanceof Ability ability)) {
            cast(player, skill);
            return;
        }
        switch (ability) {
            case SPIN -> {
                player.attackCooldown = 0.7f;
                player.strike = 0.2f;
                player.weapon = player.bag.ware(player.bag.held());
                player.blow = Powers.blow(player.weapon);
                player.spinning = true;
                player.finisher = false;
                player.act("spin", 0.65f);
                event("spin", player, SPIN_RADIUS);
            }
            case CRY -> {
                player.act("cry", 0.6f);
                event("cry", player, CRY_RADIUS);
                for (Player other : near(player, CRY_RADIUS + 2)) if (mates(player, other)) other.statuses.add(Status.STRENGTH, 1, CRY_SECONDS);
                for (Enemy enemy : List.copyOf(enemies)) if (enemy.active && in(player, enemy, CRY_RADIUS)) stun(enemy, 1);
            }
            case VOLLEY -> {
                player.act("shoot", 0.45f);
                event("volley", player, 0);
                Powers.Toss toss = new Powers.Toss(player.power(VOLLEY_DAMAGE) * player.kind.shots, 0, 2, 0, 0, 0, 0, false);
                for (int i = -2; i <= 2; i++) fly(player, Ware.of("arrow"), toss, player.yaw + i * 0.13f, ARROW_SPEED);
            }
            case FIREBALL -> {
                player.act("cast", 0.45f);
                event("fireball", player, 0);
                fly(player, Ware.of("fire_charge"), new Powers.Toss(player.power(FIREBALL_DAMAGE), 2.2f, 3, 3, 0, 0, 0, false), player.yaw, THROW_SPEED + 4);
            }
            case STAND -> {
                player.act("cry", 0.6f);
                player.stand = STAND_SECONDS;
                event("stand", player, STAND_RADIUS);
                for (Player other : near(player, STAND_RADIUS)) if (mates(player, other)) other.statuses.add(Status.RESISTANCE, 2, STAND_SECONDS);
            }
            default -> throw new IllegalStateException(ability + " moves");
        }
    }

    /** One of those that take the hero somewhere has just begun. */
    private void begin(Player player) {
        if (over()) return;
        player.safe = 0;
        player.strike = -1;
        player.bashed.clear();
        if (player.skills.running instanceof GameAbility own) {
            begin(player, own);
            return;
        }
        Ability ability = (Ability) player.skills.running;
        player.act(ability == Ability.BLINK ? "cast" : ability.id, ability == Ability.BLINK ? 0.3f : ability.seconds + 0.05f);
        event(ability.id, player, 0);
        if (ability != Ability.RETREAT) return;
        for (Enemy enemy : List.copyOf(enemies)) if (in(player, enemy, RETREAT_RADIUS)) add(enemy, Status.SLOWNESS, 3, 3);
    }

    /** What an ability does on its way, and where it ends. */
    private void run(Player player, boolean ended) {
        Skill ability = player.skills.running;
        if (ability instanceof GameAbility own && (player.skills.active() || ended)) run(player, own, ended);
        if (peace) return;
        if (ability == Ability.BASH && (player.skills.active() || ended)) {
            for (Barrel barrel : List.copyOf(barrels)) if (reach(player.body, barrel.body) < 1.5f) smash(barrel);
            for (Enemy enemy : List.copyOf(enemies)) {
                if (!in(player, enemy, 0.9f) || !player.bashed.add(enemy)) continue;
                push(enemy, player.body.position, 9);
                hit(player, enemy, BASH_DAMAGE);
                stun(enemy, 1.2f);
            }
            for (Player other : rivals(player, 0.9f)) if (player.bashed.add(other)) {
                clash(player, other, player.power(BASH_DAMAGE), player.body.position);
                fling(player, other, player.body.position, 1.8f);
                stun(player, other, 1.2f);
            }
        }
        if (ability != Ability.LEAP || !ended) return;
        event("landed", player, LEAP_RADIUS);
        for (Barrel barrel : List.copyOf(barrels)) if (reach(player.body, barrel.body) < LEAP_RADIUS) smash(barrel);
        for (Enemy enemy : List.copyOf(enemies)) {
            if (!in(player, enemy, LEAP_RADIUS)) continue;
            push(enemy, player.body.position, 5);
            hit(player, enemy, Powers.blow(player.bag.ware(player.bag.held())).damage() * player.kind.blows + LEAP_DAMAGE);
        }
        for (Player other : rivals(player, LEAP_RADIUS)) clash(player, other, player.power(Powers.blow(player.bag.ware(player.bag.held())).damage() * player.kind.blows + LEAP_DAMAGE), player.body.position);
    }

    // ---- The abilities that a game made ----

    /** What its author wants to be seen and heard of it, which the clients read in the level. {@code amount} is where it goes, in radians, or how far. */
    private void tell(String what, GameAbility ability, Actor by, Vector3f at, float amount) {
        events.add(new GameEvent(what + ability.number, by.id, at.x, at.y, at.z, amount));
    }

    /** It was paid, and happens in a moment. */
    private void prepare(Player player) {
        player.safe = 0;
        player.strike = -1;
        player.act("cast", player.skills.wait);
        if (player.skills.preparing instanceof GameAbility ability) tell(Look.PREPARES, ability, player, player.body.position, ability.prepare);
    }

    /** One that leaves the hero where it is. */
    private void cast(Player player, Skill skill) {
        if (!(skill instanceof GameAbility ability) || over()) return;
        Vector3f at = player.body.position;
        float yaw = player.yaw;
        player.attackCooldown = Math.min(0.5f, ability.rest);
        GameAbility.Shape shape = ability.shape();
        player.act(shape == GameAbility.Shape.AROUND ? "cry" : shape == GameAbility.Shape.THROWN ? "shoot" : "cast", 0.45f);
        tell(Look.CASTS, ability, player, at, yaw);
        switch (shape) {
            case AROUND -> land(player, ability, at, true);
            case AHEAD -> reach(player, ability, at, body -> reach(player.body, body) <= ability.range + body.width / 2 && Math.abs(turn(yaw, angle(player.body, body))) <= AHEAD && clear(player.body, body), true);
            case LINE -> {
                float far = open(player.body, yaw, ability.range), sin = (float) Math.sin(yaw), cos = (float) Math.cos(yaw);
                tell(Look.LANDS, ability, player, at, far);
                reach(player, ability, at, body -> {
                    float x = body.position.x - at.x, z = body.position.z - at.z, along = x * sin + z * cos;
                    return along > 0 && along < far + body.width / 2 && Math.abs(x * cos - z * sin) < (ability.width + body.width) / 2 && Math.abs(body.position.y - at.y) < STOREY;
                }, true);
            }
            case THROWN -> {
                for (int i = 0; i < ability.howMany; i++) {
                    Thrown flying = fly(player, Ware.of(ability.throwsItem), NOTHING, yaw + (i - (ability.howMany - 1) / 2f) * 0.13f, ability.speed);
                    if (flying == null) break;
                    flying.cast = ability;
                    flying.first = i == 0;
                    flying.life = ability.range / ability.speed;
                }
            }
            case POINTER -> {
                Vector3f there = pointed(player, yaw, ability.range);
                if (ability.stays > 0) {
                    List<Zone> mine = zones.stream().filter(zone -> zone.owner == player).toList();
                    if (mine.size() >= GameAbility.MOST_HELPERS) zones.remove(mine.getFirst());
                    if (zones.size() < MAX_ZONES) zones.add(new Zone(player, ability, there));
                }
                land(player, ability, there, true);
            }
            default -> { }
        }
    }

    /** One that takes the hero somewhere has just begun. */
    private void begin(Player player, GameAbility ability) {
        GameAbility.Shape shape = ability.shape();
        player.act(shape == GameAbility.Shape.BLINK ? "cast" : ability.back ? "retreat" : shape == GameAbility.Shape.DASH ? "bash" : "leap", shape == GameAbility.Shape.BLINK ? 0.3f : ability.seconds() + 0.05f);
        tell(Look.CASTS, ability, player, player.body.position, player.skills.yaw);
        if (shape == GameAbility.Shape.BLINK) land(player, ability, player.body.position, true);
    }

    /** Those in the way of a dash feel it once, and a leap ends in a circle. */
    private void run(Player player, GameAbility ability, boolean ended) {
        if (ability.shape() == GameAbility.Shape.LEAP) {
            if (ended) land(player, ability, player.body.position, true);
            return;
        }
        Set<Body> met = new HashSet<>();
        Predicate<Body> near = body -> reach(player.body, body) <= (ability.width + body.width) / 2 && clear(player.body, body);
        for (Enemy enemy : enemies) if (enemy.dead < 0 && near.test(enemy.body) && player.bashed.add(enemy)) met.add(enemy.body);
        for (Player other : players.values()) if (other != player && near.test(other.body) && player.bashed.add(other)) met.add(other.body);
        for (Barrel barrel : barrels) if (reach(player.body, barrel.body) <= (ability.width + barrel.body.width) / 2) met.add(barrel.body);
        if (ended) met.add(player.body);
        if (!met.isEmpty()) reach(player, ability, player.body.position, met::contains, ended);
    }

    /** All that is in its circle. */
    private void land(Player by, GameAbility ability, Vector3f at, boolean once) {
        Vector3f middle = new Vector3f(at);
        Body eye = new Body(0.2f, 0.2f);
        eye.position.set(middle);
        tell(Look.LANDS, ability, by, middle, ability.radius);
        reach(by, ability, middle, body -> distance(body, middle) <= ability.radius + body.width / 2 && Math.abs(body.position.y - middle.y) < STOREY && clear(eye, body), once);
    }

    /** Whether no wall is between them. In a row the rooms have none but at their ends. */
    private boolean clear(Body from, Body to) {
        return !rooms.free() || sees(from, to);
    }

    /** Where the pointer of a player is, no further than that and on a floor in sight. */
    private Vector3f pointed(Player player, float yaw, float most) {
        Vector3f from = player.body.position;
        float far = Math.max(0, open(player.body, yaw, Math.min(most, player.pointed > 0 ? player.pointed : most) + 0.4f) - 0.4f);
        for (; far > 0; far -= 0.4f) {
            Vector3f at = floor(new Vector3f(from).add((float) Math.sin(yaw) * far, 0, (float) Math.cos(yaw) * far));
            if (at != null && !rooms.fell(at)) return at;
        }
        return new Vector3f(from);
    }

    /**
     * All the effects of an ability on those that {@code in} says. {@code once}: what does not happen to anybody, such as a signal, goes with this one,
     * because the same ability may come here several times.
     */
    private void reach(Player by, GameAbility ability, Vector3f from, Predicate<Body> in, boolean once) {
        if (over()) return;
        List<Enemy> foes = peace ? List.of() : enemies.stream().filter(enemy -> enemy.dead < 0 && in.test(enemy.body)).toList();
        List<Player> all = players.values().stream().filter(player -> player.here() && in.test(player.body)).toList(), friends = all.stream().filter(player -> mates(by, player)).toList();
        List<Player> others = all.stream().filter(player -> foes(by, player)).toList();
        if (!peace && ability.does(GameAbility.Does.HURT)) for (Barrel barrel : List.copyOf(barrels)) if (in.test(barrel.body)) smash(barrel);
        for (GameAbility.Effect effect : ability.does) {
            List<Player> side = !effect.onlyMe ? friends : once && by.here() ? List.of(by) : List.of();
            float power = effect.amount * by.growth.more(Boon.MASTERY);
            switch (effect.does()) {
                case HURT -> {
                    if (effect.amount <= 0) continue;
                    for (Enemy enemy : foes) if (enemy.dead < 0) hit(by, enemy, effect.amount);
                    for (Player other : others) clash(by, other, by.power(effect.amount), from);
                }
                case HEAL -> {
                    for (Player friend : side) {
                        float more = Math.min(power * difficulty.heals, friend.maxHealth() - friend.health);
                        if (more <= 0 || !friend.alive()) continue;
                        friend.health += more;
                        event("taken", friend, more);
                    }
                }
                case PUSH -> {
                    for (Enemy enemy : foes) push(enemy, from, PUSHES, effect.metres / PUSHES);
                    for (Player other : others) fling(by, other, from, effect.metres);
                }
                case PULL -> {
                    for (Enemy enemy : foes) push(enemy, from, -PUSHES, Math.min(effect.metres, distance(enemy.body, from) - 1) / PUSHES);
                    for (Player other : others) fling(by, other, from, -Math.max(0, Math.min(effect.metres, distance(other.body, from) - 1)));
                }
                case STATUS -> {
                    Status status = effect.status();
                    if (status == null) continue;
                    if (!status.harmful) for (Player friend : side) friend.statuses.add(status, effect.level, effect.seconds);
                    else for (Enemy enemy : foes) if (enemy.dead < 0) {
                        // What burns it later is of this player too.
                        enemy.by = by;
                        wake(enemy);
                        add(enemy, status, effect.level, effect.seconds);
                    }
                    if (status.harmful) for (Player other : others) if (other.here() && other.safe <= 0 && !other.slips()) {
                        blame(by, other);
                        other.statuses.add(status, effect.level, effect.seconds);
                    }
                }
                case STUN -> {
                    for (Enemy enemy : foes) stun(enemy, effect.seconds);
                    for (Player other : others) stun(by, other, effect.seconds);
                }
                case SHIELD -> {
                    for (Player friend : side) {
                        friend.guard = Math.max(friend.guard, power);
                        friend.guardLeft = Math.max(friend.guardLeft, effect.seconds);
                        event("stand", friend, friend.body.width);
                    }
                }
                case CALL -> {
                    if (once) call(by, ability, effect, from);
                }
                case SIGNAL -> {
                    if (once) announce(effect.signal);
                }
            }
        }
    }

    /** What an ability threw got somewhere. */
    private void arrive(Thrown flying, Actor hit) {
        Player by = flying.owner;
        GameAbility ability = flying.cast;
        if (!players.containsValue(by)) return;
        Vector3f at = new Vector3f(flying.body.position).sub(0, 0.9f, 0);
        if (ability.radius > 0) {
            land(by, ability, at, flying.first);
            return;
        }
        tell(Look.LANDS, ability, flying, at, 0);
        // Something that touches comes from where it was thrown.
        reach(by, ability, by.body.position, body -> hit != null && body == hit.body, flying.first);
    }

    private void update(Zone zone, float seconds) {
        zone.life -= seconds;
        if (zone.life <= 0.001f || !players.containsValue(zone.owner)) zones.remove(zone);
        else if ((zone.beat -= seconds) <= 0) {
            zone.beat += ZONE_BEAT;
            land(zone.owner, zone.cast, zone.body.position, false);
        }
    }

    /** They come around that place, where there is room. The oldest ones of the same hero leave for them. */
    private void call(Player by, GameAbility ability, GameAbility.Effect effect, Vector3f around) {
        Body body = body(effect), eye = new Body(0.2f, 0.2f);
        eye.position.set(around);
        for (int i = 0, come = 0; i < 24 && come < effect.howMany; i++) {
            Vector3f at = floor(new Vector3f(around).add((float) Math.sin(i * 2.4f) * (1.2f + i / 8), 0, (float) Math.cos(i * 2.4f) * (1.2f + i / 8)));
            if (at == null || rooms.fell(at)) continue;
            body.position.set(at).add(0, 0.05f, 0);
            if (!world.free(body.box()) || !sees(eye, body)) continue;
            List<Ally> mine = allies.stream().filter(ally -> ally.owner == by).toList();
            if (mine.size() >= GameAbility.MOST_HELPERS) leave(mine.getFirst());
            if (allies.size() >= MAX_ALLIES) return;
            join(by, ability, effect, body.position, effect.seconds);
            come++;
        }
    }

    private static Body body(GameAbility.Effect effect) {
        Mobs.Size size = Mobs.size(effect.calls);
        return new Body(Math.clamp(size.width(), 0.4f, 1.2f), Math.clamp(size.height(), 0.4f, 2.4f));
    }

    private Ally join(Player by, GameAbility ability, GameAbility.Effect effect, Vector3f at, float seconds) {
        Ally ally = new Ally(by, ability, effect, body(effect));
        ally.body.position.set(at);
        ally.yaw = by.yaw;
        ally.life = Math.min(seconds, effect.seconds);
        if (ability.agile) ally.strides = strides(MobFoes.gait(effect.helper(), ally.body, ALLY_SPEED), ally.body);
        allies.add(ally);
        world.add(ally.body);
        return ally;
    }

    private void leave(Ally ally) {
        allies.remove(ally);
        world.remove(ally.body);
        event("fizzle", ally, 0);
    }

    /** It goes for the closest enemy that it sees, and otherwise stays with its hero. */
    private void update(Ally ally, float seconds) {
        Body body = ally.body;
        Player owner = ally.owner;
        ally.life -= seconds;
        if (ally.life <= 0 || !players.containsValue(owner)) {
            leave(ally);
            return;
        }
        ally.busy -= seconds;
        ally.rest -= seconds;
        body.velocity.x = body.velocity.z = 0;
        Strides strides = ally.strides;
        if (rooms.fell(body.position) || owner.alive() && (body.position.distance(owner.body.position) > 14 || distance(body, owner.body) > 3 && (strides == null || strides.lost()) && !sees(body, owner.body) || strides != null && strides.lost() && ally.alone)) {
            // As a tame animal does.
            body.still();
            body.position.set(owner.body.position);
            if (strides != null) strides.moved();
        }
        if (strides != null && strides.busy()) {
            show(ally, strides, strides.hop(seconds));
            return;
        }
        Enemy target = null;
        for (Enemy enemy : enemies) {
            if (peace || enemy.dead >= 0 || !enemy.active || reach(body, enemy.body) > ALLY_SEES || !sees(body, enemy.body)) continue;
            if (target == null || distance(body, enemy.body) < distance(body, target.body)) target = enemy;
        }
        // Of a team, it goes for its rivals too.
        Player rival = null;
        if (contest != null && !over()) for (Player player : players.values()) {
            if (!player.here() || !foes(owner, player) || player.safe > 0 || reach(body, player.body) > ALLY_SEES || !sees(body, player.body)) continue;
            float before = rival != null ? distance(body, rival.body) : target != null ? distance(body, target.body) : Float.POSITIVE_INFINITY;
            if (distance(body, player.body) < before) rival = player;
        }
        if (rival != null) target = null;
        ally.alone = target == null && rival == null;
        Body to = rival != null ? rival.body : target == null ? owner.body : target.body;
        float far = distance(body, to), near = target == null && rival == null ? 2 : (body.width + to.width) / 2 + 0.5f;
        boolean level = strides == null || !strides.hangs() && Math.abs(body.position.y - to.position.y) < STOREY;
        if (far > 0.1f) ally.yaw = angle(body, to);
        if (rival != null && far <= near + 0.3f && ally.rest <= 0 && level) {
            ally.rest = ALLY_REST;
            ally.act("attack", 0.4f);
            clash(owner, rival, ally.effect.amount * owner.growth.more(Boon.MASTERY), body.position);
        } else if (target != null && far <= near + 0.3f && ally.rest <= 0 && level) {
            ally.rest = ALLY_REST;
            ally.act("attack", 0.4f);
            target.looting = 0;
            target.by = owner;
            damage(target, wounds(target, GameFoe.ABILITIES, ally.effect.amount * owner.growth.more(Boon.MASTERY)));
        }
        if (strides != null) {
            strides.yaw = ally.yaw;
            strides.home(owner.body.position);
            Actor whom = rival != null ? rival : target == null ? owner : target;
            Strides.Does does = far > near || Math.abs(body.position.y - to.position.y) > STOREY ? strides.go(whom.to(strides.ways()), to.position, ALLY_SPEED, seconds, List.of()) : strides.stays(to.position, to);
            if (ally.busy <= 0) show(ally, strides, does);
            return;
        }
        if (far > near) {
            body.velocity.x = (float) Math.sin(ally.yaw) * ALLY_SPEED;
            body.velocity.z = (float) Math.cos(ally.yaw) * ALLY_SPEED;
            if (burns(body, body.velocity.x, body.velocity.z)) body.velocity.x = body.velocity.z = 0;
        }
        if (ally.busy <= 0) ally.animate(body.velocity.x != 0 || body.velocity.z != 0 ? "run" : "idle", false);
    }

    /** Null for whoever has nothing of this half way. */
    private Moment.Skilled skilled(Player player) {
        if (abilities.own().isEmpty()) return null;
        List<Moment.Left> left = new ArrayList<>();
        for (Zone zone : zones) if (zone.owner == player) left.add(new Moment.Left(zone.cast.name, -1, zone.body.position.x, zone.body.position.y, zone.body.position.z, zone.life));
        for (Ally ally : allies) if (ally.owner == player) left.add(new Moment.Left(ally.cast.name, ally.cast.does.indexOf(ally.effect), ally.stands().x, ally.stands().y, ally.stands().z, ally.life));
        List<Float> rests = new ArrayList<>();
        for (int i = 0; i < player.skills.rest.length; i++) rests.add(player.skills.preparing != null && player.skills.preparing == player.skills.has[i] ? 0 : player.skills.rest[i]);
        return left.isEmpty() && player.guard <= 0 && rests.stream().allMatch(rest -> rest <= 0) ? null : new Moment.Skilled(rests, player.guard, player.guardLeft, left);
    }

    private void restore(Player player, Moment.Skilled was) {
        List<Float> rests = Moment.some(was.rests());
        for (int i = 0; i < Math.min(rests.size(), player.skills.rest.length); i++) player.skills.rest[i] = Foe.limit(rests.get(i), 0, player.skills.again[i], 0);
        player.guard = Foe.limit(was.guard(), 0, 10_000, 0);
        player.guardLeft = Foe.limit(was.guardLeft(), 0, 30, 0);
        for (Moment.Left each : Moment.some(was.left()).stream().limit(2 * GameAbility.MOST_HELPERS).toList()) {
            Vector3f at = new Vector3f(each.x(), each.y(), each.z());
            if (!(abilities.find(each.ability()) instanceof GameAbility ability) || !at.isFinite() || at.distance(rooms.entrance(progress.room)) > ASTRAY || !(each.seconds() > 0)) continue;
            if (each.effect() < 0 && ability.stays > 0 && zones.size() < MAX_ZONES) {
                Zone zone = new Zone(player, ability, at);
                zone.life = Math.min(each.seconds(), ability.stays);
                zones.add(zone);
            } else if (each.effect() >= 0 && each.effect() < ability.does.size() && ability.does.get(each.effect()).does() == GameAbility.Does.CALL && allies.size() < MAX_ALLIES) {
                join(player, ability, ability.does.get(each.effect()), at, each.seconds());
            }
        }
    }

    /** Whether an ability with this radius reaches an enemy. */
    private boolean in(Player player, Enemy enemy, float radius) {
        return enemy.dead < 0 && reach(player.body, enemy.body) <= radius + enemy.body.width / 2 && (!rooms.free() || sees(player.body, enemy.body));
    }

    private List<Player> near(Player player, float radius) {
        return players.values().stream().filter(other -> other.here() && reach(player.body, other.body) <= radius).toList();
    }

    /** The others within reach of what somebody does, where the players hurt each other. */
    private List<Player> rivals(Player player, float radius) {
        if (!fights()) return List.of();
        return near(player, radius + player.body.width / 2).stream().filter(other -> foes(player, other) && Math.abs(other.body.position.y - player.body.position.y) < STOREY && (!rooms.free() || sees(player.body, other.body))).toList();
    }

    /** Half of what an enemy would take, or the first blow would decide. */
    private boolean clash(Player by, Player player, float amount, Vector3f from) {
        amount /= 2;
        if (contest != null) amount = Math.min(amount, player.maxHealth() * Contest.MOST_OF_A_BLOW);
        if (player.here() && player.safe <= 0 && !player.slips()) blame(by, player);
        // The difficulty is that of the enemies.
        return strike(player, amount / difficulty.damage, from.x, from.z);
    }

    private static void blame(Player by, Player player) {
        if (by == player) return;
        player.hurtBy = by.id;
        player.hurtLeft = Contest.CREDIT;
    }

    /** Pushes a rival some metres, or pulls with less than 0. It goes on in the prediction of who is pushed, as what throws them does. Without teams nobody moves another player. */
    private void fling(Player by, Player player, Vector3f from, float metres) {
        if (contest == null || metres == 0 || !player.here() || player.safe > 0 || player.slips() || over()) return;
        float x = player.body.position.x - from.x, z = player.body.position.z - from.z, far = (float) Math.hypot(x, z);
        if (far < 0.01f) return;
        float speed = Math.clamp(metres, -FURTHEST_PUSH, FURTHEST_PUSH) * PhysicsWorld.FRICTION;
        player.body.flung.set(x / far * speed, 0, z / far * speed);
        blame(by, player);
    }

    /** A rival cannot do anything with their hands for a moment. */
    private void stun(Player by, Player player, float seconds) {
        if (contest == null || !player.here() || player.safe > 0 || player.slips() || over()) return;
        player.strike = -1;
        player.attackCooldown = Math.max(player.attackCooldown, Math.min(seconds, LONGEST_STUN));
        player.act("hit", 0.25f);
        blame(by, player);
    }

    private void hit(Player player, Enemy enemy, float damage) {
        enemy.looting = 0;
        enemy.by = player;
        damage(enemy, wounds(enemy, GameFoe.ABILITIES, player.power(damage)));
    }

    /** It forgets what it was about to do. A boss does not. */
    private void stun(Enemy enemy, float seconds) {
        if (enemy.dead >= 0 || enemy.kind.boss) return;
        stop(enemy, false);
        enemy.windup = -1;
        enemy.move = null;
        enemy.act("hit", seconds);
    }

    // ---- Scenes ----

    /** What a player can do while a scene is on: ask to skip it, also from the floor. Their hero stands where it is, but does not hang in the air. */
    private void watch(Player player, InputCommand command, float seconds) {
        if ((command.buttons() & ~player.lastButtons & INTERACT) != 0 && logic.sceneTime() >= NO_SKIP) player.skips = true;
        player.lastButtons = command.buttons();
        if (!player.alive()) return;
        move(player, PlayerMotion.still(command, player.yaw), seconds);
        if (player.animation.equals("run")) player.animate("idle", false);
    }

    private long watching() {
        return players.values().stream().filter(player -> tick - player.heard <= SILENT).count();
    }

    private long skipping() {
        return players.values().stream().filter(player -> player.skips && tick - player.heard <= SILENT).count();
    }

    /** More than half: one alone decides, two have to agree, and with more nobody can stop the rest. */
    private long needed() {
        return watching() / 2 + 1;
    }

    /** The match while a scene is on: everybody is safe and stands still, and nothing that was on its way goes on. */
    private void watch() {
        for (Enemy enemy : enemies) {
            enemy.body.velocity.x = enemy.body.velocity.z = 0;
            if (enemy.dead < 0 && enemy.animation.equals("run")) enemy.animate("idle", false);
        }
        for (Player player : players.values()) {
            player.room = rooms.at(player.body.position);
            if (player.alive() && rooms.fell(player.body.position)) place(player);
        }
        if (skipping() >= needed()) logic.skip();
    }

    /** Each of these is done once, when the command that asks for it is not like the one before. */
    private void obey(Player player, int buttons, int before) {
        if (Orders.held(buttons) != Orders.held(before)) player.bag.hold(Orders.held(buttons));
        int from = Orders.from(buttons), what = Orders.what(buttons);
        if (what == Orders.NOTHING || ((buttons ^ before) & Orders.WHOLE) == 0) return;
        if (what == Orders.MOVE) {
            player.bag.move(from, Orders.to(buttons));
            return;
        }
        if (what == Orders.BOON) {
            improve(player, from, Orders.to(buttons));
            return;
        }
        if (what == Orders.TRADE || what == Orders.ENCHANT) {
            if (what == Orders.TRADE ? !trade(player, from, Orders.to(buttons)) : !enchant(player, from, Orders.to(buttons))) event("refuse", player, 0);
            return;
        }
        Ware ware = from < Orders.SLOTS ? player.bag.ware(from) : null;
        if (ware == null) return;
        if (what == Orders.SELL && !rules.coins) {
            event("refuse", player, 0);
        } else if (what == Orders.SELL) {
            int coins = player.bag.take(from, ware.goods().stack) * ware.price();
            earn(player, coins);
            event("sell", player, coins);
        } else if (what == Orders.DROP && leave(ware, 1, player.body.position, player, MAX_LOOT)) {
            player.bag.take(from, 1);
        } else {
            event("refuse", player, 0);
        }
    }

    /** All of it or nothing: who has less than it takes, or no room for what it gives, keeps what they have. */
    private boolean trade(Player player, int index, int trader) {
        if (trader >= traders.size() || index >= traders.get(trader).offers.size()) return false;
        Trader with = traders.get(trader);
        Trades.Offer offer = with.offers.get(index);
        if (!near(player, with, with.room) || with.stock(index) == 0) return false;
        if (offer.buys()) {
            if (player.coins + offer.coins() > Progress.MAX_COINS || !player.bag.spend(offer.ware(), offer.many())) return false;
            player.coins += offer.coins();
        } else {
            if (player.coins < offer.coins() || !player.bag.receive(offer.ware(), offer.many())) return false;
            player.coins -= offer.coins();
            got(player, offer.ware().goods());
        }
        stocks.take(with.from, index);
        player.deals++;
        event("trade", with, offer.coins());
        store();
        return true;
    }

    private boolean enchant(Player player, int slot, int to) {
        int index = to >> 2, offer = to & 3;
        if (index >= tables.size() || offer >= Enchanting.OFFERS || slot >= Orders.SLOTS) return false;
        Table table = tables.get(index);
        int price = rules.enchants(offer, table.gift.power);
        if (!near(player, table, table.room) || player.coins < price) return false;
        Ware into = Enchanting.offer(table.gift, player.bag.enchanted(), player.bag.ware(slot), offer);
        if (!player.bag.enchant(slot, into, Enchanting.lapis(offer))) return false;
        player.coins -= price;
        player.act("interact", 0.4f);
        event("enchant", table, offer);
        store();
        return true;
    }

    /** Whether a player can deal with something of a room. */
    private boolean near(Player player, Actor what, int room) {
        return player.alive() && roomCleared(room) && reach(player.body, what.body) <= INTERACT_RANGE;
    }

    /** The attack button does what the thing in the hand is for. {@code fresh}: it was pressed now, and not held from before. */
    private void use(Player player, boolean fresh) {
        Ware ware = player.bag.ware(player.bag.held());
        Goods goods = ware == null ? null : ware.goods();
        Goods.Use use = goods == null ? Goods.Use.WEAPON : goods.use;
        if (peace && (use == Goods.Use.WEAPON || use == Goods.Use.BOW || use == Goods.Use.THROW || goods != null && Drops.isThrown(goods))) return;
        switch (use) {
            case WEAPON -> swing(player, ware);
            case BOW -> {
                if (goods.own != null) {
                    fire(player, ware, fresh);
                    return;
                }
                int arrows = player.bag.find(Powers::isArrow);
                if (arrows >= 0) {
                    launch(player, player.bag.ware(arrows), Powers.arrow(ware, player.bag.ware(arrows)), arrows, ARROW_SPEED, Powers.draw(ware));
                    return;
                }
                // Without arrows it is only a stick.
                if (fresh) event("refuse", player, 0);
                swing(player, null);
            }
            case THROW -> launch(player, ware, Powers.toss(ware), player.bag.held(), goods.own == null ? THROW_SPEED : goods.own.flies, goods.own == null ? USUAL_BLOW : 1 / goods.speed);
            case KEY -> {
                if (fresh) turn(player, ware);
            }
            case EAT, DRINK -> {
                if (Drops.isThrown(goods)) launch(player, ware, Powers.toss(ware), player.bag.held(), THROW_SPEED, USUAL_BLOW);
                else if (fresh) consume(player, ware);
            }
            case WEAR, SHIELD, TOTEM -> {
                if (!fresh) return;
                if (player.bag.move(player.bag.held(), Bag.wornSlot(goods))) event("wear", player, goods.number);
                else event("refuse", player, 0);
                player.attackCooldown = USUAL_BLOW;
            }
        }
    }

    /** {@code weapon} is null for the bare hand. */
    private void swing(Player player, Ware weapon) {
        Powers.Blow blow = Powers.blow(weapon);
        player.weapon = weapon;
        player.combo = player.comboTime > 0 ? player.combo % 3 + 1 : 1;
        player.finisher = player.combo == 3;
        player.blow = blow;
        player.attackCooldown = player.finisher ? blow.seconds() * 4 / 3 : blow.seconds();
        player.comboTime = player.attackCooldown + COMBO_SECONDS;
        // In proportion to the time that it takes: 0.12 seconds for a sword, and 0.18 for its strong blow.
        player.strike = blow.seconds() * (player.finisher ? 0.4f : 0.267f);
        player.spinning = false;
        player.act(player.finisher ? "finisher" : player.combo == 2 ? "attack2" : "attack", player.attackCooldown - 0.05f);
        event(player.finisher ? "finish" : "swing", player, 0);
    }

    /** What the upgrades of the team add to something that takes this long, so that quick weapons gain the same as slow ones. */
    private float might(float seconds) {
        return MIGHT * progress.might * seconds / USUAL_BLOW;
    }

    /** One of a slot flies where the player looks. */
    private void launch(Player player, Ware ware, Powers.Toss toss, int slot, float speed, float seconds) {
        if (thrown.size() >= MAX_THROWN) return;
        player.bag.take(slot, 1);
        player.attackCooldown = seconds;
        player.strike = -1;
        boolean arrow = ware.goods().own == null && speed == ARROW_SPEED;
        player.act(arrow ? "shoot" : "throw", 0.35f);
        event(arrow ? "shoot" : "throw", player, ware.goods().number);
        fly(player, ware, toss.harder(might(seconds)).times(player.kind.shots * player.growth.more(Boon.STEADY_HAND)), player.yaw, speed);
    }

    /** An own weapon shoots, if there is what it takes. */
    private void fire(Player player, Ware weapon, boolean fresh) {
        if (thrown.size() >= MAX_THROWN) return;
        GameItem own = weapon.goods().own;
        Goods ammo = goods.find(own.ammo);
        int slot = own.ammo.isEmpty() || ammo == null ? -1 : player.bag.find(ammo::equals);
        if (!own.ammo.isEmpty() && slot < 0 || player.mana < own.cost) {
            if (fresh) event("refuse", player, 0);
            swing(player, null);
            return;
        }
        if (slot >= 0) player.bag.take(slot, 1);
        player.mana -= own.cost;
        player.attackCooldown = Powers.draw(weapon);
        player.strike = -1;
        player.act("shoot", Math.min(0.35f, player.attackCooldown));
        event("shoot", player, weapon.goods().number);
        float aside = own.spread > 0 ? (float) Math.toRadians((random.nextFloat() - 0.5f) * own.spread * 2) : 0;
        fly(player, weapon, Powers.shot(weapon).harder(might(player.attackCooldown)).times(player.kind.shots * player.growth.more(Boon.STEADY_HAND)), player.yaw + aside, own.flies);
    }

    /** Uses a key: its signal goes out, if its object is near. */
    private void turn(Player player, Ware ware) {
        GameItem own = ware.goods().own;
        player.attackCooldown = USUAL_BLOW;
        if (own.sends().isEmpty() || !own.near.isEmpty() && !close(player, own.near)) {
            event("refuse", player, 0);
            return;
        }
        if (own.spent) player.bag.take(player.bag.held(), 1);
        player.act("interact", 0.4f);
        event("key", player, ware.goods().number);
        announce(own.signal);
        store();
    }

    /** Whether some object of the level with that name is within reach. A gate is as near as its closest side. */
    private boolean close(Player player, String name) {
        for (Entity entity : level.entities()) {
            if (!entity.name.strip().equalsIgnoreCase(name)) continue;
            BoxCollider solid = entity.get(BoxCollider.class);
            Vector3f at = entity.worldMatrix().getTranslation(new Vector3f()), from = player.body.position;
            Box box = solid != null ? solid.box() : Box.centered(at.x, at.y, at.z, 0.1f, 0.1f, 0.1f);
            if (box.overlaps(Box.centered(from.x, from.y + player.body.height / 2, from.z, INTERACT_RANGE * 2, STOREY * 2, INTERACT_RANGE * 2))) return true;
        }
        return false;
    }

    /** What a thing of an ability does by itself. */
    private static final Powers.Toss NOTHING = new Powers.Toss(0, 0, 0, 0, 0, 0, 0, false);

    /** Null when there are too many. */
    private Thrown fly(Player player, Ware ware, Powers.Toss toss, float yaw, float speed) {
        if (thrown.size() >= MAX_THROWN) return null;
        Thrown flying = new Thrown(nextId++, player, ware, toss);
        flying.yaw = yaw;
        // The slow ones of a game get as far as they need too.
        if (ware.goods().own != null) flying.life = Math.max(flying.life, 12 / speed);
        // From inside the player, the only place that is surely free.
        flying.body.position.set(player.body.position).add(0, 0.9f, 0);
        flying.body.velocity.set((float) Math.sin(yaw) * speed, 0, (float) Math.cos(yaw) * speed);
        thrown.add(flying);
        world.add(flying.body);
        return flying;
    }

    private void consume(Player player, Ware ware) {
        Goods goods = ware.goods();
        Brew brew = ware.brew();
        float heal = Powers.heal(ware), mana = Powers.mana(goods), most = player.maxHealth();
        List<Brew.Dose> doses = brew == null ? Powers.doses(goods) : brew.doses;
        boolean cures = goods.name().equals("milk_bucket") && player.statuses.text() != null || goods.name().equals("honey_bottle") && player.statuses.has(Status.POISON);
        player.attackCooldown = 0.8f;
        if (heal >= 0 && player.health >= most && (mana == 0 || player.mana >= player.maxMana()) && doses.isEmpty() && !cures) {
            event("refuse", player, 0);
            return;
        }
        player.bag.take(player.bag.held(), 1);
        // Bad food hurts, but nobody dies of it.
        float after = Math.clamp(player.health + heal, Math.min(1, player.health), most), change = after - player.health;
        player.health = after;
        player.mana = Math.min(player.maxMana(), player.mana + mana);
        if (goods.name().equals("milk_bucket")) player.statuses.clear();
        if (goods.name().equals("honey_bottle")) player.statuses.remove(Status.POISON);
        for (Brew.Dose dose : doses) player.statuses.add(dose.status(), dose.level(), dose.seconds());
        player.act("eat", 0.6f);
        event(goods.use == Goods.Use.EAT ? "eat" : "drink", player, Math.max(0, change));
        if (change < 0) event("hurt", player, -change);
    }

    /** Puts something in the bag, and what does not fit on the floor. */
    private void give(Player player, Ware ware, int count) {
        if (!rules.bag()) return;
        int kept = player.bag.add(ware, count);
        if (kept > 0) got(player, ware.goods());
        if (kept < count) leave(ware, count - kept, player.body.position, null, MAX_LOOT);
    }

    private void got(Player player, Goods goods) {
        event("pick", player, goods.number);
        // The collection is of the items of Minecraft. Each computer remembers those of a game, see {@link OwnItems}.
        if (goods.own != null || player.found.get(goods.number)) return;
        player.found.set(goods.number);
        event("found", player, goods.number);
    }

    /** What the chest has for each player. */
    private void treasure(Player player) {
        if (!inside.isEmpty()) {
            for (Items.Thing thing : inside) if (thing.goods() != null) give(player, Ware.of(thing.goods()), thing.many());
            return;
        }
        give(player, Ware.of("diamond_sword"), 1);
        give(player, Ware.of("golden_apple"), 1);
        float luck = Drops.luck(rooms.chest() + 2, progress.depth);
        for (int i = 0; i < 2; i++) {
            Goods goods = Drops.pick(random, luck, player.found);
            give(player, Drops.filled(random, goods), Drops.count(random, goods));
        }
    }

    private void leave(List<Items.Thing> things, Vector3f at) {
        for (Items.Thing thing : things) if (thing.goods() != null) leave(Ware.of(thing.goods()), thing.many(), at, null, MAX_LOOT);
    }

    /** An enemy or a barrel leaves something, unless the floor is already full. */
    private void leaveSomething(int room, Vector3f at) {
        if (!rules.drops || !rules.bag()) return;
        Player near = anyone();
        Goods goods = Drops.pick(random, Drops.luck(room, progress.depth), near == null ? new BitSet() : near.found);
        leave(Drops.filled(random, goods), Drops.count(random, goods), at, null, MAX_GOODS);
    }

    /** Puts items on the floor, with others of the same if there are. False when there are {@code most} things there. */
    private boolean leave(Ware ware, int count, Vector3f at, Player by, int most) {
        if (!rules.bag()) return false;
        for (Loot item : loot) {
            if (!ware.equals(item.ware) || item.coins + count > ware.goods().stack || item.body.position.distance(at) > TAKE) continue;
            item.coins += count;
            if (by != null) {
                item.shy = by;
                item.old += count;
            }
            return true;
        }
        if (loot.size() >= most) return false;
        Loot item = drop(Look.DROP + ware.code(), count, at);
        item.shy = by;
        if (by != null) item.old = count;
        return true;
    }

    private boolean canOpen(Player player) {
        return chest != null && !progress.sword && reach(player.body, chest.body) < INTERACT_RANGE && roomCleared(rooms.chest());
    }

    private int level(int shrine) {
        return shrine == 0 ? progress.might : shrine == 1 ? progress.vigor : progress.spirit;
    }

    private int price(int shrine) {
        return PRICE * (level(shrine) + 1);
    }

    /** The shrine that would answer to this player, or null. */
    private Shrine shrine(Player player) {
        Shrine near = null;
        for (Shrine shrine : shrines) {
            if (shrine == null || !roomCleared(shrine.room) || reach(player.body, shrine.body) > INTERACT_RANGE) continue;
            if (near == null || distance(player.body, shrine.body) < distance(player.body, near.body)) near = shrine;
        }
        Actor other = seller(player);
        return near != null && other != null && distance(player.body, other.body) < distance(player.body, near.body) ? null : near;
    }

    /** The villager or the table that would answer to this player, or null. */
    private Actor seller(Player player) {
        Actor near = null;
        for (Trader trader : traders) if (near(player, trader, trader.room) && (near == null || distance(player.body, trader.body) < distance(player.body, near.body))) near = trader;
        for (Table table : tables) if (near(player, table, table.room) && (near == null || distance(player.body, table.body) < distance(player.body, near.body))) near = table;
        return near;
    }

    /** One pays and everyone gets stronger. */
    private void buy(Player player) {
        Shrine shrine = shrine(player);
        if (shrine == null || level(shrine.kind) >= Progress.MAX_LEVEL) return;
        int price = price(shrine.kind);
        if (player.coins < price) {
            event("refuse", shrine, 0);
            return;
        }
        player.coins -= price;
        player.act("interact", 0.4f);
        switch (shrine.kind) {
            case 0 -> progress.might++;
            case 1 -> {
                progress.vigor++;
                for (Player other : players.values()) if (other.alive()) other.health += VIGOR;
            }
            default -> progress.spirit++;
        }
        event("upgrade", shrine, shrine.kind);
        store();
    }

    @Override
    public void tick(float seconds) {
        tick++;
        // A scene goes on to its end, because nobody can choose until then.
        if (frozen || logic.scene() == null && waiting()) return;
        if (contest != null && contest.gathering()) {
            if (contest.gather(seconds, players.values().stream().noneMatch(player -> player.choosing || player.away))) begin();
            return;
        }
        boolean rests = logic.scene() == null && resting();
        logic.rest(rests);
        if (logic.scene() != null || rests) {
            watch();
        } else {
            if (state == PLAYING && !players.isEmpty()) progress.seconds += seconds;
            for (Player player : players.values()) update(player, seconds);
            ways.values().forEach(some -> some.work(STEPS));
            if (!gaits.isEmpty()) {
                // Those that know their ways leave their part to the others.
                int busy = 0;
                for (Ways some : gaits.values()) if (some.busy()) busy++;
                int each = busy == 0 ? IDLE : (HOPS - IDLE * gaits.size()) / busy;
                for (Ways some : gaits.values()) some.work(some.busy() ? each : IDLE);
                crowd.clear();
                for (Enemy enemy : enemies) if (enemy.dead < 0) crowd.add(enemy.body);
            }
            if (moves && tick % CHANGES == 0) changed();
            for (Enemy enemy : List.copyOf(enemies)) update(enemy, seconds);
            for (Trader trader : traders) look(trader);
            for (Speaker speaker : speakers) look(speaker);
            for (Shot shot : List.copyOf(shots)) update(shot, seconds);
            for (Mark mark : List.copyOf(marks)) update(mark, seconds);
            for (Thrown flying : List.copyOf(thrown)) update(flying, seconds);
            for (Zone zone : List.copyOf(zones)) update(zone, seconds);
            for (Ally ally : List.copyOf(allies)) update(ally, seconds);
            if (quest != null && !over() && !players.isEmpty()) quest.tick(seconds, players.values().stream().filter(Player::here).map(player -> player.body).toList(), !someoneAlive());
            if (contest != null && !over() && !players.isEmpty() && contest.tick(seconds, contestants()) >= 0) win(anyone());
        }
        if (logic.scene() == null) story.tick();
        send();
        // The fallen touch nothing until they come back.
        logic.tick(seconds, players.values().stream().filter(Player::alive).map(player -> player.body).toList());
        world.step(seconds);
        if (logic.scene() == null && !rests) {
            for (Loot item : List.copyOf(loot)) update(item, seconds);
            for (Item item : items) update(item, seconds);
        }
        if (rooms.free()) explore();
        for (int room = progress.room; !rooms.free() && room < rooms.last() && reached(room) && roomCleared(room); room++) {
            progress.room = room + 1;
            doors.get(room).open();
            event("door", doors.get(room), room);
            store();
        }
        while (!rooms.free() && (cleared < progress.room || cleared == rooms.last() && roomCleared(cleared))) logic.send(clearedSignal(cleared++), 0);
        // Levels made with the editor may have no golem, and they can be won too.
        int last = rooms.last();
        if (!crystalShown && (rooms.free() ? behind(last) : progress.room == last && reached(last)) && roomCleared(last) && ambushes.stream().noneMatch(Ambush::boss)) showCrystal();
        sinceSaved += seconds;
        // Between two ticks everything agrees, so what happened in this one is saved now. The end was saved by itself.
        if (!over() && (unsaved || file != null && sinceSaved >= SAVE_SECONDS && someoneAlive())) write(half());
    }

    /** The match between teams begins, with everybody at their places. */
    private void begin() {
        for (Player player : players.values()) {
            if (player.alive()) comeBack(player);
        }
        if (anyone() != null) event("match begins", anyone(), 0);
        store();
    }

    /** A villager turns to whoever comes close. */
    private void look(Actor trader) {
        Player near = null;
        for (Player player : players.values()) {
            if (player.alive() && reach(player.body, trader.body) < 6 && (near == null || distance(player.body, trader.body) < distance(near.body, trader.body))) near = player;
        }
        // Not at each step, which would be news for everybody.
        if (near != null && Math.abs(turn(trader.yaw, angle(trader.body, near.body))) > 0.2f) trader.yaw = angle(trader.body, near.body);
    }

    /** With areas: marks the rooms where somebody stands, and those of them that have no enemies left open all their doors. */
    private void explore() {
        for (Player player : players.values()) {
            if (!player.alive() || !player.body.onGround && !player.body.swims || Progress.has(progress.visited, player.room)) continue;
            progress.visited |= 1L << player.room;
            // Whoever falls comes back to the newest one.
            progress.room = player.room;
            store();
        }
        for (int room = 0; room < rooms.count(); room++) {
            if (Progress.has(progress.visited, room) && !behind(room) && roomCleared(room)) {
                progress.cleared |= 1L << room;
                for (int i = 0; i < rooms.doors().size(); i++) {
                    if (!rooms.doors().get(i).joins(room) || !doors.get(i).collider.enabled) continue;
                    doors.get(i).open();
                    event("door", doors.get(i), i);
                    changed();
                }
                store();
            }
            if (!behind(room) || Progress.has(told, room)) continue;
            told |= 1L << room;
            logic.send(clearedSignal(room), 0);
        }
    }

    /** Something solid is gone, and there may be another way through. */
    private void changed() {
        ways.values().forEach(Ways::forget);
        gaits.values().forEach(Ways::forget);
    }

    private boolean someoneAlive() {
        return players.values().stream().anyMatch(Player::alive);
    }

    /** With everybody fallen there is no moment to go back to, and the next match begins at the door of the room. */
    private Moment half() {
        return file == null || !someoneAlive() ? null : moment();
    }

    /** Saves before leaving. With everybody fallen the last save stays. */
    void keep() {
        if (file != null && !frozen && !over() && someoneAlive()) write(half());
    }

    /** After an error: another match does not go back to what may have caused it, only to the room. */
    void forget() {
        if (file == null || over()) return;
        file = null;
        save.accept(stored.fromTheRoom());
    }

    /** An empty room only counts once someone walks into it, or a level without enemies would start at its end. */
    private boolean reached(int room) {
        return players.values().stream().anyMatch(player -> rooms.at(player.body.position) >= room);
    }

    private boolean roomCleared(int room) {
        if (!peace) for (Enemy enemy : enemies) if (enemy.room == room && enemy.dead < 0) return false;
        return true;
    }

    /** Asks for a save at the end of the tick. */
    private void store() {
        unsaved = true;
    }

    private void write(Moment moment) {
        unsaved = false;
        sinceSaved = 0;
        // The save belongs to whoever has been in the match the longest: the host in single player and co-op.
        List<Moment.Hero> heroes = heroes();
        if (!players.isEmpty()) {
            Moment.Hero owner = heroes.getFirst();
            progress.owner = owner.name();
            progress.ownerKey = owner.key();
            progress.coins = owner.coins();
            progress.potions = owner.potions();
            progress.bag = owner.bag();
            progress.found = owner.found();
            progress.hero = owner.hero();
            progress.growth = owner.growth();
            progress.heard = owner.heard();
            progress.trades = stocks.text();
            progress.friends = heroes.stream().skip(1).limit(MAX_ABSENT).map(Moment.Hero::belongings).toList();
        }
        progress.tasks = story.book().saved();
        stored = progress.copy();
        stored.moment = moment;
        save.accept(stored.copy());
    }

    private void update(Player player, float seconds) {
        player.room = rooms.at(player.body.position);
        boolean fell = rooms.fell(player.body.position);
        if (!player.alive()) {
            player.air = AIR;
            if (state == LOST) return;
            player.down += seconds;
            player.helped -= seconds;
            player.raise = player.helped > 0 ? player.raise + seconds : Math.max(0, player.raise - 2 * seconds);
            if (player.raise >= RAISE_SECONDS && !over()) {
                raise(player);
                return;
            }
            player.respawn = (hope(player) ? Math.max(HELP_SECONDS, rules.secondsDown) : rules.secondsDown) - player.down;
            // Nobody is taken to the door out of the hands of a companion.
            if (player.helped > 0 && !player.asked) player.respawn = Math.max(player.respawn, 0.1f);
            if (player.respawn <= 0 || player.asked) {
                player.health = player.maxHealth();
                player.mana = player.maxMana();
                player.busy = 0;
                player.animate("idle", true);
                player.calm = GameRules.CALM;
                player.mercy = rules.even() ? GameRules.MERCY : 0;
                comeBack(player);
                event("respawn", player, 0);
            }
            return;
        }
        player.safe -= seconds;
        player.hurtLeft -= seconds;
        if (player.away || player.choosing) {
            if (fell) place(player);
            return;
        }
        // Wings take the player back to the door.
        Goods back = player.bag.at(Orders.WORN + Goods.Worn.CHEST.ordinal());
        if (fell && (over() || back != null && back.name().equals("elytra"))) {
            place(player);
            event("teleport", player, 0);
        } else if (fell) {
            player.dodge.left = player.safe = 0;
            player.skills.stop();
            player.guard = 0;
            player.out = true;
            hurt(player, player.health);
            // Saved by a totem.
            player.out = !player.alive();
            if (player.alive()) place(player);
            return;
        }
        player.attackCooldown -= seconds;
        player.stand -= seconds;
        if (player.guard > 0 && (player.guardLeft -= seconds) <= 0) player.guard = 0;
        player.dark -= seconds;
        player.potionCooldown -= seconds;
        player.busy -= seconds;
        player.comboTime -= seconds;
        player.mercy -= seconds;
        player.calm += seconds;
        if (rules.healthEachSecond > 0 && player.calm >= GameRules.CALM) player.health += rules.healthEachSecond * seconds;
        if (rules.comesBack.equals(GameRules.THERE) && player.body.onGround && !player.body.wet && !player.body.burning) stand(player, seconds);
        player.mana = Math.min(player.maxMana(), player.mana + player.recovery() * seconds);
        // Something that gave health may have been taken off.
        player.health = Math.min(player.health, player.maxHealth());
        player.statuses.tick(seconds, HERO_BEAT, (status, level) -> beat(player, status, level));
        if (!player.alive()) return;
        if (liquids) soak(player, seconds);
        if (!player.alive()) return;
        if (player.strike >= 0 && (player.strike -= seconds) < 0) strike(player);
    }

    /** What water and lava do to a hero, where the last move left them. */
    private void soak(Player player, float seconds) {
        Body body = player.body;
        if (body.burning) player.statuses.add(Status.FIRE, 1, LAVA_BURNS);
        else if (body.wet && player.statuses.has(Status.FIRE)) {
            player.statuses.remove(Status.FIRE);
            event("extinguish", player, 0);
        }
        player.soaked = Math.max(0, player.soaked - seconds);
        if (body.harm > 0 && player.soaked == 0 && !(body.burning && player.statuses.has(Status.FIRE_RESISTANCE))) {
            player.soaked = SOAK_BEAT;
            wound(player, body.harm, false);
            if (!player.alive()) return;
        }
        Volume over = world.liquid(body.position.x, body.position.y + EYES, body.position.z);
        if (over == null || over.kind != Volume.Kind.WATER) {
            player.air = Math.min(AIR, player.air + 5 * seconds);
            player.drowned = 0;
            return;
        }
        if (player.safe > 0 || (player.air = Math.max(0, player.air - seconds)) > 0 || (player.drowned -= seconds) > 0) return;
        player.drowned = 1;
        event("drown", player, 0);
        wound(player, DROWNS, false);
    }

    /** Whether somebody who goes that way falls into lava. Whoever is in it already goes anywhere. */
    private boolean burns(Body body, float x, float z) {
        if (!lava || body.burning || x == 0 && z == 0) return false;
        float length = (float) Math.sqrt(x * x + z * z), ahead = body.width / 2 + 0.4f;
        Vector3f at = new Vector3f(body.position.x + x / length * ahead, body.position.y + 0.5f, body.position.z + z / length * ahead);
        PhysicsWorld.Hit floor = world.raycast(at, new Vector3f(0, -1, 0), 8);
        float down = floor == null ? 8 : floor.distance();
        return world.in(Volume.Kind.LAVA, new Box(at.x - 0.1f, at.y - down, at.z - 0.1f, at.x + 0.1f, at.y, at.z + 0.1f));
    }

    /** What lasts on a hero, little by little. A dodge does not help. */
    private void beat(Player player, Status status, int level) {
        if (over() || !player.alive()) return;
        event("status", player, status.ordinal());
        switch (status) {
            case REGENERATION -> player.health = Math.min(player.maxHealth(), player.health + REGENERATES * level * HERO_BEAT);
            // As in Minecraft, nobody dies of it.
            case POISON -> {
                if (player.health > (rules.oneHit ? player.health : Math.max(1, rules.eachWound))) wound(player, Math.min(player.health - 1, POISONS * level * HERO_BEAT), false);
            }
            case WITHER -> wound(player, WITHERS * level * HERO_BEAT, false);
            case FIRE -> {
                if (!player.statuses.has(Status.FIRE_RESISTANCE)) wound(player, BURNS * level * HERO_BEAT, false);
            }
            default -> { }
        }
    }

    private void beat(Enemy enemy, Status status, int level) {
        if (enemy.dead >= 0) return;
        event("status", enemy, status.ordinal());
        switch (status) {
            case POISON -> {
                if (enemy.health > 1) damage(enemy, Math.min(enemy.health - 1, POISONS_ENEMY * level * ENEMY_BEAT * takes(enemy, status)), false);
            }
            case WITHER -> damage(enemy, WITHERS_ENEMY * level * ENEMY_BEAT * takes(enemy, status), false);
            case FIRE -> damage(enemy, BURNS_ENEMY * level * ENEMY_BEAT * takes(enemy, status), false);
            default -> { }
        }
    }

    private static void add(Enemy enemy, Status status, int level, float seconds) {
        if (enemy.kind.nature.stands(status) || takes(enemy, status) == 0) return;
        // What does not hurt by itself lasts more or less.
        boolean hurts = status == Status.FIRE || status == Status.POISON || status == Status.WITHER;
        enemy.statuses.add(status, level, hurts ? seconds : seconds * takes(enemy, status));
    }

    private static float takes(Enemy enemy, Status status) {
        return enemy.own == null ? 1 : enemy.own.takes(status.id);
    }

    /** What is left of a wound of one kind after what a game says of the enemy, its armour and its shield. */
    private static float wounds(Enemy enemy, String against, float amount) {
        if (enemy.own != null) amount *= enemy.own.takes(against) * enemy.own.stops();
        return enemy.shield > 0 ? amount * SHIELDED : amount;
    }

    private static void add(Enemy enemy, List<Brew.Dose> doses) {
        for (Brew.Dose dose : doses) add(enemy, dose.status(), dose.level(), dose.seconds());
    }

    private void strike(Player player) {
        Powers.Blow blow = player.blow;
        float damage = player.spinning ? blow.damage() * SPIN_POWER + MIGHT * progress.might : (blow.damage() + might(blow.seconds())) * (player.finisher ? FINISHER : 1);
        damage *= player.statuses.strength() * player.kind.blows * player.growth.more(player.spinning ? Boon.MASTERY : Boon.STRONG_ARM);
        for (Barrel barrel : List.copyOf(barrels)) if (reaches(player, barrel)) smash(barrel);
        for (Enemy enemy : List.copyOf(enemies)) {
            if (enemy.dead >= 0) continue;
            // Rooms may share a wall now.
            if (!reaches(player, enemy) || rooms.free() && !sees(player.body, enemy.body)) continue;
            push(enemy, player.body.position, blow.push());
            add(enemy, Status.FIRE, 1, Powers.flames(player.weapon));
            if (player.weapon != null) add(enemy, Powers.leaves(player.weapon.goods()));
            enemy.looting = player.weapon == null ? 0 : player.weapon.level(Enchant.LOOTING);
            enemy.by = player;
            damage(enemy, wounds(enemy, player.spinning ? GameFoe.ABILITIES : GameFoe.BLOWS, damage * Powers.against(player.weapon, enemy.kind.nature.undead(), enemy.kind.nature.arthropod())));
        }
        for (Player other : rivals(player, SPIN_RADIUS + blow.reach())) {
            if (!reaches(player, other) || !clash(player, other, damage, player.body.position)) continue;
            fling(player, other, player.body.position, blow.push() * 0.15f);
            if (Powers.flames(player.weapon) > 0) other.statuses.add(Status.FIRE, 1, Powers.flames(player.weapon));
            if (player.weapon != null) leave(other, Powers.leaves(player.weapon.goods()));
        }
    }

    private static void push(Enemy enemy, Vector3f from, float speed) {
        if (speed > 0) push(enemy, from, speed, 0.2f);
    }

    /** With less than 0 it comes closer. */
    private static void push(Enemy enemy, Vector3f from, float speed, float seconds) {
        if (enemy.kind.boss || seconds <= 0) return;
        float x = enemy.body.position.x - from.x, z = enemy.body.position.z - from.z, far = Math.max(0.01f, (float) Math.hypot(x, z));
        enemy.pushed = seconds;
        enemy.pushX = x / far * speed;
        enemy.pushZ = z / far * speed;
    }

    private boolean reaches(Player player, Actor target) {
        float reach = (player.spinning ? SPIN_RADIUS : player.blow.reach()) + target.body.width / 2 - 0.4f;
        if (reach(player.body, target.body) > reach) return false;
        return player.spinning || Math.abs(turn(player.yaw, angle(player.body, target.body))) <= player.blow.arc();
    }

    private void smash(Barrel barrel) {
        barrels.remove(barrel);
        barrel.collider.enabled = false;
        changed();
        event("smash", barrel, 0);
        float luck = random.nextFloat();
        if (!rules.drops) return;
        if (luck < 0.2f * difficulty.potions) {
            if (rules.potions) drop("potion", 0, barrel.body.position);
        } else if (luck < 0.6f) leaveSomething(rooms.at(barrel.body.position), barrel.body.position);
        else if (rules.coins) drop("coin", 4, barrel.body.position);
    }

    private void damage(Enemy enemy, float amount) {
        damage(enemy, amount, true);
    }

    /** {@code stops}: it feels the blow, and does nothing for a moment. */
    private void damage(Enemy enemy, float amount, boolean stops) {
        wake(enemy);
        if (enemy.by != null) enemy.by.dealt += Math.clamp(amount, 0, Math.max(0, enemy.health));
        enemy.health -= amount;
        event("hit", enemy, amount);
        if (enemy.health > 0) {
            if (stops && !enemy.kind.boss && enemy.windup < 0) enemy.act("hit", 0.3f);
            phases(enemy);
            boolean calls = enemy.kind.foe != null && !enemy.kind.foe.angry.isBlank();
            if (!enemy.enraged && enemy.health < enemy.maxHealth / 2 && (calls || !enemy.moves.isEmpty())) {
                enemy.enraged = true;
                event("summon", enemy, 0);
                if (calls) announce(enemy.kind.foe.angry);
                if (enemy.kind != Kind.GOLEM) return;
                for (float z : new float[] {-5, 0, 4}) {
                    // Without an altar they come out of the golem, the only place that is surely free.
                    Vector3f at = altar == null || rooms.free() ? new Vector3f(enemy.body.position).add(-0.4f, 0, z / 10) : new Vector3f(altar.body.position).add(-3, 0, z);
                    wake(enemy(Kind.MINION, 0, enemy.room, at, (float) -Math.PI / 2));
                }
            }
            return;
        }
        enemy.health = 0;
        enemy.dead = 0;
        enemy.animate("death", true);
        enemy.body.velocity.zero();
        world.remove(enemy.body);
        // Who did it, for whoever counts them, or 0.
        event("death", enemy, enemy.by == null ? 0 : enemy.by.id);
        if (enemy.by != null && enemy.by.alive()) enemy.by.health = Math.min(enemy.by.maxHealth(), enemy.by.health + enemy.by.growth.sum(Boon.DRAIN));
        teach(enemy);
        story.defeated(name -> means(enemy, name));
        if (enemy.own != null) fall(enemy);
        if (enemy.kind.foe != null && enemy.caller == null) announce(enemy.kind.foe.signal);
        // What others call leaves nothing, or there would be no end to it.
        if (enemy.caller != null) return;
        if (enemy.kind.coins > 0 && rules.drops && rules.coins) drop("coin", Math.round(enemy.kind.coins * (1 + LOOTS * enemy.looting)), enemy.body.position);
        if (random.nextFloat() < enemy.kind.potion * difficulty.potions && rules.drops && rules.potions) drop("potion", 0, enemy.body.position);
        if (random.nextFloat() < enemy.kind.goods + (enemy.kind.goods > 0 ? FINDS * enemy.looting : 0)) leaveSomething(enemy.room, enemy.body.position);
        Foe foe = enemy.kind.foe;
        if (foe != null && !foe.drops.isBlank() && (foe.chance >= 1 || random.nextFloat() < foe.chance)) leave(goods.list(foe.drops), enemy.body.position);
        // The last one of a room leaves something for each player, and a boss a little more.
        int more = enemy.kind.goods <= 0 || !rules.drops || !rules.bag() ? 0 : (enemy.kind.boss ? 2 : 0) + (roomCleared(enemy.room) ? players.size() : 0);
        for (int i = 0; i < more; i++) {
            // One of those of a boss is enchanted.
            if (i == 0 && enemy.kind.boss) leave(Drops.enchanted(random, Drops.luck(enemy.room + 1, progress.depth), progress.depth), 1, enemy.body.position, null, MAX_LOOT);
            else leaveSomething(enemy.room + 1, enemy.body.position);
        }
        // With a boss that has its own attacks falls all that came to help it.
        if (enemy.kind.boss && !enemy.moves.isEmpty()) {
            marks.clear();
            for (Enemy other : List.copyOf(enemies)) {
                if (other.dead >= 0 || other.kind.boss || other.room != enemy.room) continue;
                // Waking up with several players gives it more health.
                wake(other);
                other.by = null;
                damage(other, Math.max(10_000, other.health));
            }
            if (enemy.kind == Kind.GOLEM) showCrystal();
        }
    }

    private void showCrystal() {
        if (crystalShown || altar == null || goal != null && goal.special()) return;
        crystalShown = true;
        Loot crystal = drop("crystal", 0, front(altar.body.position));
        event("crystal", crystal, 0);
        altar.animate("active", false);
    }

    /** Next to the altar: to the west, or with areas on the first side with a floor. */
    private Vector3f front(Vector3f altar) {
        Body body = new Body(0.8f, 1.8f);
        for (float[] side : new float[][] {{-2.5f, 0}, {0, 2.5f}, {2.5f, 0}, {0, -2.5f}}) {
            body.position.set(altar).add(side[0], 0, side[1]);
            if (!rooms.free() || world.free(body.box()) && stands(body)) return body.position;
        }
        return body.position.set(altar).add(0, 1.3f, 0);
    }

    private Loot drop(String type, int coins, Vector3f at) {
        Loot item = new Loot(nextId++, type, coins);
        float side = type.equals("potion") ? 0.7f : 0;
        item.body.position.set(at.x + side, at.y + 0.1f, at.z + side / 2);
        if (item.ware != null) {
            // Around, and not one inside another.
            item.body.position.add((float) Math.cos(item.id * 2.4f) * 0.8f, 0, (float) Math.sin(item.id * 2.4f) * 0.8f);
        }
        // A row has nothing next to its walls.
        if ((item.ware != null || rooms.free()) && !world.free(item.body.box())) item.body.position.set(at.x, at.y + 0.1f, at.z);
        loot.add(item);
        world.add(item.body);
        return item;
    }

    /** Whether an enemy would rather go for the first one. Whoever makes a stand near it goes before the others. */
    private static boolean closer(Body from, Player one, Player other) {
        boolean stands = one.stand > 0 && distance(from, one.body) <= STAND_RADIUS + 2, too = other.stand > 0 && distance(from, other.body) <= STAND_RADIUS + 2;
        return stands != too ? stands : distance(from, one.body) < distance(from, other.body);
    }

    private void wake(Enemy enemy) {
        if (enemy.active) return;
        enemy.active = true;
        float scale = 1 + difficulty.company * Math.max(0, players.size() - 1);
        enemy.maxHealth *= scale;
        enemy.health *= scale;
        enemy.animate("spawn", true);
    }

    private void update(Enemy enemy, float seconds) {
        Body body = enemy.body;
        if (enemy.dead >= 0) {
            enemy.dead += seconds;
            // The bodies of the last room stay on the floor; they are the trophy.
            if (enemy.dead > 4 && enemy.kind != Kind.GOLEM) enemies.remove(enemy);
            return;
        }
        if (rooms.fell(body.position)) {
            // More than any life, also after waking up with several players.
            damage(enemy, 1e6f);
            return;
        }
        body.velocity.x = body.velocity.z = 0;
        enemy.statuses.tick(seconds, ENEMY_BEAT, (status, level) -> beat(enemy, status, level));
        if (enemy.dead >= 0) return;
        if (liquids) soak(enemy, seconds);
        if (enemy.dead >= 0) return;
        if (enemy.pushed > 0) {
            enemy.pushed -= seconds;
            if (enemy.strides != null) enemy.strides.stop();
            body.velocity.x = enemy.pushX;
            body.velocity.z = enemy.pushZ;
        }
        Player hero = null;
        for (Player player : players.values()) {
            if (!player.here() || !entered(player, enemy)) continue;
            if (hero == null || closer(body, player, hero)) hero = player;
        }
        Prey target = hero;
        // It goes for what is defended, unless somebody gets in its way.
        if (enemy.active && !posts.isEmpty() && !(hero != null && reach(body, hero.body) < (hero.stand > 0 ? STAND_RADIUS + 2 : DISTRACTS))) {
            for (Post post : posts) if (target == null || target == hero || near(body, post) < near(body, target)) target = post;
        }
        if (!enemy.active) {
            if (target != null) wake(enemy);
            return;
        }
        if (enemy.asleep > 0) {
            enemy.asleep -= seconds;
            // It looks for its way while it comes out.
            if (enemy.strides != null && target != null) trail(enemy, target).follow(target.at(enemy));
            return;
        }
        enemy.shield = Math.max(0, enemy.shield - seconds);
        enemy.cooldown -= seconds;
        enemy.busy -= seconds;
        if (enemy.strides != null && enemy.strides.busy()) {
            show(enemy, enemy.strides, enemy.strides.hop(seconds));
            return;
        }
        if (enemy.dash > 0) {
            charge(enemy, seconds);
            return;
        }
        if (enemy.leap > 0) {
            enemy.leap -= seconds;
            body.velocity.x = enemy.leapX;
            body.velocity.z = enemy.leapZ;
            return;
        }
        if (enemy.windup >= 0) {
            if (target != null && enemy.own != null ? enemy.using != null && enemy.using.move().follows(enemy.windup) : target != null && (enemy.move == null || enemy.move.follows(enemy.windup))) enemy.yaw = angle(body, target.body);
            if ((enemy.windup -= seconds) < 0) release(enemy, target);
            return;
        }
        if (enemy.busy > 0 || enemy.pushed > 0) return;
        if (enemy.strides != null) enemy.strides.yaw = enemy.yaw;
        if (target == null) {
            if (enemy.strides != null) show(enemy, enemy.strides, enemy.strides.rest(enemy.kind.speed * enemy.statuses.speed(), seconds, crowd));
            else enemy.animate("idle", false);
            return;
        }
        float distance = near(body, target), direction = angle(body, target.body);
        if (enemy.strides == null) enemy.yaw = direction;
        boolean clear = !enemy.kind.shoots && !rooms.free() && enemy.own == null || sees(body, target);
        if (enemy.strides != null && enemy.strides.hangs()) {
            // Nobody fights while they hold on to a ladder or fall.
        } else if (enemy.own != null && enemy.cooldown <= 0) {
            if (enemy.strides != null) enemy.yaw = direction;
            GameFoe.Attack next = next(enemy, distance, clear);
            if (next != null && begin(enemy, target, next)) return;
        } else if (enemy.cooldown <= 0) {
            Move move = enemy.moves.isEmpty() ? null : choose(enemy, distance, clear);
            if (move != null || distance <= enemy.kind.range && clear) {
                enemy.yaw = direction;
                attack(enemy, move);
                return;
            }
        }
        float speed = enemy.kind.speed * (enemy.enraged ? 1.3f : enemy.pace) * enemy.statuses.speed();
        float range = enemy.own == null ? enemy.kind.range : near(enemy);
        if (enemy.strides != null) {
            show(enemy, enemy.strides, stride(enemy, target, speed, range, enemy.own == null ? enemy.kind.shoots : shy(enemy), clear, distance, seconds));
            return;
        }
        if ((enemy.own == null ? enemy.kind.shoots : shy(enemy)) && clear && distance < range / 2) direction += (float) Math.PI;
        else if (clear && distance <= range * 0.85f) speed = 0;
        else if (rooms.free()) {
            Vector3f next = around(enemy, target, seconds);
            if (next != null) {
                enemy.yaw = direction = (float) Math.atan2(next.x - body.position.x, next.z - body.position.z);
                // It knows where it goes, so nothing has to be tried.
                enemy.sidestep = 0;
                body.blocked = false;
            }
        }
        // After bumping into something, walk along it for a moment.
        if (body.blocked && enemy.sidestep <= 0) {
            enemy.sidestep = 0.6f;
            enemy.sideSign = random.nextBoolean() ? 1 : -1;
        }
        if (enemy.sidestep > 0) {
            enemy.sidestep -= seconds;
            direction += enemy.sideSign * 1.4f;
        }
        body.velocity.x = (float) Math.sin(direction) * speed;
        body.velocity.z = (float) Math.cos(direction) * speed;
        if (burns(body, body.velocity.x, body.velocity.z)) {
            body.velocity.x = body.velocity.z = 0;
            speed = 0;
        }
        enemy.animate(speed > 0 ? "run" : "idle", false);
    }

    private void soak(Enemy enemy, float seconds) {
        Body body = enemy.body;
        if (body.burning) add(enemy, Status.FIRE, 1, LAVA_BURNS);
        else if (body.wet) enemy.statuses.remove(Status.FIRE);
        enemy.soaked = Math.max(0, enemy.soaked - seconds);
        if (!(body.harm > 0) || enemy.soaked > 0 || body.burning && enemy.kind.nature.stands(Status.FIRE)) return;
        enemy.soaked = SOAK_BEAT;
        damage(enemy, body.harm, false);
    }

    private boolean entered(Player player, Enemy enemy) {
        return enemy.hunts || entered(player, enemy.room);
    }

    /** Whether a player is where the enemies of a room see them. */
    private boolean entered(Player player, int room) {
        if (rooms.free()) return player.room == room;
        float x = player.body.position.x;
        return x >= rooms.west(room) + 0.6f && x <= rooms.east(room);
    }

    /** Where an enemy goes first on its way to a player, or null to go straight. */
    private Vector3f around(Enemy enemy, Prey target, float seconds) {
        Ways ways = ways(enemy.body);
        if (ways == null) return null;
        Ways.Trail trail = target.trail(ways, enemy);
        trail.follow(target.at(enemy));
        if ((enemy.look -= seconds) <= 0 || enemy.turnAt != null && distance(enemy.body, enemy.turnAt) < 0.15f) {
            enemy.look = LOOK;
            enemy.turnAt = trail.from(enemy.body.position);
        }
        // The last steps, inside the same cell, are straight.
        return enemy.turnAt == null || distance(enemy.body, enemy.turnAt) < 0.05f ? null : enemy.turnAt;
    }

    /** The ways of those of this size, or null when they are too large to be led. */
    private Ways ways(Body body) {
        for (float[] size : new float[][] {{0.8f, 1.8f}, {1.8f, 3}, {3, 4.5f}}) {
            if (body.width <= size[0] && body.height <= size[1]) return ways.computeIfAbsent(size[0], key -> new Ways(world, size[0], size[1]));
        }
        return null;
    }

    /** For a body that is already in its place, or null for one that only walks. */
    private Strides strides(Gait gait, Body body) {
        if (gait == null || !gaits.containsKey(gait) && gaits.size() == MAX_GAITS) return null;
        return new Strides(world, gaits.computeIfAbsent(gait, key -> new Ways(world, key)), body);
    }

    /** The way to somebody of an enemy with a {@link Gait}. */
    private static Ways.Trail trail(Enemy enemy, Prey target) {
        return target instanceof Post ? target.trail(enemy.strides.ways(), enemy) : target.to(enemy.strides.ways());
    }

    /** Goes for somebody with all that its kind can do. */
    private Strides.Does stride(Enemy enemy, Prey target, float speed, float range, boolean shy, boolean clear, float distance, float seconds) {
        Strides strides = enemy.strides;
        if (!strides.hangs() && clear) {
            if (shy && distance < range / 2) return strides.away(target.body.position, speed);
            if (distance <= range * 0.85f) return strides.stays(target.body.position, target.body);
        }
        return strides.go(trail(enemy, target), target.at(enemy), speed, seconds, crowd);
    }

    private static void show(Actor who, Strides strides, Strides.Does does) {
        who.yaw = strides.yaw;
        // A jump begins its animation each time.
        who.animate(switch (does) {
            case WAITS -> "idle";
            case WALKS -> "run";
            case LEAPS -> "jump";
            case CLIMBS -> "climb";
            case SWIMS -> "swim";
        }, strides.begins());
    }

    /** The next attack of an enemy, or null for its usual blow. */
    private Move choose(Enemy enemy, float distance, boolean clear) {
        if (enemy.kind == Kind.GOLEM) return distance <= enemy.kind.range && random.nextFloat() < 0.45f ? Move.SLAM : null;
        boolean dark = players.values().stream().anyMatch(player -> player.dark > 0);
        List<Move> can = enemy.moves.stream().filter(move -> distance >= move.near && distance <= move.far && (clear || !move.blocked()) && (move != Move.DARKNESS || !dark)).toList();
        if (can.isEmpty() || distance <= enemy.kind.range && clear && random.nextFloat() < 0.35f) return null;
        return can.get(random.nextInt(can.size()));
    }

    private void attack(Enemy enemy, Move move) {
        enemy.move = move;
        enemy.windup = warns(enemy, move);
        enemy.cooldown = enemy.kind.cooldown * (enemy.enraged ? 0.75f : 1) + enemy.windup;
        enemy.act(move == null ? "attack" : move.animation, enemy.windup + 0.45f);
        if (move != null) event(move == Move.SLAM ? "slam_warning" : move.animation + "_warning", enemy, move.far);
    }

    private void release(Enemy enemy, Prey target) {
        if (enemy.using != null) {
            release(enemy, target, enemy.using);
            return;
        }
        Move move = enemy.move;
        enemy.move = null;
        if (move != null) {
            release(enemy, target, move);
        } else if (target == null) {
            return;
        } else if (enemy.kind.shoots) {
            shoot(enemy, enemy.yaw, 8, 0.6f, enemy.kind.damage * enemy.statuses.strength(), target);
            event("shoot", enemy, 0);
        } else {
            blow(enemy, target, enemy.kind.damage * enemy.statuses.strength(), enemy.kind.range, gives(enemy));
        }
    }

    private void blow(Enemy enemy, Prey aim, float damage, float range, List<Brew.Dose> gives) {
        if (near(enemy.body, aim) > range + 0.4f) return;
        if (aim instanceof Post post) harm(post, damage);
        if (!(aim instanceof Player target)) return;
        boolean hit = strike(target, damage, enemy.body.position.x, enemy.body.position.z);
        if (hit) leave(target, gives);
        float thorns = hit ? THORNS * target.bag.worn(Enchant.THORNS) : 0;
        if (thorns > 0) {
            enemy.looting = 0;
            enemy.by = target;
            event("thorns", enemy, 0);
            damage(enemy, thorns);
        }
    }

    // ---- The attacks of the enemies that a game made ----

    /** Enters the phases that its health has come to. One great blow may bring several, and none is left out, because a door may wait for the signal. */
    private void phases(Enemy enemy) {
        while (enemy.own != null && enemy.phase < enemy.own.phases.size() && enemy.health < enemy.maxHealth * enemy.own.phases.get(enemy.phase).below) {
            GameFoe.Phase phase = enemy.own.phases.get(enemy.phase++);
            enemy.pace = phase.speed;
            event("summon", enemy, 0);
            announce(phase.signal);
            if (!phase.text.isEmpty()) events.add(ScriptNews.show(enemy.own.name + OwnFoes.SAYS + phase.text, SAYS));
        }
    }

    /** What else happens when one of them falls: the signals of the phases that never came, its warnings go, and with a boss falls whoever it called. */
    private void fall(Enemy enemy) {
        if (enemy.caller == null) while (enemy.phase < enemy.own.phases.size()) announce(enemy.own.phases.get(enemy.phase++).signal);
        stop(enemy, true);
        if (!enemy.kind.boss) return;
        for (Enemy other : helpers(enemy)) {
            wake(other);
            other.by = null;
            damage(other, Math.max(10_000, other.health));
        }
    }

    /** What it was about to do does not happen. {@code all}: nor goes on what it already did. */
    private void stop(Enemy enemy, boolean all) {
        enemy.windup = -1;
        // Only its own attack knows how much that run hurts.
        if (enemy.using != null) enemy.dash = 0;
        enemy.using = null;
        enemy.leap = 0;
        marks.removeIf(mark -> mark.by == enemy && (all || mark.delay > 0));
    }

    private List<Enemy> helpers(Enemy enemy) {
        return enemies.stream().filter(other -> other.dead < 0 && enemy.thing.key().equals(other.caller)).toList();
    }

    /** How near it goes: to where the shortest of its attacks gets, or not too near when it has none. */
    private static float near(Enemy enemy) {
        float near = 20;
        for (GameFoe.Attack attack : enemy.own.moves) {
            if (!attack.in(enemy.phase) || !attack.move().hurts()) continue;
            // It runs or jumps the rest.
            float range = attack.move() == Move.CHARGE || attack.move() == Move.LEAP ? CLOSE : attack.range;
            near = Math.min(near, range);
        }
        return near == 20 ? 8 : near;
    }

    /** Whether it would rather stay away: nothing that it can do needs it near. */
    private static boolean shy(Enemy enemy) {
        for (GameFoe.Attack attack : enemy.own.moves) if (attack.in(enemy.phase) && (attack.move().close() || attack.move() == Move.CHARGE || attack.move() == Move.LEAP)) return false;
        return true;
    }

    /** One of the attacks that it can use now, or null. */
    private GameFoe.Attack next(Enemy enemy, float distance, boolean clear) {
        List<GameFoe.Attack> can = new ArrayList<>();
        for (int i = 0; i < enemy.used.length; i++) if (enemy.own.moves.get(i).in(enemy.phase) && can(enemy, enemy.own.moves.get(i), enemy.used[i], distance, clear)) can.add(enemy.own.moves.get(i));
        // Whoever helps does not only that.
        if (can.size() > 1 && enemy.last != null && enemy.last.move().helps()) can.remove(enemy.last);
        return can.isEmpty() ? null : can.get(random.nextInt(can.size()));
    }

    private boolean can(Enemy enemy, GameFoe.Attack attack, int used, float distance, boolean clear) {
        Move move = attack.move();
        return switch (move) {
            case SUMMON -> enemy.caller == null && helpers(enemy).size() < attack.limit && called() < MAX_HELPERS && calledNow() < MAX_FOES;
            case HEAL -> used < attack.limit && enemies.stream().anyMatch(other -> beside(enemy, other, attack.range) && other.health < other.maxHealth * 0.8f);
            case SHIELD -> used < attack.limit && enemies.stream().anyMatch(other -> beside(enemy, other, attack.range) && other.shield <= 0);
            case DARKNESS -> distance <= move.far && players.values().stream().noneMatch(player -> player.dark > 0);
            // A leap over nothing would not be seen, but whoever can do nothing else now does it.
            case LEAP -> clear && distance <= attack.range && (distance >= move.near || enemy.own.moves.stream().noneMatch(other -> other.in(enemy.phase) && other.move().hurts() && other.move() != Move.LEAP));
            default -> distance <= attack.range && (clear || !move.blocked());
        };
    }

    /** Whether it is on its side and near, itself too. */
    private boolean beside(Enemy enemy, Enemy other, float range) {
        return other.dead < 0 && other.active && other.room == enemy.room && reach(enemy.body, other.body) <= range;
    }

    /** Those that others called and that are there now. */
    private long called() {
        return enemies.stream().filter(enemy -> enemy.caller != null && enemy.dead < 0).count();
    }

    /** It begins to warn. False when there is no place for that. */
    private boolean begin(Enemy enemy, Prey target, GameFoe.Attack attack) {
        Move move = attack.move();
        float damage = attack.damage * enemy.statuses.strength();
        if (move == Move.LEAP) {
            // Where the target is now: whoever moves is no longer there.
            Vector3f to = floor(target.at(enemy));
            if (to == null || !mark(enemy, attack, to, damage, warns(attack) + Move.FLIGHT)) return false;
            float x = to.x - enemy.body.position.x, z = to.z - enemy.body.position.z, far = Math.max(0.01f, (float) Math.hypot(x, z));
            // Next to it and not into it.
            float way = Math.max(0, far - (enemy.body.width + target.body.width) / 2) / far / Move.FLIGHT;
            enemy.leapX = x * way;
            enemy.leapZ = z * way;
        }
        if (move == Move.CIRCLES) circles(enemy, attack, damage);
        enemy.using = enemy.last = attack;
        enemy.used[enemy.own.moves.indexOf(attack)]++;
        enemy.windup = warns(attack);
        enemy.cooldown = enemy.windup + attack.rest;
        enemy.act(attack.animation(enemy.own.moves.indexOf(attack)), enemy.windup + 0.45f);
        switch (move) {
            case BLOW, SHOT -> { }
            case RING -> event("volley_warning", enemy, attack.range);
            case LEAP -> event("charge_warning", enemy, attack.range);
            case CIRCLES, SUMMON, HEAL, SHIELD -> event("fangs_warning", enemy, attack.range);
            default -> event(move.animation + "_warning", enemy, attack.range);
        }
        return true;
    }

    /** One under each player, and the others around them. */
    private void circles(Enemy enemy, GameFoe.Attack attack, float damage) {
        List<Player> near = players.values().stream().filter(player -> player.here() && entered(player, enemy) && reach(enemy.body, player.body) <= attack.range + 2).toList();
        for (int i = 0; i < attack.howMany && !near.isEmpty(); i++) {
            Vector3f at = new Vector3f(near.get(i % near.size()).body.position);
            if (i >= near.size()) {
                float turn = random.nextFloat() * (float) Math.PI * 2, away = attack.radius * (1.2f + random.nextFloat());
                at.add((float) Math.sin(turn) * away, 0, (float) Math.cos(turn) * away);
            }
            Vector3f floor = floor(at);
            if (floor != null) mark(enemy, attack, floor, damage, warns(attack));
        }
    }

    /** The type says how large it is and how long it warns, for the clients. */
    private boolean mark(Enemy enemy, GameFoe.Attack attack, Vector3f at, float damage, float delay) {
        String type = Warnings.MARK + Math.round(attack.radius * 10) + ":" + Math.round(delay * 10);
        return mark(type, at, attack.radius, damage, delay, 0.4f, enemy, attack.doses());
    }

    private Vector3f floor(Vector3f at) {
        PhysicsWorld.Hit hit = world.raycast(new Vector3f(at).add(0, 0.5f, 0), new Vector3f(0, -1, 0), 4);
        return hit == null ? null : new Vector3f(at.x, at.y + 0.5f - hit.distance(), at.z);
    }

    private void release(Enemy enemy, Prey target, GameFoe.Attack attack) {
        Vector3f from = enemy.body.position;
        float damage = attack.damage * enemy.statuses.strength();
        enemy.using = null;
        List<Brew.Dose> gives = attack.doses(), all = gives.isEmpty() ? gives(enemy) : Stream.concat(gives(enemy).stream(), gives.stream()).toList();
        switch (attack.move()) {
            case BLOW -> {
                if (target != null) blow(enemy, target, damage, attack.range, all);
            }
            case SHOT -> {
                shoot(enemy, enemy.yaw, 8, enemy.kind.width / 2, damage, target, attack.ammo, all);
                event("shoot", enemy, 0);
            }
            case VOLLEY -> {
                for (int i = 0; i < attack.howMany; i++) shoot(enemy, enemy.yaw + (i - (attack.howMany - 1) / 2f) * 0.24f, 8, enemy.kind.width / 2, damage, target, attack.ammo, all);
                event("shoot", enemy, 0);
            }
            case RING -> {
                for (int i = 0; i < attack.howMany; i++) shoot(enemy, enemy.yaw + (float) Math.PI * 2 * i / attack.howMany, 5.5f, enemy.kind.width / 2, damage, null, attack.ammo, all);
                event("shoot", enemy, 0);
            }
            case SLAM -> {
                event("slam", enemy, attack.range);
                shake(post -> near(enemy.body, post) <= attack.range, damage);
                for (Player player : List.copyOf(players.values())) if (player.alive() && reach(enemy.body, player.body) <= attack.range && strike(player, damage, from.x, from.z)) leave(player, gives);
            }
            case SONIC, BEAM -> {
                Move move = attack.move();
                float reach = move == Move.BEAM ? open(enemy, attack.range) : attack.range;
                event(move.animation, enemy, reach);
                shake(post -> crosses(enemy, post, move, reach), damage);
                for (Player player : List.copyOf(players.values())) {
                    Vector3f p = player.body.position;
                    if (player.alive() && Math.abs(p.y - from.y) < 3 && move.touches(enemy.yaw, p.x - from.x, p.z - from.z, reach, player.body.width) && strike(player, damage, from.x, from.z)) leave(player, gives);
                }
            }
            case CHARGE -> {
                enemy.using = attack;
                enemy.dash = attack.range / Move.CHARGE_SPEED;
                enemy.run.clear();
                enemy.body.blocked = false;
                enemy.act("run", enemy.dash + 0.1f);
                event("charge", enemy, 0);
            }
            case LEAP -> {
                Mark there = marks.stream().filter(mark -> mark.by == enemy && mark.delay > 0).findFirst().orElse(null);
                if (there == null) return;
                enemy.leap = Move.FLIGHT;
                enemy.body.velocity.y = (there.body.position.y - from.y - PhysicsWorld.GRAVITY * Move.FLIGHT * Move.FLIGHT / 2) / Move.FLIGHT;
                event("leap", enemy, 0);
            }
            // The circles were there since it began.
            case CIRCLES -> event("fangs_call", enemy, 0);
            case FANGS -> {
                boolean close = target != null && distance(enemy.body, target.body) < 4;
                for (int i = 0; i < 16; i++) {
                    float turn = enemy.yaw + (close ? (float) Math.PI * 2 * i / (i < 6 ? 6 : 10) : 0), away = close ? i < 6 ? 1.6f : 3.2f : 1.5f + i * 0.95f;
                    if (away > attack.range + 0.5f) continue;
                    mark("fangs", new Vector3f(from).add((float) Math.sin(turn) * away, 0, (float) Math.cos(turn) * away), 0.9f, damage, close ? i < 6 ? 0.25f : 0.6f : 0.15f + away * 0.05f, 0.4f, enemy, gives);
                }
                event("fangs_call", enemy, 0);
            }
            case BREATH -> {
                event("breath_call", enemy, 0);
                for (Player player : players.values()) {
                    if (!player.here() || !entered(player, enemy) || player.body.position.distance(from) > attack.range + 2) continue;
                    for (int i = 0; i < 2; i++) {
                        float turn = random.nextFloat() * (float) Math.PI * 2, away = i == 0 ? 0 : 3.5f;
                        Vector3f floor = floor(new Vector3f(player.body.position).add((float) Math.sin(turn) * away, 0, (float) Math.cos(turn) * away));
                        if (floor != null) mark("breath", floor, 2, damage, 0.9f, 4, enemy, gives);
                    }
                }
            }
            case DARKNESS -> {
                event("darkness", enemy, 0);
                for (Player player : players.values()) if (player.here() && player.body.position.distance(from) < 30) player.dark = Move.DARK_SECONDS;
            }
            case SUMMON -> summon(enemy, attack);
            case HEAL -> {
                for (Enemy other : enemies) {
                    float more = beside(enemy, other, attack.range) ? Math.min(attack.health, other.maxHealth - other.health) : 0;
                    if (more <= 0) continue;
                    other.health += more;
                    event("taken", other, more);
                }
            }
            case SHIELD -> {
                for (Enemy other : enemies) {
                    if (!beside(enemy, other, attack.range)) continue;
                    other.shield = attack.seconds;
                    event("stand", other, other.body.width);
                }
            }
        }
    }

    /** Others appear around it, where there is a floor that it sees. */
    private void summon(Enemy enemy, GameFoe.Attack attack) {
        event("fangs_call", enemy, 0);
        Kind kind = helper(attack.calls);
        if (kind == null) return;
        Body body = new Body(kind.width, kind.height);
        int free = attack.limit - helpers(enemy).size();
        float first = random.nextFloat() * (float) Math.PI * 2;
        for (int i = 0, come = 0; i < 24 && come < Math.min(attack.howMany, free) && called() < MAX_HELPERS && calledNow() < MAX_FOES; i++) {
            float turn = first + i * 2.4f, away = (enemy.body.width + kind.width) / 2 + 0.8f + i / 8;
            Vector3f at = floor(new Vector3f(enemy.body.position).add((float) Math.sin(turn) * away, 0, (float) Math.cos(turn) * away));
            if (at == null || rooms.fell(at)) continue;
            body.position.set(at).add(0, 0.05f, 0);
            if (!world.free(body.box()) || !sees(enemy.body, body) || rooms.at(body.position) != enemy.room) continue;
            if (enemies.stream().anyMatch(other -> other.dead < 0 && other.body.box().overlaps(body.box()))) continue;
            Enemy other = enemy(kind, 0, enemy.room, body.position, enemy.yaw);
            other.caller = enemy.thing.key();
            wake(other);
            event("summon", other, 0);
            come++;
        }
    }

    /** Who may be called by another one: neither a boss nor the golem. */
    private Kind helper(String name) {
        Kind kind = kind(name, null, foes);
        return kind == null || kind.boss ? null : kind;
    }

    private void release(Enemy enemy, Prey target, Move move) {
        Vector3f from = enemy.body.position;
        float damage = enemy.kind.damage * move.damage * enemy.statuses.strength();
        switch (move) {
            case SLAM -> {
                event("slam", enemy, SLAM_RADIUS);
                shake(post -> near(enemy.body, post) <= SLAM_RADIUS, damage);
                for (Player player : players.values()) if (player.alive() && reach(enemy.body, player.body) <= SLAM_RADIUS) strike(player, damage, from.x, from.z);
                // Once angry, each slam also throws a ring of bolts to dodge.
                for (int i = 0; enemy.enraged && i < NOVA; i++) shoot(enemy, enemy.yaw + (float) Math.PI * 2 * i / NOVA, 5.5f, 1.4f, enemy.kind.damage / 2, null);
            }
            case SONIC, BEAM -> {
                float reach = move == Move.BEAM ? open(enemy, move.length) : move.length;
                event(move.animation, enemy, reach);
                shake(post -> crosses(enemy, post, move, reach), damage);
                for (Player player : players.values()) {
                    Vector3f p = player.body.position;
                    if (player.alive() && Math.abs(p.y - from.y) < 3 && move.touches(enemy.yaw, p.x - from.x, p.z - from.z, reach, player.body.width)) strike(player, damage, from.x, from.z);
                }
            }
            case CHARGE -> {
                enemy.dash = move.length / Move.CHARGE_SPEED;
                enemy.run.clear();
                enemy.body.blocked = false;
                enemy.act("run", enemy.dash + 0.1f);
                event("charge", enemy, 0);
            }
            case VOLLEY -> {
                int many = enemy.enraged ? 7 : 5;
                for (int i = 0; i < many; i++) shoot(enemy, enemy.yaw + (i - (many - 1) / 2f) * 0.24f, 8, enemy.kind.width / 2, damage, target);
                event("shoot", enemy, 0);
            }
            case FANGS -> {
                boolean close = target != null && distance(enemy.body, target.body) < 4;
                for (int i = 0; i < 16; i++) {
                    float turn = enemy.yaw + (close ? (float) Math.PI * 2 * i / (i < 6 ? 6 : 10) : enemy.enraged ? i % 2 == 0 ? 0.2f : -0.2f : 0), away = close ? i < 6 ? 1.6f : 3.2f : 1.5f + (enemy.enraged ? i / 2 * 2 : i) * 0.95f;
                    mark("fangs", new Vector3f(from).add((float) Math.sin(turn) * away, 0, (float) Math.cos(turn) * away), 0.9f, damage, close ? i < 6 ? 0.25f : 0.6f : 0.15f + away * 0.05f, 0.4f);
                }
                event("fangs_call", enemy, 0);
            }
            case BREATH -> {
                event("breath_call", enemy, 0);
                for (Player player : players.values()) {
                    if (!player.here() || player.body.position.distance(from) > move.far + 3) continue;
                    for (int i = 0; i < (enemy.enraged ? 3 : 2); i++) {
                        float turn = random.nextFloat() * (float) Math.PI * 2, away = i == 0 ? 0 : 3.5f;
                        mark("breath", new Vector3f(player.body.position.x + (float) Math.sin(turn) * away, from.y, player.body.position.z + (float) Math.cos(turn) * away), 2, damage, 0.9f, 4);
                    }
                }
            }
            case DARKNESS -> {
                event("darkness", enemy, 0);
                for (Player player : players.values()) if (player.here() && player.body.position.distance(from) < 30) player.dark = Move.DARK_SECONDS;
                enemy.cooldown = 0.6f;
            }
            // The rest are only of the enemies of a game.
            default -> { }
        }
    }

    /** An enemy hits something to defend. */
    private void harm(Post post, float damage) {
        quest.hurt(post.ward, damage * difficulty.damage);
    }

    /** What an attack takes from the things to defend that it reaches. */
    private void shake(java.util.function.Predicate<Post> reached, float damage) {
        for (Post post : posts) if (reached.test(post)) harm(post, damage);
    }

    private static boolean crosses(Enemy enemy, Post post, Move move, float reach) {
        Vector3f from = enemy.body.position, p = post.body.position;
        // What is solid stops the line on its near side.
        return Math.abs(p.y - from.y) < 3 && move.touches(enemy.yaw, p.x - from.x, p.z - from.z, reach + post.body.width, post.body.width);
    }

    /** How far a line of an enemy goes until something solid. */
    private float open(Enemy enemy, float most) {
        return open(enemy.body, enemy.yaw, most);
    }

    private float open(Body from, float yaw, float most) {
        Vector3f way = new Vector3f((float) Math.sin(yaw), 0, (float) Math.cos(yaw)).mul(most);
        PhysicsWorld.Hit hit = world.raycast(new Vector3f(from.position).add(0, 1.2f, 0), way, most);
        return hit == null ? most : hit.distance();
    }

    private void mark(String type, Vector3f at, float radius, float damage, float delay, float life) {
        mark(type, at, radius, damage, delay, life, null, List.of());
    }

    private boolean mark(String type, Vector3f at, float radius, float damage, float delay, float life, Enemy by, List<Brew.Dose> gives) {
        // Neither inside a wall nor over a hole.
        Body foot = new Body(0.2f, 0.2f);
        foot.position.set(at.x, at.y + 0.3f, at.z);
        if (marks.size() >= MAX_MARKS || !world.free(foot.box()) || world.free(foot.box().move(0, -0.8f, 0))) return false;
        Mark mark = new Mark(type, at, radius, damage, type.startsWith(Warnings.MARK) ? delay : delay * difficulty.warning, life);
        mark.by = by;
        mark.gives = gives;
        return marks.add(mark);
    }

    private void update(Mark mark, float seconds) {
        if (mark.delay > 0) {
            if ((mark.delay -= seconds) > 0) return;
            mark.animate("active", true);
            event(mark.type.startsWith(Warnings.MARK) ? "landed" : mark.type, mark, mark.radius);
        } else if ((mark.life -= seconds) <= 0) {
            marks.remove(mark);
            return;
        }
        if ((mark.beat -= seconds) > 0) return;
        mark.beat = 0.8f;
        shake(post -> distance(post.body, mark.body) - post.wide <= mark.radius && Math.abs(post.body.position.y - mark.body.position.y) <= 1.5f, mark.damage);
        for (Player player : players.values()) {
            if (!player.alive() || distance(player.body, mark.body) > mark.radius || Math.abs(player.body.position.y - mark.body.position.y) > 1.5f) continue;
            if (strike(player, mark.damage, mark.body.position.x, mark.body.position.z)) leave(player, mark.gives);
        }
    }

    /** Runs along its line until its end, a wall or a hole. */
    private void charge(Enemy enemy, float seconds) {
        Body body = enemy.body;
        float x = (float) Math.sin(enemy.yaw), z = (float) Math.cos(enemy.yaw);
        for (Player player : players.values()) {
            if (!player.alive() || distance(body, player.body) > body.width / 2 + 0.8f || Math.abs(player.body.position.y - body.position.y) > 2 || !enemy.run.add(player)) continue;
            if (enemy.using == null) strike(player, enemy.kind.damage * Move.CHARGE.damage, body.position.x, body.position.z);
            else if (strike(player, enemy.using.damage * enemy.statuses.strength(), body.position.x, body.position.z)) leave(player, enemy.using.doses());
        }
        for (Barrel barrel : List.copyOf(barrels)) if (distance(body, barrel.body) < body.width / 2 + 1) smash(barrel);
        for (Post post : posts) if (distance(body, post.body) - post.wide <= body.width / 2 + 0.9f && Math.abs(post.body.position.y - body.position.y) <= 2 && enemy.run.add(post)) harm(post, enemy.using == null ? enemy.kind.damage * Move.CHARGE.damage : enemy.using.damage * enemy.statuses.strength());
        enemy.dash -= seconds;
        float ahead = body.width / 2 + 0.6f;
        boolean hole = body.onGround && world.free(Box.centered(body.position.x + x * ahead, body.position.y - 1.5f, body.position.z + z * ahead, 0.4f, 1.4f, 0.4f));
        hole |= burns(body, x, z);
        if (enemy.dash > 0 && !body.blocked && !hole) {
            body.velocity.x = x * Move.CHARGE_SPEED;
            body.velocity.z = z * Move.CHARGE_SPEED;
            return;
        }
        if (body.blocked) event("crash", enemy, 0);
        enemy.dash = 0;
        enemy.using = null;
        // The moment to hit it.
        enemy.act("hit", body.blocked ? 2.2f : 0.9f);
    }

    private void shoot(Enemy enemy, float yaw, float speed, float from, float damage, Prey target) {
        shoot(enemy, yaw, speed, from, damage, target, enemy.kind.foe == null ? null : enemy.kind.foe.ammo, gives(enemy));
    }

    private void shoot(Enemy enemy, float yaw, float speed, float from, float damage, Prey target, String thrown, List<Brew.Dose> gives) {
        if (shots.size() >= MAX_SHOTS) return;
        Goods ammo = thrown == null ? null : goods.find(thrown);
        if (ammo != null && ammo.own != null) {
            gives = new ArrayList<>(gives);
            gives.addAll(Powers.leaves(ammo));
        }
        Shot shot = new Shot(nextId++, ammo == null ? "bolt" : Look.THROWN + ammo.number, damage, gives);
        float x = (float) Math.sin(yaw), z = (float) Math.cos(yaw);
        // Up or down some steps too.
        float rise = target == null ? 0 : Math.clamp((target.body.position.y - enemy.body.position.y) * speed / Math.max(2, distance(enemy.body, target.body)), -speed / 2, speed / 2);
        shot.yaw = yaw;
        shot.body.position.set(enemy.body.position).add(x * from, 1, z * from);
        shot.body.velocity.set(x * speed, rise, z * speed);
        shots.add(shot);
        world.add(shot.body);
    }

    /** What the blows and the shots of an enemy leave: what its kind does, and what the own item in its hand does. */
    private List<Brew.Dose> gives(Enemy enemy) {
        List<Brew.Dose> natural = enemy.kind.nature.gives();
        if (enemy.held.isEmpty()) return natural;
        List<Brew.Dose> both = new ArrayList<>(natural);
        both.addAll(enemy.held);
        return both;
    }

    private static void leave(Player player, List<Brew.Dose> doses) {
        for (Brew.Dose dose : doses) if (player.alive()) player.statuses.add(dose.status(), dose.level(), dose.seconds());
    }

    /**
     * A wound from an enemy, worse the deeper the dungeon. What the player wears stops part of it, and a shield too if it came from the front.
     * True if it reached the player, and not the shield.
     */
    private boolean strike(Player player, float amount, float fromX, float fromZ) {
        if (over() || !player.here() || player.safe > 0 || player.mercy > 0 || player.slips()) return false;
        amount *= difficulty.damage * (1 + 0.2f * progress.depth) * (1 - Powers.ARMOR * Math.min(Powers.MAX_ARMOR, player.bag.armor())) * Powers.protects(player.bag.worn(Enchant.PROTECTION)) * player.statuses.hurt() * player.growth.less(Boon.THICK_SKIN);
        Goods other = player.bag.at(Orders.WORN + Goods.Worn.OFFHAND.ordinal());
        float from = (float) Math.atan2(fromX - player.body.position.x, fromZ - player.body.position.z);
        if (other != null && other.use == Goods.Use.SHIELD && Math.abs(turn(player.yaw, from)) <= Math.PI / 2) {
            amount *= 1 - Powers.SHIELD;
            if (player.busy <= 0) player.act("block", 0.25f);
            event("block", player, 0);
            // Part of a wound is not less where all of them are the same.
            if (!rules.even()) hurt(player, amount);
            return false;
        }
        hurt(player, amount);
        return player.alive();
    }

    private boolean sees(Body from, Prey to) {
        return to instanceof Post post ? sees(from, to.body, post.body.width * 0.75f + 0.2f) : sees(from, to.body);
    }

    private boolean sees(Body from, Body to) {
        return sees(from, to, 0);
    }

    /** {@code before} are the last metres, that do not matter. */
    private boolean sees(Body from, Body to, float before) {
        Vector3f start = new Vector3f(from.position).add(0, 1.2f, 0), way = new Vector3f(to.position).add(0, 1.2f, 0).sub(start);
        float length = way.length() - before;
        return length < 0.01f || world.raycast(start, way, length) == null;
    }

    private void stuck(Player player) {
        stuck = stuck > 0 && stuckAt.distance(player.body.position) <= STUCK_RADIUS ? stuck + 1 : 1;
        stuckAt.set(player.body.position);
        if (stuck < STUCK_FALLS) return;
        // Asked once, and again after as many more.
        stuck = 0;
        stuckLeft = STUCK_SECONDS;
    }

    /** The one that this match has now: what was chosen, if the level lets it. */
    Difficulty difficulty() {
        return difficulty;
    }

    /** Those that may be chosen here. */
    List<Difficulty> difficulties() {
        return Difficulty.allowed(goal);
    }

    /** From now on. Only whoever runs the match may call it. Those that are already hurt stay as hurt as they are. */
    void difficulty(Difficulty chosen) {
        Difficulty before = difficulty, now = chosen.within(difficulties());
        progress.difficulty = stored.difficulty = now.id;
        if (now == before) return;
        difficulty = now;
        stuck = 0;
        stuckLeft = 0;
        if (!over()) progress.easiest = stored.easiest = now.easier(Difficulty.of(progress.easiest)).id;
        for (Enemy enemy : enemies) {
            enemy.maxHealth *= now.health / before.health;
            enemy.health *= now.health / before.health;
            // What is left of a warning goes at the pace of now, as on the screens. A circle on the floor has said its own time.
            if (enemy.windup >= 0 && (enemy.using == null || enemy.using.move() != Move.LEAP && enemy.using.move() != Move.CIRCLES)) enemy.windup *= now.warning / before.warning;
        }
        if (over()) return;
        if (someoneAlive()) store();
        else save.accept(stored.copy());
    }

    private float warns(GameFoe.Attack attack) {
        return attack.windup * difficulty.warning;
    }

    /** {@code move} is null for its usual blow. */
    private float warns(Enemy enemy, Move move) {
        return (move == null ? enemy.kind.windup : move.warning) * difficulty.warning;
    }

    private void hurt(Player player, float amount) {
        if (!player.slips()) wound(player, amount, true);
    }

    /** {@code stops}: the player feels it as a blow. */
    private void wound(Player player, float amount, boolean stops) {
        if (over() || !player.here() || player.safe > 0 || logic.scene() != null) return;
        if (rules.even() && !player.out) {
            if (player.mercy > 0 || !(amount > 0)) return;
            player.mercy = GameRules.MERCY;
            amount = rules.oneHit ? player.health : Math.min(player.health, rules.eachWound);
            // Where every blow is the same, a shield stops a whole one.
            if (player.guard > 0) amount = Math.min(amount, player.guard);
        }
        if (player.guard > 0 && !player.out) {
            float stopped = Math.min(player.guard, amount);
            player.guard = rules.even() ? 0 : player.guard - stopped;
            amount -= stopped;
            if (amount <= 0) {
                event("block", player, 0);
                return;
            }
        }
        player.calm = 0;
        player.health = Math.max(0, player.health - amount);
        event("hurt", player, amount);
        if (!player.alive() && totem(player)) return;
        if (player.alive()) {
            if (stops && player.busy <= 0) player.act("hit", 0.25f);
            return;
        }
        player.statuses.clear();
        player.skills.stop();
        player.stand = player.guard = 0;
        player.respawn = rules.secondsDown;
        player.down = player.raise = player.helped = 0;
        player.asked = player.out = false;
        player.lost = player.coins / 4;
        player.coins -= player.lost;
        player.dodge.rest = player.comboTime = 0;
        progress.falls++;
        // An easier game does not help with a hole.
        if (!rooms.fell(player.body.position)) stuck(player);
        player.strike = -1;
        player.animate("death", true);
        event("fallen", player, contest != null && player.hurtLeft > 0 ? player.hurtBy : 0);
        if (contest != null) contest.fell(player.id, player.hurtLeft > 0 ? player.hurtBy : 0);
        player.hurtLeft = 0;
        if (goal == null || goal.lives() == 0) return;
        if (progress.falls > goal.lives()) {
            lose(player);
            return;
        }
        // Saved at once, or leaving would give the life back. The rest stays as in the last save, where they go back to.
        stored.falls = progress.falls;
        save.accept(stored.copy());
    }

    /** One in either hand is spent instead of the life. */
    private boolean totem(Player player) {
        for (int slot : new int[] {player.bag.held(), Orders.WORN + Goods.Worn.OFFHAND.ordinal()}) {
            if (player.bag.at(slot) == null || player.bag.at(slot).use != Goods.Use.TOTEM) continue;
            player.bag.take(slot, 1);
            player.health = TOTEM_HEALTH;
            player.statuses.clear();
            player.statuses.add(Status.REGENERATION, 2, 10);
            player.statuses.add(Status.FIRE_RESISTANCE, 1, 40);
            event("totem", player, TOTEM_HEALTH);
            return true;
        }
        return false;
    }

    private void update(Thrown flying, float seconds) {
        flying.life -= seconds;
        if (flying.body.wet || flying.body.burning) {
            // It slows down and goes to the bottom.
            flying.body.gravity = true;
            flying.body.draught = 2;
        }
        Enemy hit = null;
        for (Enemy enemy : enemies) if (enemy.dead < 0 && flying.touches(enemy) && (hit == null || distance(flying.body, enemy.body) < distance(flying.body, hit.body))) hit = enemy;
        Player other = null;
        if (hit == null && fights()) for (Player player : players.values()) if (foes(flying.owner, player) && player.here() && !player.slips() && flying.touches(player)) other = player;
        if (hit == null && other == null && flying.life > 0 && !flying.body.blocked) return;
        thrown.remove(flying);
        world.remove(flying.body);
        if (flying.cast != null) {
            arrive(flying, hit != null ? hit : other);
            return;
        }
        Powers.Toss toss = flying.toss;
        Vector3f at = flying.body.position;
        // A wall may be a barrel.
        for (Barrel barrel : List.copyOf(barrels)) if (reach(flying.body, barrel.body) < Math.max(1.3f, toss.radius() + 0.7f)) smash(barrel);
        if (toss.radius() > 0) {
            Brew brew = toss.brew();
            event(brew == null ? "burst" : "splash", flying, brew == null ? toss.radius() : brew.ordinal());
            for (Enemy enemy : List.copyOf(enemies)) {
                if (enemy.dead < 0 && distance(flying.body, enemy.body) <= toss.radius() + enemy.body.width / 2 && Math.abs(enemy.body.position.y - at.y) < toss.radius() + 1) wound(enemy, flying);
            }
            for (Player player : players.values()) {
                if (!player.alive() || reach(flying.body, player.body) > toss.radius()) continue;
                if (foes(flying.owner, player)) wound(player, flying);
                if (!player.alive() || !mates(flying.owner, player)) continue;
                player.health = Math.min(player.maxHealth(), player.health + toss.heal());
                player.mana = Math.min(player.maxMana(), player.mana + toss.mana());
                if (brew == null || brew.harmful()) continue;
                player.health = Math.min(player.maxHealth(), player.health + brew.health * toss.share());
                for (Brew.Dose dose : brew.doses) player.statuses.add(dose.status(), dose.level(), dose.seconds() * toss.share());
            }
        } else if (hit != null) {
            wound(hit, flying);
        } else if (other != null) {
            wound(other, flying);
        } else {
            event("fizzle", flying, 0);
        }
        if (toss.pearl()) follow(flying);
    }

    /** The same to another player: the blow, what it leaves, and what a brew that is bad for them does. */
    private void wound(Player player, Thrown by) {
        Vector3f from = by.toss.radius() > 0 ? by.body.position : by.owner.body.position;
        Brew brew = by.toss.brew();
        if (brew != null && !brew.harmful()) return;
        float amount = by.toss.damage() - (brew == null ? 0 : brew.health * by.toss.share());
        if (amount > 0 ? !clash(by.owner, player, amount, from) : !player.here() || player.safe > 0) return;
        blame(by.owner, player);
        fling(by.owner, player, from, by.toss.push() * 0.2f);
        if (by.toss.burn() > 0) player.statuses.add(Status.FIRE, 1, by.toss.burn());
        if (by.toss.chill() > 0) player.statuses.add(Status.FREEZING, 2, by.toss.chill());
        leave(player, by.leaves);
        if (brew != null) for (Brew.Dose dose : brew.doses) player.statuses.add(dose.status(), dose.level(), dose.seconds() * by.toss.share());
    }

    private void wound(Enemy enemy, Thrown by) {
        // Something that touches comes from where it was thrown, and an explosion pushes from its middle.
        push(enemy, by.toss.radius() > 0 ? by.body.position : by.owner.body.position, by.toss.push());
        enemy.looting = 0;
        enemy.by = by.owner;
        add(enemy, Status.FIRE, 1, by.toss.burn());
        add(enemy, Status.FREEZING, 2, by.toss.chill());
        add(enemy, by.leaves);
        if (by.toss.brew() != null) wound(enemy, by.toss.brew(), by.toss.share());
        if (enemy.dead < 0 && (by.toss.brew() == null || by.toss.damage() > 0)) damage(enemy, wounds(enemy, GameFoe.SHOTS, by.toss.damage()));
    }

    /** What is good for the players does nothing to an enemy, but the dead are hurt by what heals and healed by what hurts. */
    private void wound(Enemy enemy, Brew brew, float share) {
        boolean undead = enemy.kind.nature.undead();
        if (!brew.harmful() && !(undead && brew.health > 0)) return;
        wake(enemy);
        for (Brew.Dose dose : brew.doses) add(enemy, dose.status(), dose.level(), dose.seconds() * share);
        float hurt = (undead ? brew.health : -brew.health) * share;
        if (hurt > 0) damage(enemy, wounds(enemy, GameFoe.SHOTS, hurt));
        else enemy.health = Math.min(enemy.maxHealth, enemy.health - hurt);
    }

    /** Whoever threw a pearl appears where it fell, or as close as there is room. */
    private void follow(Thrown pearl) {
        Player player = pearl.owner;
        if (!players.containsValue(player) || !player.alive()) return;
        Vector3f from = new Vector3f(player.body.position), to = new Vector3f(pearl.body.position).sub(0, 0.9f, 0);
        for (float back = 0; back < 1; back += 0.05f) {
            player.body.position.set(to).lerp(from, back);
            if (!world.free(player.body.box())) continue;
            player.body.velocity.zero();
            event("teleport", player, 0);
            return;
        }
        player.body.position.set(from);
    }

    private void update(Shot shot, float seconds) {
        shot.life -= seconds;
        Player hit = null;
        for (Player player : players.values()) if (player.here() && !player.slips() && player.body.box().overlaps(shot.body.box())) hit = player;
        // From behind it, because it may already be inside the player.
        if (hit != null && strike(hit, shot.damage, hit.body.position.x - shot.body.velocity.x, hit.body.position.z - shot.body.velocity.z)) leave(hit, shot.gives);
        Post post = hit != null ? null : posts.stream().filter(each -> each.touches(shot.body)).findFirst().orElse(null);
        if (post != null) harm(post, shot.damage);
        if (hit == null && post == null && shot.life > 0 && !shot.body.blocked) return;
        event("fizzle", shot, 0);
        shots.remove(shot);
        world.remove(shot.body);
    }

    private void update(Loot item, float seconds) {
        item.age += seconds;
        boolean fell = rooms.fell(item.body.position);
        if (fell && item.type.equals("crystal")) {
            // Without it nobody could win.
            item.body.position.set(altar.body.position).add(0, 1, 0);
            item.body.velocity.zero();
            item.body.gravity = false;
        }
        if (fell) {
            loot.remove(item);
            world.remove(item.body);
            return;
        }
        if (item.shy != null && (!players.containsValue(item.shy) || distance(item.shy.body, item.body) > TAKE + 0.3f)) item.shy = null;
        if (item.age < 0.5f) return;
        for (Player player : players.values()) {
            if (!player.here() || player == item.shy || reach(player.body, item.body) > TAKE) continue;
            if (item.ware != null) {
                int kept = player.bag.add(item.ware, item.coins);
                if (kept == 0) continue;
                got(player, item.ware.goods());
                if (quest != null) quest.took(item.type, item.ware.goods(), Math.min(kept, item.coins - item.old));
                if (contest != null) contest.took(player.id, Quest.worth(contest.collected(), item.type, item.ware.goods(), Math.min(kept, item.coins - item.old)));
                item.old = Math.min(item.old, item.coins - kept);
                // What does not fit stays there.
                if ((item.coins -= kept) > 0) continue;
                loot.remove(item);
                world.remove(item.body);
                return;
            }
            if (item.type.equals("crystal") && over()) continue;
            if (item.type.equals("potion") && player.potions >= MAX_POTIONS) continue;
            switch (item.type) {
                case "coin" -> earn(player, item.coins);
                case "potion" -> player.potions++;
                default -> {
                    if (contest != null) contest.end(player.id);
                    win(item);
                }
            }
            if (quest != null) quest.took(item.type, null, item.type.equals("coin") ? item.coins : 1);
            if (contest != null) contest.took(player.id, Quest.worth(contest.collected(), item.type, null, item.type.equals("coin") ? item.coins : 1));
            if (!item.type.equals("crystal")) event(item.type, item, item.coins);
            loot.remove(item);
            world.remove(item.body);
            return;
        }
    }

    private void earn(Player player, int coins) {
        if (rules.coins) player.coins = Math.min(Progress.MAX_COINS, player.coins + coins);
    }

    private void update(Item item, float seconds) {
        if (item.away > 0 && (item.away -= seconds) <= 0) {
            item.away = 0;
            item.animate("idle", true);
        }
        if (item.away != 0 || over()) return;
        for (Player player : players.values()) {
            if (!player.here() || !item.reachedBy(player) || !item.usefulTo(player)) continue;
            take(item, player);
            return;
        }
    }

    /** What does not fit is lost, as long as something was of use. */
    private void take(Item item, Player player) {
        Pickup gift = item.gift;
        int potions = Math.min(gift.potions, MAX_POTIONS - player.potions);
        float health = Math.min(gift.health, player.maxHealth() - player.health);
        earn(player, gift.coins);
        player.potions += potions;
        player.health += health;
        Goods goods = gift.goods(this.goods);
        if (goods != null) give(player, Ware.of(goods), gift.count);
        if (gift.coins > 0) event("coin", item, gift.coins);
        if (potions > 0) event("potion", item, potions);
        // Health, a key, or something that is only there to be collected.
        if (health > 0 || gift.coins == 0 && potions == 0 && goods == null) event("taken", item, health);
        announce(gift.signal);
        if (quest != null && !item.empty) quest.took(gift, this.goods);
        if (contest != null && !item.empty && contest.collected() != null) contest.took(player.id, Quest.worth(goal, gift, this.goods));
        item.away = gift.again > 0 ? gift.again : -1;
    }

    // ---- Scripts ----

    private long calledNow() {
        return enemies.stream().filter(enemy -> enemy.from == 0).count();
    }

    /** A name that nobody else here has. */
    private Thing named(String name) {
        String key = name;
        for (int i = 2; player(new Thing(Thing.Kind.PLAYER, key)) != null; i++) key = name + " " + i;
        return new Thing(Thing.Kind.PLAYER, key);
    }

    private Player player(Thing thing) {
        for (Player player : players.values()) if (player.thing.equals(thing)) return player;
        return null;
    }

    private Enemy foe(Thing thing) {
        for (Enemy enemy : enemies) if (enemy.thing.equals(thing) && enemy.dead < 0) return enemy;
        return null;
    }

    /** One of the enemies that come with the game, one like an entity of the level, or one that the game made. Null when it is none of them. */
    private static Kind kind(String name, Entity like, OwnFoes foes) {
        Kind kind = kind(name, like);
        if (kind != null) return kind;
        Foe own = foes.model(name);
        return own == null ? null : Kind.of(own);
    }

    private static Kind kind(String name, Entity like) {
        for (Kind kind : new Kind[] {Kind.MINION, Kind.WARRIOR, Kind.MAGE, Kind.GOLEM}) if (kind.type.equalsIgnoreCase(name.strip())) return kind;
        if (like == null) return null;
        if (like.get(Foe.class) != null) return Kind.of(like.get(Foe.class));
        Spawner spawner = like.get(Spawner.class);
        return spawner == null ? null : kind(spawner.kind, null);
    }

    /** Whether a script can make an enemy with that name, that may be the one of an entity too. */
    static boolean spawns(String name, Entity like, OwnFoes foes) {
        try {
            return foes.find(name) != null || kind(name, like) != null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** The item that a script means. There capitals never counted. */
    private static Goods named(String name, Items goods) {
        return goods.find(name.toLowerCase(java.util.Locale.ROOT));
    }

    static boolean gives(String name, Items goods) {
        return common(name) != null || named(name, goods) != null;
    }

    /** "coin" or "potion", which are not items of the bag, or null. */
    static String common(String what) {
        return switch (what.strip().toLowerCase(java.util.Locale.ROOT)) {
            case "coin", "coins" -> "coin";
            case "potion", "potions" -> "potion";
            default -> null;
        };
    }

    // ---- Goals ----

    /** What a wave calls an enemy: one that comes with the game, one that it made, or an object of the level that is one. Null when there is none. */
    private Kind soldier(String name) {
        Entity like = null;
        for (Entity entity : level.entities()) if (like == null && !OwnFoes.onlySays(entity) && entity.name.strip().equalsIgnoreCase(name.strip()) && (entity.get(Foe.class) != null || entity.get(Spawner.class) != null)) like = entity;
        return kind(name, like, foes);
    }

    /** What the goal of the level makes happen. */
    private final class Contested implements Contest.Rules {
        @Override
        public void signal(String name) {
            logic.send(name, 0);
        }

        @Override
        public void happened(String name, int id, Vector3f at, float amount) {
            events.add(new GameEvent(name, id, at.x, at.y, at.z, amount));
            if (name.equals("checkpoint")) store();
        }

        @Override
        public Box now(Entity entity, Box box, boolean turns) {
            return logic.now(entity, box, turns);
        }

        @Override
        public Vector3f floor(Vector3f at) {
            Vector3f floor = CrystalDepthsGame.this.floor(at);
            return floor == null || rooms.fell(floor) ? null : floor;
        }

        @Override
        public int id() {
            return nextId++;
        }
    }

    private final class Quested implements Quest.Rules {
        @Override
        public void come(String name, Entity from) {
            Kind kind = soldier(name);
            Vector3f middle = logic.now(from, place(from));
            Body body = new Body(kind.width, kind.height);
            body.position.set(middle);
            boolean found = false;
            for (int i = 0; i < 24 && !found; i++) {
                float turn = i * 2.4f, away = i == 0 ? 0 : kind.width + i / 6;
                Vector3f at = floor(new Vector3f(middle).add((float) Math.sin(turn) * away, 0.3f, (float) Math.cos(turn) * away));
                if (at == null || rooms.fell(at)) continue;
                body.position.set(at).add(0, 0.05f, 0);
                found = world.free(body.box()) && enemies.stream().noneMatch(other -> other.dead < 0 && other.body.box().overlaps(body.box())) && (i == 0 || world.raycast(new Vector3f(middle).add(0, 1, 0), new Vector3f(at).sub(middle), at.distance(middle)) == null);
            }
            // With no room for one more it comes all the same, or the wave would not end.
            if (!found) body.position.set(middle);
            Enemy enemy = enemy(kind, 0, rooms.at(middle), body.position, turned(from), WAVE + ++called);
            wake(enemy);
            event("summon", enemy, 0);
        }

        @Override
        public int left() {
            int left = 0;
            for (Enemy enemy : enemies) if (enemy.hunts && enemy.dead < 0) left++;
            return left;
        }

        @Override
        public boolean room() {
            return left() < MOST_OF_WAVES && calledNow() < MAX_FOES;
        }

        @Override
        public Box now(Checkpoint point, Box box) {
            return logic.now(point.entity(), box, point.followTurn);
        }

        @Override
        public void happened(String name, Vector3f at, float amount) {
            Player one = anyone();
            Vector3f p = at != null ? at : one == null ? new Vector3f() : one.body.position;
            events.add(new GameEvent(name, 0, p.x, p.y, p.z, amount));
            if (name.equals("checkpoint")) store();
        }

        @Override
        public void win() {
            CrystalDepthsGame.this.win(anyone());
        }

        @Override
        public void lose() {
            CrystalDepthsGame.this.lose(anyone());
        }
    }

    /** What a script may do here. It is what the pieces of a level could do already, with the same limits. */
    private final class Scripted implements ScriptWorld {
        private Actor alive(Thing thing) {
            Player player = player(thing);
            return player != null && player.alive() ? player : foe(thing);
        }

        @Override
        public List<Thing> players() {
            return players.values().stream().map(player -> player.thing).toList();
        }

        @Override
        public List<Thing> enemies() {
            return enemies.stream().filter(enemy -> enemy.dead < 0).map(enemy -> enemy.thing).toList();
        }

        @Override
        public Body body(Thing thing) {
            Actor actor = alive(thing);
            return actor == null ? null : actor.body;
        }

        @Override
        public float health(Thing thing) {
            Actor actor = alive(thing);
            return actor == null ? 0 : actor.health;
        }

        @Override
        public Thing enemy(Entity entity) {
            Component what = made(entity.scene(), entity.id());
            return what instanceof Foe || what instanceof Spawner spawner && !spawner.kind.equalsIgnoreCase("treasure") ? new Thing(Thing.Kind.ENEMY, "" + entity.id()) : null;
        }

        @Override
        public boolean hurt(Thing thing, float amount) {
            Actor actor = alive(thing);
            if (actor == null || over()) return false;
            float before = actor.health;
            if (actor instanceof Player player) CrystalDepthsGame.this.hurt(player, amount);
            else damage((Enemy) actor, amount);
            return actor.health < before;
        }

        @Override
        public boolean heal(Thing thing, float amount) {
            Actor actor = alive(thing);
            if (actor == null) return false;
            float most = actor instanceof Enemy enemy ? enemy.maxHealth : ((Player) actor).maxHealth(), more = Math.min(amount, most - actor.health);
            if (more <= 0) return false;
            actor.health += more;
            event("taken", actor, more);
            return true;
        }

        @Override
        public Thing spawn(String name, Entity like, Vector3f at) {
            Kind kind = kind(name, like, foes);
            if (kind == null) throw ScriptException.of("There is no enemy called {0}", name);
            if (calledNow() >= MAX_FOES || over()) return null;
            Body body = new Body(kind.width, kind.height);
            // The floor may be a bit higher than the place.
            for (float up : new float[] {0, 0.3f, 0.6f, 1}) {
                body.position.set(at).add(0, up, 0);
                if (rooms.fell(body.position) || !world.free(body.box())) continue;
                Enemy enemy = CrystalDepthsGame.this.enemy(kind, 0, rooms.at(body.position), body.position, 0);
                wake(enemy);
                event("summon", enemy, 0);
                return enemy.thing;
            }
            return null;
        }

        private Goods goods(String name) {
            Goods goods = named(name, CrystalDepthsGame.this.goods);
            if (goods == null) throw ScriptException.of("There is no item called {0}", name);
            return goods;
        }

        @Override
        public boolean drop(String what, int count, Vector3f at) {
            String type = common(what);
            Goods goods = type == null ? goods(what) : null;
            Body body = new Body(0.5f, 0.5f);
            body.position.set(at).add(0, 0.1f, 0);
            if (rooms.fell(at) || !world.free(body.box()) || GameRules.gone(what, rules)) return false;
            if (goods != null) return leave(Ware.of(goods), Math.min(count, goods.stack), at, null, MAX_LOOT);
            for (int i = type.equals("coin") ? 1 : Math.min(count, MAX_POTIONS); i > 0; i--) {
                if (loot.size() >= MAX_LOOT) return false;
                CrystalDepthsGame.this.drop(type, type.equals("coin") ? count : 0, at);
            }
            return true;
        }

        @Override
        public int give(Thing thing, String what, int count) {
            String type = common(what);
            Goods goods = type == null ? goods(what) : null;
            Player player = player(thing);
            if (player == null || GameRules.gone(what, rules)) return 0;
            int before = player.coins, taken;
            if (goods != null) {
                taken = player.bag.add(goods, count);
                if (taken > 0) got(player, goods);
                return taken;
            }
            if (type.equals("coin")) {
                earn(player, count);
                taken = player.coins - before;
            } else {
                taken = Math.min(count, MAX_POTIONS - player.potions);
                player.potions += taken;
            }
            if (taken > 0) event(type, player, taken);
            return taken;
        }

        /** How many a player has. */
        private int count(Player player, String type, Goods goods) {
            return goods != null ? player.bag.count(goods) : type.equals("coin") ? player.coins : player.potions;
        }

        @Override
        public boolean has(Thing thing, String what, int count) {
            String type = common(what);
            Goods goods = type == null ? goods(what) : null;
            Player player = player(thing);
            return player != null && count(player, type, goods) >= count;
        }

        @Override
        public boolean take(Thing thing, String what, int count) {
            String type = common(what);
            Goods goods = type == null ? goods(what) : null;
            Player player = player(thing);
            if (player == null || count(player, type, goods) < count) return false;
            if (goods != null) player.bag.spend(goods, count);
            else if (type.equals("coin")) player.coins -= count;
            else player.potions -= count;
            return true;
        }

        @Override
        public boolean talk(Thing thing, Entity entity) {
            Talker who = entity.get(Talker.class);
            if (who == null) throw ScriptException.of("Nobody can talk to {0}", entity.name);
            Player player = player(thing);
            return player != null && player.here() && !over() && !player.mind.talking() && story.begin(player, who);
        }

        @Override
        public int team(Thing thing) {
            Player player = player(thing);
            return player == null || contest == null ? 0 : contest.of(player.id);
        }

        private int side(int team) {
            if (contest == null || team > contest.sides.size()) throw ScriptException.of("There is no team {0}", team);
            return team;
        }

        @Override
        public int points(int team) {
            return contest.points(side(team));
        }

        @Override
        public void score(int team, int points) {
            contest.score(side(team), points);
        }

        private String known(String name) {
            if (tasks(name) == null) throw ScriptException.of("There is no task called {0}", name);
            return name;
        }

        private Tasks.Task tasks(String name) {
            return story.book().tasks().stream().filter(task -> task.key().equals(Tasks.key(name))).findFirst().orElse(null);
        }

        @Override
        public int task(String name) {
            return story.book().step(known(name));
        }

        @Override
        public boolean startTask(String name) {
            return story.book().start(known(name));
        }

        @Override
        public boolean nextTask(String name) {
            return story.book().advance(known(name));
        }

        @Override
        public boolean endTask(String name) {
            return story.book().finish(known(name));
        }

        @Override
        public Box area(Entity entity) {
            return entity.get(Area.class) == null ? null : entity.get(Area.class).box();
        }

        @Override
        public void show(String text, float seconds) {
            events.add(ScriptNews.show(text, seconds));
        }

        @Override
        public void sound(String name, Vector3f at) {
            String full = ScriptNews.sound(name);
            if (full == null) throw ScriptException.of("{0} is no name of a sound", name);
            events.add(ScriptNews.sound(full, at));
        }

        @Override
        public void particles(String name, Vector3f at, int count) {
            String plain = name.startsWith("minecraft:") ? name.substring(10) : name;
            if (!ParticleSheet.NAMES.contains(plain)) throw ScriptException.of("There are no particles called {0}", name);
            events.add(ScriptNews.particles(plain, at, count));
        }

        @Override
        public void failed(Entity entity, ScriptException why) {
            LOG.log(System.Logger.Level.WARNING, "The script of " + entity.name + " stopped. " + why.getMessage());
            events.add(ScriptNews.mistake(entity, why));
        }
    }

    private static float distance(Body a, Body b) {
        return (float) Math.hypot(a.position.x - b.position.x, a.position.z - b.position.z);
    }

    private static float distance(Body a, Vector3f b) {
        return (float) Math.hypot(a.position.x - b.x, a.position.z - b.z);
    }

    /** The same for whoever has to touch it: with areas, what is on another floor is out of reach. */
    private float reach(Body a, Body b) {
        return rooms.free() && Math.abs(a.position.y - b.position.y) > STOREY ? Float.POSITIVE_INFINITY : distance(a, b);
    }

    /** The same to something that may be larger than a hero. */
    private float near(Body from, Prey to) {
        return reach(from, to.body) - to.wide;
    }

    private static float angle(Body from, Body to) {
        return (float) Math.atan2(to.position.x - from.position.x, to.position.z - from.position.z);
    }

    private static float turn(float from, float to) {
        return (float) Math.IEEEremainder(to - from, Math.PI * 2);
    }

    private void event(String name, Actor at, float amount) {
        Vector3f p = at.body.position;
        events.add(new GameEvent(name, at.id, p.x, p.y, p.z, amount));
    }

    @Override
    public List<EntityState> entities() {
        List<EntityState> out = new ArrayList<>();
        for (Player player : players.values()) out.add(player.state(player.health / player.maxHealth()));
        for (Enemy enemy : enemies) out.add(enemy.state(enemy.health / enemy.maxHealth));
        for (Shot shot : shots) out.add(shot.state(1));
        for (Mark mark : marks) out.add(mark.state(1));
        for (Thrown flying : thrown) out.add(flying.state(1));
        for (Zone zone : zones) out.add(zone.state(1));
        for (Ally ally : allies) out.add(ally.state(1));
        for (Loot item : loot) out.add(item.state(1));
        for (Item item : items) if (item.away == 0) out.add(item.state(1));
        if (contest != null) contest.entities(out);
        for (Door door : doors.values()) out.add(door.state(1));
        out.addAll(logic.states());
        for (Barrel barrel : barrels) out.add(barrel.state(1));
        for (Shrine shrine : shrines) if (shrine != null) out.add(shrine.state(1));
        for (Trader trader : traders) out.add(trader.state(1));
        for (Table table : tables) out.add(table.state(1));
        for (Speaker speaker : speakers) out.add(speaker.state(1));
        if (chest != null) out.add(chest.state(1));
        if (altar != null) out.add(altar.state(1));
        return out;
    }

    @Override
    public Map<String, Float> stats(int id) {
        Player player = players.get(id);
        if (player == null) return Map.of();
        int room = rooms.at(player.body.position), left = 0;
        Enemy boss = null;
        for (Enemy enemy : enemies) {
            if (enemy.room == room && enemy.dead < 0) left++;
            // With several bosses, each player sees the closest one.
            if (enemy.kind.boss && enemy.active && enemy.dead < 0 && (boss == null || distance(player.body, enemy.body) < distance(player.body, boss.body))) boss = enemy;
        }
        Map<String, Float> out = new HashMap<>();
        out.put("health", player.health);
        out.put("maxHealth", player.maxHealth());
        out.put("mana", player.mana);
        if (player.maxMana() != 100) out.put("maxMana", player.maxMana());
        if (player.choosing) out.put("choose", (float) kinds.size());
        // The hero of always has nothing that the prediction or the screen would need.
        if (player.kind.second() != null || player.kind.first() != Ability.SPIN) {
            player.skills.stats(out);
            out.put("recovery", player.recovery());
        }
        if (player.guard > 0) out.put("guard", player.guard);
        if (grows) player.growth.stats(out, boons());
        out.put("dark", Math.max(0, player.dark));
        out.put("dodge", player.dodge.left);
        out.put("dodgeRest", player.dodge.rest);
        out.put("dodgeYaw", player.dodge.yaw);
        if (player.skills.off > 0) out.put("jumpOff", player.skills.off);
        if (player.body.flung.x != 0 || player.body.flung.z != 0) {
            out.put("flungX", player.body.flung.x);
            out.put("flungZ", player.body.flung.z);
        }
        if (player.air < AIR) out.put("air", player.air / AIR);
        out.put("depth", (float) progress.depth);
        out.put("time", progress.seconds);
        // One of the depths, and not a level that somebody made.
        out.put("depths", progress.seed == null ? 0f : 1);
        out.put("dealt", player.dealt);
        out.put("deals", (float) player.deals);
        out.put("falls", (float) progress.falls);
        out.put("deepest", (float) progress.deepest);
        Difficulty record = Difficulty.of(progress.easiest);
        out.put("best", progress.best(record));
        if (difficulty != Difficulty.NORMAL) out.put("difficulty", difficulty.stat());
        if (record != Difficulty.NORMAL) out.put("record", record.stat());
        if (stuckLeft > 0 && difficulty.lower(difficulties()) != null) out.put("stuck", 1f);
        // A companion on the floor goes before anything else that the key does.
        Player friend = fallen(player);
        out.put("help", friend == null ? 0f : friend.id);
        for (Player other : players.values()) if (!other.alive() && other.raise > 0) out.put("raise" + other.id, Math.min(1, other.raise / RAISE_SECONDS));
        for (Player other : players.values()) if (other.choosing) out.put("choosing" + other.id, 1f);
        // Whether to wait for somebody, and whether the wait for the door is over.
        if (!player.alive() && hope(player)) out.put("hope", player.down >= rules.secondsDown ? 2f : 1f);
        story.stats(player, out);
        if (quest != null) quest.stats(out);
        if (contest != null) contest.stats(id, host(), out);
        if (progress.fewest(record) != null) out.put("fewest", (float) progress.fewest(record));
        Speaker speaker = friend == null && !canOpen(player) ? speaker(player) : null;
        if (speaker != null) out.put("speaker", (float) speaker.who.entity().id());
        Shrine shrine = friend == null && speaker == null && player.alive() && !canOpen(player) ? shrine(player) : null;
        out.put("shrine", shrine == null ? 0f : shrine.kind + 1);
        out.put("price", shrine == null || level(shrine.kind) >= Progress.MAX_LEVEL ? 0f : price(shrine.kind));
        Actor seller = friend == null && player.alive() && !canOpen(player) && speaker == null && shrine == null ? seller(player) : null;
        // Which one of the level, from 1.
        out.put("trader", seller instanceof Trader trader ? trader.index + 1f : 0f);
        out.put("table", seller instanceof Table table ? table.index + 1f : 0f);
        if (seller instanceof Trader trader) for (int i = 0; i < trader.offers.size(); i++) out.put("stock" + i, (float) trader.stock(i));
        player.statuses.stats(out);
        if (player.pace() != 1) out.put("pace", player.pace());
        out.put("coins", (float) player.coins);
        out.put("potions", (float) player.potions);
        // The chest is open.
        out.put("sword", progress.sword ? 1f : 0);
        out.put("found", (float) player.found.cardinality());
        player.bag.stats(out);
        out.put("room", (float) room);
        // In parts that a float holds, for the map.
        for (int part = 0; rooms.free() && part * VISITED_BITS < rooms.count(); part++) out.put("visited" + part, (float) (progress.visited >> part * VISITED_BITS & (1 << VISITED_BITS) - 1));
        out.put("enemies", (float) left);
        out.put("boss", boss == null ? -1 : boss.health / boss.maxHealth);
        // Its entity in the level, where the clients read its name, or 0 for the golem.
        out.put("bossId", boss == null || boss.kind.foe == null ? 0f : boss.kind.entity);
        out.put("respawn", player.alive() ? 0 : Math.max(0.01f, player.respawn));
        // A draw is neither, and has only its winner, who is nobody.
        int winner = contest == null || state != WON ? -1 : contest.end();
        out.put("won", winner < 0 ? state == WON ? 1f : 0 : winner == contest.of(id) ? 1 : 0);
        out.put("lost", winner < 0 ? state == LOST ? 1f : 0 : winner > 0 && winner != contest.of(id) ? 1 : 0);
        out.put("use", player.alive() && logic.usable(player.body) ? 1f : 0);
        out.put("chest", canOpen(player) ? 1f : 0);
        Cutscene scene = logic.scene();
        if (scene == null) return out;
        // Which one, by its object, and since when: whoever comes in the middle sees the rest.
        out.put("scene", (float) scene.entity().id());
        out.put("sceneTime", logic.sceneTime());
        out.put("sceneSkips", (float) skipping());
        out.put("sceneNeeds", (float) needed());
        out.put("sceneSkip", player.skips ? 1f : 0);
        return out;
    }

    @Override
    public List<GameEvent> drainEvents() {
        List<GameEvent> out = List.copyOf(events);
        events.clear();
        return out;
    }
}
