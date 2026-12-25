package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.minecraft.Mobs;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.Skin.Line;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;

/** What the screens say about each item, and how the mobs are called. Their names come from the platform, because only Minecraft has them. */
final class ItemTexts {
    private final Language language;
    /** From {@code minecraft:diamond_sword} or {@code entity.minecraft.zombie} to its name, or null when it is not known. */
    UnaryOperator<String> names = id -> null;

    /** Those of the match on screen, for the names of what they need. */
    Items items = Items.USUAL;

    /** Those of the match on screen, for how its coins and its energy are called. */
    GameRules rules = GameRules.USUAL;

    /** The texts with coins, and the same for coins with another name. In those the number brings the name with it. */
    static final java.util.Map<String, String> COINS = java.util.Map.of("Sells for {0} coins", "Sells for {0}", "Costs {0} coins", "Costs {0}", "Costs {0} coins  -  Left: {1}", "Costs {0}  -  Left: {1}",
            "Pays {0} coins for {1}  -  Left: {2}", "Pays {0} for {1}  -  Left: {2}", "{0}  -  Needs {1} coins", "{0}  -  Needs {1}", "{0}  {1}  -  {2} coins", "{0}  {1}  -  {2}");
    /** The texts with mana, and the same for an energy with another name, which comes after the other values. */
    static final java.util.Map<String, String> MANA = java.util.Map.of("{0} mana", "{0} {1}", "+{0} mana", "+{0} {1}", "+{0} mana each second", "+{0} {1} each second", "Spirit: mana comes back faster", "Spirit: {0} comes back faster",
            "Shoots with your mana", "Shoots with this: {0}", "Gives mana to the players where it breaks", "Gives {0} to the players where it breaks", "Mana for each shot {0}", "{1} for each shot {0}", "Mana {0}", "{1} {0}",
            "Health {0}   Mana {1}   Speed {2}%", "Health {0}   {3} {1}   Speed {2}%");

    /** One of {@link #COINS}. {@code at} says which value is how many. */
    String coins(String text, int at, Object... values) {
        if (rules.coinName.isEmpty()) return language.tr(text, values);
        values[at] = values[at] + " " + language.tr(rules.coinName);
        return language.tr(COINS.get(text), values);
    }

    /** What an item is sold for, or null in a game without coins. */
    String sells(Ware ware) {
        return rules.coins ? coins("Sells for {0} coins", 0, ware.price()) : null;
    }

    /** What they have, such as {@code Coins: 12}. */
    String purse(int coins) {
        return rules.coinName.isEmpty() ? language.tr("Coins: {0}", coins) : language.tr(rules.coinName) + ": " + coins;
    }

    String coins() {
        return language.tr(rules.coinName.isEmpty() ? "Coins" : rules.coinName);
    }

    String energy() {
        return language.tr(rules.energyName.isEmpty() ? "Mana" : rules.energyName);
    }

    /** One of {@link #MANA}. */
    String mana(String text, Object... values) {
        if (rules.energyName.isEmpty()) return language.tr(text, values);
        Object[] all = java.util.Arrays.copyOf(values, values.length + 1);
        all[values.length] = language.tr(rules.energyName);
        return language.tr(MANA.get(text), all);
    }

    ItemTexts(Language language) {
        this.language = language;
    }

    /** The name of its picture for {@link dev.deritu.blockgine.ui.UiPainter#image}. */
    static String icon(Goods goods) {
        return icon(Ware.of(goods));
    }

    /** Those that shine in Minecraft as if they were enchanted. */
    private static final java.util.Set<String> SHINES = java.util.Set.of("enchanted_golden_apple", "enchanted_book", "experience_bottle", "nether_star", "end_crystal", "written_book", "debug_stick");

    /** A potion has the colour of what is inside, and what is enchanted shines. */
    static String icon(Ware ware) {
        return "item:" + (ware.brew() != null ? ware.code() : "" + ware.goods().shown().number) + (ware.enchanted() || SHINES.contains(ware.goods().shown().name()) ? "*" : "");
    }

    /** What its author says of an own item. */
    String says(Goods goods) {
        return language.tr(goods.own.text);
    }

    String name(Goods goods) {
        if (goods.own != null) return language.tr(goods.own.name);
        String name = names.apply(goods.id);
        return name != null && !name.isBlank() ? name : spaced(goods.name());
    }

    private String known(String key, String otherwise) {
        String name = names.apply(key);
        return name != null && !name.isBlank() ? name : otherwise;
    }

    String name(Ware ware) {
        Brew brew = ware.brew();
        return brew == null ? name(ware.goods()) : known("item.minecraft." + ware.goods().name() + ".effect." + brew.kind, name(ware.goods()) + " (" + spaced(brew.kind) + ")");
    }

    private static final String[] NUMERALS = {"", "I", "II", "III", "IV", "V"};

    /** As Minecraft writes it: without its level when there is only one. */
    String enchant(Enchant enchant, int level) {
        String name = known("enchantment.minecraft." + enchant.id, spaced(enchant.id));
        return enchant.most == 1 ? name : name + " " + known("enchantment.level." + level, NUMERALS[Math.clamp(level, 0, 5)]);
    }

    String status(Status status, int level) {
        String name = status == Status.FIRE ? language.tr("On fire") : known("effect.minecraft." + status.id, spaced(status.id));
        return level < 2 ? name : name + " " + NUMERALS[Math.clamp(level, 0, 5)];
    }

    /** The enchantments, or what a potion or some food does and for how long. */
    List<Line> carries(Ware ware) {
        List<Line> lines = new ArrayList<>();
        for (Enchant enchant : ware.enchants()) lines.add(new Line(enchant(enchant, ware.level(enchant)), GuiColors.GRAY));
        Brew brew = ware.brew();
        if (brew != null && brew.health != 0) {
            boolean good = brew.health > 0;
            lines.add(new Line(known(good ? "effect.minecraft.instant_health" : "effect.minecraft.instant_damage", good ? "Instant Health" : "Instant Damage") + (brew.id.equals(brew.kind) ? "" : " II"), good ? GuiColors.BLUE : GuiColors.RED));
        }
        float share = brew == null ? 1 : Powers.share(ware.goods());
        for (Brew.Dose dose : brew == null ? Powers.doses(ware.goods()) : brew.doses) {
            lines.add(new Line(status(dose.status(), dose.level()) + " (" + StatusBar.clock(Math.round(dose.seconds() * share)) + ")", dose.status().harmful ? GuiColors.RED : GuiColors.BLUE));
        }
        for (Brew.Dose dose : Powers.leaves(ware.goods())) {
            lines.add(new Line(language.tr("On hit: {0}", status(dose.status(), dose.level()) + " (" + StatusBar.clock(Math.round(dose.seconds())) + ")"), GuiColors.BLUE));
        }
        return lines;
    }

    /** The title of the window of a villager. */
    String merchant(Merchant merchant) {
        String[] levels = {"Novice", "Apprentice", "Journeyman", "Expert", "Master"};
        return profession(merchant.profession) + " - " + known("merchant.level." + merchant.level, levels[merchant.level - 1]);
    }

    String profession(String profession) {
        return known("entity.minecraft.villager." + profession, spaced(profession));
    }

    String trades() {
        return known("merchant.trades", "Trades");
    }

    String enchant() {
        return known("container.enchant", "Enchant");
    }

    /** What the table lets see of an offer. */
    String clue(String enchant) {
        return known("container.enchant.clue", "%s . . . ?").replace("%s", enchant).replace("%1$s", enchant);
    }

    String lapis(int many) {
        return many == 1 ? known("container.enchant.lapis.one", "1 Lapis Lazuli") : known("container.enchant.lapis.many", "%s Lapis Lazuli").replace("%s", "" + many).replace("%1$s", "" + many);
    }

    /** One of {@link Mobs#names}. Minecraft gives no name to each of its looks, so what makes it different goes after it. */
    String mob(String mob) {
        String kind = Mobs.kind(mob), name = names.apply("entity.minecraft." + kind);
        if (name == null || name.isBlank()) return spaced(mob);
        return mob.equals(kind) ? name : name + " (" + (mob.startsWith(kind + "_") ? mob.substring(kind.length() + 1) : mob).replace('_', ' ') + ")";
    }

    String theme(Theme theme) {
        String name = theme.title.startsWith("biome.") ? names.apply(theme.title) : null;
        return name != null && !name.isBlank() ? name : theme.title.startsWith("biome.") ? spaced(theme.id) : language.tr(theme.title);
    }

    private static String spaced(String name) {
        return Character.toUpperCase(name.charAt(0)) + name.substring(1).replace('_', ' ');
    }

    String does(Goods goods) {
        return switch (goods.use) {
            case WEAPON -> language.tr("Hits what is in front of you");
            case BOW -> goods.own == null ? language.tr("Shoots the arrows of the bag") : shoots(goods.own);
            case KEY -> goods.own.near.isEmpty() ? language.tr("Use it in the hand") : language.tr("Use it in the hand, next to {0}", goods.own.near);
            case THROW -> thrown(goods);
            case EAT, DRINK -> Drops.isThrown(goods) ? thrown(goods) : Powers.heal(goods) < 0 ? language.tr("Bad food: it hurts")
                    : goods.use == Goods.Use.EAT ? language.tr("Gives back health when you eat it") : language.tr("Helps you when you drink it");
            case WEAR -> goods.name().equals("elytra") ? language.tr("Brings you back when you fall into a hole") : language.tr("Protects you while you wear it");
            case SHIELD -> language.tr("Stops part of the blows from the front, in the offhand");
            case TOTEM -> language.tr("Saves your life once");
        };
    }

    private String shoots(GameItem weapon) {
        if (weapon.ammo.isEmpty()) return weapon.cost > 0 ? mana("Shoots with your mana") : language.tr("Shoots without anything else");
        Goods ammo = items.find(weapon.ammo);
        return language.tr("Shoots with this of the bag: {0}", ammo == null ? weapon.ammo : name(ammo));
    }

    String does(Ware ware) {
        Brew brew = ware.brew();
        if (brew == null || !Drops.isThrown(ware.goods()) || Powers.isArrow(ware.goods())) return does(ware.goods());
        if (brew.health > 0) return language.tr("Heals the players and hurts the undead where it breaks");
        return brew.harmful() ? language.tr("Reaches the enemies where it breaks") : language.tr("Reaches the players where it breaks");
    }

    private String thrown(Goods goods) {
        Powers.Toss toss = Powers.toss(goods);
        if (toss.pearl()) return language.tr("Takes you where it lands");
        if (toss.heal() > 0) return language.tr("Heals the players and hurts the enemies where it breaks");
        if (toss.mana() > 0 && rules.energy) return mana("Gives mana to the players where it breaks");
        if (toss.burn() > 0) return language.tr("Sets the enemies on fire");
        if (toss.chill() > 0) return language.tr("Makes the enemies slow");
        if (toss.radius() > 0) return language.tr("Reaches everything near where it lands");
        if (Powers.isArrow(goods)) return language.tr("For a bow, or to throw");
        return goods.block ? language.tr("A block to throw: the harder it is, the more it hurts") : language.tr("Something to throw");
    }

    /** What it really does in the match, before the upgrades. */
    List<String> numbers(Ware ware) {
        Goods goods = ware.goods();
        // What is inside of a potion says it all.
        if (ware.brew() != null && !Powers.isArrow(goods)) return ware.brew().health > 0 && !Drops.isThrown(goods) ? List.of(language.tr("Health {0}", number(ware.brew().health))) : List.of();
        if (goods.own != null) return numbers(goods, ware);
        return switch (goods.use) {
            case WEAPON -> {
                Powers.Blow blow = Powers.blow(ware);
                yield List.of(language.tr("Damage {0}  -  Blows per second {1}", number(blow.damage()), number(1 / blow.seconds())));
            }
            case THROW -> List.of(language.tr("Damage {0}", number(Powers.toss(goods).damage())));
            case EAT, DRINK -> List.of(Drops.isThrown(goods) ? language.tr("Damage {0}", number(Powers.toss(goods).damage())) : language.tr("Health {0}", number(Powers.heal(goods))));
            case WEAR -> List.of(language.tr("Armor {0}", Powers.armor(goods)));
            case BOW, SHIELD, TOTEM, KEY -> List.of();
        };
    }

    /** The same for an own item: only what its author gave it. */
    private List<String> numbers(Goods goods, Ware ware) {
        GameItem own = goods.own;
        List<String> all = new ArrayList<>();
        switch (goods.use) {
            case WEAPON -> all.add(language.tr("Damage {0}  -  Blows per second {1}", number(Powers.blow(ware).damage()), number(goods.speed)));
            case BOW -> {
                all.add(language.tr("Damage {0}  -  Shots per second {1}", number(Powers.shot(ware).damage()), number(1 / Powers.draw(ware))));
                if (own.cost > 0) all.add(mana("Mana for each shot {0}", number(own.cost)));
            }
            case THROW -> all.add(language.tr("Damage {0}", number(goods.damage)));
            case EAT, DRINK -> {
                if (own.health != 0) all.add(language.tr("Health {0}", number(own.health)));
                if (own.mana > 0) all.add(mana("Mana {0}", number(own.mana)));
            }
            case WEAR -> {
                if (own.armor > 0) all.add(language.tr("Armor {0}", own.armor));
                if (own.health > 0) all.add(language.tr("Health {0}", "+" + number(own.health)));
                if (own.pace != 1) all.add(language.tr("Speed {0}%", Math.round(own.pace * 100)));
            }
            case SHIELD, TOTEM, KEY -> { }
        }
        return all;
    }

    private static String number(float value) {
        return Math.abs(value - Math.round(value)) < 0.05f ? "" + Math.round(value) : String.format(Locale.ROOT, "%.1f", value);
    }

    /** Those with the text in the name or in the id. {@code use} is null for any. */
    List<Goods> find(String text, Goods.Use use) {
        return find(text, use == null ? Goods.all() : Goods.all().stream().filter(goods -> goods.use == use).toList());
    }

    List<Goods> find(String text, List<Goods> among) {
        String wanted = plain(text);
        return among.stream().filter(goods -> plain(name(goods)).contains(wanted) || plain(goods.name()).contains(wanted)).toList();
    }

    /** Without capitals or accents, which few people write in a search. */
    private static String plain(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replace('_', ' ').strip();
    }

    /** What a victory in a game says. */
    String cleared(String game, int coins) {
        if (rules.coins && rules.coinName.isEmpty()) return language.tr(DepthsApp.CLEARED).replace("{player.coins}", "" + coins).replace("{game.title}", game);
        return language.tr("You cleared {game.title}.").replace("{game.title}", game) + (rules.coins ? "  " + purse(coins) : "");
    }
}
