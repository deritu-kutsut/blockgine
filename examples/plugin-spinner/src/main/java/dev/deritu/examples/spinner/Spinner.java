package dev.deritu.examples.spinner;

import dev.deritu.blockgine.logic.ServerComponent;
import dev.deritu.blockgine.logic.SignalUser;
import dev.deritu.blockgine.scene.Component;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;

/** Sends two signals in turns, after a wait that nobody can guess. The public fields are the ones of the editor. */
public final class Spinner extends Component implements ServerComponent, SignalUser {
    public String turn = "", back = "";
    /** Seconds. */
    public float shortest = 1, longest = 4;

    // Transient fields are not saved with the scene.
    private final transient Random random = new Random();
    private transient float wait = 1;
    private transient boolean turned;

    @Override
    public void tick(float seconds, Consumer<String> send) {
        if ((wait -= seconds) > 0) return;
        turned = !turned;
        send.accept(turned ? turn : back);
        wait = Math.max(0.1f, shortest + random.nextFloat() * Math.max(0, longest - shortest));
    }

    @Override
    public List<String> sends() {
        return SignalUser.names(turn, back);
    }

    @Override
    public void rename(Map<String, String> names) {
        turn = SignalUser.renamed(turn, names);
        back = SignalUser.renamed(back, names);
    }
}
