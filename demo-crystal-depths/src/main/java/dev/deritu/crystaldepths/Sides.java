package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.GuiColors;
import java.util.List;
import java.util.Map;

/** The teams of a level as everybody sees them. They have numbers from 1, and 0 is nobody. */
final class Sides {
    static final int MOST = 4;
    /** The colours that Minecraft has for its texts and its teams. */
    static final List<String> COLORS = List.of("red", "blue", "green", "yellow", "aqua", "gold", "light_purple", "white", "dark_red", "dark_blue", "dark_green", "dark_aqua", "dark_purple", "gray", "dark_gray", "black");
    private static final int[] PAINTS = {GuiColors.RED, GuiColors.BLUE, GuiColors.GREEN, GuiColors.YELLOW, GuiColors.AQUA, GuiColors.GOLD, GuiColors.LIGHT_PURPLE, GuiColors.WHITE, GuiColors.DARK_RED, GuiColors.DARK_BLUE, GuiColors.DARK_GREEN,
            GuiColors.DARK_AQUA, GuiColors.DARK_PURPLE, GuiColors.GRAY, GuiColors.DARK_GRAY, GuiColors.BLACK};
    /** The banner that is most like each of them. */
    private static final List<String> BANNERS = List.of("red", "blue", "lime", "yellow", "light_blue", "orange", "magenta", "white", "red", "blue", "green", "cyan", "purple", "light_gray", "gray", "black");
    private static final int LONGEST = 24;

    /** {@code letter} says which one it is where a colour would not be enough. {@code color} is a place in {@link #COLORS}. */
    record Side(int number, String name, int color) {
        String letter() {
            return letter(number);
        }

        static String letter(int number) {
            return "" + (char) ('A' + number - 1);
        }

        /** Lighter than in Minecraft when it is too dark to be read over the world. */
        int paint(Sight sight) {
            if (sight.safe) return sight.player(number - 1);
            int paint = PAINTS[color], red = paint >> 16 & 255, green = paint >> 8 & 255, blue = paint & 255;
            if (red * 0.21f + green * 0.72f + blue * 0.07f > 70) return paint;
            return 0xFF000000 | lighter(red) << 16 | lighter(green) << 8 | lighter(blue);
        }

        private static int lighter(int part) {
            return part + Math.round((255 - part) * 0.4f);
        }

        String banner() {
            return BANNERS.get(color) + "_banner";
        }

        /** What it is called on a screen: what the author wrote, or its colour. */
        String shown(Language language) {
            return name.isEmpty() ? language.tr(title(COLORS.get(color))) : language.tr(name);
        }
    }

    private Sides() {}

    /** Those of a goal, or none. A colour that does not exist is the first one that nobody has. */
    static List<Side> of(Goal goal) {
        if (goal == null || !goal.sides()) return List.of();
        java.util.ArrayList<Side> all = new java.util.ArrayList<>();
        for (Goal.Team team : goal.teams.subList(0, Math.min(MOST, goal.teams.size()))) {
            int color = team == null ? -1 : COLORS.indexOf(Foe.text(team.color).strip().toLowerCase(java.util.Locale.ROOT).replace(' ', '_'));
            for (int next = 0; color < 0; next++) if (free(next, all, goal)) color = next;
            String name = team == null ? "" : Foe.text(team.name).strip();
            all.add(new Side(all.size() + 1, name.length() > LONGEST ? name.substring(0, LONGEST) : name, color));
        }
        return List.copyOf(all);
    }

    static List<Side> of(Scene level) {
        List<Goal> goals = level.all(Goal.class);
        return goals.isEmpty() ? List.of() : of(goals.getFirst());
    }

    private static boolean free(int color, List<Side> taken, Goal goal) {
        return taken.stream().noneMatch(side -> side.color == color) && goal.teams.stream().noneMatch(team -> team != null && COLORS.get(color).equals(team.color));
    }

    /** {@code light_purple} as people read it. */
    static String title(String color) {
        return Character.toUpperCase(color.charAt(0)) + color.substring(1).replace('_', ' ');
    }

    /** The team of a player, or 0, from what a client knows. */
    static int team(Map<String, Float> stats, int player) {
        return stats.getOrDefault("team" + player, 0f).intValue();
    }
}
