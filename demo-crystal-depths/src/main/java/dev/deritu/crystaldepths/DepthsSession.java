package dev.deritu.crystaldepths;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.AssetException;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.net.AssetCache;
import dev.deritu.blockgine.net.AssetManifest;
import dev.deritu.blockgine.net.Connection;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.Invitation;
import dev.deritu.blockgine.net.LocalConnection;
import dev.deritu.blockgine.net.Secret;
import dev.deritu.blockgine.net.TcpListener;
import dev.deritu.blockgine.scene.Scene;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import dev.deritu.blockgine.scene.ModelRenderer;
import java.util.TreeSet;
import java.util.Set;
import java.util.Map;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.function.Consumer;

/** One player in one match. It carries its own server when playing alone or hosting. */
public final class DepthsSession implements AutoCloseable {
    public static final int TICK_RATE = 30, PORT = 25580;

    private final GameClient client;
    private final HeroPredictor predictor;
    private final GameServer server;
    /** The match that this computer runs, or null when it only joins. */
    private final CrystalDepthsGame game;
    private final TcpListener listener;
    private float pending;
    private byte[] levelFile;
    private Scene level;
    private Rooms rooms;
    private Goal goal;
    private boolean altar;
    private final AssetDatabase assets;
    private final Map<String, byte[]> received = new HashMap<>();
    private AssetDatabase joined;

    private DepthsSession(AssetDatabase assets, Connection connection, String name, String token, AssetCache cache, CrystalDepthsGame game, GameServer server,
            TcpListener listener) {
        this.assets = assets;
        predictor = new HeroPredictor(this::level);
        client = new GameClient(connection, CrystalDepthsGame.VERSION, name, token, predictor, store(assets, cache));
        this.game = game;
        this.server = server;
        this.listener = listener;
    }

    /** The same with a secret for this match only. */
    public static DepthsSession host(AssetDatabase assets, String name, Progress progress, Consumer<Progress> save, InetAddress address, int port) throws IOException {
        return host(assets, name, progress, save, address, port, Secret.random());
    }

    /** {@code address} is null to play alone. Otherwise others can join through it, with the {@code secret}. */
    public static DepthsSession host(AssetDatabase assets, String name, Progress progress, Consumer<Progress> save, InetAddress address, int port, Secret secret) throws IOException {
        List<AssetManifest.Entry> manifest = new ArrayList<>(manifest(assets));
        // Whoever makes the game may change the HUD while others join, so what the server gives is the copy that it announced.
        Map<String, byte[]> look = address == null ? Map.of() : GameScreens.shared(assets);
        // Nobody needs it to play: a guest that cannot use it has the normal one.
        look.forEach((path, bytes) -> manifest.add(new AssetManifest.Entry(new ResourceId(DepthsAssets.PROJECT, path).toString(), 1, AssetDatabase.hash(bytes), bytes.length, false)));
        AssetDatabase given = new AssetDatabase(assets.extensions());
        given.mount(DepthsAssets.NAMESPACE, path -> assets.read(DepthsAssets.id(path)));
        given.mount(DepthsAssets.PROJECT, path -> look.containsKey(path) ? look.get(path) : assets.read(new ResourceId(DepthsAssets.PROJECT, path)));
        CrystalDepthsGame game = CrystalDepthsGame.open(assets, progress, save);
        game.host(name);
        game.alone = address == null;
        // The first time takes a while, which would be a stop when the first room is saved.
        game.moment();
        GameServer server = new GameServer(game, TICK_RATE, given, manifest);
        TcpListener listener = address == null ? null : new TcpListener(address, port, secret);
        // With -Dblockgine.lag=<milliseconds in each direction> whoever plays alone sees what a guest far away sees.
        int lag = Math.clamp(Integer.getInteger("blockgine.lag", 0), 0, 2000);
        LocalConnection[] pair = LocalConnection.pair(System::currentTimeMillis, lag, lag / 4);
        server.accept(pair[0]);
        DepthsSession session = new DepthsSession(assets, pair[1], name, "", null, game, server, listener);
        // The server is here, so its level is known before it says so.
        session.levelFile = assets.read(ResourceId.parse(Level.SCENE));
        session.level();
        return session;
    }

    public static DepthsSession join(AssetDatabase assets, Connection connection, String name, String token, AssetCache cache) {
        return new DepthsSession(assets, connection, name, token, cache, null, null, null);
    }

    /** The level decides collisions, so both ends must have the very same file. */
    static List<AssetManifest.Entry> manifest(AssetDatabase assets) {
        Set<ResourceId> shared = new TreeSet<>();
        Scene level = DepthsAssets.level(assets);
        // An own item without its model looks like one of Minecraft, so the match goes on without it.
        for (GameItem item : level.all(GameItem.class)) for (String model : OwnLooks.models(item)) {
            try {
                ResourceId id = ResourceId.parse(model);
                if (!id.namespace().equals(DepthsAssets.PROJECT)) continue;
                assets.model(id);
                shared.add(id);
                shared.addAll(assets.entry(id).dependencies());
            } catch (RuntimeException e) {
                System.getLogger("CrystalDepths").log(System.Logger.Level.WARNING, "An item stays without its model " + model, e);
            }
        }
        for (ModelRenderer renderer : level.all(ModelRenderer.class)) {
            ResourceId id = ResourceId.parse(renderer.model);
            // The rest comes with the game, so everyone has it.
            if (!id.namespace().equals(DepthsAssets.PROJECT)) continue;
            shared.add(id);
            assets.model(id);
            shared.addAll(assets.entry(id).dependencies());
        }
        List<ResourceId> required = new ArrayList<>(shared);
        required.add(ResourceId.parse(Level.SCENE));
        return AssetManifest.of(assets, required, List.of());
    }

    /** The resources of the match: the ones of the game and, when joining, the ones the host made. */
    public AssetDatabase assets() {
        if (received.isEmpty()) return assets;
        if (joined == null) {
            joined = new AssetDatabase(assets.extensions());
            joined.mount(DepthsAssets.NAMESPACE, path -> assets.read(DepthsAssets.id(path)));
            joined.mount(DepthsAssets.PROJECT, received::get);
        }
        return joined;
    }

    /** The level of the server, or null while it is not known yet. */
    public Scene level() {
        if (level == null && levelFile != null) {
            level = Level.serializer(assets.extensions()).read(new String(levelFile, StandardCharsets.UTF_8));
            // The server already refused a level with two.
            goal = level.all(Goal.class).stream().findFirst().orElse(null);
            altar = level.all(Spawner.class).stream().anyMatch(spawner -> "altar".equals(spawner.kind));
        }
        return level;
    }

    /** What the level asks for, or null if it only has the crystal or is not known yet. */
    public Goal goal() {
        level();
        return goal;
    }

    boolean hasAltar() {
        level();
        return altar;
    }

    /** Null while the level is not known. */
    public Rooms rooms() {
        if (rooms == null && level() != null) rooms = Rooms.of(level());
        return rooms;
    }

    private GameClient.AssetStore store(AssetDatabase assets, AssetCache cache) {
        return new GameClient.AssetStore() {
            @Override
            public boolean has(AssetManifest.Entry entry) {
                byte[] bytes = null;
                try {
                    ResourceId id = ResourceId.parse(entry.id());
                    if (assets.register(id).hash().equals(entry.hash())) bytes = assets.read(id);
                } catch (IllegalArgumentException | AssetException e) {
                    // Not one of ours: it has to come from the server.
                }
                if (bytes == null && cache != null) bytes = cache.get(entry.hash());
                if (bytes != null) keep(entry, bytes);
                return bytes != null;
            }

            @Override
            public void put(AssetManifest.Entry entry, byte[] bytes) {
                if (cache != null) cache.put(entry.hash(), bytes);
                keep(entry, bytes);
            }

            private void keep(AssetManifest.Entry entry, byte[] bytes) {
                if (entry.id().equals(Level.SCENE)) levelFile = bytes;
                ResourceId id = ResourceId.parse(entry.id());
                if (server == null && id.namespace().equals(DepthsAssets.PROJECT)) received.put(id.path(), bytes);
            }
        };
    }

    public GameClient client() {
        return client;
    }

    HeroPredictor predictor() {
        return predictor;
    }

    /** Takes a player out for the rest of the match. Only the computer that runs it can. */
    boolean remove(int player) {
        return server != null && server.remove(player);
    }

    /** The port others use to join, or 0. */
    public int port() {
        return listener == null ? 0 : listener.port();
    }

    /** What others need to join, or null. */
    public Invitation invitation() {
        return listener == null ? null : listener.invitation();
    }

    public void onEvent(Consumer<GameEvent> events) {
        client.onEvent(events);
    }

    /** Whether the match runs here and nobody else can come in. */
    boolean alone() {
        return server != null && listener == null;
    }

    /** Runs whole ticks. {@code input} sends the commands of one tick. */
    public void update(float seconds, Runnable input) {
        pending = Math.min(pending + seconds, 0.25f);
        client.advance(seconds);
        float step = 1f / TICK_RATE;
        while (pending >= step) {
            pending -= step;
            client.poll();
            if (client.phase() == GameClient.Phase.PLAYING) input.run();
            if (server == null) continue;
            if (listener != null) for (Connection joined; (joined = listener.poll()) != null; ) server.accept(joined);
            server.tick();
        }
    }

    /** The one of the match, also for whoever joined. */
    Difficulty difficulty() {
        return game != null ? game.difficulty() : Difficulty.of(client.stats());
    }

    /** Those that this player may change to. Only the computer that runs the match can, and a level may say which ones. */
    List<Difficulty> difficulties() {
        return game == null ? List.of() : game.difficulties();
    }

    void difficulty(Difficulty chosen) {
        if (game != null) game.difficulty(chosen);
    }

    /** The signals that went out in the match of this computer, in their order. */
    List<String> gone() {
        return game == null ? List.of() : game.gone();
    }

    @Override
    public void close() {
        close("The host left");
    }

    /** The match failed: the next one begins at the door of the room, or it could fail again and again. */
    void forget() {
        if (game != null) game.forget();
    }

    /** {@code reason} is what the players who joined read. */
    void close(String reason) {
        if (game != null) game.keep();
        client.close("Left the match");
        if (server != null) server.close(reason);
        if (listener == null) return;
        try {
            listener.close();
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
