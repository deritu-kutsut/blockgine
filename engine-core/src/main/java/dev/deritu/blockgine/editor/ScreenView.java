package dev.deritu.blockgine.editor;

import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import dev.deritu.blockgine.scene.Slide;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.GuiSprites;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiDesign;
import dev.deritu.blockgine.ui.UiDocument;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.ui.UiView;
import dev.deritu.blockgine.ui.UiView.Rect;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The screens of a game, such as its HUD, as the players will see them, to change them with the mouse. They are designs of Lienzo UI, and
 * {@link UiDesign} keeps what that program wrote. While it is open the editor has a scene with a {@link ScreenDesign} for each one.
 */
final class ScreenView extends Page {
    private static final SceneSerializer DESIGNS = new SceneSerializer().register("screen design", ScreenDesign.class);
    private static final Slide SHARE;

    static {
        try {
            SHARE = ScreenDesign.class.getDeclaredField("SHARE").getAnnotation(Slide.class);
        } catch (NoSuchFieldException e) {
            throw new IllegalStateException(e);
        }
    }

    static final String DOCUMENT = "Screens of the game";
    /** What a value says for nothing. Each one has another name. */
    private static final String NONE = "none:", INSIDE = "in:";
    private static final Map<String, String> NOTHING = Map.of("visible", "Always", "action", "Nothing", "look", "Its own colours", "bind", "Nothing", "fade", "Never", "image", "No picture", "add", "Choose one");
    private static final Map<String, Integer> COLORS = colors();
    /** The places to hold to: left, middle, right and all along, for the top, the middle, the bottom and all the way down. */
    private static final String[] HELD = {"Top left", "Top", "Top right", "All along the top", "Left side", "Middle", "Right side", "All along the middle", "Bottom left", "Bottom", "Bottom right", "All along the bottom",
            "Left side, all the way down", "Middle, all the way down", "Right side, all the way down", "All of it", "A place of its own"};
    private static final double[][] ENDS = {{0, 0}, {0.5, 0.5}, {1, 1}, {0, 1}};
    private static final String[] ALIGNED = {"To the left", "In the middle", "To the right"};
    /** In pixels of Minecraft. The key G goes from one to the next. */
    private static final int[] GRID = {1, 5, 10};
    private static final Pattern DATA = Pattern.compile("\\{([^{}]*)}");
    private static final int LEFT = 1, TOP = 2, RIGHT = 4, BOTTOM = 8;
    /** The corners and the sides where the size is changed. */
    private static final int[] HANDLES = {LEFT | TOP, TOP, TOP | RIGHT, RIGHT, RIGHT | BOTTOM, BOTTOM, BOTTOM | LEFT, LEFT};

    /** One of those that can be added. The size is in pixels of Minecraft. */
    private record New(String label, String kind, String look, int width, int height) {}

    private static final List<New> NEW = List.of(new New("Text", "Text", "", 120, 8), new New("Button", "Button", "gui:widget/button", 150, 20), new New("Bar", "Slider", "gui:boss_bar/blue", 182, 5), new New("Item icon", "Panel", "item:diamond", 16, 16),
            new New("Picture", "Image", "", 32, 32), new New("Panel", "Panel", "gui:popup/background", 120, 60), new New("Disc", "Ellipse", "", 32, 32), new New("Yes or no", "Toggle", "gui:widget/checkbox", 17, 17), new New("Group", "Empty", "", 120, 60));

    private final ScreenHost host;
    /** The texts of each file that this page knows of, because it read or wrote them: any other one is of somebody else. */
    private final Map<String, Set<String>> known = new HashMap<>();
    /** Why a file cannot be used, by its screen. */
    private final Map<String, String> damaged = new HashMap<>();
    /** What was on the disk when saving was refused, by its screen. */
    private final Map<String, String> warned = new HashMap<>();
    private final List<ScreenHost.Moment> moments = new ArrayList<>();
    private String screen;
    private int moment, size = 1, grid, zoom;
    private final Set<Integer> chosen = new LinkedHashSet<>();
    /** Those that were made here and were not held to anything by hand: they hold to what is closest. */
    private final Set<Integer> fresh = new HashSet<>();

    // What is on screen, and what it was made of.
    private UiDesign design;
    private String read;
    private int version, viewed = -1, pictures = -1, checked = -1, drawnWith = -1;
    private String spoken = "", checkedIn = "";
    private ScreenHost.Moment viewedAt;
    private UiView shown;
    /** The elements that this game takes away, with the reason. */
    private Map<Integer, String> lost = Map.of();
    private List<ScreenCheck.Warning> warnings = List.of();
    /** Where the window is drawn, how much smaller than it is, and its size before that. */
    private float left, top, drawn = 1, wide = 1, high = 1;
    /** The part of the page for it. */
    private float areaX, areaY, areaW, areaH;

    // What the pointer does.
    private boolean pressed, moved, again;
    private int handle;
    private float fromX, fromY;
    private Object begun;
    private final Map<Integer, double[]> starts = new LinkedHashMap<>();
    /** Where a side sticks to something, across and down, in units of the design, or not a number. */
    private double guideX = Double.NaN, guideY = Double.NaN;
    private boolean trying;

    ScreenView(EditorView view, ScreenHost host) {
        super(view);
        this.host = host;
        host.open();
        choose(host.screens().getFirst());
    }

    private static Map<String, Integer> colors() {
        Map<String, Integer> all = new LinkedHashMap<>();
        Object[] pairs = {"White", GuiColors.WHITE, "Yellow", GuiColors.YELLOW, "Gold", GuiColors.GOLD, "Red", GuiColors.RED, "Dark red", GuiColors.DARK_RED, "Green", GuiColors.GREEN, "Dark green", GuiColors.DARK_GREEN, "Aqua", GuiColors.AQUA, "Dark aqua", GuiColors.DARK_AQUA,
                "Blue", GuiColors.BLUE, "Dark blue", GuiColors.DARK_BLUE, "Pink", GuiColors.LIGHT_PURPLE, "Purple", GuiColors.DARK_PURPLE, "Gray", GuiColors.GRAY, "Dark gray", GuiColors.DARK_GRAY, "Black", GuiColors.BLACK, "Text of a chest", GuiColors.LABEL, "Window of a chest", GuiColors.WINDOW,
                "Slot of a chest", GuiColors.SLOT, "Stone of the buttons", GuiColors.BUTTON, "Dark window", GuiColors.POPUP, "Shade", GuiColors.SHADE, "Light shade", GuiColors.CAPTION, "Nothing", 0};
        for (int i = 0; i < pairs.length; i += 2) all.put((String) pairs[i], (Integer) pairs[i + 1]);
        return all;
    }

    /** The texts that are made here from parts, for the test of the translations. */
    static List<String> texts() {
        List<String> all = new ArrayList<>(NOTHING.values());
        all.addAll(COLORS.keySet());
        for (ScreenCheck.Size size : ScreenCheck.SIZES) all.add(size.name());
        for (New one : NEW) all.add(one.label);
        return all;
    }

    // ---- The files ----

    /** Reads them, and gives the editor something to change, undo and save. */
    SceneEditor begin() {
        Scene scene = new Scene();
        for (String name : host.screens()) {
            ScreenDesign file = scene.create(name).add(new ScreenDesign());
            file.screen = name;
            known.put(name, new HashSet<>());
            try {
                String text = host.read(name);
                known.get(name).add(text == null ? "" : text);
                if (text == null) continue;
                UiDesign.read(text);
                file.text = text;
            } catch (IllegalArgumentException e) {
                damaged.put(name, String.valueOf(e.getMessage()));
            }
        }
        return new SceneEditor(DESIGNS, DESIGNS.write(scene));
    }

    private ScreenDesign file(String name) {
        for (ScreenDesign one : view.editor().scene().all(ScreenDesign.class)) if (one.screen.equals(name)) return one;
        return null;
    }

    @Override
    boolean apart() {
        return true;
    }

    @Override
    String document() {
        return DOCUMENT;
    }

    @Override
    boolean there() {
        return file(screen) != null;
    }

    @Override
    boolean save() {
        List<String> changed = new ArrayList<>();
        try {
            for (String name : host.screens()) {
                String text = file(name).text, disk;
                try {
                    disk = host.read(name);
                    if (disk == null) disk = "";
                } catch (IllegalArgumentException e) {
                    // Perhaps another program broke it, or the last save did not end.
                    damaged.putIfAbsent(name, String.valueOf(e.getMessage()));
                    disk = null;
                }
                // One that cannot be used stays until there is another one for its place.
                if (text.equals(disk) || damaged.containsKey(name) && text.isEmpty()) continue;
                boolean other = disk != null && !known.get(name).contains(disk);
                if (other && !disk.equals(warned.put(name, disk))) {
                    view.message(view.tr("Another program has changed {0} since you opened it. Press Save again to write yours in its place: the other one stays as a copy", view.tr(name)));
                    return false;
                }
                changed.add(name);
            }
            for (String name : changed) {
                String text = file(name).text;
                host.save(name, text.isEmpty() ? null : text, damaged.containsKey(name) || warned.containsKey(name) || text.isEmpty());
                known.get(name).add(text);
            }
            view.editor().save(text -> {});
        } catch (RuntimeException e) {
            view.message(view.tr("Could not save: {0}", view.sentence(String.valueOf(e.getMessage()))));
            return false;
        }
        for (String name : changed) {
            damaged.remove(name);
            warned.remove(name);
        }
        for (String name : host.screens()) {
            String text = file(name).text, wrong = text.isEmpty() ? null : host.wrong(name, text);
            if (wrong != null) return view.written(view.tr("Saved, but the game cannot use it yet: {0}", view.sentence(wrong)));
        }
        return view.written(view.tr("Saved"));
    }

    // ---- What is on screen ----

    private void choose(String name) {
        if (name.equals(screen)) return;
        screen = name;
        moments.clear();
        moments.addAll(host.moments(name));
        moment = 0;
        zoom = 0;
        moveX = moveY = 0;
        chosen.clear();
        fresh.clear();
        design = null;
        read = null;
        viewed = checked = -1;
        toTheTop();
    }

    /** The design that is changed, or null while the game has none. */
    private UiDesign design() {
        String text = file(screen).text;
        if (!text.equals(read)) {
            read = text;
            design = text.isEmpty() ? null : UiDesign.read(text);
            version++;
            if (design == null) chosen.clear();
            else chosen.removeIf(id -> !design.has(id));
        }
        return design;
    }

    /** One change that can be undone. */
    private void change(Consumer<UiDesign> how) {
        change(() -> put(how));
    }

    /** The same for a value of the panel, which the editor already makes one. */
    private void put(Consumer<UiDesign> how) {
        UiDesign now = design();
        if (now == null) return;
        how.accept(now);
        write();
    }

    private void write() {
        read = design.write();
        file(screen).text = read;
        version++;
    }

    private ScreenHost.Moment now() {
        return moments.get(moment);
    }

    /** A design as the players of this game see it, with its pictures. */
    private UiView made(UiDesign design, ScreenHost.Moment at) {
        return new UiView(host.fitted(screen, document(design)), at.data(), view.language());
    }

    private UiDocument document(UiDesign design) {
        UiDocument document = design.convert().document();
        for (UiDocument.Element e : document.elements) {
            if (e.image.isEmpty()) continue;
            String image = host.image(file(e));
            e.image = image == null ? "" : image;
        }
        return document;
    }

    private static String file(UiDocument.Element e) {
        return end(e.image);
    }

    private static String end(String path) {
        return path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1);
    }

    /** Lays out the window of the size that is chosen in the middle of the page. */
    private void window(UiDesign design) {
        String language = view.language().code();
        if (viewed != version || pictures != host.version() || viewedAt != now() || !spoken.equals(language)) {
            shown = made(design, now());
            lost = host.lost(screen, design.convert().document());
            viewed = version;
            pictures = host.version();
            viewedAt = now();
            spoken = language;
        }
        ScreenCheck.Size of = ScreenCheck.SIZES.get(size);
        if (shown.document().pixel > 0) {
            // All of it takes the room that there is. Closer goes by whole pixels of Minecraft, as sharp as in the game.
            float unit = GuiSprites.unit(of.width(), of.height(), of.chosen()), w = of.width() / unit, h = of.height() / unit, fits = Math.min(areaW / w, areaH / h);
            int whole = Math.max(1, (int) fits) + zoom;
            wide = w * whole;
            high = h * whole;
            shown.layout(wide, high, whole);
            drawn = zoom == 0 ? fits / whole : 1;
        } else {
            wide = of.width();
            high = of.height();
            shown.layout(wide, high, of.chosen());
            drawn = Math.min(areaW / wide, areaH / high) * (1 + zoom * 0.5f);
        }
        float spareX = Math.max(0, wide * drawn - areaW) / 2 + (zoom > 0 ? 40 * view.unit() : 0), spareY = Math.max(0, high * drawn - areaH) / 2 + (zoom > 0 ? 40 * view.unit() : 0);
        moveX = Math.clamp(moveX, -spareX, spareX);
        moveY = Math.clamp(moveY, -spareY, spareY);
        left = Math.round(areaX + (areaW - wide * drawn) / 2 + moveX);
        top = Math.round(areaY + (areaH - high * drawn) / 2 + moveY);
    }

    /** How many pixels of the screen one unit of the design takes. */
    private float scale() {
        return shown.scale() * drawn;
    }

    /** The size of the window in units of the design. */
    private double across() {
        return wide / shown.scale();
    }

    private double down() {
        return high / shown.scale();
    }

    private void picture(UiPainter painter, boolean edited) {
        painter.clip(areaX, areaY, areaW, areaH);
        painter.scaled(left, top, drawn, () -> screen(painter, wide, high));
        if (edited) marks(painter);
        painter.unclip();
    }

    /** All that the player would see. */
    private void screen(UiPainter painter, float width, float height) {
        float pixel = shown.pixel();
        painter.clip(0, 0, width, height);
        painter.pixel(shown.pixel());
        painter.rect(0, 0, width, height, 0, GuiColors.DARK_GRAY);
        // The world of the title of Minecraft, whose horizon goes in the middle.
        float side = 1024 * Math.max(pixel, (float) Math.ceil(Math.max(width, height) / 1024));
        Skin.draw(painter, "gui:title/background/panorama_0", (width - side) / 2, (height - side) / 2, side, side);
        shown.draw(painter, trying ? view.mouseX() : -1e6f, trying ? view.mouseY() : -1e6f);
        host.over(painter, screen, shown, width, height, pixel);
        painter.unclip();
    }

    private void frame(UiPainter painter, float x, float y, float w, float h, float thick, int color) {
        painter.rect(x, y, w, thick, 0, color);
        painter.rect(x, y + h - thick, w, thick, 0, color);
        painter.rect(x, y, thick, h, 0, color);
        painter.rect(x + w - thick, y, thick, h, 0, color);
    }

    /** Its place on the screen of the editor. */
    private Rect place(int id) {
        Rect box = shown.box(id);
        if (box == null && lost.containsKey(id) && design != null && design.has(id)) {
            // Nobody sees it in this game, but its author may move it.
            double[] own = design.seen(id, across(), down());
            float scale = scale();
            return new Rect(left + (float) own[0] * scale, top + (float) own[1] * scale, (float) own[2] * scale, (float) own[3] * scale);
        }
        return box == null ? null : new Rect(left + box.x() * drawn, top + box.y() * drawn, box.width() * drawn, box.height() * drawn);
    }

    private void marks(UiPainter painter) {
        float edge = Math.max(1, view.edge() / 2), unit = view.unit();
        frame(painter, left - edge, top - edge, wide * drawn + 2 * edge, high * drawn + 2 * edge, edge, GuiColors.GRAY);
        for (ScreenHost.Zone zone : host.zones(screen, now(), shown, wide, high, shown.pixel())) {
            Rect box = zone.box();
            float x = left + box.x() * drawn, y = top + box.y() * drawn, w = box.width() * drawn, h = box.height() * drawn;
            painter.rect(x, y, w, h, 0, GuiColors.CAPTION);
            painter.text(view.tr(zone.name()), x, y, w, h, TEXT * unit, GuiColors.GRAY, false, 1, 1);
        }
        int over = pressed || !inside() ? 0 : under().stream().findFirst().orElse(0);
        if (over != 0 && !chosen.contains(over)) box(painter, place(over), edge, GuiColors.GRAY);
        for (int id : chosen) {
            Rect at = place(id);
            if (at != null && lost.containsKey(id)) painter.rect(at.x(), at.y(), at.width(), at.height(), 0, GuiColors.CAPTION);
            box(painter, at, edge, GuiColors.YELLOW);
        }
        if (chosen.size() == 1) for (int each : HANDLES) {
            Rect at = handle(each);
            if (at != null) Skin.framed(painter, at.x(), at.y(), at.width(), at.height(), edge, GuiColors.BLACK, handle == each || handle == 0 && within(at, 0) ? GuiColors.WHITE : GuiColors.YELLOW);
        }
        if (!Double.isNaN(guideX)) painter.rect(left + (float) guideX * scale(), areaY, edge, areaH, 0, GuiColors.AQUA);
        if (!Double.isNaN(guideY)) painter.rect(areaX, top + (float) guideY * scale(), areaW, edge, 0, GuiColors.AQUA);
    }

    private void box(UiPainter painter, Rect at, float edge, int color) {
        if (at != null) frame(painter, at.x() - edge, at.y() - edge, at.width() + 2 * edge, at.height() + 2 * edge, edge, color);
    }

    /** The place of a handle of the only one that is chosen, or null. */
    private Rect handle(int which) {
        Rect box = place(chosen.iterator().next());
        if (box == null) return null;
        float side = 15 * view.unit(), x = box.x() + box.width() * ((which & LEFT) != 0 ? 0 : (which & RIGHT) != 0 ? 1 : 0.5f), y = box.y() + box.height() * ((which & TOP) != 0 ? 0 : (which & BOTTOM) != 0 ? 1 : 0.5f);
        // Outside of the box, or a small one could not be moved.
        x += (which & LEFT) != 0 ? -side / 2 : (which & RIGHT) != 0 ? side / 2 : 0;
        y += (which & TOP) != 0 ? -side / 2 : (which & BOTTOM) != 0 ? side / 2 : 0;
        return new Rect(x - side / 2, y - side / 2, side, side);
    }

    private boolean within(Rect box, float more) {
        return view.mouseX() >= box.x() - more && view.mouseY() >= box.y() - more && view.mouseX() < box.x() + box.width() + more && view.mouseY() < box.y() + box.height() + more;
    }

    /** Whether the pointer is on the picture of the window, and not on the lines and buttons around it. */
    private boolean inside() {
        return view.mouseX() >= areaX && view.mouseX() < areaX + areaW && view.mouseY() >= areaY && view.mouseY() < areaY + areaH;
    }

    /** The elements under the pointer, from the front to the back, and then the groups, which nobody sees. */
    private List<Integer> under() {
        List<Integer> found = new ArrayList<>(), groups = new ArrayList<>();
        for (int id : shown.seen().reversed()) {
            if (!design.has(id) || !within(place(id), 0)) continue;
            if (design.kind(id).equals("Empty") && special(design.name(id)) == null) groups.add(id);
            else found.add(id);
        }
        found.addAll(groups);
        return found;
    }

    // ---- The pointer ----

    @Override
    boolean press(boolean shift) {
        if (design() == null || !inside() || shown == null) return false;
        fromX = view.mouseX();
        fromY = view.mouseY();
        moved = again = false;
        handle = 0;
        if (chosen.size() == 1 && !shift) for (int each : HANDLES) if (handle(each) instanceof Rect at && within(at, 2)) handle = each;
        List<Integer> found = under();
        if (handle == 0) {
            if (found.isEmpty()) {
                if (!shift) chosen.clear();
                toTheTop();
                return false;
            }
            int first = found.getFirst();
            if (shift) {
                if (!chosen.remove(first)) chosen.add(first);
                toTheTop();
                return true;
            }
            // What is chosen may be under something else, and is what one wants to move.
            again = found.stream().anyMatch(chosen::contains);
            if (!again) {
                chosen.clear();
                chosen.add(first);
                toTheTop();
            }
        }
        pressed = true;
        return true;
    }

    @Override
    void drag() {
        if (!pressed) return;
        float dx = view.mouseX() - fromX, dy = view.mouseY() - fromY;
        if (!moved) {
            if (Math.hypot(dx, dy) < 3) return;
            moved = true;
            begun = view.editor().begin();
            starts.clear();
            for (int id : design.roots(chosen)) starts.put(id, design.box(id));
        }
        guideX = guideY = Double.NaN;
        if (handle != 0) resize(dx / scale(), dy / scale());
        else shift(dx / scale(), dy / scale());
        // The text is written once, at the end.
        version++;
        view.editor().touch();
    }

    /** The box around all that moves, on the window, as it was when it began. */
    private double[] whole() {
        double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE;
        for (var each : starts.entrySet()) {
            double[] was = each.getValue(), now = design.box(each.getKey()), seen = design.seen(each.getKey(), across(), down());
            // Both places move by the same.
            double x = seen[0] + was[0] - now[0], y = seen[1] + was[1] - now[1];
            x0 = Math.min(x0, x);
            y0 = Math.min(y0, y);
            x1 = Math.max(x1, x + seen[2] + was[2] - now[2]);
            y1 = Math.max(y1, y + seen[3] + was[3] - now[3]);
        }
        return new double[] {x0, y0, x1, y1};
    }

    private void shift(double dx, double dy) {
        double[] box = whole();
        double x = stick(dx, true, box[0], (box[0] + box[2]) / 2, box[2]), y = stick(dy, false, box[1], (box[1] + box[3]) / 2, box[3]);
        starts.forEach((id, was) -> design.put(id, new double[] {was[0] + x, was[1] + y, was[2], was[3]}));
    }

    private void resize(double dx, double dy) {
        int id = starts.keySet().iterator().next();
        double[] was = starts.get(id), box = whole();
        double pixel = design.pixel(), x0 = 0, y0 = 0, x1 = 0, y1 = 0;
        if ((handle & LEFT) != 0) x0 = Math.min(stick(dx, true, box[0]), was[2] - pixel);
        if ((handle & RIGHT) != 0) x1 = Math.max(stick(dx, true, box[2]), pixel - was[2]);
        if ((handle & TOP) != 0) y0 = Math.min(stick(dy, false, box[1]), was[3] - pixel);
        if ((handle & BOTTOM) != 0) y1 = Math.max(stick(dy, false, box[3]), pixel - was[3]);
        design.put(id, new double[] {was[0] + x0, was[1] + y0, was[2] + x1 - x0, was[3] + y1 - y0});
    }

    /** How much something really moves: to where one of these lines of it is next to a side or a middle of another element or of the window, or else by whole steps. */
    private double stick(double by, boolean flat, double... lines) {
        double pixel = design.pixel(), nearest = 6 * view.unit() / scale(), best = Double.NaN, goal = Double.NaN;
        Set<Integer> moving = new HashSet<>();
        for (int id : starts.keySet()) moving.addAll(design.family(id));
        List<double[]> others = new ArrayList<>();
        others.add(flat ? new double[] {0, across()} : new double[] {0, down()});
        for (int id : shown.seen()) {
            if (moving.contains(id) || !design.has(id)) continue;
            double[] seen = design.seen(id, across(), down());
            others.add(flat ? new double[] {seen[0], seen[0] + seen[2]} : new double[] {seen[1], seen[1] + seen[3]});
        }
        for (double[] other : others) for (double to : new double[] {other[0], (other[0] + other[1]) / 2, other[1]}) for (double line : lines) {
            double needs = to - line;
            if (Math.abs(needs - by) >= nearest) continue;
            nearest = Math.abs(needs - by);
            best = needs;
            goal = to;
        }
        if (!Double.isNaN(best)) {
            if (flat) guideX = goal;
            else guideY = goal;
            return Math.round(best / pixel) * pixel;
        }
        double step = GRID[grid] * pixel;
        // The lines of the grid begin at the side of the window, but what is held to another place stays on whole pixels from there.
        return Math.round((GRID[grid] == 1 ? by : Math.round((lines[0] + by) / step) * step - lines[0]) / pixel) * pixel;
    }

    @Override
    void release() {
        if (!pressed) return;
        pressed = false;
        guideX = guideY = Double.NaN;
        if (moved) {
            hold();
            write();
            view.editor().end(begun);
        } else if (again && handle == 0) {
            // Another press in the same place goes to what is under it.
            List<Integer> found = under();
            int at = -1;
            for (int i = 0; i < found.size(); i++) if (chosen.contains(found.get(i))) at = i;
            if (!found.isEmpty()) {
                int next = found.get((at + 1) % found.size());
                chosen.clear();
                chosen.add(next);
                toTheTop();
            }
        }
        handle = 0;
        begun = null;
    }

    /** The new ones hold to the part of the window where they are, so that they stay there in any other window. */
    private void hold() {
        for (int id : starts.keySet()) {
            if (!fresh.contains(id) || design.parent(id) != 0) continue;
            double[] seen = design.seen(id, across(), down()), anchors = new double[4];
            for (int i = 0; i < 2; i++) {
                double middle = (seen[i] + seen[i + 2] / 2) / (i == 0 ? across() : down());
                anchors[i] = anchors[i + 2] = middle < 1 / 3.0 ? 0 : middle > 2 / 3.0 ? 1 : 0.5;
            }
            design.hold(id, 0, anchors, across(), down());
        }
    }

    @Override
    boolean dragging() {
        return pressed && moved;
    }

    @Override
    boolean wheel(float amount) {
        zoom = Math.clamp(zoom + (amount > 0 ? 1 : -1), 0, 4);
        return true;
    }

    @Override
    boolean drop(List<Path> files) {
        for (Path file : files) {
            if (file.getFileName() == null || !file.getFileName().toString().toLowerCase(Locale.ROOT).matches(".*\\.(png|jpe?g)")) continue;
            if (design() == null) {
                view.message(view.tr("Start the design first"));
                return true;
            }
            try {
                String name = host.add(file);
                int one = chosen.size() == 1 ? chosen.iterator().next() : 0;
                if (one != 0 && design.kind(one).equals("Image")) change(design -> design.set(one, "image", name));
                else add(NEW.stream().filter(each -> each.kind.equals("Image")).findFirst().orElseThrow(), name);
                view.written(view.tr("{0} is now in the folder ui of the game", name));
            } catch (IllegalArgumentException e) {
                view.message(view.sentence(String.valueOf(e.getMessage())));
            }
            return true;
        }
        return false;
    }

    // ---- The keys ----

    @Override
    boolean key(String key, boolean control) {
        return key(key, control, false);
    }

    @Override
    boolean key(String key, boolean control, boolean shift) {
        if (trying) {
            if (key.equals("key.escape")) trying = false;
            return true;
        }
        if (control) {
            if (key.equals("key.d")) duplicate();
            return !List.of("key.z", "key.y", "key.s").contains(key);
        }
        int step = shift ? 10 : GRID[grid];
        switch (key) {
            case "key.escape" -> {
                if (chosen.isEmpty()) view.leavePage();
                chosen.clear();
                toTheTop();
            }
            case "key.delete" -> delete();
            case "key.g" -> {
                grid = (grid + 1) % GRID.length;
                view.message(view.tr("Steps of {0} pixels", GRID[grid]));
            }
            case "key.left" -> nudge(-step, 0);
            case "key.right" -> nudge(step, 0);
            case "key.up" -> nudge(0, -step);
            case "key.down" -> nudge(0, step);
            default -> { }
        }
        return true;
    }

    private void nudge(int x, int y) {
        if (design() == null || chosen.isEmpty()) return;
        change(design -> design.move(chosen, x * design.pixel(), y * design.pixel()));
    }

    private void delete() {
        if (design() == null || chosen.isEmpty()) return;
        List<Integer> gone = List.copyOf(chosen);
        change(design -> design.delete(gone));
        chosen.clear();
        toTheTop();
    }

    private void duplicate() {
        if (design() == null || chosen.isEmpty()) return;
        List<Integer> made = new ArrayList<>();
        change(design -> made.addAll(design.duplicate(chosen, 4 * design.pixel(), 4 * design.pixel())));
        chosen.clear();
        chosen.addAll(made);
    }

    private void add(New what, String image) {
        if (design() == null || shown == null) return;
        int[] made = {0};
        change(design -> {
            double pixel = design.pixel(), w = what.width * pixel, h = what.height * pixel;
            double x = Math.round((design.width() - w) / 2 / pixel) * pixel, y = Math.round((design.height() - h) / 2 / pixel) * pixel;
            // Not over the last one.
            for (boolean free = false; !free;) {
                free = true;
                for (int id : design.ids()) {
                    double[] box = design.box(id);
                    if (design.parent(id) != 0 || Math.abs(box[0] - x) >= pixel || Math.abs(box[1] - y) >= pixel) continue;
                    free = false;
                    y += 10 * pixel;
                }
            }
            int id = made[0] = design.add(what.kind, view.tr(what.label), new double[] {x, y, w, h});
            boolean written = what.kind.equals("Text") || what.kind.equals("Button");
            design.paint(id, "fill", switch (what.kind) {
                case "Text", "Empty", "Image" -> 0;
                case "Button" -> GuiColors.BUTTON;
                case "Panel" -> GuiColors.POPUP;
                default -> GuiColors.BLUE;
            });
            if (what.kind.equals("Slider") || what.kind.equals("Toggle")) design.paint(id, "fill2", GuiColors.BLACK);
            design.set(id, "text", written ? view.tr(what.label) : "");
            design.paint(id, "text_color", GuiColors.WHITE);
            design.set(id, "font_size", 10 * pixel);
            design.set(id, "align", 1);
            design.set(id, "valign", 1);
            design.own(id, "look", what.look);
            if (image != null) design.set(id, "image", image);
        });
        fresh.add(made[0]);
        select(made[0]);
    }

    private void add(ScreenHost.Special what) {
        if (design() == null || shown == null) return;
        int there = design.find(what.element());
        if (there != 0) {
            select(there);
            return;
        }
        change(design -> {
            double pixel = design.pixel(), w = what.width() * pixel, h = what.height() * pixel;
            int id = design.add("Empty", what.element(), new double[] {Math.round((design.width() - w) / 2 / pixel) * pixel, Math.round((design.height() - h) / 2 / pixel) * pixel, w, h});
            design.paint(id, "fill", 0);
            design.set(id, "text", "");
            fresh.add(id);
        });
        select(design.find(what.element()));
    }

    /** Chooses one, in a moment when the players see it. */
    private void select(int id) {
        chosen.clear();
        chosen.add(id);
        toTheTop();
        if (seen(moment, id)) return;
        for (int i = 0; i < moments.size(); i++) {
            if (!seen(i, id)) continue;
            moment = i;
            return;
        }
    }

    private boolean seen(int moment, int id) {
        return new UiView(host.fitted(screen, design().convert().document()), moments.get(moment).data()).seen().contains(id);
    }

    private ScreenHost.Special special(String name) {
        for (ScreenHost.Special one : host.specials(screen)) if (one.element().equals(name)) return one;
        return null;
    }

    // ---- To try it ----

    /** Whether the title fills the window, to press its buttons. */
    boolean trying() {
        return trying;
    }

    private void tryIt() {
        if (design() == null) return;
        String wrong = host.wrong(screen, file(screen).text);
        if (wrong != null) {
            view.message(view.sentence(wrong));
            return;
        }
        // A screen that belongs to a match is seen in one.
        if (host.tried(screen, "") == null) {
            if (!save()) return;
            if (view.levelUnsaved()) view.message(view.tr("The level has changes that are not saved, and they are not in this match"));
            view.tryLevel();
            return;
        }
        trying = true;
    }

    private void trial(UiPainter painter) {
        window(design());
        wide = view.width();
        high = view.height();
        shown.layout(wide, high, view.scale());
        screen(painter, wide, high);
        painter.pixel(Math.max(1, Math.round(view.edge())));
        hint(painter, view.tr("This is a trial with examples. Esc: back to the editor"), 0, view.width());
        view.quiet("Trial", 0, 0, view.width(), view.height(), () -> {
            String action = shown.click(view.mouseX(), view.mouseY());
            if (action == null) return;
            String said = host.tried(screen, action);
            if (said == null) trying = false;
            else if (!said.isEmpty()) view.message(said);
        });
    }

    // ---- The panels ----

    @Override
    void draw(UiPainter painter, float bar, float side) {
        UiDesign design = design();
        if (design == null) trying = false;
        if (trying) {
            trial(painter);
            return;
        }
        float unit = view.unit(), pad = PAD * unit, row = ROW * unit, gap = GAP * unit, w = side - 2 * pad, middle = view.width() - 2 * side;
        painter.rect(0, bar, view.width(), view.height() - bar, 0, GuiColors.BLACK);
        areaX = side + pad;
        areaW = middle - 2 * pad;
        List<Spot> turns = turns(painter, areaW), tools = design == null ? List.of() : spots(painter, List.of(view.tr("Try it"), view.tr("Warnings ({0})", warnings.size()), view.tr("Closer"), view.tr("All of it")), 4, areaW);
        float over = bar + pad + (turns.getLast().line + 1) * (row + gap);
        areaY = over + (tools.isEmpty() ? 1 : tools.getLast().line + 1) * (row + gap);
        areaH = view.height() - areaY - (2 * WORDS + 9) * unit;
        if (design == null) nothing(painter, bar, side);
        else {
            window(design);
            picture(painter, true);
            look(painter);
        }
        strip(painter, turns, tools, side + pad, bar + pad, over);
        hint(painter, view.tr(design == null ? "Esc: back" : "Drag: move   Another click: what is under it   Shift: several   Arrows: a little   G: steps   Ctrl+D: duplicate   Wheel: closer"), side, middle);
        view.panel(painter, 0, bar, side, view.height());
        view.panel(painter, view.width() - side, bar, side, view.height());
        float y = bar + pad, half = (w - gap) / 2;
        List<String> all = host.screens();
        for (int i = 0; i < all.size(); i++) {
            String name = all.get(i);
            view.button(painter, name, pad + i % 2 * (half + gap), y + i / 2 * (row + gap), half, row, name.equals(screen), () -> choose(name));
        }
        y += (all.size() + 1) / 2 * (row + gap);
        if (design != null) elements(painter, design, pad, y, w);
        float x = view.width() - side + pad;
        if (design == null || chosen.isEmpty()) about(painter, design, x, bar + pad, w);
        else if (chosen.size() > 1) several(painter, x, bar + pad, w);
        else one(painter, design, chosen.iterator().next(), x, bar + pad, w);
        end();
    }

    /** What is wrong is looked for again after each change, but not while something moves. */
    private void look(UiPainter painter) {
        if (pressed || checked == version && drawnWith == pictures && checkedIn.equals(spoken)) return;
        drawnWith = pictures;
        checked = version;
        checkedIn = spoken;
        List<ScreenCheck.Warning> all = new ArrayList<>();
        String wrong = host.wrong(screen, file(screen).text);
        if (wrong != null) all.add(new ScreenCheck.Warning(view.tr("The game cannot use it: {0}", view.sentence(wrong)), 0, size, moment));
        all.addAll(ScreenCheck.of(painter, host, screen, host.fitted(screen, document(design)), view.language()));
        warnings = all;
    }

    /** The place of one of several buttons: its line, how far it is from the left and how wide. */
    private record Spot(int line, float x, float width) {}

    /** As many in a line as fit with their whole text, all of them as wide or each one as its text needs. */
    private List<Spot> spots(UiPainter painter, List<String> shown, int most, float w) {
        float[] needs = new float[shown.size()];
        for (int i = 0; i < needs.length; i++) needs[i] = painter.textWidth(shown.get(i), TEXT * view.unit(), false) + 12 * view.unit();
        return spots(needs, most, w);
    }

    private List<Spot> spots(float[] needs, int most, float w) {
        float gap = GAP * view.unit(), edge = view.edge();
        List<Spot> spots = new ArrayList<>();
        for (int from = 0, line = 0, count; from < needs.length; from += count, line++) {
            float each = w, all = needs[from], longest = all;
            for (count = Math.min(most, needs.length - from); count > 1; count--) {
                each = (float) Math.floor((w - gap * (count - 1)) / count / edge) * edge;
                all = longest = 0;
                for (int i = from; i < from + count; i++) {
                    all += needs[i];
                    longest = Math.max(longest, needs[i]);
                }
                // A pixel for each one, because their sides go on whole ones.
                if (all + count * edge <= w - gap * (count - 1)) break;
            }
            if (count == 1) each = w;
            float x = 0, spare = (w - gap * (count - 1) - all) / count;
            for (int i = 0; i < count; i++) {
                float wide = i == count - 1 ? w - x : longest <= each ? each : (float) Math.floor((needs[from + i] + spare) / edge) * edge;
                spots.add(new Spot(line, x, wide));
                x += wide + gap;
            }
        }
        return spots;
    }

    /** The two over the window, that keep their place whatever is chosen in them. */
    private List<Spot> turns(UiPainter painter, float w) {
        float[] needs = new float[2];
        for (int i = 0; i < ScreenCheck.SIZES.size(); i++) needs[0] = Math.max(needs[0], painter.textWidth(sized(i), TEXT * view.unit(), false));
        for (ScreenHost.Moment one : moments) needs[1] = Math.max(needs[1], painter.textWidth(view.tr(one.name()), TEXT * view.unit(), false));
        for (int i = 0; i < 2; i++) needs[i] += (2 * ROW + 6) * view.unit();
        return spots(needs, 2, w);
    }

    private String sized(int at) {
        ScreenCheck.Size of = ScreenCheck.SIZES.get(at);
        return view.tr(of.name()) + "  " + of.width() + " x " + of.height();
    }

    /** Over the window: which one it is, what happens in the match, and what to do with it. */
    private void strip(UiPainter painter, List<Spot> turns, List<Spot> tools, float x, float y, float under) {
        float row = ROW * view.unit(), line = row + GAP * view.unit();
        turn(painter, "Window", sized(size), x + turns.get(0).x, y + turns.get(0).line * line, turns.get(0).width, way -> size = Math.floorMod(size + way, ScreenCheck.SIZES.size()));
        turn(painter, "Moment", view.tr(now().name()), x + turns.get(1).x, y + turns.get(1).line * line, turns.get(1).width, way -> moment = Math.floorMod(moment + way, moments.size()));
        if (tools.isEmpty()) return;
        String[] labels = {"Try it", "Warnings", "Closer", "All of it"};
        Runnable[] actions = {this::tryIt, () -> {
            chosen.clear();
            toTheTop();
        }, () -> wheel(1), () -> zoom = 0};
        for (int i = 0; i < labels.length; i++) {
            Spot spot = tools.get(i);
            view.button(painter, labels[i], i == 1 ? view.tr("Warnings ({0})", warnings.size()) : view.tr(labels[i]), x + spot.x, under + spot.line * line, spot.width, row, false, actions[i]);
        }
    }

    private void turn(UiPainter painter, String label, String shown, float x, float y, float w, java.util.function.IntConsumer change) {
        float row = ROW * view.unit();
        view.button(painter, label + " before", "<", x, y, row, row, false, () -> change.accept(-1));
        view.button(painter, label + " after", ">", x + w - row, y, row, row, false, () -> change.accept(1));
        painter.rect(x + row, y, w - 2 * row, row, 0, GuiColors.POPUP);
        painter.text(fit(painter, shown, w - 2 * row - 6 * view.unit()), x + row, y, w - 2 * row, row, TEXT * view.unit(), GuiColors.WHITE, false, 1, 1);
    }

    /** The elements, each one under what it is inside of, and what can be added. */
    private void elements(UiPainter painter, UiDesign design, float x, float y, float w) {
        float unit = view.unit(), row = ROW * unit, gap = GAP * unit;
        // What this game does not have is only there while the design has it.
        List<ScreenHost.Special> specials = host.specials(screen).stream().filter(one -> host.lacks(one.element()) == null || design.find(one.element()) != 0).toList();
        List<Spot> spots = spots(painter, java.util.stream.Stream.concat(NEW.stream().map(New::label), specials.stream().map(ScreenHost.Special::name)).map(name -> "+ " + view.tr(name)).toList(), 2, w);
        float under = view.height() - (spots.getLast().line + 1) * (row + gap) - row - gap;
        view.heading(painter, view.tr("Elements ({0})", design.ids().size()), x, y, w);
        y += row;
        List<Integer> order = new ArrayList<>(), deep = new ArrayList<>();
        tree(design, 0, 0, order, deep);
        Set<Integer> seen = new HashSet<>(shown.seen());
        int rows = Math.max(1, (int) ((under - y - gap) / row)), first = view.scrolled(order.size(), rows, row);
        for (int i = first; i < Math.min(order.size(), first + rows); i++) {
            int id = order.get(i);
            float inner = Math.min(deep.get(i), 6) * 15 * unit;
            view.line(painter, "Element " + design.name(id), fit(painter, design.name(id), w - inner - 12 * unit), x + inner, y + (i - first) * row, w - inner, row, 0, chosen.contains(id), seen.contains(id) ? GuiColors.WHITE : GuiColors.DETAIL, () -> {
                if (view.shifted()) {
                    if (!chosen.remove(id)) chosen.add(id);
                } else select(id);
            });
            // A line through what this game does not have.
            if (lacks(design, id) != null) painter.rect(x + inner + 6 * unit, y + (i - first + 0.5f) * row, Math.min(w - inner - 12 * unit, painter.textWidth(design.name(id), TEXT * unit, false)), view.edge() / 2, 0, GuiColors.DETAIL);
        }
        view.bar(painter, x + w + PAD * unit - 6 * unit, y, rows * row, first, rows, order.size());
        view.heading(painter, view.tr("Add"), x, under, w);
        y = under + row;
        int at = 0;
        for (New what : NEW) {
            Spot spot = spots.get(at++);
            view.button(painter, "+ " + what.label, x + spot.x, y + spot.line * (row + gap), spot.width, row, false, () -> add(what, null));
        }
        for (ScreenHost.Special what : specials) {
            Spot spot = spots.get(at++);
            view.button(painter, "+ " + what.name(), x + spot.x, y + spot.line * (row + gap), spot.width, row, design.find(what.element()) != 0, () -> add(what));
        }
    }

    private static void tree(UiDesign design, int parent, int depth, List<Integer> order, List<Integer> deep) {
        for (int id : design.ids()) {
            if (design.parent(id) != parent) continue;
            order.add(id);
            deep.add(depth);
            tree(design, id, depth + 1, order, deep);
        }
    }

    /** The game has no screen of its own yet: the normal one is seen, and there are two ways to begin. */
    private void nothing(UiPainter painter, float bar, float side) {
        String normal = host.normal(screen);
        window(UiDesign.read(normal));
        picture(painter, false);
        float unit = view.unit(), row = ROW * unit, gap = GAP * unit, w = Math.min(areaW, 960 * unit), x = areaX + (areaW - w) / 2, y = areaY - row - gap;
        view.button(painter, "Start from the normal one", x, y, (w - gap) / 2, row, false, () -> start(normal));
        view.button(painter, "Start from an empty one", x + (w + gap) / 2, y, (w - gap) / 2, row, false, () -> start(UiDesign.empty(screen).write()));
    }

    private void start(String text) {
        change(() -> file(screen).text = text);
        chosen.clear();
        viewed = checked = -1;
    }

    /** With nothing chosen: what this is, and what the players would suffer. */
    private void about(UiPainter painter, UiDesign design, float x, float y, float w) {
        values(painter, view.tr(screen), x, y, w, view.height());
        if (design == null) {
            if (damaged.containsKey(screen)) note(view.tr("The file of the game cannot be used: {0}. If you start another one, the damaged one stays as a copy when you save.", view.sentence(damaged.get(screen))), GuiColors.RED);
            note(view.tr("The game has no design of its own here, so the players see the normal one. Start from it and change what you like, or from an empty one."), GuiColors.GRAY);
            return;
        }
        if (design.ids().stream().anyMatch(id -> lacks(design, id) != null)) note(view.tr("What has a line through it is not in this game, because of its rules. It stays in the design."), GuiColors.GRAY);
        note(view.tr("Choose an element in the window or in the list on the left to change it. Lienzo UI opens the same file."), GuiColors.GRAY);
        // Over the warnings, that may be more than there is room for.
        button("Back to the normal one", () -> {
            change(() -> file(screen).text = "");
            view.message(view.tr("The game will use the normal one when you save. Undo brings yours back"));
        });
        if (warnings.isEmpty()) note(view.tr("Nothing wrong found in any window"), GuiColors.GREEN);
        else note(view.tr("Perhaps a mistake. Press one to see it:"), GuiColors.YELLOW);
        for (int i = 0; i < warnings.size(); i++) {
            ScreenCheck.Warning warning = warnings.get(i);
            link("Warning " + (i + 1), warning.text(), GuiColors.WHITE, () -> {
                if (warning.element() != 0) {
                    chosen.clear();
                    chosen.add(warning.element());
                    toTheTop();
                }
                size = warning.size();
                moment = warning.moment();
            });
        }
    }

    private void several(UiPainter painter, float x, float y, float w) {
        values(painter, view.tr("{0} selected", chosen.size()), x, y, w, view.height());
        inside(List.copyOf(chosen));
        buttons("Duplicate", this::duplicate, "Delete", this::delete);
    }

    private static String key(String name) {
        return "screen/design/" + name;
    }

    /** Why the players of this game do not see something, or null. */
    private String lacks(UiDesign design, int id) {
        String why = lost.get(id);
        return why != null || special(design.name(id)) == null ? why : host.lacks(design.name(id));
    }

    private void one(UiPainter painter, UiDesign design, int id, float x, float y, float w) {
        ScreenHost.Special special = special(design.name(id));
        String kind = design.kind(id);
        values(painter, special != null ? view.tr(special.name()) : design.name(id), x, y, w, view.height());
        String lacks = lacks(design, id);
        if (lacks != null) note(view.tr("{0} The players do not see this, but it stays in the design.", lacks), GuiColors.YELLOW);
        else if (changed(id)) note(view.tr("The rules of the game give it another picture here. If you choose another one yourself, yours is seen."), GuiColors.GRAY);
        if (special != null) note(view.tr(special.about()), GuiColors.GRAY);
        else {
            value(new EditorView.Property(key("name"), "Name", () -> design.name(id), text -> {
                String name = CutsceneView.cut(text.strip(), 60);
                if (name.isEmpty()) return false;
                put(d -> d.set(id, "name", name));
                return true;
            }, 0));
            if (!UiDesign.KINDS.contains(kind)) note(view.tr("Lienzo UI calls this {0}. The game draws it as a panel.", kind), GuiColors.YELLOW);
        }
        if (!design.yes(id, "visible", true)) {
            note(view.tr("It is hidden, so the players never see it."), GuiColors.YELLOW);
            button("Show it", () -> change(d -> d.set(id, "visible", true)));
        }
        if (special == null) looks(design, id, kind);
        data("visible", "Is seen", id, Boolean.class);
        place(design, id);
        inside(List.of(id));
        buttons("To the front", () -> change(d -> d.step(id, 1)), "To the back", () -> change(d -> d.step(id, -1)));
        if (special == null) buttons("Duplicate", this::duplicate, "Delete", this::delete);
        else button("Delete", this::delete);
    }

    private void looks(UiDesign design, int id, String kind) {
        boolean group = kind.equals("Empty"), text = kind.equals("Text"), bar = kind.equals("Slider"), image = kind.equals("Image"), toggle = kind.equals("Toggle");
        if (group) {
            note(view.tr("Nobody sees a group. It keeps together what is inside of it, and hides it all at once."), GuiColors.GRAY);
            return;
        }
        if (!image) {
            value(new EditorView.Property(key("text"), "Text", () -> named(design.said(id)), written -> say(id, written), 0));
            List<String> some = new ArrayList<>(List.of(NONE + "add"));
            some.addAll(offered(Object.class).stream().filter(path -> !host.data(screen, Boolean.class).contains(path)).toList());
            one("add", "Add a value", some, () -> NONE + "add", path -> {
                if (!path.isEmpty()) say(id, named((design.said(id) + " {" + path + "}").strip()));
            });
        }
        if (image) {
            List<String> files = new ArrayList<>(List.of(NONE + "image"));
            files.addAll(host.pictures());
            String now = end(design.text(id, "image"));
            if (!now.isEmpty() && !files.contains(now)) files.add(now);
            one("image", "Picture", files, () -> now.isEmpty() ? NONE + "image" : now, file -> put(d -> d.set(id, "image", file)));
            if (!now.isEmpty() && !host.pictures().contains(now)) note(view.tr("This picture is not in the folder ui of the game."), GuiColors.RED);
            note(view.tr("Drop a PNG or JPEG on the window to bring it to the game."), GuiColors.GRAY);
        }
        List<String> looks = new ArrayList<>(List.of(NONE + "look"));
        looks.addAll(host.looks(kind));
        String look = design.own(id, "look");
        if (!look.isEmpty() && !looks.contains(look)) looks.add(look);
        if (!image || !look.isEmpty()) one("look", "Looks like", looks, () -> look.isEmpty() ? NONE + "look" : look, now -> put(d -> d.own(id, "look", now)));
        if (bar || toggle) {
            data("bind", bar ? "Shows" : "Is on with", id, bar ? Float.class : Boolean.class);
            if (design.own(id, "bind").isEmpty()) slide("value", bar ? "How full" : "On", () -> design.number(id, "value", 0.5), now -> put(d -> d.set(id, "value", now)));
        }
        if (!text && !bar || !design.own(id, "action").isEmpty()) {
            List<String> actions = new ArrayList<>(List.of(NONE + "action"));
            actions.addAll(host.actions(screen));
            one("action", "When pressed", actions, () -> own(design, id, "action"), now -> put(d -> d.own(id, "action", now)));
        }
        boolean plain = look.isEmpty() && !text && !image;
        if (text || !design.said(id).isEmpty()) color(design, id, "text_color", "Colour of the text", GuiColors.WHITE);
        if (plain) color(design, id, "fill", bar || toggle ? "Colour" : "Colour inside", GuiColors.BLUE);
        if (plain && (bar || toggle)) color(design, id, "fill2", "Empty part", GuiColors.BLACK);
        if (text || plain) slide("opacity", "Opacity", () -> design.number(id, "opacity", 1), now -> put(d -> d.set(id, "opacity", now)));
        if (!image && (text || !design.said(id).isEmpty())) {
            value(EditorView.number(key("size"), "Size of the letters", () -> (float) (design.number(id, "font_size", 32) / 10 / design.pixel()), now -> put(d -> d.set(id, "font_size", Math.clamp(now, 0.5f, 30) * 10 * d.pixel())), 1));
            pick(key("align"), "Text goes", ALIGNED, Math.clamp((int) design.number(id, "align", 1), 0, 2), now -> put(d -> d.set(id, "align", now)));
            yes(key("bold"), "Bold", () -> design.yes(id, "bold", false), now -> put(d -> d.set(id, "bold", now)));
        }
        if (plain && !bar) {
            pixels(design, id, "stroke_w", "Border");
            if (design.number(id, "stroke_w", 0) > 0) color(design, id, "stroke", "Colour of the border", GuiColors.BLACK);
        }
        if (plain && !kind.equals("Ellipse")) pixels(design, id, "radius", "Round corners");
        if (text) data("fade", "Fades with", id, Float.class);
        if (!text) value(new EditorView.Property(key("tip"), "Says to the pointer", () -> named(design.own(id, "tip")), written -> {
            String path = unnamed(written);
            if (path == null) return false;
            put(d -> d.own(id, "tip", path));
            return true;
        }, 0));
    }

    private void place(UiDesign design, int id) {
        double[] now = design.anchors(id);
        int across = ENDS.length, down = ENDS.length;
        for (int i = 0; i < ENDS.length; i++) {
            if (now[0] == ENDS[i][0] && now[2] == ENDS[i][1]) across = i;
            if (now[1] == ENDS[i][0] && now[3] == ENDS[i][1]) down = i;
        }
        boolean own = across == ENDS.length || down == ENDS.length;
        pick(key("held"), "Held to", own ? HELD : java.util.Arrays.copyOf(HELD, HELD.length - 1), own ? HELD.length - 1 : down * 4 + across, to -> {
            if (to >= 16) return;
            fresh.remove(id);
            double[] x = ENDS[to % 4], y = ENDS[to / 4];
            put(d -> d.hold(id, d.parent(id), new double[] {x[0], y[0], x[1], y[1]}, across(), down()));
        });
        for (int axis = 0; axis < 2; axis++) {
            int on = axis;
            value(EditorView.number(key(on == 0 ? "across" : "down"), on == 0 ? "Across" : "Down", () -> (float) (far(design, id, on) / design.pixel()), to -> put(d -> {
                double by = to * d.pixel() - far(d, id, on);
                // From the right and from the bottom, further is the other way.
                if (d.anchors(id)[on] == 1) by = -by;
                double[] box = d.box(id);
                box[on] += by;
                d.put(id, box);
            }), 1));
        }
        for (int axis = 0; axis < 2; axis++) {
            int on = axis;
            value(EditorView.number(key(on == 0 ? "wide" : "high"), on == 0 ? "Width" : "Height", () -> (float) (design.seen(id, across(), down())[on + 2] / design.pixel()), to -> put(d -> {
                double by = Math.max(1, to) * d.pixel() - d.seen(id, across(), down())[on + 2];
                double[] box = d.box(id), anchors = d.anchors(id);
                box[on + 2] += by;
                // It grows away from where it is held.
                if (anchors[on] == anchors[on + 2]) box[on] -= anchors[on] == 1 ? by : anchors[on] == 0 ? 0 : Math.round(by / 2 / d.pixel()) * d.pixel();
                d.put(id, box);
            }), 1));
        }
    }

    /** How far it is from where it is held, along one axis: its closest side, or its middle from a middle. */
    private static double far(UiDesign design, int id, int axis) {
        double[] anchors = design.anchors(id), offsets = design.offsets(id);
        boolean point = anchors[axis] == anchors[axis + 2];
        return !point || anchors[axis] == 0 ? offsets[axis] : anchors[axis] == 1 ? -offsets[axis + 2] : (offsets[axis] + offsets[axis + 2]) / 2;
    }

    /** What these are inside of: the screen, or a group or a panel. */
    private void inside(List<Integer> ids) {
        List<String> all = new ArrayList<>(List.of(INSIDE + 0));
        for (int id : design.ids()) if (List.of("Empty", "Panel").contains(design.kind(id)) && special(design.name(id)) == null && ids.stream().noneMatch(one -> design.family(one).contains(id))) all.add(INSIDE + id);
        one("inside", "Inside of", all, () -> INSIDE + design.parent(ids.getFirst()), to -> {
            int parent = to.isEmpty() ? 0 : Integer.parseInt(to.substring(INSIDE.length()));
            put(d -> {
                for (int id : d.roots(ids)) if (d.parent(id) != parent) d.hold(id, parent, d.anchors(id), across(), down());
            });
        });
    }

    // ---- Values ----

    /** One of these and nothing else. {@code set} gets an empty text for the first one, which is nothing. */
    private void one(String key, String label, List<String> choices, Supplier<String> get, Consumer<String> set) {
        value(new EditorView.Property(key(key), label, get, text -> {
            if (!text.isEmpty() && !choices.contains(text)) return false;
            set.accept(text.startsWith(NONE) ? "" : text);
            return true;
        }, 0, choices));
    }

    private static String own(UiDesign design, int id, String key) {
        String now = design.own(id, key);
        return now.isEmpty() ? NONE + key : now;
    }

    /** The data that this game has. */
    private List<String> offered(Class<?> type) {
        return host.data(screen, type).stream().filter(path -> host.lacks(path) == null).toList();
    }

    /** Whether the players see another picture than the one of the design. */
    private boolean changed(int id) {
        for (UiDocument.Element e : shown.document().elements) if (e.id == id) return !e.look.equals(design.own(id, "look"));
        return false;
    }

    private void data(String key, String label, int id, Class<?> type) {
        List<String> all = new ArrayList<>(List.of(NONE + key));
        all.addAll(offered(type));
        String now = own(design, id, key);
        if (!all.contains(now) && host.data(screen, type).contains(now)) all.add(now);
        one(key, label, all, () -> now, to -> put(d -> d.own(id, key, to)));
        if (!all.contains(now)) note(view.tr("The game does not know this: {0}", now), GuiColors.RED);
    }

    private void color(UiDesign design, int id, String key, String label, int fallback) {
        int now = design.color(id, key, fallback);
        List<String> all = new ArrayList<>(COLORS.values().stream().map(ScreenView::color).toList());
        if (!all.contains(color(now))) all.add(color(now));
        one(key, label, all, () -> color(now), to -> {
            if (!to.isEmpty()) put(d -> d.paint(id, key, (int) Long.parseLong(to.substring(EditorView.COLOR.length()), 16)));
        });
    }

    private static String color(int argb) {
        return EditorView.COLOR + String.format(Locale.ROOT, "%08X", argb);
    }

    private void slide(String key, String label, Supplier<Double> get, Consumer<Double> set) {
        EditorView.Property number = EditorView.number(key(key), label, () -> get.get().floatValue(), now -> set.accept((double) Math.clamp(now, 0, 1)), 0.05f);
        value(new EditorView.Property(number.key(), label, number.get(), number.set(), 0.05f, List.of(), false, null, SHARE));
    }

    private void pixels(UiDesign design, int id, String key, String label) {
        value(EditorView.number(key(key), label, () -> (float) (design.number(id, key, 0) / design.pixel()), now -> put(d -> d.set(id, key, Math.clamp(now, 0, 200) * d.pixel())), 1));
    }

    private boolean say(int id, String written) {
        String text = unnamed(written);
        if (text == null) return false;
        put(d -> d.say(id, text));
        return true;
    }

    /** A text with the names of the data as people read them. */
    private String named(String text) {
        return DATA.matcher(text).replaceAll(match -> {
            String name = host.data(screen, Object.class).contains(match.group(1)) ? host.name(match.group(1)) : null;
            return Matcher.quoteReplacement(name == null ? match.group() : "{" + name + "}");
        });
    }

    /** The same text as the file has it, or null when it names something that there is not. */
    private String unnamed(String text) {
        boolean[] good = {true};
        String all = DATA.matcher(text).replaceAll(match -> {
            String wanted = match.group(1).strip();
            for (String path : host.data(screen, Object.class)) if (path.equals(wanted) || wanted.equalsIgnoreCase(host.name(path))) return Matcher.quoteReplacement("{" + path + "}");
            good[0] = false;
            return "";
        });
        return good[0] ? all : null;
    }

    private String called(int id) {
        return design != null && design.has(id) ? design.name(id) : "";
    }

    @Override
    String name(String choice) {
        if (choice.startsWith(NONE)) return view.tr(NOTHING.get(choice.substring(NONE.length())));
        if (choice.startsWith(INSIDE)) return choice.equals(INSIDE + 0) ? view.tr("The screen") : called(Integer.parseInt(choice.substring(INSIDE.length())));
        if (choice.startsWith(EditorView.COLOR)) {
            for (var each : COLORS.entrySet()) if (color(each.getValue()).equals(choice)) return view.tr(each.getKey());
            return view.tr("A colour of its own");
        }
        String name = host.name(choice);
        return name == null ? choice : name;
    }

    @Override
    String picture(String choice) {
        return choice.startsWith(EditorView.COLOR) ? choice : host.pictures().contains(choice) ? host.image(choice) : host.sign(choice);
    }
}
