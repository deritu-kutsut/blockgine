package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** An entity with a {@link Mover}, and where it is now. The server decides it and the clients copy it. */
public final class MovingPart {
    public static final String TYPE = "part";
    public static final int FIRST_ID = 1000, MAX = 500;
    /** The most steps that one move is made of. */
    static final int MAX_STEPS = 200;
    /** The most ticks that a change is said before. */
    static final int MOST_CHANGE = 15;

    public final int id;
    public final Mover mover;
    /** Where it is when it has not moved. */
    public final Vector3f home;
    /** How far it is from home in the world, with what the parts that carry it add. */
    final Vector3f offset = new Vector3f();
    /** Radians, in the world too. */
    float turn;
    /** What its own mover adds. */
    final Vector3f local = new Vector3f();
    float localTurn;
    /** True while it, or something that carries it, lets everybody through. */
    private boolean open;
    MovingPart parent;
    /** Whether its mover takes it away from home or back, and in how many ticks that will be the other way, and then again as before, or 0 while they are not known to change. */
    boolean goes = true;
    int change, again;
    /** What scripts do with it while its mover rests, in words for the guests, or nothing. And the ticks until the first that waits of each begins. */
    private String says = "";
    private int shifts, spins;
    /** The same, read by a guest. Null while nothing is known of it. */
    Slide shift, spin;
    private final List<MovingPart> children = new ArrayList<>();
    /** Itself and all that it carries, each one after what carries it. */
    final List<MovingPart> family = new ArrayList<>();
    private final List<PhysicsWorld.Collider> colliders = new ArrayList<>();
    private final List<Box> boxes = new ArrayList<>();
    private final List<Boolean> turns = new ArrayList<>();

    /** What {@link #move} moves, and to where. */
    private final List<PhysicsWorld.Collider> group = new ArrayList<>();
    private final List<Box> next = new ArrayList<>();

    private MovingPart(int id, Mover mover) {
        this.id = id;
        this.mover = mover;
        home = mover.entity().worldMatrix().getTranslation(new Vector3f());
    }

    /** The moving entity that carries this one, itself included, or null. */
    public static Entity carrier(Entity entity) {
        for (Entity e = entity; e != null; e = e.parent()) if (e.get(Mover.class) != null) return e;
        return null;
    }

    /** Every moving part of a scene, with the same ids on every computer. Its solid boxes go to {@code world}, which may be null. */
    public static List<MovingPart> of(Scene scene, PhysicsWorld world) {
        List<MovingPart> parts = new ArrayList<>();
        for (Mover mover : scene.all(Mover.class)) {
            Entity entity = mover.entity();
            if (!Float.isFinite(mover.moveX + mover.moveY + mover.moveZ + mover.turn + mover.seconds)) throw new IllegalArgumentException(entity.name + " moves to nowhere");
            if (parts.size() == MAX) throw new IllegalArgumentException("More than " + MAX + " moving parts");
            parts.add(new MovingPart(FIRST_ID + parts.size(), mover));
        }
        for (MovingPart part : parts) {
            Entity carrier = carrier(part.mover.entity().parent());
            if (carrier == null) continue;
            part.parent = parts.stream().filter(other -> other.mover.entity() == carrier).findFirst().orElseThrow();
            part.parent.children.add(part);
        }
        for (MovingPart part : parts) {
            part.family.add(part);
            for (int i = 0; i < part.family.size(); i++) part.family.addAll(part.family.get(i).children);
        }
        if (world == null) return parts;
        for (BoxCollider collider : scene.all(BoxCollider.class)) {
            Entity carrier = carrier(collider.entity());
            if (carrier == null || Pushable.carrier(collider.entity()) != null) continue;
            for (MovingPart part : parts) {
                if (part.mover.entity() != carrier) continue;
                part.boxes.add(collider.box());
                part.turns.add(collider.turns());
                part.colliders.add(world.addStatic(collider.box()));
            }
        }
        return parts;
    }

    /** Where a box that hangs from this one is after moving. */
    Box place(Box box, boolean follows, Vector3f to, float turned) {
        return (follows ? box.turn(turned, home.x, home.z) : box).move(to.x, to.y, to.z);
    }

    /** How far from the axis it and what it carries reach when they turn with it. At least 1, so that no step is a large turn. */
    float reach() {
        float reach = 0;
        for (int i = 0; i < boxes.size(); i++) {
            Box box = boxes.get(i);
            if (turns.get(i)) reach = Math.max(Math.max(1, reach), (float) (Math.hypot(box.centerX() - home.x, box.centerZ() - home.z) + Math.hypot(box.maxX() - box.minX(), box.maxZ() - box.minZ()) / 2));
        }
        for (MovingPart child : children) {
            float away = (float) (Math.hypot(child.home.x - home.x, child.home.z - home.z) + Math.hypot(child.mover.moveX, child.mover.moveZ));
            reach = Math.max(Math.max(1, reach), away + child.reach());
        }
        return reach;
    }

    /** Works out where it is in the world. What carries it goes first. */
    private void settle() {
        open = mover.passable && (local.lengthSquared() > 0 || localTurn != 0);
        offset.set(local);
        turn = localTurn;
        if (parent == null) return;
        open |= parent.open;
        turn += parent.turn;
        offset.add(home).sub(parent.home).rotateY(parent.turn).add(parent.home).add(parent.offset).sub(home);
    }

    /** Moves it from home, with all that it carries, unless somebody is in the way. */
    boolean move(PhysicsWorld world, Vector3f to, float turned, Iterable<dev.deritu.blockgine.physics.Body> others) {
        Vector3f was = new Vector3f(local);
        float wasTurned = localTurn;
        local.set(to);
        localTurn = turned;
        family.forEach(MovingPart::settle);
        group.clear();
        next.clear();
        for (MovingPart part : family) {
            for (int i = 0; i < part.boxes.size(); i++) {
                Box box = part.place(part.boxes.get(i), part.turns.get(i), part.offset, part.turn);
                if (part.open) {
                    part.colliders.get(i).enabled = false;
                    part.colliders.get(i).box = box;
                } else {
                    group.add(part.colliders.get(i));
                    next.add(box);
                }
            }
        }
        if (group.isEmpty() || world.push(group, next, others)) return true;
        local.set(was);
        localTurn = wasTurned;
        family.forEach(MovingPart::settle);
        // Those without solid boxes in the way go back too.
        for (MovingPart part : family) {
            if (part.open) for (int i = 0; i < part.boxes.size(); i++) part.colliders.get(i).box = part.place(part.boxes.get(i), part.turns.get(i), part.offset, part.turn);
        }
        return false;
    }

    /**
     * One tick of its own mover, as far as nobody is in the way. {@code shift} and {@code spun} are what a script adds. Returns how far it is then.
     * The match and the guests who look ahead of it run this same code.
     */
    float go(PhysicsWorld world, float progress, boolean back, Vector3f shift, float spun, float seconds, Iterable<dev.deritu.blockgine.physics.Body> others) {
        float goal = back ? 0 : 1;
        if (progress == goal) return progress;
        float step = seconds / Math.max(0.05f, mover.seconds);
        // Small steps, so that something fast cannot jump over a player.
        float length = new Vector3f(mover.moveX, mover.moveY, mover.moveZ).length() + (float) Math.abs(Math.toRadians(mover.turn)) * reach();
        // And nothing goes further than those steps reach.
        step = Math.min(step, MAX_STEPS * 0.4f / 1.5f / Math.max(1, length));
        int steps = steps(length * step);
        for (int i = 0; i < steps && progress != goal; i++) {
            float next = back ? Math.max(0, progress - step / steps) : Math.min(1, progress + step / steps);
            if (!move(world, way(next).add(shift), turned(next) + spun, others)) return progress;
            progress = next;
        }
        return progress;
    }

    /** In how many steps something goes these metres. */
    static int steps(float metres) {
        return Math.clamp((long) Math.ceil(metres * 1.5f / 0.4f), 1, MAX_STEPS);
    }

    /** Works out what its own mover adds from where the server says that it and what carries it are. */
    void unravel() {
        local.set(offset);
        localTurn = turn;
        if (parent == null) return;
        localTurn -= parent.turn;
        local.add(home).sub(parent.home).sub(parent.offset).rotateY(-parent.turn).add(parent.home).sub(home);
    }

    /** Metres between its closest solid box and a body, or infinity without one. Turned ones count with all that is around them. */
    float far(dev.deritu.blockgine.physics.Body body) {
        float far = Float.POSITIVE_INFINITY, half = body.width / 2;
        for (int i = 0; i < colliders.size(); i++) {
            Box box = colliders.get(i).box;
            float x = (box.maxX() - box.minX()) / 2, z = (box.maxZ() - box.minZ()) / 2;
            if (box.yaw() != 0) x = z = (float) Math.hypot(x, z);
            float dx = Math.abs(body.position.x - box.centerX()) - x - half, dz = Math.abs(body.position.z - box.centerZ()) - z - half;
            float dy = Math.max(box.minY() - body.position.y - body.height, body.position.y - box.maxY());
            far = Math.min(far, Math.max(dx, Math.max(dy, dz)));
        }
        return far;
    }

    /** Whether something at a place stands on it, when it is {@code to} from home and turned that much. */
    boolean holds(float x, float y, float z, float half, Vector3f to, float turned) {
        if (open) return false;
        for (int i = 0; i < boxes.size(); i++) {
            Box box = place(boxes.get(i), turns.get(i), to, turned);
            if (y < box.minY() || y > box.maxY() + 0.1f || !box.overlaps(x - half, box.minY(), z - half, x + half, box.maxY(), z + half) && box.lean() == null) continue;
            if (Math.abs(y - (box.lean() == null ? box.maxY() : box.top(x, z, half))) < 0.06f) return true;
        }
        return false;
    }

    /** Takes every part to where {@link #put} says at once. Nobody gets pushed: it is for a level that nobody is in yet. */
    static void settle(List<MovingPart> parts) {
        for (MovingPart root : parts) {
            if (root.parent != null) continue;
            for (MovingPart part : root.family) {
                part.settle();
                for (int i = 0; i < part.boxes.size(); i++) {
                    part.colliders.get(i).box = part.place(part.boxes.get(i), part.turns.get(i), part.offset, part.turn);
                    part.colliders.get(i).enabled = !part.open;
                }
            }
        }
    }

    /** The other way round of {@link #smooth}. At the ends, where it hardly moves, the rounding would hide them. */
    static float rough(double smooth) {
        float progress = (float) (0.5 - Math.sin(Math.asin(Math.clamp(1 - 2 * smooth, -1, 1)) / 3));
        return progress < 1e-3f ? 0 : progress > 1 - 1e-3f ? 1 : progress;
    }

    /** Where its own mover puts it, from 0, at home, to 1. It starts and stops smoothly. */
    static float smooth(float progress) {
        return progress * progress * (3 - 2 * progress);
    }

    Vector3f way(float progress) {
        return new Vector3f(mover.moveX, mover.moveY, mover.moveZ).mul(smooth(progress));
    }

    float turned(float progress) {
        return (float) Math.toRadians(mover.turn) * smooth(progress);
    }

    /** It is not there until {@link #settle(List)}. */
    void put(Vector3f to, float turned) {
        local.set(to);
        localTurn = turned;
    }

    /**
     * Its health is 0 while its mover takes it home or keeps it there, and its speed the ticks until that is the other way round, or 0. Where others
     * say when their animation began, it says the ticks until it is as before again. So a guest whose news are late moves it at the same time as the match.
     * After "solid" or "open" come the ways that scripts gave it, see {@link Slide#write}, and the ticks until they begin are in the speed too, 16 and 256 times.
     */
    public EntityState state() {
        boolean solid = colliders.isEmpty() || colliders.getFirst().enabled;
        return new EntityState(id, TYPE, home.x + offset.x, home.y + offset.y, home.z + offset.z, turn, change + 16 * shifts + 256 * spins, (solid ? "solid" : "open") + says, again, goes ? 1 : 0);
    }

    /** The match says what the scripts do with it. */
    void tell(Slide shift, Slide spin, int tick, boolean rests) {
        shifts = shift.next.isEmpty() ? 0 : Math.min(shift.next.getFirst().tick() - tick, MOST_CHANGE);
        spins = spin.next.isEmpty() ? 0 : Math.min(spin.next.getFirst().tick() - tick, MOST_CHANGE);
        if (!rests || !shift.speaks() && !spin.speaks() || shift.secret() || spin.secret()) {
            says = "";
            shifts = spins = 0;
            return;
        }
        StringBuilder out = new StringBuilder();
        shift.write(out, 'm');
        spin.write(out, 't');
        // The same text as before is the same object, which costs nothing to compare.
        if (!says.contentEquals(out)) says = out.length() > Slide.LETTERS ? "" : out.toString();
    }

    /** A guest reads them again only when they are others. What is not well written counts as nothing. */
    private void hear(String animation) {
        if (animation.equals(says)) return;
        says = animation;
        shift = spin = null;
        if (animation.length() < 8 || animation.length() > Slide.LETTERS + 8) return;
        Slide shifts = new Slide(), spins = new Slide();
        String[] words = animation.split(" ", -1);
        try {
            for (int at = 1; at < words.length; ) {
                String name = words[at++];
                if (name.equals("m")) at = shifts.read(words, at);
                else if (name.equals("t")) at = spins.read(words, at);
                else return;
            }
        } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
            return;
        }
        shift = shifts;
        spin = spins;
    }

    /** In how many ticks the first way of a script that waits begins, for a guest. */
    int begins(boolean turns) {
        return turns ? spins : shifts;
    }

    /** Puts the solid boxes where the server says. */
    public void copy(EntityState state) {
        Vector3f to = new Vector3f(state.x() - home.x, state.y() - home.y, state.z() - home.z);
        offset.set(to);
        turn = state.yaw();
        goes = state.health() != 0;
        int ticks = Math.clamp((long) state.verticalSpeed(), 0, 4095);
        change = Math.min(ticks % 16, MOST_CHANGE);
        shifts = ticks / 16 % 16;
        spins = ticks / 256;
        hear(state.animation());
        again = change == 0 || state.animationStart() <= change ? 0 : Math.min(state.animationStart(), MOST_CHANGE);
        for (int i = 0; i < colliders.size(); i++) {
            colliders.get(i).box = place(boxes.get(i), turns.get(i), to, state.yaw());
            colliders.get(i).enabled = !state.animation().startsWith("open");
        }
        open = state.animation().startsWith("open");
    }

    /** What to put before the world matrix of anything that hangs from it to see it moved. */
    public Matrix4f matrix(EntityState state) {
        return new Matrix4f().translation(state.x(), state.y(), state.z()).rotateY(state.yaw()).translate(-home.x, -home.y, -home.z);
    }
}
