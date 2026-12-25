package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.scene.Component;
import java.util.List;
import java.util.Map;

/** Moves its entity, and everything that hangs from it, to another place. What hangs may have its own mover: both movements add up. Players on top travel along. */
public final class Mover extends Component implements SignalUser {
    /** The signal that starts it. Without one it starts by itself. */
    public String on = "";
    /** The signal that sends it back. */
    public String off = "";
    /** Sent on arrival. */
    public String then = "";
    public float moveX, moveY, moveZ;
    /** Degrees around its own axis. Solid boxes turn too if they follow it. */
    public float turn;
    public float seconds = 1;
    /** Back and forth until {@code off}. */
    public boolean loop;
    /** Its solid boxes only count while it is at home, as with a door that swings open. */
    public boolean passable;

    @Override
    public List<String> sends() {
        return SignalUser.names(then);
    }

    @Override
    public List<String> hears() {
        return SignalUser.names(on, off);
    }

    @Override
    public void rename(Map<String, String> names) {
        on = SignalUser.renamed(on, names);
        off = SignalUser.renamed(off, names);
        then = SignalUser.renamed(then, names);
    }
}
