package dev.deritu.crystaldepths;

import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Queue;
import org.joml.Vector3f;

/**
 * The rooms of a level. Without any {@link Area} they are in a row along X and the doors divide them, so moving a door changes both of
 * its rooms. With areas they are where those say, and a door joins the two that it has at its sides, whichever they are.
 */
public final class Rooms {
    /** The most of a row, and of a level with areas, where each room is one bit of a number of the save. */
    static final int MAX = 20, MAX_FREE = 60;
    static final int MAX_AREAS = 500, MAX_DOORS = 100;
    /** Less than this between two doors is a mistake: nobody fits in that room. */
    private static final float SMALLEST = 4;
    /** Metres from a door to whoever appears next to it, and to the point that says which room is on that side. */
    private static final float STEP_IN = 2.5f, SIDE = 1.5f;
    /** Whoever is this much under the floor of a room fell out of the level. */
    static final float DEEP = 12;

    /** {@code ahead} is the room on the side where it looks and {@code behind} the other one. They are the same when it joins nothing. */
    record Door(Entity entity, Vector3f at, float yaw, int behind, int ahead) {
        boolean joins(int room) {
            return room == ahead || room == behind;
        }

        int other(int room) {
            return room == ahead ? behind : ahead;
        }
    }

    /** One of the boxes of a room. */
    record Place(Entity entity, int room, Box box) {
        /** How far a point is from it. The top belongs to the room above. */
        float distance(float x, float y, float z) {
            float dx = x - box.centerX(), dz = z - box.centerZ();
            if (box.yaw() != 0) {
                float cos = (float) Math.cos(box.yaw()), sin = (float) Math.sin(box.yaw()), side = dx * cos - dz * sin;
                dz = dx * sin + dz * cos;
                dx = side;
            }
            float outX = Math.max(0, Math.abs(dx) - (box.maxX() - box.minX()) / 2), outZ = Math.max(0, Math.abs(dz) - (box.maxZ() - box.minZ()) / 2);
            float outY = Math.max(0, Math.max(box.minY() - y, y - box.maxY() + 0.05f));
            return (float) Math.sqrt(outX * outX + outY * outY + outZ * outZ);
        }

        Vector3f middle() {
            return new Vector3f(box.centerX(), box.minY(), box.centerZ());
        }
    }

    private final List<Door> doors = new ArrayList<>();
    /** Empty in a row. */
    private final List<Place> places = new ArrayList<>();
    private final Vector3f start = new Vector3f(2.5f, 0, 6);
    private float startYaw = (float) Math.PI / 2;
    /** With areas: the door through which each room is entered from the first one, or null, and its lowest floor. */
    private Door[] ways;
    private float[] floors;
    /** The highest of the floors, which in a row is 0. */
    private float highest;
    private int count, chest = -1;

    private Rooms() {}

    static Rooms of(Scene scene) {
        Rooms rooms = new Rooms();
        List<Area> areas = scene.all(Area.class);
        if (areas.size() > MAX_AREAS) throw new IllegalArgumentException("More than " + MAX_AREAS + " areas");
        for (Area area : areas) {
            if (area.order < 0 || area.order >= MAX_FREE) throw new IllegalArgumentException("The order of a room goes from 0 to " + (MAX_FREE - 1));
            rooms.places.add(new Place(area.entity(), area.order, area.box()));
            rooms.count = Math.max(rooms.count, area.order + 1);
        }
        Vector3f chestAt = null;
        boolean started = false;
        for (Spawner spawner : scene.all(Spawner.class)) {
            Entity entity = spawner.entity();
            Vector3f at = entity.worldMatrix().getTranslation(new Vector3f());
            switch (spawner.kind) {
                case "door" -> rooms.doors.add(rooms.free() ? rooms.placed(entity) : new Door(entity, at, (float) Math.PI / 2, 0, 0));
                case "chest" -> chestAt = at;
                case "start" -> {
                    if (started) throw new IllegalArgumentException("The level has two starts");
                    started = true;
                    rooms.start.set(at);
                    if (rooms.free()) rooms.startYaw = CrystalDepthsGame.turned(entity);
                }
                default -> { }
            }
        }
        if (rooms.free()) rooms.join(started);
        else rooms.divide(started);
        if (chestAt != null) rooms.chest = rooms.at(chestAt);
        return rooms;
    }

    private void divide(boolean started) {
        doors.sort(Comparator.comparingDouble(door -> door.at.x));
        count = doors.size() + 1;
        if (count > MAX) throw new IllegalArgumentException("More than " + MAX + " rooms");
        for (int i = 1; i < doors.size(); i++) {
            if (doors.get(i).at.x - doors.get(i - 1).at.x < SMALLEST) throw new IllegalArgumentException("Two doors are too close: every door divides two rooms along X");
        }
        for (int i = 0; i < doors.size(); i++) doors.set(i, new Door(doors.get(i).entity, doors.get(i).at, doors.get(i).yaw, i, i + 1));
        // Without a start, a level that begins further west still has the players in its first room.
        if (!started && at(start) != 0) start.set(exit(0)).sub(STEP_IN, 0, 0);
        if (at(start) != 0) throw new IllegalArgumentException("The start must be before the first door");
    }

    private Door placed(Entity entity) {
        Vector3f at = CrystalDepthsGame.place(entity);
        float yaw = CrystalDepthsGame.turned(entity), x = (float) Math.sin(yaw) * SIDE, z = (float) Math.cos(yaw) * SIDE;
        return new Door(entity, at, yaw, at(at.x - x, at.y, at.z - z), at(at.x + x, at.y, at.z + z));
    }

    private void join(boolean started) {
        if (doors.size() > MAX_DOORS) throw new IllegalArgumentException("More than " + MAX_DOORS + " doors");
        Place first = places.stream().filter(place -> place.room == 0).findFirst().orElseThrow(() -> new IllegalArgumentException("No room has the order 0, where the players start"));
        if (!started) start.set(first.middle());
        if (at(start) != 0) throw new IllegalArgumentException("The start must be in the room of order 0");
        floors = new float[count];
        java.util.Arrays.fill(floors, Float.POSITIVE_INFINITY);
        for (Place place : places) floors[place.room] = Math.min(floors[place.room], place.box.minY());
        highest = Float.NEGATIVE_INFINITY;
        for (float floor : floors) if (floor < Float.POSITIVE_INFINITY) highest = Math.max(highest, floor);
        ways = new Door[count];
        boolean[] seen = new boolean[count];
        Queue<Integer> next = new ArrayDeque<>(List.of(0));
        seen[0] = true;
        while (!next.isEmpty()) {
            int room = next.remove();
            for (Door door : doors) {
                if (!door.joins(room) || seen[door.other(room)]) continue;
                seen[door.other(room)] = true;
                ways[door.other(room)] = door;
                next.add(door.other(room));
            }
        }
        // Those that are reached in another way, such as a teleporter.
        for (Door door : doors) for (int room : new int[] {door.behind, door.ahead}) if (!seen[room] && ways[room] == null) ways[room] = door;
    }

    /** Whether the level says where its rooms are, and they are not a row. */
    boolean free() {
        return !places.isEmpty();
    }

    int count() {
        return count;
    }

    int last() {
        return count - 1;
    }

    /** The boxes of a level with areas. */
    List<Place> places() {
        return places;
    }

    /** In a row, each one closes the room of its number. */
    List<Door> doors() {
        return doors;
    }

    /** Whether there is any place that belongs to it: the areas may skip a number. */
    boolean exists(int room) {
        return room >= 0 && room < count && (!free() || floors[room] < Float.POSITIVE_INFINITY);
    }

    /** Only of a row. The first room has no end to the west and the last one has none to the east. */
    float west(int room) {
        return room == 0 ? Float.NEGATIVE_INFINITY : doors.get(room - 1).at.x;
    }

    float east(int room) {
        return room == last() ? Float.POSITIVE_INFINITY : doors.get(room).at.x;
    }

    int at(Vector3f p) {
        return at(p.x, p.y, p.z);
    }

    /** The room of a place, or the closest one. */
    int at(float x, float y, float z) {
        int room = 0;
        if (!free()) {
            while (room < last() && x >= doors.get(room).at.x) room++;
            return room;
        }
        float best = Float.POSITIVE_INFINITY;
        for (Place place : places) {
            float distance = place.distance(x, y, z);
            if (distance > best || distance == best && place.room >= room) continue;
            best = distance;
            room = place.room;
        }
        return room;
    }

    /** The room of something, or the one that it closes if it is a door: with areas, the first of the two. */
    int of(Entity entity) {
        int door = door(entity, -1);
        return door >= 0 ? Math.min(doors.get(door).behind, doors.get(door).ahead) : at(entity.worldMatrix().getTranslation(new Vector3f()));
    }

    /** The number of a door, or {@code none}. */
    int door(Entity entity, int none) {
        for (int i = 0; i < doors.size(); i++) if (doors.get(i).entity == entity) return i;
        return none;
    }

    /** Only of a row: where the door to the next room is. */
    Vector3f exit(int room) {
        return doors.get(room).at;
    }

    /** Where players appear: next to the door that leads there, or in the middle of a room without one. */
    Vector3f entrance(int room) {
        if (room == 0) return new Vector3f(start);
        if (!free()) return new Vector3f(doors.get(room - 1).at).add(STEP_IN, 0, 0);
        if (ways[room] == null) return places.stream().filter(place -> place.room == room).findFirst().map(Place::middle).orElse(new Vector3f(start));
        float yaw = facing(room);
        return new Vector3f(ways[room].at).add((float) Math.sin(yaw) * STEP_IN, 0, (float) Math.cos(yaw) * STEP_IN);
    }

    /** Where they look then, in radians. */
    float facing(int room) {
        if (room == 0 || !free() || ways[room] == null) return startYaw;
        return ways[room].ahead == room ? ways[room].yaw : ways[room].yaw + (float) Math.PI;
    }

    /** Whether whoever is there fell out of the level. */
    boolean fell(Vector3f p) {
        // The room is only looked for when it may matter.
        return p.y < highest - DEEP && (!free() || p.y < floors[at(p)] - DEEP);
    }

    /** The top of the part of a room where something is. A row has none. */
    float ceiling(Vector3f p) {
        float best = Float.POSITIVE_INFINITY, top = Float.POSITIVE_INFINITY;
        for (Place place : places) {
            float distance = place.distance(p.x, p.y, p.z);
            if (distance >= best) continue;
            best = distance;
            top = place.box.maxY();
        }
        return top;
    }

    /** The lowest floor of all. */
    float floor() {
        float lowest = 0;
        if (free()) {
            lowest = Float.POSITIVE_INFINITY;
            for (float floor : floors) lowest = Math.min(lowest, floor);
        }
        return lowest;
    }

    /** The room of the chest, or -1. */
    int chest() {
        return chest;
    }
}
