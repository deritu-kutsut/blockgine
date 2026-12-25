package dev.deritu.crystaldepths;

import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.PhysicsWorld;
import java.util.Map;

/** How a hero moves. The server and the prediction of the client run this same code. */
final class PlayerMotion {
    static final float SPEED = 5.5f, DODGE_SPEED = 13, DODGE_SECONDS = 0.28f, DODGE_REST = 0.9f;
    /** Seconds after the last floor in which a jump is still one, so that nobody has to press at the very edge. */
    static final float LATE = 0.1f;

    /** A quick step that nothing can hurt. The client gets it back in the stats, to predict from the truth. */
    static final class Dodge {
        /** Seconds it still lasts and seconds until the next one. */
        float left, rest;
        /** Radians. */
        float yaw;

        boolean active() {
            return left > 0;
        }
    }

    /** What {@link #step} says that happened. */
    static final int DODGED = 1, BEGAN = 2, ENDED = 4, JUMPED = 8, PREPARES = 16, READY = 32;
    /** Metres of {@link Ability#BLINK}, and between two places where it looks for a floor. */
    static final float BLINK = 6;
    private static final float BLINK_STEP = 0.2f;
    /** How fast a hero walks while an ability is on its way, next to the usual. */
    static final float PREPARING = 0.5f;
    private static final String[] ABILITY = {"ability1", "ability2"}, REST = {"rest1", "rest2"}, AGAIN = {"again1", "again2"};

    /** The abilities of a hero, with the button that each one has. Like the dodge, the client gets all of it back in the stats. */
    static final class Skills {
        /** Null where there is none. */
        final Skill[] has = new Skill[2];
        /** What the numbers of the stats mean in this match. */
        OwnAbilities all = OwnAbilities.USUAL;
        /** Seconds until each one can be done again, and how many they are from the beginning. */
        final float[] rest = new float[2], again = new float[2];
        float mana;
        /** How much may be missing. The server recovers it with its clock and a guest with each command, so at the last drop the server believes a guest, who only asks for what there is: see {@link HeroPredictor#buttons}. */
        float grace;
        /** The one that is taking the hero somewhere, the seconds left of it, and where to, in radians. */
        Skill running;
        float left, yaw;
        /** The one that is about to happen, or null, and the seconds until it does. */
        Skill preparing;
        float wait;
        /** How fast a jump begins, or 0 where nobody jumps, and the seconds since there was a floor or since the last jump. */
        float jump, off;
        /** Whether the game has a dodge, and whether nothing costs mana in it. See {@link #follow}. */
        boolean dodges = true, free;

        boolean active() {
            return left > 0;
        }

        /** Nothing can hurt who leaps back. */
        boolean slips() {
            return active() && running.safe();
        }

        /** Whether there is enough for that one. Only {@link #cost} knows what an ability takes. */
        boolean pays(int slot) {
            return mana + grace >= cost(slot);
        }

        boolean ready(int slot, InputCommand command) {
            return has[slot] != null && command.button(slot == 0 ? CrystalDepthsGame.SPIN : CrystalDepthsGame.SECOND) && rest[slot] <= 0 && pays(slot);
        }

        /** Mana that it takes in this game. */
        float cost(int slot) {
            return free ? 0 : has[slot].cost();
        }

        /** What was paid for the one that is about to happen, which nobody gets back but a save. */
        float owed() {
            return preparing == null || free ? 0 : preparing.cost();
        }

        void spend(int slot) {
            mana = Math.max(0, mana - cost(slot));
            rest[slot] = again[slot];
        }

        void stop() {
            left = 0;
            preparing = null;
        }

        void stats(Map<String, Float> out) {
            for (int i = 0; i < has.length; i++) {
                if (has[i] == null) continue;
                out.put(ABILITY[i], (float) has[i].number());
                out.put(AGAIN[i], again[i]);
                if (rest[i] > 0) out.put(REST[i], rest[i]);
            }
            if (preparing != null) {
                out.put("preparing", (float) preparing.number());
                out.put("prepLeft", wait);
            }
            if (!active()) return;
            out.put("running", (float) running.number());
            out.put("runLeft", left);
            out.put("runYaw", yaw);
        }

        void read(Map<String, Float> stats) {
            for (int i = 0; i < has.length; i++) {
                has[i] = ability(all, stats, i);
                rest[i] = number(stats, REST[i], 0);
                again[i] = number(stats, AGAIN[i], 0);
            }
            mana = number(stats, "mana", 0);
            preparing = all.at((int) number(stats, "preparing", 0));
            wait = number(stats, "prepLeft", 0);
            running = all.at((int) number(stats, "running", 0));
            left = running == null ? 0 : number(stats, "runLeft", 0);
            yaw = number(stats, "runYaw", 0);
        }

        static Skill ability(OwnAbilities all, Map<String, Float> stats, int slot) {
            return all.at(stats.getOrDefault(ABILITY[slot], 0f).intValue());
        }

        /** How much of the rest is left, from 0 to 1. */
        static float resting(Map<String, Float> stats, int slot) {
            float again = stats.getOrDefault(AGAIN[slot], 0f);
            return again <= 0 ? 0 : Math.clamp(stats.getOrDefault(REST[slot], 0f) / again, 0, 1);
        }
    }

    /** Seconds of recovery that a guest and the server may be apart. */
    static final float GRACE = 0.2f;

    private PlayerMotion() {}

    static Body body() {
        Body body = new Body(0.8f, 1.8f);
        body.manual = true;
        body.solid = false;
        body.climbs = body.pushes = true;
        return body;
    }

    /** What the rules of a game change of how its heroes move. Both ends call it before the first step, so that they agree. */
    static void follow(GameRules rules, Goal goal, Body body, Skills skills) {
        body.weight = rules.weight;
        skills.jump = goal == null ? 0 : jump(goal.jump(), rules.weight);
        skills.dodges = rules.dodge;
        skills.free = !rules.energy;
    }

    static boolean apply(PhysicsWorld world, Body body, Dodge dodge, InputCommand command, float seconds) {
        return apply(world, body, dodge, 1, command, seconds);
    }

    /** The command of somebody who watches a scene: the same, but with nothing to do. */
    static InputCommand still(InputCommand command, float yaw) {
        return new InputCommand(command.sequence(), 0, 0, yaw, 0);
    }

    /** The speed with which somebody gets that high, in the ticks of a match. */
    static float jump(float metres) {
        return jump(metres, 1);
    }

    static float jump(float metres, float weight) {
        return metres <= 0 ? 0 : (float) Math.sqrt(-2 * PhysicsWorld.GRAVITY * weight * metres) - PhysicsWorld.GRAVITY * weight / DepthsSession.TICK_RATE / 2;
    }

    /** Whether a body stands on something. It only asks where the body is and how fast it falls, which is all that a client knows after the news. */
    private static boolean stands(PhysicsWorld world, Body body) {
        return body.velocity.y <= 0 && !world.free(body.box().move(0, -0.03f, 0));
    }

    /** The seconds until somebody who jumps that high is on the same floor again. */
    static float air(float metres) {
        return 2 * jump(metres) / -PhysicsWorld.GRAVITY;
    }

    private static boolean jumps(PhysicsWorld world, Body body, Dodge dodge, Skills skills, InputCommand command, float seconds) {
        if (skills.jump <= 0) return false;
        skills.off = stands(world, body) ? 0 : Math.min(1, skills.off + seconds);
        if (!command.button(CrystalDepthsGame.JUMP) || skills.off >= LATE || dodge.active() || skills.active() || skills.preparing != null) return false;
        body.velocity.y = skills.jump;
        skills.off = 1;
        return true;
    }

    /** The same with the abilities that move the hero or need a moment before they happen, which go on while their button is down. Returns which of
     * {@link #DODGED}, {@link #BEGAN} and the others happened. What does not move the hero is for whoever hears {@link #READY}.
     */
    static int step(PhysicsWorld world, Body body, Dodge dodge, Skills skills, float pace, InputCommand command, float seconds) {
        body.dives = command.button(CrystalDepthsGame.DIVE);
        for (int i = 0; i < skills.rest.length; i++) skills.rest[i] = Math.max(0, skills.rest[i] - seconds);
        int happened = 0;
        if (!skills.dodges) command = new InputCommand(command.sequence(), command.moveX(), command.moveZ(), command.aim(), command.buttons() & ~CrystalDepthsGame.DODGE);
        if (jumps(world, body, dodge, skills, command, seconds)) {
            happened = JUMPED;
            // One button may be for both: on the floor it jumps and in the air it dodges.
            command = new InputCommand(command.sequence(), command.moveX(), command.moveZ(), command.aim(), command.buttons() & ~CrystalDepthsGame.DODGE);
        }
        boolean dodges = dodge.active() || command.button(CrystalDepthsGame.DODGE) && dodge.rest <= seconds;
        // Whoever dodges forgets what was about to happen, and it was paid.
        if (dodges) skills.preparing = null;
        if (skills.preparing != null && (skills.wait -= seconds) <= 0.001f) {
            Skill now = skills.preparing;
            skills.preparing = null;
            happened |= READY;
            skills.running = now;
            if (now.moves()) happened |= begin(world, body, skills, now, command);
        } else if (happened == 0 && skills.preparing == null && !skills.active() && !dodges) {
            for (int i = 0; i < skills.has.length && happened == 0; i++) {
                if (!skills.ready(i, command) || !skills.has[i].moves() && skills.has[i].prepare() <= 0) continue;
                skills.spend(i);
                if (skills.has[i].prepare() > 0) {
                    skills.preparing = skills.has[i];
                    skills.wait = skills.preparing.prepare();
                    happened = PREPARES;
                } else {
                    happened = begin(world, body, skills, skills.has[i], command);
                }
            }
        }
        if (skills.preparing != null) pace *= PREPARING;
        if (!skills.active()) return happened | (apply(world, body, dodge, pace, command, seconds) ? DODGED : 0);
        dodge.rest = Math.max(0, dodge.rest - seconds);
        body.velocity.x = (float) Math.sin(skills.yaw) * skills.running.speed();
        body.velocity.z = (float) Math.cos(skills.yaw) * skills.running.speed();
        // How high it goes and how long it lasts are of the ability, whatever the heroes of the game weigh.
        float weight = body.weight;
        if (skills.running.height() > 0) body.weight = 1;
        world.move(body, seconds);
        body.weight = weight;
        skills.left = Math.max(0, skills.left - seconds);
        return happened | (skills.active() ? 0 : ENDED);
    }

    private static int begin(PhysicsWorld world, Body body, Skills skills, Skill skill, InputCommand command) {
        skills.running = skill;
        skills.yaw = command.aim() + (skill.back() ? (float) Math.PI : 0);
        skills.left = skill.seconds();
        if (skill.height() > 0) {
            body.velocity.y = jump(skill.height());
            skills.off = 1;
        }
        if (skill.blink() > 0) blink(world, body, skills.yaw, skill.blink());
        return BEGAN;
    }

    /** To the furthest place ahead with a floor and nothing solid on the way, up or down no more than a step at a time. */
    private static void blink(PhysicsWorld world, Body body, float yaw, float most) {
        float x = body.position.x, y = body.position.y, z = body.position.z, sin = (float) Math.sin(yaw), cos = (float) Math.cos(yaw);
        float toX = x, toY = y, toZ = z;
        for (int i = 1; i * BLINK_STEP <= most + 0.001f; i++) {
            body.position.set(x + sin * i * BLINK_STEP, y, z + cos * i * BLINK_STEP);
            if (!world.free(body.box())) {
                body.position.y = y + PhysicsWorld.STEP_HEIGHT;
                if (!world.free(body.box())) break;
                y = body.position.y;
            }
            if (world.free(body.box().move(0, -2 * PhysicsWorld.STEP_HEIGHT, 0)) && world.free(body.box().move(0, -PhysicsWorld.STEP_HEIGHT, 0))) continue;
            toX = body.position.x;
            toY = body.position.y;
            toZ = body.position.z;
        }
        body.position.set(toX, toY, toZ);
    }

    /** {@code pace} is how fast they walk next to the usual, see {@link Statuses#speed}. A dodge is always the same. Returns true if one began. */
    static boolean apply(PhysicsWorld world, Body body, Dodge dodge, float pace, InputCommand command, float seconds) {
        dodge.rest = Math.max(0, dodge.rest - seconds);
        boolean began = command.button(CrystalDepthsGame.DODGE) && dodge.rest <= 0;
        if (began) {
            boolean moving = command.moveX() != 0 || command.moveZ() != 0;
            dodge.yaw = moving ? (float) Math.atan2(command.moveX(), command.moveZ()) : command.aim();
            dodge.left = DODGE_SECONDS;
            dodge.rest = DODGE_REST;
        }
        if (dodge.active()) {
            body.velocity.x = (float) Math.sin(dodge.yaw) * DODGE_SPEED;
            body.velocity.z = (float) Math.cos(dodge.yaw) * DODGE_SPEED;
        } else {
            body.velocity.x = command.moveX() * SPEED * pace;
            body.velocity.z = command.moveZ() * SPEED * pace;
        }
        world.move(body, seconds);
        dodge.left = Math.max(0, dodge.left - seconds);
        return began;
    }

    /** What the match says of the hero, to go on from there. It comes from another computer, and with a number that nothing has the hero would be nowhere. */
    static float number(Map<String, Float> stats, String name, float usual) {
        float value = stats.getOrDefault(name, usual);
        return Math.abs(value) <= 10_000 ? value : usual;
    }

    static float yaw(Dodge dodge, Skills skills, InputCommand command) {
        return skills.active() ? skills.running.back() ? skills.yaw - (float) Math.PI : skills.yaw : yaw(dodge, command);
    }

    static float yaw(Dodge dodge, InputCommand command) {
        return dodge.active() ? dodge.yaw : command.aim();
    }
}
