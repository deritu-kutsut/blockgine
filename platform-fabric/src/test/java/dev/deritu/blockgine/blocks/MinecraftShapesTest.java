package dev.deritu.blockgine.blocks;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What the engine knows of the blocks by their names alone, next to the code of the real Minecraft. */
class MinecraftShapesTest {
    /** Too small for anybody to notice. */
    private static final Pattern TINY = Pattern.compile("shelf_mushroom|.*amethyst_bud|icicle|pointed_dripstone|sulfur_spike|chorus_plant");
    /** With many small boxes in Minecraft, or lower than a step, and a single one or none here. */
    private static final Pattern SIMPLER = Pattern.compile(".*(cauldron|lantern|anvil|_bed|chain|rod|candle|cake|dripstone|spike|icicle|turtle_egg|sea_pickle|amethyst_.*|chest|cocoa|_shelf|skull|_head|azalea|_wall_hanging_sign)"
            + "|composter|hopper|bell|grindstone|lectern|scaffolding|piston_head|brewing_stand|end_portal_frame|pitcher_crop|ice_crystal|dried_ghast|sniffer_egg|bamboo|cake|pale_moss_carpet|big_dripleaf|.*golem_statue|lily_pad|potted.*");

    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    static String name(BlockState state) {
        Map<String, String> properties = new TreeMap<>();
        state.getValues().forEach(value -> properties.put(value.property().getName(), value.valueName()));
        return Block.name(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(), properties);
    }

    /** Which of the small cubes of a block, two pixels wide, are solid. */
    private static String cubes(List<float[]> boxes) {
        StringBuilder text = new StringBuilder();
        for (int y = 0; y < 12; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            float px = (x + 0.5f) / 16, py = (y * 2 + 0.5f) / 16, pz = (z + 0.5f) / 16;
            text.append(boxes.stream().anyMatch(b -> px > b[0] && px < b[3] && py > b[1] && py < b[4] && pz > b[2] && pz < b[5]) ? '#' : '.');
        }
        return text.toString();
    }

    @Test
    void theSolidPartsAreThoseOfMinecraft() {
        List<String> wrong = new ArrayList<>();
        int states = 0;
        for (var block : BuiltInRegistries.BLOCK) {
            String id = BuiltInRegistries.BLOCK.getKey(block).getPath();
            if (TINY.matcher(id).matches()) continue;
            boolean simpler = SIMPLER.matcher(id).matches();
            for (BlockState state : simpler ? List.of(block.defaultBlockState()) : block.getStateDefinition().getPossibleStates()) {
                List<float[]> real = new ArrayList<>();
                for (AABB b : state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs()) {
                    real.add(new float[] {(float) b.minX, (float) b.minY, (float) b.minZ, (float) b.maxX, (float) b.maxY, (float) b.maxZ});
                }
                List<float[]> own = List.of(Block.of(name(state)).boxes());
                states++;
                float top = 0, ownTop = 0;
                for (float[] box : real) top = Math.max(top, box[4]);
                for (float[] box : own) ownTop = Math.max(ownTop, box[4]);
                boolean same = simpler ? real.isEmpty() == own.isEmpty() && Math.abs(top - ownTop) < 0.13f || top <= 0.45f && own.isEmpty() : cubes(real).equals(cubes(own));
                if (same) continue;
                wrong.add(String.format(Locale.ROOT, "%s: %s, and not %s", name(state), text(real), text(own)));
                break;
            }
        }
        assertTrue(states > 20_000, states + " states");
        assertEquals(List.of(), wrong, String.join("\n", wrong));
    }

    private static String text(List<float[]> boxes) {
        StringBuilder text = new StringBuilder();
        for (float[] box : boxes) {
            text.append('[');
            for (float at : box) text.append(Math.round(at * 160) / 10f).append(' ');
            text.append(']');
        }
        return text.toString();
    }
}
