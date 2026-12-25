package dev.deritu.crystaldepths;

import dev.deritu.blockgine.blocks.GridSolids;
import dev.deritu.blockgine.logic.LevelVolumes;
import dev.deritu.blockgine.logic.MovingPart;
import dev.deritu.blockgine.logic.Push;
import dev.deritu.blockgine.logic.PushedBox;
import dev.deritu.blockgine.minecraft.LiquidSheet;
import dev.deritu.blockgine.minecraft.ParticleSheet;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.physics.Volume;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.render.Particles;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.joml.Vector3f;

/**
 * What a player sees and hears of the water, the lava, the winds, the pads and the boxes that are pushed. It finds out alone, from where everything is: the
 * server only says which of them are on.
 */
final class Waters {
    /** Metres from the camera where something splashes, blows or is heard. */
    private static final float NEAR = 26, HEARD = 14;
    /** The height of the eyes of a hero, and of what swims at the surface. */
    private static final float EYES = 1.55f, WAIST = 0.5f;
    /** Metres that a box goes between two sounds of its floor, and that somebody swims between two strokes. */
    private static final float SCRAPE = 0.9f, STROKE = 1.8f;
    private static final Particles.Kind SPLASH = new Particles.Kind("splash", Palette.WATER, 0xFF9DB8F2, 0), BUBBLE = new Particles.Kind("bubble", Palette.WHITE, Palette.WHITE, 0.2f),
            LAVA = new Particles.Kind("lava", Palette.WHITE, Palette.WHITE, 1);

    /** What was known of a body or a box in the last frame. */
    private static final class Known {
        float x, y, z, gone, breath;
        Volume.Kind in;
        Volume pad;
        boolean here, falls;
    }

    /** One that is not seen as a liquid. {@code due} are the particles that it still has to show. */
    private static final class Blowing {
        final Volume volume;
        final Particles.Kind kind;
        float due;

        Blowing(Volume volume, Particles.Kind kind) {
            this.volume = volume;
            this.kind = kind;
        }
    }

    private final List<MovingPart> parts;
    private final LevelVolumes volumes;
    /** All of them, also those that are made of blocks, and nothing solid. */
    private final PhysicsWorld world = new PhysicsWorld();
    private final List<Volume> liquids = new ArrayList<>(), all = new ArrayList<>();
    private final List<Volume> pads = new ArrayList<>();
    private final List<Blowing> winds = new ArrayList<>();
    final Map<Integer, PushedBox> boxes = new HashMap<>();
    /** What is heard when each box moves: the block that it is made of. */
    private final Map<Integer, String> made = new HashMap<>();
    private final Map<Integer, Known> known = new HashMap<>();
    private final Random random = new Random(5);
    private final Vector3f blown = new Vector3f();
    private List<Volume> blocks = List.of();
    private LiquidSheet expected;
    private float bubbling = 2, blowing = 1;
    /** From 0 to 1, how much the camera sees through water and through lava. */
    float sunk, burning;

    /** It looks at all the blocks of the level, so not while drawing. */
    Waters(Scene level, Ground ground) {
        parts = MovingPart.of(level, null);
        volumes = new LevelVolumes(level, world, parts);
        for (LevelVolumes.One one : volumes.all) {
            if (one.volume.kind.liquid()) liquids.add(one.volume);
            if (one.volume.kind == Volume.Kind.PAD) pads.add(one.volume);
            if (one.zone instanceof Push push && push.sprite != null && ParticleSheet.NAMES.contains(push.sprite)) winds.add(new Blowing(one.volume, new Particles.Kind(push.sprite, 0xFFD8E4EC, Palette.WHITE, 0.5f)));
        }
        for (BlockGrid grid : level.all(BlockGrid.class)) for (Volume volume : GridSolids.volumes(grid)) if (volume.kind.liquid()) world.add(volume);
        for (PushedBox box : PushedBox.of(level, null)) {
            boxes.put(box.id, box);
            made.put(box.id, material(box.box.entity(), level, ground));
        }
    }

    private static String material(Entity entity, Scene level, Ground ground) {
        for (Entity each : level.entities()) {
            for (Entity e = each; e != null; e = e.parent()) {
                if (e != entity) continue;
                String block = ground.of(each, id -> true);
                if (block != null) return block;
            }
        }
        return Ground.USUAL;
    }

    /** The liquid that a point is in, or null. */
    Volume.Kind in(float x, float y, float z) {
        Volume liquid = world.volumes().isEmpty() ? null : world.liquid(x, y, z);
        return liquid == null ? null : liquid.kind;
    }

    /** {@code eye} is where the camera is, and {@code me} the hero that it follows, or null. */
    void update(Map<Integer, EntityState> states, EntityState me, Camera camera, Particles particles, Foley foley, float seconds) {
        for (int i = 0; i < parts.size(); i++) {
            EntityState state = states.get(parts.get(i).id);
            if (state != null) parts.get(i).copy(state);
        }
        if (!volumes.all.isEmpty()) {
            for (LevelVolumes.One one : volumes.all) {
                EntityState state = states.get(one.id);
                if (state != null) volumes.copy(state);
            }
            volumes.follow();
        }
        if (!boxes.isEmpty()) slide(states, camera.target, particles, foley);
        if (world.volumes().isEmpty()) return;
        for (EntityState state : states.values()) if (floats(state) && near(state.x(), state.z(), camera.target, NEAR)) wet(state, particles, foley, seconds);
        // A box is known twice, for its floor with the other sign.
        if (known.size() > 2 * boxes.size() + 64) known.keySet().removeIf(id -> !states.containsKey(Math.abs(id)));
        for (int i = 0; i < winds.size(); i++) blow(winds.get(i), camera.target, particles, seconds);
        ambient(camera.target, particles, foley, seconds);
        Volume.Kind seen = me == null ? null : in(me.x(), me.y() + EYES, me.z());
        if (seen == null) {
            Vector3f eye = camera.position();
            seen = in(eye.x, eye.y, eye.z);
        }
        float step = seconds * 3;
        sunk = Math.clamp(sunk + (seen == Volume.Kind.WATER ? step : -step), 0, 1);
        burning = Math.clamp(burning + (seen == Volume.Kind.LAVA ? step : -step), 0, 1);
    }

    private static boolean near(float x, float z, Vector3f from, float reach) {
        return Math.abs(x - from.x) < reach && Math.abs(z - from.z) < reach;
    }

    /** Whether it has a body that may fall into the water. */
    private static boolean floats(EntityState state) {
        String type = state.type();
        return type.startsWith(Look.HERO) || type.startsWith(Look.THROWN) || type.startsWith(Look.DROP) || type.equals(PushedBox.TYPE) || state.health() > 0 && DepthsBot.enemy(state);
    }

    private void wet(EntityState state, Particles particles, Foley foley, float seconds) {
        Known was = known.computeIfAbsent(state.id(), id -> new Known());
        boolean hero = state.type().startsWith(Look.HERO), small = state.type().startsWith(Look.THROWN) || state.type().startsWith(Look.DROP);
        Volume liquid = world.liquid(state.x(), state.y() + (small ? 0.1f : 0.3f), state.z());
        Volume.Kind in = liquid == null ? null : liquid.kind;
        if (was.here && in != was.in && in != null && was.in == null) {
            float surface = Math.min(liquid.box.maxY(), state.y() + 1), fell = Math.max(0, was.y - state.y()) / Math.max(0.001f, seconds);
            if (in == Volume.Kind.WATER) {
                float strong = Math.clamp(fell / 8, 0.25f, 1);
                particles.burst(state.x(), surface + 0.1f, state.z(), Math.round((small ? 6 : 22) * strong), 3.5f * strong + 0.5f, 0.12f, 0.6f, 9, SPLASH);
                particles.stream(state.x(), surface - 0.5f, state.z(), Math.round((small ? 3 : 10) * strong), 0.5f, 0.5f, 0.09f, 0.7f, 0.5f, BUBBLE);
                foley.at(fell > 7 && !small ? "plunge" : "splash in", strong * (small ? 0.5f : 1), small ? 1.4f : 1, state.x(), state.z());
            } else {
                particles.burst(state.x(), surface + 0.1f, state.z(), small ? 3 : 10, 2.5f, 0.12f, 0.9f, 6, LAVA);
                foley.at("sizzle", small ? 0.6f : 1, 1, state.x(), state.z());
            }
        }
        if (in == Volume.Kind.WATER && !small) {
            float moved = (float) Math.hypot(state.x() - was.x, state.z() - was.z);
            if (was.here && moved < 2 && !state.type().equals(PushedBox.TYPE)) was.gone += moved;
            // Whoever has the water at the waist swims.
            if (was.gone > STROKE && in(state.x(), state.y() + WAIST, state.z()) != null) {
                was.gone = 0;
                foley.at("swim", 1, 1, state.x(), state.z());
                particles.burst(state.x(), Math.min(liquid.box.maxY(), state.y() + 1.6f), state.z(), 4, 1.2f, 0.09f, 0.4f, 6, SPLASH);
            }
            if (hero && (was.breath -= seconds) <= 0 && in(state.x(), state.y() + EYES, state.z()) == Volume.Kind.WATER) {
                was.breath = 0.35f + random.nextFloat() * 0.5f;
                particles.stream(state.x(), state.y() + EYES, state.z(), 2, 0.2f, 1.1f, 0.09f, 0.9f, 0.4f, BUBBLE);
            }
        }
        Volume pad = null;
        for (int i = 0; i < pads.size(); i++) {
            Volume v = pads.get(i);
            float side = small ? 0.15f : 0.4f;
            if (v.enabled && v.box.overlaps(state.x() - side, state.y() - 0.1f, state.z() - side, state.x() + side, state.y() + 1, state.z() + side)) pad = v;
        }
        if (pad != null && was.pad != pad && was.here) {
            foley.at("pad", small ? 0.5f : 1, 1, state.x(), state.z());
            particles.burst(state.x(), pad.box.minY() + 0.15f, state.z(), 10, 2.5f, 0.16f, 0.5f, 1, Palette.POOF);
        }
        was.pad = pad;
        was.in = in;
        was.here = true;
        was.x = state.x();
        was.y = state.y();
        was.z = state.z();
    }

    /** The boxes that move are heard on their floor, and when they land. */
    private void slide(Map<Integer, EntityState> states, Vector3f ear, Particles particles, Foley foley) {
        for (PushedBox box : boxes.values()) {
            EntityState state = states.get(box.id);
            if (state == null) continue;
            Known was = known.computeIfAbsent(-box.id, id -> new Known());
            float moved = (float) Math.hypot(state.x() - was.x, state.z() - was.z);
            boolean falls = state.verticalSpeed() < -2;
            if (was.here && near(state.x(), state.z(), ear, NEAR)) {
                if (moved < 2 && Math.abs(state.verticalSpeed()) < 0.5f && in(state.x(), state.y() + 0.1f, state.z()) == null) was.gone += moved;
                if (was.gone > SCRAPE) {
                    was.gone = 0;
                    foley.at("step/" + made.get(box.id), 1, 0.7f, state.x(), state.z());
                    particles.burst(state.x(), state.y() + 0.1f, state.z(), 3, 0.8f, 0.12f, 0.4f, 1, Palette.POOF);
                }
                if (was.falls && !falls && in(state.x(), state.y() + 0.1f, state.z()) == null) {
                    foley.at("land/" + made.get(box.id), 1, 0.7f, state.x(), state.z());
                    particles.burst(state.x(), state.y() + 0.1f, state.z(), 10, 2, 0.18f, 0.6f, 1, Palette.POOF);
                }
            }
            was.falls = falls;
            was.here = true;
            was.x = state.x();
            was.y = state.y();
            was.z = state.z();
        }
    }

    /** What a wind takes along, and what comes out of a pad. */
    private void blow(Blowing wind, Vector3f target, Particles particles, float seconds) {
        Volume v = wind.volume;
        Box box = v.box;
        float x0 = Math.max(box.minX(), target.x - NEAR), x1 = Math.min(box.maxX(), target.x + NEAR), z0 = Math.max(box.minZ(), target.z - NEAR), z1 = Math.min(box.maxZ(), target.z + NEAR);
        float strength = v.push.length();
        if (!v.enabled || strength < 0.05f || !(x1 > x0) || !(z1 > z0)) return;
        boolean pad = v.kind == Volume.Kind.PAD;
        float room = pad ? (x1 - x0) * (z1 - z0) : (x1 - x0) * (z1 - z0) * Math.min(8, box.maxY() - box.minY());
        wind.due = Math.min(6, wind.due + seconds * Math.clamp(pad ? 3 + room * 2 : room * 0.6f, 6, 60));
        while (wind.due >= 1) {
            wind.due--;
            float high = pad ? box.minY() + 0.1f : box.minY() + random.nextFloat() * Math.min(8, box.maxY() - box.minY());
            // As fast as it pushes, but nobody would see it go at more than this. A pad throws them a little way.
            blown.set(v.push).mul(Math.min(strength, pad ? 5 : 12) / strength);
            float life = pad ? 0.5f : Math.clamp(3 / Math.min(12, strength), 0.35f, 1.4f);
            particles.blown(x0 + random.nextFloat() * (x1 - x0), high, z0 + random.nextFloat() * (z1 - z0), blown, pad ? 0.12f : 0.16f, life, wind.kind);
        }
    }

    /** The water and the lava that are near are heard now and then, and lava throws sparks. */
    private void ambient(Vector3f ear, Particles particles, Foley foley, float seconds) {
        if ((bubbling -= seconds) <= 0) {
            bubbling = 1.5f + random.nextFloat() * 2.5f;
            Volume nearest = null;
            float least = HEARD;
            for (int i = 0; i < world.volumes().size(); i++) {
                Volume v = world.volumes().get(i);
                float away = v.enabled && v.kind.liquid() ? away(v.box, ear) : HEARD;
                if (away >= least) continue;
                least = away;
                nearest = v;
            }
            if (nearest != null) {
                float x = Math.clamp(ear.x, nearest.box.minX(), nearest.box.maxX()), z = Math.clamp(ear.z, nearest.box.minZ(), nearest.box.maxZ());
                boolean lava = nearest.kind == Volume.Kind.LAVA;
                if (lava || nearest.push.length() > 0.1f) foley.at(lava ? "lava" : "stream", 1 - least / HEARD, 1, x, z);
                if (lava) particles.burst(x + random.nextFloat() - 0.5f, nearest.box.maxY(), z + random.nextFloat() - 0.5f, 2, 2.5f, 0.12f, 1, 6, LAVA);
            }
        }
        if ((blowing -= seconds) > 0) return;
        blowing = 2 + random.nextFloat() * 2;
        for (int i = 0; i < winds.size(); i++) {
            Volume v = winds.get(i).volume;
            float away = v.enabled && v.kind == Volume.Kind.WIND ? away(v.box, ear) : HEARD;
            if (away >= HEARD) continue;
            foley.at("wind", 1 - away / HEARD, 1, v.box.centerX(), v.box.centerZ());
            return;
        }
    }

    private static float away(Box box, Vector3f from) {
        return from.distance(Math.clamp(from.x, box.minX(), box.maxX()), Math.clamp(from.y, box.minY(), box.maxY()), Math.clamp(from.z, box.minZ(), box.maxZ()));
    }

    /** {@code made} are those of the blocks near the camera. */
    void draw(RenderQueue queue, LiquidSheet sheet, List<Volume> made, Camera camera, float time, float reach) {
        if (sheet == null || !any()) return;
        if (expected != sheet) {
            expected = sheet;
            queue.expectLiquid(sheet.texture);
        }
        if (liquids.isEmpty() && made.isEmpty()) return;
        if (blocks != made || all.isEmpty()) {
            blocks = made;
            all.clear();
            all.addAll(liquids);
            all.addAll(made);
        }
        sheet.draw(queue, all, camera, time, reach);
    }

    /** Whether the level has something for {@link #draw}. */
    boolean any() {
        return !world.volumes().isEmpty();
    }
}
