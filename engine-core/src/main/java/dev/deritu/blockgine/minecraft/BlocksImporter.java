package dev.deritu.blockgine.minecraft;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import dev.deritu.blockgine.animation.AnimationClip;
import dev.deritu.blockgine.asset.AssetException;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.asset.ModelImporter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Models made of blocks and items of Minecraft. The file only has their names: the shapes and the images come from the Minecraft that is running.
 * {@code docs/MAKING_GAMES.md} explains the format. Without Minecraft each block is a grey box of the same size.
 */
public final class BlocksImporter implements ModelImporter {
    /** Where every single block is, as {@code minecraft:block/stone.blocks}. */
    public static final String NAMESPACE = "minecraft";
    private static final int MAX_FILE = 1 << 20, MAX_PARTS = 64, MAX_BLOCKS = 8192, MAX_CLIPS = 16, MAX_MIX = 64;
    private static final float MAX_PLACE = 256, MAX_SCALE = 16;
    /** Two blocks side by side only hide each other in the same grid, which has the pixels of a block. */
    private static final int GRID = 16;
    private static final Pattern FILE = Pattern.compile("block/([a-z0-9_]{1,64})\\.blocks");

    private final Supplier<MinecraftModels> minecraft;
    private MinecraftModels from;
    private BlockStates states;
    private int version;

    public BlocksImporter(Supplier<MinecraftModels> minecraft) {
        this.minecraft = minecraft;
    }

    @Override
    public List<String> extensions() {
        return List.of("blocks");
    }

    private static final Set<String> TALL = Set.of("tall_grass", "large_fern", "sunflower", "lilac", "rose_bush", "peony", "pitcher_plant", "tall_seagrass", "small_dripleaf");
    private static final Pattern LIT = Pattern.compile("(soul_|redstone_|copper_)?torch|(.*_)?lantern|glowstone|shroomlight|.*_froglight|end_rod|lava|(soul_)?fire|(soul_)?campfire|beacon|crying_obsidian|magma_block"),
            LIGHTS = Pattern.compile("redstone_lamp|.*copper_bulb|(.*_)?candle|.*candle_cake");

    /** The file of a single block, or null when the path is not of one. It stands on the origin, and what needs two places has both. */
    public static byte[] file(String path) {
        Matcher name = FILE.matcher(path);
        if (!name.matches()) return null;
        String id = name.group(1), first = "", second = "", extra = "";
        float x = -0.5f, y = 0, z = -0.5f;
        if (id.endsWith("_door") || TALL.contains(id)) {
            first = "half=lower";
            second = "half=upper";
            y = 1;
        } else if (id.endsWith("_bed")) {
            first = "part=foot,facing=north";
            second = "part=head,facing=north";
            z = -1.5f;
        } else if (id.endsWith("_fence") || id.endsWith("_pane") || id.endsWith("_bars") || id.equals("tripwire")) first = "east=true,west=true";
        else if (id.endsWith("_wall")) first = "east=low,west=low";
        else if (id.endsWith("_stairs")) first = "facing=north";
        else if (id.endsWith("campfire") || id.equals("redstone_torch")) first = "lit=true";
        else if (Set.of("vine", "glow_lichen", "sculk_vein", "resin_clump").contains(id)) first = "north=true";
        else if (Set.of("wheat", "carrots", "potatoes").contains(id)) first = "age=7";
        else if (Set.of("beetroots", "nether_wart", "sweet_berry_bush").contains(id)) first = "age=3";
        else if (Set.of("pink_petals", "wildflowers").contains(id)) first = "flower_amount=4";
        else if (id.equals("leaf_litter")) first = "segment_amount=4";
        if (glow(id, Map.of()) > 0) extra = ",\"glow\":0.8";
        String blocks = block(id, first, -0.5f, 0, -0.5f, extra) + (second.isEmpty() ? "" : "," + block(id, second, x, y, z, extra));
        return ("{\"blocks\":[" + blocks + "]}").getBytes(StandardCharsets.UTF_8);
    }

    /** How much a block shines by itself. Some only do it when they are lit. */
    static float glow(String id, Map<String, String> state) {
        boolean lit = LIT.matcher(id).matches() ? !"false".equals(state.get("lit")) : "true".equals(state.get("lit")) && LIGHTS.matcher(id).matches();
        return lit ? 0.8f : 0;
    }

    private static String block(String id, String state, float x, float y, float z, String extra) {
        return "{\"id\":\"" + id + "\",\"state\":\"" + state + "\",\"at\":[" + x + "," + y + "," + z + "]" + extra + "}";
    }

    /** One kind of block of an entry, or one item. */
    private record Kind(String id, Map<String, String> state, boolean item, int until) {}

    /** A line of the file: a box full of blocks. */
    private record Entry(List<Kind> kinds, Vector3f at, int[] size, Matrix4f place, boolean moved, float glow, int tint, String piece, int hidden) {}

    private record Place(int grid, int x, int y, int z) {}

    /** What is in a place. */
    private record Cell(Entry entry, Place place, Vector3f at, Kind kind, List<BlockStates.Shape> shapes) {}

    private record Closed(int sides, String id) {}

    @Override
    public synchronized ModelData load(String name, byte[] file, Siblings siblings) {
        MinecraftModels now = minecraft.get();
        if (states == null || from != now || version != now.version()) {
            version = now.version();
            states = new BlockStates(now);
        }
        from = now;
        if (file.length > MAX_FILE) throw new AssetException(name + ": the file is too large");
        try {
            return read(name, JsonParser.parseString(new String(file, StandardCharsets.UTF_8)).getAsJsonObject()).crisp();
        } catch (AssetException e) {
            throw new AssetException(name + ": " + e.getMessage(), e);
        } catch (RuntimeException | StackOverflowError e) {
            throw new AssetException(name + ": damaged file of blocks", e);
        }
    }

    private ModelData read(String name, JsonObject file) {
        ModelData model = new ModelData(name);
        JsonArray parts = ItemModels.array(file, "parts");
        if (file.has("blocks")) {
            JsonObject root = new JsonObject();
            root.addProperty("name", "root");
            root.add("blocks", file.get("blocks"));
            parts = new JsonArray();
            parts.add(root);
        }
        if (parts.isEmpty() || parts.size() > MAX_PARTS) throw new AssetException("wrong number of parts");
        List<Vector3f> pivots = new ArrayList<>();
        int blocks = 0, faces = 0;
        for (JsonElement element : parts) {
            JsonObject part = element.getAsJsonObject();
            String own = ItemModels.text(part, "name", "part " + pivots.size()), above = ItemModels.text(part, "parent", "");
            int parent = above.isEmpty() ? -1 : model.nodeIndex(above);
            if (!above.isEmpty() && parent < 0) throw new AssetException("the part " + above + " has to come before " + own);
            if (model.nodeIndex(own) >= 0) throw new AssetException("two parts are called " + own);
            Vector3f pivot = place(part, "pivot");
            model.nodes.add(new ModelData.Node(own, parent, parent < 0 ? new Vector3f(pivot) : new Vector3f(pivot).sub(pivots.get(parent)), new Quaternionf(), new Vector3f(1)));
            pivots.add(pivot);
            List<Entry> entries = new ArrayList<>();
            for (JsonElement entry : ItemModels.array(part, "blocks")) {
                Entry read = entry(entry.getAsJsonObject());
                blocks += read.size[0] * read.size[1] * read.size[2];
                if (blocks > MAX_BLOCKS) throw new AssetException("too many blocks");
                entries.add(read);
            }
            Matrix4f origin = new Matrix4f().translation(-pivot.x, -pivot.y, -pivot.z);
            if (from == MinecraftModels.NONE) for (Entry entry : entries) box(model, pivots.size() - 1, entry, origin);
            else {
                Mesh mesh = new Mesh();
                build(mesh, entries, origin, model.warnings);
                faces += mesh.quads();
                if (faces > Mesh.MAX_QUADS) throw new AssetException("too many faces");
                mesh.addTo(model, pivots.size() - 1);
            }
        }
        JsonArray clips = ItemModels.array(file, "clips");
        if (clips.size() > MAX_CLIPS) throw new AssetException("too many clips");
        for (JsonElement clip : clips) model.clips.add(clip(model, clip.getAsJsonObject()));
        return model;
    }

    private static Vector3f place(JsonObject from, String key) {
        Vector3f place = ItemModels.vector(from, key, 0);
        for (int i = 0; i < 3; i++) if (Math.abs(place.get(i)) > MAX_PLACE) throw new AssetException("something is too far");
        return place;
    }

    private static Entry entry(JsonObject json) {
        List<Kind> kinds = new ArrayList<>();
        JsonArray mix = ItemModels.array(json, "mix");
        if (!json.has("mix")) mix.add(json);
        if (mix.isEmpty() || mix.size() > MAX_MIX) throw new AssetException("wrong number of blocks in a mix");
        int until = 0;
        for (JsonElement element : mix) {
            JsonObject kind = element.getAsJsonObject();
            boolean item = kind.has("item");
            Map<String, String> state = new TreeMap<>();
            for (String property : ItemModels.text(kind, "state", "").split(",")) {
                int equals = property.indexOf('=');
                if (equals > 0) state.put(property.substring(0, equals).strip(), property.substring(equals + 1).strip());
                else if (!property.isBlank()) throw new AssetException("not a state: " + property);
            }
            until += Math.clamp(kind.has("weight") ? (int) ItemModels.number(kind.get("weight")) : 1, 1, 1000);
            kinds.add(new Kind(ItemModels.path(ItemModels.text(kind, item ? "item" : "id", "")), state, item, until));
        }
        Vector3f at = place(json, "at");
        int[] size = {1, 1, 1};
        if (json.has("size")) {
            float[] given = ItemModels.numbers(json.get("size"), 3);
            for (int i = 0; i < 3; i++) if ((size[i] = (int) given[i]) < 1 || size[i] > MAX_PLACE) throw new AssetException("wrong size of a box");
        }
        if ((long) size[0] * size[1] * size[2] > MAX_BLOCKS) throw new AssetException("too many blocks");
        float scale = json.has("scale") ? ItemModels.number(json.get("scale")) : 1;
        if (!(scale >= 0.01f && scale <= MAX_SCALE)) throw new AssetException("wrong scale");
        Vector3f turn = ItemModels.vector(json, "turn", 0).mul((float) Math.PI / 180), foot = new Vector3f(at).add(size[0] / 2f, 0, size[2] / 2f);
        int hidden = 0;
        for (JsonElement side : ItemModels.array(json, "hide")) {
            int index = BlockStates.NAMES.indexOf(side.getAsString());
            if (index < 0) throw new AssetException("unknown side " + side);
            hidden |= 1 << index;
        }
        return new Entry(kinds, at, size, new Matrix4f().translate(foot).rotateYXZ(turn.y, turn.x, turn.z).scale(scale).translate(-foot.x, -foot.y, -foot.z), scale != 1 || turn.lengthSquared() > 0,
                json.has("glow") ? Math.clamp(ItemModels.number(json.get("glow")), 0, 1) : 0, json.has("tint") ? color(json.get("tint").getAsString()) : -1, ItemModels.text(json, "piece", ""), hidden);
    }

    private static int color(String text) {
        try {
            return Integer.parseInt(text, 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            throw new AssetException("not a colour: " + text);
        }
    }

    private void build(Mesh mesh, List<Entry> entries, Matrix4f origin, List<String> warnings) {
        List<Cell> cells = new ArrayList<>();
        Map<Place, Closed> closed = new HashMap<>();
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            for (int x = 0; x < entry.size[0]; x++) for (int y = 0; y < entry.size[1]; y++) for (int z = 0; z < entry.size[2]; z++) {
                Vector3f at = new Vector3f(entry.at).add(x, y, z);
                Place place = new Place(entry.moved ? i + 1 : 0, Math.round(at.x * GRID), Math.round(at.y * GRID), Math.round(at.z * GRID));
                int chance = chance(place);
                Kind kind = kind(entry, chance);
                List<BlockStates.Shape> shapes = new ArrayList<>();
                int sides = 0;
                if (!kind.item) for (BlockStates.Choice choice : states.of(kind.id, kind.state, entry.tint, warnings)) {
                    BlockStates.Shape shape = choice.at(chance >>> 8);
                    shapes.add(shape);
                    sides |= shape.closed();
                }
                cells.add(new Cell(entry, place, at, kind, shapes));
                closed.merge(place, new Closed(sides, kind.id), (a, b) -> new Closed(a.sides | b.sides, b.id));
            }
        }
        for (Cell cell : cells) {
            Matrix4f to = new Matrix4f(origin).mul(cell.entry.place).translate(cell.at);
            if (cell.kind.item) item(mesh, cell, to, warnings);
            int hidden = cell.entry.hidden;
            for (int i = 0; i < 6; i++) {
                int[] side = BlockStates.SIDES[i];
                Closed next = closed.get(new Place(cell.place.grid, cell.place.x + side[0] * GRID, cell.place.y + side[1] * GRID, cell.place.z + side[2] * GRID));
                // The names of the sides go in pairs. Between two of glass there is nothing to see either.
                if (next != null && ((next.sides >> (i ^ 1) & 1) != 0 || next.id.equals(cell.kind.id) && clear(next.id))) hidden |= 1 << i;
            }
            for (BlockStates.Shape shape : cell.shapes) add(mesh, states, shape, to, hidden, cell.entry.glow, cell.entry.piece, warnings);
        }
    }

    /** A block without the faces of the {@code hidden} sides. {@code to} takes its place, from 0 to 1, to the one that it has. */
    static void add(Mesh mesh, BlockStates states, BlockStates.Shape shape, Matrix4f to, int hidden, float glow, String piece, List<String> warnings) {
        for (BlockStates.Face face : shape.faces()) {
            if (face.cull() >= 0 && (hidden >> face.cull() & 1) != 0) continue;
            mesh.glow = Math.max(glow, face.glow());
            ItemModels.Side s = face.side();
            float[] uv = s.uv();
            mesh.face(face.sprite(), face.color(), !face.sprite().opaque(), to.transformPosition(new Vector3f(s.a())), to.transformPosition(new Vector3f(s.b())),
                    to.transformPosition(new Vector3f(s.d())), uv[0], uv[1], uv[2], uv[3], to.transformDirection(new Vector3f(s.out())));
        }
        mesh.glow = glow;
        for (ItemModels.Part part : shape.specials()) {
            JsonObject special = part.special();
            if (!piece.isEmpty()) {
                special = special.deepCopy();
                special.addProperty("piece", piece);
            }
            // They turn around the middle of the block.
            Matrix4f place = new Matrix4f(to).translate(0.5f, 0, 0.5f).mul(shape.turn()).translate(-0.5f, 0, -0.5f);
            states.items.special(mesh, special, new Matrix4f(place).mul(part.place()), warnings);
        }
    }

    private void item(Mesh mesh, Cell cell, Matrix4f to, List<String> warnings) {
        mesh.glow = cell.entry.glow;
        JsonArray tints = null;
        if (cell.entry.tint >= 0) {
            JsonObject tint = new JsonObject();
            tint.addProperty("type", "constant");
            tint.add("value", new JsonPrimitive(cell.entry.tint));
            tints = new JsonArray();
            tints.add(tint);
        }
        try {
            states.items.add(mesh, cell.kind.id, false, tints, to, warnings);
        } catch (RuntimeException e) {
            warnings.add(cell.kind.id + ": " + e.getMessage());
        }
    }

    private static Kind kind(Entry entry, int chance) {
        int rest = Math.floorMod(chance, entry.kinds.getLast().until), k = 0;
        while (rest >= entry.kinds.get(k).until) k++;
        return entry.kinds.get(k);
    }

    /** A block of a file and the room that it takes, for whoever has to know what something is made of. */
    public record Placed(String id, Vector3f min, Vector3f max) {}

    /** The blocks of a file, the same that are seen, without the items. Nothing when it is damaged. */
    public static List<Placed> placed(byte[] file) {
        List<Placed> found = new ArrayList<>();
        try {
            JsonObject json = JsonParser.parseString(new String(file, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonArray parts = ItemModels.array(json, "parts");
            if (json.has("blocks")) {
                parts = new JsonArray();
                parts.add(json);
            }
            for (JsonElement part : parts) {
                for (JsonElement line : ItemModels.array(part.getAsJsonObject(), "blocks")) {
                    Entry entry = entry(line.getAsJsonObject());
                    for (int x = 0; x < entry.size[0]; x++) for (int y = 0; y < entry.size[1]; y++) for (int z = 0; z < entry.size[2]; z++) {
                        Vector3f at = new Vector3f(entry.at).add(x, y, z), min = new Vector3f(), max = new Vector3f();
                        Kind kind = kind(entry, chance(new Place(0, Math.round(at.x * GRID), Math.round(at.y * GRID), Math.round(at.z * GRID))));
                        if (kind.item || found.size() == MAX_BLOCKS) continue;
                        String type = kind.state.getOrDefault("type", "bottom");
                        entry.place.transformAab(new Vector3f(at).add(0, type.equals("top") ? 0.5f : 0, 0), new Vector3f(at).add(1, type.equals("bottom") ? tall(kind.id) : 1, 1), min, max);
                        found.add(new Placed(kind.id, min, max));
                    }
                }
            }
            return found;
        } catch (RuntimeException | StackOverflowError e) {
            return List.of();
        }
    }

    /** The highest that something can stand on it. */
    private static float tall(String id) {
        return id.endsWith("_slab") ? 0.5f : id.endsWith("carpet") || id.endsWith("_pressure_plate") ? 0.0625f : 1;
    }

    static boolean clear(String id) {
        return id.endsWith("glass") || Set.of("ice", "frosted_ice", "water", "lava").contains(id);
    }

    /** Always the same number for the same place. */
    private static int chance(Place place) {
        return chance(place.x, place.y, place.z);
    }

    static int chance(int x, int y, int z) {
        int mixed = x * 73_856_093 ^ y * 19_349_663 ^ z * 83_492_791;
        mixed = (mixed ^ mixed >>> 16) * 0x45D9F3B;
        return mixed ^ mixed >>> 13;
    }

    /** The stand-in of a line of the file: one box, flat for an item. */
    private static void box(ModelData model, int node, Entry entry, Matrix4f origin) {
        if (model.materials.isEmpty()) model.materials.add(new ModelData.Material("stand-in", 0.5f, 0.5f, 0.55f, 1, -1, 0, false, 0.9f, 0));
        Matrix4f place = new Matrix4f(origin).mul(entry.place).translate(entry.at);
        boolean flat = entry.kinds.getFirst().item;
        Vector3f from = new Vector3f(0, 0, flat ? 0.47f : 0), to = new Vector3f(entry.size[0], entry.size[1], flat ? 0.53f : entry.size[2]);
        if (entry.piece.equals("lid")) from.y = 0.6f;
        if (entry.piece.equals("base")) to.y = 0.6f;
        float[] positions = new float[72], normals = new float[72];
        int[] indices = new int[36];
        for (int i = 0; i < 6; i++) {
            ItemModels.Side side = ItemModels.side(place, BlockStates.NAMES.get(i), from, to, new JsonObject());
            Vector3f out = side.out().normalize(), last = new Vector3f(side.b()).add(side.d()).sub(side.a());
            Vector3f[] corners = {side.a(), side.b(), last, side.d()};
            for (int k = 0; k < 4; k++) {
                for (int axis = 0; axis < 3; axis++) {
                    positions[i * 12 + k * 3 + axis] = corners[k].get(axis);
                    normals[i * 12 + k * 3 + axis] = out.get(axis);
                }
            }
            for (int k = 0; k < 6; k++) indices[i * 6 + k] = i * 4 + new int[] {0, 1, 2, 0, 2, 3}[k];
        }
        model.primitives.add(new ModelData.Primitive(node, -1, 0, positions, normals, new float[48], indices, null, null));
    }

    /** A part that turns around the vertical and goes up and back, again and again. */
    private static AnimationClip clip(ModelData model, JsonObject json) {
        String part = ItemModels.text(json, "part", "");
        int node = model.nodeIndex(part);
        if (node < 0) throw new AssetException("a clip moves the part " + part + ", which is not there");
        float seconds = ItemModels.number(json.get("seconds")), turn = json.has("turn") ? ItemModels.number(json.get("turn")) : 0, rise = json.has("rise") ? ItemModels.number(json.get("rise")) : 0;
        if (!(seconds >= 0.05f && seconds <= 600) || Math.abs(turn) > 3600 || Math.abs(rise) > MAX_PLACE) throw new AssetException("wrong clip");
        // Less than half a turn from one key to the next, or it would go back.
        int keys = Math.max(2, (int) Math.ceil(Math.abs(turn) / 90)) + 1;
        float[] times = new float[keys], turns = new float[keys * 4];
        for (int i = 0; i < keys; i++) {
            times[i] = seconds * i / (keys - 1);
            double half = Math.toRadians(turn) * i / (keys - 1) / 2;
            turns[i * 4 + 1] = (float) Math.sin(half);
            turns[i * 4 + 3] = (float) Math.cos(half);
        }
        Vector3f at = model.nodes.get(node).translation();
        float[] places = {at.x, at.y, at.z, at.x, at.y + rise, at.z, at.x, at.y, at.z};
        return new AnimationClip(ItemModels.text(json, "name", "idle"), List.of(new AnimationClip.Channel(part, AnimationClip.Target.ROTATION, times, turns, false),
                new AnimationClip.Channel(part, AnimationClip.Target.TRANSLATION, new float[] {0, seconds / 2, seconds}, places, false)));
    }
}
