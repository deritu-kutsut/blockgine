package dev.deritu.blockgine.plugin;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.core.Engine;
import dev.deritu.blockgine.core.EventBus;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Loads and unloads plugins. A contained one only reaches what {@link Allowed} lists, and {@link Meter} stops it when it does not end. One with
 * {@link Permission#FULL_ACCESS} can do whatever a program can. Neither is a wall like that of a browser: only load plugins you trust. Nothing downloaded
 * from a server is ever loaded here.
 */
public final class PluginHost {
    private static final System.Logger LOG = System.getLogger("Blockgine/Plugins");

    private record Loaded(PluginManifest manifest, Plugin plugin, PluginContext context) {
        String stopped() {
            Meter meter = Meter.of(plugin.getClass());
            return meter == null ? null : meter.stopped();
        }
    }

    private final AssetDatabase assets;
    private final EventBus events;
    private final Map<String, Loaded> plugins = new LinkedHashMap<>();

    public PluginHost(AssetDatabase assets, EventBus events) {
        this.assets = assets;
        this.events = events;
    }

    public static PluginManifest inspect(Path jar) throws IOException {
        return PluginJar.read(jar).manifest;
    }

    /** {@code granted} is what the person accepted after seeing {@link #inspect}. */
    public void load(Path jar, Set<Permission> granted) throws IOException {
        load(PluginJar.read(jar), granted);
    }

    void load(PluginJar jar, Set<Permission> granted) {
        PluginManifest manifest = jar.manifest;
        check(manifest, granted);
        try {
            Class<?> main = jar.loader(PluginHost.class.getClassLoader()).loadClass(manifest.main());
            if (!Plugin.class.isAssignableFrom(main)) throw new IllegalArgumentException(manifest.main() + " does not implement Plugin");
            enable(manifest, Meter.load(main, () -> made(main)));
        } catch (Exception | LinkageError | AssertionError | StackOverflowError e) {
            throw new IllegalStateException("Plugin " + manifest.id() + " failed to load", e);
        }
    }

    private static Plugin made(Class<?> main) {
        try {
            return (Plugin) main.getDeclaredConstructor().newInstance();
        } catch (InvocationTargetException e) {
            // As it was thrown, so that what stops a plugin reaches its window.
            if (e.getCause() instanceof Error error) throw error;
            throw new IllegalStateException(e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** For plugins that ship inside the game. */
    public void add(PluginManifest manifest, Plugin plugin, Set<Permission> granted) {
        check(manifest, granted);
        enable(manifest, plugin);
    }

    private void check(PluginManifest manifest, Set<Permission> granted) {
        if (plugins.containsKey(manifest.id())) throw new IllegalStateException("Plugin already loaded: " + manifest.id());
        if (!manifest.supports(Engine.VERSION)) throw new IllegalStateException(manifest.id() + " needs Blockgine " + manifest.engine());
        for (String dependency : manifest.dependencies()) {
            if (!plugins.containsKey(dependency)) throw new IllegalStateException(manifest.id() + " needs the plugin " + dependency);
        }
        if (!granted.containsAll(manifest.permissions())) throw new SecurityException(manifest.id() + " asks for permissions that were not granted");
    }

    private void enable(PluginManifest manifest, Plugin plugin) {
        PluginContext context = new PluginContext(manifest, plugin, assets, events);
        try {
            Meter.load(plugin, () -> {
                plugin.enable(context);
                return null;
            });
        } catch (Exception | LinkageError | AssertionError | StackOverflowError e) {
            context.undoAll();
            throw e;
        }
        plugins.put(manifest.id(), new Loaded(manifest, plugin, context));
    }

    /** Also unloads the plugins that depend on it. */
    public void unload(String id) {
        Loaded loaded = plugins.get(id);
        if (loaded == null) return;
        for (Loaded other : List.copyOf(plugins.values())) if (other.manifest.dependencies().contains(id)) unload(other.manifest.id());
        plugins.remove(id);
        try {
            Meter.run(loaded.plugin, loaded.plugin::disable);
        } catch (Exception | LinkageError | AssertionError | StackOverflowError e) {
            LOG.log(System.Logger.Level.ERROR, "Plugin " + id + " failed to stop", e);
        }
        loaded.context.undoAll();
    }

    /** Why a contained plugin that is on was stopped, or null. */
    String stopped(String id) {
        Loaded loaded = plugins.get(id);
        return loaded == null ? null : loaded.stopped();
    }

    public Set<String> loaded() {
        return Set.copyOf(plugins.keySet());
    }
}
