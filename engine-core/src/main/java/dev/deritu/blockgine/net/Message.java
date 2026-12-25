package dev.deritu.blockgine.net;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Everything that travels. Both ends must use the same {@link #PROTOCOL}. */
public sealed interface Message {
    int PROTOCOL = 5;

    /** {@code token} is empty the first time, and the one from {@link Welcome} when coming back. */
    record Hello(int protocol, String gameVersion, String name, String token) implements Message {}

    record Ready() implements Message {}

    record Input(InputCommand command) implements Message {}

    record AssetRequest(String id, int offset) implements Message {}

    record Welcome(int player, String token, int tickRate, List<AssetManifest.Entry> assets) implements Message {}

    record Reject(String reason) implements Message {}

    record AssetChunk(String id, int offset, byte[] bytes) implements Message {}

    /** {@code lastInput} is the last command of this player the server applied. */
    record Snapshot(int tick, int lastInput, List<EntityState> entities, Map<String, Float> stats) implements Message {}

    /** What changed since the last {@link Snapshot} or delta sent through the same connection. See {@link #since}. */
    record Delta(int tick, int lastInput, List<Integer> removed, List<Change> changed, List<String> removedStats, Map<String, Float> stats) implements Message {}

    /** {@code fields} says which values of {@code state} are real. The others are empty and do not travel. */
    record Change(int fields, EntityState state) {
        static final int TYPE = 1, X = 2, Y = 4, Z = 8, YAW = 16, SPEED = 32, ANIMATION = 64, HEALTH = 128, ALL = 255;

        private static Change between(EntityState a, EntityState b) {
            if (a == null) return new Change(ALL, b);
            int f = (a.type().equals(b.type()) ? 0 : TYPE) | (same(a.x(), b.x()) ? 0 : X) | (same(a.y(), b.y()) ? 0 : Y) | (same(a.z(), b.z()) ? 0 : Z)
                    | (same(a.yaw(), b.yaw()) ? 0 : YAW) | (same(a.verticalSpeed(), b.verticalSpeed()) ? 0 : SPEED)
                    | (a.animation().equals(b.animation()) && a.animationStart() == b.animationStart() ? 0 : ANIMATION) | (same(a.health(), b.health()) ? 0 : HEALTH);
            return new Change(f, mix(b, new EntityState(b.id(), "", 0, 0, 0, 0, 0, "", 0, 0), f));
        }

        private static boolean same(float a, float b) {
            return Float.floatToIntBits(a) == Float.floatToIntBits(b);
        }

        private static EntityState mix(EntityState a, EntityState b, int fromA) {
            return new EntityState(b.id(), (fromA & TYPE) != 0 ? a.type() : b.type(), (fromA & X) != 0 ? a.x() : b.x(), (fromA & Y) != 0 ? a.y() : b.y(),
                    (fromA & Z) != 0 ? a.z() : b.z(), (fromA & YAW) != 0 ? a.yaw() : b.yaw(), (fromA & SPEED) != 0 ? a.verticalSpeed() : b.verticalSpeed(),
                    (fromA & ANIMATION) != 0 ? a.animation() : b.animation(), (fromA & ANIMATION) != 0 ? a.animationStart() : b.animationStart(),
                    (fromA & HEALTH) != 0 ? a.health() : b.health());
        }

        private EntityState onto(EntityState old) {
            if (fields == ALL) return state;
            if (old == null) throw new IllegalArgumentException("Change of an unknown entity");
            return mix(old, state, ALL & ~fields);
        }

        private void write(DataOutputStream out) throws IOException {
            out.writeInt(state.id());
            out.writeByte(fields);
            if ((fields & TYPE) != 0) out.writeUTF(state.type());
            if ((fields & X) != 0) out.writeFloat(state.x());
            if ((fields & Y) != 0) out.writeFloat(state.y());
            if ((fields & Z) != 0) out.writeFloat(state.z());
            if ((fields & YAW) != 0) out.writeFloat(state.yaw());
            if ((fields & SPEED) != 0) out.writeFloat(state.verticalSpeed());
            if ((fields & ANIMATION) != 0) {
                out.writeUTF(state.animation());
                out.writeInt(state.animationStart());
            }
            if ((fields & HEALTH) != 0) out.writeFloat(state.health());
        }

        private static Change read(DataInputStream in) throws IOException {
            int id = in.readInt(), f = in.readUnsignedByte();
            return new Change(f, new EntityState(id, (f & TYPE) != 0 ? in.readUTF() : "", place(in, f & X), place(in, f & Y), place(in, f & Z),
                    place(in, f & YAW), place(in, f & SPEED), (f & ANIMATION) != 0 ? in.readUTF() : "", (f & ANIMATION) != 0 ? in.readInt() : 0, number(in, f & HEALTH)));
        }

        private static float number(DataInputStream in, int present) throws IOException {
            return present != 0 ? in.readFloat() : 0;
        }
    }

    /** Farther than any world goes. */
    float FARTHEST = 1_000_000;

    /** Where something is, or how it turns or falls: nothing else can be moved, blended or drawn. */
    private static float place(DataInputStream in, int present) throws IOException {
        float value = present != 0 ? in.readFloat() : 0;
        if (!(Math.abs(value) <= FARTHEST)) throw new IllegalArgumentException("Place out of range");
        return value;
    }

    record Event(GameEvent event) implements Message {}

    /** A line of a player for all the others, or only for their team. */
    record Say(String text, boolean team) implements Message {
        public Say(String text) {
            this(text, false);
        }
    }

    /** The server measures how long the same number takes to come back in a {@link Pong}. */
    record Ping(int number) implements Message {}

    record Pong(int number) implements Message {}

    /** Somebody in the match. {@code ping} is in milliseconds, or less than 0 while they are away, and {@code host} whoever plays on the computer of the match. */
    record Member(int player, String name, int ping, boolean host) {}

    /** Who is in the match, first the one who has been in it the longest. */
    record Members(List<Member> members) implements Message {}

    /** What a {@link Talk} says. {@code SAID} is a line of a player, {@code TEAM} one that only their team hears, {@code SLOW} goes only to whoever writes too fast, and the others are news of a player. */
    enum News { SAID, JOINED, LEFT, LOST, BACK, REMOVED, SLOW, TEAM }

    /** A line of the chat. {@code text} is empty when it is news, which each one reads in their language. */
    record Talk(News news, int player, String name, String text) implements Message {}

    /** Something that a player shows to the others: an entity, or a place when it is 0. What {@code player} says is only read when it comes from the server. */
    record Mark(int player, int entity, float x, float y, float z) implements Message {}

    /** A part of the picture of a {@link PlayerSkin}, which has {@code size} bytes in all. What {@code player} says is only read when it comes from the server. */
    record Skin(int player, boolean slim, int size, int offset, byte[] bytes) implements Message {}

    int MAX_MEMBERS = 64;

    int MAX_ENTITIES = 4096;

    /** The way from one snapshot to the next. Connections are ordered and reliable, so nothing has to be confirmed. */
    static Delta since(Snapshot before, Snapshot after) {
        Map<Integer, EntityState> old = byId(before.entities);
        List<Change> changed = new ArrayList<>();
        for (EntityState entity : after.entities) {
            EntityState known = old.remove(entity.id());
            if (!entity.equals(known)) changed.add(Change.between(known, entity));
        }
        Map<String, Float> stats = new LinkedHashMap<>();
        after.stats.forEach((name, value) -> {
            if (!value.equals(before.stats.get(name))) stats.put(name, value);
        });
        List<String> removedStats = before.stats.keySet().stream().filter(name -> !after.stats.containsKey(name)).toList();
        return new Delta(after.tick, after.lastInput, List.copyOf(old.keySet()), changed, removedStats, stats);
    }

    /** The snapshot that {@link #since} went to. Throws {@link IllegalArgumentException} if they do not match. */
    static Snapshot apply(Snapshot before, Delta delta) {
        if (delta.tick <= before.tick) throw new IllegalArgumentException("Old delta");
        Map<Integer, EntityState> entities = byId(before.entities);
        for (int id : delta.removed) if (entities.remove(id) == null) throw new IllegalArgumentException("Removal of an unknown entity");
        for (Change change : delta.changed) entities.put(change.state.id(), change.onto(entities.get(change.state.id())));
        if (entities.size() > MAX_ENTITIES) throw new IllegalArgumentException("Too many entities");
        Map<String, Float> stats = new LinkedHashMap<>(before.stats);
        delta.removedStats.forEach(stats::remove);
        stats.putAll(delta.stats);
        if (stats.size() > MAX_ENTITIES) throw new IllegalArgumentException("Too many stats");
        return new Snapshot(delta.tick, delta.lastInput, List.copyOf(entities.values()), stats);
    }

    private static Map<Integer, EntityState> byId(List<EntityState> entities) {
        Map<Integer, EntityState> map = new LinkedHashMap<>();
        for (EntityState entity : entities) map.put(entity.id(), entity);
        return map;
    }

    default byte[] encode() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        try {
            switch (this) {
                case Hello m -> {
                    out.writeByte(0);
                    out.writeInt(m.protocol);
                    out.writeUTF(m.gameVersion);
                    out.writeUTF(m.name);
                    out.writeUTF(m.token);
                }
                case Ready m -> out.writeByte(1);
                case Input m -> {
                    out.writeByte(2);
                    out.writeInt(m.command.sequence());
                    out.writeFloat(m.command.moveX());
                    out.writeFloat(m.command.moveZ());
                    out.writeFloat(m.command.aim());
                    out.writeInt(m.command.buttons());
                }
                case AssetRequest m -> {
                    out.writeByte(3);
                    out.writeUTF(m.id);
                    out.writeInt(m.offset);
                }
                case Welcome m -> {
                    out.writeByte(4);
                    out.writeInt(m.player);
                    out.writeUTF(m.token);
                    out.writeInt(m.tickRate);
                    out.writeInt(m.assets.size());
                    for (AssetManifest.Entry e : m.assets) {
                        out.writeUTF(e.id());
                        out.writeInt(e.version());
                        out.writeUTF(e.hash());
                        out.writeInt(e.size());
                        out.writeBoolean(e.required());
                    }
                }
                case Reject m -> {
                    out.writeByte(5);
                    out.writeUTF(m.reason);
                }
                case AssetChunk m -> {
                    out.writeByte(6);
                    out.writeUTF(m.id);
                    out.writeInt(m.offset);
                    out.writeInt(m.bytes.length);
                    out.write(m.bytes);
                }
                case Snapshot m -> {
                    out.writeByte(7);
                    out.writeInt(m.tick);
                    out.writeInt(m.lastInput);
                    out.writeShort(m.entities.size());
                    for (EntityState e : m.entities) {
                        out.writeInt(e.id());
                        out.writeUTF(e.type());
                        out.writeFloat(e.x());
                        out.writeFloat(e.y());
                        out.writeFloat(e.z());
                        out.writeFloat(e.yaw());
                        out.writeFloat(e.verticalSpeed());
                        out.writeUTF(e.animation());
                        out.writeInt(e.animationStart());
                        out.writeFloat(e.health());
                    }
                    writeStats(out, m.stats);
                }
                case Delta m -> {
                    out.writeByte(9);
                    out.writeInt(m.tick);
                    out.writeInt(m.lastInput);
                    out.writeShort(m.removed.size());
                    for (int id : m.removed) out.writeInt(id);
                    out.writeShort(m.changed.size());
                    for (Change change : m.changed) change.write(out);
                    out.writeShort(m.removedStats.size());
                    for (String name : m.removedStats) out.writeUTF(name);
                    writeStats(out, m.stats);
                }
                case Event m -> {
                    out.writeByte(8);
                    out.writeUTF(m.event.name());
                    out.writeInt(m.event.entity());
                    out.writeFloat(m.event.x());
                    out.writeFloat(m.event.y());
                    out.writeFloat(m.event.z());
                    out.writeFloat(m.event.amount());
                }
                case Say m -> {
                    out.writeByte(10);
                    out.writeUTF(m.text);
                    out.writeBoolean(m.team);
                }
                case Ping m -> {
                    out.writeByte(11);
                    out.writeInt(m.number);
                }
                case Pong m -> {
                    out.writeByte(12);
                    out.writeInt(m.number);
                }
                case Members m -> {
                    out.writeByte(13);
                    out.writeByte(m.members.size());
                    for (Member member : m.members) {
                        out.writeInt(member.player);
                        out.writeUTF(member.name);
                        out.writeInt(member.ping);
                        out.writeBoolean(member.host);
                    }
                }
                case Talk m -> {
                    out.writeByte(14);
                    out.writeByte(m.news.ordinal());
                    out.writeInt(m.player);
                    out.writeUTF(m.name);
                    out.writeUTF(m.text);
                }
                case Mark m -> {
                    out.writeByte(15);
                    out.writeInt(m.player);
                    out.writeInt(m.entity);
                    out.writeFloat(m.x);
                    out.writeFloat(m.y);
                    out.writeFloat(m.z);
                }
                case Skin m -> {
                    out.writeByte(16);
                    out.writeInt(m.player);
                    out.writeBoolean(m.slim);
                    out.writeShort(m.size);
                    out.writeShort(m.offset);
                    out.writeShort(m.bytes.length);
                    out.write(m.bytes);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    /** Throws {@link IllegalArgumentException} for anything malformed. */
    static Message decode(byte[] data) {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
        try {
            Message message = switch (in.readByte()) {
                case 0 -> new Hello(in.readInt(), in.readUTF(), in.readUTF(), in.readUTF());
                case 1 -> new Ready();
                case 2 -> new Input(new InputCommand(in.readInt(), in.readFloat(), in.readFloat(), in.readFloat(), in.readInt()));
                case 3 -> new AssetRequest(in.readUTF(), in.readInt());
                case 4 -> {
                    int player = in.readInt();
                    String token = in.readUTF();
                    int rate = in.readInt(), count = count(in.readInt(), 10_000);
                    List<AssetManifest.Entry> assets = new ArrayList<>();
                    for (int i = 0; i < count; i++) {
                        assets.add(new AssetManifest.Entry(in.readUTF(), in.readInt(), in.readUTF(), in.readInt(), in.readBoolean()));
                    }
                    yield new Welcome(player, token, rate, List.copyOf(assets));
                }
                case 5 -> new Reject(in.readUTF());
                case 6 -> {
                    String id = in.readUTF();
                    int offset = in.readInt();
                    byte[] bytes = new byte[count(in.readInt(), in.available())];
                    in.readFully(bytes);
                    yield new AssetChunk(id, offset, bytes);
                }
                case 7 -> {
                    int tick = in.readInt(), last = in.readInt(), count = count(in.readUnsignedShort(), MAX_ENTITIES);
                    List<EntityState> entities = new ArrayList<>();
                    for (int i = 0; i < count; i++) {
                        entities.add(new EntityState(in.readInt(), in.readUTF(), place(in, 1), place(in, 1), place(in, 1), place(in, 1),
                                place(in, 1), in.readUTF(), in.readInt(), in.readFloat()));
                    }
                    yield new Snapshot(tick, last, entities, readStats(in));
                }
                case 9 -> {
                    int tick = in.readInt(), last = in.readInt();
                    List<Integer> removed = new ArrayList<>();
                    for (int i = count(in.readUnsignedShort(), MAX_ENTITIES); i > 0; i--) removed.add(in.readInt());
                    List<Change> changed = new ArrayList<>();
                    for (int i = count(in.readUnsignedShort(), MAX_ENTITIES); i > 0; i--) changed.add(Change.read(in));
                    List<String> removedStats = new ArrayList<>();
                    for (int i = in.readUnsignedShort(); i > 0; i--) removedStats.add(in.readUTF());
                    yield new Delta(tick, last, removed, changed, removedStats, readStats(in));
                }
                case 8 -> new Event(new GameEvent(in.readUTF(), in.readInt(), in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat()));
                case 10 -> new Say(line(in), in.readBoolean());
                case 11 -> new Ping(in.readInt());
                case 12 -> new Pong(in.readInt());
                case 13 -> {
                    List<Member> members = new ArrayList<>();
                    for (int i = count(in.readUnsignedByte(), MAX_MEMBERS); i > 0; i--) members.add(new Member(in.readInt(), line(in), in.readInt(), in.readBoolean()));
                    yield new Members(List.copyOf(members));
                }
                case 14 -> new Talk(News.values()[count(in.readUnsignedByte(), News.values().length - 1)], in.readInt(), line(in), line(in));
                case 15 -> {
                    Mark mark = new Mark(in.readInt(), in.readInt(), in.readFloat(), in.readFloat(), in.readFloat());
                    if (!Float.isFinite(mark.x + mark.y + mark.z)) throw new IllegalArgumentException("Place out of range");
                    yield mark;
                }
                case 16 -> {
                    int player = in.readInt();
                    boolean slim = in.readBoolean();
                    int size = count(in.readUnsignedShort(), PlayerSkin.MAX), offset = count(in.readUnsignedShort(), size);
                    byte[] bytes = new byte[count(in.readUnsignedShort(), Math.min(PlayerSkin.PART, size - offset))];
                    if (bytes.length == 0) throw new IllegalArgumentException("Empty part");
                    in.readFully(bytes);
                    yield new Skin(player, slim, size, offset, bytes);
                }
                default -> throw new IllegalArgumentException("Unknown message type");
            };
            if (in.available() > 0) throw new IllegalArgumentException("Message with extra data");
            return message;
        } catch (IOException e) {
            throw new IllegalArgumentException("Truncated message", e);
        }
    }

    private static void writeStats(DataOutputStream out, Map<String, Float> stats) throws IOException {
        out.writeShort(stats.size());
        for (Map.Entry<String, Float> stat : stats.entrySet()) {
            out.writeUTF(stat.getKey());
            out.writeFloat(stat.getValue());
        }
    }

    private static Map<String, Float> readStats(DataInputStream in) throws IOException {
        Map<String, Float> stats = new LinkedHashMap<>();
        for (int i = in.readUnsignedShort(); i > 0; i--) stats.put(in.readUTF(), in.readFloat());
        return stats;
    }

    /** Of the chat. Nobody honest sends one longer than {@link Chat#MAX}, and a letter takes two characters at most. */
    private static String line(DataInputStream in) throws IOException {
        String text = in.readUTF();
        if (text.length() > 2 * Chat.MAX) throw new IllegalArgumentException("Line too long");
        return text;
    }

    private static int count(int value, int limit) {
        if (value < 0 || value > limit) throw new IllegalArgumentException("Count out of range");
        return value;
    }
}
