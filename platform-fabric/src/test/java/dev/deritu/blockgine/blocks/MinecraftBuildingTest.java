package dev.deritu.blockgine.blocks;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.minecraft.BlockProperties;
import dev.deritu.blockgine.minecraft.MinecraftFiles;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.SharedConstants;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What the editor does with blocks, next to the real Minecraft. */
class MinecraftBuildingTest {
    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static byte[] file(String path) {
        try (InputStream in = MinecraftBuildingTest.class.getResourceAsStream(path)) {
            return in == null ? null : in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** As Minecraft writes a state, with all its properties. */
    private static String name(BlockState state) {
        Map<String, String> all = new TreeMap<>();
        String text = state.toString();
        int open = text.lastIndexOf('[');
        if (open >= 0) for (String property : text.substring(open + 1, text.length() - 1).split(",")) all.put(property.split("=")[0], property.split("=")[1]);
        return Block.name(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(), all);
    }

    @Test
    void everyStateTurnsAsInMinecraft() {
        Map<String, String> wrong = new TreeMap<>();
        int states = 0;
        for (var block : BuiltInRegistries.BLOCK) for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            states++;
            String name = name(state), id = BuiltInRegistries.BLOCK.getKey(block).getPath();
            String quarter = name(state.rotate(Rotation.CLOCKWISE_90)), mirror = name(state.mirror(Mirror.FRONT_BACK));
            // Minecraft leaves these as they are, or half done: the corners of stairs, for instance, end on the wrong side.
            if (id.matches("(.*_)?(stairs|chest|anvil)|chorus_plant|fire")) {
                sameBoxes(name);
                continue;
            }
            if (!quarter.equals(BlockTurn.quarter(name))) wrong.putIfAbsent(id + " turned", name + " is " + quarter + " and not " + BlockTurn.quarter(name));
            if (!mirror.equals(BlockTurn.mirror(name))) wrong.putIfAbsent(id + " mirrored", name + " is " + mirror + " and not " + BlockTurn.mirror(name));
        }
        System.out.println(states + " states turned, wrong: " + wrong.size());
        assertTrue(wrong.isEmpty(), () -> wrong.size() + " wrong\n" + String.join("\n", wrong.values().stream().limit(60).toList()));
    }

    /** What is solid of it is seen in a mirror too, and goes back to the same place after four turns. */
    private static void sameBoxes(String name) {
        String mirror = BlockTurn.mirror(name), quarter = BlockTurn.quarter(name);
        for (int i = 0; i < 64; i++) {
            float x = (i % 4 + 0.5f) / 4, y = (i / 16 + 0.5f) / 4, z = (i / 4 % 4 + 0.5f) / 4;
            assertEquals(solid(name, x, y, z), solid(mirror, 1 - x, y, z), name + " in a mirror");
            assertEquals(solid(name, x, y, z), solid(quarter, 1 - z, y, x), name + " turned");
        }
    }

    private static boolean solid(String name, float x, float y, float z) {
        for (float[] box : Block.of(name).boxes()) if (x > box[0] && y > box[1] && z > box[2] && x < box[3] && y < box[4] && z < box[5]) return true;
        return false;
    }

    @Test
    void whatIsPlacedExists() {
        BlockProperties properties = new BlockProperties(() -> (MinecraftFiles) path -> file("/assets/minecraft/" + path));
        List<String> wrong = new ArrayList<>();
        int[][] sides = {{0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
        for (var block : BuiltInRegistries.BLOCK) for (int[] side : sides) for (int look = 0; look < 4; look++) {
            String id = BuiltInRegistries.BLOCK.getKey(block).toString();
            for (BlockPlace.Part part : BlockPlace.parts(id, properties::of, side[0], side[1], side[2], look > 1, look, (x, y, z) -> null)) {
                try {
                    BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, part.name(), false);
                } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
                    wrong.add(part.name() + ": " + e.getMessage());
                }
            }
        }
        assertTrue(wrong.isEmpty(), () -> wrong.size() + " wrong\n" + String.join("\n", wrong.stream().distinct().limit(40).toList()));
        assertEquals("minecraft:oak_stairs[facing=west,half=bottom]", BlockPlace.parts("minecraft:oak_stairs", properties::of, 0, 1, 0, false, 3, (x, y, z) -> null).getFirst().name());
        assertEquals("minecraft:wall_torch[facing=east]", BlockPlace.parts("minecraft:torch", properties::of, 1, 0, 0, false, 3, (x, y, z) -> null).getFirst().name());
        assertEquals(2, BlockPlace.parts("minecraft:oak_door", properties::of, 0, 1, 0, false, 3, (x, y, z) -> null).size());
        assertEquals("minecraft:stone_brick_stairs[facing=east]", BlockPlace.instead("minecraft:oak_stairs[facing=east]", "minecraft:stone_brick_stairs", properties::of));
        assertEquals("minecraft:stone", BlockPlace.instead("minecraft:oak_stairs[facing=east]", "minecraft:stone", properties::of));
    }

    /** The houses of the villages, which Minecraft has as files of its structure blocks. */
    @Test
    void realStructuresAreRead() throws IOException {
        int read = 0;
        for (String name : List.of("village/plains/houses/plains_small_house_1", "village/plains/houses/plains_library_1", "village/desert/houses/desert_temple_1", "igloo/top", "end_city/ship", "ancient_city/city_center/city_center_1")) {
            byte[] bytes = file("/data/minecraft/structure/" + name + ".nbt");
            if (bytes == null) continue;
            read++;
            BlockPiece piece = StructureFile.read(bytes).piece();
            CompoundTag real = NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtAccounter.unlimitedHeap());
            var size = real.getListOrEmpty("size");
            assertEquals(List.of(size.getIntOr(0, 0), size.getIntOr(1, 0), size.getIntOr(2, 0)), List.of(piece.width(), piece.height(), piece.depth()), name);
            var palette = real.getListOrEmpty("palette");
            Map<Integer, String> names = new HashMap<>();
            for (int i = 0; i < palette.size(); i++) names.put(i, palette.getCompoundOrEmpty(i).getStringOr("id", ""));
            int blocks = 0;
            for (int i = 0; i < real.getListOrEmpty("blocks").size(); i++) {
                CompoundTag block = real.getListOrEmpty("blocks").getCompoundOrEmpty(i);
                var at = block.getListOrEmpty("pos");
                String is = names.get(block.getIntOr("state", 0)), here = piece.get(at.getIntOr(0, 0), at.getIntOr(1, 0), at.getIntOr(2, 0));
                if (is.matches("minecraft:(air|structure_void)")) continue;
                blocks++;
                assertEquals(is, here == null ? null : "minecraft:" + Block.of(here).id, name);
            }
            assertEquals(blocks, piece.blocks());
            System.out.println(name + ": " + blocks + " blocks");
        }
        assertTrue(read >= 3, "only " + read);
    }
}
