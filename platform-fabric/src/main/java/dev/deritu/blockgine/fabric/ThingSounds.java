package dev.deritu.blockgine.fabric;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.properties.BlockSetType;

/**
 * What the blocks and items of this Minecraft sound like. They are asked for as {@code step/deepslate}: something that is done, and to what.
 * The volume and the pitch are the ones that Minecraft gives to each thing.
 */
final class ThingSounds {
    record Sound(Identifier id, float volume, float pitch) {}

    /** What only a world has. */
    private record Known(HolderLookup.Provider world, Map<Object, DataComponentMap> items) {}

    /** What is heard for something unknown, and for anything during the first moments. */
    private static final Map<String, String> USUAL = Map.of("step", "block.stone.step", "land", "block.stone.fall", "place", "block.stone.place", "break", "block.stone.break", "hit", "block.stone.hit",
            "open", "block.wooden_door.open", "press", "block.stone_button.click_on", "equip", "item.armor.equip_generic", "eat", "entity.generic.eat", "throw", "entity.snowball.throw");
    /** The materials of buttons and plates without a door. */
    private static final Map<String, BlockSetType> MATERIALS = Map.of("light_weighted", BlockSetType.GOLD, "heavy_weighted", BlockSetType.IRON, "stone", BlockSetType.STONE, "polished_blackstone", BlockSetType.POLISHED_BLACKSTONE);

    /** Reading it takes a moment, so another thread does it. If it fails, the usual sounds stay. */
    private final CompletableFuture<Known> known = CompletableFuture.supplyAsync(ThingSounds::read).exceptionally(e -> {
        System.getLogger("Blockgine").log(System.Logger.Level.WARNING, "The sounds of blocks and items cannot be read", e);
        return null;
    });

    private static Known read() {
        HolderLookup.Provider world = VanillaRegistries.createWorldLookup();
        return new Known(world, ItemList.components(world));
    }

    /** For the tests. */
    void ready() {
        known.join();
    }

    /** Null when the name does not ask for a thing, or when the thing is silent. */
    Sound of(String name) {
        int slash = name.indexOf('/');
        String verb = slash < 0 ? "" : name.substring(0, slash), usual = USUAL.get(verb);
        if (usual == null) return null;
        String thing = name.substring(slash + 1);
        Identifier id = Identifier.tryParse(thing);
        Block block = id == null ? null : BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
        return switch (verb) {
            case "open" -> plain(block == null ? null : open(block), usual);
            case "press" -> plain(press(thing), usual);
            case "equip" -> plain(part(id, DataComponents.EQUIPPABLE, Equippable::equipSound), usual);
            case "eat" -> new Sound(plain(part(id, DataComponents.CONSUMABLE, Consumable::sound), usual).id, 0.6f, 1);
            case "throw" -> thrown(thing, block, usual);
            default -> block(verb, block, usual);
        };
    }

    private static Sound plain(SoundEvent event, String usual) {
        return new Sound(event == null ? Identifier.withDefaultNamespace(usual) : event.location(), 1, 1);
    }

    private static SoundEvent open(Block block) {
        if (block instanceof DoorBlock door) return door.type().doorOpen();
        if (block instanceof ChestBlock chest) return chest.getOpenChestSound();
        return block instanceof BarrelBlock ? event("block.barrel.open") : null;
    }

    private static SoundEvent event(String path) {
        return BuiltInRegistries.SOUND_EVENT.getOptional(Identifier.withDefaultNamespace(path)).orElse(null);
    }

    /** A button or a plate, by the material in its name. */
    private static SoundEvent press(String thing) {
        String path = thing.substring(thing.indexOf(':') + 1);
        boolean plate = path.endsWith("_pressure_plate");
        String material = path.replaceAll("_(pressure_plate|button)$", "");
        BlockSetType type = MATERIALS.get(material);
        if (type == null && BuiltInRegistries.BLOCK.getOptional(Identifier.tryBuild("minecraft", material + "_door")).orElse(null) instanceof DoorBlock door) type = door.type();
        return type == null ? null : plate ? type.pressurePlateClickOn() : type.buttonClickOn();
    }

    private <T> SoundEvent part(Identifier item, DataComponentType<T> type, Function<T, Optional<Holder<SoundEvent>>> sound) {
        Known now = known.getNow(null);
        DataComponentMap parts = now == null || item == null ? null : now.items.get(BuiltInRegistries.ITEM.getOptional(item).orElse(null));
        T part = parts == null ? null : parts.get(type);
        return part == null ? null : sound.apply(part).map(Holder::value).orElse(null);
    }

    /** What flies in Minecraft has a sound for it, and blocks are heard as when they are placed. */
    private Sound thrown(String thing, Block block, String usual) {
        String path = thing.substring(thing.indexOf(':') + 1);
        SoundEvent flies = event("entity." + path + ".throw"), leaves = event("item." + path + ".throw");
        if (leaves != null) return plain(leaves, usual);
        // Those that fly are thrown softly, and so is all the rest that is not a block.
        return flies == null && block != null ? block("place", block, usual) : new Sound(plain(flies, usual).id, 0.5f, 0.5f);
    }

    /** With the numbers that Minecraft uses for each case. */
    private Sound block(String verb, Block block, String usual) {
        Known now = known.getNow(null);
        BlockSoundSet set = now == null || block == null ? null : block.defaultBlockState().getSounds().flatMap(key -> now.world.lookupOrThrow(Registries.BLOCK_SOUND_SET).get(key)).map(Holder::value).orElse(null);
        Optional<Holder<SoundEvent>> event = set == null ? Optional.empty() : switch (verb) {
            case "step" -> set.stepSound();
            case "land" -> set.fallSound();
            case "place" -> set.placeSound();
            case "break" -> set.breakSound();
            default -> set.hitSound();
        };
        // Some have none, such as air.
        if (set != null && event.isEmpty()) return null;
        float volume = set == null ? 1 : set.volume(), pitch = set == null ? 1 : set.pitch();
        return new Sound(event.map(holder -> holder.value().location()).orElseGet(() -> Identifier.withDefaultNamespace(usual)), switch (verb) {
            case "step" -> volume * 0.15f;
            case "land" -> volume * 0.5f;
            case "hit" -> (volume + 1) / 8;
            default -> (volume + 1) / 2;
        }, switch (verb) {
            case "step" -> pitch;
            case "land" -> pitch * 0.75f;
            case "hit" -> pitch * 0.5f;
            default -> pitch * 0.8f;
        });
    }
}
