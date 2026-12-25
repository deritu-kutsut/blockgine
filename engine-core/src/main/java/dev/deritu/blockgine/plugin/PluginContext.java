package dev.deritu.blockgine.plugin;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.AssetException;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.asset.ModelImporter;
import dev.deritu.blockgine.core.EventBus;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.editor.EditorHost;
import dev.deritu.blockgine.game.PluginGame;
import dev.deritu.blockgine.game.PluginMatch;
import dev.deritu.blockgine.logic.SignalUser;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** The engine as a plugin sees it. Everything it registers is undone when the plugin is disabled. */
public final class PluginContext {
    private static final System.Logger LOG = System.getLogger("Blockgine/Plugins");

    private final PluginManifest manifest;
    /** Its class says whose time counts, whatever it gives to the engine. */
    private final Class<?> plugin;
    private final AssetDatabase assets;
    private final EventBus events;
    private final List<Runnable> undo = new ArrayList<>();

    PluginContext(PluginManifest manifest, Plugin plugin, AssetDatabase assets, EventBus events) {
        this.manifest = manifest;
        this.plugin = plugin.getClass();
        this.assets = assets;
        this.events = events;
    }

    /** Adds a kind of model file, for the editor and the matches. The formats of the engine cannot be replaced. */
    public void addImporter(ModelImporter importer) {
        require(Permission.IMPORTERS);
        List<String> extensions = Meter.load(plugin, () -> List.copyOf(importer.extensions()));
        for (String extension : extensions) if (assets.imports(extension)) throw new IllegalArgumentException("There is already something that reads ." + extension + " files");
        undo.add(assets.extensions().add(new ModelImporter() {
            @Override
            public List<String> extensions() {
                return extensions;
            }

            /** Those who load a model expect this exception and no other kind of failure. */
            @Override
            public ModelData load(String name, byte[] file, Siblings siblings) {
                try {
                    return Meter.load(plugin, () -> importer.load(name, file, siblings));
                } catch (AssetException e) {
                    throw e;
                } catch (Exception | LinkageError | AssertionError | StackOverflowError e) {
                    throw new AssetException("The plugin " + manifest.id() + " cannot read " + name, e);
                }
            }
        }));
    }

    /**
     * Listens to {@link MatchStarted}, {@link MatchEnded} and {@link dev.deritu.blockgine.net.GameEvent}, on the thread that
     * draws the game. One that throws is reported and not called again.
     */
    public <T> void on(Class<T> type, Consumer<? super T> listener) {
        require(Permission.EVENTS);
        Runnable[] remove = new Runnable[1];
        remove[0] = events.on(type, event -> {
            try {
                Meter.run(plugin, () -> listener.accept(event));
            } catch (Exception | LinkageError | AssertionError | StackOverflowError e) {
                LOG.log(System.Logger.Level.ERROR, "Plugin " + manifest.id() + " failed on " + type.getSimpleName() + " and will not hear it again", e);
                remove[0].run();
            }
        });
        undo.add(remove[0]);
    }

    public byte[] readAsset(ResourceId id) {
        require(Permission.READ_ASSETS);
        return assets.read(id);
    }

    /**
     * Lets scenes use a component, saved as {@code <plugin id>:<name>}. It needs a constructor without arguments, and the
     * editor shows its public fields of the types float, int, boolean and String. With {@link SignalUser} the editor knows
     * its signals, and with {@link dev.deritu.blockgine.logic.ServerComponent} it acts in the matches. Everyone in a match
     * needs the plugin, because each computer reads the scene.
     */
    public void addComponent(String name, Class<? extends Component> type) {
        require(Permission.COMPONENTS);
        if (name == null || !name.matches("[a-z0-9_-]{1,32}")) throw new IllegalArgumentException("Invalid component name: " + name);
        String full = manifest.id() + ":" + name;
        if (manifest.contained() && Meter.of(type) == null) throw new IllegalArgumentException(type.getName() + " is not a class of this plugin");
        try {
            type.getDeclaredConstructor();
        } catch (NoSuchMethodException e) {
            // Without one Gson makes it anyway, with its fields empty.
            throw new IllegalArgumentException(type.getName() + " needs a constructor without arguments");
        }
        // Once around, so that one that cannot be made or saved fails here and not in the middle of the editor.
        SceneSerializer probe = new SceneSerializer().register(full, type);
        Scene scene = new Scene();
        Component component = scene.create("probe").add(probe.create(full));
        if (!full.equals(probe.type(component))) throw new IllegalArgumentException(type.getName() + " is already a component of the engine");
        probe.read(probe.write(scene));
        if (component instanceof SignalUser user) {
            user.sends();
            user.hears();
            user.rename(Map.of());
        }
        undo.add(assets.extensions().add(full, type));
    }

    /** Adds something to place to the palette of the editor. {@code fill} prepares the new entity, with components of the engine or added before. */
    public void addItem(String name, Consumer<Entity> fill) {
        require(Permission.COMPONENTS);
        if (name == null || name.isBlank() || name.length() > 40) throw new IllegalArgumentException("Invalid name of an object: " + name);
        undo.add(assets.extensions().add(new EditorHost.Item(manifest.name(), name, entity -> Meter.run(plugin, () -> fill.accept(entity)))));
    }

    /**
     * Adds a whole game to the menu. {@code title} is what people see. The network refuses players whose plugin has another
     * version, so change it whenever the rules or what they send change.
     */
    public void addGame(String name, String title, PluginGame game) {
        require(Permission.GAMES);
        if (name == null || !name.matches("[a-z0-9_-]{1,32}")) throw new IllegalArgumentException("Invalid name of a game: " + name);
        if (title == null || title.isBlank() || title.length() > 40 || title.chars().anyMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.FORMAT)) {
            throw new IllegalArgumentException("Invalid title of a game: " + title);
        }
        undo.add(assets.extensions().add(new PluginMatch.Entry(manifest.id() + ":" + name, title.strip(), manifest.version(), java.util.Objects.requireNonNull(game))));
    }

    private void require(Permission permission) {
        if (!manifest.permissions().contains(permission)) {
            throw new SecurityException("Plugin " + manifest.id() + " did not ask for the permission " + permission);
        }
    }

    void undoAll() {
        for (int i = undo.size() - 1; i >= 0; i--) undo.get(i).run();
        undo.clear();
    }
}
