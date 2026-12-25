package dev.deritu.examples.gemrush;

import java.util.HashSet;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.input.PadInput;
import dev.deritu.blockgine.input.Pad;
import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.core.EventBus;
import dev.deritu.blockgine.game.PluginMatch;
import dev.deritu.blockgine.input.InputMap;
import dev.deritu.blockgine.plugin.Permission;
import dev.deritu.blockgine.plugin.PluginHost;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The finished jar, loaded as the game does. */
class JarTest {
    @TempDir
    Path folder;

    @Test
    void theJarOnlyNeedsThePermissionToBringGames() throws Exception {
        Path jar = Path.of(System.getProperty("plugin.jar"));
        AssetDatabase assets = new AssetDatabase();
        PluginHost host = new PluginHost(assets, new EventBus());
        assertEquals(List.of(Permission.GAMES), PluginHost.inspect(jar).permissions());
        assertThrows(SecurityException.class, () -> host.load(jar, Set.of()));
        host.load(jar, Set.of(Permission.GAMES));
        PluginMatch.Entry entry = assets.extensions().games().getFirst();
        assertEquals("gem-rush:arena", entry.id());
        assertEquals("Gem Rush", entry.title());
        assertEquals("plugin gem-rush", entry.game().getClass().getClassLoader().getName(), "from the jar and nowhere else");
        try (PluginMatch match = PluginMatch.host(entry, PluginMatch.files(entry, assets, List.of(), folder), AudioOutput.SILENT, new InputMap(), "One", null, 0)) {
            for (int i = 0; i < 30 * 10; i++) match.update(1 / 30f, 1280, 720);
            assertFalse(match.failed());
            assertEquals(1, match.client().stats().get("phase"));
            assertTrue(match.view().draw().batches().get("").vertexCount() > 0);
        }
        aPadAndOtherKeys(entry, assets);
        host.unload("gem-rush");
        assertTrue(assets.extensions().games().isEmpty());
    }

    /** The plugin only names its actions. The keys that the player chose and the gamepad come through them. */
    private void aPadAndOtherKeys(PluginMatch.Entry entry, AssetDatabase assets) throws Exception {
        InputMap input = new InputMap();
        input.choose("dash", false, "key.j");
        Pad.State now = new Pad.State();
        PadInput pads = new PadInput();
        Pad pad = state -> {
            state.leftX = now.leftX;
            System.arraycopy(now.down, 0, state.down, 0, now.down.length);
            return true;
        };
        try (PluginMatch match = PluginMatch.host(entry, PluginMatch.files(entry, assets, List.of(), folder), AudioOutput.SILENT, input, "One", null, 0)) {
            float[] far = new float[2];
            for (int i = 0; i < 30 * 5; i++) match.update(1 / 30f, 1280, 720);
            for (int i = 0; i < 2; i++) {
                float before = x(match);
                now.leftX = i == 0 ? 0.5f : 1;
                for (int frame = 0; frame < 15; frame++) {
                    pads.read(pad, 1 / 30f);
                    pads.feed(input);
                    match.update(1 / 30f, 1280, 720);
                }
                far[i] = x(match) - before;
            }
            assertTrue(far[0] > 0.1f && far[0] < far[1] * 0.8f, "the stick is as fine as it is: " + far[0] + ", " + far[1]);
            input.press("key.space");
            assertFalse(input.down("dash"));
            input.press("key.j");
            for (int i = 0; i < 3; i++) match.update(1 / 30f, 1280, 720);
            assertTrue(match.client().stats().get("rest") > 0, "the new key does it");
            Set<String> texts = new HashSet<>();
            for (boolean padUsed : new boolean[] {false, true}) {
                input.pad(padUsed);
                match.view().drawInterface(new UiPainter() {
                    public void rect(float x, float y, float w, float h, float radius, int color) {}

                    public void ellipse(float x, float y, float w, float h, int color) {}

                    public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
                        texts.add(text);
                    }

                    public void lines(List<Line> lines, float x, float y, float w, float h) {}

                    public void image(String image, float x, float y, float w, float h, int tint) {}
                }, match.client(), 1280, 720);
            }
            assertTrue(texts.containsAll(Set.of("J   Dash and push", "A   Dash and push", "W A S D   Move", "Left stick   Move")), texts.toString());
            assertFalse(match.failed());
        }
    }

    private static float x(PluginMatch match) {
        return match.client().entities().get(match.client().player()).x();
    }
}
