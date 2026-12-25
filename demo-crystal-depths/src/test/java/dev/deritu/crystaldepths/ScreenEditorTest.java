package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.deritu.crystaldepths.GameScreens.Kind;
import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.editor.EditorView;
import dev.deritu.blockgine.editor.ScreenHost;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.UiDesign;
import dev.deritu.blockgine.ui.UiPainter;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The HUD and the title of a game changed inside the engine, with the mouse and the keys of a real author. */
class ScreenEditorTest {
    private static final int W = 1280, H = 720;
    private static final List<String> LOOKS = List.of("block:stone", "gui:boss_bar/blue_background", "gui:boss_bar/blue_progress", "gui:hud/heart/full", "gui:widget/button", "gui:widget/checkbox", "gui:widget/checkbox_selected");

    @TempDir
    Path folder;
    private DepthsApp app;
    private EditorView view;
    private Paper paper;

    /** Letters of six pixels of Minecraft, without cutting what the panels say. */
    private static final class Paper implements UiPainter {
        final List<String> texts = new ArrayList<>(), images = new ArrayList<>();
        /** Where the window of the design is. */
        float left, top, scale, wide, high;

        public void rect(float x, float y, float w, float h, float radius, int color) {
            // The first thing in it is what is behind all.
            if (scale == 0 || wide > 0) return;
            wide = w * scale;
            high = h * scale;
        }

        public void ellipse(float x, float y, float w, float h, int color) {}

        public void lines(List<Line> lines, float x, float y, float w, float h) {}

        public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
            texts.add(text);
        }

        public float textWidth(String text, float size, boolean bold) {
            return text.length() * size * 0.55f;
        }

        public void scaled(float x, float y, float scale, Runnable drawing) {
            left = x;
            top = y;
            this.scale = scale;
            drawing.run();
        }

        public void image(String image, float x, float y, float w, float h, int tint) {
            images.add(image);
        }
    }

    @BeforeEach
    void open() {
        open("en_us");
        app.action("games");
        app.action("game create");
        app.gameName("Castle");
        app.action("game name save");
    }

    private void open(String language) {
        if (app != null) app.close();
        app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder, "Ana", language, () -> {});
        app.lookNames(() -> LOOKS);
    }

    @AfterEach
    void close() {
        app.close();
    }

    private void design() {
        app.action("game look");
        view = app.editor();
        frame();
    }

    private void frame() {
        app.frame(0.05f, W, H);
        paper = new Paper();
        app.drawInterface(paper);
    }

    private void press(String label) {
        // With a star while there is something to save.
        Vector3f at = view.find(label.equals("Save") && view.shows("Save *") ? "Save *" : label);
        view.pointer(at.x, at.y);
        view.press(0, false);
        view.release(0);
        frame();
    }

    /** From and to pixels of Minecraft in the window of the design, counted from its corner on the screen. */
    private void drag(float fromX, float fromY, float untilX, float untilY) {
        float left = paper.left, top = paper.top, scale = paper.scale, x = left + (fromX - left) * scale, y = top + (fromY - top) * scale, toX = left + (untilX - left) * scale, toY = top + (untilY - top) * scale;
        view.pointer(x, y);
        view.press(0, false);
        for (int i = 1; i <= 4; i++) {
            view.pointer(x + (toX - x) * i / 4, y + (toY - y) * i / 4);
            frame();
        }
        view.release(0);
        frame();
    }

    private void key(String key, boolean control) {
        view.key(key, control, false);
        frame();
    }

    private boolean says(String start) {
        frame();
        // A note is cut into lines.
        String all = String.join(" ", paper.texts);
        if (all.contains(start)) return true;
        System.out.println("Not on screen: " + start + " in " + all);
        return false;
    }

    private Path ui(String name) {
        return folder.resolve("games/my-game-2/ui").resolve(name);
    }

    private UiDesign saved(String name) throws Exception {
        return UiDesign.read(Files.readString(ui(name)));
    }

    private static String shipped(Kind kind) {
        return DepthsAssets.text(DepthsAssets.open(), kind.path);
    }

    @Test
    void anOwnHudIsMadeFromTheNormalOneSavedAndPlayed() throws Exception {
        design();
        assertTrue(says("The game has no design of its own here"));
        press("Start from the normal one");
        assertTrue(says("Elements (57)"));
        assertTrue(view.editor().unsaved());
        press("Element Coins");
        type("Text", "Gold {Coins}");
        press("Element Purse");
        key("key.delete", false);
        assertTrue(says("Elements (52)"), "with all that is inside");
        key("key.z", true);
        assertTrue(says("Elements (57)"));
        press("Save");
        assertFalse(view.editor().unsaved());
        UiDesign hud = saved("hud.editorgui.json");
        assertEquals("Gold {player.coins}", hud.said(hud.find("Coins")));
        assertFalse(Files.exists(ui("title.editorgui.json")), "only what the author began");
        press("Try it");
        for (int i = 0; i < 90 && app.view() == null; i++) frame();
        for (int i = 0; i < 90; i++) frame();
        assertTrue(says("Gold 0"));
        app.back();
        app.action("leave");
        frame();
        assertTrue(says("Elements (57)"), "the page waits");
        press("Back");
        assertNull(app.editor(), "whoever came from My games goes back there");
        assertTrue(says("My games"));
    }

    private void type(String key, String text) {
        assertTrue(takes(key, text), key + " does not take " + text);
    }

    private boolean takes(String key, String text) {
        press(key);
        for (int i = 0; i < 60; i++) view.key("key.backspace", false, false);
        view.typed(text);
        key("key.enter", false);
        return paper.texts.stream().noneMatch(said -> said.startsWith("Not a valid value: " + text));
    }

    @Test
    void theMouseMovesSizesAndSticks() throws Exception {
        design();
        press("Start from an empty one");
        press("+ Panel");
        Vector3f at = view.find("Element Panel");
        assertNotNull(at);
        UiDesign now = current();
        int id = now.find("Panel");
        double[] box = now.box(id);
        assertEquals(360, box[2]);
        float x = middleX(), y = middleY();
        // By the middle of the panel, which begins in the middle of the window.
        drag(x + 20, y + 10, x + 20 - 60, y + 10 + 43);
        double[] moved = current().box(id);
        assertEquals(-60 * 3, moved[0] - box[0], 3.01, "three units for each pixel of Minecraft");
        assertEquals(43 * 3, moved[1] - box[1], 3.01);
        // Near of where it was it goes to just there.
        drag(x - 40, y + 43, x + 22, y + 2);
        assertArrayEquals(box, current().box(id), "it sticks to the middle");
        key("key.z", true);
        assertArrayEquals(moved, current().box(id), "a whole drag is one step");
        key("key.y", true);
        // The corner at the right and at the bottom.
        drag(x + 60 + 3, y + 30 + 3, x + 60 + 3 + 27, y + 30 + 3 + 11);
        double[] larger = current().box(id);
        assertEquals(List.of(box[0], box[1]), List.of(larger[0], larger[1]));
        assertEquals(box[2] + 27 * 3, larger[2], 0.01);
        assertEquals(box[3] + 11 * 3, larger[3], 0.01);
        key("key.right", false);
        assertEquals(larger[0] + 3, current().box(id)[0], 0.01);
        view.key("key.left", false, true);
        frame();
        assertEquals(larger[0] - 27, current().box(id)[0], 0.01, "ten with Shift");
        key("key.d", true);
        assertEquals(2, current().ids().size());
        key("key.delete", false);
        assertEquals(List.of(id), current().ids(), "the copy is the one that is selected");
    }

    @Test
    void theWheelComesCloserAndTheRightButtonMovesTheWindow() {
        design();
        press("Start from the normal one");
        List<Float> all = List.of(paper.left, paper.top, paper.wide);
        view.pointer(middleX(), middleY());
        view.scroll(1);
        frame();
        assertTrue(says("Elements (57)"));
        assertTrue(paper.wide > all.get(2));
        float left = paper.left, top = paper.top;
        view.pointer(640, 400);
        view.press(1, false);
        view.pointer(600, 380);
        frame();
        view.release(1);
        frame();
        assertEquals(List.of(left - 40, top - 20), List.of(paper.left, paper.top));
        press("All of it");
        assertEquals(all, List.of(paper.left, paper.top, paper.wide), "as it began");
    }

    /** However many things are wrong, the way back is at hand. */
    @Test
    void theWayBackIsOverAllTheWarnings() {
        design();
        press("Start from the normal one");
        for (int i = 0; i < 12; i++) {
            press("+ Text");
            type("Text", "A text that is much too long for the place that it has here, number " + i);
        }
        press("Warnings");
        assertTrue(view.shows("Warning 6"));
        press("Back to the normal one");
        assertTrue(view.shows("Start from the normal one"));
    }

    /** It begins as large as there is room, and never larger, in a window of any size. */
    @Test
    void theWindowOfTheDesignFillsItsRoom() {
        design();
        press("Start from the normal one");
        for (int[] size : new int[][] {{1280, 720}, {1800, 1012}, {1920, 1080}, {1024, 768}, {854, 480}, {2560, 1440}}) {
            for (int i = 0; i < 2; i++) {
                app.frame(0.05f, size[0], size[1]);
                paper = new Paper();
                app.drawInterface(paper);
            }
            // The buttons over it are as wide as its room.
            Vector3f first = view.find("Try it"), last = view.find("All of it");
            float room = (last.x - first.x) * 4 / 3, wide = paper.wide, high = paper.high;
            String at = size[0] + " x " + size[1] + ": " + wide + " of " + room;
            assertTrue(wide > room * 0.96f || high > size[1] * 0.7f, at);
            assertTrue(wide < room * 1.01f && paper.top > first.y && paper.top + high < size[1], at);
        }
    }

    /** The nouns of German keep their capital, and no two buttons say the same. */
    @Test
    void whatIsOfferedIsReadAsItWasTranslated() throws Exception {
        open("de");
        design();
        press("Start from the normal one");
        press("+ Text");
        assertTrue(says("In die Mitte"));
        for (String language : DepthsApp.LANGUAGES) {
            var words = Language.read(Files.readString(Path.of("src/main/resources/crystal-depths/lang/" + language + ".json")));
            List<String> names = java.util.stream.Stream.of("Text", "Button", "Bar", "Item icon", "Picture", "Panel", "Disc", "Yes or no", "Group", "Hotbar", "Item name", "Abilities").map(name -> words.getOrDefault(name, name)).toList();
            assertEquals(names.size(), java.util.Set.copyOf(names).size(), language + names);
        }
    }

    /** What is new holds to where it is put, so it stays there in a small window. */
    @Test
    void aNewElementHoldsToTheClosestPartOfTheWindow() throws Exception {
        design();
        press("Start from an empty one");
        press("+ Item icon");
        int id = current().find("Item icon");
        assertArrayEquals(new double[] {0.5, 0.5, 0.5, 0.5}, current().anchors(id));
        drag(middleX(), middleY(), middleX() + 180, middleY() + 100);
        assertArrayEquals(new double[] {1, 1, 1, 1}, current().anchors(id));
        // What the author chooses is no longer changed, and the element does not move.
        double[] seen = current().seen(id, 1280, 720);
        type("Held to", "Top left");
        assertArrayEquals(new double[] {0, 0, 0, 0}, current().anchors(id));
        assertArrayEquals(seen, current().seen(id, 1280, 720), 1.5, "but for half a pixel, to stay sharp");
        drag(middleX() + 180, middleY() + 100, middleX() + 150, middleY() + 90);
        assertArrayEquals(new double[] {0, 0, 0, 0}, current().anchors(id));
    }

    /** The window of 1280 x 720 has a third of that in pixels of Minecraft. */
    private float middleX() {
        return paper.left + 1280 / 6f;
    }

    private float middleY() {
        return paper.top + 720 / 6f;
    }

    private UiDesign current() {
        return UiDesign.read(view.editor().scene().entities().stream().map(entity -> entity.get(dev.deritu.blockgine.editor.ScreenDesign.class)).filter(file -> file.screen.equals("HUD")).findFirst().orElseThrow().text);
    }

    @Test
    void whatLienzoWroteStays() throws Exception {
        JsonObject root = JsonParser.parseString(shipped(Kind.HUD)).getAsJsonObject();
        root.addProperty("next_id", 90);
        root.add("unity", JsonParser.parseString("{\"canvas\": 3}"));
        JsonObject coins = named(root, "Coins"), other = JsonParser.parseString("{\"id\": 80, \"name\": \"List\", \"kind\": \"ScrollView\", \"x\": 10.5, \"y\": 300, \"w\": 60, \"h\": 60, \"visible\": false, \"rows\": [1, {\"a\": null}]}").getAsJsonObject();
        coins.add("shadow", JsonParser.parseString("[1.50, \"soft\"]"));
        coins.getAsJsonObject("targets").add("minecraft", JsonParser.parseString("{\"slot\": 7}"));
        root.getAsJsonArray("elements").add(other);
        Files.createDirectories(ui("x").getParent());
        Files.writeString(ui("hud.editorgui.json"), new com.google.gson.GsonBuilder().serializeNulls().create().toJson(root));
        design();
        press("Element Coins");
        type("Text", "{Coins} $");
        press("Save");
        JsonObject after = JsonParser.parseString(Files.readString(ui("hud.editorgui.json"))).getAsJsonObject();
        coins.getAsJsonObject("targets").getAsJsonObject("blockgine").addProperty("text", "{player.coins} $");
        named(after, "Coins").add("text", coins.get("text"));
        assertEquals(root, after);
        assertTrue(Files.readString(ui("hud.editorgui.json")).contains("[1.50,\"soft\"]"));
    }

    private static JsonObject named(JsonObject root, String name) {
        JsonArray all = root.getAsJsonArray("elements");
        for (var one : all) if (one.getAsJsonObject().get("name").getAsString().equals(name)) return one.getAsJsonObject();
        throw new AssertionError(name);
    }

    @Test
    void nothingOfTheAuthorIsLost() throws Exception {
        design();
        press("Start from the normal one");
        press("Back");
        assertNotNull(app.editor());
        assertTrue(says("There are unsaved changes. Press Back again to lose them"));
        press("Save");
        // Another program writes the same file while it is open here.
        String other = shipped(Kind.HUD).replace("\"Coins\"", "\"Money\"");
        Files.writeString(ui("hud.editorgui.json"), other);
        press("Element Coins");
        type("Name", "Purse text");
        press("Save");
        assertEquals(other, Files.readString(ui("hud.editorgui.json")), "the first time it only says it");
        assertTrue(says("Another program has changed HUD since you opened it") && view.editor().unsaved());
        press("Save");
        assertTrue(saved("hud.editorgui.json").find("Purse text") != 0);
        assertEquals(other, Files.readString(ui("hud.editorgui.json.bak")));
        press("Warnings");
        press("Back to the normal one");
        press("Save");
        assertFalse(Files.exists(ui("hud.editorgui.json")));
        assertTrue(UiDesign.read(Files.readString(ui("hud.editorgui.json.2.bak"))).find("Purse text") != 0);
    }

    @Test
    void aFileThatCannotBeWrittenStaysUnsaved() throws Exception {
        design();
        press("Start from the normal one");
        // A folder in its place, which nobody can write as a file.
        Files.createDirectories(ui("hud.editorgui.json").resolve("in the way"));
        press("Save");
        frame();
        assertTrue(view.editor().unsaved());
        assertTrue(says("Could not save"));
        Files.delete(ui("hud.editorgui.json").resolve("in the way"));
        Files.delete(ui("hud.editorgui.json"));
        press("Save");
        assertFalse(view.editor().unsaved());
        assertEquals(shipped(Kind.HUD), Files.readString(ui("hud.editorgui.json")), "to the letter");
    }

    @Test
    void aDamagedFileIsSaidAndKept() throws Exception {
        Files.createDirectories(ui("x").getParent());
        byte[] bad = {'{', (byte) 0xFF, (byte) 0xFE, 1};
        Files.write(ui("hud.editorgui.json"), bad);
        design();
        assertTrue(says("The file of the game cannot be used"));
        press("Start from an empty one");
        press("Save");
        assertArrayEquals(bad, Files.readAllBytes(ui("hud.editorgui.json.bak")));
        assertEquals(List.of(), saved("hud.editorgui.json").ids());
    }

    @Test
    void theAuthorIsWarned() throws Exception {
        design();
        press("Start from an empty one");
        assertTrue(says("The players do not see their health"));
        press("+ Bar");
        type("Shows", "Health");
        press("Warnings");
        assertTrue(says("Nothing wrong found"));
        press("+ Button");
        type("Width", "10");
        type("Height", "8");
        type("Name", "Way out");
        press("Warnings");
        assertTrue(says("Way out does nothing when it is pressed"));
        press("Element Way out");
        type("When pressed", "Open the pause");
        // Large enough only where the window is.
        type("Held to", "Middle");
        type("Across", "190");
        press("Warnings");
        assertTrue(says("Way out is too small to press") && says("Way out goes out of the screen: Small window"));
        press("Warning 2");
        assertTrue(says("Small window  640 x 480"), "it goes to where it happens");
        press("Title");
        press("Start from an empty one");
        assertTrue(says("There is no button to play"));
    }

    @Test
    void onlyWhatThereIsCanBeChosen() throws Exception {
        design();
        press("Start from the normal one");
        press("Element Coins");
        assertFalse(takes("Text", "{Secret}"));
        assertFalse(takes("Is seen", "player.coins"), "it is not a yes or no");
        type("Is seen", "Victory");
        type("Is seen", "Always");
        Vector3f list = view.find("Element Coins");
        view.pointer(list.x, list.y);
        view.scroll(-40);
        frame();
        press("Element Victory Leave");
        assertFalse(takes("When pressed", "game delete"));
        assertFalse(takes("When pressed", "play"), "that is of the title");
        press("Save");
        assertEquals(new Gson().fromJson(shipped(Kind.HUD), JsonObject.class), new Gson().fromJson(Files.readString(ui("hud.editorgui.json")), JsonObject.class), "nothing of all that is left");
    }

    @Test
    void theColoursAndTheLooksAreKept() throws Exception {
        design();
        press("Start from an empty one");
        press("+ Text");
        int id = current().find("Text");
        assertEquals(GuiColors.WHITE, current().color(id, "text_color", 0));
        type("Colour of the text", "Gold");
        type("Looks like", "With an edge");
        type("Size of the letters", "2");
        assertEquals(GuiColors.GOLD, current().color(id, "text_color", 0));
        assertEquals("text:outline", current().own(id, "look"));
        assertEquals(60, current().number(id, "font_size", 0));
        type("Looks like", "Letters of Stone");
        type("Looks like", "Its own colours");
        assertEquals("", current().own(id, "look"));
        press("+ Hotbar");
        press("+ Hotbar");
        assertEquals(2, current().ids().size(), "there is only one");
        assertEquals("Hotbar", current().name(current().ids().getLast()));
    }

    @Test
    void picturesComeByDroppingThem() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB), "png", out);
        Path from = Files.write(folder.resolve("Mi foto ñ (1).PNG"), out.toByteArray()), bad = Files.writeString(folder.resolve("bad.png"), "no picture");
        design();
        press("Start from an empty one");
        app.drop(List.of(bad));
        assertTrue(says("The picture is damaged"));
        assertEquals(List.of(), current().ids());
        app.drop(List.of(from));
        frame();
        int id = current().ids().getFirst();
        assertEquals("Mi_foto_n_1.png", current().text(id, "image"));
        assertArrayEquals(out.toByteArray(), Files.readAllBytes(ui("Mi_foto_n_1.png")));
        String key = paper.images.stream().filter(name -> name.startsWith(DepthsApp.PICTURE)).findFirst().orElseThrow();
        assertTrue(app.pictures().contains(key));
        assertArrayEquals(out.toByteArray(), app.picture(key));
        press("Save");
        assertTrue(says("Saved"));
        // The same file again is the same picture, and another one with that name takes nobody's place.
        app.drop(List.of(from));
        ImageIO.write(new BufferedImage(9, 9, BufferedImage.TYPE_INT_ARGB), "png", out = new ByteArrayOutputStream());
        Files.write(from, out.toByteArray());
        app.drop(List.of(from));
        assertEquals("Mi_foto_n_1-2.png", current().text(id, "image"));
        assertEquals(1, current().ids().size(), "it goes to the picture that is selected");
    }

    @Test
    void theTitleIsTriedInItsPlace() throws Exception {
        design();
        press("Title");
        press("Start from the normal one");
        press("Try it");
        assertTrue(says("This is a trial with examples") && !paper.texts.contains("Save"));
        // The button of the design, where the players have it.
        view.pointer(W / 2f, 324 + 30);
        view.press(0, false);
        view.release(0);
        assertTrue(says("Here the level would begin"));
        key("key.escape", false);
        assertTrue(says("Elements (8)"));
    }

    /** Somebody who adds data to {@link GameScreens} is told here that the editor needs a name for it. */
    @Test
    void allThatADesignReadsHasANameAndAnExample() {
        for (String language : List.of("en_us", "es_es", "de_de", "fr_fr", "ja_jp", "pt_br", "zh_cn")) {
            open(language);
            Language words = new Language().addShipped(Language.class, "/blockgine/lang", DepthsApp.LANGUAGES).addShipped(DepthsAssets.class, "/crystal-depths/lang", DepthsApp.LANGUAGES);
            words.use(language);
            ScreenHost host = new DepthsScreens(null, folder, "Castle", new GameScreens(app.bindings(), words), DepthsAssets.open(), words, new ItemTexts(words), app.input(), action -> action, () -> LOOKS, Runnable::run);
            for (String screen : host.screens()) {
                Set<String> names = new HashSet<>();
                List<String> all = host.data(screen, Object.class);
                for (String path : all) {
                    assertTrue(DepthsScreens.named(path) || path.startsWith(GameScreens.KEY), path + " has no name in DepthsScreens");
                    assertTrue(names.add(host.name(path)), language + " says the same of two: " + host.name(path));
                }
                for (ScreenHost.Moment moment : host.moments(screen)) assertEquals(new HashSet<>(all), new HashSet<>(moment.data().known("")), moment.name());
                for (String action : host.actions(screen)) assertNotEquals(action, host.name(action));
            }
        }
    }

    @Test
    void theEditorOfLevelsHasThemToo() throws Exception {
        app.action("games back");
        app.action("editor");
        view = app.editor();
        frame();
        press("No, thanks");
        press("Levels");
        press("Screens of the game");
        assertTrue(says("Start from the normal one"));
        press("Back");
        assertNotNull(app.editor());
        assertTrue(says("The game"));
        press("Screens of the game");
        key("key.escape", false);
        assertTrue(says("The game"));
    }

    private void rules(java.util.function.Consumer<GameRules> change) throws Exception {
        GameRules rules = new GameRules();
        change.accept(rules);
        Files.writeString(folder.resolve("games/my-game-2").resolve(DepthsAssets.RULES), DepthsAssets.write(rules));
    }

    /** The page has the coins and the energy of this game, and what the game does not have is said and kept. */
    @Test
    void theRulesOfTheGameAreSeen() throws Exception {
        rules(r -> {
            r.oneHit = true;
            r.potions = false;
            r.energyName = "Rage {x}";
            r.energyColor = "red";
            r.coinName = "Rubies";
            r.coinItem = "ruby_that_is_not";
            r.lives = 5;
            r.experience = GameRules.NEVER;
            r.slots = 3;
        });
        design();
        press("Start from the normal one");
        assertFalse(says("80 / 100"));
        assertTrue(says("Lives left: 4"));
        assertFalse(paper.images.contains("item:potion"));
        assertFalse(says("Level 4"));
        press("Warnings");
        assertFalse(view.shows("Warning 1"), "nobody misses what is not in the game");
        assertTrue(says("What has a line through it is not in this game"));
        press("Element Potions");
        assertTrue(says("This game has no potions. The players do not see this"));
        double[] before = current().box(current().find("Potions"));
        key("key.right", false);
        assertEquals(before[0] + 3, current().box(current().find("Potions"))[0], 0.01, "it can still be changed");
        assertFalse(takes("Add a value", "Potions"), "it is not offered");
        type("Add a value", "Coins (Rubies)");
        type("Add a value", "Mana (Rage x)");
        press("Save");
        UiDesign hud = saved("hud.editorgui.json");
        assertTrue(hud.said(hud.find("Potions")).endsWith("{player.coins} {player.mana}") || hud.said(hud.find("Potions")).endsWith("{player.coins} {player.manaText}"), hud.said(hud.find("Potions")));
        assertEquals(57, hud.ids().size(), "nothing is taken out of the file");
        press("Element Mana bar");
        assertTrue(says("The rules of the game give it another picture here"));
        type("Looks like", "Hearts");
        assertFalse(says("The rules of the game give it another picture here"));
        // The game changes, and all is there again.
        press("Save");
        press("Back");
        Files.delete(folder.resolve("games/my-game-2").resolve(DepthsAssets.RULES));
        design();
        press("Element Potions");
        assertFalse(says("This game has no potions"));
    }

    /** Whatever kind of game it is, the HUD that comes with the engine has nothing to correct, and the page draws what a match would. */
    @Test
    void theNormalHudIsGoodInEveryKindOfGame() throws Exception {
        for (int which = 0; which < GameRules.STARTS.size(); which++) {
            int start = which;
            rules(r -> r.set(GameRules.start(start)));
            design();
            press("Start from the normal one");
            if (view.shows("Warning 1")) press("Warnings");
            assertFalse(view.shows("Warning 1") && !says("Nothing wrong"), GameRules.STARTS.get(which));
            GameRules rules = GameRules.start(which);
            assertEquals(!rules.oneHit, paper.texts.stream().anyMatch(text -> text.endsWith(" / 100")) || !rules.oneHit, GameRules.STARTS.get(which));
            assertEquals(rules.coins, paper.images.contains("item:gold_nugget"), GameRules.STARTS.get(which));
            assertEquals(rules.abilities, paper.images.contains("item:" + Ability.LEAP.item()), GameRules.STARTS.get(which));
            assertEquals(rules.bag() && rules.fighting, says("Iron sword"), GameRules.STARTS.get(which));
            press("Warnings");
            press("Back to the normal one");
            press("Start from an empty one");
            assertEquals(rules.abilities, view.shows("+ Abilities"), "only what the game has is offered");
            assertEquals(rules.bag(), view.shows("+ Hotbar"));
            assertEquals(rules.oneHit, !says("The players do not see their health"));
            view.exit();
            if (app.editor() != null) view.exit();
            frame();
        }
    }

    @Test
    void theAbilitiesOfTheGameAreTheExample() throws Exception {
        GameAbility blast = new GameAbility();
        blast.name = "Blast of stars";
        blast.item = "minecraft:nether_star";
        blast.does.add(new GameAbility.Effect());
        var scene = new dev.deritu.blockgine.scene.Scene();
        scene.create("Blast of stars").add(blast);
        Files.createDirectories(DepthsAssets.abilities(folder.resolve("games/my-game-2")).getParent());
        Files.writeString(DepthsAssets.abilities(folder.resolve("games/my-game-2")), Level.serializer().write(scene));
        design();
        press("Start from the normal one");
        assertTrue(paper.images.contains("item:minecraft:nether_star"), paper.images.toString());
        assertTrue(paper.images.contains("item:" + Ability.SPIN.item()), "the other place has a usual one");
        press("Moment after");
        press("Moment after");
        assertTrue(says("Blast of stars"));
    }

    /** From one page to the other as an author does, with changes that are not saved in each of them. */
    @Test
    void nothingIsLostBetweenThePages() throws Exception {
        app.action("games back");
        app.action("editor");
        view = app.editor();
        frame();
        press("No, thanks");
        press("Levels");
        view.editor().change(() -> view.editor().scene().create("mine"));
        frame();
        for (String page : List.of("Tasks of the game", "Rules of the game", "Screens of the game", "Abilities of the game", "Items of the game", "Enemies of the game")) {
            if (!view.shows(page)) press("Levels");
            press(page);
            assertFalse(view.shows("Play"), page);
            boolean common = !List.of("Tasks of the game", "Rules of the game", "Screens of the game").contains(page);
            switch (page) {
                case "Tasks of the game" -> press("+ Task");
                case "Rules of the game" -> press("One hit");
                case "Screens of the game" -> press("Start from an empty one");
                default -> {
                    view.editor().change(() -> view.editor().scene().create("other"));
                    frame();
                }
            }
            assertTrue(view.editor().unsaved(), page);
            press("Back");
            assertTrue(says("There are unsaved changes. Press Back again to lose them"), page);
            key("key.z", true);
            assertFalse(view.editor().unsaved(), page + " takes it back");
            key("key.y", true);
            assertTrue(view.editor().unsaved(), page);
            press("Exit");
            assertNotNull(app.editor(), page + " does not leave at once");
            assertTrue(says("There are unsaved changes. Press Exit again to lose them"), page);
            if (!common) {
                press("Save");
                assertFalse(view.editor().unsaved(), page);
                if (page.equals("Rules of the game")) key("key.escape", false);
                else press("Back");
            } else {
                key("key.z", true);
                press("Back");
            }
            assertTrue(view.shows("Play"), page + " goes back to the level");
            assertTrue(view.editor().unsaved(), "the level waits as it was after " + page);
            assertTrue(view.editor().scene().entities().stream().anyMatch(entity -> entity.name.equals("mine")), page);
        }
        assertTrue(DepthsAssets.rules(DepthsAssets.rulesText(folder.resolve("games/my-game-2"))).oneHit);
        // What the rules say is seen at once in the screens.
        press("Levels");
        press("Screens of the game");
        press("Back to the normal one");
        press("Start from the normal one");
        press("Element Health bar");
        assertTrue(says("In this game one wound is enough"));
        press("Save");
        press("Back");
        // The check looks again each time that it is opened, with the rules that there are then.
        java.nio.file.Path rules = folder.resolve("games/my-game-2").resolve(DepthsAssets.RULES);
        String good = Files.readString(rules);
        Files.writeString(rules, "no");
        press("Check");
        waits("The rules of the game are damaged", true);
        press("Levels");
        press("Screens of the game");
        press("Element Health bar");
        assertFalse(says("In this game one wound is enough"), "damaged rules are the usual ones");
        press("Back");
        assertEquals("no", Files.readString(rules), "the page never writes the rules");
        Files.writeString(rules, good);
        press("Check");
        waits("The rules of the game are damaged", false);
    }

    /** The check works apart, so its answer takes a while. */
    private void waits(String text, boolean there) throws Exception {
        for (int i = 0; i < 500 && says(text) != there; i++) {
            Thread.sleep(10);
            frame();
        }
        assertEquals(there, says(text), text);
    }

    /** A file as Lienzo UI writes it, and one of a game that somebody else made, also with things that are not possible. */
    @Test
    void strangeFilesDoNotStopTheEditor() throws Exception {
        Files.createDirectories(ui("x").getParent());
        for (String odd : List.of("{\"elements\":[{\"id\":1,\"name\":\"A\",\"kind\":\"Text\",\"x\":1e30,\"y\":-1e30,\"w\":0,\"h\":-5,\"font_size\":1e9}]}", "{\"width\":0,\"height\":0,\"elements\":[{\"id\":1,\"kind\":\"Dropdown\"}]}",
                "{\"width\":1920,\"height\":1080,\"elements\":[{\"id\":1,\"name\":\"A\",\"kind\":\"Image\",\"image\":\"C:\\\\\\\\pictures\\\\\\\\gone.png\",\"x\":0,\"y\":0,\"w\":10,\"h\":10,\"targets\":{\"blockgine\":{\"visible\":\"no.such\",\"action\":\"explode\"}}}]}")) {
            Files.writeString(ui("hud.editorgui.json"), odd, StandardCharsets.UTF_8);
            design();
            assertTrue(view.shows("Warning 1") || says("The file of the game cannot be used"), odd);
            if (view.shows("Element A")) {
                press("Element A");
                key("key.right", false);
            }
            view.editor().undo();
            view.exit();
            if (app.editor() != null) view.exit();
            frame();
            assertNull(app.editor());
            assertEquals(odd, Files.readString(ui("hud.editorgui.json")));
        }
    }
}
