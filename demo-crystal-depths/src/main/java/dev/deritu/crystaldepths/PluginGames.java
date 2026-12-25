package dev.deritu.crystaldepths;

import java.util.function.BiConsumer;
import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.core.EventBus;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.game.PluginGame;
import dev.deritu.blockgine.game.PluginMatch;
import dev.deritu.blockgine.input.InputMap;
import dev.deritu.blockgine.net.Connection;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.Secret;
import dev.deritu.blockgine.plugin.MatchEnded;
import dev.deritu.blockgine.plugin.MatchStarted;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The games that plugins bring: the one that the menu shows and the match on screen. The windows are those of {@link DepthsApp}. */
final class PluginGames {
    private final AssetDatabase assets;
    private final AudioOutput audio;
    private final Path saves;
    private final Map<String, SaveStore> stores = new HashMap<>();
    private final String playerName;
    private final EventBus events;
    private final Things things;
    private List<PluginMatch.Entry> games = List.of();
    private int at;
    private PluginMatch match;
    private PluginGame.Files files;
    /** A new one for each match, so what a game binds never touches the keys of another. */
    private InputMap input;
    private boolean remote, started, ended;
    /** The last one that a server gave, to come back to it. */
    private String token = "";

    PluginGames(AssetDatabase assets, AudioOutput audio, Path saves, String playerName, EventBus events, Things things) {
        this.things = things;
        this.assets = assets;
        this.audio = audio;
        this.saves = saves;
        this.playerName = playerName;
        this.events = events;
    }

    /** After a plugin comes or goes, which only happens in the menu. */
    void refresh() {
        games = assets.extensions().games();
        at = Math.clamp(at, 0, Math.max(0, games.size() - 1));
    }

    int count() {
        return games.size();
    }

    int at() {
        return at;
    }

    /** The one on screen in the menu, or null. */
    PluginMatch.Entry chosen() {
        return games.isEmpty() ? null : games.get(at);
    }

    List<PluginMatch.Entry> entries() {
        return games;
    }

    void choose(int game) {
        at = Math.clamp(game, 0, Math.max(0, games.size() - 1));
    }

    /** {@code address} is null to play alone. Throws {@link IllegalStateException} when the plugin cannot begin. */
    void host(InetAddress address, int port, Secret secret) throws IOException {
        PluginMatch.Entry entry = chosen();
        PluginGame.Files files = files(entry);
        InputMap input = keys(entry);
        begin(PluginMatch.host(entry, files, audio, input, playerName, address, port, secret), files, input, false);
    }

    /** {@code back} returns to the match that was lost, with the same character. */
    void join(Connection connection, boolean back) {
        PluginMatch.Entry entry = chosen();
        PluginGame.Files files = files(entry);
        InputMap input = keys(entry);
        begin(PluginMatch.join(entry, files, audio, input, connection, playerName, back ? token : ""), files, input, true);
    }

    /** With the one of the list of players, which is of the game when it uses it for something. */
    private InputMap keys(PluginMatch.Entry entry) {
        InputMap input = new InputMap();
        DepthsApp.talk(input);
        prepares.accept(input, entry.id());
        return input;
    }

    /** Gets the keys of a match before its game says what they do, with the name of the game. */
    BiConsumer<InputMap, String> prepares = (input, game) -> { };

    private PluginGame.Files files(PluginMatch.Entry entry) {
        // Always the same store, so that a new match finds what the one before is still writing.
        return PluginMatch.files(entry, assets, List.of(DepthsAssets.NAMESPACE), store(entry));
    }

    private SaveStore store(PluginMatch.Entry entry) {
        SaveStore store = stores.get(entry.plugin());
        if (store != null && store.belongs(entry.game())) return store;
        if (store != null) store.finish();
        stores.put(entry.plugin(), store = PluginMatch.saves(entry, saves));
        return store;
    }

    private void begin(PluginMatch next, PluginGame.Files files, InputMap input, boolean remote) {
        leave();
        match = next;
        next.loader(things.loader(), things::version);
        this.files = files;
        this.input = input;
        this.remote = remote;
        started = ended = false;
        next.onEvent(event -> {
            announce();
            events.post(event);
        });
    }

    /** The match on screen, or null. */
    PluginMatch match() {
        return match;
    }

    InputMap input() {
        return input;
    }

    boolean remote() {
        return remote;
    }

    /** A picture that the game draws over its scene, named {@code <plugin id>:<path>}. */
    byte[] picture(String name) {
        return files.assets().read(ResourceId.parse(name));
    }

    void pause(boolean on) {
        match.menu(on);
        input.context(on ? "menu" : "game");
    }

    void frame(float seconds, float width, float height, float mouseX, float mouseY) {
        match.pointer(mouseX, mouseY);
        match.update(seconds, width, height);
        if (match.failed()) return;
        announce();
        if (!match.token().isEmpty()) token = match.token();
        if (match.client().stats().getOrDefault("won", 0f) > 0) end(true);
        else if (match.client().phase() == GameClient.Phase.CLOSED) end(false);
    }

    /** What happened before there was a view arrives together with it, and has to come after this. */
    private void announce() {
        if (started || match.view() == null) return;
        started = true;
        events.post(new MatchStarted(match.entry().id(), remote));
    }

    private void end(boolean won) {
        if (!started || ended) return;
        ended = true;
        events.post(new MatchEnded(won));
    }

    void close() {
        leave();
        stores.values().forEach(SaveStore::finish);
    }

    void leave() {
        if (match == null) return;
        end(false);
        match.close();
        match = null;
        files = null;
        input = null;
    }
}
