package dev.deritu.blockgine.net;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.core.ResourceId;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What strangers, and whoever is in the middle of the network, can and cannot do. */
public class NetSecurityTest {
    private static final InetAddress HERE = InetAddress.getLoopbackAddress();
    private static final PlayerKey ANA = PlayerKey.random();
    /** Milliseconds for what has to happen, however busy the computer is. No test is about them. */
    private static final int PATIENCE = 15_000;
    private TcpListener listener;

    @BeforeEach
    void open() throws IOException {
        listener = new TcpListener(HERE, 0, Secret.random());
    }

    @AfterEach
    void shut() throws IOException {
        listener.close();
    }

    /** Goes through the handshake by hand and leaves the socket to the test. The first of the two is for what the guest sends. */
    public static Object enter(Socket socket, Invitation invitation, PlayerKey player) throws Exception {
        return through(socket, invitation, player);
    }

    private static Records[] through(Socket socket, Invitation invitation, PlayerKey player) throws Exception {
        if (!socket.isConnected()) socket.connect(new InetSocketAddress(invitation.host(), invitation.port()), PATIENCE);
        socket.setSoTimeout(PATIENCE);
        Handshake handshake = new Handshake(invitation.secret());
        socket.getOutputStream().write(TcpConnection.hello(handshake.first(PlayerKey.random())));
        DataInputStream in = new DataInputStream(socket.getInputStream());
        in.readFully(new byte[TcpConnection.MAGIC.length + 2]);
        byte[] second = new byte[Handshake.SECOND];
        in.readFully(second);
        handshake.readSecond(second);
        socket.getOutputStream().write(handshake.third(player));
        return handshake.records();
    }

    private static void until(BooleanSupplier done) throws InterruptedException {
        for (long limit = System.nanoTime() + 15_000_000_000L; !done.getAsBoolean(); Thread.sleep(1)) assertTrue(System.nanoTime() < limit, "it took too long");
    }

    private Connection joined() throws InterruptedException {
        Connection[] next = {null};
        until(() -> (next[0] = listener.poll()) != null);
        return next[0];
    }

    private static List<String> all(Connection connection) throws InterruptedException {
        List<String> all = new ArrayList<>();
        until(() -> {
            for (byte[] m; (m = connection.poll()) != null; ) all.add(new String(m, StandardCharsets.UTF_8));
            return !connection.isOpen();
        });
        return all;
    }

    private static byte[] text(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static int threads() {
        return (int) Thread.getAllStackTraces().keySet().stream().filter(t -> t.getName().equals("blockgine-read") || t.getName().equals("blockgine-write")).count();
    }

    /** The values come from another implementation, written for this test in Node from the text of Noise, with its own HKDF. */
    @Test
    void theHandshakeIsTheOneOfNoise() throws Exception {
        byte[][] key = new byte[5][32];
        for (int i = 1; i < 5; i++) Arrays.fill(key[i], (byte) (i * 0x11));
        PlayerKey player = PlayerKey.of(key[2]);
        assertEquals("0faa684ed28867b97f4a6a2dee5df8ce974e76b7018e3f22a1c4cf2678570f20", player.name());
        Handshake guest = new Handshake(key[1], text("prologue")), host = new Handshake(key[1], text("prologue"));
        byte[] first = guest.first(PlayerKey.of(key[3]));
        assertEquals("7b0d47d93427f8311160781c7c733fd89f88970aef490d8aa0ee19a4cb8a1b14a75fa9458037362eaaa4c04c47944fbc", hex(first));
        host.readFirst(first);
        byte[] second = host.second(PlayerKey.of(key[4]));
        assertEquals("ff2ee45601ec1b67310c7790404585ae697331eee1c1f8cf2419731c1fff3e6b1cc97a4028737143f91cd21e9570e141", hex(second));
        guest.readSecond(second);
        byte[] third = guest.third(player);
        assertEquals("3c1c570aa36bedbce17a7ac2c6ed496bf36175adb25d3f359576e1b4a399bd1076e38eafe54ce3a74d6fc7e7281d27f8c8e02750e0f1094d1297403fe899ae40", hex(third));
        host.readThird(third);
        assertEquals(player.name(), host.player());
        Records[] sent = guest.records();
        assertEquals("00000005c3da21683bac12d94bddb9ce30c9454e27a036030f", hex(sent[0].seal(Records.DATA, text("hello"))));
        assertEquals("0100000045924b32afc665085827a79e730650c9", hex(sent[0].seal(Records.END, new byte[0])));
        assertEquals("00000007a9f7e53a5dcb159bf04dd9defbc04ec6035332ca790640", hex(host.records()[1].seal(Records.DATA, text("welcome"))));
    }

    private static String hex(byte[] bytes) {
        return HexFormat.of().formatHex(bytes);
    }

    @Test
    void oneChangedBitStopsTheHandshake() throws Exception {
        Secret secret = Secret.random();
        for (int part = 0; part < 3; part++) {
            for (int bit = 0; bit < new int[] {Handshake.FIRST, Handshake.SECOND, Handshake.THIRD}[part] * 8; bit++) {
                Handshake guest = new Handshake(secret), host = new Handshake(secret);
                byte[] first = guest.first(PlayerKey.random());
                if (part == 0) {
                    byte[] bad = changed(first, bit);
                    assertThrows(GeneralSecurityException.class, () -> host.readFirst(bad));
                    continue;
                }
                host.readFirst(first);
                byte[] second = host.second(PlayerKey.random());
                if (part == 1) {
                    byte[] bad = changed(second, bit);
                    assertThrows(GeneralSecurityException.class, () -> guest.readSecond(bad));
                    continue;
                }
                guest.readSecond(second);
                byte[] bad = changed(guest.third(ANA), bit);
                assertThrows(GeneralSecurityException.class, () -> host.readThird(bad));
            }
        }
        // Another version, with the same secret.
        byte[] first = new Handshake(secret.key(), text("Blockgine co-op 0")).first(PlayerKey.random());
        assertThrows(GeneralSecurityException.class, () -> new Handshake(secret).readFirst(first));
        // Points that would make the same key for everybody.
        for (int low : new int[] {0, 1}) {
            byte[] point = new byte[32];
            point[0] = (byte) low;
            assertThrows(GeneralSecurityException.class, () -> ANA.agree(point));
        }
    }

    private static byte[] changed(byte[] bytes, int bit) {
        byte[] other = bytes.clone();
        other[bit / 8] ^= (byte) (1 << bit % 8);
        return other;
    }

    private static byte[] open(Records records, byte[] record) throws GeneralSecurityException {
        return records.open(java.nio.ByteBuffer.wrap(record).getInt(), Arrays.copyOfRange(record, Records.HEAD, record.length));
    }

    @Test
    void aRecordOnlyOpensOnceWholeAndInItsPlace() throws Exception {
        byte[] key = new byte[32], other = new byte[32];
        other[0] = 1;
        Records seal = new Records(key);
        byte[] a = seal.seal(Records.DATA, text("one hit")), b = seal.seal(Records.DATA, text("two hits")), end = seal.seal(Records.END, new byte[0]);
        assertArrayEquals(text("one hit"), open(new Records(key), a));
        for (int bit = 0; bit < a.length * 8; bit++) {
            byte[] bad = changed(a, bit);
            assertThrows(GeneralSecurityException.class, () -> open(new Records(key), bad));
        }
        for (int length = Records.HEAD; length < a.length; length++) {
            byte[] bad = Arrays.copyOf(a, length);
            assertThrows(GeneralSecurityException.class, () -> open(new Records(key), bad));
        }
        assertThrows(GeneralSecurityException.class, () -> open(new Records(key), b), "the second before the first");
        assertThrows(GeneralSecurityException.class, () -> open(new Records(key), end), "a goodbye before its time");
        assertThrows(GeneralSecurityException.class, () -> open(new Records(other), a), "the key of the other direction");
        Records twice = new Records(key);
        open(twice, a);
        assertThrows(GeneralSecurityException.class, () -> open(twice, a), "the same again");
        assertNotEquals(hex(new Records(key).seal(Records.DATA, text("x"))), hex(new Records(other).seal(Records.DATA, text("x"))));
    }

    @Test
    void anInvitationIsOneTextAndItsMistakesAreExplained() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            Secret secret = Secret.random();
            assertTrue(seen.add(secret.text()));
            assertEquals(26, secret.text().length());
            assertEquals(secret, Secret.parse(secret.text()));
            assertEquals(secret, Secret.parse(" " + secret.text().toLowerCase(java.util.Locale.ROOT).replace('0', 'o').replace('1', 'l') + "\n"));
        }
        Invitation invitation = new Invitation("192.168.1.20", 25580, Secret.random());
        String secret = invitation.secret().text();
        assertEquals("192.168.1.20:25580/" + secret, invitation.text());
        assertEquals(invitation, Invitation.parse("  " + invitation.text() + "\r\n", 1));
        assertEquals(25580, Invitation.parse("play.example.org/" + secret, 25580).port());
        for (String six : List.of("[fe80::1]:9/", "[::1]:9/", "[fe80::1]/")) assertEquals(9, Invitation.parse(six + secret, 9).port());
        assertEquals("[::1]:9/" + secret, Invitation.parse("[::1]:9/" + secret, 1).text());
        assertFalse((invitation + " " + invitation.secret() + " " + List.of(invitation)).contains(secret), "what ends in a log");
        Map<String, String> wrong = new TreeMap<>(Map.of("192.168.1.20:25580", Invitation.ONLY_ADDRESS, "localhost", Invitation.ONLY_ADDRESS, "localhost:notaport", Invitation.LOOKS, ":5/" + secret, Invitation.LOOKS,
                "a:0/" + secret, Invitation.LOOKS, "a:65536/" + secret, Invitation.LOOKS, "a b:5/" + secret, Invitation.LOOKS, "", Invitation.LOOKS, "a:5/", Invitation.PART, "a:5/" + secret.substring(1), Invitation.PART));
        wrong.put("a:5/" + secret + "0", Invitation.PART);
        wrong.put("a:5/U" + secret.substring(1), Invitation.PART);
        wrong.forEach((text, says) -> {
            String said = assertThrows(IllegalArgumentException.class, () -> Invitation.parse(text, 25580), text).getMessage();
            assertEquals(says, said, text);
            assertFalse(said.contains(secret));
        });
    }

    @Test
    void onlyTheSecretOpensAndEachPlayerIsKnown(@TempDir Path folder) throws Exception {
        Path file = folder.resolve("deep/player.key");
        PlayerKey key = PlayerKey.open(file);
        assertEquals(key.name(), PlayerKey.open(file).name(), "the same the next time");
        TcpConnection guest = TcpConnection.connect(listener.invitation(), key, PATIENCE);
        Connection host = joined();
        assertEquals(key.name(), host.peer());
        guest.send(text("hello"));
        host.send(text("welcome"));
        until(() -> guest.poll() instanceof byte[] m && Arrays.equals(text("welcome"), m));
        host.close();
        assertEquals(List.of(), all(guest));
        assertFalse(guest.cut());
        Files.write(file, new byte[3]);
        assertNotEquals(key.name(), PlayerKey.open(file).name(), "a damaged one is replaced");

        Invitation wrong = new Invitation("127.0.0.1", listener.port(), Secret.random());
        assertEquals(TcpConnection.WRONG_SECRET, assertThrows(IOException.class, () -> TcpConnection.connect(wrong, key, PATIENCE)).getMessage());
        // Another program behind the port, and a host that never answers or does it a byte at a time.
        for (String kind : List.of("closes", "other", "newer", "impostor", "silent", "drips")) {
            try (ServerSocket server = new ServerSocket(0, 5, HERE)) {
                Thread.ofPlatform().daemon().start(() -> {
                    try (Socket socket = server.accept()) {
                        socket.getInputStream().readNBytes(5 + Handshake.FIRST);
                        OutputStream out = socket.getOutputStream();
                        byte[] answer = Arrays.copyOf(TcpConnection.MAGIC, 6 + Handshake.SECOND);
                        answer[4] = (byte) (kind.equals("newer") ? Handshake.VERSION + 1 : Handshake.VERSION);
                        if (kind.equals("other")) out.write(text("HTTP/1.1 400 Bad Request\r\n"));
                        else if (kind.equals("newer") || kind.equals("impostor")) out.write(answer);
                        else if (kind.equals("silent")) Thread.sleep(12_000);
                        else if (kind.equals("drips")) for (byte b : answer) {
                            out.write(b);
                            Thread.sleep(300);
                        }
                    } catch (IOException | InterruptedException e) {
                        // The guest left.
                    }
                });
                long start = System.nanoTime();
                String said = assertThrows(IOException.class, () -> TcpConnection.connect(new Invitation("127.0.0.1", server.getLocalPort(), Secret.random()), key, kind.equals("silent") || kind.equals("drips") ? 1000 : PATIENCE)).getMessage();
                assertEquals(switch (kind) {
                    case "newer" -> TcpConnection.OTHER_GAME;
                    case "impostor" -> TcpConnection.IMPOSTOR;
                    case "silent", "drips" -> TcpConnection.SILENT;
                    default -> TcpConnection.NOBODY;
                }, said, kind);
                // The one that drips needs 16 seconds for its answer, so the limit is of all of it and not of each byte.
                assertTrue(System.nanoTime() - start < 10_000_000_000L, kind);
            }
        }
    }

    /** Somebody between the guest and the host, who sees and may change every byte. */
    private static final class Middle implements AutoCloseable {
        interface Change {
            /** What goes on instead of these bytes, or null to cut the line. {@code at} is how many went before. */
            byte[] of(boolean toHost, int at, byte[] bytes);
        }

        final ServerSocket server = new ServerSocket(0, 50, HERE);
        final ByteArrayOutputStream toHost = new ByteArrayOutputStream(), toGuest = new ByteArrayOutputStream();
        final Change change;
        final int delay;
        final List<Socket> sockets = new ArrayList<>();

        /** {@code delay} is in milliseconds, in each direction. */
        Middle(int port, int delay, Change change) throws IOException {
            this.change = change;
            this.delay = delay;
            Thread.ofPlatform().daemon().start(() -> {
                try {
                    while (true) {
                        Socket guest = server.accept(), host = new Socket(HERE, port);
                        guest.setTcpNoDelay(true);
                        host.setTcpNoDelay(true);
                        synchronized (sockets) {
                            sockets.addAll(List.of(guest, host));
                        }
                        carry(guest, host, true);
                        carry(host, guest, false);
                    }
                } catch (IOException e) {
                    // Closed.
                }
            });
        }

        private record Part(long at, byte[] bytes) {}

        private void carry(Socket from, Socket to, boolean up) {
            var line = new java.util.concurrent.LinkedBlockingQueue<Part>();
            Thread.ofPlatform().daemon().start(() -> {
                byte[] part = new byte[65536];
                try {
                    for (int count; (count = from.getInputStream().read(part)) > 0; ) line.add(new Part(System.nanoTime() + delay * 1_000_000L, Arrays.copyOf(part, count)));
                } catch (IOException e) {
                    // The same as the end.
                }
                line.add(new Part(System.nanoTime() + delay * 1_000_000L, new byte[0]));
            });
            Thread.ofPlatform().daemon().start(() -> {
                ByteArrayOutputStream seen = up ? toHost : toGuest;
                try {
                    int at = 0;
                    while (true) {
                        Part part = line.take();
                        long wait = part.at - System.nanoTime();
                        if (wait > 0) Thread.sleep(wait / 1_000_000, (int) (wait % 1_000_000));
                        if (part.bytes.length == 0) break;
                        synchronized (seen) {
                            seen.writeBytes(part.bytes);
                        }
                        byte[] out = change.of(up, at, part.bytes);
                        if (out == null) break;
                        to.getOutputStream().write(out);
                        at += part.bytes.length;
                    }
                    to.shutdownOutput();
                } catch (IOException | InterruptedException e) {
                    // The other end left.
                }
            });
        }

        Invitation instead(Invitation invitation) {
            return new Invitation("127.0.0.1", server.getLocalPort(), invitation.secret());
        }

        byte[] seen(boolean up) {
            ByteArrayOutputStream seen = up ? toHost : toGuest;
            synchronized (seen) {
                return seen.toByteArray();
            }
        }

        @Override
        public void close() throws IOException {
            server.close();
            synchronized (sockets) {
                for (Socket socket : sockets) socket.close();
            }
        }
    }

    private static final int BEFORE_RECORDS_UP = 5 + Handshake.FIRST + Handshake.THIRD, BEFORE_RECORDS_DOWN = 6 + Handshake.SECOND;

    /** Whichever byte changes in either direction, only the messages before it are read, and the connection ends as one that was cut. */
    @Test
    void whatIsTouchedOnTheWayNeverArrives() throws Exception {
        List<String> said = List.of("first message", "second message", "third message");
        int length = said.stream().mapToInt(m -> m.length() + Records.HEAD + Records.TAG).sum();
        for (boolean up : new boolean[] {true, false}) {
            int before = up ? BEFORE_RECORDS_UP : BEFORE_RECORDS_DOWN;
            for (int at = 0; at < length; at += at < 40 ? 1 : 7) {
                int target = before + at;
                try (Middle middle = new Middle(listener.port(), 0, (toHost, from, bytes) -> {
                    if (toHost == up && target >= from && target < from + bytes.length) bytes[target - from] ^= 1;
                    return bytes;
                })) {
                    TcpConnection guest = TcpConnection.connect(middle.instead(listener.invitation()), ANA, PATIENCE);
                    Connection host = joined(), from = up ? guest : host, to = up ? host : guest;
                    for (String message : said) from.send(text(message));
                    // A changed length may wait for bytes that never come, so the line ends too.
                    from.close();
                    List<String> got = all(to);
                    assertTrue(got.size() < 3 && got.equals(said.subList(0, got.size())), up + " " + at + " " + got);
                    int whole = 0, sum = 0;
                    while (sum + said.get(whole).length() + 20 <= at) sum += said.get(whole++).length() + 20;
                    assertEquals(whole, got.size(), "what came before is good");
                    assertTrue(to.cut());
                }
            }
        }
    }

    /** From somebody with the keys who does not do what the protocol says. */
    @Test
    void whatIsRepeatedMovedOversizedOrCutEndsTheConnection() throws Exception {
        // The heads are right for their place in none of them, and it is not waited for what they announce.
        Map<String, Integer> heads = Map.of("oversized", TcpConnection.CLIENT_LIMIT + 1, "empty", 0, "kind", 2 << 24 | 5, "long goodbye", Records.END << 24 | 5);
        for (String kind : List.of("fine", "again", "moved", "missing", "cut", "half", "oversized", "empty", "kind", "long goodbye")) {
            try (Socket socket = new Socket()) {
                Records seal = through(socket, listener.invitation(), ANA)[0];
                Connection host = joined();
                byte[] a = seal.seal(Records.DATA, text("a")), b = seal.seal(Records.DATA, text("b")), end = seal.seal(Records.END, new byte[0]);
                List<byte[]> sent = switch (kind) {
                    case "fine" -> List.of(a, b, end);
                    case "again" -> List.of(a, a, b, end);
                    case "moved" -> List.of(b, a, end);
                    case "missing" -> List.of(a, end);
                    case "cut" -> List.of(a, b);
                    case "half" -> List.of(a, Arrays.copyOf(b, b.length - 1));
                    default -> List.of(a, b, java.nio.ByteBuffer.allocate(4).putInt(heads.get(kind)).array());
                };
                for (byte[] record : sent) socket.getOutputStream().write(record);
                if (kind.equals("cut") || kind.equals("half")) socket.shutdownOutput();
                assertEquals(switch (kind) {
                    case "again", "missing", "half" -> List.of("a");
                    case "moved" -> List.of();
                    default -> List.of("a", "b");
                }, all(host), kind);
                assertEquals(!kind.equals("fine"), host.cut(), kind);
            }
        }
    }

    @Test
    void aGoodbyeIsNotTheSameAsACut() throws Exception {
        for (boolean cut : new boolean[] {false, true}) {
            byte[] reason = new Message.Reject("The host left").encode();
            int end = BEFORE_RECORDS_DOWN + Records.HEAD + reason.length + Records.TAG;
            try (Middle middle = new Middle(listener.port(), 0, (toHost, at, bytes) -> cut && !toHost && at + bytes.length > end ? Arrays.copyOf(bytes, Math.max(0, end - at)) : bytes)) {
                GameClient client = new GameClient(TcpConnection.connect(middle.instead(listener.invitation()), ANA, PATIENCE), "v", "Ana", "", null, null);
                Connection host = joined();
                host.send(reason);
                host.close();
                until(() -> {
                    client.poll();
                    return client.phase() == GameClient.Phase.CLOSED;
                });
                assertEquals("The host left", client.closeReason(), "the last message arrives in both");
            }
            // Without a reason: a host that said goodbye, and one that was cut.
            try (Middle middle = new Middle(listener.port(), 0, (toHost, at, bytes) -> cut && !toHost && at >= BEFORE_RECORDS_DOWN ? null : bytes)) {
                GameClient client = new GameClient(TcpConnection.connect(middle.instead(listener.invitation()), ANA, PATIENCE), "v", "Ana", "", null, null);
                joined().close();
                until(() -> {
                    client.poll();
                    return client.phase() == GameClient.Phase.CLOSED;
                });
                assertEquals(cut ? "Connection lost" : "The host ended the connection", client.closeReason());
            }
        }
    }

    @Test
    void whatWasRecordedIsNoUseLater() throws Exception {
        byte[] recorded;
        try (Middle middle = new Middle(listener.port(), 0, (toHost, at, bytes) -> bytes)) {
            TcpConnection guest = TcpConnection.connect(middle.instead(listener.invitation()), ANA, PATIENCE);
            Connection host = joined();
            guest.send(text("take the sword"));
            guest.close();
            assertEquals(List.of("take the sword"), all(host));
            recorded = middle.seen(true);
        }
        for (int part : new int[] {recorded.length, 5 + Handshake.FIRST}) {
            try (Socket socket = new Socket(HERE, listener.port())) {
                socket.setSoTimeout(10_000);
                socket.getOutputStream().write(recorded, 0, part);
                // The host answers, because only the third message proves who is there, and then it does not go on.
                assertTrue(gone(socket));
                assertNull(listener.poll());
            }
        }
    }

    /** Reads until the other end closes. */
    private static boolean gone(Socket socket) {
        try {
            while (socket.getInputStream().read() >= 0) continue;
            return true;
        } catch (java.net.SocketTimeoutException e) {
            return false;
        } catch (IOException e) {
            return true;
        }
    }

    @Test
    void strangersWithoutTheSecretGetAnAnswerOrNothing() throws Exception {
        byte[] plain = java.nio.ByteBuffer.allocate(60).putInt(56).array(), newer = TcpConnection.hello(new byte[Handshake.FIRST]), wrong = TcpConnection.hello(new byte[Handshake.FIRST]);
        newer[4]++;
        for (byte[] sent : List.of(plain, newer, wrong)) {
            try (Socket socket = new Socket(HERE, listener.port())) {
                // Before the end of its time, or it would not be known from one that nobody answers.
                socket.setSoTimeout(TcpListener.HANDSHAKE_MILLIS - 500);
                socket.getOutputStream().write(sent);
                byte[] answer = {};
                try {
                    answer = socket.getInputStream().readAllBytes();
                } catch (java.net.SocketException closed) {
                    // With something unread it ends like this.
                }
                assertEquals(sent == plain ? 0 : 6, answer.length);
                if (sent != plain) assertEquals(sent == newer ? TcpConnection.OTHER_VERSION : TcpConnection.REFUSED, answer[5]);
            }
        }
        assertNull(listener.poll());
    }

    @Test
    void whoIsSlowHasFiveSecondsAndNoThread() throws Exception {
        int threads = threads();
        try (Socket slow = new Socket(HERE, listener.port()); Socket half = new Socket(HERE, listener.port()); Socket mute = new Socket(HERE, listener.port())) {
            long start = System.nanoTime();
            byte[] hello = TcpConnection.hello(new Handshake(listener.invitation().secret()).first(PlayerKey.random()));
            half.getOutputStream().write(hello);
            AtomicBoolean cut = new AtomicBoolean();
            Thread.ofPlatform().daemon().start(() -> {
                try {
                    for (byte b : hello) {
                        slow.getOutputStream().write(b);
                        Thread.sleep(200);
                    }
                } catch (IOException | InterruptedException e) {
                    cut.set(true);
                }
            });
            until(() -> listener.strangers() == 3);
            assertEquals(threads, threads());
            // Nobody waits because of them.
            TcpConnection guest = TcpConnection.connect(listener.invitation(), ANA, PATIENCE);
            joined().close();
            assertEquals(3, listener.strangers(), "they are still there");
            guest.close();
            mute.setSoTimeout(PATIENCE);
            half.setSoTimeout(PATIENCE);
            assertTrue(gone(mute) && gone(half));
            double seconds = (System.nanoTime() - start) / 1e9;
            // The slow one would need more than ten for its hello, and it is cut before.
            assertTrue(seconds > 4 && seconds < 10, "" + seconds);
            until(cut::get);
            until(() -> listener.strangers() == 0);
            assertNull(listener.poll());
        }
    }

    @Test
    void aCrowdOfStrangersDoesNotLeaveThePlayersOut() throws Exception {
        int threads = threads();
        List<Socket> crowd = new ArrayList<>();
        try {
            for (int i = 0; i < 40; i++) crowd.add(new Socket(HERE, listener.port()));
            until(() -> listener.strangers() > 0);
            Thread.sleep(300);
            assertEquals(TcpListener.MAX_FROM_ONE_PLACE, listener.strangers(), "from one place");
            for (int i = 0; i < 400; i++) {
                Socket socket = new Socket();
                crowd.add(socket);
                // Each one from another place.
                socket.bind(new InetSocketAddress(InetAddress.getByAddress(new byte[] {127, 0, (byte) (1 + i / 200), (byte) (1 + i % 200)}), 0));
                socket.connect(new InetSocketAddress(HERE, listener.port()), PATIENCE);
                assertTrue(listener.strangers() <= TcpListener.MAX_STRANGERS);
                if (i % 100 != 99) continue;
                TcpConnection guest = TcpConnection.connect(listener.invitation(), ANA, PATIENCE);
                Connection host = joined();
                guest.send(text("here"));
                until(() -> host.poll() != null);
                guest.close();
                host.close();
            }
            until(() -> threads() <= threads);
            assertTrue(listener.strangers() > TcpListener.MAX_STRANGERS / 2, "the crowd was there: " + listener.strangers());
        } finally {
            for (Socket socket : crowd) socket.close();
        }
    }

    @Test
    void closingFreesThePortAtOnce() throws Exception {
        for (int i = 0; i < 20; i++) {
            try (Socket stranger = new Socket(HERE, listener.port())) {
                Invitation before = listener.invitation();
                listener.close();
                listener = new TcpListener(HERE, before.port(), before.secret());
                assertEquals(before, listener.invitation());
                TcpConnection.connect(before, ANA, PATIENCE).close();
                assertTrue(stranger.isConnected());
            }
        }
    }

    /** One number for each player, and who came in with which key. */
    private static class Names implements NetGame {
        final Map<Integer, String> here = new TreeMap<>();

        @Override
        public String version() {
            return "names";
        }

        @Override
        public int maxPlayers() {
            return 4;
        }

        @Override
        public void join(int player, String name) {
            throw new AssertionError();
        }

        @Override
        public void join(int player, String name, String key) {
            here.put(player, name + " " + key);
        }

        @Override
        public void leave(int player) {
            here.remove(player);
        }

        @Override
        public void input(int player, InputCommand command, float seconds) {}

        @Override
        public void tick(float seconds) {}

        @Override
        public List<EntityState> entities() {
            return here.entrySet().stream().map(e -> new EntityState(e.getKey(), "hero of " + e.getValue().split(" ")[0], 0, 0, 0, 0, 0, "", 0, 1)).toList();
        }

        @Override
        public Map<String, Float> stats(int player) {
            return Map.of("id", (float) player);
        }

        @Override
        public List<GameEvent> drainEvents() {
            return List.of();
        }
    }

    private static final GameClient.Predictor STILL = new GameClient.Predictor() {
        @Override
        public void reset(EntityState state) {}

        @Override
        public void apply(InputCommand command, float seconds) {}

        @Override
        public EntityState state(EntityState base) {
            return base;
        }
    };

    private GameClient join(Invitation invitation, String name, PlayerKey key, String token, Map<String, byte[]> got) throws IOException {
        return new GameClient(TcpConnection.connect(invitation, key, PATIENCE), "names", name, token, STILL, new GameClient.AssetStore() {
            @Override
            public boolean has(AssetManifest.Entry entry) {
                return got.containsKey(entry.id());
            }

            @Override
            public void put(AssetManifest.Entry entry, byte[] bytes) {
                got.put(entry.id(), bytes);
            }
        });
    }

    private void play(GameServer server, BooleanSupplier done, GameClient... clients) throws InterruptedException {
        until(() -> {
            for (Connection c; (c = listener.poll()) != null; ) server.accept(c);
            server.tick();
            for (GameClient client : clients) {
                client.poll();
                client.input(1, 0, 0, 0);
            }
            return done.getAsBoolean();
        });
    }

    @Test
    void nobodyTakesTheNameOfAnother() throws Exception {
        Names game = new Names();
        GameServer server = new GameServer(game, 30, new AssetDatabase(), List.of());
        Invitation invitation = listener.invitation();
        GameClient ana = join(invitation, "Ana", ANA, "", new TreeMap<>());
        play(server, () -> !ana.stats().isEmpty(), ana);
        assertEquals(Map.of(ana.player(), "Ana " + ANA.name()), game.here);
        GameClient thief = join(invitation, "ana", PlayerKey.random(), "", new TreeMap<>());
        play(server, () -> thief.phase() == GameClient.Phase.CLOSED, ana, thief);
        assertEquals("Somebody in the match already has your name", thief.closeReason());
        // Ana closes the game without a goodbye and opens it again, so she has no token, only her key.
        ana.close("off");
        play(server, () -> true);
        GameClient late = join(invitation, "Ana", PlayerKey.random(), "", new TreeMap<>());
        play(server, () -> late.phase() == GameClient.Phase.CLOSED, late);
        assertEquals("Somebody in the match already has your name", late.closeReason(), "her place waits for her");
        GameClient again = join(invitation, "Ana", ANA, "", new TreeMap<>());
        play(server, () -> !again.stats().isEmpty(), again);
        assertEquals(ana.player(), again.player());
        // The key does not take the place of somebody with another name.
        GameClient second = join(invitation, "Bea", ANA, "", new TreeMap<>());
        play(server, () -> !second.stats().isEmpty(), again, second);
        assertNotEquals(again.player(), second.player());
        assertEquals(2, game.here.size());
        server.close("Done");
    }

    /** Each request may read a file and sends 256 KB, so many at once stopped the match for everybody. */
    @Test
    void aFloodOfRequestsDoesNotStopTheMatch(@TempDir Path folder) throws Exception {
        for (String name : List.of("a", "b")) Files.write(folder.resolve(name), new byte[300_000]);
        int[] reads = {0};
        AssetDatabase assets = new AssetDatabase();
        assets.mount("s", path -> {
            reads[0]++;
            return AssetDatabase.folder(folder).read(path);
        });
        GameServer server = new GameServer(new Names(), 30, assets, AssetManifest.of(assets, List.of(ResourceId.parse("s:a"), ResourceId.parse("s:b")), List.of()));
        TcpConnection guest = TcpConnection.connect(listener.invitation(), ANA, PATIENCE);
        server.accept(joined());
        guest.send(new Message.Hello(Message.PROTOCOL, "names", "Ana", "").encode());
        for (int i = 0; i < 600; i++) guest.send(new Message.AssetRequest(i % 2 == 0 ? "s:a" : "s:b", 0).encode());
        Thread.sleep(300);
        reads[0] = 0;
        for (int i = 0; i < 10; i++) server.tick();
        assertTrue(reads[0] <= 10 && reads[0] > 0, reads[0] + " files in 10 ticks");
        guest.close();
    }

    /** A guest that sends large messages fills some memory of the host, and no more. */
    @Test
    void whatWaitsToBeReadHasALimit() throws Exception {
        TcpConnection guest = TcpConnection.connect(listener.invitation(), ANA, PATIENCE);
        Connection host = joined();
        for (int i = 0; i < 200; i++) guest.send(new byte[TcpConnection.CLIENT_LIMIT]);
        until(() -> !guest.isOpen());
        int kept = 0;
        while (host.poll() != null) kept++;
        assertTrue(kept >= 30 && kept <= 32, kept + " messages");
        until(host::cut);
    }

    /** Join, download, play, lose the line, come back and hear the last word, with 40 ms each way, and nothing of it can be read outside. */
    @Test
    void aWholeMatchIsPlayedAndNothingIsSeen(@TempDir Path folder) throws Exception {
        String level = "{\"name\":\"The secret garden of Leonora\"}\n".repeat(20_000);
        Files.writeString(folder.resolve("level.json"), level);
        AssetDatabase assets = new AssetDatabase();
        assets.mount("s", AssetDatabase.folder(folder));
        Names game = new Names();
        GameServer server = new GameServer(game, 30, assets, AssetManifest.of(assets, List.of(ResourceId.parse("s:level.json")), List.of()));
        PlayerKey leonora = PlayerKey.random();
        try (Middle middle = new Middle(listener.port(), 40, (toHost, at, bytes) -> bytes)) {
            Invitation invitation = middle.instead(listener.invitation());
            Map<String, byte[]> got = new TreeMap<>();
            GameClient bea = join(invitation, "Beatrice", ANA, "", new TreeMap<>()), leo = join(invitation, "Leonora", leonora, "", got);
            play(server, () -> bea.entities().size() == 2 && leo.entities().size() == 2, bea, leo);
            assertArrayEquals(text(level), got.get("s:level.json"));
            assertTrue(leo.pendingInputs() > 1, "with latency there are commands on the way");
            // The line breaks and she returns with her token.
            GameClient lost = leo;
            lost.close("Connection lost");
            GameClient back = join(invitation, "Leonora", leonora, lost.token(), got);
            int shown = bea.latestTick();
            play(server, () -> !back.stats().isEmpty() && bea.latestTick() > shown + 100, bea, back);
            assertEquals(lost.player(), back.player());
            server.close("The host left");
            until(() -> {
                bea.poll();
                back.poll();
                return bea.phase() == GameClient.Phase.CLOSED && back.phase() == GameClient.Phase.CLOSED;
            });
            assertEquals("The host left", bea.closeReason());
            assertEquals("The host left", back.closeReason());
            for (boolean up : new boolean[] {true, false}) {
                String seen = new String(middle.seen(up), StandardCharsets.ISO_8859_1);
                assertTrue(seen.length() > (up ? 5000 : 2 * level.length()), "it all went through here: " + seen.length());
                for (String word : List.of("Leonora", "Beatrice", "garden", "names", "level.json", "s:", "hero of", "The host", listener.invitation().secret().text(), lost.token(),
                        new String(HexFormat.of().parseHex(leonora.name()), StandardCharsets.ISO_8859_1), new String(leonora.name().getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1))) {
                    // Two letters appear by chance in this many bytes.
                    if (word.length() > 3) assertFalse(seen.contains(word), word);
                }
            }
        }
    }

    /** What the system says of a socket does not help who wants to play. */
    @Test
    void whoCannotJoinHearsWhatToDo() throws Exception {
        int free;
        try (java.net.ServerSocket socket = new java.net.ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            free = socket.getLocalPort();
        }
        assertEquals(TcpConnection.NOT_OPEN, assertThrows(IOException.class, () -> TcpConnection.connect(new Invitation("127.0.0.1", free, Secret.random()), PlayerKey.random(), 4000)).getMessage());
        assertEquals(TcpConnection.NO_PLACE, assertThrows(IOException.class, () -> TcpConnection.connect(new Invitation("no-such-computer.invalid", free, Secret.random()), PlayerKey.random(), 4000)).getMessage());
        // It takes the call and says nothing.
        try (java.net.ServerSocket quiet = new java.net.ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            assertEquals(TcpConnection.SILENT, assertThrows(IOException.class, () -> TcpConnection.connect(new Invitation("127.0.0.1", quiet.getLocalPort(), Secret.random()), PlayerKey.random(), 300)).getMessage());
        }
    }
}
