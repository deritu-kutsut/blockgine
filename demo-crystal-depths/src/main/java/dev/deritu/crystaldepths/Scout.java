package dev.deritu.crystaldepths;

import dev.deritu.blockgine.logic.MovingPart;
import dev.deritu.blockgine.logic.PushedBox;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.scene.Scene;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.joml.Vector3f;

/** Leads the bot through a level with areas: what to do next, and the way there. It knows what a player would: the level, and what the server sends. */
final class Scout {
    /** Steps that may be tried in a tick, points of a way, and ticks between two looks at the way, before a goal is left for later, and at a level that moves. */
    private static final int STEPS = 4000, POINTS = 60_000, LOOK = 5, PATIENCE = 90, CHANGES = 90;

    /** Something to do. {@code being} is null for a place. The lower order goes first. */
    record Aim(String key, Vector3f at, EntityState being, int order) {}

    private final Rooms rooms;
    private final HeroPredictor solid;
    private final Ways ways;
    private final List<Trigger> triggers;
    private final Scene level;
    /** Whether the checkpoints are what the level is about, or only a help. */
    private final boolean race;
    private final boolean moves;
    private final Set<String> done = new HashSet<>();
    /** What had no way, and the tick when it is tried again. */
    private final Map<String, Integer> later = new HashMap<>();
    /** How the aim of taking a box to a button begins. */
    private static final String BOX = "box ", CHECKPOINT = "checkpoint ";
    /** The same for what only the server says when it is done, and what there is of it, that the bot asks for. */
    static final String WANTED = "wanted ";
    List<Aim> wanted = List.of();
    private Haul haul;
    /** Whether it is the one who takes the boxes. */
    private boolean first;
    private Aim aim;
    private Ways.Trail trail;
    private Vector3f step;
    /** Where a jump ends that it is in the middle of, or null, and the ticks since it began. */
    Vector3f leap;
    int flying;
    /** Where something of the bag is used, or null. */
    Vector3f key;
    private int ticks, since, solids, room = -1;

    Scout(Scene level, Rooms rooms) {
        this.rooms = rooms;
        this.level = level;
        race = level.all(Goal.class).stream().anyMatch(goal -> goal.is(Goal.RACE));
        solid = new HeroPredictor(() -> level);
        solid.world(List.of());
        ways = new Ways(solid.world(), PlayerMotion.body().width, PlayerMotion.body().height);
        ways.pads = true;
        ways.heroes(GameRules.of(level), Goal.of(level));
        triggers = level.all(Trigger.class).stream().filter(trigger -> !trigger.sends().isEmpty()).toList();
        moves = !MovingPart.of(level, null).isEmpty() || !solid.world().volumes().isEmpty();
    }

    /** Chooses again, and goes on looking for the way. Null when there is nothing left to do. */
    Aim next(EntityState me, Collection<EntityState> entities, Map<String, Float> stats, Predicate<EntityState> enemy, Predicate<EntityState> loot, Predicate<EntityState> friend, Predicate<EntityState> errand) {
        ticks++;
        solid.own(me.id());
        solid.world(List.copyOf(entities));
        // Doors that are closed and barrels that are whole.
        int now = 0;
        for (EntityState e : entities) if (e.type().equals("barrel") || e.type().equals("door") && !e.animation().equals("open")) now++;
        if (now != solids || moves && ticks % CHANGES == 0) {
            if (now != solids) later.clear();
            solids = now;
            ways.forget();
        }
        Vector3f here = new Vector3f(me.x(), me.y(), me.z());
        if (rooms.at(here) != room) {
            room = rooms.at(here);
            // What had no way from another room may stand right here now, and would hit it for half a minute without an answer.
            for (EntityState e : entities) if (enemy.test(e) && rooms.at(e.x(), e.y(), e.z()) == room) later.remove("being " + e.id());
        }
        // Several would only be in each other's way.
        first = entities.stream().noneMatch(e -> e.type().startsWith(Look.HERO) && e.health() > 0 && e.id() < me.id());
        if (haul != null && haul.done()) {
            // What was shut may be open now.
            later.clear();
            haul = null;
            ways.forget();
        }
        Aim best = choose(here, entities, stats, enemy, loot, friend, errand);
        if (best == null || aim == null || !best.key.equals(aim.key)) {
            trail = ways.trail(POINTS);
            step = null;
            since = ticks;
        }
        aim = best;
        if (aim == null) return null;
        if (aim.key.startsWith(BOX)) return haul(here);
        haul = null;
        if (leap != null && (++flying > 45 || flying > 4 && me.verticalSpeed() <= 0 && !solid.world().free(Box.centered(here.x, here.y - 0.03f, here.z, 0.8f, 1.8f, 0.8f)))) leap = step = null;
        ways.work(STEPS);
        trail.follow(aim.at);
        if (leap != null) {
            since = ticks;
            return aim;
        }
        if (step == null || ticks % LOOK == 0 || Math.hypot(step.x - here.x, step.z - here.z) < (ways.jump > 0 ? Ways.NEARLY : 0.15f)) {
            step = trail.from(here);
            if (step != null && trail.leaps) {
                leap = step;
                flying = 0;
            }
        }
        boolean there = here.distance(aim.at) < 1;
        if (there) step = aim.at;
        // A checkpoint is passed when the server says so.
        if (there && aim.being == null && !aim.key.startsWith(CHECKPOINT) && !aim.key.startsWith(WANTED)) done.add(aim.key);
        if (step != null) since = ticks;
        else if (ticks - since > PATIENCE) later.put(aim.key, ticks + 10 * PATIENCE);
        return aim;
    }

    /** Where to go to leave room for a box that somebody else brings, or null. */
    Vector3f aside(EntityState me) {
        if (first) return null;
        for (PushedBox box : solid.boxes()) {
            Vector3f at = box.crate.body.position;
            float x = me.x() - at.x, z = me.z() - at.z, far = Math.max(0.01f, (float) Math.hypot(x, z));
            if (far < 1.7f && Math.abs(me.y() - at.y) < 1) return new Vector3f(me.x() + x / far, me.y(), me.z() + z / far);
        }
        return null;
    }

    /** Takes a box to a button. */
    private Aim haul(Vector3f here) {
        Trigger button = triggers.stream().filter(trigger -> aim.key.equals(BOX + trigger.entity().id())).findFirst().orElseThrow();
        if (haul == null) {
            // The closest one that can get there, but not one that already holds another button down.
            haul = solid.boxes().stream().filter(box -> triggers.stream().noneMatch(other -> held(other) && other.box().overlaps(box.crate.body.box())))
                    .sorted(Comparator.comparing(box -> box.crate.body.position.distance(aim.at))).map(box -> new Haul(box, button.box(), solid.world())).filter(Haul::possible).findFirst().orElse(null);
            ways.forget();
            trail = ways.trail(POINTS);
        }
        boolean pushed = haul != null && haul.pushing();
        Vector3f to = haul == null ? null : haul.next(here);
        if (to == null) {
            later.put(aim.key, ticks + 10 * PATIENCE);
            haul = null;
            step = null;
            return aim;
        }
        if (haul.pushing()) {
            step = to;
            since = ticks;
            return aim;
        }
        if (pushed) {
            // It is a wall somewhere else now.
            ways.forget();
            trail = ways.trail(POINTS);
        }
        ways.work(STEPS);
        trail.follow(to);
        step = here.distance(to) < 0.8f ? to : trail.from(here);
        if (step != null) since = ticks;
        else if (ticks - since > PATIENCE) {
            haul = null;
            later.put(aim.key, ticks + 10 * PATIENCE);
        }
        return aim;
    }

    /** Whether something has to stay on a button. */
    private static boolean held(Trigger trigger) {
        return !trigger.use && trigger.leave != null && !trigger.leave.isBlank();
    }

    /** Whether nothing solid is between two of them. */
    boolean sees(EntityState from, EntityState to) {
        Vector3f way = new Vector3f(to.x() - from.x(), to.y() - from.y(), to.z() - from.z());
        float length = way.length(), side = 0.3f / Math.max(0.3f, length);
        if (length < 0.01f) return true;
        // As wide and as low as what is shot.
        for (int i = -1; i <= 1; i++) if (solid.world().raycast(new Vector3f(from.x() + way.z * side * i, from.y() + 0.9f, from.z() - way.x * side * i), new Vector3f(way), length) != null) return false;
        return true;
    }

    /** Whether there is room and a floor one metre that way. */
    boolean walks(EntityState from, float yaw) {
        return walks(from, yaw, 1);
    }

    boolean walks(EntityState from, float yaw, float metres) {
        float x = from.x() + (float) Math.sin(yaw) * metres, z = from.z() + (float) Math.cos(yaw) * metres;
        return solid.world().free(Box.centered(x, from.y() + 0.05f, z, 0.8f, 1.8f, 0.8f)) && !solid.world().free(Box.centered(x, from.y() - 0.6f, z, 0.4f, 0.6f, 0.4f));
    }

    @Override
    public String toString() {
        return (aim == null ? "nothing" : aim.key + " at " + aim.at) + " by " + step;
    }

    /** Whether there is anywhere to swim or climb. */
    boolean climbs() {
        return !solid.world().volumes().isEmpty();
    }

    /** Where to walk now, or null while the way is not known. */
    Vector3f step() {
        return step;
    }

    private Aim choose(Vector3f here, Collection<EntityState> entities, Map<String, Float> stats, Predicate<EntityState> enemy, Predicate<EntityState> loot, Predicate<EntityState> friend, Predicate<EntityState> errand) {
        int room = rooms.at(here);
        Map<String, Aim> all = new LinkedHashMap<>();
        for (EntityState e : entities) {
            Vector3f at = new Vector3f(e.x(), e.y(), e.z());
            int its = rooms.at(at);
            // What is far may be behind a closed door, so first the rooms.
            if (friend.test(e)) add(all, new Aim("being " + e.id(), at, e, -1));
            else if (enemy.test(e)) add(all, new Aim("being " + e.id(), at, e, its == room ? 0 : 4));
            else if (loot.test(e)) add(all, new Aim("being " + e.id(), at, e, e.type().equals("crystal") ? 6 : its == room ? 1 : 4));
            else if (e.type().equals("chest") && stats.getOrDefault("sword", 0f) == 0 && Progress.has(CrystalDepthsGame.visited(stats), its)) add(all, new Aim("being " + e.id(), beside(at), e, 2));
            // Somebody with whom there is business, once its room is known.
            else if (Progress.has(CrystalDepthsGame.visited(stats), its) && errand.test(e)) add(all, new Aim("being " + e.id(), beside(at), e, 2));
        }
        if (key != null) add(all, new Aim("key " + key.x + " " + key.z, beside(key), null, 2));
        for (int i = 0; i < rooms.count(); i++) {
            if (rooms.exists(i) && !Progress.has(CrystalDepthsGame.visited(stats), i)) add(all, new Aim("room " + i, rooms.entrance(i), null, i == rooms.last() ? 5 : 3));
        }
        for (Checkpoint point : Quest.next(level, stats)) {
            Box box = point.place();
            Vector3f middle = new Vector3f(box.centerX(), box.minY(), box.centerZ());
            // On the way there nobody stops to fight.
            add(all, new Aim(CHECKPOINT + point.entity().id(), middle, null, race ? -2 : 5));
        }
        for (Aim one : wanted) add(all, one);
        for (Trigger trigger : triggers) {
            Box box = trigger.box();
            add(all, new Aim("trigger " + trigger.entity().id(), new Vector3f(box.centerX(), box.minY(), box.centerZ()), null, 7));
        }
        if (first && !solid.boxes().isEmpty()) for (Trigger trigger : triggers) {
            Box box = trigger.box();
            if (held(trigger) && solid.boxes().stream().noneMatch(crate -> box.overlaps(crate.crate.body.box()))) add(all, new Aim(BOX + trigger.entity().id(), new Vector3f(box.centerX(), box.minY(), box.centerZ()), null, 7));
        }
        // The same one as before while it is among the first, or it would turn round all the time.
        Comparator<Aim> order = Comparator.<Aim>comparingInt(Aim::order).thenComparing(a -> aim == null || !a.key.equals(aim.key)).thenComparing(a -> here.distance(a.at));
        return all.values().stream().min(order).orElse(null);
    }

    /** Next to something solid, where there is room. */
    private Vector3f beside(Vector3f at) {
        for (int i = 0; i < 8; i++) {
            Vector3f side = new Vector3f(at).add((float) Math.sin(i * Math.PI / 4) * 1.8f, 0, (float) Math.cos(i * Math.PI / 4) * 1.8f);
            if (solid.world().free(Box.centered(side.x, side.y + 0.05f, side.z, 0.8f, 1.8f, 0.8f))) return side;
        }
        return at;
    }

    private void add(Map<String, Aim> all, Aim one) {
        if (!done.contains(one.key) && later.getOrDefault(one.key, 0) <= ticks) all.put(one.key, one);
    }
}
