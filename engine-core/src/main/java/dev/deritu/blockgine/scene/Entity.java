package dev.deritu.blockgine.scene;

import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4f;

public final class Entity {
    private final Scene scene;
    private final int id;
    public String name;
    public final Transform transform = new Transform();
    private Entity parent;
    private final List<Component> components = new ArrayList<>();
    private final List<Component> waiting = new ArrayList<>();
    boolean removed;

    Entity(Scene scene, int id, String name) {
        this.scene = scene;
        this.id = id;
        this.name = name;
    }

    public Scene scene() {
        return scene;
    }

    public int id() {
        return id;
    }

    public Entity parent() {
        return parent;
    }

    public void parent(Entity newParent) {
        for (Entity e = newParent; e != null; e = e.parent) if (e == this) throw new IllegalArgumentException("An entity cannot hang from itself");
        if (newParent != null && newParent.scene != scene) throw new IllegalArgumentException("The parent is in another scene");
        parent = newParent;
    }

    public Matrix4f worldMatrix() {
        Matrix4f world = transform.matrix(new Matrix4f());
        for (Entity e = parent; e != null; e = e.parent) world = e.transform.matrix(new Matrix4f()).mul(world);
        return world;
    }

    public <T extends Component> T add(T component) {
        component.attach(this);
        components.add(component);
        waiting.add(component);
        return component;
    }

    public void remove(Component component) {
        if (!components.remove(component)) return;
        waiting.remove(component);
        component.remove();
    }

    /** The first component of that type, or null. */
    public <T extends Component> T get(Class<T> type) {
        for (Component component : components) if (type.isInstance(component)) return type.cast(component);
        return null;
    }

    public List<Component> components() {
        return List.copyOf(components);
    }

    public boolean isRemoved() {
        return removed;
    }

    public void remove() {
        scene.remove(this);
    }

    void update(float seconds) {
        while (!waiting.isEmpty() && !removed) waiting.removeFirst().start();
        for (Component component : List.copyOf(components)) {
            if (removed) return;
            component.update(seconds);
        }
    }

    /** How much a matrix turns around the vertical, in radians. */
    public static float yaw(org.joml.Matrix4f world) {
        return (float) Math.atan2(world.m20(), world.m22());
    }
}
