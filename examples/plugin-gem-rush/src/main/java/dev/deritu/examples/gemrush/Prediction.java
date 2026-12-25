package dev.deritu.examples.gemrush;

import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.physics.PhysicsWorld;
import java.util.Map;

/** Moves the own character at once. The server corrects it with what only the server knows: hits, gems and other people. */
final class Prediction implements GameClient.Predictor {
    private final PhysicsWorld world = Arena.world();
    final Motion motion = new Motion();

    @Override
    public void reset(EntityState state) {
        reset(state, Map.of());
    }

    @Override
    public void reset(EntityState state, Map<String, Float> stats) {
        motion.read(state, stats);
    }

    @Override
    public void apply(InputCommand command, float seconds) {
        motion.step(world, command, seconds);
    }

    @Override
    public EntityState state(EntityState base) {
        return new EntityState(base.id(), base.type(), motion.body.position.x, motion.body.position.y, motion.body.position.z, motion.yaw,
                base.verticalSpeed(), base.animation(), base.animationStart(), base.health());
    }
}
