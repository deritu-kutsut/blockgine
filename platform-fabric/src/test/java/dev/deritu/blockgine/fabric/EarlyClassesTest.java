package dev.deritu.blockgine.fabric;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.deritu.blockgine.core.Engine;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EarlyClassesTest {
    @Test
    void theClassesOfTheEngineAreFoundAndOddFilesDoNotMatter(@TempDir Path folder) throws Exception {
        Path root = Path.of(BlockgineClient.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        if (Files.isDirectory(root)) assertTrue(EarlyClasses.load(root, getClass().getClassLoader()) > 20);
        Path own = Files.createDirectories(folder.resolve("dev/deritu/blockgine/core")), mixin = Files.createDirectories(folder.resolve("dev/deritu/blockgine/fabric/mixin"));
        for (Path file : new Path[] {own.resolve(Engine.class.getSimpleName() + ".class"), own.resolve("Nothing.class"), own.resolve("notes.txt"), mixin.resolve("Any.class")}) Files.createFile(file);
        assertEquals(1, EarlyClasses.load(folder, getClass().getClassLoader()));
        assertEquals(0, EarlyClasses.load(folder.resolve("missing"), getClass().getClassLoader()));
    }
}
