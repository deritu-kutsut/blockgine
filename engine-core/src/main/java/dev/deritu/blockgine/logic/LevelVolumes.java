package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.physics.Volume;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.List;
import org.joml.Vector3f;

/** The liquids and the zones that push of a scene, in its physics. The server tells the clients which of them are on, and what carries them says where they are. */
public final class LevelVolumes {
    public static final String TYPE = "volume";
    public static final int FIRST_ID = 2000, MAX = 500;
    /** The most that one pushes. */
    public static final float MAX_PUSH = 40;

    /** One of them. */
    public static final class One {
        public final int id;
        /** A {@link Liquid} or a {@link Push}. */
        public final Zone zone;
        public final Volume volume;
        private final Box home;
        private final Vector3f push;
        private final MovingPart part;

        private One(int id, Zone zone, List<MovingPart> parts) {
            this.id = id;
            this.zone = zone;
            home = zone.box();
            Entity carrier = MovingPart.carrier(zone.entity());
            part = parts.stream().filter(p -> p.mover.entity() == carrier).findFirst().orElse(null);
            if (zone instanceof Liquid liquid) {
                volume = new Volume(liquid.lava ? Volume.Kind.LAVA : Volume.Kind.WATER, home);
                volume.harm = Math.max(0, finite(zone, liquid.harm()));
                push = new Vector3f(liquid.currentX, liquid.currentY, liquid.currentZ);
            } else {
                Push p = (Push) zone;
                volume = new Volume(p.pad ? Volume.Kind.PAD : Volume.Kind.WIND, home);
                push = new Vector3f(p.pushX, p.pushY, p.pushZ);
            }
            finite(zone, push.x + push.y + push.z);
            if (zone.followTurn) push.rotateY(Entity.yaw(zone.entity().worldMatrix()));
            push.set(Math.clamp(push.x, -MAX_PUSH, MAX_PUSH), Math.clamp(push.y, -MAX_PUSH, MAX_PUSH), Math.clamp(push.z, -MAX_PUSH, MAX_PUSH));
            volume.push.set(push);
            volume.enabled = SignalUser.names(on()).isEmpty();
        }

        private String on() {
            return zone instanceof Liquid liquid ? liquid.on : ((Push) zone).on;
        }

        private String off() {
            return zone instanceof Liquid liquid ? liquid.off : ((Push) zone).off;
        }

        private void follow() {
            if (part == null) return;
            volume.box = part.place(home, zone.followTurn, part.offset, part.turn);
            if (zone.followTurn) push.rotateY(part.turn, volume.push);
        }
    }

    public final List<One> all = new ArrayList<>();
    /** Those that change, which the clients have to be told of. */
    private final List<One> told = new ArrayList<>();

    /** Adds all of them to a world. {@code parts} are the moving ones of the same scene. */
    public LevelVolumes(Scene scene, PhysicsWorld world, List<MovingPart> parts) {
        List<Zone> zones = new ArrayList<>(scene.all(Liquid.class));
        zones.addAll(scene.all(Push.class));
        if (zones.size() > MAX) throw new IllegalArgumentException("More than " + MAX + " liquids and zones that push");
        for (Zone zone : zones) {
            One one = new One(FIRST_ID + all.size(), zone, parts);
            all.add(one);
            if (!((SignalUser) zone).hears().isEmpty()) told.add(one);
            world.add(one.volume);
        }
    }

    private static float finite(Zone zone, float value) {
        if (!Float.isFinite(value)) throw new IllegalArgumentException(zone.entity().name + " pushes with no valid strength");
        return value;
    }

    /** Takes them where what carries them is now. */
    public void follow() {
        for (int i = 0; i < all.size(); i++) all.get(i).follow();
    }

    void hear(String name) {
        for (One one : told) {
            if (SignalUser.names(one.off()).contains(name)) one.volume.enabled = false;
            if (SignalUser.names(one.on()).contains(name)) one.volume.enabled = true;
        }
    }

    void states(List<EntityState> out) {
        for (One one : told) {
            Box box = one.volume.box;
            out.add(new EntityState(one.id, TYPE, box.centerX(), box.minY(), box.centerZ(), 0, 0, one.volume.enabled ? "on" : "off", 0, 1));
        }
    }

    /** What the server says of one. */
    public void copy(EntityState state) {
        int at = state.id() - FIRST_ID;
        if (at >= 0 && at < all.size() && state.type().equals(TYPE)) all.get(at).volume.enabled = state.animation().equals("on");
    }

    List<LevelLogic.State.Flowing> save() {
        return told.stream().map(one -> new LevelLogic.State.Flowing(one.zone.entity().id(), one.zone.getClass().getSimpleName(), one.volume.enabled)).toList();
    }

    void restore(List<LevelLogic.State.Flowing> states) {
        for (LevelLogic.State.Flowing was : states) {
            for (One one : told) if (one.zone.entity().id() == was.entity() && one.zone.getClass().getSimpleName().equals(was.type())) one.volume.enabled = was.on();
        }
    }
}
