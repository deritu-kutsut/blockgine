package dev.deritu.crystaldepths;

import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.render.Particles;
import dev.deritu.blockgine.render.RenderQueue;

/** Shows on the floor where each {@link Move} will hit, and what it leaves in the air when it does. */
final class Warnings {
    /** The type of a circle of {@link GameFoe}: after it come its radius and the seconds that it warns, both in tenths. */
    static final String MARK = "mark:";
    private static final float LINE = 0.1f, ABOVE = 0.05f, UNDER = 0.07f;

    private Warnings() {}

    /** Of an enemy that is about to use one, {@code clock} seconds after it began. */
    static void move(RenderQueue queue, EntityState s, float clock, Sight sight) {
        Move move = Move.of(s.animation());
        if (move == null || !move.line() || clock > move.warning) return;
        float y = s.y() + ABOVE, half = move.width / 2, sin = (float) Math.sin(s.yaw()), cos = (float) Math.cos(s.yaw());
        // Its edges at once, and it fills up until the blow.
        for (int side = -1; side <= 1; side += 2) queue.strip(s.x() + cos * half * side, y, s.z() - sin * half * side, s.yaw(), 0, move.length, LINE, sight.contrast ? Palette.WHITE : sight.danger(), 1);
        // Next to the others and not under them, so that nothing flickers.
        if (sight.contrast) for (int side = -1; side <= 1; side += 2) queue.strip(s.x() + cos * (half + LINE) * side, y, s.z() - sin * (half + LINE) * side, s.yaw(), 0, move.length, LINE, GuiColors.BLACK, 0);
        queue.strip(s.x(), y - 0.01f, s.z(), s.yaw(), 0, move.length * clock / move.warning, move.width, color(move, sight), 0.7f);
    }

    /** The same for an enemy that a game made. Each of its attacks is seen from the first moment, or nobody could get out of the way. */
    static void attack(RenderQueue queue, EntityState s, GameFoe.Attack attack, float width, float clock, Sight sight) {
        if (clock > attack.windup) return;
        float y = s.y() + ABOVE, done = Math.min(1, clock / attack.windup);
        Move move = attack.move();
        switch (move) {
            case BLOW, SLAM -> filling(queue, s, y, attack.range + (move == Move.BLOW ? 0.4f : 0), done, sight.danger(), sight.filled(), sight);
            case SONIC, BEAM, CHARGE -> line(queue, s, s.yaw(), attack.range, move.width, done, color(move, sight), sight);
            case SHOT -> line(queue, s, s.yaw(), Math.min(attack.range, 4), 0.4f, done, sight.filled(), sight);
            // Without edges: a queue only tells so many flat things of a frame apart.
            case VOLLEY -> {
                for (int i = 0; i < attack.howMany; i++) queue.strip(s.x(), y, s.z(), s.yaw() + (i - (attack.howMany - 1) / 2f) * 0.24f, 0, 1 + 3 * done, 0.3f, sight.danger(), 0.8f);
            }
            case RING -> filling(queue, s, y, width / 2 + 2, done, sight.danger(), sight.filled(), sight);
            // The place where it falls says the rest, and so do the circles.
            case LEAP, CIRCLES, FANGS, BREATH -> filling(queue, s, y, width / 2 + 0.5f, done, sight.danger(), sight.filled(), sight);
            case SUMMON, DARKNESS -> filling(queue, s, y, width / 2 + 0.7f, done, Palette.LIGHT_PURPLE, Palette.LIGHT_PURPLE, sight);
            case HEAL -> filling(queue, s, y, width / 2 + 0.7f, done, sight.friend(), sight.friend(), sight);
            case SHIELD -> filling(queue, s, y, width / 2 + 0.7f, done, Palette.LIGHT_BLUE_DYE, Palette.LIGHT_BLUE_DYE, sight);
        }
    }

    private static void filling(RenderQueue queue, EntityState s, float y, float radius, float done, int edge, int color, Sight sight) {
        edge(queue, s.x(), y, s.z(), radius, LINE, edge, sight);
        queue.ring(s.x(), y - 0.01f, s.z(), 0, (radius - LINE) * done, color, 0.6f);
    }

    private static void line(RenderQueue queue, EntityState s, float yaw, float length, float width, float done, int color, Sight sight) {
        float y = s.y() + ABOVE, half = width / 2, sin = (float) Math.sin(yaw), cos = (float) Math.cos(yaw);
        for (int side = -1; side <= 1; side += 2) queue.strip(s.x() + cos * half * side, y, s.z() - sin * half * side, yaw, 0, length, LINE, sight.contrast ? Palette.WHITE : sight.danger(), 1);
        queue.strip(s.x(), y - 0.01f, s.z(), yaw, 0, length * done, width, color, 0.7f);
    }

    /** What {@link #MARK} says: the radius and the seconds, or null when it is not one of them. A server may write anything. */
    static float[] circle(String type) {
        if (!type.startsWith(MARK)) return null;
        String[] parts = type.substring(MARK.length()).split(":", 3);
        int radius = Ware.number(parts[0]), delay = parts.length < 2 ? -1 : Ware.number(parts[1]);
        return radius <= 0 || delay <= 0 ? null : new float[] {Math.min(radius, 100) / 10f, Math.min(delay, 200) / 10f};
    }

    /** A place where somebody lands or something falls. */
    static void circle(RenderQueue queue, EntityState s, float clock, Sight sight) {
        float[] circle = circle(s.type());
        if (circle == null || s.animation().equals("active")) return;
        filling(queue, s, s.y() + ABOVE, circle[0], Math.min(1, clock / circle[1]), sight.danger(), sight.filled(), sight);
    }

    /** Where an ability of a player goes on: its edge, and a wave once a second, which is when it does its thing. */
    static void zone(RenderQueue queue, EntityState s, float radius, float clock, int color) {
        float y = s.y() + UNDER;
        queue.ring(s.x(), y, s.z(), radius - LINE, radius, color, 1);
        queue.ring(s.x(), y - 0.01f, s.z(), 0, (radius - LINE) * (clock % 1), color, 0.4f);
    }

    /** The circle of the fangs or of the breath of a dragon. */
    static void mark(RenderQueue queue, EntityState s, float clock, Sight sight) {
        boolean fangs = s.type().equals("fangs");
        float radius = fangs ? 0.9f : 2, y = s.y() + ABOVE;
        if (s.animation().equals("active")) {
            if (!fangs) queue.ring(s.x(), y, s.z(), radius - LINE, radius, Palette.LIGHT_PURPLE, 1);
            return;
        }
        edge(queue, s.x(), y, s.z(), radius, LINE, sight.danger(), sight);
        queue.ring(s.x(), y - 0.01f, s.z(), 0, radius * Math.min(1, clock / (fangs ? 0.5f : 0.9f)), sight.filled(), 0.6f);
    }

    /** The edge of a place of danger: of its colour, or of white with black around it. */
    static void edge(RenderQueue queue, float x, float y, float z, float radius, float line, int color, Sight sight) {
        queue.ring(x, y, z, radius - line, radius, sight.contrast ? Palette.WHITE : color, 1);
        if (sight.contrast) queue.ring(x, y, z, radius, radius + line, GuiColors.BLACK, 0);
    }

    /** Under each enemy, for who cannot tell them from the floor. */
    static void enemy(RenderQueue queue, EntityState s, float radius, Sight sight) {
        edge(queue, s.x(), s.y() + UNDER, s.z(), radius, LINE, sight.danger(), sight);
    }

    private static int color(Move move, Sight sight) {
        return switch (move) {
            case SONIC -> Palette.LIGHT_BLUE_DYE;
            case BEAM -> Palette.GOLD;
            default -> sight.filled();
        };
    }

    /** {@code yaw} is where whoever did it looks. */
    static void event(GameEvent e, float yaw, Particles particles) {
        float sin = (float) Math.sin(yaw), cos = (float) Math.cos(yaw);
        switch (e.name()) {
            // The amount is how far it goes.
            case "sonic" -> {
                for (float far = 1; far < Math.min(e.amount(), 30); far += 1.2f) particles.still(e.x() + sin * far, e.y() + 1.4f, e.z() + cos * far, 1.3f, 0.35f + far * 0.02f, Palette.SONIC);
            }
            case "beam" -> {
                for (float far = 1; far < Math.min(e.amount(), 30); far += 0.35f) particles.burst(e.x() + sin * far, e.y() + 1.1f, e.z() + cos * far, 2, 0.6f, 0.16f, 0.5f, 0, Palette.glitter(Palette.AQUA));
            }
            case "crash" -> particles.burst(e.x() + sin, e.y() + 0.6f, e.z() + cos, 30, 5, 0.26f, 0.8f, 3, Palette.POOF);
            case "fangs" -> particles.burst(e.x(), e.y() + 0.2f, e.z(), 6, 2, 0.16f, 0.4f, 6, Palette.CRIT);
            case "breath" -> particles.burst(e.x(), e.y() + 0.5f, e.z(), 20, 3, 0.3f, 1, 0, Palette.BREATH);
            case "darkness" -> particles.burst(e.x(), e.y() + 2, e.z(), 30, 6, 0.3f, 1.4f, -1, Palette.SOUL);
            case "fangs_call", "breath_call" -> particles.burst(e.x(), e.y() + 2, e.z(), 24, 3, 0.18f, 0.8f, 0, Palette.WITCH);
            default -> { }
        }
    }
}
