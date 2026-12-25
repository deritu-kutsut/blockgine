package dev.deritu.blockgine.plugin;

import dev.deritu.blockgine.asset.ModelImporter;
import dev.deritu.blockgine.editor.EditorHost;
import dev.deritu.blockgine.game.PluginMatch;
import dev.deritu.blockgine.minecraft.BlocksImporter;
import dev.deritu.blockgine.minecraft.GridMesher;
import dev.deritu.blockgine.minecraft.MinecraftModels;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * What the plugins that are on add to the engine. Each {@code AssetDatabase} carries one and looks in it every time, so
 * all that share it change together when a plugin comes or goes.
 */
public final class Extensions {
    private static final System.Logger LOG = System.getLogger("Blockgine/Plugins");

    private final Map<String, ModelImporter> importers = new ConcurrentHashMap<>();
    private final Map<String, Class<? extends Component>> components = new ConcurrentHashMap<>();
    private final List<EditorHost.Item> items = new CopyOnWriteArrayList<>();
    private final List<PluginMatch.Entry> games = new CopyOnWriteArrayList<>();

    /** The Minecraft around the engine. It is set once, before anything is loaded. */
    public volatile MinecraftModels minecraft = MinecraftModels.NONE;
    /** Shared, so that the images of the blocks are only read once. */
    public final ModelImporter blocks = new BlocksImporter(() -> minecraft);

    /** Draws the grids of blocks. Shared for the same reason. */
    public final GridMesher grids = new GridMesher(() -> minecraft);

    /** The importer of a file extension, or null. */
    public ModelImporter importer(String extension) {
        return importers.get(extension);
    }

    /** What the palette of an editor offers besides the things of the game. */
    public List<EditorHost.Item> items() {
        return List.copyOf(items);
    }

    /** The games that plugins bring, by title. */
    public List<PluginMatch.Entry> games() {
        return games.stream().sorted(java.util.Comparator.comparing(PluginMatch.Entry::title, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    /** Teaches a serializer the components of the plugins. It keeps them, so make a new one after a plugin changes. */
    public SceneSerializer register(SceneSerializer serializer) {
        components.forEach(serializer::register);
        return serializer;
    }

    /** Returns the action that takes it back. */
    Runnable add(ModelImporter importer) {
        List<String> added = new ArrayList<>();
        Runnable undo = () -> added.forEach(importers::remove);
        for (String extension : importer.extensions()) {
            String key = extension.toLowerCase(Locale.ROOT);
            if (importers.putIfAbsent(key, importer) == null) {
                added.add(key);
                continue;
            }
            undo.run();
            throw new IllegalArgumentException("Another plugin already reads ." + key + " files");
        }
        return undo;
    }

    Runnable add(String name, Class<? extends Component> type) {
        if (components.containsKey(name) || components.containsValue(type)) throw new IllegalArgumentException("Component registered twice: " + name);
        components.put(name, type);
        return () -> components.remove(name);
    }

    Runnable add(EditorHost.Item item) {
        items.add(item);
        return () -> items.remove(item);
    }

    Runnable add(PluginMatch.Entry game) {
        if (games.stream().anyMatch(other -> other.id().equals(game.id()))) throw new IllegalArgumentException("Game registered twice: " + game.id());
        games.add(game);
        return () -> games.remove(game);
    }

    /** Runs the code of a plugin that fills a new entity. Whatever it does, the scene can still be saved. */
    public static void fill(Consumer<Entity> code, SceneSerializer serializer, Entity entity) {
        Scene scene = entity.scene();
        try {
            code.accept(entity);
        } catch (Exception | LinkageError | AssertionError | StackOverflowError e) {
            LOG.log(System.Logger.Level.ERROR, "An object of a plugin failed", e);
        }
        for (Entity each : scene.entities()) {
            for (Component component : each.components()) {
                if (serializer.type(component) != null) continue;
                LOG.log(System.Logger.Level.ERROR, "A plugin used a component without registering it: " + component.getClass().getName());
                each.remove(component);
            }
        }
    }
}
