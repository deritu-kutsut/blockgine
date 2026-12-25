package dev.deritu.crystaldepths;

import dev.deritu.crystaldepths.GameAbility.Does;
import dev.deritu.crystaldepths.GameAbility.Effect;
import dev.deritu.crystaldepths.GameAbility.Shape;
import dev.deritu.blockgine.editor.EditorHost.Item;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/** What the window of the abilities of a game offers: some to start from, most of them the ones of always put together again from pieces, and the place where one is tried. */
final class AbilityShelf {
    static final String NEW = "New ability";
    private static final int WAVES = 30;
    private static final Map<String, GameAbility> ALL = new LinkedHashMap<>();

    private AbilityShelf() {}

    static {
        put("empty ability", "blaze_powder", Shape.AROUND, 25, 5, ability -> { });
        put("Healing circle", "glistering_melon_slice", Shape.POINTER, 35, 12, ability -> {
            ability.range = 7;
            ability.stays = 6;
            ability.particles = "heart";
        }, amount(Does.HEAL, 6));
        put("Frost ray", "blue_ice", Shape.LINE, 25, 3, ability -> {
            ability.range = 9;
            ability.particles = "snowflake";
        }, amount(Does.HURT, 22), status(Status.SLOWNESS, 2, 3));
        put("Explosion", "tnt", Shape.POINTER, 40, 8, ability -> {
            ability.prepare = 1;
            ability.range = 8;
            ability.sound = "burst";
            ability.particles = "poof";
        }, amount(Does.HURT, 45), metres(Does.PUSH, 3));
        put("Call of the wolves", "bone", Shape.AROUND, 40, 20, ability -> { }, call("wolf", 2, 12, 12));
        put("Shield for all", "shield", Shape.AROUND, 35, 14, ability -> ability.radius = 6, lasting(Does.SHIELD, 35, 8));
        put("Whirlpool", "nautilus_shell", Shape.POINTER, 30, 8, ability -> {
            ability.radius = 4;
            ability.stays = 3;
            ability.particles = "bubble";
        }, metres(Does.PULL, 2), amount(Does.HURT, 8));
        // The ones of always. Spin attack is a blow with the weapon in the hand, so it is not made of these pieces.
        usual(Ability.LEAP, Shape.LEAP, ability -> {
            ability.range = 5.8f;
            ability.radius = CrystalDepthsGame.LEAP_RADIUS;
        }, amount(Does.HURT, 35), metres(Does.PUSH, 1.5f));
        usual(Ability.CRY, Shape.AROUND, ability -> ability.radius = CrystalDepthsGame.CRY_RADIUS, lasting(Does.STUN, 0, 1), status(Status.STRENGTH, 1, CrystalDepthsGame.CRY_SECONDS));
        usual(Ability.VOLLEY, Shape.THROWN, ability -> {
            ability.howMany = 5;
            ability.throwsItem = "minecraft:arrow";
            ability.speed = CrystalDepthsGame.ARROW_SPEED;
            ability.range = 18;
            ability.radius = 0;
        }, amount(Does.HURT, CrystalDepthsGame.VOLLEY_DAMAGE));
        usual(Ability.RETREAT, Shape.LEAP, ability -> {
            ability.range = 4.2f;
            ability.radius = CrystalDepthsGame.RETREAT_RADIUS;
            ability.back = ability.safe = true;
        }, status(Status.SLOWNESS, 3, 3));
        usual(Ability.FIREBALL, Shape.THROWN, ability -> {
            ability.speed = CrystalDepthsGame.THROW_SPEED + 4;
            ability.range = 14;
            ability.radius = 2.2f;
        }, amount(Does.HURT, CrystalDepthsGame.FIREBALL_DAMAGE), status(Status.FIRE, 1, 3));
        usual(Ability.BLINK, Shape.BLINK, ability -> ability.range = PlayerMotion.BLINK);
        usual(Ability.BASH, Shape.DASH, ability -> {
            ability.range = 4.2f;
            ability.width = 1.8f;
        }, amount(Does.HURT, CrystalDepthsGame.BASH_DAMAGE), lasting(Does.STUN, 0, 1.2f), metres(Does.PUSH, 1.5f));
        usual(Ability.STAND, Shape.AROUND, ability -> ability.radius = CrystalDepthsGame.STAND_RADIUS, status(Status.RESISTANCE, 2, CrystalDepthsGame.STAND_SECONDS));
    }

    private static void put(String name, String item, Shape shape, float cost, float rest, Consumer<GameAbility> fill, Effect... does) {
        GameAbility made = new GameAbility();
        made.item = "minecraft:" + item;
        made.shape = GameAbility.SHAPES.get(shape.ordinal());
        made.cost = cost;
        made.rest = rest;
        fill.accept(made);
        made.does.addAll(List.of(does));
        ALL.put(name, made);
    }

    private static void usual(Ability from, Shape shape, Consumer<GameAbility> fill, Effect... does) {
        put(from.title, from.item, shape, from.cost, from.rest, ability -> {
            ability.text = from.text;
            fill.accept(ability);
        }, does);
    }

    private static Effect effect(Does does) {
        Effect effect = new Effect();
        effect.kind = GameAbility.DOES.get(does.ordinal());
        return effect;
    }

    private static Effect amount(Does does, float amount) {
        Effect effect = effect(does);
        effect.amount = amount;
        return effect;
    }

    private static Effect metres(Does does, float metres) {
        Effect effect = effect(does);
        effect.metres = metres;
        return effect;
    }

    private static Effect lasting(Does does, float amount, float seconds) {
        Effect effect = amount(does, amount);
        effect.seconds = seconds;
        return effect;
    }

    private static Effect status(Status status, int level, float seconds) {
        Effect effect = lasting(Does.STATUS, 0, seconds);
        effect.status = status.id;
        effect.level = level;
        return effect;
    }

    private static Effect call(String who, int howMany, float amount, float seconds) {
        Effect effect = lasting(Does.CALL, amount, seconds);
        effect.calls = who;
        effect.howMany = howMany;
        return effect;
    }

    /** {@code copy} makes one that belongs to nobody yet, and {@code tr} says it in the language of its author. */
    static List<Item> items(UnaryOperator<GameAbility> copy, UnaryOperator<String> tr) {
        List<Item> all = new ArrayList<>();
        ALL.forEach((name, from) -> all.add(new Item(NEW, name, entity -> {
            GameAbility made = entity.add(copy.apply(from));
            made.text = made.text.isEmpty() ? "" : tr.apply(made.text);
            made.agile = made.uses("agile");
            made.name = free(entity, made, tr.apply(name));
        })));
        return List.copyOf(all);
    }

    /** One that has the name of one of always would never be found. */
    private static String free(Entity entity, GameAbility made, String name) {
        Set<String> taken = new HashSet<>();
        for (GameAbility other : entity.scene().all(GameAbility.class)) if (other != made) taken.add(Items.key(other.name));
        String found = name;
        for (int number = 2; taken.contains(Items.key(found)) || OwnAbilities.usual(found); number++) found = name + " " + number;
        return found;
    }

    /** The item that stands for one of {@link #items}. */
    static String picture(String name) {
        return ALL.get(name).item;
    }

    /** A court with enemies that keep coming, and a hero who has this ability and mana for it again and again. */
    static Scene trial(GameAbility ability) {
        Scene scene = Samples.LAST_STAND.make();
        Goal goal = Goal.of(scene);
        goal.view = "";
        goal.lives = 0;
        goal.rest = 4;
        goal.experience = false;
        goal.carries.clear();
        goal.waves.clear();
        for (int number = 1; number <= WAVES; number++) {
            wave(goal, number, "zombie", 2);
            wave(goal, number, number % 3 == 0 ? "warrior" : "skeleton", 1);
        }
        HeroKind hero = scene.create("hero").add(new HeroKind());
        GameAbility made = ability.checked();
        hero.name = made.name;
        hero.item = made.item;
        hero.first = made.name;
        hero.health = 300;
        hero.mana = Math.max(100, made.cost * 2);
        hero.recovery = 40;
        return scene;
    }

    private static void wave(Goal goal, int number, String enemy, int howMany) {
        Goal.Wave wave = new Goal.Wave();
        wave.wave = number;
        wave.enemy = enemy;
        wave.howMany = howMany;
        goal.waves.add(wave);
    }
}
