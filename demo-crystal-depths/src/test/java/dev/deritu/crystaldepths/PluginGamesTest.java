package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.game.GameView;
import dev.deritu.blockgine.game.PluginGame;
import dev.deritu.blockgine.input.InputMap;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.net.NetGame;
import dev.deritu.blockgine.plugin.MatchEnded;
import dev.deritu.blockgine.plugin.MatchStarted;
import dev.deritu.blockgine.plugin.Plugin;
import dev.deritu.blockgine.plugin.PluginContext;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.render.LightRig;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.RenderView;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.net.Secret;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The games of plugins as a player meets them: from the button of the menu until coming back to it. */
class PluginGamesTest {
    private static final float W = 1280, H = 720;
    private static final List<Object> HEARD = new ArrayList<>();
    /** Where the game must fail next, or empty. */
    private static String breaks = "";

    private static void step(String where) {
        if (breaks.equals(where)) throw new NoClassDefFoundError(where);
    }

    /** Everyone walks along a line, and wins at 2. */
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
            step("leaving");
            places.remove(player);
        }

        @Override
        public void input(int player, InputCommand command, float seconds) {
            places.merge(player, command.moveX() * seconds, Float::sum);
        }

        @Override
        public void tick(float seconds) {
            step("tick");
        }

        @Override
        public List<EntityState> entities() {
            return places.entrySet().stream().map(e -> new EntityState(e.getKey(), "walker", e.getValue(), 0, 0, 0, 0, "idle", 0, 1)).toList();
        }

        @Override
        public Map<String, Float> stats(int player) {
            return Map.of("place", places.get(player), "won", places.get(player) > 2 ? 1f : 0f);
        }

        @Override
        public List<GameEvent> drainEvents() {
            List<GameEvent> all = List.copyOf(events);
            events.clear();
            return all;
        }
    }

    private static final class Watching implements GameView {
        private final Camera camera = new Camera();
        private final LightRig lights = new LightRig();

        @Override
        public void bind(InputMap input) {
            step("bind");
            // The same name and another key than in Crystal Depths.
            input.bind("game", "right", "key.x");
        }

        @Override
        public void input(InputMap input, GameClient client, float x, float y, float width, float height) {
            client.input(input.down("right") ? 1 : 0, 0, 0, 0);
        }

        @Override
        public void update(GameClient client, float seconds) {
            step("update");
        }

        @Override
        public void event(GameEvent event) {}

        @Override
        public void drawInterface(UiPainter painter, GameClient client, float width, float height) {
            step("interface");
            painter.text("Place " + Math.round(client.stats().getOrDefault("place", 0f)), 0, 0, 100, 20, 20, -1, false, 0, 0);
        }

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
            step("draw");
            return new RenderQueue();
        }
    }

    public static class Walk implements Plugin {
        @Override
        public void enable(PluginContext context) {
            PluginGame game = new PluginGame() {
                @Override
                public NetGame rules(Files files) {
                    step("rules");
                    return new Line();
                }

                @Override
                public GameView view(Files files, AudioOutput audio) {
                    step("view");
                    return new Watching();
                }
            };
            context.addGame("line", "The line", game);
            context.addGame("again", "Another line", game);
            context.on(MatchStarted.class, HEARD::add);
            context.on(MatchEnded.class, HEARD::add);
            context.on(GameEvent.class, HEARD::add);
        }
    }

    @TempDir
    Path root;
    private final List<DepthsApp> apps = new ArrayList<>();
    private DepthsApp app;

    @BeforeEach
    void open() throws IOException {
        HEARD.clear();
        breaks = "";
        app = start("mine");
    }

    @AfterEach
    void close() {
        breaks = "";
        apps.forEach(DepthsApp::close);
    }

    /** Another player, on a computer where the plugin is already accepted. */
    private DepthsApp start(String name) throws IOException {
        Path folder = root.resolve(name), plugins = Files.createDirectories(folder.resolve("plugins"));
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(plugins.resolve("walk.jar")))) {
            out.putNextEntry(new JarEntry("blockgine-plugin.json"));
            // Its class is that of the test and not in the jar, so it cannot be contained. ContainedPluginTest has games that are.
            out.write(("{\"id\":\"walk\",\"name\":\"Walk\",\"version\":\"3\",\"engine\":\"0.1.0\",\"main\":\"" + Walk.class.getName() + "\",\"permissions\":[\"GAMES\",\"EVENTS\",\"FULL_ACCESS\"]}").getBytes(StandardCharsets.UTF_8));
        }
        DepthsApp made = new DepthsApp(DepthsAssets.open(), AudioOutput.SILENT, folder, name, "en_us", () -> {});
        apps.add(made);
        frame(made);
        assertFalse(made.menu().offers("plugged"), "nobody accepted it yet");
        made.action("plugins");
        made.action("plugin accept");
        made.action("plugins back");
        return made;
    }

    /** One picture as the platform makes it. Returns the texts on screen and where they are. */
    private static Map<String, float[]> frame(DepthsApp app) {
        app.frame(0.05f, W, H);
        RenderView view = app.scene();
        if (view != null) {
            app.guard(() -> {
                view.still();
                view.draw();
            });
        }
        Map<String, float[]> texts = new HashMap<>();
        app.drawInterface(new UiPainter() {
            public void rect(float x, float y, float w, float h, float radius, int color) {}

            public void ellipse(float x, float y, float w, float h, int color) {}

            public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
                texts.putIfAbsent(text, new float[] {x + w / 2, y + h / 2});
            }

            public void lines(List<Line> lines, float x, float y, float w, float h) {}

            /** So that no text is cut into lines, and a test finds it whole. */
            public float textWidth(String text, float size, boolean bold) {
                return 0;
            }

            public void image(String image, float x, float y, float w, float h, int tint) {}
        });
        return texts;
    }

    private static void click(DepthsApp app, String text) {
        float[] at = frame(app).get(text);
        assertNotNull(at, "not on screen: " + text);
        assertTrue(app.click(at[0], at[1]));
    }

    /** One of the buttons with only a picture. */
    private static void icon(DepthsApp app, String name) {
        frame(app);
        var box = app.menu().box(name);
        assertTrue(app.click(box.x() + box.width() / 2, box.y() + box.height() / 2));
    }

    private static void shows(DepthsApp app, String text) {
        var texts = frame(app).keySet();
        assertTrue(texts.contains(text), text + " is not in " + texts);
    }

    private static void frames(int count, DepthsApp... apps) {
        for (int i = 0; i < count; i++) for (DepthsApp app : apps) frame(app);
    }

    private static void until(BooleanSupplier done, DepthsApp... apps) throws InterruptedException {
        for (int i = 0; i < 400 && !done.getAsBoolean(); i++) {
            frames(1, apps);
            Thread.sleep(5);
        }
        assertTrue(done.getAsBoolean());
    }

    private static float place(DepthsApp app) {
        return app.pluginMatch().client().stats().getOrDefault("place", 0f);
    }

    private void play() {
        icon(app, "Plugin games");
        click(app, "Play alone");
    }

    @Test
    void theButtonIsOnlyThereWithAGame() {
        frame(app);
        assertTrue(app.menu().offers("plugged"));
        app.action("plugins");
        app.action("plugin off");
        app.action("plugins back");
        frame(app);
        assertFalse(app.menu().offers("plugged"));
        app.action("plugged");
        app.action("plugged play");
        assertNull(app.pluginMatch());
        assertFalse(app.choosing());
    }

    @Test
    void theWindowGoesThroughTheGames() {
        assertNull(app.addressBox());
        icon(app, "Plugin games");
        shows(app, "Another line");
        shows(app, "Game 1 of 2  -  Plugin: Walk 3");
        shows(app, "The line");
        shows(app, "Game 2 of 2  -  Plugin: Walk 3");
        assertTrue(app.addressBox() != null && app.choosing());
        assertFalse(frame(app).containsKey("New game"));
        click(app, "Join");
        shows(app, "Paste the invitation of the host first");
        click(app, "Back");
        shows(app, "New game");
        icon(app, "Plugin games");
        assertTrue(app.back());
        shows(app, "New game");
        assertFalse(app.back());
    }

    @Test
    void aGameIsPlayedAloneWithItsOwnKeys() {
        play();
        assertFalse(app.inMenu() || app.choosing() || app.addressBox() != null);
        assertNull(app.session());
        app.input().press("key.x");
        frames(20, app);
        assertTrue(place(app) > 0.5f);
        shows(app, "Place 1");
        assertEquals(List.of(new MatchStarted("walk:again", false), "joined"), HEARD.stream().map(e -> e instanceof GameEvent event ? event.name() : e).toList());

        assertTrue(app.back());
        shows(app, "Paused");
        shows(app, "The match goes on while you rest.");
        assertTrue(app.click(5, 5), "the window takes every click");
        frames(5, app);
        float stopped = place(app);
        app.input().press("key.x");
        frames(10, app);
        assertEquals(stopped, place(app), 0.0001f);
        app.action("plugins");
        app.action("plugin off");
        assertNotNull(app.pluginMatch(), "plugins do not change during a match");
        click(app, "Resume");
        assertFalse(app.click(5, 5));
        app.input().press("key.x");
        frames(50, app);
        assertEquals(new MatchEnded(true), HEARD.getLast());
        app.back();
        click(app, "Leave");
        assertTrue(app.inMenu());
        shows(app, "Another line");
        assertEquals(3, HEARD.size(), "it ended only once");

        assertEquals(java.util.Set.of("key.d", "key.right"), app.input().inputs("right"), "Crystal Depths keeps its keys");
        app.action("plugged back");
        app.action("new");
        frames(10, app);
        assertNotNull(app.session());
    }

    /** The game only named an action, and has a window with it, its own keys on the disk and the gamepad. */
    @Test
    void itsKeysAreChosenLikeTheOthers() {
        play();
        frames(3, app);
        app.back();
        app.action("controls");
        frame(app);
        var row = app.settingsWindow.board.hots().stream().filter(hot -> hot.label().equals("key:right")).findFirst().orElseThrow().area();
        assertTrue(app.settingsWindow.board.hots().stream().noneMatch(hot -> hot.label().equals("key:attack")), "those of Crystal Depths are not there");
        app.click(row.x() + 3, row.y() + 3);
        assertTrue(app.settingsWindow.waiting());
        app.key("key.k", false);
        assertEquals(java.util.Set.of("key.k"), app.input().inputs("right"));
        app.back();
        app.back();
        float before = place(app);
        app.input().press("key.x");
        frames(20, app);
        assertEquals(before, place(app));
        app.input().press("key.k");
        frames(20, app);
        assertTrue(place(app) > before);
        app.input().release("key.k");
        app.back();
        click(app, "Leave");
        assertEquals(java.util.Set.of("key.d", "key.right"), app.input().inputs("right"));
        // Another match, with a gamepad.
        click(app, "Play alone");
        frames(3, app);
        assertEquals(java.util.Set.of("key.k"), app.input().inputs("right"), "it was kept");
        assertEquals(java.util.Set.of("pad.a"), app.input().pads("right"), "the key X says nothing, so it is the first free button");
        app.pad(state -> {
            state.down[dev.deritu.blockgine.input.Pad.Button.A.ordinal()] = true;
            return true;
        });
        frames(20, app);
        assertTrue(place(app) > 0);
    }

    @Test
    void othersJoinAndComeBackWithTheSameCharacter() throws Exception {
        DepthsApp guest = start("guest");
        app.action("plugged");
        app.plugged.host(InetAddress.getLoopbackAddress(), 0, Secret.random());
        int port = app.pluginMatch().port();
        shows(app, "Esc to invite");
        guest.address(app.pluginMatch().invitation().text());
        icon(guest, "Plugin games");
        click(guest, "Join");
        shows(guest, "Playing on 127.0.0.1:" + port);
        until(() -> guest.pluginMatch().client().entities().size() == 2, app, guest);
        assertTrue(HEARD.contains(new MatchStarted("walk:again", true)));
        guest.input().press("key.x");
        until(() -> place(guest) > 1, app, guest);

        // The connection is lost: the button brings back the same character.
        guest.pluginMatch().client().close("Connection lost");
        shows(guest, "Disconnected");
        shows(guest, "Connection lost");
        assertEquals(new MatchEnded(false), HEARD.getLast());
        click(guest, "Reconnect");
        until(() -> place(guest) > 1, app, guest);

        app.action("leave");
        until(() -> frame(guest).containsKey("The host left"), guest);
        click(guest, "Reconnect");
        assertTrue(guest.inMenu());
        assertTrue(frame(guest).keySet().stream().anyMatch(text -> text.startsWith("Could not connect: ")));
    }

    @Test
    void theyHaveTheChatTheListAndTheWayBack() throws Exception {
        DepthsApp guest = start("guest");
        app.action("plugged");
        frames(2, app);
        assertFalse(app.key("key.t", false), "in the menu it is nothing");
        // The one of always may be of another test, or of a match of this computer.
        app.port = 0;
        app.action("plugged host");
        guest.address(new dev.deritu.blockgine.net.Invitation("127.0.0.1", app.pluginMatch().port(), app.pluginMatch().invitation().secret()).text());
        icon(guest, "Plugin games");
        click(guest, "Join");
        until(() -> guest.company.here() && guest.pluginMatch().client().members().size() == 2, app, guest);
        guest.input().press("key.x");
        until(() -> place(guest) > 1, app, guest);
        guest.input().release("key.x");
        guest.key("key.t", false);
        float before = place(guest);
        guest.input().press("key.x");
        frames(5, app, guest);
        assertEquals(before, place(guest), 0.3f, "the keys do not reach the game while somebody writes");
        guest.say("hello");
        until(() -> app.company.said().contains("<guest> hello"), app, guest);
        guest.input().press("key.g");
        shows(guest, "Players: 2");
        guest.input().release("key.g");
        int player = guest.pluginMatch().client().player();
        guest.pluginMatch().client().lose();
        assertTrue(frame(guest).keySet().stream().anyMatch(text -> text.contains("Trying again")), "" + frame(guest).keySet());
        // So fast that the host may not even notice.
        until(() -> guest.company.here(), app, guest);
        assertEquals(player, guest.pluginMatch().client().player());
        assertTrue(app.pluginMatch().remove(player));
        until(() -> guest.pluginMatch().client().phase() == GameClient.Phase.CLOSED, app, guest);
        shows(guest, dev.deritu.blockgine.net.GameServer.REMOVED);
    }

    @Test
    void theInvitationIsCopiedPastedAndNeverInTheLog() throws Exception {
        List<String> log = new java.util.concurrent.CopyOnWriteArrayList<>();
        java.util.logging.Logger root = java.util.logging.Logger.getLogger("");
        java.util.logging.Level level = root.getLevel();
        java.util.logging.Handler listening = new java.util.logging.Handler() {
            @Override
            public void publish(java.util.logging.LogRecord record) {
                log.add(new java.util.logging.SimpleFormatter().format(record));
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        };
        listening.setLevel(java.util.logging.Level.ALL);
        root.setLevel(java.util.logging.Level.ALL);
        root.addHandler(listening);
        try {
            System.getLogger("Blockgine/Net").log(System.Logger.Level.DEBUG, "heard");
            assertEquals(1, log.size(), "the test hears the log");
            String[] copied = {""};
            app.clipboard(text -> copied[0] = text);
            DepthsApp guest = start("guest");
            app.action("plugged");
            app.plugged.host(InetAddress.getLoopbackAddress(), 0, Secret.random());
            String invitation = app.pluginMatch().invitation().text(), secret = app.pluginMatch().invitation().secret().text();
            assertFalse(frame(app).keySet().stream().anyMatch(text -> text.contains(secret)), "only in the pause");
            app.back();
            shows(app, invitation);
            click(app, "Copy invitation");
            assertEquals(invitation, copied[0]);
            shows(app, "Copied");
            click(app, "Resume");
            guest.action("coop");
            for (var wrong : Map.of("", "Paste the invitation of the host first", app.pluginMatch().invitation().where(), dev.deritu.blockgine.net.Invitation.ONLY_ADDRESS,
                    invitation.substring(0, invitation.length() - 3), dev.deritu.blockgine.net.Invitation.PART,
                    app.pluginMatch().invitation().where() + "/" + Secret.random().text(), "Could not connect: " + dev.deritu.blockgine.net.TcpConnection.WRONG_SECRET).entrySet()) {
                guest.address(wrong.getKey());
                click(guest, "Join");
                shows(guest, wrong.getValue());
                assertTrue(guest.inMenu());
            }
            guest.action("coop back");
            guest.action("plugged");
            guest.address(" " + copied[0] + "\n");
            click(guest, "Join");
            until(() -> guest.pluginMatch().client().entities().size() == 2, app, guest);
            assertFalse(frame(guest).keySet().stream().anyMatch(text -> text.contains(secret)));
            guest.back();
            assertFalse(frame(guest).containsKey("Copy invitation"), "only who hosts invites");
            app.action("leave");
            assertFalse(log.stream().anyMatch(line -> line.contains(secret)), log.toString());
        } finally {
            root.removeHandler(listening);
            root.setLevel(level);
        }
    }

    @Test
    void aNewInvitationEndsTheOldOne() throws Exception {
        String[] invitations = new String[3];
        for (int round = 0; round < 3; round++) {
            if (round == 2) {
                app.action("coop");
                click(app, "New invitation");
                app.action("coop back");
            }
            app.host(null, InetAddress.getLoopbackAddress(), 0);
            until(() -> app.session() != null, app);
            app.back();
            invitations[round] = frame(app).keySet().stream().filter(text -> text.startsWith("127.0.0.1:") && text.contains("/")).findFirst().orElseThrow();
            if (round == 2) {
                var here = dev.deritu.blockgine.net.Invitation.parse(invitations[2], 1);
                var old = new dev.deritu.blockgine.net.Invitation(here.host(), here.port(), dev.deritu.blockgine.net.Invitation.parse(invitations[0], 1).secret());
                var key = dev.deritu.blockgine.net.PlayerKey.random();
                assertEquals(dev.deritu.blockgine.net.TcpConnection.WRONG_SECRET,
                        assertThrows(java.io.IOException.class, () -> dev.deritu.blockgine.net.TcpConnection.connect(old, key, 2000)).getMessage());
                dev.deritu.blockgine.net.TcpConnection.connect(here, key, 2000).close();
            }
            app.action("leave");
        }
        assertEquals(secretOf(invitations[0]), secretOf(invitations[1]), "good for the next match too");
        assertNotEquals(secretOf(invitations[1]), secretOf(invitations[2]));
    }

    private static String secretOf(String invitation) {
        return invitation.substring(invitation.indexOf('/'));
    }

    @Test
    void aGameThatFailsGoesBackToTheMenu() {
        for (String where : List.of("rules", "tick", "view", "bind", "update", "draw", "interface")) {
            HEARD.clear();
            app.action("plugged");
            // Those that run in each frame fail in the middle of the match.
            boolean later = List.of("tick", "update", "draw", "interface").contains(where);
            breaks = later ? "" : where;
            click(app, "Play alone");
            frames(5, app);
            if (later) assertNotNull(app.pluginMatch(), where);
            breaks = where;
            frames(2, app);
            assertTrue(app.inMenu(), where);
            assertNull(app.scene(), where);
            shows(app, where.equals("rules") ? "The game cannot begin: its plugin had an error" : "The match had an error and was closed. With Save a report, in the options, you can tell what happened");
            assertEquals(later ? 1 : 0, HEARD.stream().filter(new MatchEnded(false)::equals).count(), where);
            breaks = "";
        }
        click(app, "Play alone");
        frames(5, app);
        breaks = "leaving";
        app.action("leave");
        assertTrue(app.inMenu(), "nor can it keep the player inside");
    }
}
