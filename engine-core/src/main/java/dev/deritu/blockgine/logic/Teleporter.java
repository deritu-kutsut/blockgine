package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Later;
import java.util.List;
import java.util.Map;

/** Takes the player who goes in to another entity. Without {@code on} it works from the start. */
public final class Teleporter extends Zone implements SignalUser {
    /** The name of the entity where it leads, or its number, such as {@code #12}. */
    public String to = "";
    public String on = "", off = "";
    /** The team that it is for, from 1, in a game that has them, or 0 for everybody. */
    @Later public int team;

    @Override
    public int forTeam() {
        return team;
    }

    /** Where it leads, or null. Among several with the same name, the one of its own group, so that copies of a pair do not mix. */
    public Entity target() {
        return find(entity(), to, true);
    }

    /** What a name written in an entity means, or null. {@code other}: it cannot be the entity itself. */
    static Entity find(Entity from, String name, boolean other) {
        String wanted = name == null ? "" : name.strip();
        if (wanted.isEmpty()) return null;
        Entity found = null;
        int closest = 0;
        for (Entity entity : from.scene().entities()) {
            if (other && entity == from || !wanted.equalsIgnoreCase(entity.name.strip())) continue;
            if (from.scene().scoped()) {
                int near = common(entity, from);
                if (found != null && near <= closest) continue;
                found = entity;
                closest = near;
                continue;
            }
            if (top(entity) == top(from)) return entity;
            if (found == null) found = entity;
        }
        if (found != null || !wanted.matches("#\\d{1,9}")) return found;
        return from.scene().entity(Integer.parseInt(wanted.substring(1)));
    }

    /** How many of what one hangs from, and itself, have the other one too. */
    private static int common(Entity one, Entity other) {
        for (Entity e = one; e != null; e = e.parent()) for (Entity o = other; o != null; o = o.parent()) if (e == o) return depth(e);
        return 0;
    }

    private static int depth(Entity entity) {
        int depth = 0;
        for (Entity e = entity; e != null; e = e.parent()) depth++;
        return depth;
    }

    private static Entity top(Entity entity) {
        while (entity.parent() != null) entity = entity.parent();
        return entity;
    }

    @Override
    public List<String> hears() {
        return SignalUser.names(on, off);
    }

    @Override
    public void rename(Map<String, String> names) {
        on = SignalUser.renamed(on, names);
        off = SignalUser.renamed(off, names);
    }
}
