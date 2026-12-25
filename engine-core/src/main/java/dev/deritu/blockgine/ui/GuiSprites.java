package dev.deritu.blockgine.ui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.deritu.blockgine.minecraft.MinecraftFiles;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * The shapes of the pictures of the interface of Minecraft, with the resource packs of the player, and where each one goes in a box.
 * {@code gui:widget/button} is a sprite, a file of {@code textures/gui/sprites}, and {@code gui:menu_background} one of
 * {@code textures/gui}, but {@code gui:map/map_background} is of {@code textures/map} and {@code gui:mob_effect/speed} of {@code textures/mob_effect}. Everything grows by whole numbers, so that its pixels stay sharp and square.
 */
public final class GuiSprites {
    /** What the names begin with. */
    public static final String GUI = "gui:";
    /** The window of a chest without its slots, with any size. */
    public static final String WINDOW = GUI + "container/window";
    /** Where the edges of {@link #WINDOW} come from, in the folder {@code textures/gui}. */
    public static final String CHEST = "container/generic_54";
    /** The names that begin so are of the folder {@code textures/map}: the paper of a map and its marks. */
    private static final String MAP = "map/";
    /** The same for the pictures of the effects. */
    private static final String EFFECT = "mob_effect/";
    private static final int CHEST_WIDTH = 176, CHEST_HEIGHT = 222, EDGE = 4;
    private static final Pattern NAME = Pattern.compile("[a-z0-9_]+(/[a-z0-9_]+)*");

    /** FIXED keeps its shape, SLICED has edges of one size around a middle that grows, and TILED repeats. */
    public enum Kind { FIXED, SLICED, TILED, WINDOW }

    /** The size is the one of its picture, in pixels of Minecraft. {@code sprite} is false for a file that Minecraft keeps apart from its sprites. */
    public record Shape(Kind kind, boolean sprite, int width, int height, int left, int top, int right, int bottom) {}

    /** The place on the screen, and how many of its pixels each one of Minecraft takes. Only what is too small for its picture has a scale under 1. */
    public record Fit(int x, int y, int width, int height, float scale) {}

    /** A part of the picture of a chest and where it goes, in pixels of Minecraft. */
    public record Piece(int u, int v, int fromWidth, int fromHeight, int x, int y, int width, int height) {}

    private final MinecraftFiles files;
    /** Nothing is remembered for a name without a picture, or the files would be read again in each frame. */
    private final Map<String, Optional<Shape>> shapes = new ConcurrentHashMap<>();

    public GuiSprites(MinecraftFiles files) {
        this.files = files;
    }

    /** Whether this may be the name of a picture. It may come from the design of anybody. */
    public static boolean valid(String name) {
        return name.length() <= 100 && name.startsWith(GUI) && NAME.matcher(name).region(GUI.length(), name.length()).matches();
    }

    /** Null when this Minecraft has no such picture. */
    public Shape shape(String name) {
        Optional<Shape> known = shapes.get(name);
        if (known == null) shapes.put(name, known = Optional.ofNullable(valid(name) ? read(name.substring(GUI.length())) : null));
        return known.orElse(null);
    }

    /** The smallest screen that the interface of Minecraft is made for, in its pixels. */
    public static final int LEAST_WIDTH = 320, LEAST_HEIGHT = 240;

    private Shape read(String path) {
        if (WINDOW.endsWith(":" + path)) return files.read("textures/gui/" + CHEST + ".png") == null ? null : new Shape(Kind.WINDOW, false, CHEST_WIDTH, CHEST_HEIGHT, EDGE, EDGE, EDGE, EDGE);
        String file = "textures/gui/sprites/" + path + ".png";
        byte[] png = files.read(file);
        boolean sprite = png != null;
        if (!sprite) png = files.read(file(path));
        if (png == null || png.length < 24) return null;
        int width = ByteBuffer.wrap(png).getInt(16), height = ByteBuffer.wrap(png).getInt(20);
        if (width < 1 || height < 1) return null;
        byte[] meta = sprite ? files.read(file + ".mcmeta") : null;
        try {
            if (meta != null && JsonParser.parseString(new String(meta, StandardCharsets.UTF_8)).getAsJsonObject().get("gui") instanceof JsonObject gui && gui.get("scaling") instanceof JsonObject scaling) {
                // A picture of a resource pack may have more pixels, but these are the ones that it stands for.
                if (scaling.has("width")) width = scaling.get("width").getAsInt();
                if (scaling.has("height")) height = scaling.get("height").getAsInt();
                String type = scaling.has("type") ? scaling.get("type").getAsString() : "stretch";
                if (type.endsWith("tile")) return new Shape(Kind.TILED, true, width, height, 0, 0, 0, 0);
                if (type.endsWith("nine_slice")) {
                    JsonElement border = scaling.get("border");
                    return new Shape(Kind.SLICED, true, width, height, side(border, "left"), side(border, "top"), side(border, "right"), side(border, "bottom"));
                }
            }
        } catch (RuntimeException e) {
            // Minecraft does not read it either, and shows the picture as it is.
        }
        // The backgrounds of the menus are drawn at twice their size.
        if (!sprite && path.endsWith("_background") && width == 16) return new Shape(Kind.TILED, false, 32, 32, 0, 0, 0, 0);
        return new Shape(sprite || apart(path) || path.startsWith("title/background/") ? Kind.FIXED : Kind.TILED, sprite, width, height, 0, 0, 0, 0);
    }

    private static boolean apart(String path) {
        return path.startsWith(MAP) || path.startsWith(EFFECT);
    }

    /** The file of what is not a sprite. */
    public static String file(String path) {
        return "textures/" + (apart(path) ? "" : "gui/") + path + ".png";
    }

    private static int side(JsonElement border, String name) {
        return border.isJsonObject() ? border.getAsJsonObject().get(name).getAsInt() : border.getAsInt();
    }

    /** How many pixels of a screen of this size each one of Minecraft takes: 2 in 1280 x 720, 3 in 1920 x 1080 and 6 in 4K. */
    public static int unit(float width, float height) {
        return Math.max(1, Math.round(Math.min(width / 640, height / 360)));
    }

    /** The size of the interface of Minecraft itself on this screen. {@code chosen} is the one of its options, or 0 for the largest that fits. */
    public static float unit(float width, float height, int chosen) {
        return unit(width, height, chosen, LEAST_WIDTH, LEAST_HEIGHT);
    }

    /**
     * The same for something that needs at least this many pixels of Minecraft: the chosen size if it fits, and otherwise the largest that does.
     * Under 1, on a tiny screen, nothing can be sharp.
     */
    public static float unit(float width, float height, int chosen, float leastWidth, float leastHeight) {
        float most = Math.min(width / leastWidth, height / leastHeight);
        if (most < 1) return most;
        int whole = (int) most;
        return chosen > 0 ? Math.min(chosen, whole) : whole;
    }

    /** Where a picture goes in a box. {@code unit} is the one of the screen. */
    public static Fit fit(Shape shape, float x, float y, float width, float height, int unit) {
        if (shape.kind == Kind.FIXED) {
            float scale = Math.min(width / shape.width, height / shape.height);
            // A box a little under a whole number is one that was rounded.
            if (scale >= 0.99f) scale = (float) Math.floor(scale + 0.01f);
            int w = Math.round(shape.width * scale), h = Math.round(shape.height * scale);
            return new Fit(Math.round(x + (width - w) / 2), Math.round(y + (height - h) / 2), w, h, scale);
        }
        int left = Math.round(x), top = Math.round(y), w = Math.round(x + width) - left, h = Math.round(y + height) - top, scale = unit;
        // In a small box the edges are thinner, or there would be nothing else.
        if (shape.kind != Kind.TILED) scale = Math.clamp(Math.min(w / Math.max(shape.left + shape.right + 4, Math.min(10, shape.width)), h / Math.max(shape.top + shape.bottom + 4, Math.min(10, shape.height))), 1, unit);
        return new Fit(left, top, w / scale * scale, h / scale * scale, scale);
    }

    /** The window of a chest with this size: its corners, its edges and its middle, which are all of one colour along them. */
    public static List<Piece> window(int width, int height) {
        int farU = CHEST_WIDTH - EDGE, farV = CHEST_HEIGHT - EDGE, farX = width - EDGE, farY = height - EDGE, w = farX - EDGE, h = farY - EDGE;
        return List.of(new Piece(0, 0, EDGE, EDGE, 0, 0, EDGE, EDGE), new Piece(farU, 0, EDGE, EDGE, farX, 0, EDGE, EDGE), new Piece(0, farV, EDGE, EDGE, 0, farY, EDGE, EDGE), new Piece(farU, farV, EDGE, EDGE, farX, farY, EDGE, EDGE),
                new Piece(EDGE, 0, 1, EDGE, EDGE, 0, w, EDGE), new Piece(EDGE, farV, 1, EDGE, EDGE, farY, w, EDGE), new Piece(0, EDGE, EDGE, 1, 0, EDGE, EDGE, h), new Piece(farU, EDGE, EDGE, 1, farX, EDGE, EDGE, h),
                new Piece(EDGE, EDGE, 1, 1, EDGE, EDGE, w, h));
    }
}
