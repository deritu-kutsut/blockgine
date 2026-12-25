package dev.deritu.blockgine.render;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ModelData;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import org.joml.Matrix4fc;
import org.joml.Vector3fc;

/** Collects what must be drawn and groups it by texture. Models that carry the same image end up in one draw call. */
public final class RenderQueue {
    /** Key of the batch without a texture. */
    public static final String PLAIN = "";
    private static final String CRISP = "#crisp", CUT = "#cut", LIQUID = "#liquid";
    /** How many times in a row the queue is emptied without a texture before it is forgotten. */
    private static final int IDLE = 600;
    /**
     * Two faces on the same plane would flicker, so each model has its own layers, one per node, and the shaders put the higher one in front.
     * What stays is below what moves, and what is painted on the floor is over both. Layer 0 is for loose triangles.
     */
    static final int STILL = 1, MOVING = 64, PAINTED = 128, FEW = 48, MANY = 64;
    private static final int GRIDS = 49, SOME = 14;
    /** The layer of blocks that are only shown where they would be, maybe in the place of others. */
    public static final int GHOST = 63;

    private final Map<String, VertexBatch> batches = new LinkedHashMap<>();
    private final Map<String, ModelData.Texture> textures = new LinkedHashMap<>();
    private final Map<ModelData.Texture, String> hashes;
    /** The keys of {@link #sprite}. */
    private final Map<ModelData.Texture, String> cuts = new IdentityHashMap<>();
    /** The keys of {@link #liquid}. */
    private final Map<ModelData.Texture, String> liquids = new IdentityHashMap<>();
    /** What may be drawn later, by its key. */
    private final Map<String, ModelData.Texture> expected = new HashMap<>();
    /** The images of a batch: the one that others have as their only one, or {@link #PLAIN}, and those of {@link ModelData.Maps}, or null: normals, surface and light. */
    private record Look(String key, String[] images) {}

    /** The looks of materials with more images, and the batches whose key is not the one of an image. */
    private final Map<ModelData.Material, Look> made;
    private final Map<String, Look> looks = new HashMap<>();
    private Detail.Eye eye;
    /** The batches with levels, which nobody shares. */
    private int details;
    /** The levels of the models that nobody else remembers: how many of each there are in this frame, and then the level of each one. */
    private final Map<BakedMesh, int[]> remembered = new IdentityHashMap<>();
    private int[] remap = new int[1024];
    private int layers, paints;

    public RenderQueue() {
        hashes = new IdentityHashMap<>();
        made = new IdentityHashMap<>();
    }

    /** Another queue that recognises the same textures. */
    public RenderQueue(RenderQueue shared) {
        hashes = shared.hashes;
        made = shared.made;
    }

    /** Empties the queue but keeps the memory of what was drawn not long ago. */
    public void clear() {
        layers = paints = details = 0;
        // Those that were not drawn in the last frame are forgotten.
        if (!remembered.isEmpty()) remembered.values().removeIf(levels -> {
            boolean gone = levels[0] == 0;
            levels[0] = 0;
            return gone;
        });
        batches.entrySet().removeIf(entry -> {
            entry.getValue().clear();
            if (entry.getValue().idle() < IDLE) return false;
            Look look = looks.remove(entry.getKey());
            if (look != null) {
                // Another batch with the same images asks for them again when it is drawn.
                for (String image : look.images) if (image != null) textures.remove(image);
                hashes.values().removeIf(hash -> {
                    for (String image : look.images) if (image != null && image.startsWith(hash)) return true;
                    return false;
                });
                made.values().removeIf(look::equals);
                return true;
            }
            textures.remove(entry.getKey());
            cuts.values().removeIf(entry.getKey()::equals);
            liquids.values().removeIf(entry.getKey()::equals);
            hashes.values().removeIf(hash -> hash.equals(entry.getKey()) || (hash + CUT).equals(entry.getKey()) || (hash + LIQUID).equals(entry.getKey()));
            return true;
        });
    }

    /** Whether the image behind a batch key is pixel art. */
    public static boolean crisp(String key) {
        return key.endsWith(CRISP) || cut(key) || liquid(key) || key.contains(CRISP + "#");
    }

    /** Whether the image behind a batch key has holes. The others are drawn whole, and only {@link #sprite} makes these. */
    public static boolean cut(String key) {
        return key.endsWith(CUT);
    }

    /** Whether a batch is seen through: the one of {@link #liquid}, which goes after everything else, from the first triangle to the last one. */
    public static boolean liquid(String key) {
        return key.endsWith(LIQUID);
    }

    private String key(ModelData.Texture texture) {
        return hashes.computeIfAbsent(texture, t -> AssetDatabase.hash(t.bytes()) + (t.crisp() ? CRISP : ""));
    }

    /** The end of the key of an image that is not a colour. When it cannot be read it does nothing, and each kind has another way to do nothing. */
    public static final String NORMALS = "#normals", SURFACE = "#surface", LIGHT = "#light";
    private static final String[] KINDS = {"", NORMALS, SURFACE, LIGHT};

    private Look look(ModelData model, ModelData.Material material) {
        Look known = made.get(material);
        if (known != null) return known;
        String[] images = new String[4];
        int[] of = {material.texture(), material.maps().normal(), material.maps().surface(), material.maps().emissive()};
        images[0] = PLAIN;
        for (int i = 0; i < 4; i++) {
            if (of[i] < 0) continue;
            ModelData.Texture texture = model.textures.get(of[i]);
            images[i] = i == 0 ? key(texture) : AssetDatabase.hash(texture.bytes()) + (texture.crisp() ? CRISP : "") + KINDS[i];
        }
        Look look = new Look(images[0] + "+" + images[1] + "+" + images[2] + "+" + images[3], images);
        made.put(material, look);
        return look;
    }

    /** This model may be drawn at any moment, so its pictures are kept ready even while nobody sees it. */
    public void expect(BakedMesh mesh) {
        for (BakedMesh.Part part : mesh.parts) {
            ModelData.Material material = mesh.model.materials.get(part.material());
            int texture = material.texture();
            if (texture >= 0) expect(mesh.model.textures.get(texture), false);
            if (material.maps() == null) continue;
            Look look = look(mesh.model, material);
            for (int i = 1; i < 4; i++) if (look.images[i] != null) expected.put(look.images[i], picture(mesh.model, material, i));
        }
    }

    private static ModelData.Texture picture(ModelData model, ModelData.Material material, int kind) {
        return model.textures.get(kind == 0 ? material.texture() : kind == 1 ? material.maps().normal() : kind == 2 ? material.maps().surface() : material.maps().emissive());
    }

    /** From now on, models that move are drawn with the detail that this camera can see. Without it they are whole. */
    public void seenFrom(Camera camera) {
        if (eye == null) eye = new Detail.Eye();
        eye.set(camera);
    }

    /** The level of a model that had another one in the last frame. */
    int level(BakedMesh mesh, Matrix4fc transform, int before) {
        return Detail.of(mesh, transform, eye, before);
    }

    /** The same when only the queue remembers it, by the turn of the model among its equals. */
    private int level(BakedMesh mesh, Matrix4fc transform) {
        if (mesh.levels().isEmpty() || eye == null) return 0;
        int[] levels = remembered.computeIfAbsent(mesh, m -> new int[4]);
        int turn = ++levels[0];
        if (turn == levels.length) remembered.put(mesh, levels = Arrays.copyOf(levels, turn * 2));
        return levels[turn] = Detail.of(mesh, transform, eye, levels[turn]);
    }

    /** {@code cut} is for those of {@link #sprite}. */
    public void expect(ModelData.Texture picture, boolean cut) {
        expected.put(key(picture) + (cut ? CUT : ""), picture);
    }

    /** The same for {@link #liquid}. */
    public void expectLiquid(ModelData.Texture picture) {
        expected.put(key(picture) + LIQUID, picture);
    }

    public Map<String, ModelData.Texture> expected() {
        return expected;
    }

    public void add(BakedMesh mesh, Matrix4fc transform) {
        add(mesh, mesh.rest, transform, 0xFFFFFFFF, 0);
    }

    /** {@code vertices} comes from {@link BakedMesh#deform}, and without its tangents normal maps are not seen, unless it is {@link BakedMesh#rest}. {@code tint} multiplies the colour and {@code glow} ignores the lights. */
    public void add(BakedMesh mesh, float[] vertices, Matrix4fc transform, int tint, float glow) {
        add(mesh, vertices, transform, tint, glow, -1, -1);
    }

    /** {@code roughness} and {@code metallic} below 0 are the ones of each material. */
    public void add(BakedMesh mesh, float[] vertices, Matrix4fc transform, int tint, float glow, float roughness, float metallic) {
        add(mesh, level(mesh, transform), vertices, vertices == mesh.rest ? mesh.tangents : null, transform, tint, glow, roughness, metallic);
    }

    /** With the vertices of that level. */
    void add(BakedMesh mesh, int level, float[] vertices, float[] tangents, Matrix4fc transform, int tint, float glow, float roughness, float metallic) {
        add(mesh, level, null, vertices, tangents, transform, tint, glow, roughness, metallic, MOVING, layers, MANY);
        layers = (layers + mesh.layerCount) % MANY;
    }

    /** One that stays where it is, in its rest pose, among others that may touch it. {@code layers} knows all of them, also those of other queues. */
    public void add(BakedMesh mesh, Matrix4fc transform, float roughness, float metallic, Layers layers) {
        add(mesh, transform, roughness, metallic, layers.of(mesh, transform));
    }

    /** {@code layer} comes from {@link Layers#of}. One with levels goes in batches of its own, with all of them, for the renderer to choose. */
    public void add(BakedMesh mesh, Matrix4fc transform, float roughness, float metallic, int layer) {
        add(mesh, 0, mesh.levels().isEmpty() ? null : new Detail(mesh, transform), mesh.rest, mesh.tangents, transform, 0xFFFFFFFF, 0, roughness, metallic, STILL, layer, FEW);
    }

    private void add(BakedMesh mesh, int level, Detail detail, float[] vertices, float[] tangents, Matrix4fc transform, int tint, float glow, float roughness, float metallic, int from, int layer, int many) {
        if (remap.length < mesh.vertexCount) remap = new int[mesh.vertexCount * 3 / 2];
        for (BakedMesh.Part part : mesh.parts(level)) {
            ModelData.Material material = mesh.model.materials.get(part.material());
            String key = PLAIN;
            VertexBatch.Images images = null;
            Look look = null;
            if (material.maps() != null) {
                look = look(mesh.model, material);
                key = look.key;
                for (int i = 0; i < 4; i++) if (look.images[i] != null && !look.images[i].isEmpty()) textures.putIfAbsent(look.images[i], picture(mesh.model, material, i));
                images = images(material.maps(), tangents, transform, roughness < 0, metallic < 0);
            } else if (material.texture() >= 0) {
                ModelData.Texture texture = mesh.model.textures.get(material.texture());
                key = key(texture);
                textures.putIfAbsent(key, texture);
            }
            int color = 0xFF000000 | channel(material.red(), tint >> 16) << 16 | channel(material.green(), tint >> 8) << 8 | channel(material.blue(), tint);
            float shine = Math.max(glow, material.emissive());
            int surface = VertexBatch.surface(roughness < 0 ? material.roughness() : roughness, metallic < 0 ? material.metallic() : metallic) | material.glint() << 24;
            Arrays.fill(remap, 0, mesh.vertexCount, -1);
            if (detail != null) {
                if (look == null) look = new Look(key, new String[] {key, null, null, null});
                key += "+" + details++;
            }
            if (look != null) looks.putIfAbsent(key, look);
            if (detail == null) batch(key).add(mesh, level, part, remap, vertices, transform, color, shine, surface, layer, from, many, images);
            else batch(key).add(mesh, detail, part, remap, transform, color, shine, surface, layer, from, many, images);
        }
    }

    /** A value that the scene gives to a model counts for all of it, so then its image does not. */
    private static VertexBatch.Images images(ModelData.Maps maps, float[] tangents, Matrix4fc transform, boolean rough, boolean metal) {
        // Nothing is brighter than its picture, but the colour stays.
        float most = Math.max(1, Math.max(maps.red(), Math.max(maps.green(), maps.blue())));
        int light = maps.emissive() < 0 ? 0 : channel(maps.red() / most, 255) << 16 | channel(maps.green() / most, 255) << 8 | channel(maps.blue() / most, 255);
        return new VertexBatch.Images(maps.normal() < 0 ? null : tangents, maps.scale(), transform.determinant3x3() < 0, light, maps.surface() < 0 ? 0 : (rough && maps.shines() ? 1 : 0) | (metal && maps.shines() ? 2 : 0) | Math.round(maps.occlusion() * 63) << 2);
    }

    /** Triangles as they are, in the world. {@code texture} is null for a plain colour. */
    public void add(ModelData.Texture texture, float[] positions, float[] normals, float[] uvs, int[] indices, int color, float glow, float roughness, float metallic) {
        add(texture, positions, normals, uvs, indices, color, glow, roughness, metallic, 0);
    }

    /** The layer of a grid of blocks by its number, so that two of them may share a place. */
    public static int grid(int number) {
        return number % (SOME + 1) == 0 ? 0 : GRIDS + number % (SOME + 1) - 1;
    }

    /** {@code layer} is one of {@link #grid} or {@link #GHOST}. */
    public void add(ModelData.Texture texture, float[] positions, float[] normals, float[] uvs, int[] indices, int color, float glow, float roughness, float metallic, int layer) {
        add(texture, positions, normals, uvs, indices, color, glow, roughness, metallic, layer, null);
    }

    /** {@code sways} says how far the wind moves each vertex, from 0 to 63, or is null. */
    public void add(ModelData.Texture texture, float[] positions, float[] normals, float[] uvs, int[] indices, int color, float glow, float roughness, float metallic, int layer, byte[] sways) {
        String key = texture == null ? PLAIN : key(texture);
        if (texture != null) textures.putIfAbsent(key, texture);
        batch(key).add(positions, normals, uvs, indices, 0xFF000000 | color, glow, VertexBatch.surface(roughness, metallic) | layer << 16, sways);
    }

    private static int channel(float value, int tint) {
        return Math.round(Math.clamp(value, 0, 1) * (tint & 255));
    }

    private VertexBatch batch(String key) {
        return batches.computeIfAbsent(key, k -> new VertexBatch());
    }

    /** The last one painted is over the others. */
    private int paint() {
        return PAINTED + Math.min(paints++, MANY - 1);
    }

    /** A flat ring on the floor. {@code inner} 0 makes a disc. */
    public void ring(float x, float y, float z, float inner, float outer, int color, float glow) {
        int parts = 40, layer = paint();
        VertexBatch batch = batch(PLAIN);
        for (int i = 0; i < parts; i++) {
            float a = (float) (Math.PI * 2 * i / parts), b = (float) (Math.PI * 2 * (i + 1) / parts);
            float ax = (float) Math.cos(a), az = (float) Math.sin(a), bx = (float) Math.cos(b), bz = (float) Math.sin(b);
            batch.triangle(new float[] {x + ax * inner, y, z + az * inner, x + bx * outer, y, z + bz * outer, x + ax * outer, y, z + az * outer}, color, 0, 1, 0, glow, layer);
            if (inner > 0) {
                batch.triangle(new float[] {x + ax * inner, y, z + az * inner, x + bx * inner, y, z + bz * inner, x + bx * outer, y, z + bz * outer}, color, 0, 1, 0, glow, layer);
            }
        }
    }

    /** A flat strip on the floor that goes from here towards {@code yaw}, between two distances. */
    public void strip(float x, float y, float z, float yaw, float from, float to, float width, int color, float glow) {
        float sin = (float) Math.sin(yaw), cos = (float) Math.cos(yaw), sideX = cos * width / 2, sideZ = -sin * width / 2;
        float ax = x + sin * from, az = z + cos * from, bx = x + sin * to, bz = z + cos * to;
        int layer = paint();
        VertexBatch batch = batch(PLAIN);
        batch.triangle(new float[] {ax - sideX, y, az - sideZ, ax + sideX, y, az + sideZ, bx + sideX, y, bz + sideZ}, color, 0, 1, 0, glow, layer);
        batch.triangle(new float[] {ax - sideX, y, az - sideZ, bx + sideX, y, bz + sideZ, bx - sideX, y, bz - sideZ}, color, 0, 1, 0, glow, layer);
    }

    /** A small diamond, used for particles. */
    public void spark(float x, float y, float z, float size, int color, float glow) {
        VertexBatch batch = batch(PLAIN);
        for (int i = 0; i < 8; i++) {
            float sx = (i & 1) == 0 ? size : -size, sy = (i & 2) == 0 ? size * 1.5f : -size * 1.5f, sz = (i & 4) == 0 ? size : -size;
            boolean flip = sx * sy * sz < 0;
            float[] corners = flip ? new float[] {x + sx, y, z, x, y + sy, z, x, y, z + sz} : new float[] {x, y, z + sz, x, y + sy, z, x + sx, y, z};
            batch.triangle(corners, color, sx, sy, sz, glow, 0);
        }
    }

    /** A piece of a picture that faces the camera, without its clear pixels. {@code right} and {@code up} are half of its sides, and {@code uv} its left, top, right and bottom. */
    public void sprite(ModelData.Texture picture, Vector3fc at, Vector3fc right, Vector3fc up, float[] uv, int color, float glow) {
        String key = cuts.computeIfAbsent(picture, p -> key(p) + CUT);
        textures.putIfAbsent(key, picture);
        batch(key).quad(at, right, up, uv, color, glow);
    }

    /** The batch of what is seen through, for whoever puts its triangles from the furthest one to the closest one. */
    public VertexBatch liquid(ModelData.Texture picture) {
        String key = liquids.computeIfAbsent(picture, p -> key(p) + LIQUID);
        textures.putIfAbsent(key, picture);
        return batch(key);
    }

    public Map<String, VertexBatch> batches() {
        return batches;
    }

    /**
     * The keys of the images of a batch: its colour, which may be {@link #PLAIN}, its normal map, the one of occlusion, roughness and metal, and the one of its
     * light. The last three may be null. Returns null when the key of the batch is the one of its only image.
     */
    public String[] images(String key) {
        Look look = looks.get(key);
        return look == null ? null : look.images;
    }

    /** The image of the colour behind a batch key, or any other image by its key, or null when this queue neither expects it nor has drawn it for a while. */
    public ModelData.Texture texture(String key) {
        Look look = looks.get(key);
        if (look != null) return look.images[0].isEmpty() ? null : texture(look.images[0]);
        ModelData.Texture drawn = textures.get(key);
        return drawn != null ? drawn : expected.get(key);
    }
}
