package dev.deritu.blockgine.core;

import java.util.List;

/** A part of the engine with its own life cycle. Modules start after the ones they depend on and stop before them. */
public interface EngineModule {
    String id();

    default List<String> dependsOn() {
        return List.of();
    }

    default void start(Engine engine) {}

    default void update(float seconds) {}

    default void stop() {}
}
