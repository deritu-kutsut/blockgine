package dev.deritu.blockgine.net;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** What players say, mark and see of each other, and what somebody who writes their own messages gets out of it. */
class ChatTest {
    private static final class Room implements NetGame {
        final Map<Integer, String> here = new TreeMap<>();
        final List<String> news = new ArrayList<>();
        /** The team of each name that has one. */
        final Map<String, String> teams = new TreeMap<>();

        @Override
        public boolean together(int from, int to) {
            return java.util.Objects.equals(teams.get(here.get(from)), teams.get(here.get(to)));
        }

        @Override
        public String version() {
            return "room";
        }

        @Override
        public int maxPlayers() {
            return 4;
        }

        @Override
        public void join(int player, String name) {
            here.put(player, name);
        }

        @Override
        public void leave(int player) {
            news.add("leave " + here.remove(player));
        }

        @Override
        public void away(int player, boolean away) {
            news.add((away ? "away " : "back ") + here.get(player));
        }

        @Override
        public boolean mark(int player, int entity, float x, float y, float z) {
            return x < 100 && (entity == 0 || here.containsKey(entity));
        }

        @Override
        public void input(int player, InputCommand command, float seconds) {}

        @Override
        public void tick(float seconds) {}

        @Override
        public List<EntityState> entities() {
            return here.keySet().stream().map(id -> new EntityState(id, "hero", 0, 0, 0, 0, 0, "", 0, 1)).toList();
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

    private static final class Guest {
        final LocalConnection line;
        final GameClient client;
        final List<Message.Talk> heard = new ArrayList<>();
        final List<Message.Mark> marks = new ArrayList<>();
        boolean silent;

        Guest(LocalConnection line, String name, String token) {
            this.line = line;
            client = new GameClient(line, "room", name, token, new GameClient.Predictor() {
                @Override
                public void reset(EntityState state) {}

                @Override
                public void apply(InputCommand command, float seconds) {}

                @Override
                public EntityState state(EntityState base) {
                    return base;
                }
            }, null);
            client.onTalk(heard::add);
            client.onMark(marks::add);
        }

        List<String> said() {
            return heard.stream().filter(talk -> talk.news() == Message.News.SAID).map(Message.Talk::text).toList();
        }

        List<String> news() {
            return heard.stream().filter(talk -> talk.news() != Message.News.SAID).map(talk -> talk.news() + " " + talk.name()).toList();
        }
    }

    private final long[] now = {1000};
    private final Room room = new Room();
    private final GameServer server = new GameServer(room, 30, new AssetDatabase(), List.of());
    private final List<Guest> guests = new ArrayList<>();

    ChatTest() {
        server.clock(() -> now[0] * 1_000_000);
    }

    private Guest join(String name, int latency) {
        return join(name, latency, "");
    }

    private Guest join(String name, int latency, String token) {
        LocalConnection[] pair = LocalConnection.pair(() -> now[0], latency, 0);
        server.accept(pair[0]);
        Guest guest = new Guest(pair[1], name, token);
        guests.add(guest);
        run(40);
        return guest;
    }

    private void run(int ticks) {
        for (int i = 0; i < ticks; i++) {
            now[0] += 33;
            server.tick();
            for (Guest guest : guests) {
                if (guest.silent) continue;
                guest.client.poll();
                guest.client.input(0, 0, 0, 0);
            }
        }
    }

    /** Reading takes another thread, so the ticks wait for it. */
    private void until(java.util.function.BooleanSupplier done) throws InterruptedException {
        for (int i = 0; i < 1000 && !done.getAsBoolean(); i++) {
            run(1);
            Thread.sleep(1);
        }
        assertTrue(done.getAsBoolean());
    }

    @Test
    void whatATeamSaysAndMarksNeverLeavesForItsRivals() {
        room.teams.putAll(Map.of("Ana", "red", "Bea", "red", "Rival", "blue"));
        Guest ana = join("Ana", 5), bea = join("Bea", 5), rival = join("Rival", 5);
        List<Integer> passed = new ArrayList<>();
        rival.client.onTalk(talk -> passed.add(0));
        rival.client.onMark(mark -> passed.add(1));
        ana.client.say("behind the wall", true);
        ana.client.mark(0, 3, 1, 4);
        run(20);
        assertEquals(List.of(), passed, "the client of a rival got it, though it may not show it");
        for (Guest guest : List.of(ana, bea)) {
            Message.Talk last = guest.heard.getLast();
            assertEquals(List.of(Message.News.TEAM, "Ana", "behind the wall"), List.of(last.news(), last.name(), last.text()));
            assertEquals(1, guest.marks.size());
        }
        ana.client.say("hello all");
        run(20);
        assertEquals(List.of(0), passed);
        assertEquals(List.of("hello all"), bea.said());
    }

    private static PlayerSkin painted(int color) {
        int[] pixels = new int[64 * 64];
        java.util.Arrays.fill(pixels, color);
        return PlayerSkin.of(pixels, color % 2 == 0);
    }

    @Test
    void skinsArriveAndTheBadOnesDoNot() throws Exception {
        Guest ana = join("Ana", 0), bea = join("Bea", 10);
        ana.client.skin(painted(0xFF000002));
        until(() -> bea.client.skin(ana.client.player()) != null);
        assertArrayEquals(painted(0xFF000002).png(), bea.client.skin(ana.client.player()).png());
        assertTrue(bea.client.skin(ana.client.player()).slim());
        assertNull(ana.client.skin(ana.client.player()), "nobody hears of their own");
        // Whoever comes later gets it too.
        Guest cleo = join("Cleo", 10);
        until(() -> cleo.client.skin(ana.client.player()) != null);
        // What is no picture, by the number of another one, changes nothing and throws nobody out.
        bea.line.send(new Message.Skin(ana.client.player(), true, 100, 0, new byte[100]).encode());
        for (int i = 0; i < 40; i++) {
            run(1);
            Thread.sleep(1);
        }
        assertEquals(GameClient.Phase.PLAYING, bea.client.phase());
        assertNull(cleo.client.skin(bea.client.player()));
        assertArrayEquals(painted(0xFF000002).png(), cleo.client.skin(ana.client.player()).png());
        // A flood is cut: what counts is what came first.
        for (int i = 10; i < 200; i++) bea.client.skin(painted(0xFF000000 | i));
        until(() -> cleo.client.skin(bea.client.player()) != null);
        for (int i = 0; i < 40; i++) {
            run(1);
            Thread.sleep(1);
        }
        assertArrayEquals(painted(0xFF00000B).png(), cleo.client.skin(bea.client.player()).png(), "two more after the bad one");
        int gone = ana.client.player();
        ana.line.close();
        run(30 * 62);
        assertNull(cleo.client.skin(gone), "the number may be of somebody else later");
        // A message that lies about its size is thrown out, as any other.
        cleo.line.send(new Message.Skin(0, true, PlayerSkin.MAX + 1, 0, new byte[10]).encode());
        run(5);
        assertEquals(GameClient.Phase.CLOSED, cleo.client.phase());
    }

    @Test
    void aBadHostIsReadWithTheSameCare() throws Exception {
        LocalConnection[] pair = LocalConnection.pair(() -> now[0], 0, 0);
        Guest guest = new Guest(pair[1], "Ana", "");
        for (Message message : List.of(new Message.Welcome(1, "t", 30, List.of()), new Message.Members(List.of(new Message.Member(1, "Ana", 0, false), new Message.Member(2, "Bea", 0, true))))) pair[0].send(message.encode());
        for (Message.Skin part : painted(0xFF112233).parts(2)) pair[0].send(part.encode());
        for (Message.Skin part : painted(0xFF112233).parts(99)) pair[0].send(part.encode());
        for (int i = 0; i < 1000 && guest.client.skin(2) == null; i++) {
            guest.client.poll();
            Thread.sleep(1);
        }
        assertNotNull(guest.client.skin(2));
        assertNull(guest.client.skin(99));
        pair[0].send(new Message.Skin(2, true, 50, 0, new byte[50]).encode());
        for (int i = 0; i < 1000 && guest.client.skin(2) != null; i++) {
            guest.client.poll();
            Thread.sleep(1);
        }
        assertNull(guest.client.skin(2), "a refused one gives the default");
        assertEquals(GameClient.Phase.PLAYING, guest.client.phase());
    }

    @Test
    void aLineHasNoTricks() {
        assertEquals("hello world", Chat.clean("  hello \n\t world\r\n", 200));
        assertEquals("cred", Chat.clean("\u00A7cre\u00A7d", 200));
        assertEquals("", Chat.clean("\u200B\u202E\u2066\uFEFF\u0000\u0007\u2028\u3164\u00AD", 200));
        assertEquals("evil txt", Chat.clean("evil\u202E txt", 200));
        assertEquals("http://example.com", Chat.clean("http://example.com", 200));
        assertEquals("a\u0301\u0301\u0301b", Chat.clean("a" + "\u0301".repeat(50) + "b", 200));
        assertEquals("\u3042\u4F60 \uD83D\uDE00", Chat.clean("\u3042\u4F60 \uD83D\uDE00\uD83D", 200));
        String cut = Chat.clean("\uD83D\uDE00".repeat(300), 200);
        assertEquals(200, cut.codePointCount(0, cut.length()));
        assertEquals(cut, Chat.clean(cut, 200), "what is clean stays the same");
        for (String good : List.of("Ana", "Player_1", "Jos\u00E9 Luis")) assertTrue(Chat.name(good), good);
        for (String bad : List.of("", " Ana", "A  b", "<Ana>", "\u00A7cAna", "An\u200Ba", "Ana\n", "\u202EanA", "x".repeat(25))) assertFalse(Chat.name(bad), bad);
    }

    @Test
    void everybodyReadsALineAndTheNews() {
        Guest ana = join("Ana", 0), bea = join("Bea", 20);
        ana.client.say(" hi \u00A7kall ");
        run(5);
        assertEquals(List.of("hi kall"), ana.said());
        assertEquals(List.of("hi kall"), bea.said());
        assertEquals("Ana", bea.heard.getLast().name());
        assertEquals(List.of("JOINED Ana", "JOINED Bea"), ana.news());
        assertEquals(List.of("Ana", "Bea"), ana.client.members().stream().map(Message.Member::name).toList());
        assertTrue(ana.client.member(ana.client.player()).host());
        assertFalse(ana.client.member(bea.client.player()).host());
        bea.client.close("bye");
        run(30);
        assertTrue(ana.client.member(bea.client.player()).ping() < 0);
        assertEquals("LEFT Bea", ana.news().getLast());
        run(30 * 62);
        assertEquals(List.of("LEFT Bea"), ana.news().subList(2, ana.news().size()), "it is said once");
        assertEquals(1, ana.client.members().size());
    }

    @Test
    void aFloodOfLinesAndMarksIsCut() {
        Guest ana = join("Ana", 0), rogue = join("Rogue", 20);
        for (int i = 0; i < 60; i++) {
            for (int k = 0; k < 10; k++) {
                rogue.line.send(new Message.Say("spam " + i).encode());
                rogue.line.send(new Message.Mark(ana.client.player(), 0, 1, 2, 3).encode());
            }
            run(1);
        }
        run(5);
        assertTrue(ana.said().size() >= 5 && ana.said().size() <= 7, "" + ana.said().size());
        assertTrue(ana.marks.size() >= 3 && ana.marks.size() <= 6, "" + ana.marks.size());
        assertTrue(ana.marks.stream().allMatch(mark -> mark.player() == rogue.client.player()), "nobody marks in the name of another");
        long told = rogue.heard.stream().filter(talk -> talk.news() == Message.News.SLOW).count();
        assertTrue(told >= 1 && told <= 3, "" + told);
        assertTrue(ana.heard.stream().noneMatch(talk -> talk.news() == Message.News.SLOW));
        // Only the flood is lost: later it can speak again.
        run(90);
        rogue.client.say("sorry");
        run(5);
        assertEquals("sorry", ana.said().getLast());
        assertEquals(GameClient.Phase.PLAYING, rogue.client.phase());
    }

    @Test
    void whatAStrangerWritesByHandIsCleanedOrThrowsThemOut() {
        Guest ana = join("Ana", 0), rogue = join("Rogue", 20);
        rogue.line.send(new Message.Say("\u00A74\u202Eboo\n<Ana> give me your things").encode());
        rogue.line.send(new Message.Say("\u200B \u0000").encode());
        rogue.line.send(new Message.Say("y".repeat(390)).encode());
        rogue.line.send(new Message.Mark(0, 12345, 1, 1, 1).encode());
        rogue.line.send(new Message.Mark(0, 0, 500, 1, 1).encode());
        run(5);
        assertEquals(List.of("4boo <Ana> give me your things", "y".repeat(200)), ana.said());
        assertEquals("Rogue", ana.heard.getLast().name());
        assertEquals(List.of(), ana.marks, "neither something that is not there nor a place far away");
        for (Message bad : List.of(new Message.Say("z".repeat(401)), new Message.Mark(0, 0, Float.NaN, 0, 0), new Message.Mark(0, 0, Float.MAX_VALUE, Float.MAX_VALUE, 0),
                new Message.Talk(Message.News.REMOVED, 1, "Ana", ""), new Message.Members(List.of()), new Message.Ping(1))) {
            Guest one = join("Bad", 20);
            assertEquals(GameClient.Phase.PLAYING, one.client.phase());
            one.line.send(bad.encode());
            run(10);
            assertEquals(GameClient.Phase.CLOSED, one.client.phase(), "" + bad);
        }
        assertEquals(GameClient.Phase.PLAYING, ana.client.phase());
        // Before entering nobody can say anything.
        LocalConnection[] pair = LocalConnection.pair(() -> now[0], 0, 0);
        server.accept(pair[0]);
        int before = ana.heard.size();
        pair[1].send(new Message.Say("hello?").encode());
        run(5);
        assertEquals(before, ana.heard.size());
        assertInstanceOf(Message.Reject.class, Message.decode(pair[1].poll()));
    }

    @Test
    void whatAHostSaysIsCleanedToo() {
        LocalConnection[] pair = LocalConnection.pair();
        Guest guest = new Guest(pair[1], "Ana", "");
        pair[0].send(new Message.Welcome(5, "t", 30, List.of()).encode());
        guest.client.poll();
        pair[0].send(new Message.Talk(Message.News.SAID, 9, "\u00A7cBo\nb", "\u202Ehi\u00A7k").encode());
        pair[0].send(new Message.Members(List.of(new Message.Member(5, "\u00A7aAna\u200B", Integer.MAX_VALUE, false), new Message.Member(9, "x".repeat(300), -50, true))).encode());
        guest.client.poll();
        assertEquals(new Message.Talk(Message.News.SAID, 9, "cBo b", "hik"), guest.heard.getFirst());
        assertEquals(List.of(new Message.Member(5, "aAna", 99_999, false), new Message.Member(9, "x".repeat(24), -1, true)), guest.client.members());
        byte[] many = new Message.Members(java.util.Collections.nCopies(65, new Message.Member(1, "a", 0, false))).encode(), kind = new Message.Talk(Message.News.SAID, 1, "a", "b").encode();
        assertThrows(IllegalArgumentException.class, () -> Message.decode(many));
        kind[1] = (byte) Message.News.values().length;
        assertThrows(IllegalArgumentException.class, () -> Message.decode(kind));
    }

    @Test
    void thePingIsMeasuredAndCannotBeInvented() {
        Guest ana = join("Ana", 0), far = join("Far", 200);
        run(90);
        int ping = ana.client.member(far.client.player()).ping();
        assertTrue(ping >= 400 && ping <= 480, "200 ms in each direction: " + ping);
        assertTrue(ana.client.member(ana.client.player()).ping() <= 40);
        // One that does not answer looks slower and slower, whatever it says of the numbers that it was not asked for.
        far.silent = true;
        for (int i = 0; i < 90; i++) {
            far.line.send(new Message.Pong(i).encode());
            far.line.send(new Message.Pong(0).encode());
            run(1);
        }
        assertTrue(ana.client.member(far.client.player()).ping() > 1500, "" + ana.client.member(far.client.player()).ping());
    }

    @Test
    void theGameKnowsWhenNobodyIsAtTheControls() {
        Guest ana = join("Ana", 0), bea = join("Bea", 20);
        assertEquals(List.of(), room.news);
        bea.silent = ana.silent = true;
        run(60);
        assertEquals(List.of("away Bea"), room.news, "and the player of this computer is never away");
        bea.silent = ana.silent = false;
        run(10);
        assertEquals(List.of("away Bea", "back Bea"), room.news);
        bea.client.close("bye");
        run(2);
        assertEquals("away Bea", room.news.getLast(), "without a connection it does not wait");
        Guest again = join("Bea", 20, bea.client.token());
        assertEquals(bea.client.player(), again.client.player());
        assertEquals("back Bea", room.news.getLast());
        assertEquals(List.of("LEFT Bea", "BACK Bea"), ana.news().subList(2, 4));
    }

    @Test
    void aLongSilenceIsABrokenLineButABusyComputerIsNot() {
        Guest ana = join("Ana", 20);
        long[] nanos = {0};
        ana.client.clock(() -> nanos[0]);
        // Reading a level stopped this computer for a minute.
        nanos[0] += 60_000_000_000L;
        ana.client.poll();
        assertEquals(GameClient.Phase.PLAYING, ana.client.phase());
        for (int i = 0; i < 9 * 30; i++) {
            nanos[0] += 33_000_000;
            ana.client.poll();
        }
        assertEquals(GameClient.Phase.PLAYING, ana.client.phase());
        for (int i = 0; i < 2 * 30; i++) {
            nanos[0] += 33_000_000;
            ana.client.poll();
        }
        assertEquals(GameClient.Phase.CLOSED, ana.client.phase());
        assertTrue(ana.client.lost());
    }

    @Test
    void theHostRemovesByKeyUntilTheMatchEnds() throws Exception {
        PlayerKey key = PlayerKey.random();
        Guest host = join("Host", 0);
        assertFalse(server.remove(host.client.player()), "nobody removes the player of this computer");
        assertFalse(server.remove(12345));
        try (TcpListener listener = new TcpListener(InetAddress.getLoopbackAddress(), 0, Secret.random())) {
            GameClient bea = enter(listener, key, "Bea");
            assertEquals(GameClient.Phase.PLAYING, bea.phase());
            assertTrue(server.remove(bea.player()));
            until(listener, bea, () -> bea.phase() == GameClient.Phase.CLOSED);
            assertEquals(GameServer.REMOVED, bea.closeReason());
            assertFalse(bea.lost(), "so it does not try again by itself");
            assertEquals(List.of("Host"), List.copyOf(room.here.values()));
            run(2);
            assertEquals(List.of("JOINED Host", "JOINED Bea", "REMOVED Bea"), host.news());
            // Neither with the same name nor with another.
            for (String name : List.of("Bea", "Someone")) {
                GameClient back = enter(listener, key, name);
                assertEquals(GameClient.Phase.CLOSED, back.phase());
                assertEquals(GameServer.REMOVED, back.closeReason());
            }
            GameClient other = enter(listener, PlayerKey.random(), "Bea");
            assertEquals(GameClient.Phase.PLAYING, other.phase());
            // One whose connection broke is not safe from it.
            int gone = other.player();
            other.close("bye");
            until(listener, null, () -> room.news.getLast().equals("away Bea"));
            assertTrue(server.remove(gone));
            assertEquals(List.of("Host"), List.copyOf(room.here.values()));
        }
    }

    private GameClient enter(TcpListener listener, PlayerKey key, String name) throws Exception {
        GameClient client = new GameClient(TcpConnection.connect(listener.invitation(), key, 2000), "room", name, "", new GameClient.Predictor() {
            @Override
            public void reset(EntityState state) {}

            @Override
            public void apply(InputCommand command, float seconds) {}

            @Override
            public EntityState state(EntityState base) {
                return base;
            }
        }, new GameClient.AssetStore() {
            @Override
            public boolean has(AssetManifest.Entry entry) {
                return true;
            }

            @Override
            public void put(AssetManifest.Entry entry, byte[] bytes) {}
        });
        until(listener, client, () -> !client.stats().isEmpty() || client.phase() == GameClient.Phase.CLOSED);
        return client;
    }

    private void until(TcpListener listener, GameClient client, java.util.function.BooleanSupplier done) throws InterruptedException {
        for (long limit = System.nanoTime() + 10_000_000_000L; !done.getAsBoolean(); Thread.sleep(1)) {
            assertTrue(System.nanoTime() < limit, "it took too long");
            for (Connection c; (c = listener.poll()) != null; ) server.accept(c);
            run(1);
            if (client == null) continue;
            client.poll();
            client.input(0, 0, 0, 0);
        }
    }
}
