package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.AssetInspector;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.net.Connection;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.LocalConnection;
import dev.deritu.blockgine.net.PlayerKey;
import dev.deritu.blockgine.net.Secret;
import dev.deritu.blockgine.net.TcpConnection;
import dev.deritu.blockgine.net.TcpListener;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DepthsTest {
    private static final Path MODELS = Path.of("src/main/resources/crystal-depths/models");
    private final AssetDatabase assets = DepthsAssets.open();

    @Test
    void everyShippedModelImports() throws Exception {
        List<String> names;
        try (var files = Files.list(MODELS)) {
            names = files.map(f -> f.getFileName().toString()).filter(f -> f.matches(".*\\.(blocks|mob)")).sorted().toList();
        }
        assertTrue(names.size() > 30);
        Set<String> formats = new HashSet<>();
        for (String name : names) {
            ModelData model = assets.model(DepthsAssets.id("models/" + name));
            formats.add(name.substring(name.lastIndexOf('.')));
            var report = AssetInspector.inspect(model, AssetInspector.Profile.STANDARD);
            assertEquals(List.of(), report.problems(), name);
            assertTrue(report.triangles() > 0, name);
        }
        assertEquals(Set.of(".blocks", ".mob"), formats);
        assertEquals(2, assets.model(DepthsAssets.id("models/altar.blocks")).clips.size());
    }

    @Test
    void theOtherFormatsImport() {
        AssetDatabase files = new AssetDatabase();
        files.mount("test", path -> {
            try (var in = DepthsTest.class.getResourceAsStream("/" + path)) {
                return in == null ? null : in.readAllBytes();
            }
        });
        for (String name : List.of("potion.obj", "altar.bbmodel")) {
            ModelData model = files.model(ResourceId.parse("test:models/" + name));
            var report = AssetInspector.inspect(model, AssetInspector.Profile.STANDARD);
            assertEquals(List.of(), report.problems(), name);
            assertTrue(report.triangles() > 0, name);
            assertEquals(name.startsWith("altar") ? 2 : 0, model.clips.size());
        }
    }

    @Test
    void oldLevelsTakeTheNewModels() {
        String old = Level.serializer().write(Level.build()).replaceAll("(models/(?:wall|wall_cracked|wall_gated|floor_tile_large|floor_tile_large_rocks|torch_mounted|pillar|pillar_decorated|banner_red|banner_blue|crates_stacked))\\.blocks", "$1.glb").replaceAll("(models/(?:button|spikes))\\.blocks", "$1.obj");
        assertTrue(old.contains("models/wall.glb") && old.contains("models/spikes.obj"));
        assertEquals(Level.serializer().write(Level.build()), Level.serializer().write(Level.serializer().read(old)));
        assertEquals("crystal-depths:models/altar.blocks", OldModels.now("crystal-depths:models/altar.bbmodel"));
        assertEquals("crystal-depths:models/minion.mob", OldModels.now("crystal-depths:models/Skeleton_Minion.glb"));
        for (String other : List.of("project:models/wall.glb", "crystal-depths:models/mine.glb", "")) assertEquals(other, OldModels.now(other));
    }

    @Test
    void sceneFileMatchesItsSource() {
        assertEquals(Level.serializer().write(Level.build()), DepthsAssets.text(assets, "scenes/dungeon.scene.json").replace("\r\n", "\n"),
                "run gradlew :demo-crystal-depths:writeLevel");
    }

    /** One player, or more, that go through the real network client. */
    private final class Match {
        long now;
        Progress saved;
        final GameServer server;
        final List<GameClient> clients = new ArrayList<>();
        final List<HeroPredictor> predictors = new ArrayList<>();
        final List<DepthsBot> bots = new ArrayList<>();
        final Set<String> events = new HashSet<>();
        float worstCorrection;

        Match(Progress progress, int players, int latency) {
            server = new GameServer(new CrystalDepthsGame(DepthsAssets.level(assets), progress, p -> saved = p), 30, assets, List.of());
            for (int i = 0; i < players; i++) {
                LocalConnection[] pair = LocalConnection.pair(() -> now, latency, latency / 4);
                server.accept(pair[0]);
                HeroPredictor predictor = new HeroPredictor(() -> DepthsAssets.level(assets));
                GameClient client = new GameClient(pair[1], CrystalDepthsGame.VERSION, "Bot " + i, "", predictor, new GameClient.AssetStore() {
                    public boolean has(dev.deritu.blockgine.net.AssetManifest.Entry entry) {
                        return true;
                    }

                    public void put(dev.deritu.blockgine.net.AssetManifest.Entry entry, byte[] bytes) {}
                });
                client.onEvent(e -> events.add(e.name()));
                clients.add(client);
                predictors.add(predictor);
                bots.add(new DepthsBot(client, () -> DepthsAssets.level(assets)));
            }
        }

        /** The same through real sockets, with the encryption of a match between two computers. Each end reads what the other said {@code late} ticks ago. */
        Match(int players, int late, TcpListener listener) throws Exception {
            server = new GameServer(new CrystalDepthsGame(DepthsAssets.level(assets), new Progress(), p -> saved = p), 30, assets, List.of());
            for (int i = 0; i < players; i++) {
                Connection guest = TcpConnection.connect(listener.invitation(), PlayerKey.random(), 5000), host;
                while ((host = listener.poll()) == null) Thread.sleep(1);
                server.accept(new Late(host, late));
                HeroPredictor predictor = new HeroPredictor(() -> DepthsAssets.level(assets));
                GameClient client = new GameClient(new Late(guest, late), CrystalDepthsGame.VERSION, "Bot " + i, "", predictor, null);
                client.onEvent(e -> events.add(e.name()));
                clients.add(client);
                predictors.add(predictor);
                bots.add(new DepthsBot(client, () -> DepthsAssets.level(assets)));
            }
        }

        /** Keeps what arrives for some ticks of the match, whose clock goes faster than the real one. */
        private final class Late implements Connection {
            final Connection inner;
            final int ticks;
            final java.util.ArrayDeque<java.util.Map.Entry<Long, byte[]>> line = new java.util.ArrayDeque<>();

            Late(Connection inner, int ticks) {
                this.inner = inner;
                this.ticks = ticks;
            }

            @Override
            public void send(byte[] message) {
                inner.send(message);
            }

            @Override
            public byte[] poll() {
                for (byte[] m; (m = inner.poll()) != null; ) line.add(java.util.Map.entry(now + ticks * 33L, m));
                return line.isEmpty() || line.peek().getKey() > now ? null : line.poll().getValue();
            }

            @Override
            public boolean isOpen() {
                return inner.isOpen() || !line.isEmpty();
            }

            @Override
            public void close() {
                inner.close();
            }
        }

        boolean won() {
            return clients.getFirst().stats().getOrDefault("won", 0f) > 0;
        }

        /** Returns the seconds of play. */
        float play(int seconds) {
            return play(seconds, seconds * 30);
        }

        private float play(float seconds, int ticks) {
            for (int tick = 0; tick < ticks; tick++) {
                if (won()) return tick / 30f;
                now += 33;
                server.tick();
                for (int i = 0; i < clients.size(); i++) {
                    GameClient client = clients.get(i);
                    EntityState before = client.entities().get(client.player());
                    client.poll();
                    EntityState after = client.entities().get(client.player());
                    // Falling and coming back at the door is a real jump, not a wrong prediction.
                    if (before != null && after != null && client.stats().getOrDefault("respawn", 0f) == 0 && before.health() > 0) {
                        worstCorrection = Math.max(worstCorrection, (float) Math.hypot(before.x() - after.x(), before.z() - after.z()));
                    }
                    client.advance(1 / 30f);
                    bots.get(i).tick();
                }
            }
            return seconds;
        }

        String where() {
            var c = clients.getFirst();
            return c.stats() + " " + c.entities().get(c.player());
        }
    }

    @Test
    void theGameCanBeWonFromStartToEnd() {
        Match match = new Match(new Progress(), 1, 0);
        float seconds = match.play(900);
        assertTrue(match.won(), match.where());
        System.out.println("Solo run: " + seconds + " s, " + match.where());
        assertTrue(match.saved.won && match.saved.sword && match.saved.coins > 0);
        assertTrue(match.events.containsAll(Set.of("hit", "hurt", "shoot", "slam", "summon", "chest", "door", "coin", "finish", "dodge", "pick", "found", "victory")), match.events.toString());
        var stats = match.clients.getFirst().stats();
        assertTrue(Powers.blow(Goods.at(stats.get("bag" + stats.get("held").intValue()).intValue())).damage() >= 28, "it holds the best that it found");
        assertTrue(stats.get("armor") > 0 && match.saved.foundCount() > 5, match.where());
    }

    @Test
    void theGameIsWonByTwoThroughTheEncryptedNetwork() throws Exception {
        try (TcpListener listener = new TcpListener(java.net.InetAddress.getLoopbackAddress(), 0, Secret.random())) {
            Match match = new Match(2, 2, listener);
            // The sockets need real time, so the match waits for them: at most ten ticks behind.
            float seconds = 0;
            for (int tick = 0; tick < 900 * 30 && !match.won(); tick++) {
                seconds += match.play(1 / 30f, 1);
                // Until it has begun it needs answers, which only come with more ticks.
                if (match.clients.getFirst().latestTick() == 0) Thread.sleep(1);
                for (int wait = 0; wait < 5000 && match.clients.getFirst().latestTick() > 0 && match.clients.getFirst().latestTick() < tick - 10; wait++) {
                    assertTrue(wait < 4999, "Nothing comes any more. " + match.where());
                    Thread.sleep(1);
                    // What Late keeps comes with this clock, which would stand still here.
                    match.now++;
                    match.clients.forEach(GameClient::poll);
                }
            }
            assertTrue(match.won(), match.where());
            assertTrue(match.clients.stream().allMatch(c -> c.phase() == GameClient.Phase.PLAYING));
            System.out.println("Encrypted co-op run: " + seconds + " s, " + match.where());
            match.server.close("The host left");
            for (int i = 0; i < 2000 && match.clients.stream().anyMatch(c -> c.phase() != GameClient.Phase.CLOSED); i++) {
                match.now += 33;
                match.clients.forEach(GameClient::poll);
                Thread.sleep(1);
            }
            for (GameClient client : match.clients) assertEquals("The host left", client.closeReason());
        }
    }

    @Test
    void aDeeperDungeonCanBeWonWithUpgrades() {
        Progress progress = new Progress();
        progress.depth = 3;
        progress.sword = true;
        progress.might = progress.vigor = progress.spirit = 4;
        progress.potions = 9;
        Match match = new Match(progress, 1, 0);
        float seconds = match.play(900);
        assertTrue(match.won(), match.where());
        System.out.println("Depth 4 run: " + seconds + " s, " + match.where());
        assertEquals(3, match.saved.depth);
        assertTrue(match.saved.best > 0);
    }

    @Test
    void theBotEatsWithoutPotions() {
        Progress progress = new Progress();
        progress.depth = 4;
        progress.potions = 0;
        Match match = new Match(progress, 1, 60);
        match.play(40);
        assertTrue(match.events.contains("eat"), match.where());
        assertTrue(match.worstCorrection < 0.6f, "worst correction " + match.worstCorrection);
    }

    /** A stick is anywhere between still and running, and the client walks exactly like the server. */
    @Test
    void aStickMovesTheSameOnBothSides() {
        Match match = new Match(new Progress(), 1, 60);
        GameClient client = match.clients.getFirst();
        float worst = 0, slow = 0, fast = 0;
        for (int tick = 0; tick < 360; tick++) {
            match.now += 33;
            match.server.tick();
            EntityState before = client.entities().get(client.player());
            client.poll();
            EntityState after = client.entities().get(client.player());
            client.advance(1 / 30f);
            if (before != null && after != null && tick > 60) worst = Math.max(worst, (float) Math.hypot(before.x() - after.x(), before.z() - after.z()));
            if (after == null) continue;
            // Around in a small circle, first slowly and then faster.
            float far = tick < 200 ? 0.3f : 0.83f, turn = tick * 0.15f;
            client.input((float) Math.cos(turn) * far, (float) Math.sin(turn) * far, turn, 0);
            EntityState moved = client.entities().get(client.player());
            float step = (float) Math.hypot(moved.x() - after.x(), moved.z() - after.z());
            if (tick > 60 && tick < 200) slow = Math.max(slow, step);
            else if (tick >= 200) fast = Math.max(fast, step);
        }
        assertTrue(worst < 0.001f, "corrected by " + worst);
        assertEquals(0.3f / 0.83f, slow / fast, 0.05f);
    }

    @Test
    void twoPlayersWinTogetherWithLatency() {
        Match match = new Match(new Progress(), 2, 60);
        float seconds = match.play(900);
        assertTrue(match.won(), match.where());
        System.out.println("Co-op run: " + seconds + " s, worst correction " + match.worstCorrection + " m, " + match.where());
        assertTrue(match.worstCorrection < 0.6f, "worst correction " + match.worstCorrection);
    }

    @Test
    void savedProgressSkipsClearedRooms() {
        Progress progress = new Progress();
        progress.room = 3;
        progress.coins = 77;
        progress.potions = 500;
        Match match = new Match(progress, 1, 0);
        match.play(1);
        var stats = match.clients.getFirst().stats();
        assertEquals(3, stats.get("room"));
        assertEquals(77, stats.get("coins"));
        assertEquals(CrystalDepthsGame.MAX_POTIONS, stats.get("potions"));
        assertTrue(match.clients.getFirst().latest().stream().noneMatch(e -> e.type().equals("minion") && e.x() < 60));
        assertEquals(1, match.clients.getFirst().latest().stream().filter(e -> e.type().equals("door") && e.animation().equals("closed")).count());
    }

    @Test
    void theWholeAppRunsWithoutAScreen(@TempDir Path folder) {
        Set<String> sounds = new HashSet<>();
        boolean[] exited = {false};
        try (DepthsApp app = new DepthsApp(assets, (sound, volume, pitch, pan) -> sounds.add(sound), folder, "Ana", "en_us", () -> exited[0] = true)) {
            app.frame(0.02f, 1280, 720);
            assertNull(app.menu().click(640, 280), "there is nothing to continue yet");
            var box = app.menu().box("New game");
            assertTrue(app.click(box.x() + 5, box.y() + 5));
            app.frame(0.05f, 1280, 720);
            assertNotNull(app.seedBox());
            box = app.menu().box("New begin");
            assertTrue(app.click(box.x() + 5, box.y() + 5));
            app.frame(0.05f, 1280, 720);
            app.autoplay();
            int most = 0;
            for (int i = 0; i < 60 * 25; i++) {
                app.frame(1 / 60f, 1280, 720);
                if (app.view() != null && i % 10 == 0) for (var batch : app.view().draw().batches().values()) most = Math.max(most, batch.vertexCount());
            }
            assertTrue(most > 3000, "vertices " + most + app.stats());
            assertTrue(app.stats().get("room") >= 1, app.stats().toString());
            assertTrue((sounds.contains("hit") || sounds.contains("crit")) && sounds.contains("open/dark_oak_door"), sounds.toString());
            assertTrue(app.back(), "escape pauses");
            var resume = 1;
            assertTrue(app.click(640, 360 + resume));
            app.action("leave");
            assertTrue(app.inMenu());
            app.action("join");
            app.address("localhost:notaport");
            app.action("join");
            assertTrue(app.inMenu());
            app.action("continue");
            for (int i = 0; i < 20; i++) app.frame(0.05f, 1280, 720);
            assertTrue(app.stats().get("room") >= 1, "the save was used");
            app.action("exit");
            assertTrue(exited[0]);
        }
        assertNotNull(AudioOutput.SILENT);
    }
}
