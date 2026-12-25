package dev.deritu.blockgine.logic;

import java.util.function.Consumer;

/**
 * A component that acts in the match. Only the server calls it, on its own copy of the scene, so nobody else sees what it
 * changes in there: it moves, lights and sounds things by sending signals to the components of the engine. One that throws
 * is reported and stays still until the next match.
 */
public interface ServerComponent {
    /** Runs in each tick once the first player is in. {@code send} takes the name of a signal, or several with commas. */
    void tick(float seconds, Consumer<String> send);

    /** A signal went out, in small letters. */
    default void hear(String signal) {}

    /**
     * What it has to remember when the level is saved half way, or null for nothing. It is asked every few seconds, and more than
     * {@link LevelLogic#MAX_SAVED} letters are not kept.
     */
    default String save() {
        return null;
    }

    /** What {@link #save} gave, before the first tick of another match in the same level. It comes from a file that anyone may have changed. */
    default void restore(String saved) {}
}
