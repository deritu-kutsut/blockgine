package dev.deritu.blockgine.logic;

import java.util.List;
import java.util.Map;

/** Pushes whoever is inside: as a wind that takes them along, or, with {@code pad}, by throwing them once when they touch it. Without {@code on} it works from the start. */
public final class Push extends Zone implements SignalUser {
    public String on = "", off = "";
    /** Metres per second. They turn with the entity if the zone does. */
    public float pushX, pushY, pushZ;
    public boolean pad;
    /** The particle of Minecraft that shows it, or nothing. */
    public String sprite = "cloud";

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
