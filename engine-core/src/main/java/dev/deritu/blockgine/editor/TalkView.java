package dev.deritu.blockgine.editor;

import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.Talker.Answer;
import dev.deritu.blockgine.logic.Talker.Deed;
import dev.deritu.blockgine.logic.Talker.Line;
import dev.deritu.blockgine.logic.Talker.When;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** The conversation of a {@link Talker} in the editor: its lines as boxes, from the first words to the last, with a string from each answer to what comes then. */
final class TalkView extends Page {
    private static final float BOX = 390, APART = 105, UNDER = 24, INSIDE = 9;
    private static final int WORDS_SEEN = 3;
    private static final String[] WHEN = {"Signal is on", "Has an item", "Already heard", "Task not begun", "Task begun", "Task at a step", "Task done"},
            DEED = {"Send a signal", "Give an item", "Take an item", "Give coins", "Begin a task", "Finish a task", "Show a scene"};

    final int entity;
    /** The number of the line whose values are on the right, or 0 for those of the person. */
    private int chosen;
    /** Whether the drawing has to move to the chosen one. */
    private boolean look;
    private Map<Integer, float[]> places = Map.of();
    private int placesOf = -1;
    private float placesUnit;

    TalkView(EditorView view, int entity) {
        super(view);
        this.entity = entity;
    }

    private Talker talker() {
        Entity owner = view.editor().scene().entity(entity);
        return owner == null ? null : owner.get(Talker.class);
    }

    @Override
    boolean there() {
        return talker() != null;
    }

    private void choose(int line) {
        chosen = line;
        look = true;
        toTheTop();
    }

    // ---- Changes ----

    private Line create(Talker who) {
        Line line = new Line(who.free(), "");
        // Without any that begins there is no conversation.
        line.begins = who.lines.isEmpty();
        who.lines.add(line);
        return line;
    }

    private boolean room(Talker who) {
        if (who.lines.size() < Talker.MAX_LINES) return true;
        view.message(view.tr("A conversation has up to {0} lines", Talker.MAX_LINES));
        return false;
    }

    private void add() {
        Talker who = talker();
        if (!room(who)) return;
        int[] made = {0};
        change(() -> made[0] = create(who).id);
        choose(made[0]);
    }

    /** What comes after an answer. */
    private void follow(Talker who, Answer answer) {
        if (!room(who)) return;
        change(() -> answer.to = create(who).id);
        choose(answer.to);
    }

    /** Another one with the same words and conditions. */
    private void copy() {
        Talker who = talker();
        Line line = who.line(chosen);
        if (line == null || !room(who)) return;
        int[] made = {0};
        change(() -> {
            Line copy = line.copy();
            copy.id = made[0] = who.free();
            who.lines.add(who.lines.indexOf(line) + 1, copy);
        });
        choose(made[0]);
    }

    /** The answers that led to it end now, instead of leading nowhere. */
    private void delete() {
        Talker who = talker();
        Line line = who.line(chosen);
        if (line == null) return;
        int at = who.lines.indexOf(line);
        change(() -> {
            who.lines.remove(line);
            for (Line other : who.lines) for (Answer answer : other.answers) if (answer.to == line.id) answer.to = 0;
        });
        choose(who.lines.isEmpty() ? 0 : who.lines.get(Math.min(at, who.lines.size() - 1)).id);
    }

    private void step(int way) {
        Talker who = talker();
        int at = who.lines.indexOf(who.line(chosen)) + way;
        choose(at < 0 || who.lines.isEmpty() ? 0 : who.lines.get(Math.min(at, who.lines.size() - 1)).id);
    }

    /** Which one goes first matters: a conversation begins with the first that can. */
    private void move(int way) {
        Talker who = talker();
        int at = who.lines.indexOf(who.line(chosen));
        if (at >= 0 && at + way >= 0 && at + way < who.lines.size()) change(() -> swap(who.lines, at, at + way));
    }

    @Override
    boolean key(String key, boolean control) {
        if (!there()) return false;
        if (control) {
            if (key.equals("key.d")) copy();
            return !List.of("key.z", "key.y", "key.s").contains(key);
        }
        switch (key) {
            case "key.escape" -> view.closePage();
            case "key.delete" -> delete();
            case "key.up" -> step(-1);
            case "key.down" -> step(1);
            default -> { }
        }
        return true;
    }

    // ---- Where the boxes go ----

    private float high(UiPainter painter, Line line) {
        return (2 * INSIDE + WORDS * (1 + lines(painter, words(line), (BOX - 2 * INSIDE) * view.unit(), WORDS_SEEN).size() + line.answers.size())) * view.unit();
    }

    private String words(Line line) {
        return line.text.isBlank() ? view.tr("Nothing said yet") : view.said(line.text);
    }

    /** A column for each answer that it takes to get there, and the lines that nobody gets to under all of them. Each place: x, y, height and whether it is reached. */
    private void place(UiPainter painter, Talker who) {
        if (placesOf == view.editor().revision() && placesUnit == view.unit()) return;
        placesOf = view.editor().revision();
        placesUnit = view.unit();
        Map<Integer, Integer> steps = who.steps();
        Map<Integer, float[]> all = new HashMap<>();
        List<Float> ends = new ArrayList<>();
        float unit = view.unit(), lowest = 0;
        // In the order in which they are reached, so that the strings cross little.
        List<Line> order = new ArrayList<>();
        for (int id : steps.keySet()) order.add(who.line(id));
        for (Line line : order) {
            int column = steps.get(line.id);
            while (ends.size() <= column) ends.add(0f);
            float high = high(painter, line), y = ends.get(column);
            all.put(line.id, new float[] {column * (BOX + APART) * unit, y, high, 1});
            ends.set(column, y + high + UNDER * unit);
            lowest = Math.max(lowest, y + high + UNDER * unit);
        }
        float x = 0;
        for (Line line : who.lines) {
            if (all.containsKey(line.id)) continue;
            all.put(line.id, new float[] {x, lowest + 2 * UNDER * unit, high(painter, line), 0});
            x += (BOX + APART) * unit;
        }
        places = all;
    }

    // ---- What is seen ----

    @Override
    void draw(UiPainter painter, float bar, float side) {
        Talker who = talker();
        if (who == null) return;
        if (who.line(chosen) == null) chosen = 0;
        float unit = view.unit(), pad = PAD * unit;
        painter.rect(0, bar, view.width(), view.height() - bar, 0, GuiColors.SHADE);
        Skin.draw(painter, "gui:inworld_menu_list_background", 0, bar, view.width(), view.height() - bar);
        place(painter, who);
        map(painter, who, side, bar, view.width() - 2 * side, view.height() - bar);
        hint(painter, view.tr("Drag: move   Up and Down: another line   Ctrl+D: copy   Del: delete   Esc: done"), side, view.width() - 2 * side);
        view.panel(painter, 0, bar, side, view.height());
        view.panel(painter, view.width() - side, bar, side, view.height());
        lines(painter, who, pad, bar + pad, side - 2 * pad);
        float x = view.width() - side + pad;
        values(painter, chosen == 0 ? view.tr("The person") : view.tr("Line {0}", chosen), x, bar + pad, side - 2 * pad, view.height());
        if (chosen == 0) person(who);
        else line(who, who.line(chosen));
        end();
    }

    private void lines(UiPainter painter, Talker who, float x, float y, float w) {
        float unit = view.unit(), row = ROW * unit, gap = GAP * unit, half = (w - gap) / 2;
        view.heading(painter, fit(painter, view.tr("Conversation of {0}", view.said(who.called())), w), x, y, w);
        y += row + gap;
        view.button(painter, "Done", x, y, w, row, false, view::closePage);
        y += row + gap;
        view.button(painter, "+ New line", x, y, w, row, false, this::add);
        y += row + gap;
        view.button(painter, "Earlier", x, y, half, row, false, () -> move(-1));
        view.button(painter, "Later", x + half + gap, y, half, row, false, () -> move(1));
        y += row + gap;
        List<String> labels = new ArrayList<>(List.of("The person")), shown = new ArrayList<>(List.of(view.tr("The person")));
        for (Line line : who.lines) {
            labels.add("Line " + line.id);
            shown.add((line.begins ? "> " : "") + line.id + "  " + words(line));
        }
        list(painter, x, y, w, view.height(), labels, shown, chosen == 0 ? 0 : who.lines.indexOf(who.line(chosen)) + 1, index -> choose(index == 0 ? 0 : who.lines.get(index - 1).id));
    }

    private void map(UiPainter painter, Talker who, float x, float y, float w, float h) {
        float unit = view.unit(), edge = view.edge(), text = TEXT * unit, words = WORDS * unit, inside = INSIDE * unit, wide = BOX * unit, margin = 24 * unit;
        float[] on = places.get(chosen);
        if (look && on != null) {
            moveX = Math.clamp(moveX, margin - on[0], Math.max(margin - on[0], w - margin - wide - on[0]));
            moveY = Math.clamp(moveY, margin - on[1], Math.max(margin - on[1], h - 3 * margin - on[2] - on[1]));
        }
        look = false;
        // Not further than what there is.
        float right = 0, low = 0;
        for (float[] each : places.values()) {
            right = Math.max(right, each[0] + wide);
            low = Math.max(low, each[1] + each[2]);
        }
        moveX = Math.clamp(moveX, Math.min(margin, w - 3 * margin - right), margin);
        moveY = Math.clamp(moveY, Math.min(margin, h - 4 * margin - low), margin);
        painter.clip(x, y, w, h);
        if (who.lines.isEmpty()) painter.text(view.tr("Press + New line to begin"), x, y, w, h, text, GuiColors.GRAY, false, 1, 1);
        List<UiPainter.Line> strings = new ArrayList<>();
        float seenX = x + moveX, seenY = y + moveY;
        for (Line line : who.lines) {
            float[] from = places.get(line.id);
            for (int i = 0; from != null && i < line.answers.size(); i++) {
                float[] to = places.get(line.answers.get(i).to);
                // Back to something before it, only the number says it.
                if (to == null || to[0] <= from[0]) continue;
                boolean mine = line.id == chosen || line.answers.get(i).to == chosen;
                int color = mine ? GuiColors.WHITE : GuiColors.GRAY;
                float ax = seenX + from[0] + wide, ay = seenY + from[1] + from[2] - inside - (line.answers.size() - i - 0.5f) * words, bx = seenX + to[0], by = seenY + to[1] + inside + words / 2;
                float turn = bx - (0.25f + 0.5f * (i + 1) / (line.answers.size() + 1)) * APART * unit;
                string(strings, x, y, w, h, ax, ay, turn, ay, edge, color);
                string(strings, x, y, w, h, turn, ay, turn, by, edge, color);
                string(strings, x, y, w, h, turn, by, bx, by, edge, color);
            }
        }
        if (!strings.isEmpty()) painter.lines(strings, x, y, w, h);
        for (Line line : who.lines) {
            float[] place = places.get(line.id);
            if (place == null) continue;
            float bx = seenX + place[0], by = seenY + place[1], bh = place[2];
            if (bx > x + w || bx + wide < x || by > y + h || by + bh < y) continue;
            boolean over = view.pointed(Math.max(x, bx), Math.max(y, by), Math.min(x + w, bx + wide) - Math.max(x, bx), bh) && view.pointed(x, y, w, h);
            Skin.framed(painter, bx, by, wide, bh, edge, line.id == chosen ? GuiColors.WHITE : place[3] == 0 ? GuiColors.RED : over ? GuiColors.GRAY : GuiColors.DARK_GRAY, GuiColors.BLACK);
            view.quiet("Box " + line.id, Math.max(x, bx), Math.max(y, by), Math.min(x + w, bx + wide) - Math.max(x, bx), Math.min(y + h, by + bh) - Math.max(y, by), () -> choose(line.id));
            float at = by + inside, left = bx + inside, room = wide - 2 * inside;
            String signs = place[3] == 0 ? view.tr("Nobody gets here") : line.begins ? view.tr("Begins") : "";
            painter.text("" + line.id, left, at, room, words, text, GuiColors.YELLOW, false, 0, 1);
            painter.text(signs, left + 60 * unit, at, room - 60 * unit, words, text, place[3] == 0 ? GuiColors.RED : GuiColors.GREEN, false, 0, 1);
            String more = (line.when.isEmpty() ? "" : view.tr("If") + " " + line.when.size() + "  ") + (line.does.isEmpty() ? "" : "! " + line.does.size());
            painter.text(more, left, at, room, words, text, GuiColors.AQUA, false, 2, 1);
            at += words;
            for (String part : lines(painter, words(line), room, WORDS_SEEN)) {
                painter.text(part, left, at, room, words, text, line.text.isBlank() ? GuiColors.DETAIL : GuiColors.WHITE, false, 0, 1);
                at += words;
            }
            for (Answer answer : line.answers) {
                boolean lost = answer.to != 0 && who.line(answer.to) == null;
                String to = answer.to == 0 ? view.tr("Ends") : lost ? answer.to + " ?" : "> " + answer.to;
                float end = painter.textWidth(to, text, false) + 6 * unit;
                painter.text("- " + fit(painter, answer.text.isBlank() ? view.tr(answer.to == 0 ? "Goodbye" : "Go on") : view.said(answer.text), room - end - 24 * unit), left, at, room - end, words, text, GuiColors.GRAY, false, 0, 1);
                painter.text(to, left, at, room, words, text, lost ? GuiColors.RED : GuiColors.YELLOW, false, 2, 1);
                at += words;
            }
        }
        painter.unclip();
    }

    /** One straight piece, without what is out of the drawing. */
    private static void string(List<UiPainter.Line> all, float x, float y, float w, float h, float ax, float ay, float bx, float by, float thick, int color) {
        float x0 = Math.clamp(Math.min(ax, bx), x, x + w), x1 = Math.clamp(Math.max(ax, bx), x, x + w), y0 = Math.clamp(Math.min(ay, by), y, y + h), y1 = Math.clamp(Math.max(ay, by), y, y + h);
        boolean flat = ay == by;
        if (flat ? x1 <= x0 || ay < y || ay > y + h : y1 <= y0 || ax < x || ax > x + w) return;
        all.add(new UiPainter.Line(x0, y0, x1, y1, thick, color));
    }

    private void person(Talker who) {
        String id = "talk " + entity + "/";
        text(id + "name", "Name", Talker.MAX_NAME, () -> who.name, text -> who.name = text);
        choice(id + "picture", "Picture", Talker.MAX_WORD, view.choices(who, "picture"), () -> who.picture, text -> who.picture = text);
        note(view.tr("Without a name it has the one of its object, and without a picture its own face."), GuiColors.GRAY);
        note(view.tr("A conversation begins with the first line that begins and whose conditions hold. So the ones for later go over the ones for always."), GuiColors.GRAY);
        note(view.tr("What a player heard, gave and got is of each one. Tasks are of the whole team."), GuiColors.GRAY);
        if (view.tasks()) button("Tasks of the game", view::openTasks);
    }

    private void line(Talker who, Line line) {
        String id = "talk " + entity + "/" + line.id + "/";
        text(id + "text", "Text", Talker.MAX_TEXT, () -> line.text, text -> line.text = text);
        if (!line.text.isBlank()) note(view.said(line.text), GuiColors.GRAY);
        yes(id + "begins", "Begins", () -> line.begins, on -> line.begins = on);
        List<String> ways = new ArrayList<>();
        for (Line other : who.lines) ways.add(way(who, other.id));
        for (int i = 0; i < line.answers.size(); i++) {
            Answer answer = line.answers.get(i);
            part(view.tr("Answer {0}", i + 1), "x answer " + (i + 1), () -> change(() -> line.answers.remove(answer)));
            text(id + "answer " + i, "Says", Talker.MAX_ANSWER, () -> answer.text, text -> answer.text = text);
            value(new EditorView.Property(id + "to " + i, "Goes to", () -> way(who, answer.to), text -> to(who, answer, text), 0, ways, true));
            if (answer.to != 0 && who.line(answer.to) == null) note(view.tr("There is no line {0}", answer.to), GuiColors.RED);
            if (answer.to == 0) button("New line", () -> follow(who, answer));
        }
        if (line.answers.size() < Talker.MAX_ANSWERS) button("+ Answer", () -> change(() -> line.answers.add(new Answer())));
        for (int i = 0; i < line.when.size(); i++) {
            When when = line.when.get(i);
            part(view.tr("Only if"), "x condition " + (i + 1), () -> change(() -> line.when.remove(when)));
            pick(id + "kind " + i, "Condition", WHEN, when.kind.ordinal(), kind -> {
                When.Kind was = when.kind;
                when.kind = When.Kind.values()[kind];
                // The same task still counts in another way.
                if (!was.task() || !when.kind.task()) when.text = "";
                when.number = 1;
            });
            if (when.kind != When.Kind.HEARD) name(who, id + "when " + i, when.kind.task() ? "task" : when.kind == When.Kind.ITEM ? "item" : "signal", () -> when.text, text -> when.text = text);
            if (when.kind.number()) number(id + "number " + i, when.kind == When.Kind.HEARD ? "Line number" : when.kind == When.Kind.ITEM ? "How many" : "Step", 1, Talker.MAX_NUMBER, () -> when.number, v -> when.number = v);
            yes(id + "not " + i, "Not so", () -> when.not, on -> when.not = on);
        }
        if (line.when.size() < Talker.MAX_WHEN) button("+ Condition", () -> change(() -> line.when.add(new When())));
        for (int i = 0; i < line.does.size(); i++) {
            Deed deed = line.does.get(i);
            part(view.tr("What happens"), "x deed " + (i + 1), () -> change(() -> line.does.remove(deed)));
            pick(id + "does " + i, "Does", DEED, deed.kind.ordinal(), kind -> {
                deed.kind = Deed.Kind.values()[kind];
                deed.text = "";
                deed.number = 1;
            });
            String field = switch (deed.kind) {
                case SIGNAL -> "sends";
                case GIVE, TAKE -> "item";
                case START, FINISH -> "task";
                case SCENE -> "scene";
                case COINS -> null;
            };
            if (field != null) name(who, id + "deed " + i, field, () -> deed.text, text -> deed.text = text);
            if (deed.kind.number()) number(id + "many " + i, "How many", deed.kind == Deed.Kind.COINS ? -Talker.MAX_NUMBER : 1, Talker.MAX_NUMBER, () -> deed.number, v -> deed.number = v);
        }
        if (line.does.size() < Talker.MAX_DEEDS) button("+ Deed", () -> change(() -> line.does.add(new Deed())));
        if (line.does.stream().anyMatch(deed -> deed.kind.once())) {
            yes(id + "again", "Each time", () -> line.again, on -> line.again = on);
            note(view.tr("What it gives and takes, it does once for each player. With Each time, always."), GuiColors.GRAY);
        }
        button("Copy line", this::copy);
        button("Delete line", this::delete);
    }

    private void name(Talker who, String key, String field, Supplier<String> get, Consumer<String> set) {
        switch (field) {
            case "item" -> choice(key, "What item", Talker.MAX_WORD, view.choices(who, field), get, set);
            case "task" -> known(key, "Task", Talker.MAX_WORD, view.choices(who, field), "The game has no task with this name", get, set);
            case "scene" -> known(key, "Object", Talker.MAX_WORD, view.choices(who, field), "No object with this name has a scene", get, set);
            case "sends" -> signal(key, Signals.Way.SENDS, Talker.MAX_WORD, get, set);
            default -> signal(key, Signals.Way.HEARS, Talker.MAX_WORD, get, set);
        }
    }

    private static final String END = "0";

    private String way(Talker who, int id) {
        Line line = who.line(id);
        return id == 0 ? "" : line == null ? id + " ?" : id + "  " + CutsceneView.cut(line.text, 60);
    }

    /** The number at the beginning is what counts. */
    private boolean to(Talker who, Answer answer, String text) {
        String clean = text.strip();
        if (clean.isEmpty() || clean.equals(END)) {
            answer.to = 0;
            return true;
        }
        java.util.regex.Matcher number = java.util.regex.Pattern.compile("^(\\d{1,6})(\\D.*)?$", java.util.regex.Pattern.DOTALL).matcher(clean);
        if (!number.matches() || who.line(Integer.parseInt(number.group(1))) == null) return false;
        answer.to = Integer.parseInt(number.group(1));
        return true;
    }
}
