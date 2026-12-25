package dev.deritu.blockgine.minecraft;

import dev.deritu.blockgine.asset.AssetException;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.minecraft.MinecraftModels.Face;
import dev.deritu.blockgine.minecraft.MinecraftModels.Part;
import dev.deritu.blockgine.minecraft.Mobs.Body;
import dev.deritu.blockgine.minecraft.Mobs.Layer;
import dev.deritu.blockgine.minecraft.Mobs.Mob;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The joints of a mob while its model is made. Everything here measures as in Minecraft: sixteenths of a block, Y down and the face towards -Z. The
 * model has metres, Y up and the face towards +Z.
 *
 * <p>Two joints of our own hold the ones of Minecraft: {@code root}, with the size, and {@code all}, at the feet, which moves the whole body.
 */
final class MobRig {
    static final float PIXEL = 1 / 16f, PI = (float) Math.PI;
    /** Where Minecraft has the floor, below the origin of its models. */
    private static final float FLOOR = 24.016f;
    /** More than any mob, for what a mod could make. */
    private static final int MAX_PARTS = 512, MAX_DEEP = 32, MAX_FACES = 20_000;
    /** Turns what Minecraft measures into metres. */
    private static final Matrix4f METRES = new Matrix4f().scale(PIXEL, -PIXEL, -PIXEL);

    static final class Joint {
        /** Not two joints share the first. The second is the name that Minecraft gives it. */
        final String name, called;
        final Joint parent;
        final Mesh mesh = new Mesh();
        /** x, y, z, the turns around X, Y and Z, and the scale in X, Y and Z: as Minecraft makes the shape, and in the pose of this moment. */
        final float[] rest = new float[9], now = new float[9];

        private Joint(String name, String called, Joint parent) {
            this.name = name;
            this.called = called;
            this.parent = parent;
            Arrays.fill(rest, 6, 9, 1);
        }

        private static Matrix4f matrix(float[] p) {
            return new Matrix4f().translation(p[0], p[1], p[2]).rotateZYX(p[5], p[4], p[3]).scale(p[6], p[7], p[8]);
        }

        /** From the floor below the mob, without the size. */
        Matrix4f world() {
            return parent == null ? new Matrix4f() : parent.world().mul(matrix(now));
        }

        Vector3f place(float[] pose) {
            return new Vector3f(pose[0], -pose[1], -pose[2]).mul(PIXEL);
        }

        Quaternionf turn(float[] pose) {
            Quaternionf q = new Quaternionf().rotationZYX(pose[5], pose[4], pose[3]);
            return q.set(q.x, -q.y, -q.z, q.w);
        }
    }

    /** A face that waits for the pose at rest. {@code at} takes it to its joint. */
    private record Drawn(Joint joint, Matrix4f at, Face face, Sprite sprite, Layer layer) {}

    final Mob mob;
    final ModelData model;
    final List<Joint> joints = new ArrayList<>();
    /** By the name that Minecraft gives them. */
    private final Map<String, Joint> named = new HashMap<>();
    private final Set<String> used = new HashSet<>();
    private final List<Drawn> faces = new ArrayList<>();
    private final Map<String, Sprite> sprites = new HashMap<>();
    private final MinecraftModels minecraft;
    final Joint root, all;
    /** The box of the mob at rest from the floor below it, in pixels. */
    final Vector3f low = new Vector3f(Float.MAX_VALUE), high = new Vector3f(-Float.MAX_VALUE);

    MobRig(String name, Mob mob, MinecraftModels minecraft) {
        this.mob = mob;
        this.minecraft = minecraft;
        this.model = new ModelData(name);
        root = joint("root", null);
        all = joint("all", root);
    }

    /** The joint that Minecraft calls so, or null. */
    Joint get(String name) {
        return named.get(name);
    }

    private Joint joint(String name, Joint parent) {
        if (joints.size() >= MAX_PARTS) throw new AssetException("Too many parts");
        String unique = name;
        for (int i = 2; !used.add(unique); i++) unique = name + "_" + i;
        Joint joint = new Joint(unique, name, parent);
        joints.add(joint);
        if (parent != null) named.putIfAbsent(name, joint);
        return joint;
    }

    /** Puts the shapes one over another: the parts of the same name move together. */
    void build() {
        boolean plain = true;
        for (Layer layer : mob.layers()) {
            Part shape = minecraft.mob(layer.shape());
            if (shape == null) {
                if (minecraft != MinecraftModels.NONE) model.warnings.add("Minecraft has no shape " + layer.shape());
                continue;
            }
            plain = false;
            add(shape, "model", all, new Matrix4f(), layer, sprite(layer.texture()), 0);
        }
        if (plain) {
            Layer layer = new Layer("", "", 0x8C7B6B, false, false);
            add(MobStandIn.of(mob), "model", all, new Matrix4f(), layer, Sprite.of("plain", 1, 1, new int[] {0xFFFFFFFF}), 0);
        }
        model().rest[1] -= FLOOR;
    }

    /** The origin of the shape, as Minecraft has it. */
    private Joint model() {
        return joints.get(2);
    }

    /** Leaves every joint as Minecraft makes it. */
    void reset() {
        for (Joint joint : joints) System.arraycopy(joint.rest, 0, joint.now, 0, 9);
    }

    private Sprite sprite(String texture) {
        String path = "textures/entity/" + texture + ".png";
        return sprites.computeIfAbsent(path, key -> {
            byte[] file = minecraft.read(path);
            if (file == null) model.warnings.add("There is no " + path);
            return file == null ? Sprite.MISSING : Sprite.read("minecraft:" + path, file);
        });
    }

    /** {@code off} is how far the parent of this part is from the joint that it shares with another layer. */
    private void add(Part part, String name, Joint parent, Matrix4f off, Layer layer, Sprite sprite, int depth) {
        if (depth > MAX_DEEP) throw new AssetException("Too many parts inside others");
        if (mob.hidden().contains(part.name())) return;
        Matrix4f place = new Matrix4f(off).translate(part.x(), part.y(), part.z()).rotateZYX(part.turnZ(), part.turnY(), part.turnX()).scale(part.scaleX(), part.scaleY(), part.scaleZ());
        Joint joint = null;
        for (Joint other : joints) if (other.parent == parent && other.called.equals(name)) joint = other;
        if (joint == null && off.equals(new Matrix4f(), 1e-4f)) {
            joint = joint(name, parent);
            float[] pose = {part.x(), part.y(), part.z(), part.turnX(), part.turnY(), part.turnZ(), part.scaleX(), part.scaleY(), part.scaleZ()};
            System.arraycopy(pose, 0, joint.rest, 0, 9);
        }
        // A part that only this layer has, inside one that is not in its place, goes with its parent.
        Matrix4f rest = joint == null ? place : Joint.matrix(joint.rest).invert().mul(place);
        if (joint == null) joint = parent;
        for (Face face : part.faces()) {
            if (faces.size() >= MAX_FACES) throw new AssetException("Too many faces");
            faces.add(new Drawn(joint, rest, face, sprite, layer));
        }
        for (Part child : part.children()) add(child, child.name(), joint, rest, layer, sprite, depth + 1);
    }

    /** Makes the faces, once the joints are in the pose at rest, and stands the mob on the floor. */
    void draw() {
        // Who flies is measured on the floor.
        float height = all.now[1];
        all.now[1] = 0;
        Map<Joint, Matrix4f> worlds = new HashMap<>();
        for (Joint joint : joints) worlds.put(joint, joint.world());
        List<Drawn> solid = new ArrayList<>();
        for (Drawn drawn : faces) {
            Matrix4f world = new Matrix4f(worlds.get(drawn.joint)).mul(drawn.at);
            Drawn there = new Drawn(drawn.joint, world, drawn.face, drawn.sprite, drawn.layer);
            for (int i = 0; i < 4; i++) {
                Vector3f p = world.transformPosition(corner(drawn.face, i));
                low.min(p);
                high.max(p);
            }
            if (!drawn.layer.clear()) solid.add(there);
        }
        for (Drawn drawn : faces) {
            Sprite sprite = drawn.sprite;
            Face face = drawn.face;
            if (drawn.layer.clear()) {
                float[] c = face.corners();
                sprite = through(new Matrix4f(worlds.get(drawn.joint)).mul(drawn.at), face, sprite, solid);
                if (sprite != drawn.sprite) face = new Face(new float[] {c[0], c[1], c[2], 0, 0, c[5], c[6], c[7], 0, 1, c[10], c[11], c[12], 1, 1, c[15], c[16], c[17], 1, 0},
                        face.normalX(), face.normalY(), face.normalZ());
            }
            Mesh mesh = drawn.joint.mesh;
            mesh.glow = drawn.layer.glow() ? 1 : 0;
            Matrix4f metres = new Matrix4f(METRES).mul(drawn.at);
            // The first corner, and of its neighbours the one below it in the picture and the one beside it.
            float[] c = face.corners();
            boolean below = Math.abs(c[5 + 3] - c[3]) * sprite.width <= Math.abs(c[5 + 4] - c[4]) * sprite.height;
            int b = below ? 1 : 3, d = below ? 3 : 1;
            mesh.face(sprite, drawn.layer.color(), true, metres.transformPosition(corner(face, 0)), metres.transformPosition(corner(face, b)), metres.transformPosition(corner(face, d)),
                    c[3], c[4], c[d * 5 + 3], c[b * 5 + 4], metres.transformDirection(new Vector3f(face.normalX(), face.normalY(), face.normalZ())));
        }
        if (faces.isEmpty()) {
            low.zero();
            high.zero();
        }
        // The legs of a squid hang below the floor.
        all.now[1] = height;
        if (high.y > 0.5f) {
            model().rest[1] -= high.y;
            model().now[1] -= high.y;
            low.y -= high.y;
            high.y = 0;
        }
    }

    private static Vector3f corner(Face face, int index) {
        float[] c = face.corners();
        return new Vector3f(c[index * 5], c[index * 5 + 1], c[index * 5 + 2]);
    }

    /**
     * A face that lets see through, with what is behind it painted on: the pictures here are solid. It is as seen from the front, so it is only
     * right for what wraps the rest closely, as the outside of a slime does.
     */
    private static Sprite through(Matrix4f world, Face face, Sprite sprite, List<Drawn> solid) {
        float[] c = face.corners();
        int wide = Math.round(Math.max(Math.abs(c[8] - c[3]), Math.abs(c[18] - c[3])) * sprite.width), tall = Math.round(Math.max(Math.abs(c[9] - c[4]), Math.abs(c[19] - c[4])) * sprite.height);
        if (wide < 1 || tall < 1 || (long) wide * tall * solid.size() > 4_000_000) return sprite;
        Vector3f a = world.transformPosition(corner(face, 0)), down = world.transformPosition(corner(face, 1)).sub(a), right = world.transformPosition(corner(face, 3)).sub(a);
        Vector3f in = world.transformDirection(new Vector3f(face.normalX(), face.normalY(), face.normalZ())).normalize().negate();
        int[] pixels = new int[wide * tall];
        for (int y = 0; y < tall; y++) {
            for (int x = 0; x < wide; x++) {
                float s = (x + 0.5f) / wide, t = (y + 0.5f) / tall;
                float u = c[3] + (c[8] - c[3]) * t + (c[18] - c[3]) * s, v = c[4] + (c[9] - c[4]) * t + (c[19] - c[4]) * s;
                int over = sprite.at(u, v);
                if (!Sprite.seen(over)) continue;
                Vector3f from = new Vector3f(a).fma(s, right).fma(t, down);
                float near = Float.MAX_VALUE;
                int under = over;
                for (Drawn other : solid) {
                    Vector3f o = other.at.transformPosition(corner(other.face, 0)), b = other.at.transformPosition(corner(other.face, 1)).sub(o),
                            d = other.at.transformPosition(corner(other.face, 3)).sub(o), n = new Vector3f(b).cross(d);
                    float slope = n.dot(in);
                    if (Math.abs(slope) < 1e-5f) continue;
                    float far = new Vector3f(o).sub(from).dot(n) / slope;
                    if (far < -0.01f || far >= near - 0.001f) continue;
                    Vector3f hit = new Vector3f(from).fma(far, in).sub(o);
                    float q = hit.dot(b) / b.lengthSquared(), p = hit.dot(d) / d.lengthSquared();
                    if (q < 0 || q > 1 || p < 0 || p > 1) continue;
                    float[] k = other.face.corners();
                    int color = other.sprite.at(k[3] + (k[8] - k[3]) * q + (k[18] - k[3]) * p, k[4] + (k[9] - k[4]) * q + (k[19] - k[4]) * p);
                    if (!Sprite.seen(color)) continue;
                    near = far;
                    under = color;
                }
                pixels[y * wide + x] = Raster.over(over, 0xFFFFFF, 1, under | 0xFF000000) | 0xFF000000;
            }
        }
        return Sprite.of(sprite.texture.name(), wide, tall, pixels);
    }

    /** Copies a model, such as an item, into a joint. {@code place} is in blocks from the joint, with Y up and the face towards +Z. */
    void put(Joint joint, ModelData thing, Matrix4f place) {
        int index = joints.indexOf(joint);
        Matrix4f turn = place.normal(new Matrix4f());
        for (ModelData.Primitive p : thing.primitives) {
            float[] positions = p.positions().clone(), normals = p.normals().clone();
            for (int i = 0; i < positions.length; i += 3) {
                Vector3f at = place.transformPosition(new Vector3f(positions[i], positions[i + 1], positions[i + 2]));
                Vector3f out = turn.transformDirection(new Vector3f(normals[i], normals[i + 1], normals[i + 2])).normalize();
                for (int k = 0; k < 3; k++) {
                    positions[i + k] = at.get(k);
                    normals[i + k] = out.get(k);
                }
            }
            ModelData.Material m = thing.materials.get(p.material());
            int texture = m.texture();
            if (texture >= 0) {
                ModelData.Texture image = thing.textures.get(texture);
                texture = model.textures.indexOf(image);
                if (texture < 0) {
                    texture = model.textures.size();
                    model.add(image);
                }
            }
            model.materials.add(new ModelData.Material(m.name(), m.red(), m.green(), m.blue(), m.alpha(), texture, m.emissive(), m.doubleSided(), m.roughness(), m.metallic()));
            model.primitives.add(new ModelData.Primitive(index, -1, model.materials.size() - 1, positions, normals, p.uvs(), p.indices(), null, null));
        }
        model.warnings.addAll(thing.warnings);
    }

    /** Two pictures that cross, as the mushrooms on a mooshroom. {@code place} is in blocks from the body, as Minecraft measures. */
    void cross(Joint joint, String texture, Matrix4f place) {
        String path = "textures/block/" + texture + ".png";
        byte[] file = minecraft.read(path);
        if (file == null) return;
        Sprite sprite = sprites.computeIfAbsent(path, key -> Sprite.read("minecraft:" + path, file));
        Matrix4f metres = new Matrix4f(METRES).mul(joint.world().invert()).mul(model().world()).scale(16).mul(place);
        for (int side = 0; side < 4; side++) {
            float x1 = side < 2 ? 0.05f : 0.95f, x2 = 1 - x1, z1 = side % 2 == 0 ? 0.05f : 0.95f, z2 = 1 - z1;
            Vector3f out = metres.transformDirection(new Vector3f(z1 - z2, 0, x2 - x1));
            joint.mesh.face(sprite, 0xFFFFFF, true, metres.transformPosition(new Vector3f(x1, 1, z1)), metres.transformPosition(new Vector3f(x1, 0, z1)),
                    metres.transformPosition(new Vector3f(x2, 1, z2)), 0, 0, 1, 1, out);
        }
    }

    /** Where the hand of an arm holds things: at its end, in the middle, and a bit forward. */
    Joint hand(String arm, String name) {
        Joint at = named.get(arm);
        if (at == null) return null;
        float left = Float.MAX_VALUE, right = -Float.MAX_VALUE, end = 0;
        for (Drawn drawn : faces) {
            if (drawn.joint != at) continue;
            for (int i = 0; i < 4; i++) {
                Vector3f p = drawn.at.transformPosition(corner(drawn.face, i));
                left = Math.min(left, p.x);
                right = Math.max(right, p.x);
                end = Math.max(end, p.y);
            }
        }
        if (left > right) return null;
        Joint hand = joint(name, at);
        boolean small = mob.name().equals("vex");
        float scale = small ? 0.55f : 1;
        hand.rest[0] = Math.round(left + right) / 2f;
        hand.rest[1] = small ? 4.1f : Math.round(end);
        hand.rest[2] = small ? -0.4f : -2;
        // The things point to the front and stand on their edge.
        hand.rest[3] = PI / 2;
        hand.rest[5] = PI;
        Arrays.fill(hand.rest, 6, 9, scale);
        System.arraycopy(hand.rest, 0, hand.now, 0, 9);
        return hand;
    }

    /** Hands over the joints and their faces. The clips come later. */
    void finish(float size) {
        Arrays.fill(root.now, 6, 9, size * mob.scale());
        for (Joint joint : joints) {
            float[] r = joint.now;
            model.nodes.add(new ModelData.Node(joint.name, joints.indexOf(joint.parent), joint.place(r), joint.turn(r), new Vector3f(r[6], r[7], r[8])));
        }
        for (int i = 0; i < joints.size(); i++) joints.get(i).mesh.addTo(model, i);
    }
}
