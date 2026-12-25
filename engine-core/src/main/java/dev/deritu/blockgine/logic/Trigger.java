package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.scene.Later;
import java.util.List;
import java.util.Map;

/** Sends a signal when a player goes into the zone or, with {@code use}, when they press the key inside it. */
public final class Trigger extends Zone implements SignalUser {
    public String signal = "";
    /** Sent when the last player goes out. */
    public String leave = "";
    public boolean use, repeat;
    /** Seconds until the signal goes out. */
    public float delay;
    /** The team that it is for, from 1, in a game that has them, or 0 for everybody. */
    @Later public int team;

    @Override
    public int forTeam() {
        return team;
    }

    @Override
    public List<String> sends() {
        return SignalUser.names(signal, leave);
    }

    @Override
    public void rename(Map<String, String> names) {
        signal = SignalUser.renamed(signal, names);
        leave = SignalUser.renamed(leave, names);
    }
}
