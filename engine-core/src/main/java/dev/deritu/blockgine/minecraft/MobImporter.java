package dev.deritu.blockgine.minecraft;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.deritu.blockgine.asset.AssetException;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.asset.ModelImporter;
import dev.deritu.blockgine.minecraft.MobRig.Joint;
import dev.deritu.blockgine.minecraft.Mobs.Mob;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Supplier;
import org.joml.Matrix4f;

/**
 * Mobs of Minecraft as models: {@code {"mob": "wither_skeleton", "holds": "minecraft:stone_sword", "size": 1}}. The file only says which one; its shape
 * and its pictures come from the Minecraft that is running. {@code mob} is one of {@link Mobs#names}; the rest may be left out.
 *
 * <p>All have the same clips: idle, sleep, spawn, run, attack, shoot, slam, hit and death. The hands are {@code right_hand} and {@code left_hand}, and
 * things go there as in an {@link Avatar}. Without Minecraft the model is made of plain boxes about as large, with the same clips.
 */
public final class MobImporter implements ModelImporter {
    private static final int MAX_FILE = 16 << 10;
    private static final float MIN_SIZE = 0.05f, MAX_SIZE = 10;

    private final Supplier<MinecraftModels> minecraft;
    private MinecraftModels known;
    private ItemModels items;
    private int version;

    public MobImporter(Supplier<MinecraftModels> minecraft) {
        this.minecraft = minecraft;
    }

    @Override
    public List<String> extensions() {
        return List.of("mob");
    }

    @Override
    public ModelData load(String name, byte[] file, Siblings siblings) {
        try {
            if (file.length > MAX_FILE) throw new AssetException("the file is too large");
            JsonObject json = JsonParser.parseString(new String(file, StandardCharsets.UTF_8)).getAsJsonObject();
            String wanted = text(json, "mob");
            if (wanted == null) throw new AssetException("it does not say which mob");
            Mob mob = Mobs.get(ItemModels.path(wanted));
            if (mob == null) throw new AssetException("there is no mob " + wanted);
            float size = json.has("size") ? json.get("size").getAsFloat() : 1;
            if (!(size >= MIN_SIZE && size <= MAX_SIZE)) throw new AssetException("the size goes from " + MIN_SIZE + " to " + MAX_SIZE);
            String holds = text(json, "holds");
            if (holds != null) ItemModels.path(holds);
            return make(name, mob, holds, size);
        } catch (AssetException e) {
            throw new AssetException(name + ": " + e.getMessage(), e);
        } catch (RuntimeException | StackOverflowError e) {
            throw new AssetException(name + ": damaged mob (" + e.getMessage() + ")", e);
        }
    }

    /** The entity of Minecraft that a file makes, such as {@code cow}, which gives it its sounds. The file must be one that loads. */
    public static String kind(byte[] file) {
        return Mobs.kind(ItemModels.path(JsonParser.parseString(new String(file, StandardCharsets.UTF_8)).getAsJsonObject().get("mob").getAsString()));
    }

    private static String text(JsonObject json, String key) {
        JsonElement value = json.get(key);
        return value == null || value.isJsonNull() ? null : value.getAsString();
    }

    private ModelData make(String name, Mob mob, String holds, float size) {
        MinecraftModels files = minecraft.get();
        MobRig rig = new MobRig(name, mob, files);
        rig.build();
        MobClips.rest(rig);
        rig.draw();
        Joint right = rig.hand("right_arm", "right_hand");
        rig.hand("left_arm", "left_hand");
        if (mob.kind().equals("mooshroom")) mushrooms(rig, mob.name().endsWith("brown") ? "brown_mushroom" : "red_mushroom");
        rig.finish(size);
        if (holds != null && files != MinecraftModels.NONE) {
            if (right == null) rig.model.warnings.add("A " + mob.name() + " has no hand to hold " + holds);
            else rig.put(right, items(files).model(holds), items(files).placed(holds, ItemModels.Place.RIGHT_HAND));
        }
        Joint head = rig.get("head");
        if (mob.kind().equals("snow_golem") && head != null && files != MinecraftModels.NONE) {
            String pumpkin = "minecraft:carved_pumpkin";
            rig.put(head, items(files).model(pumpkin), new Matrix4f().translate(0, 0.34375f, 0).rotateY((float) Math.PI).scale(0.625f));
        }
        MobClips.add(rig);
        rig.model.crisp().validate();
        return rig.model;
    }

    /** Two on the back and one on the head, where Minecraft puts them. */
    private static void mushrooms(MobRig rig, String mushroom) {
        Joint body = rig.get("body"), head = rig.get("head");
        if (body == null || head == null) return;
        Matrix4f back = new Matrix4f().translate(0.2f, -0.35f, 0.5f);
        rig.cross(body, mushroom, new Matrix4f(back).rotateY(degrees(-48)).scale(-1, -1, 1).translate(-0.5f, -0.5f, -0.5f));
        rig.cross(body, mushroom, new Matrix4f(back).rotateY(degrees(42)).translate(0.1f, 0, -0.6f).rotateY(degrees(-48)).scale(-1, -1, 1).translate(-0.5f, -0.5f, -0.5f));
        rig.cross(head, mushroom, new Matrix4f().translate(0, 4 / 16f - 0.7f, -8 / 16f - 0.2f).rotateY(degrees(-78)).scale(-1, -1, 1).translate(-0.5f, -0.5f, -0.5f));
    }

    private static float degrees(float angle) {
        return (float) Math.toRadians(angle);
    }

    private synchronized ItemModels items(MinecraftModels files) {
        if (known != files || version != files.version()) {
            known = files;
            version = files.version();
            items = new ItemModels(files);
        }
        return items;
    }
}
