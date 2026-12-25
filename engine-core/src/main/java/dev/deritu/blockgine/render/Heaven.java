package dev.deritu.blockgine.render;

import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.logic.Roofs;
import dev.deritu.blockgine.logic.Sky;
import dev.deritu.blockgine.logic.SkyClock;
import dev.deritu.blockgine.logic.Weather;
import dev.deritu.blockgine.net.EntityState;
import org.joml.Vector3f;

/**
 * The sky of a level as one computer shows it: where the sun and the moon are, the light that they give, what falls and how the wind blows.
 * The server says the hour and the weather, and the rest is worked out here from them, so it is the same for all.
 */
public final class Heaven {
    /** Metres between two sheets of rain. */
    public static final float SPACING = 2;
    /** How high the clouds are over the lowest floor, and how many metres in a second a full wind carries them. */
    public static final float CLOUDS = 48;
    private static final float DRIFT = 1.6f;
    /** The clouds are as large as their picture, in metres. */
    private static final double CLOUDS_AROUND = 256 * 8;
    /** Seconds after which everything that falls is where it was. */
    private static final float FALLS_AROUND = 60;

    private static final Vector3f NOON = new Vector3f(0.74f, 0.71f, 0.64f), LOW = new Vector3f(1.25f, 0.6f, 0.26f);
    private static final Vector3f DAY_SKY = new Vector3f(0.5f, 0.53f, 0.58f), DAY_GROUND = new Vector3f(0.37f, 0.36f, 0.34f), LOW_SKY = new Vector3f(0.46f, 0.35f, 0.4f), LOW_GROUND = new Vector3f(0.34f, 0.24f, 0.21f);
    private static final Vector3f DAY_FOG = new Vector3f(0.5f, 0.68f, 1), DAY_ZENITH = new Vector3f(0.16f, 0.36f, 0.95f), LOW_FOG = new Vector3f(0.42f, 0.2f, 0.13f), LOW_ZENITH = new Vector3f(0.05f, 0.07f, 0.2f);
    private static final Vector3f GREY = new Vector3f(0.2f, 0.23f, 0.27f), FLASH = new Vector3f(0.75f, 0.82f, 1);

    /** Hours since the first midnight. */
    public double hour;
    /** From 0 to 1. */
    public float rain, snow, storm, cover, wind;
    public boolean clouds;
    /** The wind moves no plants, for whoever feels sick when they do. The clouds go on. */
    public boolean still;
    /** How much of a flash of lightning lights the level, from 0 to 1. */
    public float flashes = 1;
    /** How far the camera is under water, from 0 to 1, where the sky and what falls are not seen. */
    public float sunk;
    /** The pictures of the sky, or null while they are not there. */
    public ModelData.Texture sheet;
    /** Null when rain falls through everything. */
    public Roofs roofs;

    /** Where the sun and the moon are seen, and where the light that counts comes from, which is never so low that shadows have no end. */
    public final Vector3f sun = new Vector3f(), moon = new Vector3f(), light = new Vector3f();
    /** The colour of the sky over the head. That of the horizon is the one of the fog. */
    public final Vector3f zenith = new Vector3f();
    /** From 0 to 1: how many stars there are, how red the sky is around a low sun, and how bright clouds are. */
    public float stars, glow, shine;
    /** Which way the wind goes, how far its waves are, up to a whole turn, and how far the clouds went. */
    public final float windX = 0.86f, windZ = 0.51f;
    public float waves, falls;
    public double drift;

    private boolean known;
    /** Seconds since the last bolt, and until its light is gone. */
    private float since = 10;
    private final Vector3f mixed = new Vector3f();

    public Heaven(Sky from) {
        set(from);
    }

    /** At once, as an editor needs it. */
    public void set(Sky from) {
        hour = from.hour;
        wind = Math.clamp(from.wind, 0, 1);
        clouds = from.clouds;
        Weather weather = from.falls();
        rain = weather == Weather.RAIN || weather == Weather.STORM ? 1 : 0;
        snow = weather == Weather.SNOW ? 1 : 0;
        storm = weather == Weather.STORM ? 1 : 0;
        cover = weather == Weather.CLEAR ? 0 : weather == Weather.STORM ? 1 : 0.75f;
    }

    /** What the server says. The hour goes there softly, because it comes in steps. */
    public void follow(EntityState state, float seconds) {
        if (!Float.isFinite(state.x())) return;
        double away = state.x() - hour;
        hour = !known || Math.abs(away) > 1 ? state.x() : hour + away * Math.min(1, seconds * 6);
        known = true;
        rain = limit(state.y());
        snow = limit(state.z());
        cover = limit(state.verticalSpeed());
        storm = limit(state.health());
    }

    private static float limit(float value) {
        return Float.isNaN(value) ? 0 : Math.clamp(value, 0, 1);
    }

    /** Lightning fell. Its light goes in two beats, as that of Minecraft. */
    public void strike() {
        since = 0;
    }

    /** How bright its light is now, from 0 to 1, as the player wants it. */
    public float flash() {
        float first = Math.max(0, 1 - since * 5), second = since < 0.25f ? 0 : Math.max(0, 0.7f - (since - 0.25f) * 2.5f);
        return Math.max(first, second) * flashes;
    }

    /** What moves by itself. */
    public void update(float seconds) {
        since = Math.min(10, since + seconds);
        falls = (falls + seconds) % FALLS_AROUND;
        // Each of the waves goes round a whole number of times in one turn of this, so nothing jumps.
        waves = (float) ((waves + seconds * (0.05f + 0.13f * gusts())) % (2 * Math.PI));
        drift = (drift + seconds * DRIFT * (0.15f + gusts())) % CLOUDS_AROUND;
    }

    /** The wind with the one that bad weather brings. */
    public float gusts() {
        return wind == 0 ? 0 : Math.min(1.5f, wind * (1 + 0.5f * rain + storm));
    }

    /** From 0, the light of day, to 1, when lamps are lit. */
    public float night() {
        return 1 - smooth(-0.12f, 0.12f, height());
    }

    /** From -1 at midnight to 1 at noon. At dawn and at dusk it is 0. */
    private float height() {
        return (float) Math.sin((hour - Sky.DAWN) / 12 * Math.PI);
    }

    static float smooth(float from, float to, float at) {
        float t = Math.clamp((at - from) / (to - from), 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** Gives a level its light. It has the one of its night, which is what is left of it at midnight. */
    public void light(LightRig rig) {
        // In steps, because each one moves the edges of all the shadows a little.
        double turn = (Math.round(hour * 50) / 50.0 - Sky.DAWN) / 12 * Math.PI;
        float up = (float) Math.sin(turn), across = (float) Math.cos(turn), high = height();
        double now = (hour - Sky.DAWN) / 12 * Math.PI;
        sun.set((float) Math.cos(now), high * 0.91f, high * 0.41f).normalize();
        moon.set((float) -Math.cos(now), -high * 0.91f, Math.abs(high) * 0.41f).normalize();
        boolean day = up >= 0;
        light.set(day ? across : -across, Math.abs(up) * 0.91f, Math.abs(up) * 0.41f).normalize();
        light.y = Math.max(light.y, 0.3f);
        light.z = Math.max(light.z, 0.12f);
        light.normalize();
        rig.sunDirection.set(light).negate();

        float bright = smooth(-0.22f, 0.4f, high), low = Math.max(0, 1 - Math.abs(high) / 0.38f), shut = 1 - 0.88f * cover;
        low *= low;
        // Neither the sun nor the moon gives light while they change places.
        if (day) rig.sunColor.set(mixed.set(LOW).lerp(NOON, smooth(0.05f, 0.5f, high)).mul(smooth(0, 0.2f, high) * shut));
        else rig.sunColor.mul(smooth(0, 0.2f, -high) * shut);
        // By night there is little left to take away.
        float dull = 1 - (0.28f * cover + 0.12f * storm) * (0.35f + 0.65f * bright);
        rig.skyColor.lerp(mixed.set(LOW_SKY).lerp(DAY_SKY, smooth(0, 0.4f, high)), bright).mul(dull);
        rig.groundColor.lerp(mixed.set(LOW_GROUND).lerp(DAY_GROUND, smooth(0, 0.4f, high)), bright).mul(dull);
        zenith.set(rig.fogColor).mul(0.6f);
        rig.fogColor.lerp(DAY_FOG, bright);
        rig.fogColor.lerp(LOW_FOG, low * 0.75f * (1 - cover));
        zenith.lerp(mixed.set(LOW_ZENITH).lerp(DAY_ZENITH, smooth(0, 0.45f, high)), bright);
        // Clouds everywhere: grey by day, and hardly anything at night.
        float dark = (0.06f + 0.94f * bright) * (1 - 0.45f * storm);
        rig.fogColor.lerp(mixed.set(GREY).mul(dark), cover * 0.92f);
        zenith.lerp(mixed.set(GREY).mul(dark * 0.8f), cover * 0.95f);
        stars = smooth(-0.02f, -0.35f, high) * (1 - cover);
        glow = low * (1 - cover);
        float flash = flash();
        shine = Math.max(0.12f + 0.88f * bright, flash);
        if (flash > 0) {
            rig.skyColor.add(mixed.set(FLASH).mul(flash * 0.55f));
            rig.groundColor.add(mixed.set(FLASH).mul(flash * 0.35f));
            rig.fogColor.lerp(FLASH, flash * 0.35f);
            zenith.lerp(FLASH, flash * 0.45f);
        }
        // What falls hides what is far.
        float falling = Math.max(rain, snow);
        rig.fogEnd *= 1 - 0.18f * falling;
        rig.fogStart *= 1 - 0.3f * falling;
        rig.heaven = this;
    }

    /** Which of the eight faces of the moon is seen. Another one comes at noon, when nobody looks. */
    public int face() {
        return Math.floorMod((int) Math.floor((hour + 12) / 24), 8);
    }
}
