package dev.deritu.crystaldepths;

import dev.deritu.blockgine.logic.SignalUser;
import dev.deritu.blockgine.scene.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * An item that somebody made for a game: a weapon, food, something to wear or a key. They are kept once for all its levels, see
 * {@link DepthsAssets#items}, and a match finds them in its level. {@link Items} gives each one the {@link Goods} that the rules know.
 */
public final class GameItem extends Component implements SignalUser {
    static final int MAX_NAME = 32, MAX_TEXT = 160;
    static final String MELEE = "melee", RANGED = "ranged", THROWN = "thrown", FOOD = "food", DRINK = "drink", WORN = "worn", KEY = "key";
    static final List<String> KINDS = List.of(MELEE, RANGED, THROWN, FOOD, DRINK, WORN, KEY);
    static final List<String> RARITIES = List.of("common", "uncommon", "rare", "epic"), SLOTS = List.of("head", "body", "legs", "feet", "offhand");
    /** What does something to an enemy that is hit. */
    static final List<String> HITS = List.of("fire", "freezing", "slowness", "weakness", "poison", "wither");
    /** What does something to who eats or drinks it. */
    static final List<String> MEALS = List.of("speed", "slowness", "strength", "weakness", "regeneration", "poison", "wither", "hunger", "freezing", "fire_resistance", "resistance", "fire");

    /** What the players read, as it is written here. The levels, the scripts and the saves know the item by its name. */
    public String name = "", text = "";
    /** One of {@link #KINDS}. The rest counts only for some of them, see {@link #uses}. */
    public String kind = MELEE;
    /** The item of Minecraft that is its picture, and its look too without a model. */
    public String look = "minecraft:iron_sword";
    /** A model for the hand, the floor and the air, and the metres of its longest side. */
    public String model = "";
    public float size = 1;
    public String rarity = "common";
    /** The coins that a villager asks for it. */
    public int price = 20;
    /** How many fit in one slot. */
    public int stack = 1;
    public float damage = 24;
    /** Blows or shots in each second. */
    public float speed = 1.6f;
    /** Metres that a blow reaches, and degrees of what is in front that it touches. */
    public float reach = 2.4f, arc = 120;
    /** Metres in each second that who is hit goes back. */
    public float push;
    /** What flies out of it: an item, or a model of the game. Its metres in each second, and the degrees that it may go to a side. */
    public String projectile = "minecraft:arrow";
    public float flies = 22, spread;
    /** Metres around that it reaches where it falls, or 0 for only what it touches. */
    public float radius;
    /** What each shot takes: one of an item, and mana. */
    public String ammo = "";
    public float cost;
    /** What it gives to who eats or drinks it, or the health that it adds while it is worn. */
    public float health;
    public float mana;
    /** Left on who is hit, or on who eats or drinks it: one of {@link Status}, how strong and for how many seconds. */
    public String effect = "";
    public int level = 1;
    public float seconds = 5;
    /** Where it is worn. */
    public String slot = "body";
    public int armor = 4;
    /** How fast who wears it walks, next to the usual. */
    public float pace = 1;
    /** Whether a table can enchant it. */
    public boolean enchants = true;
    /** Sent when it is used. With an object there it has to be used next to it. */
    public String signal = "", near = "";
    /** Using it takes one. */
    public boolean spent = true;

    /** Whether a field means something for this kind of item. The others are not shown. */
    boolean uses(String field) {
        String kind = kind();
        return switch (field) {
            case "name", "text", "kind", "look", "model", "rarity", "price" -> true;
            case "size" -> !Foe.text(model).isBlank();
            case "stack" -> !Set.of(MELEE, RANGED, WORN).contains(kind);
            case "damage", "push" -> Set.of(MELEE, RANGED, THROWN).contains(kind);
            case "speed" -> Set.of(MELEE, RANGED, THROWN).contains(kind);
            case "reach", "arc" -> kind.equals(MELEE);
            case "projectile", "ammo", "cost", "spread" -> kind.equals(RANGED);
            case "flies", "radius" -> Set.of(RANGED, THROWN).contains(kind);
            case "health" -> Set.of(FOOD, DRINK, WORN).contains(kind);
            case "mana" -> Set.of(FOOD, DRINK).contains(kind);
            case "effect" -> !Set.of(WORN, KEY).contains(kind);
            case "level", "seconds" -> uses("effect") && !Foe.text(effect).isBlank();
            case "slot", "armor", "pace" -> kind.equals(WORN);
            case "enchants" -> Set.of(MELEE, RANGED, WORN).contains(kind);
            case "signal", "near", "spent" -> kind.equals(KEY);
            default -> false;
        };
    }

    private static String one(List<String> all, String said, String usual) {
        String clean = Foe.text(said).strip().toLowerCase(java.util.Locale.ROOT);
        return all.contains(clean) ? clean : usual;
    }

    String kind() {
        return one(KINDS, kind, MELEE);
    }

    /** The effects that an item of this kind may leave. */
    List<String> effects() {
        return switch (kind()) {
            case FOOD, DRINK -> MEALS;
            case WORN, KEY -> List.of();
            default -> HITS;
        };
    }

    /** A copy with values that a match can stand, because the file may say anything. What its kind does not use is as in a new one. */
    GameItem checked() {
        GameItem usual = new GameItem(), made = new GameItem();
        made.name = HeroKind.shorter(ScriptNews.clean(Foe.text(name)), MAX_NAME);
        made.text = HeroKind.shorter(ScriptNews.clean(Foe.text(text)), MAX_TEXT);
        made.kind = kind();
        Goods picture = Goods.of(Foe.text(look).strip());
        made.look = picture == null ? usual.look : picture.id;
        made.model = Foe.text(model).strip();
        made.size = Foe.limit(size, 0.1f, 4, usual.size);
        made.rarity = one(RARITIES, rarity, usual.rarity);
        made.price = Math.clamp(price, 0, 10_000);
        if (uses("stack")) made.stack = Math.clamp(stack, 1, 64);
        made.damage = Foe.limit(damage, 0, 1000, usual.damage);
        made.speed = Foe.limit(speed, 0.2f, 5, usual.speed);
        made.reach = Foe.limit(reach, 0.5f, 8, usual.reach);
        made.arc = Foe.limit(arc, 10, 360, usual.arc);
        made.push = Foe.limit(push, 0, 30, usual.push);
        String flying = Foe.text(projectile).strip();
        made.projectile = flying.isEmpty() ? usual.projectile : flying;
        // Quicker than this it could go through a wall between two ticks.
        made.flies = Foe.limit(flies, 2, 30, usual.flies);
        made.spread = Foe.limit(spread, 0, 90, usual.spread);
        made.radius = Foe.limit(radius, 0, 8, usual.radius);
        made.ammo = Foe.text(ammo).strip();
        made.cost = Foe.limit(cost, 0, 1000, usual.cost);
        made.health = made.kind.equals(WORN) ? Foe.limit(health, 0, 1000, 0) : Foe.limit(health, -1000, 1000, 0);
        made.mana = Foe.limit(mana, 0, 1000, 0);
        made.effect = one(effects(), effect, "");
        made.level = Math.clamp(level, 1, Statuses.MOST);
        made.seconds = Foe.limit(seconds, 0.5f, Statuses.LONGEST, usual.seconds);
        made.slot = one(SLOTS, slot, usual.slot);
        made.armor = made.kind.equals(WORN) ? Math.clamp(armor, 0, Powers.MAX_ARMOR) : 0;
        made.pace = Foe.limit(pace, 0.5f, 2, usual.pace);
        made.enchants = enchants && uses("enchants");
        made.signal = made.kind.equals(KEY) ? Foe.text(signal) : "";
        made.near = made.kind.equals(KEY) ? Foe.text(near).strip() : "";
        made.spent = spent;
        return made;
    }

    /** The numbers that are not possible, each one as its field, the least and the most. */
    record Limit(String field, float least, float most) {}

    List<Limit> impossible() {
        List<Limit> all = new ArrayList<>();
        limit(all, "size", size, 0.1f, 4);
        limit(all, "price", price, 0, 10_000);
        limit(all, "stack", stack, 1, 64);
        limit(all, "damage", damage, 0, 1000);
        limit(all, "speed", speed, 0.2f, 5);
        limit(all, "reach", reach, 0.5f, 8);
        limit(all, "arc", arc, 10, 360);
        limit(all, "push", push, 0, 30);
        limit(all, "flies", flies, 2, 30);
        limit(all, "spread", spread, 0, 90);
        limit(all, "radius", radius, 0, 8);
        limit(all, "cost", cost, 0, 1000);
        limit(all, "health", health, kind().equals(WORN) ? 0 : -1000, 1000);
        limit(all, "mana", mana, 0, 1000);
        limit(all, "level", level, 1, Statuses.MOST);
        limit(all, "seconds", seconds, 0.5f, Statuses.LONGEST);
        limit(all, "armor", armor, 0, Powers.MAX_ARMOR);
        limit(all, "pace", pace, 0.5f, 2);
        return all;
    }

    private void limit(List<Limit> all, String field, float value, float least, float most) {
        if (uses(field) && !(value >= least && value <= most)) all.add(new Limit(field, least, most));
    }

    /** What it leaves on somebody, or nothing. Only for a {@link #checked} one. */
    List<Brew.Dose> doses() {
        Status status = Status.of(effect);
        return status == null ? List.of() : List.of(new Brew.Dose(status, level, seconds));
    }

    @Override
    public List<String> sends() {
        return kind().equals(KEY) ? SignalUser.names(signal) : List.of();
    }

    @Override
    public void rename(Map<String, String> names) {
        signal = SignalUser.renamed(signal, names);
    }
}
