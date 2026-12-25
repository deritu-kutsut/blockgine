package dev.deritu.blockgine.blocks;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The states that come from the neighbours, next to those that the code of the real Minecraft gives. */
class MinecraftLinksTest {
    @BeforeAll
    static void start() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // The groups of blocks, such as all the walls, are files of the world, which nobody has read here.
        Map<TagKey<net.minecraft.world.level.block.Block>, List<Holder<net.minecraft.world.level.block.Block>>> tags = new HashMap<>();
        for (String name : List.of("fences", "wooden_fences", "fence_gates", "walls", "stairs", "leaves", "shulker_boxes", "wall_post_override", "snow", "bars", "unstable_bottom_center")) {
            tags.put(TagKey.create(Registries.BLOCK, Identifier.withDefaultNamespace(name)), List.copyOf(tag(name)));
        }
        BuiltInRegistries.BLOCK.prepareTagReload(new TagLoader.LoadResult<>(Registries.BLOCK, tags)).apply();
    }

    private static Set<Holder<net.minecraft.world.level.block.Block>> tag(String name) throws Exception {
        Set<Holder<net.minecraft.world.level.block.Block>> all = new LinkedHashSet<>();
        try (var in = MinecraftLinksTest.class.getResourceAsStream("/data/minecraft/tags/block/" + name + ".json")) {
            if (in == null) return all;
            for (var value : JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("values")) {
                String id = value.getAsString();
                if (id.startsWith("#")) all.addAll(tag(id.substring(id.indexOf(':') + 1)));
                else all.add(BuiltInRegistries.BLOCK.get(Identifier.parse(id)).orElseThrow());
            }
        }
        return all;
    }

    private static final int SIDE = 24;

    private static LevelAccessor level(Map<BlockPos, BlockState> blocks) {
        InvocationHandler handler = (proxy, method, args) -> switch (method.getName()) {
            case "getBlockState" -> blocks.getOrDefault((BlockPos) args[0], Blocks.AIR.defaultBlockState());
            case "getFluidState" -> Fluids.EMPTY.defaultFluidState();
            case "getRandom" -> RandomSource.create(1);
            case "isClientSide" -> true;
            default -> {
                if (method.isDefault()) yield InvocationHandler.invokeDefault(proxy, method, args);
                Class<?> type = method.getReturnType();
                yield type == boolean.class ? false : type == int.class ? 0 : type == long.class ? 0L : type.isInterface() ? nothing(type) : null;
            }
        };
        return (LevelAccessor) Proxy.newProxyInstance(MinecraftLinksTest.class.getClassLoader(), new Class<?>[] {LevelAccessor.class}, handler);
    }

    private static Object nothing(Class<?> type) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> method.getReturnType() == long.class ? 0L : method.getReturnType() == int.class ? 0 : method.getReturnType() == boolean.class ? false : null);
    }

    private static BlockState state(String name) throws Exception {
        return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, name, false).blockState();
    }

    @Test
    void theNeighboursGiveTheStateOfMinecraft() throws Exception {
        List<String> names = new ArrayList<>(List.of("stone", "stone", "oak_leaves", "oak_fence", "oak_fence", "spruce_fence", "nether_brick_fence", "glass_pane", "glass_pane", "red_stained_glass_pane", "iron_bars",
                "cobblestone_wall", "cobblestone_wall", "cobblestone_wall", "brick_wall", "oak_slab[type=top]", "oak_slab", "glass", "white_carpet", "carved_pumpkin", "grass_block", "snow", "chest", "torch"));
        for (String facing : Block.SIDES) {
            for (String half : List.of("bottom", "top")) names.add("oak_stairs[facing=" + facing + ",half=" + half + "]");
            names.add("oak_stairs[facing=" + facing + "]");
            names.add("oak_fence_gate[facing=" + facing + "]");
        }
        Random random = new Random(5);
        Map<BlockPos, BlockState> real = new HashMap<>();
        Map<BlockPos, Block> own = new HashMap<>();
        for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, SIDE, SIDE, SIDE)) {
            if (random.nextInt(10) < 3) continue;
            String name = names.get(random.nextInt(names.size()));
            BlockState state = state(name);
            // A command does not say which way a block without one looks.
            real.put(pos.immutable(), state);
            own.put(pos.immutable(), Block.of("minecraft:" + name));
        }
        LevelAccessor level = level(real);
        // A wall depends on the one above.
        for (int pass = 0; pass < 4; pass++) {
            Map<BlockPos, BlockState> next = new HashMap<>();
            real.forEach((pos, state) -> next.put(pos, net.minecraft.world.level.block.Block.updateFromNeighbourShapes(state, level, pos)));
            real.putAll(next);
        }
        Map<String, Integer> wrong = new java.util.TreeMap<>();
        List<String> examples = new ArrayList<>();
        int compared = 0;
        for (var entry : own.entrySet()) {
            Block block = entry.getValue();
            if (block.link == Block.Link.NONE) continue;
            BlockPos pos = entry.getKey();
            // What Minecraft would drop, such as a carpet over nothing, is air there.
            // How high a wall goes under two more of them is not looked at.
            Block over = own.get(pos.above());
            boolean high = over != null && over.link == Block.Link.WALL;
            Block linked = BlockLinks.of(block, (x, y, z) -> own.get(pos.offset(x, y, z)));
            Map<String, String> there = Block.of(MinecraftShapesTest.name(real.get(pos))).state;
            compared++;
            for (var property : linked.state.entrySet()) {
                if (property.getValue().equals(there.get(property.getKey())) || high && property.getKey().equals("up")) continue;
                wrong.merge(block.id + " " + property.getKey(), 1, Integer::sum);
                if (examples.size() < 40) examples.add(linked.name() + " " + property.getKey() + "=" + there.get(property.getKey()) + " " + java.util.Arrays.stream(net.minecraft.core.Direction.values())
                        .map(side -> side + " " + (own.get(pos.relative(side)) == null ? "-" : MinecraftShapesTest.name(real.get(pos.relative(side))).substring(10))).toList());
            }
        }
        assertTrue(compared > 5000, compared + " blocks");
        assertEquals(Map.of(), wrong, compared + " blocks\n" + String.join("\n", examples));
    }
}
