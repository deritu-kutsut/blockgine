package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.scene.Entity;
import java.util.List;
import java.util.Map;

/** A solid box that players push by walking against it, with all that hangs from its entity, which is at the centre of its base. It never turns. */
public final class Pushable extends dev.deritu.blockgine.scene.Component implements SignalUser {
    /** Its width is also its depth. */
    public float width = 1, height = 1;
    /** Metres per second at which it lets itself be pushed. */
    public float speed = 2.5f;
    /** Goes to the ground of the water instead of floating. */
    public boolean sinks;
    /** The signal that puts it back where it was at the beginning. */
    public String reset = "";
    /** Sent when it has been put back. */
    public String then = "";

    /** The entity that goes with a box when somebody pushes it, itself included, or null. */
    public static Entity carrier(Entity entity) {
        for (Entity e = entity; e != null; e = e.parent()) if (e.get(Pushable.class) != null) return e;
        return null;
    }

    @Override
    public List<String> sends() {
        return SignalUser.names(then);
    }

    @Override
    public List<String> hears() {
        return SignalUser.names(reset);
    }

    @Override
    public void rename(Map<String, String> names) {
        reset = SignalUser.renamed(reset, names);
        then = SignalUser.renamed(then, names);
    }
}
