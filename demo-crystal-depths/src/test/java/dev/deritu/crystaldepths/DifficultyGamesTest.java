package dev.deritu.crystaldepths;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.LocalConnection;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Whole games of the bots on each {@link Difficulty}, to see how much each one changes. With the environment variable {@code DIFFICULTY=<games>} it
 * plays that many of each kind and writes a table.
 */
class DifficultyGamesTest {
    private static final int LIMIT = 900;

    /** What a game was like. {@code hurt} is the health that enemies and traps took from the first player. */
    private record Game(boolean won, float seconds, int falls, float hurt, int potions) {}

    private static Game play(AssetDatabase match, Progress progress, int players, Difficulty difficulty) {
        progress.difficulty = difficulty.id;
        long[] now = {0};
        CrystalDepthsGame game = new CrystalDepthsGame(DepthsAssets.level(match), progress, p -> {});
        GameServer server = new GameServer(game, 30, match, List.of());
        List<GameClient> clients = new ArrayList<>();
        List<DepthsBot> bots = new ArrayList<>();
        float[] hurt = {0};
        int[] counts = new int[2];
        for (int i = 0; i < players; i++) {
            LocalConnection[] pair = LocalConnection.pair(() -> now[0], 30, 0);
            server.accept(pair[0]);
            GameClient client = new GameClient(pair[1], CrystalDepthsGame.VERSION, "Bot " + i, "", new HeroPredictor(() -> DepthsAssets.level(match)), null);
            if (i == 0) client.onEvent(e -> {
                if (e.name().equals("hurt")) hurt[0] += e.amount();
                if (e.name().equals("fallen")) counts[0]++;
                if (e.name().equals("potion")) counts[1] += (int) e.amount();
            });
            clients.add(client);
            DepthsBot bot = new DepthsBot(client, () -> DepthsAssets.level(match));
            bot.improves = false;
            bots.add(bot);
        }
        for (int tick = 0; tick < LIMIT * 30; tick++) {
            if (game.won()) return new Game(true, tick / 30f, counts[0], hurt[0], counts[1]);
            now[0] += 33;
            server.tick();
            for (int i = 0; i < players; i++) {
                clients.get(i).poll();
                clients.get(i).advance(1 / 30f);
                bots.get(i).tick();
            }
        }
        return new Game(false, LIMIT, counts[0], hurt[0], counts[1]);
    }

    private static Progress of(long seed, int depth) {
        Progress progress = new Progress();
        progress.depth = depth;
        progress.seed = seed;
        progress.potions = 4;
        progress.might = progress.vigor = Math.min(Progress.MAX_LEVEL, (depth + 1) / 2);
        progress.spirit = Math.min(Progress.MAX_LEVEL, depth / 3);
        return progress;
    }

    private static String row(String name, List<Game> games) {
        float each = games.size(), time = 0, hurt = 0;
        int won = 0, falls = 0, potions = 0;
        for (Game game : games) {
            if (game.won) won++;
            time += game.seconds;
            hurt += game.hurt;
            falls += game.falls;
            potions += game.potions;
        }
        return String.format("%-28s won %d of %d, %4.0f s, %5.1f fallen, %5.0f health lost, %4.1f in each minute, %4.1f potions", name, won, games.size(), time / each, falls / each, hurt / each, hurt / Math.max(1, time) * 60, potions / each);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "DIFFICULTY", matches = "[0-9]+")
    void howMuchEachOneChanges() {
        int games = Integer.parseInt(System.getenv("DIFFICULTY"));
        for (int players = 1; players <= 4; players++) for (int depth : players == 1 ? new int[] {0, 1, 4, 7} : new int[] {1, 4}) for (Difficulty difficulty : Difficulty.values()) {
            List<Game> all = new ArrayList<>();
            for (int i = 0; i < games; i++) {
                Progress progress = of(500 + i * 37L, depth);
                all.add(play(Dungeons.open(DepthsAssets.open(), progress), progress, players, difficulty));
            }
            System.out.println("DIFF " + row("P" + players + " depth " + depth + " " + difficulty.id, all));
        }
    }
}
