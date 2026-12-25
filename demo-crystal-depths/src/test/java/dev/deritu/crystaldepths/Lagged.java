package dev.deritu.crystaldepths;

import dev.deritu.blockgine.net.Connection;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** A match with guests behind a slow line, frame by frame as {@link DepthsSession} plays it: 60 frames and 30 ticks a second. */
final class Lagged {
    /** Milliseconds in each direction, how much each message may be late over that, and how long nothing arrives in every three seconds, or eight when it is more than one, as when TCP loses something and sends it again. */
    record Net(int latency, int jitter, int stall) {
        @Override
        public String toString() {
            return latency + " ms +" + jitter + (stall > 0 ? ", stalls of " + stall : "");
        }
    }

    /** One end of such a line. The order is kept, so whatever comes after something late is late too. */
    private final class Line implements Connection {
        private record Late(double at, byte[] message) {}

        private final ArrayDeque<Late> inbox = new ArrayDeque<>();
        private final Net net;
        private final Random random;
        private Line other;
        private double last;
        private boolean closed;
        long bytes;

        Line(Net net, long seed) {
            this.net = net;
            random = new Random(seed);
        }

        @Override
        public void send(byte[] message) {
            bytes += message.length;
            double at = now + net.latency + random.nextDouble() * net.jitter, every = net.stall > 1000 ? 8000 : 3000, into = at % every;
            // Only once the match goes on, and not the two ways at once.
            if (net.stall > 0 && at > every && into < net.stall) at += net.stall - into;
            last = Math.max(last, at);
            other.inbox.add(new Late(last, message));
        }

        @Override
        public byte[] poll() {
            return closed || inbox.isEmpty() || inbox.peek().at > now ? null : inbox.poll().message;
        }

        @Override
        public boolean isOpen() {
            return !closed && !other.closed;
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    final CrystalDepthsGame game;
    final GameServer server;
    final List<GameClient> clients = new ArrayList<>();
    final List<HeroPredictor> predictors = new ArrayList<>();
    private final List<Line> down = new ArrayList<>();
    private final String file;
    /** Milliseconds. */
    double now;
    int frame;
    private static final com.sun.management.ThreadMXBean MEMORY = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
    /** Bytes of all the clients, and of those who play them. */
    long garbage;

    Lagged(Scene scene) {
        this(scene, new Progress());
    }

    Lagged(Scene scene, Progress from) {
        file = Level.serializer().write(scene);
        game = new CrystalDepthsGame(Level.serializer().read(file), from, p -> {});
        server = new GameServer(game, 30, DepthsAssets.open(), List.of());
    }

    GameClient join(Net net) {
        clients.add(connect(net, "Guest " + clients.size(), ""));
        return clients.getLast();
    }

    /** The line of a guest breaks, and they go back at once through another one. */
    GameClient back(int client, Net net) {
        GameClient old = clients.get(client);
        down.get(client).close();
        clients.set(client, connect(net, "Guest " + client, old.token()));
        down.set(client, down.removeLast());
        predictors.set(client, predictors.removeLast());
        return clients.get(client);
    }

    private GameClient connect(Net net, String name, String token) {
        Line a = new Line(net, 7 + clients.size()), b = new Line(net, 70 + clients.size());
        a.other = b;
        b.other = a;
        server.accept(a);
        down.add(a);
        HeroPredictor predictor = new HeroPredictor(() -> Level.serializer().read(file));
        predictors.add(predictor);
        return new GameClient(b, CrystalDepthsGame.VERSION, name, token, predictor, null);
    }

    /** What one player does: in {@code before} the news have not been read yet, and {@code input} gives the command of this tick. */
    interface Guest {
        default void before(GameClient client) {}

        float[] input(GameClient client, EntityState me);

        /** The picture is drawn. */
        default void frame(GameClient client) {}
    }

    void run(float seconds, Guest... guests) {
        for (int i = 0; i < seconds * 60; i++) {
            now += 1000 / 60.0;
            boolean even = frame++ % 2 == 0;
            if (even) server.tick();
            long before = MEMORY.getCurrentThreadAllocatedBytes();
            for (int k = 0; k < clients.size(); k++) {
                GameClient client = clients.get(k);
                client.advance(1 / 60f);
                // Each one has their own rhythm.
                if ((frame + k) % 2 == 0) {
                    guests[k].before(client);
                    client.poll();
                    EntityState me = client.entities().get(client.player());
                    if (me != null) {
                        float[] way = guests[k].input(client, me);
                        client.input(way[0], way[1], 0, way.length > 2 ? (int) way[2] : 0);
                    }
                }
                if (client.entities().containsKey(client.player())) guests[k].frame(client);
            }
            garbage += MEMORY.getCurrentThreadAllocatedBytes() - before;
        }
    }

    /** One tick in which each guest is a bot. */
    void bots(List<DepthsBot> bots) {
        now += 1000 / 30.0;
        server.tick();
        for (int i = 0; i < clients.size(); i++) {
            clients.get(i).poll();
            clients.get(i).advance(1 / 30f);
            bots.get(i).tick();
        }
    }

    /** Where the server has something now, or null. */
    EntityState real(int id) {
        for (EntityState entity : game.entities()) if (entity.id() == id) return entity;
        return null;
    }

    long sent(int client) {
        return down.get(client).bytes;
    }

    static float apart(EntityState a, EntityState b) {
        return (float) Math.sqrt(Math.pow(a.x() - b.x(), 2) + Math.pow(a.y() - b.y(), 2) + Math.pow(a.z() - b.z(), 2));
    }
}
