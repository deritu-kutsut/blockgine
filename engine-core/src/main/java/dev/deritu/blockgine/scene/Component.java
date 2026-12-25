package dev.deritu.blockgine.scene;

import dev.deritu.blockgine.plugin.Meter;
import java.util.function.Supplier;

/** Behaviour or data attached to an entity. Fields that are not transient are saved with the scene. */
public abstract class Component {
    private static final System.Logger LOG = System.getLogger("Blockgine/Plugins");

    private transient Entity entity;

    public final Entity entity() {
        return entity;
    }

    final void attach(Entity owner) {
        if (entity != null) throw new IllegalStateException("The component already belongs to an entity");
        entity = owner;
    }

    /** Runs once, before the first update, when every component of the entity is in place. */
    protected void start() {}

    protected void update(float seconds) {}

    protected void removed() {}

    /** Runs before the fields are saved or copied, for what is kept in another way while it is in use. */
    protected void saving() {}

    /** Runs code of {@code of}, which may be of a plugin and then may fail in any way. That goes to the log, and {@code without} takes its place. */
    public static <T> T safely(Object of, Supplier<T> code, T without) {
        if (Meter.of(of.getClass()) == null) return code.get();
        try {
            return Meter.get(of, code);
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.ERROR, of.getClass().getName() + " failed", e);
            return without;
        }
    }

    final void remove() {
        safely(this, () -> {
            removed();
            return null;
        }, null);
    }
}
