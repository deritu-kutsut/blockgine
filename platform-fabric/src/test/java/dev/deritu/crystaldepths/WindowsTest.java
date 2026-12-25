package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.logic.Cutscene;
import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.Tasks;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.ui.Bindings;
import dev.deritu.blockgine.ui.GuiSprites;
import dev.deritu.blockgine.ui.UiView;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.PlayerKey;
import dev.deritu.blockgine.net.TcpConnection;
import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.constant.ClassDesc;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Every window with the pictures and the font of the real Minecraft. With -Psheets=folder they are saved, to look at them. */
class WindowsTest {
    private static final String SHEETS = System.getProperty("blockgine.sheets");
    private static final int[][] SIZES = {{1280, 720}, {2560, 1440}};

    @TempDir
    Path folder;
    private DepthsApp app;
    private String code = "en";
    private int width = 1280, height = 720;
    private final Map<String, Float> small = new TreeMap<>();

    @AfterEach
    void close() {
        if (app != null) app.close();
    }

    private void open() throws IOException {
        if (app != null) app.close();
        Progress progress = new Progress();
        Bag bag = Bag.start(true);
        for (String id : List.of("diamond_helmet", "iron_chestplate", "bow", "golden_apple", "enchanted_golden_apple", "snowball", "stone", "shield", "nether_star", "potion")) bag.add(Goods.of(id), Goods.of(id).stack);
        progress.bag = bag.text();
        progress.coins = 1250;
        progress.potions = 3;
        Files.createDirectories(folder.resolve("saves"));
        Files.writeString(folder.resolve("saves/progress.json"), new com.google.gson.Gson().toJson(progress));
        app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder, "Ana", code, () -> {});
        app.canTrace(true);
    }

    private void draw(String name) throws IOException {
        app.frame(0.034f, width, height);
        MinecraftPainter painter = new MinecraftPainter(width, height);
        app.drawInterface(painter);
        done(name, painter);
    }

    private void done(String name, MinecraftPainter painter) throws IOException {
        assertEquals(List.of(), painter.missing, name);
        painter.squeezed.forEach((text, left) -> small.merge(code + " " + name + ": " + text, left, Math::min));
        if (SHEETS != null) painter.save(Path.of(SHEETS, name + "-" + code + "-" + height + ".png"));
    }

    private void point(String label) {
        Board.Area area = app.items.hots().stream().filter(hot -> hot.label().equals(label)).findFirst().orElseThrow().area();
        app.pointer(area.x() + area.width() / 2, area.y() + area.height() / 2);
    }

    private void jar(String name, String permissions, String main) throws IOException {
        Files.createDirectories(folder.resolve("plugins"));
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(folder.resolve("plugins/" + name + ".jar")))) {
            out.putNextEntry(new ZipEntry("blockgine-plugin.json"));
            out.write(("{\"id\":\"" + name + "\",\"name\":\"The " + name + " one\",\"version\":\"1.0\",\"engine\":\"0.1\",\"main\":\"" + main + "\",\"permissions\":[" + permissions + "]}").getBytes(StandardCharsets.UTF_8));
            out.putNextEntry(new ZipEntry("Main.class"));
            out.write(ClassFile.of().build(ClassDesc.of("Main"), type -> {}));
        }
    }

    /** With all that one can ask for, whether it is contained is read without looking for it. */
    @Test
    void thePluginsSayWhetherTheyAreContained() throws Exception {
        jar("a-contained", "\"IMPORTERS\",\"EVENTS\",\"READ_ASSETS\",\"COMPONENTS\",\"GAMES\"", "Main");
        jar("b-free", "\"IMPORTERS\",\"EVENTS\",\"READ_ASSETS\",\"COMPONENTS\",\"GAMES\",\"FULL_ACCESS\"", "Main");
        jar("c-refused", "", "Other");
        for (String language : List.of("en", "de", "es", "fr", "pt_br")) {
            code = language;
            for (int[] size : SIZES) {
                width = size[0];
                height = size[1];
                open();
                app.action("plugins");
                draw("plugin-contained");
                app.key("key.down", false);
                draw("plugin-free");
                app.key("key.down", false);
                draw("plugin-refused");
            }
        }
    }

    @Test
    void everyWindowIsOfMinecraft() throws Exception {
        for (String language : List.of("en", "de", "es", "fr", "pt_br")) {
            code = language;
            for (int[] size : SIZES) {
                width = size[0];
                height = size[1];
                open();
                app.pointer(width / 2f, height * 0.42f);
                draw("menu");
                app.action("games");
                draw("games");
                app.action("game create");
                draw("naming");
                app.action("game name save");
                app.action("levels");
                draw("levels");
                app.action("levels back");
                app.action("games back");
                app.action("plugins");
                draw("plugins");
                app.action("plugins back");
                app.action("coop");
                app.address("192.168.1.20:25580");
                app.action("join");
                draw("coop");
                app.action("coop back");
                app.action("editor");
                draw("editor");
                script();
                scene();
                talk();
                blueprint();
                building();
                draw("building");
                app.close();
                open();
                app.action("collection");
                draw("collection");
                point("item 1");
                draw("collection-item");
                app.back();
                app.action("continue");
                for (int i = 0; i < 400 && !app.items.bag.known(); i++) {
                    app.frame(0.034f, width, height);
                    Thread.sleep(3);
                }
                app.items.found(Goods.of("netherite_sword"));
                draw("hud");
                app.key("key.i", false);
                draw("bag");
                point("slot 0");
                draw("bag-item");
                app.key("key.i", false);
                app.back();
                draw("pause");
                app.action("leave");
                app.host(null, java.net.InetAddress.getLoopbackAddress(), 0);
                for (int i = 0; i < 400 && app.session() == null; i++) {
                    app.frame(0.034f, width, height);
                    Thread.sleep(3);
                }
                draw("hosting");
                app.back();
                draw("invite");
                app.back();
                company();
                app.close();
                for (String end : List.of("", "game.won", "game.lost")) everything(end);
            }
        }
        // Under half of its size nobody can read it.
        small.values().removeIf(left -> left > 0.5f);
        assertEquals(Map.of(), small);
    }

    /** Where it is chosen, where it is changed, where a guest or a fixed level only says it, and what is offered to whoever cannot go on. */
    @Test
    void theDifficultyIsChosenAndOffered() throws Exception {
        for (String language : List.of("en", "de", "es", "fr", "pt_br")) {
            code = language;
            for (int[] size : new int[][] {{1280, 720}, {2560, 1440}, {960, 720}}) {
                width = size[0];
                height = size[1];
                open();
                String at = width == 960 ? "small-" : "";
                Path scenes = Files.createDirectories(folder.resolve("project/scenes"));
                dev.deritu.blockgine.scene.Scene level = Level.blank(1);
                var door = Rooms.of(level).entrance(0);
                var enemy = level.create("foe");
                enemy.transform.position.set(door.x + 2, 0, door.z);
                Foe foe = enemy.add(new Foe());
                foe.damage = 900;
                foe.range = 30;
                foe.shoots = true;
                Goal goal = level.create("goal").add(new Goal());
                goal.lives = 3;
                Files.writeString(scenes.resolve("one.scene.json"), Level.serializer().write(level));
                goal.difficulty = "hard";
                enemy.transform.position.x += 8;
                Files.writeString(scenes.resolve("two.scene.json"), Level.serializer().write(level));
                app.action("new game");
                draw(at + "difficulty-new");
                app.back();
                app.action("levels");
                draw(at + "difficulty-levels");
                app.key("key.down", false);
                for (int i = 0; i < 100; i++) {
                    app.frame(0.034f, width, height);
                    Thread.sleep(1);
                }
                draw(at + "difficulty-fixed");
                app.action("level play");
                until("the match", () -> app.view() != null && stat(app, "health") > 0);
                app.back();
                draw(at + "difficulty-fixed-paused");
                app.action("leave");
                app.key("key.up", false);
                app.action("level play");
                until("three falls", () -> stat(app, "stuck") > 0);
                draw(at + "difficulty-stuck");
                until("the end", () -> stat(app, "lost") > 0);
                draw(at + "difficulty-lost");
                app.action("leave");
                app.action("levels back");
                app.host(null, java.net.InetAddress.getLoopbackAddress(), 0);
                until("a match for others", () -> app.view() != null && stat(app, "health") > 0);
                app.back();
                app.action("difficulty");
                until("hard", () -> stat(app, "difficulty") > 0);
                draw(at + "difficulty-hosting");
                app.close();
                Files.writeString(folder.resolve("saves/statistics.json"), "{\"depths\":{\"0\":{\"cleared\":12,\"falls\":30,\"best\":3725,\"easy\":301,\"hard\":4000},\"41\":{\"cleared\":1,\"falls\":3,\"best\":725}}}");
                app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder, "Ana", code, () -> {});
                app.action("statistics");
                app.frame(0.034f, width, height);
                app.key("key.right", false);
                draw(at + "difficulty-records");
                Files.delete(folder.resolve("saves/statistics.json"));
            }
        }
        small.values().removeIf(left -> left > 0.5f);
        assertEquals(Map.of(), small);
    }

    private void until(String what, java.util.function.BooleanSupplier done) throws InterruptedException {
        for (int i = 0; i < 1500 && !done.getAsBoolean(); i++) {
            app.frame(0.034f, width, height);
            Thread.sleep(2);
        }
        assertTrue(done.getAsBoolean(), code + ": " + what);
    }

    /** What a player is, what each one can do in the match and what the experience gives. */
    @Test
    void theHeroesAreChosenAndGetBetter() throws Exception {
        for (String language : List.of("en", "de", "es", "fr", "pt_br")) {
            code = language;
            for (int[] size : SIZES) {
                width = size[0];
                height = size[1];
                open();
                app.pointer(width / 2f, height * 0.42f);
                app.action("new");
                until("the choice", () -> app.view() != null && stat(app, "choose") > 0);
                // The one of the last time is marked.
                for (int i = 0; i < HeroKind.ALL.size(); i++) app.key("key.up", false);
                for (int i = 0; i < HeroKind.ALL.size(); i++) {
                    draw("hero-" + (i + 1));
                    app.key("key.down", false);
                }
                app.back();
                draw("hero-paused");
                app.back();
                app.key("key.enter", false);
                until("a guardian", () -> stat(app, "ability1") > 0);
                assertEquals(0, stat(app, "choose"));
                app.close();
                Progress progress = new Progress();
                progress.heroes = true;
                progress.hero = "Mage";
                progress.growth = "600;clarity 2;haste 1";
                progress.seed = 5L;
                Files.writeString(folder.resolve("saves/progress.json"), new com.google.gson.Gson().toJson(progress));
                app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder, "Ana", code, () -> {});
                app.action("continue");
                until("the match", () -> app.view() != null && stat(app, "boons") > 0 && app.view().time() > 5);
                app.input().press("key.v");
                until("it rests", () -> stat(app, "rest2") > 0);
                app.input().release("key.v");
                draw("hero-match");
                app.back();
                draw("boons-paused");
                app.back();
                app.input().press("key.u");
                until("the improvements", () -> app.heroes.improving());
                app.input().release("key.u");
                draw("boons");
                float before = stat(app, "boons");
                app.key("key.2", false);
                until("one less", () -> stat(app, "boons") == before - 1);
            }
        }
        small.values().removeIf(left -> left > 0.5f);
        assertEquals(Map.of(), small);
    }

    /** Somebody with a lot to say, in a level of its own, and what is asked for. */
    @Test
    void conversationsAndTasksAreOfMinecraft() throws Exception {
        for (String language : List.of("en", "de", "es", "fr", "pt_br")) {
            code = language;
            // Also the smallest window that Minecraft makes room for.
            for (int[] size : new int[][] {{1280, 720}, {2560, 1440}, {960, 720}}) {
                width = size[0];
                height = size[1];
                open();
                app.action("games");
                app.action("game create");
                app.gameName("Town");
                app.action("game name save");
                try (var games = Files.list(folder.resolve("games")); var scenes = Files.list(games.max(java.util.Comparator.comparing(p -> p.toFile().lastModified())).orElseThrow().resolve("scenes"))) {
                    Files.writeString(scenes.findFirst().orElseThrow(), Level.serializer().write(town()));
                }
                app.action("levels");
                app.action("level play");
                String at = width == 960 ? "small-" : "";
                until("the match", () -> app.view() != null && app.view().time() > 4 && stat(app, "speaker") > 0);
                draw(at + "talk-hint");
                app.input().press("key.e");
                until("the words", () -> app.items.name().equals("TALK"));
                app.input().release("key.e");
                draw(at + "talk");
                point("Answer 2");
                draw(at + "talk-over");
                app.key("key.1", false);
                until("the next words", () -> stat(app, "talkLine") == 2);
                draw(at + "talk-end");
                app.back();
                until("the end", () -> !app.items.isOpen());
                draw(at + "talk-task");
                app.key("key.j", false);
                draw(at + "tasks");
                app.back();
                app.back();
                draw(at + "tasks-paused");
            }
        }
        small.values().removeIf(left -> left > 0.5f);
        assertEquals(Map.of(), small);
    }

    /** The game that comes with the engine: its levels, its first scene and its tasks. */
    @Test
    void theAdventureIsSeen() throws Exception {
        for (String language : List.of("en", "de", "es", "fr", "pt_br")) {
            code = language;
            for (int[] size : new int[][] {{1280, 720}, {2560, 1440}, {960, 720}}) {
                width = size[0];
                height = size[1];
                open();
                String at = width == 960 ? "small-" : "";
                app.action("story");
                until("the levels", app::choosing);
                draw(at + "story-first");
                app.key("key.down", false);
                draw(at + "story-levels");
                app.key("key.up", false);
                app.action("level play");
                until("the first line", () -> app.view() != null && stat(app, "scene") > 0 && stat(app, "sceneTime") > 3);
                draw(at + "story-scene");
                for (int i = 0; i < 400 && (app.session().client().stats().containsKey("scene") || app.view().time() < 6); i++) {
                    if (i % 20 == 5) app.input().press("key.e");
                    if (i % 20 == 10) app.input().release("key.e");
                    app.frame(0.034f, width, height);
                    Thread.sleep(2);
                }
                draw(at + "story-start");
                app.key("key.j", false);
                draw(at + "story-tasks");
            }
        }
        small.values().removeIf(left -> left > 0.5f);
        assertEquals(Map.of(), small);
    }

    /** The longest name of a level, when it begins and under the bar of a boss. */
    @Test
    void aLongNameOfALevelHasRoom() throws Exception {
        for (String language : List.of("en", "de", "es", "fr", "pt_br", "ja", "zh_cn")) {
            code = language;
            for (int[] size : new int[][] {{1280, 720}, {960, 720}}) {
                width = size[0];
                height = size[1];
                open();
                String at = width == 960 ? "small-" : "";
                app.action("story");
                until("the levels", app::choosing);
                draw(at + "story-first");
                for (int i = 0; i < 3; i++) app.key("key.up", false);
                for (int i = 0; i < 3; i++) app.key("key.down", false);
                app.action("level play");
                until("the last level", () -> app.view() != null && app.view().time() > 0.3f && !app.session().client().stats().isEmpty());
                draw(at + "story-last");
                app.autoplay();
                for (int i = 0; i < 9000 && (stat(app, "boss") < 0 || app.session().client().stats().containsKey("scene")); i++) app.frame(0.034f, width, height);
                assertTrue(stat(app, "boss") > 0, "the Listener is not there");
                for (int i = 0; i < 100; i++) app.frame(0.034f, width, height);
                draw(at + "story-boss");
            }
        }
        small.values().removeIf(left -> left > 0.5f);
        assertEquals(Map.of(), small);
    }

    private static dev.deritu.blockgine.scene.Scene town() {
        var level = Level.blank(2);
        var start = Rooms.of(level).entrance(0);
        var mira = level.create("Mira");
        mira.transform.position.set(start.x, 0, start.z + 1.6f);
        mira.transform.scale.set(1.3f);
        mira.add(new dev.deritu.blockgine.scene.ModelRenderer()).model = dev.deritu.blockgine.minecraft.MobFiles.model("villager_librarian");
        Talker who = mira.add(new Talker());
        who.name = "Mira, who keeps the books of the town";
        Talker.Line hello = new Talker.Line(1, "Good morning. I have been in this library for forty years, and nobody has ever asked for the book of the crystal. Do you know why? Because whoever looks for it does not come back, and whoever comes back does not want to read any more. Take care down there, and bring me back what I ask you for, will you?");
        hello.begins = true;
        hello.answers.add(new Talker.Answer("I will bring it, if there is something for me", 2));
        hello.answers.add(new Talker.Answer("", 2));
        hello.answers.add(new Talker.Answer("What is that book about, and who wrote it before the town was here?", 2));
        hello.answers.add(new Talker.Answer("", 0));
        Talker.Line work = new Talker.Line(2, "Good.");
        work.does.add(new Talker.Deed(Talker.Deed.Kind.START, "book", 1));
        work.does.add(new Talker.Deed(Talker.Deed.Kind.START, "rats", 1));
        work.does.add(new Talker.Deed(Talker.Deed.Kind.START, "old", 1));
        work.does.add(new Talker.Deed(Talker.Deed.Kind.FINISH, "old", 1));
        who.lines.addAll(List.of(hello, work));
        Tasks tasks = level.create("Tasks").add(new Tasks());
        Tasks.Task rats = new Tasks.Task("rats", "The cellar of the old library", new Tasks.Step(Tasks.Kind.SIGNAL, "Look for the key of the cellar", "", 1), new Tasks.Step(Tasks.Kind.DEFEAT, "Defeat the zombies that are in the cellar", "minion", 12));
        rats.text = "Something moves under the floor at night, and Mira cannot sleep.";
        rats.coins = 120;
        rats.item = "iron_chestplate";
        tasks.tasks.add(new Tasks.Task("book", "A book", new Tasks.Step(Tasks.Kind.BRING, "Bring the book", "book", 1)));
        tasks.tasks.add(rats);
        tasks.tasks.add(new Tasks.Task("old", "Good morning", new Tasks.Step(Tasks.Kind.SIGNAL, "Say hello", "", 1)));
        return level;
    }

    /** What was pressed on a gamepad, for one frame. */
    private final boolean[] held = new boolean[dev.deritu.blockgine.input.Pad.Button.values().length];
    private float stick;

    private void pad(dev.deritu.blockgine.input.Pad.Button button) {
        held[button.ordinal()] = true;
        app.frame(0.034f, width, height);
        app.drawInterface(new MinecraftPainter(width, height));
        held[button.ordinal()] = false;
        app.frame(0.034f, width, height);
    }

    /** The controls, the volumes and what helps to see, and the same windows without a mouse. */
    @Test
    void theOptionsAndTheGamepadAreOfMinecraft() throws Exception {
        for (String language : List.of("en", "de", "es", "fr", "pt_br")) {
            code = language;
            for (int[] size : SIZES) {
                width = size[0];
                height = size[1];
                open();
                app.action("options");
                draw("options");
                app.action("controls");
                draw("controls");
                app.settingsWindow.scroll(-6);
                draw("controls-more");
                app.settingsWindow.scroll(-60);
                draw("controls-end");
                app.settingsWindow.scroll(60);
                app.input().choose("dodge", false, "key.f");
                draw("controls-same");
                var spot = app.spots().stream().filter(each -> each.name().endsWith("key:left")).findFirst().orElseThrow();
                app.click(spot.middleX(), spot.middleY());
                app.released();
                draw("controls-waiting");
                app.input().choose("dodge", false, null);
                app.back();
                app.back();
                app.action("sounds");
                draw("sounds");
                app.action("accessibility");
                draw("access");
                app.back();
                app.back();
                app.pad(state -> {
                    System.arraycopy(held, 0, state.down, 0, held.length);
                    state.rightX = stick;
                    return true;
                });
                pad(dev.deritu.blockgine.input.Pad.Button.DOWN);
                draw("pad-menu");
                app.action("controls");
                draw("pad-controls");
                app.back();
                app.action("coop");
                app.typing.open("192.168.1.20", 300, text -> {});
                pad(dev.deritu.blockgine.input.Pad.Button.DOWN);
                draw("pad-letters");
                app.back();
                app.back();
                app.action("continue");
                for (int i = 0; i < 400 && !app.items.bag.known(); i++) {
                    app.frame(0.034f, width, height);
                    Thread.sleep(3);
                }
                stick = 0.7f;
                for (int i = 0; i < 150; i++) app.frame(0.034f, width, height);
                draw("pad-hud");
                stick = 0;
                pad(dev.deritu.blockgine.input.Pad.Button.BACK);
                for (int i = 0; i < 3; i++) pad(dev.deritu.blockgine.input.Pad.Button.RIGHT);
                draw("pad-bag");
                app.back();
                // The largest texts, with the keys of the keyboard again.
                app.action("accessibility");
                for (int i = 0; i < 2; i++) {
                    app.frame(0.034f, width, height);
                    app.drawInterface(new MinecraftPainter(width, height));
                    app.settingsWindow.board.hots().stream().filter(hot -> hot.label().equals("choice:texts")).findFirst().orElseThrow().action().run();
                }
                app.back();
                app.key("key.w", false);
                draw("hud-larger");
                app.back();
                app.action("options");
                draw("pause-options");
                stick = 0;
            }
        }
        small.values().removeIf(left -> left > 0.5f);
        assertEquals(Map.of(), small);
    }

    /** The report before and after it is saved, and what is said when something cannot be used. The longest texts of the menu are there. */
    @Test
    void theReportAndWhatCannotBeUsedAreSeen() throws Exception {
        for (String language : List.of("en", "de", "es", "fr", "pt_br", "ja", "zh_cn")) {
            code = language;
            for (int[] size : SIZES) {
                width = size[0];
                height = size[1];
                open();
                app.opener(path -> {});
                app.action("options");
                app.canTrace(false);
                for (String why : List.of(DepthsApp.RAYS_OF_VULKAN, DepthsApp.RAYS_WITHOUT_VULKAN, DepthsApp.RAYS_OF_CARD)) {
                    app.noRays(why);
                    draw("norays-" + why.length());
                }
                app.canTrace(true);
                app.action("report");
                draw("report");
                var save = app.spots().stream().filter(spot -> spot.name().endsWith("Save the report")).findFirst().orElseThrow();
                app.click(save.middleX(), save.middleY());
                app.released();
                for (int i = 0; i < 2000 && app.spots().stream().noneMatch(spot -> spot.name().endsWith("Open the folder")); i++) {
                    draw("report-saving");
                    Thread.sleep(2);
                }
                draw("report-saved");
                app.back();
                app.pad(new dev.deritu.blockgine.input.Pad() {
                    @Override
                    public boolean read(State state) {
                        return false;
                    }

                    @Override
                    public Trouble trouble() {
                        return Trouble.UNKNOWN;
                    }
                });
                app.action("controls");
                draw("controls-unknown");
                app.back();
                app.back();
                for (String why : List.of(TcpConnection.SILENT, TcpConnection.OTHER_GAME)) {
                    app.message = app.language().tr("Could not connect: {0}", app.language().tr(why));
                    draw("cannot-" + why.length());
                    app.action("coop");
                    draw("cannot-coop-" + why.length());
                    app.back();
                }
                app.host(null, java.net.InetAddress.getLoopbackAddress(), 0);
                for (int i = 0; i < 1500 && app.scene() == null; i++) {
                    app.frame(0.034f, width, height);
                    Thread.sleep(3);
                }
                app.raysFailed();
                for (int i = 0; i < 3; i++) app.frame(0.034f, width, height);
                app.key("key.enter", false);
                for (int i = 0; i < 90; i++) app.frame(0.034f, width, height);
                draw("rays-failed");
                app.back();
                app.message = app.language().tr("Copied. If nobody can join, let Java through the firewall of this computer. For somebody outside your home, open TCP port {0} in your router too", 7777);
                draw("pause-copied");
                app.back();
            }
        }
        small.values().removeIf(left -> left > 0.5f);
        assertEquals(Map.of(), small);
    }

    /** Somebody joins, and both write and mark. */
    private void company() throws Exception {
        try (DepthsSession guest = DepthsSession.join(DepthsAssets.open(), TcpConnection.connect(app.session().invitation(), PlayerKey.random(), 2000), "MaximilianLongName", "", null)) {
            GameClient other = guest.client();
            Runnable both = () -> {
                app.frame(0.034f, width, height);
                guest.update(0.034f, () -> other.input(1, 0, 1, other.stats().containsKey("choose") ? Orders.order(Orders.HERO, 3, 0) : 0));
                try {
                    Thread.sleep(2);
                } catch (InterruptedException e) {
                    throw new AssertionError(e);
                }
            };
            for (int i = 0; i < 3000 && (app.session().client().members().size() < 2 || other.members().size() < 2 || other.stats().isEmpty() || other.stats().containsKey("choose")); i++) both.run();
            // The host still chooses, and sees what the other is.
            for (int i = 0; i < 30; i++) both.run();
            draw("hero-others");
            app.action("hero take");
            for (int i = 0; i < 3000 && stat(app, "choose") > 0; i++) both.run();
            other.say("Hello! Follow me, there is a chest behind the second door and I have a potion for you");
            app.key("key.t", false);
            app.say("On my way");
            app.pointer(width * 0.6f, height * 0.4f);
            app.input().press("key.r");
            var me = app.session().client().entities().get(app.session().client().player());
            other.mark(0, me.x() + 12, me.y(), me.z() - 30);
            for (int i = 0; i < 12; i++) both.run();
            assertEquals(2, app.company.shownMarks().size());
            draw("company");
            app.key("key.t", false);
            draw("company-chat");
            for (boolean removes : new boolean[] {false, true}) {
                float[] at = app.company.button(other.player(), removes);
                app.pointer(at[0], at[1]);
                draw(removes ? "company-remove" : "company-mute");
            }
            app.back();
        }
    }

    private void draws(DepthsApp whose, String name) throws IOException {
        DepthsApp mine = app;
        app = whose;
        try {
            for (int[] size : SIZES) {
                width = size[0];
                height = size[1];
                draw(name);
            }
        } finally {
            app = mine;
        }
    }

    private static float stat(DepthsApp whose, String name) {
        return whose.session() == null ? 0 : whose.session().client().stats().getOrDefault(name, 0f);
    }

    private void until(String what, DepthsApp guest, java.util.function.BooleanSupplier done) throws InterruptedException {
        for (int i = 0; i < 9000 && !done.getAsBoolean(); i++) {
            app.frame(0.034f, width, height);
            guest.frame(0.034f, width, height);
            Thread.sleep(1);
        }
        assertTrue(done.getAsBoolean(), code + ": " + what);
    }

    /** The first room, with something deadly from wall to wall on the way to the east. */
    private static dev.deritu.blockgine.asset.AssetDatabase deadly() {
        var level = Level.blank(1);
        var place = level.create("deadly");
        place.transform.position.set(12, 0, 8);
        var hazard = place.add(new dev.deritu.blockgine.logic.Hazard());
        hazard.width = 4;
        hazard.depth = 40;
        hazard.height = 4;
        hazard.damage = 1000;
        return playing(level);
    }

    /** The files of the game with another level. */
    private static dev.deritu.blockgine.asset.AssetDatabase playing(dev.deritu.blockgine.scene.Scene level) {
        byte[] file = Level.serializer().write(level).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var assets = DepthsAssets.open();
        var original = dev.deritu.blockgine.asset.AssetDatabase.classpath(DepthsAssets.class, "/crystal-depths");
        assets.mount(DepthsAssets.NAMESPACE, path -> DepthsAssets.id(path).toString().equals(Level.SCENE) ? file : original.read(path));
        return assets;
    }

    /** With the key that dives, in a pool over the start. */
    @Test
    void theAirUnderWaterIsSeen() throws Exception {
        var level = Level.blank(1);
        var pool = level.create("pool");
        pool.transform.position.set(6, 0, 8);
        var water = pool.add(new dev.deritu.blockgine.logic.Liquid());
        water.width = 14;
        water.depth = 20;
        water.height = 4;
        app = new DepthsApp(playing(level), (name, volume, pitch, pan) -> {}, folder.resolve("air"), "Ana", "en", () -> {});
        app.host(new Progress(), java.net.InetAddress.getLoopbackAddress(), 0);
        until("the match", app, () -> app.session() != null && app.view() != null && stat(app, "health") > 0);
        until("the surface", app, () -> !app.stats().containsKey("air") && app.view().waters.sunk == 0);
        draws(app, "swimming");
        app.input().press("key.b");
        until("a breath", app, () -> app.stats().getOrDefault("air", 1f) < 0.68f);
        assertTrue(app.view().waters.sunk > 0.9f);
        draws(app, "diving");
        app.input().release("key.b");
        until("air", app, () -> !app.stats().containsKey("air"));
    }

    private static <T extends dev.deritu.blockgine.scene.Component> T put(dev.deritu.blockgine.scene.Scene level, float x, float z, T component) {
        var entity = level.create("thing");
        entity.transform.position.set(x, 0, z);
        return entity.add(component);
    }

    /** The counter of each kind of goal, what is defended and the way to the next checkpoint. */
    @Test
    void theGoalsAreSeen() throws Exception {
        for (String language : List.of("en", "de", "es", "fr", "pt_br")) {
            code = language;
            for (String kind : List.of("Defend", "Race", "Collect")) {
                var level = Level.blank(1);
                level.all(Spawner.class).stream().filter(spawner -> spawner.kind.equals("altar")).toList().forEach(altar -> altar.entity().remove());
                Goal goal = put(level, 0, 0, new Goal());
                goal.kind = kind;
                goal.lives = 3;
                goal.seconds = kind.equals("Defend") ? 0 : 600;
                goal.rest = 1;
                Goal.Wave wave = new Goal.Wave();
                wave.howMany = 9;
                goal.waves.add(wave);
                put(level, 12, 4, new WavePlace());
                for (int i = 0; i < 4; i++) put(level, 4 + 4 * i, 12, new Guarded()).name = i == 0 ? "" : i == 1 ? "The bell" : "The beacon of the northern lighthouse";
                put(level, 8, 5, new Checkpoint());
                put(level, -60, 5, new Checkpoint()).order = 2;
                for (int i = 0; i < 12; i++) put(level, 14, 3 + i, new Pickup()).coins = 40;
                app = new DepthsApp(playing(level), (name, volume, pitch, pan) -> {}, folder.resolve(kind + code), "Ana", code, () -> {});
                app.host(new Progress(), java.net.InetAddress.getLoopbackAddress(), 0);
                until("the match", app, () -> app.session() != null && app.view() != null && stat(app, "health") > 0 && app.view().time() > 4.5f);
                draws(app, "goal-" + kind.toLowerCase(java.util.Locale.ROOT));
                app.close();
            }
        }
        small.values().removeIf(left -> left > 0.5f);
        assertEquals(Map.of(), small);
    }

    /** The panel to begin a level from an example, and the first moment of each one. The examples need the blocks of Minecraft, which only the game has. */
    @Test
    void theExamplesAreSeen() throws Exception {
        for (String language : List.of("en", "de", "es", "fr", "pt_br")) {
            code = language;
            app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder.resolve("samples-" + code), "Ana", code, () -> {});
            app.action("editor");
            app.editor().key("key.s", true, false);
            draw("levels-offer");
            press("No, thanks");
            press("Levels");
            for (int[] size : List.of(new int[] {854, 480}, new int[] {960, 720}, SIZES[0], SIZES[1], new int[] {1280, 600})) {
                width = size[0];
                height = size[1];
                // The panel sees in one picture whether the next one has room.
                for (int i = 0; i < 2; i++) draw("levels-" + width + (height == 600 ? "-low" : ""));
                assertTrue(app.editor().find("Share game").y < height - 12, "it is all on screen " + code + " " + width);
            }
            app.close();
            for (Samples sample : Samples.values()) {
                app = new DepthsApp(playing(sample.played()), (name, volume, pitch, pan) -> {}, folder.resolve(sample.name() + code), "Ana", code, () -> {});
                app.host(new Progress(), java.net.InetAddress.getLoopbackAddress(), 0);
                until("the match", app, () -> app.session() != null && app.view() != null && stat(app, "health") > 0 && app.view().time() > 4.5f);
                if (sample == Samples.TWO_BANNERS) {
                    draws(app, "sample-teams");
                    app.key("key.enter", false);
                    until("the teams", app, () -> !app.session().client().stats().containsKey("gather"));
                    for (int i = 0; i < 40; i++) app.frame(0.05f, width, height);
                }
                draws(app, "sample-" + sample.name().toLowerCase(java.util.Locale.ROOT));
                // The arrow to the checkpoint, wherever it is, and a friend and a mark that are close to it.
                float yaw = app.view().camera().yaw;
                for (int[] size : new int[][] {{854, 480}, {960, 720}, {1280, 720}, {2560, 1440}}) for (int turn = 0; turn < 24; turn++) {
                    width = size[0];
                    height = size[1];
                    app.frame(0, width, height);
                    app.view().camera().yaw = turn * 0.262f;
                    apart(sample + " " + code + " " + width + " " + turn);
                }
                app.view().camera().yaw = yaw;
                app.close();
            }
        }
        small.values().removeIf(left -> left > 0.5f);
        assertEquals(Map.of(), small);
    }

    /** No other text is where the arrows have theirs, nor the box of the keys. */
    private void apart(String where) {
        MinecraftPainter painter = new MinecraftPainter(width, height);
        List<float[]> arrows = new java.util.ArrayList<>(), others = new java.util.ArrayList<>();
        List<String> names = new java.util.ArrayList<>();
        app.drawInterface((dev.deritu.blockgine.ui.UiPainter) java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {dev.deritu.blockgine.ui.UiPainter.class}, (proxy, method, args) -> {
            if (method.getName().equals("text") && args.length == 10 && !((String) args[0]).isBlank()) {
                String text = (String) args[0];
                float w = (float) args[3], wide = Math.min(w, painter.textWidth(text, (float) args[5], false)), x = (float) args[1] + (w - wide) * (int) args[8] / 2f, y = (float) args[2];
                (text.matches(".*  \\d+ m") ? arrows : others).add(new float[] {x, y, wide, (float) args[4]});
                if (!text.matches(".*  \\d+ m")) names.add(text);
            }
            return method.invoke(painter, args);
        }));
        assertEquals(0, app.arrows.lost, where);
        var keys = app.box("Skills");
        others.add(new float[] {keys.x(), keys.y(), keys.width(), keys.height()});
        names.add("the box of the keys");
        for (float[] one : arrows) for (int i = 0; i < others.size(); i++) {
            float[] other = others.get(i);
            boolean over = one[0] < other[0] + other[2] && other[0] < one[0] + one[2] && one[1] < other[1] + other[3] && other[1] < one[1] + one[3];
            assertTrue(!over, where + ": the arrow is over " + names.get(i));
        }
    }

    /** One falls, the other raises them with the keys, and then the connection breaks. Nothing here is left to how well a bot fights. */
    @Test
    void theFallenAndTheLostAreSeen() throws Exception {
        for (String language : List.of("en", "de", "es", "fr", "pt_br")) {
            code = language;
            if (app != null) app.close();
            app = new DepthsApp(deadly(), (name, volume, pitch, pan) -> {}, folder.resolve("host-" + code), "Ana", code, () -> {});
            app.host(new Progress(), java.net.InetAddress.getLoopbackAddress(), 0);
            try (DepthsApp guest = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder.resolve("guest-" + code), "Leo", code, () -> {})) {
                until("the match", guest, () -> app.session() != null);
                guest.address(app.session().invitation().text());
                guest.action("join");
                until("both", guest, () -> guest.company.here() && guest.view() != null && app.view() != null && guest.session().client().members().size() == 2);
                guest.input().press("key.d");
                until("one falls", guest, () -> stat(guest, "respawn") > 0);
                guest.input().release("key.d");
                app.input().press("key.d");
                until("the other is there", guest, () -> stat(app, "help") > 0);
                app.input().release("key.d");
                app.input().press("key.e");
                String raise = "raise" + guest.session().client().player();
                until("half of it", guest, () -> stat(app, raise) > 0.4f && stat(guest, raise) > 0.4f);
                draws(guest, "fallen");
                draws(app, "raising");
                until("on their feet", guest, () -> stat(guest, "respawn") <= 0);
                app.input().release("key.e");
                guest.session().client().lose();
                draws(guest, "returning");
            }
        }
        small.values().removeIf(left -> left > 0.5f);
        assertEquals(Map.of(), small);
    }

    /** Two flags close to each other in one room. */
    private static dev.deritu.blockgine.scene.Scene arena(String kind, int points, float seconds) {
        var level = Level.blank(1);
        level.all(Spawner.class).stream().filter(spawner -> spawner.kind.equals("altar")).toList().forEach(altar -> altar.entity().remove());
        Goal goal = put(level, 0, 0, new Goal());
        goal.kind = kind;
        goal.points = points;
        goal.seconds = seconds;
        for (int team = 1; team <= 2; team++) {
            Goal.Team side = new Goal.Team();
            side.color = team == 1 ? "red" : "dark_blue";
            side.name = team == 1 ? "" : "The owls of the north";
            goal.teams.add(side);
            put(level, team == 1 ? 4 : 13, team == 1 ? 6 : 11, new TeamPlace()).team = team;
            put(level, team == 1 ? 5 : 11.8f, team == 1 ? 5.7f : 3.6f, new TeamFlag()).team = team;
        }
        if (kind.equals(Goal.HOLD)) put(level, 9, 9, new HoldPlace()).name = "The old well of the village";
        return level;
    }

    /** Four teams with long names and one point more than there is room for, in the smallest window and with the largest texts, for a guest of a level with a long name. */
    @Test
    void theBoardOfFourTeamsIsSeen() throws Exception {
        for (String language : List.of("en", "de", "es", "fr", "pt_br", "ja", "zh_cn")) {
            code = language;
            if (app != null) app.close();
            var level = arena(Goal.FLAGS, 10, 600);
            Goal goal = level.all(Goal.class).getFirst();
            for (int team = 3; team <= 4; team++) {
                Goal.Team side = new Goal.Team();
                side.color = team == 3 ? "green" : "gold";
                side.name = team == 3 ? "The bats of the old mine" : "";
                goal.teams.add(side);
                put(level, team == 3 ? 4 : 13, team == 3 ? 11 : 6, new TeamPlace()).team = team;
                put(level, team == 3 ? 5 : 12, 12, new TeamFlag()).team = team;
            }
            var assets = playing(level);
            assets.mount(DepthsAssets.PROJECT, path -> {
                if (!path.equals(DepthsAssets.LEVEL_NAME)) throw new java.io.FileNotFoundException(path);
                return "The siege of the castle of the four towers".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            });
            app = new DepthsApp(assets, (name, volume, pitch, pan) -> {}, folder.resolve("four-host-" + code), "Ana", code, () -> {});
            app.host(new Progress(), java.net.InetAddress.getLoopbackAddress(), 0);
            try (DepthsApp guest = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder.resolve("four-guest-" + code), "Maximiliano_1234", code, () -> {})) {
                until("the match", guest, () -> app.session() != null);
                guest.address(app.session().invitation().text());
                guest.action("join");
                until("both", guest, () -> guest.view() != null && app.view() != null && app.items.gathers() && guest.items.gathers());
                app.key("key.enter", false);
                guest.key("key.enter", false);
                until("it begins", guest, () -> !app.session().client().stats().containsKey("gather") && !guest.session().client().stats().containsKey("gather"));
                until("the keys", guest, () -> guest.view().time() > 4.5f);
                DepthsApp host = app;
                app = guest;
                try {
                    for (int texts = 0; texts < 3; texts++) {
                        if (texts > 0) {
                            app.action("accessibility");
                            app.frame(0.034f, width, height);
                            app.drawInterface(new MinecraftPainter(width, height));
                            app.settingsWindow.board.hots().stream().filter(hot -> hot.label().equals("choice:texts")).findFirst().orElseThrow().action().run();
                            app.back();
                        }
                        for (int[] size : new int[][] {{854, 480}, {1280, 720}, {1920, 1080}}) {
                            width = size[0];
                            height = size[1];
                            app.view().show(app.language().tr("{0} took the flag of {1}", "The owls of the north", "The bats of the old mine"), 9);
                            draw("four-news-" + texts);
                            app.input().press("key.g");
                            draw("four-list-" + texts);
                            app.input().release("key.g");
                        }
                    }
                } finally {
                    app = host;
                }
            }
        }
    }

    /** Two players choose, one takes the flag of the other and brings it, both write, and both read how it ended. */
    @Test
    void theTeamsAreSeen() throws Exception {
        for (String language : List.of("en", "de", "es", "fr", "pt_br", "ja")) {
            code = language;
            if (app != null) app.close();
            app = new DepthsApp(playing(arena(Goal.FLAGS, 1, 600)), (name, volume, pitch, pan) -> {}, folder.resolve("host-" + code), "Ana", code, () -> {});
            app.host(new Progress(), java.net.InetAddress.getLoopbackAddress(), 0);
            try (DepthsApp guest = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder.resolve("guest-" + code), "Maximiliano_1234", code, () -> {})) {
                until("the match", guest, () -> app.session() != null);
                guest.address(app.session().invitation().text());
                guest.action("join");
                until("both", guest, () -> guest.company.here() && guest.view() != null && app.view() != null && guest.session().client().members().size() == 2 && app.items.gathers() && guest.items.gathers());
                draws(app, "teams-choose-host");
                app.key("key.enter", false);
                until("one is ready", guest, () -> stat(guest, "ready" + app.session().client().player()) > 0);
                draws(guest, "teams-choose-guest");
                guest.key("key.enter", false);
                until("it begins", guest, () -> !app.session().client().stats().containsKey("gather") && !guest.session().client().stats().containsKey("gather"));
                until("the box of the keys", guest, () -> app.view().time() > 4.5f);
                draws(app, "teams-play");
                app.input().press("key.d");
                until("the flag", guest, () -> stat(guest, "flag2") > 0);
                app.input().release("key.d");
                draws(app, "teams-flag");
                draws(guest, "teams-flag-gone");
                app.key("key.y", false);
                draws(app, "teams-chat");
                app.say("I have it");
                until("it is written", guest, () -> !app.company.writing());
                draws(app, "teams-chat-said");
                app.input().press("key.a");
                until("it ends", guest, () -> stat(app, "winner") > 0 && stat(guest, "winner") > 0);
                app.input().release("key.a");
                for (int i = 0; i < 60; i++) {
                    app.frame(0.034f, width, height);
                    guest.frame(0.034f, width, height);
                }
                draws(app, "teams-won");
                draws(guest, "teams-lost");
            }
            for (String kind : List.of(Goal.HOLD, Goal.FALLS)) {
                app.close();
                app = new DepthsApp(playing(arena(kind, 25, 3)), (name, volume, pitch, pan) -> {}, folder.resolve(kind + code), "Ana", code, () -> {});
                app.host(new Progress(), java.net.InetAddress.getLoopbackAddress(), 0);
                until("alone", app, () -> app.session() != null && app.view() != null && app.items.gathers());
                app.key("key.enter", false);
                until("it begins", app, () -> !app.session().client().stats().containsKey("gather"));
                draws(app, "teams-" + (kind.equals(Goal.HOLD) ? "hold" : "falls"));
                until("nobody won", app, () -> stat(app, "winner") >= 0 && app.session().client().stats().containsKey("winner"));
                for (int i = 0; i < 60; i++) app.frame(0.034f, width, height);
                draws(app, "teams-draw");
            }
        }
        small.values().removeIf(left -> left > 0.5f);
        assertEquals(Map.of(), small);
    }

    /** A script with a mistake and something selected, and then the object with it. */
    private void script() throws IOException {
        var editor = app.editor();
        var entity = editor.editor().scene().create("waves");
        entity.add(new dev.deritu.blockgine.logic.Script()).text = """
                # Two at once, and then a prize for everybody.
                let begun = false

                on signal "arena"
                  if not begun
                    begun = true
                    show("Wave " + 1 + " of 3", 2)
                    let enemy = spawn("minion", [14, 0, 4])
                    while alive(enemy)
                      wait 0.5 seconds
                    end
                    give(players()[1], "coins", 25
                  end
                end
                """;
        editor.editor().select(entity);
        draw("script-object");
        var at = editor.find("Edit script");
        editor.pointer(at.x, at.y);
        editor.press(0, false);
        editor.release(0);
        for (int i = 0; i < 4; i++) editor.key("key.up", false, true);
        draw("script");
        editor.key("key.escape", false, false);
        editor.editor().delete();
    }

    /** The time line of a scene with one step of each kind, and what the players see of it. */
    private void scene() throws IOException {
        var editor = app.editor();
        editor.editor().change(() -> {
            var entity = editor.editor().scene().create("the golem wakes up");
            entity.transform.position.set(10, 0, 6);
            var scene = entity.add(new Cutscene());
            for (int i = 0; i < 3; i++) {
                Cutscene.Step camera = new Cutscene.Step(Cutscene.Kind.CAMERA, i * 2.5f);
                camera.x = i * 3 - 3;
                camera.y = 5 - i;
                camera.z = 9 - i;
                camera.lookY = 1;
                scene.steps.add(camera);
            }
            Cutscene.Step text = new Cutscene.Step(Cutscene.Kind.TEXT, 1), sound = new Cutscene.Step(Cutscene.Kind.SOUND, 1), dark = new Cutscene.Step(Cutscene.Kind.FADE, 5), signal = new Cutscene.Step(Cutscene.Kind.SIGNAL, 6);
            text.text = "Who are you?";
            text.who = "iron_golem";
            text.picture = "minecraft:clock";
            sound.text = "chime";
            signal.text = "gate";
            scene.steps.addAll(List.of(text, sound, dark, signal));
            scene.sort();
            editor.editor().select(entity);
        });
        draw("scene-object");
        press("Edit scene");
        draw("scene");
        press("Step 1");
        draw("scene-camera");
        press("Step 2");
        draw("scene-text");
        for (int i = 0; i < 4; i++) editor.key("key.left", false, false);
        editor.key("key.space", false, false);
        for (int i = 0; i < 50; i++) app.frame(0.05f, width, height);
        draw("scene-playing");
        editor.key("key.escape", false, false);
        editor.key("key.escape", false, false);
        editor.editor().delete();
    }

    /** What somebody says and the tasks of the game, as they are written. */
    private void talk() throws IOException {
        var editor = app.editor();
        var town = town();
        editor.editor().change(() -> {
            var entity = editor.editor().scene().create("Mira");
            entity.transform.position.set(10, 0, 6);
            Talker who = (Talker) entity.add(Level.serializer().copy(town.all(Talker.class).getFirst()));
            Talker.Line back = new Talker.Line(3, "You have it! Let me see... Yes, this is the one."), lost = new Talker.Line(4, "Nobody will ever read this");
            back.begins = true;
            back.when.add(new Talker.When(Talker.When.Kind.TASK_STEP, "book", 1));
            back.when.add(new Talker.When(Talker.When.Kind.ITEM, "book", 1));
            back.does.add(new Talker.Deed(Talker.Deed.Kind.TAKE, "minecraft:book", 1));
            back.does.add(new Talker.Deed(Talker.Deed.Kind.SCENE, "the end", 1));
            back.answers.add(new Talker.Answer("Take it", 5));
            back.answers.add(new Talker.Answer("", 9));
            who.lines.addAll(List.of(back, lost, new Talker.Line(5, "Thank you.")));
            editor.editor().select(entity);
        });
        press("Edit conversation");
        draw("talk-editor");
        press("Line 3");
        draw("talk-editor-line");
        editor.pointer(width - 20, height / 2f);
        for (int i = 0; i < 6; i++) editor.scroll(-3);
        draw("talk-editor-deeds");
        editor.key("key.escape", false, false);
        editor.editor().delete();
        press("Levels");
        press("Tasks of the game");
        draw("tasks-editor-none");
        press("+ Task");
        editor.editor().change(() -> {
            var tasks = editor.editor().scene().all(Tasks.class).getFirst().tasks;
            tasks.clear();
            tasks.addAll(town.all(Tasks.class).getFirst().tasks);
        });
        press("Task rats");
        draw("tasks-editor");
        press("Step 2");
        draw("tasks-editor-step");
        // It is not saved, so it asks.
        press("Back");
        press("Back");
        press("Levels");
    }

    /** Two things that become a blueprint, a part that is not as in it, and the blueprint itself. */
    private void blueprint() throws IOException {
        var editor = app.editor();
        editor.editor().change(() -> {
            for (String name : List.of("button", "gate")) {
                var entity = editor.editor().scene().create(name);
                entity.transform.position.set(name.equals("gate") ? 9 : 6, 0, 6);
                new DepthsEditor(folder, null, app.language(), open -> {}, level -> {}, () -> {}).palette().stream().filter(item -> item.name().equals(name)).findFirst().orElseThrow().fill().accept(entity);
            }
        });
        editor.editor().selectAll(editor.editor().scene().entities().stream().filter(entity -> entity.name.equals("button") || entity.name.equals("gate")).toList());
        draw("blueprint-several");
        press("Make blueprint");
        var placed = editor.editor().selected();
        draw("blueprint-placed");
        var part = editor.editor().scene().entities().stream().filter(entity -> entity.name.equals("gate")).findFirst().orElseThrow();
        editor.editor().change(() -> part.transform.position.y = 1);
        editor.editor().select(part);
        draw("blueprint-part");
        editor.editor().select(placed);
        press("Edit blueprint");
        editor.editor().select(editor.editor().scene().all(dev.deritu.blockgine.scene.Blueprint.class).getFirst().entity());
        draw("blueprint-inside");
        press("Back");
        draw("blueprint-back");
    }

    private void press(String label) throws IOException {
        var editor = app.editor();
        app.drawInterface(new MinecraftPainter(width, height));
        var at = editor.find(label);
        editor.pointer(at.x, at.y);
        editor.press(0, false);
        editor.release(0);
    }

    /** The windows of the villagers and the enchanting tables, as the server lets them be seen. The names in English are those of the game. */
    @Test
    void tradingAndEnchantingAreOfMinecraft() throws Exception {
        Map<String, String> names = new java.util.HashMap<>();
        JsonParser.parseString(new String(MinecraftPainter.FILES.read("lang/en_us.json"), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject().asMap().forEach((key, text) -> names.put(key, text.getAsString()));
        for (String language : List.of("en", "de", "es", "fr", "pt_br")) {
            code = language;
            for (int[] size : SIZES) {
                width = size[0];
                height = size[1];
                open();
                for (int i = 0; i < Trades.PROFESSIONS.size(); i++) {
                    Merchant merchant = new Merchant();
                    merchant.profession = Trades.PROFESSIONS.get(i);
                    merchant.level = 5 - i % 3;
                    merchant.seed = 7;
                    trading(merchant, names);
                }
                enchanting(names);
            }
        }
        small.values().removeIf(left -> left > 0.5f);
        assertEquals(Map.of(), small);
    }

    /** What the player did, with one of a game and its toasts. */
    @Test
    void whatWasDoneIsShownAsInMinecraft() throws Exception {
        for (String language : List.of("en", "de", "es", "fr", "pt_br")) {
            code = language;
            for (int[] size : SIZES) {
                width = size[0];
                height = size[1];
                open();
                SaveStore saves = new SaveStore(folder.resolve("deeds-" + code + height), Runnable::run);
                ItemScreens screens = new ItemScreens(app.language(), Map::of, new Collection(saves), () -> {}, new Things(), () -> 1, () -> null, sound -> {}, saves);
                screens.openFeats(false);
                show("feats-new", screens, "");
                screens.openRecords();
                screens.key("key.left", false);
                show("records-nothing", screens, "");
                screens.close();
                did(screens.deeds);
                screens.openFeats(false);
                show("feats-depths", screens, "");
                for (int page = 0; page < 4; page++) {
                    if (page > 0) press(screens, "Page " + (page + 1));
                    show("feats-" + page, screens, page == 0 ? "" : "Page " + (page + 1));
                    // The one with most to say, and the last one, at the edge.
                    for (int i = 0; i < 3; i++) screens.key("key.right", false);
                    show("feats-" + page + "-about", screens, "");
                    for (int i = 0; i < 9; i++) screens.key(i % 2 == 0 ? "key.down" : "key.right", false);
                    show("feats-" + page + "-last", screens, "");
                }
                press(screens, "Page 5");
                screens.key("key.right", false);
                show("feats-game", screens, "");
                screens.openRecords();
                for (int tab = 0; tab < 5; tab++) {
                    if (tab > 0) screens.key("key.right", false);
                    show("records-" + tab, screens, "");
                }
                screens.close();
                for (Feat feat : List.of(Feat.ALL.get(4), Feat.ALL.get(3), Feat.ALL.getFirst())) {
                    screens.deeds.toasts.clear();
                    screens.deeds.toasts.add(feat.frame(), Goods.of(feat.item()), feat.title());
                    screens.deeds.toasts.update(1);
                    MinecraftPainter painter = new MinecraftPainter(width, height);
                    screens.drawToasts(painter, width, GuiSprites.unit(width, height), true);
                    done("toast-" + feat.frame(), painter);
                }
            }
        }
        small.values().removeIf(left -> left > 0.5f);
        assertEquals(Map.of(), small);
    }

    private static void did(Deeds deeds) {
        Records records = deeds.records;
        for (int i = 0; i < 130; i++) records.enemy(List.of("zombie", "skeleton", "iron_golem", "cave_spider", "wither_skeleton", "no such mob").get(i * i % 6));
        for (int i = 0; i < 80; i++) records.item(Goods.at(1 + i * 7));
        for (int i = 0; i < 12; i++) records.cleared(i % 5, 95 + i * 13, Difficulty.values()[i % 3], Theme.values()[i % 3].id);
        for (int i = 0; i < 40; i++) records.defeated(HeroKind.ALL.get(i % 5));
        for (HeroKind kind : HeroKind.ALL) records.cleared(kind);
        records.fell(HeroKind.ALL.getLast());
        records.add(Tally.LEVEL, 12);
        records.add(Tally.SECONDS, 45296);
        records.add(Tally.DEALT, 1234567);
        records.add(Tally.DEALS, 7);
        records.add(Tally.MATCHES);
        records.add(Tally.CROWD, 2);
        for (Feat feat : Feat.ALL) if (feat.reached(records) >= feat.needs()) deeds.book.earn(feat);
        dev.deritu.blockgine.scene.Scene level = new dev.deritu.blockgine.scene.Scene();
        for (int i = 0; i < 6; i++) {
            Advancement one = level.create("one").add(new Advancement());
            one.title = List.of("Open the gate", "Every lever", "The dragon of the well", "Feed the cat", "No lights", "A secret").get(i);
            one.text = "Find the lever behind the waterfall and pull it before the water rises";
            one.frame = Advancement.FRAMES.get(i % 3);
            one.after = i % 2 == 0 ? "" : "Open the gate";
            one.item = List.of("lever", "redstone_torch", "dragon_head", "cod", "candle", "ender_eye").get(i);
            if (i == 0) deeds.book.begin();
        }
        deeds.book.begin("game:one", "The Well", "main", level, true);
        deeds.book.earn(level.all(Advancement.class).getFirst());
    }

    /** What the server says of a player with some of everything. */
    private ItemScreens screens(Map<String, Float> stats, Map<String, String> names) {
        Bag bag = Bag.start(true);
        bag.add(Enchanting.roll(new java.util.Random(3), Goods.of("netherite_sword"), 30), 1);
        bag.add(Enchanting.roll(new java.util.Random(5), Goods.of("diamond_chestplate"), 20), 1);
        bag.add(Goods.of("golden_axe"), 1);
        bag.add(Goods.of("emerald"), 12);
        bag.add(Goods.of("coal"), 9);
        bag.add(Enchanting.LAPIS, 2);
        for (int i = 0; i < 4; i++) bag.add(new Ware(Goods.of(List.of("potion", "splash_potion", "lingering_potion", "tipped_arrow").get(i)), 1 + i * 5), 1);
        bag.stats(stats);
        stats.put("coins", 60f);
        stats.put("trader", 1f);
        stats.put("table", 1f);
        Statuses lasting = new Statuses();
        for (Status status : Status.values()) lasting.add(status, 1 + status.ordinal() % 2, 4 + status.ordinal() * 13);
        lasting.stats(stats);
        ItemScreens screens = new ItemScreens(app.language(), () -> stats, new Collection(new SaveStore(folder.resolve("other"), Runnable::run)), () -> {}, new Things(), () -> 1, () -> null, sound -> {}, new SaveStore(folder.resolve("other"), Runnable::run));
        if (code.equals("en")) screens.texts.names = key -> names.getOrDefault(key.indexOf(':') < 0 ? key : "item." + key.replace(':', '.'), names.getOrDefault("block." + key.replace(':', '.'), ""));
        return screens;
    }

    private void trading(Merchant merchant, Map<String, String> names) throws IOException {
        Map<String, Float> stats = new java.util.HashMap<>();
        ItemScreens screens = screens(stats, names);
        // One of them was sold already.
        for (int i = 0; i < Trades.MOST; i++) stats.put("stock" + i, i == 3 ? 0f : 2);
        screens.openTrade(merchant, 0);
        show("trade-" + merchant.profession, screens, "");
        show("trade-" + merchant.profession + "-offer", screens, "offer 5");
    }

    private void enchanting(Map<String, String> names) throws IOException {
        Map<String, Float> stats = new java.util.HashMap<>();
        ItemScreens screens = screens(stats, names);
        Enchanter table = new Enchanter();
        table.power = 3;
        screens.openEnchant(table, 0);
        show("enchant", screens, "");
        for (int slot = 0; slot < Orders.BAG; slot++) if (screens.bag.ware(slot) != null && screens.bag.ware(slot).goods() == Goods.of("golden_axe")) press(screens, "slot " + slot);
        show("enchant-offer", screens, "offer 1");
        show("enchant-dear", screens, "offer 3");
        for (int slot = 0; slot < Orders.BAG; slot++) {
            Ware ware = screens.bag.ware(slot);
            if (ware == null || ware.extra() == 0) continue;
            show("tooltip-" + ware.goods().name(), screens, "slot " + slot);
        }
        screens.close();
        screens.key("key.i", false);
        show("bag-effects", screens, "");
        MinecraftPainter painter = new MinecraftPainter(width, height);
        int unit = GuiSprites.unit(width, height);
        screens.statuses.draw(painter, stats, width - 4 * unit, 6 * unit, unit);
        done("effects", painter);
    }

    private void press(ItemScreens screens, String label) {
        Board.Area area = area(screens, label);
        screens.click(area.x() + area.width() / 2, area.y() + area.height() / 2, false, false);
    }

    private static Board.Area area(ItemScreens screens, String label) {
        return screens.hots().stream().filter(hot -> hot.label().equals(label)).findFirst().orElseThrow(() -> new AssertionError(label)).area();
    }

    /** The enemies that a game makes: their window, with what each kind of part asks for, and the palette of a level. */
    @Test
    void theEnemiesOfAGameAreSeen() throws Exception {
        Path root = folder;
        for (String language : List.of("en", "de", "es", "fr", "pt_br")) {
            code = language;
            for (int[] size : SIZES) {
                width = size[0];
                height = size[1];
                folder = Files.createDirectory(root.resolve(code + height));
                open();
                app.action("editor");
                var view = app.editor();
                view.key("key.s", true, false);
                editor().select(null);
                draw("enemies-button");
                press("Enemies of the game");
                draw("enemies-empty");
                var editor = editor();
                List<String> kinds = List.of("fighter", "archer", "brute", "summoner", "healer", "own boss");
                editor.change(() -> {
                    for (String kind : kinds) {
                        var entity = editor.scene().create(kind);
                        entity.transform.position.set(kinds.indexOf(kind) * 3 - 8, 0, 0);
                        new DepthsEditor(folder, null, app.language(), open -> {}, level -> {}, () -> {}).commonPalette("Enemies of the game").stream().filter(item -> item.name().equals(kind)).findFirst().orElseThrow().fill().accept(entity);
                    }
                });
                List<GameFoe> made = editor.scene().all(GameFoe.class);
                GameFoe boss = made.getLast(), caller = made.get(3);
                editor.change(() -> {
                    boss.name = "Iron Widow";
                    boss.phases.getFirst().text = "You will never leave this cave";
                    boss.weaknesses.add(new GameFoe.Weakness());
                });
                editor.select(boss.entity());
                draw("enemies-boss");
                open(view, "Move 3", "enemies-boss-move");
                open(view, "Phase 1", "enemies-boss-phase");
                open(view, "Weakness 1", "enemies-boss-weakness");
                editor.select(caller.entity());
                open(view, "Move 2", "enemies-calls");
                editor.change(() -> {
                    caller.moves.getLast().calls = "Iron Widow";
                    boss.moves.get(2).sincePhase = 9;
                    boss.phases.getLast().below = 0.9f;
                });
                view.key("key.s", true, false);
                press("Check");
                draw("enemies-check");
                press("Back");
                for (int i = 0; i < 30; i++) app.frame(0.034f, width, height);
                editor().select(null);
                draw("enemies-level");
                editor().change(() -> editor().scene().create("placed").add(new Foe()).kind = "Iron Widow");
                editor().select(editor().scene().all(Foe.class).getLast().entity());
                draw("enemies-placed");
                // One of Minecraft, that jumps and climbs, and that never gets out of where it is.
                editor().change(() -> {
                    var spider = editor().scene().create("spider");
                    spider.transform.position.set(300, 0, 0);
                    new DepthsEditor(folder, null, app.language(), open -> {}, level -> {}, () -> {}).palette().stream().filter(item -> item.name().equals("spider")).findFirst().orElseThrow().fill().accept(spider);
                });
                Foe spider = editor().scene().all(Foe.class).getLast();
                assertEquals("1.5 8.0 Walls Floats", spider.jump + " " + spider.drop + " " + spider.climbs + " " + spider.water);
                editor().select(spider.entity());
                for (int i = 0; i < 40 && !shown(view, "Water"); i++) {
                    view.pointer(width - 40, height / 2f);
                    view.scroll(-1);
                }
                draw("enemies-moves");
            }
        }
    }

    /** The abilities that a game makes: their window, the hero who has them where it is chosen, and what the match shows of them. */
    @Test
    void theAbilitiesOfAGameAreSeen() throws Exception {
        Path root = folder;
        for (String language : List.of("en", "de", "es", "fr", "ja", "pt_br", "zh_cn")) {
            code = language;
            for (int[] size : SIZES) {
                width = size[0];
                height = size[1];
                folder = Files.createDirectory(root.resolve(code + height));
                open();
                app.action("editor");
                var view = app.editor();
                view.key("key.s", true, false);
                editor().select(null);
                draw("abilities-button");
                press("Abilities of the game");
                draw("abilities-empty");
                var editor = editor();
                editor.change(() -> {
                    for (var item : AbilityShelf.items(from -> (GameAbility) Level.serializer().copy(from), app.language()::tr)) {
                        var entity = editor.scene().create(item.name());
                        entity.transform.position.set(editor.scene().entities().size() * 2 - 14, 0, 0);
                        item.fill().accept(entity);
                    }
                });
                List<GameAbility> made = editor.scene().all(GameAbility.class);
                GameAbility circle = made.get(1), wolves = made.get(4), blast = made.get(3);
                editor.select(circle.entity());
                draw("abilities-circle");
                open(view, "Effect 1", "abilities-effect");
                editor.select(wolves.entity());
                open(view, "Effect 1", "abilities-calls");
                editor.change(() -> {
                    wolves.cost = -4;
                    wolves.does.getFirst().calls = "dragon";
                });
                view.key("key.s", true, false);
                press("Check");
                draw("abilities-check");
                editor.change(() -> {
                    wolves.cost = 40;
                    wolves.does.getFirst().calls = "wolf";
                    blast.name = "The end of all of them";
                    // As long as it may be, and in the letters of who writes it.
                    blast.text = code.equals("ja") ? "\u5C11\u3057\u5F85\u3064\u3068\u3001\u305D\u3053\u306B\u7ACB\u3064\u8005\u306F\u8AB0\u3082\u3044\u306A\u3044\u3002".repeat(6) : code.equals("zh_cn") ? "\u7A0D\u7B49\u7247\u523B\uFF0C\u90A3\u91CC\u518D\u4E5F\u6CA1\u6709\u4EBA\u7AD9\u7740\u3002".repeat(7)
                            : "It takes a moment, and then nobody stands where the pointer was. Not even a warden, and that says a lot";
                    blast.prepare = 5;
                });
                press("Object");
                editor.select(blast.entity());
                press("Try");
                until("the trial", () -> app.view() != null && stat(app, "ability1") > 0);
                app.pointer(width * 0.6f, height * 0.4f);
                app.input().press("key.q");
                until("it is about to happen", () -> stat(app, "preparing") > 0 && stat(app, "prepLeft") < 3);
                app.input().release("key.q");
                draw("abilities-prepare");
                app.action("leave");
                app.frame(0.034f, width, height);
                press("Back");
                for (int i = 0; i < 30; i++) app.frame(0.034f, width, height);
                editor().change(() -> {
                    for (int i = 0; i < 2; i++) {
                        HeroKind hero = editor().scene().create("hero").add(new HeroKind());
                        hero.name = i == 0 ? "Wizard" : "Shepherd";
                        hero.first = i == 0 ? blast.name : wolves.name;
                        hero.second = i == 0 ? "blink" : circle.name;
                    }
                });
                editor().select(editor().scene().all(HeroKind.class).getFirst().entity());
                draw("abilities-hero");
                view.key("key.s", true, false);
                press("Play");
                until("the choice", () -> app.view() != null && stat(app, "choose") > 0);
                draw("abilities-choose");
                app.key("key.down", false);
                draw("abilities-choose-2");
                app.key("key.enter", false);
                until("a hero", () -> stat(app, "ability2") > 0 && app.view().time() > 5);
                app.input().press("key.v");
                until("it rests", () -> stat(app, "rest2") > 0);
                app.input().release("key.v");
                draw("abilities-match");
            }
        }
        // The panel of the editor writes long names of items in small letters, as it does for all of them.
        small.keySet().removeIf(where -> !where.matches("\\w+ abilities-(choose|match|prepare).*"));
        small.values().removeIf(left -> left > 0.5f);
        assertEquals(Map.of(), small);
    }

    private boolean shown(dev.deritu.blockgine.editor.EditorView view, String part) {
        app.frame(0.034f, width, height);
        app.drawInterface(new MinecraftPainter(width, height));
        try {
            return view.find(part) != null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private void open(dev.deritu.blockgine.editor.EditorView view, String part, String name) throws IOException {
        for (int i = 0; i < 40; i++) {
            app.frame(0.034f, width, height);
            app.drawInterface(new MinecraftPainter(width, height));
            try {
                view.find(part);
                break;
            } catch (IllegalArgumentException e) {
                view.pointer(width - 40, height / 2f);
                view.scroll(-1);
            }
        }
        press(part);
        app.drawInterface(new MinecraftPainter(width, height));
        draw(name);
    }

    /** The items that a game makes: where they are edited, in the bag, in their text and in the collection. */
    @Test
    void theItemsOfAGameAreSeen() throws Exception {
        Path root = folder;
        for (String language : List.of("en", "de", "es", "fr", "pt_br")) {
            code = language;
            for (int[] size : SIZES) {
                width = size[0];
                height = size[1];
                folder = Files.createDirectory(root.resolve(code + height));
                open();
                app.action("editor");
                var view = app.editor();
                view.key("key.s", true, false);
                editor().select(null);
                draw("items-button");
                press("Items of the game");
                draw("items-empty");
                var editor = editor();
                List<String> kinds = List.of("sword", "wand", "bomb", "food", "armor", "key item");
                editor.change(() -> {
                    for (String kind : kinds) {
                        var entity = editor.scene().create(kind);
                        entity.transform.position.set(kinds.indexOf(kind) * 2 - 5, 0, 0);
                        new DepthsEditor(folder, null, app.language(), open -> {}, level -> {}, () -> {}).commonPalette("Items of the game").stream().filter(item -> item.name().equals(kind)).findFirst().orElseThrow().fill().accept(entity);
                    }
                });
                List<GameItem> made = editor.scene().all(GameItem.class);
                editor.change(() -> {
                    GameItem sword = made.getFirst();
                    sword.name = "Moon Blade";
                    sword.text = "Forged from what fell of the moon, on the longest night of the year";
                    sword.effect = "poison";
                });
                for (GameItem item : made) {
                    editor.select(item.entity());
                    draw("items-" + item.kind);
                }
                view.key("key.s", true, false);
                press("Check");
                draw("items-check");
                press("Back");
                editor().select(null);
                draw("items-level");

                Items items = Items.of(made);
                Goods blade = items.find("moon blade");
                Map<String, Float> stats = new java.util.HashMap<>();
                ItemScreens screens = screens(stats, Map.of());
                screens.game("game:test", new OwnLooks(items, DepthsAssets.open(), new Things()), GameRules.USUAL);
                int slot = 9;
                for (Goods goods : items.own()) {
                    stats.put("bag" + slot, (float) goods.number);
                    stats.put("many" + slot++, 1f);
                    if (goods != blade) screens.got(goods);
                }
                screens.key("key.i", false);
                show("items-bag", screens, "");
                show("items-bag-weapon", screens, "slot 9");
                show("items-bag-food", screens, "slot 12");
                press(screens, "Collection");
                // Its tabs are known once it is drawn.
                screens.draw(new MinecraftPainter(width, height), width, height, GuiSprites.unit(width, height), -100, -100);
                press(screens, "KEY");
                show("items-collection", screens, "item " + blade.number);
            }
        }
        // Half is the size of Minecraft with its smallest interface.
        small.values().removeIf(left -> left >= 0.5f);
        assertEquals(Map.of(), small);
    }

    /** The rules of a game: the page of the editor, and what is left on the screen of games that are of another kind. */
    @Test
    void theRulesOfAGameAreSeen() throws Exception {
        List<String> parts = List.of("Health", "Energy", "Movement", "Fighting", "Bag", "Coins and potions", "Falls", "Notices");
        for (String language : List.of("en", "de", "es", "fr", "ja", "pt_br", "zh_cn")) {
            code = language;
            app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder.resolve("rules-" + code), "Ana", code, () -> {});
            app.action("editor");
            app.editor().key("key.s", true, false);
            draw("rules-first");
            press("No, thanks");
            press("Levels");
            draw("rules-button");
            press("Rules of the game");
            for (int[] size : SIZES) {
                width = size[0];
                height = size[1];
                draw("rules");
                // It may not fit whole in a small window: the wheel shows the rest.
                for (String part : parts) {
                    app.editor().key("key.down", false, false);
                    draw("rules-" + part.toLowerCase(java.util.Locale.ROOT).replace(' ', '-'));
                }
                for (String part : parts) app.editor().key("key.up", false, false);
            }
            app.close();
            for (int start = 1; start < GameRules.STARTS.size(); start++) {
                GameRules rules = GameRules.start(start);
                if (start == 2) rules.slots = 4;
                if (start == 3) {
                    rules.coinName = "Shells";
                    rules.coinItem = "nautilus_shell";
                    rules.energyName = "Light of the lighthouse";
                    rules.energyColor = "yellow";
                }
                var level = Level.build();
                rules.play(level);
                app = new DepthsApp(playing(level), (name, volume, pitch, pan) -> {}, folder.resolve(start + code), "Ana", code, () -> {});
                app.host(new Progress(), java.net.InetAddress.getLoopbackAddress(), 0);
                until("the match", app, () -> app.session() != null && app.view() != null && stat(app, "health") > 0 && app.view().time() > 4.5f);
                draws(app, "ruled-" + start);
                app.items.key("key.i", false);
                draws(app, "ruled-bag-" + start);
                app.items.key("key.escape", false);
                app.back();
                draws(app, "ruled-pause-" + start);
                app.close();
            }
        }
        small.values().removeIf(left -> left > 0.5f);
        assertEquals(Map.of(), small);
    }

    /** The first steps of the editor and what it says of a component, a value and a button under the pointer. */
    /** The names of the pictures of the interface and of the blocks in the jar of Minecraft, as the platform gives them. */
    private static List<String> looks() throws Exception {
        var one = net.minecraft.SharedConstants.class.getResource("/assets/minecraft/textures/gui/sprites/widget/button.png");
        try (var jar = ((java.net.JarURLConnection) one.openConnection()).getJarFile()) {
            return jar.stream().map(ZipEntry::getName).filter(name -> name.endsWith(".png")).map(name -> name.substring(0, name.length() - 4).replace("assets/minecraft/textures/gui/sprites/", "gui:").replace("assets/minecraft/textures/block/", "block:"))
                    .filter(name -> name.startsWith("gui:") || name.startsWith("block:")).sorted().toList();
        }
    }

    /** All that a game has is opened from the tab of the levels, in every language and also in the smallest windows. */
    @Test
    void theButtonsOfTheGameFit() throws Exception {
        for (String language : List.of("en", "de", "es", "fr", "ja", "pt_br", "zh_cn")) {
            code = language;
            app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder.resolve("buttons-" + code), "Ana", code, () -> {});
            app.action("editor");
            width = 1280;
            height = 720;
            draw("game-offer");
            press("No, thanks");
            press("Levels");
            for (int[] size : new int[][] {{854, 480}, {960, 540}, {1024, 768}, {1280, 600}, {1280, 720}, {1920, 1080}, {2560, 1440}}) {
                width = size[0];
                height = size[1];
                for (int i = 0; i < 3; i++) draw("game-" + width);
                for (String button : List.of("Tasks of the game", "Items of the game", "Enemies of the game", "Abilities of the game", "Rules of the game", "Screens of the game", "First steps", "Share game")) {
                    var at = app.editor().find(button);
                    assertTrue(at.x > 0 && at.x < width && at.y > 0 && at.y < height - 8, button + " " + code + " " + width);
                }
            }
            app.close();
        }
        small.values().removeIf(left -> left > 0.5f);
        assertEquals(Map.of(), small);
    }

    /** The page has the HUD of each kind of game as it will be played, with nothing to correct. */
    @Test
    void theHudFollowsTheRules() throws Exception {
        List<String> looks = looks();
        for (String language : List.of("en", "de", "es", "fr", "pt_br")) {
            code = language;
            for (int which = 0; which <= GameRules.STARTS.size(); which++) {
                width = which % 2 == 0 ? 960 : 1280;
                height = 720;
                open();
                app.lookNames(() -> looks);
                app.action("games");
                app.action("game create");
                app.action("game name save");
                GameRules rules = GameRules.start(which);
                if (which == GameRules.STARTS.size()) {
                    rules.hearts = 5;
                    rules.health = 250;
                    rules.energyName = "Rage";
                    rules.energyColor = "red";
                    rules.coinName = "Emeralds";
                    rules.coinItem = "emerald";
                    rules.slots = 4;
                    rules.carries = "diamond_sword, shield, cooked_beef 5, ender_pearl 3";
                }
                java.nio.file.Files.writeString(app.game().folder().resolve(DepthsAssets.RULES), DepthsAssets.write(rules));
                app.action("game look");
                var editor = app.editor();
                String at = "rules-hud-" + which;
                draw(at);
                press("Start from the normal one");
                draw(at);
                draw(at);
                assertFalse(editor.shows("Warning 1"), code + " " + at);
                for (int i = 0; i < 2; i++) press("Moment after");
                draw(at + "-keys");
                if (!rules.energy) press("Element Mana bar");
                draw(at + "-lost");
            }
        }
        small.values().removeIf(left -> left >= 0.5f);
        assertEquals(Map.of(), small);
    }

    /** The HUD and the title of a game, changed with the mouse. */
    @Test
    void theScreensOfAGameAreDesigned() throws Exception {
        List<String> looks = looks();
        assertTrue(looks.contains("gui:boss_bar/blue_progress") && looks.contains("block:stone"));
        for (String language : List.of("en", "de", "es", "fr", "pt_br")) {
            for (int[] size : new int[][] {{960, 720}, {1280, 720}, {1920, 1080}}) {
                code = language;
                width = size[0];
                height = size[1];
                open();
                app.lookNames(() -> looks);
                app.action("games");
                app.action("game create");
                app.action("game name save");
                app.action("game look");
                var editor = app.editor();
                String at = "screens-" + width;
                draw(at + "-none");
                press("Start from the normal one");
                draw(at + "-hud");
                // The warnings are looked for with real letters.
                draw(at + "-hud");
                assertFalse(editor.shows("Warning 1"), code + " " + at + " says that something of the normal HUD is wrong");
                press("Element Health bar");
                draw(at + "-bar");
                editor.scroll(-20);
                press("+ Text");
                draw(at + "-text");
                press("Moment before");
                draw(at + "-defeat");
                press("Title");
                press("Start from the normal one");
                draw(at + "-title");
                draw(at + "-title");
                assertFalse(editor.shows("Warning 1"), code + " " + at + " says that something of the normal title is wrong");
                press("Element Name");
                draw(at + "-name");
                press("Try it");
                draw(at + "-try");
            }
        }
        small.values().removeIf(left -> left >= 0.5f);
        assertEquals(Map.of(), small);
    }

    /** What can be pressed there is read whole, in every language and window: a text that is wider than its button slides. */
    @Test
    void theEditorOfScreensFitsInEveryLanguage() throws Exception {
        List<String> looks = looks();
        java.util.Set<String> wrong = new java.util.TreeSet<>();
        for (String language : java.util.stream.Stream.concat(java.util.stream.Stream.of("en"), DepthsApp.LANGUAGES.stream()).toList()) {
            for (int[] size : new int[][] {{854, 480}, {960, 720}, {1280, 720}, {1800, 1012}, {1920, 1080}, {2560, 1440}}) {
                code = language;
                width = size[0];
                height = size[1];
                open();
                app.lookNames(() -> looks);
                app.action("games");
                app.action("game create");
                app.action("game name save");
                app.action("game look");
                for (String screen : List.of("HUD", "Title")) {
                    press(screen);
                    fits(screen + "-none", wrong);
                    press("Start from the normal one");
                    // Every window that can be chosen, and every moment.
                    for (int i = 0; i < 5; i++) {
                        fits(screen + "-" + i, wrong);
                        press("Window after");
                        press("Moment after");
                    }
                }
            }
        }
        assertEquals("", String.join("\n", wrong));
    }

    private void fits(String name, java.util.Set<String> wrong) throws IOException {
        app.frame(0.034f, width, height);
        MinecraftPainter painter = new MinecraftPainter(width, height);
        app.drawInterface(painter);
        if (SHEETS != null) painter.save(Path.of(SHEETS, "fits-" + name + "-" + code + "-" + height + ".png"));
        painter.tight.forEach(text -> wrong.add(code + " " + width + "x" + height + " " + text));
    }

    @Test
    void theFirstStepsAreSeen() throws Exception {
        Path root = folder;
        for (String language : List.of("en", "de", "es", "fr", "pt_br")) {
            code = language;
            for (int[] size : SIZES) {
                width = size[0];
                height = size[1];
                folder = Files.createDirectory(root.resolve(code + height));
                open();
                app.action("editor");
                draw("steps-offer");
                press("Start");
                for (int step = 1; step <= DepthsSteps.ALL.size(); step++) {
                    // Half of the time the frame that points at something is not there.
                    for (int i = 0; i < 6; i++) app.frame(0.05f, width, height);
                    draw("steps-" + step);
                    press(app.editor().shows("Skip step") ? "Skip step" : "Next step");
                }
                draw("steps-end");
                press("Close");
                press("Levels");
                draw("steps-share");
                press("Share game");
                draw("steps-shared");
                var editor = editor();
                editor.change(() -> {
                    var entity = editor.scene().create("lamp");
                    entity.add(new dev.deritu.blockgine.logic.Mover()).on = "never";
                    entity.add(new dev.deritu.blockgine.logic.Pushable());
                    editor.select(entity);
                });
                for (String label : List.of("On", "Reset", "Parent", "Check", "Snap 0.5", "Snap 0.5 m")) {
                    app.drawInterface(new MinecraftPainter(width, height));
                    if (!app.editor().shows(label)) continue;
                    var at = app.editor().find(label);
                    app.editor().pointer(at.x, at.y);
                    for (int i = 0; i < 15; i++) app.frame(0.05f, width, height);
                    draw("help-" + label.replace(" ", "-"));
                }
                press("On");
                app.editor().key("key.f1", false, false);
                draw("help-key");
                app.editor().key("key.escape", false, false);
                // A box that may be lost, with the longest line that the check has.
                editor.change(() -> {
                    editor.selected().remove();
                    Level.area(editor.scene(), 1, 6, 0, -8, 20, 16);
                    var box = editor.scene().create("box");
                    box.transform.position.set(3, 0, 5);
                    box.add(new dev.deritu.blockgine.logic.Pushable());
                    var plate = editor.scene().create("plate");
                    plate.transform.position.set(8, 0, 5);
                    var holds = plate.add(new dev.deritu.blockgine.logic.Trigger());
                    holds.signal = "down";
                    holds.leave = "up";
                    holds.repeat = true;
                    holds.width = holds.depth = 1;
                    holds.height = 0.5f;
                    var gate = editor.scene().create("gate");
                    gate.transform.position.set(6, 0, 0);
                    gate.add(new dev.deritu.blockgine.scene.BoxCollider(4, 4, 1));
                    var goes = gate.add(new dev.deritu.blockgine.logic.Mover());
                    goes.on = "down";
                    goes.off = "up";
                    goes.moveY = -4.2f;
                });
                editor.select(null);
                press("Check");
                app.editor().pointer(width / 2f, height / 2f);
                draw("check-box");
                assertTrue(app.editor().shows(app.language().tr(WayCheck.texts().stream().filter(text -> text.startsWith("Pushed into a corner")).findFirst().orElseThrow(), "plate")), "The picture needs the longest text of the check");
            }
        }
        small.values().removeIf(left -> left >= 0.5f);
        assertEquals(Map.of(), small);
    }

    /** The signals of a level: who uses them, choosing one and all of them, with the bar at the top in every language. */
    @Test
    void theSignalsOfALevelAreSeen() throws Exception {
        Path root = folder;
        for (String language : java.util.stream.Stream.concat(java.util.stream.Stream.of("en"), DepthsApp.LANGUAGES.stream()).toList()) for (int[] size : new int[][] {{854, 480}, {1280, 720}, {1920, 1080}}) {
            code = language;
            width = size[0];
            height = size[1];
            folder = Files.createDirectory(root.resolve("signals" + code + height));
            open();
            app.action("editor");
            app.frame(0.05f, width, height);
            press("No, thanks");
            var editor = editor();
            editor.change(() -> {
                String[] names = {"button", "gate", "torch_lit", "chest"};
                for (int i = 0; i < names.length; i++) {
                    var entity = editor.scene().create(names[i]);
                    entity.transform.position.set(6 + i * 3, 0, 4 + i % 2 * 5);
                    if (i == 0) entity.add(new dev.deritu.blockgine.logic.Trigger()).signal = "bridge down";
                    else entity.add(new dev.deritu.blockgine.logic.Mover()).on = i == 3 ? "brige down" : "bridge down";
                    if (i == 1) entity.get(dev.deritu.blockgine.logic.Mover.class).then = "gate is open";
                }
            });
            String at = "signals-" + height + "-";
            var all = List.copyOf(editor.scene().entities());
            draw(at + "nothing");
            editor.select(all.get(all.size() - 3));
            app.editor().camera().target.set(10, 0, 6);
            app.editor().camera().distance = 18;
            draw(at + "gate");
            press("Signals");
            press("bridge down");
            draw(at + "list");
            press("Levels");
            draw(at + "levels");
            press("Object");
            editor.select(all.getLast());
            app.drawInterface(new MinecraftPainter(width, height));
            for (int i = 0; i < 60 && !app.editor().shows("On"); i++) {
                app.editor().pointer(width - 20, height / 2f);
                app.editor().scroll(-1);
                app.drawInterface(new MinecraftPainter(width, height));
            }
            press("On");
            for (int i = 0; i < 40; i++) app.editor().key("key.backspace", false, false);
            app.editor().typed("bridg");
            app.editor().key("key.down", false, false);
            draw(at + "choose");
        }
        small.values().removeIf(left -> left >= 0.5f);
        assertEquals(Map.of(), small);
    }

    private dev.deritu.blockgine.editor.SceneEditor editor() {
        return app.editor().editor();
    }

    /** Twice: the first time says where each thing is. */
    private void show(String name, ItemScreens screens, String over) throws IOException {
        float x = -100, y = -100;
        for (int i = 0; i < 2; i++) {
            MinecraftPainter painter = new MinecraftPainter(width, height);
            screens.draw(painter, width, height, GuiSprites.unit(width, height), x, y);
            if (!over.isEmpty() && i == 0) {
                Board.Area area = area(screens, over);
                x = area.x() + area.width() / 2;
                y = area.y() + area.height() / 2;
                continue;
            }
            done(name, painter);
            return;
        }
    }

    /** With a region and a copy, which show all the buttons, and the pointer on a block of the inventory. */
    private void building() throws IOException {
        var editor = app.editor();
        editor.key("key.b", false, false);
        for (String tool : List.of("Box", "Region")) {
            draw("building");
            var at = editor.find(tool);
            editor.pointer(at.x, at.y);
            editor.press(0, false);
            editor.release(0);
            // As if the pointer had left the buttons.
            draw("building");
            editor.pointer(width * 0.45f, height * 0.55f);
            editor.press(0, false);
            editor.pointer(width * 0.55f, height * 0.65f);
            editor.release(0);
        }
        editor.key("key.c", true, false);
        draw("building");
        var at = editor.find("minecraft:andesite");
        editor.pointer(at.x, at.y);
    }

    /** The HUD with all that it may show at once, which no match has. */
    private void everything(String end) throws IOException {
        Bindings data = app.bindings();
        Map<String, String> texts = Map.of("player.healthText", "87 / 160", "player.coins", "1250", "player.potions", "3", "player.manaText", "62", "player.respawn", "3", "boss.name", "Crystal Golem", "message.text", "The gate opens", "game.title", "Crystal Depths", "fallen.help", app.language().tr("E  Back to the door now"));
        for (String path : GameScreens.Kind.HUD.data) {
            if (data.type(path) == Float.class) data.number(path, () -> path.equals("player.health") ? 0.55f : 0.62f);
            else if (data.type(path) == Boolean.class) data.flag(path, () -> path.equals("game.won") || path.equals("game.lost") ? path.equals(end) : !path.equals("player.fallen") || end.isEmpty());
            else if (texts.containsKey(path)) data.text(path, () -> texts.get(path));
        }
        UiView hud = new GameScreens(data, app.language()).shipped(DepthsAssets.open(), GameScreens.Kind.HUD).view();
        hud.layout(width, height);
        MinecraftPainter painter = new MinecraftPainter(width, height);
        hud.draw(painter, width / 2f, height * 0.5f);
        done(end.isEmpty() ? "everything" : end.replace("game.", ""), painter);
    }

    @Test
    void theMapIsOneOfMinecraft() throws IOException {
        width = 1280;
        height = 720;
        code = "en";
        MiniMap map = new MiniMap(Rooms.of(Level.free()));
        EntityState hero = new EntityState(1, "hero:1.0.0.0.0.0", 6, 0, -4, 0, 0, "idle", 0, 1);
        MinecraftPainter painter = new MinecraftPainter(width, height);
        painter.rect(0, 0, width, height, 0, 0xFF405060);
        map.draw(painter, width, 2, java.util.Map.of("visited0", 3f), List.of(hero, new EntityState(500, "door", 6, 0, 0, 0, 0, "open", 0, 1), new EntityState(2, "hero:1.0.0.0.0.0", 60, 0, 4, 0, 0, "idle", 0, 1)), 1, dots -> dots.dot(9, -7, new Sight().player(2)), new Sight());
        done("map", painter);
        assertTrue(painter.has("gui:map/map_background") && !painter.has("gui:map/../gui/title/minecraft"));
    }

    @Test
    void thePlayersHaveTheirFaces() throws IOException {
        byte[] own = MinecraftPainter.FILES.read("textures/entity/player/wide/zuri.png");
        Things.Source source = new Things.Source() {
            @Override
            public dev.deritu.blockgine.minecraft.MinecraftFiles files() {
                return MinecraftPainter.FILES;
            }

            @Override
            public Things.Skin skin() {
                return new Things.Skin(own, false);
            }

            @Override
            public int version() {
                return 0;
            }
        };
        try (Things things = new Things(source, Runnable::run, Runnable::run)) {
            MinecraftPainter painter = new MinecraftPainter(640, 80);
            painter.rect(0, 0, 640, 80, 0, 0xFF405060);
            for (int i = 0; i < 9; i++) Company.face(painter, things.face(i, i == 8 ? things.own() : null), 8 + i * 70, 8, 64);
            if (SHEETS != null) painter.save(Path.of(SHEETS, "faces.png"));
            assertArrayEquals(own, things.face(3, things.own()).skin().bytes());
            java.util.Set<Integer> eyes = new java.util.HashSet<>();
            for (int i = 0; i < 9; i++) eyes.add(java.util.Arrays.hashCode(painter.out.getRGB(8 + i * 70, 8, 64, 64, null, 0, 64)));
            assertTrue(eyes.size() >= 8, "each one has another face: " + eyes.size());
        }
    }

    @Test
    void theShapesAreThoseOfMinecraft() {
        GuiSprites sprites = new GuiSprites(MinecraftPainter.FILES);
        assertEquals(new GuiSprites.Shape(GuiSprites.Kind.SLICED, true, 200, 20, 3, 3, 3, 3), sprites.shape("gui:widget/button"));
        assertEquals(new GuiSprites.Shape(GuiSprites.Kind.FIXED, true, 9, 9, 0, 0, 0, 0), sprites.shape("gui:hud/heart/full"));
        assertEquals(GuiSprites.Kind.TILED, sprites.shape("gui:menu_background").kind());
        assertNull(sprites.shape("gui:widget/no_such_thing"));
        assertNull(sprites.shape("gui:../../lang/en_us"));
    }
}
