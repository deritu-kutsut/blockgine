package dev.deritu.blockgine.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Owns the modules and their life cycle. It knows nothing about rendering, the editor or the network. */
public final class Engine {
    public static final String VERSION = "0.2.0";
    private static final System.Logger LOG = System.getLogger("Blockgine");

    private final Map<String, EngineModule> modules = new LinkedHashMap<>();
    private final List<EngineModule> running = new ArrayList<>();
    private final EventBus events = new EventBus();
    private boolean started;

    public EventBus events() {
        return events;
    }

    public Engine add(EngineModule module) {
        if (started) throw new IllegalStateException("The engine is already running");
        if (modules.putIfAbsent(module.id(), module) != null) {
            throw new IllegalArgumentException("Duplicate module: " + module.id());
        }
        return this;
    }

    public <T extends EngineModule> T module(Class<T> type) {
        for (EngineModule module : modules.values()) if (type.isInstance(module)) return type.cast(module);
        throw new IllegalArgumentException("No module of type " + type.getSimpleName());
    }

    /** Starts every module in dependency order. If one fails, the ones already running are stopped. */
    public void start() {
        if (started) throw new IllegalStateException("The engine is already running");
        List<EngineModule> order = new ArrayList<>();
        Set<String> done = new HashSet<>();
        for (EngineModule module : modules.values()) visit(module, done, new HashSet<>(), order);
        started = true;
        for (EngineModule module : order) {
            try {
                module.start(this);
                running.add(module);
            } catch (RuntimeException e) {
                stop();
                throw new IllegalStateException("Module " + module.id() + " failed to start", e);
            }
        }
    }

    private void visit(EngineModule module, Set<String> done, Set<String> path, List<EngineModule> order) {
        if (done.contains(module.id())) return;
        if (!path.add(module.id())) throw new IllegalStateException("Module dependency cycle at " + module.id());
        for (String id : module.dependsOn()) {
            EngineModule dependency = modules.get(id);
            if (dependency == null) throw new IllegalStateException(module.id() + " needs the missing module " + id);
            visit(dependency, done, path, order);
        }
        done.add(module.id());
        order.add(module);
    }

    public void update(float seconds) {
        for (EngineModule module : running) module.update(seconds);
    }

    public void stop() {
        for (int i = running.size() - 1; i >= 0; i--) {
            try {
                running.get(i).stop();
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.ERROR, "Module " + running.get(i).id() + " failed to stop", e);
            }
        }
        running.clear();
        started = false;
    }
}
