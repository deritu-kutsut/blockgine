package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.scene.Component;
import java.util.List;
import java.util.Map;

/** Something that is only seen or heard. Without {@code on} it works from the start. */
public abstract class Effect extends Component implements SignalUser {
    /** The signal that starts it, and that repeats what happens once. */
    public String on = "";
    /** The signal that stops it. */
    public String off = "";
    /** From the entity, and it turns with it. */
    public float offsetX, offsetY, offsetZ;

    @Override
    public List<String> hears() {
        return SignalUser.names(on, off);
    }

    @Override
    public void rename(Map<String, String> names) {
        on = SignalUser.renamed(on, names);
        off = SignalUser.renamed(off, names);
    }
}
