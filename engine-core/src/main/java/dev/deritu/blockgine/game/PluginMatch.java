package dev.deritu.blockgine.game;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.input.InputMap;
import dev.deritu.blockgine.net.AssetManifest;
import dev.deritu.blockgine.net.Connection;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.net.Invitation;
import dev.deritu.blockgine.net.LocalConnection;
import dev.deritu.blockgine.net.NetGame;
import dev.deritu.blockgine.net.Secret;
import dev.deritu.blockgine.net.TcpListener;
import dev.deritu.blockgine.plugin.Meter;
import dev.deritu.blockgine.ui.UiPainter;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.IntSupplier;

/**
 * One player in a match of a {@link PluginGame}, with the server inside when playing alone or hosting. The code of the plugin
 * may fail in any way: then the match is over and {@link #failed()} says so, but nothing reaches the platform.
 */
public final class PluginMatch implements AutoCloseable {
    public static final int TICK_RATE = 30;
    private static final System.Logger LOG = System.getLogger("Blockgine/Plugins");

    /** A game as the menus see it. {@code id} is {@code <plugin id>:<name>}, and {@code version} the one of the plugin. */
    public record Entry(String id, String title, String version, PluginGame game) {
        public String plugin() {
            return id.substring(0, id.indexOf(':'));
        }

        /** Both ends need the same plugin, because each one runs its half. */
        String net() {
            return "plugin " + id + " " + version;
        }
    }

    private final Entry entry;
    private final PluginGame.Files files;
    private final AudioOutput audio;
    private final InputMap input;
    private final GameServer server;
    private final TcpListener listener;
    private final GameClient client;
    private final List<GameEvent> early = new ArrayList<>();
    private Consumer<GameEvent> heard = event -> {};
    private GameView view, last;
    /** Another view on its way: the first one, or the same with other resource packs. */
    private CompletableFuture<GameView> coming;
    private Executor loader = Runnable::run;
    private IntSupplier packs = () -> 0;
    private int version;
    /** The one of the view, which is not made until the match begins. */
    private GameClient.Predictor predictor;
    private EntityState self;
    private float pending, pointerX, pointerY, width = 1, height = 1;
    private boolean menu, failed, closed;

    private PluginMatch(Entry entry, PluginGame.Files files, AudioOutput audio, InputMap input, Connection connection, String name, String token, GameServer server, TcpListener listener) {
        this.entry = entry;
        this.files = files;
        this.audio = audio;
        this.input = input;
        this.server = server;
        this.listener = listener;
        client = new GameClient(connection, entry.net(), name, token, new Following(), new GameClient.AssetStore() {
            /** Everything comes in the jar. */
            @Override
            public boolean has(AssetManifest.Entry file) {
                return true;
            }

            @Override
            public void put(AssetManifest.Entry file, byte[] bytes) {}
        });
        client.onEvent(event -> {
            if (view == null) {
                if (early.size() < 1000) early.add(event);
            } else {
                // Here and not further out, where the client would take it for bad data of the server.
                guard(() -> happened(event));
            }
        });
    }

    /**
     * The files of a game. {@code shared} are the ones of the program, which stay readable under their own names, and
     * {@code saves} the folder with the saves of everything.
     */
    public static PluginGame.Files files(Entry entry, AssetDatabase shared, List<String> namespaces, Path saves) {
        return files(entry, shared, namespaces, saves(entry, saves));
    }

    /** The saves of a plugin, in its own folder of {@code saves}. */
    public static SaveStore saves(Entry entry, Path saves) {
        return SaveStore.of(entry.game, saves.resolve("plugin-" + entry.plugin()));
    }

    /** The same with a store that lasts longer than the match. */
    public static PluginGame.Files files(Entry entry, AssetDatabase shared, List<String> namespaces, SaveStore saves) {
        AssetDatabase assets = new AssetDatabase(shared.extensions());
        for (String namespace : namespaces) assets.mount(namespace, path -> shared.read(new dev.deritu.blockgine.core.ResourceId(namespace, path)));
        assets.mount(entry.plugin(), AssetDatabase.classpath(entry.game.getClass(), "/assets"));
        return new PluginGame.Files(assets, saves);
    }

    /** The same with a secret for this match only. */
    public static PluginMatch host(Entry entry, PluginGame.Files files, AudioOutput audio, InputMap input, String name, InetAddress address, int port) throws IOException {
        return host(entry, files, audio, input, name, address, port, Secret.random());
    }

    /** {@code address} is null to play alone. Only those with the {@code secret} can join. Throws {@link IllegalStateException} when the plugin cannot begin. */
    public static PluginMatch host(Entry entry, PluginGame.Files files, AudioOutput audio, InputMap input, String name, InetAddress address, int port, Secret secret) throws IOException {
        NetGame rules;
        try {
            rules = new Rules(entry, Meter.load(entry.game, () -> java.util.Objects.requireNonNull(entry.game.rules(files), "no rules")));
        } catch (Exception | LinkageError | AssertionError | StackOverflowError e) {
            throw new IllegalStateException("The game " + entry.id + " cannot begin", e);
        }
        TcpListener listener = address == null ? null : new TcpListener(address, port, secret);
        GameServer server = new GameServer(rules, TICK_RATE, files.assets(), List.of());
        LocalConnection[] pair = LocalConnection.pair();
        server.accept(pair[0]);
        return new PluginMatch(entry, files, audio, input, pair[1], name, "", server, listener);
    }

    /** {@code token} is the {@link #token()} of a lost match, to come back to it, or empty. */
    public static PluginMatch join(Entry entry, PluginGame.Files files, AudioOutput audio, InputMap input, Connection connection, String name, String token) {
        return new PluginMatch(entry, files, audio, input, connection, name, token, null, null);
    }

    public Entry entry() {
        return entry;
    }

    public GameClient client() {
        return client;
    }

    public String token() {
        return client.token();
    }

    /** The port others use to join, or 0. */
    public int port() {
        return listener == null ? 0 : listener.port();
    }

    /** Takes a player out for the rest of the match. Only the computer that runs it can. */
    public boolean remove(int player) {
        return server != null && server.remove(player);
    }

    /** What others need to join, or null. */
    public Invitation invitation() {
        return listener == null ? null : listener.invitation();
    }

    /** What to draw, or null before the match begins and after a failure. */
    public GameView view() {
        return failed ? null : view;
    }

    public boolean failed() {
        return failed;
    }

    /** The view before {@link #view()}, or null. It can still be drawn while the new one goes to the graphics card. */
    public GameView last() {
        return last;
    }

    /** {@code loader} makes the views, so that the screen does not stop, and with another number of {@code packs} the game needs a new one. */
    public void loader(Executor loader, IntSupplier packs) {
        this.loader = loader;
        this.packs = packs;
        version = packs.getAsInt();
    }

    /** Whoever else wants to hear what happens. */
    public void onEvent(Consumer<GameEvent> listener) {
        heard = listener;
    }

    /** While a menu covers the match, the character stands still. */
    public void menu(boolean open) {
        menu = open;
    }

    public void pointer(float x, float y) {
        pointerX = x;
        pointerY = y;
    }

    /** One picture: whole ticks of the match and then the view. */
    public void update(float seconds, float screenWidth, float screenHeight) {
        if (failed || closed) return;
        width = screenWidth;
        height = screenHeight;
        guard(() -> {
            if (coming != null && coming.isDone()) arrive();
            if (view != null && version != packs.getAsInt()) load();
            // Alone nobody misses anything while the view is made.
            if (server != null && view == null && coming != null) return;
            pending = Math.min(pending + seconds, 0.25f);
            client.advance(seconds);
            float step = 1f / TICK_RATE;
            while (pending >= step) {
                pending -= step;
                client.poll();
                if (client.phase() == GameClient.Phase.PLAYING) play();
                if (server == null) continue;
                if (listener != null) for (Connection joined; (joined = listener.poll()) != null; ) server.accept(joined);
                server.tick();
            }
            if (view != null) view.update(client, seconds);
        });
    }

    private void play() {
        if (view == null && coming == null) load();
        if (view == null) {
            if (!coming.isDone()) return;
            arrive();
        }
        if (menu) client.input(0, 0, self == null ? 0 : self.yaw(), 0);
        else view.input(input, client, pointerX, pointerY, width, height);
        input.endFrame();
    }

    private void load() {
        version = packs.getAsInt();
        coming = CompletableFuture.supplyAsync(() -> Meter.load(entry.game, () -> java.util.Objects.requireNonNull(entry.game.view(files, audio), "no view")), loader);
    }

    private void arrive() {
        GameView made;
        try {
            made = coming.join();
        } finally {
            coming = null;
        }
        last = view;
        made.bind(input);
        predictor = made.predictor();
        view = made;
        // It starts where the character is, and not where the first snapshot put it.
        if (last != null && predictor != null && self != null) predictor.reset(self, client.stats());
        early.forEach(this::happened);
        early.clear();
    }

    private void happened(GameEvent event) {
        view.event(event);
        heard.accept(event);
    }

    public void drawInterface(UiPainter painter) {
        if (view() != null) guard(() -> view.drawInterface(painter, client, width, height));
    }

    /** The code of a plugin also runs while the platform draws. */
    public void guard(Runnable code) {
        if (failed) return;
        try {
            Meter.run(entry.game, code);
        } catch (Exception | LinkageError | AssertionError | StackOverflowError e) {
            LOG.log(System.Logger.Level.ERROR, "The game " + entry.id + " failed", e);
            failed = true;
            close("The match had an error and was closed");
        }
    }

    @Override
    public void close() {
        close("The host left");
    }

    private void close(String reason) {
        if (closed) return;
        closed = true;
        client.close("Left the match");
        if (server != null) server.close(reason);
        if (listener == null) return;
        try {
            listener.close();
        } catch (IOException e) {
            LOG.log(System.Logger.Level.WARNING, "Could not close the port", e);
        }
    }

    /** The own character follows the server until the view, which comes later than the client, says how it moves. */
    private final class Following implements GameClient.Predictor {
        @Override
        public void world(List<EntityState> entities) {
            if (predictor != null) guard(() -> predictor.world(entities));
        }

        @Override
        public void reset(EntityState state) {
            self = state;
            if (predictor != null) guard(() -> predictor.reset(state));
        }

        @Override
        public void reset(EntityState state, Map<String, Float> stats) {
            self = state;
            if (predictor != null) guard(() -> predictor.reset(state, stats));
        }

        @Override
        public void apply(InputCommand command, float seconds) {
            if (predictor != null) guard(() -> predictor.apply(command, seconds));
        }

        @Override
        public EntityState state(EntityState base) {
            return predictor == null ? base : predictor.state(base);
        }
    }

    /** The rules of the plugin with the version of the plugin. */
    private record Rules(Entry entry, NetGame game) implements NetGame {
        @Override
        public String version() {
            return entry.net();
        }

        @Override
        public int maxPlayers() {
            return Math.clamp(Meter.get(game, game::maxPlayers), 1, 32);
        }

        @Override
        public void join(int player, String name) {
            game.join(player, name);
        }

        @Override
        public void join(int player, String name, String key) {
            game.join(player, name, key);
        }

        @Override
        public void leave(int player) {
            try {
                Meter.run(game, () -> game.leave(player));
            } catch (Exception | LinkageError | AssertionError | StackOverflowError e) {
                // It also runs while the match closes, when the other players still have to hear why.
                LOG.log(System.Logger.Level.ERROR, "The game " + entry.id + " failed when a player left", e);
            }
        }

        @Override
        public void delay(int player, int ticks) {
            game.delay(player, ticks);
        }

        @Override
        public void away(int player, boolean away) {
            game.away(player, away);
        }

        @Override
        public void input(int player, InputCommand command, float seconds) {
            game.input(player, command, seconds);
        }

        @Override
        public void tick(float seconds) {
            game.tick(seconds);
        }

        @Override
        public List<EntityState> entities() {
            return game.entities();
        }

        @Override
        public Map<String, Float> stats(int player) {
            return game.stats(player);
        }

        @Override
        public List<GameEvent> drainEvents() {
            return game.drainEvents();
        }
    }
}
