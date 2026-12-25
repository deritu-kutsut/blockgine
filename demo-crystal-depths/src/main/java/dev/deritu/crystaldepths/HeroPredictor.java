package dev.deritu.crystaldepths;

import dev.deritu.blockgine.logic.LevelVolumes;
import dev.deritu.blockgine.logic.MovingPart;
import dev.deritu.blockgine.logic.PartsAhead;
import dev.deritu.blockgine.logic.PushedBox;
import dev.deritu.blockgine.logic.Rider;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Scene;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.joml.Vector3f;

/** Moves the local hero without waiting for the server. */
final class HeroPredictor implements GameClient.Predictor {
    private final Supplier<Scene> level;
    private PhysicsWorld world;
    private final Map<Integer, PhysicsWorld.Collider> doors = new HashMap<>();
    /** They are only sent while they are whole. */
    private final Map<Integer, PhysicsWorld.Collider> barrels = new HashMap<>();
    private final PlayerMotion.Dodge dodge = new PlayerMotion.Dodge();
    private final PlayerMotion.Skills skills = new PlayerMotion.Skills();
    private final Map<Integer, MovingPart> parts = new HashMap<>();
    private final Map<Integer, PushedBox> boxes = new HashMap<>();
    private LevelVolumes volumes;
    /** Null where nothing moves. */
    private PartsAhead ahead;
    private int waiting, redone;
    /** Where everything else is seen: itself, and what carries it. */
    private final Rider hero = new Rider();
    /** How far what carries the hero took them since they were last seen. */
    private final Vector3f taken = new Vector3f();
    private final Map<Integer, Rider> riders = new HashMap<>();
    private final Vector3f away = new Vector3f();
    /** Where this player was thought to be before the news. */
    private final Vector3f wasThere = new Vector3f();
    /** How large each type of enemy is. */
    private final Map<String, float[]> sizes = new HashMap<>(Map.of("golem", new float[] {CrystalDepthsGame.Kind.GOLEM.width(), CrystalDepthsGame.Kind.GOLEM.height()}));
    /** The others, who are in the way of a box. */
    private final Map<Integer, Body> others = new HashMap<>();
    private final Body body = PlayerMotion.body();
    /** The commands that were given so far. */
    private int commands;
    /** What the match put right, for {@link #corrections}. */
    private int corrected, leaps;
    private float metres, furthest;

    /**
     * How many times the match said that the hero was somewhere else, how many metres that was in all and at most, and how often it was so far
     * that they were only put there: after a fall or a teleporter that is as it should be.
     */
    record Corrections(int many, float metres, float most, int leaps) {
        static final Corrections NONE = new Corrections(0, 0, 0, 0);

        Corrections and(Corrections other) {
            return new Corrections(many + other.many, metres + other.metres, Math.max(most, other.most), leaps + other.leaps);
        }
    }

    Corrections corrections() {
        return new Corrections(corrected, metres, furthest, leaps);
    }
    /** Seconds after the server heard of a push until the others see it too, more or less, and until the box is only seen where they see it. By then both are the same. */
    private static final float SEEN = 0.2f, AGREED = 0.4f;
    /** How fast a box that is corrected comes to its place, in 1 / seconds. */
    private static final float SPRING = 10;
    private final Map<Integer, Seen> seen = new HashMap<>();
    /** Those that are here, in the same order as in {@link #boxes}. */
    private Seen[] all = {};

    /** A box on the screen. */
    private static final class Seen {
        final PushedBox box;
        /** The last command that moved it, or 0, and the seconds since the server heard that one. */
        int pushed;
        float heard;
        /** Where it was before a command and before the news, where the others see it, and where it is seen here. */
        final Vector3f was = new Vector3f(), before = new Vector3f(), late = new Vector3f(), shown = new Vector3f();
        /** What is left of the corrections, and how fast it goes away. */
        final Vector3f slip = new Vector3f(), speed = new Vector3f();
        /** What the server said of it is on the screen. */
        boolean there;

        Seen(PushedBox box) {
            this.box = box;
        }

        Vector3f place() {
            return box.crate.body.position;
        }

        /** How much of it is seen where the prediction has it. */
        float share() {
            return pushed == 0 ? 0 : Math.clamp((AGREED - heard) / (AGREED - SEEN), 0, 1);
        }

        boolean holds(float x, float y, float z, float half, Vector3f at) {
            float reach = half + box.width / 2;
            return Math.abs(y - at.y - box.height) < 0.06f && Math.abs(x - at.x) < reach && Math.abs(z - at.z) < reach;
        }
    }

    private int own = -1;
    private static final Vector3f STILL = new Vector3f();
    private boolean alive = true, scene;
    /** Whether something has thrown this player, such as a rival. Nobody knows it before, so it is a way and not a leap. */
    private boolean flung;
    private float yaw, pace = 1, recovery, maxMana;
    /**
     * The mana of the abilities that leave the hero in place and were asked for after the last news. Only the match knows whether they happened, because
     * the arm may still rest from a blow, so what is certain without it and what is certain with it are two things: see {@link #buttons}.
     */
    private float perhaps;
    /** Seconds until each one could happen again, if it did. */
    private final float[] rests = new float[2];
    /** The buttons of the last commands, by their number, to know in each one which are new. */
    private final int[] asked = new int[256];

    /** The level is asked for with the first snapshot, once any download is over. */
    HeroPredictor(Supplier<Scene> level) {
        this.level = level;
    }

    private void build(Scene scene) {
        if (scene == null) throw new IllegalStateException("The server did not send the level");
        world = Level.physics(scene);
        Goal goal = Goal.of(scene);
        PlayerMotion.follow(GameRules.of(scene), goal, body, skills);
        skills.all = OwnAbilities.of(scene);
        Rooms rooms = Rooms.of(scene);
        List<MovingPart> moving = MovingPart.of(scene, world);
        for (MovingPart part : moving) parts.put(part.id, part);
        if (!moving.isEmpty()) ahead = new PartsAhead(world, moving);
        volumes = new LevelVolumes(scene, world, moving);
        for (PushedBox box : PushedBox.of(scene, world)) boxes.put(box.id, box);
        for (PushedBox box : boxes.values()) seen.put(box.id, new Seen(box));
        all = seen.values().toArray(Seen[]::new);
        for (Foe foe : scene.all(Foe.class)) sizes.put(Foe.TYPE + foe.entity().id(), new float[] {foe.checked().width, foe.checked().height});
        for (Spawner spawner : scene.all(Spawner.class)) {
            BoxCollider box = spawner.entity().get(BoxCollider.class);
            if (box == null) continue;
            PhysicsWorld.Collider collider = world.addStatic(box.box());
            if (spawner.kind.equals("door")) doors.put(CrystalDepthsGame.FIRST_DOOR + rooms.door(spawner.entity(), 0), collider);
            if (spawner.kind.equals("barrel")) barrels.put(CrystalDepthsGame.FIRST_BARREL + barrels.size(), collider);
        }
    }

    @Override
    public void waiting(int commands) {
        waiting = commands;
    }

    @Override
    public void frame(float seconds, float ticks, float behind) {
        if (ahead != null) ahead.frame(seconds, ticks, behind);
        hero.fade(seconds);
        if (!riders.isEmpty()) riders.values().removeIf(rider -> {
            rider.fade(seconds);
            return rider.done();
        });
        float soft = (float) Math.exp(-SPRING * seconds);
        for (Seen box : all) {
            if (box.pushed == 0) continue;
            if (box.pushed <= commands - waiting) box.heard += seconds;
            if (box.heard > AGREED) box.pushed = 0;
            // Without a jump of its place nor of its speed.
            away.set(box.slip).mul(SPRING).add(box.speed).mul(seconds);
            box.slip.add(away).mul(soft);
            box.speed.sub(away.mul(SPRING)).mul(soft);
        }
    }

    /** Doors and moving parts come from the server like any other entity. */
    @Override
    public void world(List<EntityState> entities) {
        if (world == null) build(level.get());
        for (Seen box : all) box.before.set(box.place());
        wasThere.set(body.position);
        redone = waiting;
        barrels.values().forEach(barrel -> barrel.enabled = false);
        for (EntityState entity : entities) {
            PhysicsWorld.Collider barrel = barrels.get(entity.id());
            if (barrel != null) barrel.enabled = true;
            PhysicsWorld.Collider door = doors.get(entity.id());
            if (door != null) door.enabled = !entity.animation().equals("open");
            MovingPart part = parts.get(entity.id());
            if (part != null) part.copy(entity);
            PushedBox box = boxes.get(entity.id());
            if (box != null) box.copy(entity);
            volumes.copy(entity);
        }
        volumes.follow();
        if (!boxes.isEmpty()) crowd(entities);
    }

    /** Where the other players and the enemies are, for the boxes that they stop. */
    private void crowd(List<EntityState> entities) {
        world.crowd.clear();
        for (EntityState entity : entities) {
            if (entity.id() == own || !(entity.health() > 0) || !entity.type().startsWith(Look.HERO) && !DepthsBot.enemy(entity)) continue;
            Body other = others.computeIfAbsent(entity.id(), id -> sizes.containsKey(entity.type()) ? new Body(sizes.get(entity.type())[0], sizes.get(entity.type())[1]) : PlayerMotion.body());
            other.position.set(entity.x(), entity.y(), entity.z());
            world.crowd.add(other);
        }
    }

    /** The boxes that can be pushed, where the server said. */
    java.util.Collection<PushedBox> boxes() {
        return boxes.values();
    }

    /** Whose way it is, who is in nobody's way. */
    void own(int id) {
        own = id;
    }

    /** Where the hero of this player is in the prediction, which may be a little further than where they are seen while something carries them. */
    Vector3f place() {
        return body.position;
    }

    /** What is solid now, or null before the first news. */
    PhysicsWorld world() {
        return world;
    }

    @Override
    public void reset(EntityState state) {
        own = state.id();
        body.position.set(state.x(), state.y(), state.z());
        body.velocity.set(0, state.verticalSpeed(), 0);
        alive = state.health() > 0;
        yaw = state.yaw();
    }

    @Override
    public void reset(EntityState state, Map<String, Float> stats) {
        reset(state);
        dodge.left = PlayerMotion.number(stats, "dodge", 0f);
        dodge.rest = PlayerMotion.number(stats, "dodgeRest", 0f);
        dodge.yaw = PlayerMotion.number(stats, "dodgeYaw", 0f);
        pace = PlayerMotion.number(stats, "pace", 1f);
        // Whoever still has to choose a hero, or a team, stands as in a scene.
        scene = stats.containsKey("scene") || stats.containsKey("choose") || stats.containsKey("gather");
        body.flung.set(PlayerMotion.number(stats, "flungX", 0f), 0, PlayerMotion.number(stats, "flungZ", 0f));
        flung |= body.flung.x != 0 || body.flung.z != 0;
        skills.read(stats);
        perhaps = 0;
        rests[0] = rests[1] = 0;
        skills.off = PlayerMotion.number(stats, "jumpOff", 0);
        recovery = PlayerMotion.number(stats, "recovery", 0f);
        maxMana = PlayerMotion.number(stats, "maxMana", 100f);
        if (ahead != null) {
            ahead.news(waiting, body);
            ahead.begin(alive ? body : null, 1f / DepthsSession.TICK_RATE);
            volumes.follow();
        }
        if (redone == 0) correct();
    }

    /** Almost enough mana is not enough here, and for the server it might be. Neither is what may have been spent already, for those that this prediction has to begin. */
    @Override
    public int buttons(int buttons) {
        for (int i = 0; i < 2; i++) {
            if (skills.has[i] == null) continue;
            float sure = skills.mana - (stays(i) ? 0 : perhaps);
            if (sure < skills.cost(i) && skills.mana + PlayerMotion.GRACE * recovery * 2 >= skills.cost(i)) buttons &= ~button(i);
        }
        return buttons;
    }

    private static int button(int slot) {
        return slot == 0 ? CrystalDepthsGame.SPIN : CrystalDepthsGame.SECOND;
    }

    /** Whether it leaves the hero in place from the beginning to the end, so that the step of the hero knows nothing of it. */
    private boolean stays(int slot) {
        return skills.has[slot] != null && !skills.has[slot].moves() && skills.has[slot].prepare() <= 0;
    }

    /** What this command may have spent in the match, which gives the hero these after moving it. {@code before} are the buttons of the one before. */
    private void spend(int buttons, int before, float seconds) {
        for (int i = 0; i < 2; i++) {
            rests[i] = Math.max(0, rests[i] - seconds);
            if (!stays(i) || (buttons & button(i)) == 0 || skills.has[i] == Ability.SPIN && (before & button(i)) != 0) continue;
            if (dodge.active() || skills.active() || skills.preparing != null || skills.rest[i] > 0 || rests[i] > 0 || !skills.pays(i)) continue;
            perhaps += skills.cost(i);
            rests[i] = skills.again[i];
        }
    }

    @Override
    public void apply(InputCommand command, float seconds) {
        boolean first = redone == 0;
        if (first) commands++;
        int number = commands - (first ? 0 : redone - 1);
        asked[number & asked.length - 1] = command.buttons();
        if (alive) {
            move(command, seconds);
            if (!scene) spend(command.buttons(), asked[number - 1 & asked.length - 1], seconds);
        }
        if (ahead != null) {
            // The match hears the command and then moves its parts, with who is on them.
            ahead.step(alive ? body : null, seconds);
            // Doing it again after the news says nothing new.
            if (first && alive) ahead.took(body, taken);
            volumes.follow();
        }
        if (redone > 0 && --redone == 0) correct();
    }

    private void move(InputCommand command, float seconds) {
        if (scene) command = PlayerMotion.still(command, yaw);
        for (Seen box : all) box.was.set(box.place());
        // What was asked for had enough then, and the server believes it, whatever the last news say of the mana.
        skills.grace = PlayerMotion.GRACE * recovery;
        PlayerMotion.step(world, body, dodge, skills, pace, command, seconds);
        for (Seen box : all) if (box.was.x != box.place().x || box.was.z != box.place().z) push(box);
        skills.mana = Math.min(maxMana, skills.mana + recovery * seconds);
        yaw = PlayerMotion.yaw(dodge, skills, command);
    }

    /** This command moved it, so from now on it goes with this player and not a moment later. */
    private void push(Seen box) {
        if (redone > 0) return;
        if (box.pushed == 0) {
            // Somebody else may have been moving it.
            box.slip.zero();
            box.speed.zero();
            if (box.there) box.slip.set(box.shown).sub(box.was);
            if (box.slip.length() > 3) box.slip.zero();
        } else if (box.share() < 1) {
            box.slip.add(away.set(box.late).sub(box.was).mul(1 - box.share()));
        }
        box.pushed = commands;
        box.heard = 0;
    }

    /** All the commands were done again after the news: a box that was thought to be somewhere else gets to its place little by little. */
    private void correct() {
        if (alive) excess(wasThere.sub(body.position), 1.05f * PlayerMotion.SPEED / DepthsSession.TICK_RATE / 2);
        if (alive) {
            hero.corrected(wasThere);
            note(wasThere.length());
        }
        for (Seen box : all) {
            if (box.pushed == 0) continue;
            // So much is only somebody else who pushes it too, and goes on with it.
            box.slip.add(excess(box.before.sub(box.place()), 1.05f * box.box.crate.speed / DepthsSession.TICK_RATE));
        }
    }

    private void note(float far) {
        // Less than a millimetre is only how numbers are rounded.
        if (far < 0.001f) return;
        if (far > Rider.APART) {
            leaps++;
            return;
        }
        corrected++;
        metres += far;
        furthest = Math.max(furthest, far);
    }

    /** What is left of a way after some metres of it. */
    private static Vector3f excess(Vector3f way, float metres) {
        float far = way.length();
        return far <= metres ? way.zero() : way.mul(1 - metres / far);
    }

    @Override
    public void late(Map<Integer, EntityState> entities) {
        // Who is gone never gets off.
        if (!riders.isEmpty()) riders.keySet().removeIf(id -> !entities.containsKey(id));
        for (Seen box : all) {
            EntityState state = entities.get(box.box.id);
            box.there = state != null;
            if (state == null) continue;
            box.late.set(state.x(), state.y(), state.z());
            box.shown.set(box.late).add(carry(state));
            float share = box.share();
            if (share == 0) continue;
            Vector3f place = box.place();
            float dx = 0, dy = 0, dz = 0;
            if (ahead != null) {
                ahead.under(box.box.crate.body, away);
                dx = away.x;
                dy = away.y;
                dz = away.z;
            }
            box.shown.lerp(away.set(place.x + dx, place.y + dy, place.z + dz), share).add(box.slip);
        }
    }

    /** How far something is seen from where the others see it, with what carries it. */
    private Vector3f carry(EntityState late) {
        float half = late.type().equals(PushedBox.TYPE) ? boxes.get(late.id()).width / 2 : sizes.containsKey(late.type()) ? sizes.get(late.type())[0] / 2 : 0.4f;
        Object on = null;
        away.zero();
        if (!late.type().equals(PushedBox.TYPE)) for (Seen box : all) {
            if (!box.there || !box.holds(late.x(), late.y(), late.z(), half, box.late)) continue;
            on = box;
            away.set(box.shown).sub(box.late);
            break;
        }
        if (on == null && ahead != null) on = ahead.under(late, half, away);
        Rider rider = riders.get(late.id());
        if (rider == null) {
            if (on == null || away.lengthSquared() == 0) return STILL;
            riders.put(late.id(), rider = new Rider());
        }
        rider.on(on, away);
        return rider.lag;
    }

    /** What this player pushes goes with them, and what carries them too, with all that is on it. */
    @Override
    public EntityState seen(EntityState late) {
        if (ahead != null && late.type().equals(MovingPart.TYPE)) return ahead.seen(late);
        Vector3f to = away;
        if (late.type().equals(PushedBox.TYPE)) {
            Seen box = seen.get(late.id());
            if (box == null || box.shown.equals(box.late)) return late;
            to.set(box.shown);
        } else {
            if (ahead == null && all.length == 0 || !carried(late)) return late;
            Vector3f lag = carry(late);
            if (lag.x == 0 && lag.y == 0 && lag.z == 0) return late;
            to.set(late.x(), late.y(), late.z()).add(lag);
        }
        return new EntityState(late.id(), late.type(), to.x, to.y, to.z, late.yaw(), late.verticalSpeed(), late.animation(), late.animationStart(), late.health());
    }

    /** What is taken along by what it stands on. */
    private static boolean carried(EntityState state) {
        return state.type().startsWith(Look.HERO) || state.type().startsWith(Look.DROP) || DepthsBot.enemy(state);
    }

    /** From where this player is in the prediction to where they are seen: with what carries them. */
    private Vector3f lag() {
        if (ahead == null && all.length == 0 && !flung) return STILL;
        Object on = null;
        away.zero();
        for (Seen box : all) {
            if (!box.there || !box.holds(body.position.x, body.position.y, body.position.z, body.width / 2, box.place())) continue;
            on = box;
            away.set(box.shown).sub(box.place());
            break;
        }
        if (on == null && ahead != null) on = ahead.under(body, away);
        hero.on(on, away, taken);
        taken.zero();
        return hero.lag;
    }

    @Override
    public EntityState state(EntityState base) {
        Vector3f lag = lag();
        return new EntityState(base.id(), base.type(), body.position.x + lag.x, body.position.y + lag.y, body.position.z + lag.z, yaw, body.velocity.y,
                base.animation(), base.animationStart(), base.health());
    }
}
