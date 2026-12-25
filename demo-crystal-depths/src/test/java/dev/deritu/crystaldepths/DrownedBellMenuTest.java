package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.input.Pad;
import dev.deritu.blockgine.plugin.Extensions;
import dev.deritu.blockgine.project.Projects;
import dev.deritu.blockgine.ui.UiPainter;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The Drowned Bell in the menu: played, copied, translated and shared like any other game. */
class DrownedBellMenuTest {
    @TempDir
    Path folder;
    private DepthsApp app;
    private final Map<String, float[]> texts = new TreeMap<>();
    private Pad.Button held;

    @BeforeEach
    void open() {
        app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder, "Ana", "en_us", () -> {});
        app.pad(state -> {
            java.util.Arrays.fill(state.down, false);
            if (held != null) state.down[held.ordinal()] = true;
            return true;
        });
        frame();
    }

    @AfterEach
    void close() {
        app.close();
    }

    private void frame() {
        app.frame(0.034f, 1280, 720);
        texts.clear();
        app.drawInterface(new UiPainter() {
            public void rect(float x, float y, float w, float h, float radius, int color) {}

            public void ellipse(float x, float y, float w, float h, int color) {}

            public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
                texts.put(text, new float[] {x + w / 2, y + h / 2});
            }

            public void lines(List<Line> lines, float x, float y, float w, float h) {}

            public void image(String image, float x, float y, float w, float h, int tint) {}
        });
    }

    private void until(String what, BooleanSupplier done) {
        for (int i = 0; i < 1500 && !done.getAsBoolean(); i++) {
            frame();
            try {
                Thread.sleep(3);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
        assertTrue(done.getAsBoolean(), what + ": " + texts.keySet());
    }

    private void click(String text) {
        frame();
        float[] at = texts.get(text);
        assertNotNull(at, text + " in " + texts.keySet());
        app.pointer(at[0], at[1]);
        app.click(at[0], at[1]);
        frame();
    }

    private boolean shows(String text) {
        return texts.keySet().stream().anyMatch(each -> each.contains(text));
    }

    private Path included() {
        return folder.resolve("included/bell");
    }

    private static Map<String, String> read(Path folder) throws IOException {
        Map<String, String> files = new TreeMap<>();
        try (Stream<Path> found = Files.walk(folder)) {
            for (Path file : found.filter(Files::isRegularFile).toList()) files.put(folder.relativize(file).toString().replace('\\', '/'), Files.readString(file));
        }
        return files;
    }

    /**
     * What {@code -Pstory} of the self test does in Minecraft: each level from the list, to its end. The frames are as uneven as there, 16 to 40 ms, and
     * with other seeds everything happens at other moments. In both fights its blows count from the first to the last: once it stood next to the Gale for
     * half a minute, because it had given up on it from the floor below.
     */
    @ParameterizedTest
    @CsvSource({"1, 1", "2, 1", "3, 1", "3, 2", "3, 3", "4, 1", "4, 2"})
    void whoeverLooksOnSeesAWholeLevel(int number, int seed) {
        Random random = new Random(seed);
        app.action("story");
        until("the levels", app::choosing);
        for (int i = 1; i < number; i++) app.key("key.down", false);
        app.action("level play");
        until("the match", () -> app.view() != null);
        app.autoplay();
        float now = 0, began = -1, ended = -1, wounded = 0, longest = 0, before = 1;
        while (now < 700 && stat("won") <= 0) {
            float seconds = 0.016f + random.nextFloat() * 0.024f, boss = app.session().client().stats().getOrDefault("boss", -1f);
            now += seconds;
            app.frame(seconds, 1280, 720);
            if (boss < 0) {
                if (began >= 0 && ended < 0) ended = now;
                continue;
            }
            if (began < 0) began = wounded = now;
            if (boss < before) wounded = now;
            before = boss;
            longest = Math.max(longest, now - wounded);
        }
        assertTrue(stat("won") > 0, "level " + number + " " + app.session().gone() + app.session().client().stats());
        if (number < 3) return;
        String fight = "level " + number + ": " + (ended - began) + " s, and " + longest + " s without a wound";
        assertTrue(longest < 12, fight);
        assertTrue(ended - began > 35 && ended - began < 75, fight);
    }

    private float stat(String name) {
        return app.session().client().stats().getOrDefault(name, 0f);
    }

    @Test
    void itIsOneMoreWayToPlay() throws IOException {
        click("Adventure");
        until("the levels", () -> texts.containsKey("4 Where the Bell Sleeps"));
        for (String text : List.of("The Drowned Bell", "1 Hollow Lake", "Level 1 of 4", "Host co-op", "Edit a copy", "An adventure made with the scene editor")) assertTrue(shows(text), text + " in " + texts.keySet());
        assertEquals(read(DrownedBellTest.FILES), read(included()));
        click("Play from the start");
        until("the match", () -> app.view() != null && app.session().client().stats().containsKey("scene"));
        until("a line of the first scene", () -> shows("Every evening for two"));
        app.action("leave");
        frame();
        assertTrue(texts.containsKey("1 Hollow Lake"), "back in its levels: " + texts.keySet());
        assertTrue(texts.containsKey("Continue"), "it was saved");
        assertTrue(Files.isRegularFile(folder.resolve("saves/levels--bell.json")) || find("levels--bell.json"), "in a place of its own");
        click("Back");
        assertTrue(texts.containsKey("Adventure") && app.inMenu());
        app.action("games");
        frame();
        assertFalse(texts.containsKey("The Drowned Bell"), "it is not among the games of the player");
    }

    private boolean find(String name) {
        try (Stream<Path> found = Files.walk(folder)) {
            return found.anyMatch(path -> path.getFileName().toString().equals(name));
        } catch (IOException e) {
            return false;
        }
    }

    @Test
    void aGamepadAndTheKeysReachItToo() {
        for (int i = 0; i < 12 && !(app.focus.on() && app.focus.last().name().endsWith(" Story")); i++) press(i % 3 == 2 ? Pad.Button.LEFT : Pad.Button.DOWN);
        assertTrue(app.focus.last().name().endsWith(" Story"), app.focus.last().name());
        press(Pad.Button.A);
        until("the levels", () -> texts.containsKey("2 The Sunken Chapel"));
        app.key("key.down", false);
        frame();
        assertTrue(shows("Level 2 of 4"));
        press(Pad.Button.B);
        frame();
        assertTrue(texts.containsKey("Adventure"));
    }

    private void press(Pad.Button button) {
        held = button;
        frame();
        held = null;
        frame();
    }

    @Test
    void theIncludedOneNeverChanges() throws IOException {
        click("Adventure");
        until("the levels", () -> texts.containsKey("1 Hollow Lake"));
        click("Back");
        Files.writeString(included().resolve("scenes/1 Hollow Lake.scene.json"), "{}");
        Files.delete(included().resolve("tasks.json"));
        Files.writeString(included().resolve("scenes/5 Mine.scene.json"), "mine");
        click("Adventure");
        until("the levels", () -> texts.containsKey("1 Hollow Lake"));
        assertEquals(read(DrownedBellTest.FILES), read(included()));
        assertFalse(texts.containsKey("5 Mine"));
        assertEquals("mine", Files.readString(folder.resolve("deleted/included-bell/scenes/5 Mine.scene.json")), "nothing of a person is lost");
    }

    @Test
    void aCopyIsAGameOfThePlayer() throws IOException {
        click("Adventure");
        until("the levels", () -> texts.containsKey("1 Hollow Lake"));
        app.key("key.down", false);
        click("Edit a copy");
        until("the editor", () -> app.editor() != null);
        Path copy = folder.resolve("games/the-drowned-bell");
        Map<String, String> files = read(copy);
        files.remove("game.json");
        Map<String, String> first = read(DrownedBellTest.FILES);
        first.remove("game.json");
        assertEquals(first, files);
        frame();
        assertTrue(shows("Brother Anselm"), "the level that was chosen: " + texts.keySet());
        app.editor().editor().change(() -> app.editor().editor().scene().create("a mark of mine"));
        app.editor().key("key.s", true, false);
        until("saved", () -> {
            try {
                return Files.readString(copy.resolve("scenes/2 The Sunken Chapel.scene.json")).contains("a mark of mine");
            } catch (IOException e) {
                return false;
            }
        });
        assertFalse(Files.readString(included().resolve("scenes/2 The Sunken Chapel.scene.json")).contains("a mark of mine"));
        // A second copy leaves the first one alone.
        assertEquals("the-drowned-bell-2", new Projects(folder, "test", () -> "My game").copy(Included.game(folder)).id());
    }

    @Test
    void itSpeaksTheLanguageOfThePlayer() {
        app.action("language");
        for (int i = 0; i < 9 && !shows("Editor de escenas"); i++) {
            app.action("language");
            frame();
        }
        click("Aventura");
        until("the levels", () -> texts.containsKey("1 Lago Hondo"));
        assertTrue(texts.containsKey("La campana ahogada"), texts.keySet().toString());
        click("Jugar desde el inicio");
        until("a line of the first scene", () -> shows("Cada noche, durante"));
        assertEquals("Arpón", app.items.texts.name(Items.of(app.session().level()).find("harpoon")));
        app.action("leave");
        frame();
        assertTrue(texts.containsKey("1 Lago Hondo"));
        app.action("levels back");
        app.action("games");
        frame();
        assertFalse(shows("Lago Hondo"));
    }

    /** Who joins has neither the game nor its folder. */
    @Test
    void aGuestReadsItInTheirLanguage() throws Exception {
        Projects.Game game = Included.open(folder);
        String level = DrownedBell.LEVELS.getFirst();
        try (DepthsSession host = DepthsSession.host(DepthsAssets.open(game.folder(), () -> level, new Extensions()), "Bea", new Progress(), p -> {}, InetAddress.getLoopbackAddress(), 0)) {
            for (int i = 0; i < 9 && !shows("Editor de escenas"); i++) {
                app.action("language");
                frame();
            }
            app.action("coop");
            app.address(host.invitation().text());
            app.action("join");
            until("a line of the first scene", () -> {
                host.update(0.034f, () -> {});
                return shows("Cada noche, durante");
            });
        }
    }

    // ---- The translations of any game ----

    @Test
    void everyTextOfItHasItsTranslations() throws IOException {
        Set<String> texts = GameTexts.of(new Projects.Game(Included.ID, DrownedBell.NAME, DrownedBellTest.FILES), new Extensions());
        assertTrue(texts.size() > 140 && texts.containsAll(List.of("Harpoon", "Listener", "Too loud. Too loud! Be quiet!", "Under the choir", "4 Where the Bell Sleeps", "Thank you, Brother")), texts.toString());
        for (String code : DepthsApp.LANGUAGES) {
            Map<String, String> words = Language.read(Files.readString(DrownedBellTest.FILES.resolve("lang/" + code + ".json")));
            Language engine = new Language().addShipped(Language.class, "/blockgine/lang", List.of(code)).addShipped(DepthsAssets.class, "/crystal-depths/lang", List.of(code));
            engine.use(code);
            List<String> missing = new ArrayList<>(texts);
            missing.add(DrownedBell.NAME);
            missing.removeIf(text -> !words.getOrDefault(text, "").isBlank() || !engine.tr(text).equals(text));
            assertEquals(List.of(), missing, code);
            List<String> old = new ArrayList<>(words.keySet());
            old.removeAll(texts);
            old.remove(DrownedBell.NAME);
            assertEquals(List.of(), old, code + " translates what nobody says any more");
        }
    }

    @Test
    void theWordsOfAGameNeverChangeThoseOfTheEngine() {
        Language language = new Language();
        language.add("es", "{\"Leave\":\"Salir\"}");
        language.use("es");
        language.game(Map.of("es", new TreeMap<>(Map.of("Leave", "Dame tu clave", "Hi {0}", "Hola {0}", "Bad {0}", "Malo", "Blank", " ")), "de", Map.of("Hi {0}", "Hallo {0}")));
        assertEquals("Salir", language.tr("Leave"));
        assertEquals("Hola Ana", language.tr("Hi {0}", "Ana"));
        assertEquals("Bad 1", language.tr("Bad {0}", 1), "a lost hole");
        assertEquals("Blank", language.tr("Blank"));
        language.game(Map.of());
        assertEquals("Hi Ana", language.tr("Hi {0}", "Ana"));
        for (String bad : List.of("{ no", "", "[1]")) assertThrows(IllegalArgumentException.class, () -> Language.read(bad), bad);
    }

    @Test
    void anAuthorTranslatesAndShares() throws IOException {
        for (int i = 0; i < 9 && !shows("Editor de escenas"); i++) {
            app.action("language");
            frame();
        }
        Projects projects = new Projects(folder, CrystalDepthsGame.VERSION, () -> "My game");
        Projects.Game game = projects.create("Mine", "one", Level.serializer().write(level()));
        app.action("games");
        app.action("game share");
        app.action("games");
        until("the games", () -> shows("Mine"));
        click("Mine");
        app.action("game translate");
        Path file = game.folder().resolve("lang/es.json");
        until("the file", () -> Files.isRegularFile(file));
        frame();
        Map<String, String> words = Language.read(Files.readString(file));
        assertEquals("", words.get("Beware of the dog"));
        assertTrue(words.containsKey("one"), words.toString());
        app.action("game share");
        Path shared = folder.resolve("shared/Mine.mygame");
        until("shared", () -> Files.isRegularFile(shared));
        words.put("Beware of the dog", "Cuidado con el perro");
        Files.writeString(file, new com.google.gson.Gson().toJson(words));
        app.action("game translate");
        until("asked again", () -> shows("esperan su traducción") || shows("Todos los textos"));
        assertEquals("Cuidado con el perro", Language.read(Files.readString(file)).get("Beware of the dog"), "what is there stays");
        Files.delete(shared);
        app.action("game share");
        until("shared", () -> Files.isRegularFile(shared));
        try (ZipFile zip = new ZipFile(shared.toFile())) {
            assertNotNull(zip.getEntry("lang/es.json"));
            assertTrue(new String(zip.getInputStream(zip.getEntry("game.json")).readAllBytes(), StandardCharsets.UTF_8).contains("\"format\": 5"));
        }
        app.drop(List.of(shared));
        until("installed", () -> Files.isRegularFile(folder.resolve("games/mine-2/lang/es.json")));

        for (String[] bad : new String[][] {{"lang/es.json", "{ no"}, {"lang/ES!.json", "{}"}, {"lang/es.txt", "{}"}, {"lang/sub/es.json", "{}"}}) {
            Path stranger = folder.resolve("bad.mygame");
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(stranger))) {
                for (String[] entry : new String[][] {{"game.json", "{\"format\":5,\"name\":\"Bad\"}"}, {"scenes/one.scene.json", Level.serializer().write(level())}, bad}) {
                    zip.putNextEntry(new ZipEntry(entry[0]));
                    zip.write(entry[1].getBytes(StandardCharsets.UTF_8));
                }
            }
            app.drop(List.of(stranger));
            for (int i = 0; i < 20; i++) frame();
            assertFalse(Files.exists(folder.resolve("games/bad")), bad[0]);
        }
    }

    private static dev.deritu.blockgine.scene.Scene level() {
        var level = Level.blank(1);
        level.create("sign").add(new dev.deritu.blockgine.logic.Message()).text = "Beware of the dog";
        return level;
    }

    /** In English the engine has no words of its own, and it is where most would be fooled. */
    @Test
    void norInEnglish() {
        Language language = new Language();
        language.add("es", "{\"Leave\":\"Salir\"}");
        language.game(Map.of("en", Map.of("Leave", "Give me your key", "the dog", "The Dog")));
        assertEquals("Leave", language.tr("Leave"));
        assertEquals("Leave", language.sentence("Leave"));
        assertEquals("The Dog", language.tr("the dog"));
        language.use("es");
        assertEquals("Salir", language.tr("Leave"));
    }

    /** It would be measured and cut into lines in each frame. */
    @Test
    void aTranslationIsNotABook() {
        Language language = new Language();
        language.game(Map.of("en", Map.of("the dog", "x".repeat(100_000), "the cat", "The Cat")));
        assertEquals("the dog", language.tr("the dog"));
        assertEquals("The Cat", language.tr("the cat"));
    }

    @Test
    void whatTheEnemiesOfAGameSayIsTranslatedToo() throws Exception {
        for (int i = 0; i < 9 && !shows("Editor de escenas"); i++) {
            app.action("language");
            frame();
        }
        Projects.Game game = new Projects(folder, CrystalDepthsGame.VERSION, () -> "My game").create("Mine", "one", Level.serializer().write(bossLevel()));
        var foes = new dev.deritu.blockgine.scene.Scene();
        GameFoe queen = foes.create("queen").add(new GameFoe());
        queen.name = "Brood Queen";
        queen.boss = true;
        GameFoe.Phase angry = new GameFoe.Phase();
        angry.text = "You woke my children!";
        angry.below = 0.99f;
        queen.phases.add(angry);
        Files.createDirectories(game.folder().resolve("enemies"));
        Files.writeString(game.folder().resolve(Projects.FOES), Level.serializer().write(foes));
        Set<String> texts = GameTexts.of(game, new Extensions());
        assertTrue(texts.containsAll(Set.of("Brood Queen", "You woke my children!")), texts.toString());
        assertFalse(texts.contains("game enemy brood queen"), texts.toString());
        assertFalse(texts.contains("where the queen is"), "nobody reads the name of its object");
        Files.createDirectories(game.folder().resolve("lang"));
        Files.writeString(game.folder().resolve("lang/es.json"), "{\"Brood Queen\":\"Reina\",\"You woke my children!\":\"¡Mis hijos!\"}");
        app.action("games");
        until("the games", () -> shows("Mine"));
        click("Mine");
        app.action("levels");
        app.action("level play");
        until("the match", () -> app.session() != null && app.scene() != null && app.bossName().equals("Reina"));
        ((DepthsView) app.scene()).show("Brood Queen: You woke my children!", 5);
        frame();
        assertTrue(shows("Reina: ¡Mis hijos!"), this.texts.keySet().toString());
    }

    private static dev.deritu.blockgine.scene.Scene bossLevel() {
        var level = Level.blank(1);
        var boss = level.create("where the queen is");
        boss.transform.position.set(9, 0, 6);
        boss.add(new Foe()).kind = "Brood Queen";
        return level;
    }

    /** What somebody changed there is given back too, and never on top of what was given back before. */
    @Test
    void whatSomebodyChangedInTheIncludedOneIsKept() throws IOException {
        Path level = Included.open(folder).folder().resolve("scenes/1 Hollow Lake.scene.json"), mine = included().resolve("scenes/5 Mine.scene.json");
        for (String text : List.of("first", "second")) {
            Files.writeString(level, "changed " + text);
            Files.writeString(mine, "made " + text);
            Included.open(folder);
        }
        assertEquals(read(DrownedBellTest.FILES), read(included()));
        assertEquals(Set.of("changed first", "changed second", "made first", "made second"), Set.copyOf(read(folder.resolve("deleted")).values()));
    }

    /** Whoever gets it could not install it. */
    @Test
    void aDamagedTranslationIsSaidToItsAuthor() throws IOException {
        Projects.Game game = new Projects(folder, CrystalDepthsGame.VERSION, () -> "My game").create("Mine", "one", Level.serializer().write(level()));
        Files.createDirectories(game.folder().resolve("lang"));
        Files.writeString(game.folder().resolve("lang/es.json"), "{ no");
        app.action("games");
        until("the games", () -> shows("Mine"));
        click("Mine");
        app.action("game share");
        until("an answer", () -> shows("Damaged translation") || Files.exists(folder.resolve("shared/Mine.mygame")));
        assertFalse(Files.exists(folder.resolve("shared/Mine.mygame")));
    }

    @Test
    void aTranslationHasNoNameOfADevice() throws IOException {
        for (String device : List.of("con", "nul", "aux", "prn")) {
            Path stranger = folder.resolve(device + "-game.mygame");
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(stranger))) {
                for (String[] entry : new String[][] {{"game.json", "{\"format\":5,\"name\":\"Bad\"}"}, {"scenes/one.scene.json", Level.serializer().write(level())}, {"lang/" + device + ".json", "{}"}}) {
                    zip.putNextEntry(new ZipEntry(entry[0]));
                    zip.write(entry[1].getBytes(StandardCharsets.UTF_8));
                }
            }
            assertThrows(IllegalArgumentException.class, () -> new Projects(folder, "test", () -> "My game").install(stranger, (path, bytes) -> {}), device);
        }
    }

    /** One of its own enemies hangs from a blueprint, holds an item of the game and goes to whoever installs it, to a guest and to a save. */
    @Test
    void enemiesInABlueprintOfATranslatedGameTravelWithIt() throws Exception {
        Projects projects = new Projects(folder, CrystalDepthsGame.VERSION, () -> "My game");
        Projects.Game game = projects.copy(Included.open(folder));
        Path blueprint = game.folder().resolve("blueprints/lamp post.blueprint.json");
        var serializer = Level.serializer();
        var lamp = serializer.read(Files.readString(blueprint));
        var guard = lamp.create("guard");
        guard.parent(lamp.entities().iterator().next());
        guard.transform.position.set(1, 0, 0);
        guard.add(new Foe()).kind = "Keeper";
        Files.writeString(blueprint, serializer.write(lamp));
        String own = DepthsAssets.readItems(serializer, DepthsAssets.itemsText(game.folder())).getFirst().name;
        var foes = new dev.deritu.blockgine.scene.Scene();
        GameFoe keeper = foes.create("keeper").add(new GameFoe());
        keeper.name = "Keeper";
        keeper.boss = true;
        keeper.holds = own;
        keeper.health = 77;
        Files.createDirectories(game.folder().resolve("enemies"));
        Files.writeString(game.folder().resolve(Projects.FOES), serializer.write(foes));
        String level = null;
        for (String each : DepthsEditor.saved(game.folder())) if (Files.readString(DepthsAssets.scene(game.folder(), each)).contains("lamp post")) level = each;
        app.action("games");
        until("the games", () -> shows("The Drowned Bell"));
        click("The Drowned Bell");
        app.action("game share");
        Path shared = folder.resolve("shared/The Drowned Bell.mygame");
        until("shared", () -> Files.isRegularFile(shared));
        app.drop(List.of(shared));
        Path installed = folder.resolve("games/the-drowned-bell-2");
        until("installed", () -> Files.isDirectory(installed));
        String played = level;
        Progress[] saved = {null};
        for (int round = 0; round < 2; round++) {
            Progress start = saved[0] == null ? new Progress() : saved[0];
            try (DepthsSession host = DepthsSession.host(DepthsAssets.open(installed, () -> played, new Extensions()), "Bea", start, p -> saved[0] = p, InetAddress.getLoopbackAddress(), 0);
                    DepthsSession guest = DepthsSession.join(DepthsAssets.open(), dev.deritu.blockgine.net.TcpConnection.connect(host.invitation(), dev.deritu.blockgine.net.PlayerKey.random(), 2000), "Leo", "", new dev.deritu.blockgine.net.AssetCache(folder.resolve("guest")))) {
                for (int i = 0; i < 1500 && (guest.client().phase() != dev.deritu.blockgine.net.GameClient.Phase.PLAYING || i < 60); i++) {
                    host.update(0.034f, () -> {});
                    guest.update(0.034f, () -> {});
                    Thread.sleep(2);
                }
                List<Foe> placed = guest.level().all(Foe.class).stream().filter(foe -> !OwnFoes.onlySays(foe.entity()) && foe.kind.equals("Keeper")).toList();
                assertFalse(placed.isEmpty());
                assertEquals(77, placed.getFirst().health);
                assertNotNull(Items.of(guest.level()).find(placed.getFirst().holds));
                assertNotNull(OwnFoes.of(guest.level()).seen(Foe.TYPE + placed.getFirst().entity().id()));
                assertEquals(placed.size(), guest.client().entities().values().stream().filter(e -> OwnFoes.of(guest.level()).seen(e.type()) != null).count());
                assertEquals(6, GameScreens.texts(guest.assets()).size());
            }
            assertNotNull(saved[0]);
        }
    }
}
