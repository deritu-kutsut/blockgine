package dev.deritu.blockgine.asset;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.deritu.blockgine.animation.AnimationClip;
import java.net.URLDecoder;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** glTF 2.0, both .glb and .gltf: geometry, materials, textures, skins and animations. */
public final class GltfImporter implements ModelImporter {
    /** Checked before allocating, so a false count cannot ask for gigabytes. */
    private static final int MAX_ELEMENTS = 4_000_000;
    private static final long MAX_SHAPE_NUMBERS = 32_000_000;
    /** The longest side of an image that is not the colour, and the pixels of all of them in a model, which take four bytes each on the graphics card. */
    private static final int MAX_MAP = 4096;
    private static final long MAX_MAP_PIXELS = 4L * MAX_MAP * MAX_MAP;

    private static final Set<String> SUPPORTED = Set.of("KHR_materials_unlit", "KHR_materials_emissive_strength", "KHR_mesh_quantization", "KHR_texture_transform");

    @Override
    public List<String> extensions() {
        return List.of("glb", "gltf");
    }

    @Override
    public ModelData load(String name, byte[] file, Siblings siblings) {
        try {
            return new Reader(name, file, siblings).read();
        } catch (AssetException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new AssetException(ImportText.of(ImportText.DAMAGED, name + " (" + e.getMessage() + ")"), e);
        }
    }

    private static final class Reader {
        private final Siblings siblings;
        private final ModelData model;
        private final JsonObject root;
        private final ByteBuffer glbChunk;
        private final ByteBuffer[] buffers;

        Reader(String name, byte[] file, Siblings siblings) {
            this.siblings = siblings;
            this.model = new ModelData(name);
            ByteBuffer data = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
            ByteBuffer chunk = null;
            String json;
            if (file.length >= 20 && data.getInt(0) == 0x46546C67) {
                if (data.getInt(4) != 2) throw ImportText.error(ImportText.VERSION, name);
                int jsonLength = data.getInt(12);
                json = new String(file, 20, jsonLength, StandardCharsets.UTF_8);
                int next = 20 + jsonLength;
                if (next + 8 <= file.length) chunk = data.slice(next + 8, data.getInt(next)).order(ByteOrder.LITTLE_ENDIAN);
            } else {
                json = new String(file, StandardCharsets.UTF_8);
            }
            root = JsonParser.parseString(json).getAsJsonObject();
            glbChunk = chunk;
            buffers = new ByteBuffer[array(root, "buffers").size()];
        }

        ModelData read() {
            for (JsonElement required : array(root, "extensionsRequired")) {
                String extension = required.getAsString();
                if (SUPPORTED.contains(extension)) continue;
                String text = switch (extension) {
                    case "KHR_draco_mesh_compression", "EXT_meshopt_compression" -> ImportText.COMPRESSED;
                    case "EXT_texture_webp", "KHR_texture_basisu" -> ImportText.IMAGE_FORMAT;
                    default -> ImportText.EXTENSION;
                };
                throw ImportText.error(text, model.name + " (" + extension + ")");
            }
            readTextures();
            readMaterials();
            readNodes();
            readSkins();
            readMeshes();
            readClips();
            return model;
        }

        private void readTextures() {
            for (JsonElement element : array(root, "images")) {
                JsonObject image = element.getAsJsonObject();
                byte[] bytes;
                if (image.has("uri")) {
                    bytes = uri(image.get("uri").getAsString());
                } else {
                    ByteBuffer view = view(image.get("bufferView").getAsInt());
                    bytes = new byte[view.remaining()];
                    view.get(bytes);
                }
                model.add(new ModelData.Texture(text(image, "name", "texture" + model.textures.size()), bytes));
            }
        }

        private void readMaterials() {
            for (JsonElement element : array(root, "materials")) {
                JsonObject material = element.getAsJsonObject();
                JsonObject pbr = material.has("pbrMetallicRoughness") ? material.getAsJsonObject("pbrMetallicRoughness") : new JsonObject();
                float[] color = floats(pbr, "baseColorFactor", 1, 1, 1, 1);
                float[] emissive = floats(material, "emissiveFactor", 0, 0, 0);
                int texture = -1;
                if (pbr.has("baseColorTexture")) texture = colour(pbr.getAsJsonObject("baseColorTexture"), model.materials.size());
                int rough = pbr.has("metallicRoughnessTexture") ? map(pbr.getAsJsonObject("metallicRoughnessTexture"), "roughness and metal") : -1;
                int normal = material.has("normalTexture") ? map(material.getAsJsonObject("normalTexture"), "normals") : -1;
                float scale = normal < 0 || !material.getAsJsonObject("normalTexture").has("scale") ? 1 : material.getAsJsonObject("normalTexture").get("scale").getAsFloat();
                if (!Float.isFinite(scale) || scale == 0) normal = -1;
                float brightest = Math.max(emissive[0], Math.max(emissive[1], emissive[2])), strength = strength(material);
                int glowing = brightest > 0 && material.has("emissiveTexture") ? map(material.getAsJsonObject("emissiveTexture"), "light") : -1;
                float occluded = 0;
                int hidden = -1;
                if (material.has("occlusionTexture")) {
                    JsonObject occlusion = material.getAsJsonObject("occlusionTexture");
                    occluded = occlusion.has("strength") ? occlusion.get("strength").getAsFloat() : 1;
                    occluded = Float.isFinite(occluded) ? Math.clamp(occluded, 0, 1) : 0;
                    if (occluded > 0) hidden = map(occlusion, "occlusion");
                    if (hidden >= 0 && rough >= 0 && hidden != rough) hidden = joined(hidden, rough);
                    if (hidden < 0) occluded = 0;
                }
                int surfaces = hidden >= 0 ? hidden : rough;
                ModelData.Maps maps = surfaces < 0 && normal < 0 && glowing < 0 ? null
                        : new ModelData.Maps(normal, scale, surfaces, glowing, emissive[0] * strength, emissive[1] * strength, emissive[2] * strength, occluded, rough >= 0);
                float[] surface = surface(pbr, rough >= 0);
                model.materials.add(new ModelData.Material(text(material, "name", "material"), color[0], color[1], color[2], color[3],
                        texture, glowing >= 0 ? 0 : Math.min(1, brightest * strength),
                        material.has("doubleSided") && material.get("doubleSided").getAsBoolean(), surface[0], surface[1], 0, maps));
            }
        }

        /** For each material whose image is moved or turned over its faces: two rows of three numbers. */
        private final java.util.Map<Integer, float[]> moved = new java.util.HashMap<>();

        /** The image of the colour of a material, or -1 when it cannot be used. */
        private int colour(JsonObject reference, int material) {
            JsonObject texture = array(root, "textures").get(reference.get("index").getAsInt()).getAsJsonObject();
            int source = texture.has("source") ? texture.get("source").getAsInt() : -1;
            byte[] bytes = source < 0 ? null : model.textures.get(source).bytes();
            // WebP begins with RIFF and KTX2 with a sign and KTX.
            if (bytes == null || bytes.length > 4 && (bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F' || bytes[1] == 'K' && bytes[2] == 'T' && bytes[3] == 'X')) {
                warn(ImportText.IMAGE_FORMAT, model.name);
                return -1;
            }
            int set = integer(reference, "texCoord", 0);
            JsonObject extensions = reference.has("extensions") ? reference.getAsJsonObject("extensions") : new JsonObject();
            if (extensions.has("KHR_texture_transform")) {
                JsonObject transform = extensions.getAsJsonObject("KHR_texture_transform");
                set = integer(transform, "texCoord", set);
                float[] offset = floats(transform, "offset", 0, 0), scale = floats(transform, "scale", 1, 1);
                float turn = transform.has("rotation") ? transform.get("rotation").getAsFloat() : 0;
                float cos = (float) Math.cos(turn), sin = (float) Math.sin(turn);
                moved.put(material, new float[] {cos * scale[0], sin * scale[1], offset[0], -sin * scale[0], cos * scale[1], offset[1]});
            }
            if (set != 0) warn(ImportText.UV_SET, model.name);
            return source;
        }

        private void warn(String text, String detail) {
            String warning = ImportText.of(text, detail);
            if (!model.warnings.contains(warning)) model.warnings.add(warning);
        }

        private byte[] picture(JsonObject reference) throws java.io.IOException {
            JsonObject texture = array(root, "textures").get(reference.get("index").getAsInt()).getAsJsonObject();
            if (!texture.has("source")) throw new java.io.IOException("it has no PNG or JPEG");
            return model.textures.get(texture.get("source").getAsInt()).bytes();
        }

        private static float strength(JsonObject material) {
            JsonObject extensions = material.has("extensions") ? material.getAsJsonObject("extensions") : new JsonObject();
            if (!extensions.has("KHR_materials_emissive_strength")) return 1;
            JsonObject extension = extensions.getAsJsonObject("KHR_materials_emissive_strength");
            return extension.has("emissiveStrength") ? Math.max(0, extension.get("emissiveStrength").getAsFloat()) : 1;
        }

        private long mapPixels;

        /** The number of an image that is used for each pixel, or -1 when it cannot be. The file only says its size here, and another thread decodes it later. */
        private int map(JsonObject reference, String what) {
            try {
                if (integer(reference, "texCoord", 0) != 0) throw new java.io.IOException("it uses a second set of texture coordinates");
                byte[] file = picture(reference);
                if (!Images.isPng(file) && !Images.isJpeg(file)) throw new java.io.IOException("only PNG and JPEG are supported");
                int[] size = Images.size(file);
                if (size[0] < 1 || size[1] < 1 || size[0] > MAX_MAP || size[1] > MAX_MAP) throw new java.io.IOException("it has " + size[0] + " x " + size[1] + " pixels, and " + MAX_MAP + " is the longest side");
                int index = array(root, "textures").get(reference.get("index").getAsInt()).getAsJsonObject().get("source").getAsInt();
                long pixels = (long) size[0] * size[1];
                // One that does not fit is refused each time that it is asked for.
                if (!counted.contains(index) && mapPixels + pixels > MAX_MAP_PIXELS) throw new java.io.IOException("the model has too many large images");
                if (counted.add(index)) mapPixels += pixels;
                return index;
            } catch (java.io.IOException | RuntimeException e) {
                model.warnings.add(ImportText.of(ImportText.IMAGE, model.name + " (" + what + ": " + e.getMessage() + ")"));
                return -1;
            }
        }

        private final Set<Integer> counted = new java.util.HashSet<>();
        private final java.util.Map<Long, Integer> joined = new java.util.HashMap<>();

        /**
         * One image out of two: occlusion in its red and what the other one has in its green and blue, so that they cost no more than one on the
         * graphics card. Most files bring them so. Returns -1 when it cannot be.
         */
        private int joined(int occlusion, int rough) {
            return joined.computeIfAbsent((long) occlusion << 32 | rough, key -> {
                try {
                    var red = Images.read(model.textures.get(occlusion).bytes(), MAX_MAP, 0);
                    var rest = Images.read(model.textures.get(rough).bytes(), MAX_MAP, 0);
                    int width = Math.max(red.getWidth(), rest.getWidth()), height = Math.max(red.getHeight(), rest.getHeight());
                    if (mapPixels + (long) width * height > MAX_MAP_PIXELS) throw new java.io.IOException("the model has too many large images");
                    mapPixels += (long) width * height;
                    int[] reds = Images.numbers(red), others = Images.numbers(rest), out = new int[width * height];
                    for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
                        int a = reds[y * red.getHeight() / height * red.getWidth() + x * red.getWidth() / width], b = others[y * rest.getHeight() / height * rest.getWidth() + x * rest.getWidth() / width];
                        out[y * width + x] = 0xFF000000 | a & 0xFF0000 | b & 0xFFFF;
                    }
                    model.add(new ModelData.Texture("surface", Images.png(width, height, out)));
                    return model.textures.size() - 1;
                } catch (java.io.IOException | RuntimeException e) {
                    model.warnings.add(ImportText.of(ImportText.IMAGE, model.name + " (occlusion: " + e.getMessage() + ")"));
                    return -1;
                }
            });
        }

        /** Roughness and metal. With {@code pixels} the image multiplies them later. One that cannot be used so counts as its average. */
        private float[] surface(JsonObject pbr, boolean pixels) {
            float[] out = {pbr.has("roughnessFactor") ? pbr.get("roughnessFactor").getAsFloat() : 1, pbr.has("metallicFactor") ? pbr.get("metallicFactor").getAsFloat() : 1};
            if (pixels || !pbr.has("metallicRoughnessTexture")) return out;
            try {
                // A few thousand pixels are enough for an average.
                var image = Images.read(picture(pbr.getAsJsonObject("metallicRoughnessTexture")), 8192, 128);
                double rough = 0, metal = 0;
                for (int y = 0; y < image.getHeight(); y++) {
                    for (int x = 0; x < image.getWidth(); x++) {
                        int pixel = image.getRGB(x, y);
                        rough += pixel >> 8 & 255;
                        metal += pixel & 255;
                    }
                }
                double all = 255.0 * image.getWidth() * image.getHeight();
                out[0] *= (float) (rough / all);
                out[1] *= (float) (metal / all);
            } catch (java.io.IOException | RuntimeException e) {
                model.warnings.add(ImportText.of(ImportText.IMAGE, model.name + " (roughness and metal: " + e.getMessage() + ")"));
                out[1] = 0;
            }
            return out;
        }

        private void readNodes() {
            JsonArray nodes = array(root, "nodes");
            int[] parents = new int[nodes.size()];
            Arrays.fill(parents, -1);
            for (int i = 0; i < parents.length; i++) {
                for (JsonElement child : array(nodes.get(i).getAsJsonObject(), "children")) parents[child.getAsInt()] = i;
            }
            String[] names = names(nodes);
            for (int i = 0; i < parents.length; i++) {
                JsonObject node = nodes.get(i).getAsJsonObject();
                Vector3f translation = new Vector3f();
                Quaternionf rotation = new Quaternionf();
                Vector3f scale = new Vector3f(1);
                if (node.has("matrix")) {
                    Matrix4f matrix = new Matrix4f().set(floats(node, "matrix"));
                    matrix.getTranslation(translation);
                    matrix.getUnnormalizedRotation(rotation);
                    matrix.getScale(scale);
                } else {
                    translation.set(floats(node, "translation", 0, 0, 0));
                    float[] r = floats(node, "rotation", 0, 0, 0, 1);
                    rotation.set(r[0], r[1], r[2], r[3]);
                    scale.set(floats(node, "scale", 1, 1, 1));
                }
                model.nodes.add(new ModelData.Node(names[i], parents[i], translation, rotation, scale));
            }
        }

        /**
         * Animations find their nodes by name. Blender may give a bone and an object the same one, so those that move keep it and the others get a
         * number.
         */
        private String[] names(JsonArray nodes) {
            Set<Integer> moving = new java.util.HashSet<>();
            for (JsonElement animation : array(root, "animations")) {
                for (JsonElement channel : array(animation.getAsJsonObject(), "channels")) {
                    JsonObject target = channel.getAsJsonObject().getAsJsonObject("target");
                    if (target.has("node")) moving.add(target.get("node").getAsInt());
                }
            }
            for (JsonElement skin : array(root, "skins")) for (JsonElement joint : array(skin.getAsJsonObject(), "joints")) moving.add(joint.getAsInt());
            String[] names = new String[nodes.size()];
            Set<String> taken = new java.util.HashSet<>();
            for (boolean first : new boolean[] {true, false}) {
                for (int i = 0; i < names.length; i++) {
                    if (moving.contains(i) != first) continue;
                    String wanted = text(nodes.get(i).getAsJsonObject(), "name", "node" + i), name = wanted;
                    for (int n = 2; !taken.add(name); n++) name = wanted + "_" + n;
                    names[i] = name;
                }
            }
            return names;
        }

        private void readSkins() {
            for (JsonElement element : array(root, "skins")) {
                JsonObject skin = element.getAsJsonObject();
                JsonArray joints = skin.getAsJsonArray("joints");
                int[] indices = new int[joints.size()];
                for (int i = 0; i < indices.length; i++) indices[i] = joints.get(i).getAsInt();
                Matrix4f[] inverse = new Matrix4f[indices.length];
                float[] values = skin.has("inverseBindMatrices") ? accessor(skin.get("inverseBindMatrices").getAsInt()) : null;
                for (int i = 0; i < inverse.length; i++) {
                    inverse[i] = values == null ? new Matrix4f() : new Matrix4f().set(Arrays.copyOfRange(values, i * 16, i * 16 + 16));
                }
                model.skins.add(new ModelData.Skin(indices, inverse));
            }
        }

        private void readMeshes() {
            JsonArray nodes = array(root, "nodes");
            for (int n = 0; n < nodes.size(); n++) {
                JsonObject node = nodes.get(n).getAsJsonObject();
                if (!node.has("mesh")) continue;
                int skin = node.has("skin") ? node.get("skin").getAsInt() : -1;
                JsonObject mesh = array(root, "meshes").get(node.get("mesh").getAsInt()).getAsJsonObject();
                for (JsonElement element : mesh.getAsJsonArray("primitives")) {
                    JsonObject primitive = element.getAsJsonObject();
                    if (primitive.has("mode") && primitive.get("mode").getAsInt() != 4) {
                        warn(ImportText.SKIPPED, model.name + " (lines, points or strips)");
                        continue;
                    }
                    JsonObject attributes = primitive.getAsJsonObject("attributes");
                    float[] positions = accessor(attributes.get("POSITION").getAsInt());
                    int count = positions.length / 3;
                    int[] indices;
                    if (primitive.has("indices")) {
                        indices = ints(accessor(primitive.get("indices").getAsInt()));
                        for (int index : indices) if (index < 0 || index >= count) throw new AssetException(model.name + ": index out of range");
                    } else {
                        indices = new int[count];
                        for (int i = 0; i < count; i++) indices[i] = i;
                    }
                    float[] normals = attributes.has("NORMAL") ? accessor(attributes.get("NORMAL").getAsInt()) : Geometry.normals(positions, indices);
                    float[] uvs = attributes.has("TEXCOORD_0") ? accessor(attributes.get("TEXCOORD_0").getAsInt()) : new float[count * 2];
                    int material = primitive.has("material") ? primitive.get("material").getAsInt() : defaultMaterial();
                    float[] move = moved.get(material);
                    if (move != null) uvs = moved(uvs, move);
                    if (attributes.has("COLOR_0") && painted(attributes.get("COLOR_0").getAsInt())) warn(ImportText.VERTEX_COLORS, model.name);
                    boolean skinned = skin >= 0 && attributes.has("JOINTS_0") && attributes.has("WEIGHTS_0");
                    int[] joints = skinned ? ints(accessor(attributes.get("JOINTS_0").getAsInt())) : null;
                    float[] weights = skinned ? accessor(attributes.get("WEIGHTS_0").getAsInt()) : null;
                    boolean bumpy = material >= 0 && material < model.materials.size() && model.materials.get(material).maps() != null && model.materials.get(material).maps().normal() >= 0;
                    float[] tangents = bumpy && attributes.has("TANGENT") ? accessor(attributes.get("TANGENT").getAsInt()) : null;
                    var made = new ModelData.Primitive(n, skinned ? skin : -1, material, positions, normals, uvs, indices, joints, weights, shapes(primitive, mesh, node, n), tangents);
                    model.primitives.add(bumpy && tangents == null ? Tangents.with(made, false) : made);
                }
            }
        }

        private static float[] moved(float[] uvs, float[] m) {
            float[] out = new float[uvs.length];
            for (int i = 0; i + 1 < uvs.length; i += 2) {
                out[i] = m[0] * uvs[i] + m[1] * uvs[i + 1] + m[2];
                out[i + 1] = m[3] * uvs[i] + m[4] * uvs[i + 1] + m[5];
            }
            return out;
        }

        /** Whether vertex colours say anything: white ones change nothing. */
        private boolean painted(int index) {
            float[] colours = accessor(index);
            int width = colours.length / Math.max(1, accessorCount(index));
            for (int i = 0; i < colours.length; i++) if (i % Math.max(1, width) < 3 && colours[i] < 0.99f) return true;
            return false;
        }

        private long shapeNumbers;

        /** Shape keys. Their tangents and texture coordinates are not used. */
        private ModelData.Shape[] shapes(JsonObject primitive, JsonObject mesh, JsonObject node, int index) {
            JsonArray targets = array(primitive, "targets");
            if (targets.isEmpty()) return null;
            ModelData.Shape[] out = new ModelData.Shape[targets.size()];
            for (int i = 0; i < out.length; i++) {
                JsonObject target = targets.get(i).getAsJsonObject();
                int count = accessorCount(primitive.getAsJsonObject("attributes").get("POSITION").getAsInt()) * 3;
                float[] positions = target.has("POSITION") ? accessor(target.get("POSITION").getAsInt()) : new float[count];
                float[] normals = target.has("NORMAL") ? accessor(target.get("NORMAL").getAsInt()) : null;
                // A small file may name the same numbers thousands of times.
                shapeNumbers += positions.length + (normals == null ? 0 : normals.length);
                if (shapeNumbers > MAX_SHAPE_NUMBERS) throw new AssetException(model.name + ": too many shape keys");
                out[i] = new ModelData.Shape(positions, normals);
            }
            float[] rest = node.has("weights") ? floats(node, "weights") : floats(mesh, "weights", new float[out.length]);
            float[] known = model.shapes.get(index);
            if (known == null || known.length < out.length) model.shapes.put(index, Arrays.copyOf(rest, Math.max(rest.length, out.length)));
            return out;
        }

        private int accessorCount(int index) {
            return array(root, "accessors").get(index).getAsJsonObject().get("count").getAsInt();
        }

        private int defaultMaterial() {
            for (int i = 0; i < model.materials.size(); i++) if (model.materials.get(i).name().equals("default")) return i;
            model.materials.add(new ModelData.Material("default", 1, 1, 1, 1, -1, 0, false));
            return model.materials.size() - 1;
        }

        private void readClips() {
            for (JsonElement element : array(root, "animations")) {
                JsonObject animation = element.getAsJsonObject();
                JsonArray samplers = animation.getAsJsonArray("samplers");
                List<AnimationClip.Channel> channels = new ArrayList<>();
                for (JsonElement entry : animation.getAsJsonArray("channels")) {
                    JsonObject channel = entry.getAsJsonObject();
                    JsonObject target = channel.getAsJsonObject("target");
                    String path = target.get("path").getAsString();
                    if (!target.has("node") || !Set.of("translation", "rotation", "scale", "weights").contains(path)) {
                        warn(ImportText.SKIPPED, model.name + " (animation)");
                        continue;
                    }
                    JsonObject sampler = samplers.get(channel.get("sampler").getAsInt()).getAsJsonObject();
                    float[] times = accessor(sampler.get("input").getAsInt());
                    float[] values = accessor(sampler.get("output").getAsInt());
                    String interpolation = text(sampler, "interpolation", "LINEAR");
                    AnimationClip.Target kind = path.equals("weights") ? AnimationClip.Target.SHAPES : AnimationClip.Target.valueOf(path.toUpperCase(java.util.Locale.ROOT));
                    boolean cubic = interpolation.equals("CUBICSPLINE");
                    int width = kind == AnimationClip.Target.ROTATION ? 4 : kind == AnimationClip.Target.SHAPES ? values.length / Math.max(1, times.length * (cubic ? 3 : 1)) : 3;
                    if (width == 0 || values.length < times.length * width * (cubic ? 3 : 1)) throw new AssetException(model.name + ": an animation has fewer values than keys");
                    float[] tangents = null;
                    if (cubic) {
                        // Each key stores the tangent that arrives, the value and the tangent that leaves.
                        float[] keys = new float[times.length * width];
                        tangents = new float[times.length * width * 2];
                        for (int i = 0; i < times.length; i++) {
                            System.arraycopy(values, i * 3 * width, tangents, i * 2 * width, width);
                            System.arraycopy(values, (i * 3 + 1) * width, keys, i * width, width);
                            System.arraycopy(values, (i * 3 + 2) * width, tangents, (i * 2 + 1) * width, width);
                        }
                        values = keys;
                    }
                    channels.add(new AnimationClip.Channel(model.nodes.get(target.get("node").getAsInt()).name(), kind, times, values,
                            interpolation.equals("STEP"), tangents));
                }
                model.clips.add(new AnimationClip(text(animation, "name", "clip" + model.clips.size()), channels));
            }
        }

        private float[] accessor(int index) {
            JsonObject accessor = array(root, "accessors").get(index).getAsJsonObject();
            int width = switch (accessor.get("type").getAsString()) {
                case "SCALAR" -> 1;
                case "VEC2" -> 2;
                case "VEC3" -> 3;
                case "VEC4", "MAT2" -> 4;
                case "MAT3" -> 9;
                case "MAT4" -> 16;
                default -> throw new AssetException(model.name + ": unknown accessor type");
            };
            int type = accessor.get("componentType").getAsInt();
            int count = accessor.get("count").getAsInt();
            boolean normalized = accessor.has("normalized") && accessor.get("normalized").getAsBoolean();
            if (count < 0 || count > MAX_ELEMENTS) throw new AssetException(model.name + ": accessor " + index + " has a wrong size");
            float[] result = accessor.has("bufferView") ? numbers(accessor, type, count, width, normalized, index) : new float[count * width];
            if (accessor.has("sparse")) {
                // Only some elements are different from the ones before.
                JsonObject sparse = accessor.getAsJsonObject("sparse"), places = sparse.getAsJsonObject("indices");
                int changed = sparse.get("count").getAsInt();
                if (changed < 0 || changed > count) throw new AssetException(model.name + ": accessor " + index + " has a wrong size");
                int[] at = ints(numbers(places, places.get("componentType").getAsInt(), changed, 1, false, index));
                float[] values = numbers(sparse.getAsJsonObject("values"), type, changed, width, normalized, index);
                for (int i = 0; i < changed; i++) {
                    if (at[i] < 0 || at[i] >= count) throw new AssetException(model.name + ": accessor " + index + " changes something that does not exist");
                    System.arraycopy(values, i * width, result, at[i] * width, width);
                }
            }
            return result;
        }

        /** {@code source} has the bufferView and the byteOffset. */
        private float[] numbers(JsonObject source, int type, int count, int width, boolean normalized, int index) {
            int size = switch (type) {
                case 5120, 5121 -> 1;
                case 5122, 5123 -> 2;
                case 5125, 5126 -> 4;
                default -> throw new AssetException(model.name + ": unknown component type");
            };
            int viewIndex = source.get("bufferView").getAsInt();
            ByteBuffer data = view(viewIndex);
            int offset = integer(source, "byteOffset", 0);
            int stride = integer(array(root, "bufferViews").get(viewIndex).getAsJsonObject(), "byteStride", width * size);
            if (offset < 0 || stride < width * size) throw new AssetException(model.name + ": accessor " + index + " has a wrong layout");
            if (count > 0 && (long) offset + (long) (count - 1) * stride + (long) width * size > data.limit()) {
                throw new AssetException(model.name + ": accessor " + index + " reads past its buffer");
            }
            float[] result = new float[count * width];
            for (int i = 0; i < count; i++) {
                for (int c = 0; c < width; c++) {
                    int at = offset + i * stride + c * size;
                    result[i * width + c] = switch (type) {
                        case 5120 -> normalized ? Math.max(data.get(at) / 127f, -1) : data.get(at);
                        case 5121 -> (data.get(at) & 0xFF) / (normalized ? 255f : 1f);
                        case 5122 -> normalized ? Math.max(data.getShort(at) / 32767f, -1) : data.getShort(at);
                        case 5123 -> (data.getShort(at) & 0xFFFF) / (normalized ? 65535f : 1f);
                        case 5125 -> data.getInt(at);
                        default -> data.getFloat(at);
                    };
                }
            }
            return result;
        }

        private ByteBuffer view(int index) {
            JsonObject view = array(root, "bufferViews").get(index).getAsJsonObject();
            return buffer(view.get("buffer").getAsInt())
                    .slice(integer(view, "byteOffset", 0), view.get("byteLength").getAsInt()).order(ByteOrder.LITTLE_ENDIAN);
        }

        private ByteBuffer buffer(int index) {
            if (buffers[index] == null) {
                JsonObject buffer = array(root, "buffers").get(index).getAsJsonObject();
                if (buffer.has("uri")) {
                    buffers[index] = ByteBuffer.wrap(uri(buffer.get("uri").getAsString()));
                } else {
                    if (glbChunk == null) throw new AssetException(model.name + ": the binary chunk is missing");
                    buffers[index] = glbChunk;
                }
            }
            return buffers[index];
        }

        private byte[] uri(String uri) {
            if (uri.startsWith("data:")) return Base64.getDecoder().decode(uri.substring(uri.indexOf(',') + 1));
            return siblings.read(URLDecoder.decode(uri.replace("+", "%2B"), StandardCharsets.UTF_8));
        }
    }

    private static int[] ints(float[] values) {
        int[] result = new int[values.length];
        for (int i = 0; i < values.length; i++) result[i] = (int) values[i];
        return result;
    }

    private static JsonArray array(JsonObject object, String key) {
        return object.has(key) ? object.getAsJsonArray(key) : new JsonArray();
    }

    private static int integer(JsonObject object, String key, int fallback) {
        return object.has(key) ? object.get(key).getAsInt() : fallback;
    }

    private static String text(JsonObject object, String key, String fallback) {
        return object.has(key) ? object.get(key).getAsString() : fallback;
    }

    private static float[] floats(JsonObject object, String key, float... fallback) {
        if (!object.has(key)) return fallback;
        JsonArray values = object.getAsJsonArray(key);
        float[] result = new float[values.size()];
        for (int i = 0; i < result.length; i++) result[i] = values.get(i).getAsFloat();
        return result;
    }
}
