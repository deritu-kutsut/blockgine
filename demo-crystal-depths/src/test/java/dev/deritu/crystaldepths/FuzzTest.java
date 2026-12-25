package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.net.AssetManifest;
import dev.deritu.blockgine.net.Connection;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.net.LocalConnection;
import dev.deritu.blockgine.net.NetGame;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.UiPainter;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Files and messages with something changed anywhere in them. Always the same ones, so that what falls falls again. */
class FuzzTest {
    /** Always 0, unless somebody wants others to look for more: the variable FUZZ. */
    private static final int SEED = Integer.parseInt(System.getenv().getOrDefault("FUZZ", "0"));
    private static final float STEP = 1 / 30f;
    private static final int[] ODD = {0, -1, 1, Integer.MAX_VALUE, Integer.MIN_VALUE, Float.floatToIntBits(Float.NaN), Float.floatToIntBits(Float.POSITIVE_INFINITY), Float.floatToIntBits(1e30f), Float.floatToIntBits(-1e30f), 0x00FF00FF};
    private static final Gson GSON = new GsonBuilder().serializeSpecialFloatingPointValues().serializeNulls().create();

    @TempDir
    Path folder;

    /** Says which one it was. */
    private interface Risky {
        void run() throws Exception;
    }

    private final Map<String, Integer> fallen = new LinkedHashMap<>();

    /** Runs it, and keeps what came out of it. Those of {@code allowed} are how it says that something is wrong. */
    private void attempt(String what, Risky risky, Class<?>... allowed) {
        try {
            risky.run();
        } catch (Throwable e) {
            if (Arrays.stream(allowed).anyMatch(type -> type.isInstance(e))) return;
            String where = Arrays.stream(e.getStackTrace()).filter(at -> at.getClassName().startsWith("dev.deritu")).limit(4).toList().toString();
            if (fallen.merge(e.getClass().getSimpleName() + " " + where, 1, Integer::sum) == 1) System.out.println("FALLS " + what + ": " + e + " " + where);
        }
    }

    private void nothingFell() {
        assertEquals(Map.of(), fallen);
    }

    // ---- What is changed ----

    private static byte[] change(Random random, byte[] from) {
        byte[] bytes = from.clone();
        for (int times = 1 + random.nextInt(3); times > 0; times--) {
            if (bytes.length == 0) return bytes;
            int at = random.nextInt(bytes.length);
            switch (random.nextInt(6)) {
                case 0 -> bytes[at] = (byte) random.nextInt();
                case 1 -> bytes[at] ^= (byte) (1 << random.nextInt(8));
                case 2 -> bytes = Arrays.copyOf(bytes, at);
                case 3 -> {
                    byte[] longer = Arrays.copyOf(bytes, bytes.length + 1 + random.nextInt(20));
                    System.arraycopy(bytes, at, longer, longer.length - (bytes.length - at), bytes.length - at);
                    bytes = longer;
                }
                // A number of four bytes, where most of them are numbers.
                default -> {
                    int odd = ODD[random.nextInt(ODD.length)];
                    for (int i = 0; i < 4 && at + i < bytes.length; i++) bytes[at + i] = (byte) (odd >> 24 - 8 * i);
                }
            }
        }
        return bytes;
    }

    private static JsonElement odd(Random random) {
        return odd(random, random.nextInt(ODDS));
    }

    private static final int ODDS = 16;

    private static JsonElement odd(Random random, int which) {
        return switch (which) {
            case 0 -> JsonNull.INSTANCE;
            case 1 -> new JsonPrimitive(-1);
            case 2 -> new JsonPrimitive(1e30);
            case 3 -> new JsonPrimitive(Float.NaN);
            case 4 -> new JsonPrimitive("NaN");
            case 5 -> new JsonPrimitive(Long.MAX_VALUE);
            case 6 -> new JsonPrimitive(Integer.MIN_VALUE);
            case 7 -> new JsonPrimitive("");
            case 8 -> new JsonPrimitive("x".repeat(5000));
            case 9 -> new JsonPrimitive("{0} %s \n\u0000\uFFFF");
            case 10 -> new JsonArray();
            case 11 -> new JsonObject();
            case 12 -> new JsonPrimitive(true);
            case 13 -> new JsonPrimitive(random.nextInt(200) - 50);
            case 14 -> new JsonPrimitive(new java.math.BigDecimal("1e999"));
            default -> new JsonPrimitive(0.5f);
        };
    }

    /** One value of a file becomes another one, or goes away, or is there many times. What is in few places is chosen as often as what fills the file. */
    private static JsonElement change(Random random, JsonElement from) {
        JsonElement root = from.deepCopy(), at = root;
        while (true) {
            List<String> names = at instanceof JsonObject object ? List.copyOf(object.keySet()) : List.of();
            int size = at instanceof JsonArray array ? array.size() : names.size();
            if (size == 0) break;
            int chosen = random.nextInt(size);
            JsonElement next = at instanceof JsonArray array ? array.get(chosen) : ((JsonObject) at).get(names.get(chosen));
            boolean deeper = next instanceof JsonArray array ? !array.isEmpty() : next instanceof JsonObject object && !object.isEmpty();
            if (deeper && random.nextInt(5) > 0) {
                at = next;
                continue;
            }
            if (at instanceof JsonObject object) {
                if (random.nextInt(8) == 0) object.remove(names.get(chosen));
                else object.add(names.get(chosen), odd(random));
            } else if (at instanceof JsonArray array) {
                if (random.nextInt(4) > 0) array.set(chosen, odd(random));
                else for (int i = 0; i < 300; i++) array.add(array.get(chosen));
            }
            break;
        }
        return random.nextInt(3) == 0 ? change(random, root) : root;
    }

    // ---- The network ----

    /** One end of a line that changes some of what goes through it. */
    private static final class Dirty implements Connection {
        private final Connection inside;
        private final Random random;
        private final int one;
        final List<byte[]> seen = new ArrayList<>();
        boolean on;

        Dirty(Connection inside, Random random, int one) {
            this.inside = inside;
            this.random = random;
            this.one = one;
        }

        @Override
        public void send(byte[] message) {
            inside.send(message);
        }

        @Override
        public byte[] poll() {
            byte[] next = inside.poll();
            if (next == null || !on) return next;
            if (seen.size() < 200) seen.add(next);
            if (random.nextInt(one) > 0) return next;
            return change(random, random.nextInt(4) == 0 ? seen.get(random.nextInt(seen.size())) : next);
        }

        @Override
        public boolean isOpen() {
            return inside.isOpen();
        }

        @Override
        public void close() {
            inside.close();
        }
    }

    /** All that the screens and the view ask for by its name. */
    private static List<String> named(String pattern) throws Exception {
        Set<String> names = new TreeSet<>();
        try (Stream<Path> files = Files.list(Path.of("src/main/java/dev/deritu/crystaldepths"))) {
            for (Path file : files.toList()) {
                var found = Pattern.compile(pattern).matcher(Files.readString(file));
                while (found.find()) names.add(found.group(1));
            }
        }
        return List.copyOf(names);
    }

    private static float number(Random random) {
        return random.nextInt(3) == 0 ? random.nextInt(40) - 5 : Float.intBitsToFloat(ODD[random.nextInt(ODD.length)]);
    }

    /** The same match, but what it says has something odd now and then: names that do not exist, numbers that nothing has and things that were never there. */
    private static NetGame lies(CrystalDepthsGame game, Random random, int one, List<String> stats, List<String> events) {
        List<String> types = new ArrayList<>(List.of("", ":", "hero", "golem", "mark:", "mark:20:10", "enemy:", "item:", "drop:", "thrown:", "villager:", "table:", "part", "\uFFFF"));
        List<String> animations = new ArrayList<>(List.of("", "idle", "run", "attack", "death", "hit", "active", "blow 99", "slam -1", "summon x",
                "solid m 0 0 0 9 9 9 0.05 0", "open m 0 0 0 -20000 0 0 1 1 0 20000 0 0 1 t 0 0 0 20000 0 0 0.05 0", "solid m NaN 0 0 1e30 0 0 0 9"));
        return (NetGame) Proxy.newProxyInstance(FuzzTest.class.getClassLoader(), new Class<?>[] {NetGame.class}, (proxy, method, values) -> {
            Object real;
            try {
                real = method.invoke(game, values);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
            switch (method.getName()) {
                case "entities" -> {
                    List<EntityState> said = new ArrayList<>();
                    for (Object each : (List<?>) real) {
                        EntityState e = (EntityState) each;
                        if (types.size() < 200 && !types.contains(e.type())) types.add(e.type());
                        if (random.nextInt(one) > 0) said.add(e);
                        else said.add(new EntityState(e.id(), random.nextInt(3) == 0 ? types.get(random.nextInt(types.size())) + (random.nextBoolean() ? "" : random.nextInt()) : e.type(), random.nextInt(8) == 0 ? number(random) : e.x(), random.nextInt(8) == 0 ? number(random) : e.y(), e.z(),
                                random.nextInt(8) == 0 ? number(random) : e.yaw(), random.nextInt(4) == 0 ? number(random) : e.verticalSpeed(), random.nextInt(4) == 0 ? animations.get(random.nextInt(animations.size())) : e.animation(),
                                random.nextInt(4) == 0 ? ODD[random.nextInt(ODD.length)] : e.animationStart(), random.nextInt(4) == 0 ? number(random) : e.health()));
                    }
                    return said;
                }
                case "stats" -> {
                    Map<String, Float> said = new LinkedHashMap<>();
                    ((Map<?, ?>) real).forEach((name, value) -> said.put((String) name, random.nextInt(2 * one) == 0 ? (Float) number(random) : (Float) value));
                    if (random.nextInt(4) == 0) said.put(stats.get(random.nextInt(stats.size())), number(random));
                    return said;
                }
                case "drainEvents" -> {
                    List<GameEvent> said = new ArrayList<>();
                    for (Object each : (List<?>) real) said.add((GameEvent) each);
                    if (random.nextInt(4) == 0) said.add(new GameEvent(events.get(random.nextInt(events.size())), random.nextInt(4) == 0 ? ODD[random.nextInt(ODD.length)] : random.nextInt(700), random.nextInt(20), 0, random.nextInt(12), number(random)));
                    return said;
                }
                default -> {
                    return real;
                }
            }
        });
    }

    private AssetDatabase bell() throws Exception {
        if (!Files.exists(folder.resolve("bell"))) DrownedBellTest.copy(folder.resolve("bell"));
        return DepthsAssets.open(folder.resolve("bell"), () -> DrownedBell.LEVELS.getFirst(), DepthsAssets.open().extensions());
    }

    private Scene busy() throws Exception {
        return DepthsAssets.level(bell());
    }

    /**
     * A host that sends anything ends the match of its guest with a reason. It never breaks the program of the guest: not what reads it, nor what draws
     * its world, nor any window.
     */
    @Test
    void aGuestStandsWhatAHostSends() throws Exception {
        Random random = new Random(1 + SEED);
        AssetDatabase assets = bell();
        Scene level = DepthsAssets.level(assets);
        String text = Level.serializer().write(level);
        List<AssetManifest.Entry> manifest = DepthsSession.manifest(assets);
        List<Throwable> errors = new ArrayList<>();
        Handler ear = new Handler() {
            @Override
            public void publish(LogRecord record) {
                // The app ends a match that fails, and says it there.
                if (record.getThrown() != null && String.valueOf(record.getMessage()).equals("The match failed")) errors.add(record.getThrown());
            }

            @Override
            public void flush() { }

            @Override
            public void close() { }
        };
        Logger log = Logger.getLogger("Blockgine/CrystalDepths");
        log.addHandler(ear);
        int[] ends = new int[2];
        List<String> stats = named("(?:getOrDefault|stat|get|containsKey)\\(\"([A-Za-z]+)\""), events = named("case \"([a-z_ ]+)\"");
        try (DepthsApp app = new DepthsApp(DepthsAssets.open(), AudioOutput.SILENT, folder.resolve("guest"), "Leo", "en", () -> { })) {
            for (int round = 0; round < 100; round++) {
                CrystalDepthsGame game = new CrystalDepthsGame(Level.serializer().read(text), "file", new Progress(), p -> { });
                // Half of the times its bytes are wrong, and half of the times what they say.
                boolean liar = round % 4 > 1;
                GameServer server = new GameServer(liar ? lies(game, random, 40, stats, events) : game, 30, assets, manifest);
                LocalConnection[] pair = LocalConnection.pair();
                server.accept(pair[0]);
                Dirty line = new Dirty(pair[1], random, round % 2 == 0 ? 12 : 200);
                int from = random.nextInt(10) == 0 ? 0 : 20;
                attempt("message " + round, () -> {
                    app.start(DepthsSession.join(DepthsAssets.open(), line, "Leo", "", null), true);
                    boolean seen = false;
                    for (int tick = 0; tick < 100 && app.session() != null && app.session().client().phase() != GameClient.Phase.CLOSED; tick++) {
                        line.on = !liar && tick >= from;
                        server.tick();
                        app.frame(STEP, 1280, 720);
                        app.drawInterface(QUIET);
                        if (app.view() != null && tick % 4 == 0) app.view().draw();
                        seen |= app.view() != null;
                        if (tick % 9 == 8) for (String key : List.of("key.i", "key.j", "key.m", "key.g", "key.enter", "key.e")) if (random.nextInt(4) == 0) app.key(key, false);
                    }
                    boolean closed = app.session() == null || app.session().client().phase() == GameClient.Phase.CLOSED;
                    if (seen) ends[closed ? 0 : 1]++;
                    app.drawInterface(QUIET);
                    app.action("leave");
                    for (Throwable error : errors) throw error instanceof Exception e ? e : new Exception(error);
                });
                errors.clear();
            }
        } finally {
            log.removeHandler(ear);
        }
        assertTrue(ends[0] > 10 && ends[1] > 10, Arrays.toString(ends));
        nothingFell();
    }

    private static final UiPainter QUIET = new UiPainter() {
        @Override
        public void rect(float x, float y, float width, float height, float radius, int color) { }

        @Override
        public void ellipse(float x, float y, float width, float height, int color) { }

        @Override
        public void lines(List<Line> lines, float x, float y, float width, float height) { }

        @Override
        public void text(String text, float x, float y, float width, float height, float size, int color, boolean bold, int align, int valign) {
            assertNotNull(text);
        }

        @Override
        public void image(String name, float x, float y, float width, float height, int tint) { }    };

    /** And a guest that sends anything only loses their own place: the match goes on for the others. */
    @Test
    void aHostStandsWhatAGuestSends() throws Exception {
        Random random = new Random(2 + SEED);
        Scene level = busy();
        CrystalDepthsGame game = new CrystalDepthsGame(busy(), "file", new Progress(), p -> { });
        GameServer server = new GameServer(game, 30, DepthsAssets.open(), List.of());
        LocalConnection[] good = LocalConnection.pair();
        server.accept(good[0]);
        GameClient host = new GameClient(good[1], CrystalDepthsGame.VERSION, "Ana", "", new HeroPredictor(() -> level), null);
        for (int round = 0; round < 250; round++) {
            LocalConnection[] pair = LocalConnection.pair();
            Dirty line = new Dirty(pair[0], random, 8);
            server.accept(line);
            GameClient client = new GameClient(pair[1], CrystalDepthsGame.VERSION, "Leo" + round, "", new HeroPredictor(() -> level), null);
            attempt("command " + round, () -> {
                for (int tick = 0; tick < 40; tick++) {
                    line.on = random.nextInt(10) > 0 && tick > 2;
                    client.poll();
                    client.input(random.nextFloat() * 2 - 1, random.nextFloat() * 2 - 1, random.nextFloat() * 6, random.nextInt());
                    if (tick % 10 == 5) client.say("hello " + tick);
                    server.tick();
                    host.poll();
                    host.advance(STEP);
                    host.input(0, 0, 0, 0);
                    for (EntityState one : game.entities()) assertTrue(Float.isFinite(one.x() + one.y() + one.z() + one.yaw() + one.health()), one.toString());
                }
            });
            pair[1].close();
            assertEquals(GameClient.Phase.PLAYING, host.phase(), "round " + round + ": " + host.closeReason());
        }
        nothingFell();
    }

    // ---- Files ----

    @Test
    void aLanguageFileIsReadOrRefused() throws Exception {
        Random random = new Random(3 + SEED);
        String good = Files.readString(Path.of("src/main/resources/crystal-depths/lang/es.json"));
        good = good.substring(0, good.lastIndexOf(',', 4000)) + "}";
        byte[] bytes = good.getBytes(StandardCharsets.UTF_8);
        JsonElement json = JsonParser.parseString(good);
        Path own = folder.resolve("lang");
        Files.createDirectories(own);
        for (int i = 0; i < 1500; i++) {
            String text = i % 2 == 0 ? new String(change(random, bytes), StandardCharsets.UTF_8) : GSON.toJson(change(random, json));
            int number = i;
            attempt("language " + i, () -> {
                Language language = new Language();
                language.game(Map.of("es", Language.read(text)));
                language.use("es");
                for (String word : List.of("Play", "Time {0}  -  Best {1}  -  Falls {2}", "")) language.tr(word, "$1", "\\", 3);
                language.sentence("Cannot play: $1 {0}");
            }, IllegalArgumentException.class);
            if (number % 10 > 0) continue;
            // Those of the folder of the player are skipped with a line in the log.
            Files.writeString(own.resolve("es.json"), text);
            attempt("own language " + i, () -> new Language().addFolder(own));
        }
        attempt("a deep language", () -> Language.read("{\"a\":" + "[".repeat(20_000)), IllegalArgumentException.class);
        nothingFell();
    }

    private static byte[] zip(Map<String, byte[]> files) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (Map.Entry<String, byte[]> file : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(file.getKey()));
                zip.write(file.getValue());
            }
        }
        return out.toByteArray();
    }

    /** Whoever installs it reads what is wrong, or gets a game that opens. */
    @Test
    void aSharedGameIsInstalledOrRefused() throws Exception {
        Random random = new Random(4 + SEED);
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put("game.json", "{\"format\":5,\"name\":\"Odd\"}".getBytes(StandardCharsets.UTF_8));
        try (Stream<Path> found = Files.walk(DrownedBellTest.FILES)) {
            for (Path file : found.filter(Files::isRegularFile).toList()) {
                String path = DrownedBellTest.FILES.relativize(file).toString().replace('\\', '/');
                // One level is enough, and one language.
                if (path.startsWith("scenes/") && !path.contains(DrownedBell.LEVELS.getFirst()) || path.startsWith("lang/") && !path.equals("lang/es.json")) continue;
                if (!path.equals("game.json")) files.put(path, Files.readAllBytes(file));
            }
        }
        List<String> texts = files.keySet().stream().filter(path -> path.endsWith(".json")).toList();
        byte[] whole = zip(files);
        DepthsApp app = new DepthsApp(DepthsAssets.open(), AudioOutput.SILENT, folder, "One", "en", () -> { });
        app.action("games");
        int opened = 0, refused = 0;
        for (int i = 0; i < 90; i++) {
            byte[] bytes;
            if (i % 3 == 0) bytes = change(random, whole);
            else {
                Map<String, byte[]> changed = new LinkedHashMap<>(files);
                String path = texts.get(random.nextInt(texts.size()));
                changed.put(path, i % 3 == 1 ? change(random, files.get(path)) : GSON.toJson(change(random, JsonParser.parseString(new String(files.get(path), StandardCharsets.UTF_8)))).getBytes(StandardCharsets.UTF_8));
                bytes = zip(changed);
            }
            Path file = folder.resolve("odd.mygame");
            Files.write(file, bytes);
            int[] there = new int[1];
            attempt("game " + i, () -> {
                app.drop(List.of(file));
                if (!Files.exists(folder.resolve("games"))) return;
                try (Stream<Path> games = Files.list(folder.resolve("games"))) {
                    there[0] = (int) games.peek(game -> assertFalse(game.getFileName().toString().startsWith(".new"), "something is left")).count();
                }
                if (there[0] == 0) return;
                app.action("game open");
                app.action("level play");
                for (int frame = 0; frame < 20; frame++) app.frame(STEP, 1280, 720);
                app.action("leave");
            });
            if (there[0] == 0) refused++;
            else {
                opened++;
                app.action("games");
                app.action("game delete");
                app.action("game delete");
            }
        }
        app.close();
        assertTrue(opened > 3 && refused > 10, opened + " and " + refused);
        nothingFell();
    }

    // ---- Saves ----

    /** Everything that a save has, of a level where there is a lot, half way. */
    @Test
    void aSaveGoesOnWhateverItSays() throws Exception {
        Random random = new Random(5 + SEED);
        String text = Level.serializer().write(busy());
        Progress[] saved = new Progress[1];
        Progress start = new Progress();
        start.heroes = true;
        start.entered = new Progress();
        CrystalDepthsGame first = new CrystalDepthsGame(Level.serializer().read(text), "file", start, p -> saved[0] = p);
        first.join(1, "Ana");
        first.join(2, "Leo");
        for (int i = 0; i < 300; i++) {
            for (int player = 1; player <= 2; player++) first.input(player, new InputCommand(i + 1, random.nextFloat() * 2 - 1, random.nextFloat(), random.nextFloat() * 6, random.nextInt(1 << 12)), STEP);
            first.tick(STEP);
        }
        first.keep();
        SaveStore store = new SaveStore(folder.resolve("saves"));
        store.save("progress", saved[0]);
        Path file = folder.resolve("saves/progress.json");
        JsonElement json = JsonParser.parseString(Files.readString(file));
        assertTrue(json.getAsJsonObject().get("moment").isJsonObject());
        int[] half = new int[1];
        List<JsonElement> all = new ArrayList<>();
        // Each thing that it says of itself, and then anything of how the level was.
        for (String name : json.getAsJsonObject().keySet()) {
            for (int which = 0; which < ODDS; which += which < 4 ? 1 : 3) {
                JsonObject other = json.deepCopy().getAsJsonObject();
                other.add(name, odd(random, which));
                all.add(other);
            }
        }
        for (int i = 0; i < 200; i++) all.add(change(random, json));
        for (int i = 0; i < all.size(); i++) {
            Files.writeString(file, GSON.toJson(all.get(i)));
            attempt("save " + i, () -> {
                Progress read = store.load("progress", Progress.class);
                if (read == null) return;
                if (read.moment != null) half[0]++;
                Progress ready = read.begun().checked();
                Progress[] again = new Progress[1];
                CrystalDepthsGame game = new CrystalDepthsGame(Level.serializer().read(text), "file", ready, p -> again[0] = p);
                game.join(1, "Ana");
                game.join(2, "Leo");
                for (int tick = 0; tick < 15; tick++) {
                    game.input(1, new InputCommand(tick + 1, 1, 0, 0, 0), STEP);
                    game.tick(STEP);
                    for (EntityState one : game.entities()) assertTrue(Float.isFinite(one.x() + one.y() + one.z() + one.yaw() + one.health()), one.toString());
                    for (Map.Entry<String, Float> one : game.stats(1).entrySet()) assertTrue(Float.isFinite(one.getValue()), one.toString());
                }
                List<GameEvent> events = game.drainEvents();
                assertTrue(events.size() < 5000);
                game.keep();
                store.save("progress", again[0]);
                assertTrue(Files.size(file) < 5_000_000, "" + Files.size(file));
            });
        }
        assertTrue(half[0] > 100, half[0] + " went on half way");
        // One inside another is no way to fill the memory.
        Files.writeString(file, "{\"entered\":".repeat(20_000) + "{}" + "}".repeat(20_000));
        attempt("a deep save", () -> assertNull(store.load("progress", Progress.class)));
        Files.writeString(file, "{\"moment\":" + "[".repeat(20_000) + "]".repeat(20_000) + "}");
        attempt("a deep moment", () -> store.load("progress", Progress.class));
        nothingFell();
    }

    /** All the files that the engine leaves for the next time. The menu opens with any of them, and so does the match that was left. */
    @Test
    void theMenuOpensWithAnySave() throws Exception {
        Random random = new Random(6 + SEED);
        Path project = folder.resolve("project/scenes");
        Files.createDirectories(project);
        Files.writeString(project.resolve("dungeon.scene.json"), Level.serializer().write(Level.blank(1)));
        try (DepthsApp app = new DepthsApp(DepthsAssets.open(), AudioOutput.SILENT, folder, "One", "en", () -> { })) {
            app.action("new");
            for (int i = 0; i < 90; i++) app.frame(STEP, 1280, 720);
            app.autoplay();
            for (int i = 0; i < 900; i++) app.frame(STEP, 1280, 720);
            app.action("leave");
            app.action("levels");
            app.action("level play");
            for (int i = 0; i < 90; i++) app.frame(STEP, 1280, 720);
            app.action("leave");
            app.action("ray quality");
        }
        Map<Path, String> good = new LinkedHashMap<>();
        try (Stream<Path> files = Files.list(folder.resolve("saves"))) {
            for (Path file : files.toList()) good.put(file, Files.readString(file));
        }
        assertTrue(good.size() >= 4);
        List<Path> names = List.copyOf(good.keySet());
        for (int i = 0; i < 40; i++) {
            for (Map.Entry<Path, String> one : good.entrySet()) Files.writeString(one.getKey(), one.getValue());
            Path file = names.get(random.nextInt(names.size()));
            Files.writeString(file, i % 5 == 0 ? new String(change(random, good.get(file).getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8) : GSON.toJson(change(random, JsonParser.parseString(good.get(file)))));
            attempt(file.getFileName() + " " + i, () -> {
                try (DepthsApp app = new DepthsApp(DepthsAssets.open(), AudioOutput.SILENT, folder, "One", "en", () -> { })) {
                    for (String window : List.of("statistics", "advancements", "collection", "controls", "sounds", "accessibility")) {
                        app.action(window);
                        app.frame(STEP, 1280, 720);
                        app.back();
                    }
                    app.action("levels");
                    app.frame(STEP, 1280, 720);
                    app.action("levels back");
                    app.action("continue");
                    for (int frame = 0; frame < 5; frame++) app.frame(STEP, 1280, 720);
                    assertNotNull(app.session(), "the match does not begin");
                }
            });
        }
        nothingFell();
    }
}
