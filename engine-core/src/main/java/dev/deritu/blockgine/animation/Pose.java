package dev.deritu.blockgine.animation;

import dev.deritu.blockgine.asset.ModelData;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The local transform of every node of one model instance. */
public final class Pose {
    private final ModelData model;
    private final Vector3f[] translations, scales;
    private final Quaternionf[] rotations;
    private final Matrix4f[] world;
    /** For each node, the weights of its shape keys, or null. */
    private final float[][] shapes;

    public Pose(ModelData model) {
        this.model = model;
        int count = model.nodes.size();
        translations = new Vector3f[count];
        scales = new Vector3f[count];
        rotations = new Quaternionf[count];
        world = new Matrix4f[count];
        shapes = new float[count][];
        model.shapes.forEach((node, weights) -> shapes[node] = weights.clone());
        for (int i = 0; i < count; i++) {
            translations[i] = new Vector3f();
            scales[i] = new Vector3f();
            rotations[i] = new Quaternionf();
            world[i] = new Matrix4f();
        }
        reset();
    }

    public void reset() {
        for (int i = 0; i < translations.length; i++) {
            ModelData.Node node = model.nodes.get(i);
            translations[i].set(node.translation());
            rotations[i].set(node.rotation());
            scales[i].set(node.scale());
        }
        if (!model.shapes.isEmpty()) model.shapes.forEach((node, weights) -> System.arraycopy(weights, 0, shapes[node], 0, weights.length));
    }

    /** Writes the clip over this pose. Bones the model lacks are ignored. */
    public void sample(AnimationClip clip, float time) {
        Vector3f v = new Vector3f();
        Quaternionf q = new Quaternionf();
        for (int i = 0; i < clip.channels().size(); i++) {
            AnimationClip.Channel channel = clip.channels().get(i);
            int node = model.nodeIndex(channel.node());
            float[] times = channel.times(), values = channel.values();
            if (node < 0 || times.length == 0) continue;
            int next = 0;
            while (next < times.length && times[next] <= time) next++;
            int a = Math.max(next - 1, 0), b = Math.min(next, times.length - 1);
            float t = a == b || channel.step() ? 0 : (time - times[a]) / (times[b] - times[a]);
            if (channel.target() == AnimationClip.Target.SHAPES) {
                float[] out = shapes[node];
                int width = channel.width();
                for (int k = 0; out != null && k < Math.min(width, out.length); k++) {
                    out[k] = channel.tangents() != null && a != b ? cubic(channel, a, b, width, k, t, times[b] - times[a])
                            : values[a * width + k] + (values[b * width + k] - values[a * width + k]) * t;
                }
            } else if (channel.tangents() != null && a != b) {
                float seconds = times[b] - times[a];
                if (channel.target() == AnimationClip.Target.ROTATION) {
                    rotations[node].set(cubic(channel, a, b, 4, 0, t, seconds), cubic(channel, a, b, 4, 1, t, seconds), cubic(channel, a, b, 4, 2, t, seconds),
                            cubic(channel, a, b, 4, 3, t, seconds)).normalize();
                } else {
                    Vector3f out = channel.target() == AnimationClip.Target.TRANSLATION ? translations[node] : scales[node];
                    out.set(cubic(channel, a, b, 3, 0, t, seconds), cubic(channel, a, b, 3, 1, t, seconds), cubic(channel, a, b, 3, 2, t, seconds));
                }
            } else if (channel.target() == AnimationClip.Target.ROTATION) {
                q.set(values[b * 4], values[b * 4 + 1], values[b * 4 + 2], values[b * 4 + 3]);
                rotations[node].set(values[a * 4], values[a * 4 + 1], values[a * 4 + 2], values[a * 4 + 3]).slerp(q, t).normalize();
            } else {
                v.set(values[b * 3], values[b * 3 + 1], values[b * 3 + 2]);
                Vector3f out = channel.target() == AnimationClip.Target.TRANSLATION ? translations[node] : scales[node];
                out.set(values[a * 3], values[a * 3 + 1], values[a * 3 + 2]).lerp(v, t);
            }
        }
    }

    /** Hermite spline, as the glTF specification defines it. */
    private static float cubic(AnimationClip.Channel channel, int a, int b, int width, int part, float t, float seconds) {
        float[] values = channel.values(), tangents = channel.tangents();
        float leaves = tangents[(a * 2 + 1) * width + part], arrives = tangents[b * 2 * width + part], t2 = t * t, t3 = t2 * t;
        return (2 * t3 - 3 * t2 + 1) * values[a * width + part] + seconds * (t3 - 2 * t2 + t) * leaves
                + (3 * t2 - 2 * t3) * values[b * width + part] + seconds * (t3 - t2) * arrives;
    }

    public void blend(Pose other, float weight) {
        for (int i = 0; i < translations.length; i++) {
            translations[i].lerp(other.translations[i], weight);
            rotations[i].slerp(other.rotations[i], weight);
            scales[i].lerp(other.scales[i], weight);
            for (int k = 0; shapes[i] != null && k < shapes[i].length; k++) shapes[i][k] += (other.shapes[i][k] - shapes[i][k]) * weight;
        }
    }

    public void copyFrom(Pose other) {
        for (int i = 0; i < translations.length; i++) {
            translations[i].set(other.translations[i]);
            rotations[i].set(other.rotations[i]);
            scales[i].set(other.scales[i]);
            if (shapes[i] != null) System.arraycopy(other.shapes[i], 0, shapes[i], 0, shapes[i].length);
        }
    }

    /** The weights of the shape keys of each node, or null for those without any. */
    public float[][] shapes() {
        return shapes;
    }

    /** Node matrices in model space. The array is reused by the next call. */
    public Matrix4f[] world() {
        for (int node : model.evaluationOrder()) {
            int parent = model.nodes.get(node).parent();
            world[node].translationRotateScale(translations[node], rotations[node], scales[node]);
            if (parent >= 0) world[parent].mul(world[node], world[node]);
        }
        return world;
    }
}
