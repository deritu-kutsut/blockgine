package dev.deritu.blockgine.ui;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.stream.JsonWriter;
import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A Lienzo UI design (.editorgui.json) that is being changed. It keeps the file as it was written, with all that this engine does not know, and
 * only touches the values that change, so Lienzo UI and the editor of the engine can work on the same one. The place of an element is written
 * twice in it, as a box of the canvas and by its anchors, and here both always agree. Boxes are x, y, width and height in units of the design.
 */
public final class UiDesign {
    /** What {@code targets} has for this engine. */
    public static final String OWN = "blockgine";
    private static final String BEFORE = "my" + "engine";

    /** What the engine wrote in the designs before it was public had another name. */
    static JsonObject renamed(JsonObject root) {
        rename(root);
        if (root.get("elements") instanceof com.google.gson.JsonArray all) for (var one : all) if (one instanceof JsonObject element) rename(element);
        return root;
    }

    private static void rename(JsonObject in) {
        if (in.get("targets") instanceof JsonObject targets && targets.has(BEFORE) && !targets.has(OWN)) targets.add(OWN, targets.remove(BEFORE));
    }
    /** The kinds that {@link UiView} draws, as Lienzo UI calls them. */
    public static final List<String> KINDS = List.of("Text", "Button", "Slider", "Image", "Panel", "Ellipse", "Toggle", "Empty");
    private static final Gson GSON = new GsonBuilder().serializeNulls().disableHtmlEscaping().create();
    private static final Pattern INDENT = Pattern.compile("^\\s*\\{(\\r?\\n)([ \\t]+)\"");

    private final JsonObject root;
    private final String indent, line, end;

    private UiDesign(JsonObject root, String indent, String line, String end) {
        this.root = root;
        this.indent = indent;
        this.line = line;
        this.end = end;
    }

    /** Throws {@link IllegalArgumentException} for what is no design, or is damaged. */
    public static UiDesign read(String json) {
        try {
            JsonObject root = renamed(JsonParser.parseString(json).getAsJsonObject());
            // Whoever draws it is the one that says whether it can be.
            LienzoImporter.convert(root);
            if (!root.has("elements")) root.add("elements", new JsonArray());
            Matcher first = INDENT.matcher(json);
            boolean found = first.find();
            String stripped = json.stripTrailing();
            return new UiDesign(root, found ? first.group(2) : "", found ? first.group(1) : "\n", json.substring(stripped.length()));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("The design cannot be read", e);
        }
    }

    /** One without elements, of the size of those of the engine: three units are a pixel of Minecraft. */
    public static UiDesign empty(String title) {
        JsonObject root = new JsonObject();
        root.addProperty("title", title);
        root.addProperty("width", 1284);
        root.addProperty("height", 720);
        root.addProperty("canvas_match", 0.5);
        root.add("background", color(0));
        root.add("elements", new JsonArray());
        JsonObject own = new JsonObject(), targets = new JsonObject();
        own.addProperty("pixel", 3);
        targets.add(OWN, own);
        root.add("targets", targets);
        return new UiDesign(root, " ", "\n", "\n");
    }

    public String write() {
        StringWriter out = new StringWriter();
        JsonWriter writer = new JsonWriter(out);
        if (!indent.isEmpty()) writer.setIndent(indent);
        GSON.toJson(root, writer);
        try {
            writer.flush();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return (line.equals("\n") ? out.toString() : out.toString().replace("\n", line)) + end;
    }

    /** What the engine makes of it now. */
    public LienzoImporter.Result convert() {
        return LienzoImporter.convert(root);
    }

    // ---- What there is ----

    private JsonArray elements() {
        return root.getAsJsonArray("elements");
    }

    /** From the back to the front. */
    public List<Integer> ids() {
        List<Integer> ids = new ArrayList<>();
        for (JsonElement each : elements()) ids.add(id(each.getAsJsonObject()));
        return ids;
    }

    private static int id(JsonObject element) {
        return (int) number(element, "id", 0);
    }

    private int index(int id) {
        for (int i = 0; i < elements().size(); i++) if (id(elements().get(i).getAsJsonObject()) == id) return i;
        return -1;
    }

    public boolean has(int id) {
        return index(id) >= 0;
    }

    private JsonObject element(int id) {
        int index = index(id);
        if (index < 0) throw new IllegalArgumentException("No element " + id);
        return elements().get(index).getAsJsonObject();
    }

    /** 0 for one that is on the screen itself. */
    public int parent(int id) {
        return parent(element(id));
    }

    private static int parent(JsonObject element) {
        return element.has("parent") && !element.get("parent").isJsonNull() ? element.get("parent").getAsInt() : 0;
    }

    /** The first one with this name, or 0. */
    public int find(String name) {
        for (JsonElement each : elements()) if (text(each.getAsJsonObject(), "name", "").equals(name)) return id(each.getAsJsonObject());
        return 0;
    }

    /** It, and then all that hangs from it, from the back to the front. */
    public List<Integer> family(int id) {
        Set<Integer> found = new LinkedHashSet<>(List.of(id));
        // Parents always come first.
        for (JsonElement each : elements()) if (found.contains(parent(each.getAsJsonObject()))) found.add(id(each.getAsJsonObject()));
        return List.copyOf(found);
    }

    /** Those of these that do not hang from another of them. */
    public List<Integer> roots(Collection<Integer> ids) {
        List<Integer> roots = new ArrayList<>();
        for (int id : ids()) {
            if (!ids.contains(id)) continue;
            int up = parent(id);
            while (up != 0 && !ids.contains(up)) up = parent(up);
            if (up == 0) roots.add(id);
        }
        return roots;
    }

    /** As Lienzo UI calls it. */
    public String kind(int id) {
        return text(element(id), "kind", "Panel");
    }

    public String name(int id) {
        return text(element(id), "name", "");
    }

    public String text(int id, String key) {
        return text(element(id), key, "");
    }

    public double number(int id, String key, double fallback) {
        return number(element(id), key, fallback);
    }

    public boolean yes(int id, String key, boolean fallback) {
        JsonElement value = element(id).get(key);
        return value instanceof JsonPrimitive one ? one.getAsBoolean() : fallback;
    }

    /** 0xAARRGGBB. */
    public int color(int id, String key, int fallback) {
        if (!(element(id).get(key) instanceof JsonArray c) || c.size() < 4) return fallback;
        return c.get(3).getAsInt() << 24 | c.get(0).getAsInt() << 16 | c.get(1).getAsInt() << 8 | c.get(2).getAsInt();
    }

    /** One of the values that are only for this engine, or an empty text. */
    public String own(int id, String key) {
        return element(id).get("targets") instanceof JsonObject targets && targets.get(OWN) instanceof JsonObject own ? text(own, key, "") : "";
    }

    /** What the players read in it. */
    public String said(int id) {
        String own = own(id, "text");
        return own.isEmpty() ? text(id, "text") : own;
    }

    /** How many units one pixel of Minecraft takes. In a design that does not say it, as docs/SCREENS.md does: three in 1920 of width. */
    public double pixel() {
        return sharp() ? number(root.getAsJsonObject("targets").getAsJsonObject(OWN), "pixel", 0) : width() / 640;
    }

    /** Whether it is made of whole pixels of Minecraft. */
    private boolean sharp() {
        return root.get("targets") instanceof JsonObject targets && targets.get(OWN) instanceof JsonObject mine && number(mine, "pixel", 0) > 0;
    }

    public double width() {
        return number(root, "width", 1920);
    }

    public double height() {
        return number(root, "height", 1080);
    }

    // ---- Places ----

    /** The left, the top, the right and the bottom of the anchors, from 0 to 1 with Y down. */
    public double[] anchors(int id) {
        JsonObject element = element(id);
        double[] min = pair(element, "anchor_min"), max = pair(element, "anchor_max");
        return new double[] {min[0], 1 - max[1], max[0], 1 - min[1]};
    }

    private static double[] pair(JsonObject element, String key) {
        return element.get(key) instanceof JsonArray pair ? new double[] {pair.get(0).getAsDouble(), pair.get(1).getAsDouble()} : new double[] {0.5, 0.5};
    }

    /** Where the canvas has it. For the parent 0 it is the whole canvas. */
    public double[] box(int id) {
        if (id == 0) return new double[] {0, 0, width(), height()};
        JsonObject e = element(id);
        return new double[] {number(e, "x", 0), number(e, "y", 0), number(e, "w", 300), number(e, "h", 200)};
    }

    /** From its anchors to its edges: left, top, right and bottom. */
    public double[] offsets(int id) {
        double[] a = anchors(id), b = box(id), p = box(parent(id));
        return new double[] {b[0] - p[0] - p[2] * a[0], b[1] - p[1] - p[3] * a[1], b[0] + b[2] - p[0] - p[2] * a[2], b[1] + b[3] - p[1] - p[3] * a[3]};
    }

    private static double[] placed(double[] parent, double[] anchors, double[] offsets) {
        double x = parent[0] + parent[2] * anchors[0] + offsets[0], y = parent[1] + parent[3] * anchors[1] + offsets[1];
        return new double[] {x, y, parent[0] + parent[2] * anchors[2] + offsets[2] - x, parent[1] + parent[3] * anchors[3] + offsets[3] - y};
    }

    /** Where it is on a screen of this many units. */
    public double[] seen(int id, double width, double height) {
        return id == 0 ? new double[] {0, 0, width, height} : placed(seen(parent(id), width, height), anchors(id), offsets(id));
    }

    /** Puts it in another place of the canvas, or gives it another size. What is inside goes with it by its own anchors. */
    public void put(int id, double[] box) {
        List<Integer> inside = family(id);
        Map<Integer, double[]> offsets = new HashMap<>();
        for (int each : inside) offsets.put(each, offsets(each));
        JsonObject element = element(id);
        String[] keys = {"x", "y", "w", "h"};
        for (int i = 0; i < 4; i++) set(element, keys[i], i < 2 ? box[i] : Math.max(0, box[i]));
        for (int each : inside) {
            if (each == id) continue;
            double[] now = placed(box(parent(each)), anchors(each), offsets.get(each));
            for (int i = 0; i < 4; i++) set(element(each), keys[i], now[i]);
        }
    }

    public void move(Collection<Integer> ids, double dx, double dy) {
        for (int id : roots(ids)) {
            double[] box = box(id);
            put(id, new double[] {box[0] + dx, box[1] + dy, box[2], box[3]});
        }
    }

    /**
     * Holds it to other anchors, or puts it inside of another one, and on a screen of this many units it stays where it is seen. {@code anchors} are
     * as {@link #anchors} gives them. Nothing goes inside of itself.
     */
    public void hold(int id, int parent, double[] anchors, double width, double height) {
        if (parent != 0 && family(id).contains(parent)) return;
        double[] seen = seen(id, width, height), above = seen(parent, width, height);
        double[] offsets = {seen[0] - above[0] - above[2] * anchors[0], seen[1] - above[1] - above[3] * anchors[1],
                seen[0] + seen[2] - above[0] - above[2] * anchors[2], seen[1] + seen[3] - above[1] - above[3] * anchors[3]};
        for (int i = 0; i < 2 && sharp(); i++) {
            // By whole pixels from there, or it would be blurred. Its size only changes with the window.
            offsets[i] = Math.round(offsets[i] / pixel()) * pixel();
            offsets[i + 2] = anchors[i] == anchors[i + 2] ? offsets[i] + seen[i + 2] : Math.round(offsets[i + 2] / pixel()) * pixel();
        }
        double[] box = placed(box(parent), anchors, offsets);
        // First the size, with the anchors that it had, so that what is inside goes along.
        put(id, box);
        JsonObject element = element(id);
        if (parent != parent(element)) {
            if (parent == 0) element.add("parent", JsonNull.INSTANCE);
            else element.addProperty("parent", parent);
            List<Integer> others = new ArrayList<>(family(parent == 0 ? id : parent));
            others.removeAll(family(id));
            // On top of what is there already, and always after its parent.
            if (parent != 0) after(id, others.getLast());
        }
        pair(element, "anchor_min", anchors[0], 1 - anchors[3]);
        pair(element, "anchor_max", anchors[2], 1 - anchors[1]);
    }

    private static void pair(JsonObject element, String key, double x, double y) {
        double[] now = pair(element, key);
        if (element.has(key) && now[0] == x && now[1] == y) return;
        boolean point = element.get(key) instanceof JsonArray old && old.toString().contains(".") && old.get(0).toString().contains(".");
        JsonArray pair = new JsonArray();
        pair.add(literal(x, point));
        pair.add(literal(y, point));
        element.add(key, pair);
    }

    // ---- Order ----

    /** Takes it with all that it has inside to just after or before that place. */
    private void after(int id, int other) {
        List<Integer> family = family(id);
        List<JsonElement> taken = new ArrayList<>();
        for (int each : family) taken.add(elements().remove(index(each)));
        insert(index(other) + 1, taken);
    }

    private void insert(int at, List<JsonElement> what) {
        List<JsonElement> all = new ArrayList<>(elements().asList());
        all.addAll(at, what);
        JsonArray now = new JsonArray();
        all.forEach(now::add);
        root.add("elements", now);
    }

    /** One step to the front with 1, or to the back with -1, among those that are inside of the same one. Returns false at the end. */
    public boolean step(int id, int way) {
        List<Integer> sisters = ids().stream().filter(each -> parent(each) == parent(id)).toList();
        int next = sisters.indexOf(id) + way;
        if (next < 0 || next >= sisters.size()) return false;
        int other = sisters.get(next);
        if (way > 0) after(id, family(other).getLast());
        else after(other, family(id).getLast());
        return true;
    }

    // ---- More and fewer ----

    private int fresh() {
        int most = 0;
        for (int id : ids()) most = Math.max(most, id);
        // Lienzo UI counts in the file.
        int next = Math.max(most + 1, (int) number(root, "next_id", 0));
        if (root.has("next_id")) set(root, "next_id", next + 1);
        return next;
    }

    /** A name that no other element has: the same, or with a number. */
    public String free(String name) {
        if (find(name) == 0) return name;
        String start = name.replaceFirst(" \\d+$", "");
        int number = 2;
        while (find(start + " " + number) != 0) number++;
        return start + " " + number;
    }

    /** A new one in front of all, held to the middle of the screen. {@code box} is of the canvas. */
    public int add(String kind, String name, double[] box) {
        JsonObject element = new JsonObject();
        int id = fresh();
        element.addProperty("id", id);
        element.addProperty("name", free(name));
        element.addProperty("kind", kind);
        String[] keys = {"x", "y", "w", "h"};
        for (int i = 0; i < 4; i++) element.add(keys[i], literal(box[i], false));
        element.add("parent", JsonNull.INSTANCE);
        for (String key : List.of("anchor_min", "anchor_max", "pivot")) {
            JsonArray middle = new JsonArray();
            middle.add(0.5);
            middle.add(0.5);
            element.add(key, middle);
        }
        elements().add(element);
        return id;
    }

    /** Copies of these with all that they have inside, each one over the one that it is of. */
    public List<Integer> duplicate(Collection<Integer> ids, double dx, double dy) {
        List<Integer> made = new ArrayList<>();
        for (int id : roots(ids)) {
            Map<Integer, Integer> now = new LinkedHashMap<>();
            List<JsonElement> copies = new ArrayList<>();
            for (int each : family(id)) {
                JsonObject copy = element(each).deepCopy();
                now.put(each, fresh());
                copy.addProperty("id", now.get(each));
                if (each != id) copy.addProperty("parent", now.get(parent(copy)));
                else copy.addProperty("name", free(name(id)));
                copies.add(copy);
            }
            insert(index(family(id).getLast()) + 1, copies);
            made.add(now.get(id));
        }
        move(made, dx, dy);
        return made;
    }

    /** With all that they have inside. */
    public void delete(Collection<Integer> ids) {
        for (int id : List.copyOf(ids)) if (has(id)) for (int each : family(id)) elements().remove(index(each));
    }

    // ---- Values ----

    /** A null takes the value away. */
    public void set(int id, String key, Object value) {
        JsonObject element = element(id);
        switch (value) {
            case null -> element.remove(key);
            case String text -> element.addProperty(key, text);
            case Boolean yes -> element.addProperty(key, yes);
            case Number number -> set(element, key, number.doubleValue());
            default -> throw new IllegalArgumentException(key);
        }
    }

    /** Changes one of its colours, which are 0xAARRGGBB. */
    public void paint(int id, String key, int argb) {
        element(id).add(key, color(argb));
    }

    private static JsonArray color(int argb) {
        JsonArray color = new JsonArray();
        for (int shift : new int[] {16, 8, 0, 24}) color.add(argb >> shift & 255);
        return color;
    }

    /** One of the values that are only for this engine. An empty one is not written, and the ones of other programs stay. */
    public void own(int id, String key, String value) {
        own(element(id), key, value);
    }

    private static void own(JsonObject element, String key, String value) {
        JsonObject targets = element.get("targets") instanceof JsonObject all ? all : new JsonObject(), own = targets.get(OWN) instanceof JsonObject mine ? mine : new JsonObject();
        if (value.isEmpty()) own.remove(key);
        else own.addProperty(key, value);
        if (own.isEmpty()) targets.remove(OWN);
        else targets.add(OWN, own);
        if (!targets.isEmpty()) element.add("targets", targets);
        else if (element.has("targets")) element.remove("targets");
    }

    /**
     * What the players read. Lienzo UI shows its own text, which is the same one unless its author wrote an example there for a text that this engine
     * fills: then the example stays.
     */
    public void say(int id, String text) {
        String own = own(id, "text"), shown = text(id, "text");
        boolean example = !own.isEmpty() && !own.equals(shown);
        if (!example) set(id, "text", text);
        if (example || !own.isEmpty() || text.contains("{")) own(id, "text", text);
        // Without a text of its own the example would be read.
        if (example && text.isEmpty()) set(id, "text", "");
    }

    private static String text(JsonObject object, String key, String fallback) {
        return object.get(key) instanceof JsonPrimitive value ? value.getAsString() : fallback;
    }

    private static double number(JsonObject object, String key, double fallback) {
        return object.get(key) instanceof JsonPrimitive value ? value.getAsDouble() : fallback;
    }

    /** What is already so keeps the way in which it was written. */
    private static void set(JsonObject object, String key, double value) {
        if (object.has(key) && Math.abs(number(object, key, Double.NaN) - value) < 1e-5) return;
        object.add(key, literal(value, object.has(key) && object.get(key).toString().contains(".")));
    }

    /** {@code point}: also whole numbers are written with one, as Lienzo UI does. */
    private static JsonPrimitive literal(double value, boolean point) {
        String text = String.format(Locale.ROOT, "%.4f", value).replaceAll("0+$", "").replaceAll("\\.$", "");
        if (text.equals("-0")) text = "0";
        return new JsonPrimitive(new BigDecimal(point && !text.contains(".") ? text + ".0" : text));
    }
}
