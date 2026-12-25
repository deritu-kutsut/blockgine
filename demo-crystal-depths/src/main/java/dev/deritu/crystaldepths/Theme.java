package dev.deritu.crystaldepths;

import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import org.joml.Vector3f;

/** What a depth is made of: its blocks, its light, its music and those who live there, all of them of Minecraft. {@link Scenery} says which one a level has. */
enum Theme {
    LUSH_CAVES {
        {
            title = "biome.minecraft.lush_caves";
            cave = true;
            floor = mix("moss_block*7,mossy_cobblestone,rooted_dirt*2,coarse_dirt*2,gravel,stone*2,tuff");
            border = mix("moss_block*3,mossy_cobblestone,stone,andesite");
            wall = mix("moss_block*3,mossy_cobblestone*2,stone*7,andesite*2,coal_ore,stone*3,copper_ore,tuff*2");
            crown = mix("moss_block*5,mossy_cobblestone,stone*2");
            rock = mix("stone*4,andesite,tuff,dirt");
            pillar = List.of("oak_log", "stripped_oak_log", "oak_log");
            stairs = "mossy_cobblestone_stairs";
            fluid = "water";
            lamp(1.65f, 1.15f, 0.6f, "flame", "wall_torch", "lantern");
            air("spore_blossom_air", 3, 0.09f, 0.5f, 0.85f, 0.35f);
            light(0.2f, 0.27f, 0.2f, 0.24f, 0.31f, 0.23f, 0.13f, 0.19f, 0.12f, 0.018f, 0.035f, 0.026f, 26, 60);
            music = "music.overworld.lush_caves";
            weak = List.of("zombie", "spider", "cave_spider", "bogged");
            strong = List.of("creeper", "witch", "slime");
            captain = "zombie_villager";
            boss = new Boss("giant", "slam", "", 1.4f);
            loot = List.of("iron_pickaxe", "iron_sword", "chainmail_chestplate", "bread", "golden_apple", "arrow", "emerald");
        }
    },
    ICE_CAVES {
        {
            title = "biome.minecraft.ice_caves";
            cave = true;
            floor = mix("snow_block*8,packed_ice*3,snow_block*2,stone,gravel");
            border = mix("packed_ice*2,snow_block*4,blue_ice");
            wall = mix("blue_ice*2,packed_ice*7,snow_block*3,packed_ice*2,stone,packed_ice");
            crown = mix("snow_block*8,packed_ice");
            rock = mix("packed_ice*3,stone*2,blue_ice");
            pillar = List.of("packed_ice_bricks", "packed_ice_bricks", "chiseled_packed_ice");
            stairs = "packed_ice_brick_stairs";
            fluid = null;
            lamp(0.3f, 0.62f, 0.85f, "soul_fire_flame", "soul_wall_torch", "soul_lantern");
            air("snowflake", 6, 0.08f, 1, 1, 1);
            light(0.13f, 0.16f, 0.22f, 0.15f, 0.19f, 0.26f, 0.1f, 0.13f, 0.18f, 0.03f, 0.05f, 0.08f, 24, 58);
            music = "music.overworld.snowy_slopes";
            weak = List.of("frostbite", "stray", "frostbite", "wolf");
            strong = List.of("pillager", "vindicator", "snow_golem");
            captain = "polar_bear";
            boss = new Boss("ravager", "charge,slam", "pillager", 1.5f);
            loot = List.of("iron_axe", "iron_chestplate", "snowball", "cooked_salmon", "golden_apple", "crossbow", "emerald");
        }
    },
    DESERT_TEMPLE {
        {
            title = "Desert Temple";
            floor = mix("smooth_sandstone*6,cut_sandstone*2,sandstone*3,sand");
            border = mix("cut_sandstone");
            trim = mix("orange_terracotta");
            wall = mix("sandstone*4,smooth_sandstone*2,sandstone*2,cut_sandstone");
            band = mix("chiseled_sandstone");
            crown = mix("cut_sandstone*5,smooth_sandstone");
            rock = mix("sandstone*3,sand,smooth_sandstone");
            pillar = List.of("cut_sandstone", "sandstone", "chiseled_sandstone");
            stairs = "smooth_sandstone_stairs";
            fluid = null;
            lamp(1.15f, 0.75f, 0.36f, "flame", "wall_torch", "lantern");
            air("dust", 2, 0.04f, 0.9f, 0.75f, 0.45f);
            light(0.2f, 0.17f, 0.12f, 0.18f, 0.16f, 0.13f, 0.13f, 0.1f, 0.07f, 0.055f, 0.038f, 0.02f, 26, 60);
            music = "music.overworld.desert";
            weak = List.of("husk", "parched", "husk", "spider");
            strong = List.of("creeper", "vindicator", "silverfish");
            captain = "vindicator";
            boss = new Boss("evoker", "fangs", "vex", 5);
            loot = List.of("golden_sword", "golden_helmet", "golden_chestplate", "tnt", "golden_apple", "bow", "emerald");
        }
    },
    OCEAN_MONUMENT {
        {
            title = "Ocean Monument";
            floor = mix("prismarine_bricks*6,prismarine*3,prismarine_bricks*2");
            border = mix("dark_prismarine");
            trim = mix("dark_prismarine");
            wall = mix("prismarine*3,prismarine_bricks*4,prismarine*2");
            band = mix("dark_prismarine");
            crown = mix("dark_prismarine*3,prismarine_bricks");
            rock = mix("prismarine*4,dark_prismarine");
            pillar = List.of("prismarine_bricks", "prismarine_bricks", "sea_lantern");
            stairs = "dark_prismarine_stairs";
            fluid = "water";
            lamp(0.75f, 1.35f, 1.25f, "", null, "sea_lantern");
            air("bubble", 4, 0.06f, 0.8f, 1, 1);
            light(0.16f, 0.29f, 0.32f, 0.18f, 0.32f, 0.36f, 0.09f, 0.19f, 0.22f, 0.012f, 0.045f, 0.06f, 22, 52);
            music = "music.under_water";
            weak = List.of("drowned", "zombie_nautilus", "drowned");
            strong = List.of("guardian");
            captain = "guardian";
            boss = new Boss("elder_guardian", "beam,slam", "guardian", 2.2f);
            loot = List.of("trident", "diamond_boots", "cooked_cod", "potion", "golden_apple", "turtle_helmet", "emerald");
        }
    },
    NETHER_FORTRESS {
        {
            title = "Nether Fortress";
            floor = mix("nether_bricks*8,cracked_nether_bricks*2,nether_bricks*3");
            border = mix("red_nether_bricks");
            trim = mix("red_nether_bricks");
            wall = mix("nether_bricks*7,cracked_nether_bricks*2,nether_bricks*3");
            band = mix("chiseled_nether_bricks,red_nether_bricks*2");
            crown = mix("nether_bricks*4,red_nether_bricks");
            rock = mix("netherrack*5,nether_quartz_ore,netherrack*2,nether_gold_ore");
            pillar = List.of("chiseled_nether_bricks", "nether_bricks", "red_nether_bricks");
            stairs = "nether_brick_stairs";
            fluid = "lava";
            lamp(2.6f, 1.5f, 0.75f, "flame", "wall_torch", "glowstone");
            air("ash", 6, 0.05f, 0.75f, 0.6f, 0.55f);
            light(0.62f, 0.38f, 0.3f, 0.55f, 0.36f, 0.3f, 0.45f, 0.2f, 0.12f, 0.06f, 0.014f, 0.01f, 24, 56);
            music = "music.nether.nether_wastes";
            weak = List.of("wither_skeleton", "zombified_piglin", "magma_cube");
            strong = List.of("blaze", "wither_skeleton");
            captain = "blaze";
            boss = new Boss("wither", "volley,charge", "wither_skeleton", 0.8f);
            loot = List.of("diamond_sword", "netherite_scrap", "blaze_rod", "fire_charge", "golden_apple", "diamond_leggings", "emerald");
        }
    },
    BASTION {
        {
            title = "Bastion Remnant";
            floor = mix("polished_blackstone_bricks*6,cracked_polished_blackstone_bricks*2,blackstone*2,polished_blackstone_bricks*2,gilded_blackstone");
            border = mix("polished_blackstone");
            trim = mix("polished_blackstone*3,gilded_blackstone");
            wall = mix("polished_blackstone_bricks*5,cracked_polished_blackstone_bricks*2,blackstone*3,polished_blackstone_bricks*2,gilded_blackstone");
            band = mix("chiseled_polished_blackstone*2,gilded_blackstone");
            crown = mix("polished_blackstone_bricks*2,blackstone*2,basalt");
            rock = mix("blackstone*3,basalt*2,netherrack");
            pillar = List.of("polished_basalt", "polished_basalt", "gold_block");
            stairs = "polished_blackstone_brick_stairs";
            fluid = "lava";
            lamp(1.75f, 1.1f, 0.5f, "flame", "wall_torch", "lantern");
            air("white_ash", 5, 0.05f, 0.9f, 0.85f, 0.8f);
            light(0.32f, 0.23f, 0.2f, 0.29f, 0.23f, 0.22f, 0.24f, 0.13f, 0.08f, 0.045f, 0.018f, 0.014f, 24, 56);
            music = "music.nether.crimson_forest";
            weak = List.of("piglin", "zombified_piglin", "piglin", "magma_cube");
            strong = List.of("hoglin", "piglin_brute");
            captain = "hoglin";
            boss = new Boss("piglin_brute", "charge,slam", "piglin", 6);
            loot = List.of("golden_axe", "netherite_scrap", "gold_ingot", "golden_carrot", "golden_apple", "diamond_chestplate", "crossbow");
        }
    },
    ANCIENT_CITY {
        {
            title = "Ancient City";
            floor = mix("sculk*2,deepslate_tiles*5,cracked_deepslate_tiles*2,deepslate_bricks*3,gray_wool");
            border = mix("polished_deepslate*4,sculk");
            trim = mix("gray_wool*3,sculk");
            wall = mix("sculk,deepslate_bricks*6,cracked_deepslate_bricks*2,deepslate_tiles*2,cobbled_deepslate");
            band = mix("chiseled_deepslate*2,polished_deepslate");
            crown = mix("sculk*2,deepslate_tiles*3,polished_deepslate");
            rock = mix("deepslate*4,cobbled_deepslate,sculk");
            pillar = List.of("polished_basalt", "dark_oak_log", "reinforced_deepslate");
            stairs = "deepslate_tile_stairs";
            fluid = null;
            lamp(0.3f, 1.05f, 1.3f, "soul_fire_flame", "soul_wall_torch", "soul_lantern");
            air("sculk_soul", 1, 0.14f, 1, 1, 1);
            light(0.12f, 0.17f, 0.2f, 0.13f, 0.19f, 0.22f, 0.07f, 0.11f, 0.13f, 0.004f, 0.014f, 0.02f, 20, 48);
            music = "music.overworld.deep_dark";
            weak = List.of("skeleton", "zombie", "silverfish", "zombie");
            strong = List.of("vindicator", "enderman", "witch");
            captain = "creaking";
            boss = new Boss("warden", "sonic,slam,darkness", "", 0.9f);
            loot = List.of("diamond_hoe", "echo_shard", "diamond_leggings", "enchanted_golden_apple", "golden_apple", "netherite_scrap", "emerald");
        }
    },
    THE_END {
        {
            title = "biome.minecraft.the_end";
            floor = mix("end_stone*3,end_stone_bricks*8,end_stone*2");
            border = mix("purpur_block");
            trim = mix("purpur_block");
            wall = mix("end_stone_bricks*4,end_stone*2,end_stone_bricks*3");
            band = mix("purpur_pillar");
            crown = mix("end_stone_bricks*4,purpur_block,end_stone_bricks*2,end_stone");
            rock = mix("end_stone");
            pillar = List.of("obsidian", "obsidian", "crying_obsidian");
            stairs = "purpur_stairs";
            fluid = null;
            lamp(0.85f, 0.65f, 0.95f, "end_rod", "end_rod", "end_rod");
            air("portal", 5, 0.09f, 1, 1, 1);
            light(0.19f, 0.17f, 0.25f, 0.18f, 0.16f, 0.24f, 0.13f, 0.11f, 0.18f, 0.02f, 0.012f, 0.032f, 26, 60);
            music = "music.end";
            weak = List.of("enderman", "endermite", "endermite");
            strong = List.of("shulker", "enderman", "phantom");
            captain = "shulker";
            boss = new Boss("ender_dragon", "breath,charge,volley", "endermite", 0.75f);
            loot = List.of("diamond_sword", "diamond_chestplate", "chorus_fruit", "ender_pearl", "golden_apple", "elytra", "diamond_helmet");
        }
    };

    /** Blocks that lie next to each other in the order of the list, in patches: those of a place come from a smooth noise. */
    record Mix(List<String> blocks) {
        String pick(float luck) {
            return blocks.get(Math.clamp((int) (luck * blocks.size()), 0, blocks.size() - 1));
        }
    }

    /** {@code helpers} come when it is half dead, and {@code tougher} is its health next to the one of {@link MobFoes}. */
    record Boss(String mob, String moves, String helpers, float tougher) {}

    /** The name of Minecraft where it has one, or the text of the game. */
    String title;
    /** Nobody built it: its walls are not straight. */
    boolean cave;
    Mix floor, border, trim, wall, band, crown, rock;
    /** From the foot to the head, with the middle one repeated. */
    List<String> pillar;
    String stairs;
    /** In the pools, or null for those with holes. */
    String fluid;
    /** On a wall, or null, and standing. */
    String torch, lantern;
    /** Of the lamps, and the fire over them. */
    Vector3f lampColor;
    String flame;
    String particle;
    float particles, particleSize;
    Vector3f particleColor;
    final Vector3f sun = new Vector3f(), sky = new Vector3f(), ground = new Vector3f(), fog = new Vector3f();
    float fogStart, fogEnd;
    String music;
    List<String> weak, strong;
    String captain;
    Boss boss;
    List<String> loot;

    private static final List<Theme> EASY = List.of(LUSH_CAVES, ICE_CAVES, DESERT_TEMPLE, OCEAN_MONUMENT), HARD = List.of(NETHER_FORTRESS, BASTION);

    final String id = name().toLowerCase(Locale.ROOT);

    /** Of a level, or null. */
    static Theme of(Scene level) {
        List<Scenery> all = level.all(Scenery.class);
        return all.isEmpty() ? null : of(all.getFirst().theme);
    }

    /** The model of the doors of a level. */
    static String door(Scene level) {
        Theme theme = of(level);
        return theme == null ? "wall_doorway.blocks" : "door_" + theme.id + ".blocks";
    }

    /** Null for a level without one, or with one of another version. */
    static Theme of(String id) {
        for (Theme theme : values()) if (theme.id.equals(id)) return theme;
        return null;
    }

    /** The one of a depth: first the four easy ones in the order of the seed, then the others, and later any without repeating one until all came. {@code depth} is 1 for the second level. */
    static Theme of(long seed, int depth) {
        int lap = (depth - 1) / values().length;
        Random random = new Random(seed * 31 + lap);
        List<Theme> order = new ArrayList<>();
        if (lap == 0) {
            order.addAll(shuffled(EASY, random));
            order.addAll(shuffled(HARD, random));
            order.add(ANCIENT_CITY);
            order.add(THE_END);
        } else order.addAll(shuffled(List.of(values()), random));
        return order.get((depth - 1) % values().length);
    }

    private static List<Theme> shuffled(List<Theme> themes, Random random) {
        List<Theme> order = new ArrayList<>(themes);
        java.util.Collections.shuffle(order, random);
        return order;
    }

    static Mix mix(String text) {
        List<String> blocks = new ArrayList<>();
        for (String each : text.split(",(?![^\\[]*])")) {
            String[] parts = each.split("\\*");
            for (int i = parts.length < 2 ? 1 : Integer.parseInt(parts[1]); i > 0; i--) blocks.add(parts[0]);
        }
        return new Mix(blocks);
    }

    void lamp(float red, float green, float blue, String flame, String torch, String lantern) {
        lampColor = new Vector3f(red, green, blue);
        this.flame = flame;
        this.torch = torch;
        this.lantern = lantern;
    }

    void air(String particle, float rate, float size, float red, float green, float blue) {
        this.particle = particle;
        particles = rate;
        particleSize = size;
        particleColor = new Vector3f(red, green, blue);
    }

    void light(float sunRed, float sunGreen, float sunBlue, float skyRed, float skyGreen, float skyBlue, float groundRed, float groundGreen, float groundBlue,
               float fogRed, float fogGreen, float fogBlue, float start, float end) {
        sun.set(sunRed, sunGreen, sunBlue);
        sky.set(skyRed, skyGreen, skyBlue);
        ground.set(groundRed, groundGreen, groundBlue);
        fog.set(fogRed, fogGreen, fogBlue);
        fogStart = start;
        fogEnd = end;
    }
}
