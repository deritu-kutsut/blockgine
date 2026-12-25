package dev.deritu.blockgine.asset;

import dev.deritu.blockgine.animation.AnimationClip;
import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The engine's own model: every importer produces this, so nothing else knows which tool made the file. Y is up, units are metres. */
public final class ModelData {
    public record Node(String name, int parent, Vector3f translation, Quaternionf rotation, Vector3f scale) {}

    /** A shape key: how far each vertex and its normal go when its weight is 1. {@code normals} may be null. */
    public record Shape(float[] positions, float[] normals) {}

    /**
     * Triangles of one material. {@code skin} is -1 for rigid parts, which follow {@code node}. {@code shapes} is null without shape keys.
     * {@code tangents} has four numbers for each vertex, as in glTF: the way to the right of the image, and 1 or -1 for the side of the way up. It is null without a normal map.
     */
    public record Primitive(int node, int skin, int material, float[] positions, float[] normals, float[] uvs,
                            int[] indices, int[] joints, float[] weights, Shape[] shapes, float[] tangents) {
        public Primitive(int node, int skin, int material, float[] positions, float[] normals, float[] uvs, int[] indices, int[] joints, float[] weights, Shape[] shapes) {
            this(node, skin, material, positions, normals, uvs, indices, joints, weights, shapes, null);
        }

        public Primitive(int node, int skin, int material, float[] positions, float[] normals, float[] uvs, int[] indices, int[] joints, float[] weights) {
            this(node, skin, material, positions, normals, uvs, indices, joints, weights, null);
        }

        public int vertexCount() {
            return positions.length / 3;
        }
    }

    /**
     * Images that say more about each pixel of a material, by their number among the textures or -1. {@code normal} is a normal map as in glTF, with
     * its {@code scale}. {@code surface} multiplies the roughness with its green and the metal with its blue. {@code emissive} is light of its own, times
     * {@code red}, {@code green} and {@code blue}, and nobody sees it brighter than its picture. {@code occlusion}, from 0 to 1, is how much the red of
     * {@code surface} darkens the light that comes from everywhere, 0 for not at all. {@code shines} is false when {@code surface} has nothing else to say.
     */
    public record Maps(int normal, float scale, int surface, int emissive, float red, float green, float blue, float occlusion, boolean shines) {
        public Maps(int normal, float scale, int surface, int emissive, float red, float green, float blue) {
            this(normal, scale, surface, emissive, red, green, blue, 0, surface >= 0);
        }
    }

    /**
     * {@code texture} is -1 when the material is a plain colour. {@code roughness} goes from 0, a mirror, to 1, and {@code metallic} from 0 to 1.
     * {@code glint} is one of {@link dev.deritu.blockgine.minecraft.Glint}, or 0 when it is not enchanted.
     * {@code maps} is null when it has no more images.
     */
    public record Material(String name, float red, float green, float blue, float alpha, int texture,
                           float emissive, boolean doubleSided, float roughness, float metallic, int glint, Maps maps) {
        public Material(String name, float red, float green, float blue, float alpha, int texture, float emissive, boolean doubleSided, float roughness, float metallic, int glint) {
            this(name, red, green, blue, alpha, texture, emissive, doubleSided, roughness, metallic, glint, null);
        }

        public Material(String name, float red, float green, float blue, float alpha, int texture, float emissive, boolean doubleSided, float roughness, float metallic) {
            this(name, red, green, blue, alpha, texture, emissive, doubleSided, roughness, metallic, 0);
        }

        /** For files that do not say how the surface is. */
        public Material(String name, float red, float green, float blue, float alpha, int texture, float emissive, boolean doubleSided) {
            this(name, red, green, blue, alpha, texture, emissive, doubleSided, 0.5f, 0);
        }
    }

    /** The encoded image (PNG or JPEG), as it came in the file. A {@code crisp} one is pixel art: its pixels stay sharp. */
    public record Texture(String name, byte[] bytes, boolean crisp) {
        public Texture(String name, byte[] bytes) {
            this(name, bytes, false);
        }
    }

    public record Skin(int[] joints, Matrix4f[] inverseBind) {}

    public final String name;
    public final List<Node> nodes = new ArrayList<>();
    /** The weights of the shape keys of a node when nothing moves them. */
    public final java.util.Map<Integer, float[]> shapes = new java.util.HashMap<>();
    public final List<Primitive> primitives = new ArrayList<>();
    public final List<Material> materials = new ArrayList<>();
    public final List<Texture> textures = new ArrayList<>();
    public final List<Skin> skins = new ArrayList<>();
    public final List<AnimationClip> clips = new ArrayList<>();
    /** Things the importer could not represent exactly. */
    public final List<String> warnings = new ArrayList<>();
    private int[] order;
    /** Made by {@link BakedMesh#simplify}, once for all who show this model. */
    List<BakedMesh.Level> levels;

    public ModelData(String name) {
        this.name = name;
    }

    public int nodeIndex(String nodeName) {
        for (int i = 0; i < nodes.size(); i++) if (nodes.get(i).name().equals(nodeName)) return i;
        return -1;
    }

    public AnimationClip clip(String clipName) {
        for (AnimationClip clip : clips) if (clip.name().equals(clipName)) return clip;
        return null;
    }

    public int triangleCount() {
        int count = 0;
        for (Primitive primitive : primitives) count += primitive.indices().length / 3;
        return count;
    }

    private static final int MAX_TEXTURES = 256;
    private static final long MAX_TEXTURE_BYTES = 128L * 1024 * 1024;

    /** Adds an image. A small file that repeats the same one thousands of times is refused. */
    public void add(Texture texture) {
        long total = texture.bytes().length;
        for (Texture other : textures) total += other.bytes().length;
        if (textures.size() >= MAX_TEXTURES || total > MAX_TEXTURE_BYTES) throw new AssetException(name + ": too many textures");
        textures.add(texture);
    }

    /** Takes all its images as pixel art. */
    public ModelData crisp() {
        textures.replaceAll(texture -> new Texture(texture.name(), texture.bytes(), true));
        return this;
    }

    /** Every index points inside its list and every array has the right length, so drawing and animating never fail because of the file. */
    public void validate() {
        for (Node node : nodes) range(node.parent(), -1, nodes.size(), "parent node");
        evaluationOrder();
        for (Material material : materials) {
            range(material.texture(), -1, textures.size(), "texture");
            if (material.maps() == null) continue;
            range(material.maps().normal(), -1, textures.size(), "normal map");
            range(material.maps().surface(), -1, textures.size(), "image of roughness and metal");
            range(material.maps().emissive(), -1, textures.size(), "emissive image");
        }
        for (Skin skin : skins) {
            for (int joint : skin.joints()) range(joint, 0, nodes.size(), "joint");
            if (skin.inverseBind().length != skin.joints().length) throw new AssetException(name + ": a skin lacks matrices");
        }
        for (Primitive p : primitives) {
            range(p.node(), 0, nodes.size(), "node");
            range(p.material(), 0, materials.size(), "material");
            range(p.skin(), -1, skins.size(), "skin");
            int count = p.vertexCount();
            boolean lengths = p.positions().length == count * 3 && p.normals().length == count * 3 && p.uvs().length == count * 2 && p.indices().length % 3 == 0;
            lengths &= p.tangents() == null || p.tangents().length == count * 4;
            for (int index : p.indices()) range(index, 0, count, "vertex");
            if (p.skin() >= 0) {
                lengths &= p.joints().length == count * 4 && p.weights().length == count * 4;
                for (int joint : p.joints()) range(joint, 0, skins.get(p.skin()).joints().length, "joint");
            }
            if (p.shapes() != null) {
                float[] rest = shapes.get(p.node());
                lengths &= rest != null && rest.length >= p.shapes().length;
                for (Shape shape : p.shapes()) lengths &= shape.positions().length == count * 3 && (shape.normals() == null || shape.normals().length == count * 3);
            }
            if (!lengths) throw new AssetException(name + ": vertex data with a wrong length");
        }
        for (AnimationClip clip : clips) {
            for (AnimationClip.Channel c : clip.channels()) {
                int width = c.width();
                if (c.times().length == 0 || width == 0 || c.values().length != c.times().length * width) throw new AssetException(name + ": animation with a wrong length");
            }
        }
    }

    private void range(int value, int from, int to, String what) {
        if (value < from || value >= to) throw new AssetException(name + ": " + what + " out of range");
    }

    /** Node indices with every parent before its children. */
    public int[] evaluationOrder() {
        if (order != null) return order;
        int[] result = new int[nodes.size()];
        boolean[] placed = new boolean[nodes.size()];
        int count = 0;
        while (count < result.length) {
            int before = count;
            for (int i = 0; i < result.length; i++) {
                int parent = nodes.get(i).parent();
                if (!placed[i] && (parent < 0 || placed[parent])) {
                    placed[i] = true;
                    result[count++] = i;
                }
            }
            if (count == before) throw new AssetException(name + ": the node hierarchy has a cycle");
        }
        return order = result;
    }
}
