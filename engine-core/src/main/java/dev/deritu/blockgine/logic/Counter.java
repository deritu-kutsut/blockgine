package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.scene.Component;
import java.util.List;
import java.util.Map;

/** Counts how often any signal of {@code on} arrives, sends its own at {@code count} and begins again. */
public final class Counter extends Component implements SignalUser {
    public String on = "";
    /** The signal that takes it back to nothing. */
    public String reset = "";
    public String signal = "";
    public int count = 3;

    @Override
    public List<String> sends() {
        return SignalUser.names(signal);
    }

    @Override
    public List<String> hears() {
        return SignalUser.names(on, reset);
    }

    @Override
    public void rename(Map<String, String> names) {
        on = SignalUser.renamed(on, names);
        reset = SignalUser.renamed(reset, names);
        signal = SignalUser.renamed(signal, names);
    }
}
