package dev.deritu.blockgine.net;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.NoRouteToHostException;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Messages over TCP, encrypted and proved with {@link Records} after a {@link Handshake}. A peer that sends too much, or stops reading, is
 * disconnected, and so is a connection where anything was changed, repeated or taken out on its way.
 */
public final class TcpConnection implements Connection {
    public static final int CLIENT_LIMIT = 4 * 1024, SERVER_LIMIT = 1024 * 1024;
    private final Socket socket;
    private final int maxIncoming;
    private final BlockingQueue<byte[]> inbox = new ArrayBlockingQueue<>(2048), outbox = new ArrayBlockingQueue<>(2048);
    /** Bytes waiting to be sent, so that someone who stops reading cannot fill the memory. */
    private static final long MAX_WAITING = 8L * 1024 * 1024;
    /** The largest messages that fit in the inbox. Many small ones are counted by the queue. */
    private static final int MAX_LARGE = 32;
    /** The first bytes of both ends, with the version after them: other programs and other versions are told apart by them. */
    static final byte[] MAGIC = "MEco".getBytes(StandardCharsets.US_ASCII);
    /** What the host answers after its magic and version. It is not proved, so it is only good for a message. */
    static final byte WELCOME = 0, REFUSED = 1, OTHER_VERSION = 2;
    public static final String WRONG_SECRET = "The invitation is wrong or old. Ask the host for a new one", OTHER_GAME = "The host has another version of the engine. Everybody needs the same one",
            NOBODY = "The host closed the connection. It may have another version of the game", IMPOSTOR = "This is not the host of the invitation",
            SILENT = "Nobody answers at that address. The match has to be open, and the firewall of the host has to let Java through. From outside its network, its router needs the port open too",
            NOT_OPEN = "That computer has no match open. Ask the host to open it, and for the invitation of now",
            NO_PLACE = "The address of the invitation does not exist. Copy the invitation again", NO_WAY = "This computer cannot reach that address. See whether it is on the network, or ask the host for another address";
    private static final long CLOSE_SECONDS = 2;
    private final AtomicLong waiting = new AtomicLong(), arrived = new AtomicLong();
    /** Each one belongs to its thread. */
    private final Records seal, unseal;
    private final String peer;
    private volatile boolean open = true, cut;
    /** The last message of the other end came, or this end closed it on purpose. */
    private volatile boolean ended, left;
    private boolean closing;

    /** After the handshake. {@code maxIncoming} is the largest message accepted, checked before reserving memory for it. */
    TcpConnection(Socket socket, int maxIncoming, Records seal, Records unseal, String peer) throws IOException {
        this.socket = socket;
        this.maxIncoming = maxIncoming;
        this.seal = seal;
        this.unseal = unseal;
        this.peer = peer;
        socket.setTcpNoDelay(true);
        // Platform threads: with virtual ones the messages sometimes stopped arriving on Windows with Java 25.
        Thread.ofPlatform().daemon().name("blockgine-read").start(this::read);
        Thread.ofPlatform().daemon().name("blockgine-write").start(this::write);
    }

    /** Goes to a match and proves the invitation and who {@code player} is, all of it within the time given. The message of the exception is for the player. */
    public static TcpConnection connect(Invitation invitation, PlayerKey player, int timeoutMillis) throws IOException {
        long limit = System.nanoTime() + timeoutMillis * 1_000_000L;
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(invitation.host(), invitation.port()), timeoutMillis);
            socket.setTcpNoDelay(true);
            Handshake handshake = new Handshake(invitation.secret());
            OutputStream out = socket.getOutputStream();
            out.write(hello(handshake.first(PlayerKey.random())));
            byte[] answer = read(socket, MAGIC.length + 2, limit);
            if (!Arrays.equals(answer, 0, MAGIC.length, MAGIC, 0, MAGIC.length)) throw new IOException(NOBODY);
            if (answer[MAGIC.length] != Handshake.VERSION) throw new IOException(OTHER_GAME);
            if (answer[MAGIC.length + 1] != WELCOME) throw new IOException(WRONG_SECRET);
            try {
                handshake.readSecond(read(socket, Handshake.SECOND, limit));
            } catch (GeneralSecurityException e) {
                throw new IOException(IMPOSTOR);
            }
            out.write(handshake.third(player));
            socket.setSoTimeout(0);
            Records[] records = handshake.records();
            return new TcpConnection(socket, SERVER_LIMIT, records[0], records[1], "");
        } catch (SocketTimeoutException e) {
            socket.close();
            throw new IOException(SILENT);
        } catch (UnknownHostException e) {
            socket.close();
            throw new IOException(NO_PLACE);
        } catch (ConnectException e) {
            socket.close();
            // The system says it in English whatever its language, because Java does.
            throw new IOException(String.valueOf(e.getMessage()).contains("refused") ? NOT_OPEN : String.valueOf(e.getMessage()).contains("timed out") ? SILENT : NO_WAY);
        } catch (NoRouteToHostException e) {
            socket.close();
            throw new IOException(NO_WAY);
        } catch (SocketException e) {
            socket.close();
            throw new IOException(String.valueOf(e.getMessage()).contains("unreachable") ? NO_WAY : NOBODY);
        } catch (GeneralSecurityException e) {
            socket.close();
            throw new IOException("This Java cannot encrypt", e);
        } catch (IOException | RuntimeException e) {
            socket.close();
            throw e;
        }
    }

    /** The first message with what goes before it. */
    static byte[] hello(byte[] first) {
        byte[] all = Arrays.copyOf(MAGIC, MAGIC.length + 1 + first.length);
        all[MAGIC.length] = Handshake.VERSION;
        System.arraycopy(first, 0, all, MAGIC.length + 1, first.length);
        return all;
    }

    /** Slow answers have the same time as none: each byte does not begin it again. */
    private static byte[] read(Socket socket, int length, long limit) throws IOException {
        InputStream in = socket.getInputStream();
        byte[] all = new byte[length];
        for (int at = 0; at < length; ) {
            long left = (limit - System.nanoTime()) / 1_000_000;
            if (left < 1) throw new SocketTimeoutException();
            socket.setSoTimeout((int) left);
            int count;
            try {
                count = in.read(all, at, length - at);
            } catch (java.net.SocketException e) {
                count = -1;
            }
            if (count < 0) throw new IOException(NOBODY);
            at += count;
        }
        return all;
    }

    private void read() {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()))) {
            // After closing it goes on until the other end has read the last message: closing a socket with something unread throws away what was sent.
            while (true) {
                int head = in.readInt(), kind = head >>> 24, length = head & Records.MAX_LENGTH;
                if (kind == Records.END ? length != 0 : kind != Records.DATA || length == 0 || length > maxIncoming) break;
                byte[] sealed = new byte[length + Records.TAG];
                in.readFully(sealed);
                byte[] message = unseal.open(head, sealed);
                if (kind == Records.END) {
                    ended = true;
                    break;
                }
                if (open && (arrived.addAndGet(length) > (long) MAX_LARGE * maxIncoming || !inbox.offer(message))) break;
            }
        } catch (EOFException e) {
            // It was cut, because the end would have come first.
        } catch (IOException | GeneralSecurityException e) {
            // The connection broke, or somebody touched it. Nothing of that message was used.
        } finally {
            end();
        }
    }

    private void write() {
        try {
            OutputStream out = new BufferedOutputStream(socket.getOutputStream());
            while (open || !outbox.isEmpty()) {
                byte[] message = outbox.poll(200, TimeUnit.MILLISECONDS);
                if (message == null) continue;
                waiting.addAndGet(-message.length);
                out.write(seal.seal(Records.DATA, message));
                if (outbox.isEmpty()) out.flush();
            }
            out.write(seal.seal(Records.END, new byte[0]));
            out.flush();
            socket.shutdownOutput();
        } catch (IOException | GeneralSecurityException e) {
            closeSocket();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            end();
        }
    }

    @Override
    public void send(byte[] message) {
        if (!open) return;
        if (waiting.addAndGet(message.length) > MAX_WAITING || !outbox.offer(message)) close();
    }

    @Override
    public byte[] poll() {
        byte[] message = inbox.poll();
        if (message != null) arrived.addAndGet(-message.length);
        return message;
    }

    @Override
    public boolean isOpen() {
        return open || !inbox.isEmpty();
    }

    @Override
    public boolean cut() {
        return cut;
    }

    @Override
    public String peer() {
        return peer;
    }

    /** What is already queued still goes out, but a peer that does not read it is cut off after a moment. */
    @Override
    public void close() {
        left = true;
        end();
    }

    /** Whichever thread finds out first says that it was cut, and before anybody can see that it is over. */
    private void end() {
        synchronized (this) {
            if (closing) return;
            closing = true;
            if (!ended && !left) cut = true;
            open = false;
        }
        CompletableFuture.delayedExecutor(CLOSE_SECONDS, TimeUnit.SECONDS).execute(this::closeSocket);
    }

    private void closeSocket() {
        try {
            socket.close();
        } catch (IOException e) {
            // Nothing left to release.
        }
    }
}
