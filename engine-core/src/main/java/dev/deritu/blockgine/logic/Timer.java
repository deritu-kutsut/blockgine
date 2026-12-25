package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.scene.Component;
import java.util.List;
import java.util.Map;

/** Sends a signal again and again. Without {@code on} it runs from the start. */
public final class Timer extends Component implements SignalUser {
    /** The signal that starts it, or starts it again. */
    public String on = "";
    /** The signal that stops it. */
    public String off = "";
    public String signal = "";
    /** Seconds until the first time, and between one and the next. */
    public float every = 2;
    /** How many times. With 0 it does not end. */
    public int times;

    @Override
    public List<String> sends() {
        return SignalUser.names(signal);
    }

    @Override
    public List<String> hears() {
        return SignalUser.names(on, off);
    }

    @Override
    public void rename(Map<String, String> names) {
        on = SignalUser.renamed(on, names);
        off = SignalUser.renamed(off, names);
        signal = SignalUser.renamed(signal, names);
    }
}
