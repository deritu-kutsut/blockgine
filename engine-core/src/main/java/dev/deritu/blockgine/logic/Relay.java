package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.scene.Component;
import java.util.List;
import java.util.Map;

/** Waits for every signal of {@code on}, in any order, and then sends its own. */
public final class Relay extends Component implements SignalUser {
    public String on = "", signal = "";
    public float delay;

    @Override
    public List<String> sends() {
        return SignalUser.names(signal);
    }

    @Override
    public List<String> hears() {
        return SignalUser.names(on);
    }

    @Override
    public void rename(Map<String, String> names) {
        on = SignalUser.renamed(on, names);
        signal = SignalUser.renamed(signal, names);
    }
}
