package dev.deritu.crystaldepths;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** The models that the game had before they were made with Minecraft. Levels, pieces and shared games still name them. */
final class OldModels {
    private static final String FOLDER = DepthsAssets.NAMESPACE + ":models/";
    private static final Map<String, String> NOW = new HashMap<>();

    static {
        for (String name : Set.of("banner_blue", "banner_red", "barrel_large", "chest_gold", "coin_stack_medium", "crates_stacked", "floor_tile_large", "floor_tile_large_rocks",
                "floor_tile_small_decorated", "key_gold", "pillar", "pillar_decorated", "rocks_gold", "rubble_large", "torch_lit", "torch_mounted", "wall", "wall_corner",
                "wall_cracked", "wall_doorway", "wall_endcap", "wall_gated")) NOW.put(name + ".glb", name + ".blocks");
        for (String name : Set.of("button", "crystal", "platform", "potion", "shrine_might", "shrine_spirit", "shrine_vigor", "spikes")) NOW.put(name + ".obj", name + ".blocks");
        NOW.put("altar.bbmodel", "altar.blocks");
        NOW.put("Skeleton_Minion.glb", "minion.mob");
        NOW.put("Skeleton_Warrior.glb", "warrior.mob");
        NOW.put("Skeleton_Mage.glb", "mage.mob");
        NOW.put("Skeleton_Golem.glb", "golem.mob");
        NOW.put("Knight.glb", "hero.mob");
        NOW.put("Mage.glb", "hero.mob");
    }

    private OldModels() {}

    static String now(String model) {
        String name = model.startsWith(FOLDER) ? NOW.get(model.substring(FOLDER.length())) : null;
        return name == null ? model : FOLDER + name;
    }
}
