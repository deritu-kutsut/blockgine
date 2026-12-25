package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.ui.UiView;
import dev.deritu.blockgine.render.Camera;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import org.joml.Vector3f;

/** What the players see of a {@link Quest}: its counter under the top of the screen, the health of what they defend, and where the next checkpoint is. */
final class QuestPanel {
    /** Pixels of Minecraft: from the top to the counter, the most that it takes, and where the bars begin under what the left corner has. */
    static final int UNDER = 30;
    private static final int TOP = 20, WIDE = 200, BARS = 74, STEP = 17, BAR = 84;
    /** Seconds before the end that are seen in another colour. */
    private static final int HURRY = 10;

    private final Scene level;
    private final Goal goal;
    private final Language language;
    private final List<Guarded> guarded;
    /** The one of the teams, or null. */
    ContestPanel contest;
    /** The places of the next checkpoint, looked for only when one was passed. */
    private List<Checkpoint> next = List.of();
    private int passed = -1;
    /** The text of the counter, and the numbers that it was made of. */
    private String counter = "", code = "";
    private final float[] numbers = new float[9], before = new float[9];

    private final List<String> names = new ArrayList<>();
    private String named = "";
    private float namedAt;

    QuestPanel(Scene level, Goal goal, Language language) {
        this.level = level;
        this.goal = goal;
        this.language = language;
        guarded = goal != null && goal.is(Goal.DEFEND) ? level.all(Guarded.class) : List.of();
    }

    private String tr(String text, Object... values) {
        return language.tr(text, values);
    }

    /** What has to be done, when the author of the level did not write it. */
    static String task(Goal goal, Scene level, Language language, ItemTexts names, Items items) {
        if (goal.sides()) return ContestPanel.task(goal, language);
        return switch (goal.kind()) {
            case Goal.SURVIVE -> language.tr("Hold out until the time ends");
            case Goal.WAVES -> language.tr("Defeat all the waves");
            case Goal.RACE -> language.tr("Go through all the checkpoints");
            case Goal.COLLECT -> {
                String common = CrystalDepthsGame.common(Foe.text(goal.item));
                Goods goods = common != null ? common.equals("coin") ? names.rules.coin() : Goods.of("potion") : items.find(goal.item);
                yield common != null ? common.equals("coin") && !names.rules.coinName.isEmpty() ? language.tr("Collect: {0}", names.coins()) : language.tr(common.equals("coin") ? "Collect coins" : "Collect potions") : goods == null ? language.tr("Pick up what there is") : language.tr("Collect: {0}", names.name(goods));
            }
            default -> {
                String name = level.all(Guarded.class).stream().findFirst().map(one -> Foe.text(one.name).strip()).orElse("");
                yield name.isEmpty() ? language.tr("Do not let them destroy it") : language.tr("Defend: {0}", language.tr(name));
            }
        };
    }

    private static float stat(Map<String, Float> stats, String name) {
        Float value = stats.get(name);
        return value == null ? -1 : value;
    }

    /** The numbers of the goal in one line, or nothing. It is made again only when one of them is another. */
    String counter(Map<String, Float> stats) {
        numbers[0] = (float) Math.ceil(stat(stats, "goalTime"));
        numbers[1] = stat(stats, "goalGot");
        numbers[2] = stat(stats, "goalOf");
        numbers[3] = stat(stats, "wave");
        numbers[4] = stat(stats, "waves");
        numbers[5] = stat(stats, "waveLeft");
        numbers[6] = (float) Math.ceil(stat(stats, "waveIn"));
        numbers[7] = stat(stats, "passed");
        numbers[8] = stat(stats, "checkpoints");
        if (Arrays.equals(numbers, before) && code.equals(language.code())) return counter;
        System.arraycopy(numbers, 0, before, 0, numbers.length);
        code = language.code();
        List<String> parts = new ArrayList<>();
        if (numbers[0] >= 0) parts.add((int) numbers[0] / 60 + ":" + String.format(java.util.Locale.ROOT, "%02d", (int) numbers[0] % 60));
        if (numbers[1] >= 0) parts.add(tr("{0} of {1}", (int) numbers[1], (int) numbers[2]));
        int wave = (int) numbers[3], waves = (int) numbers[4], left = (int) numbers[5];
        if (numbers[6] >= 0) parts.add(tr("Wave {0} in {1}", wave + 1, (int) numbers[6]));
        else if (wave > 0) parts.add(waves > 0 ? tr("Wave {0} of {1}  -  Enemies {2}", wave, waves, left) : tr("Wave {0}  -  Enemies {1}", wave, left));
        if (numbers[7] >= 0 && goal != null && goal.is(Goal.RACE)) parts.add(tr("Checkpoint {0} of {1}", (int) numbers[7], (int) numbers[8]));
        return counter = String.join("  -  ", parts);
    }

    /** What a passed checkpoint and a new wave say in the middle of the screen, or null. */
    String said(GameEvent event) {
        return contest != null ? contest.said(event) : said(event.name(), (int) event.amount());
    }

    /** Where what this has in the middle of the top ends, or 0. */
    int under(Map<String, Float> stats) {
        return contest != null ? ContestPanel.UNDER : counter(stats).isEmpty() ? 0 : UNDER;
    }

    String said(String event, int amount) {
        return event.equals("wave") ? tr("Wave {0}", amount) : event.equals("checkpoint") ? tr("Checkpoint") : null;
    }

    private void look(Map<String, Float> stats) {
        int now = (int) stat(stats, "passed");
        if (now == passed) return;
        passed = now;
        next = Quest.next(level, stats);
    }

    /** {@code pixel} is one of Minecraft, and {@code letters} the one of the texts. */
    void draw(UiPainter painter, Map<String, Float> stats, float width, float pixel, float letters, Sight sight) {
        if (contest != null) {
            contest.draw(painter, stats, width, pixel, letters, sight);
            return;
        }
        String text = counter(stats);
        float wide = Math.min(WIDE * letters, width - 8 * pixel), x = (width - wide) / 2, time = stat(stats, "goalTime");
        // The time is what people look at, and it is an enemy only when it ends the match.
        if (!text.isEmpty()) painter.text(text, x, TOP * pixel, wide, 8 * letters, 10 * letters, time >= 0 && time <= HURRY && goal.limited() ? sight.danger() : GuiColors.YELLOW, false, 1, 1);
        for (int i = 0; i < guarded.size(); i++) {
            float health = Math.clamp(stat(stats, "guarded" + i), 0, 1), y = (BARS + i * STEP) * pixel;
            painter.text(shown(painter, i, pixel), 2 * pixel, y, BAR * pixel, 8 * pixel, 10 * pixel, GuiColors.WHITE, false, 0, 1);
            float top = y + 9 * pixel;
            painter.rect(2 * pixel, top, BAR * pixel, 5 * pixel, 0, GuiColors.BLACK);
            painter.rect(3 * pixel, top + pixel, Math.round((BAR - 2) * health) * pixel, 3 * pixel, 0, health < 0.3f ? sight.danger() : GuiColors.GREEN);
        }
    }

    /** The bars at the left or the points of the teams, or null. */
    UiView.Rect bars(float pixel) {
        if (contest != null) return contest.written;
        return guarded.isEmpty() ? null : new UiView.Rect(0, BARS * pixel, (BAR + 4) * pixel, guarded.size() * STEP * pixel);
    }

    /** Its name as it fits over its bar. */
    private String shown(UiPainter painter, int index, float pixel) {
        if (names.isEmpty() || !named.equals(language.code()) || namedAt != pixel) {
            named = language.code();
            namedAt = pixel;
            names.clear();
            for (Guarded one : guarded) {
                List<String> lines = Skin.wrap(painter, name(one), 10 * pixel, (BAR - 8) * pixel);
                names.add(lines.size() > 1 ? lines.getFirst() + "..." : lines.getFirst());
            }
        }
        return names.get(index);
    }

    private String name(Guarded one) {
        String name = Foe.text(one.name).strip();
        return name.isEmpty() ? tr("To defend") : tr(name.length() > 40 ? name.substring(0, 40) : name);
    }

    /** Where to go, over the world: the next checkpoint, and what is defended when it is out of sight. {@code moved} says where something is that a mover carries. */
    void drawWorld(UiPainter painter, BiFunction<Entity, Vector3f, Vector3f> moved, Arrows arrows, Camera camera, Map<String, Float> stats, EntityState me, float width, float height, float pixel, Sight sight) {
        look(stats);
        if (contest != null) contest.drawWorld(moved, arrows, camera, stats, me, width, height, sight);
        for (Checkpoint point : next) {
            Vector3f at = moved.apply(point.entity(), middle(point));
            if (!arrows.over(camera, at, GuiColors.YELLOW)) arrows.to(camera, language, me, at.x, at.y, at.z, GuiColors.YELLOW, tr("Checkpoint"));
        }
        for (int i = 0; i < guarded.size(); i++) {
            Vector3f at = guarded.get(i).entity().worldMatrix().getTranslation(new Vector3f());
            if (!Company.seen(camera.project(new Vector3f(at).add(0, 1, 0), width, height), width, height)) arrows.to(camera, language, me, at.x, at.y, at.z, GuiColors.GREEN, guarded.size() == 1 ? shown(painter, i, pixel) : "");
        }
    }

    void marks(Map<String, Float> stats, BiFunction<Entity, Vector3f, Vector3f> moved, MiniMap.Dots dots, Sight sight) {
        look(stats);
        if (contest != null) contest.marks(stats, moved, dots, sight);
        for (Checkpoint point : next) {
            Vector3f at = moved.apply(point.entity(), middle(point));
            dots.dot(at.x, at.z, GuiColors.YELLOW);
        }
        for (Guarded one : guarded) dots.dot(one.entity().worldMatrix().m30(), one.entity().worldMatrix().m32(), GuiColors.GREEN);
    }

    private static Vector3f middle(Checkpoint point) {
        var box = point.place();
        return new Vector3f(box.centerX(), box.minY() + Math.min(2.2f, box.maxY() - box.minY()), box.centerZ());
    }
}
