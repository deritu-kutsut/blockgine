package dev.deritu.blockgine;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.net.*;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NetTest {
    /** Dots on a line. */
    private static class Dots implements NetGame {
        final Map<Integer, Float> x = new TreeMap<>();
        final List<GameEvent> events = new ArrayList<>();
        int applied;

        public String version() {
            return "dots";
        }

        public int maxPlayers() {
            return 2;
        }

        public void join(int player, String name) {
            x.put(player, 0f);
            events.add(new GameEvent("join", player, 0, 0, 0, 0));
        }

        public void leave(int player) {
            x.remove(player);
        }

        public void input(int player, InputCommand c, float seconds) {
            x.merge(player, c.moveX() * 6 * seconds, Float::sum);
            applied++;
        }

        public void tick(float seconds) {}

        public List<EntityState> entities() {
            return x.entrySet().stream().map(e -> new EntityState(e.getKey(), "dot", e.getValue(), 0, 0, 0, 0, "idle", 0, 1)).toList();
        }

        public Map<String, Float> stats(int player) {
            return Map.of("id", (float) player);
        }

        public List<GameEvent> drainEvents() {
            List<GameEvent> out = List.copyOf(events);
            events.clear();
            return out;
        }
    }

    private static class Move implements GameClient.Predictor {
        float x;

        public void reset(EntityState s) {
            x = s.x();
        }

        public void apply(InputCommand c, float seconds) {
            x += c.moveX() * 6 * seconds;
        }

        public EntityState state(EntityState b) {
            return new EntityState(b.id(), b.type(), x, 0, 0, 0, 0, b.animation(), 0, 1);
        }
    }

    private static final GameClient.AssetStore EMPTY = new GameClient.AssetStore() {
        public boolean has(AssetManifest.Entry entry) {
            return true;
        }

        public void put(AssetManifest.Entry entry, byte[] bytes) {}
    };

    private long now;
    private int joined;
    private final Dots dots = new Dots();

    private GameServer server() {
        return new GameServer(dots, 30, new AssetDatabase(), List.of());
    }

    private GameClient join(GameServer server, String token, int latency, int jitter) {
        LocalConnection[] pair = LocalConnection.pair(() -> now, latency, jitter);
        server.accept(pair[0]);
        return new GameClient(pair[1], "dots", "Player " + ++joined, token, new Move(), EMPTY);
    }

    private void run(GameServer server, int ticks, Runnable each, GameClient... clients) {
        for (int i = 0; i < ticks; i++) {
            now += 33;
            server.tick();
            for (GameClient client : clients) {
                client.poll();
                client.advance(1 / 30f);
            }
            each.run();
        }
    }

    @Test
    void messagesRoundTripAndGarbageIsRejected() {
        List<Message> messages = List.of(new Message.Hello(1, "v", "n", "t"), new Message.Reject("no"), new Message.Ready(),
                new Message.Welcome(3, "tok", 30, List.of(new AssetManifest.Entry("a:b", 1, "ff", 9, true))), new Message.AssetRequest("a:b", 7),
                new Message.Input(new InputCommand(5, 0.5f, -1, 2, 3)), new Message.Event(new GameEvent("hit", 4, 1, 2, 3, 9)),
                new Message.Say("h\u00F3la"), new Message.Say("only us", true), new Message.Talk(Message.News.TEAM, 3, "Ana", "only us"), new Message.Ping(-5), new Message.Pong(7), new Message.Members(List.of(new Message.Member(3, "Ana", -1, false), new Message.Member(4, "Bea", 80, true))),
                new Message.Talk(Message.News.SAID, 3, "Ana", "hi"), new Message.Mark(3, 9, 1, -2, 3.5f),
                new Message.Snapshot(9, 8, List.of(new EntityState(1, "x", 1, 2, 3, 4, 5, "run", 6, 0.5f)), Map.of("hp", 3f)),
                Message.since(new Message.Snapshot(1, 0, List.of(new EntityState(1, "x", 1, 2, 3, 4, 5, "run", 6, 1), new EntityState(2, "y", 0, 0, 0, 0, 0, "", 0, 1)), Map.of("gone", 1f)),
                        new Message.Snapshot(2, 1, List.of(new EntityState(1, "x", 9, 2, 3, 4, 5, "hit", 7, 1), new EntityState(3, "z", 0, 0, 0, 0, 0, "", 0, 1)), Map.of("hp", 3f))));
        Random random = new Random(1);
        for (Message message : messages) {
            byte[] data = message.encode();
            assertEquals(message, Message.decode(data));
            for (int cut = 0; cut < data.length; cut++) {
                byte[] part = java.util.Arrays.copyOf(data, cut);
                assertThrows(IllegalArgumentException.class, () -> Message.decode(part));
            }
            for (int i = 0; i < 2000; i++) {
                byte[] noise = data.clone();
                noise[random.nextInt(noise.length)] = (byte) random.nextInt();
                try {
                    Message.decode(noise);
                } catch (IllegalArgumentException expected) {
                    // The only failure allowed.
                }
            }
        }
    }

    private static EntityState random(Random random, int id) {
        return new EntityState(id, "type" + random.nextInt(3), random.nextInt(3), random.nextInt(3), random.nextInt(3), random.nextInt(3), random.nextInt(3),
                "anim" + random.nextInt(2), random.nextInt(3), random.nextInt(3));
    }

    @Test
    void deltasRebuildEverySnapshotAndRejectWhatDoesNotFit() {
        Random random = new Random(5);
        Message.Snapshot server = new Message.Snapshot(0, 0, List.of(), Map.of()), client = server;
        for (int tick = 1; tick < 3000; tick++) {
            Map<Integer, EntityState> entities = new TreeMap<>();
            for (EntityState old : server.entities()) if (random.nextInt(10) > 0) entities.put(old.id(), random.nextBoolean() ? old : random(random, old.id()));
            for (int i = random.nextInt(4); i > 0; i--) entities.put(random.nextInt(30), random(random, 0));
            entities.replaceAll((id, e) -> new EntityState(id, e.type(), e.x(), e.y(), e.z(), e.yaw(), e.verticalSpeed(), e.animation(), e.animationStart(), e.health()));
            Map<String, Float> stats = new TreeMap<>();
            for (int i = 0; i < 4; i++) if (random.nextInt(4) > 0) stats.put("s" + i, (float) random.nextInt(3));
            Message.Snapshot next = new Message.Snapshot(tick, tick / 2, List.copyOf(entities.values()), stats);
            client = Message.apply(client, (Message.Delta) Message.decode(Message.since(server, next).encode()));
            server = next;
            assertEquals(tick / 2, client.lastInput());
            assertEquals(stats, client.stats());
            Map<Integer, EntityState> got = new TreeMap<>();
            for (EntityState e : client.entities()) got.put(e.id(), e);
            assertEquals(entities, got);
        }
        Message.Snapshot full = server;
        Message.Snapshot same = new Message.Snapshot(3000, 1, full.entities(), full.stats());
        assertTrue(Message.since(full, same).encode().length < 20, "nothing moved, nothing travels");
        Message.Delta change = Message.since(new Message.Snapshot(1, 0, List.of(new EntityState(99, "x", 1, 1, 1, 1, 1, "a", 1, 1)), Map.of()),
                new Message.Snapshot(5000, 0, List.of(new EntityState(99, "x", 2, 1, 1, 1, 1, "a", 1, 1)), Map.of()));
        assertThrows(IllegalArgumentException.class, () -> Message.apply(full, change), "an entity that was never announced");
        assertThrows(IllegalArgumentException.class, () -> Message.apply(same, Message.since(full, full)), "an old one");
    }

    @Test
    void predictionHidesLatencyAndAgreesWithTheServer() {
        GameServer server = server();
        GameClient a = join(server, "", 80, 40), b = join(server, "", 80, 40);
        run(server, 30, () -> {}, a, b);
        assertEquals(GameClient.Phase.PLAYING, a.phase());
        float before = a.entities().get(a.player()).x();
        a.input(1, 0, 0, 0);
        assertTrue(a.entities().get(a.player()).x() > before, "the own character reacts at once");
        run(server, 60, () -> a.input(1, 0, 0, 0), a, b);
        assertTrue(a.pendingInputs() > 2, "with latency there are commands on the way");
        float shown = b.entities().get(a.player()).x(), real = dots.x.get(a.player()), own = a.entities().get(a.player()).x();
        assertTrue(shown < real && real < own, shown + " < " + real + " < " + own);
        run(server, 40, () -> {}, a, b);
        assertEquals(0, a.pendingInputs());
        assertEquals(dots.x.get(a.player()), a.entities().get(a.player()).x(), 1e-4);
        assertEquals(dots.x.get(a.player()), b.entities().get(a.player()).x(), 1e-4);
    }

    @Test
    void floodsDoNotMoveFaster() {
        GameServer server = server();
        GameClient a = join(server, "", 0, 0);
        run(server, 5, () -> {}, a);
        run(server, 30, () -> {
            for (int i = 0; i < 20; i++) a.input(1e30f, 0, 0, 0);
        }, a);
        assertTrue(dots.applied <= 30 + 10 + 1, "applied " + dots.applied);
    }

    /** After three seconds without a line all comes at once. Standing still may be left out, and nothing that the player pressed. */
    @Test
    void noClickIsLostInAHeap() {
        List<Integer> heard = new java.util.ArrayList<>();
        Dots dots = new Dots() {
            @Override
            public void input(int player, InputCommand c, float seconds) {
                super.input(player, c, seconds);
                if (heard.isEmpty() || heard.getLast() != c.buttons()) heard.add(c.buttons());
            }
        };
        GameServer server = new GameServer(dots, 30, new AssetDatabase(), List.of());
        GameClient client = join(server, "", 20, 0);
        run(server, 30, () -> {}, client);
        List<Integer> pressed = new java.util.ArrayList<>(List.of(0));
        for (int i = 0; i < 95; i++) {
            // Two that are equal with an empty one in between, as the orders of the bag, and a last one.
            int buttons = i == 70 || i == 72 ? 512 : i == 90 ? 1 : 0;
            client.input(0, 0, 0, buttons);
            if (pressed.getLast() != buttons) pressed.add(buttons);
        }
        run(server, 40, () -> {}, client);
        assertEquals(pressed, heard);
        assertEquals(0, client.pendingInputs());
        int before = dots.applied;
        for (int i = 0; i < 5000; i++) client.input(1, 0, 0, i % 3);
        run(server, 30, () -> {}, client);
        assertTrue(dots.applied - before <= 40, "and a flood gains nothing: " + (dots.applied - before));
    }

    @Test
    void reconnectsWithTheTokenAndRejectsTheRest() {
        GameServer server = server();
        GameClient a = join(server, "", 0, 0);
        run(server, 5, () -> {}, a);
        run(server, 10, () -> a.input(1, 0, 0, 0), a);
        int id = a.player();
        run(server, 3, () -> {}, a);
        float x = dots.x.get(id);
        a.close("cable");
        run(server, 30, () -> {});
        assertEquals(x, dots.x.get(id), "the character waits");
        GameClient again = join(server, a.token(), 0, 0);
        run(server, 5, () -> {}, again);
        assertEquals(id, again.player());
        assertEquals(x, again.entities().get(id).x(), 1e-4);
        GameClient b = join(server, "wrong", 0, 0), c = join(server, "", 0, 0);
        run(server, 5, () -> {}, again, b, c);
        assertEquals(GameClient.Phase.PLAYING, b.phase());
        assertNotEquals(id, b.player());
        assertEquals("The match is full", c.closeReason());
        again.close("bye");
        run(server, 62 * 30, () -> {}, b);
        assertFalse(dots.x.containsKey(id), "after a minute the place is free");
        LocalConnection[] pair = LocalConnection.pair(() -> now, 0, 0);
        server.accept(pair[0]);
        GameClient old = new GameClient(pair[1], "other version", "Ana", "", new Move(), EMPTY);
        run(server, 3, () -> {}, old);
        assertTrue(old.closeReason().contains("version"));
    }

    @org.junit.jupiter.api.RepeatedTest(3)
    void assetsTravelOverTcpAndStayInTheCache(@TempDir Path folder) throws Exception {
        byte[] big = new byte[700_000];
        new Random(2).nextBytes(big);
        Files.write(folder.resolve("big.bin"), big);
        AssetDatabase assets = new AssetDatabase();
        assets.mount("s", AssetDatabase.folder(folder));
        List<AssetManifest.Entry> manifest = AssetManifest.of(assets, List.of(ResourceId.parse("s:big.bin")), List.of());
        GameServer server = new GameServer(dots, 30, assets, manifest);
        AssetCache cache = new AssetCache(folder.resolve("cache"));
        int[] downloads = {0};
        PlayerKey ana = PlayerKey.random();
        GameClient.AssetStore store = new GameClient.AssetStore() {
            public boolean has(AssetManifest.Entry entry) {
                return cache.get(entry.hash()) != null;
            }

            public void put(AssetManifest.Entry entry, byte[] bytes) {
                cache.put(entry.hash(), bytes);
                downloads[0]++;
            }
        };
        try (TcpListener listener = new TcpListener(InetAddress.getLoopbackAddress(), 0, Secret.random())) {
            for (int round = 0; round < 2; round++) {
                GameClient client = new GameClient(TcpConnection.connect(listener.invitation(), ana, 2000), "dots", "Ana", "", new Move(), store);
                long limit = System.currentTimeMillis() + 5000;
                while (client.stats().isEmpty() && System.currentTimeMillis() < limit) {
                    for (Connection c; (c = listener.poll()) != null; ) server.accept(c);
                    server.tick();
                    client.poll();
                    Thread.sleep(2);
                }
                assertEquals(GameClient.Phase.PLAYING, client.phase(), "round " + round + " " + client.downloadProgress() + " players " + server.players() + " " + client.closeReason());
                assertEquals(1, downloads[0], "the second time it comes from the cache");
                client.close("done");
            }
        }
        assertArrayEquals(big, cache.get(manifest.getFirst().hash()));
        Files.write(folder.resolve("cache").resolve(manifest.getFirst().hash()), new byte[] {1});
        assertNull(cache.get(manifest.getFirst().hash()), "a damaged copy is not used");
        assertThrows(IllegalArgumentException.class, () -> cache.get("../../x"));
    }

    @Test
    void whoNeverEntersFreesThePlace(@TempDir Path folder) throws Exception {
        Files.write(folder.resolve("a.bin"), new byte[10]);
        AssetDatabase assets = new AssetDatabase();
        assets.mount("s", AssetDatabase.folder(folder));
        GameServer server = new GameServer(dots, 30, assets, AssetManifest.of(assets, List.of(ResourceId.parse("s:a.bin")), List.of()));
        LocalConnection[] pair = LocalConnection.pair(() -> now, 0, 0);
        server.accept(pair[0]);
        pair[1].send(new Message.Hello(Message.PROTOCOL, "dots", "Idle", "").encode());
        for (int i = 0; i < 125 * 30; i++) {
            now += 33;
            // Asking for a resource now and then avoids the timeout for silence.
            if (i % 300 == 10) pair[1].send(new Message.AssetRequest("s:a.bin", 0).encode());
            server.tick();
            if (i == 100 * 30) assertEquals(1, server.players());
        }
        assertEquals(0, server.players());
        for (int i = 0; i < 100; i++) server.accept(LocalConnection.pair(() -> now, 0, 0)[0]);
        server.tick();
        assertEquals(0, server.players());
    }

    @Test
    void theLastMessageArrivesEvenToWhoGoesOnSending() throws Exception {
        try (TcpListener listener = new TcpListener(InetAddress.getLoopbackAddress(), 0, Secret.random())) {
            for (int round = 0; round < 200; round++) {
                TcpConnection guest = TcpConnection.connect(listener.invitation(), PlayerKey.random(), 2000);
                Connection host;
                while ((host = listener.poll()) == null) Thread.onSpinWait();
                for (int i = 0; i < 20; i++) guest.send(new byte[1000]);
                host.send(new byte[] {42});
                host.close();
                byte[] last = null;
                while (guest.isOpen()) {
                    guest.send(new byte[1000]);
                    byte[] message = guest.poll();
                    if (message != null) last = message;
                    Thread.sleep(1);
                }
                assertArrayEquals(new byte[] {42}, last, "round " + round);
            }
        }
    }

    @Test
    void whoStopsReadingIsCutOff() throws Exception {
        try (TcpListener listener = new TcpListener(InetAddress.getLoopbackAddress(), 0, Secret.random()); java.net.Socket lazy = new java.net.Socket()) {
            NetSecurityTest.enter(lazy, listener.invitation(), PlayerKey.random());
            Connection connection;
            while ((connection = listener.poll()) == null) Thread.onSpinWait();
            for (int i = 0; i < 100 && connection.isOpen(); i++) connection.send(new byte[256 * 1024]);
            assertFalse(connection.isOpen());
            // Only what the system still had arrives, and then nothing else.
            Thread.sleep(3000);
            long arrived = 0;
            byte[] part = new byte[1 << 20];
            lazy.setSoTimeout(5000);
            try {
                for (int count; (count = lazy.getInputStream().read(part)) > 0; ) arrived += count;
            } catch (java.net.SocketException cutOff) {
                // It was closed with something left to send.
            }
            assertTrue(arrived < 20 * 1024 * 1024, "" + arrived);
        }
    }
}
