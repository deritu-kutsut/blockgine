package dev.deritu.blockgine.plugin;

public interface Plugin {
    void enable(PluginContext context);

    default void disable() {}
}
