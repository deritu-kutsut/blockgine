package dev.deritu.blockgine.animation;

import dev.deritu.blockgine.asset.ModelData;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.joml.Matrix4f;

/** State machine with cross-fades. A state that does not loop holds its last frame until something moves it on. */
public final class Animator {
    private record State(AnimationClip clip, boolean loop, float speed) {}

    /** {@code exitTime} is the share of the clip that must have played, from 0 to 1. */
    private record Transition(String from, String to, float fade, float exitTime, BooleanSupplier when) {}

    private record Marker(String state, float time, String name) {}

    private final Map<String, State> states = new HashMap<>();
    private final List<Transition> transitions = new ArrayList<>();
    private final List<Marker> markers = new ArrayList<>();
    private final Pose pose, from;
    private Consumer<String> listener = name -> {};
    private String current;
    private float time, fade, fadeLength;

    public Animator(ModelData model) {
        pose = new Pose(model);
        from = new Pose(model);
    }

    public Animator state(String name, AnimationClip clip, boolean loop, float speed) {
        if (clip == null) throw new IllegalArgumentException("State " + name + " has no clip");
        states.put(name, new State(clip, loop, speed));
        if (current == null) current = name;
        return this;
    }

    public Animator transition(String fromState, String to, float fadeSeconds, float exitTime, BooleanSupplier when) {
        transitions.add(new Transition(fromState, to, fadeSeconds, exitTime, when));
        return this;
    }

    /** Calls the listener when the state passes that second, once per loop. */
    public Animator marker(String state, float second, String name) {
        markers.add(new Marker(state, second, name));
        return this;
    }

    public void onMarker(Consumer<String> newListener) {
        listener = newListener;
    }

    public boolean has(String name) {
        return states.containsKey(name);
    }

    public String current() {
        return current;
    }

    public boolean finished() {
        State state = states.get(current);
        return !state.loop && time >= state.clip.duration();
    }

    /** Changes state. Asking for the current one does nothing unless {@code restart} is set. */
    public void play(String name, float fadeSeconds, boolean restart) {
        if (!states.containsKey(name)) throw new IllegalArgumentException("Unknown animation state " + name);
        if (name.equals(current) && !restart) return;
        from.copyFrom(pose);
        current = name;
        time = 0;
        fade = 0;
        fadeLength = fadeSeconds;
    }

    public void update(float seconds) {
        State state = states.get(current);
        if (state == null) return;
        float before = time, length = state.clip.duration();
        time += seconds * state.speed;
        for (Marker marker : markers) {
            if (marker.state.equals(current) && before <= marker.time && time > marker.time) listener.accept(marker.name);
        }
        for (Transition transition : transitions) {
            if (transition.from.equals(current) && time >= transition.exitTime * length && transition.when.getAsBoolean()) {
                play(transition.to, transition.fade, false);
                state = states.get(current);
                length = state.clip.duration();
                break;
            }
        }
        if (state.loop && length > 0) time %= length;
        else time = Math.min(time, length);
        fade += seconds;
        pose.reset();
        pose.sample(state.clip, time);
        if (fade < fadeLength) pose.blend(from, 1 - fade / fadeLength);
    }

    public Matrix4f[] world() {
        return pose.world();
    }

    public float[][] shapes() {
        return pose.shapes();
    }
}
