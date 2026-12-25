package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** Whole matches of one team against another, played by bots over a slow network. */
class TeamGamesTest {
    static final Lagged.Net SLOW = new Lagged.Net(60, 30, 0);

    /** What happened, and the numbers that each client had at the end. */
    record End(float seconds, Map<String, Integer> events, List<Map<String, Float>> stats) {
        int happened(String name) {
            return events.getOrDefault(name, 0);
        }
    }

    static End play(Scene level, int players, int limit) {
        Lagged match = new Lagged(level, Goal.start(level));
        Map<String, Integer> events = new TreeMap<>();
        List<DepthsBot> bots = new ArrayList<>();
        for (int i = 0; i < players; i++) {
            var client = match.join(SLOW);
            if (i == 0) client.onEvent(e -> events.merge(e.name(), 1, Integer::sum));
            bots.add(new DepthsBot(client, () -> level));
        }
        for (int tick = 0; tick < limit * 30; tick++) {
            if (match.clients.stream().allMatch(client -> client.stats().containsKey("winner"))) break;
            match.bots(bots);
        }
        End end = new End((float) (match.now / 1000), events, match.clients.stream().map(client -> Map.copyOf(client.stats())).toList());
        System.out.println(level.all(Goal.class).getFirst().kind + " with " + players + ": " + end.seconds + " s, winner " + end.stats.getFirst().get("winner") + ", " + events);
        return end;
    }

    /** Somebody won, and everybody saw the same. */
    private static End won(Scene level, int players, int limit) {
        End end = play(level, players, limit);
        for (int i = 0; i < players; i++) {
            Map<String, Float> stats = end.stats.get(i);
            float winner = stats.getOrDefault("winner", -1f);
            assertTrue(winner > 0, "nobody won in " + end.seconds + ": " + stats);
            assertEquals(end.stats.getFirst().get("winner"), winner);
            assertEquals(stats.get("team") == winner ? 1f : 0, stats.get("won"), "who won");
            assertEquals(stats.get("team") == winner ? 0f : 1, stats.get("lost"), "who lost");
        }
        return end;
    }

    @Test
    void aMatchOfFalls() {
        End end = won(TeamsTest.hall(Goal.FALLS, goal -> goal.points = 3), 2, 300);
        assertTrue(end.happened("fallen") >= 3);
        won(TeamsTest.hall(Goal.FALLS, goal -> goal.points = 3), 4, 300);
    }

    @Test
    void aMatchForTheFlags() {
        End end = won(Samples.TWO_BANNERS.played(), 2, 330);
        assertTrue(end.happened("flag taken") > 0 && end.happened("flag brought") > 0, "" + end.events);
        won(Samples.TWO_BANNERS.played(), 4, 330);
    }

    @Test
    void aMatchForAPlace() {
        for (int players : new int[] {2, 4}) {
            Scene level = TeamsTest.hall(Goal.HOLD, goal -> goal.points = 15);
            QuestTest.put(level, 15, 8, new HoldPlace());
            assertTrue(won(level, players, 300).happened("held") > 0);
        }
    }

    @Test
    void aRaceAndACollection() {
        for (int players : new int[] {2, 3}) {
            Scene race = QuestTest.race(0), coins = QuestTest.collect("coins", 0);
            for (Scene level : List.of(race, coins)) {
                Goal goal = level.all(Goal.class).getFirst();
                for (String color : List.of("red", "blue")) {
                    Goal.Team team = new Goal.Team();
                    team.color = color;
                    goal.teams.add(team);
                }
                End end = play(level, players, 200);
                // As many each is a draw.
                assertTrue(end.stats.getFirst().getOrDefault("winner", -1f) >= (level == race ? 1 : 0), goal.kind + " did not end");
            }
        }
    }
}
