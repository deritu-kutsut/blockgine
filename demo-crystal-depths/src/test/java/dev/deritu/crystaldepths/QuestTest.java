package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.logic.Hazard;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The goals that are neither the crystal nor a signal: how they are won, lost, saved and shared. */
class QuestTest {
    private static final float STEP = 1 / 30f;
    private static final Gson GSON = new GsonBuilder().serializeSpecialFloatingPointValues().create();

    /** A server alone. Every save is read as from its file. */
    static final class Play {
        final Scene level;
        final CrystalDepthsGame game;
        final List<GameEvent> events = new ArrayList<>();
        Progress saved;
        int sequence;

        Play(Scene level, Progress from, int players) {
            this.level = level;
            game = new CrystalDepthsGame(Level.serializer().read(Level.serializer().write(level)), "file", from, p -> saved = GSON.fromJson(GSON.toJson(p), Progress.class));
            for (int i = 1; i <= players; i++) game.join(i, "Player " + i);
        }

        Play(Scene level) {
            this(level, Goal.start(level), 1);
        }

        Play again() {
            game.keep();
            return new Play(level, saved, 1);
        }

        EntityState hero(int id) {
            return game.entities().stream().filter(e -> e.id() == id).findFirst().orElseThrow();
        }

        List<EntityState> enemies() {
            return game.entities().stream().filter(DepthsBot::enemy).toList();
        }

        void rest(float seconds) {
            for (int i = 0; i < Math.round(seconds / STEP) && !over(); i++) press(1, 0, 0, 0, 0);
        }

        void press(int id, float x, float z, float aim, int buttons) {
            game.input(id, new InputCommand(++sequence, x, z, aim, buttons), STEP);
            game.tick(STEP);
            events.addAll(game.drainEvents());
        }

        void walk(int id, float x, float z) {
            for (int i = 0; i < 600 && !over(); i++) {
                float dx = x - hero(id).x(), dz = z - hero(id).z(), far = (float) Math.hypot(dx, dz);
                if (far < 0.12f) return;
                float speed = Math.min(1, far / (PlayerMotion.SPEED * STEP));
                press(id, dx / far * speed, dz / far * speed, 0, 0);
            }
            assertTrue(over(), "could not reach " + x + " " + z + " from " + hero(id));
        }

        /** Hits whoever is closest for so many seconds. */
        void fight(float seconds) {
            for (int i = 0; i < seconds / STEP && !over(); i++) {
                EntityState me = hero(1), enemy = enemies().stream().min((a, b) -> Float.compare(far(me, a), far(me, b))).orElse(null);
                if (enemy == null) {
                    press(1, 0, 0, 0, 0);
                    continue;
                }
                float far = far(me, enemy), dx = (enemy.x() - me.x()) / far, dz = (enemy.z() - me.z()) / far;
                press(1, far > 1.5f ? dx : 0, far > 1.5f ? dz : 0, (float) Math.atan2(dx, dz), CrystalDepthsGame.ATTACK);
            }
        }

        private static float far(EntityState a, EntityState b) {
            return Math.max(0.01f, (float) Math.hypot(a.x() - b.x(), a.z() - b.z()));
        }

        boolean over() {
            return stat("won") > 0 || stat("lost") > 0;
        }

        float stat(String name) {
            return game.stats(1).getOrDefault(name, -1f);
        }

        long happened(String name) {
            return events.stream().filter(e -> e.name().equals(name)).count();
        }
    }

    /** One room of 30 metres, with whoever plays in the middle. */
    static Scene hall() {
        Scene scene = new Scene();
        FreeLevels.wall(scene, 0, -1, 0, 30, 0, 30);
        FreeLevels.wall(scene, -1, 0, 0, 0, 4, 30);
        FreeLevels.wall(scene, 30, 0, 0, 31, 4, 30);
        FreeLevels.wall(scene, 0, 0, -1, 30, 4, 0);
        FreeLevels.wall(scene, 0, 0, 30, 30, 4, 31);
        Level.area(scene, 0, 15, 0, 15, 30, 30).height = 4;
        FreeLevels.put(scene, "start", 15, 0, 15, 0);
        return scene;
    }

    /** Where nothing happens but jumping. */
    static Scene hall0(float jump) {
        Scene level = hall();
        Goal goal = goal(level, "Survive");
        goal.seconds = 600;
        goal.jump = jump;
        return level;
    }

    static Goal goal(Scene level, String kind) {
        Goal goal = level.create("goal").add(new Goal());
        goal.kind = kind;
        goal.rest = 1;
        goal.sword = true;
        return goal;
    }

    static <T extends Component> T put(Scene level, float x, float z, T component) {
        var entity = level.create("thing");
        entity.transform.position.set(x, 0, z);
        return entity.add(component);
    }

    static void wave(Goal goal, int number, String enemy, int howMany) {
        Goal.Wave wave = new Goal.Wave();
        wave.wave = number;
        wave.enemy = enemy;
        wave.howMany = howMany;
        goal.waves.add(wave);
    }

    static Progress strong(Scene level) {
        Progress progress = Goal.start(level);
        progress.might = progress.vigor = 5;
        return progress;
    }

    private static Scene waves() {
        Scene level = hall();
        Goal goal = goal(level, "Waves");
        // The order is that of the numbers and not that of the list.
        wave(goal, 7, "minion", 3);
        wave(goal, 2, "minion", 2);
        put(level, 3, 3, new WavePlace());
        put(level, 27, 27, new WavePlace()).wave = 7;
        return level;
    }

    @Test
    void theWavesComeOneAfterAnotherAndTheLastOneWins() {
        Play play = new Play(waves(), strong(waves()), 1);
        assertEquals(2, play.stat("waves"));
        assertTrue(play.stat("waveIn") > 0);
        play.rest(0.9f);
        assertEquals(0, play.enemies().size(), "they wait");
        play.rest(1);
        assertEquals(1, play.stat("wave"));
        assertEquals(2, play.enemies().size());
        assertTrue(play.enemies().stream().allMatch(e -> e.x() < 15), "from the place of all the waves");
        play.fight(20);
        assertEquals(1, play.stat("won"));
        assertEquals(2, play.happened("wave"));
        assertEquals(5, play.happened("summon"));
        assertFalse(play.game.entities().stream().anyMatch(e -> e.type().equals("crystal")));
    }

    @Test
    void aWaveWithItsOwnPlaceComesFromThere() {
        Scene level = waves();
        level.all(Goal.class).getFirst().waves.removeLast();
        Play play = new Play(level);
        play.rest(1.5f);
        assertTrue(play.enemies().stream().allMatch(e -> e.x() > 20 && e.z() > 20), play.enemies().toString());
    }

    @Test
    void theWavesFindThePlayerAndWithNobodyOnTheirFeetTheyWin() {
        Play play = new Play(waves());
        play.rest(200);
        assertEquals(1, play.stat("lost"));
        assertEquals(0, play.stat("won"));
        // Another try begins with nothing done.
        Play again = new Play(play.level, play.saved == null ? Goal.start(play.level) : play.saved, 1);
        assertEquals(0, again.stat("lost"));
        assertEquals(0, again.stat("wave"));
    }

    @Test
    void withLivesTheWavesGoOnAfterAFall() {
        Scene level = waves();
        level.all(Goal.class).getFirst().lives = 2;
        Play play = new Play(level);
        float falls = 0;
        for (int i = 0; i < 300 && play.stat("falls") < 1; i++) play.rest(1);
        assertEquals(0, play.stat("lost"));
        play.rest(300);
        assertEquals(1, play.stat("lost"));
        assertEquals(3, play.stat("falls"));
    }

    @Test
    void theWavesGoOnFromASave() {
        Play play = new Play(waves(), strong(waves()), 1);
        // One came and the other did not yet.
        for (int i = 0; i < 60 && play.enemies().isEmpty(); i++) play.rest(STEP);
        assertEquals(1, play.enemies().size());
        Play again = play.again();
        assertEquals(1, again.enemies().size());
        assertEquals(1, again.stat("wave"));
        assertEquals(2, again.stat("waveLeft"));
        again.fight(20);
        assertEquals(1, again.stat("won"));
        assertEquals(4, again.happened("summon"), "the one that was there did not come again");
    }

    @Test
    void whoeverHoldsOutWinsWhenTheTimeEnds() {
        Scene level = hall();
        Goal goal = goal(level, "survive");
        goal.seconds = 20;
        wave(goal, 1, "minion", 1);
        put(level, 3, 3, new WavePlace());
        Play play = new Play(level, strong(level), 1);
        assertEquals(20, play.stat("goalTime"), 0.1f);
        play.fight(19.5f);
        assertFalse(play.over());
        assertTrue(play.stat("wave") > 1, "they begin again after the last one");
        assertEquals(0, play.stat("waves"));
        Play again = play.again();
        assertTrue(again.stat("goalTime") < 1);
        again.rest(1);
        assertEquals(1, again.stat("won"));
        assertEquals(0, again.stat("fewest"), "the falls are its record");
    }

    @Test
    void theRecordOfATimedLevelIsTheFewestFalls() {
        Scene level = hall();
        goal(level, "Survive").seconds = 1;
        Progress before = Goal.start(level);
        before.falls = 3;
        before.fewest = 2;
        Play play = new Play(level, before, 1);
        play.rest(2);
        assertEquals(1, play.stat("won"));
        assertEquals(2, play.stat("fewest"));
        assertEquals(2, play.saved.fromTheStart().fewest);
    }

    @Test
    void anEasyVictoryIsNotTheRecordOfNormal() {
        Scene level = hall();
        goal(level, "Survive").seconds = 1;
        Progress before = Goal.start(level);
        before.difficulty = Difficulty.EASY.id;
        before.fewest = 2;
        Play play = new Play(level, before, 1);
        play.rest(2);
        assertEquals(1, play.stat("won"));
        assertEquals(0, play.stat("fewest"));
        Progress again = play.saved.fromTheStart();
        assertEquals(2, again.fewest);
        assertEquals(0, again.fewestEasy);
    }

    static Scene collect(String item, int count) {
        Scene level = hall();
        Goal goal = goal(level, "Collect");
        goal.item = item;
        goal.count = count;
        put(level, 5, 15, new Pickup()).coins = 10;
        put(level, 25, 15, new Pickup()).coins = 10;
        put(level, 15, 25, new Pickup()).item = "minecraft:emerald";
        return level;
    }

    @Test
    void everythingOrSoManyOfOneThing() {
        Play play = new Play(collect("", 0));
        assertEquals(3, play.stat("goalOf"));
        play.walk(1, 5, 15);
        assertEquals(1, play.stat("goalGot"));
        Play again = play.again();
        assertEquals(1, again.stat("goalGot"));
        again.walk(1, 25, 15);
        assertFalse(again.over());
        again.walk(1, 15, 25);
        assertEquals(1, again.stat("won"));

        play = new Play(collect("coins", 0));
        assertEquals(20, play.stat("goalOf"));
        play.walk(1, 5, 15);
        assertEquals(10, play.stat("goalGot"));
        play.walk(1, 25, 15);
        assertEquals(1, play.stat("won"));

        play = new Play(collect("minecraft:emerald", 0));
        assertEquals(1, play.stat("goalOf"));
        play.walk(1, 5, 15);
        assertEquals(0, play.stat("goalGot"));
        play.walk(1, 15, 25);
        assertEquals(1, play.stat("won"));
    }

    @Test
    void theTimeEndsWithoutEnough() {
        Scene level = collect("", 0);
        level.all(Goal.class).getFirst().seconds = 2;
        Play play = new Play(level);
        play.walk(1, 5, 15);
        assertFalse(play.over());
        play.rest(3);
        assertEquals(1, play.stat("lost"));
        assertEquals(0, play.stat("goalTime"));
    }

    /** Whoever throws something of the bag and takes it again does not collect it twice, also after a save. */
    @Test
    void nothingIsCollectedTwice() {
        Scene level = collect("minecraft:emerald", 3);
        put(level, 16, 25, new Pickup()).item = "minecraft:emerald";
        Play play = new Play(level);
        play.walk(1, 15, 25);
        play.walk(1, 16, 25);
        assertEquals(2, play.stat("goalGot"));
        int slot = -1;
        for (int i = 0; i < Orders.HANDS; i++) if (play.stat("bag" + i) > 0 && Items.USUAL.at((int) play.stat("bag" + i)).name().equals("emerald")) slot = i;
        final int from = slot;
        assertTrue(from >= 0, play.game.stats(1).toString());
        play.press(1, 0, 0, 0, Orders.order(Orders.DROP, from, 1));
        play.rest(1);
        assertTrue(play.game.entities().stream().anyMatch(e -> e.type().startsWith(Look.DROP)), "it is on the floor");
        play = play.again();
        EntityState thrown = play.game.entities().stream().filter(e -> e.type().startsWith(Look.DROP)).findFirst().orElseThrow();
        play.walk(1, 15, 15);
        play.walk(1, thrown.x(), thrown.z());
        play.rest(0.5f);
        assertFalse(play.game.entities().stream().anyMatch(e -> e.type().startsWith(Look.DROP)), "taken again");
        assertEquals(2, play.stat("goalGot"));
    }

    static Scene race(float seconds) {
        Scene level = hall();
        goal(level, "Race").seconds = seconds;
        put(level, 5, 15, new Checkpoint()).order = 1;
        put(level, 25, 15, new Checkpoint()).order = 5;
        // Any of these two is the last one.
        put(level, 25, 5, new Checkpoint()).order = 9;
        put(level, 25, 25, new Checkpoint()).order = 9;
        return level;
    }

    @Test
    void theCheckpointsGoInTheirOrder() {
        Play play = new Play(race(60));
        assertEquals(3, play.stat("checkpoints"));
        play.walk(1, 25, 15);
        assertEquals(0, play.stat("passed"), "it is not the first");
        play.walk(1, 5, 15);
        assertEquals(1, play.stat("passed"));
        assertEquals(1, play.happened("checkpoint"));
        Play again = play.again();
        assertEquals(1, again.stat("passed"));
        assertTrue(again.stat("goalTime") < 58);
        again.walk(1, 25, 15);
        again.walk(1, 25, 25);
        assertEquals(1, again.stat("won"));
        assertTrue(again.stat("best") > 0);
    }

    @Test
    void aCheckpointGivesTimeAndWithoutTimeTheRaceIsLost() {
        Scene level = race(3);
        level.all(Checkpoint.class).getFirst().seconds = 10;
        Play play = new Play(level);
        play.walk(1, 5, 15);
        assertTrue(play.stat("goalTime") > 9);
        play.rest(20);
        assertEquals(1, play.stat("lost"));
    }

    @Test
    void whoeverFallsComesBackToTheLastCheckpoint() {
        Scene level = race(0);
        Hazard spikes = put(level, 15, 25, new Hazard());
        spikes.damage = 1000;
        Play play = new Play(level);
        play.walk(1, 5, 15);
        for (int i = 0; i < 300 && play.stat("respawn") <= 0; i++) {
            float dx = 15 - play.hero(1).x(), dz = 25 - play.hero(1).z(), far = Math.max(0.1f, (float) Math.hypot(dx, dz));
            play.press(1, dx / far, dz / far, 0, 0);
        }
        assertTrue(play.stat("respawn") > 0);
        for (int i = 0; i < 600 && play.stat("respawn") > 0; i++) play.rest(STEP);
        assertEquals(5, play.hero(1).x(), 2);
        assertEquals(15, play.hero(1).z(), 2);
        assertEquals(-1, play.stat("goalTime"), "without a time nobody sees one");
    }

    private static Scene defend(float seconds) {
        Scene level = hall();
        Goal goal = goal(level, "Defend");
        goal.seconds = seconds;
        wave(goal, 1, "minion", 3);
        put(level, 3, 3, new WavePlace());
        Guarded bell = put(level, 15, 5, new Guarded());
        bell.name = "The bell";
        bell.health = 60;
        bell.entity().add(new BoxCollider(2, 2, 2));
        return level;
    }

    @Test
    void theEnemiesGoForWhatIsDefended() {
        Play play = new Play(defend(0));
        play.walk(1, 28, 28);
        play.rest(100);
        assertEquals(1, play.stat("lost"));
        assertEquals(0, play.stat("guarded0"));
        assertTrue(play.happened("guarded") >= 3);
        assertEquals(100, play.stat("health"), "they left whoever was far alone");
    }

    @Test
    void whatIsDefendedIsStillThereAfterTheWaves() {
        Play play = new Play(defend(0), strong(defend(0)), 1);
        play.fight(20);
        assertEquals(1, play.stat("won"));
        assertTrue(play.stat("guarded0") > 0);
    }

    @Test
    void theHealthOfWhatIsDefendedIsSaved() {
        Play play = new Play(defend(60));
        play.walk(1, 28, 28);
        for (int i = 0; i < 100 && play.happened("guarded") == 0; i++) play.rest(0.2f);
        float health = play.stat("guarded0");
        assertTrue(health < 1 && health > 0);
        Play again = play.again();
        assertEquals(health, again.stat("guarded0"));
        assertTrue(again.stat("goalTime") < 59);
    }

    /** Shots too, and what is a large solid thing is not in the way of itself. */
    @Test
    void shotsReachWhatIsDefended() {
        Scene level = defend(0);
        Goal goal = level.all(Goal.class).getFirst();
        goal.waves.getFirst().enemy = "mage";
        Play play = new Play(level);
        play.walk(1, 28, 28);
        play.rest(60);
        assertEquals(1, play.stat("lost"));
        assertEquals(0, play.stat("guarded0"));
    }

    @Test
    void twoPlayersShareTheGoal() {
        Play play = new Play(race(0), Goal.start(race(0)), 2);
        play.walk(2, 5, 15);
        assertEquals(1, play.stat("passed"));
        play.walk(1, 25, 15);
        assertEquals(2, play.stat("passed"));
        play.walk(2, 5, 6);
        play.walk(2, 25, 5);
        assertEquals(1, play.stat("won"));

        // Survive goes on while one of them stands.
        Scene level = hall();
        goal(level, "Survive").seconds = 6;
        put(level, 5, 15, new Hazard()).damage = 1000;
        play = new Play(level, Goal.start(level), 2);
        for (int i = 0; i < 60; i++) play.press(2, -1, 0, 0, 0);
        assertEquals(0, play.hero(2).health());
        assertFalse(play.over());
        play.rest(6);
        assertEquals(1, play.stat("won"));
    }

    /** Bots that play over the network, as people do. */
    static float[] bots(Scene level, int players, int limit) {
        dev.deritu.blockgine.asset.AssetDatabase match = DepthsAssets.open();
        String text = Level.serializer().write(level);
        long[] now = {0};
        var server = new dev.deritu.blockgine.net.GameServer(new CrystalDepthsGame(Level.serializer().read(text), Goal.start(level), p -> {}), 30, match, List.of());
        List<dev.deritu.blockgine.net.GameClient> clients = new ArrayList<>();
        List<DepthsBot> bots = new ArrayList<>();
        Scene seen = Level.serializer().read(text);
        for (int i = 0; i < players; i++) {
            var pair = dev.deritu.blockgine.net.LocalConnection.pair(() -> now[0], 30, 0);
            server.accept(pair[0]);
            var client = new dev.deritu.blockgine.net.GameClient(pair[1], CrystalDepthsGame.VERSION, "Bot " + i, "", new HeroPredictor(() -> seen), null);
            clients.add(client);
            bots.add(new DepthsBot(client, () -> seen));
        }
        for (int tick = 0; tick < limit * 30; tick++) {
            var stats = clients.getLast().stats();
            if (stats.getOrDefault("won", 0f) > 0 || stats.getOrDefault("winner", 0f) > 0) return new float[] {1, tick / 30f};
            if (stats.getOrDefault("lost", 0f) > 0) return new float[] {-1, tick / 30f};
            now[0] += 33;
            server.tick();
            for (int i = 0; i < players; i++) {
                clients.get(i).poll();
                clients.get(i).advance(1 / 30f);
                bots.get(i).tick();
            }
        }
        return new float[] {0, limit};
    }

    @Test
    void botsPlayEveryGoalAloneAndTogether() {
        Scene survive = hall(), collect = collect("coins", 0), race = race(40), defend = defend(0), waves = waves();
        goal(survive, "Survive").seconds = 15;
        wave(survive.all(Goal.class).getFirst(), 1, "minion", 1);
        put(survive, 3, 3, new WavePlace());
        // Three at once are too many for one without improvements.
        waves.all(Goal.class).getFirst().lives = defend.all(Goal.class).getFirst().lives = 5;
        for (Scene level : List.of(survive, collect, race, defend, waves)) for (int players = 1; players <= 2; players++) {
            float[] end = bots(level, players, 200);
            assertEquals(1, end[0], level.all(Goal.class).getFirst().kind + " with " + players + " after " + end[1]);
        }
    }

    @Test
    void aGoalThatIsNotPossibleSaysWhy() {
        for (String kind : Goal.KINDS) {
            Scene level = hall();
            goal(level, kind);
            assertThrows(IllegalArgumentException.class, () -> new Play(level), kind);
        }
        Scene level = waves();
        level.all(Goal.class).getFirst().waves.getFirst().enemy = "nobody";
        assertEquals("There is no enemy called nobody", assertThrows(IllegalArgumentException.class, () -> new Play(level)).getMessage());
        Scene nowhere = waves();
        nowhere.all(WavePlace.class).forEach(place -> place.entity().remove());
        assertEquals("The waves have no place to come from", assertThrows(IllegalArgumentException.class, () -> new Play(nowhere)).getMessage());
    }

    /** An older engine says that it needs a newer one, and a goal from before goes on as it was. */
    /** The blueprint has a goal of before, and only the placed one is a race. */
    @Test
    void aGoalThatChangesInAPlacedBlueprintAsksForANewEngineToo(@org.junit.jupiter.api.io.TempDir java.nio.file.Path folder) throws Exception {
        var projects = new dev.deritu.blockgine.project.Projects(folder, "test", () -> "My game");
        var serializer = Level.serializer();
        Scene piece = new Scene();
        Goal own = piece.create("rules").add(new Goal());
        own.text = "Go";
        String blueprint = serializer.write(piece);
        var blueprints = new dev.deritu.blockgine.scene.Blueprints(serializer, name -> name.equals("Rules") ? blueprint : null, "start"::equals);
        for (String kind : List.of("", "Race")) {
            Scene level = hall();
            blueprints.place(level.create("rules"), "Rules");
            Goal goal = level.all(Goal.class).getFirst();
            goal.text = "\"goal\": {\"kind\": 1";
            goal.kind = kind;
            var game = projects.create("Placed" + kind, "one", blueprints.collapse(serializer.write(level)));
            java.nio.file.Files.createDirectories(game.folder().resolve("blueprints"));
            java.nio.file.Files.writeString(DepthsAssets.blueprint(game.folder(), "Rules"), blueprint);
            try (var zip = new java.util.zip.ZipFile(projects.share(game, List.of(), (path, bytes) -> {}).toFile())) {
                String manifest = new String(zip.getInputStream(zip.getEntry("game.json")).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                assertTrue(manifest.contains("\"format\": " + (kind.isEmpty() ? 3 : 6)), kind + manifest);
            }
        }
    }

    @Test
    void onlyAGameWithTheseGoalsAsksForANewEngine(@org.junit.jupiter.api.io.TempDir java.nio.file.Path folder) throws Exception {
        var projects = new dev.deritu.blockgine.project.Projects(folder, "test", () -> "My game");
        for (String kind : List.of("", "Collect", "Race")) {
            Scene level = hall();
            Goal goal = goal(level, kind);
            goal.rest = 5;
            goal.text = "\"kind\": {";
            String text = Level.serializer().write(level);
            for (String later : List.of("\"rest\"", "\"waves\"", "\"count\"")) assertFalse(text.contains(later), "a value from later is only there when it is used");
            assertEquals(kind, Level.serializer().read(text).all(Goal.class).getFirst().kind);
            var game = projects.create("Game" + kind, "one", text);
            try (var zip = new java.util.zip.ZipFile(projects.share(game, List.of(), (path, bytes) -> {}).toFile())) {
                String manifest = new String(zip.getInputStream(zip.getEntry("game.json")).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                assertTrue(manifest.contains("\"format\": " + (kind.isEmpty() ? 1 : 6)), kind + manifest);
            }
        }
    }

    /** A save comes from a file: whatever it says, the match begins. */
    @Test
    void aStrangeSaveDoesNotStopTheMatch() {
        Play play = new Play(defend(30));
        play.rest(2);
        play.game.keep();
        String good = GSON.toJson(play.saved);
        for (String quest : List.of("null", "{}", "{\"wave\":-5,\"time\":NaN,\"pause\":-1e30,\"due\":[null,\"x\",\"minion\"],\"passed\":99,\"got\":-3,\"health\":[null,NaN,5]}")) {
            String text = good.replaceFirst("\"quest\":\\{[^}]*\\}", java.util.regex.Matcher.quoteReplacement("\"quest\":" + quest));
            assertNotEquals(good, text);
            Play again = new Play(play.level, GSON.fromJson(text, Progress.class), 1);
            again.rest(1);
            assertFalse(again.over(), quest);
        }
    }
}
