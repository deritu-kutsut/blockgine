package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.deritu.blockgine.editor.EditorHost.Problem;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The small levels that the editor gives to start from. */
class SamplesTest {
    static List<Problem> problems(Scene scene) {
        List<String> game = new ArrayList<>(List.of("start"));
        for (int room = 0; room < Rooms.MAX_FREE; room++) game.add(CrystalDepthsGame.clearedSignal(room));
        List<Problem> all = new ArrayList<>(LevelCheck.of(scene, Level.serializer(), game, model -> true, model -> List.of(), sound -> true));
        all.addAll(WayCheck.all(scene, Rooms.of(scene)));
        return all;
    }

    @ParameterizedTest
    @EnumSource(Samples.class)
    void theCheckHasNothingToSay(Samples sample) {
        assertEquals(List.of(), problems(sample.played()).stream().filter(p -> !p.text().equals("Its model has no animation called {0}")).map(p -> p.text() + " " + p.values() + " " + (p.entity() == null ? "" : p.entity().name)).toList());
    }

    @ParameterizedTest
    @EnumSource(Samples.class)
    void itsModelsAreThere(Samples sample) {
        for (var model : sample.make().all(dev.deritu.blockgine.scene.ModelRenderer.class)) if (model.model.startsWith("crystal-depths:")) {
            assertTrue(SamplesTest.class.getResource("/" + model.model.replace(':', '/')) != null, model.model);
        }
    }

    @ParameterizedTest
    @EnumSource(Samples.class)
    void somebodyWinsItAloneAndWithAnother(Samples sample) {
        for (int players = 1; players <= 2; players++) {
            float[] end = QuestTest.bots(sample.played(), players, 300);
            System.out.println(sample + " " + players + " " + end[0] + " " + end[1]);
            assertEquals(1, end[0], sample.title + " with " + players + " after " + end[1]);
        }
    }

    @Test
    void eachShowsAnotherCamera() {
        List<Angle> seen = List.of(Samples.values()).stream().map(sample -> Angle.of(sample.make())).toList();
        assertTrue(seen.containsAll(List.of(Angle.values())), "" + seen);
    }
}
