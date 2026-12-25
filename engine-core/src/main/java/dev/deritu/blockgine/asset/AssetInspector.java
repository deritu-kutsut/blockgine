package dev.deritu.blockgine.asset;

import java.util.ArrayList;
import java.util.List;

/** Measures a model against the budget of a quality profile. It only reports: the source file is never changed. */
public final class AssetInspector {
    public enum Profile {
        MOBILE(5_000, 1024, 40, 2), STANDARD(20_000, 2048, 80, 6), HIGH(100_000, 4096, 160, 16);

        final int triangles, texture, bones, materials;

        Profile(int triangles, int texture, int bones, int materials) {
            this.triangles = triangles;
            this.texture = texture;
            this.bones = bones;
            this.materials = materials;
        }
    }

    public record Report(int triangles, int vertices, int materials, int textures, int largestTexture, int bones, int clips,
                         float width, float height, float depth, List<String> problems) {}

    private AssetInspector() {}

    public static Report inspect(ModelData model, Profile profile) {
        int vertices = 0, largest = 0, bones = 0;
        for (ModelData.Primitive primitive : model.primitives) vertices += primitive.vertexCount();
        for (ModelData.Texture texture : model.textures) largest = Math.max(largest, Images.side(texture.bytes()));
        for (ModelData.Skin skin : model.skins) bones = Math.max(bones, skin.joints().length);
        BakedMesh mesh = new BakedMesh(model);
        float width = mesh.max.x - mesh.min.x, height = mesh.max.y - mesh.min.y, depth = mesh.max.z - mesh.min.z;
        List<String> problems = new ArrayList<>(model.warnings);
        over(problems, "triangles", model.triangleCount(), profile.triangles);
        over(problems, "texture pixels per side", largest, profile.texture);
        over(problems, "bones", bones, profile.bones);
        over(problems, "materials", model.materials.size(), profile.materials);
        float size = Math.max(width, Math.max(height, depth));
        if (!model.primitives.isEmpty() && (size < 0.01f || size > 200)) problems.add("Unusual size: " + size + " m. Check the export scale");
        return new Report(model.triangleCount(), vertices, model.materials.size(), model.textures.size(), largest, bones, model.clips.size(),
                width, height, depth, List.copyOf(problems));
    }

    private static void over(List<String> problems, String what, int value, int limit) {
        if (value > limit) problems.add("Too many " + what + ": " + value + ", the profile allows " + limit);
    }
}
