package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.deritu.blockgine.logic.Hazard;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.logic.Teleporter;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/** One team against another: who is in which one, who can hurt whom, the points and who wins. */
class TeamsTest {
    private static final float STEP = 1 / 30f;
    private static final Gson GSON = new GsonBuilder().serializeSpecialFloatingPointValues().create();

    static final class Match {
        final Scene level;
        final CrystalDepthsGame game;
        final List<GameEvent> events = new ArrayList<>();
        final List<Integer> here = new ArrayList<>();
        Progress saved;
        int sequence;

        Match(Scene level, Progress from) {
            this.level = level;
            game = new CrystalDepthsGame(Level.serializer().read(Level.serializer().write(level)), "file", from, p -> saved = GSON.fromJson(GSON.toJson(p), Progress.class));
        }

        /** All of them are here, and it began. */
        static Match of(Scene level, int players) {
            Match match = new Match(level, Goal.start(level));
            for (int i = 1; i <= players; i++) match.join(i);
            match.begin();
            return match;
        }

        void join(int id) {
            game.join(id, "Player " + id, id == 1 ? "" : "key " + id);
            here.add(id);
        }

        void leave(int id) {
            game.leave(id);
            here.remove((Integer) id);
        }

        void begin() {
            for (int id : here) order(id, Orders.READY, 0);
            rest(Contest.COUNTDOWN + 0.2f);
        }

        void order(int id, int from, int to) {
            press(id, 0, 0, 0, Orders.order(Orders.TEAM, from, to));
            press(id, 0, 0, 0, 0);
        }

        void press(int id, float x, float z, float aim, int buttons) {
            game.input(id, new InputCommand(++sequence, x, z, aim, buttons), STEP);
            tick();
        }

        void tick() {
            game.tick(STEP);
            events.addAll(game.drainEvents());
        }

        void rest(float seconds) {
            for (int i = 0; i < Math.round(seconds / STEP); i++) tick();
        }

        EntityState hero(int id) {
            return game.entities().stream().filter(e -> e.id() == id).findFirst().orElseThrow();
        }

        void walk(int id, float x, float z) {
            for (int i = 0; i < 900 && stat(id, "winner") < 0; i++) {
                float dx = x - hero(id).x(), dz = z - hero(id).z(), far = (float) Math.hypot(dx, dz);
                if (far < 0.12f) return;
                float speed = Math.min(1, far / (PlayerMotion.SPEED * STEP));
                press(id, dx / far * speed, dz / far * speed, 0, 0);
            }
            assertTrue(stat(id, "winner") >= 0, "could not reach " + x + " " + z + " from " + hero(id));
        }

        /** Goes to somebody and hits them until they fall. */
        void beat(int id, int other) {
            for (int i = 0; i < 1800; i++) {
                EntityState me = hero(id), it = hero(other);
                if (it.health() <= 0) return;
                float dx = it.x() - me.x(), dz = it.z() - me.z(), far = Math.max(0.01f, (float) Math.hypot(dx, dz));
                press(id, far > 1.2f ? dx / far : 0, far > 1.2f ? dz / far : 0, (float) Math.atan2(dx, dz), CrystalDepthsGame.ATTACK);
            }
            fail("nobody fell");
        }

        float stat(int id, String name) {
            return game.stats(id).getOrDefault(name, -1f);
        }

        long happened(String name) {
            return events.stream().filter(e -> e.name().equals(name)).count();
        }
    }

    /** Two teams in the hall, at x 5 and x 25. */
    static Scene hall(String kind, Consumer<Goal> with) {
        Scene scene = QuestTest.hall();
        Goal goal = teams(scene, kind);
        QuestTest.put(scene, 5, 15, new TeamPlace()).team = 1;
        QuestTest.put(scene, 25, 15, new TeamPlace()).team = 2;
        with.accept(goal);
        return scene;
    }

    static Goal teams(Scene scene, String kind) {
        Goal goal = QuestTest.put(scene, 0, 0, new Goal());
        goal.kind = kind;
        for (String color : List.of("red", "blue")) {
            Goal.Team team = new Goal.Team();
            team.color = color;
            goal.teams.add(team);
        }
        return goal;
    }

    private static Match falls(int points, int players) {
        return Match.of(hall(Goal.FALLS, goal -> goal.points = points), players);
    }

    @Test
    void whoComesGoesToTheSmallestTeamAndNothingHappensUntilAllAreReady() {
        Match match = new Match(hall(Goal.FALLS, goal -> goal.points = 1), new Progress());
        for (int i = 1; i <= 3; i++) match.join(i);
        assertEquals(1, match.stat(1, "team"));
        assertEquals(2, match.stat(1, "team2"));
        assertEquals(1, match.stat(2, "team3"));
        assertEquals(1, match.stat(2, "host"));
        assertTrue(match.stat(1, "gather") >= 0);
        EntityState before = match.hero(1);
        for (int i = 0; i < 30; i++) match.press(1, 1, 0, 0, CrystalDepthsGame.ATTACK);
        assertEquals(before.x(), match.hero(1).x(), 0.01f, "nobody walks before it begins");
        // Each one chooses for themselves, and only the host for others.
        match.order(3, 2, 3);
        assertEquals(2, match.stat(1, "team3"));
        match.order(3, 2, 1);
        assertEquals(1, match.stat(1, "team1"), "a guest moved the host");
        match.order(3, Orders.BEGIN, 0);
        match.rest(4);
        assertTrue(match.stat(1, "gather") >= 0, "a guest began the match");
        match.order(1, 1, 2);
        assertEquals(1, match.stat(1, "team2"));
        match.order(1, Orders.READY, 0);
        match.order(2, Orders.READY, 0);
        match.rest(4);
        assertTrue(match.stat(1, "gather") >= 0, "one was not ready");
        match.order(3, Orders.READY, 0);
        match.rest(1);
        match.order(3, Orders.NOT_READY, 0);
        match.rest(4);
        assertTrue(match.stat(1, "gather") >= 0, "it began without the one who was not ready any more");
        match.order(1, Orders.BEGIN, 0);
        match.rest(4);
        assertEquals(-1, match.stat(1, "gather"));
        assertTrue(match.hero(1).x() < 10 && match.hero(3).x() > 20, "each one at the place of their team");
        // Now nobody changes, except the host to make them even.
        match.order(3, 1, 3);
        assertEquals(2, match.stat(1, "team3"));
        match.order(2, 2, 2);
        assertEquals(1, match.stat(1, "team2"));
        match.join(4);
        assertEquals(2, match.stat(1, "team4"));
        match.leave(2);
        match.order(1, 1, 4);
        assertEquals(1, match.stat(1, "team4"));
    }

    /** Whoever only wants to bother can be moved or taken out, but not hold everybody up. */
    @Test
    void noGuestStopsWhatTheHostBegan() {
        Match match = new Match(hall(Goal.FALLS, goal -> goal.points = 1), new Progress());
        for (int i = 1; i <= 3; i++) match.join(i);
        match.order(1, Orders.BEGIN, 0);
        match.order(2, Orders.NOT_READY, 0);
        match.order(3, 2, 3);
        match.join(4);
        match.rest(Contest.COUNTDOWN);
        assertEquals(-1, match.stat(1, "gather"));
        assertEquals(2, match.stat(1, "team3"));
    }

    @Test
    void whoComesBackIntoTheMatchIsSafeForAMoment() {
        Match match = falls(5, 2);
        match.rest(Contest.SAFE + 0.1f);
        match.walk(1, 24, 15);
        match.leave(2);
        match.join(2);
        for (int i = 0; i < 60; i++) match.press(1, 0, 0, (float) Math.atan2(match.hero(2).x() - match.hero(1).x(), match.hero(2).z() - match.hero(1).z()), CrystalDepthsGame.ATTACK);
        assertEquals(1, match.hero(2).health());
        match.beat(1, 2);
    }

    /** Whoever leaves is of no team, but what they shot does not turn against their own. */
    @Test
    void anArrowOfWhoLeftHurtsNoCompanion() {
        Scene level = hall(Goal.FALLS, goal -> goal.points = 5);
        QuestTest.put(level, 0, 0, HeroKind.made("Archer", "", "bow", 100, 1, 100, 10, 9, 1, Ability.SPIN, null, "bow, arrow 20"));
        for (int target : new int[] {2, 3}) {
            Match match = Match.of(level, 3);
            match.rest(Contest.SAFE + 0.1f);
            match.walk(target, 11, 15);
            float aim = (float) Math.atan2(match.hero(target).x() - match.hero(1).x(), match.hero(target).z() - match.hero(1).z());
            for (int i = 0; i < 60 && match.game.entities().stream().noneMatch(e -> e.type().startsWith(Look.THROWN)); i++) match.press(1, 0, 0, aim, CrystalDepthsGame.ATTACK);
            assertTrue(match.game.entities().stream().anyMatch(e -> e.type().startsWith(Look.THROWN)));
            if (target == 3) match.leave(1);
            match.rest(2);
            assertEquals(target == 3, match.hero(target).health() == 1, target + " " + match.events);
        }
    }

    @Test
    void whoComesBackKeepsTheirTeamAndTheirNumbers() {
        Match match = falls(5, 2);
        match.beat(2, 1);
        match.join(3);
        assertEquals(1, match.stat(1, "team3"));
        match.leave(2);
        // Without the first one the smallest would be the other.
        match.join(4);
        assertEquals(2, match.stat(1, "team4"));
        match.game.join(5, "Player 2", "key 2");
        assertEquals(2, match.stat(1, "team5"));
        assertEquals(1, match.stat(1, "beat5"));
        assertEquals(1, match.stat(1, "points2"));
    }

    @Test
    void rivalsHurtEachOtherAndCompanionsDoNot() {
        Match match = falls(2, 3);
        // 1 and 3 are together.
        match.rest(Contest.SAFE);
        match.walk(3, 8, 15);
        for (int i = 0; i < 90; i++) match.press(1, 0, 0, (float) Math.atan2(match.hero(3).x() - match.hero(1).x(), match.hero(3).z() - match.hero(1).z()), CrystalDepthsGame.ATTACK);
        match.walk(1, 7, 15);
        for (int i = 0; i < 90; i++) match.press(1, 0, 0, (float) Math.PI / 2, CrystalDepthsGame.ATTACK);
        assertEquals(1, match.hero(3).health(), "a companion was hurt");
        match.beat(1, 2);
        assertEquals(1, match.stat(2, "points1"));
        assertEquals(1, match.stat(2, "beat1"));
        assertEquals(1, match.stat(2, "fell2"));
        assertTrue(match.game.gone().contains("team 1 scored"));
        // Nobody of the other team raises them, and they come back at their place, safe for a moment.
        assertEquals(0, match.stat(1, "help"));
        for (int i = 0; i < 900 && match.hero(2).health() <= 0; i++) match.tick();
        assertTrue(match.hero(2).x() > 20);
        float health = match.hero(2).health();
        match.walk(1, 24, 15);
        match.beat(1, 2);
        assertTrue(health > 0);
        assertEquals(1, match.stat(1, "won"));
        assertEquals(1, match.stat(3, "won"));
        assertEquals(0, match.stat(2, "won"));
        assertEquals(1, match.stat(2, "lost"));
        assertEquals(1, match.stat(2, "winner"));
        assertEquals(1, match.happened("match over"));
        match.rest(0.2f);
        assertTrue(match.game.gone().contains("team 1 won"));
    }

    @Test
    void aZoneOfATeamIsOnlyThereForIt() {
        Scene level = hall(Goal.FALLS, goal -> goal.points = 9);
        Trigger zone = QuestTest.put(level, 15, 8, new Trigger());
        zone.signal = "gate";
        zone.repeat = true;
        zone.team = 2;
        Hazard spikes = QuestTest.put(level, 15, 22, new Hazard());
        spikes.team = 2;
        Teleporter door = QuestTest.put(level, 10, 25, new Teleporter());
        door.to = "far";
        door.team = 2;
        QuestTest.put(level, 28, 28, new HoldPlace()).entity().name = "far";
        Match match = Match.of(level, 2);
        match.walk(1, 15, 8);
        match.rest(0.5f);
        assertFalse(match.game.gone().contains("gate"), "it is of the other team");
        match.rest(Contest.SAFE);
        match.walk(1, 15, 22);
        match.rest(1.5f);
        assertEquals(1, match.hero(1).health());
        match.walk(1, 10, 25);
        match.rest(0.3f);
        assertEquals(10, match.hero(1).x(), 1);
        match.walk(2, 15, 8);
        match.rest(0.5f);
        assertTrue(match.game.gone().contains("gate"));
        match.walk(2, 15, 22);
        match.rest(1.5f);
        assertTrue(match.hero(2).health() < 1);
        match.walk(2, 11.5f, 25);
        for (int i = 0; i < 30 && match.hero(2).x() < 25; i++) match.press(2, -1, 0, 0, 0);
        assertEquals(28, match.hero(2).x(), 1);
    }

    @Test
    void aScriptKnowsTheTeamsAndScores() {
        Scene level = hall(Goal.FALLS, goal -> goal.points = 5);
        Script script = QuestTest.put(level, 0, 0, new Script());
        script.text = "on signal \"go\"\nfor who in players()\nif team(who) == 2\nscore(2, 3)\nend\nend\nif points(2) == 3 and points(1) == 0\nsend \"right\"\nend\nscore(2, -1)\nscore(1, 5)\nend";
        Trigger zone = QuestTest.put(level, 15, 8, new Trigger());
        zone.signal = "go";
        Match match = Match.of(level, 2);
        match.walk(2, 15, 8);
        match.rest(1);
        assertEquals(null, script.mistake());
        assertTrue(match.game.gone().contains("right"), "" + match.events);
        assertEquals(2, match.stat(1, "points2"));
        assertEquals(1, match.stat(1, "winner"));
    }

    @Test
    void whoHasJustComeBackIsSafeForAMoment() {
        Match match = falls(5, 2);
        match.beat(1, 2);
        match.walk(1, 24, 15);
        for (int i = 0; i < 900 && match.hero(2).health() <= 0; i++) match.tick();
        for (int i = 0; i < (Contest.SAFE - 0.5f) / STEP; i++) match.press(1, 0, 0, (float) Math.PI / 2, CrystalDepthsGame.ATTACK);
        assertEquals(1, match.hero(2).health());
        match.beat(1, 2);
        assertEquals(2, match.stat(1, "points1"));
    }

    @Test
    void noBlowOfAnAbilityDecidesAtOnce() {
        Scene level = hall(Goal.FALLS, goal -> goal.points = 1);
        // Without the limit one spin would be more than all their health.
        QuestTest.put(level, 0, 0, HeroKind.made("Giant", "", "stone_sword", 30, 1, 500, 50, 9, 1, Ability.SPIN, null, "stone_sword"));
        Match match = Match.of(level, 2);
        match.rest(Contest.SAFE);
        match.walk(1, 24, 15);
        float before = match.hero(2).health(), worst = 0;
        for (int i = 0; i < 600 && match.hero(2).health() > 0; i++) {
            match.press(1, 0, 0, (float) Math.PI / 2, i % 20 < 10 ? CrystalDepthsGame.SPIN : CrystalDepthsGame.ATTACK);
            worst = Math.max(worst, before - match.hero(2).health());
            before = match.hero(2).health();
        }
        assertTrue(worst > 0 && worst <= Contest.MOST_OF_A_BLOW + 0.01f, "one blow took " + worst);
    }

    @Test
    void withATimeTheOneWithMorePointsWinsOrNobody() {
        Match match = Match.of(hall(Goal.FALLS, goal -> goal.seconds = 5), 2);
        match.rest(6);
        assertEquals(0, match.stat(1, "winner"));
        assertEquals(0, match.stat(1, "won") + match.stat(1, "lost") + match.stat(2, "won") + match.stat(2, "lost"));
        assertTrue(match.game.gone().contains("draw"));
        match = Match.of(hall(Goal.FALLS, goal -> goal.seconds = 30), 2);
        match.beat(2, 1);
        match.rest(30);
        assertEquals(2, match.stat(1, "winner"));
    }

    private static Scene flags(int points) {
        Scene level = hall(Goal.FLAGS, goal -> goal.points = points);
        QuestTest.put(level, 3, 15, new TeamFlag()).team = 1;
        QuestTest.put(level, 27, 15, new TeamFlag()).team = 2;
        return level;
    }

    private static EntityState flag(Match match, int team) {
        return match.game.entities().stream().filter(e -> e.type().startsWith(TeamFlag.TYPE)).toList().get(team - 1);
    }

    @Test
    void aFlagIsTakenDroppedReturnedAndBrought() {
        Match match = Match.of(flags(1), 2);
        match.walk(1, 27, 15);
        assertEquals(1, match.stat(2, "flag2"), "who has it");
        match.walk(1, 20, 5);
        assertEquals("carried", flag(match, 2).animation());
        assertEquals(20, flag(match, 2).x(), 0.5f);
        match.beat(2, 1);
        match.tick();
        match.tick();
        // It lies next to one of its own team, who only has to touch it.
        assertEquals(1, match.happened("flag dropped"));
        assertEquals(1, match.happened("flag back"));
        assertEquals("home", flag(match, 2).animation());
        assertEquals(27, flag(match, 2).x(), 0.01f);
        for (int i = 0; i < 900 && match.hero(1).health() <= 0; i++) match.tick();
        match.walk(1, 27, 15);
        // While the own one is not at home the other does not count.
        match.walk(2, 3, 15);
        match.walk(2, 5, 5);
        match.walk(1, 5, 25);
        match.walk(1, 3, 15);
        match.rest(0.5f);
        assertEquals(-1, match.stat(1, "winner"));
        match.walk(1, 3, 25);
        match.beat(1, 2);
        match.walk(1, 5, 5);
        match.walk(1, 3, 15);
        match.tick();
        assertEquals(1, match.stat(1, "winner"));
        assertEquals(1, match.stat(2, "made1"));
        assertTrue(match.game.gone().containsAll(List.of("team 1 took the flag of team 2", "the flag of team 2 fell", "the flag of team 2 is back")));
    }

    @Test
    void aFlagThatNobodyTakesGoesHomeByItself() {
        Match match = Match.of(flags(1), 2);
        match.walk(1, 27, 15);
        match.walk(1, 15, 5);
        match.leave(1);
        match.tick();
        assertEquals("fallen", flag(match, 2).animation());
        assertEquals(-1, match.game.stats(2).get("flag2"));
        match.rest(21);
        assertEquals("home", flag(match, 2).animation());
    }

    @Test
    void aPlaceGivesPointsWhileOnlyOneTeamIsInIt() {
        Scene level = hall(Goal.HOLD, goal -> goal.points = 8);
        QuestTest.put(level, 15, 15, new HoldPlace());
        Match match = Match.of(level, 2);
        match.walk(1, 14, 15);
        match.rest(2.5f);
        assertEquals(1, match.stat(2, "hold0"));
        float points = match.stat(1, "points1");
        assertTrue(points >= 2 && points <= 3, "" + points);
        match.walk(2, 16, 15);
        float now = match.stat(1, "points1");
        match.rest(3);
        assertEquals(now, match.stat(1, "points1"), 1);
        assertEquals(-1, match.game.stats(1).get("hold0"));
        match.walk(1, 5, 15);
        match.rest(9);
        assertEquals(2, match.stat(1, "winner"));
    }

    @Test
    void aRaceAndCollectingAreAlsoOfTeams() {
        Scene level = hall(Goal.RACE, goal -> { });
        QuestTest.put(level, 15, 10, new Checkpoint()).order = 1;
        QuestTest.put(level, 15, 25, new Checkpoint()).order = 2;
        Match match = Match.of(level, 2);
        match.walk(1, 15, 10);
        assertEquals(1, match.stat(1, "passed"));
        assertEquals(0, match.stat(2, "passed"));
        match.walk(2, 15, 25);
        assertEquals(-1, match.stat(1, "winner"), "the second one does not count before the first");
        match.walk(1, 15, 25);
        assertEquals(1, match.stat(1, "winner"));

        level = hall(Goal.COLLECT, goal -> goal.item = "coins");
        for (int i = 0; i < 3; i++) QuestTest.put(level, 10 + 5 * i, 10, new Pickup()).coins = 1;
        match = Match.of(level, 2);
        match.walk(2, 20, 10);
        match.walk(2, 15, 10);
        assertEquals(-1, match.stat(1, "winner"), "there is one left");
        match.walk(1, 10, 10);
        assertEquals(2, match.stat(1, "winner"));
        assertEquals(2, match.stat(1, "made2"));
    }

    @Test
    void aMatchHalfWayGoesOnAsItWas() {
        Match match = Match.of(flags(3), 2);
        match.walk(1, 27, 15);
        match.walk(1, 3, 15);
        match.walk(1, 27, 15);
        match.walk(1, 15, 5);
        match.game.keep();
        Match again = new Match(match.level, match.saved);
        again.game.join(1, "Player 1", "");
        assertEquals(1, again.stat(1, "points1"));
        assertEquals(1, again.stat(1, "team1"));
        assertEquals(1, again.stat(1, "made1"));
        assertEquals(-1, again.stat(1, "gather"), "it had begun");
        assertEquals("fallen", flag(again, 2).animation());
        again.game.join(2, "Player 2", "key 2");
        assertEquals(2, again.stat(1, "team2"));
        // Whatever an edited file says, it plays.
        match.saved.moment = GSON.fromJson(GSON.toJson(match.saved.moment).replaceAll("\"points\":\\[[^]]*]", "\"points\":[NaN,-5,7,1e30]").replaceAll("\"flags\":\\[\\{", "\"flags\":[null,{\"x\":NaN,\"left\":5},{"), Moment.class);
        Match edited = new Match(match.level, match.saved);
        edited.game.join(1, "Player 1", "");
        edited.rest(1);
        assertEquals(0, edited.stat(1, "points1"));
    }

    @Test
    void whatCannotBePlayedIsRefusedWithItsReason() {
        assertEquals("This goal needs teams", refused(hall(Goal.FALLS, goal -> goal.teams.clear())));
        assertEquals("One team has nobody to play against", refused(hall(Goal.FALLS, goal -> goal.teams.removeLast())));
        assertEquals("The goal has neither points nor a time", refused(hall(Goal.HOLD, goal -> { })));
        assertEquals("There is no place to hold", refused(hall(Goal.HOLD, goal -> goal.points = 5)));
        assertEquals("Each team needs a flag", refused(hall(Goal.FLAGS, goal -> goal.points = 5)));
        assertEquals("This goal is not for teams", refused(hall(Goal.SURVIVE, goal -> goal.seconds = 5)));
    }

    private static String refused(Scene level) {
        return assertThrows(IllegalArgumentException.class, () -> new Match(level, new Progress())).getMessage();
    }
}
