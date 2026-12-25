package dev.deritu.blockgine.plugin;

/**
 * What a plugin may ask of the engine. The person running it accepts each one. {@link #FULL_ACCESS} is another kind of thing: with it the plugin is not
 * contained, and can do whatever a program can.
 */
public enum Permission { IMPORTERS, EVENTS, READ_ASSETS, COMPONENTS, GAMES, FULL_ACCESS }
