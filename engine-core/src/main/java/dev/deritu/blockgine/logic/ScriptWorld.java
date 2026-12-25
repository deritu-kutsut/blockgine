package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.script.ScriptException;
import dev.deritu.blockgine.script.Thing;
import java.util.List;
import org.joml.Vector3f;

/**
 * What a game lets the scripts of a level do and know. Numbers and places come checked, but names are as somebody wrote them: for one
 * that does not exist there is {@link ScriptException#of}, which stops the script and says it. What a game does not have stays as it is here.
 */
public interface ScriptWorld {
    /** Those who play now, also the fallen ones who come back. */
    List<Thing> players();

    /** Those who are alive. */
    default List<Thing> enemies() {
        return List.of();
    }

    /** Null when it is gone or fallen. */
    Body body(Thing thing);

    /** 0 when it is gone or fallen. */
    float health(Thing thing);

    /** The enemy that an entity of the level is or has made, alive or not, or null. */
    default Thing enemy(Entity entity) {
        return null;
    }

    /** False when there is nobody to do it to. */
    boolean hurt(Thing thing, float amount);

    boolean heal(Thing thing, float amount);

    /** {@code like}: the entity of the level with that name, or null. Returns null when nobody fits there. */
    default Thing spawn(String kind, Entity like, Vector3f at) {
        throw unable();
    }

    /** Puts something on the floor. False when no more of it can be there. */
    default boolean drop(String what, int count, Vector3f at) {
        throw unable();
    }

    /** Returns how many of them the player could take. */
    default int give(Thing player, String what, int count) {
        throw unable();
    }

    /** Begins a conversation with somebody of the level. False when the player cannot talk now, or there is nothing to say. */
    default boolean talk(Thing player, Entity who) {
        throw unable();
    }

    /** How far a task is: 0 when it did not begin, -1 when it is done, and otherwise the number of its step. */
    default int task(String name) {
        throw unable();
    }

    /** False when it began before. */
    default boolean startTask(String name) {
        throw unable();
    }

    /** Goes on to its next step, or to its end after the last one. False when it was done. */
    default boolean nextTask(String name) {
        throw unable();
    }

    /** Ends it, whatever is left of it. False when it was done. */
    default boolean endTask(String name) {
        throw unable();
    }

    /** Whether a player carries so many of them. */
    default boolean has(Thing player, String what, int count) {
        throw unable();
    }

    /** Takes them away. All of them, or none and false. */
    default boolean take(Thing player, String what, int count) {
        throw unable();
    }

    /** The team of a player, from 1, or 0 for whoever has none. */
    default int team(Thing player) {
        return 0;
    }

    default int points(int team) {
        throw unable();
    }

    /** Gives a team points, or takes them away. */
    default void score(int team, int points) {
        throw unable();
    }

    /** The space of something that is not a {@link Zone}, or null. */
    default Box area(Entity entity) {
        return null;
    }

    void show(String text, float seconds);

    /** {@code at} is null for a sound that everybody hears alike. */
    void sound(String name, Vector3f at);

    void particles(String name, Vector3f at, int count);

    /** The script of an entity stopped. Whoever makes the level has to see it. */
    void failed(Entity entity, ScriptException why);

    private static ScriptException unable() {
        return ScriptException.of("This game cannot do that");
    }
}
