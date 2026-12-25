package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.asset.ModelImporter;
import dev.deritu.blockgine.asset.ObjImporter;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.MovingPart;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.plugin.Extensions;
import dev.deritu.blockgine.plugin.MatchEnded;
import dev.deritu.blockgine.plugin.MatchStarted;
import dev.deritu.blockgine.plugin.Plugin;
import dev.deritu.blockgine.plugin.PluginContext;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.plugin.Permission;
import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.constant.ClassDesc;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.stream.Stream;
import dev.deritu.blockgine.ui.UiView;
import org.junit.jupiter.api.io.TempDir;

/** Plugins as a player meets them: a jar in the folder, the menu, the editor and a match. */
class PluginsTest {
    private static final float W = 1280, H = 720;
    private static final List<Object> HEARD = new ArrayList<>();

    /** Reads .shape files, which are OBJ with another name, and listens to the matches. */
    public static class Shapes implements Plugin {
        @Override
        public void enable(PluginContext context) {
            context.addImporter(new ModelImporter() {
                @Override
                public List<String> extensions() {
                    return List.of("shape");
                }

                @Override
                public ModelData load(String name, byte[] file, Siblings siblings) {
                    return new ObjImporter().load(name, file, siblings);
                }
            });
            context.on(MatchStarted.class, HEARD::add);
            context.on(MatchEnded.class, HEARD::add);
            context.on(GameEvent.class, event -> {
                HEARD.add(event);
                throw new LinkageError("a listener that fails must not end the match");
            });
        }
    }

    @TempDir
    Path root;
    private Path folder, plugins;
    private DepthsApp app;
    private Extensions extensions;

    @BeforeEach
    void open() throws IOException {
        HEARD.clear();
        folder = root.resolve("blockgine");
        plugins = Files.createDirectories(folder.resolve("plugins"));
    }

    @AfterEach
    void close() {
        if (app != null) app.close();
    }

    private DepthsApp start(Path folder) {
        return new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder, "Ana", "en_us", () -> {});
    }

    private void example() throws IOException {
        Files.copy(Path.of(System.getProperty("blockgine.example")), plugins.resolve("spinner.jar"));
    }

    private void shapes() throws IOException {
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(plugins.resolve("shapes.jar")))) {
            out.putNextEntry(new JarEntry("blockgine-plugin.json"));
            out.write(("{\"id\":\"shapes\",\"version\":\"2\",\"engine\":\"0.1.0\",\"main\":\"" + Shapes.class.getName() + "\",\"permissions\":[\"IMPORTERS\",\"EVENTS\",\"FULL_ACCESS\"]}").getBytes(StandardCharsets.UTF_8));
        }
    }

    /** The texts on screen and where they are. */
    private Map<String, float[]> frame() {
        app.frame(0.05f, W, H);
        if (app.scene() != null) {
            app.scene().still();
            app.scene().draw();
        }
        Map<String, float[]> texts = new HashMap<>();
        app.drawInterface(new UiPainter() {
            public void rect(float x, float y, float w, float h, float radius, int color) {}

            public void ellipse(float x, float y, float w, float h, int color) {}

            public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
                texts.putIfAbsent(text, new float[] {x + w / 2, y + h / 2});
            }

            public void lines(List<Line> lines, float x, float y, float w, float h) {}

            /** So that no text is cut into lines, and a test finds it whole. */
            public float textWidth(String text, float size, boolean bold) {
                return 0;
            }

            public void image(String image, float x, float y, float w, float h, int tint) {}
        });
        return texts;
    }

    private void click(String text) {
        float[] at = frame().get(text);
        assertNotNull(at, "not on screen: " + text);
        app.click(at[0], at[1]);
    }

    /** One of the buttons with only a picture. */
    private void icon(String name) {
        frame();
        var box = app.menu().box(name);
        app.click(box.x() + box.width() / 2, box.y() + box.height() / 2);
    }

    private void shows(String start) {
        assertTrue(frame().keySet().stream().anyMatch(text -> text.startsWith(start)), start + " is not in " + frame().keySet());
    }

    /** Clicks on something of the editor. */
    private void press(String label) {
        frame();
        Vector3f at = app.editor().find(label);
        press(at.x, at.y);
    }

    private void press(float x, float y) {
        app.editor().pointer(x, y);
        app.editor().press(0, false);
        // Play and Exit leave the editor.
        if (app.editor() != null) app.editor().release(0);
    }

    /** Puts a surprise wall in the first room, as a person does. */
    private Entity wall() {
        press("Search");
        app.editor().typed("surprise");
        shows("Surprise walls");
        press("+ surprise wall");
        press(W / 2, H / 2);
        Entity wall = app.editor().editor().scene().all(Mover.class).stream().map(Mover::entity).filter(e -> e.name.equals("surprise wall")).findFirst().orElseThrow();
        app.editor().editor().change(() -> wall.transform.position.set(6, 0, 6));
        return wall;
    }

    private void startWithAssets() {
        var assets = DepthsAssets.open();
        extensions = assets.extensions();
        app = new DepthsApp(assets, (name, volume, pitch, pan) -> {}, folder, "Ana", "en_us", () -> {});
    }

    /** Whoever accepts has to read all of it. */
    @Test
    void theWindowHasRoomForEveryPermissionAndItsWarning() throws Exception {
        jar("contained", Stream.of(Permission.values()).filter(permission -> permission != Permission.FULL_ACCESS).toList());
        jar("free", List.of(Permission.values()));
        startWithAssets();
        app.action("plugins");
        for (int plugin = 0; plugin < 2; plugin++) {
            hasRoom(plugin == 0 ? "limits" : "warning");
            app.key("key.down", false);
        }
    }

    private void jar(String id, List<Permission> permissions) throws IOException {
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(plugins.resolve(id + ".jar")))) {
            out.putNextEntry(new JarEntry("blockgine-plugin.json"));
            String all = String.join(",", permissions.stream().map(permission -> "\"" + permission + "\"").toList());
            out.write(("{\"id\":\"" + id + "\",\"version\":\"1\",\"engine\":\"0.1.0\",\"main\":\"Main\",\"permissions\":[" + all + "]}").getBytes(StandardCharsets.UTF_8));
            out.putNextEntry(new JarEntry("Main.class"));
            out.write(ClassFile.of().build(ClassDesc.of("Main"), type -> {}));
        }
    }

    private void hasRoom(String text) {
        for (String code : DepthsApp.LANGUAGES) {
            app.language().use(code);
            app.frame(0.05f, W, H);
            List<UiView.Rect> lines = new ArrayList<>();
            app.drawInterface(new UiPainter() {
                public void rect(float x, float y, float w, float h, float radius, int color) {}

                public void ellipse(float x, float y, float w, float h, int color) {}

                public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
                    if (y >= app.menu().box("Plugin asks").y()) lines.add(new UiView.Rect(x, y, w, h));
                }

                public void lines(List<Line> lines, float x, float y, float w, float h) {}

                public void image(String image, float x, float y, float w, float h, int tint) {}

                /** The letters of Minecraft take about six pixels, and those of Chinese and Japanese nine. */
                public float textWidth(String text, float size, boolean bold) {
                    return text.chars().map(c -> c >= 0x2E80 ? 9 : 6).sum() * size / 10;
                }
            });
            float down = 0, end = app.menu().box("Plugin accept").y();
            assertTrue(lines.size() >= Permission.values().length + 2 + 2, code + ": " + lines.size());
            for (UiView.Rect line : lines) {
                if (line.y() >= end) continue;
                assertTrue(line.y() >= down - 1 && line.y() + line.height() <= end + 1, text + " " + code + ": " + line);
                down = line.y() + line.height();
            }
        }
    }

    @Test
    void theMenuAsksBeforeAnythingRuns() throws IOException {
        example();
        startWithAssets();
        assertEquals(List.of(), extensions.items());
        icon("Plugins");
        assertTrue(app.choosing(), "the box of the address makes room");
        for (String text : List.of("Surprise walls  1.0", "Waiting for your answer", "What it asks for:", "To add components and objects to the editor")) shows(text);
        shows("Contained: it cannot open your files");
        assertTrue(frame().keySet().stream().noneMatch(text -> text.contains("NOT contained")));
        assertFalse(frame().containsKey("New game"));
        assertFalse(frame().containsKey("Turn off"));
        assertEquals(List.of(), extensions.items(), "showing it does not run it");
        click("Accept");
        shows("It is on");
        assertEquals(1, extensions.items().size());
        assertFalse(frame().containsKey("Accept"));
        click("Turn off");
        shows("Turned off");
        assertEquals(List.of(), extensions.items());
        click("Accept");
        Files.writeString(plugins.resolve("zzz.jar"), "damaged");
        click("Back");
        icon("Plugins");
        app.key("key.down", false);
        shows("zzz.jar");
        shows("It does not work  -  The jar is damaged");
        assertFalse(app.menu().offers("plugin accept") || app.menu().offers("plugin off"));
        assertTrue(app.back() && !app.choosing() && !app.back());
        // In the editor and in a match nothing changes, whoever asks.
        app.key("key.down", false);
        app.action("editor");
        app.action("plugin off");
        assertEquals(1, extensions.items().size());
        app.close();
        assertEquals(List.of(), extensions.items());
        startWithAssets();
        assertEquals(1, extensions.items().size(), "the answer is remembered");
    }

    @Test
    void anEmptyFolderSaysWhatToDo() {
        startWithAssets();
        icon("Plugins");
        shows("There are no plugins");
        app.action("plugin accept");
        app.action("plugin off");
        app.key("key.down", false);
        shows("There are no plugins. Put their jars in the folder blockgine/plugins");
    }

    @Test
    void theExampleWorksInTheEditorAndInAMatch() throws Exception {
        example();
        startWithAssets();
        app.action("plugins");
        app.action("plugin accept");
        app.action("plugins back");
        app.action("editor");
        frame();
        Entity wall = wall();
        app.editor().select(wall);
        shows("Spinner:spinner");
        shows("Shortest");
        app.editor().editor().duplicate(5);
        app.editor().editor().undo();
        int count = app.editor().editor().scene().entities().size();
        app.editor().key("key.s", true, false);
        Path scene = folder.resolve("project/scenes/dungeon.scene.json");
        String text = Files.readString(scene);
        assertTrue(text.contains("\"spinner:spinner\""));

        // It turns the wall in the match, by itself.
        app.action("editor");
        assertEquals(count, app.editor().editor().scene().entities().size());
        press("Play");
        float most = 0;
        for (int i = 0; i < 150; i++) {
            frame();
            for (EntityState state : app.session().client().entities().values()) if (state.type().equals(MovingPart.TYPE)) most = Math.max(most, Math.abs(state.yaw()));
        }
        assertTrue(most > 1, "turned " + most);
        app.action("leave");

        // Without the plugin the level says what it lacks, and nothing takes its place.
        app.close();
        startWithAssets();
        app.action("plugins");
        app.action("plugin off");
        app.action("plugins back");
        app.action("levels");
        app.action("level play");
        assertNull(app.session());
        shows("Cannot play: It needs a plugin that is not on, for the component spinner:spinner");
        app.action("levels back");
        app.action("editor");
        assertNull(app.editor());
        shows("Cannot open the level: It needs a plugin that is not on, for the component spinner:spinner");
        assertEquals(text, Files.readString(scene));
        // Another level of the game can still be opened.
        Files.writeString(folder.resolve("project/scenes/other.scene.json"), Level.serializer().write(Level.blank(1)));
        app.action("editor");
        assertNotNull(app.editor());
        shows("Cannot open the level: ");
        app.editor().key("key.s", true, false);
        assertEquals(text, Files.readString(scene), "saving goes to the other level");
    }

    @Test
    void aGuestWithoutThePluginIsToldWhichOne() throws Exception {
        example();
        startWithAssets();
        app.action("plugins");
        app.action("plugin accept");
        app.action("plugins back");
        app.action("editor");
        wall();
        app.editor().key("key.s", true, false);
        var assets = DepthsAssets.open(folder.resolve("project"), () -> DepthsAssets.MAIN, extensions);
        try (DepthsSession host = DepthsSession.host(assets, "Host", new Progress(), p -> {}, InetAddress.getLoopbackAddress(), 0); DepthsApp guest = start(root.resolve("guest"))) {
            guest.address(host.invitation().text());
            guest.action("join");
            for (int i = 0; i < 400 && guest.session() != null; i++) {
                host.update(0.05f, () -> {});
                guest.frame(0.05f, W, H);
                Thread.sleep(5);
            }
            assertNull(guest.session());
            DepthsApp mine = app;
            app = guest;
            shows("Cannot play: It needs a plugin that is not on, for the component spinner:spinner");
            app = mine;
        }
    }

    @Test
    void importersAndEventsReachTheGame() throws IOException {
        shapes();
        Path models = Files.createDirectories(folder.resolve("project/models"));
        Files.writeString(models.resolve("tent.shape"), "v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n");
        startWithAssets();
        app.action("plugins");
        app.action("plugin accept");
        app.action("editor");
        frame();
        Entity tent = app.editor().editor().scene().create("tent");
        app.editor().editor().change(() -> {
            tent.transform.position.set(new Vector3f(6, 0, 6));
            tent.add(new ModelRenderer("project:models/tent.shape"));
        });
        assertFalse(frame().keySet().stream().anyMatch(text -> text.startsWith("No importer")));
        press("Play");
        assertNotNull(app.session(), "a match loads it too");
        for (int i = 0; i < 20; i++) frame();
        assertEquals(List.of(new MatchStarted("dungeon", false)), HEARD.stream().filter(MatchStarted.class::isInstance).toList());
        app.autoplay();
        for (int i = 0; i < 2500 && app.stats().getOrDefault("won", 0f) == 0; i++) frame();
        frame();
        assertEquals(1, HEARD.stream().filter(GameEvent.class::isInstance).count(), "one that fails is not called again");
        assertInstanceOf(MatchStarted.class, HEARD.getFirst());
        assertEquals(new MatchEnded(true), HEARD.getLast());
        app.action("leave");
        assertEquals(3, HEARD.size(), "it ended only once");

        app.close();
        startWithAssets();
        app.action("new");
        for (int i = 0; i < 20; i++) frame();
        app.action("leave");
        assertEquals(List.of(new MatchStarted("", false), new MatchEnded(false)), HEARD.subList(3, HEARD.size()).stream().filter(event -> !(event instanceof GameEvent)).toList());
        app.action("plugins");
        app.action("plugin off");
        int heard = HEARD.size();
        app.action("plugins back");
        app.action("editor");
        frame();
        press("Play");
        assertNull(app.session(), "nothing reads the model any more");
        assertEquals(heard, HEARD.size());
    }
}
