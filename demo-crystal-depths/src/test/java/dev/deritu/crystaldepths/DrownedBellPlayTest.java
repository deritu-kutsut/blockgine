package dev.deritu.crystaldepths;

import static dev.deritu.crystaldepths.StoryBot.at;
import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.LocalConnection;
import dev.deritu.blockgine.plugin.Extensions;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Plays The Drowned Bell to the end, level by level, with what the players had in the one before. The bot fights, walks, pushes boxes and
 * talks, and {@link StoryBot} takes its hands at the places where only a person knows what to do.
 */
class DrownedBellPlayTest {
    private static final float STEP = 1 / 30f;

    /** One match with its players. */
    private static final class Match {
        CrystalDepthsGame game;
        GameServer server;
        final AssetDatabase assets;
        final List<Player> players = new ArrayList<>();
        final Map<String, Integer> events = new TreeMap<>();
        final StringBuilder diary = new StringBuilder();
        final long[] now = {0};
        Progress saved;
        int ticks, heard;
        /** Leaves and comes back after this many ticks, again and again, or 0. */
        int leaves;

        Match(int number, Progress progress, int people) {
            String name = DrownedBell.LEVELS.get(number - 1);
            assets = DepthsAssets.open(DrownedBellTest.FILES, () -> name, new Extensions());
            open(progress);
            for (int i = 0; i < people; i++) players.add(new Player(this, i));
        }

        private void open(Progress progress) {
            saved = progress;
            game = new CrystalDepthsGame(DepthsAssets.level(assets), AssetDatabase.hash(assets.read(ResourceId.parse(Level.SCENE))), progress, p -> saved = p);
            server = new GameServer(game, 30, assets, List.of());
        }

        /** Closes the match as the menu does, and opens what it saved. */
        void again() {
            game.keep();
            assertNotNull(saved.moment, "nothing was saved half way");
            open(DrownedBellPlayTest.again(saved));
            players.forEach(Player::join);
        }

        List<String> gone() {
            return game.gone();
        }

        boolean sent(String signal) {
            return gone().contains(signal);
        }

        void tick() {
            now[0] += 33;
            server.tick();
            for (Player player : players) player.tick();
            ticks++;
            if (leaves > 0 && ticks % leaves == 0 && !won() && players.getFirst().me() != null && players.getFirst().me().health() > 0) again();
            List<String> gone = gone();
            for (; heard < gone.size(); heard++) diary.append(String.format("%n  %5.0f s  %s", seconds(), gone.get(heard)));
        }

        float seconds() {
            return ticks * STEP;
        }

        boolean won() {
            return players.getFirst().client.stats().getOrDefault("won", 0f) > 0;
        }

        /** Plays until the level is won. Says what happened when it takes longer than that. */
        void win(int limit) {
            while (!won() && seconds() < limit) tick();
            assertTrue(won(), "not won in " + limit + " s: " + diary + "\n" + players + "\n" + events);
        }
    }

    private static final class Player {
        final Match match;
        final int index;
        GameClient client;
        StoryBot hands;

        Player(Match match, int index) {
            this.match = match;
            this.index = index;
            join();
        }

        final void join() {
            LocalConnection[] pair = LocalConnection.pair(() -> match.now[0], 20, 0);
            match.server.accept(pair[0]);
            client = new GameClient(pair[1], CrystalDepthsGame.VERSION, "Bot " + index, "", new HeroPredictor(() -> DepthsAssets.level(match.assets)), null);
            if (index == 0) client.onEvent(e -> match.events.merge(e.name(), 1, Integer::sum));
            if (hands == null) hands = new StoryBot(client, () -> DepthsAssets.level(match.assets), match::gone);
            else hands.join(client);
        }

        EntityState me() {
            return client.entities().get(client.player());
        }

        void tick() {
            client.poll();
            client.advance(STEP);
            hands.done = "";
            hands.tick();
            if (!hands.done.isEmpty()) match.diary.append(String.format("%n  %5.0f s  %s", match.seconds(), hands.done));
        }

        @Override
        public String toString() {
            return client.phase() + " " + client.closeReason() + " " + new TreeMap<>(client.stats()) + "\n" + client.entities().values().stream().filter(e -> hands.near(e.x(), e.z(), 6)).toList() + "\n" + me() + " " + hands;
        }
    }

    static Progress again(Progress progress) {
        return new Gson().fromJson(new Gson().toJson(progress), Progress.class);
    }

    private static Match play(int number, Progress progress, int people, boolean shells) {
        Match match = new Match(number, progress, people);
        for (Player player : match.players) player.hands.script(number, player.index == 0, player.index == 0 && people == 1 && shells);
        return match;
    }

    private void whole(int people, int leaves) {
        Progress progress = Goal.start(DepthsAssets.level(DepthsAssets.open(DrownedBellTest.FILES, () -> DrownedBell.LEVELS.getFirst(), new Extensions())));
        for (int number = 1; number <= 4; number++) {
            Match match = play(number, progress, people, leaves == 0);
            match.leaves = leaves;
            match.win(1500);
            System.out.println("Level " + number + ", players " + people + ": " + match.seconds() + " s" + match.diary + "\n" + match.events + "\n" + new Gson().toJson(match.saved.tasks));
            if (number == 4 && people == 1 && leaves == 0) assertTrue(match.players.getFirst().hands.has("Pearl Charm"), "Marta gave nothing for the shells");
            if (number == 3) assertTrue(match.players.getFirst().hands.has("Bell Hammer"), "Hilda gave no hammer");
            progress = again(match.saved).fromTheStart();
            progress.scenes = List.of();
        }
    }

    /** With the environment variable {@code DIFFICULTY}: what each {@link Difficulty} does to the whole story, for one and for two. */
    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named = "DIFFICULTY", matches = "[0-9]+")
    void theStoryOnEachDifficulty() {
        for (int people = 1; people <= 2; people++) for (Difficulty difficulty : Difficulty.values()) {
            Progress progress = Goal.start(DepthsAssets.level(DepthsAssets.open(DrownedBellTest.FILES, () -> DrownedBell.LEVELS.getFirst(), new Extensions())));
            progress.difficulty = difficulty.id;
            for (int number = 1; number <= 4; number++) {
                Match match = play(number, progress, people, true);
                float[] lost = {0};
                match.players.getFirst().client.onEvent(e -> {
                    match.events.merge(e.name(), 1, Integer::sum);
                    if (e.name().equals("hurt")) lost[0] += e.amount();
                });
                while (!match.won() && match.seconds() < 600) match.tick();
                System.out.printf("DIFF bell %d P%d %s: %s in %.0f s, %d fallen, %.0f health lost%n", number, people, difficulty.id, match.won() ? "won" : "NOT won", match.seconds(), match.events.getOrDefault("fallen", 0), lost[0]);
                if (!match.won()) System.out.println("DIFF " + match.diary + "\n" + match.players);
                assertTrue(match.won(), difficulty + " in level " + number + " with " + people);
                progress = again(match.saved).fromTheStart();
                progress.scenes = List.of();
            }
        }
    }

    @Test
    void oneWinsTheWholeStory() {
        whole(1, 0);
    }

    @Test
    void twoWinTheWholeStory() {
        whole(2, 0);
    }

    /** Every few seconds: in the water, with a box half way, on the raft, in the middle of a fight, between two lines. */
    @Test
    void whoeverLeavesAnywhereCanGoOn() {
        whole(1, 217);
    }

    /** From the list of levels, with what the level gives to whoever did not play the ones before. */
    @ParameterizedTest
    @ValueSource(ints = {2, 3, 4})
    void eachLevelCanBeTheFirst(int number) {
        String name = DrownedBell.LEVELS.get(number - 1);
        play(number, Goal.start(DepthsAssets.level(DepthsAssets.open(DrownedBellTest.FILES, () -> name, new Extensions()))), 1, false).win(1500);
    }

    private static float boss(Match match) {
        return match.players.getFirst().client.stats().getOrDefault("boss", -1f);
    }

    /** They hurt it in each of its three phases, also behind its hands, and wake in each one. */
    @Test
    void theBellsMatterInEachPhaseOfTheListener() {
        String name = DrownedBell.LEVELS.getLast();
        Match match = play(4, Goal.start(DepthsAssets.level(DepthsAssets.open(DrownedBellTest.FILES, () -> name, new Extensions()))), 1, false);
        Player player = match.players.getFirst();
        List<Integer> phases = new ArrayList<>();
        int rung = 0;
        while (!match.sent("listener down") && match.seconds() < 1500) {
            float before = boss(match);
            match.tick();
            int now = (int) match.gone().stream().filter(signal -> signal.startsWith("rung")).count();
            if (now == rung || before < 0) continue;
            rung = now;
            for (int i = 0; i < 4 && !match.sent("listener down"); i++) match.tick();
            assertTrue(before - Math.max(0, boss(match)) > 0.045f || match.sent("listener down"), "the bell did nothing: " + before + " " + boss(match));
            phases.add(match.sent("listener desperate") ? 2 : match.sent("listener angry") ? 1 : 0);
        }
        assertTrue(match.sent("listener down"), player + "" + match.diary);
        assertTrue(phases.containsAll(List.of(0, 1, 2)), "rung in the phases " + phases + match.diary);
    }

    /** Without the hammer nobody gets past the wood, and with it the first wind begins. */
    @Test
    void theIceWantsTheHammer() {
        String name = DrownedBell.LEVELS.get(2);
        Match match = new Match(3, Goal.start(DepthsAssets.level(DepthsAssets.open(DrownedBellTest.FILES, () -> name, new Extensions()))), 1);
        Player player = match.players.getFirst();
        player.hands.bot().talks = false;
        while (!match.sent("room 1 cleared") && match.seconds() < 200) match.tick();
        assertFalse(player.hands.has("Bell Hammer"), "it has the hammer already");
        player.hands.way("into the wind", () -> true, at(9, -11), at(13, -15.6f), at(13, -20));
        player.hands.act("use", () -> true, () -> {
            player.client.input(0, 0, 0, player.hands.use());
            return match.sent("strike");
        });
        for (int i = 0; i < 600; i++) match.tick();
        assertTrue(match.sent("strike") && !match.sent("wind free") && player.me().y() < 5, player + "" + match.diary);
    }

    /** The well is dry until the sluice is closed, and whoever looks for the way there falls in. */
    @Test
    void nobodyStaysInTheDryWell() {
        String name = DrownedBell.LEVELS.get(1);
        Match match = new Match(2, Goal.start(DepthsAssets.level(DepthsAssets.open(DrownedBellTest.FILES, () -> name, new Extensions()))), 1);
        Player player = match.players.getFirst();
        while ((!match.sent("room 1 cleared") || !player.hands.near(52, 8, 1)) && match.seconds() < 200) {
            if (player.hands.idle() && match.sent("room 1 cleared")) player.hands.way("to the well", () -> true, at(44, 8), at(52, 8), at(53, 8));
            match.tick();
        }
        player.hands.forget();
        player.hands.way("in", () -> true, at(58, 5));
        while (!player.hands.idle() && match.seconds() < 300) match.tick();
        assertTrue(player.me().y() < -4, "it is not in the well: " + player.me());
        player.hands.way("out by the ladder", () -> true, at(56, 8.5f), at(51, 8.5f));
        while (!player.hands.idle() && match.seconds() < 400) match.tick();
        assertTrue(player.me().y() > -0.5f && player.me().x() < 53, "it stays there: " + player.me() + match.diary);
    }

    private static EntityState stone(Player player, float x, float z) {
        return player.client.entities().values().stream().filter(e -> e.type().equals("crate") && Math.hypot(e.x() - x, e.z() - z) < 0.3f).findFirst().orElse(null);
    }

    /** Nobody can pull a stone, so one in a corner would be the end without the lever. */
    @ParameterizedTest
    @CsvSource({"1, 60.5, 8, 58.5, 11, in the boathouse", "4, 31.5, 2.5, 26, 4.5, in the crypt", "4, 31.5, 13.5, 26, 4.5, in the crypt"})
    void aStoneInACornerComesBack(int number, float x, float z, float leverX, float leverZ, String here) {
        String name = DrownedBell.LEVELS.get(number - 1);
        Match match = new Match(number, Goal.start(DepthsAssets.level(DepthsAssets.open(DrownedBellTest.FILES, () -> name, new Extensions()))), 1);
        Player player = match.players.getFirst();
        player.hands.script(number, true, false);
        while (!match.sent(here) && match.seconds() < 200) match.tick();
        assertTrue(match.sent(here), "never got there" + match.diary);
        for (int i = 0; i < 30; i++) match.tick();
        assertNotNull(stone(player, x, z), "no stone: " + player.client.entities().values());
        int id = stone(player, x, z).id();
        player.hands.forget();
        float side = z > 5 ? 1 : -1;
        // Around it, against the wall, and then along the wall into the corner.
        player.hands.way("against the wall", () -> true, at(x - 2, z - side * 2), at(x, z - side * 2));
        player.hands.act("push", () -> true, pushing(match, player, x, side * 40));
        player.hands.act("aside", () -> true, () -> player.hands.to(x + 2, player.me().z() - side * 0.05f, 0) || player.me().x() > x + 1.8f);
        player.hands.act("along", () -> true, () -> player.hands.to(x + 2, player.client.entities().get(id).z(), 0));
        player.hands.act("push again", () -> true, pushing(match, player, -100, 0));
        while (!player.hands.idle() && match.seconds() < 300) match.tick();
        EntityState stone = player.client.entities().get(id);
        assertTrue(player.hands.idle() && Math.hypot(stone.x() - x, stone.z() - z) > 2, "the stone did not move: " + stone + " " + player);
        System.out.println("The stone of level " + number + " is at " + stone.x() + " " + stone.z());
        if (number == 1) player.hands.way("out of the corner", () -> true, at(player.me().x() + 1, 8), at(leverX + 1.1f, 8), at(leverX + 1.1f, leverZ));
        else player.hands.way("out of the corner", () -> true, at(28.5f, player.me().z()), at(28.5f, 8), at(leverX + 1.1f, 8), at(leverX + 1.1f, leverZ));
        player.hands.act("lever", () -> true, () -> {
            player.client.input(0, 0, 0, player.hands.use());
            return stone(player, x, z) != null;
        });
        while (!player.hands.idle() && match.seconds() < 400) match.tick();
        assertNotNull(stone(player, x, z), "the stone stayed at " + player.client.entities().get(id) + "\n" + player);
    }

    /** Pushes for three seconds. */
    private static BooleanSupplier pushing(Match match, Player player, float x, float z) {
        int[] ticks = {0};
        return () -> {
            player.hands.to(x, x < 0 ? player.me().z() : z, 0);
            return ++ticks[0] > 100;
        };
    }
}
