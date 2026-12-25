package dev.deritu.crystaldepths;

import dev.deritu.blockgine.editor.Guide;
import dev.deritu.blockgine.editor.TutorialSteps;
import dev.deritu.blockgine.tutorial.Tutorial;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The tutorials of the editor by level, each in a file of Tutorlume. Their English texts are translated by the files of {@link #LANG},
 * as the rest of the interface.
 */
final class DepthsTutorials {
    static final String FOLDER = "/crystal-depths-tutorials", LANG = FOLDER + "/lang";
    static final List<Guide.Course> COURSES = List.of(
            new Guide.Course("beginner", "Beginner", "Beginner tutorial"),
            new Guide.Course("intermediate", "Intermediate", "Intermediate tutorial"),
            new Guide.Course("professional", "Professional", "Professional tutorial"));
    static final Map<String, List<Guide.Step>> STEPS = steps();

    private DepthsTutorials() {}

    static Tutorial tutorial(String course) {
        try (InputStream in = DepthsTutorials.class.getResourceAsStream(FOLDER + "/" + course + ".tutorial.json")) {
            if (in == null) throw new IllegalStateException("Missing tutorial " + course);
            return Tutorial.read(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Map<String, List<Guide.Step>> steps() {
        Map<String, List<Guide.Step>> steps = new LinkedHashMap<>();
        for (Guide.Course course : COURSES) steps.put(course.id(), TutorialSteps.of(tutorial(course.id())));
        return steps;
    }
}
