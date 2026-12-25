package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.scene.Later;

/** Hurts the players inside. If it is on something that moves, it moves too. */
public final class Hazard extends Zone {
    public float damage = 15;
    /** Seconds between two wounds to the same player. */
    public float every = 1;
    /** Whether it is fire or lava, for games where somebody may stand it. */
    public boolean burns;
    /** The team that it is for, from 1, in a game that has them, or 0 for everybody. */
    @Later public int team;

    @Override
    public int forTeam() {
        return team;
    }
}
