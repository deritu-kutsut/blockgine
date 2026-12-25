package dev.deritu.blockgine.net;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.AssetException;
import dev.deritu.blockgine.core.ResourceId;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.LongSupplier;

/** Authority of a match. It runs without a screen: call {@link #tick()} at the tick rate from a single thread. */
public final class GameServer {
    private static final System.Logger LOG = System.getLogger("Blockgine/Server");
    private static final int CHUNK = 256 * 1024;
    private static final int TIMEOUT_SECONDS = 30, RECONNECT_SECONDS = 60;
    /** Commands a player may save up after a network stall. More than this would be a speed hack. */
    private static final int MAX_CREDIT = 10;
    /** Commands of one player in a tick, at the most. All of them at once would be a leap for the others. */
    private static final int CAUGHT_UP = 2;
    private static final int MAX_QUEUED = 60;
    /** Someone who has not entered by then frees the place, even if they keep sending messages. */
    private static final int ENTER_SECONDS = 120;
    private static final int MAX_SESSIONS = 64, MESSAGES_PER_TICK = 64;
    /** Without commands for this long, nobody is at the controls. */
    private static final float AWAY_SECONDS = 1.5f;
    /** Lines and marks that somebody may send at once, and how many come back in a second. */
    private static final int LINES = 5, MARKS = 3;
    private static final float LINES_BACK = 0.5f, MARKS_BACK = 1;
    /** The same for skins. A player sends one when they enter, and another one after a cut. */
    private static final int SKINS = 3;
    private static final float SKINS_BACK = 1 / 60f;
    /** Seconds. A line that takes longer to come back is said to take this. */
    private static final int MOST_DELAY = 5;
    public static final String REMOVED = "The host removed you from the match";

    private static final class Session {
        Connection connection;
        int player;
        String token, name;
        /** See {@link Connection#peer}. */
        String key = "";
        /** {@code ready}: this connection has every resource. {@code joined}: the character is in the match. */
        boolean ready, joined;
        int silentTicks, awayTicks, outsideTicks, lastInput, credit = MAX_CREDIT;
        final List<InputCommand> queue = new ArrayList<>();
        /** What this connection knows. Null until the first snapshot. */
        Message.Snapshot sent;
        final Chat.Allowance lines, marks;
        /** Ticks since the last command, and what the game and the others know about it. */
        int idleTicks, warnedAt = Integer.MIN_VALUE / 2;
        boolean away, missed;
        /** The number that has to come back and when it went out, or 0, and the last milliseconds that it took. */
        int pingNumber, ping;
        long pingAt;
        /** The tick when that number went out, and how many ticks are said to go by until something comes back. */
        int pingTick, delay;
        final Chat.Allowance skins;
        /** What is arriving, what is being read, and the last good one with its number. */
        final PlayerSkin.Parts parts = new PlayerSkin.Parts();
        CompletableFuture<PlayerSkin> reading;
        PlayerSkin skin;
        int skinNumber;
        /** The number of the skin of each player that this connection has. */
        final Map<Integer, Integer> dressed = new HashMap<>();

        Session(int tickRate) {
            lines = new Chat.Allowance(LINES, LINES_BACK / tickRate);
            marks = new Chat.Allowance(MARKS, MARKS_BACK / tickRate);
            skins = new Chat.Allowance(SKINS, SKINS_BACK / tickRate);
        }
    }

    private final NetGame game;
    private final int tickRate;
    private final List<AssetManifest.Entry> manifest;
    private final Map<String, AssetManifest.Entry> shared = new HashMap<>();
    private final AssetDatabase assets;
    private final List<Session> sessions = new ArrayList<>();
    private final SecureRandom random = new SecureRandom();
    private static final int MAX_PLAYER_ID = 499;
    private int tick, nextPlayer = 1, skinsRead;
    /** The last resource sent, because each one is asked for in several parts. */
    private String sharedId = "";
    private byte[] sharedBytes;
    /** The keys of those who were removed. */
    private final Set<String> removed = new HashSet<>();
    private LongSupplier clock = System::nanoTime;
    private boolean membersChanged, closing;

    public GameServer(NetGame game, int tickRate, AssetDatabase assets, List<AssetManifest.Entry> manifest) {
        this.game = game;
        this.tickRate = tickRate;
        this.assets = assets;
        this.manifest = manifest;
        for (AssetManifest.Entry entry : manifest) shared.put(entry.id(), entry);
    }

    public void accept(Connection connection) {
        if (sessions.size() >= MAX_SESSIONS) {
            connection.close();
            return;
        }
        Session session = new Session(tickRate);
        session.connection = connection;
        sessions.add(session);
    }

    public int players() {
        int count = 0;
        for (Session session : sessions) if (session.player != 0) count++;
        return count;
    }

    /** The nanoseconds that pings are measured with. */
    void clock(LongSupplier nanos) {
        clock = nanos;
    }

    /**
     * Takes a player out of the match, and whoever has the same key cannot come back to it. Returns false when there is no such player or it is
     * the one of this computer. The character leaves as with any other goodbye.
     */
    public boolean remove(int player) {
        Session session = sessions.stream().filter(one -> one.player == player && player != 0).findFirst().orElse(null);
        if (session == null || session.connection != null && session.connection.here()) return false;
        if (!session.key.isEmpty()) removed.add(session.key);
        if (session.joined) tell(Message.News.REMOVED, session, "");
        session.missed = true;
        if (session.connection != null) reject(session, REMOVED);
        else gone(session);
        return true;
    }

    /** One line of the chat for everybody. */
    private void tell(Message.News news, Session about, String text) {
        membersChanged |= news != Message.News.SAID;
        if (!closing) broadcast(new Message.Talk(news, about.player, about.name, text));
    }

    /** What only those together with somebody get. The others are not even told that there was something. */
    private void share(Session from, Message message) {
        byte[] data = message.encode();
        for (Session session : sessions) if (session.ready && session.connection != null && (session == from || game.together(from.player, session.player))) session.connection.send(data);
    }

    private void broadcast(Message message) {
        byte[] data = message.encode();
        for (Session session : sessions) if (session.ready && session.connection != null) session.connection.send(data);
    }

    /** Once in each second: who is here, and how far. */
    private void members() {
        if (tick % tickRate == 0) {
            for (Session session : sessions) {
                if (!session.ready || session.connection == null || session.pingNumber != 0) continue;
                // Nobody can answer before it arrives.
                while (session.pingNumber == 0) session.pingNumber = random.nextInt();
                session.pingAt = clock.getAsLong();
                session.pingTick = tick;
                session.connection.send(new Message.Ping(session.pingNumber).encode());
            }
        }
        if (!membersChanged && tick % tickRate != 0) return;
        membersChanged = false;
        broadcast(new Message.Members(sessions.stream().filter(session -> session.joined).map(session -> new Message.Member(session.player, session.name,
                session.connection == null ? -1 : ping(session), session.connection != null && session.connection.here())).toList()));
    }

    /** Gives each one the skins that they do not have yet, one in each tick. Who has none, or a bad one, is seen with the same default everywhere. */
    private void skins() {
        for (Session session : sessions) {
            if (session.reading == null || !session.reading.isDone()) continue;
            PlayerSkin read = session.reading.isCompletedExceptionally() ? null : session.reading.join();
            session.reading = null;
            if (read == null) continue;
            session.skin = read;
            session.skinNumber = ++skinsRead;
        }
        for (Session session : sessions) {
            if (!session.ready || session.connection == null) continue;
            for (Session other : sessions) {
                if (other == session || !other.joined || other.skin == null || session.dressed.getOrDefault(other.player, 0) == other.skinNumber) continue;
                session.dressed.put(other.player, other.skinNumber);
                for (Message.Skin part : other.skin.parts(other.player)) session.connection.send(part.encode());
                break;
            }
        }
    }

    private int ping(Session session) {
        // One that takes long is seen before it comes back.
        int waited = session.pingNumber == 0 ? 0 : (int) Math.min(99_999, (clock.getAsLong() - session.pingAt) / 1_000_000);
        return Math.max(session.ping, waited);
    }

    /** Tells the game who has nobody at the controls. */
    private void watch(Session session) {
        boolean here = session.connection != null && session.connection.here();
        boolean away = !here && (session.connection == null || !session.ready || session.idleTicks++ > AWAY_SECONDS * tickRate);
        if (!session.joined || away == session.away) return;
        session.away = away;
        game.away(session.player, away);
    }

    public void tick() {
        float seconds = 1f / tickRate;
        for (Session session : List.copyOf(sessions)) {
            receive(session);
            if (session.ready && session.connection != null) applyInputs(session, seconds);
            expire(session);
            if (sessions.contains(session)) watch(session);
        }
        members();
        // After the list, because nobody listens to a skin of a stranger.
        skins();
        game.tick(seconds);
        tick++;
        List<byte[]> events = new ArrayList<>();
        for (GameEvent event : game.drainEvents()) events.add(new Message.Event(event).encode());
        List<EntityState> entities = List.copyOf(game.entities());
        for (Session session : sessions) {
            if (!session.ready || session.connection == null) continue;
            for (byte[] event : events) session.connection.send(event);
            Message.Snapshot now = new Message.Snapshot(tick, session.lastInput, entities, Map.copyOf(game.stats(session.player)));
            session.connection.send((session.sent == null ? now : Message.since(session.sent, now)).encode());
            session.sent = now;
        }
    }

    private void receive(Session session) {
        if (session.connection == null) return;
        session.silentTicks++;
        session.lines.tick();
        session.marks.tick();
        session.skins.tick();
        byte[] data;
        // What does not fit in this tick waits for the next one, so nobody can stall the match.
        for (int i = 0; i < MESSAGES_PER_TICK && session.connection != null && (data = session.connection.poll()) != null; i++) {
            session.silentTicks = 0;
            try {
                Message message = Message.decode(data);
                handle(session, message);
                // Each one may be read from the disk and is long to send. A player asks for the next when this one arrives.
                if (message instanceof Message.AssetRequest) break;
            } catch (IllegalArgumentException e) {
                reject(session, "Invalid message");
            }
        }
    }

    private void handle(Session session, Message message) {
        switch (message) {
            case Message.Hello hello when session.player == 0 -> hello(session, hello);
            case Message.Ready ready when session.player != 0 && !session.ready -> {
                session.ready = true;
                session.idleTicks = 0;
                if (!session.joined) game.join(session.player, session.name, session.key);
                if (!session.joined || session.missed) tell(session.joined ? Message.News.BACK : Message.News.JOINED, session, "");
                session.joined = true;
                session.missed = false;
            }
            case Message.Input input when session.ready -> {
                session.idleTicks = 0;
                // Old or repeated commands are dropped, and a flood never grows the queue.
                int last = session.queue.isEmpty() ? session.lastInput : session.queue.getLast().sequence();
                if (input.command().sequence() > last && session.queue.size() < MAX_QUEUED) session.queue.add(input.command().sanitized());
            }
            case Message.AssetRequest request when session.player != 0 -> sendAsset(session, request);
            case Message.Say say when session.ready -> say(session, say.text(), say.team());
            case Message.Mark mark when session.ready -> {
                // What it marks may have just gone, and then the place is still good.
                if (session.marks.take() && game.mark(session.player, mark.entity(), mark.x(), mark.y(), mark.z())) share(session, new Message.Mark(session.player, mark.entity(), mark.x(), mark.y(), mark.z()));
            }
            case Message.Skin part when session.ready -> {
                // Without its first part the rest is lost.
                if (part.offset() == 0 && !session.skins.take()) return;
                byte[] png = session.parts.add(part);
                if (png != null) session.reading = PlayerSkin.later(png, part.slim());
            }
            case Message.Pong pong when session.ready -> {
                // One from before, or invented, says nothing.
                if (pong.number() != session.pingNumber || session.pingNumber == 0) return;
                session.ping = (int) Math.clamp((clock.getAsLong() - session.pingAt) / 1_000_000, 0, 99_999);
                session.pingNumber = 0;
                // A line that was slow a moment ago may be so again, so it only gets shorter little by little.
                int delay = Math.max(Math.min(tick - session.pingTick, MOST_DELAY * tickRate), session.delay - 1);
                if (delay != session.delay && session.joined && !session.connection.here()) game.delay(session.player, delay);
                session.delay = delay;
            }
            default -> reject(session, "Unexpected message");
        }
    }

    private void say(Session session, String text, boolean team) {
        String line = Chat.clean(text, Chat.MAX);
        if (line.isEmpty()) return;
        if (session.lines.take()) {
            if (team) share(session, new Message.Talk(Message.News.TEAM, session.player, session.name, line));
            else tell(Message.News.SAID, session, line);
        } else if (tick - session.warnedAt >= tickRate) {
            session.warnedAt = tick;
            session.connection.send(new Message.Talk(Message.News.SLOW, session.player, session.name, "").encode());
        }
    }

    private void hello(Session session, Message.Hello hello) {
        if (hello.protocol() != Message.PROTOCOL || !hello.gameVersion().equals(game.version())) {
            reject(session, "Different version: the server runs " + game.version());
            return;
        }
        String name = hello.name().strip(), key = session.connection.peer();
        if (removed.contains(key)) {
            reject(session, REMOVED);
            return;
        }
        for (Session old : sessions) {
            if (old.player == 0) continue;
            // With the token of the last welcome, or with the same key after closing everything.
            if (old.token.equals(hello.token()) || !key.isEmpty() && key.equals(old.key) && name.equalsIgnoreCase(old.name)) {
                back(old, session);
                return;
            }
        }
        if (!Chat.name(name)) {
            reject(session, "Invalid player name");
            return;
        }
        // A place that waits for somebody is still theirs.
        if (sessions.stream().anyMatch(old -> old.player != 0 && old.name.equalsIgnoreCase(name))) {
            reject(session, "Somebody in the match already has your name");
            return;
        }
        if (players() >= game.maxPlayers()) {
            reject(session, "The match is full");
            return;
        }
        byte[] token = new byte[16];
        random.nextBytes(token);
        session.token = HexFormat.of().formatHex(token);
        session.name = name;
        session.key = key;
        session.player = freePlayer();
        welcome(session);
    }

    /** Somebody returns to the place that they had, through another connection. */
    private void back(Session old, Session session) {
        if (old.connection != null) old.connection.close();
        old.connection = session.connection;
        old.awayTicks = 0;
        old.silentTicks = 0;
        old.lastInput = 0;
        old.ready = false;
        old.sent = null;
        old.pingNumber = old.ping = old.delay = 0;
        old.queue.clear();
        old.dressed.clear();
        session.connection = null;
        sessions.remove(session);
        welcome(old);
    }

    /** The ids go round, because the higher ones belong to other things of the world. */
    private int freePlayer() {
        while (true) {
            int id = nextPlayer;
            nextPlayer = nextPlayer % MAX_PLAYER_ID + 1;
            if (sessions.stream().noneMatch(s -> s.player == id)) return id;
        }
    }

    private void welcome(Session session) {
        session.connection.send(new Message.Welcome(session.player, session.token, tickRate, manifest).encode());
    }

    private void sendAsset(Session session, Message.AssetRequest request) {
        AssetManifest.Entry entry = shared.get(request.id());
        if (entry == null || request.offset() < 0 || request.offset() >= entry.size()) {
            reject(session, "Resource not shared by this server");
            return;
        }
        byte[] bytes;
        try {
            if (!sharedId.equals(request.id())) {
                sharedBytes = assets.read(ResourceId.parse(request.id()));
                sharedId = request.id();
            }
            bytes = sharedBytes;
        } catch (AssetException e) {
            LOG.log(System.Logger.Level.ERROR, "Cannot share " + request.id(), e);
            reject(session, "The server cannot read a resource");
            return;
        }
        int end = Math.min(request.offset() + CHUNK, bytes.length);
        byte[] part = request.offset() >= end ? new byte[0] : java.util.Arrays.copyOfRange(bytes, request.offset(), end);
        session.connection.send(new Message.AssetChunk(request.id(), request.offset(), part).encode());
    }

    private static boolean still(InputCommand command) {
        return command.moveX() == 0 && command.moveZ() == 0 && command.buttons() == 0;
    }

    private void applyInputs(Session session, float seconds) {
        session.credit = Math.min(MAX_CREDIT, session.credit + 1);
        // After a long stall there is more than may be caught up, and everything would be heard late from then on. Standing still can be left out. The last of
        // it stays, because it may tell apart two buttons.
        while (session.queue.size() > Math.max(session.credit, CAUGHT_UP) && still(session.queue.get(0)) && still(session.queue.get(1))) session.lastInput = session.queue.removeFirst().sequence();
        for (int i = 0; i < CAUGHT_UP && !session.queue.isEmpty() && session.credit > 0; i++) {
            InputCommand command = session.queue.removeFirst();
            session.credit--;
            session.lastInput = command.sequence();
            game.input(session.player, command, seconds);
        }
    }

    private void expire(Session session) {
        if (!session.joined && session.outsideTicks++ > ENTER_SECONDS * tickRate) {
            reject(session, "It took too long to enter");
            return;
        }
        if (session.connection != null) {
            if (session.connection.isOpen() && session.silentTicks < TIMEOUT_SECONDS * tickRate) return;
            if (session.joined && !session.missed) tell(session.connection.isOpen() || session.connection.cut() ? Message.News.LOST : Message.News.LEFT, session, "");
            session.missed = true;
            session.connection.close();
            session.connection = null;
            session.queue.clear();
        }
        // A player who drops keeps the character for a while and can come back with the token.
        if (!session.joined || session.awayTicks++ > RECONNECT_SECONDS * tickRate) {
            gone(session);
        }
    }

    private void gone(Session session) {
        sessions.remove(session);
        if (!session.joined) return;
        // Who lost the connection, or said goodbye, was already in the news.
        if (!session.missed) tell(Message.News.LEFT, session, "");
        membersChanged = true;
        game.leave(session.player);
    }

    /** Ends the match for everyone. */
    public void close(String reason) {
        closing = true;
        for (Session session : List.copyOf(sessions)) reject(session, reason);
        sessions.clear();
    }

    private void reject(Session session, String reason) {
        if (session.connection == null) return;
        session.connection.send(new Message.Reject(reason).encode());
        session.connection.close();
        session.connection = null;
        gone(session);
    }
}
