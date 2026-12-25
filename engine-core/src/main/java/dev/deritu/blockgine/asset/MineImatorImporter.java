package dev.deritu.blockgine.asset;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.deritu.blockgine.animation.AnimationClip;
import dev.deritu.blockgine.minecraft.MinecraftFiles;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Mine-imator models ({@code .mimodel}) and objects ({@code .miobject}), with the keyframe files ({@code .miframes}) that lie next to them: for
 * {@code hero.mimodel}, {@code hero.walk.miframes} is the animation {@code walk}. 16 units are one metre, Y is up and the front looks to +Z.
 * Keyframes are written with Z up, so their Y and Z change places here.
 *
 * <p>A part that bends is cut in two at its bend, and the half that moves hangs from a bone named after the part with {@code .bend}. The cut is
 * sharp, while Mine-imator rounds it.
 */
public final class MineImatorImporter implements ModelImporter {
    private static final float UNIT = 1 / 16f, MAX_TURN = 30;
    private static final int MAX_FILE = 32 << 20, MAX_PARTS = 1000, MAX_DEPTH = 64, MAX_SHAPES = 20_000, MAX_KEYS = 200_000, MAX_CLIPS = 64;
    private static final float DEFAULT_TEMPO = 24;
    private static final String ROOT = "*root";

    private final Supplier<? extends MinecraftFiles> minecraft;

    /** {@code minecraft} gives the textures that a model names as Minecraft does, such as {@code entity/pig/pig}. */
    public MineImatorImporter(Supplier<? extends MinecraftFiles> minecraft) {
        this.minecraft = minecraft;
    }

    @Override
    public List<String> extensions() {
        return List.of("mimodel", "miobject");
    }

    @Override
    public ModelData load(String name, byte[] file, Siblings siblings) {
        try {
            JsonObject root = parse(name, file);
            Reader reader = new Reader(name, siblings, minecraft.get());
            if (name.toLowerCase(java.util.Locale.ROOT).endsWith(".miobject")) reader.object(root);
            else reader.model(root);
            return reader.model;
        } catch (AssetException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new AssetException(ImportText.of(ImportText.DAMAGED, name + " (" + e.getMessage() + ")"), e);
        }
    }

    private static JsonObject parse(String name, byte[] file) {
        if (file.length > MAX_FILE) throw ImportText.error(ImportText.TOO_BIG, name);
        String text = new String(file, StandardCharsets.UTF_8);
        return JsonParser.parseString(text.startsWith("\uFEFF") ? text.substring(1) : text).getAsJsonObject();
    }

    /** What a part that bends needs to move its animation. */
    private record Bend(int node, String name, boolean[] inverted, float[] least, float[] most) {}

    /** The triangles of one material that follow one node. */
    private static final class Mesh {
        final List<float[]> corners = new ArrayList<>();
        final List<Integer> indices = new ArrayList<>();
    }

    private record Look(String texture, float width, float height) {}

    private static final class Reader {
        private final Siblings siblings;
        private final ModelData model;
        private final Map<String, Integer> materials = new HashMap<>();
        private final Map<Long, Mesh> meshes = new LinkedHashMap<>();
        private final Map<String, Bend> bends = new HashMap<>();
        private final Set<String> names = new HashSet<>();
        private int parts, shapes, keys;
        /** The name of the file without its folder and extension. */
        private final String base;
        private final MinecraftFiles files;

        Reader(String name, Siblings siblings, MinecraftFiles files) {
            this.siblings = siblings;
            this.files = files;
            this.model = new ModelData(name);
            String file = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf(':')) + 1);
            this.base = file.substring(0, Math.max(0, file.lastIndexOf('.')));
        }

        void model(JsonObject root) {
            geometry(root);
            clips(Map.of());
        }

        /**
         * An object points to a model among its resources and keeps keyframes in its timelines, by the number of the frame. Only objects with a model
         * file can be read: the characters of Minecraft that Mine-imator has built in are not in the file.
         */
        void object(JsonObject root) {
            Map<String, String> resources = new HashMap<>();
            for (JsonElement element : array(root, "resources")) {
                JsonObject resource = element.getAsJsonObject();
                resources.put(text(resource, "id"), text(resource, "filename"));
            }
            String template = null, file = null;
            for (JsonElement element : array(root, "templates")) {
                JsonObject each = element.getAsJsonObject();
                if (!each.has("model") || !each.get("model").isJsonPrimitive()) continue;
                String found = resources.getOrDefault(each.get("model").getAsString(), "");
                if (!found.toLowerCase(java.util.Locale.ROOT).endsWith(".mimodel")) continue;
                template = text(each, "id");
                file = found;
                break;
            }
            if (file == null) throw ImportText.error(ImportText.NO_MODEL_FILE, model.name);
            geometry(parse(model.name, siblings.read(file)));
            // The timeline of the whole object, and those of its parts.
            String whole = null;
            for (JsonElement element : array(root, "timelines")) {
                JsonObject timeline = element.getAsJsonObject();
                if (text(timeline, "temp").equals(template) && !text(timeline, "type").equals("bodypart")) whole = text(timeline, "id");
            }
            Map<String, TreeMap<Float, JsonObject>> tracks = new LinkedHashMap<>();
            for (JsonElement element : array(root, "timelines")) {
                JsonObject timeline = element.getAsJsonObject();
                String part;
                if (text(timeline, "id").equals(whole)) part = ROOT;
                else if (text(timeline, "part_of").equals(whole)) part = text(timeline, "model_part_name");
                else continue;
                if (part.isEmpty() || !timeline.has("keyframes") || !timeline.get("keyframes").isJsonObject()) continue;
                for (Map.Entry<String, JsonElement> key : timeline.getAsJsonObject("keyframes").entrySet()) {
                    tracks.computeIfAbsent(part, p -> new TreeMap<>()).put(Float.parseFloat(key.getKey()), key.getValue().getAsJsonObject());
                }
            }
            clips(tracks.isEmpty() ? Map.of() : Map.of("animation", clip("animation", tracks, number(root, "tempo", DEFAULT_TEMPO), 0)));
        }

        // ---- Shapes ----

        private void geometry(JsonObject root) {
            model.nodes.add(new ModelData.Node(ROOT, -1, new Vector3f(), new Quaternionf(), new Vector3f(1)));
            Look look = look(root, new Look("", 64, 64));
            for (JsonElement part : array(root, "parts")) part(part.getAsJsonObject(), 0, new Vector3f(), look, 0);
            meshes.forEach((key, mesh) -> model.primitives.add(primitive((int) (key >> 32), (int) (long) key, mesh)));
            if (model.primitives.isEmpty()) throw ImportText.error(ImportText.EMPTY, model.name);
            model.crisp();
        }

        private Look look(JsonObject from, Look inherited) {
            String texture = from.has("texture") ? text(from, "texture") : inherited.texture();
            if (!from.has("texture_size")) return new Look(texture, inherited.width(), inherited.height());
            JsonArray size = from.getAsJsonArray("texture_size");
            float width = size.get(0).getAsFloat(), height = size.get(1).getAsFloat();
            if (!(width >= 1 && height >= 1 && width <= 8192 && height <= 8192)) throw ImportText.error(ImportText.TEXTURE_SIZE, model.name);
            return new Look(texture, width, height);
        }

        /** {@code offset} is where the pivot of the node {@code parent} is, from the pivot of the part that has it. */
        private void part(JsonObject part, int parent, Vector3f offset, Look inherited, int depth) {
            if (part.has("visible") && !part.get("visible").getAsBoolean()) return;
            if (++parts > MAX_PARTS || depth > MAX_DEPTH) throw ImportText.error(ImportText.TOO_BIG, model.name);
            String name = text(part, "name");
            if (name.isEmpty()) name = "part";
            String unique = name;
            for (int i = 2; !names.add(unique); i++) unique = name + "_" + i;
            Look look = look(part, inherited);
            Vector3f position = vector(part, "position", 0).sub(offset);
            model.nodes.add(new ModelData.Node(unique, parent, position.mul(UNIT), euler(vector(part, "rotation", 0)), vector(part, "scale", 1)));
            int node = model.nodes.size() - 1, moving = -1, axis = -1;
            float at = 0;
            boolean above = false;
            Vector3f pivot = new Vector3f();
            if (part.has("bend")) {
                JsonObject bend = part.getAsJsonObject("bend");
                String side = text(bend, "part");
                axis = switch (side) {
                    case "right", "left" -> 0;
                    case "upper", "lower" -> 1;
                    case "front", "back" -> 2;
                    default -> -1;
                };
                if (axis >= 0) {
                    above = side.equals("left") || side.equals("upper") || side.equals("front");
                    at = number(bend, "offset", 0);
                    pivot.setComponent(axis, at);
                    moving = model.nodes.size();
                    Vector3f rest = vector(bend, "angle", 0, axis);
                    Bend made = bend(bend, moving, unique + ".bend");
                    bends.put(unique, made);
                    model.nodes.add(new ModelData.Node(made.name(), node, new Vector3f(pivot).mul(UNIT), turn(made, rest.x, rest.y, rest.z), new Vector3f(1)));
                }
            }
            for (JsonElement shape : array(part, "shapes")) shape(shape.getAsJsonObject(), look, node, moving, axis, at, above);
            for (JsonElement element : array(part, "parts")) {
                JsonObject child = element.getAsJsonObject();
                boolean bent = moving >= 0 && (vector(child, "position", 0).get(axis) - at) * (above ? 1 : -1) > 0;
                part(child, bent ? moving : node, bent ? pivot : new Vector3f(), look, depth + 1);
            }
        }

        /** The names of the axes of a bend are those of the file, with Y up. */
        private Bend bend(JsonObject bend, int node, String name) {
            boolean[] inverted = new boolean[3];
            float[] least = {-180, -180, -180}, most = {180, 180, 180};
            List<Integer> axes = new ArrayList<>();
            if (bend.has("axis")) for (JsonElement axis : list(bend.get("axis"))) axes.add(Math.max(0, "xyz".indexOf(axis.getAsString())));
            if (axes.isEmpty()) axes.add(0);
            boolean forward = text(bend, "direction").equals("forward"), backward = text(bend, "direction").equals("backward");
            for (int i = 0; i < axes.size(); i++) {
                int axis = axes.get(i);
                if (forward || backward) least[axis] = 0;
                if (bend.has("direction_min")) least[axis] = pick(bend.get("direction_min"), i).getAsFloat();
                if (bend.has("direction_max")) most[axis] = pick(bend.get("direction_max"), i).getAsFloat();
                inverted[axis] = forward ^ (bend.has("invert") && pick(bend.get("invert"), i).getAsBoolean());
            }
            return new Bend(node, name, inverted, least, most);
        }

        private static JsonArray list(JsonElement element) {
            if (element.isJsonArray()) return element.getAsJsonArray();
            JsonArray one = new JsonArray();
            one.add(element);
            return one;
        }

        private static JsonElement pick(JsonElement element, int index) {
            JsonArray all = list(element);
            return all.get(Math.min(index, all.size() - 1));
        }

        /** The fixed angle of a bend, which is one number for each of its axes. */
        private static Vector3f vector(JsonObject bend, String key, float fallback, int axis) {
            Vector3f out = new Vector3f(fallback);
            if (bend.has(key)) out.x = pick(bend.get(key), 0).getAsFloat();
            return out;
        }

        private static Quaternionf turn(Bend bend, float x, float y, float z) {
            float[] angles = {x, y, z};
            for (int i = 0; i < 3; i++) {
                angles[i] = Math.clamp(angles[i], bend.least()[i], Math.max(bend.least()[i], bend.most()[i]));
                if (bend.inverted()[i]) angles[i] = -angles[i];
            }
            return euler(new Vector3f(angles[0], angles[1], angles[2]));
        }

        private void shape(JsonObject shape, Look inherited, int node, int moving, int axis, float at, boolean above) {
            if (shape.has("visible") && !shape.get("visible").getAsBoolean()) return;
            if (++shapes > MAX_SHAPES) throw ImportText.error(ImportText.TOO_BIG, model.name);
            String type = text(shape, "type");
            if (!type.equals("block") && !type.equals("plane")) {
                warn(ImportText.SKIPPED, model.name + " (" + type + ")");
                return;
            }
            Look look = look(shape, inherited);
            Vector3f from = vector(shape, "from", 0), to = vector(shape, "to", 0);
            float x0 = Math.min(from.x, to.x), x1 = Math.max(from.x, to.x), y0 = Math.min(from.y, to.y), y1 = Math.max(from.y, to.y);
            float z0 = Math.min(from.z, to.z), z1 = Math.max(from.z, to.z), w = x1 - x0, h = y1 - y0, d = z1 - z0;
            float grow = number(shape, "inflate", 0);
            boolean plane = type.equals("plane"), mirrored = flag(shape, "texture_mirror"), inside = flag(shape, "invert");
            x0 -= grow;
            x1 += grow;
            y0 -= grow;
            y1 += grow;
            if (!plane) {
                z0 -= grow;
                z1 += grow;
            }
            JsonArray uv = shape.getAsJsonArray("uv");
            // The corner of the picture of the front face. The other faces lie around it as in the skin of a Minecraft player.
            float u = uv.get(0).getAsFloat(), v = uv.get(1).getAsFloat();
            Matrix4f matrix = new Matrix4f().translate(vector(shape, "position", 0)).rotate(euler(vector(shape, "rotation", 0))).scale(vector(shape, "scale", 1));
            Cut cut = new Cut(node, moving, axis, at, above, material(look.texture()), look, matrix, inside, mirrored);
            if (plane) {
                face(cut, u, v, w, h, false, x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1);
                if (!flag(shape, "hide_back")) face(cut, u, v, w, h, true, x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0);
                return;
            }
            face(cut, u, v, w, h, false, x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1);
            face(cut, u + w + d, v, w, h, false, x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0);
            face(cut, mirrored ? u - d : u + w, v, d, h, false, x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0);
            face(cut, mirrored ? u + w : u - d, v, d, h, false, x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1);
            face(cut, u, v - d, w, d, false, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
            face(cut, u + w, v - d, w, d, false, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1);
        }

        private record Cut(int node, int moving, int axis, float at, boolean above, int material, Look look, Matrix4f matrix, boolean inside, boolean mirrored) {}

        /**
         * One face, with its corners in the order top left, bottom left, bottom right and top right as seen from outside, and its rectangle of the
         * picture. {@code flipped} shows the picture the other way round, as the back of a plane does. A part that bends cuts the face in two.
         */
        private void face(Cut cut, float u, float v, float width, float height, boolean flipped, float... p) {
            // Nothing to see in a face without a size.
            Vector3f first = new Vector3f(p[0], p[1], p[2]), side = new Vector3f(p[3], p[4], p[5]).sub(first), other = new Vector3f(p[9], p[10], p[11]).sub(first);
            if (side.lengthSquared() < 1e-6f || other.lengthSquared() < 1e-6f) return;
            float left = u / cut.look().width(), right = (u + width) / cut.look().width(), top = v / cut.look().height(), bottom = (v + height) / cut.look().height();
            if (cut.mirrored() ^ flipped) {
                float swap = left;
                left = right;
                right = swap;
            }
            float[][] uvs = {{left, top}, {left, bottom}, {right, bottom}, {right, top}};
            List<float[]> corners = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                Vector3f at = cut.matrix().transformPosition(new Vector3f(p[i * 3], p[i * 3 + 1], p[i * 3 + 2]));
                corners.add(new float[] {at.x, at.y, at.z, uvs[i][0], uvs[i][1]});
            }
            Vector3f a = point(corners.get(0)), normal = point(corners.get(1)).sub(a).cross(point(corners.get(2)).sub(a));
            if (normal.lengthSquared() < 1e-10f) return;
            normal.normalize();
            if (cut.inside()) {
                normal.negate();
                java.util.Collections.reverse(corners);
            }
            if (cut.moving() < 0) {
                add(cut.node(), cut.material(), corners, normal, 0, 0);
                return;
            }
            float sign = cut.above() ? 1 : -1;
            add(cut.node(), cut.material(), clip(corners, cut.axis(), cut.at(), -sign), normal, 0, 0);
            add(cut.moving(), cut.material(), clip(corners, cut.axis(), cut.at(), sign), normal, cut.axis(), cut.at());
        }

        private static Vector3f point(float[] corner) {
            return new Vector3f(corner[0], corner[1], corner[2]);
        }

        /** What is left of a polygon on the side of the plane where {@code (place - at) * sign} is positive. */
        private static List<float[]> clip(List<float[]> corners, int axis, float at, float sign) {
            List<float[]> out = new ArrayList<>();
            for (int i = 0; i < corners.size(); i++) {
                float[] a = corners.get(i), b = corners.get((i + 1) % corners.size());
                float da = (a[axis] - at) * sign, db = (b[axis] - at) * sign;
                if (da >= -1e-5f) out.add(a);
                if (da > 1e-5f && db < -1e-5f || da < -1e-5f && db > 1e-5f) {
                    float t = da / (da - db);
                    float[] between = new float[5];
                    for (int k = 0; k < 5; k++) between[k] = a[k] + (b[k] - a[k]) * t;
                    out.add(between);
                }
            }
            // A side that only touches the plane leaves nothing.
            return out.stream().anyMatch(c -> (c[axis] - at) * sign > 1e-4f) ? out : List.of();
        }

        private void add(int node, int material, List<float[]> corners, Vector3f normal, int axis, float at) {
            if (corners.size() < 3) return;
            Mesh mesh = meshes.computeIfAbsent((long) node << 32 | material, key -> new Mesh());
            int first = mesh.corners.size();
            for (float[] corner : corners) {
                float[] out = {corner[0], corner[1], corner[2], normal.x, normal.y, normal.z, corner[3], corner[4]};
                out[axis] -= at;
                for (int i = 0; i < 3; i++) out[i] *= UNIT;
                mesh.corners.add(out);
            }
            for (int i = 2; i < corners.size(); i++) {
                mesh.indices.add(first);
                mesh.indices.add(first + i - 1);
                mesh.indices.add(first + i);
            }
        }

        private static ModelData.Primitive primitive(int node, int material, Mesh mesh) {
            int count = mesh.corners.size();
            float[] positions = new float[count * 3], normals = new float[count * 3], uvs = new float[count * 2];
            for (int i = 0; i < count; i++) {
                float[] corner = mesh.corners.get(i);
                System.arraycopy(corner, 0, positions, i * 3, 3);
                System.arraycopy(corner, 3, normals, i * 3, 3);
                System.arraycopy(corner, 6, uvs, i * 2, 2);
            }
            return new ModelData.Primitive(node, -1, material, positions, normals, uvs, mesh.indices.stream().mapToInt(Integer::intValue).toArray(), null, null);
        }

        private int material(String texture) {
            Integer known = materials.get(texture);
            if (known != null) return known;
            byte[] image = texture.isEmpty() ? null : image(texture);
            int index = -1;
            if (image != null) {
                model.add(new ModelData.Texture(texture, image));
                index = model.textures.size() - 1;
            } else if (!texture.isEmpty()) {
                warn(ImportText.MISSING_TEXTURE, model.name + " (" + texture + ")");
            }
            model.materials.add(new ModelData.Material(texture.isEmpty() ? "untextured" : texture, 1, 1, 1, 1, index, 0, false));
            materials.put(texture, model.materials.size() - 1);
            return model.materials.size() - 1;
        }

        /** The file next to the model, or else the texture of Minecraft with that name. */
        private byte[] image(String texture) {
            String path = texture.replace('\\', '/'), file = path.toLowerCase(java.util.Locale.ROOT).endsWith(".png") ? path : path + ".png";
            for (String each : new String[] {file, file.substring(file.lastIndexOf('/') + 1)}) {
                try {
                    return siblings.read(each);
                } catch (AssetException e) {
                    // The next place.
                }
            }
            return file.contains("..") ? null : files.read("textures/" + file);
        }

        // ---- Animations ----

        /** Adds {@code ready} and one clip for each file {@code <name of the model>.<clip>.miframes}, or {@code <name>.miframes}. */
        private void clips(Map<String, AnimationClip> ready) {
            model.clips.addAll(ready.values());
            String prefix = base + ".";
            for (String file : siblings.list().stream().sorted().toList()) {
                if (!file.endsWith(".miframes") || file.indexOf('/') >= 0 || !(file.startsWith(prefix) || file.equals(base + ".miframes"))) continue;
                String name = file.length() > prefix.length() + 8 ? file.substring(prefix.length(), file.length() - 9) : "animation";
                if (model.clip(name) != null) continue;
                if (model.clips.size() >= MAX_CLIPS) break;
                JsonObject root = parse(model.name, siblings.read(file));
                Map<String, TreeMap<Float, JsonObject>> tracks = new LinkedHashMap<>();
                for (JsonElement element : array(root, "keyframes")) {
                    JsonObject key = element.getAsJsonObject();
                    String part = text(key, "part_name");
                    tracks.computeIfAbsent(part.isEmpty() ? ROOT : part, p -> new TreeMap<>())
                            .put(number(key, "position", 0), key.has("values") ? key.getAsJsonObject("values") : new JsonObject());
                }
                model.clips.add(clip(name, tracks, number(root, "tempo", DEFAULT_TEMPO), number(root, "length", 0)));
            }
        }

        /** The tracks have, for each part, the values of its keyframes by frame. A value that a keyframe does not write is the one at rest. */
        private AnimationClip clip(String name, Map<String, TreeMap<Float, JsonObject>> tracks, float tempo, float length) {
            if (!(tempo >= 1 && tempo <= 1000)) tempo = DEFAULT_TEMPO;
            List<AnimationClip.Channel> channels = new ArrayList<>();
            for (Map.Entry<String, TreeMap<Float, JsonObject>> track : tracks.entrySet()) {
                String part = track.getKey();
                int node = model.nodeIndex(part);
                if (node < 0) {
                    warn(ImportText.NO_PART, model.name + " (" + name + ": " + part + ")");
                    continue;
                }
                ModelData.Node rest = model.nodes.get(node);
                TreeMap<Float, JsonObject> frames = track.getValue();
                if (length > frames.lastKey() && length < 100_000) frames.put(length, frames.lastEntry().getValue());
                if (uses(frames, "POS_", 0)) {
                    channels.add(channel(rest.name(), AnimationClip.Target.TRANSLATION, frames, tempo, "POS_", 0, (x, y, z) -> {
                        Vector3f at = new Vector3f(x, y, z).mul(UNIT).add(rest.translation());
                        return new float[] {at.x, at.y, at.z};
                    }));
                }
                if (uses(frames, "ROT_", 0)) {
                    channels.add(channel(rest.name(), AnimationClip.Target.ROTATION, frames, tempo, "ROT_", 0, (x, y, z) -> {
                        Quaternionf q = new Quaternionf(rest.rotation()).mul(euler(new Vector3f(x, y, z)));
                        return new float[] {q.x, q.y, q.z, q.w};
                    }));
                }
                if (uses(frames, "SCA_", 1)) {
                    channels.add(channel(rest.name(), AnimationClip.Target.SCALE, frames, tempo, "SCA_", 1,
                            (x, y, z) -> new float[] {x * rest.scale().x, y * rest.scale().y, z * rest.scale().z}));
                }
                Bend bend = bends.get(part);
                if (bend != null && uses(frames, "BEND_ANGLE_", 0)) {
                    channels.add(channel(bend.name(), AnimationClip.Target.ROTATION, frames, tempo, "BEND_ANGLE_", 0, (x, y, z) -> {
                        Quaternionf q = turn(bend, x, y, z);
                        return new float[] {q.x, q.y, q.z, q.w};
                    }));
                }
            }
            return new AnimationClip(name, channels);
        }

        private static boolean uses(TreeMap<Float, JsonObject> frames, String prefix, float rest) {
            return frames.values().stream().anyMatch(values -> !three(values, prefix, rest).equals(new Vector3f(rest)));
        }

        /** The values of a keyframe in the axes of the engine: Mine-imator writes its keyframes with Z up. */
        private static Vector3f three(JsonObject values, String prefix, float rest) {
            return new Vector3f(number(values, prefix + "X", rest), number(values, prefix + "Z", rest), number(values, prefix + "Y", rest));
        }

        @FunctionalInterface
        private interface Value {
            float[] of(float x, float y, float z);
        }

        private AnimationClip.Channel channel(String node, AnimationClip.Target target, TreeMap<Float, JsonObject> frames, float tempo, String prefix, float rest, Value value) {
            List<Float> times = new ArrayList<>();
            List<float[]> values = new ArrayList<>();
            var all = new ArrayList<>(frames.entrySet());
            for (int i = 0; i < all.size(); i++) {
                float frame = all.get(i).getKey();
                Vector3f from = three(all.get(i).getValue(), prefix, rest);
                times.add(frame / tempo);
                values.add(value.of(from.x, from.y, from.z));
                if (i + 1 == all.size()) break;
                float end = all.get(i + 1).getKey();
                Vector3f to = three(all.get(i + 1).getValue(), prefix, rest);
                String transition = all.get(i).getValue().has("TRANSITION") ? text(all.get(i).getValue(), "TRANSITION") : "linear";
                int pieces = 1;
                if (transition.equals("instant")) {
                    times.add(end / tempo - 1e-4f);
                    values.add(value.of(from.x, from.y, from.z));
                } else {
                    // A turn goes through the numbers, so that 360 degrees are a whole one.
                    float turned = prefix.startsWith("POS") || prefix.startsWith("SCA") ? 0
                            : Math.max(Math.abs(to.x - from.x), Math.max(Math.abs(to.y - from.y), Math.abs(to.z - from.z)));
                    pieces = Math.max(1, (int) Math.ceil(Math.min(turned / MAX_TURN, MAX_KEYS)));
                    if (!transition.equals("linear")) pieces = Math.max(pieces, (int) Math.ceil(Math.min((end - frame) / tempo * 30, MAX_KEYS)));
                }
                keys += pieces + 1;
                if (keys > MAX_KEYS) throw ImportText.error(ImportText.TOO_LONG, model.name);
                for (int k = 1; k < pieces; k++) {
                    float t = (float) k / pieces, how = MineImatorEase.at(transition, t);
                    Vector3f at = new Vector3f(from).lerp(to, how);
                    times.add((frame + (end - frame) * t) / tempo);
                    values.add(value.of(at.x, at.y, at.z));
                }
            }
            int width = values.getFirst().length;
            float[] when = new float[times.size()], out = new float[times.size() * width];
            for (int i = 0; i < when.length; i++) {
                when[i] = times.get(i);
                System.arraycopy(values.get(i), 0, out, i * width, width);
            }
            return new AnimationClip.Channel(node, target, when, out, false);
        }

        private void warn(String text, String detail) {
            String warning = ImportText.of(text, detail);
            if (!model.warnings.contains(warning)) model.warnings.add(warning);
        }

        /** Z first, then X, then Y. */
        private static Quaternionf euler(Vector3f degrees) {
            return new Quaternionf().rotationYXZ((float) Math.toRadians(degrees.y), (float) Math.toRadians(degrees.x), (float) Math.toRadians(degrees.z));
        }

        private static Vector3f vector(JsonObject object, String key, float fallback) {
            if (!object.has(key) || !object.get(key).isJsonArray()) return new Vector3f(fallback);
            JsonArray v = object.getAsJsonArray(key);
            return new Vector3f(v.get(0).getAsFloat(), v.get(1).getAsFloat(), v.get(2).getAsFloat());
        }

        private static float number(JsonObject object, String key, float fallback) {
            if (!object.has(key) || !object.get(key).isJsonPrimitive()) return fallback;
            float value = object.get(key).getAsFloat();
            return Float.isFinite(value) ? value : fallback;
        }

        private static boolean flag(JsonObject object, String key) {
            return object.has(key) && object.get(key).getAsBoolean();
        }

        private static String text(JsonObject object, String key) {
            return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsString() : "";
        }

        private static JsonArray array(JsonObject object, String key) {
            return object.has(key) && object.get(key).isJsonArray() ? object.getAsJsonArray(key) : new JsonArray();
        }
    }
}
