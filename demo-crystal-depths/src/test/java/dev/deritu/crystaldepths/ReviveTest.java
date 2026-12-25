package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.logic.Hazard;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Raising a companion, and what happens to a hero with nobody at the controls. */
class ReviveTest {
    private static final float STEP = 1 / 30f;
    private Progress saved;
    private CrystalDepthsGame game;
    private final List<GameEvent> events = new ArrayList<>();
    private int sequence;
    private Goal goal;

    /** A room without enemies, with something at 8, 6 that kills at once. */
    private void start(int players) {
        Scene level = Level.blank(1);
        goal = level.create("goal").add(new Goal());
        goal.lives = 5;
        Entity place = level.create("deadly");
        place.transform.position.set(8, 0, 6);
        Hazard hazard = place.add(new Hazard());
        hazard.width = hazard.depth = hazard.height = 2;
        hazard.damage = 1000;
        Progress progress = new Progress();
        progress.coins = 100;
        game = new CrystalDepthsGame(level, progress, p -> saved = p);
        for (int i = 1; i <= players; i++) game.join(i, "Bot " + i);
        rest(0.2f);
    }

    private EntityState being(int id) {
        return game.entities().stream().filter(e -> e.id() == id).findFirst().orElseThrow();
    }

    private float stat(int id, String name) {
        return game.stats(id).getOrDefault(name, 0f);
    }

    private long happened(String name) {
        return events.stream().filter(e -> e.name().equals(name)).count();
    }

    private void tick() {
        game.tick(STEP);
        events.addAll(game.drainEvents());
    }

    private void press(int id, float x, float z, int buttons) {
        game.input(id, new InputCommand(++sequence, x, z, 0, buttons), STEP);
    }

    private void rest(float seconds) {
        for (int i = 0; i < seconds / STEP; i++) tick();
    }

    private void walk(int id, float x, float z) {
        for (int i = 0; i < 400 && being(id).health() > 0; i++) {
            float dx = x - being(id).x(), dz = z - being(id).z(), far = (float) Math.hypot(dx, dz);
            if (far < 0.12f) return;
            float speed = Math.min(1, far / (PlayerMotion.SPEED * STEP));
            press(id, dx / far * speed, dz / far * speed, 0);
            tick();
        }
    }

    private void fall(int id) {
        walk(id, 8, 6);
        // It hurts from time to time, not in each moment.
        for (int i = 0; i < 60 && being(id).health() > 0; i++) tick();
        assertEquals(0, being(id).health());
    }

    private void hold(int id, float seconds) {
        for (int i = 0; i < seconds / STEP; i++) {
            press(id, 0, 0, CrystalDepthsGame.INTERACT);
            tick();
        }
    }

    @Test
    void alone_nothingChanges() {
        start(1);
        fall(1);
        assertEquals(0, stat(1, "hope"));
        assertEquals(75, stat(1, "coins"));
        float seconds = 0;
        for (; stat(1, "respawn") > 0; seconds += STEP) tick();
        assertEquals(3, seconds, 0.1f);
        assertEquals(1, being(1).health());
        assertEquals(75, stat(1, "coins"));
        assertEquals(1, stat(1, "falls"));
        assertEquals(0, happened("raised"));
    }

    @Test
    void aCompanionRaisesInPlaceWithHalfOfTheHealth() {
        start(2);
        walk(2, 5, 6);
        fall(1);
        assertEquals(1, stat(1, "falls"));
        assertEquals(1, stat(1, "hope"));
        assertEquals(1, stat(2, "help"));
        float x = being(1).x();
        hold(2, 1.2f);
        assertTrue(stat(2, "raise1") > 0.4f && stat(2, "raise1") < 0.6f, "" + stat(2, "raise1"));
        assertEquals(stat(2, "raise1"), stat(1, "raise1"), "everybody sees how far it is");
        // Letting go loses it little by little.
        rest(0.5f);
        assertTrue(stat(2, "raise1") < 0.4f);
        hold(2, 2.6f);
        assertEquals(1, happened("raised"));
        assertEquals(2, events.stream().filter(e -> e.name().equals("raised")).findFirst().orElseThrow().amount(), "who did it");
        assertEquals(0.5f, being(1).health(), 0.01f);
        assertEquals(x, being(1).x(), 0.2f);
        assertEquals(100, stat(1, "coins"), "what the fall took comes back");
        assertEquals(0, stat(1, "falls"));
        assertEquals(0, saved.falls);
        assertEquals(0, happened("respawn"));
        // A moment to get away from what killed them, and no more.
        assertTrue(being(1).health() > 0);
        rest(2);
        assertEquals(0, being(1).health());
    }

    @Test
    void itTakesBeingNearAndNotFighting() {
        start(2);
        fall(1);
        walk(2, 3, 6);
        assertEquals(0, stat(2, "help"));
        hold(2, 1);
        assertEquals(0, stat(1, "raise1"));
        walk(2, 5.4f, 6);
        for (int i = 0; i < 60; i++) {
            press(2, 0, 0, CrystalDepthsGame.INTERACT | CrystalDepthsGame.ATTACK);
            tick();
        }
        assertEquals(0, stat(1, "raise1"));
        assertEquals(0, happened("raised"));
    }

    @Test
    void whoWaitsCanGoToTheDoorAndNobodyWaitsForever() {
        start(2);
        fall(1);
        press(1, 0, 0, CrystalDepthsGame.INTERACT);
        press(1, 0, 0, 0);
        rest(2.5f);
        assertEquals(0, being(1).health(), "not before the time that it always took");
        assertEquals(1, stat(1, "hope"));
        rest(1);
        assertEquals(2, stat(1, "hope"));
        assertEquals(0, being(1).health());
        press(1, 0, 0, CrystalDepthsGame.INTERACT);
        rest(0.1f);
        assertEquals(1, being(1).health());
        assertTrue(being(1).x() < 5);
        fall(1);
        rest(11);
        assertEquals(0, being(1).health());
        rest(1.2f);
        assertEquals(1, being(1).health());
        // With everybody on the floor it is as fast as alone.
        fall(1);
        fall(2);
        rest(3.2f);
        assertEquals(1, being(1).health());
        // The first one who is back can raise the other, who may also go to the door.
        assertEquals(0, being(2).health());
        press(2, 0, 0, CrystalDepthsGame.INTERACT);
        rest(0.1f);
        assertEquals(1, being(2).health());
    }

    @Test
    void whoIsAwayIsNeitherHurtNorAHelp() {
        start(2);
        walk(1, 5, 6);
        game.away(1, true);
        fall(2);
        assertEquals(0, stat(2, "hope"), "nobody is there to help");
        rest(3.2f);
        assertEquals(1, being(2).health());
        // Walking into it before leaving is not a way to be safe, but nothing happens while away.
        start(2);
        walk(1, 6.4f, 6);
        press(1, 1, 0, 0);
        for (int i = 0; i < 3; i++) press(1, 1, 0, 0);
        game.away(1, true);
        rest(3);
        assertEquals(1, being(1).health());
        game.away(1, false);
        rest(1.5f);
        assertEquals(1, being(1).health(), "a moment to look around");
        rest(0.6f);
        fall(1);
        // Coming and going gives no more of those moments.
        rest(12.2f);
        assertEquals(1, being(1).health());
        game.away(1, true);
        game.away(1, false);
        fall(1);
    }

    @Test
    void marksAreOfSomethingThatIsThere() {
        start(1);
        assertTrue(game.mark(1, 0, 5, 0, 6));
        assertFalse(game.mark(1, 0, 500, 0, 6));
        assertFalse(game.mark(1, 0, Float.NaN, 0, 6));
        assertFalse(game.mark(1, 1, 5, 0, 6), "a companion is not an enemy");
        assertFalse(game.mark(1, 777, 5, 0, 6));
        assertFalse(game.mark(9, 0, 5, 0, 6));
    }
}
