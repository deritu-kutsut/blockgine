package dev.deritu.blockgine.blocks;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What is solid of each block, by its name. They are the shapes of Minecraft, with a single box for what has many small ones, such as an anvil. */
final class BlockShapes {
    static final float[][] FULL = {{0, 0, 0, 1, 1, 1}}, NONE = {};

    /** What nobody bumps into: plants, signs, and things as low as a candle. */
    private static final Pattern SOFT = Pattern.compile("(cave_|void_)?air|water|lava|bubble_column|structure_void|light|moving_piston|cobweb|powder_snow|nether_portal|end_portal|end_gateway|(soul_)?fire"
            + "|(?!potted_).*(_sapling|_propagule|_fungus|_tulip|_sprouts|_bush|eyeblossom|dandelion|orchid)|(?!mangrove_roots|muddy_).*_roots|bush|red_shrub|(short_|tall_)?(dry_)?(sea)?grass|(large_)?fern"
            + "|poppy|allium|azure_bluet|oxeye_daisy|cornflower|wither_rose|lily_of_the_valley|torchflower(_crop)?|(brown|red)_mushroom|cactus_flower|sugar_cane|sunflower|lilac|peony|pitcher_plant|pitcher_crop"
            + "|wheat|carrots|potatoes|beetroots|nether_wart|(attached_)?(melon|pumpkin)_stem|(cave_|weeping_|twisting_)?vines?(_plant)?|glow_lichen|resin_clump|sculk_vein|kelp(_plant)?|(dead_)?(tube|brain|bubble|fire|horn)_coral(_fan|_wall_fan)?"
            + "|spore_blossom|pink_petals|wildflowers|leaf_litter|(big_dripleaf_stem|small_dripleaf)|frogspawn|pale_hanging_moss|(.*_)?torch|(.*_)?rail|(.*_)?candle|sea_pickle|turtle_egg|tripwire(_hook)?|redstone_wire|lever"
            + "|(?!.*_wall_hanging_).*_(button|pressure_plate|banner|sign)");
    /** From the floor up to so many pixels. */
    private static final Pattern LOW = Pattern.compile("(?<h1>.*_carpet|lily_pad)|(?<h2>repeater|comparator)|(?<h6>daylight_detector|straw_bed)|(?<h7>(soul_)?campfire)|(?<h8>(calibrated_)?sculk_sensor|sculk_shrieker)"
            + "|(?<h9>stonecutter|.*_bed)|(?<h12>enchanting_table)|(?<h13>end_portal_frame)|(?<h14>soul_sand|mud|lectern)|(?<h15>farmland|dirt_path)");
    private static final int[] LOWS = {1, 2, 6, 7, 8, 9, 12, 13, 14, 15};
    /** In the middle of the block: half of their width, in pixels, and from where to where they go. */
    private static final Pattern POST = Pattern.compile("(?<a3x0x6>flower_pot|potted_.*)|(?<b4x0x8>.*_(skull|head)|heavy_core)|(?<c3x0x9>(.*_)?lantern(?<!sea_lantern|jack_o_lantern))|(?<d5x0x14>.*golem_statue)|(?<e5x0x10>dried_ghast)"
            + "|(?<f3x5x11>conduit)|(?<g2x0x16>bamboo)|(?<h3x0x16>pointed_dripstone|sulfur_spike|icicle)|(?<i5x0x7>.*amethyst_(bud|cluster)|ice_crystal)|(?<j7x0x16>dragon_egg|decorated_pot|sniffer_egg|cactus)"
            + "|(?<k7x0x14>brewing_stand|.*candle_cake)|(?<m7x0x8>cake)|(?<n7x0x15>honey_block)|(?<o7x0x14>(.*_)?chest)|(?<l6x0x16>.*anvil|bell|grindstone)");
    private static final Pattern NUMBERS = Pattern.compile("\\(\\?<([a-o])(\\d+)x(\\d+)x(\\d+)>"), ROD = Pattern.compile("end_rod|(.*_)?lightning_rod|(.*_)?chain");

    private BlockShapes() {}

    private static float[] box(float x0, float y0, float z0, float x1, float y1, float z1) {
        return new float[] {x0 / 16, y0 / 16, z0 / 16, x1 / 16, y1 / 16, z1 / 16};
    }

    /** From something drawn at the north side to the same at another one. */
    static float[] turn(float[] b, int side) {
        for (int i = 0; i < side; i++) b = new float[] {1 - b[5], b[1], b[0], 1 - b[2], b[4], b[3]};
        return b;
    }

    private static float[][] one(float[] box) {
        return new float[][] {box};
    }

    static float[][] of(Block block) {
        String id = block.id;
        if (SOFT.matcher(id).matches()) return NONE;
        switch (block.link) {
            case STAIRS -> {
                return stairs(block);
            }
            case FENCE, PANE, WALL -> {
                float middle = block.link == Block.Link.FENCE ? 2 : block.link == Block.Link.WALL ? 4 : 1, arm = block.link == Block.Link.WALL ? 3 : middle, high = block.link == Block.Link.PANE ? 16 : 24;
                List<float[]> boxes = new ArrayList<>();
                boolean[] on = new boolean[4];
                for (int side = 0; side < 4; side++) on[side] = !block.state(Block.SIDES.get(side), "false").matches("false|none");
                // Two arms in a row are a single box.
                for (int side = 0; side < 2; side++) if (on[side] && on[side + 2]) boxes.add(turn(box(8 - arm, 0, 0, 8 + arm, high, 16), side));
                for (int side = 0; side < 4; side++) if (on[side] && !on[(side + 2) % 4]) boxes.add(turn(box(8 - arm, 0, 0, 8 + arm, high, 8 + arm), side));
                boolean post = block.link == Block.Link.WALL ? !block.state("up", "true").equals("false") : boxes.isEmpty();
                if (post) boxes.add(box(8 - middle, 0, 8 - middle, 8 + middle, high, 8 + middle));
                return boxes.toArray(float[][]::new);
            }
            case GATE -> {
                return block.state("open", "false").equals("true") ? NONE : one(turn(box(0, 0, 6, 16, 24, 10), block.facing()));
            }
            default -> { }
        }
        if (id.endsWith("_slab")) {
            String type = block.state("type", "bottom");
            return type.equals("double") ? FULL : one(type.equals("top") ? box(0, 8, 0, 16, 16, 16) : box(0, 0, 0, 16, 8, 16));
        }
        if (id.equals("snow")) {
            int layers = number(block, "layers", 1);
            return layers < 2 ? NONE : one(box(0, 0, 0, 16, layers * 2 - 2, 16));
        }
        boolean open = block.state("open", "false").equals("true");
        // What is on a side is on the one opposite to where it looks.
        int behind = (block.facing() + 2) % 4;
        if (id.endsWith("trapdoor")) return one(open ? turn(box(0, 0, 0, 16, 16, 3), behind) : block.state("half", "bottom").equals("top") ? box(0, 13, 0, 16, 16, 16) : box(0, 0, 0, 16, 3, 16));
        if (id.endsWith("_door")) return one(turn(box(0, 0, 0, 16, 16, 3), open ? behind + (block.state("hinge", "left").equals("right") ? 3 : 1) & 3 : behind));
        if (id.equals("ladder")) return one(turn(box(0, 0, 0, 16, 16, 3), behind));
        if (id.endsWith("_wall_hanging_sign")) return one(turn(box(0, 14, 6, 16, 16, 10), block.facing()));
        if (id.endsWith("_shelf")) return one(turn(box(0, 0, 0, 16, 16, 5), behind));
        if (id.endsWith("_wall_skull") || id.endsWith("_wall_head")) return one(turn(box(4, 4, 0, 12, 12, 8), behind));
        if (id.equals("cocoa")) return one(turn(box(4, 4, 0, 12, 12, 8), block.facing()));
        if (id.equals("big_dripleaf")) return block.state("tilt", "none").equals("full") ? NONE : one(box(0, 11, 0, 16, 15, 16));
        if (id.endsWith("cauldron") || id.equals("composter") || id.equals("hopper") || id.equals("scaffolding")) return FULL;
        if (id.equals("piston_head")) return FULL;
        if (id.endsWith("piston") && block.state("extended", "false").equals("true")) return piston(block.state("facing", "north"));
        if (ROD.matcher(id).matches()) {
            String way = block.state("axis", switch (block.state("facing", "up")) {
                case "east", "west" -> "x";
                case "north", "south" -> "z";
                default -> "y";
            });
            return one(way.equals("x") ? box(0, 6, 6, 16, 10, 10) : way.equals("z") ? box(6, 6, 0, 10, 10, 16) : box(6, 0, 6, 10, 16, 10));
        }
        if (id.equals("azalea") || id.equals("flowering_azalea")) return one(box(0, 8, 0, 16, 16, 16));
        if (id.equals("chorus_plant")) return one(box(3, 0, 3, 13, 16, 13));
        if (id.equals("shelf_mushroom")) return NONE;
        Matcher low = LOW.matcher(id);
        if (low.matches()) for (int height : LOWS) if (low.group("h" + height) != null) return one(box(0, 0, 0, 16, height, 16));
        Matcher post = POST.matcher(id);
        if (post.matches()) {
            Matcher numbers = NUMBERS.matcher(POST.pattern());
            while (numbers.find()) {
                if (post.group(numbers.group(1) + numbers.group(2) + "x" + numbers.group(3) + "x" + numbers.group(4)) == null) continue;
                int half = Integer.parseInt(numbers.group(2));
                return one(box(8 - half, Integer.parseInt(numbers.group(3)), 8 - half, 8 + half, Integer.parseInt(numbers.group(4)), 8 + half));
            }
        }
        return FULL;
    }

    private static float[][] piston(String facing) {
        return one(switch (facing) {
            case "up" -> box(0, 0, 0, 16, 12, 16);
            case "down" -> box(0, 4, 0, 16, 16, 16);
            default -> turn(box(0, 0, 4, 16, 16, 16), Math.max(0, Block.SIDES.indexOf(facing)));
        });
    }

    /** Half a block below, or above when it is upside down, and one, two or three quarters of the other half. */
    private static float[][] stairs(Block block) {
        boolean top = block.state("half", "bottom").equals("top");
        float low = top ? 0 : 8;
        String shape = block.state("shape", "straight");
        List<float[]> boxes = new ArrayList<>(List.of(top ? box(0, 8, 0, 16, 16, 16) : box(0, 0, 0, 16, 8, 16)));
        int side = block.facing();
        if (shape.startsWith("outer")) boxes.add(turn(box(0, low, 0, 8, low + 8, 8), shape.endsWith("left") ? side : side + 1 & 3));
        else {
            boxes.add(turn(box(0, low, 0, 16, low + 8, 8), side));
            if (shape.startsWith("inner")) boxes.add(turn(box(0, low, 8, 8, low + 8, 16), shape.endsWith("left") ? side : side + 3 & 3));
        }
        return boxes.toArray(float[][]::new);
    }

    static int number(Block block, String property, int usual) {
        try {
            return Math.clamp(Integer.parseInt(block.state(property, "" + usual)), 0, 25);
        } catch (NumberFormatException e) {
            return usual;
        }
    }
}
