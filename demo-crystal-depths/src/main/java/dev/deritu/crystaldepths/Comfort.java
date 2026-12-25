package dev.deritu.crystaldepths;

import dev.deritu.blockgine.minecraft.Mobs;
import java.util.Set;

/** What the player chose so that the game is good to hear, to see and to play. It is kept with the other options, and read with checks. */
final class Comfort implements Cloneable {
    /** What sounds of the match mobs and villagers make with their mouths, whatever Minecraft calls them. Those of each mob have a dot in the name. */
    private static final Set<String> VOICES = Set.of("no", "sell", "trade", "trade open", "sonic_warning", "beam_warning", "charge_warning", "charge", "crash", "fangs_warning", "fangs_call", "volley_warning",
            "breath_warning", "breath_call", "darkness_warning", "summon");
    private static final String ENTITY = "minecraft:entity.";
    static final int STEP = 5, OFF = 0, LESS = 1, FULL = 2, LARGEST = 2;

    /** In hundredths. Null is an old file, which only knows quarters: see {@link #checked}. */
    Integer general;
    int music = 100, effects = 100, voices = 100, windows = 100;
    int shake = FULL, flashes = FULL;
    /** Whether plants stay as they are in the wind. */
    boolean still;
    /** How many steps larger the texts of a match are. */
    int texts;
    /** Edges of black and white around danger and a ring under each enemy, and colours that do not need red and green to be told apart. */
    boolean contrast, safe;
    /** Whether each press is one attack, instead of one after another while it is held. */
    boolean once;
    /** What a press starts and the next one ends, instead of being held. */
    boolean attackStays, helpStays, listStays;

    /** {@code quarters} is the volume of an old file. */
    Comfort checked(int quarters) {
        general = percent(general == null ? quarters * 25 : general);
        music = percent(music);
        effects = percent(effects);
        voices = percent(voices);
        windows = percent(windows);
        shake = Math.clamp(shake, OFF, FULL);
        flashes = Math.clamp(flashes, OFF, FULL);
        texts = Math.clamp(texts, 0, LARGEST);
        return this;
    }

    private static int percent(int value) {
        return Math.clamp(value, 0, 100);
    }

    Comfort copy() {
        try {
            return (Comfort) clone();
        } catch (CloneNotSupportedException e) {
            throw new AssertionError(e);
        }
    }

    static float part(int choice) {
        return choice / (float) FULL;
    }

    static boolean voice(String sound) {
        if (sound.startsWith(ENTITY)) {
            int end = sound.indexOf('.', ENTITY.length());
            return end > 0 && !sound.startsWith("player.", ENTITY.length()) && Mobs.names().contains(sound.substring(ENTITY.length(), end));
        }
        return VOICES.contains(sound) || sound.indexOf('.') > 0 && sound.indexOf(':') < 0;
    }

    /** How loud a sound of a match is, from 0 to 1. The sliders of Minecraft go after it, so they are always the most. */
    float loud(String sound) {
        return general / 100f * (voice(sound) ? voices : effects) / 100f;
    }

    float musicLoud() {
        return general / 100f * music / 100f;
    }

    float windowsLoud() {
        return general / 100f * windows / 100f;
    }
}
