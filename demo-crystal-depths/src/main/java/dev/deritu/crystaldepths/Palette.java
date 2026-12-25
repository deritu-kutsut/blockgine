package dev.deritu.crystaldepths;

import dev.deritu.blockgine.logic.ParticleEmitter;
import dev.deritu.blockgine.render.LightRig;
import dev.deritu.blockgine.render.Particles.Kind;
import dev.deritu.blockgine.ui.GuiColors;

/** The colours of Minecraft that the effects use: those of its texts, its dyes and its particles. */
final class Palette {
    static final int WHITE = GuiColors.WHITE, RED = GuiColors.RED, GOLD = GuiColors.GOLD, YELLOW = GuiColors.YELLOW, GREEN = GuiColors.GREEN, AQUA = GuiColors.AQUA, LIGHT_PURPLE = GuiColors.LIGHT_PURPLE;
    static final int RED_DYE = 0xFFB02E26, LIME_DYE = 0xFF80C71F, LIGHT_BLUE_DYE = 0xFF3AB3DA;
    static final int AMETHYST = 0xFFB38EF3, WATER = 0xFF3F76E4, HEALING = 0xFFF82423;
    /** From common to epic. */
    static final int[] RARITY = {WHITE, YELLOW, AQUA, LIGHT_PURPLE};
    /** Might, vigor and spirit. */
    static final int[] SHRINES = {RED_DYE, LIME_DYE, LIGHT_BLUE_DYE};

    static final Kind CRIT = own("crit", 1), MAGIC_CRIT = new Kind("enchanted_hit", 0xFF2E7A99, 0xFF4DCCFF, 1), DAMAGE = own("damage_indicator", 1), HEART = own("heart", 1),
            SWEEP = new Kind("sweep_attack", 0xFFC8C8C8, WHITE, 1), SMOKE = new Kind("smoke", 0xFF262626, 0xFF595959, 0), POOF = new Kind("poof", 0xFFB3B3B3, WHITE, 0.4f),
            EXPLOSION = new Kind("explosion", 0xFF999999, WHITE, 1), PORTAL = new Kind("portal", 0xFF5C1F66, 0xFFE64DFF, 1), WITCH = new Kind("witch", 0xFF5C005C, 0xFFD900D9, 1),
            TOTEM_GREEN = new Kind("totem_of_undying", 0xFF1A6600, 0xFF4DB333, 1), TOTEM_YELLOW = new Kind("totem_of_undying", 0xFF999900, 0xFFCCE633, 1), CRYSTAL = glitter(AMETHYST),
            SONIC = own("sonic_boom", 1), BREATH = new Kind("dragon_breath", 0xFFB700D2, 0xFFDF00F9, 1), SOUL = own("sculk_soul", 1), FLAME = own("flame", 1), HAPPY = own("happy_villager", 1), ENCHANT = own("enchant", 1);

    private Palette() {}

    /** One with the colours of its picture. */
    private static Kind own(String sprite, float glow) {
        return new Kind(sprite, WHITE, WHITE, glow);
    }

    static Kind glitter(int color) {
        return new Kind("end_rod", color, color, 1);
    }

    /** The swirls of a potion. */
    static Kind swirl(int color) {
        return new Kind("effect", color, color, 1);
    }

    static void tint(ParticleEmitter emitter, int color) {
        emitter.red = (color >> 16 & 255) / 255f;
        emitter.green = (color >> 8 & 255) / 255f;
        emitter.blue = (color & 255) / 255f;
    }

    /** A lamp that lights a white wall with one of the colours. */
    static LightRig.Point light(float x, float y, float z, float radius, int color, float strength) {
        return new LightRig.Point(x, y, z, radius, linear(color >> 16) * strength, linear(color >> 8) * strength, linear(color) * strength);
    }

    private static float linear(int channel) {
        return (float) Math.pow((channel & 255) / 255f, 2.2);
    }
}
