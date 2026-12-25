package dev.deritu.blockgine;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.core.EventBus;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.editor.EditorHost;
import dev.deritu.blockgine.game.PluginMatch;
import dev.deritu.blockgine.input.InputMap;
import dev.deritu.blockgine.logic.ServerComponent;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.plugin.MatchEnded;
import dev.deritu.blockgine.plugin.MatchStarted;
import dev.deritu.blockgine.plugin.Permission;
import dev.deritu.blockgine.plugin.PluginFolder;
import dev.deritu.blockgine.plugin.PluginHost;
import dev.deritu.blockgine.plugin.PluginManifest;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.UiPainter;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Compiles and runs the code of docs/PLUGINS.md, so that the guide never shows something that does not work. */
class GuideTest {
    @TempDir
    static Path folder;
    private static String guide;
    private static Path classes;

    private final AssetDatabase assets = new AssetDatabase();
    private final EventBus events = new EventBus();
    private final PluginHost host = new PluginHost(assets, events);

    private static List<String> blocks(String language) {
        return Pattern.compile("(?ms)^```" + language + "\\R(.*?)^```$").matcher(guide).results().map(found -> found.group(1)).toList();
    }

    private static String find(String pattern, String text) {
        Matcher matcher = Pattern.compile(pattern).matcher(text);
        assertTrue(matcher.find(), "no " + pattern + " in\n" + text);
        return matcher.group(1);
    }

    @BeforeAll
    static void compile() throws IOException {
        guide = Files.readString(Path.of(System.getProperty("blockgine.guide"))).replace("\r\n", "\n");
        classes = Files.createDirectories(folder.resolve("classes"));
        List<String> arguments = new ArrayList<>(List.of("-d", classes.toString(), "-cp", System.getProperty("java.class.path"), "-proc:none", "-encoding", "UTF-8"));
        for (String block : blocks("java")) {
            Path file = folder.resolve("src").resolve(find("(?m)^package ([\\w.]+);", block).replace('.', '/')).resolve(find("(?m)^(?:public )?final class (\\w+)", block) + ".java");
            Files.createDirectories(file.getParent());
            assertFalse(Files.exists(file), "twice in the guide: " + file);
            arguments.add(Files.writeString(file, block).toString());
        }
        assertTrue(arguments.size() > 12, "the guide has lost its code");
        var out = new java.io.ByteArrayOutputStream();
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, out, out, arguments.toArray(String[]::new)), () -> out.toString(StandardCharsets.UTF_8));
    }

    /** A jar with the classes of one package of the guide. */
    private static Path jar(Path file, String manifest, String name) throws IOException {
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(file)); Stream<Path> all = Files.walk(classes.resolve("example").resolve(name))) {
            out.putNextEntry(new JarEntry("blockgine-plugin.json"));
            out.write(manifest.getBytes(StandardCharsets.UTF_8));
            for (Path one : all.filter(Files::isRegularFile).toList()) {
                out.putNextEntry(new JarEntry(classes.relativize(one).toString().replace('\\', '/')));
                Files.copy(one, out);
            }
        }
        return file;
    }

    private void load(String name, String main, Permission permission) throws IOException {
        String manifest = "{\"id\":\"%s\",\"version\":\"1\",\"engine\":\"0.1.0\",\"main\":\"example.%s.%s\",\"permissions\":[\"%s\"]}".formatted(name, name, main, permission);
        host.load(jar(Files.createTempFile(folder, name, ".jar"), manifest, name), Set.of(permission));
    }

    @Test
    void theFirstPluginWorksAsItIsWritten() throws IOException {
        Path plugins = Files.createDirectories(folder.resolve("plugins"));
        jar(plugins.resolve("dice.jar"), blocks("json").getFirst(), "dice");
        try (PluginFolder found = new PluginFolder(plugins, new SaveStore(folder.resolve("saves")), host)) {
            found.scan();
            assertEquals(PluginFolder.State.WAITING, found.entries().getFirst().state());
            found.accept("dice.jar");
            assertEquals(PluginFolder.State.ON, found.entries().getFirst().state(), found.entries().getFirst().reason());

            EditorHost.Item die = assets.extensions().items().getFirst();
            assertEquals("Dice", die.group());
            assertEquals("die", die.name());
            Entity entity = new Scene().create("die");
            die.fill().accept(entity);
            ServerComponent dice = (ServerComponent) entity.components().getFirst();
            assertDoesNotThrow(() -> dice.getClass().getField("on").set(dice, "Button 1"));
            List<String> sent = new ArrayList<>();
            dice.tick(1, sent::add);
            dice.hear("button 1");
            for (int i = 0; i < 3; i++) dice.tick(1, sent::add);
            assertEquals(1, sent.size());
            assertTrue(sent.getFirst().equals("heads " + entity.id()) || sent.getFirst().equals("tails " + entity.id()), sent.toString());
        }
    }

    @Test
    void theListenerHearsAMatch() throws IOException {
        load("tally", "TallyPlugin", Permission.EVENTS);
        events.post(new MatchStarted("", false));
        events.post(new GameEvent("death", 500, 0, 0, 0, 0));
        events.post(new MatchEnded(true));
    }

    @Test
    void theImporterReadsItsFile() throws IOException {
        load("heights", "HeightsPlugin", Permission.IMPORTERS);
        assets.mount("test", path -> "0 1 0\n0 2 0\n".getBytes(StandardCharsets.UTF_8));
        ModelData ground = assets.model(new ResourceId("test", "models/hill.heights"));
        assertEquals(4, ground.triangleCount());
        BakedMesh mesh = new BakedMesh(ground);
        assertEquals(2, mesh.max.y);
        // The front of each triangle looks up.
        for (int i = 0; i < mesh.indices.length; i += 3) {
            float[] v = mesh.rest;
            int a = mesh.indices[i] * BakedMesh.STRIDE, b = mesh.indices[i + 1] * BakedMesh.STRIDE, c = mesh.indices[i + 2] * BakedMesh.STRIDE;
            assertTrue((v[b + 2] - v[a + 2]) * (v[c] - v[a]) - (v[b] - v[a]) * (v[c + 2] - v[a + 2]) > 0);
        }
    }

    @Test
    void theGameIsPlayed() throws IOException {
        load("chase", "ChasePlugin", Permission.GAMES);
        PluginMatch.Entry entry = assets.extensions().games().getFirst();
        assertEquals("chase:chase", entry.id());
        InputMap input = new InputMap();
        input.press("key.d");
        List<String> texts = new ArrayList<>(), sounds = new ArrayList<>();
        UiPainter painter = (UiPainter) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {UiPainter.class}, (proxy, method, values) -> {
            if (method.getName().equals("text")) texts.add((String) values[0]);
            return null;
        });
        AudioOutput audio = (sound, volume, pitch, pan) -> sounds.add(sound);
        try (PluginMatch match = PluginMatch.host(entry, PluginMatch.files(entry, assets, List.of(), folder), audio, input, "One", null, 0)) {
            // The light starts five metres to the right.
            for (int i = 0; i < 60; i++) match.update(1 / 30f, 800, 600);
            assertFalse(match.failed());
            match.drawInterface(painter);
            assertNotEquals("Points 0", texts.getFirst());
            assertTrue(sounds.contains("coin"));
            assertFalse(match.view().still().getFirst().batches().isEmpty());
            assertFalse(match.view().draw().batches().isEmpty());
            assertEquals(1, match.view().lights().points.size());
            assertFalse(match.failed());
        }
    }

    @Test
    void theGuideNamesEveryPermission() {
        for (Permission permission : Permission.values()) assertTrue(guide.contains("| `" + permission + "` |"), permission.name());
        for (String json : blocks("json")) assertTrue(PluginManifest.parse(json).supports(dev.deritu.blockgine.core.Engine.VERSION));
    }
}
