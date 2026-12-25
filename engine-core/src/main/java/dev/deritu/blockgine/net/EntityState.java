package dev.deritu.blockgine.net;

/** What clients know about an entity. {@code type} names the visual, so geometry never travels with the state. */
public record EntityState(int id, String type, float x, float y, float z, float yaw, float verticalSpeed,
                          String animation, int animationStart, float health) {}
