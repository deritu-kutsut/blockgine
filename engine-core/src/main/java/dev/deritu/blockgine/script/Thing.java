package dev.deritu.blockgine.script;

/** Somebody or something of the level that a script has in a variable. It stays true when a level goes on from a save. */
public record Thing(Kind kind, String key) {
    public enum Kind {
        /** By name. */
        PLAYER,
        /** By a number of the game. */
        ENEMY
    }

    /** A longer name is not from this engine. */
    public static final int MAX_KEY = 64;
}
