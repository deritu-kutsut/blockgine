package dev.deritu.blockgine.plugin;

/**
 * The match is over: exactly one for each {@link MatchStarted}. A victory sends it at once, although the player may stay
 * and look around. Leaving, losing the connection or an error sends it with {@code won} false.
 */
public record MatchEnded(boolean won) {}
