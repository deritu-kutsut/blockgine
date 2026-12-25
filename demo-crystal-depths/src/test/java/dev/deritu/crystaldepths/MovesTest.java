package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The attacks of the bosses. */
class MovesTest {
    private static final float STEP = 1 / 30f;

    /** A boss so many metres from the player, who is at the start. {@code still}: it does not walk. */
    private static CrystalDepthsGame arena(String mob, String moves, float health, float away, boolean still) {
        Scene level = Level.blank(1);
        Entity entity = level.create(mob);
        entity.transform.position.set(2.5f + away, 0, 6);
        MobFoes.fill(entity, mob);
        Foe foe = entity.get(Foe.class);
        foe.moves = moves;
        foe.boss = true;
        foe.health = health;
        if (still) foe.speed = 0;
        CrystalDepthsGame game = new CrystalDepthsGame(level, new Progress(), p -> { });
        game.join(1, "Ana");
        return game;
    }

    private static EntityState boss(CrystalDepthsGame game) {
        return game.entities().stream().filter(e -> e.type().startsWith(Foe.TYPE)).findFirst().orElseThrow();
    }

    @Test
    void whatIsNotAMoveIsLeftOut() {
        assertEquals(List.of(Move.SLAM, Move.BEAM), Move.list(" slam,, BEAM ,nothing,slam"));
        assertNull(Move.of("idle"));
        assertEquals(8, Move.values().length - java.util.Arrays.stream(Move.values()).filter(move -> Move.list(move.animation).isEmpty()).count(), "the rest are for the enemies of a game");
    }

    @Test
    void everyMoveIsSeenBeforeItHurts() {
        for (Move move : Move.values()) {
            if (move == Move.DARKNESS || Move.list(move.animation).isEmpty()) continue;
            CrystalDepthsGame game = arena("piglin_brute", move.animation, 9000, move.near + 2.5f, true);
            float warned = -1, clock = 0;
            boolean hurt = false;
            for (int tick = 0; tick < 30 * 20 && !hurt; tick++) {
                game.tick(STEP);
                clock += STEP;
                if (warned < 0 && boss(game).animation().equals(move.animation)) warned = clock;
                for (GameEvent e : game.drainEvents()) {
                    if (!e.name().equals("hurt") || boss(game).animation().equals("attack")) continue;
                    assertTrue(warned > 0 && clock - warned > move.warning * 0.95f, move + " after " + (clock - warned));
                    hurt = true;
                }
            }
            assertTrue(hurt, move + " never hit somebody who stands still");
        }
    }

    @Test
    void theDarknessGoesAway() {
        CrystalDepthsGame game = arena("warden", "darkness", 9000, 6, false);
        boolean dark = false;
        for (int tick = 0; tick < 30 * 10 && !dark; tick++) {
            game.tick(STEP);
            dark = game.stats(1).get("dark") > 0;
        }
        assertTrue(dark);
        for (int tick = 0; tick <= 30 * Move.DARK_SECONDS; tick++) game.tick(STEP);
        assertTrue(game.stats(1).get("dark") < Move.DARK_SECONDS);
    }

    @Test
    void theBossesUseAllThatTheyHave() {
        for (Theme theme : Theme.values()) {
            CrystalDepthsGame game = arena(theme.boss.mob(), theme.boss.moves(), 9000, 6, false);
            Set<Move> seen = EnumSet.noneOf(Move.class);
            for (int tick = 0; tick < 30 * 90; tick++) {
                game.tick(STEP);
                // Around it, near and far.
                game.input(1, new dev.deritu.blockgine.net.InputCommand(tick, tick / 150 % 2 == 0 ? 0.6f : -0.6f, (float) Math.sin(tick / 40f), 0, 0), STEP);
                Move move = Move.of(boss(game).animation());
                if (move != null) seen.add(move);
            }
            assertEquals(EnumSet.copyOf(Move.list(theme.boss.moves())), seen, theme.boss.mob());
        }
    }
}
