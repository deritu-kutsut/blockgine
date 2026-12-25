package dev.deritu.blockgine;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.game.GameView;
import dev.deritu.blockgine.game.PluginGame;
import dev.deritu.blockgine.game.PluginMatch;
import dev.deritu.blockgine.input.InputMap;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.net.NetGame;
import dev.deritu.blockgine.net.PlayerKey;
import dev.deritu.blockgine.net.TcpConnection;
import dev.deritu.blockgine.plugin.Permission;
import dev.deritu.blockgine.plugin.PluginHost;
import dev.deritu.blockgine.plugin.PluginManifest;
import dev.deritu.blockgine.core.EventBus;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.render.LightRig;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.ui.UiPainter;
import java.net.InetAddress;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PluginMatchTest {
    @TempDir
    Path folder;

    /** Everyone walks along a line. */
    private static final class Line implements NetGame {
        final Map<Integer, Float> places = new TreeMap<>();
        final List<GameEvent> events = new ArrayList<>();

        @Override
        public int maxPlayers() {
            return 2;
        }

        @Override
        public void join(int player, String name) {
            places.put(player, 0f);
            events.add(new GameEvent("joined", player, 0, 0, 0, 0));
        }

        @Override
        public void leave(int player) {
            places.remove(player);
        }

        @Override
        public void input(int player, InputCommand command, float seconds) {
            places.merge(player, command.moveX() * seconds, Float::sum);
        }

        @Override
        public void tick(float seconds) {}

        @Override
        public List<EntityState> entities() {
            return places.entrySet().stream().map(e -> new EntityState(e.getKey(), "walker", e.getValue(), 0, 0, 0, 0, "idle", 0, 1)).toList();
        }

        @Override
        public Map<String, Float> stats(int player) {
            return Map.of("place", places.get(player));
        }

        @Override
        public List<GameEvent> drainEvents() {
            List<GameEvent> all = List.copyOf(events);
            events.clear();
            return all;
        }
    }

    private static final class Watching implements GameView {
        final Camera camera = new Camera();
        final LightRig lights = new LightRig();
        final List<String> heard = new ArrayList<>();
        boolean breaks, deaf;

        @Override
        public void bind(InputMap input) {
            input.bind("game", "go", "key.d");
        }

        @Override
        public void input(InputMap input, GameClient client, float x, float y, float width, float height) {
            client.input(input.down("go") ? 1 : 0, 0, 0, 0);
        }

        @Override
        public void update(GameClient client, float seconds) {
            if (breaks) throw new NoClassDefFoundError("gone");
        }

        @Override
        public void event(GameEvent event) {
            if (deaf) throw new IllegalArgumentException("what?");
            heard.add(event.name());
        }

        @Override
        public void drawInterface(UiPainter painter, GameClient client, float width, float height) {}

        @Override
        public Camera camera() {
            return camera;
        }

        @Override
        public LightRig lights() {
            return lights;
        }

        @Override
        public float time() {
            return 0;
        }

        @Override
        public List<RenderQueue> still() {
            return List.of();
        }

        @Override
        public RenderQueue draw() {
            return new RenderQueue();
        }
    }

    private static final PluginGame GAME = new PluginGame() {
        @Override
        public NetGame rules(Files files) {
            return new Line();
        }

        @Override
        public GameView view(Files files, AudioOutput audio) {
            return new Watching();
        }
    };

    private final AssetDatabase assets = new AssetDatabase();
    private final PluginHost host = new PluginHost(assets, new EventBus());

    private PluginMatch.Entry entry(String version, PluginGame game) {
        host.unload("walk");
        host.add(new PluginManifest("walk", "Walk", version, "0.1.0", "x", List.of(), List.of(Permission.GAMES)), context -> context.addGame("line", "The line", game), Set.of(Permission.GAMES));
        return assets.extensions().games().getFirst();
    }

    private PluginGame.Files files(PluginMatch.Entry entry) {
        return PluginMatch.files(entry, assets, List.of(), folder);
    }

    private static InputMap going() {
        InputMap input = new InputMap();
        input.press("key.d");
        return input;
    }

    private static void run(int ticks, PluginMatch... matches) {
        for (int i = 0; i < ticks; i++) for (PluginMatch match : matches) match.update(1 / 30f, 100, 100);
    }

    @Test
    void theGameOfAPluginIsPlayedAlone() throws Exception {
        var entry = entry("1", GAME);
        assertEquals("walk:line", entry.id());
        try (PluginMatch match = PluginMatch.host(entry, files(entry), AudioOutput.SILENT, going(), "One", null, 0)) {
            run(60, match);
            assertTrue(match.client().stats().get("place") > 1);
            assertEquals(List.of("joined"), ((Watching) match.view()).heard, "what came before the view is not lost");
            match.menu(true);
            run(3, match);
            float place = match.client().stats().get("place");
            run(20, match);
            assertEquals(place, match.client().stats().get("place"), 0.0001, "the menu stops the character");
        }
        host.unload("walk");
        assertTrue(assets.extensions().games().isEmpty());
    }

    @Test
    void itsViewIsMadeApartAndAgainWithOtherResourcePacks() throws Exception {
        var entry = entry("1", GAME);
        List<Runnable> work = new ArrayList<>();
        int[] packs = {0};
        try (PluginMatch match = PluginMatch.host(entry, files(entry), AudioOutput.SILENT, going(), "One", null, 0)) {
            match.loader(work::add, () -> packs[0]);
            run(60, match);
            assertNull(match.view());
            assertEquals(1, work.size());
            work.removeFirst().run();
            run(30, match);
            GameView first = match.view();
            assertEquals(List.of("joined"), ((Watching) first).heard);
            float place = match.client().stats().get("place");
            assertTrue(place > 0 && place < 1.2f, "the match waited for its view: " + place);
            packs[0]++;
            run(10, match);
            assertSame(first, match.view(), "the old one is seen until there is another");
            work.removeFirst().run();
            run(10, match);
            assertNotSame(first, match.view());
            assertSame(first, match.last());
            assertTrue(match.client().stats().get("place") > place, "the match goes on");
            assertTrue(work.isEmpty());
        }
    }

    @Test
    void othersJoinWithTheSameVersionOnly() throws Exception {
        var entry = entry("1", GAME);
        var newer = new PluginMatch.Entry(entry.id(), entry.title(), "2", GAME);
        InetAddress here = InetAddress.getLoopbackAddress();
        try (PluginMatch match = PluginMatch.host(entry, files(entry), AudioOutput.SILENT, new InputMap(), "One", here, 0);
                PluginMatch guest = PluginMatch.join(entry, files(entry), AudioOutput.SILENT, going(), TcpConnection.connect(match.invitation(), PlayerKey.random(), 1000), "Two", "");
                PluginMatch other = PluginMatch.join(newer, files(entry), AudioOutput.SILENT, going(), TcpConnection.connect(match.invitation(), PlayerKey.random(), 1000), "Three", "")) {
            for (int i = 0; i < 300 && (guest.client().entities().size() < 2 || other.client().closeReason().isEmpty()); i++) {
                run(1, match, guest, other);
                Thread.sleep(5);
            }
            assertEquals(2, guest.client().entities().size());
            assertTrue(other.client().closeReason().startsWith("Different version"), other.client().closeReason());
            assertNull(other.view());
        }
    }

    @Test
    void aGameThatFailsOnlyEndsItsMatch() throws Exception {
        var entry = entry("1", GAME);
        PluginMatch match = PluginMatch.host(entry, files(entry), AudioOutput.SILENT, new InputMap(), "One", null, 0);
        run(10, match);
        ((Watching) match.view()).breaks = true;
        run(3, match);
        assertTrue(match.failed());
        assertNull(match.view());
        InputMap input = new InputMap();
        PluginMatch second = PluginMatch.host(entry, files(entry), AudioOutput.SILENT, input, "One", InetAddress.getLoopbackAddress(), 0);
        run(10, second);
        ((Watching) second.view()).deaf = true;
        try (PluginMatch guest = PluginMatch.join(entry, files(entry), AudioOutput.SILENT, new InputMap(), TcpConnection.connect(second.invitation(), PlayerKey.random(), 1000), "Two", "")) {
            for (int i = 0; i < 300 && !second.failed(); i++) {
                run(1, second, guest);
                Thread.sleep(5);
            }
        }
        assertTrue(second.failed(), "it is the plugin that failed, not the network");
        var broken = entry("1", new PluginGame() {
            @Override
            public NetGame rules(Files files) {
                throw new StackOverflowError();
            }

            @Override
            public GameView view(Files files, AudioOutput audio) {
                return null;
            }
        });
        assertThrows(IllegalStateException.class, () -> PluginMatch.host(broken, files(broken), AudioOutput.SILENT, new InputMap(), "One", null, 0));
    }

    @Test
    void aGameNeedsThePermission() {
        assertThrows(SecurityException.class, () -> host.add(new PluginManifest("walk", "Walk", "1", "0.1.0", "x", List.of(), List.of()), context -> context.addGame("line", "The line", GAME), Set.of()));
    }
}
