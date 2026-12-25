package dev.deritu.crystaldepths;

/**
 * What everybody sees of a player: what is in the hand and what is worn, by {@link Goods#number}. It travels as the type of the
 * entity, so it is only sent when it changes. {@code enchanted} has a bit for each of the six, from 1 for the hand, and those shine. {@code kind} is
 * the place of the {@link HeroKind} among those of the match. Items on the floor are {@link #DROP} and those in the air {@link #THROWN}, with {@link Ware#code} after it.
 */
public record Look(int held, int head, int chest, int legs, int feet, int offhand, int enchanted, int kind) {
    public static final String HERO = "hero:", DROP = "goods:", THROWN = "thrown:";
    /** Of a {@link GameAbility}: a circle that stays, with its number, and somebody that it called, with the name of the mob. */
    static final String ZONE = "zone:", ALLY = "ally:";
    /** The events of one, with its number: that it is about to happen, that it does, and that it reaches a place. */
    static final String PREPARES = "ability before:", CASTS = "ability:", LANDS = "ability at:";

    /** With nothing enchanted. */
    public Look(int held, int head, int chest, int legs, int feet, int offhand) {
        this(held, head, chest, legs, feet, offhand, 0, 0);
    }

    Look(int held, int head, int chest, int legs, int feet, int offhand, int enchanted) {
        this(held, head, chest, legs, feet, offhand, enchanted, 0);
    }

    Look of(int kind) {
        return kind == this.kind ? this : new Look(held, head, chest, legs, feet, offhand, enchanted, kind);
    }

    public String type() {
        return HERO + held + "." + head + "." + chest + "." + legs + "." + feet + "." + offhand + (enchanted == 0 && kind == 0 ? "" : "." + enchanted) + (kind == 0 ? "" : "." + kind);
    }

    /** Null when it is not a player. A server may send anything: numbers of nothing are 0. */
    public static Look of(String type) {
        if (!type.startsWith(HERO)) return null;
        String[] parts = type.substring(HERO.length()).split("\\.", -1);
        int[] numbers = new int[6];
        for (int i = 0; i < numbers.length && i < parts.length; i++) numbers[i] = number(parts[i]);
        return new Look(numbers[0], numbers[1], numbers[2], numbers[3], numbers[4], numbers[5], parts.length > 6 ? Math.max(0, Ware.number(parts[6])) & 63 : 0,
                parts.length > 7 ? Math.clamp(Ware.number(parts[7]), 0, HeroKind.MOST - 1) : 0);
    }

    /** The item of Minecraft of a type that begins with {@code prefix}, or null. */
    public static Goods goods(String type, String prefix) {
        Ware ware = ware(type, prefix);
        return ware == null ? null : ware.goods();
    }

    /** The same with what it carries. */
    static Ware ware(String type, String prefix) {
        return Items.USUAL.ware(type, prefix);
    }

    private static int number(String text) {
        try {
            int number = Integer.parseInt(text);
            // The own ones only mean something in their match: {@link Items#shown} is for what draws them.
            return Goods.at(number) == null && !Items.isOwn(number) ? 0 : number;
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
