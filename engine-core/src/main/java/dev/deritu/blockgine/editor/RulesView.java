package dev.deritu.blockgine.editor;

import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.List;

/**
 * The rules of a game in the editor: one object with one component, in a scene of its own, which is what the editor has open meanwhile. What there is to
 * say comes from the game in parts, see {@link EditorHost#ruleParts}.
 */
final class RulesView extends Page {
    private static final float CARD = 460, INSIDE = 9, UNDER = 12, PICTURE = 48;
    private int chosen;
    /** What a value is when nobody touched it, to see at once what this game changed. */
    private Component usual;

    RulesView(EditorView view) {
        super(view);
    }

    private Entity entity() {
        List<Entity> all = List.copyOf(view.editor().scene().entities());
        return all.isEmpty() || all.getFirst().components().isEmpty() ? null : all.getFirst();
    }

    private Component rules() {
        return entity().components().iterator().next();
    }

    @Override
    boolean apart() {
        return true;
    }

    @Override
    String document() {
        return EditorHost.RULES;
    }

    @Override
    boolean save() {
        return view.saveOfGame();
    }

    @Override
    boolean there() {
        return entity() != null;
    }

    private void choose(int part) {
        chosen = part;
        toTheTop();
    }

    private void start(int which) {
        change(() -> view.host().startRules(rules(), which));
        toTheTop();
    }

    @Override
    boolean key(String key, boolean control) {
        if (!there()) return false;
        if (control) return !List.of("key.z", "key.y", "key.s").contains(key);
        switch (key) {
            case "key.escape" -> view.leavePage();
            case "key.up", "key.down" -> choose(Math.clamp(chosen + (key.equals("key.up") ? -1 : 1), 0, view.host().ruleParts().size() - 1));
            default -> { }
        }
        return true;
    }

    @Override
    void draw(UiPainter painter, float bar, float side) {
        if (!there()) return;
        Entity entity = entity();
        Component rules = rules();
        List<EditorHost.RulePart> parts = view.host().ruleParts();
        chosen = Math.clamp(chosen, 0, parts.size() - 1);
        if (usual == null || usual.getClass() != rules.getClass()) usual = view.host().usualRules();
        float unit = view.unit(), pad = PAD * unit, row = ROW * unit, gap = GAP * unit, w = side - 2 * pad, y = bar + pad;
        painter.rect(0, bar, view.width(), view.height() - bar, 0, GuiColors.SHADE);
        Skin.draw(painter, "gui:inworld_menu_list_background", 0, bar, view.width(), view.height() - bar);
        cards(painter, entity, rules, parts, side, bar, view.width() - 2 * side, view.height() - bar);
        hint(painter, view.tr("They are for every level of the game. The goal of a level wins where it says something, but it brings back nothing that is taken away here."), side, view.width() - 2 * side);
        view.panel(painter, 0, bar, side, view.height());
        view.panel(painter, view.width() - side, bar, side, view.height());
        view.heading(painter, view.tr(EditorHost.RULES), pad, y, w);
        y += row + gap;
        view.heading(painter, fit(painter, view.tr("Start from"), w), pad, y, w);
        y += row + gap;
        List<String> starts = view.host().ruleStarts();
        for (int i = 0; i < starts.size(); i++) {
            int which = i;
            view.button(painter, starts.get(i), pad, y, w, row, false, () -> start(which));
            y += row + gap;
        }
        y += gap;
        list(painter, pad, y, w, view.height(), parts.stream().map(part -> "Rules " + part.title()).toList(), parts.stream().map(part -> view.tr(part.title())).toList(), chosen, this::choose);
        EditorHost.RulePart part = parts.get(chosen);
        values(painter, view.tr(part.title()), view.width() - side + pad, bar + pad, w, view.height());
        for (EditorView.Property property : view.fields(entity, rules, part.fields())) value(property);
        note(view.tr(part.text()), GuiColors.GRAY);
        for (String wrong : view.host().ruleProblems(rules, part)) note(wrong, GuiColors.YELLOW);
        end();
    }

    /** Every part with its values, in as many columns as there is room for. What is not as usual shines. */
    private void cards(UiPainter painter, Entity entity, Component rules, List<EditorHost.RulePart> parts, float x, float y, float w, float h) {
        float unit = view.unit(), line = WORDS * unit, inside = INSIDE * unit, under = UNDER * unit, margin = 24 * unit;
        int columns = Math.max(1, (int) ((w - 2 * margin + under) / (CARD * unit + under)));
        float wide = columns == 1 ? Math.min(CARD * unit, w - 2 * margin) : CARD * unit, left = x + (w - columns * wide - (columns - 1) * under) / 2;
        float[] high = new float[columns];
        moveX = 0;
        painter.clip(x, y, w, h);
        for (int i = 0; i < parts.size(); i++) {
            int index = i, column = 0;
            for (int other = 1; other < columns; other++) if (high[other] < high[column]) column = other;
            EditorHost.RulePart part = parts.get(i);
            List<EditorView.Property> values = view.fields(entity, rules, part.fields()), before = view.fields(entity, usual, part.fields());
            float head = PICTURE * unit, tall = 2 * inside + head + values.size() * line, at = left + column * (wide + under), top = y + margin + moveY + high[column];
            high[column] += tall + under;
            float seenFrom = Math.max(y, top), seen = Math.min(y + h, top + tall) - seenFrom;
            if (seen <= 0) continue;
            Skin.framed(painter, at, top, wide, tall, view.edge(), index == chosen ? GuiColors.WHITE : view.pointed(at, seenFrom, wide, seen) ? GuiColors.GRAY : GuiColors.DARK_GRAY, GuiColors.BLACK);
            view.quiet("Part " + part.title(), at, seenFrom, wide, seen, () -> choose(index));
            painter.image(part.picture(), at + inside, top + inside, PICTURE * unit, PICTURE * unit, GuiColors.WHITE);
            painter.text(view.tr(part.title()), at + 2 * inside + PICTURE * unit, top + inside, wide - 3 * inside - PICTURE * unit, PICTURE * unit, TEXT * unit, GuiColors.YELLOW, false, 0, 1);
            for (int k = 0; k < values.size(); k++) {
                EditorView.Property value = values.get(k);
                String said = view.host().ruleSays(value.key().substring(value.key().lastIndexOf('/') + 1), view.valued(value));
                String now = value.get().get(), was = before.stream().filter(each -> each.key().equals(value.key())).map(each -> each.get().get()).findFirst().orElse(now);
                float lineTop = top + inside + head + k * line, half = Math.max((wide - 2 * inside) * 0.5f, wide - 3 * inside - painter.textWidth(said, TEXT * unit, false));
                painter.text(fit(painter, view.tr(value.label()), half - inside), at + inside, lineTop, half, line, TEXT * unit, GuiColors.GRAY, false, 0, 1);
                painter.text(fit(painter, said, wide - 2 * inside - half), at + inside + half, lineTop, wide - 2 * inside - half, line, TEXT * unit, now.equals(was) ? GuiColors.GRAY : GuiColors.WHITE, false, 2, 1);
            }
        }
        float all = 0;
        for (float each : high) all = Math.max(all, each);
        moveY = Math.clamp(moveY, Math.min(0, h - 4 * margin - all), 0);
        painter.unclip();
    }
}
