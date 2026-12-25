package dev.deritu.blockgine.editor;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.ui.GuiSprites;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiDocument;
import dev.deritu.blockgine.ui.UiDocument.Kind;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.ui.UiView;
import dev.deritu.blockgine.ui.UiView.Rect;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** What a player would suffer with a design, looked for in windows of several sizes and in each moment of the game. */
final class ScreenCheck {
    /** A window. {@code chosen} is the size of the interface that the player asks Minecraft for, or 0 for the largest that fits. */
    record Size(String name, int width, int height, int chosen) {}

    static final List<Size> SIZES = List.of(new Size("Large window", 1920, 1080, 0), new Size("Usual window", 1280, 720, 0), new Size("Small window", 640, 480, 0), new Size("Wide window", 3440, 1440, 0), new Size("Small interface", 1920, 1080, 2));

    /** {@code element} is 0 when it is about the whole design. The others are places of {@link #SIZES} and of the moments of the game. */
    record Warning(String text, int element, int size, int moment) {}

    /** Under these many pixels of Minecraft a button is hard to press. */
    private static final int LEAST_WIDTH = 16, LEAST_HEIGHT = 12;
    /** How much of the smaller one may be covered, and how much of the screen something takes to be a background. */
    private static final float COVERED = 0.3f, WHOLE = 0.9f;

    /** Something with a place that the player looks at. */
    private record Thing(int id, String name, Kind kind, Rect box) {}

    private final UiPainter painter;
    private final Language language;
    private final List<Warning> found = new ArrayList<>();
    /** Each thing is said once, for the first window where it happens. */
    private final Set<String> said = new HashSet<>();

    /** The names of those that have only a place, because the game draws them. */
    private final Set<String> special = new HashSet<>();

    private ScreenCheck(UiPainter painter, Language language) {
        this.painter = painter;
        this.language = language;
    }

    static List<Warning> of(UiPainter painter, ScreenHost host, String screen, UiDocument document, Language language) {
        ScreenCheck check = new ScreenCheck(painter, language);
        for (ScreenHost.Special one : host.specials(screen)) check.special.add(one.element());
        List<ScreenHost.Moment> moments = host.moments(screen);
        for (int moment = 0; moment < moments.size(); moment++) {
            UiView view = new UiView(document, moments.get(moment).data(), language);
            for (int at = 0; at < SIZES.size(); at++) {
                Size size = SIZES.get(at);
                view.layout(size.width, size.height, size.chosen);
                if (moment == 0 && at == 0) for (String text : host.misses(screen, view)) check.found.add(new Warning(text, 0, 0, 0));
                float pixel = view.pixel();
                check.look(document, view, host.zones(screen, moments.get(moment), view, size.width, size.height, pixel), at, moment, pixel);
            }
        }
        return check.found;
    }

    private void say(String key, String text, int element, int size, int moment) {
        if (said.add(key)) found.add(new Warning(text, element, size, moment));
    }

    private void look(UiDocument document, UiView view, List<ScreenHost.Zone> zones, int at, int moment, float pixel) {
        Size size = SIZES.get(at);
        String window = language.tr(size.name);
        Map<Integer, UiDocument.Element> all = new HashMap<>();
        List<Thing> things = new ArrayList<>();
        for (UiDocument.Element e : document.elements) all.put(e.id, e);
        for (int id : view.seen()) {
            UiDocument.Element e = all.get(id);
            Rect box = view.box(id);
            // A window over everything, such as the one of a victory, and what is under it no longer matters.
            if (box.width() >= size.width * WHOLE && box.height() >= size.height * WHOLE) {
                if (e.kind != Kind.GROUP && e.kind != Kind.TEXT) things.clear();
                continue;
            }
            Rect drawn = drawn(view, e, box, pixel);
            if (drawn == null) continue;
            if (!e.action.isEmpty() && (box.width() < LEAST_WIDTH * pixel - 1 || box.height() < LEAST_HEIGHT * pixel - 1)) say("small " + id, language.tr("{0} is too small to press", e.name), id, at, moment);
            if (e.kind == Kind.BUTTON && e.action.isEmpty()) say("idle " + id, language.tr("{0} does nothing when it is pressed", e.name), id, at, moment);
            if (out(drawn, size, pixel)) say("out " + id, language.tr("{0} goes out of the screen: {1}", e.name, window), id, at, moment);
            else if (e.kind == Kind.TEXT && e.look.isEmpty() && one(view, e, box) && painter.textWidth(view.said(e), view.letters(e), e.bold) > box.width() * 1.3f) {
                say("long " + id, language.tr("The text of {0} does not fit in its box: {1}", e.name, window), id, at, moment);
            }
            for (Thing other : things) {
                if (inside(all, e, other.id) || inside(all, all.get(other.id), id) || written(other.kind, e.kind)) continue;
                if (shared(other.box, drawn) > COVERED) say("over " + Math.min(id, other.id) + " " + Math.max(id, other.id), language.tr("{0} is over {1}: {2}", e.name, other.name, window), id, at, moment);
            }
            for (ScreenHost.Zone zone : zones) if (shared(zone.box(), drawn) > COVERED) say("zone " + id, language.tr("{0} is where the game draws this: {1}. {2}", e.name, language.tr(zone.name()), window), id, at, moment);
            things.add(new Thing(id, e.name, e.kind, drawn));
        }
    }

    /** Its letters go in one line. */
    private static boolean one(UiView view, UiDocument.Element e, Rect box) {
        return box.height() < view.letters(e) * 1.8f;
    }

    /** The part of its box where the player sees something, or null for what is only a background. */
    private Rect drawn(UiView view, UiDocument.Element e, Rect box, float pixel) {
        String text = view.said(e);
        return switch (e.kind) {
            case GROUP -> special.contains(e.name) ? box : null;
            case ELLIPSE -> null;
            case PANEL -> e.look.startsWith("item:") ? box : null;
            case BUTTON, BAR, TOGGLE, IMAGE -> box;
            case TEXT -> {
                if (text.isBlank()) yield null;
                float size = view.letters(e), pad = e.look.startsWith(GuiSprites.GUI) ? 11 * size / 10 : 0;
                List<String> lines = one(view, e, box) ? List.of(text) : Skin.wrap(painter, text, size, Math.max(1, box.width() - 2 * pad));
                float wide = 0, high = Math.min(box.height(), lines.size() * size * 0.9f + 2 * pad);
                for (String line : lines) wide = Math.max(wide, painter.textWidth(line, size, e.bold) + 2 * pad);
                wide = Math.min(wide, box.width());
                yield wide <= 0 ? null : new Rect(box.x() + (box.width() - wide) * e.align / 2, box.y() + (pad > 0 ? 0 : (box.height() - high) * e.valign / 2), wide, high);
            }
        };
    }

    private static boolean out(Rect box, Size size, float pixel) {
        return box.x() < -pixel || box.y() < -pixel || box.x() + box.width() > size.width + pixel || box.y() + box.height() > size.height + pixel;
    }

    /** A text over a bar or a picture is there to be read on it. */
    private static boolean written(Kind under, Kind over) {
        return over == Kind.TEXT && (under == Kind.BAR || under == Kind.IMAGE || under == Kind.PANEL);
    }

    private static boolean inside(Map<Integer, UiDocument.Element> all, UiDocument.Element e, int other) {
        for (int up = e.parent; up != 0; up = all.get(up).parent) if (up == other) return true;
        return false;
    }

    /** How much of the smaller one the other one covers, from 0 to 1. */
    private static float shared(Rect a, Rect b) {
        float w = Math.min(a.x() + a.width(), b.x() + b.width()) - Math.max(a.x(), b.x()), h = Math.min(a.y() + a.height(), b.y() + b.height()) - Math.max(a.y(), b.y());
        if (w <= 0 || h <= 0) return 0;
        return w * h / Math.max(1, Math.min(a.width() * a.height(), b.width() * b.height()));
    }
}
