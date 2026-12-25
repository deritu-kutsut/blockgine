package dev.deritu.crystaldepths;

import dev.deritu.blockgine.scene.Component;

/** Where the players of a team begin and come back after a fall, looking where it looks. With several, each one comes back to the one that is the farthest from their rivals. */
public final class TeamPlace extends Component {
    static final int MOST = 32;

    /** Which one of the teams of the {@link Goal}, from 1. */
    public int team = 1;
}
