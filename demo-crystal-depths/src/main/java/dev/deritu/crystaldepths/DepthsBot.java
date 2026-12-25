package dev.deritu.crystaldepths;

import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import org.joml.Vector3f;

/** Plays through the client like a person would: it sees the same entities and sends the same commands. Used by the tests and the demo mode. */
public final class DepthsBot {
    private static final Set<String> ENEMIES = Set.of("minion", "warrior", "mage", "golem"), LOOT = Set.of("coin", "potion", "crystal");
    /** Ticks for the answer to an order to arrive. Asked again before, a swap would undo itself. */
    private static final int ANSWER = 15;
    /** Ticks in which nothing that it shoots hits. */
    private static final int PATIENCE = 120;
    /** Ticks of walking without getting anywhere. */
    private static final int DITHERS = 90;
    /** Metres that a dodge takes it. */
    private static final float ROLL = PlayerMotion.DODGE_SPEED * PlayerMotion.DODGE_SECONDS;
    /** Metres that are worth walking to raise somebody. */
    private static final float HELP_FAR = 16;
    private final GameClient client;
    private final Supplier<Scene> level;
    private final Map<String, Float> widths = new HashMap<>();
    private Rooms rooms;
    /** Only in a level with areas. In a row the way is always to the east. */
    private Scout scout;
    private BotMarket market;
    private Items items = Items.USUAL;
    private GameRules rules = GameRules.USUAL;
    private OwnFoes foes = OwnFoes.USUAL;
    private OwnAbilities abilities = OwnAbilities.USUAL;
    /** How often it tried to use each key, by its number. */
    final Map<Integer, Integer> tried = new HashMap<>();
    private float lastX, lastY, lastZ, aim;
    private int stuck, sidestep, ticks, waiting;
    /** Where it was when it last got somewhere, and the ticks since then. */
    private float placeX, placeZ;
    private int here;
    private String hero = "";
    /** The goal of a match of teams, or null. */
    private Goal sides;
    private List<HoldPlace> places = List.of();
    private List<TeamFlag> flags = List.of();
    /** Whether nobody attacks in this level, so an enemy is nothing to do. */
    private boolean peace;
    /** What it had taken from the enemies when that last grew, and the ticks since then in which it stayed far from one. */
    private float dealt;
    private int useless;
    /** Takes the improvements that the experience gives. */
    boolean improves = true;
    /** What whoever looks asks of the bag in its windows. It goes when the bot asks for nothing itself. */
    IntSupplier asked = () -> 0;
    /** Hears everybody who has something new to say, and says yes to it. Without it, it leaves at once whoever it runs into. */
    boolean talks;
    /** Answers that it has given, so that nobody keeps it for ever. */
    private int said;
    /** How long this conversation is already. After {@link #TALK} answers it takes the last one, which is where people say goodbye. */
    private int answered;
    private static final int TALK = 6;
    private static final int WORDS = 40;

    /** The level is asked for once the match has begun. */
    public DepthsBot(GameClient client, Supplier<Scene> level) {
        this.client = client;
        this.level = level;
    }

    /** The name of the {@link HeroKind} to be, where there is one to choose. Any other name is the first of them. */
    DepthsBot hero(String name) {
        hero = name;
        return this;
    }

    /** What it wants to do now, for whoever looks for why it does not. */
    @Override
    public String toString() {
        return scout == null ? "in a row" : scout.toString();
    }

    private boolean news(EntityState e, Map<String, Float> stats) {
        return talks && said < WORDS && e != null && e.type().startsWith(CrystalDepthsGame.TALKER) && stats.containsKey("mark" + e.type().substring(CrystalDepthsGame.TALKER.length()));
    }

    /** Sends one tick of input. */
    public void tick() {
        Collection<EntityState> entities = client.entities().values();
        EntityState me = client.entities().get(client.player());
        if (me == null) return;
        ticks++;
        if (me.health() <= 0 && client.members().size() > 1) {
            fallen(me, entities);
            return;
        }
        if (rooms == null) {
            rooms = Rooms.of(level.get());
            market = new BotMarket(level.get());
            items = Items.of(level.get());
            rules = GameRules.of(level.get());
            foes = OwnFoes.of(level.get());
            abilities = OwnAbilities.of(level.get());
            peace = level.get().all(Goal.class).stream().anyMatch(goal -> goal.noFighting);
            sides = level.get().all(Goal.class).stream().findFirst().filter(Goal::sides).orElse(null);
            places = level.get().all(HoldPlace.class);
            flags = level.get().all(TeamFlag.class);
            // A race goes anywhere, also in a level without areas.
            if (rooms.free() || level.get().all(Goal.class).stream().anyMatch(goal -> goal.is(Goal.RACE) || goal.jump() > 0 || goal.sides())) scout = new Scout(level.get(), rooms);
        }
        var stats = client.stats();
        if (stats.containsKey("scene")) {
            // It has seen it already.
            client.input(0, 0, aim, ticks % 2 * CrystalDepthsGame.INTERACT);
            return;
        }
        if (stats.containsKey("choose")) {
            var kinds = HeroKind.of(level.get(), stats.getOrDefault("depths", 0f) > 0);
            client.input(0, 0, me.yaw(), ticks % ANSWER == 0 ? Orders.order(Orders.HERO, HeroKind.index(kinds, hero), 0) : 0);
            return;
        }
        if (stats.containsKey("gather")) {
            // It is content with the team that it got.
            client.input(0, 0, me.yaw(), ticks % ANSWER == 0 && !stats.containsKey("ready" + me.id()) ? Orders.order(Orders.TEAM, Orders.READY, 0) : 0);
            return;
        }
        if (stats.containsKey("talk")) {
            int offers = slot(stats, "talkOffers"), answer = talks && offers != 0 && said < WORDS ? answered < TALK ? Integer.numberOfTrailingZeros(offers) : 31 - Integer.numberOfLeadingZeros(offers) : Story.LEAVE;
            if (ticks % ANSWER == 0) {
                said++;
                answered++;
            }
            client.input(0, 0, aim, ticks % ANSWER == 0 ? Orders.order(Orders.ANSWER, answer, slot(stats, "talkTurn")) : 0);
            return;
        }
        answered = 0;
        int room = rooms.at(me.x(), me.y(), me.z()), key = key(stats);
        Vector3f lock = key < 0 ? null : place(at(stats, key, items));
        if (scout != null) scout.key = lock;
        EntityState goal = null, chest = null;
        boolean fight = false;
        if (sides != null) scout.wanted = wanted(me, entities, stats);
        Scout.Aim aimed = scout == null ? null : scout.next(me, entities, stats, e -> !peace && (enemy(e) || rival(e, stats)), e -> loot(e, stats), e -> needs(e, me, entities), e -> market.errand(e, stats) || news(e, stats));
        if (aimed != null) {
            goal = aimed.being();
            fight = goal != null && (enemy(goal) || rival(goal, stats));
        }
        if (scout != null && scout.leap != null) {
            // Nothing else until it lands, and there as slowly as it takes.
            float overX = scout.leap.x - me.x(), overZ = scout.leap.z - me.z(), left = (float) Math.hypot(overX, overZ), tick = PlayerMotion.SPEED * stats.getOrDefault("pace", 1f) / DepthsSession.TICK_RATE, pace = 1 / Math.max(tick, left);
            if (left > 0.1f) aim = (float) Math.atan2(overX, overZ);
            client.input(overX * pace, overZ * pace, aim, scout.flying < 2 ? CrystalDepthsGame.JUMP : 0);
            return;
        }
        for (EntityState e : entities) {
            if (scout != null) break;
            boolean enemy = ENEMIES.contains(e.type()) && e.health() > 0;
            if (enemy && peace) continue;
            if (e.type().equals("chest")) chest = e;
            boolean goods = e.type().startsWith(Look.DROP);
            boolean full = goods ? !hasRoom(stats, items) : e.type().equals("potion") && stats.getOrDefault("potions", 0f) >= CrystalDepthsGame.MAX_POTIONS;
            if (!enemy && (full || !goods && !LOOT.contains(e.type())) || rooms.at(e.x(), e.y(), e.z()) > room) continue;
            if (enemy && !fight || enemy == fight && (goal == null || far(me, e) < far(me, goal))) {
                goal = e;
                fight = enemy;
            }
        }
        EntityState friend = null;
        for (EntityState e : entities) if (needs(e, me, entities) && (friend == null || far(me, e) < far(me, friend))) friend = e;
        // Next to them there is nothing else to do.
        if (stats.getOrDefault("help", 0f) > 0 && friend != null && stats.getOrDefault("health", 0f) > 25 * whole()) {
            client.input(0, 0, aim, CrystalDepthsGame.INTERACT);
            return;
        }
        int buttons = 0;
        float x = me.x(), z = me.z();
        if (scout == null && friend != null && !fight) {
            x = friend.x();
            z = friend.z();
        } else if (scout != null) {
            Vector3f step = aimed == null ? null : scout.step();
            if (step == null) step = scout.aside(me);
            if (step != null) {
                x = step.x;
                z = step.z;
            }
            // What lies on the ground of the water under it.
            if (goal != null && !fight && far(me, goal) < 1 && goal.y() < me.y() - 0.7f) buttons |= CrystalDepthsGame.DIVE;
            // Buttons too.
            if (ticks % 2 == 0 && stats.getOrDefault("use", 0f) + stats.getOrDefault("chest", 0f) > 0) buttons |= CrystalDepthsGame.INTERACT;
            if (ticks % ANSWER == 0 && aimed != null && news(aimed.being(), stats) && slot(stats, "speaker") > 0) buttons |= CrystalDepthsGame.INTERACT;
        } else if (goal == null && chest != null && room >= rooms.chest() && stats.getOrDefault("sword", 0f) == 0) {
            x = chest.x();
            z = chest.z() + 1.7f;
            if (stats.getOrDefault("chest", 0f) > 0 && ticks % 2 == 0) buttons |= CrystalDepthsGame.INTERACT;
        } else if (goal != null) {
            x = goal.x();
            z = goal.z();
        } else if (room < rooms.last()) {
            x = rooms.exit(room).x;
            z = rooms.exit(room).z;
            // Line up with the doorway first, then cross it.
            if (Math.abs(me.z() - z) > 0.3f) x -= 1.6f;
            else x += 2.5f;
        }
        float dx = x - me.x(), dz = z - me.z(), distance = (float) Math.hypot(dx, dz);
        aim = distance > 0.01f ? (float) Math.atan2(dx, dz) : aim;
        float reach = fight ? reach(goal) : 0.2f;
        boolean go = distance > reach;
        boolean sees = fight && Math.abs(goal.y() - me.y()) < 1.5f && (scout == null || scout.sees(me, goal));
        BotSkills.Plan plan = fight ? BotSkills.plan(abilities, rules, stats, me, goal, far(me, goal), sees, entities) : BotSkills.NOTHING;
        if (sees && plan.buttons() == 0) plan = shoots(stats, far(me, goal), plan);
        useless = stats.getOrDefault("dealt", 0f) != dealt ? 0 : plan.away() > 0 || useless > PATIENCE ? useless + 1 : useless;
        dealt = stats.getOrDefault("dealt", 0f);
        // Something that it does not see may be in the way of what it shoots: for a while it goes there.
        if (useless > PATIENCE) plan = BotSkills.NOTHING;
        if (useless > 3 * PATIENCE) useless = 0;
        if (plan.away() > 0) reach = plan.away();
        if (scout != null) {
            float away = fight && Math.abs(goal.y() - me.y()) < 1.5f ? far(me, goal) : Float.POSITIVE_INFINITY;
            // Around a corner there is nothing to hit yet.
            go = distance > 0.1f && away > reach;
            if (away < reach + 0.5f) aim = (float) Math.atan2(goal.x() - me.x(), goal.z() - me.z());
            distance = away < reach + 0.5f ? away : Math.max(distance, reach + 1);
            float length = Math.max(0.01f, (float) Math.hypot(dx, dz));
            dx *= distance / length;
            dz *= distance / length;
        }
        if (plan.buttons() != 0) {
            buttons |= plan.buttons();
            aim = (float) Math.atan2(goal.x() - me.x(), goal.z() - me.z()) + (plan.flees() ? (float) Math.PI : 0);
        } else if (stats.containsKey("ability1") || stats.containsKey("ability2")) {
            if (fight && distance < reach(goal) + 0.5f) buttons |= CrystalDepthsGame.ATTACK;
        } else if (fight && distance < reach + 0.5f) buttons |= rules.abilities && (!rules.energy || stats.getOrDefault("mana", 0f) > 60) && ticks % 20 < 3 ? CrystalDepthsGame.SPIN : CrystalDepthsGame.ATTACK;
        if (!fight && plan.buttons() == 0 && !abilities.own().isEmpty()) buttons |= BotSkills.own(abilities, rules, stats, -1, 0);
        if (fight && !plan.flees() && ((buttons & (CrystalDepthsGame.SPIN | CrystalDepthsGame.SECOND)) != 0 || stats.containsKey("preparing")) && !abilities.own().isEmpty()) {
            // An ability may happen where the pointer is.
            buttons |= Orders.pointer(far(me, goal));
            aim = (float) Math.atan2(goal.x() - me.x(), goal.z() - me.z());
        }
        boolean weak = stats.getOrDefault("health", 100f) < 45 * whole();
        if (weak && rules.potions && ticks % 2 == 0) buttons |= CrystalDepthsGame.POTION;
        waiting--;
        if (!fight && key >= 0 && (lock == null || Math.hypot(lock.x - me.x(), lock.z - me.z()) < 2.3f)) {
            buttons &= ~CrystalDepthsGame.ATTACK;
            if (slot(stats, "held") == key) {
                buttons |= ticks % 10 == 0 ? CrystalDepthsGame.ATTACK : 0;
                if (ticks % 10 == 0) tried.merge(at(stats, key, items).number, 1, Integer::sum);
            } else if (waiting <= 0) {
                buttons |= key < Orders.HANDS ? Orders.hold(key) : Orders.order(Orders.MOVE, key, Math.min(Orders.HANDS, items.slots) - 1);
                waiting = ANSWER;
            }
        } else if (weak && stats.getOrDefault("potions", 0f) == 0 && meal(stats, items) >= 0) {
            // The food in the hand, and a bite each time that the button goes down.
            int meal = meal(stats, items);
            buttons = buttons & ~CrystalDepthsGame.ATTACK | (slot(stats, "held") == meal ? ticks % 2 * CrystalDepthsGame.ATTACK : Orders.hold(meal));
        } else if (waiting <= 0) {
            int order = tidy(stats);
            if (order == 0) order = market.order(stats);
            if (order == 0 && improves) order = BotSkills.boon(stats);
            if (order != 0) waiting = ANSWER;
            buttons |= order;
        }
        if (plan.back() && scout != null) {
            // Away from it, or to a side when there is no room behind.
            float back = (float) Math.atan2(me.x() - goal.x(), me.z() - goal.z());
            go = false;
            for (float turn : new float[] {0, 0.9f, -0.9f, 1.6f, -1.6f}) {
                if (go || !scout.walks(me, back + turn)) continue;
                dx = (float) Math.sin(back + turn);
                dz = (float) Math.cos(back + turn);
                distance = 1;
                go = true;
            }
        }
        // Step out of what is on the floor.
        for (EntityState e : entities) {
            Vector3f out = out(me, e);
            if (out == null) continue;
            float away = (float) Math.atan2(out.x, out.z);
            // At an edge it goes along it, and rolls only where there is a floor to land on.
            if (scout != null) for (float turn : new float[] {0, 0.8f, -0.8f, 1.5f, -1.5f}) {
                if (!scout.walks(me, away + turn)) continue;
                away += turn;
                break;
            }
            dx = (float) Math.sin(away);
            dz = (float) Math.cos(away);
            distance = 1;
            go = true;
            if (rules.dodge && (scout == null || scout.walks(me, away, 2) && scout.walks(me, away, ROLL))) buttons |= CrystalDepthsGame.DODGE;
        }
        // Up a ladder or to the surface it gets somewhere too.
        boolean rises = scout != null && scout.climbs() && Math.abs(me.y() - lastY) > 0.02f;
        lastY = me.y();
        if (go && Math.hypot(me.x() - lastX, me.z() - lastZ) < 0.02f && !rises) stuck++;
        else stuck = 0;
        if (stuck > 8) {
            sidestep = 20;
            stuck = 0;
        }
        // Between two ways it may go a step to each side for ever.
        if (!go || fight || rises || Math.hypot(me.x() - placeX, me.z() - placeZ) > 0.5f) {
            placeX = me.x();
            placeZ = me.z();
            here = 0;
        } else if (++here > DITHERS) {
            here = 0;
            sidestep = 30;
        }
        lastX = me.x();
        lastZ = me.z();
        float mx = go ? dx / distance : 0, mz = go ? dz / distance : 0;
        if (sidestep > 0) {
            sidestep--;
            float old = mx, sign = ticks / 90 % 2 == 0 ? 1 : -1;
            mx = mz * sign;
            mz = -old * sign;
        }
        if ((buttons & Orders.WHOLE) == 0 && Orders.held(buttons) < 0) buttons |= asked.getAsInt();
        client.input(mx, mz, aim, buttons);
    }

    /** Somebody of another team who is up. */
    private boolean rival(EntityState e, Map<String, Float> stats) {
        return sides != null && Look.of(e.type()) != null && e.health() > 0 && !together(e.id());
    }

    private boolean together(int player) {
        return Sides.team(client.stats(), player) == Sides.team(client.stats(), client.player());
    }

    /** What a match of teams is about, before anything else. */
    private List<Scout.Aim> wanted(EntityState me, Collection<EntityState> entities, Map<String, Float> stats) {
        List<Scout.Aim> found = new ArrayList<>();
        int mine = Sides.team(stats, me.id());
        if (sides.is(Goal.HOLD)) {
            // Whoever comes too close is dealt with first.
            for (EntityState e : entities) if (rival(e, stats) && far(me, e) < 5 && Math.abs(e.y() - me.y()) < 2) return found;
            for (int i = 0; i < places.size(); i++) {
                Box box = places.get(i).place();
                boolean ours = slot(stats, "hold" + i) == mine, inside = box.overlaps(Box.centered(me.x(), me.y(), me.z(), 0.8f, 1.8f, 0.8f));
                // Each companion goes to another one.
                found.add(new Scout.Aim(Scout.WANTED + "place " + i, new Vector3f(box.centerX(), box.minY(), box.centerZ()), null, ours && !inside ? -1 : i == me.id() % places.size() ? -3 : -2));
            }
        }
        if (!sides.is(Goal.FLAGS)) return found;
        EntityState own = null;
        boolean carries = false;
        List<EntityState> others = new ArrayList<>();
        for (TeamFlag flag : flags) for (EntityState e : entities) {
            if (!e.type().equals(TeamFlag.TYPE + flag.entity().id())) continue;
            if (flag.team == mine) own = e;
            else others.add(e);
            carries |= slot(stats, "flag" + flag.team) == me.id();
        }
        if (own == null) return found;
        if (own.animation().equals("carried")) {
            for (EntityState e : entities) if (e.id() == slot(stats, "flag" + mine) && rival(e, stats)) found.add(new Scout.Aim("being " + e.id(), new Vector3f(e.x(), e.y(), e.z()), e, -2));
        } else if (carries || own.animation().equals("fallen")) found.add(new Scout.Aim(Scout.WANTED + "own flag", new Vector3f(own.x(), own.y(), own.z()), null, -3));
        if (!carries) for (EntityState e : others) if (!e.animation().equals("carried")) found.add(new Scout.Aim(Scout.WANTED + "flag " + e.id(), new Vector3f(e.x(), e.y(), e.z()), null, -1));
        return found;
    }

    /** A companion on the floor whom nobody attacks now, close enough to get there in time. */
    private boolean needs(EntityState e, EntityState me, Collection<EntityState> entities) {
        if (Look.of(e.type()) == null || e.health() > 0 || e.id() == me.id() || !together(e.id()) || far(me, e) > HELP_FAR || Math.abs(e.y() - me.y()) > 6) return false;
        for (EntityState enemy : entities) if (enemy(enemy) && !enemy.animation().equals("sleep") && Math.min(far(enemy, e), far(enemy, me)) < 5 && Math.abs(enemy.y() - e.y()) < 3) return false;
        return true;
    }

    /** Waits for whoever is close enough to come, and otherwise goes back to the door as soon as it can. */
    private void fallen(EntityState me, Collection<EntityState> entities) {
        boolean near = false;
        for (EntityState e : entities) near |= Look.of(e.type()) != null && e.health() > 0 && together(e.id()) && far(me, e) < HELP_FAR;
        client.input(0, 0, me.yaw(), near || ticks % 2 == 0 ? 0 : CrystalDepthsGame.INTERACT);
    }

    /** The way out of the place that an attack will hit, or null when it is not in there. */
    private Vector3f out(EntityState me, EntityState e) {
        float[] circle = Warnings.circle(e.type());
        boolean mark = e.type().equals("fangs") || e.type().equals("breath") || circle != null;
        GameFoe.Attack own = foes.doing(e.type(), e.animation());
        Move move = mark ? null : own != null ? own.move() : Move.of(e.animation());
        float dx = me.x() - e.x(), dz = me.z() - e.z(), far = (float) Math.hypot(dx, dz);
        if (mark || move == Move.SLAM) return far < (circle != null ? circle[0] + 0.6f : mark ? 2.4f : (own != null ? own.range : CrystalDepthsGame.SLAM_RADIUS) + 0.6f) ? new Vector3f(dx, 0, dz + 0.01f).normalize() : null;
        if (move == null || !move.line() || !move.touches(e.yaw(), dx, dz, own != null ? own.range : move.length, 1.4f)) return null;
        // To the side that is nearer.
        float x = (float) Math.cos(e.yaw()), z = -(float) Math.sin(e.yaw()), side = dx * x + dz * z < 0 ? -1 : 1;
        return new Vector3f(x * side, 0, z * side);
    }

    /** From where a blow reaches it: the large ones are further from their middle. */
    private float reach(EntityState enemy) {
        Ware held = ware(client.stats(), slot(client.stats(), "held"), items);
        float usual = far(enemy);
        // An own weapon may be shorter than the others.
        return held == null || held.goods().own == null || held.goods().use != Goods.Use.WEAPON ? usual : Math.min(usual, usual + Powers.blow(held).reach() - 2.2f);
    }

    private float far(EntityState enemy) {
        if (enemy.type().equals("golem")) return 2.5f;
        if (!enemy.type().startsWith(Foe.TYPE)) return 1.8f;
        return widths.computeIfAbsent(enemy.type(), type -> {
            for (Foe foe : level.get().all(Foe.class)) if (type.equals(Foe.TYPE + foe.entity().id())) return foe.checked().width;
            return 1f;
        }) / 2 + 1.3f;
    }

    public static boolean enemy(EntityState e) {
        return (ENEMIES.contains(e.type()) || e.type().startsWith(Foe.TYPE)) && e.health() > 0;
    }

    /** The health of a hero of this game, next to the usual one. */
    private float whole() {
        return rules.health / GameRules.USUAL.health;
    }

    private boolean loot(EntityState e, Map<String, Float> stats) {
        if (!rules.coins && e.type().equals("coin")) return false;
        if (e.type().startsWith(Look.DROP)) return hasRoom(stats, items);
        if (e.type().equals("potion")) return stats.getOrDefault("potions", 0f) < CrystalDepthsGame.MAX_POTIONS;
        return LOOT.contains(e.type()) || e.type().startsWith(Pickup.TYPE);
    }

    static int slot(Map<String, Float> stats, String name) {
        return stats.getOrDefault(name, 0f).intValue();
    }

    static Goods at(Map<String, Float> stats, int slot, Items items) {
        return items.at(slot(stats, "bag" + slot));
    }

    static Ware ware(Map<String, Float> stats, int slot, Items items) {
        Goods goods = at(stats, slot, items);
        return goods == null ? null : new Ware(goods, slot(stats, "with" + slot));
    }

    static boolean hasRoom(Map<String, Float> stats, Items items) {
        for (int slot = 0; slot < items.slots; slot++) if (at(stats, slot, items) == null) return true;
        return false;
    }

    /** Something at hand that heals, or -1. */
    static int meal(Map<String, Float> stats, Items items) {
        for (int slot = 0; slot < Orders.HANDS; slot++) if (isMeal(ware(stats, slot, items))) return slot;
        return -1;
    }

    static boolean isMeal(Ware ware) {
        return ware != null && Drops.isMeal(ware.goods()) && !Drops.isThrown(ware.goods()) && Powers.heal(ware) > 0;
    }

    /** Health that a weapon takes in a second. */
    static float strength(Ware ware) {
        if (ware != null && ware.goods().own != null && ware.goods().use == Goods.Use.BOW) return Powers.shot(ware).damage() / Powers.draw(ware);
        if (ware != null && ware.goods().own != null && ware.goods().use == Goods.Use.THROW) return ware.goods().damage * ware.goods().speed;
        Powers.Blow blow = Powers.blow(ware);
        return blow.damage() / blow.seconds();
    }

    /** The same for one of the bag, which may have nothing to shoot. */
    private float strength(Map<String, Float> stats, int slot) {
        Ware ware = ware(stats, slot, items);
        return strength(ware == null || loaded(stats, ware.goods()) ? ware : null);
    }

    /** Whether an own weapon has all that a shot takes. True for the rest. */
    private boolean loaded(Map<String, Float> stats, Goods goods) {
        if (goods.own == null || goods.use != Goods.Use.BOW) return true;
        if (stats.getOrDefault("mana", 0f) < goods.own.cost) return false;
        Goods ammo = goods.own.ammo.isEmpty() ? null : items.find(goods.own.ammo);
        for (int slot = 0; slot < Orders.BAG && ammo != null; slot++) if (ammo == at(stats, slot, items)) return true;
        return goods.own.ammo.isEmpty();
    }

    /** With an own weapon that shoots or is thrown in the hand it keeps its distance. */
    private BotSkills.Plan shoots(Map<String, Float> stats, float far, BotSkills.Plan otherwise) {
        Goods held = at(stats, slot(stats, "held"), items);
        if (held == null || held.own == null || held.use != Goods.Use.BOW && held.use != Goods.Use.THROW || !loaded(stats, held)) return otherwise;
        float away = Math.max(held.own.radius + 1, 6);
        return new BotSkills.Plan(far < away + 2 ? CrystalDepthsGame.ATTACK : 0, away, far < Math.max(held.own.radius, 3), false);
    }

    /** The slot of an own key that it did not use yet, or -1. */
    private int key(Map<String, Float> stats) {
        for (int slot = 0; slot < Orders.BAG; slot++) {
            Goods goods = at(stats, slot, items);
            if (goods != null && goods.use == Goods.Use.KEY && !goods.own.sends().isEmpty() && tried.getOrDefault(goods.number, 0) < (goods.own.spent ? 30 : 3)) return slot;
        }
        return -1;
    }

    /** Where a key is used, or null for anywhere. */
    private Vector3f place(Goods key) {
        for (Entity entity : level.get().entities()) if (!key.own.near.isEmpty() && entity.name.strip().equalsIgnoreCase(key.own.near)) return entity.worldMatrix().getTranslation(new Vector3f());
        return null;
    }

    /** How good something is to wear. */
    static float worth(Goods goods) {
        return Powers.armor(goods) + (goods.own == null ? 0 : goods.own.health / 10 + (goods.own.pace - 1) * 10);
    }

    /** What to do with the bag: wear what is better, hold the best weapon and sell when it is full. 0 when all is well. */
    private int tidy(Map<String, Float> stats) {
        int best = slot(stats, "held"), bow = BotSkills.bow(stats);
        for (int slot = 0; slot < Orders.BAG; slot++) {
            Goods goods = at(stats, slot, items);
            if (goods == null) continue;
            int worn = Bag.wornSlot(goods);
            Goods now = worn < 0 ? null : at(stats, worn, items);
            if (worn >= 0 && (now == null || worth(goods) > worth(now))) return Orders.order(Orders.MOVE, slot, worn);
            if (strength(stats, slot) > strength(stats, best)) best = slot;
        }
        if (bow >= 0) best = bow;
        if (best >= Orders.HANDS) return Orders.order(Orders.MOVE, best, 0);
        if (best != slot(stats, "held")) return Orders.hold(best);
        // Food is of no use at the bottom of the bag.
        if (meal(stats, items) < 0) for (int slot = Orders.HANDS; slot < Orders.BAG; slot++) if (isMeal(ware(stats, slot, items))) return Orders.order(Orders.MOVE, slot, best == Orders.HANDS - 1 ? 0 : Orders.HANDS - 1);
        if (!rules.coins || hasRoom(stats, items)) return 0;
        for (int slot = 0; slot < items.slots; slot++) if (slot != best && at(stats, slot, items).own == null && !(bow >= 0 && Powers.isArrow(at(stats, slot, items))) && !(Drops.isMeal(at(stats, slot, items)) && Powers.heal(ware(stats, slot, items)) > 0)) return Orders.order(Orders.SELL, slot, 0);
        return 0;
    }

    private static float far(EntityState a, EntityState b) {
        return (float) Math.hypot(a.x() - b.x(), a.z() - b.z());
    }
}
