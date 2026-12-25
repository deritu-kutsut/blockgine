package dev.deritu.crystaldepths;

import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.joml.Vector3f;

/**
 * Chooses what a match sounds like: everything as the same thing does in Minecraft. The names are those of {@link #NAMES}, or something that is done
 * to a block or an item, such as {@code step/deepslate} or {@code equip/iron_helmet}. What they sound like is known by the platform.
 */
public final class Foley {
    /** The sounds of the game, that a level can use too. */
    public static final List<String> NAMES = List.of("anvil", "bag close", "bag open", "bars", "bash", "beacon", "beam", "beam_warning", "blink", "block", "breath", "breath_call", "breath_warning", "burn", "burp", "burst", "cast", "cave", "charge", "charge_warning", "chime", "click", "coin", "crackle", "crash", "crit", "crossbow", "cry", "crystal",
            "darkness", "darkness_warning", "death", "dodge", "dragon", "drink", "drown", "eat", "enchant", "extinguish", "fallen", "fangs", "fangs_call", "fangs_warning", "firework", "fist", "fizzle", "flint", "fuse", "gust", "heart", "hit", "hurt", "ignite", "knock", "land", "landed", "lava", "leap", "level", "lightning", "load", "loaded", "loading",
            "mace", "mace crush", "mace hit", "mark", "message", "mover", "no", "pad", "page", "pick", "plunge", "potion", "pour", "pour lava", "pour snow", "rain", "rain above", "raised", "refuse", "respawn", "retreat", "rocket", "sell", "shatter", "shoot", "sizzle", "slam", "slam_warning",
            "small fall", "sonic", "sonic_warning", "soul fire", "souls", "spear", "spear hit", "spin", "splash in", "stand", "stream", "summon", "sweep", "swim", "swing", "taken", "teleport", "thorns", "throw", "thunder", "toast in", "toast out", "totem", "trident hit", "trade", "trade open", "trident land", "trigger",
            "upgrade", "victory", "volley_warning", "wind", "wooden spear", "wooden spear hit");

    /** Up to {@code NEAR} metres everything is as loud as it is, and from {@code FAR} nothing is heard. */
    private static final float NEAR = 6, FAR = 30;
    /** The feet touch the floor twice in each turn of the clip {@code run}, when they are furthest apart. */
    private static final float STEP = 0.3f, FIRST_STEP = 0.15f;
    /** Metres that a hero falls before the landing is heard, and before it hurts to hear it. */
    private static final float FALL = 0.6f, HARD_FALL = 3;
    /** The health under which the own heart is heard, and the seconds between two beats. */
    private static final float LOW = 0.25f, BEAT = 1.3f;
    /** Metres around a blow where what caused it is looked for. */
    private static final float AROUND = 3, SWUNG = 7;
    private static final Set<String> SWINGS = Set.of("attack", "attack2", "finisher", "spin");

    private static final class Hero {
        Look look;
        int start = Integer.MIN_VALUE;
        float clock, y, fallen;
    }

    /** {@code held} is the item that has to be in the hand of {@code who} still, or 0 when it does not matter. */
    private record Later(float[] seconds, String name, float volume, float pitch, int who, int held, float x, float z) {}

    private final AudioOutput audio;
    private final Vector3f ear;
    private final Scene level;
    private final Ground ground;
    private final Map<Integer, Hero> heroes = new HashMap<>();
    private final List<Later> waiting = new ArrayList<>();
    /** The last news of everything, also of what has just gone. */
    private Map<Integer, EntityState> states = Map.of();
    private float beat;
    /** The last {@link Status} that did something to somebody. */
    private final Items items;
    private int lasting = Status.FIRE.ordinal();
    /** How much the camera has turned, for the side where each thing is heard. */
    float turned;

    /** {@code ear} is where the camera looks, and moves with it. */
    /** Those of the level, or null. */
    Waters waters;

    Foley(AudioOutput audio, Vector3f ear, Scene level, Ground ground) {
        this.audio = audio;
        this.ear = ear;
        this.level = level;
        items = Items.of(level);
        this.ground = ground;
    }

    void play(String name, float volume, float pitch, float pan) {
        audio.play(name, volume, pitch, pan);
    }

    /** What the weather sounds like, all around and not only close by. */
    void weather(String name, float volume, float pitch, float x, float z) {
        audio.play(name, volume, pitch, AudioOutput.side(x - ear.x, z - ear.z, turned));
    }

    /** From a place of the level. */
    void at(String name, float volume, float pitch, float x, float z) {
        float away = (float) Math.hypot(x - ear.x, z - ear.z), loud = volume * Math.clamp((FAR - away) / (FAR - NEAR), 0, 1);
        if (loud > 0) audio.play(name, loud, pitch, AudioOutput.side(x - ear.x, z - ear.z, turned));
    }

    private void later(float seconds, String name, float volume, float pitch, int who, int held, float x, float z) {
        if (waiting.size() < 64) waiting.add(new Later(new float[] {seconds}, name, volume, pitch, who, held, x, z));
    }

    // ---- What happens ----

    /** {@code source} is the last news of whom it is about, or null. */
    void event(GameEvent e, EntityState source) {
        String type = source == null ? "" : source.type();
        Look look = Look.of(type);
        Goods held = look == null ? null : items.shown(look.held()), thrown = flying(type), given = items.shown((int) e.amount());
        switch (e.name()) {
            case "swing", "finish" -> say(e, swing(held, look), e.name().equals("finish") ? 0.8f : 1);
            case "spin" -> {
                boolean sword = held == null || held.name().endsWith("_sword");
                say(e, sword ? "spin" : swing(held, look), sword ? 1 : 0.7f);
            }
            case "hit" -> hit(e);
            case "shoot" -> shoot(e, held, look);
            case "throw" -> say(e, toss(given), 1);
            case "burst" -> burst(e, thrown);
            case "fizzle" -> {
                if (thrown == null) say(e, "fizzle", 1);
                else if (landed(thrown) != null) say(e, landed(thrown), 1);
            }
            case "eat", "drink" -> consume(e, held);
            case "key" -> say(e, "trigger", 1);
            // The change of clothes is heard by itself, also when the bag does it, and what is new says so on the screen.
            case "wear", "found" -> { }
            case "refuse" -> say(e, type.startsWith("shrine") ? "no" : "refuse", 1);
            case "upgrade" -> {
                say(e, "upgrade", 1);
                say(e, "level", 1);
            }
            case "crystal" -> {
                say(e, "crystal", 1);
                say(e, "beacon", 1);
            }
            // The abilities that have no sound of their own.
            case "volley" -> say(e, "shoot", 0.8f);
            case "fireball" -> say(e, "ignite", 1);
            case "level up" -> say(e, "level", 1.2f);
            case "improved" -> say(e, "enchant", 1.2f);
            case "chosen" -> say(e, "upgrade", 1.2f);
            // Everybody hears these two, wherever they are.
            case "wave" -> play("cry", 1, 0.8f, 0);
            case "checkpoint" -> play("level", 1, 1.3f, 0);
            case "flag taken" -> play("knock", 1, 1.2f, 0);
            case "flag dropped" -> play("knock", 1, 0.8f, 0);
            case "flag back" -> play("chime", 1, 1, 0);
            case "flag brought", "match begins" -> play("firework", 1, 1, 0);
            case "held" -> play("trigger", 1, 1.2f, 0);
            case "team" -> play("page", 0.6f, 1, 0);
            case "match over" -> play("victory", 1, 1, 0);
            case "guarded" -> say(e, "knock", 0.8f);
            case "smash" -> say(e, "break/barrel", 1);
            case "chest" -> say(e, "open/chest", 1);
            case "door" -> {
                String door = ground.of(DepthsAssets.NAMESPACE + ":models/" + Theme.door(level), id -> id.endsWith("_door"));
                say(e, "open/" + (door == null ? "oak_door" : door), 1);
            }
            case "trigger" -> {
                String pressed = ground.of(level.entity(e.entity()), id -> id.endsWith("_pressure_plate") || id.endsWith("_button"));
                say(e, pressed == null ? "trigger" : "press/" + pressed, 1);
            }
            case "mover" -> move(e);
            // Only what it does is heard: the wound comes right after.
            case "status" -> lasting = Math.clamp((int) e.amount(), 0, Status.values().length - 1);
            case "splash" -> say(e, "shatter", 1);
            default -> say(e, e.name(), 1);
        }
    }

    private void say(GameEvent e, String name, float pitch) {
        at(name, 1, pitch, e.x(), e.z());
    }

    private static boolean spear(Goods goods) {
        return goods != null && goods.name().endsWith("_spear");
    }

    /** {@code held} is as it is seen: an own weapon may look like anything. */
    private String swing(Goods held, Look look) {
        Goods real = look == null ? null : items.at(look.held());
        if (real != null && real.own != null && real.use == Goods.Use.WEAPON && held.use != Goods.Use.WEAPON) return "swing";
        if (held == null || held.use != Goods.Use.WEAPON) return "fist";
        String name = held.name();
        return name.endsWith("_sword") ? "sweep" : name.equals("mace") ? "mace" : name.equals("wooden_spear") ? "wooden spear" : spear(held) ? "spear" : "swing";
    }

    /** The rules only say who took the blow, so what is flying there or whoever has just swung gave it. */
    private void hit(GameEvent e) {
        EntityState hero = null;
        float nearest = SWUNG, closest = AROUND;
        Goods flying = null;
        for (EntityState state : states.values()) {
            float away = (float) Math.hypot(state.x() - e.x(), state.z() - e.z());
            Goods thrown = flying(state.type());
            if (thrown != null && away < closest) {
                closest = away;
                flying = thrown;
            }
            if (SWINGS.contains(state.animation()) && away < nearest && Look.of(state.type()) != null) {
                nearest = away;
                hero = state;
            }
        }
        if (flying != null) {
            // What bursts is already heard.
            if (Powers.toss(flying).radius() > 0) return;
            say(e, flying.name().equals("trident") ? "trident hit" : Powers.isArrow(flying) ? "land" : flying.block ? "hit/" + flying.name() : "knock", 1);
            return;
        }
        Goods held = hero == null ? null : items.shown(Look.of(hero.type()).held());
        boolean strong = hero != null && hero.animation().equals("finisher");
        if (held != null && held.name().equals("mace")) say(e, strong ? "mace crush" : "mace hit", 1);
        else if (spear(held)) say(e, held.name().equals("wooden_spear") ? "wooden spear hit" : "spear hit", 1);
        // Nobody near did it: it burns.
        else if (hero == null) say(e, lasting == Status.FIRE.ordinal() ? "burn" : "hit", 1);
        else say(e, strong ? "crit" : "hit", 1);
    }

    /** What is in the air, as it is seen, or null. */
    private Goods flying(String type) {
        Ware ware = items.ware(type, Look.THROWN);
        if (ware == null) return null;
        Goods goods = ware.goods();
        return goods.own != null && goods.use == Goods.Use.BOW ? OwnLooks.projectile(goods) : goods.shown();
    }

    private void shoot(GameEvent e, Goods held, Look look) {
        if (held == null || !held.name().equals("crossbow")) {
            say(e, "shoot", 1);
            return;
        }
        say(e, "crossbow", 1);
        // It is loaded again before the next shot, unless something else is in the hand.
        float seconds = Powers.draw(items.at(look.held()));
        String[] load = {"load", "loading", "loaded"};
        for (int i = 0; i < load.length; i++) later(seconds * (0.3f + 0.3f * i), load[i], 1, 1, e.entity(), look.held(), e.x(), e.z());
    }

    /** What leaves the hand. The platform knows what each thing that flies in Minecraft sounds like, and places the blocks. */
    private static String toss(Goods goods) {
        if (goods == null) return "throw";
        return switch (goods.name()) {
            case "tnt", "tnt_minecart", "creeper_spawn_egg" -> "fuse";
            case "firework_rocket" -> "rocket";
            case "fire_charge" -> "ignite";
            case "flint_and_steel" -> "flint";
            default -> "throw/" + goods.name();
        };
    }

    private void burst(GameEvent e, Goods goods) {
        say(e, goods == null ? "burst" : switch (goods.name()) {
            case "splash_potion", "lingering_potion", "experience_bottle" -> "shatter";
            case "wind_charge", "breeze_rod" -> "gust";
            case "firework_rocket", "firework_star" -> "firework";
            case "fire_charge", "blaze_powder", "campfire", "soul_campfire" -> "ignite";
            case "dragon_breath" -> "dragon";
            case "water_bucket" -> "pour";
            case "lava_bucket" -> "pour lava";
            case "powder_snow_bucket" -> "pour snow";
            case "anvil", "chipped_anvil", "damaged_anvil" -> "anvil";
            case "heavy_core", "cobweb" -> "break/" + goods.name();
            default -> "burst";
        }, 1);
    }

    /** Something that was thrown and touched nobody. Null when it falls in silence, as a snowball does. */
    private static String landed(Goods goods) {
        if (goods.name().equals("trident")) return "trident land";
        if (goods.name().equals("flint_and_steel")) return "flint";
        if (goods.block) return "break/" + goods.name();
        return Powers.isArrow(goods) || goods.use == Goods.Use.WEAPON ? "land" : null;
    }

    private void consume(GameEvent e, Goods held) {
        boolean food = e.name().equals("eat");
        // The potions of the belt are drunk with anything in the hand.
        String name = held != null && held.use == (food ? Goods.Use.EAT : Goods.Use.DRINK) ? "eat/" + held.name() : e.name();
        say(e, name, 1);
        for (int i = 1; i < 3; i++) later(0.2f * i, name, 1, 1, e.entity(), 0, e.x(), e.z());
        if (food) later(0.65f, "burp", 1, 1, e.entity(), 0, e.x(), e.z());
    }

    private void move(GameEvent e) {
        Entity entity = level.entity(e.entity());
        // A button is heard when it is pressed, not when it goes down.
        if (entity != null && entity.get(Trigger.class) != null) return;
        String made = ground.of(entity, id -> id.endsWith("_door") || id.endsWith("_bars") || id.endsWith("_chain"));
        say(e, made == null ? "mover" : made.endsWith("_door") ? "open/" + made : "bars", 1);
    }

    // ---- What goes on ----

    /** {@code own} is the hero of this player. */
    void update(Map<Integer, EntityState> now, int own, float seconds) {
        states = now;
        Set<Integer> here = new HashSet<>();
        for (EntityState state : now.values()) {
            Look look = Look.of(state.type());
            if (look == null) continue;
            here.add(state.id());
            hero(heroes.computeIfAbsent(state.id(), id -> new Hero()), state, look, seconds);
        }
        heroes.keySet().retainAll(here);
        for (Later sound : List.copyOf(waiting)) {
            if ((sound.seconds[0] -= seconds) > 0) continue;
            waiting.remove(sound);
            Hero hero = heroes.get(sound.who);
            if (sound.held == 0 || hero != null && hero.look.held() == sound.held) at(sound.name, sound.volume, sound.pitch, sound.x, sound.z);
        }
        EntityState me = now.get(own);
        if (me == null || me.health() <= 0 || me.health() > LOW) beat = 0;
        else if ((beat -= seconds) <= 0) {
            beat = BEAT;
            play("heart", 1, 1, 0);
        }
    }

    private void hero(Hero hero, EntityState state, Look look, float seconds) {
        if (hero.look == null) hero.y = state.y();
        else {
            int[] before = worn(hero.look), after = worn(look);
            for (int i = 0; i < after.length; i++) if (after[i] != before[i] && items.shown(after[i]) != null) at("equip/" + items.shown(after[i]).name(), 1, 1, state.x(), state.z());
        }
        hero.look = look;
        // The same clock as the one of its animation.
        float was = hero.clock;
        hero.clock += seconds;
        if (hero.start != state.animationStart()) {
            hero.start = state.animationStart();
            hero.clock = was = 0;
        }
        // Whoever is in the water is heard in the water.
        if (waters != null && waters.in(state.x(), state.y() + 0.3f, state.z()) != null) {
            hero.y = state.y();
            hero.fallen = 0;
            return;
        }
        if (state.animation().equals("run") && Math.abs(state.verticalSpeed()) < 1 && beats(hero.clock) > beats(was)) at("step/" + under(state), 1, 1, state.x(), state.z());
        float down = hero.y - state.y();
        hero.y = state.y();
        if (state.verticalSpeed() < -1) {
            hero.fallen += Math.max(0, down);
            return;
        }
        if (hero.fallen > FALL) at("land/" + under(state), 1, 1, state.x(), state.z());
        if (hero.fallen > HARD_FALL) at("small fall", 1, 1, state.x(), state.z());
        hero.fallen = 0;
    }

    private static int beats(float clock) {
        return (int) Math.floor((clock - FIRST_STEP) / STEP);
    }

    private static int[] worn(Look look) {
        return new int[] {look.head(), look.chest(), look.legs(), look.feet(), look.offhand()};
    }

    private String under(EntityState state) {
        return ground.under(state.x(), state.y(), state.z(), states);
    }
}
