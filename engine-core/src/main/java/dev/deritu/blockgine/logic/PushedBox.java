package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.physics.Crate;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** An entity with a {@link Pushable}, and where it is now. The server decides it, and the clients copy it and push it on their own until it answers. */
public final class PushedBox {
    public static final String TYPE = "crate";
    public static final int FIRST_ID = 2500, MAX = 200;
    /** How far it may fall from where it was before it comes back by itself. */
    private static final float LOST = 60;
    /** Metres that its place may be inside of something. It comes out alone, as when the match begins. */
    private static final float SUNK = 0.05f;

    public final int id;
    public final Pushable box;
    /** Where it is at the beginning. */
    public final Vector3f home;
    /** In metres, whatever the file says. */
    public final float width, height;
    /** Null where nothing is solid. */
    public final Crate crate;
    /** A signal asked for it to go back, and there is somebody in its place. */
    boolean returns;

    private PushedBox(int id, Pushable box, PhysicsWorld world) {
        this.id = id;
        this.box = box;
        home = box.entity().worldMatrix().getTranslation(new Vector3f());
        if (!Float.isFinite(box.width + box.height + box.speed + home.x + home.y + home.z)) throw new IllegalArgumentException(box.entity().name + " has no valid size");
        width = Math.clamp(box.width, 0.2f, 20);
        height = Math.clamp(box.height, 0.2f, 20);
        crate = world == null ? null : world.addCrate(home.x, home.y, home.z, width, height, Math.clamp(box.speed, 0, 20));
        if (crate != null) crate.body.draught = box.sinks ? 2 : 0.7f;
    }

    /** Every box of a scene that can be pushed, with the same ids on every computer. {@code world} may be null. */
    public static List<PushedBox> of(Scene scene, PhysicsWorld world) {
        List<PushedBox> boxes = new ArrayList<>();
        for (Pushable box : scene.all(Pushable.class)) {
            if (boxes.size() == MAX) throw new IllegalArgumentException("More than " + MAX + " boxes to push");
            boxes.add(new PushedBox(FIRST_ID + boxes.size(), box, world));
        }
        return boxes;
    }

    /** Takes back those that were asked to, or fell out of the level, and whose place is free. They go together, because one may be where another one has to go. */
    static List<PushedBox> back(List<PushedBox> boxes, PhysicsWorld world) {
        List<PushedBox> going = List.of();
        for (PushedBox box : boxes) {
            if (!box.returns && !(box.crate.body.position.y < box.home.y - LOST)) continue;
            box.returns = true;
            if (going.isEmpty()) going = new ArrayList<>();
            going.add(box);
        }
        if (going.isEmpty()) return going;
        for (PushedBox box : going) box.crate.solid(false);
        // One that has to wait is still in the way of the others.
        for (int i = 0; i < going.size(); i++) {
            PushedBox box = going.get(i);
            if (box.free(going, i, world)) continue;
            box.crate.solid(true);
            if (box.crate.body.position.y < box.home.y - LOST) {
                // It waits down there, or it would fall faster and faster.
                box.crate.body.still();
                box.crate.put(box.crate.body.position.x, box.home.y - LOST - 1, box.crate.body.position.z);
            }
            going.remove(i);
            i = -1;
        }
        for (PushedBox box : going) {
            box.returns = false;
            box.crate.body.still();
            box.crate.put(box.home.x, box.home.y, box.home.z);
            box.crate.solid(true);
        }
        return going;
    }

    private boolean free(List<PushedBox> going, int before, PhysicsWorld world) {
        if (!world.vacant(crate, home, SUNK)) return false;
        for (int i = 0; i < before; i++) {
            PushedBox other = going.get(i);
            float apart = (width + other.width) / 2 - SUNK;
            if (Math.abs(home.x - other.home.x) < apart && Math.abs(home.z - other.home.z) < apart && home.y < other.home.y + other.height - SUNK && other.home.y < home.y + height - SUNK) return false;
        }
        return true;
    }

    public EntityState state() {
        Vector3f p = crate.body.position;
        return new EntityState(id, TYPE, p.x, p.y, p.z, 0, crate.body.velocity.y, "idle", 0, 1);
    }

    /** Puts it where the server says. */
    public void copy(EntityState state) {
        crate.body.velocity.set(0, state.verticalSpeed(), 0);
        crate.put(state.x(), state.y(), state.z());
    }

    /** What to put before the world matrix of anything that hangs from it to see it where it is. */
    public Matrix4f matrix(EntityState state) {
        return new Matrix4f().translation(state.x() - home.x, state.y() - home.y, state.z() - home.z);
    }
}
