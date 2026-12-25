package dev.deritu.blockgine.minecraft;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import dev.deritu.blockgine.asset.AssetException;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ModelData;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The items of the Minecraft of the player, made from its own files when they are asked for: any item by its id, with the resource packs in use.
 *
 * <p>One block is one metre and the middle of the block is the origin, so flat items stand in the plane XY, 1 metre tall and 1/16 thick, and are seen
 * from +Z. {@link #placed} gives the matrix that Minecraft applies to hold them, which expects that origin. With an {@link Avatar} it is enough:
 *
 * <pre>avatar.attach("right_hand", item, models.placed(id, Place.RIGHT_HAND))</pre>
 *
 * <p>An item is shown at rest: a bow that nobody draws, a compass without a place to point at. What cannot be read is the purple and black cube,
 * with the reason in the warnings of its model. Nothing here throws. It may be used from several threads, one at a time.
 */
public final class ItemModels {
    /** Where an item is seen. {@code HEAD} is worn by the node {@code head} of an {@link Avatar}. */
    public enum Place {
        GROUND("ground"), RIGHT_HAND("thirdperson_righthand"), LEFT_HAND("thirdperson_lefthand"), HEAD("head"), GUI("gui");

        private final String key;

        Place(String key) {
            this.key = key;
        }
    }

    private static final int MAX_KEPT = 4096, MAX_PARENTS = 64, MAX_FILE = 4 << 20, MAX_ELEMENTS = 4096, MAX_PARTS = 64, MAX_ICON = 512;

    /** One model of the several that may form an item. {@code special} is null when {@code model} has the shape. */
    record Part(String model, JsonObject special, JsonArray tints, Matrix4f place) {}

    /** A file of a model with all that it takes from its parents. */
    record Shape(Map<String, JsonElement> textures, JsonArray elements, boolean flat, Map<String, JsonObject> display, boolean front) {}

    private record Item(ModelData model, Map<String, JsonObject> display, boolean front, boolean skull) {}

    private record Icon(String id, int size, int color) {}

    private static final class Kept<K, V> extends LinkedHashMap<K, V> {
        Kept() {
            super(16, 0.75f, true);
        }

        @Override
        protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
            return size() > MAX_KEPT;
        }
    }

    private final MinecraftFiles files;
    private final Map<String, Item> items = new Kept<>(), drawn = new Kept<>();
    private final Map<Icon, byte[]> icons = new Kept<>();
    private final Map<String, JsonObject> json = new Kept<>();
    private final Map<String, Sprite> sprites = new Kept<>();
    /** What the item that is being read has inside, or 0. */
    private int inside;

    public ItemModels(MinecraftFiles files) {
        this.files = files;
    }

    /** The model of an item such as "minecraft:diamond_sword", as it is held. */
    public synchronized ModelData model(String id) {
        return model(id, 0);
    }

    /** The same for a potion or an arrow with something of this colour inside, 0xFFRRGGBB, or 0 for nothing. */
    public synchronized ModelData model(String id, int color) {
        return item(id, false, color).model;
    }

    /** How an item sits in a place. It goes between the node that holds the item and the model. */
    public synchronized Matrix4f placed(String id, Place place) {
        Item item = item(id, false);
        try {
            Matrix4f display = display(item.display, place);
            if (place != Place.HEAD) return display;
            // As Minecraft does it: heads cover the one of the player, and the rest is a bit smaller and looks forward.
            return item.skull ? new Matrix4f().scale(1.1875f).translate(0, 0.5f, 0) : new Matrix4f().translate(0, 0.25f, 0).rotateY((float) Math.PI).scale(0.625f).mul(display);
        } catch (RuntimeException e) {
            return new Matrix4f();
        }
    }

    /** A square PNG with the item as the inventory shows it, over nothing. {@code size} goes from 1 to 512. */
    public synchronized byte[] icon(String id, int size) {
        return icon(id, size, 0);
    }

    /** The same with something of this colour inside, see {@link #model(String, int)}. */
    public synchronized byte[] icon(String id, int size, int color) {
        int side = Math.clamp(size, 1, MAX_ICON);
        return icons.computeIfAbsent(new Icon(String.valueOf(id), side, color), key -> {
            Item item = item(id, true, color);
            // Twice or more in each direction, so that the edges of the blocks are soft.
            Raster raster = new Raster(side, side <= 32 ? 4 : side <= 128 ? 2 : 1);
            Map<ModelData.Texture, Sprite> known = new HashMap<>();
            for (Sprite sprite : sprites.values()) known.put(sprite.texture, sprite);
            try {
                BakedMesh mesh = new BakedMesh(item.model);
                raster.draw(mesh, mesh.rest, display(item.display, Place.GUI), item.front, known);
            } catch (RuntimeException e) {
                return Sprite.encode(side, side, new int[side * side]);
            }
            return raster.png();
        });
    }

    private Item item(String id, boolean gui) {
        return item(id, gui, 0);
    }

    private Item item(String id, boolean gui, int color) {
        String name = String.valueOf(id), key = color == 0 ? name : name + "#" + color;
        Map<String, Item> kept = gui ? drawn : items;
        Item item = kept.get(key);
        if (item != null) return item;
        inside = color;
        try {
            item = read(name, gui);
        } catch (RuntimeException | StackOverflowError e) {
            item = missing(name, String.valueOf(e.getMessage()));
        } finally {
            inside = 0;
        }
        kept.put(key, item);
        return item;
    }

    private static Item missing(String name, String why) {
        ModelData model = new ModelData(name);
        Mesh mesh = new Mesh();
        cube(mesh, Sprite.MISSING);
        model.nodes.add(root());
        mesh.addTo(model, 0);
        model.warnings.add(why);
        JsonObject small = JsonParser.parseString("{\"scale\":[0.375,0.375,0.375]}").getAsJsonObject();
        JsonObject turned = JsonParser.parseString("{\"rotation\":[30,225,0],\"scale\":[0.625,0.625,0.625]}").getAsJsonObject();
        return new Item(model, Map.of("ground", small, "thirdperson_righthand", small, "gui", turned), false, false);
    }

    private static ModelData.Node root() {
        return new ModelData.Node("root", -1, new Vector3f(), new Quaternionf(), new Vector3f(1));
    }

    private Item read(String name, boolean gui) {
        ModelData model = new ModelData(name);
        model.nodes.add(root());
        Mesh mesh = new Mesh();
        List<Part> parts = add(mesh, name, gui, null, new Matrix4f().translate(-0.5f, -0.5f, -0.5f), model.warnings);
        Shape first = parts.isEmpty() ? null : shape(parts.getFirst().model);
        boolean skull = parts.stream().anyMatch(part -> part.special != null && Specials.isHead(part.special));
        mesh.addTo(model, 0);
        model.validate();
        return new Item(model, first == null ? Map.of() : first.display, first != null && first.front, skull);
    }

    /** Puts an item in a mesh and returns what it is made of. {@code tints} takes the place of its own when it is not null. */
    List<Part> add(Mesh mesh, String name, boolean gui, JsonArray tints, Matrix4f to, List<String> warnings) {
        List<Part> parts = parts(name, gui);
        for (Part part : parts) {
            Shape shape = shape(part.model);
            Matrix4f place = new Matrix4f(to).mul(part.place);
            Part colored = tints == null ? part : new Part(part.model, part.special, tints, part.place);
            if (part.special != null) special(mesh, part.special, place, warnings);
            else if (shape.flat) flat(mesh, shape, colored, place, path -> sprite(path, warnings));
            else elements(mesh, shape, colored, place, path -> sprite(path, warnings));
        }
        return parts;
    }

    void special(Mesh mesh, JsonObject special, Matrix4f place, List<String> warnings) {
        new Specials(mesh, path -> sprite("textures/entity/" + path + ".png", warnings), place).add(special);
    }

    List<Part> parts(String name, boolean gui) {
        List<Part> parts = new ArrayList<>();
        choose(object(json("items/" + path(name) + ".json"), "model"), new Matrix4f(), gui ? "gui" : "thirdperson_righthand", 0, parts);
        return parts;
    }

    /** Goes down the definition of an item to the models that show it at rest. */
    private void choose(JsonObject node, Matrix4f place, String where, int depth, List<Part> out) {
        if (depth > MAX_PARENTS || out.size() >= MAX_PARTS) throw new AssetException("The item is too complicated");
        Matrix4f here = node.has("transformation") ? new Matrix4f(place).mul(transformation(node.get("transformation"))) : place;
        switch (path(text(node, "type", ""))) {
            case "model" -> out.add(new Part(text(node, "model", ""), null, array(node, "tints"), here));
            case "special" -> out.add(new Part(text(node, "base", ""), object(node, "model"), null, here));
            case "composite" -> {
                for (JsonElement part : array(node, "models")) choose(part.getAsJsonObject(), here, where, depth + 1, out);
            }
            case "condition" -> choose(object(node, "on_false"), here, where, depth + 1, out);
            case "select" -> {
                boolean context = path(text(node, "property", "")).equals("display_context");
                JsonObject chosen = null, first = null;
                for (JsonElement element : array(node, "cases")) {
                    JsonObject option = element.getAsJsonObject();
                    if (first == null) first = object(option, "model");
                    JsonElement when = option.get("when");
                    if (chosen == null && context && when != null && (when.isJsonArray() ? when.getAsJsonArray().contains(new JsonPrimitive(where))
                            : when.getAsString().equals(where))) chosen = object(option, "model");
                }
                if (chosen == null) chosen = node.has("fallback") ? object(node, "fallback") : first;
                if (chosen != null) choose(chosen, here, where, depth + 1, out);
            }
            case "range_dispatch" -> {
                // Everything that is measured is 0 at rest.
                JsonObject chosen = node.has("fallback") ? object(node, "fallback") : null, first = null;
                float best = Float.NEGATIVE_INFINITY;
                for (JsonElement element : array(node, "entries")) {
                    JsonObject entry = element.getAsJsonObject();
                    if (first == null) first = object(entry, "model");
                    float from = number(entry.get("threshold"));
                    if (from > 0 || from < best) continue;
                    best = from;
                    chosen = object(entry, "model");
                }
                if (chosen == null) chosen = first;
                if (chosen != null) choose(chosen, here, where, depth + 1, out);
            }
            case "empty", "bundle/selected_item" -> {}
            default -> throw new AssetException("Unknown kind of item model: " + text(node, "type", "none"));
        }
    }

    private static Matrix4f transformation(JsonElement value) {
        if (value.isJsonArray()) {
            // Sixteen numbers, row after row.
            float[] numbers = numbers(value, 16);
            return new Matrix4f().set(numbers).transpose();
        }
        JsonObject parts = value.getAsJsonObject();
        return new Matrix4f().translate(vector(parts, "translation", 0)).rotate(turn(parts, "left_rotation")).scale(vector(parts, "scale", 1)).rotate(turn(parts, "right_rotation"));
    }

    private static Quaternionf turn(JsonObject parts, String key) {
        if (!parts.has(key)) return new Quaternionf();
        if (parts.get(key).isJsonObject()) {
            JsonObject turn = parts.getAsJsonObject(key);
            return new Quaternionf().rotationAxis(number(turn.get("angle")), vector(turn, "axis", 0).normalize());
        }
        float[] q = numbers(parts.get(key), 4);
        return new Quaternionf(q[0], q[1], q[2], q[3]).normalize();
    }

    /** The matrix of the display of a model. The left hand mirrors the right one, also when a model has one of its own. */
    private static Matrix4f display(Map<String, JsonObject> display, Place place) {
        JsonObject own = display.get(place.key);
        if (own == null && place == Place.LEFT_HAND) own = display.get(Place.RIGHT_HAND.key);
        if (own == null) return new Matrix4f();
        Vector3f move = vector(own, "translation", 0).div(16), turn = vector(own, "rotation", 0).mul((float) Math.PI / 180), scale = vector(own, "scale", 1);
        for (int i = 0; i < 3; i++) {
            move.setComponent(i, Math.clamp(move.get(i), -5, 5));
            scale.setComponent(i, Math.clamp(scale.get(i), -4, 4));
        }
        int side = place == Place.LEFT_HAND ? -1 : 1;
        return new Matrix4f().translate(move.x * side, move.y, move.z).rotate(new Quaternionf().rotationXYZ(turn.x, turn.y * side, turn.z * side)).scale(scale);
    }

    /** A model with its parents: each thing comes from the first of them that says it. */
    Shape shape(String model) {
        Map<String, JsonElement> textures = new HashMap<>();
        Map<String, JsonObject> display = new HashMap<>();
        JsonArray elements = null;
        String light = null, at = path(model);
        for (int depth = 0; ; depth++) {
            if (depth > MAX_PARENTS) throw new AssetException("The parents of " + model + " never end");
            if (at.equals("builtin/generated")) return new Shape(textures, elements, elements == null, display, light == null || light.equals("front"));
            JsonObject file = json("models/" + at + ".json");
            if (file.has("textures")) object(file, "textures").entrySet().forEach(e -> textures.putIfAbsent(e.getKey(), e.getValue()));
            if (file.has("display")) object(file, "display").entrySet().forEach(e -> display.putIfAbsent(e.getKey(), e.getValue().getAsJsonObject()));
            if (elements == null && file.has("elements")) elements = file.getAsJsonArray("elements");
            if (light == null && file.has("gui_light")) light = text(file, "gui_light", "side");
            if (!file.has("parent")) return new Shape(textures, elements, false, display, light != null && light.equals("front"));
            at = path(text(file, "parent", ""));
        }
    }

    Sprite texture(Shape shape, String name, Function<String, Sprite> sprites) {
        String key = name;
        for (int i = 0; i < MAX_PARENTS; i++) {
            JsonElement value = shape.textures.get(key.startsWith("#") ? key.substring(1) : key);
            if (value == null) return sprites.apply("the texture " + key);
            String next = value.isJsonObject() ? text(value.getAsJsonObject(), "sprite", "") : value.getAsString();
            if (!next.startsWith("#")) return sprites.apply("textures/" + path(next) + ".png");
            key = next;
        }
        return sprites.apply("the texture " + name);
    }

    Sprite sprite(String path, List<String> warnings) {
        Sprite sprite = sprites.get(path);
        if (sprite == null) {
            byte[] file = files.read(path);
            try {
                if (file == null) throw new AssetException("There is no " + path);
                sprite = Sprite.read("minecraft:" + path, file);
                if (sprite.width != sprite.height) sprite = frame(sprite, files.read(path + ".mcmeta"));
            } catch (AssetException e) {
                warnings.add(e.getMessage());
                return Sprite.MISSING;
            }
            sprites.put(path, sprite);
        }
        return sprite;
    }

    /** The first picture of an animated image. */
    private static Sprite frame(Sprite sprite, byte[] meta) {
        if (meta == null) return sprite;
        JsonObject animation = parse(meta);
        if (!animation.has("animation")) return sprite;
        animation = object(animation, "animation");
        int side = Math.min(sprite.width, sprite.height);
        int width = Math.clamp(animation.has("width") ? (int) number(animation.get("width")) : animation.has("height") ? sprite.width : side, 1, sprite.width);
        int height = Math.clamp(animation.has("height") ? (int) number(animation.get("height")) : animation.has("width") ? sprite.height : side, 1, sprite.height);
        int first = 0;
        JsonArray frames = array(animation, "frames");
        if (!frames.isEmpty()) first = (int) number(frames.get(0).isJsonObject() ? frames.get(0).getAsJsonObject().get("index") : frames.get(0));
        int columns = sprite.width / width, index = Math.clamp(first, 0, columns * (sprite.height / height) - 1);
        return sprite.part(index % columns * width, index / columns * height, width, height);
    }

    /** The layers of a flat item, one over another in one image, with the thickness of one pixel. */
    private void flat(Mesh mesh, Shape shape, Part part, Matrix4f place, Function<String, Sprite> sprites) {
        List<Sprite> layers = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        for (int i = 0; shape.textures.containsKey("layer" + i) && i < 16; i++) {
            layers.add(texture(shape, "layer" + i, sprites));
            colors.add(tint(part.tints, i));
        }
        if (layers.isEmpty()) throw new AssetException("A flat item without images");
        Sprite image = layers.size() == 1 ? layers.getFirst() : Sprite.over(layers, colors);
        mesh.extrude(image, layers.size() == 1 ? colors.getFirst() : 0xFFFFFF, place);
    }

    private void elements(Mesh mesh, Shape shape, Part part, Matrix4f place, Function<String, Sprite> sprites) {
        if (shape.elements == null) return;
        if (shape.elements.size() > MAX_ELEMENTS) throw new AssetException("Too many boxes");
        for (JsonElement value : shape.elements) {
            JsonObject element = value.getAsJsonObject();
            Vector3f from = vector(element, "from", 0), to = vector(element, "to", 0);
            Matrix4f matrix = new Matrix4f(place).scale(1 / 16f);
            if (element.has("rotation")) rotate(matrix, object(element, "rotation"));
            for (Map.Entry<String, JsonElement> side : object(element, "faces").entrySet()) {
                JsonObject face = side.getValue().getAsJsonObject();
                int color = face.has("tintindex") ? tint(part.tints, (int) number(face.get("tintindex"))) : 0xFFFFFF;
                side(mesh, texture(shape, text(face, "texture", ""), sprites), color, matrix, side.getKey(), from, to, face);
            }
        }
    }

    static void rotate(Matrix4f matrix, JsonObject rotation) {
        Vector3f origin = rotation.has("origin") ? vector(rotation, "origin", 0) : new Vector3f(8), turn = new Vector3f();
        float radians = (float) Math.PI / 180;
        if (rotation.has("axis")) {
            int axis = "xyz".indexOf(text(rotation, "axis", "x"));
            if (axis < 0) throw new AssetException("Unknown axis");
            turn.setComponent(axis, number(rotation.get("angle")) * radians);
        } else {
            for (int i = 0; i < 3; i++) if (rotation.has("xyz".substring(i, i + 1))) turn.setComponent(i, number(rotation.get("xyz".substring(i, i + 1))) * radians);
        }
        Matrix4f turned = new Matrix4f().rotationZYX(turn.z, turn.y, turn.x);
        matrix.translate(origin).mul(turned);
        if (rotation.has("rescale") && rotation.get("rescale").getAsBoolean()) {
            // As long as before when it is seen from one side.
            float[] scale = new float[3];
            for (int i = 0; i < 3; i++) {
                Vector3f axis = turned.transformDirection(new Vector3f().setComponent(i, 1)).absolute();
                scale[i] = 1 / axis.get(axis.maxComponent());
            }
            matrix.scale(scale[0], scale[1], scale[2]);
        }
        matrix.translate(-origin.x, -origin.y, -origin.z);
    }

    private static void side(Mesh mesh, Sprite sprite, int color, Matrix4f matrix, String side, Vector3f a, Vector3f b, JsonObject face) {
        Side s = side(matrix, side, a, b, face);
        mesh.face(sprite, color, true, s.a, s.b, s.d, s.uv[0], s.uv[1], s.uv[2], s.uv[3], s.out);
    }

    /** A face of a box as {@link Mesh#face} wants it. */
    record Side(Vector3f a, Vector3f b, Vector3f d, float[] uv, Vector3f out) {}

    static Side side(Matrix4f matrix, String side, Vector3f a, Vector3f b, JsonObject face) {
        // Top left, bottom left, bottom right and top right as seen from outside, and the piece of the image that the box would cover.
        float[] corners, uv;
        Vector3f out = new Vector3f();
        switch (side) {
            case "down" -> {
                corners = new float[] {a.x, a.y, b.z, a.x, a.y, a.z, b.x, a.y, a.z, b.x, a.y, b.z};
                uv = new float[] {a.x, 16 - b.z, b.x, 16 - a.z};
                out.y = -1;
            }
            case "up" -> {
                corners = new float[] {a.x, b.y, a.z, a.x, b.y, b.z, b.x, b.y, b.z, b.x, b.y, a.z};
                uv = new float[] {a.x, a.z, b.x, b.z};
                out.y = 1;
            }
            case "north" -> {
                corners = new float[] {b.x, b.y, a.z, b.x, a.y, a.z, a.x, a.y, a.z, a.x, b.y, a.z};
                uv = new float[] {16 - b.x, 16 - b.y, 16 - a.x, 16 - a.y};
                out.z = -1;
            }
            case "south" -> {
                corners = new float[] {a.x, b.y, b.z, a.x, a.y, b.z, b.x, a.y, b.z, b.x, b.y, b.z};
                uv = new float[] {a.x, 16 - b.y, b.x, 16 - a.y};
                out.z = 1;
            }
            case "west" -> {
                corners = new float[] {a.x, b.y, a.z, a.x, a.y, a.z, a.x, a.y, b.z, a.x, b.y, b.z};
                uv = new float[] {a.z, 16 - b.y, b.z, 16 - a.y};
                out.x = -1;
            }
            case "east" -> {
                corners = new float[] {b.x, b.y, b.z, b.x, a.y, b.z, b.x, a.y, a.z, b.x, b.y, a.z};
                uv = new float[] {16 - b.z, 16 - b.y, 16 - a.z, 16 - a.y};
                out.x = 1;
            }
            default -> throw new AssetException("Unknown side " + side);
        }
        if (face.has("uv")) uv = numbers(face.get("uv"), 4);
        for (int i = 0; i < 4; i++) uv[i] = Math.clamp(uv[i] / 16, 0, 1);
        int turns = face.has("rotation") ? Math.floorMod((int) number(face.get("rotation")) / 90, 4) : 0;
        Vector3f[] at = new Vector3f[4];
        for (int i = 0; i < 4; i++) {
            int corner = Math.floorMod(i - turns, 4) * 3;
            at[i] = matrix.transformPosition(new Vector3f(corners[corner], corners[corner + 1], corners[corner + 2]));
        }
        return new Side(at[0], at[1], at[3], uv, matrix.transformDirection(out));
    }

    private static void cube(Mesh mesh, Sprite sprite) {
        Matrix4f matrix = new Matrix4f().translate(-0.5f, -0.5f, -0.5f).scale(1 / 16f);
        for (String side : List.of("down", "up", "north", "south", "west", "east")) side(mesh, sprite, 0xFFFFFF, matrix, side, new Vector3f(), new Vector3f(16), new JsonObject());
    }

    /** The colour that an item without any data of its own gives to a tint. */
    int tint(JsonArray tints, int index) {
        if (tints == null || index < 0 || index >= tints.size()) return 0xFFFFFF;
        JsonObject tint = tints.get(index).getAsJsonObject();
        String type = path(text(tint, "type", ""));
        if (inside != 0 && type.equals("potion")) return inside & 0xFFFFFF;
        if (Set.of("grass", "foliage", "dry_foliage").contains(type)) {
            // Warm places are to the left of the image and wet ones at the top.
            float warm = tint.has("temperature") ? Math.clamp(number(tint.get("temperature")), 0, 1) : 0.5f;
            float wet = (tint.has("downfall") ? Math.clamp(number(tint.get("downfall")), 0, 1) : 1) * warm;
            byte[] file = files.read("textures/colormap/" + type + ".png");
            if (file == null) return 0xFFFFFF;
            Sprite map = sprites.computeIfAbsent("colormap " + type, k -> Sprite.read(type, file));
            return map.at((int) ((1 - warm) * 255) / 256f, (int) ((1 - wet) * 255) / 256f) & 0xFFFFFF;
        }
        JsonElement color = tint.has("default") ? tint.get("default") : tint.get("value");
        if (color == null) return 0xFFFFFF;
        if (!color.isJsonArray()) return color.getAsInt() & 0xFFFFFF;
        float[] parts = numbers(color, 3);
        int out = 0;
        for (float part : parts) out = out << 8 | Math.round(Math.clamp(part, 0, 1) * 255);
        return out;
    }

    /** A name without {@code minecraft:}, refused when it could leave its folder or belongs to a mod, whose files are not here. */
    static String path(String name) {
        String path = name.startsWith("minecraft:") ? name.substring(10) : name;
        if (path.isEmpty() || path.length() > 256 || path.contains("..")) throw new AssetException("Not a name: " + (name.length() > 256 ? "too long" : name));
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if ((c < 'a' || c > 'z') && (c < '0' || c > '9') && c != '_' && c != '/' && c != '.' && c != '-') throw new AssetException("Not a name of Minecraft: " + name);
        }
        return path;
    }

    boolean has(String path) {
        return json.containsKey(path) || files.read(path) != null;
    }

    JsonObject json(String path) {
        JsonObject known = json.get(path);
        if (known != null) return known;
        byte[] file = files.read(path);
        if (file == null) throw new AssetException("There is no " + path);
        JsonObject read = parse(file);
        json.put(path, read);
        return read;
    }

    static JsonObject parse(byte[] file) {
        if (file.length > MAX_FILE) throw new AssetException("The file is too large");
        return JsonParser.parseString(new String(file, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    static JsonObject object(JsonObject from, String key) {
        if (!from.has(key) || !from.get(key).isJsonObject()) throw new AssetException("Lacks " + key);
        return from.getAsJsonObject(key);
    }

    static JsonArray array(JsonObject from, String key) {
        return from.has(key) ? from.getAsJsonArray(key) : new JsonArray();
    }

    static String text(JsonObject from, String key, String otherwise) {
        return from.has(key) ? from.get(key).getAsString() : otherwise;
    }

    static float number(JsonElement value) {
        if (value == null) throw new AssetException("Lacks a number");
        float number = value.getAsFloat();
        if (!(Math.abs(number) <= 1e6f)) throw new AssetException("A number is too large");
        return number;
    }

    static float[] numbers(JsonElement value, int count) {
        JsonArray list = value.getAsJsonArray();
        if (list.size() != count) throw new AssetException("Expected " + count + " numbers");
        float[] numbers = new float[count];
        for (int i = 0; i < count; i++) numbers[i] = number(list.get(i));
        return numbers;
    }

    static Vector3f vector(JsonObject from, String key, float otherwise) {
        return from.has(key) ? new Vector3f(numbers(from.get(key), 3)) : new Vector3f(otherwise);
    }
}
