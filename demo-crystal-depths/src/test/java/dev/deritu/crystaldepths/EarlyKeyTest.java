package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Keys that arrive before the first frame of a window with a list. */
class EarlyKeyTest {
    @TempDir
    Path folder;

    @Test
    void aKeyMayComeBeforeTheListIsDrawn() {
        for (boolean drawn : new boolean[] {false, true}) for (String list : new String[] {"games", "levels", "story"}) {
            DepthsApp app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder, "Ana", "en_us", () -> {});
            if (drawn) app.frame(0.034f, 1280, 720);
            app.action(list);
            for (String key : new String[] {"key.down", "key.up", "key.page.down", "key.end", "key.tab"}) app.key(key, false);
            app.frame(0.034f, 1280, 720);
            assertTrue(app.inMenu(), list);
            app.close();
        }
    }
}
