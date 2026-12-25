package dev.deritu.blockgine.editor;

import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.Tasks;
import dev.deritu.blockgine.logic.Tasks.Step;
import dev.deritu.blockgine.logic.Tasks.Task;
import dev.deritu.blockgine.logic.Zone;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/** The {@link Tasks} of a game in the editor. They are in a scene of their own with one object, which is what the editor has open meanwhile. */
final class TaskView extends Page {
    private static final float WIDE = 780, INSIDE = 9, UNDER = 15;
    private static final String[] KINDS = {"Wait for a signal", "Defeat enemies", "Bring items", "Reach a place", "Talk to somebody"};

    private static final String AWAY = "The level that was open has nobody and nothing with this name.";

    /** The people and the places of the level that was open. Those of other levels can be written. */
    private final List<String> people, places;
    private int chosen, step = -1;

    TaskView(EditorView view, Scene level, List<String> rooms) {
        super(view);
        people = level.all(Talker.class).stream().map(Talker::called).filter(name -> !name.isBlank()).distinct().toList();
        TreeSet<String> names = new TreeSet<>(rooms);
        for (Zone zone : level.all(Zone.class)) names.add(zone.entity().name.strip());
        // Any other object counts from close by.
        List<String> all = new ArrayList<>(names);
        for (Entity entity : level.entities()) if (names.add(entity.name.strip())) all.add(entity.name.strip());
        all.removeIf(String::isEmpty);
        places = List.copyOf(all);
    }

    private Tasks all() {
        List<Tasks> found = view.editor().scene().all(Tasks.class);
        return found.isEmpty() ? null : found.getFirst();
    }

    private Task task() {
        Tasks all = all();
        return all == null || chosen < 0 || chosen >= all.tasks.size() ? null : all.tasks.get(chosen);
    }

    @Override
    boolean there() {
        return all() != null;
    }

    @Override
    boolean apart() {
        return true;
    }

    @Override
    String document() {
        return EditorHost.TASKS;
    }

    @Override
    boolean save() {
        return view.saveOfGame();
    }

    private void choose(int task, int which) {
        chosen = task;
        step = which;
        toTheTop();
    }

    private void add() {
        Tasks all = all();
        if (all.tasks.size() >= Tasks.MAX) {
            view.message(view.tr("A game has up to {0} tasks", Tasks.MAX));
            return;
        }
        change(() -> all.tasks.add(new Task(Tasks.free(all.tasks), "", new Step())));
        choose(all.tasks.size() - 1, -1);
    }

    private void addStep() {
        Task task = task();
        if (task == null) return;
        if (task.steps.size() >= Tasks.MAX_STEPS) {
            view.message(view.tr("A task has up to {0} steps", Tasks.MAX_STEPS));
            return;
        }
        int at = step < 0 ? task.steps.size() : Math.min(step + 1, task.steps.size());
        change(() -> task.steps.add(at, new Step()));
        choose(chosen, at);
    }

    private void delete() {
        Tasks all = all();
        Task task = task();
        if (task == null) return;
        if (step >= 0 && step < task.steps.size()) {
            int at = step;
            change(() -> task.steps.remove(at));
            choose(chosen, Math.min(step, task.steps.size() - 1));
        } else {
            change(() -> all.tasks.remove(task));
            choose(Math.max(0, Math.min(chosen, all.tasks.size() - 1)), -1);
        }
    }

    private void move(int way) {
        Tasks all = all();
        Task task = task();
        if (task == null) return;
        if (step >= 0) {
            int at = step;
            if (at + way < 0 || at + way >= task.steps.size()) return;
            change(() -> swap(task.steps, at, at + way));
            step += way;
        } else if (chosen + way >= 0 && chosen + way < all.tasks.size()) {
            change(() -> swap(all.tasks, chosen, chosen + way));
            chosen += way;
        }
    }

    @Override
    boolean key(String key, boolean control) {
        if (!there()) return false;
        if (control) return !List.of("key.z", "key.y", "key.s").contains(key);
        switch (key) {
            case "key.escape" -> {
                if (step >= 0) step = -1;
                else view.leavePage();
            }
            case "key.delete" -> delete();
            case "key.up", "key.down" -> {
                int way = key.equals("key.up") ? -1 : 1;
                Task task = task();
                if (task != null && step >= 0) choose(chosen, Math.clamp(step + way, 0, task.steps.size() - 1));
                else choose(Math.clamp(chosen + way, 0, Math.max(0, all().tasks.size() - 1)), -1);
            }
            default -> { }
        }
        return true;
    }

    private String title(Task task) {
        return task.title.isBlank() ? task.name : view.said(task.title);
    }

    @Override
    void draw(UiPainter painter, float bar, float side) {
        Tasks all = all();
        if (all == null) return;
        if (chosen >= all.tasks.size()) choose(Math.max(0, all.tasks.size() - 1), -1);
        Task task = task();
        if (task == null || step >= task.steps.size()) step = -1;
        float unit = view.unit(), pad = PAD * unit, row = ROW * unit, gap = GAP * unit, w = side - 2 * pad, y = bar + pad, half = (w - gap) / 2;
        painter.rect(0, bar, view.width(), view.height() - bar, 0, GuiColors.SHADE);
        Skin.draw(painter, "gui:inworld_menu_list_background", 0, bar, view.width(), view.height() - bar);
        if (task != null) steps(painter, task, side, bar, view.width() - 2 * side, view.height() - bar);
        hint(painter, view.tr("Up and Down: another one   Del: delete   Esc: back"), side, view.width() - 2 * side);
        view.panel(painter, 0, bar, side, view.height());
        view.panel(painter, view.width() - side, bar, side, view.height());
        view.heading(painter, view.tr("Tasks of the game"), pad, y, w);
        y += row + gap;
        view.button(painter, "+ Task", pad, y, w, row, false, this::add);
        y += row + gap;
        view.button(painter, "Earlier", pad, y, half, row, false, () -> move(-1));
        view.button(painter, "Later", pad + half + gap, y, half, row, false, () -> move(1));
        y += row + gap;
        list(painter, pad, y, w, view.height(), all.tasks.stream().map(each -> "Task " + each.name).toList(), all.tasks.stream().map(this::title).toList(), step < 0 ? chosen : -1, index -> choose(index, -1));
        float x = view.width() - side + pad;
        values(painter, task == null ? view.tr("Tasks") : step < 0 ? title(task) : view.tr("Step {0}", step + 1), x, bar + pad, w, view.height());
        if (task == null) {
            note(view.tr("What the players have to do in the game, from one level to the next. A conversation, a signal or a script begins a task."), GuiColors.GRAY);
        } else if (step < 0) task(all, task);
        else step(task.steps.get(step));
        end();
    }

    /** What there is to do, one under the other. */
    private void steps(UiPainter painter, Task task, float x, float y, float w, float h) {
        float unit = view.unit(), edge = view.edge(), line = WORDS * unit, inside = INSIDE * unit, wide = Math.min(WIDE * unit, w - 48 * unit), left = x + (w - wide) / 2, margin = 24 * unit;
        float[] high = new float[task.steps.size()];
        float all = 0;
        for (int i = 0; i < high.length; i++) {
            high[i] = 2 * inside + line * (1 + lines(painter, words(task.steps.get(i)), wide - 2 * inside, 2).size());
            all += high[i] + UNDER * unit;
        }
        all += (ROW + UNDER) * unit;
        moveX = 0;
        moveY = Math.clamp(moveY, Math.min(margin, h - 4 * margin - all), margin);
        painter.clip(x, y, w, h);
        float at = y + moveY;
        for (int i = 0; i < high.length; i++) {
            int index = i;
            Step step = task.steps.get(i);
            float top = Math.max(y, at), seen = Math.min(y + h, at + high[i]) - top;
            if (seen > 0) {
                boolean over = view.pointed(left, top, wide, seen);
                Skin.framed(painter, left, at, wide, high[i], edge, index == this.step ? GuiColors.WHITE : over ? GuiColors.GRAY : GuiColors.DARK_GRAY, GuiColors.BLACK);
                view.quiet("Step " + (i + 1), left, top, wide, seen, () -> choose(chosen, index));
                painter.text(i + 1 + "  " + view.tr(KINDS[step.kind.ordinal()]), left + inside, at + inside, wide - 2 * inside, line, TEXT * unit, GuiColors.YELLOW, false, 0, 1);
                painter.text(what(step), left + inside, at + inside, wide - 2 * inside, line, TEXT * unit, GuiColors.AQUA, false, 2, 1);
                List<String> lines = lines(painter, words(step), wide - 2 * inside, 2);
                for (int k = 0; k < lines.size(); k++) painter.text(lines.get(k), left + inside, at + inside + (k + 1) * line, wide - 2 * inside, line, TEXT * unit, step.text.isBlank() ? GuiColors.DETAIL : GuiColors.WHITE, false, 0, 1);
            }
            at += high[i] + UNDER * unit;
        }
        if (at >= y && at + ROW * unit < y + h) view.button(painter, "+ Step", left, at, wide, ROW * unit, false, this::addStep);
        painter.unclip();
    }

    private String words(Step step) {
        return step.text.isBlank() ? view.tr("Nothing said yet") : view.said(step.text);
    }

    private String what(Step step) {
        String count = step.kind.count() && step.count > 1 ? step.count + "  " : "";
        return count + (step.what.isBlank() ? step.kind == Tasks.Kind.DEFEAT ? "" : "?" : step.what) + (step.kind == Tasks.Kind.BRING && !step.who.isBlank() ? " > " + step.who : "");
    }

    private void task(Tasks all, Task task) {
        String id = "tasks/" + chosen + "/";
        value(new EditorView.Property(id + "name", "Name", () -> task.name, text -> {
            String name = CutsceneView.cut(text.strip(), Tasks.MAX_NAME);
            // Conversations and saves call it so, and two cannot have the same.
            if (name.isEmpty() || all.find(name) != null && all.find(name) != task) return false;
            task.name = name;
            return true;
        }, 0));
        text(id + "title", "Title", Tasks.MAX_TITLE, () -> task.title, text -> task.title = text);
        text(id + "text", "Text", Tasks.MAX_TEXT, () -> task.text, text -> task.text = text);
        if (!task.text.isBlank()) note(view.said(task.text), GuiColors.GRAY);
        signal(id + "on", "Begins on", Signals.Way.HEARS, Talker.MAX_WORD, () -> task.on, text -> task.on = text);
        part(view.tr("Reward"), null, null);
        signal(id + "signal", Signals.Way.SENDS, Talker.MAX_WORD, () -> task.signal, text -> task.signal = text);
        number(id + "coins", "Coins", 0, Tasks.MAX_COUNT, () -> task.coins, v -> task.coins = v);
        choice(id + "item", "What item", Talker.MAX_WORD, view.choices(all, "item"), () -> task.item, text -> task.item = text);
        if (!task.item.isBlank()) number(id + "count", "How many", 1, Tasks.MAX_COUNT, () -> task.count, v -> task.count = v);
        note(view.tr("Conversations, scripts and saves call a task by its name. The players read its title. Each player gets the coins and the item."), GuiColors.GRAY);
        button("+ Step", this::addStep);
        button("Delete task", this::delete);
    }

    private void step(Step step) {
        String id = "tasks/" + chosen + "/" + this.step + "/";
        pick(id + "kind", "Kind", KINDS, step.kind.ordinal(), kind -> {
            step.kind = Tasks.Kind.values()[kind];
            step.what = step.who = "";
            step.count = 1;
        });
        text(id + "text", "Text", Tasks.MAX_SAID, () -> step.text, text -> step.text = text);
        Tasks all = all();
        switch (step.kind) {
            case SIGNAL -> signal(id + "what", Signals.Way.HEARS, Talker.MAX_WORD, () -> step.what, text -> step.what = text);
            case DEFEAT -> known(id + "what", "Enemy", Talker.MAX_WORD, view.choices(all, "enemy"), "No kind of enemy is called so. One of the editor counts by its own name.", () -> step.what, text -> step.what = text);
            case BRING -> {
                choice(id + "what", "What item", Talker.MAX_WORD, view.choices(all, "item"), () -> step.what, text -> step.what = text);
                known(id + "who", "To", Talker.MAX_WORD, people, AWAY, () -> step.who, text -> step.who = text);
            }
            case REACH -> known(id + "what", "Object", Talker.MAX_WORD, places, AWAY, () -> step.what, text -> step.what = text);
            case TALK -> known(id + "what", "Person", Talker.MAX_WORD, people, AWAY, () -> step.what, text -> step.what = text);
        }
        if (step.kind.count()) number(id + "count", "How many", 1, Tasks.MAX_COUNT, () -> step.count, v -> step.count = v);
        note(view.tr(switch (step.kind) {
            case SIGNAL -> "It is done when the signal goes out so many times.";
            case DEFEAT -> "Without an enemy, any of them counts.";
            case BRING -> "With somebody to give it to, the items go to them. Without, it is enough that one player has them.";
            case REACH -> "An object with a zone, such as a trigger or a room, or any other one from three metres.";
            case TALK -> "It is done when a player talks to them.";
        }), GuiColors.GRAY);
        button("Delete step", this::delete);
    }
}
