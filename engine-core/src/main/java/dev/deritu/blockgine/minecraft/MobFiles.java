package dev.deritu.blockgine.minecraft;

import com.google.gson.JsonObject;
import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.minecraft.Mobs.Mob;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Every block and every mob of Minecraft as a model that a level can name: {@code block/stone.blocks}, {@code mob/zombie.mob}. These files are written here, and say only which one it is and what it carries. */
public final class MobFiles implements AssetDatabase.Source {
    /** The namespace of the models of Minecraft. */
    public static final String NAMESPACE = "minecraft";
    private static final String FOLDER = "mob/", END = ".mob";

    /** The model of a mob for a {@link dev.deritu.blockgine.scene.ModelRenderer}. */
    public static String model(String mob) {
        return NAMESPACE + ":" + FOLDER + mob + END;
    }

    /** The mob of such a model, or null when it is another one. */
    public static String mob(String model) {
        String start = NAMESPACE + ":" + FOLDER;
        String name = model.startsWith(start) && model.endsWith(END) ? model.substring(start.length(), model.length() - END.length()) : null;
        return name == null || Mobs.get(name) == null ? null : name;
    }

    @Override
    public byte[] read(String path) throws IOException {
        if (!path.startsWith(FOLDER)) return BlocksImporter.file(path);
        String name = mob(NAMESPACE + ":" + path);
        if (name == null) throw new FileNotFoundException(path);
        Mob mob = Mobs.get(name);
        JsonObject json = new JsonObject();
        json.addProperty("mob", name);
        if (mob.holds() != null) json.addProperty("holds", mob.holds());
        return json.toString().getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public List<String> list() {
        return Mobs.names().stream().map(name -> FOLDER + name + END).toList();
    }
}
