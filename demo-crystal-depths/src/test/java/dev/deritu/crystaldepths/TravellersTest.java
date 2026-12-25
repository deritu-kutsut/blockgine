package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.TaskBook;
import dev.deritu.blockgine.logic.Tasks;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.LocalConnection;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** Who is in the depths to talk to, and that nothing else changes with them. */
class TravellersTest {
    private static final float STEP = 1 / 30f;

    @Test
    void everyDepthHasOneOrTwoInAQuietRoom() {
        Set<String> names = new TreeSet<>();
        int none = 0;
        for (long seed = 0; seed < 40; seed++) {
            int depth = 1 + (int) seed % 12;
            Scene level = Dungeons.make(seed * 7919 - 3, depth);
            List<Talker> people = level.all(Talker.class);
            if (people.isEmpty()) none++;
            assertTrue(people.size() <= 2, "seed " + seed);
            Rooms rooms = Rooms.of(level);
            List<Tasks.Task> tasks = Story.tasks(level);
            assertEquals(people.size(), tasks.size());
            for (Talker who : people) {
                names.add(who.called());
                int room = rooms.of(who.entity());
                assertTrue(level.all(Foe.class).stream().noneMatch(foe -> rooms.of(foe.entity()) == room), who.called());
                Vector3f at = who.entity().transform.position;
                assertTrue(level.all(Merchant.class).stream().allMatch(each -> each.entity().transform.position.distance(at) > 2), "each has a place of their own");
            }
            for (Tasks.Task task : tasks) {
                assertTrue(task.name.endsWith(" " + depth) && task.coins <= 12);
                assertTrue(task.item.isEmpty() || CrystalDepthsGame.item(task.item, Items.USUAL) != null, task.item);
                for (Tasks.Step step : task.steps) {
                    if (step.kind == Tasks.Kind.REACH) assertNotNull(Story.named(level, step.what), step.what);
                    if (step.kind == Tasks.Kind.DEFEAT) assertTrue(step.count <= level.all(Foe.class).size());
                    if (step.kind == Tasks.Kind.BRING) assertTrue(people.stream().anyMatch(who -> who.is(step.who)));
                }
            }
        }
        assertEquals(Set.of("Lost traveller", "Mapmaker", "Wounded miner"), names);
        assertTrue(none <= 2, none + " without anybody");
    }

    private record Played(float seconds, int done, int coins, int falls) {}

    private static Played play(long seed, int depth, int players, boolean talks) {
        Progress progress = new Progress();
        progress.depth = depth;
        progress.potions = 4;
        progress.might = progress.vigor = (depth + 1) / 2;
        progress.bag = "0;0 iron_sword 1;1 cooked_beef 12;2 golden_apple 2;3 bread 2;" + Orders.WORN + " iron_helmet 1;" + (Orders.WORN + 1) + " iron_chestplate 1";
        progress.seed = seed;
        AssetDatabase match = Dungeons.open(DepthsAssets.open(), progress);
        Progress[] saved = {null};
        CrystalDepthsGame game = new CrystalDepthsGame(DepthsAssets.level(match), progress, p -> saved[0] = p);
        game.alone = players == 1;
        long[] now = {0};
        GameServer server = new GameServer(game, 30, match, List.of());
        List<GameClient> clients = new ArrayList<>();
        List<DepthsBot> bots = new ArrayList<>();
        for (int i = 0; i < players; i++) {
            LocalConnection[] pair = LocalConnection.pair(() -> now[0], 0, 0);
            server.accept(pair[0]);
            GameClient client = new GameClient(pair[1], CrystalDepthsGame.VERSION, "Bot " + i, "", new HeroPredictor(() -> DepthsAssets.level(match)), null);
            clients.add(client);
            DepthsBot bot = new DepthsBot(client, () -> DepthsAssets.level(match));
            bot.talks = talks;
            bots.add(bot);
        }
        for (int tick = 0; tick < 700 * 30; tick++) {
            Map<String, Float> stats = clients.getFirst().stats();
            if (stats.getOrDefault("won", 0f) > 0) {
                int done = (int) saved[0].tasks.stream().filter(was -> was.step() < 0).count();
                return new Played(tick * STEP, done, (int) (float) stats.get("coins"), (int) (float) stats.getOrDefault("falls", 0f));
            }
            now[0] += 33;
            server.tick();
            for (int i = 0; i < players; i++) {
                clients.get(i).poll();
                clients.get(i).advance(STEP);
                bots.get(i).tick();
            }
        }
        return new Played(-1, 0, 0, 0);
    }

    /** The bots of the other tests pass by. These say yes to everything, and the match is still won. */
    @Test
    void wholeMatchesAreWonWithTheirTasksAloneAndTogether() {
        int games = Integer.getInteger("blockgine.games", 1);
        for (int players = 1; players <= 2; players++) {
            int done = 0, won = 0, all = 0;
            for (int depth = 1; depth <= 4; depth++) for (int i = 0; i < games; i++) {
                all++;
                Played with = play(100 + depth + i * 31L, depth, players, true);
                System.out.printf("%d players, depth %d: %s%n", players, depth, with);
                if (with.seconds < 0) continue;
                won++;
                done += with.done;
            }
            assertTrue(won * 4 >= all * 3, won + " of " + all);
            assertTrue(done >= games * 2, "tasks done: " + done);
        }
    }
}
