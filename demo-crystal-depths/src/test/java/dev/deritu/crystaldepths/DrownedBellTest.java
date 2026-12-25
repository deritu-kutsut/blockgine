package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.editor.EditorHost.Problem;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The files of the story that comes with the game. {@link DrownedBellPlayTest} plays it. */
class DrownedBellTest {
    static final Path FILES = Path.of("src/main/resources/crystal-depths/story/bell");

    @TempDir
    Path folder;

    static void copy(Path to) throws IOException {
        try (var files = Files.walk(FILES)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                Path copy = to.resolve(FILES.relativize(file).toString());
                Files.createDirectories(copy.getParent());
                Files.copy(file, copy);
            }
        }
    }

    @Test
    void theFilesAreWhatTheSourceWrites() throws IOException {
        for (Map.Entry<String, String> file : DrownedBell.files().entrySet()) assertEquals(file.getValue(), Files.readString(FILES.resolve(file.getKey())), file.getKey() + ": run gradlew writeStory");
        try (var scenes = Files.list(FILES.resolve("scenes"))) {
            assertEquals(DrownedBell.LEVELS.size(), scenes.count());
        }
    }

    /** What the button Check of the editor says of each level. */
    @Test
    void checkHasNothingToSay() throws IOException {
        copy(folder);
        List<String> found = new ArrayList<>();
        for (String level : DrownedBell.LEVELS) {
            DepthsEditor editor = new DepthsEditor(folder, level, new Language(), open -> {}, chosen -> {}, () -> {});
            // It reads the tasks with it.
            editor.palette();
            SceneSerializer serializer = Level.serializer();
            Scene scene = serializer.read(DepthsAssets.blueprints(serializer, name -> DepthsAssets.blueprintText(folder, name)).edit(editor.scene(), new ArrayList<>()));
            for (Problem problem : editor.problems(scene)) found.add(level + ": " + LevelCheckTest.text(problem) + (problem.entity() == null ? "" : " [" + problem.entity().name + " " + problem.entity().transform.position + "]"));
        }
        assertEquals(List.of(), found, String.join("\n", found));
    }
}
