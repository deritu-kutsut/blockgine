package dev.deritu.examples.gemrush;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PredictionTest {
    private static final Set<String> ONLY_THE_SERVER_KNOWS = Set.of("hit", "pickup", "scored", "go", "over");

    @TempDir
    Path folder;

    /** From what the server says, the commands that it has not seen yet take the prediction to exactly the same place. */
    @Test
    void itArrivesWhereTheServerDoes() {
        int compared = 0, knocked = 0;
        for (int seed = 0; seed < 6; seed++) {
            Rules rules = new Rules(new SaveStore(folder), new Random(seed));
            Prediction prediction = new Prediction();
            Random random = new Random(seed * 31L + 7);
            rules.join(1, "One");
            float x = 0, z = 0;
            for (int block = 0; block < 400; block++) {
                EntityState start = own(rules);
                Map<String, Float> stats = rules.stats(1);
                prediction.world(rules.entities());
                prediction.reset(start, stats);
                boolean surprise = false;
                int length = 1 + random.nextInt(12);
                for (int i = 0; i < length; i++) {
                    if (random.nextInt(6) == 0) {
                        x = random.nextFloat() * 2 - 1;
                        z = random.nextFloat() * 2 - 1;
                    }
                    InputCommand command = new InputCommand(i, x, z, 0, random.nextInt(20) == 0 ? Motion.DASH : 0).sanitized();
                    rules.input(1, command, 1 / 30f);
                    rules.tick(1 / 30f);
                    prediction.apply(command, 1 / 30f);
                    List<GameEvent> events = rules.drainEvents();
                    surprise |= events.stream().anyMatch(event -> ONLY_THE_SERVER_KNOWS.contains(event.name()));
                }
                if (surprise) continue;
                EntityState server = own(rules), mine = prediction.state(start);
                assertEquals(server.x(), mine.x(), "seed " + seed + ", block " + block);
                assertEquals(server.z(), mine.z());
                assertEquals(server.yaw(), mine.yaw());
                compared++;
                if (stats.get("stun") > 0) knocked++;
            }
        }
        assertTrue(compared > 1000, "compared " + compared);
        assertTrue(knocked > 10, "also while it flies: " + knocked);
    }

    private static EntityState own(Rules rules) {
        return rules.entities().stream().filter(e -> e.id() == 1).findFirst().orElseThrow();
    }
}
