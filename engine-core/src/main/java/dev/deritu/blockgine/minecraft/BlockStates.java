package dev.deritu.blockgine.minecraft;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.deritu.blockgine.asset.AssetException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** The faces of a block of Minecraft in each of its states, from its own files. A block takes the space from 0 to 1. */
final class BlockStates {
    static final int[][] SIDES = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
    static final List<String> NAMES = List.of("down", "up", "north", "south", "west", "east");
    private static final int MAX_KEPT = 4096, MAX_FACES = 4096;
    private static final int WATER = 0x3F76E4;

    /** {@code cull} is the side of the block where it lies when a neighbour may hide it, or -1. */
    record Face(Sprite sprite, int color, float glow, ItemModels.Side side, int cull) {}

    /** {@code closed} has a bit for each side that hides what is behind it. {@code specials} have their shape in the code of Minecraft. */
    record Shape(List<Face> faces, int closed, List<ItemModels.Part> specials, Matrix4f turn) {}

    /** One of its shapes is seen, each as often as its weight says. */
    record Choice(List<Shape> shapes, int[] until) {
        Shape at(int chance) {
            int rest = Math.floorMod(chance, until[until.length - 1]), i = 0;
            while (rest >= until[i]) i++;
            return shapes.get(i);
        }
    }

    private record Key(String id, Map<String, String> state, int tint) {}

    /** What a file does not say. Minecraft has the usual state of each block in its code. The first word that a block knows wins. */
    private static final Map<String, List<String>> USUAL = Map.of("facing", List.of("south", "south_up"), "half", List.of("lower", "bottom"), "type", List.of("single", "bottom"),
            "axis", List.of("y", "x"), "shape", List.of("straight", "north_south"), "vertical_direction", List.of("up"), "orientation", List.of("south_up"),
            "face", List.of("floor"), "thickness", List.of("tip"));
    private static final List<String> NOTHING = List.of("false", "none", "0", "1");

    final ItemModels items;
    private final Map<Key, List<Choice>> kept = new HashMap<>();

    BlockStates(MinecraftFiles files) {
        items = new ItemModels(files);
    }

    /** Everything that is seen at once. {@code tint} takes the place of the colours of the block unless it is negative. */
    List<Choice> of(String id, Map<String, String> state, int tint, List<String> warnings) {
        Key key = new Key(id, state, tint);
        List<Choice> known = kept.get(key);
        if (known != null) return known;
        int before = warnings.size();
        List<Choice> choices;
        try {
            choices = read(id, state, tint, warnings);
        } catch (RuntimeException e) {
            // As with the items: the cube of Minecraft for what is not there.
            warnings.add(id + ": " + e.getMessage());
            choices = List.of(whole(cube(Sprite.MISSING, 0xFFFFFF, 16)));
        }
        // A damaged one is read again, so that every model that has it says so.
        if (warnings.size() > before) return choices;
        if (kept.size() >= MAX_KEPT) kept.clear();
        kept.put(key, choices);
        return choices;
    }

    private static Choice whole(Shape shape) {
        return new Choice(List.of(shape), new int[] {1});
    }

    private List<Choice> read(String id, Map<String, String> given, int tint, List<String> warnings) {
        Map<String, String> state = new HashMap<>(given);
        if (id.endsWith("_wall")) state.putIfAbsent("up", "true");
        if (id.endsWith("mushroom_block") || id.equals("mushroom_stem")) for (String side : NAMES) state.putIfAbsent(side, "true");
        JsonObject file = items.json("blockstates/" + id + ".json");
        List<Choice> choices = new ArrayList<>();
        if (file.has("variants")) {
            JsonElement best = null;
            int bestScore = Integer.MAX_VALUE;
            JsonObject variants = ItemModels.object(file, "variants");
            boolean stands = stands(variants);
            for (Map.Entry<String, JsonElement> variant : variants.entrySet()) {
                int score = score(variant.getKey(), state, stands);
                if (score >= bestScore) continue;
                bestScore = score;
                best = variant.getValue();
            }
            if (best == null) throw new AssetException("There is no state " + state);
            choices.add(choice(id, state, tint, best, warnings));
        }
        for (JsonElement element : ItemModels.array(file, "multipart")) {
            JsonObject part = element.getAsJsonObject();
            if (!part.has("when") || when(ItemModels.object(part, "when"), state, 0)) choices.add(choice(id, state, tint, part.get("apply"), warnings));
        }
        return choices;
    }

    /** Whether a block such as a barrel or a cluster was drawn looking up. Furnaces and stairs were drawn looking north. */
    private static boolean stands(JsonObject variants) {
        return !turned(variants, "facing=up") && turned(variants, "facing=north");
    }

    private static boolean turned(JsonObject variants, String state) {
        for (Map.Entry<String, JsonElement> variant : variants.entrySet()) {
            if (!List.of(variant.getKey().split(",")).contains(state)) continue;
            JsonElement value = variant.getValue();
            JsonObject model = (value.isJsonArray() ? value.getAsJsonArray().get(0) : value).getAsJsonObject();
            return model.has("x") || model.has("y");
        }
        return true;
    }

    /** How far a variant is from what was asked: the largest number when it says something else. */
    private static int score(String variant, Map<String, String> state, boolean stands) {
        int score = 0;
        for (String property : variant.isEmpty() ? new String[0] : variant.split(",")) {
            int equals = property.indexOf('=');
            if (equals < 0) continue;
            String name = property.substring(0, equals), value = property.substring(equals + 1), wanted = state.get(name);
            if (wanted != null) {
                if (!wanted.equals(value)) return Integer.MAX_VALUE;
                continue;
            }
            int place = stands && name.equals("facing") ? value.equals("up") ? 0 : -1 : USUAL.getOrDefault(name, NOTHING).indexOf(value);
            score += place < 0 ? 100 : place;
        }
        return score;
    }

    private static boolean when(JsonObject when, Map<String, String> state, int depth) {
        if (depth > 16) throw new AssetException("The conditions never end");
        for (Map.Entry<String, JsonElement> entry : when.entrySet()) {
            String name = entry.getKey();
            if (name.equals("OR") || name.equals("AND")) {
                boolean any = false, all = true;
                for (JsonElement each : entry.getValue().getAsJsonArray()) {
                    boolean is = when(each.getAsJsonObject(), state, depth + 1);
                    any |= is;
                    all &= is;
                }
                if (!(name.equals("OR") ? any : all)) return false;
                continue;
            }
            String text = entry.getValue().getAsString();
            boolean not = text.startsWith("!");
            List<String> values = List.of((not ? text.substring(1) : text).split("\\|"));
            String wanted = state.get(name);
            boolean is = wanted != null ? values.contains(wanted) : USUAL.getOrDefault(name, NOTHING).stream().anyMatch(values::contains);
            if (is == not) return false;
        }
        return true;
    }

    private Choice choice(String id, Map<String, String> state, int tint, JsonElement apply, List<String> warnings) {
        JsonArray list = new JsonArray();
        if (apply.isJsonArray()) list = apply.getAsJsonArray();
        else list.add(apply);
        if (list.isEmpty() || list.size() > 256) throw new AssetException("A state without models");
        List<Shape> shapes = new ArrayList<>();
        int[] until = new int[list.size()];
        int sum = 0;
        for (JsonElement element : list) {
            JsonObject model = element.getAsJsonObject();
            until[shapes.size()] = sum += Math.clamp(model.has("weight") ? (int) ItemModels.number(model.get("weight")) : 1, 1, 1_000_000);
            shapes.add(shape(id, state, tint, model, warnings));
        }
        return new Choice(shapes, until);
    }

    private Shape shape(String id, Map<String, String> state, int tint, JsonObject variant, List<String> warnings) {
        ItemModels.Shape model = items.shape(ItemModels.text(variant, "model", ""));
        if (model.elements() == null) return special(id, state, tint, model, warnings);
        Matrix4f turn = new Matrix4f().rotateY(-quarters(variant, "y")).rotateX(-quarters(variant, "x")).rotateZ(-quarters(variant, "z"));
        boolean lock = variant.has("uvlock") && variant.get("uvlock").getAsBoolean();
        List<Face> faces = new ArrayList<>();
        int closed = 0;
        for (JsonElement value : model.elements()) {
            JsonObject element = value.getAsJsonObject();
            Vector3f from = ItemModels.vector(element, "from", 0), to = ItemModels.vector(element, "to", 0);
            Matrix4f matrix = new Matrix4f().translate(0.5f, 0.5f, 0.5f).mul(turn).translate(-0.5f, -0.5f, -0.5f).scale(1 / 16f);
            if (element.has("rotation")) ItemModels.rotate(matrix, ItemModels.object(element, "rotation"));
            float glow = element.has("light_emission") ? Math.clamp(ItemModels.number(element.get("light_emission")) / 15, 0, 1) : 0;
            for (Map.Entry<String, JsonElement> each : ItemModels.object(element, "faces").entrySet()) {
                if (faces.size() >= MAX_FACES) throw new AssetException("Too many faces");
                JsonObject face = each.getValue().getAsJsonObject();
                Sprite sprite = items.texture(model, ItemModels.text(face, "texture", ""), path -> items.sprite(path, warnings));
                int color = !face.has("tintindex") ? 0xFFFFFF : tint >= 0 ? tint : tint(id, state, (int) ItemModels.number(face.get("tintindex")));
                ItemModels.Side side = ItemModels.side(matrix, each.getKey(), from, to, face);
                if (lock) side = locked(side, NAMES.indexOf(each.getKey()), turn);
                String hides = ItemModels.text(face, "cullface", "");
                // Some files of Minecraft write bottom, as in the old versions.
                int cull = NAMES.indexOf(hides.equals("bottom") ? "down" : hides.equals("top") ? "up" : hides);
                if (cull >= 0) {
                    cull = side(turn.transformDirection(new Vector3f(SIDES[cull][0], SIDES[cull][1], SIDES[cull][2])));
                    if (sprite.opaque() && fills(side, cull)) closed |= 1 << cull;
                }
                faces.add(new Face(sprite, color, glow, side, cull));
            }
        }
        return new Shape(faces, closed, List.of(), turn);
    }

    private static float quarters(JsonObject variant, String axis) {
        return variant.has(axis) ? Math.round(ItemModels.number(variant.get(axis)) / 90) * (float) Math.PI / 2 : 0;
    }

    /** The side of a block that a direction points to. */
    static int side(Vector3f to) {
        int best = 0;
        for (int i = 1; i < 6; i++) if (to.dot(SIDES[i][0], SIDES[i][1], SIDES[i][2]) > to.dot(SIDES[best][0], SIDES[best][1], SIDES[best][2])) best = i;
        return best;
    }

    /** Whether a face covers one side of the block. */
    private static boolean fills(ItemModels.Side side, int cull) {
        Vector3f across = new Vector3f(side.d()).sub(side.a()), down = new Vector3f(side.b()).sub(side.a());
        float at = new Vector3f(side.a()).sub(0.5f, 0.5f, 0.5f).dot(SIDES[cull][0], SIDES[cull][1], SIDES[cull][2]);
        return Math.abs(at - 0.5f) < 1e-3f && Math.abs(across.length() * down.length() - 1) < 1e-3f && Math.abs(across.dot(down)) < 1e-3f;
    }

    /** The same face with its image still in the place that it had before the block turned. */
    private static ItemModels.Side locked(ItemModels.Side side, int from, Matrix4f turn) {
        float[] uv = side.uv();
        Vector3f direction = turn.transformDirection(new Vector3f(SIDES[from][0], SIDES[from][1], SIDES[from][2]));
        int to = side(direction);
        float[] a = image(to, turn.transformPosition(place(from, uv[0], uv[1]))), b = image(to, turn.transformPosition(place(from, uv[0], uv[3]))),
                d = image(to, turn.transformPosition(place(from, uv[2], uv[1])));
        // After a quarter turn the image goes along the other edge.
        boolean swap = Math.abs(a[0] - b[0]) > Math.abs(a[1] - b[1]);
        return swap ? new ItemModels.Side(side.a(), side.d(), side.b(), new float[] {a[0], a[1], b[0], d[1]}, side.out())
                : new ItemModels.Side(side.a(), side.b(), side.d(), new float[] {a[0], a[1], d[0], b[1]}, side.out());
    }

    /** Where a point of an image is on a side of a cube around the origin. */
    private static Vector3f place(int side, float u, float v) {
        return new Vector3f(switch (side) {
            case 2 -> 1 - u;
            case 4 -> 0;
            case 5 -> 1;
            default -> u;
        }, switch (side) {
            case 0 -> 0;
            case 1 -> 1;
            default -> 1 - v;
        }, switch (side) {
            case 0 -> 1 - v;
            case 1 -> v;
            case 2 -> 0;
            case 3 -> 1;
            case 4 -> u;
            default -> 1 - u;
        }).sub(0.5f, 0.5f, 0.5f);
    }

    private static float[] image(int side, Vector3f p) {
        float x = p.x + 0.5f, y = p.y + 0.5f, z = p.z + 0.5f;
        float[] uv = switch (side) {
            case 0 -> new float[] {x, 1 - z};
            case 1 -> new float[] {x, z};
            case 2 -> new float[] {1 - x, 1 - y};
            case 3 -> new float[] {x, 1 - y};
            case 4 -> new float[] {z, 1 - y};
            default -> new float[] {1 - z, 1 - y};
        };
        for (int i = 0; i < 2; i++) uv[i] = Math.clamp(uv[i], 0, 1);
        return uv;
    }

    /** A block whose shape is in the code of Minecraft, a liquid, or nothing at all, such as the air. */
    private Shape special(String id, Map<String, String> state, int tint, ItemModels.Shape model, List<String> warnings) {
        if (Set.of("water", "bubble_column", "lava").contains(id)) {
            return cube(items.texture(model, "particle", path -> items.sprite(path, warnings)), id.equals("lava") ? 0xFFFFFF : tint >= 0 ? tint : WATER, depth(state));
        }
        boolean wall = id.contains("_wall_");
        String item = "items/" + id.replace("_wall_", "_") + ".json";
        if (items.has(item)) {
            List<ItemModels.Part> parts = items.parts(id.replace("_wall_", "_"), false).stream().filter(part -> part.special() != null).toList();
            if (!parts.isEmpty()) return new Shape(List.of(), 0, parts.stream().map(part -> wall ? hung(part) : id.endsWith("golem_statue") ? upright(part) : part).toList(), facing(state));
        }
        return new Shape(List.of(), 0, List.of(), new Matrix4f());
    }

    /** How high a liquid is: the still one, each step of a flow, and what falls, which fills its place. */
    private static float depth(Map<String, String> state) {
        int level = level(state, "level");
        return level == 0 ? 14 : level < 8 ? (8 - level) * 16 / 9f : 16;
    }

    /** What stands on the floor as an item goes back to the wall. */
    private static ItemModels.Part hung(ItemModels.Part part) {
        JsonObject special = part.special().deepCopy();
        special.addProperty("wall", true);
        Matrix4f place = Specials.isHead(special) ? new Matrix4f().translation(0, 0.25f, -0.25f) : new Matrix4f().translation(0, -0.98f, -0.4375f);
        return new ItemModels.Part(part.model(), special, part.tints(), place.mul(part.place()));
    }

    /** As an item the statue is upside down, and each display turns it. */
    private static ItemModels.Part upright(ItemModels.Part part) {
        return new ItemModels.Part(part.model(), part.special(), part.tints(), new Matrix4f().translation(0.5f, 0, 0.5f).rotateY((float) Math.PI));
    }

    private static Matrix4f facing(Map<String, String> state) {
        int side = List.of("south", "west", "north", "east").indexOf(state.getOrDefault("facing", "south"));
        float turns = side > 0 ? side * 4 : 0;
        try {
            if (state.containsKey("rotation")) turns = Integer.parseInt(state.get("rotation")) & 15;
        } catch (NumberFormatException e) {
            throw new AssetException("Not a turn: " + state.get("rotation"));
        }
        return new Matrix4f().rotateY(-turns * (float) Math.PI / 8);
    }

    static Shape cube(Sprite sprite, int color, float height) {
        List<Face> faces = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            ItemModels.Side side = ItemModels.side(new Matrix4f().scale(1 / 16f), NAMES.get(i), new Vector3f(), new Vector3f(16, height, 16), new JsonObject());
            faces.add(new Face(sprite, color, 0, side, i == 1 && height < 16 ? -1 : i));
        }
        return new Shape(faces, 0, List.of(), new Matrix4f());
    }

    /** The colour that the code of Minecraft gives to a part of a block, in a mild place. */
    private int tint(String id, Map<String, String> state, int index) {
        switch (id) {
            case "redstone_wire" -> {
                float power = level(state, "power") / 15f;
                return Math.round((power > 0 ? power * 0.6f + 0.4f : 0.3f) * 255) << 16 | Math.round(Math.clamp(power * power * 0.7f - 0.5f, 0, 1) * 255) << 8
                        | Math.round(Math.clamp(power * power * 0.6f - 0.7f, 0, 1) * 255);
            }
            case "water_cauldron" -> {
                return WATER;
            }
            case "attached_melon_stem", "attached_pumpkin_stem" -> {
                return 0xE0C71C;
            }
            case "melon_stem", "pumpkin_stem" -> {
                int age = Math.min(7, level(state, "age"));
                return age * 32 << 16 | 255 - age * 8 << 8 | age * 4;
            }
            case "potted_fern", "sugar_cane", "pink_petals", "wildflowers" -> {
                return items.tint(tints("grass"), 0);
            }
            case "leaf_litter" -> {
                return items.tint(tints("dry_foliage"), 0);
            }
            default -> {
                if (!items.has("items/" + id + ".json")) return 0xFFFFFF;
                for (ItemModels.Part part : items.parts(id, false)) if (part.tints() != null && !part.tints().isEmpty()) return items.tint(part.tints(), index);
                return 0xFFFFFF;
            }
        }
    }

    private static JsonArray tints(String type) {
        return JsonParser.parseString("[{\"type\":\"" + type + "\",\"temperature\":0.5,\"downfall\":1}]").getAsJsonArray();
    }

    private static int level(Map<String, String> state, String name) {
        try {
            return Math.clamp(Integer.parseInt(state.getOrDefault(name, "0")), 0, 15);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
