package dev.deritu.crystaldepths;

import dev.deritu.blockgine.net.EntityState;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** How the bot plays a hero that is not the one of always: when to use what it can do, and from how far. It knows only what the numbers of the player say. */
final class BotSkills {
    /** What to do in this tick. {@code away} is how far it wants to be from the enemy, or 0 for as close as a blow needs, {@code back} says to step away from it, and {@code flees} to look the other way too. */
    record Plan(int buttons, float away, boolean back, boolean flees) {}

    static final Plan NOTHING = new Plan(0, 0, false, false);
    private static final float SHOOTS = 9, CLOSE = 3.5f;
    /** What each one takes first. The rest goes as it comes. */
    private static final List<Boon> SHOOTER = List.of(Boon.STEADY_HAND, Boon.MASTERY, Boon.CLARITY, Boon.VITALITY, Boon.SWIFTNESS, Boon.HASTE), CASTER = List.of(Boon.MASTERY, Boon.CLARITY, Boon.VITALITY, Boon.RESERVE, Boon.HASTE),
            FIGHTER = List.of(Boon.STRONG_ARM, Boon.VITALITY, Boon.THICK_SKIN, Boon.DRAIN, Boon.MASTERY, Boon.SWIFTNESS);

    private BotSkills() {}

    /** The slot at hand of a bow with something to shoot, for a hero that shoots better than it hits, or -1. */
    static int bow(Map<String, Float> stats) {
        if (!has(stats, Ability.VOLLEY)) return -1;
        boolean arrows = false;
        for (int slot = 0; slot < Orders.BAG && !arrows; slot++) arrows = DepthsBot.at(stats, slot, Items.USUAL) != null && Powers.isArrow(DepthsBot.at(stats, slot, Items.USUAL));
        for (int slot = 0; slot < Orders.HANDS && arrows; slot++) if (DepthsBot.at(stats, slot, Items.USUAL) != null && DepthsBot.at(stats, slot, Items.USUAL).use == Goods.Use.BOW) return slot;
        return -1;
    }

    /** The mana that there is for the abilities. In a game without energy they are free, which its rules say to everybody. */
    private static float mana(GameRules rules, Map<String, Float> stats) {
        return rules.energy ? stats.getOrDefault("mana", 0f) : Float.POSITIVE_INFINITY;
    }

    /** The button of an ability of a game that is good for something now, or 0. {@code far} are the metres to the enemy, or less than 0 when nobody is there. */
    static int own(OwnAbilities all, GameRules rules, Map<String, Float> stats, float far, int near) {
        float health = stats.getOrDefault("health", 100f) / Math.max(1, stats.getOrDefault("maxHealth", 100f)), mana = mana(rules, stats);
        for (int slot = 0; slot < 2; slot++) {
            if (!(PlayerMotion.Skills.ability(all, stats, slot) instanceof GameAbility ability) || PlayerMotion.Skills.resting(stats, slot) > 0 || mana < ability.cost()) continue;
            boolean hurts = false, helps = false;
            for (GameAbility.Effect effect : ability.does) {
                hurts |= !effect.friendly() && effect.does() != GameAbility.Does.SIGNAL && effect.does() != GameAbility.Does.CALL;
                helps |= switch (effect.does()) {
                    case HEAL -> health < 0.6f;
                    case SHIELD -> near > 0 && health < 0.9f;
                    case CALL -> near > 0;
                    case STATUS -> effect.friendly() && near > 0;
                    default -> false;
                };
            }
            if (helps || hurts && far >= 0 && reaches(ability, far)) return slot == 0 ? CrystalDepthsGame.SPIN : CrystalDepthsGame.SECOND;
        }
        return 0;
    }

    /** Whether it gets to an enemy that far ahead. */
    private static boolean reaches(GameAbility ability, float far) {
        return switch (ability.shape()) {
            case AROUND -> far < ability.radius;
            case AHEAD, LINE, THROWN -> far < ability.range * 0.9f;
            case POINTER -> far < ability.range;
            case DASH -> ability.back ? far < 2 : far > 1 && far < ability.range;
            case LEAP -> ability.back ? far < 2 : Math.abs(far - ability.range) < ability.radius + 0.3f;
            case BLINK -> Math.abs(far - ability.range) < ability.radius + 0.3f;
        };
    }

    private static boolean has(Map<String, Float> stats, Ability ability) {
        return PlayerMotion.Skills.ability(OwnAbilities.USUAL, stats, 0) == ability || PlayerMotion.Skills.ability(OwnAbilities.USUAL, stats, 1) == ability;
    }

    /** The button of an ability that can be used now, or 0. */
    private static int ready(GameRules rules, Map<String, Float> stats, Ability ability) {
        for (int slot = 0; slot < 2; slot++) {
            if (PlayerMotion.Skills.ability(OwnAbilities.USUAL, stats, slot) == ability && PlayerMotion.Skills.resting(stats, slot) == 0 && mana(rules, stats) >= ability.cost) return slot == 0 ? CrystalDepthsGame.SPIN : CrystalDepthsGame.SECOND;
        }
        return 0;
    }

    /** {@code far} are the metres to the enemy, and {@code sees} says that nothing solid is between. */
    static Plan plan(OwnAbilities all, GameRules rules, Map<String, Float> stats, EntityState me, EntityState enemy, float far, boolean sees, Collection<EntityState> entities) {
        if (!sees || !stats.containsKey("ability1") && !stats.containsKey("ability2")) return NOTHING;
        int near = 0;
        for (EntityState e : entities) if (DepthsBot.enemy(e) && !e.animation().equals("sleep") && Math.hypot(e.x() - me.x(), e.z() - me.z()) < 4.5f) near++;
        boolean boss = stats.getOrDefault("boss", -1f) >= 0, weak = stats.getOrDefault("health", 100f) < stats.getOrDefault("maxHealth", 100f) * 0.55f;
        int buttons = 0;
        if (near >= 2 || boss && far < 5) buttons |= ready(rules, stats, Ability.CRY);
        if ((near >= 2 || boss && far < 5) && weak) buttons |= ready(rules, stats, Ability.STAND);
        if (far > 2.5f && far < 7) buttons |= ready(rules, stats, Ability.LEAP);
        if (far > 1.5f && far < 5) buttons |= ready(rules, stats, Ability.BASH);
        if (far < SHOOTS) buttons |= ready(rules, stats, Ability.FIREBALL) | ready(rules, stats, Ability.VOLLEY);
        if (far < 2.2f) buttons |= ready(rules, stats, Ability.RETREAT);
        if (far < 3 && weak && near >= 1 && ready(rules, stats, Ability.BLINK) != 0) return new Plan(ready(rules, stats, Ability.BLINK), 0, false, true);
        if (buttons == 0) buttons = own(all, rules, stats, far, near + (boss && far < 8 ? 1 : 0));
        // One thing at a time.
        buttons = Integer.lowestOneBit(buttons);
        boolean bow = bow(stats) >= 0 && DepthsBot.slot(stats, "held") == bow(stats), burns = has(stats, Ability.FIREBALL);
        if (!bow && !burns) return new Plan(buttons, 0, false, false);
        boolean ammo = bow || mana(rules, stats) > Ability.FIREBALL.cost * 0.6f;
        if (!ammo) return new Plan(buttons, 0, false, false);
        return new Plan(buttons == 0 && bow && far < SHOOTS ? CrystalDepthsGame.ATTACK : buttons == 0 && far < 2 ? CrystalDepthsGame.ATTACK : buttons, 7, far < CLOSE, false);
    }

    /** Which improvement to take, as an order, or 0. */
    static int boon(Map<String, Float> stats) {
        List<Boon> offer = Growth.offered(stats);
        if (offer.isEmpty()) return 0;
        List<Boon> wants = has(stats, Ability.VOLLEY) ? SHOOTER : has(stats, Ability.FIREBALL) ? CASTER : FIGHTER;
        int best = 0;
        for (int i = 1; i < offer.size(); i++) if (place(wants, offer.get(i)) < place(wants, offer.get(best))) best = i;
        return Orders.order(Orders.BOON, best, Growth.chosen(stats));
    }

    private static int place(List<Boon> wants, Boon boon) {
        int place = wants.indexOf(boon);
        return place < 0 ? wants.size() : place;
    }
}
