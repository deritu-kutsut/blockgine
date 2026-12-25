package dev.deritu.blockgine.minecraft;

import dev.deritu.blockgine.blocks.Block;
import java.util.regex.Pattern;

/**
 * How the wind moves a plant of blocks. Each vertex has a number, in {@link #WHOLE} parts of how far the top of a flower goes, over the two bits
 * of the glint in {@link dev.deritu.blockgine.render.VertexBatch#GLINT}, and scene.glsl moves it.
 */
enum Sway {
    /** Not at all. */
    NONE,
    /** All of it a little, as leaves and vines, which hold on to others everywhere. */
    HUNG,
    /** The more the higher it is, as what grows from the floor. */
    ROOTED,
    /** The upper block of a plant of two. */
    UPPER;

    static final int WHOLE = 28, MOST = 63;
    private static final Pattern LEAVES = Pattern.compile(".*_leaves|vine|cave_vines|cave_vines_plant|weeping_vines|weeping_vines_plant|hanging_roots|pale_hanging_moss|spore_blossom"),
            GROWN = Pattern.compile("short_grass|tall_grass|fern|large_fern|short_dry_grass|tall_dry_grass|dead_bush|bush|firefly_bush|.*_sapling|wheat|carrots|potatoes|beetroots|torchflower|torchflower_crop|pitcher_plant|pitcher_crop"
                    + "|dandelion|golden_dandelion|poppy|blue_orchid|allium|azure_bluet|.*_tulip|oxeye_daisy|cornflower|lily_of_the_valley|wither_rose|sunflower|lilac|rose_bush|peony|sweet_berry_bush|nether_wart"
                    + "|crimson_roots|warped_roots|nether_sprouts|twisting_vines|twisting_vines_plant|open_eyeblossom|closed_eyeblossom|cactus_flower");

    static Sway of(Block block) {
        if (LEAVES.matcher(block.id).matches()) return HUNG;
        if (!GROWN.matcher(block.id).matches()) return NONE;
        return "upper".equals(block.state.get("half")) ? UPPER : ROOTED;
    }

    /** The number of a vertex that is that high in its block, from 0 to 1. */
    int at(float height) {
        float up = Math.clamp(height, 0, 1.2f);
        return switch (this) {
            case NONE -> 0;
            case HUNG -> WHOLE * 3 / 10;
            case ROOTED -> Math.round(WHOLE * up);
            case UPPER -> Math.min(MOST, Math.round(WHOLE * (1 + up)));
        };
    }
}
