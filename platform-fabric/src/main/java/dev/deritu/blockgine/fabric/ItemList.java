package dev.deritu.blockgine.fabric;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;

/** Writes the numbers of every item of this Minecraft, which {@code Goods} reads. Only for whoever changes the version: {@code -Pitems=<file>}. */
final class ItemList {
    private ItemList() {}

    /** Items get their components with a world. Here they are only read, so nothing of the game changes. */
    static Map<Object, DataComponentMap> components(HolderLookup.Provider world) {
        Map<Object, DataComponentMap> components = new IdentityHashMap<>();
        for (var pending : BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(world)) pending.forEach((holder, parts) -> components.put(holder.value(), parts));
        return components;
    }

    static void write(Path file) throws IOException {
        Map<Object, DataComponentMap> components = components(VanillaRegistries.createWorldLookup());
        JsonArray all = new JsonArray();
        for (Item item : BuiltInRegistries.ITEM) {
            String id = BuiltInRegistries.ITEM.getKey(item).toString();
            if (id.equals("minecraft:air")) continue;
            DataComponentMap parts = components.get(item);
            JsonObject json = new JsonObject();
            json.addProperty("id", id);
            json.addProperty("stack", parts.getOrDefault(DataComponents.MAX_STACK_SIZE, 1));
            json.addProperty("rarity", parts.get(DataComponents.RARITY) == null ? 0 : parts.get(DataComponents.RARITY).ordinal());
            if (parts.has(DataComponents.MAX_DAMAGE)) json.addProperty("uses", parts.get(DataComponents.MAX_DAMAGE));
            var attributes = parts.get(DataComponents.ATTRIBUTE_MODIFIERS);
            var equip = parts.get(DataComponents.EQUIPPABLE);
            if (attributes != null) {
                double damage = attributes.compute(Attributes.ATTACK_DAMAGE, 1, EquipmentSlot.MAINHAND), speed = attributes.compute(Attributes.ATTACK_SPEED, 4, EquipmentSlot.MAINHAND);
                if (damage != 1) json.addProperty("damage", round(damage));
                if (speed != 4) json.addProperty("speed", round(speed));
                if (equip != null) {
                    double armor = attributes.compute(Attributes.ARMOR, 0, equip.slot()) + attributes.compute(Attributes.ARMOR_TOUGHNESS, 0, equip.slot()) / 2;
                    if (armor != 0) json.addProperty("armor", round(armor));
                }
            }
            if (equip != null) {
                json.addProperty("slot", equip.slot().getName());
                equip.assetId().ifPresent(asset -> json.addProperty("worn", asset.identifier().toString()));
                if (equip.allowedEntities().isPresent()) json.addProperty("animals", true);
            }
            if (parts.has(DataComponents.FOOD)) json.addProperty("food", parts.get(DataComponents.FOOD).nutrition());
            if (parts.has(DataComponents.BLOCKS_ATTACKS)) json.addProperty("shield", true);
            if (parts.has(DataComponents.DEATH_PROTECTION)) json.addProperty("totem", true);
            if (item instanceof BlockItem block) json.addProperty("block", round(block.getBlock().defaultDestroyTime()));
            all.add(json);
        }
        StringBuilder text = new StringBuilder("[\n");
        var gson = new GsonBuilder().disableHtmlEscaping().create();
        for (int i = 0; i < all.size(); i++) text.append(gson.toJson(all.get(i))).append(i + 1 < all.size() ? ",\n" : "\n");
        Files.writeString(file, text.append("]\n"));
    }

    private static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }
}
