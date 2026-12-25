package dev.deritu.blockgine.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns a Lienzo UI design (.editorgui.json) into a {@link UiDocument}. The game data goes in the block Lienzo UI keeps
 * for each target: {@code "targets": {"blockgine": {"bind": "player.health", "visible": "...", "action": "...", "text": "...", "look": "...", "tip": "...", "fade": "..."}}}.
 * The one of the whole design may have {@code "pixel"}.
 */
public final class LienzoImporter {
    public record Result(UiDocument document, List<String> warnings) {}

    private LienzoImporter() {}

    public static Result convert(String json) {
        return convert(UiDesign.renamed(JsonParser.parseString(json).getAsJsonObject()));
    }

    static Result convert(JsonObject root) {
        List<String> warnings = new ArrayList<>();
        UiDocument document = new UiDocument();
        document.title = text(root, "title", "Untitled design");
        document.width = number(root, "width", 1920);
        document.height = number(root, "height", 1080);
        document.match = number(root, "canvas_match", 0.5f);
        if (root.get("targets") instanceof JsonObject all && all.get("blockgine") instanceof JsonObject own) document.pixel = number(own, "pixel", 0);
        document.background = color(root, "background", 0xFFFFFFFF, 1);
        Map<Integer, float[]> boxes = new HashMap<>();
        boxes.put(0, new float[] {0, 0, document.width, document.height});
        JsonArray elements = root.has("elements") ? root.getAsJsonArray("elements") : new JsonArray();
        for (JsonElement item : elements) {
            JsonObject in = item.getAsJsonObject();
            UiDocument.Element out = new UiDocument.Element();
            out.id = (int) number(in, "id", 0);
            out.parent = in.has("parent") && !in.get("parent").isJsonNull() ? in.get("parent").getAsInt() : 0;
            out.name = text(in, "name", "Panel 0");
            float[] parent = boxes.get(out.parent);
            if (out.id <= 0 || boxes.containsKey(out.id) || parent == null) {
                throw new IllegalArgumentException("Element \"" + out.name + "\" has an invalid id or parent. Open and save the design in Lienzo UI");
            }
            JsonObject target = in.has("targets") && in.getAsJsonObject("targets").has("blockgine")
                    ? in.getAsJsonObject("targets").getAsJsonObject("blockgine") : new JsonObject();
            String kind = text(in, "kind", "Panel");
            out.kind = switch (kind) {
                case "Empty" -> UiDocument.Kind.GROUP;
                case "Panel" -> UiDocument.Kind.PANEL;
                case "Ellipse" -> UiDocument.Kind.ELLIPSE;
                case "Text" -> UiDocument.Kind.TEXT;
                case "Button" -> UiDocument.Kind.BUTTON;
                case "Slider" -> UiDocument.Kind.BAR;
                case "Toggle" -> UiDocument.Kind.TOGGLE;
                case "Image" -> UiDocument.Kind.IMAGE;
                default -> {
                    warnings.add(out.name + ": " + kind + " is drawn as a panel");
                    yield UiDocument.Kind.PANEL;
                }
            };
            if (number(in, "rot", 0) != 0) warnings.add(out.name + ": rotation is ignored");
            float x = number(in, "x", 0), y = number(in, "y", 0), w = number(in, "w", 300), h = number(in, "h", 200);
            boxes.put(out.id, new float[] {x, y, w, h});
            float[] min = pair(in, "anchor_min"), max = pair(in, "anchor_max");
            // Lienzo UI anchors follow Unity, with Y up.
            out.anchorLeft = min[0];
            out.anchorRight = max[0];
            out.anchorTop = 1 - max[1];
            out.anchorBottom = 1 - min[1];
            out.left = x - (parent[0] + parent[2] * out.anchorLeft);
            out.right = x + w - (parent[0] + parent[2] * out.anchorRight);
            out.top = y - (parent[1] + parent[3] * out.anchorTop);
            out.bottom = y + h - (parent[1] + parent[3] * out.anchorBottom);
            float opacity = number(in, "opacity", 1);
            out.fill = color(in, "fill", 0xFF7C5CFF, opacity);
            out.track = color(in, "fill2", 0xFF00C4CC, opacity);
            out.stroke = color(in, "stroke", 0xFF1E1E28, opacity);
            out.strokeWidth = number(in, "stroke_w", 0);
            out.radius = number(in, "radius", 0);
            out.textColor = color(in, "text_color", 0xFF14141E, opacity);
            out.fontSize = number(in, "font_size", 32);
            out.bold = in.has("bold") && in.get("bold").getAsBoolean();
            out.align = (int) number(in, "align", 1);
            out.valign = out.kind == UiDocument.Kind.TEXT ? 0 : (int) number(in, "valign", 1);
            out.value = number(in, "value", 0.5f);
            out.visible = !in.has("visible") || in.get("visible").getAsBoolean();
            out.image = text(in, "image", "");
            out.text = text(target, "text", text(in, "text", ""));
            out.bindValue = text(target, "bind", "");
            out.bindVisible = text(target, "visible", "");
            out.action = text(target, "action", "");
            out.look = text(target, "look", "");
            out.tip = text(target, "tip", "");
            out.bindFade = text(target, "fade", "");
            if (!out.look.isEmpty() && !GuiSprites.valid(out.look) && !out.look.matches("item:[a-z0-9_]{1,100}|" + Looks.ALL)) {
                warnings.add(out.name + ": there is no look " + out.look);
                out.look = "";
            }
            document.elements.add(out);
        }
        return new Result(document, List.copyOf(warnings));
    }

    private static float[] pair(JsonObject object, String key) {
        if (!object.has(key)) return new float[] {0.5f, 0.5f};
        JsonArray v = object.getAsJsonArray(key);
        return new float[] {v.get(0).getAsFloat(), v.get(1).getAsFloat()};
    }

    private static String text(JsonObject object, String key, String fallback) {
        return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsString() : fallback;
    }

    private static float number(JsonObject object, String key, float fallback) {
        return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsFloat() : fallback;
    }

    private static int color(JsonObject object, String key, int fallback, float opacity) {
        int argb = fallback;
        if (object.has(key) && object.get(key).isJsonArray()) {
            JsonArray c = object.getAsJsonArray(key);
            argb = c.get(3).getAsInt() << 24 | c.get(0).getAsInt() << 16 | c.get(1).getAsInt() << 8 | c.get(2).getAsInt();
        }
        return Math.round((argb >>> 24) * opacity) << 24 | argb & 0xFFFFFF;
    }
}
