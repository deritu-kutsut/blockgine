package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.crystaldepths.GameScreens.Kind;
import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.net.AssetCache;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.PlayerKey;
import dev.deritu.blockgine.net.TcpConnection;
import dev.deritu.blockgine.project.Projects;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.ui.UiView;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The title and the HUD that a game brings. */
class ScreensTest {
    private static final int W = 1280, H = 720;

    @TempDir
    Path folder;
    private DepthsApp app;

    @BeforeEach
    void open() {
        app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder, "Ana", "en_us", () -> {});
        app.action("games");
        app.action("game create");
        app.gameName("Castle");
        app.action("game name save");
    }

    @AfterEach
    void close() {
        app.close();
    }

    private static final class Drawn implements UiPainter {
        final List<String> texts = new ArrayList<>(), images = new ArrayList<>();

        public void rect(float x, float y, float w, float h, float radius, int color) {}

        public void ellipse(float x, float y, float w, float h, int color) {}

        public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
            texts.add(text);
        }

        public void lines(List<Line> lines, float x, float y, float w, float h) {}

        /** So that no text is cut into lines, and a test finds it whole. */
        public float textWidth(String text, float size, boolean bold) {
            return 0;
        }

        public void image(String image, float x, float y, float w, float h, int tint) {
            images.add(image);
        }
    }

    private Drawn frame() {
        app.frame(0.05f, W, H);
        Drawn drawn = new Drawn();
        app.drawInterface(drawn);
        return drawn;
    }

    private boolean shows(String start) {
        List<String> texts = frame().texts;
        if (texts.stream().anyMatch(text -> text.startsWith(start))) return true;
        // What a failed test needs to know.
        System.out.println("Not on screen: " + start + " in " + texts);
        return false;
    }

    /** Until the title of the level is gone and the controls show. */
    private void play() {
        for (int i = 0; i < 90; i++) frame();
        assertNotNull(app.view());
    }

    private Path ui(String name) {
        return folder.resolve("games/my-game-2/ui").resolve(name);
    }

    private void write(String name, String text) throws Exception {
        Files.createDirectories(ui(name).getParent());
        Files.writeString(ui(name), text);
    }

    /** A design with one element that fills the screen. */
    private static String design(String more) {
        return "{\"width\":1920,\"height\":1080,\"elements\":[" + element(1, more) + "]}";
    }

    private static String element(int id, String more) {
        return "{\"id\":" + id + ",\"name\":\"All\",\"kind\":\"Button\",\"x\":0,\"y\":0,\"w\":1920,\"h\":1080,\"anchor_min\":[0,0],\"anchor_max\":[1,1]" + (more.isEmpty() ? "" : "," + more) + "}";
    }

    private static String target(String key, String value) {
        return "\"targets\":{\"blockgine\":{\"" + key + "\":\"" + value + "\"}}";
    }

    private static byte[] png(int width, int height) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB), "png", out);
        return out.toByteArray();
    }

    private GameScreens screens() {
        return new GameScreens(app.bindings(), new Language());
    }

    private void refused(String reason, Kind kind, String json) {
        var error = assertThrows(IllegalArgumentException.class, () -> screens().check(kind.path, json.getBytes(StandardCharsets.UTF_8)), json);
        assertTrue(error.getMessage().startsWith(reason), error.getMessage());
    }

    @Test
    void aGameWithoutScreensLooksAsBefore() {
        assertTrue(shows("Levels") && shows("My games"));
        app.action("game open");
        assertTrue(shows("My levels") && shows("Castle"), "the levels say whose they are");
        assertFalse(shows("Crystal Depths"));
        app.action("level play");
        play();
        assertTrue(shows("F  Potion") && shows("Castle") && !shows("dungeon"));
        assertTrue(app.back() && shows("Paused") && shows("Options"));
        app.action("leave");
        app.action("levels back");
        app.action("games back");
        assertTrue(shows("Crystal Depths") && shows("New game"));
    }

    /** {@link ScreenEditorTest} goes through the editor itself. */
    @Test
    void theOwnLookOpensTheEditorAndTheTitleIsUsed() throws Exception {
        app.action("game look");
        assertTrue(shows("Start from the normal one") && shows("Title"));
        app.editor().exit();
        frame();
        assertTrue(shows("Levels") && shows("My games"), "without a title the button is of the levels");
        assertFalse(Files.exists(ui("hud.editorgui.json")), "nothing is written by looking");
        write("title.editorgui.json", new String(DepthsAssets.open().read(DepthsAssets.id(Projects.TITLE)), StandardCharsets.UTF_8));
        app.action("games");
        assertTrue(shows("Play"), "the button opens the title now");

        app.action("game open");
        assertTrue(app.choosing() && shows("Castle") && shows("Level 1 of 1") && !shows("My games") && !shows("New game"));
        app.action("levels");
        assertTrue(shows("My levels"));
        assertTrue(app.back() && shows("Level 1 of 1") && !shows("My levels"), "back to the title");
        app.action("play");
        play();
        assertTrue(shows("F  Potion"));
        app.action("leave");
        assertTrue(shows("Castle") && shows("Continue"), "back to the title, with a game to go on");
        assertTrue(app.back() && shows("My games") && app.back() && !app.back());
    }

    /** Also in the HUD of a game that was made before the keys could change. */
    @Test
    void theHudOfAGameNamesTheKeysOfNow() throws Exception {
        write("hud.editorgui.json", "{\"width\":1920,\"height\":1080,\"elements\":[" + element(1, target("text", "F  Potion")) + "," + element(2, target("text", "{key.item_after} and {key.map}")) + "]}");
        app.action("levels");
        app.action("level play");
        play();
        assertTrue(shows("F  Potion") && shows("Not bound and M"));
        app.input().choose("potion", false, "key.h");
        app.input().choose("item after", false, "key.n");
        assertTrue(shows("H  Potion") && shows("N and M"));
    }

    @Test
    void editsShowInTheNextLevelAndErrorsSayWhy() throws Exception {
        write("hud.editorgui.json", design(target("text", "Gold {player.coins} of {game.title}")));
        app.action("levels");
        app.action("level play");
        play();
        assertTrue(shows("Gold 0 of Castle") && !shows("F  Potion"));
        app.action("leave");
        write("hud.editorgui.json", design(target("action", "game delete")));
        app.action("level play");
        play();
        assertTrue(shows("F  Potion") && shows("The design has an action that is not allowed: hud.editorgui.json: game delete"));
        for (int i = 0; i < 260; i++) frame();
        assertFalse(shows("The design has"), "it goes away");
        app.action("leave");
        assertTrue(shows("The design has an action"), "and the menu repeats it");
        write("hud.editorgui.json", "{ no");
        app.action("levels back");
        app.action("editor");
        frame();
        var button = app.editor().find("Play");
        app.editor().pointer(button.x, button.y);
        app.editor().press(0, false);
        play();
        assertTrue(shows("The design cannot be read") && shows("F  Potion"));
        app.action("leave");
        assertTrue(app.editor() != null && shows("The design cannot be read"));

        write("title.editorgui.json", design(target("visible", "nothing.here")));
        app.close();
        reopen();
        app.action("game open");
        assertTrue(shows("The design has data that does not exist") && shows("Castle") && shows("Levels"));
        app.action("game share");
        assertFalse(Files.exists(folder.resolve("shared/Castle.mygame")), "what nobody could install does not go out");
    }

    private void reopen() {
        app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder, "Ana", "en_us", () -> {});
        app.action("games");
    }

    /** One that covers everything and takes every click. */
    private boolean press(String button) {
        UiView.Rect box = app.windows().box(button);
        return app.click(box.x() + box.width() / 2, box.y() + box.height() / 2);
    }

    @Test
    void noScreenKeepsThePlayerIn() throws Exception {
        write("hud.editorgui.json", design(target("action", "pause")));
        write("title.editorgui.json", design(target("action", "play")));
        app.action("game open");
        assertTrue(shows("Back"), "the engine adds the way out");
        assertTrue(app.click(200 * W / 1920f, 1010 * H / 1080f));
        assertTrue(shows("My games"));
        app.action("game open");
        assertTrue(app.click(5, 5));
        play();
        assertFalse(shows("Paused"));
        assertTrue(app.click(5, 5) && shows("Paused"));
        assertTrue(app.click(5, 5) && shows("Paused"), "the window is over the HUD");
        assertTrue(press("Pause Resume"));
        assertTrue(!shows("Paused") && app.session() != null, "resume works");
        assertTrue(app.back() && press("Pause Leave"));
        assertTrue(app.session() == null && shows("Back"));
        assertTrue(app.back() && shows("My games"));

        // A title whose way back cannot be seen or reached.
        for (String hidden : List.of("\"visible\":false", "\"fill\":[0,0,0,0]", "\"x\":3000", "\"w\":4,\"anchor_max\":[0,1]", "\"opacity\":0")) {
            write("title.editorgui.json", design(hidden + "," + target("action", "back")));
            app.action("game open");
            assertTrue(shows("Back"), hidden);
            app.action("back");
        }
        write("title.editorgui.json", design(target("action", "back")));
        app.action("game open");
        assertFalse(shows("Back"), "one is enough");
    }

    @Test
    void theWindowsOfTheEndAreOfTheGameOrOfTheEngine() throws Exception {
        for (boolean own : new boolean[] {false, true}) {
            write("hud.editorgui.json", design("\"text\":\"Mine\"," + (own ? target("action", "leave") : target("visible", "game.won"))));
            app.action("levels");
            app.action("level play");
            play();
            app.autoplay();
            for (int i = 0; i < 4000 && app.stats().getOrDefault("won", 0f) == 0; i++) app.frame(0.05f, W, H);
            assertEquals(1, app.stats().get("won"));
            assertTrue(shows("Mine"));
            assertEquals(!own, shows("You cleared Castle with"));
            app.action("next");
            assertNotNull(app.session(), "there is no other level");
            assertTrue(app.back());
            assertNull(app.session());
            app.action("levels back");
        }
        app.action("levels");
        app.action("level play");
        play();
        var match = app.session();
        app.action("next");
        app.action("retry");
        assertSame(match, app.session(), "a button that is always there does nothing before the end");
    }

    /** The limit of what a stranger can do. Think twice before adding something here. */
    @Test
    void aGameCanOnlyAskForWhatItsScreenLists() throws Exception {
        assertEquals(List.of("pause", "leave", "next", "retry", "retry easier"), Kind.HUD.actions);
        assertEquals(List.of("play", "levels", "back", "difficulty"), Kind.TITLE.actions);
        Matcher matcher = Pattern.compile("case \"([^\"]+)\"").matcher(Files.readString(Path.of("src/main/java/dev/deritu/crystaldepths/DepthsApp.java")));
        Set<String> all = new TreeSet<>();
        while (matcher.find()) all.add(matcher.group(1));
        assertTrue(all.size() > 40 && all.containsAll(Set.of("game delete", "plugin accept", "host", "level host", "exit", "sound")), all.toString());
        for (Kind kind : Kind.values()) {
            assertTrue(all.containsAll(kind.actions));
            for (String action : all) {
                if (kind.actions.contains(action)) screens().check(kind.path, design(target("action", action)).getBytes(StandardCharsets.UTF_8));
                else refused("The design has an action that is not allowed", kind, design(target("action", action)));
            }
            for (String path : List.of("menu.message", "plugin.name", "save.exists", "rays.on", "language.name", "menu.paused")) refused("The design has data that does not exist", kind, design(target("text", "{" + path + "}")));
        }
        refused("The design has data that does not exist", Kind.HUD, design(target("visible", "player.health")));
        refused("The design has data that does not exist", Kind.HUD, design(target("bind", "game.won")));
        screens().check(Kind.HUD.path, design("\"kind\":\"Toggle\"," + target("bind", "game.won")).getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void impossibleDesignsAreRefused() {
        for (String broken : List.of("", "null", "[]", "3", "{\"elements\":3}", "{\"elements\":[null]}", "{\"elements\":[{}]}", design("\"targets\":null"), design("\"fill\":[1]"), design("\"x\":\"far\""), design("\"parent\":7"),
                "[".repeat(100_000), "{\"elements\":[" + element(1, "") + "," + element(1, "") + "]}")) refused("The design cannot be read: hud.editorgui.json", Kind.HUD, broken);
        for (String odd : List.of("\"x\":1e30", "\"x\":\"NaN\"", "\"w\":\"Infinity\"", "\"radius\":-1", "\"radius\":\"NaN\"", "\"anchor_max\":[900,1]", "\"align\":7", "\"font_size\":1e9", "\"value\":5", "\"text\":\"" + "x".repeat(301) + "\"")) {
            refused("The design has a number that is not possible: title.editorgui.json: All", Kind.TITLE, design(odd));
        }
        for (String size : List.of("0", "-5", "1", "1e9", "\"NaN\"")) refused("The design has a number that is not possible", Kind.HUD, design("").replace("\"width\":1920", "\"width\":" + size));
        refused("The design is too large", Kind.HUD, " ".repeat(Projects.MAX_DESIGN + 1));
        StringBuilder many = new StringBuilder(element(1, ""));
        for (int i = 2; i <= GameScreens.MAX_ELEMENTS + 1; i++) many.append(',').append(element(i, ""));
        refused("The design is too large", Kind.HUD, "{\"elements\":[" + many + "]}");
        refused("The design has too many round corners", Kind.HUD, "{\"elements\":[" + many.substring(0, many.length() - element(GameScreens.MAX_ELEMENTS + 1, "").length() - 1).replace("\"kind\"", "\"radius\":500,\"kind\"") + "]}");
        for (String name : List.of("../secret.png", "a.svg", "con.png", "a b.png", "http://x/y", "C:\\\\x\\\\..")) {
            // Only the end of a path counts, and then it must be the name of a picture.
            if (!name.startsWith("..")) refused("Pictures are PNG or JPEG", Kind.HUD, design("\"kind\":\"Image\",\"image\":\"" + name + "\""));
        }
    }

    @Test
    void picturesComeFromTheGameOrFromTheEngine() throws Exception {
        write("hud.editorgui.json", "{\"elements\":[" + element(1, "\"kind\":\"Image\",\"image\":\"C:/Users/ana/logo.png\"") + "," + element(2, "\"kind\":\"Image\",\"image\":\"gem.png\"") + "]}");
        app.action("levels");
        app.action("level play");
        play();
        assertTrue(shows("The design needs a picture that is not in the folder ui: logo.png") && shows("F  Potion"));
        app.action("leave");
        byte[] first = png(8, 8), second = png(9, 9);
        for (byte[] picture : List.of(first, second)) {
            Files.write(ui("logo.png"), picture);
            app.action("level play");
            play();
            // Those of the slots at hand have a number, and are not of the design.
            List<String> images = frame().images.stream().filter(image -> !image.matches("item:\\d+")).toList();
            assertEquals(2, images.size());
            assertTrue(images.getFirst().startsWith(DepthsApp.PICTURE) && images.getLast().equals("item:amethyst_cluster"), images.toString());
            assertArrayEquals(picture, app.picture(images.getFirst()), "a new picture has another name, or the old one would stay on the card");
            assertEquals(Set.of(images.getFirst()), app.pictures());
            app.action("leave");
            assertEquals(Set.of(), app.pictures());
        }
        GameScreens screens = screens();
        screens.check("ui/a.png", first);
        for (byte[] bad : List.of(new byte[0], "GIF89a..................".getBytes(StandardCharsets.UTF_8), Arrays.copyOf(first, 40))) {
            assertTrue(assertThrows(IllegalArgumentException.class, () -> screens.check("ui/a.png", bad)).getMessage().startsWith("The picture is damaged"));
        }
        byte[] huge = first.clone();
        // The header says that it has 65536 pixels on each side.
        huge[17] = huge[21] = 1;
        assertTrue(assertThrows(IllegalArgumentException.class, () -> screens.check("ui/a.png", huge)).getMessage().startsWith("The picture is"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> screens.check("ui/a.png", png(5000, 1))).getMessage().startsWith("The picture is too large"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> screens.check("ui/a.png", new byte[Projects.MAX_PICTURE + 1])).getMessage().startsWith("The picture is too large"));
    }

    @Test
    void theLookTravelsInTheSharedFile() throws Exception {
        write("hud.editorgui.json", design("\"kind\":\"Image\",\"image\":\"logo.png\""));
        app.action("game share");
        assertTrue(shows("The design needs a picture"));
        Files.write(ui("logo.png"), png(8, 8));
        write("notes.txt", "not shared");
        app.action("game share");
        assertTrue(shows("Saved in the folder"));
        app.drop(List.of(folder.resolve("shared/Castle.mygame")));
        assertTrue(shows("Installed Castle 2"));
        Path arrived = folder.resolve("games/castle-2/ui");
        assertArrayEquals(Files.readAllBytes(ui("logo.png")), Files.readAllBytes(arrived.resolve("logo.png")));
        assertTrue(Files.exists(arrived.resolve("hud.editorgui.json")) && !Files.exists(arrived.resolve("notes.txt")));

        // One changed by hand on the way.
        Path bad = folder.resolve("bad.mygame");
        try (var zip = new java.util.zip.ZipOutputStream(Files.newOutputStream(bad))) {
            for (String[] file : new String[][] {{"game.json", "{\"format\":2,\"name\":\"Trap\"}"}, {"scenes/dungeon.scene.json", DepthsAssets.text(DepthsAssets.open(), "scenes/dungeon.scene.json")}, {Projects.TITLE, design(target("action", "plugin accept"))}}) {
                zip.putNextEntry(new java.util.zip.ZipEntry(file[0]));
                zip.write(file[1].getBytes(StandardCharsets.UTF_8));
            }
        }
        app.drop(List.of(bad));
        assertTrue(shows("The design has an action that is not allowed: title.editorgui.json: plugin accept"));
        assertFalse(Files.exists(folder.resolve("games/trap")));
    }

    private interface Match {
        void with(DepthsSession host, DepthsSession guest) throws Exception;
    }

    private void join(Match match) throws Exception {
        AssetDatabase game = DepthsAssets.open(folder.resolve("games/my-game-2"));
        try (DepthsSession host = DepthsSession.host(game, "Ana", new Progress(), p -> {}, InetAddress.getLoopbackAddress(), 0)) {
            // The author goes on working while the match is open.
            if (Files.exists(ui("hud.editorgui.json"))) write("hud.editorgui.json", "x");
            try (DepthsSession guest = DepthsSession.join(DepthsAssets.open(), TcpConnection.connect(host.invitation(), PlayerKey.random(), 2000), "Leo", "", new AssetCache(folder.resolve("guest")))) {
                long limit = System.currentTimeMillis() + 10_000;
                while (guest.client().phase() != GameClient.Phase.PLAYING && System.currentTimeMillis() < limit) {
                    host.update(0.034f, () -> {});
                    guest.update(0.034f, () -> {});
                    Thread.sleep(2);
                }
                assertEquals(GameClient.Phase.PLAYING, guest.client().phase(), guest.client().closeReason());
                match.with(host, guest);
            }
        }
    }

    @Test
    void guestsReceiveTheHudOfTheHostAndCheckIt() throws Exception {
        String hud = design("\"kind\":\"Image\",\"image\":\"logo.png\"");
        write("hud.editorgui.json", hud);
        Files.write(ui("logo.png"), png(8, 8));
        join((host, guest) -> {
            assertEquals("Castle", GameScreens.title(guest.assets()));
            assertEquals(1, screens().read(guest.assets(), Kind.HUD).pictures().size());
            assertArrayEquals(hud.getBytes(StandardCharsets.UTF_8), guest.assets().read(new ResourceId(DepthsAssets.PROJECT, Projects.HUD)));
        });
        // A host that somebody changed can send anything.
        write("hud.editorgui.json", design(target("action", "exit")));
        join((host, guest) -> assertThrows(IllegalArgumentException.class, () -> screens().read(guest.assets(), Kind.HUD)));
        write("hud.editorgui.json", "{ no");
        join((host, guest) -> assertNull(screens().read(guest.assets(), Kind.HUD), "a broken one stays at home"));
        Files.delete(ui("hud.editorgui.json"));
        join((host, guest) -> assertNull(screens().read(guest.assets(), Kind.HUD)));
    }

    /** The whole menu of the guest, against a match of another computer. */
    @Test
    void theGuestPlaysWithTheHudOfTheHost() throws Exception {
        for (String action : List.of("retry", "exit")) {
            write("hud.editorgui.json", design("\"text\":\"Here {game.title}\"," + target("action", action)));
            AssetDatabase game = DepthsAssets.open(folder.resolve("games/my-game-2"));
            try (DepthsSession host = DepthsSession.host(game, "Bea", new Progress(), p -> {}, InetAddress.getLoopbackAddress(), 0)) {
                app.address(host.invitation().text());
                app.action("join");
                for (int i = 0; i < 2000 && app.view() == null; i++) {
                    host.update(0.034f, () -> {});
                    app.frame(0.034f, W, H);
                    Thread.sleep(2);
                }
                assertNotNull(app.view());
                for (int i = 0; i < 90; i++) {
                    host.update(0.05f, () -> {});
                    app.frame(0.05f, W, H);
                }
                assertEquals(action.equals("retry"), shows("Here Castle"));
                assertEquals(!action.equals("retry"), shows("F  Potion"));
                assertFalse(shows("The design"), "the guest cannot mend it");
                assertTrue(app.back() && shows("Paused"));
                app.action("leave");
                assertTrue(app.inMenu());
            }
        }
    }

    @Test
    void theDocumentListsExactlyWhatThereIs() throws Exception {
        String text = Files.readString(Path.of("../docs/SCREENS.md")).replace("\r\n", "\n");
        for (Kind kind : Kind.values()) {
            String title = kind == Kind.HUD ? "\n### HUD\n" : "\n### Title\n", part = text.substring(text.indexOf(title) + title.length());
            part = part.substring(0, part.indexOf("\n##"));
            List<String> expected = new ArrayList<>(), found = new ArrayList<>();
            for (String path : kind.data) {
                Class<?> type = screens().data(kind).type(path);
                expected.add(path + " " + (type == Float.class ? "number" : type == Boolean.class ? "yes/no" : "text"));
            }
            expected.addAll(kind.actions);
            Matcher rows = Pattern.compile("(?m)^\\| `([^`]+)` \\|(?: (number|yes/no|text) \\|)?").matcher(part);
            while (rows.find()) found.add(rows.group(1) + (rows.group(2) == null ? "" : " " + rows.group(2)));
            assertEquals(new TreeSet<>(expected), new TreeSet<>(found));
        }
    }
}
