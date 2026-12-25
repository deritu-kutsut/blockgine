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

/** Blockbench projects (.bbmodel): cubes, groups as bones, embedded textures and keyframe animations. 16 units are one metre. */
public final class BlockbenchImporter implements ModelImporter {
    private static final float UNIT = 1 / 16f;
    /** The longest side of an image that is not the colour. */
    private static final int MAX_MAP = 2048;

    @Override
    public List<String> extensions() {
        return List.of("bbmodel");
    }

    @Override
    public ModelData load(String name, byte[] file, Siblings siblings) {
        try {
            return new Reader(name, JsonParser.parseString(new String(file, StandardCharsets.UTF_8)).getAsJsonObject()).read();
        } catch (AssetException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new AssetException(name + ": damaged Blockbench project (" + e.getMessage() + ")", e);
        }
    }

    private static final class Part {
        final List<Float> positions = new ArrayList<>(), normals = new ArrayList<>(), uvs = new ArrayList<>();
        final List<Integer> indices = new ArrayList<>();
    }

    private static final class Reader {
        private final ModelData model;
        private final JsonObject root;
        private final Map<String, JsonObject> elements = new HashMap<>();
        private final Map<String, JsonObject> groups = new HashMap<>();
        private final Map<String, String> boneNames = new HashMap<>();
        private final List<float[]> textureSizes = new ArrayList<>();
        private final Map<Integer, Integer> materials = new HashMap<>();

        Reader(String name, JsonObject root) {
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
                if (!source.startsWith("data:")) throw new AssetException(model.name + ": save the project with its textures embedded");
                model.add(new ModelData.Texture(texture.has("name") ? texture.get("name").getAsString() : "texture",
                        Base64.getDecoder().decode(source.substring(source.indexOf(',') + 1))));
                textureSizes.add(new float[] {number(texture, "uv_width", width), number(texture, "uv_height", height)});
            }
            if (textureSizes.isEmpty()) textureSizes.add(new float[] {width, height});
            for (JsonElement element : array(root, "elements")) elements.put(element.getAsJsonObject().get("uuid").getAsString(), element.getAsJsonObject());
            // Blockbench 5 keeps the group data in its own list; older files store it inside the outliner.
            for (JsonElement element : array(root, "groups")) groups.put(element.getAsJsonObject().get("uuid").getAsString(), element.getAsJsonObject());
            model.nodes.add(new ModelData.Node("root", -1, new Vector3f(), new Quaternionf(), new Vector3f(1)));
            readChildren(array(root, "outliner"), 0, new Vector3f());
            readClips();
            if (model.primitives.isEmpty()) throw new AssetException(model.name + ": the project has no visible cubes");
            return model;
        }

        private void readChildren(JsonArray children, int node, Vector3f pivot) {
            Map<Integer, Part> parts = new LinkedHashMap<>();
            for (JsonElement child : children) {
                if (child.isJsonPrimitive()) {
                    JsonObject cube = elements.get(child.getAsString());
                    if (cube != null) readCube(cube, pivot, parts);
                    continue;
                }
                JsonObject outline = child.getAsJsonObject();
                JsonObject group = groups.getOrDefault(outline.get("uuid").getAsString(), outline);
                if (hidden(group)) continue;
                Vector3f origin = vector(group, "origin", 0);
                String name = group.has("name") ? group.get("name").getAsString() : "group";
                boneNames.put(outline.get("uuid").getAsString(), name);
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
                        case "height" -> model.warnings.add("Height images are not used: save it as a normal map");
                        default -> { }
                    }
                } catch (java.io.IOException e) {
                    model.warnings.add("The image " + model.textures.get(i).name() + " is not used: " + e.getMessage());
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

        private void readCube(JsonObject cube, Vector3f pivot, Map<Integer, Part> parts) {
            if (hidden(cube)) return;
            if (cube.has("type") && !cube.get("type").getAsString().equals("cube")) {
                model.warnings.add("Skipped a " + cube.get("type").getAsString() + ": only cubes are imported");
                return;
            }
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
            if (face.has("texture") && face.get("texture").isJsonNull()) return;
            int texture = face.has("texture") ? face.get("texture").getAsInt() : -1;
            if (texture >= model.textures.size()) texture = -1;
            float[] size = textureSizes.get(Math.max(texture, 0));
            JsonArray uv = face.getAsJsonArray("uv");
            float u0 = uv.get(0).getAsFloat() / size[0], v0 = uv.get(1).getAsFloat() / size[1];
            float u1 = uv.get(2).getAsFloat() / size[0], v1 = uv.get(3).getAsFloat() / size[1];
            float[][] uvs = {{u0, v0}, {u0, v1}, {u1, v1}, {u1, v0}};
            int turns = (int) number(face, "rotation", 0) / 90;
            Part part = parts.computeIfAbsent(texture, key -> new Part());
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
                    int node = boneNames.containsKey(entry.getKey()) ? model.nodeIndex(boneNames.get(entry.getKey())) : -1;
                    if (node < 0) continue;
                    ModelData.Node bone = model.nodes.get(node);
                    for (String kind : List.of("rotation", "position", "scale")) {
                        List<JsonObject> keys = new ArrayList<>();
                        for (JsonElement key : array(entry.getValue().getAsJsonObject(), "keyframes")) {
                            if (key.getAsJsonObject().get("channel").getAsString().equals(kind)) keys.add(key.getAsJsonObject());
                        }
                        if (keys.isEmpty()) continue;
                        keys.sort((x, y) -> Float.compare(x.get("time").getAsFloat(), y.get("time").getAsFloat()));
                        channels.add(channel(bone, kind, keys, mirror));
                    }
                }
                model.clips.add(new AnimationClip(animation.get("name").getAsString(), channels));
            }
        }

        private AnimationClip.Channel channel(ModelData.Node bone, String kind, List<JsonObject> keys, float mirror) {
            int width = kind.equals("rotation") ? 4 : 3;
            float[] times = new float[keys.size()];
            float[] values = new float[keys.size() * width];
            boolean step = true;
            for (int i = 0; i < times.length; i++) {
                JsonObject key = keys.get(i);
                times[i] = key.get("time").getAsFloat();
                step &= key.has("interpolation") && key.get("interpolation").getAsString().equals("step");
                JsonObject point = key.getAsJsonArray("data_points").get(0).getAsJsonObject();
                float x = expression(point, "x"), y = expression(point, "y"), z = expression(point, "z");
                switch (kind) {
                    case "rotation" -> {
                        Quaternionf q = new Quaternionf(bone.rotation()).mul(euler(new Vector3f(x * mirror, y * mirror, z)));
                        values[i * 4] = q.x;
                        values[i * 4 + 1] = q.y;
                        values[i * 4 + 2] = q.z;
                        values[i * 4 + 3] = q.w;
                    }
                    case "position" -> {
                        values[i * 3] = bone.translation().x + x * mirror * UNIT;
                        values[i * 3 + 1] = bone.translation().y + y * UNIT;
                        values[i * 3 + 2] = bone.translation().z + z * UNIT;
                    }
                    default -> {
                        values[i * 3] = x;
                        values[i * 3 + 1] = y;
                        values[i * 3 + 2] = z;
                    }
                }
            }
            AnimationClip.Target target = switch (kind) {
                case "rotation" -> AnimationClip.Target.ROTATION;
                case "position" -> AnimationClip.Target.TRANSLATION;
                default -> AnimationClip.Target.SCALE;
            };
            return new AnimationClip.Channel(bone.name(), target, times, values, step);
        }

        private float expression(JsonObject point, String axis) {
            String text = point.has(axis) ? point.get(axis).getAsString().trim() : "0";
            if (text.isEmpty()) return 0;
            try {
                return Float.parseFloat(text);
            } catch (NumberFormatException e) {
                model.warnings.add("Molang expressions are not evaluated: " + text);
                return 0;
            }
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
