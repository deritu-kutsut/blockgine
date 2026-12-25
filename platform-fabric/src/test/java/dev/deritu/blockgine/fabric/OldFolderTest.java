package dev.deritu.blockgine.fabric;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OldFolderTest {
    @TempDir
    Path minecraft;

    private Path old() throws Exception {
        Path file = minecraft.resolve(OldFolder.BEFORE).resolve("games/one/save.json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "kept");
        return file;
    }

    @Test
    void whatWasMadeWithTheNameOfBeforeIsStillThere() throws Exception {
        old();
        Path now = OldFolder.moved(minecraft);
        assertEquals(minecraft.resolve("blockgine"), now);
        assertEquals("kept", Files.readString(now.resolve("games/one/save.json")));
        assertFalse(Files.exists(minecraft.resolve(OldFolder.BEFORE)));
        assertEquals(now, OldFolder.moved(minecraft));
    }

    @Test
    void aNewFolderIsNeverReplaced() throws Exception {
        Path old = old();
        Files.createDirectories(minecraft.resolve("blockgine"));
        assertEquals(minecraft.resolve("blockgine"), OldFolder.moved(minecraft));
        assertTrue(Files.exists(old));
    }

    @Test
    void withoutAnyItIsTheNewOne() {
        assertEquals(minecraft.resolve("blockgine"), OldFolder.moved(minecraft));
    }
}
