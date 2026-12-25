package dev.deritu.crystaldepths;

import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.script.ScriptException;
import java.util.Arrays;
import java.util.regex.Pattern;
import org.joml.Vector3f;

/**
 * What the scripts of a level show to the players, as events of the match: the word below, and after a line the text or the name.
 * A client checks all of it, because the server may be of anybody.
 */
final class ScriptNews {
    static final String SHOW = "script show", SOUND = "script sound", PARTICLES = "script particles", MISTAKE = "script mistake";
    /** The longest text on the screen, as those of a message. */
    static final int LETTERS = 200;
    private static final Pattern SOUNDS = Pattern.compile("([a-z0-9_.-]{1,60}:)?[a-z0-9_./-]{1,100}");

    private ScriptNews() {}

    static GameEvent show(String text, float seconds) {
        return new GameEvent(SHOW + "\n" + clean(text), 0, 0, 0, 0, seconds);
    }

    /** The full name of a sound, or null when it cannot be one. */
    static String sound(String name) {
        return !SOUNDS.matcher(name).matches() ? null : name.indexOf(':') < 0 ? "minecraft:" + name : name;
    }

    /** {@code at} is null when everybody hears it alike. */
    static GameEvent sound(String name, Vector3f at) {
        return at == null ? new GameEvent(SOUND + "\n" + name, 0, 0, 0, 0, 0) : new GameEvent(SOUND + "\n" + name, 0, at.x, at.y, at.z, 1);
    }

    static GameEvent particles(String name, Vector3f at, int count) {
        return new GameEvent(PARTICLES + "\n" + name, 0, at.x, at.y, at.z, count);
    }

    static GameEvent mistake(Entity entity, ScriptException why) {
        StringBuilder text = new StringBuilder(MISTAKE).append('\n').append(why.line).append('\n').append(why.text);
        for (Object value : why.values) text.append('\n').append(clean(String.valueOf(value)));
        return new GameEvent(text.toString(), entity.id(), 0, 0, 0, 0);
    }

    /** What comes after the word, or null when it is another event. */
    static String of(String word, GameEvent event) {
        return event.name().startsWith(word + "\n") ? event.name().substring(word.length() + 1) : null;
    }

    /** The mistake that an event tells of, or null. */
    static ScriptException mistake(GameEvent event) {
        String text = of(MISTAKE, event);
        if (text == null) return null;
        String[] parts = text.split("\n", 8);
        if (parts.length < 2 || !parts[0].matches("\\d{1,6}")) return null;
        return new ScriptException(Integer.parseInt(parts[0]), clean(parts[1]), Arrays.stream(parts, 2, parts.length).map(ScriptNews::clean).toArray());
    }

    /** In one line, and no longer than what fits on the screen. */
    static String clean(String text) {
        String line = text.replaceAll("[\\p{Cntrl}\u00A7]+", " ").strip();
        return line.length() > LETTERS ? line.substring(0, LETTERS) : line;
    }
}
