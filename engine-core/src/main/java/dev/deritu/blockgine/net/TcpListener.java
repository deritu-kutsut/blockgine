package dev.deritu.blockgine.net;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.StandardSocketOptions;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

/**
 * Accepts the players who have the invitation. The server takes the new connections from its own thread with {@link #poll()}.
 *
 * <p>One thread attends all the strangers, and each one takes only its socket and a few bytes until it has proved the secret: then the
 * connection gets its threads and queues. There is a limit of strangers and of the time that they have. When there are too many, the
 * one that has been there the longest goes, and not the new one, so that whoever fills the places has to go on filling them.
 */
public final class TcpListener implements AutoCloseable {
    private static final System.Logger LOG = System.getLogger("Blockgine/Net");
    private static final int MAX_WAITING = 32, BACKLOG = 64;
    static final int MAX_STRANGERS = 64, MAX_FROM_ONE_PLACE = 16, HANDSHAKE_MILLIS = 5000;
    private static final int BEFORE = TcpConnection.MAGIC.length + 1;

    /** Somebody who has not proved anything yet. */
    private static final class Stranger {
        final SocketChannel channel;
        final Object place;
        final long limit = System.nanoTime() + HANDSHAKE_MILLIS * 1_000_000L;
        /** Never more than what is missing of the next message, so what comes after stays in the socket for the connection. */
        final ByteBuffer in = ByteBuffer.allocate(Math.max(BEFORE + Handshake.FIRST, Handshake.THIRD)).limit(BEFORE + Handshake.FIRST);
        /** Null until the secret is proved. */
        Handshake handshake;

        Stranger(SocketChannel channel, InetAddress from) {
            this.channel = channel;
            byte[] address = from.getAddress();
            // Whoever has one address of IPv6 has the other ones that begin the same.
            place = ByteBuffer.wrap(address.length > 4 ? Arrays.copyOf(address, 8) : address);
        }
    }

    private final Secret secret;
    private final ServerSocketChannel server;
    private final Selector selector;
    private final Thread thread;
    private final int port;
    private final Invitation invitation;
    private final Queue<Connection> waiting = new ConcurrentLinkedQueue<>();
    private final AtomicInteger waitingCount = new AtomicInteger();
    /** The oldest first. Only of the thread. */
    private final Set<Stranger> strangers = new LinkedHashSet<>();
    private volatile int strangerCount;
    private volatile boolean closed;

    /** Port 0 picks a free one. Only those with the {@code secret} get in. */
    public TcpListener(InetAddress address, int port, Secret secret) throws IOException {
        this.secret = secret;
        selector = Selector.open();
        server = ServerSocketChannel.open();
        try {
            server.bind(new InetSocketAddress(address, port), BACKLOG);
            server.configureBlocking(false);
            server.register(selector, SelectionKey.OP_ACCEPT);
        } catch (IOException | RuntimeException e) {
            server.close();
            selector.close();
            throw e;
        }
        this.port = server.socket().getLocalPort();
        invitation = new Invitation(Invitation.address(address), this.port, secret);
        // A platform thread, as in TcpConnection.
        thread = Thread.ofPlatform().daemon().name("blockgine-accept").start(this::run);
    }

    private void run() {
        try {
            while (!closed) {
                try {
                    selector.select(strangers.isEmpty() ? 0 : 100);
                    Set<SelectionKey> selected = selector.selectedKeys();
                    List<SelectionKey> ready = List.copyOf(selected);
                    selected.clear();
                    List<Stranger> proved = new ArrayList<>();
                    for (SelectionKey key : ready) {
                        if (!key.isValid()) continue;
                        if (key.attachment() instanceof Stranger stranger) attend(stranger, proved);
                        else accept();
                    }
                    long now = System.nanoTime();
                    for (Stranger stranger : List.copyOf(strangers)) {
                        if (now - stranger.limit < 0) break;
                        drop(stranger);
                    }
                    enter(proved);
                    strangerCount = strangers.size();
                } catch (IOException | RuntimeException e) {
                    // As when the system is short of sockets: it waits a little and goes on.
                    if (!closed) LOG.log(System.Logger.Level.DEBUG, "Could not accept", e);
                    LockSupport.parkNanos(20_000_000);
                }
            }
        } finally {
            strangers.forEach(stranger -> close(stranger.channel));
            strangers.clear();
            close(server);
            close(selector);
            dropWaiting();
        }
    }

    private void accept() throws IOException {
        // Not all at once, or a crowd that never ends would leave the others without attention.
        for (int i = 0; i < BACKLOG; i++) {
            SocketChannel channel = server.accept();
            if (channel == null) return;
            try {
                Stranger stranger = new Stranger(channel, ((InetSocketAddress) channel.getRemoteAddress()).getAddress());
                List<Stranger> near = strangers.stream().filter(other -> other.place.equals(stranger.place)).toList();
                if (near.size() >= MAX_FROM_ONE_PLACE) drop(near.getFirst());
                else if (strangers.size() >= MAX_STRANGERS) drop(strangers.iterator().next());
                channel.configureBlocking(false);
                channel.setOption(StandardSocketOptions.TCP_NODELAY, true);
                channel.register(selector, SelectionKey.OP_READ, stranger);
                strangers.add(stranger);
            } catch (IOException | RuntimeException e) {
                // It already left.
                close(channel);
            }
        }
    }

    private void attend(Stranger stranger, List<Stranger> proved) {
        try {
            if (stranger.channel.read(stranger.in) < 0) {
                drop(stranger);
                return;
            }
            if (stranger.handshake == null && !first(stranger)) return;
            if (stranger.handshake == null || stranger.in.hasRemaining()) return;
            stranger.handshake.readThird(taken(stranger));
            // Its connection reads from now on.
            stranger.channel.keyFor(selector).cancel();
            strangers.remove(stranger);
            proved.add(stranger);
        } catch (IOException | GeneralSecurityException | RuntimeException e) {
            drop(stranger);
        }
    }

    /** Returns whether to go on with this stranger now. */
    private boolean first(Stranger stranger) throws IOException, GeneralSecurityException {
        ByteBuffer in = stranger.in;
        if (in.position() < BEFORE) return false;
        // Known by their first bytes, because the rest of another version may be shorter.
        if (!Arrays.equals(in.array(), 0, BEFORE - 1, TcpConnection.MAGIC, 0, BEFORE - 1)) {
            drop(stranger);
            return false;
        }
        if (in.array()[BEFORE - 1] != Handshake.VERSION) {
            answer(stranger, TcpConnection.OTHER_VERSION, new byte[0]);
            drop(stranger);
            return false;
        }
        if (in.hasRemaining()) return false;
        Handshake handshake = new Handshake(secret);
        byte[] all = taken(stranger);
        try {
            handshake.readFirst(Arrays.copyOfRange(all, BEFORE, all.length));
        } catch (GeneralSecurityException e) {
            answer(stranger, TcpConnection.REFUSED, new byte[0]);
            drop(stranger);
            return false;
        }
        answer(stranger, TcpConnection.WELCOME, handshake.second(PlayerKey.random()));
        stranger.handshake = handshake;
        in.clear().limit(Handshake.THIRD);
        return false;
    }

    private static byte[] taken(Stranger stranger) {
        return Arrays.copyOf(stranger.in.array(), stranger.in.limit());
    }

    private static void answer(Stranger stranger, byte what, byte[] message) throws IOException {
        ByteBuffer out = ByteBuffer.allocate(BEFORE + 1 + message.length).put(TcpConnection.MAGIC).put((byte) Handshake.VERSION).put(what).put(message).flip();
        stranger.channel.write(out);
        // It is the first thing sent, so it fits unless something is very wrong.
        if (out.hasRemaining()) throw new IOException("Nothing fits");
    }

    /** Gives its threads to whoever proved the secret. */
    private void enter(List<Stranger> proved) throws IOException {
        if (proved.isEmpty()) return;
        // Only then do the sockets stop belonging to the selector.
        selector.selectNow();
        for (Stranger stranger : proved) {
            try {
                if (waitingCount.get() >= MAX_WAITING) throw new IOException("Too many");
                stranger.channel.configureBlocking(true);
                Records[] records = stranger.handshake.records();
                waiting.add(new TcpConnection(stranger.channel.socket(), TcpConnection.CLIENT_LIMIT, records[1], records[0], stranger.handshake.player()));
                waitingCount.incrementAndGet();
            } catch (IOException | GeneralSecurityException | RuntimeException e) {
                close(stranger.channel);
            }
        }
    }

    private void drop(Stranger stranger) {
        strangers.remove(stranger);
        close(stranger.channel);
    }

    private static void close(java.io.Closeable what) {
        try {
            what.close();
        } catch (IOException e) {
            // Nothing left to release.
        }
    }

    private void dropWaiting() {
        for (Connection connection; (connection = poll()) != null; ) connection.close();
    }

    public int port() {
        return port;
    }

    /** What others need to come in, with the address of this computer in its own network. */
    public Invitation invitation() {
        return invitation;
    }

    /** Those who are connected and have not proved anything. */
    int strangers() {
        return strangerCount;
    }

    public Connection poll() {
        Connection next = waiting.poll();
        if (next != null) waitingCount.decrementAndGet();
        return next;
    }

    /** When it returns the port is free for another match. */
    @Override
    public void close() throws IOException {
        closed = true;
        selector.wakeup();
        try {
            thread.join(5000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        dropWaiting();
    }
}
