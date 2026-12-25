package dev.deritu.blockgine.scene;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Entities made of components. It runs the same with or without a screen. */
public final class Scene {
    private final Map<Integer, Entity> entities = new LinkedHashMap<>();
    private int nextId = 1;
    private boolean scoped;

    public Entity create(String name) {
        return create(nextId, name);
    }

    Entity create(int id, String name) {
        if (id <= 0 || entities.containsKey(id)) throw new IllegalArgumentException("Entity id in use: " + id);
        Entity entity = new Entity(this, id, name);
        entities.put(id, entity);
        nextId = Math.max(nextId, id + 1);
        return entity;
    }

    /** The number that the next object gets. */
    int next() {
        return nextId;
    }

    /**
     * Whether the name of an object means the closest one with it, going up from whoever says it, and not only one of its own group. It is so where
     * blueprints were placed, because each one has the same names inside. The others keep what their names meant when they were made.
     */
    public boolean scoped() {
        return scoped;
    }

    public void scoped(boolean now) {
        scoped = now;
    }

    /** A prefab is just the function that fills a new entity. */
    public Entity spawn(String name, float x, float y, float z, Consumer<Entity> prefab) {
        Entity entity = create(name);
        entity.transform.position.set(x, y, z);
        prefab.accept(entity);
        return entity;
    }

    public Entity entity(int id) {
        return entities.get(id);
    }

    public Collection<Entity> entities() {
        return Collections.unmodifiableCollection(entities.values());
    }

    public <T extends Component> List<T> all(Class<T> type) {
        List<T> found = new ArrayList<>();
        for (Entity entity : entities.values()) {
            T component = entity.get(type);
            if (component != null) found.add(component);
        }
        return found;
    }

    public void remove(Entity entity) {
        if (entity.removed || entities.get(entity.id()) != entity) return;
        entity.removed = true;
        for (Entity child : List.copyOf(entities.values())) if (child.parent() == entity) remove(child);
        for (Component component : entity.components()) component.remove();
        entities.remove(entity.id());
    }

    public void update(float seconds) {
        for (Entity entity : List.copyOf(entities.values())) if (!entity.removed) entity.update(seconds);
    }
}
