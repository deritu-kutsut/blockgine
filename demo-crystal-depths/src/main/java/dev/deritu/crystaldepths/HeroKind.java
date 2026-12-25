package dev.deritu.crystaldepths;

import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.List;

/**
 * A kind of hero: its values, what it begins with and what it can do. In the depths there are those of {@link #ALL}. A level of the editor offers the
 * ones that it has among its objects, and without any everybody is the first of all, as before there were kinds. Its name is what a save remembers.
 */
public final class HeroKind extends Component {
    static final int MOST = 8, MAX_NAME = 24, MAX_TEXT = 120;

    public String name = "Adventurer", text = "";
    /** The item of Minecraft that stands for it. */
    public String item = "minecraft:stone_sword";
    public float health = 100, mana = 100;
    /** Mana that comes back in each second. */
    public float recovery = 6;
    /** Next to the usual: how fast they walk, and how much their blows and what they shoot or throw hurt. */
    public float speed = 1, blows = 1, shots = 1;
    /** Those of {@link Ability} or of the game, or nothing. */
    public String first = "spin", second = "";
    /** Items of Minecraft or of the game, with commas and how many of each. What can be worn is put on. */
    public String carries = "stone_sword, bread 3";
    /** Where the names of its abilities are looked for. */
    private transient OwnAbilities abilities = OwnAbilities.USUAL;

    private static final String MANA = "Fire and tricks, for as long as the mana lasts";
    /** Those of the depths. The first one is the hero that there always was, and its values do not change. */
    static final List<HeroKind> ALL = List.of(
            made("Adventurer", "A bit of everything. The hero of always", "stone_sword", 100, 1, 100, 6, 1, 1, Ability.SPIN, null, "stone_sword, bread 3"),
            made("Warrior", "Jumps into the middle of them, and hits hard", "iron_axe", 120, 1, 80, 5, 1.1f, 0.8f, Ability.LEAP, Ability.CRY, "stone_axe, bread 3"),
            made("Ranger", "Quick and weak. Better from far away", "bow", 85, 1.1f, 100, 7, 0.8f, 1.3f, Ability.VOLLEY, Ability.RETREAT, "bow, arrow 64, arrow 64, stone_sword, bread 3"),
            made("Mage", MANA, "blaze_powder", 80, 1, 140, 10, 0.7f, 1, Ability.FIREBALL, Ability.BLINK, "golden_sword, bread 3"),
            made("Guardian", "Slow, with a shield. Keeps the others alive", "shield", 130, 0.9f, 90, 6, 0.9f, 0.7f, Ability.BASH, Ability.STAND, "stone_sword, shield, bread 3"));

    /** What it says in a game with other rules, where it may have nothing called mana. */
    String text(GameRules rules) {
        return !MANA.equals(text) || rules.energy && rules.energyName.isEmpty() ? text : "Fire and tricks";
    }

    static HeroKind made(String name, String text, String item, float health, float speed, float mana, float recovery, float blows, float shots, Ability first, Ability second, String start) {
        HeroKind kind = new HeroKind();
        kind.name = name;
        kind.text = text;
        kind.item = "minecraft:" + item;
        kind.health = health;
        kind.speed = speed;
        kind.mana = mana;
        kind.recovery = recovery;
        kind.blows = blows;
        kind.shots = shots;
        kind.first = first == null ? "" : first.id;
        kind.second = second == null ? "" : second.id;
        kind.carries = start;
        return kind;
    }

    /** The one that is chosen when nobody chooses. */
    static HeroKind usual() {
        return ALL.getFirst();
    }

    /** What players can be in this level, with values that a match can stand. There is always one at least. {@code depths}: it is one of the depths. */
    static List<HeroKind> of(Scene level, boolean depths) {
        List<HeroKind> kinds = new ArrayList<>();
        OwnAbilities abilities = OwnAbilities.of(level);
        for (HeroKind made : level.all(HeroKind.class)) {
            HeroKind kind = made.checked(abilities);
            if (kinds.size() < MOST && find(kinds, kind.name) == null) kinds.add(kind);
        }
        GameRules rules = GameRules.of(level);
        List<HeroKind> all = !kinds.isEmpty() ? kinds : depths ? ALL : List.of(usual());
        // Those of the depths are known by being this same list.
        return rules.usual() ? all : all.stream().map(rules::of).toList();
    }

    static HeroKind find(List<HeroKind> kinds, String name) {
        for (HeroKind kind : kinds) if (kind.name.equals(name)) return kind;
        return null;
    }

    /** Where that one is, or 0. */
    static int index(List<HeroKind> kinds, String name) {
        HeroKind kind = find(kinds, name);
        return kind == null ? 0 : kinds.indexOf(kind);
    }

    /** A copy with values that are possible, because the file may say anything. */
    HeroKind checked() {
        return checked(abilities);
    }

    /** The same with the abilities of a game. One that is not there any more is nothing. */
    HeroKind checked(OwnAbilities abilities) {
        HeroKind usual = new HeroKind(), kind = new HeroKind();
        Skill first = abilities.find(this.first), second = abilities.find(this.second);
        kind.abilities = abilities;
        String called = shorter(name, MAX_NAME);
        kind.name = called.isEmpty() ? usual.name : called;
        kind.text = shorter(text, MAX_TEXT);
        Goods picture = Goods.of(Foe.text(item).strip());
        kind.item = picture == null ? usual.item : picture.id;
        kind.health = Foe.limit(health, 1, 1000, usual.health);
        kind.mana = Foe.limit(mana, 0, 1000, usual.mana);
        kind.recovery = Foe.limit(recovery, 0, 100, usual.recovery);
        kind.speed = Foe.limit(speed, 0.3f, 2, usual.speed);
        kind.blows = Foe.limit(blows, 0, 10, usual.blows);
        kind.shots = Foe.limit(shots, 0, 10, usual.shots);
        kind.first = first == null ? "" : first.id();
        kind.second = second == null || second == first ? "" : second.id();
        kind.carries = Foe.text(carries);
        return kind;
    }

    static String shorter(String text, int most) {
        String plain = Foe.text(text).replaceAll("\\p{Cntrl}+", " ").strip();
        return plain.length() <= most ? plain : plain.substring(0, most).strip();
    }

    Skill first() {
        return abilities.find(first);
    }

    Skill second() {
        return abilities.find(second);
    }

    /** Those that a hero of its match may have. */
    OwnAbilities abilities() {
        return abilities;
    }

    /** The one of the first button, or of the second. */
    Skill ability(int slot) {
        return slot == 0 ? first() : second();
    }

    /** What {@link #carries} says, one by one. One that does not exist counts as nothing. */
    List<Items.Thing> things(Items items) {
        return items.list(carries);
    }

    /** What it carries at the beginning. {@code sword}: with the one of the chest, for levels that give it and for whoever comes when it is open. */
    Bag bag(boolean sword, Items items) {
        if (carries.equals(usual().carries)) return Bag.start(sword, items);
        Bag bag = new Bag(items);
        if (sword) bag.add(Goods.of("diamond_sword"), 1);
        for (Items.Thing thing : things(items)) {
            if (thing.goods() == null) continue;
            int worn = Bag.wornSlot(thing.goods()), free = bag.free();
            if (free < 0 || bag.add(thing.goods(), thing.many()) == 0) continue;
            if (worn >= 0 && bag.at(worn) == null) bag.move(free, worn);
        }
        return bag;
    }
}
