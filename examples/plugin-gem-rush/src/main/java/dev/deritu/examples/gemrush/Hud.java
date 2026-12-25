package dev.deritu.examples.gemrush;

import dev.deritu.blockgine.input.InputMap;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.GuiSprites;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntFunction;
import org.joml.Vector3f;

/** Everything over the picture. It is measured in halves of a pixel of Minecraft, {@code unit}, so its letters are natural in multiples of {@code TEXT}. */
final class Hud {
    private static final float TEXT = 20;
    /** The height of a line with the wool of a player. */
    private static final float ROW = 36;

    private record Row(int id, String name, String dye, int score) {}

    private static final class Floating {
        final String text;
        final Vector3f at;
        final boolean mine;
        float age;

        Floating(String text, Vector3f at, boolean mine) {
            this.text = text;
            this.at = at;
            this.mine = mine;
        }
    }

    private final List<Floating> floating = new ArrayList<>();
    /** It knows what the player calls each key now. */
    InputMap input;
    private String banner = "";
    private float bannerLeft, time;
    private boolean record;
    private UiPainter painter;
    private float unit;

    void points(GameEvent event, boolean mine) {
        floating.add(new Floating("+" + (int) event.amount(), new Vector3f(event.x(), 1.8f, event.z()), mine));
    }

    void banner(String text, float seconds) {
        banner = text;
        bannerLeft = seconds;
        record = false;
    }

    void record() {
        record = true;
    }

    void update(float seconds) {
        time += seconds;
        bannerLeft -= seconds;
        floating.removeIf(f -> (f.age += seconds) > 1.2f);
    }

    /** {@code places} says where the picture shows each player, or null. */
    void draw(UiPainter painter, Map<String, Float> stats, Map<Integer, EntityState> entities, int own, IntFunction<Vector3f> places, Camera camera, float width, float height) {
        this.painter = painter;
        unit = GuiSprites.unit(width, height) / 2f;
        int phase = stats.getOrDefault("phase", 0f).intValue(), best = stats.getOrDefault("best", 0f).intValue();
        float left = stats.getOrDefault("time", 0f);
        List<Row> rows = new ArrayList<>();
        for (EntityState state : entities.values()) {
            if (!state.type().startsWith("player:")) continue;
            rows.add(new Row(state.id(), ArenaView.name(state), ArenaView.dye(state), stats.getOrDefault("score:" + state.id(), 0f).intValue()));
        }
        rows.sort(Comparator.comparingInt(Row::score).reversed().thenComparing(Row::id));

        names(rows, own, places, camera, width, height);
        for (Floating f : floating) {
            Vector3f at = camera.project(new Vector3f(f.at).add(0, f.age * 1.2f, 0), width, height);
            if (at == null) continue;
            int alpha = Math.round(Math.clamp((1.2f - f.age) * 2.5f, 0, 1) * 255);
            text(f.text, at.x / unit - 60, at.y / unit - 20, 120, 40, f.mine ? 2 * TEXT : TEXT, GuiColors.alpha(GuiColors.YELLOW, alpha), 1);
        }
        if (phase == Rules.RESULTS) {
            results(rows, own, left, best, width, height);
            return;
        }
        scores(rows, own);
        clock(phase, left, width);
        best(best, width);
        EntityState me = entities.get(own);
        if (me != null) load(me, stats, width, height);
        controls(height);
        if (phase == Rules.READY) {
            // A shade, or the letters are lost over the arena.
            painter.rect(0, height / 2 - 126 * unit, width, 136 * unit, 0, GuiColors.alpha(GuiColors.BLACK, 0x90));
            center("GET READY  " + Math.max(1, (int) Math.ceil(left)), 3 * TEXT, GuiColors.WHITE, width, height);
            center("Collect gems and take them to the golden base", TEXT, GuiColors.GRAY, width, height + 130 * unit);
        } else if (bannerLeft > 0) {
            center(banner, 4 * TEXT, GuiColors.YELLOW, width, height);
        } else if (left <= 5 && left > 0) {
            center(String.valueOf((int) Math.ceil(left)), 4 * TEXT, GuiColors.RED, width, height);
        }
    }

    private void names(List<Row> rows, int own, IntFunction<Vector3f> places, Camera camera, float width, float height) {
        for (Row row : rows) {
            Vector3f place = row.id == own ? null : places.apply(row.id);
            Vector3f at = place == null ? null : camera.project(new Vector3f(place).add(0, 2.5f, 0), width, height);
            if (at != null) text(row.name, at.x / unit - 100, at.y / unit - 12, 200, 24, TEXT, GuiColors.WHITE, 1);
        }
    }

    private void scores(List<Row> rows, int own) {
        panel(20, 20, 250, 20 + rows.size() * ROW);
        for (int i = 0; i < rows.size(); i++) row(rows.get(i), own, 36, 30 + i * ROW, 218);
    }

    private void row(Row row, int own, float x, float y, float width) {
        painter.image("item:" + row.dye + "_wool", (x - 4) * unit, (y + 2) * unit, 32 * unit, 32 * unit, GuiColors.WHITE);
        text(row.name, x + 34, y, width - 94, ROW, TEXT, row.id == own ? GuiColors.WHITE : GuiColors.GRAY, 0);
        text(String.valueOf(row.score), x + width - 56, y, 56, ROW, TEXT, GuiColors.YELLOW, 2);
    }

    private void clock(int phase, float left, float width) {
        int seconds = phase == Rules.PLAY ? (int) Math.ceil(left) : (int) Rules.ROUND_SECONDS;
        float x = width / unit / 2;
        boolean last = seconds <= 10;
        panel(x - 103, 16, 206, 64);
        text(String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60), x - 74, 18, 148, 48, 2 * TEXT, last ? GuiColors.RED : GuiColors.WHITE, 1);
        Skin.bar(painter, last ? "gui:boss_bar/red" : "gui:boss_bar/yellow", (x - 91) * unit, 66 * unit, 182 * unit, 5 * unit, phase == Rules.PLAY ? Math.clamp(left / Rules.ROUND_SECONDS, 0, 1) : 0, last ? GuiColors.RED : GuiColors.YELLOW, GuiColors.DARK_GRAY);
    }

    private void best(int best, float width) {
        float x = width / unit - 210;
        panel(x, 20, 190, 44);
        text("Best alone", x + 14, 20, 110, 44, TEXT, GuiColors.GRAY, 0);
        text(best == 0 ? "-" : String.valueOf(best), x + 110, 20, 66, 44, TEXT, GuiColors.YELLOW, 2);
    }

    /** The gems on the back, what they are worth now and how long until the next dash. */
    private void load(EntityState me, Map<String, Float> stats, float width, float height) {
        int load = Math.clamp((int) me.health(), 0, Motion.MAX_LOAD);
        float x = width / unit / 2, y = height / unit - 108;
        boolean full = load == Motion.MAX_LOAD;
        panel(x - 170, y, 340, 88);
        // Up and down when no more fit, one pixel.
        float lift = full && Math.sin(time * 9) > 0 ? 2 : 0;
        for (int i = 0; i < Motion.MAX_LOAD; i++) {
            float left = x - 144 + i * 36;
            Skin.slot(painter, left * unit, (y + 12) * unit, 36 * unit);
            if (i < load) painter.image("item:" + ArenaView.GEMS[i % ArenaView.GEMS.length], (left + 2) * unit, (y + 14 - lift) * unit, 32 * unit, 32 * unit, GuiColors.WHITE);
        }
        String worth = load == 0 ? "Pick up gems" : full ? "FULL! Worth " + Rules.points(load) + " in the base" : "Worth " + Rules.points(load) + " in the base";
        text(worth, x - 160, y + 50, 320, 18, TEXT, load == 0 ? GuiColors.GRAY : GuiColors.YELLOW, 1);
        float ready = 1 - Math.clamp(stats.getOrDefault("rest", 0f) / Motion.DASH_REST, 0, 1);
        Skin.bar(painter, "gui:hud/experience_bar", (x - 91) * unit, (y + 71) * unit, 182 * unit, 5 * unit, ready, ready == 1 ? GuiColors.WHITE : GuiColors.GRAY, GuiColors.DARK_GRAY);
    }

    private void controls(float height) {
        float y = height / unit - 82;
        panel(20, y, 280, 62);
        String move = input.pad() ? "Left stick" : input.label("up") + " " + input.label("left") + " " + input.label("down") + " " + input.label("right");
        text(move + "   Move", 36, y + 9, 248, 20, TEXT, GuiColors.GRAY, 0);
        text(input.label("dash") + "   Dash and push", 36, y + 32, 248, 20, TEXT, GuiColors.GRAY, 0);
    }

    private void results(List<Row> rows, int own, float left, int best, float width, float height) {
        painter.rect(0, 0, width, height, 0, GuiColors.SHADE);
        float tall = 210 + rows.size() * 40, x = width / unit / 2 - 270, y = (height / unit - tall) / 2;
        panel(x, y, 540, tall);
        boolean alone = rows.size() == 1, tie = !alone && !rows.isEmpty() && rows.get(0).score == rows.get(1).score;
        String title = rows.isEmpty() || alone ? "TIME!" : tie ? "IT'S A TIE!" : rows.getFirst().id == own ? "YOU WIN!" : rows.getFirst().name + " wins!";
        text(title, x + 20, y + 18, 500, 56, 2 * TEXT, GuiColors.YELLOW, 1);
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            // Those with the same score share the place.
            long place = 1 + rows.stream().filter(other -> other.score > row.score).count();
            float at = y + 88 + i * 40;
            if (row.id == own) painter.rect((x + 24) * unit, at * unit, 492 * unit, 36 * unit, 0, GuiColors.alpha(GuiColors.WHITE, 0x40));
            text(place + ".", x + 36, at, 40, ROW, TEXT, GuiColors.GRAY, 0);
            row(row, own, x + 80, at, 420);
        }
        float under = y + tall - 108;
        if (record) text("NEW BEST SCORE!", x + 20, under, 500, 34, TEXT, Math.sin(time * 6) > 0 ? GuiColors.AQUA : GuiColors.WHITE, 1);
        else text("Best alone: " + (best == 0 ? "-" : best), x + 20, under, 500, 34, TEXT, GuiColors.GRAY, 1);
        text("Next round in " + (int) Math.ceil(left) + "   -   press " + input.label("again") + " to play now", x + 20, y + tall - 54, 500, 30, TEXT, GuiColors.WHITE, 1);
    }

    private void center(String text, float size, int color, float width, float height) {
        text(text, 0, height / unit / 2 - 130, width / unit, 100, size, color, 1);
    }

    private void panel(float x, float y, float width, float height) {
        // Its frame is thick, and goes around what it holds.
        Skin.popup(painter, (x - 6) * unit, (y - 6) * unit, (width + 12) * unit, (height + 12) * unit, Math.max(1, Math.round(unit * 2)));
    }

    private void text(String text, float x, float y, float width, float height, float size, int color, int align) {
        painter.text(text, x * unit, y * unit, width * unit, height * unit, size * unit, color, false, align, 1);
    }
}
