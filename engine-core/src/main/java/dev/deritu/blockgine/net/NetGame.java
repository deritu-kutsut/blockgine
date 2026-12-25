package dev.deritu.blockgine.net;

import java.util.List;
import java.util.Map;

/** The rules of a game, run only by the server. */
public interface NetGame {
    /** Same text on both ends or the player is turned away. */
    default String version() {
        // The game of a plugin does not need one: the engine uses the version of the plugin.
        return "";
    }

    int maxPlayers();

    void join(int player, String name);

    /**
     * The same with who it is: a text that stays the same for each player and that no other can have, or empty for whoever plays on the
     * computer of the match. Use it, and not the name, to give back what somebody had in another match.
     */
    default void join(int player, String name, String key) {
        join(player, name);
    }

    void leave(int player);

    /**
     * The connection of a player broke, or nothing is heard from it for a moment. The character stays in the match with nobody at its
     * controls, so the rules should not let it be hurt until this comes again with false, or {@link #leave}.
     */
    default void away(int player, boolean away) {}

    /**
     * How many ticks go by from what happens in the match until this player hears of it and the match hears what they do then. It is never said of whoever
     * plays on the computer of the match. A guest may make it longer than it is, so nothing that they could gain with should follow from it.
     */
    default void delay(int player, int ticks) {}

    /** Whether the others may see what a player marks: an entity of the match, or a place when it is 0. In a game that does not know marks, nobody does. */
    default boolean mark(int player, int entity, float x, float y, float z) {
        return false;
    }

    /** Whether a player hears what another one says only to their team, and sees what that one marks. What this says no to never leaves the server. Without teams everybody does. */
    default boolean together(int from, int to) {
        return true;
    }

    /** One command is one tick of movement. It arrives already sanitized. */
    void input(int player, InputCommand command, float seconds);

    void tick(float seconds);

    List<EntityState> entities();

    /** Numbers only this player sees: health, mana, score... */
    Map<String, Float> stats(int player);

    /** Events since the last call. */
    List<GameEvent> drainEvents();
}
