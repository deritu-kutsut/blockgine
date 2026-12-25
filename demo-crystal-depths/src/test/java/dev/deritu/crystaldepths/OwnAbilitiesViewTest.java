package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** What is seen and heard of the abilities of a game. */
class OwnAbilitiesViewTest {
    private final List<String> sounds = new ArrayList<>();
    private final Scene level = Level.blank(1);

    private GameAbility ability(GameAbility.Shape shape) {
        GameAbility made = level.create("ability").add(new GameAbility());
        made.name = "One " + level.all(GameAbility.class).size();
        made.shape = shape.name().charAt(0) + shape.name().substring(1).toLowerCase(java.util.Locale.ROOT);
        made.does.add(new GameAbility.Effect());
        return made;
    }

    private DepthsView view() {
        DepthsView view = new DepthsView(DepthsAssets.open(), level, (name, volume, pitch, pan) -> sounds.add(name));
        Map<Integer, EntityState> states = new HashMap<>();
        states.put(1, new EntityState(1, "hero:1.0.0.0.0.0", 0, 0, 0, 0, 0, "idle", 0, 1));
        view.update(states, 1, 0.02f);
        sounds.clear();
        return view;
    }

    private static GameEvent event(String what, int number, float amount) {
        return new GameEvent(what + number, 1, 0, 0, 0, amount);
    }

    /** Whoever leaves the particles and the sound empty has something of each anyway, before, in the act and where it lands. */
    @Test
    void eachShapeIsSeenAndHeard() {
        for (GameAbility.Shape shape : GameAbility.Shape.values()) ability(shape);
        DepthsView view = view();
        for (int i = 0; i < GameAbility.Shape.values().length; i++) {
            String shape = GameAbility.Shape.values()[i].name();
            for (String what : List.of(Look.PREPARES, Look.CASTS, Look.LANDS)) {
                view.particles.update(1e6f);
                sounds.clear();
                view.event(event(what, OwnAbilities.FIRST + i, what.equals(Look.CASTS) ? 0 : 3));
                assertTrue(view.particles.count() > 0, shape + " " + what);
                if (!what.equals(Look.LANDS)) assertEquals(1, sounds.size(), shape + " " + what);
            }
        }
    }

    @Test
    void itSoundsAsItsAuthorSays() {
        ability(GameAbility.Shape.AROUND).sound = "minecraft:entity.wolf.howl";
        ability(GameAbility.Shape.AROUND).sound = "a secret\n!";
        DepthsView view = view();
        view.event(event(Look.CASTS, OwnAbilities.FIRST, 0));
        assertTrue(sounds.toString().contains("entity.wolf.howl"), sounds.toString());
        sounds.clear();
        view.event(event(Look.CASTS, OwnAbilities.FIRST + 1, 0));
        assertEquals(1, sounds.size());
        assertFalse(sounds.toString().contains("secret"), sounds.toString());
    }

    /** Whoever comes to help is there with the smoke of it, and not after a cloud that hides them. */
    @Test
    void aHelperIsSeenFromTheFirstMoment() {
        GameAbility made = ability(GameAbility.Shape.AROUND);
        made.does.getFirst().kind = "Call";
        DepthsView view = view();
        Map<Integer, EntityState> states = new HashMap<>();
        states.put(1, new EntityState(1, "hero:1.0.0.0.0.0", 0, 0, 0, 0, 0, "idle", 0, 1));
        view.update(states, 1, 0.02f);
        int alone = view.draw().batches().size();
        // The torches have theirs.
        view.particles.update(1e6f);
        states.put(9, new EntityState(9, Look.ALLY + "wolf", 1, 0, 1, 0, 0, "idle", 0, 1));
        view.update(states, 1, 0.02f);
        assertTrue(view.draw().batches().size() > alone, "no wolf");
        int smoke = view.particles.count();
        assertTrue(smoke >= 10 && smoke < 24, "" + smoke);
        view.particles.update(1e6f);
        view.update(states, 1, 0.02f);
        assertTrue(view.particles.count() < 6, "only once");
    }

    /** A server that says things that cannot be does not break who hears it, nor fills the air. */
    @Test
    void whatCannotBeIsNotShown() {
        ability(GameAbility.Shape.LINE);
        DepthsView view = view();
        for (String number : List.of("", "x", "-1", "0", "99", "101", "99999999999")) for (String what : List.of(Look.PREPARES, Look.CASTS, Look.LANDS)) view.event(new GameEvent(what + number, 1, 0, 0, 0, 1));
        for (float wrong : new float[] {Float.NaN, Float.POSITIVE_INFINITY}) view.event(event(Look.LANDS, OwnAbilities.FIRST, wrong));
        assertEquals(0, view.particles.count());
        view.event(event(Look.LANDS, OwnAbilities.FIRST, 1e30f));
        assertTrue(view.particles.count() < 200, "" + view.particles.count());
        Map<Integer, EntityState> states = new HashMap<>();
        for (String type : List.of(Look.ZONE, Look.ZONE + "x", Look.ZONE + "7", Look.ZONE + "999999999999", Look.ALLY, Look.ALLY + "../x", Look.ALLY + "dragon")) states.put(states.size() + 5, new EntityState(states.size() + 5, type, 1, 0, 1, 0, 0, "idle", 0, 1));
        view.update(states, 1, 0.02f);
        view.still();
        view.draw();
    }
}
