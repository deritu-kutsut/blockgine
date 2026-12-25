package dev.deritu.blockgine.net;

import java.io.ByteArrayOutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** One player's end: downloads what is missing, predicts its own character and smooths everyone else. */
public final class GameClient {
    public enum Phase { CONNECTING, DOWNLOADING, PLAYING, CLOSED }

    /** Moves the player's own character exactly as the server would. */
    public interface Predictor {
        /** How many commands the server had not heard when it sent what comes now, before {@link #world}. They are done again after {@link #reset}. */
        default void waiting(int commands) {}

        /** Time goes by on the screen, also in ticks. The others are seen {@code behind} ticks before the last thing that the server sent. */
        default void frame(float seconds, float ticks, float behind) {}

        /** Everything the server sent, before {@link #reset}: for example, doors that opened. */
        default void world(List<EntityState> entities) {}

        void reset(EntityState state);

        /** The same with the numbers that the server sent only to this player. */
        default void reset(EntityState state, Map<String, Float> stats) {
            reset(state);
        }

        /** The buttons of the next command, without those that would do nothing here. What the server cannot be sure of is then not asked for. */
        default int buttons(int buttons) {
            return buttons;
        }

        void apply(InputCommand command, float seconds);

        /** The state it started from with the predicted position. */
        EntityState state(EntityState base);

        /** Everything else as the others are seen, before {@link #seen} is asked for each one. It is not to be kept nor changed. */
        default void late(Map<Integer, EntityState> entities) {}

        /** Where something else is seen: where the others are seen, which is a little late, or where the prediction has just moved it. */
        default EntityState seen(EntityState late) {
            return late;
        }
    }

    /** Resources the client already has, by hash, and where new ones go. */
    public interface AssetStore {
        boolean has(AssetManifest.Entry entry);

        void put(AssetManifest.Entry entry, byte[] bytes);
    }

    private static final float INTERPOLATION_DELAY = 0.1f;
    /** Seconds of news left when what is seen begins to go slower. */
    private static final float RUNS_OUT = 0.04f;
    private static final int ANSWER_SECONDS = 15;
    /** The server speaks in each tick, so this long without a word is a broken line that nobody told us about. */
    private static final int SILENCE_SECONDS = 10;
    public static final String LOST = "Connection lost";

    private final Connection connection;
    private final Predictor predictor;
    private final AssetStore store;
    private final Deque<AssetManifest.Entry> missing = new ArrayDeque<>();
    private ByteArrayOutputStream download = new ByteArrayOutputStream();
    private final Deque<InputCommand> pending = new ArrayDeque<>();
    private final Deque<Message.Snapshot> snapshots = new ArrayDeque<>();
    private Consumer<GameEvent> events = event -> {};
    private Consumer<Message.Talk> talks = talk -> {};
    private Consumer<Message.Mark> marks = mark -> {};
    private List<Message.Member> members = List.of();
    /** What arrives, what waits to be read, which are never more than the players, whose is being read, and those that are good. */
    private final PlayerSkin.Parts parts = new PlayerSkin.Parts();
    private final Map<Integer, PlayerSkin> unread = new LinkedHashMap<>(), skins = new HashMap<>();
    private CompletableFuture<PlayerSkin> reading;
    private int readingOf;
    private boolean lost;
    private Phase phase = Phase.CONNECTING;
    private String closeReason = "", token = "";
    private int player, tickRate = 30, sequence, downloaded, toDownload;
    private float clock;
    private LongSupplier nanos = System::nanoTime;
    private long lastMessage = nanos.getAsLong(), lastPoll = lastMessage;
    private EntityState own;
    /** What {@link #entities} gave, until something changes it. */
    private Map<Integer, EntityState> shown;
    private final Map<Integer, EntityState> old = new HashMap<>();

    public GameClient(Connection connection, String gameVersion, String name, String token, Predictor predictor, AssetStore store) {
        this.connection = connection;
        this.predictor = predictor;
        this.store = store;
        connection.send(new Message.Hello(Message.PROTOCOL, gameVersion, name, token).encode());
    }

    public void onEvent(Consumer<GameEvent> listener) {
        events = listener;
    }

    /** Hears the lines of the others and the news of the match. Their texts are clean. */
    public void onTalk(Consumer<Message.Talk> listener) {
        talks = listener;
    }

    /** Hears what each player marks, the own marks too. */
    public void onMark(Consumer<Message.Mark> listener) {
        marks = listener;
    }

    /** Who is in the match, as of the last second. */
    public List<Message.Member> members() {
        return members;
    }

    /** The one with this number, or null. */
    public Message.Member member(int player) {
        for (Message.Member member : members) if (member.player() == player) return member;
        return null;
    }

    public void say(String line) {
        say(line, false);
    }

    /** {@code team}: only for those who are together with this player, see {@link NetGame#together}. */
    public void say(String line, boolean team) {
        String clean = Chat.clean(line, Chat.MAX);
        if (phase == Phase.PLAYING && !clean.isEmpty()) connection.send(new Message.Say(clean, team).encode());
    }

    /** {@code entity} is 0 for a place. */
    public void mark(int entity, float x, float y, float z) {
        if (phase == Phase.PLAYING) connection.send(new Message.Mark(player, entity, x, y, z).encode());
    }

    /** Shows it to the others. */
    public void skin(PlayerSkin mine) {
        if (phase == Phase.PLAYING) for (Message.Skin part : mine.parts(player)) connection.send(part.encode());
    }

    /** The one that another player sent, or null for whoever has none. It is the same object until they send another. */
    public PlayerSkin skin(int player) {
        return skins.get(player);
    }

    /** The host is a stranger too, so what it passes on is read again, one after another and in another thread. */
    private void readSkins() {
        if (reading != null && reading.isDone()) {
            PlayerSkin read = reading.isCompletedExceptionally() ? null : reading.join();
            reading = null;
            if (read == null || member(readingOf) == null) skins.remove(readingOf);
            else skins.put(readingOf, read);
        }
        if (reading != null || unread.isEmpty()) return;
        readingOf = unread.keySet().iterator().next();
        PlayerSkin next = unread.remove(readingOf);
        reading = PlayerSkin.later(next.png(), next.slim());
    }

    /** The nanoseconds that silences are measured with. */
    void clock(LongSupplier source) {
        nanos = source;
        lastMessage = lastPoll = nanos.getAsLong();
    }

    /** As if the line had just broken, to see what comes after that. */
    public void lose() {
        close(LOST);
        lost = true;
    }

    /** Whether it ended because the line broke, and not because somebody said so. Then it is worth another try. */
    public boolean lost() {
        return lost;
    }

    public Phase phase() {
        return phase;
    }

    public String closeReason() {
        return closeReason;
    }

    /** Proves who the player is when reconnecting. */
    public String token() {
        return token;
    }

    public int player() {
        return player;
    }

    public int tickRate() {
        return tickRate;
    }

    /** From 0 to 1. */
    public float downloadProgress() {
        return toDownload == 0 ? 1 : (float) downloaded / toDownload;
    }

    public int pendingInputs() {
        return pending.size();
    }

    public void poll() {
        byte[] data;
        long now = nanos.getAsLong();
        // While this computer was busy nobody listened, which is not a silence of the server.
        if (now - lastPoll > 1_000_000_000L) lastMessage = now;
        lastPoll = now;
        while (phase != Phase.CLOSED && (data = connection.poll()) != null) {
            try {
                lastMessage = nanos.getAsLong();
                handle(Message.decode(data));
            } catch (IllegalArgumentException e) {
                close("The server sent invalid data");
            }
        }
        readSkins();
        if (phase != Phase.CLOSED && !connection.isOpen()) {
            lost = connection.cut();
            close(lost ? LOST : "The host ended the connection");
        }
        if (phase == Phase.PLAYING && now - lastMessage > SILENCE_SECONDS * 1_000_000_000L) {
            lost = true;
            close(LOST);
        }
        if ((phase == Phase.CONNECTING || phase == Phase.DOWNLOADING) && nanos.getAsLong() - lastMessage > ANSWER_SECONDS * 1_000_000_000L) close("The server does not answer");
    }

    private void handle(Message message) {
        switch (message) {
            case Message.Reject reject -> close(reject.reason());
            case Message.Welcome welcome when phase == Phase.CONNECTING -> {
                player = welcome.player();
                token = welcome.token();
                if (welcome.tickRate() < 1 || welcome.tickRate() > 240) throw new IllegalArgumentException("Tick rate");
                tickRate = welcome.tickRate();
                long total = 0;
                for (AssetManifest.Entry entry : welcome.assets()) {
                    if (entry.size() < 1 || entry.size() > AssetManifest.MAX_ASSET) throw new IllegalArgumentException("Asset size");
                    if (store.has(entry)) continue;
                    missing.add(entry);
                    total += entry.size();
                }
                if (total > AssetManifest.MAX_TOTAL) throw new IllegalArgumentException("Too much to download");
                toDownload = (int) total;
                phase = Phase.DOWNLOADING;
                requestNext();
            }
            case Message.AssetChunk chunk when phase == Phase.DOWNLOADING && !missing.isEmpty() -> receive(chunk);
            case Message.Snapshot snapshot when phase == Phase.PLAYING -> receive(snapshot);
            case Message.Delta delta when phase == Phase.PLAYING && !snapshots.isEmpty() -> receive(Message.apply(snapshots.getLast(), delta));
            case Message.Event event when phase == Phase.PLAYING -> events.accept(event.event());
            case Message.Ping ping when phase == Phase.PLAYING -> connection.send(new Message.Pong(ping.number()).encode());
            case Message.Skin part when phase == Phase.PLAYING -> {
                byte[] png = parts.add(part);
                if (png != null && member(part.player()) != null && part.player() != player) unread.put(part.player(), new PlayerSkin(png, part.slim()));
            }
            case Message.Members now when phase == Phase.PLAYING -> {
                members = now.members().stream().map(m -> new Message.Member(m.player(), Chat.clean(m.name(), 24), Math.clamp(m.ping(), -1, 99_999), m.host())).toList();
                // Their number may be of somebody else later.
                skins.keySet().removeIf(id -> member(id) == null);
                unread.keySet().removeIf(id -> member(id) == null);
            }
            case Message.Talk talk when phase == Phase.PLAYING -> talks.accept(new Message.Talk(talk.news(), talk.player(), Chat.clean(talk.name(), 24), Chat.clean(talk.text(), Chat.MAX)));
            case Message.Mark mark when phase == Phase.PLAYING -> marks.accept(mark);
            default -> throw new IllegalArgumentException("Unexpected message");
        }
    }

    private void requestNext() {
        if (missing.isEmpty()) {
            phase = Phase.PLAYING;
            connection.send(new Message.Ready().encode());
        } else {
            connection.send(new Message.AssetRequest(missing.peek().id(), download.size()).encode());
        }
    }

    private void receive(Message.AssetChunk chunk) {
        AssetManifest.Entry entry = missing.peek();
        if (!chunk.id().equals(entry.id()) || chunk.offset() != download.size() || chunk.bytes().length == 0
                || download.size() + chunk.bytes().length > entry.size()) {
            throw new IllegalArgumentException("Wrong resource data");
        }
        download.writeBytes(chunk.bytes());
        downloaded += chunk.bytes().length;
        if (download.size() == entry.size()) {
            byte[] bytes = download.toByteArray();
            download = new ByteArrayOutputStream();
            missing.remove();
            boolean valid = dev.deritu.blockgine.asset.AssetDatabase.hash(bytes).equals(entry.hash());
            if (valid) store.put(entry, bytes);
            else if (entry.required()) throw new IllegalArgumentException("Damaged resource " + entry.id());
        }
        requestNext();
    }

    private void receive(Message.Snapshot snapshot) {
        shown = null;
        if (!snapshots.isEmpty() && snapshot.tick() <= snapshots.getLast().tick()) return;
        if (snapshots.isEmpty()) clock = snapshot.tick() / (float) tickRate - INTERPOLATION_DELAY;
        snapshots.add(snapshot);
        while (snapshots.size() > 60) snapshots.removeFirst();
        while (!pending.isEmpty() && pending.getFirst().sequence() <= snapshot.lastInput()) pending.removeFirst();
        own = null;
        for (EntityState entity : snapshot.entities()) if (entity.id() == player) own = entity;
        if (own == null) return;
        // Start from the truth and replay what the server has not seen yet.
        predictor.waiting(pending.size());
        predictor.world(snapshot.entities());
        predictor.reset(own, snapshot.stats());
        for (InputCommand command : pending) predictor.apply(command, 1f / tickRate);
    }

    /** Sends one tick of input and applies it at once. Call it at the tick rate. */
    public void input(float moveX, float moveZ, float aim, int buttons) {
        if (phase != Phase.PLAYING || snapshots.isEmpty()) return;
        shown = null;
        InputCommand command = new InputCommand(++sequence, moveX, moveZ, aim, own == null ? buttons : predictor.buttons(buttons)).sanitized();
        connection.send(new Message.Input(command).encode());
        pending.add(command);
        if (pending.size() > 240) pending.removeFirst();
        if (own != null) predictor.apply(command, 1f / tickRate);
    }

    /** Advances the moment being shown, slightly in the past so that there are always two snapshots to blend. */
    public void advance(float seconds) {
        if (snapshots.isEmpty()) return;
        shown = null;
        float target = snapshots.getLast().tick() / (float) tickRate - INTERPOLATION_DELAY;
        // Where the news end it goes slower instead of past them, or all would stand still and then be somewhere else at once.
        clock += seconds * Math.clamp((target + INTERPOLATION_DELAY - clock) / RUNS_OUT, 0, 1);
        float error = target - clock;
        if (Math.abs(error) > 0.5f) clock = target;
        else clock += error * Math.min(1, seconds * 2);
        predictor.frame(seconds, seconds * tickRate, snapshots.getLast().tick() - clock * tickRate);
    }

    public Map<String, Float> stats() {
        return snapshots.isEmpty() ? Map.of() : snapshots.getLast().stats();
    }

    /** Server tick being shown, with decimals. */
    public float shownTick() {
        return clock * tickRate;
    }

    public int latestTick() {
        return snapshots.isEmpty() ? 0 : snapshots.getLast().tick();
    }

    /** Every entity at the moment being shown; the player's own comes from the prediction. It cannot be changed, and it is the same one until there is something new. */
    public Map<Integer, EntityState> entities() {
        if (snapshots.isEmpty()) return Map.of();
        if (shown != null) return shown;
        float tick = clock * tickRate;
        Message.Snapshot before = snapshots.getFirst(), after = before;
        for (Message.Snapshot snapshot : snapshots) {
            after = snapshot;
            if (snapshot.tick() > tick) break;
            before = snapshot;
        }
        float t = after.tick() == before.tick() ? 0 : Math.clamp((tick - before.tick()) / (after.tick() - before.tick()), 0, 1);
        old.clear();
        for (EntityState entity : before.entities()) old.put(entity.id(), entity);
        Map<Integer, EntityState> result = LinkedHashMap.newLinkedHashMap(after.entities().size() + 1);
        for (EntityState b : after.entities()) {
            EntityState a = old.getOrDefault(b.id(), b);
            float turn = (float) Math.IEEEremainder(b.yaw() - a.yaw(), Math.PI * 2);
            result.put(b.id(), new EntityState(b.id(), b.type(), a.x() + (b.x() - a.x()) * t, a.y() + (b.y() - a.y()) * t, a.z() + (b.z() - a.z()) * t,
                    a.yaw() + turn * t, b.verticalSpeed(), b.animation(), b.animationStart(), b.health()));
        }
        if (own != null) {
            predictor.late(result);
            result.replaceAll((id, late) -> predictor.seen(late));
            result.put(player, predictor.state(own));
        }
        return shown = Collections.unmodifiableMap(result);
    }

    public List<EntityState> latest() {
        return snapshots.isEmpty() ? List.of() : new ArrayList<>(snapshots.getLast().entities());
    }

    public void close(String reason) {
        if (phase == Phase.CLOSED) return;
        phase = Phase.CLOSED;
        closeReason = reason;
        connection.close();
    }
}
