package dev.deritu.blockgine.ui;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** An interface ready to run, stored as {@code .myui.json}. Lienzo UI designs become one through {@link LienzoImporter}. */
public final class UiDocument {
    public static final int FORMAT = 1;

    public enum Kind { GROUP, PANEL, ELLIPSE, TEXT, BUTTON, BAR, IMAGE, TOGGLE }

    /** Offsets are measured from the anchors to the edges of the box, in design pixels with Y down. Colours are 0xAARRGGBB. */
    public static final class Element {
        public int id;
        public int parent;
        public String name = "";
        public Kind kind = Kind.PANEL;
        public float anchorLeft, anchorTop, anchorRight, anchorBottom;
        public float left, top, right, bottom;
        public int fill, track, stroke, textColor = GuiColors.WHITE;
        public float strokeWidth, radius, fontSize = 32, value;
        public boolean bold, visible = true;
        /** 0 start, 1 centre, 2 end. */
        public int align = 1, valign = 1;
        public String text = "", image = "";
        /** What it looks like in Minecraft, instead of its colours: {@code gui:widget/button}, {@code item:gold_nugget} or one of {@link Looks}. */
        public String look = "";
        /** Data paths. {@code text} may also hold paths in braces: "HP {player.health}". */
        public String bindValue = "", bindVisible = "";
        /** Name sent to the game when the player clicks. */
        public String action = "";
        /** How many icons a bar made of them has, such as the hearts. With 0, ten. It is no part of a design: whoever draws it says it. */
        public transient int icons;
        /** What is said next to the pointer when it is on the element. */
        public String tip = "";
        /** Data from 0 to 1 that says how much of a text is seen. */
        public String bindFade = "";
    }

    public int format = FORMAT;
    public String title = "";
    public float width = 1920, height = 1080;
    /** 0 scales with the width of the screen and 1 with its height. */
    public float match = 0.5f;
    /**
     * How many units of the design are one pixel of the interface of Minecraft, or 0. With it, the design grows by whole numbers with the
     * size that the player chose for that interface, and has to fit in {@link GuiSprites#LEAST_WIDTH} x {@link GuiSprites#LEAST_HEIGHT} of them.
     */
    public float pixel;
    public int background;
    /** Parents come before their children, and later elements draw on top. */
    public List<Element> elements = new ArrayList<>();

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public String write() {
        return GSON.toJson(this);
    }

    public static UiDocument read(String json) {
        UiDocument document;
        try {
            document = GSON.fromJson(json, UiDocument.class);
        } catch (JsonParseException e) {
            throw new IllegalArgumentException("Invalid interface file: " + e.getMessage(), e);
        }
        if (document == null || document.format != FORMAT) throw new IllegalArgumentException("Unsupported interface format");
        if (!(document.width > 0 && document.height > 0) || document.elements == null) throw new IllegalArgumentException("Invalid interface size");
        Set<Integer> seen = new HashSet<>();
        for (Element element : document.elements) {
            if (element.id <= 0 || !seen.add(element.id)) throw new IllegalArgumentException("Repeated or invalid element id " + element.id);
            if (element.parent != 0 && !seen.contains(element.parent)) throw new IllegalArgumentException("Element " + element.id + " comes before its parent");
            if (element.kind == null) throw new IllegalArgumentException("Element " + element.id + " has an unknown kind");
        }
        return document;
    }

    public Element find(String name) {
        for (Element element : elements) if (element.name.equals(name)) return element;
        return null;
    }

    /** The data that it reads and the type that each one must have. */
    public Map<String, Class<?>> paths() {
        Map<String, Class<?>> expected = new TreeMap<>();
        for (Element element : elements) {
            if (!element.bindValue.isEmpty()) expected.put(element.bindValue, element.kind == Kind.TOGGLE ? Boolean.class : Float.class);
            if (!element.bindVisible.isEmpty()) expected.put(element.bindVisible, Boolean.class);
            if (!element.bindFade.isEmpty()) expected.put(element.bindFade, Float.class);
            for (String path : Bindings.paths(element.text + element.tip)) expected.putIfAbsent(path, Object.class);
        }
        return expected;
    }

    /** Every problem that would make a binding fail at run time. */
    public List<String> validate(Bindings bindings) {
        List<String> problems = new ArrayList<>();
        paths().forEach((path, type) -> {
            Class<?> found = bindings.type(path);
            if (found == null) problems.add("Unknown data path " + path);
            else if (!type.isAssignableFrom(found)) problems.add(path + " is " + found.getSimpleName() + ", expected " + type.getSimpleName());
        });
        return problems;
    }
}
