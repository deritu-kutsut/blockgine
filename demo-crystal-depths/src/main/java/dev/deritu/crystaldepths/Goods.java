package dev.deritu.crystaldepths;

import com.google.gson.Gson;
import com.google.gson.annotations.SerializedName;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Every item of Minecraft and what it does in Crystal Depths. {@code items.json} has only the numbers of the game, written by
 * {@code runJar -Pitems=<file>}: models, pictures and names come from the Minecraft of each player. The rules never need them, so
 * a dedicated server works without Minecraft. An item travels as its {@link #number}, so another list is another version of the game.
 */
public final class Goods {
    /** What the attack button does with it in the hand. Everything can also be sold. No item of Minecraft is a key. */
    public enum Use { WEAPON, BOW, THROW, EAT, DRINK, WEAR, SHIELD, TOTEM, KEY }

    /** Where it is worn. The order is the one of {@link Look} and of the slots of the bag. */
    public enum Worn { HEAD, CHEST, LEGS, FEET, OFFHAND }

    private static final class Data {
        String id, slot, worn;
        int stack, rarity, uses, food;
        float damage = 1, speed = 4, armor;
        /** How hard a block is, less than 0 for those that never break. */
        Float block;
        @SerializedName("animals") boolean forAnimals;
        boolean shield, totem;
    }

    private static final Set<String> BOWS = Set.of("bow", "crossbow"), DRINKS = Set.of("potion", "splash_potion", "lingering_potion", "honey_bottle", "milk_bucket");
    private static final List<Goods> ALL = new ArrayList<>();
    private static final Map<String, Goods> BY_ID = new HashMap<>();

    static {
        try (Reader in = new InputStreamReader(Goods.class.getResourceAsStream("/crystal-depths/items.json"), StandardCharsets.UTF_8)) {
            for (Data data : new Gson().fromJson(in, Data[].class)) {
                Goods goods = new Goods(ALL.size() + 1, data);
                ALL.add(goods);
                BY_ID.put(goods.id, goods);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** From 1. In a slot, 0 is nothing. */
    public final int number;
    /** {@code minecraft:diamond_sword}. */
    public final String id;
    public final Use use;
    /** Null when it is not worn. */
    public final Worn worn;
    /** The name of its look on the body, such as {@code minecraft:diamond}, or null. */
    public final String look;
    /** How many fit in one slot. */
    public final int stack;
    /** From 0, common, to 3, epic. */
    public final int rarity;
    /** As in Minecraft: the hearts are halves, and {@code speed} is in blows per second. {@code hard} is less than 0 for what is not a block or never breaks. */
    public final float damage, speed, armor, hard;
    public final int food, uses;
    public final boolean block;
    /** What its author wrote, checked, or null for the items of Minecraft. */
    final GameItem own;

    private Goods(int number, Data data) {
        this.number = number;
        own = null;
        id = data.id;
        String name = name();
        stack = data.stack;
        rarity = data.rarity;
        damage = data.damage;
        speed = data.speed;
        armor = data.armor;
        food = data.food;
        uses = data.uses;
        block = data.block != null;
        hard = block ? data.block : -1;
        look = data.worn;
        worn = data.forAnimals || data.slot == null ? null : switch (data.slot) {
            case "head" -> Worn.HEAD;
            case "chest" -> Worn.CHEST;
            case "legs" -> Worn.LEGS;
            case "feet" -> Worn.FEET;
            case "offhand" -> Worn.OFFHAND;
            default -> null;
        };
        use = data.shield ? Use.SHIELD : data.totem ? Use.TOTEM : worn != null ? Use.WEAR : BOWS.contains(name) ? Use.BOW : DRINKS.contains(name) ? Use.DRINK
                : data.food > 0 ? Use.EAT : data.speed != 4 || data.damage != 1 || name.endsWith("_hoe") ? Use.WEAPON : Use.THROW;
    }

    /** One of a game, see {@link Items}. {@code made} is checked. */
    Goods(int number, String id, GameItem made) {
        this.number = number;
        this.id = id;
        own = made;
        stack = made.stack;
        rarity = GameItem.RARITIES.indexOf(made.rarity);
        damage = made.damage;
        speed = made.speed;
        armor = made.armor;
        food = uses = 0;
        block = false;
        hard = -1;
        look = null;
        worn = made.kind.equals(GameItem.WORN) ? Worn.values()[GameItem.SLOTS.indexOf(made.slot)] : null;
        use = switch (made.kind) {
            case GameItem.RANGED -> Use.BOW;
            case GameItem.THROWN -> Use.THROW;
            case GameItem.FOOD -> Use.EAT;
            case GameItem.DRINK -> Use.DRINK;
            case GameItem.WORN -> Use.WEAR;
            case GameItem.KEY -> Use.KEY;
            default -> Use.WEAPON;
        };
    }

    /** Without the namespace. An own item keeps it, or one called bow would be taken for the one of Minecraft. */
    public String name() {
        return own != null ? id : id.substring(id.indexOf(':') + 1);
    }

    /** The item of Minecraft that it looks like, which is itself but for the own ones. */
    Goods shown() {
        return own == null ? this : of(own.look);
    }

    public static List<Goods> all() {
        return java.util.Collections.unmodifiableList(ALL);
    }

    /** Null for 0 and for any other number that is not of an item. */
    public static Goods at(int number) {
        return number < 1 || number > ALL.size() ? null : ALL.get(number - 1);
    }

    /** Null when there is none. The namespace may be missing. */
    public static Goods of(String id) {
        return id == null ? null : BY_ID.get(id.indexOf(':') < 0 ? "minecraft:" + id : id);
    }
}
