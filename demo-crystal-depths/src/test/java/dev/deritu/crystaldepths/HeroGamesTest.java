package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.LocalConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * Whole depths of the bot with each kind of hero, to see that all of them can win in the same ones. With {@code -Dblockgine.heroes=<games>} it plays that
 * many of each kind in more depths, and also the first kind without its improvements, which is the hero of before.
 */
class HeroGamesTest {
    private static final int GAMES = Integer.getInteger("blockgine.heroes", 0), LIMIT = 600;

    private record Game(boolean won, float seconds, float falls, float level) {}

    /** What each kind would have by then: the same metal and the same upgrades, with arrows and a better bow for who shoots. */
    private static Progress usual(int depth, HeroKind kind) {
        Progress progress = new Progress();
        progress.depth = depth;
        progress.potions = 4;
        progress.might = progress.vigor = Math.min(Progress.MAX_LEVEL, (depth + 1) / 2);
        progress.spirit = Math.min(Progress.MAX_LEVEL, depth / 3);
        progress.heroes = true;
        progress.hero = kind.name;
        String metal = depth < 3 ? "iron" : "diamond", bow = depth == 0 ? "" : " power*" + Math.min(5, (depth + 1) / 2);
        progress.bag = "0;0 " + metal + "_sword 1;1 cooked_beef " + (8 + 2 * depth) + ";2 golden_apple 2;" + Orders.WORN + " " + metal + "_helmet 1;" + (Orders.WORN + 1) + " " + metal + "_chestplate 1";
        if (kind.name.equals("Ranger")) progress.bag += ";3 bow 1" + bow + ";9 arrow 64;10 arrow 64;11 arrow 64";
        if (kind.name.equals("Guardian")) progress.bag += ";" + (Orders.SLOTS - 1) + " shield 1";
        return progress;
    }

    private static Game play(long seed, int depth, HeroKind kind, int players, boolean improves) {
        Progress progress = usual(depth, kind);
        progress.seed = seed;
        // What the depths before this one gave.
        if (improves && depth > 0) progress.growth = "" + depth * 200;
        AssetDatabase match = Dungeons.open(DepthsAssets.open(), progress);
        long[] now = {0};
        GameServer server = new GameServer(new CrystalDepthsGame(DepthsAssets.level(match), progress, p -> {}), 30, match, List.of());
        List<GameClient> clients = new ArrayList<>();
        List<DepthsBot> bots = new ArrayList<>();
        for (int i = 0; i < players; i++) {
            LocalConnection[] pair = LocalConnection.pair(() -> now[0], 0, 0);
            server.accept(pair[0]);
            GameClient client = new GameClient(pair[1], CrystalDepthsGame.VERSION, "Bot " + i, "", new HeroPredictor(() -> DepthsAssets.level(match)), null);
            clients.add(client);
            DepthsBot bot = new DepthsBot(client, () -> DepthsAssets.level(match)).hero(HeroKind.ALL.get((HeroKind.ALL.indexOf(kind) + i) % HeroKind.ALL.size()).name);
            bot.improves = improves;
            bots.add(bot);
        }
        GameClient first = clients.getFirst();
        int tick = 0;
        for (; tick < LIMIT * 30 && !(first.stats().getOrDefault("won", 0f) > 0); tick++) {
            now[0] += 33;
            server.tick();
            for (int i = 0; i < players; i++) {
                clients.get(i).poll();
                clients.get(i).advance(1 / 30f);
                bots.get(i).tick();
            }
        }
        if (tick == LIMIT * 30) System.out.println("  not won: " + kind.name + " seed " + seed + " depth " + depth + " " + first.stats() + " " + first.entities().get(first.player()));
        return new Game(first.stats().getOrDefault("won", 0f) > 0, tick / 30f, first.stats().getOrDefault("falls", 0f), first.stats().getOrDefault("level", 0f));
    }

    private static List<Game> games(int many, int depth, HeroKind kind, boolean improves) {
        return IntStream.range(0, many).parallel().mapToObj(game -> play(100 + game * 31L, depth, kind, 1, improves)).toList();
    }

    @Test
    void eachKindWins() {
        boolean all = GAMES > 0;
        for (int depth : all ? new int[] {0, 1, 3, 5, 7, 9} : new int[] {1}) for (int i = all ? -1 : 1; i < HeroKind.ALL.size(); i++) {
            HeroKind kind = HeroKind.ALL.get(Math.max(0, i));
            List<Game> games = games(Math.max(1, GAMES), depth, kind, i >= 0);
            long won = games.stream().filter(Game::won).count();
            System.out.printf("Depth %d %-18s won %d of %d, %.0f s, %.1f falls, level %.1f%n", depth + 1, i < 0 ? "(as before)" : kind.name, won, games.size(), games.stream().mapToDouble(Game::seconds).average().orElse(0),
                    games.stream().mapToDouble(Game::falls).average().orElse(0), games.stream().mapToDouble(Game::level).average().orElse(0));
            assertTrue(won * 4 >= games.size() * 3 || all, kind.name + " in depth " + (depth + 1));
        }
    }

    @Test
    void severalKindsWinTogether() {
        Game game = play(131, 1, HeroKind.ALL.get(1), 3, true);
        assertTrue(game.won, "" + game);
    }
}
