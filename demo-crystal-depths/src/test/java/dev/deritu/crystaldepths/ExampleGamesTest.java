package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.logic.Sky;
import dev.deritu.blockgine.logic.SkyClock;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.project.Projects;
import dev.deritu.blockgine.ui.UiPainter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** A game made from an example, with its goal and its sky, on its way from its author to two friends. */
class ExampleGamesTest {
    @TempDir
    Path folder;

    private DepthsApp app(String who) {
        return new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder.resolve(who), who, "en_us", () -> {});
    }

    private static List<String> texts(DepthsApp app) {
        List<String> texts = new ArrayList<>();
        app.drawInterface(new UiPainter() {
            public void rect(float x, float y, float w, float h, float radius, int color) {}

            public void ellipse(float x, float y, float w, float h, int color) {}

            public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
                texts.add(text);
            }

            public void lines(List<Line> lines, float x, float y, float w, float h) {}

            /** So that no text is cut into lines. */
            public float textWidth(String text, float size, boolean bold) {
                return 0;
            }

            public void image(String image, float x, float y, float w, float h, int tint) {}
        });
        return texts;
    }

    private static void until(String what, BooleanSupplier done, DepthsApp... apps) throws InterruptedException {
        long limit = System.currentTimeMillis() + 20_000;
        while (!done.getAsBoolean()) {
            assertTrue(System.currentTimeMillis() < limit, what);
            for (DepthsApp app : apps) app.frame(0.034f, 1280, 720);
            Thread.sleep(2);
        }
    }

    private static float stat(DepthsApp app, String name) {
        return app.session().client().stats().getOrDefault(name, 0f);
    }

    private static EntityState sky(DepthsApp app) {
        return app.session().client().entities().values().stream().filter(state -> state.type().equals(SkyClock.TYPE)).findFirst().orElse(null);
    }

    @ParameterizedTest
    @EnumSource(Samples.class)
    void anExampleIsSharedInstalledPlayedByTwoAndSaved(Samples sample) throws Exception {
        String text = Level.serializer().write(sample.make());
        float hour = Sky.of(sample.make()).hour;
        Projects author = new Projects(folder.resolve("author"), text, () -> "x");
        Projects.Game made = author.create("Castle", "The gates", text);
        if (sample.rules() != null) Files.writeString(made.folder().resolve(Projects.RULES), DepthsAssets.write(sample.rules()));
        Path file = author.share(made, List.of(), (path, bytes) -> {});
        try (ZipFile zip = new ZipFile(file.toFile())) {
            String manifest = new String(zip.getInputStream(zip.getEntry("game.json")).readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(manifest.contains("\"format\": " + (sample == Samples.TWO_BANNERS || sample == Samples.NOWHERE_TO_HIDE ? 8 : sample.rules() == null ? 6 : 7)), manifest);
        }
        try (DepthsApp host = app("Ana"); DepthsApp guest = app("Leo")) {
            host.action("games");
            host.drop(List.of(file));
            host.action("game open");
            host.action("level host");
            until("the match", () -> host.session() != null && host.view() != null, host);
            guest.address(host.session().invitation().text());
            guest.action("join");
            until("both", () -> guest.view() != null && sky(guest) != null && host.session().client().members().size() == 2, host, guest);
            until("the title is gone", () -> host.view().time() > 6 && guest.view().time() > 6, host, guest);
            for (DepthsApp one : List.of(host, guest)) {
                List<String> seen = texts(one);
                assertTrue(seen.contains("The gates"), seen.toString());
                assertTrue(seen.stream().noneMatch(t -> t.contains("Depth ") || t.contains("Crystal")), seen.toString());
                // Those of the game have reached both, and what there is not is not on the screen of either.
                assertEquals(sample.rules() == null, one.items.texts.rules.usual());
                assertEquals(sample.rules() == null ? 100 : 3, stat(one, "maxHealth"));
                assertEquals(sample.rules() == null, seen.stream().anyMatch(t -> t.endsWith("Bag")), seen.toString());
                assertEquals(hour, sky(one).x(), 0.01f);
                assertNotNull(one.view().heaven);
                assertEquals(sample == Samples.UP_THE_CLIFF, one.view().camera().pitch < 0.3f, "from the side");
            }
            float passed = stat(host, "goalTime"), lives = stat(host, "lives");
            assertEquals(stat(host, "checkpoints"), stat(guest, "checkpoints"));
            guest.action("leave");
            host.action("leave");
            host.action("level continue");
            until("again", () -> host.session() != null && host.view() != null && sky(host) != null, host);
            assertEquals(hour, sky(host).x(), 0.01f);
            assertEquals(lives, stat(host, "lives"));
            assertTrue(sample != Samples.LONG_RUN || stat(host, "goalTime") <= passed + 0.5f, "the clock goes on");
        }
    }

    @Test
    void whatTheHostCallsTheLevelIsChecked() {
        assertEquals("The gates", named("The gates".getBytes(StandardCharsets.UTF_8)));
        assertEquals("ab", named("a\nb\u0007 ".getBytes(StandardCharsets.UTF_8)));
        assertNull(named(new byte[0]));
        assertNull(named("x".repeat(5000).getBytes(StandardCharsets.UTF_8)));
        assertNull(GameScreens.level(DepthsAssets.open()));
    }

    /** Also when the game has no name, but a dungeon is called by its depth. */
    @Test
    void theNameOfTheLevelIsSent() {
        for (String level : List.of("level 2", DepthsAssets.MAIN)) {
            var sent = GameScreens.shared(DepthsAssets.open(folder.resolve("nothing"), () -> level, DepthsAssets.open().extensions()));
            assertEquals(!level.equals(DepthsAssets.MAIN), sent.containsKey(DepthsAssets.LEVEL_NAME), level);
        }
        var sent = GameScreens.shared(DepthsAssets.open(folder.resolve("nothing"), () -> "x".repeat(5000), DepthsAssets.open().extensions()));
        assertFalse(sent.containsKey(DepthsAssets.LEVEL_NAME));
    }

    private static String named(byte[] file) {
        var assets = DepthsAssets.open();
        assets.mount(DepthsAssets.PROJECT, path -> {
            if (!path.equals(DepthsAssets.LEVEL_NAME)) throw new java.io.FileNotFoundException(path);
            return file;
        });
        return GameScreens.level(assets);
    }
}
