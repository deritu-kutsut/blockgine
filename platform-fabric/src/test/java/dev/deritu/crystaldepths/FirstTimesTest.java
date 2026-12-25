package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.management.ThreadMXBean;
import dev.deritu.crystaldepths.GameAbility.Does;
import dev.deritu.crystaldepths.GameAbility.Shape;
import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.LocalConnection;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.VertexBatch;
import dev.deritu.blockgine.scene.Scene;
import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What the frames in which an ability, those who come to help or many particles begin ask of the computer, for the first time and later. */
class FirstTimesTest {
    private static final ThreadMXBean THREADS = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    /** The room that the renderer has from the beginning for what moves. With more it makes another one, and the card has to wait. */
    private static final int ROOM = 1 << 20;

    @BeforeAll
    static void start() {
        GarbageTest.start();
    }

    private static GameAbility own(Scene level, String name, Shape shape, Does does, Consumer<GameAbility> fill) {
        GameAbility made = level.create("ability").add(new GameAbility());
        made.name = name;
        made.shape = shape.name().charAt(0) + shape.name().substring(1).toLowerCase(java.util.Locale.ROOT);
        made.rest = 4;
        made.cost = 20;
        GameAbility.Effect effect = new GameAbility.Effect();
        effect.kind = does.name().charAt(0) + does.name().substring(1).toLowerCase(java.util.Locale.ROOT);
        effect.amount = 20;
        effect.seconds = 8;
        effect.howMany = 4;
        made.does.add(effect);
        fill.accept(made);
        return made;
    }

    private static void play(String first, String second) throws Exception {
        Scene level = Level.blank(3);
        own(level, "Wolves", Shape.AROUND, Does.CALL, made -> { });
        own(level, "Explosion", Shape.POINTER, Does.HURT, made -> made.particles = "poof");
        HeroKind hero = level.create("hero").add(new HeroKind());
        hero.name = "Tester";
        hero.health = 400;
        hero.recovery = 40;
        hero.first = first;
        hero.second = second;
        for (float x : new float[] {17, 19, 21, 23, 31, 33, 35, 37}) for (float z : new float[] {4, 7}) level.create("minion").add(new Spawner("minion")).entity().transform.position.set(x, 0, z);
        String file = Level.serializer().write(level), who = first + " and " + second;
        long[] now = {0};
        GameServer server = new GameServer(new CrystalDepthsGame(Level.serializer().read(file), new Progress(), p -> { }), 30, GarbageTest.assets, List.of());
        LocalConnection[] ends = LocalConnection.pair(() -> now[0], 0, 0);
        server.accept(ends[0]);
        GameClient client = new GameClient(ends[1], CrystalDepthsGame.VERSION, "Bot", "", new HeroPredictor(() -> Level.serializer().read(file)), null);
        Things things = new Things(GarbageTest.MINECRAFT);
        DepthsView view = new DepthsView(GarbageTest.assets, Level.serializer().read(file), AudioOutput.SILENT, things);
        int[] casts = {0};
        client.onEvent(e -> {
            if (e.name().startsWith(Look.CASTS) || Ability.IDS.contains(e.name())) casts[0]++;
            view.event(e);
        });
        DepthsBot bot = new DepthsBot(client, () -> Level.serializer().read(file));
        for (int i = 0; i < 2000 && (!view.ready() || things.particles() == null); i++) {
            view.draw();
            Thread.sleep(3);
        }
        // As the screen that waits for the level does.
        String sheet = view.draw().expected().entrySet().stream().filter(each -> each.getValue() == things.particles().texture).map(java.util.Map.Entry::getKey).findFirst().orElse(null);
        assertTrue(sheet != null && RenderQueue.cut(sheet), "the pictures of the particles are decoded in the frame of the first one");
        long mostVertices = 0, mostGarbage = 0, sparks = 0;
        for (int tick = 0; tick < 60 * 40; tick++) {
            now[0] += 16;
            if (tick % 2 == 0) {
                server.tick();
                bot.tick();
            }
            client.poll();
            client.advance(1 / 60f);
            long before = THREADS.getCurrentThreadAllocatedBytes();
            view.update(client.entities(), client.player(), 1 / 60f);
            view.still();
            RenderQueue queue = view.draw();
            long bytes = THREADS.getCurrentThreadAllocatedBytes() - before, vertices = 0;
            for (VertexBatch batch : queue.batches().values()) vertices += (long) batch.vertexCount() * VertexBatch.VERTEX_SIZE;
            assertTrue(queue.batches().keySet().stream().noneMatch(key -> queue.texture(key) == things.particles().texture && !key.equals(sheet)), who);
            mostVertices = Math.max(mostVertices, vertices);
            sparks = Math.max(sparks, view.particles.count());
            // The first second is of the classes that are read.
            if (tick > 60) mostGarbage = Math.max(mostGarbage, bytes);
        }
        System.out.println("  " + who + ": " + casts[0] + " casts, " + mostVertices / 1024 + " KB of vertices, " + mostGarbage / 1024 + " KB of garbage and " + sparks + " particles in the worst frame");
        assertTrue(casts[0] > 0, who + " never did anything");
        assertTrue(mostVertices < ROOM / 2, who + ": " + mostVertices + " bytes of vertices");
        assertTrue(mostGarbage < 600_000, who + ": " + mostGarbage + " bytes of garbage in a frame");
    }

    @Test
    void noAbilityAsksForMuchAtOnce() throws Exception {
        play("spin", "leap");
        play("cry", "volley");
        play("fireball", "retreat");
        play("Wolves", "Explosion");
    }
}
