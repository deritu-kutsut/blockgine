package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.crystaldepths.GameAbility.Does;
import dev.deritu.crystaldepths.GameAbility.Shape;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.LocalConnection;
import dev.deritu.blockgine.scene.Scene;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Whole matches of the bot as heroes whose blows hardly hurt, so that they are won with the abilities of the game or not at all. */
class OwnAbilitiesPlayedTest {
    private static final int LIMIT = 420;

    private record Match(boolean won, float seconds, Map<String, Integer> cast) {}

    private static Match play(boolean usesThem, GameAbility first, GameAbility second) {
        return play(usesThem, first, second, rules -> {});
    }

    private static Match play(boolean usesThem, GameAbility first, GameAbility second, java.util.function.Consumer<GameRules> fill) {
        Scene level = Level.blank(3);
        for (GameAbility ability : List.of(first, second)) level.create("ability").add((GameAbility) Level.serializer().copy(ability));
        HeroKind hero = level.create("hero").add(new HeroKind());
        hero.name = "Tester";
        hero.blows = 0;
        hero.health = 120;
        hero.recovery = 14;
        hero.first = usesThem ? first.name : "";
        hero.second = usesThem ? second.name : "";
        for (float x : new float[] {18, 21, 32, 35}) level.create("minion").add(new Spawner("minion")).entity().transform.position.set(x, 0, 6);
        GameRules rules = new GameRules();
        fill.accept(rules);
        if (!rules.usual()) rules.play(level);
        String file = Level.serializer().write(level);
        long[] now = {0};
        GameServer server = new GameServer(new CrystalDepthsGame(Level.serializer().read(file), new Progress(), p -> {}), 30, DepthsAssets.open(), List.of());
        LocalConnection[] pair = LocalConnection.pair(() -> now[0], 0, 0);
        server.accept(pair[0]);
        GameClient client = new GameClient(pair[1], CrystalDepthsGame.VERSION, "Bot", "", new HeroPredictor(() -> Level.serializer().read(file)), null);
        Map<String, Integer> cast = new HashMap<>();
        client.onEvent(e -> {
            if (e.name().startsWith(Look.CASTS)) cast.merge(e.name(), 1, Integer::sum);
        });
        DepthsBot bot = new DepthsBot(client, () -> Level.serializer().read(file));
        int tick = 0;
        for (; tick < LIMIT * 30 && !(client.stats().getOrDefault("won", 0f) > 0); tick++) {
            now[0] += 33;
            server.tick();
            client.poll();
            client.advance(1 / 30f);
            bot.tick();
        }
        return new Match(client.stats().getOrDefault("won", 0f) > 0, tick / 30f, cast);
    }

    private static GameAbility hurts(Shape shape) {
        return OwnAbilitiesTest.ability("Hurts", shape, a -> {
            a.rest = 1.5f;
            a.cost = 12;
            a.range = shape == Shape.LEAP || shape == Shape.BLINK || shape == Shape.AHEAD ? 4 : 7;
            a.howMany = shape == Shape.THROWN ? 3 : 1;
            a.prepare = shape == Shape.POINTER ? 0.4f : 0;
        }, OwnAbilitiesTest.effect(Does.HURT, e -> e.amount = 30), OwnAbilitiesTest.effect(Does.STATUS, e -> e.status = "slowness"));
    }

    private static final GameAbility HELPS = OwnAbilitiesTest.ability("Helps", Shape.AROUND, a -> a.rest = 8, OwnAbilitiesTest.effect(Does.HEAL, e -> e.amount = 60), OwnAbilitiesTest.effect(Does.SHIELD, e -> e.seconds = 6)),
            CALLS = OwnAbilitiesTest.ability("Calls", Shape.AROUND, a -> a.rest = 10, OwnAbilitiesTest.effect(Does.CALL, e -> {
                e.howMany = 2;
                e.amount = 15;
                e.seconds = 10;
            }));

    @Test
    void theBotWinsWithEveryShape() {
        List<String> wrong = IntStream.range(0, Shape.values().length).parallel().mapToObj(i -> {
            Shape shape = Shape.values()[i];
            Match match = play(true, hurts(shape), i % 2 == 0 ? HELPS : CALLS);
            System.out.println(shape + " " + match);
            return match.won && match.cast.getOrDefault(Look.CASTS + 100, 0) >= 2 ? "" : shape + " " + match;
        }).filter(text -> !text.isEmpty()).toList();
        assertEquals(List.of(), wrong);
    }

    /** Where nothing costs energy the bot knows it by the rules of the level, though no hero ever has as much as they would cost. */
    @Test
    void theBotUsesWhatIsFree() {
        GameAbility hurts = hurts(Shape.AROUND);
        hurts.cost = 400;
        Match match = play(true, hurts, HELPS, rules -> rules.energy = false);
        assertTrue(match.won && match.cast.getOrDefault(Look.CASTS + 100, 0) >= 2, match.toString());
        match = play(true, hurts, HELPS, rules -> {});
        assertEquals(0, match.cast.getOrDefault(Look.CASTS + 100, 0), "nobody can pay it");
    }

    /** Only with the abilities, or the test above says nothing. */
    @Test
    void withoutThemItIsNotWon() {
        Match match = play(false, hurts(Shape.AROUND), HELPS);
        assertFalse(match.won, "won in " + match.seconds);
        assertEquals(Map.of(), match.cast);
    }
}
