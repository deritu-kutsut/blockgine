package dev.deritu.crystaldepths;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What the numbers of Minecraft mean here: how each item of {@link Goods} hits, flies, heals and protects, and what it costs. */
public final class Powers {
    /** One blow. {@code arc} is half of the angle that it reaches, in radians, and {@code push} is in metres per second. */
    public record Blow(float damage, float seconds, float reach, float arc, float push) {}

    /**
     * What happens where it lands. With a {@code radius} it reaches all around, and otherwise only what it touches. {@code burn} and
     * {@code chill} are seconds, and {@code heal} and {@code mana} are for the players near. {@code pearl} takes there whoever threw it.
     * {@code brew} is what it carries, or null, and {@code share} how much of its time reaches whoever it touches.
     */
    public record Toss(float damage, float radius, float push, float burn, float chill, float heal, float mana, boolean pearl, Brew brew, float share) {
        Toss(float damage, float radius, float push, float burn, float chill, float heal, float mana, boolean pearl) {
            this(damage, radius, push, burn, chill, heal, mana, pearl, null, 1);
        }

        Toss times(float much) {
            return much == 1 ? this : new Toss(damage * much, radius, push, burn, chill, heal, mana, pearl, brew, share);
        }

        /** What a brew does is all in it. */
        Toss harder(float more) {
            return brew != null && radius > 0 ? this : new Toss(damage + more, radius, push, burn, chill, heal, mana, pearl, brew, share);
        }
    }

    /** {@code power} is the health that each point of damage of Minecraft takes. */
    private record Arm(String ending, float power, float reach, float arc, float push) {}

    static final Blow FIST = new Blow(5, 0.35f, 1.9f, 0.9f, 0);
    static final int MAX_ARMOR = 30;
    /** Of the damage, for each point of armour, and what a shield stops of a blow from the front. */
    static final float ARMOR = 0.02f, SHIELD = 1 / 3f;

    /** What each level of an enchantment adds: to the damage of a blow, to one against those that it is made for and to that of an arrow. */
    static final float SHARPER = 0.07f, SMITES = 0.14f, POWER = 0.12f;
    /** The same for the push in metres per second, the angle of a sword, the seconds of fire of a weapon and those of an arrow, and the seconds that a crossbow saves. */
    private static final float PUSH = 4, WIDER = 0.2f, FLAMES = 4, QUICKER = 0.2f;
    /** Of the damage, for each level that all that is worn has, and at most. */
    private static final float PROTECTS = 0.02f, MOST_PROTECTED = 0.3f;

    private static final List<Arm> ARMS = List.of(
            new Arm("_sword", 4, 2.4f, (float) Math.PI / 3, 0),
            new Arm("_axe", 4, 2.3f, 0.8f, 5),
            new Arm("_pickaxe", 5, 2.2f, 0.6f, 1),
            new Arm("_shovel", 4, 2.4f, 1.3f, 9),
            new Arm("_hoe", 8, 2.6f, 1.6f, 0),
            new Arm("_spear", 8, 3.8f, 0.35f, 4),
            new Arm("trident", 4, 3.2f, 0.5f, 4),
            new Arm("mace", 12, 2.6f, (float) Math.PI, 10));

    static final Map<String, Toss> TOSSES = new HashMap<>();
    /** Health that food and drinks give, where it is not four for each point of Minecraft. */
    static final Map<String, Float> MEALS = Map.ofEntries(Map.entry("golden_apple", 60f), Map.entry("enchanted_golden_apple", 1000f), Map.entry("golden_carrot", 40f),
            Map.entry("potion", 50f), Map.entry("honey_bottle", 30f), Map.entry("milk_bucket", 15f), Map.entry("rotten_flesh", 6f),
            Map.entry("poisonous_potato", -8f), Map.entry("spider_eye", -10f), Map.entry("pufferfish", -20f), Map.entry("pufferfish_bucket", -20f));

    static {
        blast(60, 3.5f, 8, "tnt", "tnt_minecart", "respawn_anchor", "creeper_spawn_egg");
        blast(90, 4, 10, "end_crystal", "nether_star", "dragon_egg");
        blast(60, 1.5f, 6, "heavy_core", "anvil", "chipped_anvil", "damaged_anvil");
        blast(30, 2.5f, 4, "firework_rocket", "firework_star", "gunpowder");
        blast(8, 3, 12, "wind_charge", "breeze_rod", "water_bucket");
        fire(15, 1.5f, 4, "fire_charge", "blaze_powder", "campfire", "soul_campfire");
        fire(20, 2.5f, 6, "lava_bucket", "dragon_breath");
        fire(10, 0, 4, "torch", "soul_torch", "copper_torch", "flint_and_steel", "blaze_rod", "magma_block", "magma_cream");
        cold(6, 0, 3, "snowball", "ice_ball", "snow_block", "slime_ball", "slime_block", "honey_block");
        cold(12, 0, 5, "ice", "packed_ice", "blue_ice");
        cold(8, 2.5f, 5, "powder_snow_bucket", "cobweb");
        TOSSES.put("ender_pearl", new Toss(5, 0, 0, 0, 0, 0, 0, true));
        TOSSES.put("experience_bottle", new Toss(5, 3, 0, 0, 0, 0, 50, false));
        // Those who come out of their graves are hurt by what heals.
        TOSSES.put("splash_potion", new Toss(40, 3, 0, 0, 0, 40, 0, false));
        TOSSES.put("lingering_potion", new Toss(15, 3.5f, 0, 6, 0, 25, 0, false));
    }

    private static final int[] PRICES = Goods.all().stream().mapToInt(Powers::worth).toArray();

    private Powers() {}

    private static void blast(float damage, float radius, float push, String... names) {
        for (String name : names) TOSSES.put(name, new Toss(damage, radius, push, 0, 0, 0, 0, false));
    }

    private static void fire(float damage, float radius, float seconds, String... names) {
        for (String name : names) TOSSES.put(name, new Toss(damage, radius, 0, seconds, 0, 0, 0, false));
    }

    private static void cold(float damage, float radius, float seconds, String... names) {
        for (String name : names) TOSSES.put(name, new Toss(damage, radius, 0, 0, seconds, 0, 0, false));
    }

    /** The blow of a weapon. Anything else, and nothing, hits like a fist. */
    public static Blow blow(Goods goods) {
        if (goods == null || goods.use != Goods.Use.WEAPON) return FIST;
        if (goods.own != null) return new Blow(goods.damage, 1 / goods.speed, goods.own.reach, (float) Math.toRadians(goods.own.arc / 2), goods.own.push);
        for (Arm arm : ARMS) {
            if (!goods.name().endsWith(arm.ending)) continue;
            return new Blow(goods.damage * arm.power, Math.clamp(0.72f / goods.speed, 0.25f, 1.2f), arm.reach, arm.arc, arm.push);
        }
        return new Blow(goods.damage * 4, Math.clamp(0.72f / goods.speed, 0.25f, 1.2f), 2.4f, 1, 0);
    }

    /** The same with its enchantments, but not what they do only to some. */
    static Blow blow(Ware ware) {
        Blow blow = blow(ware == null ? null : ware.goods());
        if (ware == null || !ware.enchanted()) return blow;
        return new Blow(blow.damage * (1 + SHARPER * ware.level(Enchant.SHARPNESS)), blow.seconds, blow.reach, blow.arc + WIDER * ware.level(Enchant.SWEEPING_EDGE), blow.push + PUSH * ware.level(Enchant.KNOCKBACK));
    }

    /** How much more a weapon hurts one of the dead, or one with many legs. */
    static float against(Ware ware, boolean undead, boolean arthropod) {
        return ware == null ? 1 : 1 + SMITES * ((undead ? ware.level(Enchant.SMITE) : 0) + (arthropod ? ware.level(Enchant.BANE_OF_ARTHROPODS) : 0));
    }

    /** Seconds that whoever is hit with it burns. */
    static float flames(Ware ware) {
        return ware == null ? 0 : FLAMES * ware.level(Enchant.FIRE_ASPECT);
    }

    /** What is left of a wound with these levels of protection. */
    static float protects(int levels) {
        return 1 - Math.min(MOST_PROTECTED, PROTECTS * levels);
    }

    static Toss toss(Ware ware) {
        Toss toss = toss(ware.goods());
        Brew brew = ware.brew();
        if (brew == null || toss.radius <= 0) return toss;
        return new Toss(0, toss.radius, 0, 0, 0, 0, 0, false, brew, share(ware.goods()));
    }

    /** How much of what it has inside reaches somebody: a cloud is wider and weaker. */
    static float share(Goods goods) {
        return switch (goods.name()) {
            case "splash_potion" -> 0.8f;
            case "lingering_potion" -> 0.6f;
            case "tipped_arrow" -> 0.4f;
            default -> 1;
        };
    }

    /** What it does when thrown. A block hurts as much as it is hard, and one that never breaks more than any. */
    public static Toss toss(Goods goods) {
        if (goods.own != null) return new Toss(goods.damage, goods.own.radius, goods.own.push, 0, 0, 0, 0, false);
        Toss toss = TOSSES.get(goods.name());
        if (toss != null) return toss;
        float damage = !goods.block ? 6 : goods.hard < 0 ? 50 : 6 + 4 * Math.min(goods.hard, 8.5f);
        return new Toss(damage, 0, 0, 0, 0, 0, 0, false);
    }

    static boolean isArrow(Goods goods) {
        return goods.name().equals("arrow") || goods.name().equals("spectral_arrow") || goods.name().equals("tipped_arrow");
    }

    /** Seconds between two arrows. */
    static float draw(Goods bow) {
        if (bow.own != null) return 1 / bow.speed;
        return bow.name().equals("crossbow") ? 1.3f : 0.8f;
    }

    static float draw(Ware bow) {
        return Math.max(0.2f, draw(bow.goods()) - QUICKER * bow.level(Enchant.QUICK_CHARGE));
    }

    /** What an own weapon shoots. The power is all in the weapon, whatever flies. */
    static Toss shot(Ware weapon) {
        Toss plain = toss(weapon.goods());
        return new Toss(plain.damage * (1 + POWER * weapon.level(Enchant.POWER)), plain.radius, plain.push + PUSH * weapon.level(Enchant.PUNCH), 5 * weapon.level(Enchant.FLAME), 0, 0, 0, false);
    }

    static Toss arrow(Ware bow, Ware arrow) {
        Toss plain = arrow(bow.goods(), arrow.goods());
        Brew brew = arrow.brew();
        // One of before there was anything inside sets on fire.
        float burn = Math.max(brew == null ? plain.burn : 0, 5 * bow.level(Enchant.FLAME));
        return new Toss(plain.damage * (1 + POWER * bow.level(Enchant.POWER)), 0, plain.push + PUSH * bow.level(Enchant.PUNCH), burn, 0, 0, 0, false, brew, share(arrow.goods()));
    }

    static Toss arrow(Goods bow, Goods arrow) {
        float damage = bow.name().equals("crossbow") ? 40 : 22;
        return new Toss(arrow.name().equals("spectral_arrow") ? damage * 1.25f : damage, 0, 2, arrow.name().equals("tipped_arrow") ? 4 : 0, 0, 0, 0, false);
    }

    /** Health that eating or drinking it gives, or takes when it is less than 0. */
    public static float heal(Goods goods) {
        return goods.own != null ? isMeal(goods) ? goods.own.health : 0 : MEALS.getOrDefault(goods.name(), goods.food * 4f);
    }

    /** The same with what a potion has inside. */
    static float heal(Ware ware) {
        return ware.brew() == null ? heal(ware.goods()) : ware.brew().health;
    }

    /** What food leaves for a while, as in Minecraft. */
    static List<Brew.Dose> doses(Goods goods) {
        if (goods.own != null) return isMeal(goods) ? goods.own.doses() : List.of();
        return switch (goods.name()) {
            case "golden_apple" -> List.of(new Brew.Dose(Status.REGENERATION, 2, 5));
            case "enchanted_golden_apple" -> List.of(new Brew.Dose(Status.REGENERATION, 2, 20), new Brew.Dose(Status.RESISTANCE, 1, 60), new Brew.Dose(Status.FIRE_RESISTANCE, 1, 120));
            case "rotten_flesh" -> List.of(new Brew.Dose(Status.HUNGER, 1, 15));
            case "spider_eye", "poisonous_potato" -> List.of(new Brew.Dose(Status.POISON, 1, 4));
            case "pufferfish", "pufferfish_bucket" -> List.of(new Brew.Dose(Status.POISON, 2, 8), new Brew.Dose(Status.HUNGER, 3, 15));
            default -> List.of();
        };
    }

    /** Mana that drinking it gives. */
    static float mana(Goods goods) {
        return goods.own != null ? isMeal(goods) ? goods.own.mana : 0 : goods.name().equals("milk_bucket") ? 60 : 0;
    }

    private static boolean isMeal(Goods goods) {
        return goods.use == Goods.Use.EAT || goods.use == Goods.Use.DRINK;
    }

    /** What an own item leaves on whoever is hit with it. */
    static List<Brew.Dose> leaves(Goods goods) {
        return goods == null || goods.own == null || isMeal(goods) ? List.of() : goods.own.doses();
    }

    /** Points of armour. Even a pumpkin is better than nothing. */
    public static int armor(Goods goods) {
        if (goods.own != null) return goods.own.armor;
        return goods.use == Goods.Use.WEAR ? Math.max(1, Math.round(goods.armor)) : 0;
    }

    /** The coins that one gives when it is sold, and how good the game takes it for when something falls. */
    public static int price(Goods goods) {
        // Never more than a villager asks for it.
        return goods.own != null ? (int) (goods.own.price / Trades.ASKS) : PRICES[goods.number - 1];
    }

    private static int worth(Goods goods) {
        float price = switch (goods.rarity) {
            case 0 -> 1;
            case 1 -> 8;
            case 2 -> 30;
            default -> 90;
        };
        price += switch (goods.use) {
            case WEAPON -> goods.damage * goods.damage / 3;
            case BOW -> 10;
            case WEAR -> armor(goods) * 2;
            case SHIELD -> 8;
            case TOTEM -> 40;
            case KEY -> 0;
            case EAT, DRINK -> Math.clamp(heal(goods) / 10, 0, 20);
            case THROW -> Math.clamp(goods.hard, 0, 50) / 10 + (toss(goods).radius > 0 ? 3 : 0);
        };
        if (goods.name().contains("netherite")) price += 20;
        else if (goods.name().contains("diamond") || goods.name().contains("emerald")) price += 8;
        else if (goods.name().contains("gold")) price += 2;
        return Math.round(price);
    }
}
