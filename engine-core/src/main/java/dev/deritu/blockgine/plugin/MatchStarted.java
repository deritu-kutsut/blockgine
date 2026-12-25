package dev.deritu.blockgine.plugin;

/**
 * This player entered a match and the level is on screen. What happens in it arrives as
 * {@link dev.deritu.blockgine.net.GameEvent}s, always after this one, and {@link MatchEnded} closes it.
 *
 * @param level the name of the level, or empty for the dungeon of the game and in the match of another computer.
 *              In the game of a plugin, the id of the game: {@code <plugin id>:<name>}
 * @param joined true when the match runs on another computer
 */
public record MatchStarted(String level, boolean joined) {}
