package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What docs/MAKING_GAMES.md says is on the screen, and its first level works. */
class GuideTest {
    @TempDir
    Path folder;

    private DepthsEditor editor;
    private Scene scene;

    private Entity place(String item, float x, float z) {
        Entity entity = scene.create(item);
        entity.transform.position.set(x, 0, z);
        editor.palette().stream().filter(one -> one.name().equals(item)).findFirst().orElseThrow().fill().accept(entity);
        return entity;
    }

    @Test
    void theLevelOfTheGuideHasNothingWrong() {
        editor = new DepthsEditor(folder, null, new Language(), open -> {}, level -> {}, () -> {});
        scene = Level.blank(3);
        place("little golem", 11, 8);
        Entity key = place("key", 30, 12);
        Entity gate = place("gate", 41, 6);
        gate.transform.yaw((float) Math.PI / 2);
        assertEquals("key " + key.id(), gate.get(Mover.class).on);
        place("message zone", 23, 6);
        place("warrior", 60, 8);
        scene.all(Spawner.class).stream().filter(spawner -> spawner.kind.equals("altar")).findFirst().orElseThrow().entity().remove();
        Goal goal = place("goal", 5, 2).get(Goal.class);
        goal.win = "room 2 cleared";
        goal.text = "Defeat the warrior";
        assertEquals(List.of(), editor.problems(scene));
        // And the gate does close the way.
        gate.get(Mover.class).on = "";
        gate.get(Mover.class).moveY = 0;
        assertNotEquals(List.of(), editor.problems(scene));
    }

    @Test
    void whatIsInBoldIsOnTheScreen() throws IOException {
        Set<String> known = new TreeSet<>(Set.of("Blockgine", "+", "+ Collider", "+ Camera", "Objects"));
        for (String file : List.of("/blockgine/lang/es.json", "/crystal-depths/lang/es.json")) {
            known.addAll(new Gson().fromJson(new String(Language.class.getResourceAsStream(file).readAllBytes(), StandardCharsets.UTF_8), JsonObject.class).keySet());
        }
        Set<String> missing = new TreeSet<>();
        for (String guide : List.of("MAKING_GAMES", "SCRIPTING")) {
            Pattern.compile("\\*\\*([^*]+)\\*\\*").matcher(Files.readString(Path.of("../docs/" + guide + ".md"))).results().forEach(found -> missing.add(found.group(1).replaceFirst("^\\+ (New line|Answer|Condition|Deed|Task|Step|Move|Phase|Weakness|Effect)$", "$1")));
        }
        // The recipes begin with their own name, which ends in a full stop.
        missing.removeIf(text -> text.endsWith("."));
        assertTrue(missing.size() > 60, "only " + missing.size());
        missing.removeAll(known);
        assertEquals(Set.of(), missing);
    }
}
