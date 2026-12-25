package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.MovingPart;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** Whoever joins or comes back in the worst moment: while a boss of a game changes its phase, opens a door with that and calls others. */
class ArrivalTest {
    private static final Lagged.Net HOST = new Lagged.Net(0, 0, 0), GUEST = new Lagged.Net(100, 25, 0);
    private final AssetDatabase assets = DepthsAssets.open();

    private static Scene arena() {
        Scene level = Level.blank(1);
        Entity boss = level.create("boss");
        boss.transform.position.set(9, 0, 6);
        boss.add(new Foe()).kind = "Queen";
        GameFoe.Phase phase = new GameFoe.Phase();
        phase.below = 0.7f;
        phase.signal = "one";
        phase.text = "Enough!";
        phase.speed = 1.5f;
        Entity door = level.create("door");
        door.transform.position.set(14, 0, 3);
        door.add(new BoxCollider(1, 2, 1));
        Mover mover = door.add(new Mover());
        mover.on = "one";
        mover.moveY = 3;
        mover.seconds = 2;
        GameFoe queen = made("Queen"), page = made("Page");
        queen.boss = true;
        queen.speed = 0;
        queen.health = 200;
        queen.phases.add(phase);
        queen.moves.add(attack(Move.SHOT, 0, 1));
        queen.moves.add(attack(Move.SUMMON, 1, -1));
        queen.moves.getLast().calls = "Page";
        queen.moves.getLast().howMany = 3;
        queen.moves.getLast().limit = 3;
        queen.moves.add(attack(Move.CIRCLES, 1, -1));
        page.health = 10;
        page.moves.add(attack(Move.BLOW, 0, -1));
        SceneSerializer serializer = Level.serializer();
        return serializer.read(OwnFoes.play(serializer, serializer.write(level), List.of(queen, page), model -> { throw new IllegalArgumentException("no models here"); }));
    }

    private static GameFoe made(String name) {
        GameFoe foe = new Scene().create(name).add(new GameFoe());
        foe.name = name;
        return foe;
    }

    private static GameFoe.Attack attack(Move move, int since, int until) {
        GameFoe.Attack attack = new GameFoe.Attack();
        attack.kind = move.animation;
        attack.damage = 0.1f;
        attack.windup = 0.8f;
        attack.rest = 0.4f;
        attack.range = 14;
        attack.sincePhase = since;
        attack.untilPhase = until;
        return attack;
    }

    private static void wound(CrystalDepthsGame game, float amount) {
        try {
            var enemies = CrystalDepthsGame.class.getDeclaredField("enemies");
            enemies.setAccessible(true);
            Object boss = ((List<?>) enemies.get(game)).getFirst();
            var damage = CrystalDepthsGame.class.getDeclaredMethod("damage", boss.getClass(), float.class);
            damage.setAccessible(true);
            damage.invoke(game, boss, amount);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static final Lagged.Guest STANDS = (client, me) -> new float[] {0, 0};

    /** What each entity did in the match in the last ticks, by the number of the tick. */
    private final TreeMap<Integer, Map<Integer, EntityState>> truth = new TreeMap<>();
    private int ticks;

    private void run(Lagged match, int frames) {
        for (int i = 0; i < frames; i++) {
            match.run(1 / 60f, match.clients.stream().map(c -> STANDS).toArray(Lagged.Guest[]::new));
            if (match.frame % 2 == 0) continue;
            Map<Integer, EntityState> now = new TreeMap<>();
            for (EntityState state : match.game.entities()) now.put(state.id(), state);
            truth.put(++ticks, now);
        }
    }

    /** All that a guest sees is something that the match had around the moment that they see, and nothing is missing. */
    private void same(GameClient guest, int first, String when) {
        int tick = Math.max(first, (int) Math.floor(guest.shownTick()));
        Map<Integer, EntityState> seen = guest.entities(), before = truth.get(tick), after = truth.getOrDefault(tick + 1, before);
        assertNotNull(before, when);
        for (EntityState one : seen.values()) {
            if (one.id() == guest.player()) continue;
            EntityState a = before.get(one.id()), b = after.get(one.id());
            assertTrue(a != null || b != null, when + ": there is no " + one);
            if (a == null) a = b;
            if (b == null) b = a;
            assertEquals(a.type(), one.type(), when);
            // A part that moves says with these when it changes.
            if (one.type().equals(MovingPart.TYPE)) {
                assertTrue(Lagged.apart(a, one) < 0.2f, when + ": " + one + " and not " + a);
                continue;
            }
            assertTrue(one.animation().equals(a.animation()) && one.animationStart() == a.animationStart() || one.animation().equals(b.animation()) && one.animationStart() == b.animationStart(), when + ": " + one + " and not " + a + " or " + b);
            assertEquals(a.health(), one.health(), Math.abs(a.health() - b.health()) + 1e-3f, when);
            assertTrue(Lagged.apart(a, one) < 0.6f, when + ": " + one + " and not " + a);
        }
        for (EntityState one : before.values()) assertTrue(one.id() == guest.player() || !after.containsKey(one.id()) || seen.containsKey(one.id()), when + ": they do not see " + one);
    }

    @Test
    void inTheMiddleOfAPhaseAndOfACall() {
        Set<String> found = new HashSet<>();
        for (int moment = 0; moment < 24; moment++) {
            boolean returns = moment % 2 == 1;
            String when = (returns ? "back " : "joined ") + moment;
            truth.clear();
            ticks = 0;
            Lagged match = new Lagged(arena());
            match.join(HOST);
            if (returns) match.join(GUEST);
            run(match, 180);
            wound(match.game, 100);
            // From just before the phase is known until those that it calls are there.
            run(match, moment * 8);
            EntityState hero = returns ? match.real(match.clients.getLast().player()) : null;
            GameClient guest = returns ? match.back(1, GUEST) : match.join(GUEST);
            DepthsView view = null;
            int seen = 0, first = 0;
            for (int i = 0; i < 240; i++) {
                run(match, 1);
                if (guest.phase() != GameClient.Phase.PLAYING || guest.stats().isEmpty()) continue;
                // Until there is news from before the moment that they should see, they see the first.
                if (first == 0) first = guest.latestTick();
                if (view == null && moment % 6 == 1) view = new DepthsView(assets, arena(), (name, volume, pitch, pan) -> { });
                if (view != null) view.update(guest, 1 / 60f);
                same(guest, first, when + " frame " + i);
                if (seen++ == 0) for (EntityState one : guest.entities().values()) if (DepthsBot.enemy(one)) found.add(one.animation());
                found.addAll(guest.entities().values().stream().map(one -> one.type().startsWith(Warnings.MARK) ? "circle" : one.type()).toList());
            }
            assertTrue(seen > 180, when + " saw " + seen);
            assertEquals(match.game.stats(guest.player()).get("boss"), guest.stats().get("boss"), 0.05f, when);
            if (returns) {
                assertEquals(hero.id(), guest.player(), when);
                assertEquals(0, Lagged.apart(hero, match.real(guest.player())), 0.1f, when);
                assertEquals(2, match.server.players(), when);
            }
        }
        // The test is only worth something if the moments that it chose are those.
        assertTrue(found.contains("circle") && found.stream().anyMatch(one -> one.startsWith("summon")) && found.stream().filter(one -> one.startsWith(Foe.TYPE)).count() >= 2, "" + found);
    }
}
