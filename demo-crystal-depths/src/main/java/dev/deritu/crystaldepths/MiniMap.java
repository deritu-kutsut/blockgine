package dev.deritu.crystaldepths;

import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.joml.Vector3f;

/** The rooms where somebody has been, on the paper of a map of Minecraft: north is up. Only for levels with areas, because in a row there is nothing to look for. */
final class MiniMap {
    /** Pixels of Minecraft: the paper, its torn edge, and how far it is from the corner. */
    static final int SIZE = 64;
    private static final int EDGE = 5, MARGIN = 4;
    /** The most and the least pixels for each metre. */
    private static final float LARGE = 1.6f, SMALL = 0.7f;
    /** Whoever is further up or down is on another floor. */
    private static final float STOREY = 2.5f;
    /** The inks of a map. */
    private static final int PAPER = 0xFFD5BE96, ROOM = 0xFF8F7748, HERE = 0xFFB8975A, SHUT = 0xFF6E1414, OPEN = 0xFFE9D9B4;

    private final Rooms rooms;
    private final float minX, minZ, maxX, maxZ;

    MiniMap(Rooms rooms) {
        this.rooms = rooms;
        float x0 = Float.POSITIVE_INFINITY, z0 = x0, x1 = Float.NEGATIVE_INFINITY, z1 = x1;
        for (Rooms.Place place : rooms.places()) {
            float[] half = half(place);
            x0 = Math.min(x0, place.box().centerX() - half[0]);
            x1 = Math.max(x1, place.box().centerX() + half[0]);
            z0 = Math.min(z0, place.box().centerZ() - half[1]);
            z1 = Math.max(z1, place.box().centerZ() + half[1]);
        }
        minX = x0;
        minZ = z0;
        maxX = x1;
        maxZ = z1;
    }

    /** Half of the sides of the box around one that may be turned. */
    private static float[] half(Rooms.Place place) {
        float w = (place.box().maxX() - place.box().minX()) / 2, d = (place.box().maxZ() - place.box().minZ()) / 2;
        float sin = Math.abs((float) Math.sin(place.box().yaw())), cos = Math.abs((float) Math.cos(place.box().yaw()));
        return new float[] {w * cos + d * sin, w * sin + d * cos};
    }

    /** The middle of the map in the level: the hero, but never more of the outside than needed. */
    private static float middle(float hero, float from, float to, float seen) {
        return to - from <= seen ? (from + to) / 2 : Math.clamp(hero, from + seen / 2, to - seen / 2);
    }

    /** Draws a point of the level in the map. */
    interface Dots {
        void dot(float x, float z, int color);

        /** The same with a letter, for what a colour would not tell. */
        default void letter(float x, float z, int color, String letter) {
            dot(x, z, color);
        }
    }

    /** Where a camera that turns with the hero is, in radians, so that the map says which way he looks. It is never a number for the others. */
    float looking = Float.NaN;

    /** {@code more} adds what is not an entity. Whoever is out of the paper is seen at its edge. */
    void draw(UiPainter painter, float width, float pixel, Map<String, Float> stats, Collection<EntityState> entities, int me, Consumer<Dots> more, Sight sight) {
        EntityState hero = entities.stream().filter(e -> e.id() == me).findFirst().orElse(null);
        if (hero == null) return;
        float side = SIZE * pixel, x = width - side - MARGIN * pixel, y = MARGIN * pixel;
        if (!Skin.draw(painter, "gui:map/map_background", x, y, side, side)) Skin.framed(painter, x, y, side, side, pixel, GuiColors.DARK_GRAY, PAPER);
        float inside = (SIZE - 2 * EDGE) * pixel, left = x + EDGE * pixel, top = y + EDGE * pixel;
        float scale = Math.clamp((SIZE - 2 * EDGE) / Math.max(1, Math.max(maxX - minX, maxZ - minZ)), SMALL, LARGE) * pixel, seen = inside / scale;
        float fromX = middle(hero.x(), minX, maxX, seen) - seen / 2, fromZ = middle(hero.z(), minZ, maxZ, seen) - seen / 2;
        long visited = CrystalDepthsGame.visited(stats);
        int here = rooms.at(hero.x(), hero.y(), hero.z());
        painter.clip(left, top, inside, inside);
        List<UiPainter.Line> lines = new ArrayList<>();
        for (boolean floor : new boolean[] {false, true}) {
            for (Rooms.Place place : rooms.places()) {
                if (!Progress.has(visited, place.room()) || floor != level(place, hero)) continue;
                // A thick line is a rectangle turned any way.
                float w = (place.box().maxX() - place.box().minX()) / 2 * scale, dx = (float) Math.cos(place.box().yaw()) * w, dy = (float) -Math.sin(place.box().yaw()) * w;
                float cx = left + (place.box().centerX() - fromX) * scale, cy = top + (place.box().centerZ() - fromZ) * scale;
                lines.add(new UiPainter.Line(cx - dx, cy - dy, cx + dx, cy + dy, (place.box().maxZ() - place.box().minZ()) * scale, floor ? place.room() == here ? HERE : ROOM : GuiColors.alpha(ROOM, 0x50)));
            }
        }
        for (Rooms.Door door : rooms.doors()) {
            Vector3f at = door.at();
            if (!Progress.has(visited, door.ahead()) && !Progress.has(visited, door.behind()) || Math.abs(at.y - hero.y()) > STOREY) continue;
            int id = CrystalDepthsGame.FIRST_DOOR + rooms.doors().indexOf(door);
            boolean open = entities.stream().anyMatch(e -> e.id() == id && e.animation().equals("open"));
            float dx = (float) Math.cos(door.yaw()) * 2 * pixel, dy = (float) -Math.sin(door.yaw()) * 2 * pixel, cx = left + (at.x - fromX) * scale, cy = top + (at.z - fromZ) * scale;
            lines.add(new UiPainter.Line(cx - dx, cy - dy, cx + dx, cy + dy, 2 * pixel, open ? OPEN : SHUT));
        }
        if (!lines.isEmpty()) painter.lines(lines, left, top, inside, inside);
        Dots dots = new Dots() {
            @Override
            public void dot(float dotX, float dotZ, int color) {
                mark(painter, Math.clamp(left + (dotX - fromX) * scale, left + 2 * pixel, left + inside - 2 * pixel), Math.clamp(top + (dotZ - fromZ) * scale, top + 2 * pixel, top + inside - 2 * pixel), pixel, color);
            }

            @Override
            public void letter(float dotX, float dotZ, int color, String letter) {
                float dx = Math.clamp(left + (dotX - fromX) * scale, left + 4 * pixel, left + inside - 4 * pixel), dy = Math.clamp(top + (dotZ - fromZ) * scale, top + 5 * pixel, top + inside - 5 * pixel);
                painter.rect(dx - 4 * pixel, dy - 5 * pixel, 8 * pixel, 10 * pixel, 0, GuiColors.BLACK);
                painter.text(letter, dx - 4 * pixel, dy - 4 * pixel, 8 * pixel, 8 * pixel, 10 * pixel, color, false, 1, 1);
            }
        };
        more.accept(dots);
        for (EntityState e : entities) {
            if (!e.type().startsWith(CrystalDepthsGame.TALKER) || !stats.containsKey("mark" + e.type().substring(CrystalDepthsGame.TALKER.length()))) continue;
            // The letters of the world are too large for this paper: a mark with the colour of theirs.
            dots.dot(e.x(), e.z(), sight.contrast ? GuiColors.WHITE : GuiColors.YELLOW);
        }
        int team = Sides.team(stats, me);
        // Where the rivals are is not on it.
        for (EntityState e : entities) if (Look.of(e.type()) != null && e.id() != me && Sides.team(stats, e.id()) == team) dots.dot(e.x(), e.z(), e.health() > 0 ? sight.player(e.id()) : sight.danger());
        if (!Float.isNaN(looking)) {
            float cx = left + (hero.x() - fromX) * scale, cy = top + (hero.z() - fromZ) * scale, dx = (float) -Math.sin(looking), dy = (float) -Math.cos(looking);
            painter.lines(List.of(new UiPainter.Line(cx + dx * 2 * pixel, cy + dy * 2 * pixel, cx + dx * 9 * pixel, cy + dy * 9 * pixel, 1.5f * pixel, GuiColors.WHITE)), left, top, inside, inside);
        }
        mark(painter, left + (hero.x() - fromX) * scale, top + (hero.z() - fromZ) * scale, pixel, GuiColors.WHITE);
        painter.unclip();
    }

    /** Whether a hero is on the floor of a part of a room, or on its stairs. */
    private static boolean level(Rooms.Place place, EntityState hero) {
        return hero.y() > place.box().minY() - STOREY && hero.y() < Math.max(place.box().minY() + STOREY, place.box().maxY());
    }

    private static void mark(UiPainter painter, float x, float y, float pixel, int color) {
        Skin.framed(painter, Math.round(x - 2 * pixel), Math.round(y - 2 * pixel), 4 * pixel, 4 * pixel, pixel, GuiColors.BLACK, color);
    }
}
