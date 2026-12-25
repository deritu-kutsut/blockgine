package dev.deritu.crystaldepths;

import dev.deritu.blockgine.ui.GuiColors;

/** How what matters in a match is painted: with the colours of Minecraft, or with some that everybody can tell apart. Friend and enemy never depend only on red and green there. */
final class Sight {
    /** Each player has the same one in all the screens. White is the own one on the map, and the one of danger is for those on the floor. */
    private static final int[] PLAYERS = {GuiColors.AQUA, GuiColors.GOLD, GuiColors.LIGHT_PURPLE, GuiColors.GREEN, GuiColors.YELLOW, GuiColors.BLUE};
    /** They differ in how light they are too, not only in their hue. */
    private static final int[] SAFE_PLAYERS = {0xFF56B4E9, 0xFFF0E442, 0xFFCC79A7, 0xFF009E73, 0xFF6F4FE8, 0xFFBBBBBB};
    private static final int SAFE_DANGER = 0xFFFE6100, SAFE_FILL = 0xFFDC3F00, SAFE_FRIEND = 0xFF56B4E9;

    boolean contrast, safe;
    /** From 0 to 1. */
    float shake = 1, flash = 1;
    /** Whether plants move in the wind. */
    boolean sways = true;

    void set(Comfort comfort) {
        contrast = comfort.contrast;
        safe = comfort.safe;
        shake = Comfort.part(comfort.shake);
        flash = Comfort.part(comfort.flashes);
        sways = !comfort.still;
    }

    int player(int number) {
        int[] colors = safe ? SAFE_PLAYERS : PLAYERS;
        return colors[Math.floorMod(number, colors.length)];
    }

    /** Of whoever is an enemy, hurts or is down. */
    int danger() {
        return safe ? SAFE_DANGER : GuiColors.RED;
    }

    /** What fills a place where a blow is coming. */
    int filled() {
        return safe ? SAFE_FILL : Palette.RED_DYE;
    }

    int friend() {
        return safe ? SAFE_FRIEND : GuiColors.GREEN;
    }
}
