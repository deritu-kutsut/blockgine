package dev.deritu.blockgine.net;

/** Something that happened once, for effects and sounds. Losing the visual never changes the game. */
public record GameEvent(String name, int entity, float x, float y, float z, float amount) {}
