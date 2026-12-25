package dev.deritu.blockgine.minecraft;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.deritu.blockgine.animation.AnimationClip;
import dev.deritu.blockgine.animation.AnimationClip.Target;
import dev.deritu.blockgine.asset.AssetException;
import dev.deritu.blockgine.asset.ModelData;
import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The character of a player of Minecraft: 1.8 metres tall, with the feet at the origin and looking towards +Z, so its right hand is at -X.
 *
 * <p>The nodes {@code right_hand}, {@code left_hand} and {@code head} measure in blocks of Minecraft, which are 0.9 metres here. An item goes there with
 * {@link ItemModels#placed} and nothing else.
 *
 * <p>The clips are made to be played at speed 1. Those that repeat: idle (2.4 s) and run (0.6 s, two steps). The rest play once: attack and attack2
 * (0.42), finisher (0.55), spin (0.65), dodge (0.28), hit (0.3), death (0.8), interact (0.4), eat (0.8), throw (0.35), shoot (0.5) and block (0.2, and stays).
 */
public final class Avatar {
    private static final float UNIT = 1.8f / 32, BLOCK = UNIT * 16, PI = (float) Math.PI;
    private static final String[] SKINS = {"alex", "ari", "efe", "kai", "makena", "noor", "steve", "sunny", "zuri"};

    private final MinecraftFiles files;
    private final ModelData model = new ModelData("avatar");
    private final List<Mesh> meshes = new ArrayList<>();

    private Avatar(MinecraftFiles files) {
        this.files = files;
    }

    /** One of the 18 skins that Minecraft gives to who has none. Any number is good. */
    public static byte[] defaultSkin(MinecraftFiles files, int number) {
        int index = Math.floorMod(number, SKINS.length * 2);
        byte[] skin = files.read("textures/entity/player/" + (defaultSlim(number) ? "slim/" : "wide/") + SKINS[index % SKINS.length] + ".png");
        return skin == null ? Sprite.MISSING.texture.bytes() : skin;
    }

    /** Whether that skin is for thin arms. */
    public static boolean defaultSlim(int number) {
        return Math.floorMod(number, SKINS.length * 2) < SKINS.length;
    }

    /**
     * The four last ones are looks of equipment such as "minecraft:diamond" or "minecraft:elytra", or null. A look that cannot be read is not drawn, and a
     * skin that cannot be read becomes one of Minecraft; the warnings of the model say so.
     */
    public static ModelData model(MinecraftFiles files, byte[] skin, boolean slim, String head, String chest, String legs, String feet) {
        return model(files, skin, slim, head, chest, legs, feet, 0);
    }

    /** {@code enchanted} says which of the four last looks shine, with a bit for each one: 1 for the head, 2, 4, and 8 for the feet. */
    public static ModelData model(MinecraftFiles files, byte[] skin, boolean slim, String head, String chest, String legs, String feet, int enchanted) {
        Avatar avatar = new Avatar(files);
        avatar.bones(slim);
        avatar.skin(skin, slim);
        String[] looks = {head, chest, legs, feet}, slots = {"head", "chest", "legs", "feet"};
        for (int i = 0; i < looks.length; i++) {
            for (Mesh mesh : avatar.meshes) mesh.glint = (enchanted >> i & 1) == 0 ? 0 : Glint.ARMOUR;
            avatar.wear(looks[i], slots[i]);
        }
        for (int i = 0; i < avatar.meshes.size(); i++) avatar.meshes.get(i).addTo(avatar.model, i);
        avatar.clips();
        avatar.model.validate();
        return avatar.model;
    }

    /** Joints in pixels from the parent, with Y up. */
    private void bone(String name, String parent, float x, float y, float z, Quaternionf turn, float scale) {
        // Below a node in blocks everything is measured in them.
        float unit = "head".equals(parent) ? 1 / 16f : UNIT;
        model.nodes.add(new ModelData.Node(name, parent == null ? -1 : model.nodeIndex(parent), new Vector3f(x, y, z).mul(unit), turn, new Vector3f(scale)));
        meshes.add(new Mesh());
    }

    private void bones(boolean slim) {
        Quaternionf none = new Quaternionf();
        bone("root", null, 0, 0, 0, none, 1);
        bone("hips", "root", 0, 12, 0, none, 1);
        bone("body", "hips", 0, 0, 0, none, 1);
        bone("head", "body", 0, 12, 0, none, BLOCK);
        bone("right_arm", "body", -5, 10, 0, none, 1);
        bone("left_arm", "body", 5, 10, 0, none, 1);
        bone("right_leg", "hips", -1.9f, 0, 0, none, 1);
        bone("left_leg", "hips", 1.9f, 0, 0, none, 1);
        // Ten pixels down the arm and two forward. A thin arm is half a pixel nearer to the body.
        Quaternionf held = new Quaternionf().rotateX(PI / 2).rotateY(PI);
        bone("right_hand", "right_arm", slim ? -0.5f : -1, -10, 2, held, BLOCK);
        bone("left_hand", "left_arm", slim ? 0.5f : 1, -10, 2, held, BLOCK);
        bone("right_wing", "body", -5, 12, -2, new Quaternionf().rotationZYX(-0.2618f, 0, 0.2618f), 1);
        bone("left_wing", "body", 5, 12, -2, new Quaternionf().rotationZYX(0.2618f, 0, 0.2618f), 1);
    }

    /** Boxes of a node, from its joint. {@code y} moves them, for the body, whose joint is here at the waist. */
    private Boxes boxes(String node, Sprite sprite, float width, float height, int color, boolean cut) {
        int index = model.nodeIndex(node);
        float unit = node.equals("head") ? 1 / 16f : UNIT;
        return new Boxes(meshes.get(index), sprite, width, height, color, cut).at(new Matrix4f().scale(unit, -unit, -unit), 0, node.equals("body") ? -12 : 0, 0, 0, 0, 0);
    }

    private void skin(byte[] file, boolean slim) {
        Sprite skin = null;
        try {
            if (file != null) skin = Sprite.read("skin", file);
            if (skin != null && skin.width != skin.height && skin.width != skin.height * 2) throw new AssetException("A skin measures 64 x 64 or 64 x 32");
        } catch (AssetException e) {
            model.warnings.add(e.getMessage());
            skin = null;
        }
        if (skin == null) skin = Sprite.read("skin", defaultSkin(files, slim ? 6 : 15));
        boolean old = skin.width != skin.height;
        float height = old ? 32 : 64;
        int arm = slim ? 3 : 4;
        for (int layer = 0; layer < 2; layer++) {
            boolean over = layer == 1;
            float grow = over ? 0.25f : 0;
            // Very old skins fill the place of the hat with one colour.
            if (!over || hasClear(skin)) boxes("head", skin, 64, height, 0xFFFFFF, over).box(over ? 32 : 0, 0, -4, -8, -4, 8, 8, 8, grow * 2);
            if (over && old) break;
            int v = over ? 32 : 16;
            boxes("body", skin, 64, height, 0xFFFFFF, over).box(16, v, -4, 0, -2, 8, 12, 4, grow);
            boxes("right_arm", skin, 64, height, 0xFFFFFF, over).box(40, v, slim ? -2 : -3, -2, -2, arm, 12, 4, grow);
            boxes("right_leg", skin, 64, height, 0xFFFFFF, over).box(0, v, -2, 0, -2, 4, 12, 4, grow);
            // The old ones only bring the right side.
            boxes("left_arm", skin, 64, height, 0xFFFFFF, over).box(old ? 40 : over ? 48 : 32, old ? 16 : 48, -1, -2, -2, arm, 12, 4, grow, old);
            boxes("left_leg", skin, 64, height, 0xFFFFFF, over).box(old || over ? 0 : 16, old ? 16 : 48, -2, 0, -2, 4, 12, 4, grow, old);
        }
    }

    private static boolean hasClear(Sprite skin) {
        for (int y = 0; y < 16; y++) for (int x = 32; x < 64; x++) if (skin.at((x + 0.5f) / 64, (y + 0.5f) / skin.height * skin.width / 64) >>> 24 < 128) return true;
        return false;
    }

    private void wear(String look, String slot) {
        if (look == null) return;
        try {
            byte[] file = files.read("equipment/" + ItemModels.path(look) + ".json");
            if (file == null) throw new AssetException("There is no equipment " + look);
            JsonObject layers = ItemModels.parse(file).getAsJsonObject("layers");
            String kind = slot.equals("legs") ? "humanoid_leggings" : slot.equals("chest") && layers.has("wings") ? "wings" : "humanoid";
            if (!layers.has(kind)) throw new AssetException(look + " is not worn there");
            for (JsonElement element : layers.getAsJsonArray(kind)) {
                JsonObject layer = element.getAsJsonObject();
                int color = 0xFFFFFF;
                if (layer.has("dyeable")) {
                    JsonObject dye = layer.getAsJsonObject("dyeable");
                    // Some layers are only seen once they are dyed.
                    if (!dye.has("color_when_undyed")) continue;
                    color = dye.get("color_when_undyed").getAsInt();
                }
                String path = "textures/entity/equipment/" + kind + "/" + ItemModels.path(layer.get("texture").getAsString()) + ".png";
                byte[] image = files.read(path);
                if (image == null) throw new AssetException("There is no " + path);
                layer(Sprite.read("minecraft:" + path, image), color, kind.equals("wings") ? "wings" : slot);
            }
        } catch (RuntimeException e) {
            model.warnings.add(String.valueOf(e.getMessage()));
        }
    }

    private void layer(Sprite sprite, int color, String slot) {
        switch (slot) {
            case "head" -> boxes("head", sprite, 64, 32, color, true).box(0, 0, -4, -8, -4, 8, 8, 8, 1).box(32, 0, -4, -8, -4, 8, 8, 8, 1.5f);
            case "chest" -> {
                boxes("body", sprite, 64, 32, color, true).box(16, 16, -4, 0, -2, 8, 12, 4, 1);
                boxes("right_arm", sprite, 64, 32, color, true).box(40, 16, -3, -2, -2, 4, 12, 4, 1);
                boxes("left_arm", sprite, 64, 32, color, true).box(40, 16, -1, -2, -2, 4, 12, 4, 1, true);
            }
            case "wings" -> {
                boxes("left_wing", sprite, 64, 32, color, true).box(22, 0, -10, 0, 0, 10, 20, 2, 1);
                boxes("right_wing", sprite, 64, 32, color, true).box(22, 0, 0, 0, 0, 10, 20, 2, 1, true);
            }
            default -> {
                boolean boots = slot.equals("feet");
                if (!boots) boxes("body", sprite, 64, 32, color, true).box(16, 16, -4, 0, -2, 8, 12, 4, 0.5f);
                boxes("right_leg", sprite, 64, 32, color, true).box(0, 16, -2, 0, -2, 4, 12, 4, boots ? 0.9f : 0.4f);
                boxes("left_leg", sprite, 64, 32, color, true).box(0, 16, -2, 0, -2, 4, 12, 4, boots ? 0.9f : 0.4f, true);
            }
        }
    }

    /** Three numbers for a second of the clip. */
    private interface Curve {
        float[] at(float time);
    }

    private final class Clip {
        final String name;
        final float seconds;
        final List<AnimationClip.Channel> channels = new ArrayList<>();

        Clip(String name, float seconds) {
            this.name = name;
            this.seconds = seconds;
        }

        /**
         * Degrees around X, Y and Z. The limb leans first and the whole of it turns around Y afterwards: X below 0 raises an arm or a leg to the front and
         * Y over 0 takes it to the left of the character.
         */
        Clip turn(String node, Curve curve) {
            return bake(node, Target.ROTATION, curve);
        }

        Clip turn(String node, float... keys) {
            return turn(node, eased(keys));
        }

        /** Pixels from where the joint is. */
        Clip move(String node, float... keys) {
            return bake(node, Target.TRANSLATION, eased(keys));
        }

        private Clip bake(String node, Target target, Curve curve) {
            int count = Math.max(2, Math.round(seconds * 30) + 1), width = target == Target.ROTATION ? 4 : 3;
            float[] times = new float[count], values = new float[count * width];
            Vector3f rest = model.nodes.get(model.nodeIndex(node)).translation();
            for (int i = 0; i < count; i++) {
                times[i] = seconds * i / (count - 1);
                float[] at = curve.at(times[i]);
                if (width == 3) {
                    for (int k = 0; k < 3; k++) values[i * 3 + k] = rest.get(k) + at[k] * UNIT;
                    continue;
                }
                Quaternionf q = new Quaternionf().rotationYXZ(at[1] * PI / 180, at[0] * PI / 180, at[2] * PI / 180);
                values[i * 4] = q.x;
                values[i * 4 + 1] = q.y;
                values[i * 4 + 2] = q.z;
                values[i * 4 + 3] = q.w;
            }
            channels.add(new AnimationClip.Channel(node, target, times, values, false));
            return this;
        }

        void add() {
            model.clips.add(new AnimationClip(name, channels));
        }
    }

    /** Goes through poses, each with its second and three numbers, slowing down in each one. */
    private static Curve eased(float... keys) {
        return time -> {
            int next = 0;
            while (next < keys.length && keys[next] <= time) next += 4;
            int a = Math.max(0, next - 4), b = Math.min(next, keys.length - 4);
            float t = a == b ? 0 : (time - keys[a]) / (keys[b] - keys[a]);
            t = t * t * (3 - 2 * t);
            return new float[] {keys[a + 1] + (keys[b + 1] - keys[a + 1]) * t, keys[a + 2] + (keys[b + 2] - keys[a + 2]) * t, keys[a + 3] + (keys[b + 3] - keys[a + 3]) * t};
        };
    }

    /** Swings around some angles, {@code times} per clip. {@code late} is the share of a swing that it begins with. */
    private static Curve swing(float seconds, float times, float late, float x, float y, float z, float byX, float byY, float byZ) {
        return time -> {
            float wave = (float) Math.sin((time / seconds * times + late) * 2 * PI);
            return new float[] {x + byX * wave, y + byY * wave, z + byZ * wave};
        };
    }

    private void clips() {
        new Clip("idle", 2.4f).turn("body", swing(2.4f, 1, 0, 1.5f, 0, 0, 1.5f, 0, 0)).turn("head", swing(2.4f, 1, 0.1f, -1.5f, 0, 0, -2, 3, 0))
                .turn("right_arm", swing(2.4f, 1, 0.2f, 0, 0, -4, 3, 0, -2)).turn("left_arm", swing(2.4f, 1, 0.2f, 0, 0, 4, -3, 0, 2)).add();
        float step = 0.6f;
        new Clip("run", step).turn("right_leg", swing(step, 1, 0, 0, 0, 0, 55, 0, 0)).turn("left_leg", swing(step, 1, 0.5f, 0, 0, 0, 55, 0, 0))
                .turn("right_arm", swing(step, 1, 0.5f, -10, 0, -6, 45, 0, 0)).turn("left_arm", swing(step, 1, 0, -10, 0, 6, 55, 0, 0))
                .turn("body", swing(step, 1, 0, 12, 0, 0, 0, 8, 0)).turn("head", swing(step, 1, 0.5f, -9, 0, 0, 0, 8, 0))
                .move("hips", 0, 0, 0, 0, step / 4, 0, 0.9f, 0, step / 2, 0, 0, 0, step * 3 / 4, 0, 0.9f, 0, step, 0, 0, 0).add();
        // The sword goes across the arm, so an arm that is almost down points it to the front.
        new Clip("attack", 0.42f).turn("body", 0, 0, 0, 0, 0.09f, -4, -35, 0, 0.2f, 14, 38, 0, 0.42f, 0, 0, 0)
                .turn("right_arm", 0, 0, 0, -4, 0.09f, -135, -50, 0, 0.2f, -30, 40, 0, 0.28f, -22, 48, 0, 0.42f, 0, 0, -4)
                .turn("left_arm", 0, 0, 0, 4, 0.09f, -30, 0, 14, 0.2f, 35, 0, 18, 0.42f, 0, 0, 4)
                .turn("head", 0, 0, 0, 0, 0.09f, 0, 25, 0, 0.2f, -8, -28, 0, 0.42f, 0, 0, 0)
                .turn("right_leg", 0, 0, 0, 0, 0.2f, 24, 0, 0, 0.42f, 0, 0, 0).turn("left_leg", 0, 0, 0, 0, 0.2f, -28, 0, 0, 0.42f, 0, 0, 0)
                .move("hips", 0, 0, 0, 0, 0.2f, 0, -1, 2, 0.42f, 0, 0, 0).add();
        new Clip("attack2", 0.42f).turn("body", 0, 0, 0, 0, 0.09f, 6, 42, 0, 0.2f, 8, -40, 0, 0.42f, 0, 0, 0)
                .turn("right_arm", 0, 0, 0, -4, 0.09f, -75, 55, 0, 0.2f, -35, -55, 0, 0.28f, -30, -70, 0, 0.42f, 0, 0, -4)
                .turn("left_arm", 0, 0, 0, 4, 0.09f, 25, 0, 14, 0.2f, -40, 0, 20, 0.42f, 0, 0, 4)
                .turn("head", 0, 0, 0, 0, 0.09f, -4, -30, 0, 0.2f, -6, 30, 0, 0.42f, 0, 0, 0)
                .turn("right_leg", 0, 0, 0, 0, 0.2f, -28, 0, 0, 0.42f, 0, 0, 0).turn("left_leg", 0, 0, 0, 0, 0.2f, 24, 0, 0, 0.42f, 0, 0, 0)
                .move("hips", 0, 0, 0, 0, 0.2f, 0, -1, 2, 0.42f, 0, 0, 0).add();
        new Clip("finisher", 0.55f).turn("body", 0, 0, 0, 0, 0.16f, -16, 0, 0, 0.29f, 34, 0, 0, 0.38f, 34, 0, 0, 0.55f, 0, 0, 0)
                .turn("right_arm", 0, 0, 0, -4, 0.16f, -185, 12, 0, 0.29f, -45, 14, 0, 0.38f, -40, 14, 0, 0.55f, 0, 0, -4)
                .turn("left_arm", 0, 0, 0, 4, 0.16f, -185, -12, 0, 0.29f, -45, -14, 0, 0.38f, -40, -14, 0, 0.55f, 0, 0, 4)
                .turn("head", 0, 0, 0, 0, 0.16f, 8, 0, 0, 0.29f, -24, 0, 0, 0.55f, 0, 0, 0)
                .turn("right_leg", 0, 0, 0, 0, 0.16f, 35, 0, 0, 0.29f, 32, 0, 0, 0.55f, 0, 0, 0).turn("left_leg", 0, 0, 0, 0, 0.16f, -40, 0, 0, 0.29f, -36, 0, 0, 0.55f, 0, 0, 0)
                .move("hips", 0, 0, 0, 0, 0.16f, 0, 5, 0, 0.29f, 0, -2, 3, 0.38f, 0, -2, 3, 0.55f, 0, 0, 0).add();
        new Clip("spin", 0.65f).turn("hips", time -> {
            // One whole turn that starts fast and brakes at the end.
            float left = 1 - time / 0.65f;
            return new float[] {0, 360 * (1 - left * left), 0};
        }).turn("right_arm", 0, 0, 0, -4, 0.08f, -40, -85, 0, 0.5f, -40, -85, 0, 0.65f, 0, 0, -4)
                .turn("left_arm", 0, 0, 0, 4, 0.08f, 0, 0, 75, 0.5f, 0, 0, 75, 0.65f, 0, 0, 4)
                .turn("body", 0, 0, 0, 0, 0.1f, 14, 0, 0, 0.5f, 14, 0, 0, 0.65f, 0, 0, 0)
                .turn("right_leg", 0, 0, 0, 0, 0.1f, 14, 0, -14, 0.5f, 14, 0, -14, 0.65f, 0, 0, 0)
                .turn("left_leg", 0, 0, 0, 0, 0.1f, -14, 0, 14, 0.5f, -14, 0, 14, 0.65f, 0, 0, 0).add();
        // A roll in the air: upside down it has to be higher, or the head would go through the floor.
        new Clip("dodge", 0.28f).turn("hips", time -> new float[] {360 * time / 0.28f, 0, 0}).move("hips", 0, 0, 0, 0, 0.06f, 0, 7, 0, 0.13f, 0, 7, 0, 0.28f, 0, 0, 0)
                .turn("body", 0, 0, 0, 0, 0.09f, 55, 0, 0, 0.2f, 55, 0, 0, 0.28f, 0, 0, 0).turn("head", 0, 0, 0, 0, 0.09f, 35, 0, 0, 0.2f, 35, 0, 0, 0.28f, 0, 0, 0)
                .turn("right_arm", 0, 0, 0, -4, 0.09f, -80, 0, 0, 0.2f, -80, 0, 0, 0.28f, 0, 0, -4).turn("left_arm", 0, 0, 0, 4, 0.09f, -80, 0, 0, 0.2f, -80, 0, 0, 0.28f, 0, 0, 4)
                .turn("right_leg", 0, 0, 0, 0, 0.09f, -85, 0, 0, 0.2f, -85, 0, 0, 0.28f, 0, 0, 0).turn("left_leg", 0, 0, 0, 0, 0.09f, -70, 0, 0, 0.2f, -70, 0, 0, 0.28f, 0, 0, 0).add();
        new Clip("hit", 0.3f).turn("body", 0, 0, 0, 0, 0.07f, -20, 12, 0, 0.3f, 0, 0, 0).turn("head", 0, 0, 0, 0, 0.07f, -18, 0, 8, 0.3f, 0, 0, 0)
                .turn("right_arm", 0, 0, 0, -4, 0.07f, -35, 0, -38, 0.3f, 0, 0, -4).turn("left_arm", 0, 0, 0, 4, 0.07f, -35, 0, 38, 0.3f, 0, 0, 4)
                .turn("right_leg", 0, 0, 0, 0, 0.07f, 18, 0, 0, 0.3f, 0, 0, 0).move("hips", 0, 0, 0, 0, 0.07f, 0, 0, -2, 0.3f, 0, 0, 0).add();
        // It lies on its right arm, eight pixels from the middle.
        Curve fall = time -> {
            float t = Math.min(1, time / 0.5f), bounce = time > 0.5f ? (float) Math.sin((time - 0.5f) / 0.3f * PI) * 4 : 0;
            return new float[] {0, 0, 90 * t * t - bounce};
        };
        new Clip("death", 0.8f).turn("root", fall).bake("root", Target.TRANSLATION, time -> new float[] {0, 8 * (float) Math.sin(fall.at(time)[2] * PI / 180), 0})
                .turn("body", 0, 0, 0, 0, 0.12f, -14, 0, 0, 0.6f, 6, 0, 0).turn("head", 0, 0, 0, 0, 0.12f, -16, 0, 0, 0.5f, 0, 0, -6, 0.62f, 8, 0, 10)
                .turn("right_arm", 0, 0, 0, -4, 0.2f, -30, 0, 0, 0.6f, -55, 0, 0).turn("left_arm", 0, 0, 0, 4, 0.2f, -30, 0, 45, 0.6f, -20, 0, 6)
                .turn("right_leg", 0, 0, 0, 0, 0.3f, 18, 0, 0, 0.6f, 6, 0, 0).turn("left_leg", 0, 0, 0, 0, 0.3f, -24, 0, 8, 0.6f, -16, 0, 0).add();
        new Clip("interact", 0.4f).turn("right_arm", 0, 0, 0, -4, 0.14f, -88, 12, 0, 0.22f, -82, 12, 0, 0.4f, 0, 0, -4)
                .turn("body", 0, 0, 0, 0, 0.14f, 12, 14, 0, 0.4f, 0, 0, 0).turn("head", 0, 0, 0, 0, 0.14f, 6, -10, 0, 0.4f, 0, 0, 0).add();
        new Clip("eat", 0.8f).turn("right_arm", 0, 0, 0, -4, 0.14f, -92, 32, 0, 0.24f, -84, 32, 0, 0.34f, -94, 32, 0, 0.44f, -84, 32, 0, 0.54f, -94, 32, 0, 0.62f, -88, 32, 0, 0.8f, 0, 0, -4)
                .turn("head", 0, 0, 0, 0, 0.14f, 4, 0, 0, 0.24f, 12, 0, 0, 0.34f, 2, 0, 0, 0.44f, 12, 0, 0, 0.54f, -6, 0, 0, 0.8f, 0, 0, 0).add();
        new Clip("throw", 0.35f).turn("right_arm", 0, 0, 0, -4, 0.1f, -200, 0, -8, 0.2f, -50, 12, 0, 0.35f, 0, 0, -4).turn("left_arm", 0, 0, 0, 4, 0.1f, -70, 0, 0, 0.2f, 20, 0, 8, 0.35f, 0, 0, 4)
                .turn("body", 0, 0, 0, 0, 0.1f, -12, -25, 0, 0.2f, 20, 22, 0, 0.35f, 0, 0, 0).turn("head", 0, 0, 0, 0, 0.1f, 6, 20, 0, 0.2f, -12, -16, 0, 0.35f, 0, 0, 0)
                .turn("left_leg", 0, 0, 0, 0, 0.2f, -25, 0, 0, 0.35f, 0, 0, 0).add();
        new Clip("shoot", 0.5f).turn("right_arm", 0, 0, 0, -4, 0.1f, -90, 6, 0, 0.3f, -90, 6, 0, 0.34f, -97, 6, 0, 0.5f, 0, 0, -4)
                .turn("left_arm", 0, 0, 0, 4, 0.1f, -90, -32, 0, 0.3f, -86, -20, 0, 0.35f, -70, 15, 10, 0.5f, 0, 0, 4)
                .turn("body", 0, 0, 0, 0, 0.1f, 0, 8, 0, 0.3f, -3, 12, 0, 0.35f, 2, 4, 0, 0.5f, 0, 0, 0).turn("head", 0, 0, 0, 0, 0.1f, 0, -8, 0, 0.3f, 0, -12, 0, 0.5f, 0, 0, 0).add();
        // Those of the abilities. In a leap both hands bring the weapon down where it lands.
        new Clip("leap", 0.55f).move("hips", 0, 0, 0, 0, 0.2f, 0, 13, 0, 0.42f, 0, 0, 0, 0.55f, 0, 0, 0)
                .turn("body", 0, 0, 0, 0, 0.18f, -14, 0, 0, 0.42f, 34, 0, 0, 0.55f, 0, 0, 0).turn("head", 0, 0, 0, 0, 0.18f, 8, 0, 0, 0.42f, -22, 0, 0, 0.55f, 0, 0, 0)
                .turn("right_arm", 0, 0, 0, -4, 0.18f, -185, 12, 0, 0.42f, -45, 14, 0, 0.55f, 0, 0, -4).turn("left_arm", 0, 0, 0, 4, 0.18f, -185, -12, 0, 0.42f, -45, -14, 0, 0.55f, 0, 0, 4)
                .turn("right_leg", 0, 0, 0, 0, 0.18f, -70, 0, 0, 0.42f, 20, 0, 0, 0.55f, 0, 0, 0).turn("left_leg", 0, 0, 0, 0, 0.18f, 30, 0, 0, 0.42f, -20, 0, 0, 0.55f, 0, 0, 0).add();
        new Clip("retreat", 0.35f).move("hips", 0, 0, 0, 0, 0.15f, 0, 8, 0, 0.35f, 0, 0, 0)
                .turn("body", 0, 0, 0, 0, 0.12f, 26, 0, 0, 0.35f, 0, 0, 0).turn("head", 0, 0, 0, 0, 0.12f, -20, 0, 0, 0.35f, 0, 0, 0)
                .turn("right_arm", 0, 0, 0, -4, 0.12f, -50, 0, -30, 0.35f, 0, 0, -4).turn("left_arm", 0, 0, 0, 4, 0.12f, -50, 0, 30, 0.35f, 0, 0, 4)
                .turn("right_leg", 0, 0, 0, 0, 0.12f, -55, 0, 0, 0.35f, 0, 0, 0).turn("left_leg", 0, 0, 0, 0, 0.12f, -30, 0, 0, 0.35f, 0, 0, 0).add();
        new Clip("cry", 0.7f).turn("body", 0, 0, 0, 0, 0.15f, 12, 0, 0, 0.3f, -14, 0, 0, 0.55f, -14, 0, 0, 0.7f, 0, 0, 0).turn("head", 0, 0, 0, 0, 0.15f, 10, 0, 0, 0.3f, -28, 0, 0, 0.55f, -28, 0, 0, 0.7f, 0, 0, 0)
                .turn("right_arm", 0, 0, 0, -4, 0.15f, -40, 0, 0, 0.3f, -170, 0, -16, 0.55f, -170, 0, -16, 0.7f, 0, 0, -4).turn("left_arm", 0, 0, 0, 4, 0.15f, -20, 0, 10, 0.3f, 12, 0, 48, 0.55f, 12, 0, 48, 0.7f, 0, 0, 4).add();
        new Clip("cast", 0.4f).turn("right_arm", 0, 0, 0, -4, 0.1f, -150, 20, 0, 0.2f, -84, 0, 0, 0.3f, -84, 0, 0, 0.4f, 0, 0, -4).turn("left_arm", 0, 0, 0, 4, 0.1f, 20, 0, 20, 0.2f, -40, 0, 30, 0.4f, 0, 0, 4)
                .turn("body", 0, 0, 0, 0, 0.1f, -8, -18, 0, 0.2f, 12, 16, 0, 0.4f, 0, 0, 0).turn("head", 0, 0, 0, 0, 0.1f, 4, 16, 0, 0.2f, -8, -14, 0, 0.4f, 0, 0, 0).add();
        new Clip("bash", 0.45f).turn("left_arm", 0, 0, 0, 4, 0.08f, -64, -78, 0, 0.35f, -80, -60, 0, 0.45f, 0, 0, 4).turn("right_arm", 0, 0, 0, -4, 0.08f, 30, 0, -14, 0.35f, 30, 0, -14, 0.45f, 0, 0, -4)
                .turn("body", 0, 0, 0, 0, 0.08f, 28, -20, 0, 0.35f, 28, -20, 0, 0.45f, 0, 0, 0).turn("head", 0, 0, 0, 0, 0.08f, -22, 18, 0, 0.35f, -22, 18, 0, 0.45f, 0, 0, 0)
                .turn("right_leg", 0, 0, 0, 0, 0.1f, 45, 0, 0, 0.22f, -45, 0, 0, 0.35f, 30, 0, 0, 0.45f, 0, 0, 0).turn("left_leg", 0, 0, 0, 0, 0.1f, -45, 0, 0, 0.22f, 45, 0, 0, 0.35f, -30, 0, 0, 0.45f, 0, 0, 0).add();
        // The left arm goes across the chest, and the shield that hung at its side ends in front.
        new Clip("block", 0.2f).turn("left_arm", 0, 0, 0, 4, 0.12f, -64, -78, 0, 0.2f, -58, -72, 0).turn("right_arm", 0, 0, 0, -4, 0.2f, -20, -10, -10)
                .turn("body", 0, 0, 0, 0, 0.2f, 10, -14, 0).turn("head", 0, 0, 0, 0, 0.2f, -6, 14, 0).turn("right_leg", 0, 0, 0, 0, 0.2f, 16, 0, 0)
                .turn("left_leg", 0, 0, 0, 0, 0.2f, -16, 0, 0).move("hips", 0, 0, 0, 0, 0.2f, 0, -0.8f, 0).add();
    }
}
