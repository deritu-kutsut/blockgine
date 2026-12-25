package dev.deritu.blockgine.ui;

/** The colours of the interface of Minecraft, as 0xAARRGGBB. The interface has no others. */
public final class GuiColors {
    /** The sixteen of its texts. */
    public static final int BLACK = 0xFF000000, DARK_BLUE = 0xFF0000AA, DARK_GREEN = 0xFF00AA00, DARK_AQUA = 0xFF00AAAA, DARK_RED = 0xFFAA0000, DARK_PURPLE = 0xFFAA00AA, GOLD = 0xFFFFAA00, GRAY = 0xFFAAAAAA,
            DARK_GRAY = 0xFF555555, BLUE = 0xFF5555FF, GREEN = 0xFF55FF55, AQUA = 0xFF55FFFF, RED = 0xFFFF5555, LIGHT_PURPLE = 0xFFFF55FF, YELLOW = 0xFFFFFF55, WHITE = 0xFFFFFFFF;
    /** Those of its windows: the panel, its slots with their dark edge, and the text on them, which has no shadow. */
    public static final int WINDOW = 0xFFC6C6C6, SLOT = 0xFF8B8B8B, SLOT_EDGE = 0xFF373737, LABEL = 0xFF404040;
    /** Those of its buttons, of the edge of its fields and of its dark windows. */
    public static final int BUTTON = 0xFF6F6F6F, BUTTON_OFF = 0xFF2C2C2C, FIELD_EDGE = 0xFFA0A0A0, POPUP = 0xFF303030;
    /** Over the world when a window opens, behind the texts over the world, and over what the pointer touches. */
    public static final int SHADE = 0xC0101010, CAPTION = 0x80000000, TOUCHED = 0x80FFFFFF;
    /** The number over the bar of experience, and the second line of a list. */
    public static final int LEVEL = 0xFF80FF20, DETAIL = 0xFF808080;
    /** The names of the items, from common to epic. */
    private static final int[] RARITIES = {WHITE, YELLOW, AQUA, LIGHT_PURPLE};

    private GuiColors() {}

    /** From 0, common, to 3, epic. */
    public static int rarity(int rarity) {
        return RARITIES[Math.clamp(rarity, 0, RARITIES.length - 1)];
    }

    /** The same colour with another alpha, from 0 to 255. */
    public static int alpha(int color, int alpha) {
        return alpha << 24 | color & 0xFFFFFF;
    }
}
