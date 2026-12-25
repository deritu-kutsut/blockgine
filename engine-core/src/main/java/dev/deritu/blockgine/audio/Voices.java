package dev.deritu.blockgine.audio;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** The sounds that are heard now. It says when there is no room for another, so that a fight is not a noise and nothing piles up. */
public final class Voices<T> {
    private record Voice<T>(String name, T sound) {}

    private final int most;
    private final Predicate<T> heard;
    private final List<Voice<T>> voices = new ArrayList<>();

    /** {@code heard} says whether a sound still goes on. */
    public Voices(int most, Predicate<T> heard) {
        this.most = most;
        this.heard = heard;
    }

    /** {@code alike} is how many with the same name may sound at once. */
    public boolean room(String name, int alike) {
        voices.removeIf(voice -> !heard.test(voice.sound));
        return voices.size() < most && voices.stream().filter(voice -> voice.name.equals(name)).count() < alike;
    }

    public void add(String name, T sound) {
        voices.add(new Voice<>(name, sound));
    }

    public void stop(Consumer<T> stop) {
        voices.forEach(voice -> stop.accept(voice.sound));
        voices.clear();
    }
}
