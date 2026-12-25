package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.LocalConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** Whole games of several bots, to see what a change in the rules of co-op does. With {@code -Dblockgine.coop=<games>} it plays that many of each kind. */
class CoopGamesTest {
    private static final int GAMES = Integer.getInteger("blockgine.coop", 1), LIMIT = 900;

    /** The seconds, or less than 0 when it was not won, and how many times each thing happened. */
    private static float play(long seed, int depth, int players, Map<String, Integer> events) {
        Progress progress = new Progress();
        progress.depth = depth;
        progress.seed = seed;
        progress.potions = 4;
        progress.might = progress.vigor = Math.min(Progress.MAX_LEVEL, (depth + 1) / 2);
        progress.spirit = Math.min(Progress.MAX_LEVEL, depth / 3);
        AssetDatabase match = Dungeons.open(DepthsAssets.open(), progress);
        long[] now = {0};
        GameServer server = new GameServer(new CrystalDepthsGame(DepthsAssets.level(match), progress, p -> {}), 30, match, List.of());
        List<GameClient> clients = new ArrayList<>();
        List<DepthsBot> bots = new ArrayList<>();
        for (int i = 0; i < players; i++) {
            LocalConnection[] pair = LocalConnection.pair(() -> now[0], 30, 0);
            server.accept(pair[0]);
            GameClient client = new GameClient(pair[1], CrystalDepthsGame.VERSION, "Bot " + i, "", new HeroPredictor(() -> DepthsAssets.level(match)), null);
            if (i == 0) client.onEvent(e -> events.merge(e.name(), 1, Integer::sum));
            clients.add(client);
            DepthsBot bot = new DepthsBot(client, () -> DepthsAssets.level(match));
            // The numbers of before there were improvements, to compare with. HeroGamesTest has those with them.
            bot.improves = false;
            bots.add(bot);
        }
        for (int tick = 0; tick < LIMIT * 30; tick++) {
            if (clients.getFirst().stats().getOrDefault("won", 0f) > 0) return tick / 30f;
            now[0] += 33;
            server.tick();
            for (int i = 0; i < players; i++) {
                clients.get(i).poll();
                clients.get(i).advance(1 / 30f);
                bots.get(i).tick();
            }
        }
        return -1;
    }

    @Test
    void severalBotsWinTogether() {
        for (int players = GAMES > 1 ? 1 : 2; players <= (GAMES > 1 ? 4 : 2); players++) {
            for (int depth : GAMES > 1 ? new int[] {1, 4, 7} : new int[] {2}) {
                int won = 0;
                float time = 0;
                Map<String, Integer> events = new TreeMap<>();
                for (int game = 0; game < GAMES; game++) {
                    float seconds = play(500 + game * 37L, depth, players, events);
                    if (seconds >= 0) won++;
                    time += seconds < 0 ? LIMIT : seconds;
                }
                float each = GAMES;
                System.out.printf("Players %d depth %d: won %d of %d, %.0f s, %.1f fallen, %.1f raised, %.1f back at the door%n", players, depth, won, GAMES, time / each,
                        events.getOrDefault("fallen", 0) / each, events.getOrDefault("raised", 0) / each, events.getOrDefault("respawn", 0) / each);
                assertTrue(won * 4 >= GAMES * 3 || GAMES > 1, "players " + players + " depth " + depth);
            }
        }
    }
}
