package dev.deritu.blockgine.logic;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import org.junit.jupiter.api.Test;

class LeanMoverTest {
    /** What moves carries its boxes standing straight, but one that leans goes around the vertical with its entity like one that only turns. */
    @Test
    void aBoxThatLeansTurnsWithWhatCarriesIt() {
        for (boolean lean : new boolean[] {false, true}) {
            Scene scene = new Scene();
            Entity entity = scene.create("bridge");
            Mover mover = entity.add(new Mover());
            mover.turn = 90;
            BoxCollider plank = entity.add(new BoxCollider(8, 1, 1));
            if (lean) plank.lean = true;
            else plank.followTurn = true;
            PhysicsWorld world = new PhysicsWorld();
            MovingPart part = MovingPart.of(scene, world).getFirst();
            Box far = Box.centered(0, 0.2f, 3, 0.5f, 0.5f, 0.5f);
            assertTrue(world.free(far));
            part.copy(new EntityState(part.id, MovingPart.TYPE, 0, 0, 0, (float) Math.PI / 2, 0, "solid", 0, 1));
            assertFalse(world.free(far), "lean " + lean);
        }
    }
}
