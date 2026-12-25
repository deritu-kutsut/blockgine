package dev.deritu.blockgine.tutorial;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.editor.TutorialSteps;
import org.junit.jupiter.api.Test;

/** The Java host of the format of Tutorlume. */
class TutorialTest {
    private static String with(String steps) {
        return "{\"schemaVersion\":\"1.0\",\"id\":\"t\",\"title\":\"T\",\"steps\":[" + steps + "]}";
    }

    private static String step(String id, String goal) {
        return "{\"id\":\"" + id + "\",\"title\":\"One\",\"description\":\"Do it\",\"goal\":" + goal + "}";
    }

    @Test
    void readsStepsAndTheirGoals() {
        Tutorial tutorial = Tutorial.read(with(step("a", "{\"type\":\"all\",\"conditions\":[{\"type\":\"object-exists\",\"object\":{\"name\":\"barrel\"}},"
                + "{\"type\":\"property-equals\",\"object\":{\"name\":\"barrel\"},\"component\":\"mover\",\"property\":\"moveY\",\"value\":2}]}")));
        assertEquals("T", tutorial.title());
        Tutorial.Condition goal = tutorial.steps().getFirst().goal();
        assertEquals("barrel", goal.conditions().getFirst().name());
        assertEquals("mover", goal.conditions().get(1).of());
        assertEquals(2.0, goal.conditions().get(1).value());
        assertEquals("", tutorial.steps().getFirst().highlight());
        assertEquals(1, TutorialSteps.of(tutorial).size());
    }

    @Test
    void whatTheEditorCannotDoIsRefused() {
        String saved = "{\"type\":\"host\",\"check\":\"saved\"}";
        for (String wrong : new String[] {"", "[]", with(""), with(step("a", saved) + "," + step("a", saved)), with(step("a", "{\"type\":\"manual\"}")),
                with("{\"id\":\"a\",\"title\":\"One\",\"description\":\"Do it\"}"), with(step("a", "{\"type\":\"object-exists\"}")),
                with(step("a", saved)).replace("\"1.0\"", "\"2.0\""), with(step("a", saved).replace("\"goal\"", "\"doIt\":[],\"goal\""))})
            assertThrows(IllegalArgumentException.class, () -> Tutorial.read(wrong), wrong);
        Tutorial unknown = Tutorial.read(with(step("a", "{\"type\":\"not\",\"condition\":{\"type\":\"host\",\"check\":\"flown\"}}")));
        assertThrows(IllegalArgumentException.class, () -> TutorialSteps.of(unknown));
    }
}
