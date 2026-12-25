package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.editor.EditorHost.Problem;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.net.AssetCache;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.LocalConnection;
import dev.deritu.blockgine.net.PlayerKey;
import dev.deritu.blockgine.net.TcpConnection;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.net.InetAddress;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The depths that nobody made. */
class DungeonsTest {
    private static final int SEEDS = Integer.getInteger("blockgine.seeds", 24);
    private static final float STEP = 1 / 30f;

    private static String file(long seed, int depth) {
        return Level.serializer().write(Dungeons.make(seed, depth));
    }

    @Test
    void theSameSeedGivesTheSameDungeon() {
        for (int depth = 1; depth < 10; depth++) {
            assertEquals(file(42, depth), file(42, depth));
            assertNotEquals(file(42, depth), file(43, depth));
        }
        Scene read = Level.serializer().read(file(7, 3));
        assertEquals(file(7, 3), Level.serializer().write(read), "nothing is lost in the file");
    }

    @Test
    void everyThemeComesOnceBeforeAnyComesAgain() {
        for (long seed = 0; seed < 50; seed++) {
            for (int lap = 0; lap < 3; lap++) {
                Set<Theme> seen = EnumSet.noneOf(Theme.class);
                for (int i = 1; i <= Theme.values().length; i++) seen.add(Theme.of(seed, lap * Theme.values().length + i));
                assertEquals(Theme.values().length, seen.size());
            }
        }
    }

    @Test
    void itIsMadeAtOnce() {
        for (int i = 0; i < 5; i++) file(i, 20);
        long worst = 0, all = 0;
        int most = 0;
        for (int i = 0; i < 30; i++) {
            long begin = System.nanoTime();
            most = Math.max(most, file(1000 + i, 1 + i).length());
            long took = System.nanoTime() - begin;
            all += took;
            worst = Math.max(worst, took);
        }
        System.out.printf("A dungeon: %.0f ms, at worst %.0f ms and %d KB%n", all / 30e6, worst / 1e6, most / 1024);
        assertTrue(worst < 1_500_000_000L, "half a second in a normal computer, and this one may be busy: " + worst / 1e6);
    }

    @Test
    void everyOneCanBeFinished() {
        Map<String, Integer> times = new ConcurrentHashMap<>();
        IntStream.range(0, SEEDS).parallel().forEach(i -> {
            int depth = 1 + i % 12;
            long seed = i * 7919L - 5;
            Scene scene = Level.serializer().read(file(seed, depth));
            // As the editor gives them.
            for (BlockGrid grid : scene.all(BlockGrid.class)) grid.swimAndClimb = false;
            for (Problem problem : problems(scene)) {
                // The models are only in Minecraft: see DungeonPicturesTest.
                if (problem.text().contains("animation") || problem.text().startsWith("The level is too large")) continue;
                if (times.merge(problem.text(), 1, Integer::sum) <= 3) {
                    System.out.println("  seed " + seed + " depth " + depth + " " + Theme.of(seed, depth) + ": " + problem.text() + " " + problem.values() + " " + where(problem.entity()));
                }
            }
        });
        assertEquals(Map.of(), times);
    }

    private static List<Problem> problems(Scene scene) {
        List<String> game = new ArrayList<>(List.of("start"));
        for (int room = 0; room < Rooms.MAX_FREE; room++) game.add(CrystalDepthsGame.clearedSignal(room));
        List<Problem> all = new ArrayList<>(LevelCheck.of(scene, Level.serializer(), game, model -> true, model -> List.of(), sound -> true));
        // The check of the editor gives up on levels as large as these, and only says so.
        all.addAll(WayCheck.all(scene, Rooms.of(scene)));
        return all;
    }

    /** In two of these there was no room for them. */
    @Test
    void thereIsSomebodyInEveryAmbush() {
        for (long[] one : new long[][] {{1179926, 6}, {1496686, 10}, {3, 4}, {4, 5}}) {
            Scene scene = Dungeons.make(one[0], (int) one[1]);
            for (Trigger trigger : scene.all(Trigger.class)) {
                if (trigger.signal.startsWith("ambush")) assertTrue(scene.all(Foe.class).stream().anyMatch(foe -> foe.on.equals(trigger.signal)), trigger.signal);
            }
        }
    }

    /** Or the test above would say nothing. */
    @Test
    void theCheckFindsWhatCannotBeReached() {
        int found = 0;
        for (long seed = 0; seed < 8; seed++) {
            Scene scene = Dungeons.make(seed, 3);
            Pickup key = scene.all(Pickup.class).stream().filter(pickup -> pickup.item.equals("trial_key")).findFirst().orElseThrow();
            // Where nobody gets.
            key.entity().transform.position.x += 400;
            if (problems(scene).stream().anyMatch(problem -> !problem.text().contains("animation"))) found++;
        }
        assertEquals(8, found);
    }

    private static String where(Entity entity) {
        return entity == null ? "" : entity.name + " " + entity.transform.position;
    }

    @Test
    void aVictoryLeadsToTheNextDepthOfTheSameSeed() {
        Progress progress = new Progress();
        progress.won = true;
        progress.coins = 70;
        progress.seed = 5L;
        Progress next = Dungeons.ready(progress);
        assertEquals(1, next.depth);
        assertEquals(1, next.deepest);
        assertEquals(70, next.coins);
        assertFalse(next.won);
        assertEquals(1, Dungeons.ready(next).depth, "only once");
        AssetDatabase match = Dungeons.open(DepthsAssets.open(), next);
        assertEquals(Dungeons.make(5, 1).entities().size(), DepthsAssets.level(match).entities().size());
        AssetDatabase game = DepthsAssets.open();
        assertSame(game, Dungeons.open(game, Dungeons.ready(null)), "the first one is the one that somebody made");
    }

    @Test
    void aSaveFromBeforeThereWereAnyBeginsItsDepthAgain() {
        Progress old = new Progress();
        old.depth = 3;
        old.room = 2;
        old.coins = 9;
        Progress ready = Dungeons.ready(old);
        assertEquals(3, ready.depth);
        assertEquals(0, ready.room);
        assertEquals(9, ready.coins);
        assertNotNull(ready.seed);
        old.depth = 0;
        assertEquals(2, Dungeons.ready(old).room, "the first dungeon is the same as always");
    }

    @Test
    void seedsAreNumbersOrAnyText() {
        assertEquals(-12, Dungeons.seed(" -12 "));
        assertEquals(Dungeons.seed("crystal"), Dungeons.seed("crystal"));
        assertNotEquals(Dungeons.seed(""), Dungeons.seed(""));
        assertTrue(Dungeons.today() > 20_260_000 && Dungeons.today() < 30_000_000);
    }

    @Test
    void theMiddleOfADungeonIsSaved() {
        Progress progress = Dungeons.ready(usual(2));
        progress.seed = 100L;
        Progress[] saved = {null};
        AssetDatabase match = Dungeons.open(DepthsAssets.open(), progress);
        CrystalDepthsGame game = CrystalDepthsGame.open(match, progress, p -> saved[0] = p);
        LocalConnection[] pair = LocalConnection.pair();
        GameServer server = new GameServer(game, 30, match, List.of());
        server.accept(pair[0]);
        GameClient client = new GameClient(pair[1], CrystalDepthsGame.VERSION, "Bot", "", new HeroPredictor(() -> DepthsAssets.level(match)), null);
        DepthsBot bot = new DepthsBot(client, () -> DepthsAssets.level(match));
        for (int tick = 0; tick < 40 * 30; tick++) {
            server.tick();
            client.poll();
            client.advance(STEP);
            bot.tick();
        }
        game.keep();
        assertNotNull(saved[0].moment);
        assertTrue(Long.bitCount(saved[0].visited) > 1);
        Progress again = Dungeons.ready(saved[0]);
        CrystalDepthsGame other = CrystalDepthsGame.open(Dungeons.open(DepthsAssets.open(), again), again, p -> { });
        other.join(1, "Bot");
        assertEquals(game.stats(1).get("time"), other.stats(1).get("time"), 0.1f);
        assertEquals(alive(game), alive(other));
        assertEquals(game.entities().getFirst().x(), other.entities().getFirst().x(), 0.1f);
    }

    @Test
    void theGuestsGetTheDungeonFromTheHost(@TempDir Path folder) throws Exception {
        Progress progress = usual(4);
        progress.seed = 77L;
        try (DepthsSession host = DepthsSession.host(Dungeons.open(DepthsAssets.open(), progress), "Ana", progress, p -> { }, InetAddress.getLoopbackAddress(), 0);
                DepthsSession guest = DepthsSession.join(DepthsAssets.open(), TcpConnection.connect(host.invitation(), PlayerKey.random(), 2000), "Leo", "", new AssetCache(folder))) {
            long limit = System.currentTimeMillis() + 20_000;
            while (guest.client().phase() != GameClient.Phase.PLAYING && System.currentTimeMillis() < limit) {
                host.update(0.034f, () -> { });
                guest.update(0.034f, () -> { });
                Thread.sleep(2);
            }
            assertEquals(GameClient.Phase.PLAYING, guest.client().phase());
            assertEquals(file(77, 4), Level.serializer().write(guest.level()));
        }
    }

    @Test
    void aNewGameTakesTheSeedThatThePlayerWrites(@TempDir Path folder) {
        try (DepthsApp app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> { }, folder, "Ana", "en_us", () -> { })) {
            assertNull(app.seedBox());
            app.action("new game");
            app.frame(0.05f, 1280, 720);
            assertNotNull(app.seedBox());
            app.seed("crystal");
            app.action("new");
            for (int i = 0; i < 100 && app.session() == null; i++) app.frame(0.05f, 1280, 720);
            assertNotNull(app.session());
            // It saves by itself every ten seconds.
            for (int i = 0; i < 240; i++) app.frame(0.05f, 1280, 720);
            app.action("leave");
        }
        assertEquals(Dungeons.seed("crystal"), new SaveStore(folder.resolve("saves")).load("progress", Progress.class).seed);
    }

    /** The names of the objects are those of the files, such as elder_guardian. */
    @Test
    void theBossIsCalledAsInMinecraft(@TempDir Path folder) {
        int last = Rooms.of(Dungeons.make(1, 3)).last();
        Progress progress = usual(3);
        progress.seed = 1L;
        progress.room = last;
        progress.visited = (1L << last + 1) - 1;
        progress.cleared = (1L << last) - 1;
        new SaveStore(folder.resolve("saves")).save("progress", progress);
        try (DepthsApp app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> { }, folder, "Ana", "en_us", () -> { })) {
            app.action("continue");
            for (int i = 0; i < 200 && (app.session() == null || app.session().client().stats().getOrDefault("bossId", 0f) == 0); i++) app.frame(0.05f, 1280, 720);
            assertEquals("Elder guardian", app.bossName());
        }
    }

    @Test
    void theEditorMakesOneOfEachKind(@TempDir Path folder) {
        DepthsEditor editor = new DepthsEditor(folder, null, new Language(), open -> { }, level -> { }, () -> { });
        assertEquals(Theme.values().length, editor.kinds().size());
        for (int i = 0; i < editor.kinds().size(); i++) {
            String level = editor.generate(editor.kinds().get(i), "mine");
            assertEquals(level, editor.generate(editor.kinds().get(i), "mine"));
            assertTrue(Level.serializer().read(level).all(BlockGrid.class).stream().noneMatch(grid -> grid.swimAndClimb == null));
            assertEquals(Theme.values()[i].id, Level.serializer().read(level).all(Scenery.class).getFirst().theme);
        }
    }

    private static long alive(CrystalDepthsGame game) {
        return game.entities().stream().filter(e -> e.type().startsWith(Foe.TYPE) && e.health() > 0).count();
    }

    /** A bot that plays a depth with what somebody would have by then. Returns the seconds, or less than 0 when it did not win. */
    private static float play(long seed, int depth, int players, int limit) {
        Progress progress = usual(depth);
        progress.seed = seed;
        AssetDatabase match = Dungeons.open(DepthsAssets.open(), progress);
        CrystalDepthsGame game = new CrystalDepthsGame(DepthsAssets.level(match), progress, p -> {});
        long[] now = {0};
        GameServer server = new GameServer(game, 30, match, List.of());
        List<GameClient> clients = new ArrayList<>();
        List<DepthsBot> bots = new ArrayList<>();
        for (int i = 0; i < players; i++) {
            LocalConnection[] pair = LocalConnection.pair(() -> now[0], 0, 0);
            server.accept(pair[0]);
            GameClient client = new GameClient(pair[1], CrystalDepthsGame.VERSION, "Bot " + i, "", new HeroPredictor(() -> DepthsAssets.level(match)), null);
            clients.add(client);
            bots.add(new DepthsBot(client, () -> DepthsAssets.level(match)));
        }
        GameClient first = clients.getFirst();
        Map<String, String> names = new TreeMap<>();
        for (Foe foe : DepthsAssets.level(match).all(Foe.class)) names.put(Foe.TYPE + foe.entity().id(), foe.entity().name);
        for (int tick = 0; tick < limit * 30; tick++) {
            if (first.stats().getOrDefault("won", 0f) > 0) {
                falls = (int) (float) first.stats().getOrDefault("falls", 0f);
                deals += first.stats().getOrDefault("deals", 0f);
                enchanted += first.stats().getOrDefault("enchanted", 0f);
                return tick * STEP;
            }
            if (Boolean.getBoolean("blockgine.trace") && tick % 150 == 0) {
                var me = first.entities().get(first.player());
                if (me != null) System.out.printf("%4.0f s at %.1f %.1f %.1f health %.0f room %.0f enemies %.0f falls %.0f: %s%n", tick * STEP, me.x(), me.y(), me.z(), first.stats().getOrDefault("health", 0f), first.stats().getOrDefault("room", 0f), first.stats().getOrDefault("enemies", 0f), first.stats().getOrDefault("falls", 0f),
                        first.entities().values().stream().filter(e -> e.type().equals("crystal") || e.type().equals("altar") || e.type().startsWith(Foe.TYPE) && Math.hypot(e.x() - me.x(), e.z() - me.z()) < 14).map(e -> String.format("%s(%.1f %.1f %.1f %s %.2f)", names.getOrDefault(e.type(), e.type()), e.x(), e.y(), e.z(), e.animation(), e.health())).toList());
            }
            now[0] += 33;
            server.tick();
            for (int i = 0; i < clients.size(); i++) {
                clients.get(i).poll();
                clients.get(i).advance(STEP);
                bots.get(i).tick();
            }
        }
        falls = (int) (float) first.stats().getOrDefault("falls", 0f);
        System.out.println("  not won: seed " + seed + " depth " + depth + " " + Theme.of(seed, depth) + " " + first.stats() + " " + first.entities().get(first.player()));
        return -1;
    }

    private static int falls;
    /** Of all the games of a depth. */
    private static float deals, enchanted;

    /** Upgrades and gear bought and found on the way. */
    private static Progress usual(int depth) {
        Progress progress = new Progress();
        progress.depth = depth;
        progress.potions = 4;
        progress.might = Math.min(Progress.MAX_LEVEL, (depth + 1) / 2);
        progress.vigor = Math.min(Progress.MAX_LEVEL, (depth + 1) / 2);
        progress.spirit = Math.min(Progress.MAX_LEVEL, depth / 3);
        String metal = depth < 3 ? "iron" : "diamond";
        progress.bag = "0;0 " + metal + "_sword 1;1 cooked_beef " + (8 + 2 * depth) + ";2 golden_apple 2;" + Orders.WORN + " " + metal + "_helmet 1;" + (Orders.WORN + 1) + " " + metal + "_chestplate 1";
        return progress;
    }

    @Test
    void theBotGetsToTheCrystal() {
        int games = Integer.getInteger("blockgine.games", 1);
        for (int depth = Integer.getInteger("blockgine.from", 1); depth <= Integer.getInteger("blockgine.to", 8); depth++) {
            int won = 0, fell = 0;
            float time = 0;
            deals = enchanted = 0;
            for (int game = 0; game < games; game++) {
                float seconds = play(100 + game * 31L, depth, 1, 600);
                fell += falls;
                if (seconds < 0) continue;
                won++;
                time += seconds;
            }
            System.out.printf("Depth %d: won %d of %d, %.0f s and %.1f falls, %.1f trades and %.1f enchantments each%n", depth, won, games, time / Math.max(1, won), fell / (float) games, deals / games, enchanted / games);
            assertTrue(won * 4 >= games * 3, "depth " + depth);
        }
    }
}
