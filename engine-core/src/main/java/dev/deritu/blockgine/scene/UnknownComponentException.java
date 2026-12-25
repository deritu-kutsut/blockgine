package dev.deritu.blockgine.scene;

/** The scene is fine, but it has a component that nobody registered, most likely of a plugin that is not on. */
public final class UnknownComponentException extends IllegalArgumentException {
    private static final int MAX = 100;

    /** The names of plugin components have the id of the plugin before a colon. */
    UnknownComponentException(String type) {
        super((type.contains(":") ? "It needs a plugin that is not on, for the component " : "Unknown component type ") + (type.length() > MAX ? type.substring(0, MAX) : type));
    }
}
