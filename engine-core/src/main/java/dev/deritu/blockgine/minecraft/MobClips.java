package dev.deritu.blockgine.minecraft;

import dev.deritu.blockgine.animation.AnimationClip;
import dev.deritu.blockgine.animation.AnimationClip.Target;
import dev.deritu.blockgine.minecraft.MobRig.Joint;
import dev.deritu.blockgine.minecraft.Mobs.Body;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * How the mobs move. Minecraft has it in its code, so it is made again here with the same feel. Every mob has the same clips: idle, sleep and run repeat;
 * spawn, attack, shoot, slam, hit, death and jump play once, and climb and swim repeat. The blow of attack, shoot and slam is exactly at the middle.
 *
 * <p>X below 0 raises an arm or a leg to the front, over 0 lowers the head or leans the whole body forward.
 */
final class MobClips {
    static final List<String> NAMES = List.of("idle", "sleep", "spawn", "run", "attack", "shoot", "slam", "hit", "death", "jump", "climb", "swim");

    private static final int X = 0, Y = 1, Z = 2, TURN_X = 3, TURN_Y = 4, TURN_Z = 5, SCALE_X = 6, SCALE_Y = 7, SCALE_Z = 8, RATE = 24;
    private static final float PI = (float) Math.PI, TAU = PI * 2;

    /** Seconds of a jump, and the share of them until the feet leave the floor, which is what the match gives. */
    private static final float JUMP = 0.9f, OFF = 0.35f / JUMP;

    /** Puts the joints for a share of the clip, from 0 to 1. */
    private interface Motion {
        void pose(float share);
    }

    private final MobRig rig;
    private final Body body;
    private final String kind;
    private final float tall;
    /** How high it flies, in pixels. */
    private final float hover;

    private MobClips(MobRig rig, float tall) {
        this.rig = rig;
        this.body = rig.mob.body();
        this.kind = rig.mob.kind();
        this.tall = tall;
        this.hover = switch (body) {
            case FLYER -> kind.equals("phantom") ? 0 : 14;
            case SWIMMER -> 6;
            case DRAGON -> 24;
            // Minecraft has the bullet around its middle and not over the floor.
            default -> kind.equals("blaze") ? 5 : rig.mob.name().equals("shulker_bullet") ? -20 : 0;
        };
    }

    /** The pose of a mob that does nothing. Many shapes are not finished until Minecraft moves them. */
    static void rest(MobRig rig) {
        rig.reset();
        new MobClips(rig, 0).still(0);
    }

    static void add(MobRig rig) {
        new MobClips(rig, -rig.low.y).add();
    }

    private void add() {
        loop("idle", 3, 2.4f, u -> {
            float wave = sin(u);
            swing("head", TURN_Y, 0.12f * wave);
            swing("head_parts", TURN_X, 0.05f * wave);
            sway(u, 1);
            if (body == Body.CUBE) squash(1 + 0.03f * wave);
            if (body == Body.SHULKER) lid(0.12f + 0.12f * wave);
            if (rig.mob.width() > 1.2f && body == Body.QUADRUPED) swing("head", TURN_X, 0.05f * cos(u));
        });
        loop("sleep", 3, 3, this::asleep);
        once("spawn", 1.1f, this::spawn);
        loop("run", body == Body.CUBE || hops() ? 0.72f : body == Body.GOLEM || body == Body.WARDEN || rig.mob.width() > 1.8f ? 1 : 0.64f, 0.32f, this::run);
        once("attack", 0.7f, this::attack);
        once("shoot", 0.9f, this::shoot);
        once("slam", 1.2f, this::slam);
        once("hit", 0.4f, this::hit);
        once("death", 1, this::death);
        once("jump", JUMP, this::jump);
        loop("climb", body == Body.SPIDER ? 0.5f : 0.8f, 0.4f, this::climb);
        loop("swim", 0.9f, 0.45f, this::swim);
    }

    private void loop(String name, float seconds, float beat, Motion motion) {
        clip(name, seconds, beat, motion);
    }

    private void once(String name, float seconds, Motion motion) {
        clip(name, seconds, 1.2f, motion);
    }

    /** {@code beat} is about how long the wings, the tail and the like take; they always end where they began. */
    private void clip(String name, float seconds, float beat, Motion motion) {
        int count = Math.round(seconds * RATE) + 1, joints = rig.joints.size();
        float beats = Math.max(1, Math.round(seconds / beat));
        float[] times = new float[count];
        float[][] poses = new float[count][joints * 9];
        for (int i = 0; i < count; i++) {
            float share = i / (count - 1f);
            times[i] = seconds * share;
            rig.reset();
            still(share * beats);
            motion.pose(share);
            for (int j = 0; j < joints; j++) System.arraycopy(rig.joints.get(j).now, 0, poses[i], j * 9, 9);
        }
        rig.reset();
        still(0);
        List<AnimationClip.Channel> channels = new ArrayList<>();
        for (int j = 1; j < joints; j++) {
            Joint joint = rig.joints.get(j);
            for (int part = 0; part < 3; part++) {
                int width = part == 1 ? 4 : 3;
                boolean moves = false;
                for (float[] pose : poses) for (int k = 0; k < 3; k++) moves |= Math.abs(pose[j * 9 + part * 3 + k] - joint.now[part * 3 + k]) > 1e-4f;
                if (!moves) continue;
                float[] values = new float[count * width];
                for (int i = 0; i < count; i++) {
                    float[] pose = Arrays.copyOfRange(poses[i], j * 9, j * 9 + 9);
                    if (part == 1) {
                        Quaternionf q = joint.turn(pose);
                        values[i * 4] = q.x;
                        values[i * 4 + 1] = q.y;
                        values[i * 4 + 2] = q.z;
                        values[i * 4 + 3] = q.w;
                    } else {
                        Vector3f v = part == 0 ? joint.place(pose) : new Vector3f(pose[6], pose[7], pose[8]);
                        for (int k = 0; k < 3; k++) values[i * 3 + k] = v.get(k);
                    }
                }
                channels.add(new AnimationClip.Channel(joint.name, part == 0 ? Target.TRANSLATION : part == 1 ? Target.ROTATION : Target.SCALE, times, values, false));
            }
        }
        rig.model.clips.add(new AnimationClip(name, channels));
    }

    private static float sin(float turns) {
        return (float) Math.sin(turns * TAU);
    }

    private static float cos(float turns) {
        return (float) Math.cos(turns * TAU);
    }

    /** Goes through pairs of a share of the clip and a value, slowing down in each one. */
    private static float keys(float u, float... keys) {
        int next = 0;
        while (next < keys.length && keys[next] <= u) next += 2;
        if (next == 0) return keys[1];
        if (next == keys.length) return keys[next - 1];
        float t = (u - keys[next - 2]) / (keys[next] - keys[next - 2]);
        t = t * t * (3 - 2 * t);
        return keys[next - 1] + (keys[next + 1] - keys[next - 1]) * t;
    }

    /** Goes back, comes with force at the middle and returns. */
    private static float blow(float u, float back, float front) {
        return keys(u, 0, 0, 0.36f, back, 0.5f, front, 0.62f, front * 0.9f, 1, 0);
    }

    private void set(String joint, int what, float value) {
        Joint at = rig.get(joint);
        if (at != null) at.now[what] = value;
    }

    private void swing(String joint, int what, float by) {
        Joint at = rig.get(joint);
        if (at != null) at.now[what] += by;
    }

    /** The same to the right and to the left, which are mirrored. */
    private void both(String joint, int what, float by) {
        boolean mirrored = what == X || what == TURN_Y || what == TURN_Z;
        swing("right_" + joint, what, by);
        swing("left_" + joint, what, mirrored ? -by : by);
    }

    private boolean upright() {
        return switch (body) {
            case HUMANOID, ZOMBIE, CASTER, VILLAGER, GOLEM, WARDEN -> true;
            default -> false;
        };
    }

    private boolean hops() {
        return kind.equals("rabbit") || kind.equals("frog");
    }

    /** What never stops, and the poses that Minecraft gives to the shapes when it draws them. {@code beat} counts wing beats, or breaths. */
    private void still(float beat) {
        rig.all.now[Y] -= hover;
        float wave = cos(beat);
        switch (kind) {
            case "allay" -> {
                both("arm", TURN_Z, 0.436f);
                both("wing", TURN_X, 0.436f);
                both("wing", TURN_Y, -PI / 4 + wave * 0.47f);
            }
            case "vex" -> {
                set("body", TURN_X, PI / 20);
                both("arm", TURN_Z, PI / 5);
                both("wing", TURN_X, 0.471f);
                both("wing", TURN_Y, -1.1f - wave * 0.28f);
                both("wing", TURN_Z, 0.471f);
            }
            case "bee" -> {
                set("right_wing", TURN_Y, 0);
                set("left_wing", TURN_Y, 0);
                both("wing", TURN_Z, sin(beat * 4) * 0.47f);
                for (String legs : List.of("front_legs", "middle_legs", "back_legs")) set(legs, TURN_X, PI / 4);
            }
            case "bat" -> {
                both("wing", TURN_Y, 0.2f + wave * 0.8f);
                both("wing_tip", TURN_Y, 0.3f + sin(beat) * 0.7f);
            }
            case "phantom" -> {
                both("wing_base", TURN_Z, wave * 0.28f);
                both("wing_tip", TURN_Z, wave * 0.28f);
                set("tail_base", TURN_X, -0.09f - 0.09f * sin(beat));
                set("tail_tip", TURN_X, -0.09f - 0.09f * sin(beat));
            }
            case "ghast", "happy_ghast" -> {
                for (int i = 0; i < 9; i++) set("tentacle" + i, TURN_X, 0.4f + 0.2f * sin(beat + i / TAU));
            }
            case "squid", "glow_squid" -> {
                for (int i = 0; i < 8; i++) set("tentacle" + i, TURN_X, 0.35f + 0.3f * wave);
            }
            case "guardian", "elder_guardian" -> {
                for (int i = 0; i < 12; i++) {
                    Joint spike = rig.get("spike" + i);
                    if (spike == null) continue;
                    float out = 0.45f + 0.02f * sin(beat + i / TAU);
                    spike.now[X] *= out;
                    spike.now[Y] = 16 + (spike.rest[Y] - 16) * out;
                    spike.now[Z] *= out;
                }
                for (int i = 0; i < 3; i++) set("tail" + i, TURN_Y, sin(beat) * 0.157f * (i + 1));
            }
            case "blaze" -> {
                for (int i = 0; i < 12; i++) {
                    float ring = i / 4, turn = (i % 4) / 4f + (ring == 1 ? 0.125f : ring == 2 ? 0.075f : 0) + (ring == 1 ? 0.25f : -0.25f) * beat, far = 9 - 2 * ring;
                    set("part" + i, X, cos(turn) * far);
                    set("part" + i, Z, sin(turn) * far);
                    set("part" + i, Y, (ring == 0 ? -2 : ring == 1 ? 2 : 11) + cos(beat + i / 6f));
                }
            }
            case "breeze" -> {
                swing("rods", TURN_Y, beat * TAU / 3);
                swing("head", Y, wave * 0.6f);
                for (int i = 0; i < 3; i++) {
                    String part = List.of("wind_bottom", "wind_mid", "wind_top").get(i);
                    swing(part, X, cos(beat + i * 0.2f) * i * 0.6f);
                    swing(part, Z, sin(beat + i * 0.2f) * i * 0.6f);
                }
            }
            case "wither" -> {
                float lean = (0.065f + 0.05f * wave) * PI;
                set("ribcage", TURN_X, lean);
                set("tail", Y, 6.9f + (float) Math.cos(lean) * 10);
                set("tail", Z, -0.5f + (float) Math.sin(lean) * 10);
                set("tail", TURN_X, (0.265f + 0.1f * wave) * PI);
            }
            case "cod", "salmon", "tropical_fish", "pufferfish", "tadpole", "zombie_nautilus", "nautilus" -> {
                swing("tail_fin", TURN_Y, sin(beat) * 0.45f);
                swing("body_back", TURN_Y, sin(beat) * 0.3f);
                swing("tail", TURN_Y, sin(beat) * 0.4f);
                both("fin", TURN_Z, 0.2f * wave);
                both("blue_fin", TURN_Z, -0.2f + 0.4f * wave);
                swing("upper_mouth", TURN_X, -0.1f - 0.1f * wave);
                swing("lower_mouth", TURN_X, 0.1f + 0.1f * wave);
            }
            case "dolphin" -> {
                set("tail", TURN_X, -0.15f * wave);
                set("tail_fin", TURN_X, -0.25f * wave);
            }
            case "silverfish" -> {
                for (int i = 0; i < 7; i++) {
                    set("segment" + i, TURN_Y, cos(beat + i * 0.075f) * 0.157f * (1 + Math.abs(i - 2)));
                    set("segment" + i, X, sin(beat + i * 0.075f) * 0.63f * Math.abs(i - 2));
                }
                int[] below = {2, 4, 1};
                for (int i = 0; i < 3; i++) {
                    Joint segment = rig.get("segment" + below[i]);
                    if (segment == null) continue;
                    set("layer" + i, TURN_Y, segment.now[TURN_Y]);
                    set("layer" + i, X, segment.now[X]);
                }
            }
            case "endermite" -> {
                for (int i = 0; i < 4; i++) {
                    set("segment" + i, TURN_Y, cos(beat + i * 0.075f) * 0.031f * (1 + Math.abs(i - 2)));
                    set("segment" + i, X, sin(beat + i * 0.075f) * 0.31f * Math.abs(i - 2));
                }
            }
            case "ender_dragon" -> dragon(beat, 0, 0.1f + 0.1f * sin(beat));
            case "shulker" -> lid(0);
            case "enderman" -> both("arm", TURN_Z, 0.05f);
            case "axolotl" -> {
                both("hind_leg", TURN_X, 1.1f);
                both("hind_leg", TURN_Y, -1);
                both("front_leg", TURN_X, 0.8f);
                both("front_leg", TURN_Y, -2.3f);
                both("front_leg", TURN_Z, 0.5f);
            }
            case "ravager" -> set("mouth", TURN_X, 0.03f);
            default -> {
                swing("tail", TURN_Y, body == Body.QUADRUPED ? sin(beat) * 0.12f : 0);
                swing("real_tail", TURN_Y, sin(beat) * 0.15f);
            }
        }
        if (body == Body.ZOMBIE) {
            both("arm", TURN_X, -PI / 2.25f);
            both("arm", TURN_Y, -0.1f);
        }
    }

    /** The neck and the tail of the dragon are links that Minecraft puts one after another. */
    private void dragon(float beat, float strike, float jaw) {
        float bounce = sin(beat - 0.16f) + 1;
        bounce = (bounce * bounce + bounce * 2) * 0.05f;
        rig.all.now[Y] = -hover - bounce * 16;
        float y = 20, z = -12;
        for (int i = 0; i < 5; i++) {
            float turn = cos(beat + i * 0.45f / TAU) * 0.15f + strike * (i < 2 ? -0.5f : 0.55f);
            set("neck" + i, TURN_X, turn);
            set("neck" + i, Y, y);
            set("neck" + i, Z, z);
            y += (float) Math.sin(turn) * 10;
            z -= (float) Math.cos(turn) * 10;
        }
        set("head", Y, y);
        set("head", Z, z);
        set("head", TURN_X, strike * 0.3f);
        set("jaw", TURN_X, jaw);
        float flap = sin(beat) + 0.125f;
        both("wing", TURN_X, 0.125f - cos(beat) * 0.2f);
        both("wing", TURN_Y, 0.25f);
        both("wing", TURN_Z, flap * 0.8f);
        both("wing_tip", TURN_Z, -(sin(beat + 0.32f) + 0.5f) * 0.75f);
        y = 10;
        z = 60;
        float turn = 0;
        for (int i = 0; i < 12; i++) {
            turn += sin(beat + i * 0.45f / TAU) * 0.05f;
            set("tail" + i, TURN_Y, PI);
            set("tail" + i, TURN_X, turn);
            set("tail" + i, Y, y);
            set("tail" + i, Z, z);
            y += (float) Math.sin(turn) * 10;
            z += (float) Math.cos(turn) * 10;
        }
    }

    /** From 0, closed, to 1. */
    private void lid(float open) {
        float turn = (0.5f + open) * PI, q = (float) Math.sin(turn) - 1;
        set("lid", Y, 16 + (float) Math.sin(turn) * 8);
        set("lid", TURN_Y, open > 0.3f ? q * q * q * q * PI * 0.125f : 0);
    }

    /** The arms of who stands move a little, as if it breathed. */
    private void sway(float u, float share) {
        both("arm", TURN_Z, (0.05f + 0.05f * cos(u)) * share);
        swing("right_arm", TURN_X, 0.05f * sin(u) * share);
        swing("left_arm", TURN_X, -0.05f * sin(u) * share);
        if (body == Body.WARDEN) swing("body", TURN_Z, 0.03f * sin(u) * share);
        if (hover > 0) rig.all.now[Y] += 1.2f * sin(u) * share;
    }

    private void squash(float tallness) {
        rig.all.now[SCALE_Y] = tallness;
        rig.all.now[SCALE_X] = rig.all.now[SCALE_Z] = 1 / (float) Math.sqrt(tallness);
    }

    private void run(float u) {
        if (hops() || body == Body.CUBE) {
            float up = u < 0.7f ? (float) Math.sin(u / 0.7f * PI) : 0;
            rig.all.now[Y] -= up * tall * (hops() ? 0.35f : 0.5f);
            if (body == Body.CUBE) {
                squash(keys(u, 0, 0.8f, 0.12f, 1.15f, 0.35f, 1, 0.6f, 1.1f, 0.75f, 0.75f, 0.9f, 0.95f, 1, 0.8f));
                for (int i = 0; i < 8; i++) swing("cube" + i, Y, -(4 - i) * up * 1.4f);
                return;
            }
            rig.all.now[TURN_X] = keys(u, 0, 0, 0.15f, -0.25f, 0.6f, 0.25f, 0.8f, 0, 1, 0);
            float push = keys(u, 0, 0, 0.2f, 0.8f, 0.6f, -0.3f, 0.8f, 0, 1, 0);
            for (String legs : List.of("hind_leg", "leg")) both(legs, TURN_X, push);
            for (String legs : List.of("front_leg", "arm")) both(legs, TURN_X, -push);
            return;
        }
        float step = cos(u), wide = switch (body) {
            case GOLEM, WARDEN -> 0.6f;
            case VILLAGER, CASTER -> 0.55f;
            default -> kind.equals("enderman") ? 0.4f : kind.equals("ravager") ? 0.45f : 0.8f;
        };
        switch (body) {
            case QUADRUPED -> {
                if (kind.equals("turtle") || kind.equals("axolotl")) {
                    // They row.
                    swing("right_front_leg", TURN_Y, step * 0.6f);
                    swing("left_front_leg", TURN_Y, step * 0.6f);
                    swing("right_hind_leg", TURN_Y, -step * 0.4f);
                    swing("left_hind_leg", TURN_Y, -step * 0.4f);
                    swing("body", TURN_Y, kind.equals("axolotl") ? 0.1f * sin(u) : 0);
                    return;
                }
                swing("right_hind_leg", TURN_X, step * wide);
                swing("left_hind_leg", TURN_X, -step * wide);
                swing("right_front_leg", TURN_X, -step * wide);
                swing("left_front_leg", TURN_X, step * wide);
                swing("right_mid_leg", TURN_X, step * wide);
                swing("left_mid_leg", TURN_X, -step * wide);
                for (String head : List.of("head", "head_parts", "neck")) swing(head, TURN_X, 0.06f * cos(u * 2));
                both("ear", TURN_Z, kind.endsWith("oglin") ? -0.3f * sin(u) : 0);
                swing("tail", TURN_X, kind.contains("horse") || kind.equals("donkey") || kind.equals("mule") ? 0.6f : 0);
            }
            case SPIDER -> {
                String[] legs = {"hind_leg", "middle_hind_leg", "middle_front_leg", "front_leg"};
                float[] late = {0, 0.5f, 0.25f, 0.75f};
                for (int i = 0; i < 4; i++) {
                    // Minecraft writes the side of the middle ones in both ways.
                    for (int side = -1; side <= 1; side += 2) {
                        String name = side < 0 ? "right_" : "left_";
                        String leg = rig.get(name + legs[i]) != null ? name + legs[i] : name + legs[i].replace("middle_hind", "hind_middle").replace("middle_front", "front_middle");
                        swing(leg, TURN_Y, -cos(u * 2 + late[i]) * 0.4f * -side);
                        swing(leg, TURN_Z, Math.abs(sin(u + late[i])) * 0.4f * -side);
                    }
                }
            }
            case HUMANOID, ZOMBIE, CASTER, VILLAGER, BIPED, GOLEM, WARDEN -> {
                swing("right_leg", TURN_X, step * wide);
                swing("left_leg", TURN_X, -step * wide);
                float arms = body == Body.ZOMBIE ? 0.08f : wide * 0.8f;
                swing("right_arm", TURN_X, -step * arms);
                swing("left_arm", TURN_X, step * arms);
                rig.all.now[Y] -= Math.abs(sin(u)) * 0.6f;
                if (body == Body.GOLEM || body == Body.WARDEN) rig.all.now[TURN_Z] = 0.06f * sin(u);
                if (body == Body.BIPED) swing("body", TURN_Z, kind.equals("strider") ? 0.1f * sin(u) : 0);
                if (kind.equals("parrot")) both("wing", TURN_Z, 0.5f + 0.5f * sin(u * 2));
            }
            case SHULKER -> {
                lid(0.35f);
                rig.all.now[Y] -= Math.abs(sin(u)) * 2;
            }
            case CRAWLER -> {
                for (int i = 0; i < 7; i++) swing("segment" + i, X, 0.8f * sin(u - i * 0.12f));
            }
            default -> {
                rig.all.now[TURN_X] = body == Body.DRAGON || kind.equals("snow_golem") ? 0 : 0.2f;
                rig.all.now[Y] -= 0.8f * sin(u);
            }
        }
    }

    /** Who stands sleeps under the floor, with the top of the head out, and the golem as a statue with its head down. The animals lie down. */
    private void asleep(float u) {
        if (body == Body.GOLEM) {
            bow(1);
        } else if (upright() || body == Body.FLOATER) {
            rig.all.now[Y] = buried() + 0.25f * sin(u);
        } else if (body == Body.QUADRUPED || body == Body.BIPED) {
            float leg = 0;
            for (String name : List.of("right_hind_leg", "right_leg")) if (rig.get(name) != null) leg = Math.max(leg, -rig.get(name).world().m31());
            swing("head", TURN_X, 0.25f + 0.03f * sin(u));
            swing("head_parts", TURN_X, 0.4f + 0.03f * sin(u));
            // The legs of a ravager go up to its back.
            if (leg > tall * 0.65f) return;
            rig.all.now[Y] += Math.max(0, leg - 2.5f);
            for (String legs : List.of("front_leg", "mid_leg")) both(legs, TURN_X, -PI / 2);
            for (String legs : List.of("hind_leg", "leg")) both(legs, TURN_X, body == Body.BIPED ? -PI / 2 : PI / 2);
        } else {
            rig.all.now[Y] = 0;
            if (body != Body.SHULKER && body != Body.DRAGON) squash(0.94f + 0.02f * sin(u));
        }
    }

    private float buried() {
        return tall * 0.86f;
    }

    private void bow(float much) {
        swing("head", TURN_X, 0.55f * much);
        swing("head", Z, -1.5f * much);
        both("arm", TURN_X, -0.25f * much);
        both("arm", TURN_Z, -0.04f * much);
        rig.all.now[TURN_X] = 0.12f * much;
    }

    private void spawn(float u) {
        if (body == Body.GOLEM) {
            float left = keys(u, 0, 1, 0.75f, 0, 1, 0);
            bow(left);
            rig.all.now[TURN_Z] = 0.02f * sin(u * 9) * left;
            both("arm", TURN_X, keys(u, 0, 0, 0.7f, -0.5f, 1, 0));
            return;
        }
        float under = keys(u, 0, 1, 0.8f, 0, 1, 0), end = rig.all.now[Y];
        rig.all.now[Y] = end + (buried() - end) * under;
        rig.all.now[TURN_Y] = 0.12f * sin(u * 4) * under;
        // It digs its way out with the hands.
        if (upright()) {
            float dig = (float) Math.sin(Math.min(1, u / 0.9f) * PI);
            swing("right_arm", TURN_X, (-1.5f + 0.5f * sin(u * 4)) * dig);
            swing("left_arm", TURN_X, (-1.5f - 0.5f * sin(u * 4)) * dig);
        }
        swing("head", TURN_X, -0.3f * (float) Math.sin(u * PI));
    }

    private void attack(float u) {
        switch (body) {
            case HUMANOID -> {
                swing("right_arm", TURN_X, keys(u, 0, 0, 0.36f, -2.7f, 0.5f, -0.6f, 0.64f, -0.5f, 1, 0));
                swing("right_arm", TURN_Y, blow(u, 0.2f, -0.35f));
                swing("left_arm", TURN_X, blow(u, -0.5f, 0.5f));
                rig.all.now[TURN_Y] = blow(u, -0.25f, 0.3f);
                step(u);
            }
            case ZOMBIE -> {
                both("arm", TURN_X, blow(u, -1.1f, 0.65f));
                step(u);
            }
            case CASTER -> cast(u);
            case GOLEM, WARDEN -> {
                both("arm", TURN_X, keys(u, 0, 0, 0.36f, -2.2f, 0.5f, -0.7f, 0.64f, -0.6f, 1, 0));
                rig.all.now[TURN_X] = blow(u, -0.1f, 0.18f);
                rig.all.now[Z] = blow(u, 0, -3);
            }
            case SHULKER -> lid(keys(u, 0, 0, 0.4f, 1, 0.7f, 1, 1, 0));
            case CUBE -> {
                squash(keys(u, 0, 1, 0.3f, 0.7f, 0.42f, 1.2f, 0.55f, 0.85f, 1, 1));
                rig.all.now[Y] -= tall * 0.4f * keys(u, 0, 0, 0.3f, 0, 0.42f, 1, 0.55f, 0, 1, 0);
                rig.all.now[Z] = blow(u, 2, -8);
            }
            case SPIDER -> {
                rig.all.now[TURN_X] = blow(u, -0.4f, 0.08f);
                rig.all.now[Y] -= Math.max(0, blow(u, 5, 0));
                rig.all.now[Z] = blow(u, 4, -9);
                both("front_leg", TURN_Z, blow(u, 0.7f, -0.15f));
                both("front_leg", TURN_Y, blow(u, -0.5f, -0.3f));
            }
            case DRAGON -> dragon(u, blow(u, -0.5f, 0.8f), keys(u, 0, 0.1f, 0.36f, 0.8f, 0.5f, 0, 1, 0.1f));
            default -> {
                float far = Math.clamp(rig.mob.width() * 7, 4, 14) / rig.mob.scale();
                rig.all.now[Z] = blow(u, far * 0.4f, -far);
                rig.all.now[TURN_X] = blow(u, -0.12f, 0.12f);
                for (String head : List.of("head", "head_parts", "center_head")) swing(head, TURN_X, blow(u, -0.45f, 0.4f));
                swing("neck", TURN_X, blow(u, -0.2f, 0.15f));
                set("mouth", TURN_X, keys(u, 0, 0.03f, 0.38f, 0.9f, 0.5f, 0.05f, 1, 0.03f));
                both("front_leg", TURN_X, blow(u, -0.3f, 0.45f));
                both("hind_leg", TURN_X, blow(u, 0.1f, 0.4f));
                both("arm", TURN_X, kind.equals("vex") ? keys(u, 0, 0, 0.36f, -2.7f, 0.5f, -0.6f, 1, 0) : blow(u, -0.8f, -1.4f));
                if (kind.equals("creeper")) rig.all.now[SCALE_X] = rig.all.now[SCALE_Z] = 1 + 0.15f * keys(u, 0, 0, 0.5f, 1, 1, 0);
            }
        }
    }

    /** One foot ahead, with the weight on it. */
    private void step(float u) {
        rig.all.now[TURN_X] = blow(u, -0.08f, 0.12f);
        rig.all.now[Z] = blow(u, 1, -3.5f);
        swing("left_leg", TURN_X, blow(u, 0.1f, -0.45f));
        swing("right_leg", TURN_X, blow(u, -0.1f, 0.35f));
        swing("head", TURN_X, blow(u, -0.1f, 0.05f));
    }

    /** The arms go up to the sides, as the evokers do, and send it to the front. */
    private void cast(float u) {
        float up = keys(u, 0, 0, 0.2f, 1, 0.4f, 1, 0.5f, 0, 1, 0), ahead = keys(u, 0, 0, 0.4f, 0, 0.5f, 1, 0.68f, 1, 1, 0);
        both("arm", TURN_Z, 2.36f * up);
        both("arm", TURN_X, -1.55f * ahead);
        both("arm", TURN_Y, -0.12f * ahead);
        swing("right_arm", TURN_X, 0.25f * cos(u * 5) * up);
        swing("left_arm", TURN_X, 0.25f * cos(u * 5 + 0.5f) * up);
        rig.all.now[TURN_X] = blow(u, -0.08f, 0.1f);
        swing("head", TURN_X, blow(u, -0.15f, 0));
    }

    private void shoot(float u) {
        switch (body) {
            case CASTER -> cast(u);
            case HUMANOID -> {
                // With the bow in the right hand, and the left one draws.
                float aim = keys(u, 0, 0, 0.2f, 1, 0.7f, 1, 1, 0), kick = keys(u, 0, 0, 0.48f, 0, 0.56f, 1, 0.8f, 0, 1, 0);
                swing("right_arm", TURN_X, -PI / 2 * aim - 0.12f * kick);
                swing("right_arm", TURN_Y, -0.1f * aim);
                swing("left_arm", TURN_X, -PI / 2 * aim);
                swing("left_arm", TURN_Y, (0.5f - 0.7f * kick) * aim);
                rig.all.now[TURN_X] = -0.05f * kick;
            }
            case ZOMBIE, GOLEM, WARDEN, CUBE, SHULKER -> attack(u);
            case DRAGON -> dragon(u, blow(u, -0.35f, 0.25f), keys(u, 0, 0.1f, 0.4f, 0, 0.5f, 0.9f, 0.7f, 0.9f, 1, 0.1f));
            default -> {
                for (String head : List.of("head", "head_parts", "center_head", "left_head", "right_head")) swing(head, TURN_X, blow(u, -0.45f, 0.12f));
                both("arm", TURN_X, blow(u, -0.4f, -1.4f));
                swing("mouth", TURN_X, keys(u, 0, 0, 0.42f, 0, 0.5f, 0.7f, 0.7f, 0.6f, 1, 0));
                rig.all.now[Z] = keys(u, 0, 0, 0.36f, 1, 0.5f, -1.5f, 0.6f, 1.5f, 1, 0);
            }
        }
    }

    private void slam(float u) {
        if (body == Body.GOLEM || body == Body.WARDEN) {
            both("arm", TURN_X, keys(u, 0, 0, 0.3f, -2.9f, 0.43f, -3, 0.5f, -0.75f, 0.7f, -0.7f, 1, 0));
            rig.all.now[TURN_X] = keys(u, 0, 0, 0.35f, -0.16f, 0.43f, -0.16f, 0.5f, 0.3f, 0.7f, 0.28f, 1, 0);
            swing("head", TURN_X, keys(u, 0, 0, 0.35f, -0.2f, 0.5f, 0.2f, 0.7f, 0.2f, 1, 0));
            return;
        }
        // A jump that ends with all its weight.
        float up = keys(u, 0, 0, 0.15f, 0, 0.36f, 1, 0.5f, 0, 1, 0);
        rig.all.now[Y] -= up * Math.min(tall * 0.45f, 16);
        squash(keys(u, 0, 1, 0.13f, 0.88f, 0.25f, 1.05f, 0.47f, 1, 0.54f, 0.86f, 0.75f, 1, 1, 1));
        float arms = keys(u, 0, 0, 0.36f, -2.8f, 0.5f, -0.6f, 0.7f, -0.5f, 1, 0);
        both("arm", TURN_X, body == Body.ZOMBIE ? arms * 0.5f : arms);
        if (body == Body.QUADRUPED) {
            rig.all.now[TURN_X] = keys(u, 0, 0, 0.36f, -0.4f, 0.5f, 0.05f, 1, 0);
            both("front_leg", TURN_X, keys(u, 0, 0, 0.36f, -0.8f, 0.5f, 0, 1, 0));
        }
    }

    private void hit(float u) {
        float much = keys(u, 0, 0, 0.25f, 1, 1, 0);
        rig.all.now[TURN_X] = -0.16f * much;
        rig.all.now[TURN_Z] = 0.08f * much;
        for (String head : List.of("head", "head_parts")) swing(head, TURN_X, -0.3f * much);
        both("arm", TURN_Z, 0.5f * much);
        swing("right_leg", TURN_X, 0.5f * much);
        swing("left_leg", TURN_X, -0.5f * much);
        both("front_leg", TURN_X, -0.35f * much);
        both("hind_leg", TURN_X, 0.35f * much);
        if (body == Body.CUBE) squash(1 - 0.2f * much);
    }

    /** It bends the legs until {@link #OFF}, and then is in the air, where it stays as long as the jump lasts. */
    private void jump(float u) {
        float bent = keys(u, 0, 0, OFF * 0.6f, 1, OFF, 0, 1, 0), air = keys(u, 0, 0, OFF * 0.95f, 0, OFF * 1.4f, 1, 1, 0.85f);
        if (body == Body.CUBE) {
            squash(1 - 0.35f * bent + 0.2f * air);
            for (int i = 0; i < 8; i++) swing("cube" + i, Y, -(4 - i) * air * 1.4f);
            return;
        }
        if (hover > 0) {
            rig.all.now[TURN_X] = 0.2f * air;
            return;
        }
        switch (body) {
            case HUMANOID, ZOMBIE, CASTER, VILLAGER, GOLEM, WARDEN, BIPED -> {
                // As Minecraft leaves the legs of whoever is in the air: one ahead and the other behind.
                rig.all.now[Y] += tall * 0.06f * bent;
                rig.all.now[TURN_X] = 0.18f * bent + 0.08f * air;
                swing("right_leg", TURN_X, -0.55f * bent + 0.55f * air);
                swing("left_leg", TURN_X, 0.45f * bent - 0.7f * air);
                float arms = body == Body.ZOMBIE ? 0.35f : 0.8f;
                both("arm", TURN_X, arms * bent - arms * air);
                both("arm", TURN_Z, 0.35f * air);
                swing("head", TURN_X, -0.15f * bent);
            }
            case SPIDER -> {
                rig.all.now[Y] += tall * 0.12f * bent;
                rig.all.now[TURN_X] = 0.1f * bent - 0.25f * air;
                both("front_leg", TURN_Z, 0.6f * air);
                both("hind_leg", TURN_Z, 0.45f * air);
            }
            default -> {
                rig.all.now[Y] += tall * 0.06f * bent;
                rig.all.now[TURN_X] = 0.08f * bent - 0.22f * air;
                both("front_leg", TURN_X, 0.35f * bent - 0.9f * air);
                both("hind_leg", TURN_X, -0.35f * bent + 0.8f * air);
                for (String head : List.of("head", "head_parts")) swing(head, TURN_X, 0.12f * bent);
            }
        }
    }

    /** Hand over hand. A spider goes up with its belly to the wall. */
    private void climb(float u) {
        if (body == Body.SPIDER) {
            run(u);
            rig.all.now[TURN_X] = -PI / 2;
            // From the middle of the room that it takes to the wall.
            rig.all.now[Z] = -rig.mob.width() * 8 / rig.mob.scale();
            return;
        }
        if (!upright()) {
            run(u);
            if (body == Body.QUADRUPED) rig.all.now[TURN_X] = -0.9f;
            return;
        }
        float step = cos(u), rest = body == Body.ZOMBIE ? -0.9f : -2.3f;
        swing("right_arm", TURN_X, rest + 0.5f * step);
        swing("left_arm", TURN_X, rest - 0.5f * step);
        swing("right_leg", TURN_X, -0.35f - 0.35f * step);
        swing("left_leg", TURN_X, -0.35f + 0.35f * step);
        swing("head", TURN_X, -0.3f);
    }

    /** Who stands lies on the water and rows with the arms, as the drowned do. The others go on with the legs. */
    private void swim(float u) {
        if (!upright()) {
            run(u);
            return;
        }
        float half = tall * 0.45f, lean = body == Body.GOLEM || body == Body.WARDEN ? 0.5f : 1.15f;
        rig.all.now[TURN_X] = lean;
        // Around its middle, where the match has it, and not around the feet.
        rig.all.now[Y] -= half * (1 - (float) Math.cos(lean));
        rig.all.now[Z] = half * (float) Math.sin(lean);
        float rest = body == Body.ZOMBIE ? -1.3f : -2.7f;
        swing("right_arm", TURN_X, rest + 0.9f * cos(u));
        swing("left_arm", TURN_X, rest - 0.9f * cos(u));
        both("arm", TURN_Z, 0.3f + 0.15f * sin(u * 2));
        swing("right_leg", TURN_X, 0.35f * sin(u * 2));
        swing("left_leg", TURN_X, -0.35f * sin(u * 2));
        swing("head", TURN_X, -0.7f * lean);
    }

    /** It falls on its left side, for what the right hand holds, and what is flat or has many legs on its back. */
    private void death(float u) {
        float gone = (float) Math.sqrt(Math.min(1, u / 0.62f));
        boolean over = body == Body.SPIDER || body == Body.CRAWLER || rig.high.x - rig.low.x > tall * 1.8f;
        float turn = gone * (over ? PI : PI / 2);
        rig.all.now[TURN_Z] = turn;
        double deep = 0;
        for (float x : new float[] {rig.low.x, rig.high.x}) {
            for (float y : new float[] {-tall, 0}) deep = Math.max(deep, x * Math.sin(turn) + y * Math.cos(turn));
        }
        rig.all.now[Y] = (float) -deep - hover * (1 - gone);
        swing("right_leg", TURN_X, 0.3f * gone);
        swing("left_leg", TURN_X, -0.25f * gone);
        swing("head", TURN_X, -0.15f * (float) Math.sin(gone * PI));
    }
}
