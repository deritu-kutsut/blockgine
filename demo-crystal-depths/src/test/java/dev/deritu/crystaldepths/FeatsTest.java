package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.minecraft.MobFiles;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.Scene;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The advancements and the statistics: what counts, what does not, and what their files stand. */
class FeatsTest {
    private static final float STEP = 1 / 30f;

    @TempDir
    Path folder;
    private final List<String> sounds = new ArrayList<>();

    private SaveStore saves() {
        return new SaveStore(folder, Runnable::run);
    }

    private Deeds deeds() {
        return new Deeds(saves(), new FeatToast(new Language(), sounds::add));
    }

    private static Feat feat(String id) {
        return Feat.ALL.stream().filter(feat -> feat.id().equals(id)).findFirst().orElseThrow();
    }

    /** One match as a client sees it, with the real server under it or with what the test says. */
    private static final class Match {
        final Deeds deeds;
        final Map<Integer, EntityState> entities = new HashMap<>();
        final Map<String, Float> stats = new HashMap<>();
        final ClientBag bag = new ClientBag(() -> stats);

        Match(Deeds deeds, Scene level, boolean own, boolean keeps) {
            this.deeds = deeds;
            deeds.begin(level, own, false, keeps);
            put(1, Look.HERO + "0.0.0.0.0.0", 0);
            stats.putAll(Map.of("boss", -1f, "depths", own ? 0f : 1f));
        }

        void put(int id, String type, float x) {
            entities.put(id, new EntityState(id, type, x, 0, 0, 0, 0, "idle", 0, 1));
        }

        void event(String name, int entity, float amount) {
            deeds.event(new GameEvent(name, entity, 0, 0, 0, amount), 1, entities, stats);
        }

        void rest(float seconds) {
            for (float at = 0; at < seconds; at += 0.1f) deeds.update(1, entities, stats, bag, 0.1f);
        }
    }

    @Test
    void theTreesAreWhole() {
        Set<String> known = new HashSet<>(), titles = new HashSet<>();
        for (Feat feat : Feat.ALL) {
            assertTrue(known.add(feat.id()) && titles.add(feat.title()), feat.id());
            assertNotNull(Goods.of(feat.item()), feat.item());
            assertTrue(feat.needs() > 0);
            // The one before it is already there, so that no tree has a circle.
            assertTrue(feat.after().isEmpty() ? Feat.PAGES.stream().anyMatch(page -> page.root().equals(feat.id())) : known.contains(feat.after()), feat.id());
        }
        assertTrue(Feat.ALL.size() >= 30 && Goods.all().size() > 1000);
        // Nobody has any of them before playing.
        Records nothing = new Records(saves());
        for (Feat feat : Feat.ALL) assertTrue(feat.reached(nothing) < feat.needs(), feat.id());
        FeatWindow window = new FeatWindow(new FeatBook(saves()), nothing, new Language(), () -> {});
        window.open(false);
        assertEquals(Feat.ALL.size(), window.pages().values().stream().mapToInt(Integer::intValue).sum());
    }

    @Test
    void whatThePlayerDoesCounts() {
        Deeds deeds = deeds();
        Match match = new Match(deeds, Level.build(), false, true);
        match.stats.put("dealt", 50f);
        match.rest(1.5f);
        assertTrue(deeds.book.has(feat("down")) && !deeds.book.has(feat("swing")));
        assertEquals(0, deeds.records.get(Tally.DEALT), "what was there when it came");
        // Three at once, one of them far away, and one that is of somebody else.
        for (int i = 0; i < 4; i++) match.put(10 + i, "minion", i == 0 ? 12 : 2);
        for (int i = 0; i < 4; i++) match.event("death", 10 + i, i == 3 ? 2 : 1);
        match.stats.put("dealt", 90f);
        match.event("hurt", 1, 7.5f);
        match.event("hurt", 2, 100);
        match.event("pick", 1, Goods.of("apple").number);
        match.event("pick", 2, Goods.of("bread").number);
        match.rest(1.5f);
        assertEquals(3, deeds.records.get(Tally.KILLS));
        assertEquals(Map.of("zombie", 3.0), deeds.records.enemies());
        assertEquals(40, deeds.records.get(Tally.DEALT));
        assertEquals(7.5, deeds.records.get(Tally.TAKEN));
        assertEquals(Set.of("apple"), deeds.records.items().keySet());
        for (String id : List.of("swing", "crowd", "far", "bag")) assertTrue(deeds.book.has(feat(id)), id);
        assertFalse(deeds.book.has(feat("hundred")));
        // The depth, which is won once however long it stays won.
        match.stats.putAll(Map.of("won", 1f, "time", 100f, "depth", 2f, "falls", 0f));
        match.rest(3);
        assertEquals(1, deeds.records.get(Tally.CLEARED));
        assertEquals(3, deeds.records.deepest());
        assertEquals(100, deeds.records.depths().get(2).best);
        for (String id : List.of("first", "third", "clean", "fast")) assertTrue(deeds.book.has(feat(id)), id);
        assertFalse(deeds.book.has(feat("shared")) || deeds.book.has(feat("daily")));
        deeds.end();
        // Another day.
        Deeds later = deeds();
        assertEquals(3, later.records.get(Tally.KILLS));
        assertEquals(100, later.records.depths().get(2).best);
        assertTrue(later.book.has(feat("fast")));
        assertEquals(deeds.records.get(Tally.SECONDS), later.records.get(Tally.SECONDS));
    }

    /** The place of a kind in a {@link Look} is among those of its match. Only the depths count them, and those never have others. */
    @Test
    void theKindsOfAGameAreNotCountedAsThoseOfTheDepths() {
        for (int depth = 0; depth < 12; depth++) assertSame(HeroKind.ALL, HeroKind.of(depth == 0 ? Level.build() : Dungeons.make(depth, depth), true));
        Scene level = Level.blank(1);
        for (int i : new int[] {4, 2}) level.create("kind").add(Level.serializer().copy(HeroKind.ALL.get(i)));
        CrystalDepthsGame game = new CrystalDepthsGame(level, new Progress(), p -> {});
        game.join(1, "Ana");
        assertEquals(0, game.stats(1).get("depths"));
        Match match = new Match(deeds(), level, true, true);
        match.put(1, Look.HERO + "0.0.0.0.0.0.0.1", 0);
        match.put(9, "minion", 1);
        match.rest(1);
        match.deeds.event(new GameEvent("death", 9, 0, 0, 0, 1), 1, match.entities, match.stats);
        match.deeds.event(new GameEvent("fallen", 1, 0, 0, 0, 0), 1, match.entities, match.stats);
        match.stats.put("won", 1f);
        match.rest(1);
        assertEquals(1, match.deeds.records.get(Tally.KILLS));
        for (HeroKind kind : HeroKind.ALL) assertNull(match.deeds.records.of(kind), kind.name);
    }

    @Test
    void aDepthIsNotClearedAsAHeroThatWasNotChosen() {
        for (boolean chose : List.of(false, true)) {
            Match match = new Match(new Deeds(new SaveStore(folder.resolve("" + chose), Runnable::run), new FeatToast(new Language(), sounds::add)), Level.build(), false, true);
            if (!chose) match.stats.put("choose", 5f);
            match.rest(1);
            match.stats.put("won", 1f);
            match.rest(1);
            assertEquals(chose ? 1 : 0, match.deeds.records.heroKinds());
        }
    }

    @Test
    void aBossHasToFallWithoutHurtingAnybody() {
        for (boolean hurt : List.of(true, false)) {
            Deeds deeds = new Deeds(new SaveStore(folder.resolve("" + hurt), Runnable::run), new FeatToast(new Language(), sounds::add));
            Match match = new Match(deeds, Level.build(), false, true);
            match.put(9, "golem", 2);
            match.rest(1);
            // Before it wakes up it does not count.
            match.event("hurt", 1, 5);
            match.stats.put("boss", 1f);
            match.rest(1);
            if (hurt) match.event("hurt", 1, 5);
            match.stats.put("boss", 0.2f);
            match.rest(1);
            match.event("death", 9, 1);
            match.stats.put("boss", -1f);
            match.rest(2);
            assertTrue(deeds.book.has(feat("boss")));
            assertEquals(!hurt, deeds.book.has(feat("untouched")));
        }
    }

    @Test
    void whatIsTriedInTheEditorDoesNotCount() {
        Deeds deeds = deeds();
        Scene level = Level.blank(1);
        Advancement made = level.create("one").add(new Advancement());
        made.title = "Mine";
        Match match = new Match(deeds, level, true, false);
        deeds.book.begin("game:a", "A", "one", level, false);
        match.put(10, "minion", 2);
        match.event("death", 10, 1);
        match.event("sell", 1, 30);
        match.stats.put("won", 1f);
        match.event(Advancement.EVENT, made.entity().id(), 0);
        match.rest(3);
        // It is told, to see how it looks, and forgotten.
        assertEquals("Mine", deeds.toasts.title());
        deeds.end();
        for (Tally tally : Tally.values()) assertEquals(0, deeds.records.get(tally));
        assertEquals(0, deeds.book.count());
        assertTrue(new FeatBook(saves()).games().isEmpty());
    }

    @Test
    void levelsOfOnesOwnDoNotOpenTheDepths() {
        Deeds deeds = deeds();
        Match match = new Match(deeds, Level.blank(1), true, true);
        match.stats.putAll(Map.of("won", 0f, "time", 5f));
        match.rest(2);
        match.stats.put("won", 1f);
        match.rest(2);
        assertTrue(deeds.book.has(feat("own")));
        for (String id : List.of("down", "first", "clean", "fast")) assertFalse(deeds.book.has(feat(id)), id);
        assertTrue(deeds.records.depths().isEmpty());
    }

    private static Advancement made(Scene level, String title, String after) {
        Advancement one = level.create("advancement").add(new Advancement());
        one.title = title;
        one.after = after;
        one.on = "never";
        return one;
    }

    @Test
    void everyGameKeepsItsOwn() {
        Scene first = Level.blank(1), second = Level.blank(1), other = Level.blank(1);
        Advancement a = made(first, "A", "B"), b = made(first, "B", "A");
        made(second, "C", "A");
        made(other, "A", "");
        // Whatever a level says, it fits on the screen.
        Advancement large = made(other, "x".repeat(500) + "\u00a7k", "");
        large.item = "no such item";
        large.frame = "golden";
        made(other, "  ", "");
        FeatBook book = new FeatBook(saves());
        book.begin("game:one", "One", "first", first, true);
        assertNotNull(book.earn(a));
        assertNull(book.earn(a), "only once");
        assertNull(book.earn((Advancement) null));
        book.begin("game:one", "One", "second", second, true);
        book.begin("game:two", "Two", "first", other, true);

        book = new FeatBook(saves());
        assertEquals(List.of("Two", "One"), book.games().stream().map(game -> game.name).toList());
        FeatBook.Game one = book.games().get(1), two = book.games().getFirst();
        assertEquals(List.of("A", "B", "C"), one.made.stream().map(made -> made.title).toList());
        assertTrue(one.made("A").earned && !one.made("B").earned && !two.made("A").earned);
        assertEquals(2, two.made.size());
        assertEquals(60, two.made.get(1).title.length());
        assertEquals("task", two.made.get(1).frame);
        assertNotNull(Goods.of(two.made.get(1).item));
        // What the level has no longer goes away, but nobody loses what they have.
        a.entity().remove();
        b.entity().remove();
        made(first, "D", "");
        book.begin("game:one", "One", "first", first, true);
        assertEquals(Set.of("A", "C", "D"), new HashSet<>(book.games().getFirst().made.stream().map(made -> made.title).toList()));
        // Two that wait for each other are on the tree too.
        made(first, "E", "F");
        made(first, "F", "E");
        book.begin("game:one", "One", "first", first, true);
        FeatWindow window = new FeatWindow(book, new Records(saves()), new Language(), () -> {});
        window.open(true);
        assertEquals(6, window.pages().get("One"));
    }

    @Test
    void damagedFilesDoNotHurt() throws IOException {
        Deeds deeds = deeds();
        Match match = new Match(deeds, Level.build(), false, true);
        match.put(10, "minion", 2);
        match.event("death", 10, 1);
        match.rest(2);
        deeds.end();
        List<Path> files;
        try (var all = Files.walk(folder)) {
            files = all.filter(Files::isRegularFile).toList();
        }
        assertEquals(2, files.size());
        Path counts = files.stream().filter(file -> file.toString().contains("statistics")).findFirst().orElseThrow(), book = files.stream().filter(file -> file.toString().contains("advancements")).findFirst().orElseThrow();
        for (String text : List.of("", "{", "[]", "null", "{\"counts\":5,\"earned\":{}}")) {
            Files.writeString(counts, text);
            Files.writeString(book, text);
            Deeds read = deeds();
            assertEquals(0, read.records.get(Tally.KILLS));
            assertEquals(0, read.book.count());
        }
        Files.writeString(counts, """
                {"counts":{"KILLS":-5,"TAKEN":1e300,"DEALT":null,"NOTHING":3,"FOUND":2.5},"enemies":{"zombie":3,"dragon of paper":9,"other":-1},
                "items":{"apple":2,"no_such":4,"bread":null},"depths":{"0":{"cleared":-4,"best":-7},"2":null,"x":{"cleared":1},"99":{"cleared":1,"best":50}},
                "themes":["none",null],"effects":["speed","nothing"]}""");
        Files.writeString(book, """
                {"earned":["first","none",null],"games":{"a":null,"b":{"name":null,"made":[null,{"title":null},{"title":"Good","item":null,"frame":null,"earned":true}]},"c":{"name":"C"}}}""");
        Deeds read = deeds();
        assertEquals(0, read.records.get(Tally.KILLS));
        assertEquals(1e15, read.records.get(Tally.TAKEN));
        assertEquals(Map.of("zombie", 3.0), read.records.enemies());
        assertEquals(Set.of("apple"), read.records.items().keySet());
        assertEquals(0, read.records.depths().get(0).cleared);
        assertEquals(0, read.records.themes());
        assertEquals(1, read.book.count());
        assertEquals(1, read.book.games().size());
        FeatWindow window = new FeatWindow(read.book, read.records, new Language(), () -> {});
        window.open(false);
        RecordWindow records = new RecordWindow(read.records, new ItemTexts(new Language()), new Language(), () -> {});
        records.open();
        assertTrue(records.rows().size() > 15);
    }

    /** The real server: who gets each enemy, what was done to it, and what a script gives. */
    @Test
    void theServerSaysWhoDidIt() {
        Scene level = Level.blank(1);
        level.create("goal").add(new Goal()).win = "never";
        var at = Rooms.of(level).entrance(0);
        Foe foe = level.create("cow").add(new Foe());
        foe.entity().add(new ModelRenderer()).model = MobFiles.model("cow");
        foe.speed = foe.damage = 0;
        foe.health = 30;
        foe.signal = "first";
        foe.entity().transform.position.set(at.x + 1.3f, at.y, at.z);
        Advancement one = made(level, "First blood", ""), two = made(level, "From a script", "First blood");
        one.on = "first, other";
        level.create("script").add(new Script()).text = """
                on signal "first"
                  wait 0.5 seconds
                  send "scripted"
                end
                """;
        two.on = "scripted";
        CrystalDepthsGame game = new CrystalDepthsGame(Level.serializer().read(Level.serializer().write(level)), new Progress(), p -> {});
        game.join(1, "Ana");
        Deeds deeds = deeds();
        deeds.begin(level, true, false, true);
        deeds.book.begin("game:one", "One", "first", level, true);
        Map<String, Float> stats = new HashMap<>();
        ClientBag bag = new ClientBag(() -> stats);
        for (int i = 0; i < 300; i++) {
            game.input(1, new InputCommand(i + 1, 0, 0, (float) Math.PI / 2, i < 200 ? CrystalDepthsGame.ATTACK : 0), STEP);
            game.tick(STEP);
            Map<Integer, EntityState> entities = new HashMap<>();
            game.entities().forEach(e -> entities.put(e.id(), e));
            stats.putAll(game.stats(1));
            for (GameEvent event : game.drainEvents()) deeds.event(event, 1, entities, stats);
            deeds.update(1, entities, stats, bag, STEP);
            deeds.toasts.update(STEP);
        }
        assertEquals(Map.of("cow", 1.0), deeds.records.enemies());
        assertEquals(30, deeds.records.get(Tally.DEALT), 0.01, "not more than it had");
        FeatBook.Game mine = deeds.book.games().getFirst();
        assertTrue(mine.made("First blood").earned);
        assertTrue(mine.made("From a script").earned);
        assertFalse(deeds.book.has(feat("down")));
        assertTrue(sounds.contains("toast in"));
    }

    /** From the buttons and the key to what is on the disk, in the whole game. */
    @Test
    void theGameCountsAndShowsThem() throws IOException {
        try (DepthsApp app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> sounds.add(name), folder, "Ana", "en_us", () -> {})) {
            app.action("advancements");
            assertTrue(app.items.isOpen());
            app.key("key.right", false);
            assertEquals("The Way Down", app.items.feats().chosen());
            app.back();
            assertFalse(app.items.isOpen());
            app.action("statistics");
            assertEquals(List.of("0:00"), app.items.records().rows().get("Time played"));
            app.back();
            app.action("new");
            for (int i = 0; i < 100; i++) app.frame(0.05f, 1280, 720);
            assertTrue(sounds.contains("toast in"));
            app.action("hero take");
            app.key("key.l", false);
            assertTrue(app.items.isOpen());
            app.key("key.l", false);
            assertFalse(app.items.isOpen());
            app.back();
            app.action("statistics");
            assertTrue(app.items.isOpen());
            assertNotEquals(List.of("0:00"), app.items.records().rows().get("Time played"));
            app.items.close();
            app.action("leave");
        }
        try (DepthsApp app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder, "Ana", "en_us", () -> {})) {
            assertTrue(app.items.deeds.book.has(feat("down")));
            assertEquals(1, app.items.deeds.records.get(Tally.MATCHES));
        }
    }

    @Test
    void theKeysGoThroughBothWindows() {
        Records records = new Records(saves());
        FeatWindow window = new FeatWindow(new FeatBook(saves()), records, new Language(), () -> {});
        window.board.sounds = sound -> {};
        window.open(false);
        window.key("key.right");
        assertEquals("The Way Down", window.chosen());
        window.key("key.right");
        assertEquals("The First Crystal", window.chosen());
        window.key("key.left");
        assertEquals("The Way Down", window.chosen());
        // Every one of the page can be reached.
        Set<String> seen = new HashSet<>();
        java.util.Random random = new java.util.Random(4);
        for (String key : List.of("key.right", "key.down", "key.left", "key.up")) {
            window.open(false);
            window.key(key);
            for (int i = 0; i < 400; i++) {
                window.key(List.of("key.right", "key.down", "key.left", "key.up").get(random.nextInt(4)));
                seen.add(window.chosen());
            }
        }
        assertEquals(window.pages().get("The depths"), seen.size(), seen.toString());
        window.key("key.tab");
        window.key("key.right");
        assertEquals("One Less", window.chosen());
        RecordWindow rows = new RecordWindow(records, new ItemTexts(new Language()), new Language(), () -> {});
        rows.board.sounds = sound -> {};
        rows.open();
        assertTrue(rows.rows().containsKey("Deaths"));
        rows.key("key.tab");
        assertFalse(rows.rows().containsKey("Deaths"));
        rows.key("key.left");
        assertTrue(rows.rows().containsKey("Deaths"));
    }
}
