package dev.deritu.blockgine.ui;

import dev.deritu.blockgine.logic.Cutscene;
import dev.deritu.blockgine.logic.CutsceneTrack;
import java.util.List;
import java.util.function.UnaryOperator;

/** What a scene shows over the world: the darkness, the two black bands and what somebody says, written letter by letter. */
public final class CutsceneOverlay {
    /** In pixels of Minecraft. */
    private static final float WIDE = 300, LINE = 10, PAD = 8, FACE = 32, GAP = 6;
    /** How high each band is, next to the screen, and how long they take to come. */
    private static final float BAND = 0.09f, BAND_SECONDS = 0.4f;

    /** The lines of the last text, which do not change while it is written. */
    private Cutscene.Step cut;
    private String words;
    private float room;
    private List<String> lines = List.of();

    /** {@code tr} gives a text in the language of the player, and {@code hint} is what the lower corner says, or an empty text. */
    public void draw(UiPainter painter, CutsceneTrack track, float time, float x, float y, float width, float height, float pixel, UnaryOperator<String> tr, String hint) {
        float dark = track.dark(time);
        if (dark > 0) painter.rect(x, y, width, height, 0, GuiColors.alpha(GuiColors.BLACK, Math.round(255 * dark)));
        float band = Math.round(height * BAND * Math.clamp(time / BAND_SECONDS, 0, 1));
        if (band > 0) {
            painter.rect(x, y, width, band, 0, GuiColors.BLACK);
            painter.rect(x, y + height - band, width, band, 0, GuiColors.BLACK);
        }
        Cutscene.Step text = track.text(time);
        if (text != null && !text.text.isBlank()) says(painter, text, CutsceneTrack.typed(text, time), x, y, width, height, pixel, tr);
        if (!hint.isEmpty()) painter.text(hint, x + 6 * pixel, y + height - 14 * pixel, width - 12 * pixel, 8 * pixel, LINE * pixel, GuiColors.GRAY, false, 2, 1);
    }

    private void says(UiPainter painter, Cutscene.Step text, int typed, float x, float y, float width, float height, float pixel, UnaryOperator<String> tr) {
        boolean face = !text.picture.isBlank();
        float w = Math.min(WIDE * pixel, width - 16 * pixel), left = face ? (FACE + PAD) * pixel : 0, wide = w - 2 * PAD * pixel - left, size = LINE * pixel;
        String said = tr.apply(text.text);
        if (cut != text || room != wide || !said.equals(words)) {
            cut = text;
            room = wide;
            words = said;
            lines = Skin.wrap(painter, said, size, wide);
        }
        String who = text.who.isBlank() ? "" : tr.apply(text.who);
        float rows = lines.size() * LINE + (who.isEmpty() ? 0 : LINE + 2), h = (Math.max(face ? FACE : 0, rows) + 2 * PAD) * pixel;
        // Over the band, or on it when the screen is low.
        float left0 = Math.round(x + (width - w) / 2), top = Math.round(Math.max(y + GAP * pixel, Math.min(y + height * (1 - BAND) - GAP * pixel, y + height - 20 * pixel) - h));
        Skin.popup(painter, left0, top, w, h, pixel);
        if (face) {
            Skin.slot(painter, left0 + PAD * pixel, top + PAD * pixel, FACE * pixel);
            float item = Math.round(FACE * pixel / 18);
            painter.image("item:" + text.picture.strip(), left0 + PAD * pixel + item, top + PAD * pixel + item, FACE * pixel - 2 * item, FACE * pixel - 2 * item, GuiColors.WHITE);
        }
        float at = top + PAD * pixel, from = left0 + PAD * pixel + left;
        if (!who.isEmpty()) {
            painter.text(who, from, at, wide, 8 * pixel, size, GuiColors.YELLOW, false, 0, 1);
            at += (LINE + 2) * pixel;
        }
        for (String line : lines) {
            if (typed <= 0) break;
            // Some more room than it needs, or a line that just fits would move.
            painter.text(typed >= line.length() ? line : line.substring(0, line.offsetByCodePoints(0, line.codePointCount(0, typed))), from, at, wide + 4 * pixel, 8 * pixel, size, GuiColors.WHITE, false, 0, 1);
            typed -= line.length() + 1;
            at += LINE * pixel;
        }
    }
}
