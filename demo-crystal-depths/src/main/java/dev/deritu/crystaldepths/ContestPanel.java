package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.Message;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.ui.UiView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import org.joml.Vector3f;

/** What a match of teams shows while it is played: the points, the time, the flags and the places to hold. The server counts, see {@link Contest}. Each team has a letter besides its colour. */
final class ContestPanel {
    /** Pixels of Minecraft: from the top, how high the boxes of the points are, and where all of it ends. */
    private static final int TOP = 20, HIGH = 12, WIDE = 240;
    static final int UNDER = TOP + HIGH + 14;
    /** Seconds before the end that are seen in another colour. */
    private static final int HURRY = 10;

    /** A box with the points of a team, or with the time. */
    private record Cell(int team, String text) {}

    private final Goal goal;
    private final Language language;
    private final Supplier<GameClient> client;
    final List<Sides.Side> sides;
    private final List<HoldPlace> holds;
    /** The team of each flag, by the type of what is seen of it. */
    private final Map<String, Integer> flags = new HashMap<>();
    /** Whether the design of the game has its own points, and then the ones of the engine are not drawn. */
    boolean own;
    /** What the texts were made of. */
    private int known;
    private boolean made;
    private List<Cell> cells = List.of(), small = List.of();
    /** Where the points are, or null. */
    UiView.Rect written;
    private String news = "", points = "", time = "";

    private ContestPanel(Scene level, Goal goal, Language language, Supplier<GameClient> client) {
        this.goal = goal;
        this.language = language;
        this.client = client;
        sides = Sides.of(goal);
        holds = goal.is(Goal.HOLD) ? level.all(HoldPlace.class) : List.of();
        for (TeamFlag flag : level.all(TeamFlag.class)) flags.put(TeamFlag.TYPE + flag.entity().id(), flag.team);
    }

    /** Null where all are on the same side. */
    static ContestPanel of(Scene level, Goal goal, Language language, Supplier<GameClient> client) {
        return goal == null || !goal.sides() ? null : new ContestPanel(level, goal, language, client);
    }

    private String tr(String text, Object... values) {
        return language.tr(text, values);
    }

    private Sides.Side side(int number) {
        return number < 1 || number > sides.size() ? null : sides.get(number - 1);
    }

    /** What has to be done, when the author of the level did not write it. */
    static String task(Goal goal, Language language) {
        int points = goal.points();
        return switch (goal.kind()) {
            case Goal.FALLS -> points > 0 ? language.tr("Make the rivals fall. Points to win: {0}", points) : language.tr("Make the rivals fall more than your team");
            case Goal.FLAGS -> points > 0 ? language.tr("Bring the flags of the rivals to yours. Points to win: {0}", points) : language.tr("Bring the flags of the rivals to yours");
            case Goal.HOLD -> points > 0 ? language.tr("Stay in the place without rivals. Points to win: {0}", points) : language.tr("Stay in the place without rivals");
            case Goal.RACE -> language.tr("Go through all the checkpoints before the rivals");
            case Goal.COLLECT -> language.tr("Collect more than the rivals");
            default -> language.tr("Take the crystal before the rivals");
        };
    }

    private static int number(Map<String, Float> stats, String name, int fallback) {
        Float value = stats.get(name);
        return value == null ? fallback : (int) Math.ceil(value);
    }

    private static String clock(int seconds) {
        return seconds / 60 + ":" + String.format(Locale.ROOT, "%02d", seconds % 60);
    }

    /** The texts are made again only when one of the numbers is another. */
    private void know(Map<String, Float> stats) {
        int now = language.code().hashCode();
        for (int i = 0; i < Sides.MOST; i++) now = ((now * 31 + number(stats, POINTS[i], 0)) * 31 + number(stats, FLAGS[i], 0)) * 31 + number(stats, HOLDS[i], 0);
        now = (now * 31 + number(stats, "goalTime", -1)) * 31 + number(stats, "pointsOf", 0);
        if (made && now == known) return;
        made = true;
        known = now;
        int left = number(stats, "goalTime", -1), middle = (sides.size() + 1) / 2;
        time = left < 0 ? "" : clock(left);
        cells = new ArrayList<>();
        small = new ArrayList<>();
        StringBuilder all = new StringBuilder();
        for (Sides.Side side : sides) {
            int many = number(stats, POINTS[side.number() - 1], 0), of = number(stats, "pointsOf", 0);
            String count = of > 0 && of < Goal.MOST_COLLECTED ? many + "/" + of : "" + many;
            cells.add(new Cell(side.number(), side.letter() + "  " + side.shown(language) + "  " + count));
            small.add(new Cell(side.number(), side.letter() + "  " + count));
            all.append(all.isEmpty() ? "" : "   ").append(side.letter()).append(' ').append(many);
            if (side.number() != middle || time.isEmpty()) continue;
            cells.add(new Cell(0, time));
            small.add(new Cell(0, time));
        }
        points = all.toString();
        List<String> said = new ArrayList<>();
        for (Sides.Side side : sides) {
            int by = number(stats, FLAGS[side.number() - 1], 0);
            if (by == 0) continue;
            Message.Member who = by < 0 || client.get() == null ? null : client.get().member(by);
            said.add(by < 0 ? tr("Flag {0} is on the floor", side.letter()) : tr("{1} has flag {0}", side.letter(), who == null ? "?" : who.name()));
        }
        for (int i = 0; i < Math.min(holds.size(), HOLDS.length); i++) {
            int by = number(stats, HOLDS[i], 0);
            said.add(name(i) + ": " + (by < 0 ? tr("fought for") : side(by) == null ? tr("nobody") : side(by).letter()));
        }
        news = String.join("    ", said);
    }

    private static final String[] POINTS = {"points1", "points2", "points3", "points4"}, FLAGS = {"flag1", "flag2", "flag3", "flag4"}, HOLDS = {"hold0", "hold1", "hold2", "hold3"};

    private String name(int hold) {
        String name = Foe.text(holds.get(hold).name).strip();
        return !name.isEmpty() ? tr(name.length() > 24 ? name.substring(0, 24) : name) : holds.size() == 1 ? tr("The place") : tr("Place {0}", hold + 1);
    }

    /** All the points in one line, for the design of a game. */
    String points(Map<String, Float> stats) {
        know(stats);
        return points;
    }

    String time(Map<String, Float> stats) {
        know(stats);
        return time;
    }

    /** Where the flags and the places are, in one line. */
    String news(Map<String, Float> stats) {
        know(stats);
        return news;
    }

    /** What an event says in the middle of the screen, or null. */
    String said(GameEvent event) {
        Sides.Side by = side((int) event.amount()), of = side(event.entity());
        String who = by == null ? "" : by.shown(language), whose = of == null ? "" : of.shown(language);
        return switch (event.name()) {
            case "match begins" -> tr("The match begins");
            case "flag taken" -> tr("{0} took the flag of {1}", who, whose);
            case "flag dropped" -> tr("The flag of {0} fell", whose);
            case "flag back" -> tr("The flag of {0} is back", whose);
            case "flag brought" -> tr("{0} brought the flag of {1}", who, whose);
            case "held" -> holds.size() == 1 && by != null ? tr("{0} holds the place", who) : null;
            case "checkpoint" -> {
                GameClient now = client.get();
                Sides.Side team = now == null ? null : side(Sides.team(now.stats(), event.entity()));
                yield team == null ? null : tr("{0}: checkpoint {1}", team.shown(language), (int) event.amount());
            }
            default -> null;
        };
    }

    /** Where the points will be, or null when the design of the game has its own. */
    UiView.Rect place(UiPainter painter, Map<String, Float> stats, float width, float pixel, float letters) {
        if (own) return null;
        know(stats);
        float wide = wide(painter, shown(painter, width, pixel, letters), letters, 2 * letters);
        return new UiView.Rect((width - wide) / 2 - letters, TOP * pixel - letters, wide + 2 * letters, (HIGH + 2) * letters);
    }

    /** The same for the line over them, or null without one. */
    UiView.Rect placeOfNews(UiPainter painter, Map<String, Float> stats, float width, float pixel, float letters) {
        know(stats);
        if (own || news.isEmpty()) return null;
        float wide = Math.min(painter.textWidth(news, 10 * letters, false), Math.min(WIDE * letters, width - 8 * pixel));
        return new UiView.Rect((width - wide) / 2, TOP * pixel - 11 * letters, wide, 8 * letters);
    }

    private List<Cell> shown(UiPainter painter, float width, float pixel, float letters) {
        return wide(painter, cells, letters, 2 * letters) <= Math.min(WIDE * letters, width - 8 * pixel) ? cells : small;
    }

    /** {@code pixel} is one of Minecraft, and {@code letters} the one of the texts. */
    void draw(UiPainter painter, Map<String, Float> stats, float width, float pixel, float letters, Sight sight) {
        know(stats);
        written = null;
        if (own) return;
        float room = Math.min(WIDE * letters, width - 8 * pixel), gap = 2 * letters, y = TOP * pixel;
        List<Cell> shown = shown(painter, width, pixel, letters);
        float x = Math.round((width - wide(painter, shown, letters, gap)) / 2);
        written = new UiView.Rect(news.isEmpty() ? x : Math.min(x, (width - room) / 2), y - (news.isEmpty() ? 1 : 12) * letters, news.isEmpty() ? width - 2 * x : Math.max(width - 2 * x, room), (HIGH + (news.isEmpty() ? 2 : 24)) * letters);
        int mine = number(stats, "team", 0);
        for (Cell cell : shown) {
            float w = wide(painter, cell, letters);
            Sides.Side side = side(cell.team);
            int left = number(stats, "goalTime", -1), color = side != null ? side.paint(sight) : left <= HURRY ? sight.danger() : GuiColors.WHITE;
            // The own one has an edge, so it is not only known by its colour.
            if (cell.team != 0 && cell.team == mine) painter.rect(x - letters, y - letters, w + 2 * letters, (HIGH + 2) * letters, 0, GuiColors.WHITE);
            painter.rect(x, y, w, HIGH * letters, 0, cell.team == mine ? GuiColors.BLACK : GuiColors.alpha(GuiColors.BLACK, 0xA0));
            painter.text(cell.text, x, y, w, HIGH * letters, 10 * letters, color, false, 1, 1);
            x += w + gap;
        }
        // Under them is what has just happened, and over them, sometimes, the bar of a boss.
        if (!news.isEmpty()) painter.text(news, (width - room) / 2, y + (stats.getOrDefault("boss", -1f) >= 0 ? HIGH + 3 : -11) * letters, room, 8 * letters, 10 * letters, GuiColors.WHITE, false, 1, 1);
    }

    private static float wide(UiPainter painter, Cell cell, float letters) {
        return Math.round(painter.textWidth(cell.text, 10 * letters, false) + 8 * letters);
    }

    private static float wide(UiPainter painter, List<Cell> cells, float letters, float gap) {
        float all = -gap;
        for (Cell cell : cells) all += wide(painter, cell, letters) + gap;
        return all;
    }

    /** Arrows over the flags and the places, or to them when they are out of sight. */
    void drawWorld(BiFunction<Entity, Vector3f, Vector3f> moved, Arrows arrows, Camera camera, Map<String, Float> stats, EntityState me, float width, float height, Sight sight) {
        GameClient now = client.get();
        if (now == null || stats.containsKey("gather")) return;
        for (Sides.Side side : sides) {
            EntityState flag = goal.is(Goal.FLAGS) ? flag(now, side.number()) : null;
            // Whoever has it sees where to take it instead.
            if (flag != null && number(stats, FLAGS[side.number() - 1], 0) != me.id()) point(arrows, camera, me, new Vector3f(flag.x(), flag.y() + 1.6f, flag.z()), width, height, side.paint(sight), tr("Flag {0}", side.letter()));
        }
        for (int i = 0; i < Math.min(holds.size(), HOLDS.length); i++) {
            Sides.Side by = side(number(stats, HOLDS[i], 0));
            point(arrows, camera, me, middle(moved, holds.get(i)).add(0, 2, 0), width, height, by == null ? GuiColors.WHITE : by.paint(sight), name(i) + (by == null ? "" : "  " + by.letter()));
        }
    }

    private void point(Arrows arrows, Camera camera, EntityState me, Vector3f at, float width, float height, int color, String name) {
        Vector3f screen = camera.project(at, width, height);
        // Under the bag nobody would read it.
        if (Company.seen(screen, width, height) && screen.y < height * 0.8f) arrows.over(screen.x, screen.y, color, name);
        else arrows.to(camera, language, me, at.x, at.y, at.z, color, name);
    }

    private EntityState flag(GameClient now, int team) {
        for (EntityState e : now.entities().values()) if (Integer.valueOf(team).equals(flags.get(e.type()))) return e;
        return null;
    }

    private static Vector3f middle(BiFunction<Entity, Vector3f, Vector3f> moved, HoldPlace hold) {
        Box box = hold.place();
        return moved.apply(hold.entity(), new Vector3f(box.centerX(), box.minY(), box.centerZ()));
    }

    void marks(Map<String, Float> stats, BiFunction<Entity, Vector3f, Vector3f> moved, MiniMap.Dots dots, Sight sight) {
        GameClient now = client.get();
        if (now == null) return;
        for (Sides.Side side : sides) {
            EntityState flag = goal.is(Goal.FLAGS) ? flag(now, side.number()) : null;
            if (flag != null) dots.letter(flag.x(), flag.z(), side.paint(sight), side.letter());
        }
        for (int i = 0; i < Math.min(holds.size(), HOLDS.length); i++) {
            Sides.Side by = side(number(stats, HOLDS[i], 0));
            Vector3f at = middle(moved, holds.get(i));
            dots.letter(at.x, at.z, by == null ? GuiColors.WHITE : by.paint(sight), by == null ? "?" : by.letter());
        }
    }
}
