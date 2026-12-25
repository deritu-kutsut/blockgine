package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.logic.Counter;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.Relay;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.logic.Timer;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.net.AssetCache;
import dev.deritu.blockgine.net.AssetManifest;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.net.LocalConnection;
import dev.deritu.blockgine.net.Invitation;
import dev.deritu.blockgine.net.PlayerKey;
import dev.deritu.blockgine.net.TcpConnection;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Levels that go on from the middle. */
class SavingTest {
    private static final float STEP = 1 / 30f;
    private static final Gson GSON = new GsonBuilder().serializeSpecialFloatingPointValues().create();
    private final AssetDatabase assets = DepthsAssets.open();

    /** A server alone, with every save as it would be read from the file. */
    private static final class Play {
        final Scene level;
        final CrystalDepthsGame game;
        final List<GameEvent> events = new ArrayList<>();
        Progress saved;
        int saves, sequence;

        Play(Scene level, String file, Progress from, String... names) {
            this.level = level;
            game = new CrystalDepthsGame(Level.serializer().read(Level.serializer().write(level)), file, from, p -> {
                saved = read(p);
                saves++;
            });
            for (int i = 0; i < names.length; i++) game.join(i + 1, names[i]);
        }

        Play(Scene level, Progress from) {
            this(level, "file", from, "Ana");
        }

        static Progress read(Progress p) {
            return GSON.fromJson(GSON.toJson(p), Progress.class);
        }

        /** What the player finds after leaving here. */
        Play again() {
            game.keep();
            return new Play(level, saved);
        }

        EntityState hero(int id) {
            return game.entities().stream().filter(e -> e.id() == id).findFirst().orElseThrow();
        }

        void press(int id, float x, float z, float aim, int buttons) {
            game.input(id, new InputCommand(++sequence, x, z, aim, buttons), STEP);
        }

        void tick() {
            game.tick(STEP);
            events.addAll(game.drainEvents());
        }

        void rest(float seconds) {
            for (int i = 0; i < Math.round(seconds / STEP); i++) {
                press(1, 0, 0, 0, 0);
                tick();
            }
        }

        void walk(float x, float z) {
            for (int i = 0; i < 400; i++) {
                float dx = x - hero(1).x(), dz = z - hero(1).z(), far = (float) Math.hypot(dx, dz);
                if (far < 0.12f) return;
                float speed = Math.min(1, far / (PlayerMotion.SPEED * STEP));
                press(1, dx / far * speed, dz / far * speed, 0, 0);
                tick();
            }
            fail("could not reach " + x + " " + z + " from " + hero(1));
        }

        /** Hits the closest enemy until none is left alive. */
        void fight() {
            for (int i = 0; i < 1800; i++) {
                EntityState me = hero(1), enemy = game.entities().stream().filter(e -> (e.type().startsWith(Foe.TYPE) || e.type().equals("minion")) && e.health() > 0).findFirst().orElse(null);
                if (enemy == null) return;
                float dx = enemy.x() - me.x(), dz = enemy.z() - me.z(), far = (float) Math.hypot(dx, dz);
                boolean go = far > 1.5f;
                press(1, go ? dx / far : 0, go ? dz / far : 0, (float) Math.atan2(dx, dz), CrystalDepthsGame.ATTACK);
                tick();
            }
            fail("it does not fall");
        }

        float stat(String name) {
            return game.stats(1).get(name);
        }

        long count(String type) {
            return game.entities().stream().filter(e -> e.type().equals(type)).count();
        }

        long happened(String name) {
            return events.stream().filter(e -> e.name().equals(name)).count();
        }

        /** What the players see, without what is left out on purpose: shots, ids of things without a place in the level, and what animations show. */
        List<String> seen() {
            return game.entities().stream().filter(e -> !e.type().equals("bolt") && !e.type().startsWith(Look.THROWN)).map(e -> {
                boolean lasting = List.of("part", "effect", "door", "chest", "altar", "barrel").contains(e.type());
                return e.type() + " " + (lasting ? e.id() + e.animation() : "") + " " + e.x() + " " + e.y() + " " + e.z() + " " + e.yaw() + " " + e.health() + (e.type().equals("effect") ? " " + e.animationStart() : "");
            }).sorted().toList();
        }

        Map<String, Float> numbers(int id) {
            Map<String, Float> stats = game.stats(id);
            stats.keySet().removeAll(List.of("dodge", "dodgeRest", "dodgeYaw", "dealt", "deals"));
            return stats;
        }
    }

    private static Entity put(Scene level, String name, float x, float z) {
        Entity entity = level.create(name);
        entity.transform.position.set(x, 0, z);
        return entity;
    }

    private static <T extends Component> T add(Scene level, float x, float z, T component) {
        return put(level, "thing", x, z).add(component);
    }

    private static Timer timer(Scene level, String signal, float every, int times) {
        Timer timer = add(level, 0, 0, new Timer());
        timer.signal = signal;
        timer.every = every;
        timer.times = times;
        return timer;
    }

    private static Mover lift(Scene level, float x, float z, String on) {
        Mover lift = add(level, x, z, new Mover());
        lift.entity().transform.position.y = -0.9f;
        lift.on = on;
        lift.moveY = 3;
        lift.seconds = 4;
        lift.entity().add(new BoxCollider(3, 1, 3));
        return lift;
    }

    private static Progress strong() {
        Progress progress = new Progress();
        progress.might = progress.vigor = 5;
        progress.sword = true;
        return progress;
    }

    /** Several of everything, in the first two rooms. */
    private static Scene random(Random random) {
        Scene level = Level.blank(random.nextInt(1, 4));
        for (int i = 0; i < 30; i++) {
            float x = random.nextFloat(1, 18), z = random.nextFloat(1, 15);
            String on = random.nextInt(3) == 0 ? "s" + random.nextInt(5) : "", signal = "s" + random.nextInt(5);
            switch (random.nextInt(9)) {
                case 0, 1 -> {
                    Foe foe = add(level, x, z, new Foe());
                    foe.on = on;
                    foe.signal = signal;
                    foe.shoots = random.nextInt(3) == 0;
                    foe.range = foe.shoots ? 8 : 1.6f;
                    foe.health = 60;
                    foe.damage = 3;
                }
                case 2, 3 -> {
                    Pickup item = add(level, x, z, new Pickup());
                    item.on = on;
                    item.signal = random.nextBoolean() ? signal : "";
                    item.coins = random.nextInt(4);
                    item.health = random.nextInt(2) * 10;
                    item.again = random.nextInt(2) * 5;
                }
                case 4 -> add(level, x, z, new Spawner(List.of("minion", "treasure", "warrior", "mage").get(random.nextInt(4)))).on = on;
                case 5 -> put(level, "barrel", x, z).add(new Spawner("barrel")).entity().add(new BoxCollider(1.5f, 2, 1.5f));
                case 6 -> timer(level, signal, random.nextFloat(0.5f, 4), random.nextInt(3)).on = on;
                case 7 -> {
                    Trigger trigger = add(level, x, z, new Trigger());
                    trigger.signal = signal;
                    trigger.repeat = random.nextBoolean();
                    trigger.delay = random.nextInt(3);
                }
                default -> {
                    Counter counter = add(level, x, z, new Counter());
                    counter.on = "s" + random.nextInt(5);
                    counter.signal = signal;
                }
            }
        }
        // Waits, variables and enemies of a script.
        add(level, 0, 0, new Script()).text = """
                let count = 0
                let last = nothing
                on signal "s0, s1"
                  let mine = count
                  wait 1.5 seconds
                  count += mine + 1
                  if length(enemies()) < 3
                    last = spawn(pick(["minion", "mage"]), [random(3, 17), 0, random(2, 14)])
                  end
                end
                every 2 seconds
                  for player in players()
                    if health(player) < 60 and not alive(last)
                      heal(player, 5)
                    end
                    wait 0.3 seconds
                  end
                end
                """;
        return level;
    }

    @Test
    void whatWasThereIsThereAgain() {
        int compared = 0;
        for (int seed = 0; seed < 60; seed++) {
            Random random = new Random(seed);
            Scene level = seed % 5 == 0 ? DepthsAssets.level(assets) : random(random);
            Progress start = new Progress();
            start.vigor = 5;
            start.might = random.nextInt(5);
            start.depth = random.nextInt(3);
            start.room = seed % 5 == 0 ? random.nextInt(5) : 0;
            if (seed % 2 == 0) start.bag = "0;0 stone 64;1 torch 64;2 iron_axe 1;3 tnt 20;4 bow 1;5 bread 30;6 iron_helmet 1;7 shield 1;8 snowball 16;9 arrow 64";
            Play play = new Play(level, "file", start, "Ana", "Leo");
            for (int part = 0; part < 4; part++) {
                float[] x = new float[2], z = new float[2];
                int ticks = random.nextInt(20, 300);
                for (int tick = 0; tick < ticks; tick++) {
                    for (int id = 1; id <= 2; id++) {
                        if (tick % 25 == 0) {
                            x[id - 1] = random.nextInt(-1, 2);
                            z[id - 1] = random.nextInt(-1, 2);
                        }
                        play.press(id, x[id - 1], z[id - 1], random.nextFloat() * 6,
                                1 << random.nextInt(5) | (random.nextInt(4) == 0 ? Orders.hold(random.nextInt(9)) | Orders.order(random.nextInt(4), random.nextInt(45), random.nextInt(45)) : 0));
                    }
                    play.tick();
                }
                if (play.game.over()) break;
                play.game.keep();
                boolean alive = play.hero(1).health() > 0 && play.hero(2).health() > 0;
                Play next = new Play(level, "file", play.saved, "Ana", "Leo");
                String where = "seed " + seed + ", part " + part;
                if (alive) {
                    compared++;
                    assertEquals(play.seen(), next.seen(), where);
                    for (int id = 1; id <= 2; id++) assertEquals(play.numbers(id), next.numbers(id), where);
                    next.game.keep();
                    assertEquals(GSON.toJsonTree(play.saved), GSON.toJsonTree(next.saved), where + ": what is saved again");
                }
                play = next;
            }
        }
        assertTrue(compared > 100, "only " + compared);
    }

    /** Without the luck of a fight both go on exactly the same. */
    @Test
    void aLevelThatGoesOnEndsUpTheSame() {
        for (int seed = 0; seed < 40; seed++) {
            Random random = new Random(seed);
            Scene level = random(random);
            for (Entity entity : List.copyOf(level.entities())) {
                if (entity.get(Foe.class) != null || entity.get(Spawner.class) != null && List.of("minion", "treasure", "warrior", "mage").contains(entity.get(Spawner.class).kind)) entity.remove();
            }
            // The enemies that a script calls have it too.
            for (Script script : level.all(Script.class)) script.text = script.text.replace("length(enemies()) < 3", "random() < 0");
            lift(level, 9, 8, "").loop = true;
            Play whole = new Play(level, new Progress()), parts = null;
            float x = 0, z = 0;
            for (int tick = 0; tick < 900; tick++) {
                if (tick % 30 == 0) {
                    x = random.nextInt(-1, 2);
                    z = random.nextInt(-1, 2);
                }
                for (Play play : parts == null ? List.of(whole) : List.of(whole, parts)) {
                    play.press(1, x, z, 0, tick % 40 == 0 ? CrystalDepthsGame.INTERACT : 0);
                    play.tick();
                }
                if (parts != null) {
                    assertEquals(whole.seen(), parts.seen(), "seed " + seed + ", tick " + tick);
                    assertEquals(whole.numbers(1), parts.numbers(1));
                }
                boolean standing = whole.hero(1).verticalSpeed() == 0 && whole.count("crystal") == 0;
                if (!whole.game.over() && standing && (parts == null && tick > 100 + seed * 3 || tick == 600)) parts = (parts == null ? whole : parts).again();
            }
        }
    }

    @Test
    void aLiftGoesOnWithThePlayerOnTop() {
        Scene level = Level.blank(1);
        lift(level, 7, 6, "");
        Play play = new Play(level, new Progress());
        play.walk(7, 6);
        play.rest(0.3f);
        float height = play.hero(1).y();
        assertTrue(height > 0.5f && height < 1.9f, "" + height);
        Play next = play.again();
        // Nobody is in the match for a while.
        Play late = new Play(level, "file", play.saved);
        for (int i = 0; i < 100; i++) late.tick();
        assertEquals(play.seen().stream().filter(e -> e.startsWith("part")).toList(), late.seen().stream().filter(e -> e.startsWith("part")).toList(), "it waits for its player");
        late.game.join(7, "Ana");
        for (Play one : List.of(next, late)) {
            assertEquals(height, one.hero(one == late ? 7 : 1).y());
            for (int i = 0; i < 130; i++) {
                one.press(one == late ? 7 : 1, 0, 0, 0, 0);
                one.tick();
            }
            assertEquals(3.1f, one.hero(one == late ? 7 : 1).y(), 0.01f);
        }
    }

    @Test
    void aGuestWhosePlatformLeftComesBackBesideTheHost() {
        Scene level = Level.blank(1);
        lift(level, 7, 7.2f, "").loop = true;
        Play play = new Play(level, "file", new Progress(), "Ana", "Leo");
        for (int i = 0; i < 25; i++) {
            play.press(2, 1, 0, 0, 0);
            play.tick();
        }
        for (int i = 0; i < 55; i++) {
            play.press(2, 0, 0, 0, 0);
            play.tick();
        }
        float height = play.hero(2).y();
        assertTrue(height > 1, play.hero(2).toString());
        play.game.keep();
        Play next = new Play(level, play.saved);
        next.rest(2);
        next.game.join(2, "Leo");
        assertEquals(play.hero(1).x(), next.hero(2).x());
        assertEquals(0, next.hero(2).y());
        next = new Play(level, play.saved);
        next.game.join(2, "Leo");
        assertEquals(height, next.hero(2).y(), "while it is there they are on it");
    }

    @Test
    void halfCountsPendingSignalsAndKeysAreKept() {
        Scene level = Level.blank(1);
        for (Entity e : List.copyOf(level.entities())) if (e.name.equals("altar")) e.remove();
        timer(level, "beat", 1, 0);
        Counter counter = add(level, 0, 0, new Counter());
        counter.on = "beat";
        counter.count = 4;
        counter.signal = "counted";
        Pickup key = add(level, 6, 6, new Pickup());
        key.signal = "key";
        Relay both = add(level, 0, 0, new Relay());
        both.on = "key, counted";
        both.signal = "open";
        both.delay = 2;
        level.create("goal").add(new Goal()).win = "open";
        Play play = new Play(level, new Progress());
        play.rest(0.5f);
        play.walk(6, 6);
        assertEquals(1, play.happened("taken"));
        play = play.again();
        float time = play.stat("time");
        while (time < 2.5f) {
            play.rest(0.1f);
            time = play.stat("time");
        }
        play = play.again();
        while (play.stat("time") < 5) play.rest(0.1f);
        assertEquals(0, play.happened("taken"), "the key is taken only once");
        play = play.again();
        assertEquals(0, play.stat("won"));
        play.rest(3);
        assertEquals(1, play.stat("won"));
        assertEquals(6, play.stat("time"), 0.3f, "four beats and the delay, as without stops");
        assertTrue(play.saved.won);
        assertNull(play.saved.moment, "a victory has nothing to go back to");
    }

    @Test
    void nothingPaysTwice() {
        Scene level = Level.blank(2);
        Foe foe = add(level, 8, 6, new Foe());
        foe.coins = 50;
        foe.signal = "fallen";
        Spawner treasure = add(level, 6, 11, new Spawner("treasure"));
        treasure.on = "fallen";
        Pickup coins = add(level, 4, 6, new Pickup());
        coins.coins = 7;
        Play play = new Play(level, strong());
        play.walk(6, 6);
        play.fight();
        play = play.again();
        assertEquals(1, play.game.entities().stream().filter(e -> e.type().startsWith(Foe.TYPE)).count(), "the body is still there");
        play.rest(1);
        play = play.again();
        play.walk(6, 11);
        play.rest(1);
        for (EntityState coin : play.game.entities()) if (coin.type().equals("coin")) play.walk(coin.x(), coin.z());
        assertEquals(87, play.stat("coins"));
        for (int i = 0; i < 3; i++) {
            play = play.again();
            play.rest(6);
            assertEquals(87, play.stat("coins"));
            assertEquals(0, play.count("coin"));
            assertTrue(play.game.entities().stream().noneMatch(e -> e.type().startsWith(Foe.TYPE) || e.type().startsWith(Pickup.TYPE)));
        }
        assertEquals(0, play.happened("crystal"));
        // The chest gives its sword once.
        Progress before = strong();
        before.sword = false;
        play = new Play(Level.blank(2), before);
        play.walk(10, 4);
        play.press(1, 0, 0, 0, CrystalDepthsGame.INTERACT);
        play.tick();
        assertEquals(1, play.happened("chest"));
        assertEquals(1, swords(play));
        play = play.again();
        play.press(1, 0, 0, 0, CrystalDepthsGame.INTERACT);
        play.tick();
        assertEquals(0, play.happened("chest"));
        assertEquals(1, play.stat("sword"));
        assertEquals(1, swords(play));
    }

    private static long swords(Play play) {
        Map<String, Float> stats = play.game.stats(1);
        return stats.keySet().stream().filter(name -> name.startsWith("bag") && stats.get(name) == Goods.of("diamond_sword").number).count();
    }

    @Test
    void itIsSavedAsItGoesAndNeverWithEverybodyFallen() {
        Scene level = Level.blank(1);
        Goal goal = level.create("goal").add(new Goal());
        goal.lives = 1;
        Play play = new Play(level, new Progress());
        play.rest(9);
        assertEquals(0, play.saves);
        play.rest(12);
        assertEquals(2, play.saves);
        assertEquals(20, play.saved.seconds, 0.5f);
        play.walk(3, 11);
        play.rest(10);
        float x = play.saved.moment.heroes().getFirst().x();
        assertEquals(3, x, 0.2f);
        Progress before = play.saved;
        // Falls off the world.
        dev.deritu.blockgine.logic.Hazard hazard = put(level, "deadly", 12, 11).add(new dev.deritu.blockgine.logic.Hazard());
        hazard.damage = 1000;
        hazard.width = hazard.depth = hazard.height = 3;
        play = new Play(level, before);
        for (int i = 0; i < 60 && play.stat("falls") == 0; i++) {
            play.press(1, 1, 0, 0, 0);
            play.tick();
        }
        assertEquals(1, play.saved.falls, "the life is gone at once");
        assertEquals(x, play.saved.moment.heroes().getFirst().x(), "but the place is where they were alive");
        int saves = play.saves;
        play.game.keep();
        assertEquals(saves, play.saves);
        play = new Play(level, play.saved);
        assertEquals(1, play.stat("falls"));
        assertEquals(0, play.stat("respawn"));
        for (int i = 0; i < 60 && play.stat("lost") == 0; i++) {
            play.press(1, 1, 0, 0, 0);
            play.tick();
        }
        assertEquals(1, play.stat("lost"));
        assertNull(play.saved.moment);
        assertEquals(0, play.saved.falls);
        saves = play.saves;
        play.rest(12);
        play.game.keep();
        assertEquals(saves, play.saves, "a lost level is not saved over its beginning");
    }

    @Test
    void anotherLevelOrVersionBeginsAtTheDoor() {
        Scene level = DepthsAssets.level(assets);
        Progress start = strong();
        start.room = 2;
        start.coins = 5;
        Play play = new Play(level, start);
        play.walk(46, 6);
        play.game.keep();
        for (Progress p : List.of(changed(play.saved, "level", new JsonPrimitive("other")), changed(play.saved, "version", new JsonPrimitive("crystal-depths 0.1")),
                changed(play.saved, "logic", JsonNull.INSTANCE), changed(play.saved, "enemies", new JsonPrimitive("many")), changed(play.saved, "cleared", new JsonObject()))) {
            Play next = new Play(level, p);
            assertEquals(2, next.stat("room"));
            assertEquals(5, next.stat("coins"));
            assertEquals(42.5f, next.hero(1).x(), 0.01f);
            assertEquals(4, next.stat("enemies"), "the room starts over");
        }
        assertTrue(new Play(level, play.saved).hero(1).x() > 45.8f);
        // Without a file, as in a test of the editor, it is neither read nor written.
        Play test = new Play(level, null, play.saved, "Ana");
        assertEquals(42.5f, test.hero(1).x(), 0.01f);
        test.rest(11);
        test.game.keep();
        assertEquals(0, test.saves);
    }

    private static Progress changed(Progress progress, String name, JsonElement value) {
        JsonObject json = GSON.toJsonTree(progress).getAsJsonObject();
        json.getAsJsonObject("moment").add(name, value);
        return GSON.fromJson(json, Progress.class);
    }

    /** Changes something at random, anywhere inside. */
    private static JsonElement spoil(JsonElement json, Random random, float chance) {
        if (random.nextFloat() < chance) {
            return switch (random.nextInt(9)) {
                case 0 -> JsonNull.INSTANCE;
                case 1 -> new JsonPrimitive(-1);
                case 2 -> new JsonPrimitive(1e30f);
                case 3 -> new JsonPrimitive(Integer.MAX_VALUE);
                case 4 -> new JsonPrimitive(random.nextInt(200));
                case 5 -> new JsonPrimitive("NaN");
                case 6 -> new JsonPrimitive(random.nextBoolean());
                case 7 -> new JsonArray();
                default -> new JsonPrimitive(random.nextFloat() * -100);
            };
        }
        if (json instanceof JsonObject object) {
            JsonObject out = new JsonObject();
            object.asMap().forEach((name, value) -> out.add(name, spoil(value, random, chance)));
            return out;
        }
        if (json instanceof JsonArray array) {
            JsonArray out = new JsonArray();
            for (JsonElement value : array) for (int i = random.nextInt(40) == 0 ? 3 : 1; i > 0; i--) out.add(spoil(value, random, chance));
            return out;
        }
        return json;
    }

    @Test
    void anEditedFileNeverStopsTheGame() {
        int went = 0;
        for (int seed = 0; seed < 250; seed++) {
            Random random = new Random(seed);
            Scene level = seed % 4 == 0 ? DepthsAssets.level(assets) : random(new Random(seed % 7));
            Play play = new Play(level, "file", strong(), "Ana", "Leo");
            for (int i = 0; i < 60; i++) {
                play.press(1, 1, 0, 0, CrystalDepthsGame.ATTACK);
                play.tick();
            }
            play.game.keep();
            JsonObject json = GSON.toJsonTree(play.saved).getAsJsonObject();
            JsonObject bad = spoil(json.get("moment"), random, seed % 2 == 0 ? 0.004f : 0.03f) instanceof JsonObject object ? object : new JsonObject();
            bad.add("version", new JsonPrimitive(CrystalDepthsGame.VERSION));
            bad.add("level", new JsonPrimitive("file"));
            json.add("moment", bad);
            Progress read = GSON.fromJson(json, Progress.class);
            assertNotNull(read, "the rest is still there");
            if (read.moment != null) went++;
            Play next = new Play(level, "file", read, "Ana", "Leo");
            for (int i = 0; i < 90; i++) {
                next.press(1, 1, 0, 0, CrystalDepthsGame.ATTACK);
                next.tick();
                for (EntityState e : next.game.entities()) assertTrue(e.health() >= 0 && e.health() <= 1, e.toString());
            }
            // It fits in a message, and it can be saved again.
            new dev.deritu.blockgine.net.Message.Snapshot(1, 1, next.game.entities(), next.game.stats(1)).encode();
            next.game.keep();
            EntityState hero = next.hero(1);
            assertTrue(Float.isFinite(hero.x() + hero.y() + hero.z()), hero.toString());
        }
        assertTrue(went > 60, "most of them were not even readable: " + went);
    }

    @Test
    void theCrystalIsNeverLost() {
        Scene level = Level.blank(1);
        Play play = new Play(level, new Progress());
        play.rest(1);
        assertEquals(1, play.count("crystal"));
        play.game.keep();
        JsonArray none = new JsonArray();
        JsonArray away = GSON.toJsonTree(play.saved.moment.loot()).getAsJsonArray();
        away.get(0).getAsJsonObject().addProperty("y", 1e6);
        for (Progress p : List.of(play.saved, changed(play.saved, "loot", none), changed(play.saved, "loot", away))) {
            Play next = new Play(level, p);
            next.rest(0.1f);
            assertEquals(1, next.count("crystal"));
            EntityState crystal = next.game.entities().stream().filter(e -> e.type().equals("crystal")).findFirst().orElseThrow();
            assertTrue(crystal.y() < 2);
            next.walk(crystal.x() - 1, crystal.z());
            next.rest(1);
            assertEquals(1, next.stat("won"));
        }
    }

    @Test
    void eachPlayerComesBackByName() {
        Scene level = Level.blank(1);
        Play play = new Play(level, "file", new Progress(), "Ana", "Leo", "Mia");
        for (int i = 0; i < 45; i++) {
            play.press(1, 0, 1, 1, 0);
            play.press(2, 1, 0, 2, 0);
            play.press(3, 1, 0, 0, 0);
            play.tick();
        }
        EntityState ana = play.hero(1), leo = play.hero(2);
        play.game.keep();
        Play next = new Play(level, "file", play.saved);
        // In a match opened again the first one is the host, also with another name.
        next.game.host("Bea");
        next.game.join(1, "Bea");
        next.game.join(2, "Stranger");
        next.game.join(3, "Leo");
        assertEquals(ana.x(), next.hero(1).x());
        assertEquals(ana.z(), next.hero(1).z());
        assertEquals(leo.x(), next.hero(3).x());
        assertEquals(leo.yaw(), next.hero(3).yaw());
        assertEquals(1.2f, Math.abs(next.hero(2).z() - ana.z()), 0.01f, "whoever is new starts beside another");
        // Mia did not come yet, and another crash does not lose her.
        next.tick();
        next.game.keep();
        Play last = new Play(level, "file", next.saved, "Bea");
        last.game.join(4, "Mia");
        assertEquals(play.hero(3).x(), last.hero(4).x());
        // On a server the first who comes is only themselves.
        Play server = new Play(level, "file", play.saved, "Leo");
        assertEquals(leo.x(), server.hero(1).x());
        // Leaving and coming back in the same match too.
        server.game.join(2, "Ana");
        server.game.leave(1);
        server.game.join(5, "Leo");
        assertEquals(leo.x(), server.hero(5).x());
    }

    @Test
    void aNameIsNotEnoughToTakeWhatAnotherLeft() {
        Play play = new Play(Level.blank(2), strong());
        play.game.join(2, "Leo", "key of leo");
        for (int i = 0; i < 20; i++) {
            play.press(2, 1, 0, 0, 0);
            play.tick();
        }
        float x = play.hero(2).x();
        play.game.keep();
        // The thief comes first, and Leo still finds his own afterwards.
        Play next = new Play(play.level, "file", play.saved, "Ana");
        next.game.join(2, "Leo", "another key");
        next.game.join(3, "Leo", "key of leo");
        assertEquals(x, next.hero(3).x());
        assertNotEquals(x, next.hero(2).x());
        next.game.keep();
        assertEquals(List.of("key of leo", "another key"), next.saved.moment.heroes().stream().filter(hero -> hero.name().equals("Leo")).map(Moment.Hero::key).sorted(java.util.Comparator.reverseOrder()).toList());
        // On a server the first one is also somebody with a key, and what is kept without a level half way knows it too.
        Progress owned = new Progress();
        owned.bag = Bag.start(true).text();
        owned.owner = "Leo";
        owned.ownerKey = "key of leo";
        CrystalDepthsGame server = CrystalDepthsGame.open(assets, Play.read(owned), p -> {});
        server.join(1, "Leo", "another key");
        server.join(2, "Leo", "key of leo");
        assertEquals(List.of(Bag.start(false).text(), owned.bag), server.moment().heroes().stream().map(Moment.Hero::bag).toList());
        // A save from before has no keys: the name is all there is.
        owned.ownerKey = null;
        CrystalDepthsGame old = CrystalDepthsGame.open(assets, Play.read(owned), p -> {});
        old.join(1, "Leo", "any key");
        assertEquals(owned.bag, old.moment().heroes().getFirst().bag());
    }

    @Test
    void afterAnErrorOnlyTheRoomIsKept() {
        Play play = new Play(Level.blank(2), strong());
        play.walk(5, 6);
        play.game.keep();
        assertNotNull(play.saved.moment);
        play.game.forget();
        assertNull(play.saved.moment);
        assertEquals(5, play.saved.might);
        int saves = play.saves;
        play.rest(11);
        play.game.leave(1);
        assertEquals(saves, play.saves);
    }

    /** Bots through the client, on a server that breaks every now and then. */
    private void winWithStops(int players, int seed) {
        Random random = new Random(seed);
        long[] now = {0};
        Progress[] saved = {new Progress()};
        int stops = 0;
        float played = 0;
        while (played < 1200) {
            CrystalDepthsGame game = new CrystalDepthsGame(DepthsAssets.level(assets), "file", saved[0], p -> saved[0] = Play.read(p));
            GameServer server = new GameServer(game, 30, assets, List.of());
            List<GameClient> clients = new ArrayList<>();
            List<DepthsBot> bots = new ArrayList<>();
            for (int i = 0; i < players; i++) {
                LocalConnection[] pair = LocalConnection.pair(() -> now[0], 0, 0);
                server.accept(pair[0]);
                GameClient client = new GameClient(pair[1], CrystalDepthsGame.VERSION, "Bot " + i, "", new HeroPredictor(() -> DepthsAssets.level(assets)), new GameClient.AssetStore() {
                    public boolean has(AssetManifest.Entry entry) {
                        return true;
                    }

                    public void put(AssetManifest.Entry entry, byte[] bytes) {}
                });
                clients.add(client);
                bots.add(new DepthsBot(client, () -> DepthsAssets.level(assets)));
            }
            int ticks = random.nextInt(8, 16) * 30;
            for (int tick = 0; tick < ticks && !game.won(); tick++) {
                now[0] += 33;
                server.tick();
                for (GameClient client : clients) {
                    client.poll();
                    client.advance(STEP);
                }
                bots.forEach(DepthsBot::tick);
                played += STEP;
            }
            if (game.won()) {
                assertTrue(stops > 3, "stopped only " + stops + " times");
                assertTrue(saved[0].won && saved[0].moment == null);
                System.out.println(players + " players won in " + played + " s with " + stops + " stops, " + saved[0].seconds + " s on the clock");
                return;
            }
            // Half of the times everything just disappears, and what was saved by itself has to do.
            if (random.nextBoolean()) game.keep();
            stops++;
        }
        fail("not won: room " + saved[0].room);
    }

    @Test
    void theGameIsWonAfterManyStops() {
        winWithStops(1, 1);
        winWithStops(1, 2);
    }

    @Test
    void twoPlayersWinAfterManyStops() {
        winWithStops(2, 3);
    }

    // ---- With files ----

    private DepthsApp app(Path folder) {
        return new DepthsApp(assets, (name, volume, pitch, pan) -> {}, folder, "Ana", "en_us", () -> {});
    }

    private static void run(DepthsApp app, float seconds) {
        for (int i = 0; i < seconds * 20; i++) app.frame(0.05f, 1280, 720);
    }

    private static EntityState hero(DepthsApp app) {
        return app.session().client().entities().get(app.session().client().player());
    }

    @Test
    void theAppGoesOnAfterLeavingAndAfterACrash(@TempDir Path folder) {
        try (DepthsApp app = app(folder)) {
            app.action("new");
            app.autoplay();
            run(app, 14.5f);
            // Nobody closes this one. What it saved by itself is what is left.
            try (DepthsApp other = app(copy(folder))) {
                other.action("continue");
                run(other, 0.3f);
                // Every ten seconds, or since if a door opened.
                assertTrue(other.stats().get("time") > 9.5f && other.stats().get("time") < 15, other.stats().toString());
            }
            app.action("leave");
            app.action("continue");
            run(app, 0.3f);
            assertEquals(14.5f, app.stats().get("time"), 1);
            assertTrue(hero(app).x() > 5, hero(app).toString());
            app.action("leave");
            Progress left = new SaveStore(folder.resolve("saves")).load("progress", Progress.class);
            assertNotNull(left.moment);
            app.action("new");
            assertNull(new SaveStore(folder.resolve("saves")).load("progress", Progress.class).moment, "a new game forgets the middle of the other");
            run(app, 0.3f);
            assertEquals(0, app.stats().get("time"), 0.5f);
            assertEquals(2.5f, hero(app).x(), 0.1f);
        }
    }

    /** What a computer that was switched off now would find. */
    private static Path copy(Path folder) {
        try {
            Path to = Files.createTempDirectory(folder, "crash"), saves = Files.createDirectories(to.resolve("saves"));
            // The other thread may still be writing.
            Thread.sleep(300);
            Files.copy(folder.resolve("saves/progress.json"), saves.resolve("progress.json"));
            return to;
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    @Test
    void everyLevelOfThePlayerHasItsOwnMiddle(@TempDir Path folder) throws Exception {
        Path scenes = Files.createDirectories(folder.resolve("project/scenes"));
        Scene one = Level.blank(1), two = Level.blank(1);
        one.create("goal").add(new Goal()).lose = "late";
        timer(one, "late", 4, 1);
        Files.writeString(scenes.resolve("one.scene.json"), Level.serializer().write(one));
        Files.writeString(scenes.resolve("two.scene.json"), Level.serializer().write(two));
        try (DepthsApp app = app(folder)) {
            app.action("levels");
            app.action("level play");
            run(app, 2);
            app.action("leave");
            app.key("key.down", false);
            app.action("level play");
            run(app, 1);
            app.action("leave");
            app.key("key.up", false);
            app.action("level continue");
            run(app, 0.5f);
            assertEquals(2.4f, app.stats().get("time"), 0.3f);
            run(app, 2);
            assertEquals(1, app.stats().get("lost"), "the time limit goes on where it was");
            app.action("retry");
            run(app, 0.5f);
            assertEquals(0.4f, app.stats().get("time"), 0.3f);
            app.action("leave");
            // The author changes the level: the players begin again.
            put(one, "new", 3, 3);
            Files.writeString(scenes.resolve("one.scene.json"), Level.serializer().write(one));
            app.action("level continue");
            run(app, 0.5f);
            assertEquals(0, app.stats().get("lost"));
            assertEquals(2.5f, hero(app).x(), 0.1f);
            app.action("leave");
            app.action("level play");
            app.session().client().close("nothing was played");
            assertNull(new SaveStore(folder.resolve("saves")).load("levels", DepthsApp.Run.class).games.get("one").moment);
            app.action("leave");
            app.key("key.down", false);
            app.action("level continue");
            run(app, 0.3f);
            assertEquals(1.2f, app.stats().get("time"), 0.3f, "the other one is as it was");
        }
    }

    private static void until(BooleanSupplier done, Runnable each) throws InterruptedException {
        long limit = System.currentTimeMillis() + 15_000;
        while (!done.getAsBoolean()) {
            assertTrue(System.currentTimeMillis() < limit, "it took too long");
            each.run();
            Thread.sleep(1);
        }
    }

    @Test
    void aGuestComesBackAfterTheHostCrashed(@TempDir Path folder) throws Exception {
        SaveStore saves = new SaveStore(folder);
        PlayerKey leo = PlayerKey.random();
        DepthsSession[] host = {DepthsSession.host(assets, "Ana", new Progress(), p -> saves.saveLater("progress", p), InetAddress.getLoopbackAddress(), 0)};
        DepthsSession[] guest = {DepthsSession.join(assets, TcpConnection.connect(host[0].invitation(), leo, 2000), "Leo", "", new AssetCache(folder.resolve("cache")))};
        int[] steps = {0};
        Runnable play = () -> {
            host[0].update(0.034f, () -> host[0].client().input(0, 0, 0, 0));
            guest[0].update(0.034f, () -> guest[0].client().input(steps[0]++ < 40 ? 1 : 0, 0, 0, 0));
        };
        until(() -> host[0].client().stats().getOrDefault("time", 0f) > 11 && !guest[0].client().stats().isEmpty(), play);
        float x = guest[0].client().entities().get(guest[0].client().player()).x();
        assertTrue(x > 7, "" + x);
        DepthsSession lost = host[0];
        guest[0].close();
        // The first host is never closed in time, as when its computer goes off.
        host[0] = DepthsSession.host(assets, "Ana", saves.load("progress", Progress.class), p -> saves.saveLater("progress", p), InetAddress.getLoopbackAddress(), 0);
        guest[0] = DepthsSession.join(assets, TcpConnection.connect(host[0].invitation(), leo, 2000), "Leo", "", new AssetCache(folder.resolve("cache")));
        steps[0] = 100;
        until(() -> !guest[0].client().stats().isEmpty(), play);
        assertTrue(guest[0].client().stats().get("time") > 9.5f);
        assertEquals(x, guest[0].client().entities().get(guest[0].client().player()).x(), 0.05f);
        guest[0].close();
        host[0].close();
        lost.close();
        saves.finish();
    }

    @Test
    void aDedicatedServerKeepsItsSecretAndDoesNotTellIt(@TempDir Path folder) throws Exception {
        java.io.PrintStream out = System.out;
        var printed = new java.io.ByteArrayOutputStream();
        System.setOut(new java.io.PrintStream(printed, true));
        String[] invitations = new String[3];
        try {
            for (int round = 0; round < 3; round++) {
                Path file = folder.resolve("invitation.txt");
                Files.deleteIfExists(file);
                if (round == 2) Files.delete(folder.resolve("secret.txt"));
                Thread server = new Thread(() -> {
                    try {
                        DedicatedServer.main(new String[] {"127.0.0.1", "0", folder.toString(), "play.example.org:4000"});
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                });
                server.start();
                until(() -> file.toFile().length() > 0, () -> {});
                invitations[round] = Files.readString(file);
                server.interrupt();
                server.join(10000);
            }
        } finally {
            System.setOut(out);
        }
        assertTrue(invitations[0].startsWith("play.example.org:4000/"), "the address of the players");
        assertEquals(invitations[0], invitations[1], "those who were invited can still come");
        assertNotEquals(invitations[1], invitations[2], "without the file there is another secret");
        String said = printed.toString();
        assertTrue(said.contains("invitation.txt"), said);
        for (String invitation : invitations) assertFalse(said.contains(Invitation.parse(invitation, 1).secret().text()));
        // Half a secret is not changed for another without a word.
        Files.writeString(folder.resolve("secret.txt"), "7ZK3");
        String problem = assertThrows(java.io.IOException.class, () -> DedicatedServer.main(new String[] {"127.0.0.1", "0", folder.toString()})).getMessage();
        assertTrue(problem.contains("not whole") && !problem.contains("7ZK3"), problem);
        assertEquals("7ZK3", Files.readString(folder.resolve("secret.txt")));
    }

    @Test
    void aDedicatedServerGoesOnAfterARestart(@TempDir Path folder) throws Exception {
        int port;
        try (ServerSocket free = new ServerSocket(0)) {
            port = free.getLocalPort();
        }
        float time = 0, x = 0;
        PlayerKey leo = PlayerKey.random();
        for (int round = 0; round < 2; round++) {
            Thread server = new Thread(() -> {
                try {
                    DedicatedServer.main(new String[] {"127.0.0.1", "" + port, folder.toString()});
                } catch (Exception e) {
                    e.printStackTrace();
                }
            });
            server.start();
            TcpConnection[] connection = {null};
            until(() -> {
                try {
                    connection[0] = TcpConnection.connect(Invitation.parse(Files.readString(folder.resolve("invitation.txt")), 1), leo, 1000);
                    return true;
                } catch (java.io.IOException e) {
                    return false;
                }
            }, () -> {});
            boolean first = round == 0;
            try (DepthsSession client = DepthsSession.join(assets, connection[0], "Leo", "", null)) {
                // By place and not by time: a busy computer walks less in the same seconds.
                until(() -> client.client().stats().getOrDefault("time", 0f) > 0 && (!first || client.client().entities().containsKey(client.client().player())
                        && client.client().entities().get(client.client().player()).x() > 5), () -> client.update(0.001f, () ->
                                // A new game asks what they want to be.
                                client.client().input(first ? 1 : 0, 0, 0, client.client().stats().containsKey("choose") ? Orders.order(Orders.HERO, 0, 0) : 0)));
                float now = client.client().stats().get("time");
                if (!first) {
                    assertTrue(now >= time, now + " after " + time);
                    assertEquals(x, client.client().entities().get(client.client().player()).x(), 0.6f);
                    assertTrue(x > 4);
                }
                // Stopped with the player inside.
                server.interrupt();
                server.join(5000);
                assertFalse(server.isAlive());
                Progress saved = new SaveStore(folder).load("progress", Progress.class);
                time = saved.seconds;
                x = saved.moment.heroes().getFirst().x();
                assertTrue(time >= now);
            }
        }
    }

    @Test
    void savingCostsNothingThatIsSeen() {
        Scene large = Level.blank(3);
        for (int i = 0; i < 200; i++) {
            add(large, 2 + i % 16, 1 + i / 16, new Foe()).on = i % 2 == 0 ? "later" : "";
            add(large, 22 + i % 16, 1 + i / 16, new Pickup()).coins = 1;
            Mover mover = add(large, 2 + i % 16, -40 - i, new Mover());
            mover.moveY = 1;
            mover.loop = true;
            timer(large, "t" + i, 1, 0);
        }
        Map<String, Scene> levels = new java.util.TreeMap<>(Map.of("dungeon", DepthsAssets.level(assets), "largest", large));
        levels.forEach((name, level) -> {
            Play play = new Play(level, strong());
            play.rest(1);
            Progress[] last = {null};
            CrystalDepthsGame game = new CrystalDepthsGame(level, "file", play.saved == null ? strong() : play.saved, p -> last[0] = p);
            game.join(1, "Ana");
            game.tick(STEP);
            long best = Long.MAX_VALUE, first = 0;
            for (int i = 0; i < 300; i++) {
                long start = System.nanoTime();
                game.keep();
                long took = System.nanoTime() - start;
                if (i == 0) first = took;
                best = Math.min(best, took);
            }
            System.out.println("Saving the " + name + ": " + first / 1000 + " us the first time, " + best / 1000 + " us later, " + GSON.toJson(last[0]).length() / 1024 + " KiB");
            assertTrue(best < 5_000_000, "a third of a frame at most");
        });
    }
}
