package dev.deritu.examples.gemrush;

import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.PhysicsWorld;
import java.util.Map;

/**
 * How a character moves. The server and the prediction run this same code with the same commands, so both arrive at the
 * same place. Whatever changes the movement has to be here and travel in {@link #write}.
 */
final class Motion {
    static final int DASH = 1;
    static final int MAX_LOAD = 8;
    static final float DASH_REST = 1.3f;
    private static final float SPEED = 6.4f, DASH_SPEED = 16, DASH_SECONDS = 0.2f, STUN_SECONDS = 0.55f, KNOCK = 14, FRICTION = 6;

    /** It stays on the floor, so it needs no gravity. */
    final Body body = new Body(0.8f, 1.3f);
    int load;
    float yaw;
    /** Seconds left of each thing. */
    float dash, rest, stun;
    /** Speed that someone else gave it. */
    private float pushX, pushZ;

    Motion() {
        body.gravity = false;
        body.manual = true;
    }

    /** Metres per second with that many gems. */
    static float speed(int load) {
        return SPEED / (1 + 0.13f * load);
    }

    /** One command of the player. Returns whether a dash began. */
    boolean step(PhysicsWorld world, InputCommand command, float seconds) {
        rest = Math.max(0, rest - seconds);
        stun = Math.max(0, stun - seconds);
        float x = command.moveX(), z = command.moveZ();
        boolean free = stun == 0 && dash == 0, began = false;
        if (free && x * x + z * z > 0.01f) yaw = (float) Math.atan2(x, z);
        if (free && rest == 0 && command.button(DASH)) {
            dash = DASH_SECONDS;
            rest = DASH_REST;
            began = true;
        }
        if (dash > 0) {
            x = (float) Math.sin(yaw) * DASH_SPEED;
            z = (float) Math.cos(yaw) * DASH_SPEED;
        } else {
            float speed = stun > 0 ? 0 : speed(load);
            x *= speed;
            z *= speed;
        }
        dash = Math.max(0, dash - seconds);
        body.velocity.set(x + pushX, 0, z + pushZ);
        world.move(body, seconds);
        float slower = Math.max(0, 1 - FRICTION * seconds);
        pushX *= slower;
        pushZ *= slower;
        return began;
    }

    /** Thrown towards a direction of any length, and unable to do anything for a moment. */
    void knock(float x, float z) {
        float length = Math.max(1e-4f, (float) Math.hypot(x, z));
        pushX = x / length * KNOCK;
        pushZ = z / length * KNOCK;
        stun = STUN_SECONDS;
        dash = 0;
    }

    void place(float x, float z) {
        body.position.set(x, 0, z);
        pushX = pushZ = dash = rest = stun = 0;
        load = 0;
    }

    /** Only for the player who moves it. The place, the direction and the load are in the entity, which everybody sees. */
    void write(Map<String, Float> stats) {
        stats.put("dash", dash);
        stats.put("rest", rest);
        stats.put("stun", stun);
        stats.put("pushX", pushX);
        stats.put("pushZ", pushZ);
    }

    void read(EntityState state, Map<String, Float> stats) {
        body.position.set(state.x(), state.y(), state.z());
        yaw = state.yaw();
        load = Math.clamp((int) state.health(), 0, MAX_LOAD);
        dash = stats.getOrDefault("dash", 0f);
        rest = stats.getOrDefault("rest", 0f);
        stun = stats.getOrDefault("stun", 0f);
        pushX = stats.getOrDefault("pushX", 0f);
        pushZ = stats.getOrDefault("pushZ", 0f);
    }
}
