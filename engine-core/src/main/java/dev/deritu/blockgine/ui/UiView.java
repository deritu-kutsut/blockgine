package dev.deritu.blockgine.ui;

import dev.deritu.blockgine.core.Language;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Lays out, draws and clicks one document for a screen size. */
public final class UiView {
    public record Rect(float x, float y, float width, float height) {
        boolean contains(float px, float py) {
            return px >= x && py >= y && px < x + width && py < y + height;
        }
    }

    private final UiDocument document;
    private final Bindings bindings;
    private final Language language;
    private final Map<Integer, Rect> boxes = new HashMap<>();
    /** The place of each element in the document, by its id. */
    private final Map<Integer, Integer> places = new HashMap<>();
    /** The value of each row of hearts, the one before it fell, and until when both are seen. */
    private record Hurt(float now, float before, long until) {}

    private final Map<Integer, Hurt> hurts = new HashMap<>();
    private float scale = 1, screenWidth = -1, screenHeight = -1;
    private int chosen = -1;
    /** How many steps larger the plain texts are, and the elements that grow with them. */
    private int larger;
    private final Set<Integer> grows = new HashSet<>();
    private float grown = 1;

    /** What it draws. Whoever wants to change it makes another one. */
    public UiDocument document() {
        return document;
    }

    public UiView(UiDocument document, Bindings bindings) {
        this(document, bindings, new Language());
    }

    public UiView(UiDocument document, Bindings bindings, Language language) {
        this.language = language;
        this.document = document;
        this.bindings = bindings;
        for (UiDocument.Element e : document.elements) places.put(e.id, places.size());
        growing();
    }

    /** Something to press: its name, its place and its action. {@code slides}: it is dragged, and has values from one side to the other. */
    public record Spot(String name, Rect box, String action, boolean slides) {}

    /** What can be pressed now, in the order of the document. What another one covers is not there. */
    public List<Spot> spots() {
        List<Spot> spots = new ArrayList<>();
        boolean[] shown = visible();
        for (int i = 0; i < shown.length; i++) {
            UiDocument.Element e = document.elements.get(i);
            if (!shown[i] || e.action.isEmpty()) continue;
            Rect r = boxes.get(e.id);
            if (r.width >= 1 && r.height >= 1 && top(shown, r.x + r.width / 2, r.y + r.height / 2) == e) spots.add(new Spot(e.id + " " + e.name, r, e.action, e.kind == UiDocument.Kind.BAR));
        }
        return spots;
    }

    /** Whether this box was made larger, and how much: a text of the engine next to it can do the same. */
    public static float grown(float pixel, int steps) {
        // By whole pixels, so that the letters stay sharp.
        return steps <= 0 ? 1 : Math.max(pixel + 1, Math.round(pixel * (1 + steps / 3f))) / pixel;
    }

    /** Makes the plain texts larger, by steps, from 0. They go away from the edge that they are held to, so that they do not come over each other. */
    public void larger(int steps) {
        if (steps == larger) return;
        larger = steps;
        screenWidth = -1;
    }

    /** The plain texts held to a place of the screen. Those in a box have no room to grow, and a number over a bar belongs to it. */
    private void growing() {
        Set<Integer> parents = new HashSet<>();
        for (UiDocument.Element e : document.elements) parents.add(e.parent);
        for (UiDocument.Element e : document.elements) {
            if (e.parent != 0 || parents.contains(e.id) || e.text.isEmpty() || e.kind == UiDocument.Kind.BAR || e.kind == UiDocument.Kind.BUTTON || e.kind == UiDocument.Kind.TOGGLE) continue;
            if (e.anchorLeft != e.anchorRight || e.anchorTop != e.anchorBottom || e.look.equals("text:outline")) continue;
            // A title is large as it is.
            if (document.pixel == 0 || e.fontSize <= 10 * document.pixel) grows.add(e.id);
        }
    }

    /** Not over the edge of the screen: it moves in, and is cut when it is wider. */
    private static Rect inside(Rect r, float width, float height) {
        float w = Math.min(r.width, width), h = Math.min(r.height, height);
        return new Rect(Math.clamp(r.x + (r.width - w) / 2, 0, width - w), Math.clamp(r.y, 0, height - h), w, h);
    }

    public void layout(float width, float height) {
        layout(width, height, 0);
    }

    /**
     * {@code chosen} is the size of the interface of Minecraft, for a design that is made of its pixels, or 0 for the largest that fits. The others
     * follow the rule of the CanvasScaler of Unity, which is what Lienzo UI previews.
     */
    public void layout(float width, float height, int chosen) {
        if (width == screenWidth && height == screenHeight && chosen == this.chosen) return;
        screenWidth = width;
        screenHeight = height;
        this.chosen = chosen;
        scale = document.pixel > 0 ? GuiSprites.unit(width, height, chosen) / document.pixel
                : (float) (Math.pow(width / document.width, 1 - document.match) * Math.pow(height / document.height, document.match));
        grown = grown(document.pixel > 0 ? scale * document.pixel : 3, larger);
        boxes.clear();
        moved.clear();
        Rect screen = new Rect(0, 0, width, height);
        for (UiDocument.Element e : document.elements) {
            Rect p = e.parent == 0 ? screen : boxes.get(e.parent);
            boolean larger = grown > 1 && grows.contains(e.id);
            float x0 = p.x + p.width * e.anchorLeft + e.left * scale, x1 = p.x + p.width * e.anchorRight + e.right * scale;
            float y0 = p.y + p.height * e.anchorTop + e.top * scale, y1 = p.y + p.height * e.anchorBottom + e.bottom * scale;
            if (larger) {
                // The one next to the edge stays there, and the others make room for it.
                float top = Float.POSITIVE_INFINITY, bottom = Float.POSITIVE_INFINITY;
                for (UiDocument.Element other : document.elements) {
                    if (!grows.contains(other.id) || other.anchorTop != e.anchorTop || other.anchorLeft != e.anchorLeft) continue;
                    top = Math.min(top, other.top);
                    bottom = Math.min(bottom, -other.bottom);
                }
                float more = (grown - 1) * scale;
                x0 += e.left * more;
                x1 += e.right * more;
                y0 += (e.anchorTop == 0 ? e.top - top : e.anchorTop == 1 ? e.top + bottom : e.top) * more;
                y1 += (e.anchorTop == 0 ? e.bottom - top : e.anchorTop == 1 ? e.bottom + bottom : e.bottom) * more;
            }
            // In a design of pixels each box begins in a whole one, and its size already is.
            if (document.pixel > 0) {
                x1 += Math.round(x0) - x0;
                y1 += Math.round(y0) - y0;
                x0 = Math.round(x0);
                y0 = Math.round(y0);
            }
            Rect box = new Rect(x0, y0, Math.max(0, x1 - x0), Math.max(0, y1 - y0));
            boxes.put(e.id, larger && e.parent == 0 ? inside(box, width, height) : box);
        }
    }

    /** Where the elements were that something else moved down. */
    private final java.util.Map<Integer, Rect> moved = new java.util.HashMap<>();

    /** An element begins at {@code y} when its own place is over it, because something else is there now. With 0 it goes back. */
    public void lower(String name, float y) {
        UiDocument.Element element = document.find(name);
        Rect now = element == null ? null : boxes.get(element.id);
        if (now == null) return;
        Rect usual = moved.getOrDefault(element.id, now);
        float to = Math.max(usual.y, y);
        if (now.y == to) return;
        moved.putIfAbsent(element.id, usual);
        boxes.put(element.id, new Rect(usual.x, to, usual.width, usual.height));
    }

    public Rect box(String name) {
        UiDocument.Element element = document.find(name);
        return element == null ? null : boxes.get(element.id);
    }

    /** The same, but null for one that is not seen now. */
    public Rect seen(String name) {
        UiDocument.Element element = document.find(name);
        return element == null || !visible()[places.get(element.id)] ? null : boxes.get(element.id);
    }

    /** The same by the number of the element, for an editor: null when there is none. */
    public Rect box(int id) {
        return boxes.get(id);
    }

    /** The numbers of the elements that are seen now, from the back to the front, without the texts that have faded. */
    public List<Integer> seen() {
        List<Integer> seen = new ArrayList<>();
        boolean[] shown = visible();
        for (int i = 0; i < shown.length; i++) {
            UiDocument.Element e = document.elements.get(i);
            if (shown[i] && (e.bindFade.isEmpty() || bindings.number(e.bindFade, 1) > 0)) seen.add(e.id);
        }
        return seen;
    }

    public Bindings bindings() {
        return bindings;
    }

    /** How many pixels of the screen each unit of the design takes. */
    public float scale() {
        return scale;
    }

    /** What the players read in an element, and the size of its letters. */
    public String said(UiDocument.Element e) {
        return bindings.format(language.tr(e.text));
    }

    public float letters(UiDocument.Element e) {
        return e.fontSize * scale;
    }

    /** How many pixels of the screen each one of Minecraft takes in this design. */
    public int pixel() {
        return document.pixel > 0 ? Math.max(1, Math.round(scale * document.pixel)) : GuiSprites.unit(screenWidth, screenHeight);
    }

    public void draw(UiPainter painter, float mouseX, float mouseY) {
        painter.pixel(pixel());
        UiDocument.Element told = null;
        if (document.background >>> 24 != 0) painter.rect(0, 0, screenWidth, screenHeight, 0, document.background);
        boolean[] shown = visible();
        for (int i = 0; i < shown.length; i++) {
            if (!shown[i]) continue;
            UiDocument.Element e = document.elements.get(i);
            Rect r = boxes.get(e.id);
            if (!e.tip.isEmpty() && r.contains(mouseX, mouseY)) told = e;
            float radius = Math.min(e.radius * scale, Math.min(r.width, r.height) / 2);
            boolean over = !e.action.isEmpty() && r.contains(mouseX, mouseY);
            if (e.look.isEmpty() || e.kind == UiDocument.Kind.TEXT || !looks(painter, e, r, over)) switch (e.kind) {
                case GROUP, TEXT -> { }
                case PANEL -> panel(painter, e, r, radius, e.fill);
                case ELLIPSE -> {
                    float s = e.strokeWidth * scale;
                    if (s > 0) painter.ellipse(r.x, r.y, r.width, r.height, e.stroke);
                    painter.ellipse(r.x + s, r.y + s, r.width - 2 * s, r.height - 2 * s, e.fill);
                }
                case BUTTON -> panel(painter, e, r, radius, over ? lighter(e.fill) : e.fill);
                case BAR -> {
                    float value = value(e);
                    painter.rect(r.x, r.y, r.width, r.height, radius, e.track);
                    if (value > 0) painter.rect(r.x, r.y, Math.max(r.width * value, 2 * radius), r.height, radius, e.fill);
                }
                case TOGGLE -> panel(painter, e, r, radius, on(e) ? e.fill : e.track);
                case IMAGE -> {
                    if (e.image.isEmpty()) painter.rect(r.x, r.y, r.width, r.height, radius, e.fill);
                    else painter.image(e.image, r.x, r.y, r.width, r.height, GuiColors.WHITE);
                }
            }
            if (!e.text.isEmpty() && r.width >= 1) text(painter, e, r);
        }
        if (told != null) Skin.tooltip(painter, List.of(new Skin.Line(bindings.format(language.tr(told.tip)), GuiColors.WHITE)), mouseX, mouseY, screenWidth, screenHeight, pixel());
    }

    private void text(UiPainter painter, UiDocument.Element e, Rect r) {
        String text = said(e);
        float size = e.fontSize * scale;
        if (grown > 1 && grows.contains(e.id) && (r.height >= size * grown * 2 || painter.textWidth(text, size * grown, e.bold) <= r.width)) size *= grown;
        // A design without pixels of its own has texts of any size, which become smaller to fit.
        for (; document.pixel == 0 && size >= 20 && r.height < size * 2 && painter.textWidth(text, size, e.bold) > r.width; size -= 10);
        int alpha = e.bindFade.isEmpty() ? 255 : Math.round(255 * Math.clamp(bindings.number(e.bindFade, 1), 0, 1));
        if (alpha > 0) Looks.text(painter, e, r, text, size, GuiColors.alpha(e.textColor, (e.textColor >>> 24) * alpha / 255));
    }

    private float value(UiDocument.Element e) {
        return Math.clamp(e.bindValue.isEmpty() ? e.value : bindings.number(e.bindValue, e.value), 0, 1);
    }

    private boolean on(UiDocument.Element e) {
        return e.bindValue.isEmpty() ? e.value >= 0.5f : bindings.flag(e.bindValue, false);
    }

    /** Draws the element as Minecraft would. Returns false when this Minecraft has no such picture, and then its colours are used. */
    private boolean looks(UiPainter painter, UiDocument.Element e, Rect r, boolean over) {
        if (Looks.shade(painter, e.look, r.x, r.y, r.width, r.height)) return true;
        if (!e.look.startsWith(GuiSprites.GUI)) {
            painter.image(e.look, r.x, r.y, r.width, r.height, GuiColors.WHITE);
            return true;
        }
        if (e.kind == UiDocument.Kind.BAR) {
            float value = value(e);
            if (e.look.equals(Skin.SLIDER)) Skin.slider(painter, r.x, r.y, r.width, r.height, pixel(), value, over);
            else if (!e.look.startsWith(Skin.HEARTS)) Skin.bar(painter, e.look, r.x, r.y, r.width, r.height, value, e.fill, e.track);
            else {
                long now = Skin.ticks();
                Hurt last = hurts.get(e.id), hurt = last == null ? new Hurt(value, value, 0) : value < last.now ? new Hurt(value, now < last.until ? last.before : last.now, now + Skin.BLINK) : new Hurt(value, last.before, last.until);
                hurts.put(e.id, hurt);
                Skin.hearts(painter, e.look, e.icons, r.x, r.y, r.width, r.height, value, hurt.before, hurt.until - now, e.fill, e.track);
            }
            return true;
        }
        String look = e.kind == UiDocument.Kind.TOGGLE && on(e) ? e.look + "_selected" : e.look;
        return over && Skin.draw(painter, look + "_highlighted", r.x, r.y, r.width, r.height) || Skin.draw(painter, look, r.x, r.y, r.width, r.height);
    }

    /** The action under the pointer, or null. The element on top wins. */
    public String click(float x, float y) {
        UiDocument.Element e = top(visible(), x, y);
        return e == null ? null : e.action;
    }

    private UiDocument.Element top(boolean[] shown, float x, float y) {
        for (int i = document.elements.size() - 1; i >= 0; i--) {
            UiDocument.Element e = document.elements.get(i);
            if (!e.action.isEmpty() && shown[i] && boxes.get(e.id).contains(x, y)) return e;
        }
        return null;
    }

    /** How far along the element with this action a place is, from 0 to 1, for one that is dragged. */
    public float along(String action, float x) {
        for (UiDocument.Element e : document.elements) {
            Rect r = boxes.get(e.id);
            // The handle does not leave the box.
            float half = Skin.HANDLE * pixel() / 2f;
            if (e.action.equals(action)) return Math.clamp((x - r.x - half) / Math.max(1, r.width - 2 * half), 0, 1);
        }
        return 0;
    }

    /** Whether the player can see something to click for this action: with an area, inside the screen and with a text or a colour. */
    public boolean offers(String action) {
        boolean[] shown = visible();
        boolean found = false;
        for (int i = 0; i < shown.length; i++) {
            UiDocument.Element e = document.elements.get(i);
            if (!shown[i] || !e.action.equals(action)) continue;
            Rect r = boxes.get(e.id);
            boolean drawn = e.fill >>> 24 > 40 || !e.text.isEmpty() && e.textColor >>> 24 > 40;
            found |= r != null && drawn && r.width >= 24 && r.height >= 12 && r.x >= 0 && r.y >= 0 && r.x + r.width <= screenWidth + 1 && r.y + r.height <= screenHeight + 1;
        }
        return found;
    }

    /** Which elements are seen now, in the order of the document. */
    private boolean[] visible() {
        boolean[] shown = new boolean[document.elements.size()];
        for (int i = 0; i < shown.length; i++) {
            UiDocument.Element e = document.elements.get(i);
            shown[i] = e.visible && (e.parent == 0 || shown[places.get(e.parent)]) && (e.bindVisible.isEmpty() || bindings.flag(e.bindVisible, false));
        }
        return shown;
    }

    private void panel(UiPainter painter, UiDocument.Element e, Rect r, float radius, int fill) {
        float s = e.strokeWidth * scale;
        if (s > 0) painter.rect(r.x, r.y, r.width, r.height, radius, e.stroke);
        painter.rect(r.x + s, r.y + s, r.width - 2 * s, r.height - 2 * s, Math.max(0, radius - s), fill);
    }

    private static int lighter(int color) {
        int r = Math.min(255, (color >> 16 & 255) + 30), g = Math.min(255, (color >> 8 & 255) + 30), b = Math.min(255, (color & 255) + 30);
        return color & 0xFF000000 | r << 16 | g << 8 | b;
    }
}
