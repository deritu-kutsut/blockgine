package dev.deritu.blockgine.asset;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.deritu.blockgine.animation.AnimationClip;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Blockbench projects (.bbmodel): cubes, meshes, groups as bones, embedded textures and keyframe animations. 16 units are one metre. */
public final class BlockbenchImporter implements ModelImporter {
    private static final float UNIT = 1 / 16f;
    /** The longest side of an image that is not the colour. */
    private static final int MAX_MAP = 2048;
    private static final int MAX_CORNERS = 2_000_000, MAX_KEYS = 20_000;
    /** A turn between two keys is cut into steps of this many degrees at most, or a whole turn would not move. */
    private static final float MAX_TURN = 30;

    @Override
    public List<String> extensions() {
        return List.of("bbmodel");
    }

    @Override
    public ModelData load(String name, byte[] file, Siblings siblings) {
        try {
            return new Reader(name, JsonParser.parseString(new String(file, StandardCharsets.UTF_8)).getAsJsonObject(), siblings).read();
        } catch (AssetException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new AssetException(ImportText.of(ImportText.DAMAGED, name + " (" + e.getMessage() + ")"), e);
        }
    }

    private static final class Part {
        final List<Float> positions = new ArrayList<>(), normals = new ArrayList<>(), uvs = new ArrayList<>();
        final List<Integer> indices = new ArrayList<>();
    }

    private static final class Reader {
        private static final int DISABLED = -2;
        private final ModelData model;
        private final JsonObject root;
        private final Map<String, JsonObject> elements = new HashMap<>();
        private final Map<String, JsonObject> groups = new HashMap<>();
        /** The uuid of each group by the name that its bone got. */
        private final Map<String, String> boneNames = new HashMap<>();
        private final List<float[]> textureSizes = new ArrayList<>();
        private final Map<Integer, Integer> materials = new HashMap<>();
        private final java.util.Set<String> names = new java.util.HashSet<>();
        private final Map<String, Integer> boneNodes = new HashMap<>();

        private final Siblings siblings;
        private int corners;

        Reader(String name, JsonObject root, Siblings siblings) {
            this.siblings = siblings;
            this.model = new ModelData(name);
            this.root = root;
        }

        ModelData read() {
            float width = 16, height = 16;
            if (root.has("resolution")) {
                width = root.getAsJsonObject("resolution").get("width").getAsFloat();
                height = root.getAsJsonObject("resolution").get("height").getAsFloat();
            }
            for (JsonElement element : array(root, "textures")) {
                JsonObject texture = element.getAsJsonObject();
                String source = texture.has("source") ? texture.get("source").getAsString() : "";
                model.add(new ModelData.Texture(texture.has("name") ? texture.get("name").getAsString() : "texture",
                        source.startsWith("data:") ? Base64.getDecoder().decode(source.substring(source.indexOf(',') + 1)) : beside(texture)));
                textureSizes.add(new float[] {number(texture, "uv_width", width), number(texture, "uv_height", height)});
            }
            if (textureSizes.isEmpty()) textureSizes.add(new float[] {width, height});
            for (JsonElement element : array(root, "elements")) elements.put(element.getAsJsonObject().get("uuid").getAsString(), element.getAsJsonObject());
            // Blockbench 5 keeps the group data in its own list; older files store it inside the outliner.
            for (JsonElement element : array(root, "groups")) groups.put(element.getAsJsonObject().get("uuid").getAsString(), element.getAsJsonObject());
            model.nodes.add(new ModelData.Node("root", -1, new Vector3f(), new Quaternionf(), new Vector3f(1)));
            names.add("root");
            readChildren(array(root, "outliner"), 0, new Vector3f());
            readClips();
            if (model.primitives.isEmpty()) throw ImportText.error(ImportText.EMPTY, model.name);
            return model;
        }

        /** A texture that is not inside the project, when its file is next to it. */
        private byte[] beside(JsonObject texture) {
            String path = text(texture, "relative_path").replace('\\', '/');
            for (String each : new String[] {path.startsWith("./") ? path.substring(2) : path, text(texture, "name")}) {
                if (each.isEmpty()) continue;
                try {
                    return siblings.read(each);
                } catch (AssetException e) {
                    // The next name, or the advice to embed it.
                }
            }
            throw ImportText.error(ImportText.EMBED, model.name);
        }

        /** Animations find their bones by name, so two groups cannot have the same one. */
        private String unique(String wanted) {
            String name = wanted;
            for (int i = 2; !names.add(name); i++) name = wanted + "_" + i;
            return name;
        }

        private void readChildren(JsonArray children, int node, Vector3f pivot) {
            Map<Integer, Part> parts = new LinkedHashMap<>();
            for (JsonElement child : children) {
                if (child.isJsonPrimitive()) {
                    JsonObject cube = elements.get(child.getAsString());
                    if (cube != null) readElement(cube, pivot, parts);
                    continue;
                }
                JsonObject outline = child.getAsJsonObject();
                JsonObject group = groups.getOrDefault(outline.get("uuid").getAsString(), outline);
                if (hidden(group)) continue;
                Vector3f origin = vector(group, "origin", 0);
                String name = unique(group.has("name") ? group.get("name").getAsString() : "group");
                boneNodes.put(outline.get("uuid").getAsString(), model.nodes.size());
                boneNames.put(name, outline.get("uuid").getAsString());
                model.nodes.add(new ModelData.Node(name, node, new Vector3f(origin).sub(pivot).mul(UNIT), euler(vector(group, "rotation", 0)), new Vector3f(1)));
                readChildren(array(outline, "children"), model.nodes.size() - 1, origin);
            }
            parts.forEach((texture, part) -> model.primitives.add(bumpy(new ModelData.Primitive(node, -1, material(texture),
                    floats(part.positions), floats(part.normals), floats(part.uvs), part.indices.stream().mapToInt(Integer::intValue).toArray(), null, null))));
        }

        private int material(int texture) {
            return materials.computeIfAbsent(texture, key -> {
                ModelData.Maps maps = key < 0 ? null : maps(key);
                if (maps != null) {
                    float full = maps.surface() < 0 ? 0 : 1;
                    model.materials.add(new ModelData.Material(model.textures.get(key).name(), 1, 1, 1, 1, key, 0, true, full == 0 ? 0.5f : 1, full, 0, maps));
                    return model.materials.size() - 1;
                }
                model.materials.add(new ModelData.Material(key < 0 ? "untextured" : model.textures.get(key).name(), 1, 1, 1, 1, key, 0, true));
                return model.materials.size() - 1;
            });
        }

        /**
         * The images that share a material with that one. Blockbench keeps metal in the red of one of them, how much of the colour is light in its
         * green, and roughness in its blue, as Minecraft Bedrock does.
         */
        private ModelData.Maps maps(int texture) {
            JsonArray all = array(root, "textures");
            String group = text(all.get(texture).getAsJsonObject(), "group");
            boolean material = false;
            for (JsonElement each : array(root, "texture_groups")) {
                JsonObject one = each.getAsJsonObject();
                material |= !group.isEmpty() && text(one, "uuid").equals(group) && one.has("is_material") && one.get("is_material").getAsBoolean();
            }
            if (!material || !channel(all, texture).equals("color")) return null;
            int normal = -1, surface = -1, emissive = -1;
            for (int i = 0; i < all.size(); i++) {
                if (i == texture || !text(all.get(i).getAsJsonObject(), "group").equals(group)) continue;
                try {
                    switch (channel(all, i)) {
                        case "normal" -> {
                            limited(i);
                            normal = i;
                        }
                        case "mer" -> {
                            var values = limited(i);
                            int width = values.getWidth(), height = values.getHeight();
                            int[] pixels = Images.numbers(values), rough = new int[pixels.length], light = new int[pixels.length];
                            var color = limited(texture);
                            boolean shines = false;
                            for (int p = 0; p < pixels.length; p++) {
                                int metal = pixels[p] >> 16 & 255, glow = pixels[p] >> 8 & 255;
                                rough[p] = 0xFF000000 | (pixels[p] & 255) << 8 | metal;
                                if (glow == 0) {
                                    light[p] = 0xFF000000;
                                    continue;
                                }
                                shines = true;
                                int of = color.getRGB((int) ((p % width + 0.5f) / width * color.getWidth()), (int) ((p / width + 0.5f) / height * color.getHeight()));
                                // The pixels of a picture are not in proportion to its light.
                                double part = Math.pow(glow / 255.0, 1 / 2.2);
                                light[p] = 0xFF000000 | (int) Math.round((of >> 16 & 255) * part) << 16 | (int) Math.round((of >> 8 & 255) * part) << 8 | (int) Math.round((of & 255) * part);
                            }
                            surface = made("surface", width, height, rough);
                            if (shines) emissive = made("light", width, height, light);
                        }
                        case "height" -> model.warnings.add(ImportText.of(ImportText.IMAGE, model.name + " (height: save it as a normal map)"));
                        default -> { }
                    }
                } catch (java.io.IOException e) {
                    model.warnings.add(ImportText.of(ImportText.IMAGE, model.name + " (" + model.textures.get(i).name() + ": " + e.getMessage() + ")"));
                }
            }
            return normal < 0 && surface < 0 && emissive < 0 ? null : new ModelData.Maps(normal, 1, surface, emissive, 1, 1, 1);
        }

        private java.awt.image.BufferedImage limited(int texture) throws java.io.IOException {
            return Images.read(model.textures.get(texture).bytes(), MAX_MAP, 0);
        }

        private int made(String name, int width, int height, int[] pixels) throws java.io.IOException {
            model.add(new ModelData.Texture(name, Images.png(width, height, pixels)));
            return model.textures.size() - 1;
        }

        private static String channel(JsonArray textures, int index) {
            String channel = text(textures.get(index).getAsJsonObject(), "pbr_channel");
            return channel.isEmpty() ? "color" : channel;
        }

        private static String text(JsonObject object, String key) {
            return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsString() : "";
        }

        /** With a normal map the vertices also say how it lies on them. Its green goes down in the projects for Minecraft Bedrock, as it does there. */
        private ModelData.Primitive bumpy(ModelData.Primitive made) {
            ModelData.Maps maps = model.materials.get(made.material()).maps();
            boolean bedrock = root.has("meta") && text(root.getAsJsonObject("meta"), "model_format").contains("bedrock");
            return maps == null || maps.normal() < 0 ? made : Tangents.with(made, bedrock);
        }

        private void readElement(JsonObject element, Vector3f pivot, Map<Integer, Part> parts) {
            if (hidden(element)) return;
            String type = element.has("type") ? element.get("type").getAsString() : "cube";
            switch (type) {
                case "cube" -> readCube(element, pivot, parts);
                case "mesh" -> readMesh(element, pivot, parts);
                // Points to hang things from, with nothing to draw.
                case "locator", "null_object", "camera" -> { }
                default -> model.warnings.add(ImportText.of(ImportText.SKIPPED, model.name + " (" + type + ")"));
            }
        }

        private void readMesh(JsonObject mesh, Vector3f pivot, Map<Integer, Part> parts) {
            Vector3f origin = vector(mesh, "origin", 0);
            Matrix4f matrix = new Matrix4f().scale(UNIT).translate(-pivot.x, -pivot.y, -pivot.z).translate(origin).rotate(euler(vector(mesh, "rotation", 0)));
            JsonObject vertices = mesh.getAsJsonObject("vertices");
            for (Map.Entry<String, JsonElement> entry : mesh.getAsJsonObject("faces").entrySet()) {
                JsonObject face = entry.getValue().getAsJsonObject();
                JsonArray ids = array(face, "vertices");
                // One or two vertices are a loose point or edge.
                if (ids.size() < 3) continue;
                int texture = texture(face);
                if (texture == DISABLED) continue;
                String[] order = new String[ids.size()];
                Vector3f[] points = new Vector3f[order.length];
                for (int i = 0; i < order.length; i++) {
                    order[i] = ids.get(i).getAsString();
                    JsonArray v = vertices.getAsJsonArray(order[i]);
                    points[i] = matrix.transformPosition(new Vector3f(v.get(0).getAsFloat(), v.get(1).getAsFloat(), v.get(2).getAsFloat()));
                }
                if (order.length == 4) untangle(points, order);
                // The sum over all the sides also works for a face that is not flat.
                Vector3f normal = new Vector3f();
                for (int i = 0; i < points.length; i++) normal.add(new Vector3f(points[i]).cross(points[(i + 1) % points.length]));
                if (normal.lengthSquared() < 1e-12f) continue;
                normal.normalize();
                float[] size = textureSizes.get(Math.max(texture, 0));
                JsonObject uv = face.has("uv") ? face.getAsJsonObject("uv") : new JsonObject();
                Part part = part(parts, texture, points.length);
                int base = part.positions.size() / 3;
                for (int i = 0; i < points.length; i++) {
                    add(part.positions, points[i].x, points[i].y, points[i].z);
                    add(part.normals, normal.x, normal.y, normal.z);
                    JsonArray at = uv.has(order[i]) ? uv.getAsJsonArray(order[i]) : null;
                    add(part.uvs, at == null ? 0 : at.get(0).getAsFloat() / size[0], at == null ? 0 : at.get(1).getAsFloat() / size[1]);
                }
                for (int i = 2; i < points.length; i++) {
                    part.indices.add(base);
                    part.indices.add(base + i - 1);
                    part.indices.add(base + i);
                }
            }
        }

        /** Blockbench may keep the four corners of a face out of order, so that two of its sides cross. */
        private static void untangle(Vector3f[] p, String[] ids) {
            if (cross(p[0], p[1], p[2], p[3])) swap(p, ids, 1, 2);
            else if (cross(p[1], p[2], p[3], p[0])) swap(p, ids, 2, 3);
        }

        /** Whether the segments a-b and c-d cross: c and d are on different sides of a-b, and the other way round. */
        private static boolean cross(Vector3f a, Vector3f b, Vector3f c, Vector3f d) {
            return sides(a, b, c, d) && sides(c, d, a, b);
        }

        private static boolean sides(Vector3f a, Vector3f b, Vector3f c, Vector3f d) {
            Vector3f line = new Vector3f(b).sub(a);
            Vector3f first = new Vector3f(line).cross(new Vector3f(c).sub(a)), second = new Vector3f(line).cross(new Vector3f(d).sub(a));
            return first.dot(second) < 0;
        }

        private static void swap(Vector3f[] p, String[] ids, int i, int j) {
            Vector3f point = p[i];
            p[i] = p[j];
            p[j] = point;
            String id = ids[i];
            ids[i] = ids[j];
            ids[j] = id;
        }

        /** The number of the texture of a face, -1 for none, or {@link #DISABLED} for one that is not drawn. */
        private int texture(JsonObject face) {
            if (!face.has("texture")) return -1;
            JsonElement value = face.get("texture");
            if (value.isJsonNull()) return DISABLED;
            if (!value.getAsJsonPrimitive().isNumber()) return -1;
            int texture = value.getAsInt();
            return texture >= 0 && texture < model.textures.size() ? texture : -1;
        }

        private Part part(Map<Integer, Part> parts, int texture, int more) {
            corners += more;
            if (corners > MAX_CORNERS) throw ImportText.error(ImportText.TOO_BIG, model.name);
            return parts.computeIfAbsent(texture, key -> new Part());
        }

        private void readCube(JsonObject cube, Vector3f pivot, Map<Integer, Part> parts) {
            float inflate = number(cube, "inflate", 0);
            Vector3f a = vector(cube, "from", 0).sub(inflate, inflate, inflate);
            Vector3f b = vector(cube, "to", 0).add(inflate, inflate, inflate);
            Vector3f origin = vector(cube, "origin", 0);
            Matrix4f matrix = new Matrix4f().scale(UNIT).translate(-pivot.x, -pivot.y, -pivot.z)
                    .translate(origin).rotate(euler(vector(cube, "rotation", 0))).translate(-origin.x, -origin.y, -origin.z);
            // Corners in texture order: top-left, bottom-left, bottom-right, top-right as seen from outside.
            face(cube, "north", matrix, parts, 0, 0, -1, b.x, b.y, a.z, b.x, a.y, a.z, a.x, a.y, a.z, a.x, b.y, a.z);
            face(cube, "south", matrix, parts, 0, 0, 1, a.x, b.y, b.z, a.x, a.y, b.z, b.x, a.y, b.z, b.x, b.y, b.z);
            face(cube, "east", matrix, parts, 1, 0, 0, b.x, b.y, b.z, b.x, a.y, b.z, b.x, a.y, a.z, b.x, b.y, a.z);
            face(cube, "west", matrix, parts, -1, 0, 0, a.x, b.y, a.z, a.x, a.y, a.z, a.x, a.y, b.z, a.x, b.y, b.z);
            face(cube, "up", matrix, parts, 0, 1, 0, a.x, b.y, a.z, a.x, b.y, b.z, b.x, b.y, b.z, b.x, b.y, a.z);
            face(cube, "down", matrix, parts, 0, -1, 0, a.x, a.y, b.z, a.x, a.y, a.z, b.x, a.y, a.z, b.x, a.y, b.z);
        }

        private void face(JsonObject cube, String side, Matrix4f matrix, Map<Integer, Part> parts, float nx, float ny, float nz, float... corners) {
            JsonObject faces = cube.getAsJsonObject("faces");
            if (faces == null || !faces.has(side)) return;
            JsonObject face = faces.getAsJsonObject(side);
            int texture = texture(face);
            if (texture == DISABLED) return;
            float[] size = textureSizes.get(Math.max(texture, 0));
            JsonArray uv = face.getAsJsonArray("uv");
            float u0 = uv.get(0).getAsFloat() / size[0], v0 = uv.get(1).getAsFloat() / size[1];
            float u1 = uv.get(2).getAsFloat() / size[0], v1 = uv.get(3).getAsFloat() / size[1];
            float[][] uvs = {{u0, v0}, {u0, v1}, {u1, v1}, {u1, v0}};
            int turns = (int) number(face, "rotation", 0) / 90;
            Part part = part(parts, texture, 4);
            int base = part.positions.size() / 3;
            Vector3f normal = matrix.transformDirection(new Vector3f(nx, ny, nz)).normalize();
            for (int i = 0; i < 4; i++) {
                Vector3f corner = matrix.transformPosition(new Vector3f(corners[i * 3], corners[i * 3 + 1], corners[i * 3 + 2]));
                add(part.positions, corner.x, corner.y, corner.z);
                add(part.normals, normal.x, normal.y, normal.z);
                float[] at = uvs[Math.floorMod(i + turns, 4)];
                add(part.uvs, at[0], at[1]);
            }
            for (int index : new int[] {0, 1, 2, 0, 2, 3}) part.indices.add(base + index);
        }

        private void readClips() {
            // Before version 5, Blockbench stored animation X (and pitch and yaw) mirrored.
            String version = root.has("meta") && root.getAsJsonObject("meta").has("format_version")
                    ? root.getAsJsonObject("meta").get("format_version").getAsString() : "4";
            float mirror = Integer.parseInt(version.split("\\.")[0]) < 5 ? -1 : 1;
            for (JsonElement element : array(root, "animations")) {
                JsonObject animation = element.getAsJsonObject();
                List<AnimationClip.Channel> channels = new ArrayList<>();
                JsonObject animators = animation.has("animators") ? animation.getAsJsonObject("animators") : new JsonObject();
                for (Map.Entry<String, JsonElement> entry : animators.entrySet()) {
                    JsonObject animator = entry.getValue().getAsJsonObject();
                    Integer node = boneNodes.get(entry.getKey());
                    // Animations that were copied from another project know their bone only by its name.
                    if (node == null && boneNames.containsKey(text(animator, "name"))) node = boneNodes.get(boneNames.get(text(animator, "name")));
                    if (node == null) continue;
                    ModelData.Node bone = model.nodes.get(node);
                    for (String kind : List.of("rotation", "position", "scale")) {
                        List<JsonObject> keys = new ArrayList<>();
                        for (JsonElement key : array(animator, "keyframes")) {
                            if (key.getAsJsonObject().get("channel").getAsString().equals(kind)) keys.add(key.getAsJsonObject());
                        }
                        if (keys.isEmpty()) continue;
                        keys.sort((x, y) -> Float.compare(x.get("time").getAsFloat(), y.get("time").getAsFloat()));
                        channels.add(channel(bone, kind, keys, mirror, number(animation, "length", 0)));
                    }
                }
                model.clips.add(new AnimationClip(animation.get("name").getAsString(), channels));
            }
        }

        /**
         * Blockbench moves between keys in straight lines of each number, or in curves. The keys that it needs for that are worked out here, so that
         * the engine only has to go straight from one to the next.
         */
        private AnimationClip.Channel channel(ModelData.Node bone, String kind, List<JsonObject> keys, float mirror, float length) {
            boolean rotation = kind.equals("rotation"), step = true;
            for (JsonObject key : keys) step &= text(key, "interpolation").equals("step");
            List<float[]> samples = new ArrayList<>();
            for (int i = 0; i < keys.size(); i++) {
                JsonObject key = keys.get(i);
                float time = key.get("time").getAsFloat();
                float[] arrives = point(key, kind, false), leaves = point(key, kind, true);
                samples.add(sample(time, arrives));
                if (i + 1 == keys.size()) {
                    if (!java.util.Arrays.equals(arrives, leaves)) samples.add(sample(time + 1e-4f, leaves));
                    if (length > time + 1e-3f && length <= 3600) samples.add(sample(length, leaves));
                    break;
                }
                if (!java.util.Arrays.equals(arrives, leaves)) samples.add(sample(time + 1e-4f, leaves));
                JsonObject next = keys.get(i + 1);
                float end = next.get("time").getAsFloat(), seconds = end - time;
                float[] to = point(next, kind, false);
                String how = text(key, "interpolation"), then = text(next, "interpolation");
                if (how.equals("step")) {
                    if (!step && seconds > 2e-4f) samples.add(sample(end - 1e-4f, leaves));
                    continue;
                }
                boolean smooth = how.equals("catmullrom") || then.equals("catmullrom"), bezier = !smooth && (how.equals("bezier") || then.equals("bezier"));
                float turn = 0;
                for (int c = 0; rotation && c < 3; c++) turn = Math.max(turn, Math.abs(to[c] - leaves[c]));
                int pieces = Math.max(1, (int) Math.ceil(Math.min(turn / MAX_TURN, MAX_KEYS)));
                if (smooth || bezier) pieces = Math.max(pieces, (int) Math.ceil(Math.min(seconds * 20, MAX_KEYS)));
                if (samples.size() + pieces > MAX_KEYS) throw ImportText.error(ImportText.TOO_LONG, model.name);
                float[] before = i > 0 ? point(keys.get(i - 1), kind, true) : leaves, after = i + 2 < keys.size() ? point(keys.get(i + 2), kind, false) : to;
                for (int k = 1; k < pieces; k++) {
                    float t = (float) k / pieces;
                    float[] value = new float[3];
                    for (int c = 0; c < 3; c++) {
                        if (smooth) value[c] = catmullRom(before[c], leaves[c], to[c], after[c], t);
                        else if (bezier) value[c] = bezier(key, next, c, leaves[c], to[c], seconds, t);
                        else value[c] = leaves[c] + (to[c] - leaves[c]) * t;
                    }
                    samples.add(sample(time + seconds * t, value));
                }
            }
            if (samples.size() > MAX_KEYS) throw ImportText.error(ImportText.TOO_LONG, model.name);
            int width = rotation ? 4 : 3;
            float[] times = new float[samples.size()];
            float[] values = new float[samples.size() * width];
            for (int i = 0; i < times.length; i++) {
                float[] sample = samples.get(i);
                times[i] = sample[0];
                float x = sample[1], y = sample[2], z = sample[3];
                if (rotation) {
                    Quaternionf q = new Quaternionf(bone.rotation()).mul(euler(new Vector3f(x * mirror, y * mirror, z)));
                    values[i * 4] = q.x;
                    values[i * 4 + 1] = q.y;
                    values[i * 4 + 2] = q.z;
                    values[i * 4 + 3] = q.w;
                } else if (kind.equals("position")) {
                    values[i * 3] = bone.translation().x + x * mirror * UNIT;
                    values[i * 3 + 1] = bone.translation().y + y * UNIT;
                    values[i * 3 + 2] = bone.translation().z + z * UNIT;
                } else {
                    values[i * 3] = x;
                    values[i * 3 + 1] = y;
                    values[i * 3 + 2] = z;
                }
            }
            AnimationClip.Target target = switch (kind) {
                case "rotation" -> AnimationClip.Target.ROTATION;
                case "position" -> AnimationClip.Target.TRANSLATION;
                default -> AnimationClip.Target.SCALE;
            };
            return new AnimationClip.Channel(bone.name(), target, times, values, step);
        }

        private static float[] sample(float time, float[] value) {
            return new float[] {time, value[0], value[1], value[2]};
        }

        /** A key can have two values: the one with which it is reached, and the one from which it goes on. */
        private float[] point(JsonObject key, String kind, boolean leaving) {
            JsonArray points = key.getAsJsonArray("data_points");
            JsonObject point = points.get(leaving ? points.size() - 1 : 0).getAsJsonObject();
            float fallback = kind.equals("scale") ? 1 : 0;
            float x = expression(point, "x", fallback);
            boolean uniform = kind.equals("scale") && key.has("uniform") && key.get("uniform").getAsBoolean();
            return new float[] {x, uniform ? x : expression(point, "y", fallback), uniform ? x : expression(point, "z", fallback)};
        }

        private static float catmullRom(float a, float b, float c, float d, float t) {
            return 0.5f * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t);
        }

        /** The handles of a key are seconds and values from the key itself. */
        private static float bezier(JsonObject key, JsonObject next, int axis, float from, float to, float seconds, float t) {
            float wanted = seconds * t;
            float t1 = Math.clamp(handle(key, "bezier_right_time", axis, 0.1f), 0, seconds), t2 = seconds + Math.clamp(handle(next, "bezier_left_time", axis, -0.1f), -seconds, 0);
            float low = 0, high = 1;
            for (int i = 0; i < 24; i++) {
                float s = (low + high) / 2;
                if (curve(0, t1, t2, seconds, s) < wanted) low = s;
                else high = s;
            }
            return curve(from, from + handle(key, "bezier_right_value", axis, 0), to + handle(next, "bezier_left_value", axis, 0), to, low);
        }

        private static float curve(float a, float b, float c, float d, float s) {
            float r = 1 - s;
            return r * r * r * a + 3 * r * r * s * b + 3 * r * s * s * c + s * s * s * d;
        }

        private static float handle(JsonObject key, String name, int axis, float fallback) {
            return key.has(name) && key.get(name).isJsonArray() ? key.getAsJsonArray(name).get(axis).getAsFloat() : fallback;
        }

        private float expression(JsonObject point, String axis, float fallback) {
            String text = point.has(axis) ? point.get(axis).getAsString().trim() : "";
            if (text.isEmpty()) return fallback;
            try {
                float value = Float.parseFloat(text);
                if (Float.isFinite(value)) return value;
            } catch (NumberFormatException e) {
                // A formula, which only the tool can work out.
            }
            String warning = ImportText.of(ImportText.EXPRESSION, model.name);
            if (!model.warnings.contains(warning)) model.warnings.add(warning);
            return fallback;
        }
    }

    private static boolean hidden(JsonObject object) {
        return (object.has("visibility") && !object.get("visibility").getAsBoolean()) || (object.has("export") && !object.get("export").getAsBoolean());
    }

    private static Quaternionf euler(Vector3f degrees) {
        return new Quaternionf().rotationZYX((float) Math.toRadians(degrees.z), (float) Math.toRadians(degrees.y), (float) Math.toRadians(degrees.x));
    }

    private static Vector3f vector(JsonObject object, String key, float fallback) {
        if (!object.has(key) || !object.get(key).isJsonArray()) return new Vector3f(fallback);
        JsonArray v = object.getAsJsonArray(key);
        return new Vector3f(v.get(0).getAsFloat(), v.get(1).getAsFloat(), v.get(2).getAsFloat());
    }

    private static float number(JsonObject object, String key, float fallback) {
        return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsFloat() : fallback;
    }

    private static JsonArray array(JsonObject object, String key) {
        return object.has(key) && object.get(key).isJsonArray() ? object.getAsJsonArray(key) : new JsonArray();
    }

    private static void add(List<Float> list, float... values) {
        for (float value : values) list.add(value);
    }

    private static float[] floats(List<Float> list) {
        float[] result = new float[list.size()];
        for (int i = 0; i < result.length; i++) result[i] = list.get(i);
        return result;
    }
}
