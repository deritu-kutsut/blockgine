package dev.deritu.blockgine.render;

import dev.deritu.blockgine.animation.Animator;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ModelData;
import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4f;

/** An animated copy of a model, with other models held by its bones. */
public final class ModelInstance {
    private record Attachment(int node, BakedMesh mesh, Matrix4f offset) {}

    public final BakedMesh mesh;
    public final Animator animator;
    private final float[] vertices, tangents;
    /** The one of {@link Detail} in the last frame. */
    private int level;
    private final List<Attachment> attachments = new ArrayList<>();

    public ModelInstance(BakedMesh mesh) {
        this(mesh, new Animator(mesh.model));
    }

    private ModelInstance(BakedMesh mesh, Animator animator) {
        this.mesh = mesh;
        this.animator = animator;
        vertices = mesh.rest.clone();
        tangents = mesh.tangents == null ? null : mesh.tangents.clone();
    }

    public ModelInstance attach(String bone, BakedMesh held, Matrix4f offset) {
        int node = mesh.model.nodeIndex(bone);
        if (node < 0) throw new IllegalArgumentException(mesh.model.name + " has no bone " + bone);
        attachments.add(new Attachment(node, held, offset));
        return this;
    }

    /** Lets go of everything that its bones hold. */
    public void detach() {
        attachments.clear();
    }

    /** Another model with the same bones, which goes on with this animation. Nothing hangs from it. */
    public ModelInstance changed(BakedMesh other) {
        if (!mesh.model.nodes.stream().map(ModelData.Node::name).toList().equals(other.model.nodes.stream().map(ModelData.Node::name).toList())) {
            throw new IllegalArgumentException(other.model.name + " has other bones than " + mesh.model.name);
        }
        return new ModelInstance(other, animator);
    }

    /** One that plays an animation of its own file again and again, or null if the file has none with that name. */
    public static ModelInstance playing(BakedMesh mesh, String animation) {
        if (mesh == null || animation == null || animation.isBlank()) return null;
        for (var clip : mesh.model.clips) {
            if (!clip.name().equalsIgnoreCase(animation.strip())) continue;
            ModelInstance instance = new ModelInstance(mesh);
            instance.animator.state(clip.name(), clip, true, 1);
            return instance;
        }
        return null;
    }

    public void draw(RenderQueue queue, Matrix4f transform, int tint, float glow) {
        draw(queue, transform, tint, glow, -1, -1);
    }

    /** {@code roughness} and {@code metallic} below 0 are the ones of each material. */
    public void draw(RenderQueue queue, Matrix4f transform, int tint, float glow, float roughness, float metallic) {
        Matrix4f[] world = animator.world();
        level = queue.level(mesh, transform, level);
        mesh.deform(world, animator.shapes(), vertices, tangents, level);
        queue.add(mesh, level, vertices, tangents, transform, tint, glow, roughness, metallic);
        for (Attachment a : attachments) {
            queue.add(a.mesh, a.mesh.rest, new Matrix4f(transform).mul(world[a.node]).mul(a.offset), tint, glow);
        }
    }
}
