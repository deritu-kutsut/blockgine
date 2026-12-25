package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.render.Particles;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.BiFunction;
import org.joml.Vector3f;

/** Shows and plays the effects of a level on one computer. The server only says which signals arrived. */
public final class LevelEffects {
    public static final String TYPE = "effect";
    static final int FIRST_ID = 1500, MAX = 500;
    /** Further than this from the camera nothing comes out. */
    private static final float SIGHT = 34;

    private static final class Running {
        final int id;
        final Effect effect;
        final boolean waits;
        /** Where it is before anything moves it. */
        final Vector3f home;
        boolean known;
        int heard;
        float wait;

        Running(int id, Effect effect) {
            this.id = id;
            this.effect = effect;
            waits = !effect.hears().isEmpty();
            home = position(effect);
        }
    }

    private final List<Running> all = new ArrayList<>();
    private final Random random = new Random(5);

    public LevelEffects(Scene scene) {
        int id = FIRST_ID;
        for (Effect effect : of(scene)) all.add(new Running(id++, effect));
    }

    /** The effects of a scene, in the same order on every computer. */
    static List<Effect> of(Scene scene) {
        List<Effect> effects = new ArrayList<>(scene.all(ParticleEmitter.class));
        effects.addAll(scene.all(SoundEmitter.class));
        if (effects.size() > MAX) throw new IllegalArgumentException("More than " + MAX + " effects");
        return effects;
    }

    /** {@code states} comes from the server. {@code place} moves a point of an entity to where the entity is now. */
    public void update(float seconds, Map<Integer, EntityState> states, Vector3f ear, Particles particles, AudioOutput audio, BiFunction<Entity, Vector3f, Vector3f> place) {
        for (Running r : all) {
            EntityState state = states.get(r.id);
            boolean waits = r.waits;
            if (waits && state == null) continue;
            boolean on = !waits || state.animation().equals("on");
            int heard = waits ? state.animationStart() : 1;
            boolean fresh = on && heard > 0 && (!r.known || heard != r.heard);
            r.known = true;
            r.heard = heard;
            if (!on) continue;
            Vector3f at = place.apply(r.effect.entity(), new Vector3f(r.home));
            float away = at.distance(ear);
            if (r.effect instanceof ParticleEmitter emitter) {
                if (away < SIGHT) emit(emitter, at, seconds, fresh && waits, particles);
            } else if (r.effect instanceof SoundEmitter sound) {
                r.wait = fresh ? 0 : r.wait - seconds;
                if (!fresh && (sound.every <= 0 || r.wait > 0)) continue;
                r.wait = Math.max(0.1f, sound.every);
                float loud = Math.clamp(sound.volume, 0, 4) * (1 - away / Math.max(0.1f, sound.radius));
                if (loud > 0) audio.play(sound.sound, loud, Math.clamp(sound.pitch, 0.5f, 2), AudioOutput.side(at.x - ear.x, at.z - ear.z, turned));
            }
        }
    }

    /** How much the camera has turned, for the side where the sounds are heard. */
    public float turned;

    /** Every emitter as if it were on, for an editor. */
    public void preview(float seconds, Vector3f eye, Particles particles) {
        for (Running r : all) {
            Vector3f at = position(r.effect);
            if (r.effect instanceof ParticleEmitter emitter && at.distance(eye) < SIGHT) emit(emitter, at, seconds, false, particles);
        }
    }

    private static Vector3f position(Effect effect) {
        return effect.entity().worldMatrix().transformPosition(new Vector3f(effect.offsetX, effect.offsetY, effect.offsetZ));
    }

    private void emit(ParticleEmitter e, Vector3f at, float seconds, boolean burst, Particles particles) {
        int count = (int) (Math.clamp(e.rate, 0, 200) * seconds + random.nextFloat()) + (burst ? (int) Math.clamp(e.burst, 0, 200) : 0);
        int color = 0xFF000000 | channel(e.red) << 16 | channel(e.green) << 8 | channel(e.blue);
        particles.stream(at.x, at.y, at.z, count, Math.clamp(e.spread, 0, 20), Math.clamp(e.speed, 0, 30), Math.clamp(e.size, 0, 1), Math.clamp(e.life, 0, 10), Math.clamp(e.rise, -30, 30),
                new Particles.Kind(e.sprite == null ? "" : e.sprite.strip(), color, color, 1));
    }

    private static int channel(float value) {
        return Math.round(Math.clamp(value, 0, 1) * 255);
    }
}
