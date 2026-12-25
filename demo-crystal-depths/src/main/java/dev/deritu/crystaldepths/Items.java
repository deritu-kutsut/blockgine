package dev.deritu.crystaldepths;

import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The items of one game: all those of Minecraft and its own. Whatever turns a name or a number into an item asks here, and {@link #find} is the only
 * place that knows what a name means. {@link Goods#of} and {@link Goods#at} know only those of Minecraft.
 *
 * <p>An own item has a number from {@link #FIRST}, its place in the level, which only means something in that match. A save has its name.
 */
public final class Items {
    static final int MOST = 200, FIRST = 100_000;
    /** What the whole name of an own item begins with. */
    static final String OWN = "own:";
    private static final String MINECRAFT = "minecraft:";
    /** Those of a game that has none of its own. */
    static final Items USUAL = new Items(List.of(), Orders.BAG);
    /** Kinds of thing that one text may name, see {@link #list}. */
    private static final int MOST_LISTED = 9;

    private final List<Goods> own = new ArrayList<>();
    private final Map<String, Goods> byKey = new LinkedHashMap<>();

    /** How many places the bag of a hero has in this game, see {@link GameRules#slots}. */
    final int slots;

    private Items(List<GameItem> made, int slots) {
        this.slots = slots;
        for (GameItem each : made) {
            GameItem item = each.checked();
            String key = key(item.name);
            // Of two with the same name the first one counts, and the check says so.
            if (key.isEmpty() || byKey.containsKey(key) || own.size() == MOST) continue;
            Goods goods = new Goods(FIRST + own.size(), OWN + key, item);
            own.add(goods);
            byKey.put(key, goods);
        }
    }

    static Items of(List<GameItem> made) {
        return of(made, Orders.BAG);
    }

    private static Items of(List<GameItem> made, int slots) {
        return made.isEmpty() && slots == Orders.BAG ? USUAL : new Items(made, slots);
    }

    /** Those of a level as a match gets it, or of the document with the items of a game. */
    static Items of(Scene level) {
        return level == null ? USUAL : of(level.all(GameItem.class), GameRules.of(level).slots);
    }

    /** A name as the saves have it: small letters, and one word. Two names that give the same are the same. Empty when nothing is left of it. */
    static String key(String name) {
        return Foe.text(name).strip().toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", "_").replaceAll("^_+|_+$", "");
    }

    /** Whether it can be the number of an own item of some game. */
    public static boolean isOwn(int number) {
        return number >= FIRST && number < FIRST + MOST;
    }

    /** Null when nothing is called like that. The own ones go first, and with {@code minecraft:} or {@code own:} before the name it is only one of those. */
    Goods find(String name) {
        String said = Foe.text(name).strip();
        if (said.isEmpty()) return null;
        if (said.startsWith(MINECRAFT)) return Goods.of(said);
        if (said.startsWith(OWN)) return byKey.get(key(said.substring(OWN.length())));
        Goods goods = byKey.get(key(said));
        return goods != null ? goods : Goods.of(said);
    }

    /** By {@link Goods#number}. Null for 0 and for any other number that is not of an item here. */
    Goods at(int number) {
        return isOwn(number) ? number - FIRST < own.size() ? own.get(number - FIRST) : null : Goods.at(number);
    }

    /** Those that somebody made, in their order. */
    List<Goods> own() {
        return Collections.unmodifiableList(own);
    }

    /** From {@link Ware#code}, or null. */
    Ware ware(String code) {
        int point = code.indexOf('.');
        Goods goods = at(Ware.number(point < 0 ? code : code.substring(0, point)));
        return goods == null ? null : new Ware(goods, point < 0 ? 0 : Math.max(0, Ware.number(code.substring(point + 1))));
    }

    /** What an entity is whose type begins with {@code prefix}, or null. */
    Ware ware(String type, String prefix) {
        return type.startsWith(prefix) ? ware(type.substring(prefix.length())) : null;
    }

    /** The own item that such a type has or a hand holds by its number, as the pictures and the sounds know it: the one of Minecraft that it looks like. */
    Goods shown(int number) {
        Goods goods = at(number);
        return goods == null ? null : goods.shown();
    }

    /** A look with only items of Minecraft, for what draws and is heard. */
    Look shown(Look look) {
        if (own.isEmpty() || look == null) return look;
        return new Look(number(look.held()), number(look.head()), number(look.chest()), number(look.legs()), number(look.feet()), number(look.offhand()), look.enchanted(), look.kind());
    }

    private int number(int number) {
        Goods goods = shown(number);
        return goods == null ? 0 : goods.number;
    }

    /** One that does not exist has no goods. */
    record Thing(Goods goods, int many, String said) {}

    /** Several items and how many of each, as {@code own sword, bread 3}. */
    List<Thing> list(String text) {
        List<Thing> things = new ArrayList<>();
        for (String part : Foe.text(text).split(",")) {
            String said = part.strip();
            if (said.isEmpty()) continue;
            if (things.size() == MOST_LISTED) break;
            // The name may have spaces and end in a number itself.
            Goods goods = find(said);
            int many = 1, space = said.lastIndexOf(' ');
            if (goods == null && space > 0) {
                many = Ware.number(said.substring(space + 1));
                goods = many < 1 ? null : find(said.substring(0, space));
            }
            things.add(new Thing(goods, goods == null ? 0 : Math.min(many, goods.stack), said));
        }
        return things;
    }
}
