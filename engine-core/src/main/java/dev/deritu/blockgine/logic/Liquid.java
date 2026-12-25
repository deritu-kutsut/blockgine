package dev.deritu.blockgine.logic;

import java.util.List;
import java.util.Map;

/** Water or lava in a box. Players swim in it, and what is light floats. Without {@code on} it is there from the start. */
public final class Liquid extends Zone implements SignalUser {
    public String on = "", off = "";
    public boolean lava;
    /** Metres per second that it takes along what is in it. */
    public float currentX, currentY, currentZ;
    /** What lava takes each half second from who is in it, and what water does too if it is more than 0. */
    public Float damage;

    /** {@link #damage}, or what is usual. */
    public float harm() {
        return damage == null ? lava ? 15 : 0 : damage;
    }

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
