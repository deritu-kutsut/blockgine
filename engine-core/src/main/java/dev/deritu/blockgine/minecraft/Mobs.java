package dev.deritu.blockgine.minecraft;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Which shapes and pictures of Minecraft make each mob. The game has this in its code, so it is written again here: names only, nothing of Minecraft. */
public final class Mobs {
    /** How it moves. */
    enum Body { HUMANOID, ZOMBIE, CASTER, VILLAGER, QUADRUPED, BIPED, SPIDER, CRAWLER, CUBE, FLYER, GOLEM, WARDEN, SWIMMER, FLOATER, SHULKER, DRAGON }

    /** One coat of a mob: a shape of {@link MinecraftModels#mob} with a picture of {@code textures/entity}. */
    record Layer(String shape, String texture, int color, boolean glow, boolean clear) {}

    /** {@code width} and {@code height} in metres are the box that Minecraft gives it. {@code holds} is null or the item it carries. */
    record Mob(String name, String kind, Body body, float width, float height, float scale, String holds, List<Layer> layers, List<String> hidden) {}

    /** The room a mob takes, in metres. */
    public record Size(float width, float height) {}

    private static final Map<String, Mob> ALL = new LinkedHashMap<>();

    static {
        // Of the ground, on two legs. The armed ones carry what they have in the wild.
        add("zombie", Body.ZOMBIE, 0.6f, 1.95f, "zombie:zombie/zombie");
        add("husk", Body.ZOMBIE, 0.6f, 1.95f, "husk:zombie/husk");
        add("drowned", Body.ZOMBIE, 0.6f, 1.95f, "drowned:zombie/drowned", "drowned#outer:zombie/drowned_outer_layer");
        add("frostbite", Body.ZOMBIE, 0.6f, 1.95f, "frostbite:zombie/frostbite", "frostbite#outer:zombie/frostbite_outer_layer");
        add("zombie_villager", Body.ZOMBIE, 0.6f, 1.95f, "zombie_villager:zombie_villager/zombie_villager", "zombie_villager:zombie_villager/type/plains");
        add("giant", Body.ZOMBIE, 3.6f, 12, "giant:zombie/zombie");
        add("skeleton", Body.HUMANOID, 0.6f, 1.99f, "skeleton:skeleton/skeleton");
        holds("bow");
        add("stray", Body.HUMANOID, 0.6f, 1.99f, "stray:skeleton/stray", "stray#outer:skeleton/stray_overlay");
        holds("bow");
        add("bogged", Body.HUMANOID, 0.6f, 1.99f, "bogged:skeleton/bogged", "bogged#outer:skeleton/bogged_overlay");
        holds("bow");
        add("parched", Body.HUMANOID, 0.6f, 1.99f, "parched:skeleton/parched");
        holds("bow");
        add("wither_skeleton", Body.HUMANOID, 0.7f, 2.4f, "wither_skeleton:skeleton/wither_skeleton");
        holds("stone_sword");
        add("piglin", Body.HUMANOID, 0.6f, 1.95f, "piglin:piglin/piglin");
        holds("golden_sword");
        add("piglin_brute", Body.HUMANOID, 0.6f, 1.95f, "piglin_brute:piglin/piglin_brute");
        holds("golden_axe");
        add("zombified_piglin", Body.HUMANOID, 0.6f, 1.95f, "zombified_piglin:piglin/zombified_piglin");
        holds("golden_sword");
        add("enderman", Body.HUMANOID, 0.6f, 2.9f, "enderman:enderman/enderman", "enderman:enderman/enderman_eyes:glow");
        add("creaking", Body.HUMANOID, 0.9f, 2.7f, "creaking:creaking/creaking", "creaking#eyes:creaking/creaking_eyes:glow");
        add("copper_golem", Body.HUMANOID, 0.49f, 0.98f, "copper_golem:copper_golem/copper_golem", "copper_golem:copper_golem/copper_golem_eyes:glow");
        for (String age : List.of("exposed", "weathered", "oxidized")) {
            variant("copper_golem_" + age, "copper_golem", "copper_golem:copper_golem/copper_golem_" + age, "copper_golem:copper_golem/copper_golem_eyes_" + age + ":glow");
        }
        add("player", Body.HUMANOID, 0.6f, 1.8f, "player:player/wide/steve");
        variant("player_slim", "player", "player_slim:player/slim/alex");
        // Their arms are drawn twice: crossed and free. One of the two is hidden.
        add("vindicator", Body.HUMANOID, 0.6f, 1.95f, "vindicator:illager/vindicator");
        hide("arms", "hat");
        holds("iron_axe");
        add("pillager", Body.HUMANOID, 0.6f, 1.95f, "pillager:illager/pillager");
        hide("arms", "hat");
        holds("crossbow");
        add("evoker", Body.CASTER, 0.6f, 1.95f, "evoker:illager/evoker");
        hide("arms", "hat");
        add("illusioner", Body.CASTER, 0.6f, 1.95f, "illusioner:illager/illusioner");
        hide("arms");
        add("witch", Body.VILLAGER, 0.6f, 1.95f, "witch:witch/witch");
        add("villager", Body.VILLAGER, 0.6f, 1.95f, "villager:villager/villager", "villager:villager/type/plains");
        for (String work : List.of("armorer", "butcher", "cartographer", "cleric", "farmer", "fisherman", "fletcher", "leatherworker", "librarian", "mason", "nitwit",
                "shepherd", "toolsmith", "weaponsmith")) {
            variant("villager_" + work, "villager", "villager:villager/villager", "villager:villager/type/plains", "villager:villager/profession/" + work);
        }
        add("wandering_trader", Body.VILLAGER, 0.6f, 1.95f, "wandering_trader:wandering_trader/wandering_trader");
        add("iron_golem", Body.GOLEM, 1.4f, 2.7f, "iron_golem:iron_golem/iron_golem");
        for (String crack : List.of("low", "medium", "high")) {
            variant("iron_golem_cracked_" + crack, "iron_golem", "iron_golem:iron_golem/iron_golem", "iron_golem:iron_golem/iron_golem_crackiness_" + crack);
        }
        add("warden", Body.WARDEN, 0.9f, 2.9f, "warden:warden/warden", "warden#bioluminescent:warden/warden_bioluminescent_layer:glow", "warden#heart:warden/warden_heart:glow");
        add("snow_golem", Body.FLOATER, 0.7f, 1.9f, "snow_golem:snow_golem/snow_golem");
        add("strider", Body.BIPED, 0.9f, 1.7f, "strider:strider/strider");
        variant("strider_cold", "strider", "strider:strider/strider_cold");
        add("chicken", Body.BIPED, 0.4f, 0.7f, "chicken:chicken/chicken_temperate");
        variant("chicken_warm", "chicken", "chicken:chicken/chicken_warm");
        variant("chicken_cold", "chicken", "cold_chicken:chicken/chicken_cold");
        add("parrot", Body.BIPED, 0.5f, 0.9f, "parrot:parrot/parrot_red_blue");
        for (String color : List.of("blue", "green", "yellow_blue", "grey")) variant("parrot_" + color, "parrot", "parrot:parrot/parrot_" + color);

        // On four legs.
        add("creeper", Body.QUADRUPED, 0.6f, 1.7f, "creeper:creeper/creeper");
        add("cow", Body.QUADRUPED, 0.9f, 1.4f, "cow:cow/cow_temperate");
        variant("cow_warm", "cow", "warm_cow:cow/cow_warm");
        variant("cow_cold", "cow", "cold_cow:cow/cow_cold");
        add("mooshroom", Body.QUADRUPED, 0.9f, 1.4f, "mooshroom:cow/mooshroom_red");
        variant("mooshroom_brown", "mooshroom", "mooshroom:cow/mooshroom_brown");
        add("pig", Body.QUADRUPED, 0.9f, 0.9f, "pig:pig/pig_temperate");
        variant("pig_warm", "pig", "pig:pig/pig_warm");
        variant("pig_cold", "pig", "cold_pig:pig/pig_cold");
        add("sheep", Body.QUADRUPED, 0.9f, 1.3f, "sheep:sheep/sheep", "sheep#wool:sheep/sheep_wool");
        variant("sheep_sheared", "sheep", "sheep:sheep/sheep");
        // The wool is white and Minecraft dyes it.
        for (String[] dye : new String[][] {{"orange", "F9801D"}, {"magenta", "C74EBD"}, {"light_blue", "3AB3DA"}, {"yellow", "FED83D"}, {"lime", "80C71F"}, {"pink", "F38BAA"}, {"gray", "474F52"},
                {"light_gray", "9D9D97"}, {"cyan", "169C9C"}, {"purple", "8932B8"}, {"blue", "3C44AA"}, {"brown", "835432"}, {"green", "5E7C16"}, {"red", "B02E26"}, {"black", "1D1D21"}}) {
            variant("sheep_" + dye[0], "sheep", "sheep:sheep/sheep", "sheep#wool:sheep/sheep_wool:#" + dye[1]);
        }
        add("goat", Body.QUADRUPED, 0.9f, 1.3f, "goat:goat/goat");
        add("horse", Body.QUADRUPED, 1.39f, 1.6f, "horse:horse/horse_brown");
        for (String color : List.of("black", "chestnut", "creamy", "darkbrown", "gray", "white")) variant("horse_" + color, "horse", "horse:horse/horse_" + color);
        add("skeleton_horse", Body.QUADRUPED, 1.39f, 1.6f, "skeleton_horse:horse/horse_skeleton");
        add("zombie_horse", Body.QUADRUPED, 1.39f, 1.6f, "zombie_horse:horse/horse_zombie");
        add("donkey", Body.QUADRUPED, 1.39f, 1.5f, "donkey:horse/donkey");
        hide("left_chest", "right_chest");
        add("mule", Body.QUADRUPED, 1.39f, 1.6f, "mule:horse/mule");
        hide("left_chest", "right_chest");
        add("llama", Body.QUADRUPED, 0.9f, 1.87f, "llama:llama/llama_creamy");
        hide("left_chest", "right_chest");
        for (String color : List.of("brown", "gray", "white")) variant("llama_" + color, "llama", "llama:llama/llama_" + color);
        add("trader_llama", Body.QUADRUPED, 0.9f, 1.87f, "trader_llama:llama/llama_creamy", "llama#decor:equipment/llama_body/trader_llama");
        hide("left_chest", "right_chest");
        add("camel", Body.QUADRUPED, 1.7f, 2.37f, "camel:camel/camel");
        add("camel_husk", Body.QUADRUPED, 1.7f, 2.37f, "camel:camel/camel_husk");
        add("wolf", Body.QUADRUPED, 0.6f, 0.85f, "wolf:wolf/wolf");
        variant("wolf_angry", "wolf", "wolf:wolf/wolf_angry");
        variant("wolf_tame", "wolf", "wolf:wolf/wolf_tame", "wolf:wolf/wolf_collar:#B02E26");
        for (String coat : List.of("ashen", "black", "chestnut", "rusty", "snowy", "spotted", "striped", "woods")) variant("wolf_" + coat, "wolf", "wolf:wolf/wolf_" + coat);
        add("cat", Body.QUADRUPED, 0.6f, 0.7f, "cat:cat/cat_tabby");
        for (String coat : List.of("all_black", "black", "british_shorthair", "calico", "jellie", "persian", "ragdoll", "red", "siamese", "white")) {
            variant("cat_" + coat, "cat", "cat:cat/cat_" + coat);
        }
        add("ocelot", Body.QUADRUPED, 0.6f, 0.7f, "ocelot:cat/ocelot");
        add("fox", Body.QUADRUPED, 0.6f, 0.7f, "fox:fox/fox");
        variant("fox_snow", "fox", "fox:fox/fox_snow");
        add("polar_bear", Body.QUADRUPED, 1.4f, 1.4f, "polar_bear:bear/polarbear");
        add("panda", Body.QUADRUPED, 1.3f, 1.25f, "panda:panda/panda");
        for (String mood : List.of("aggressive", "brown", "lazy", "playful", "weak", "worried")) variant("panda_" + mood, "panda", "panda:panda/panda_" + mood);
        add("armadillo", Body.QUADRUPED, 0.7f, 0.65f, "armadillo:armadillo/armadillo");
        hide("cube");
        add("rabbit", Body.QUADRUPED, 0.49f, 0.6f, "rabbit:rabbit/rabbit_brown");
        for (String coat : List.of("black", "caerbannog", "gold", "salt", "white", "white_splotched")) variant("rabbit_" + coat, "rabbit", "rabbit:rabbit/rabbit_" + coat);
        add("frog", Body.QUADRUPED, 0.5f, 0.5f, "frog:frog/frog_temperate");
        hide("tongue", "croaking_body");
        variant("frog_warm", "frog", "frog:frog/frog_warm");
        variant("frog_cold", "frog", "frog:frog/frog_cold");
        add("turtle", Body.QUADRUPED, 1.2f, 0.4f, "turtle:turtle/turtle");
        hide("egg_belly");
        add("sniffer", Body.QUADRUPED, 1.9f, 1.75f, "sniffer:sniffer/sniffer");
        add("hoglin", Body.QUADRUPED, 1.39f, 1.4f, "hoglin:hoglin/hoglin");
        add("zoglin", Body.QUADRUPED, 1.39f, 1.4f, "zoglin:hoglin/zoglin");
        add("ravager", Body.QUADRUPED, 1.95f, 2.2f, "ravager:illager/ravager");

        // On more legs, or on none.
        add("spider", Body.SPIDER, 1.4f, 0.9f, "spider:spider/spider", "spider:spider/spider_eyes:glow");
        add("cave_spider", Body.SPIDER, 0.7f, 0.5f, "cave_spider:spider/cave_spider", "cave_spider:spider/spider_eyes:glow");
        add("silverfish", Body.CRAWLER, 0.4f, 0.3f, "silverfish:silverfish/silverfish");
        add("endermite", Body.CRAWLER, 0.4f, 0.3f, "endermite:endermite/endermite");
        add("slime", Body.CUBE, 0.52f, 0.52f, "slime:slime/slime", "slime#outer:slime/slime:clear");
        scale(2);
        add("magma_cube", Body.CUBE, 0.52f, 0.52f, "magma_cube:slime/magmacube:glow");
        scale(2);
        add("sulfur_cube", Body.CUBE, 0.49f, 0.49f, "sulfur_cube#inner:sulfur_cube/sulfur_cube_inner", "sulfur_cube:sulfur_cube/sulfur_cube_outer:clear");
        add("shulker", Body.SHULKER, 1, 1, "shulker:shulker/shulker");
        // What it shoots. It is no mob, so it counts as another look of one.
        ALL.put("shulker_bullet", new Mob("shulker_bullet", "shulker", Body.FLOATER, 0.31f, 0.31f, 1, null, layers("shulker_bullet:shulker/spark:glow"), List.of()));
        // The same for what comes out of the floor when an evoker calls it.
        ALL.put("evoker_fangs", new Mob("evoker_fangs", "evoker", Body.FLOATER, 0.5f, 0.8f, 1, null, layers("evoker_fangs:illager/evoker_fangs"), List.of()));
        for (String color : List.of("black", "blue", "brown", "cyan", "gray", "green", "light_blue", "light_gray", "lime", "magenta", "orange", "pink", "purple", "red", "white", "yellow")) {
            variant("shulker_" + color, "shulker", "shulker:shulker/shulker_" + color);
        }

        // In the air.
        add("bat", Body.FLYER, 0.5f, 0.9f, "bat:bat/bat");
        add("bee", Body.FLYER, 0.55f, 0.5f, "bee:bee/bee");
        variant("bee_angry", "bee", "bee:bee/bee_angry");
        add("allay", Body.FLYER, 0.35f, 0.6f, "allay:allay/allay");
        add("vex", Body.FLYER, 0.4f, 0.8f, "vex:illager/vex");
        holds("iron_sword");
        add("phantom", Body.FLYER, 0.9f, 0.5f, "phantom:phantom/phantom", "phantom:phantom/phantom_eyes:glow");
        add("blaze", Body.FLOATER, 0.6f, 1.8f, "blaze:blaze/blaze:glow");
        add("breeze", Body.FLOATER, 0.6f, 1.77f, "breeze:breeze/breeze", "breeze#eyes:breeze/breeze_eyes:glow", "breeze#wind:breeze/breeze_wind");
        add("ghast", Body.FLOATER, 4, 4, "ghast:ghast/ghast");
        add("happy_ghast", Body.FLOATER, 4, 4, "happy_ghast:ghast/happy_ghast");
        // Its box is the one of the size at which Minecraft draws it, twice its shape.
        add("wither", Body.FLOATER, 0.45f, 1.75f, "wither:wither/wither");
        scale(2);
        add("ender_dragon", Body.DRAGON, 16, 8, "ender_dragon:enderdragon/dragon", "ender_dragon:enderdragon/dragon_eyes:glow");

        // In the water.
        add("cod", Body.SWIMMER, 0.5f, 0.3f, "cod:fish/cod");
        add("salmon", Body.SWIMMER, 0.7f, 0.4f, "salmon:fish/salmon");
        add("tropical_fish", Body.SWIMMER, 0.5f, 0.4f, "tropical_fish_small:fish/tropical_a:#F9801D", "tropical_fish_small#pattern:fish/tropical_a_pattern_1:#F9FFFE");
        variant("tropical_fish_large", "tropical_fish", "tropical_fish_large:fish/tropical_b:#3AB3DA", "tropical_fish_large#pattern:fish/tropical_b_pattern_1:#FED83D");
        add("pufferfish", Body.SWIMMER, 0.7f, 0.7f, "pufferfish_big:fish/pufferfish");
        variant("pufferfish_small", "pufferfish", "pufferfish_small:fish/pufferfish");
        add("tadpole", Body.SWIMMER, 0.4f, 0.3f, "tadpole:tadpole/tadpole");
        add("dolphin", Body.SWIMMER, 0.9f, 0.6f, "dolphin:dolphin/dolphin");
        add("squid", Body.SWIMMER, 0.8f, 0.8f, "squid:squid/squid");
        add("glow_squid", Body.SWIMMER, 0.8f, 0.8f, "glow_squid:squid/glow_squid:glow");
        add("guardian", Body.SWIMMER, 0.85f, 0.85f, "guardian:guardian/guardian");
        add("elder_guardian", Body.SWIMMER, 1.99f, 1.99f, "elder_guardian:guardian/guardian_elder");
        add("nautilus", Body.SWIMMER, 0.87f, 0.95f, "nautilus:nautilus/nautilus");
        add("zombie_nautilus", Body.SWIMMER, 0.87f, 0.95f, "zombie_nautilus:nautilus/zombie_nautilus");
        variant("zombie_nautilus_coral", "zombie_nautilus", "zombie_nautilus_coral:nautilus/zombie_nautilus_coral");
        add("axolotl", Body.QUADRUPED, 0.75f, 0.42f, "axolotl:axolotl/axolotl_lucy");
        for (String color : List.of("blue", "cyan", "gold", "wild")) variant("axolotl_" + color, "axolotl", "axolotl:axolotl/axolotl_" + color);
    }

    private Mobs() {}

    /** A layer is written {@code shape:picture}, and after it {@code :glow}, {@code :clear} for what is seen through or {@code :#RRGGBB}. */
    private static void add(String name, Body body, float width, float height, String... layers) {
        ALL.put(name, new Mob(name, name, body, width, height, 1, null, layers(layers), List.of()));
    }

    /** The same mob with other pictures. */
    private static void variant(String name, String kind, String... layers) {
        Mob of = ALL.get(kind);
        ALL.put(name, new Mob(name, kind, of.body, of.width, of.height, of.scale, of.holds, layers(layers), of.hidden));
    }

    private static List<Layer> layers(String... written) {
        List<Layer> layers = new ArrayList<>();
        for (String one : written) {
            String[] parts = one.split(":");
            String more = parts.length > 2 ? parts[2] : "";
            layers.add(new Layer(parts[0], parts[1], more.startsWith("#") ? Integer.parseInt(more.substring(1), 16) : 0xFFFFFF, more.equals("glow"), more.equals("clear")));
        }
        return layers;
    }

    private static Mob last() {
        return ALL.values().stream().reduce((a, b) -> b).orElseThrow();
    }

    private static void holds(String item) {
        Mob m = last();
        ALL.put(m.name, new Mob(m.name, m.kind, m.body, m.width, m.height, m.scale, "minecraft:" + item, m.layers, m.hidden));
    }

    private static void hide(String... parts) {
        Mob m = last();
        ALL.put(m.name, new Mob(m.name, m.kind, m.body, m.width, m.height, m.scale, m.holds, m.layers, List.of(parts)));
    }

    private static void scale(float scale) {
        Mob m = last();
        ALL.put(m.name, new Mob(m.name, m.kind, m.body, m.width * scale, m.height * scale, scale, m.holds, m.layers, m.hidden));
    }

    static Mob get(String name) {
        return ALL.get(name);
    }

    static Collection<Mob> all() {
        return Collections.unmodifiableCollection(ALL.values());
    }

    /** Every mob, and the coats that some have, such as {@code cow_cold}. */
    public static List<String> names() {
        return List.copyOf(ALL.keySet());
    }

    /** The mobs of Minecraft without their other coats: each is also the name of its entity. */
    public static List<String> kinds() {
        return ALL.values().stream().filter(mob -> mob.name.equals(mob.kind)).map(Mob::name).toList();
    }

    /** The entity whose mob this is: {@code cow} for {@code cow_cold}. Null when there is no such mob. */
    public static String kind(String name) {
        Mob mob = ALL.get(name);
        return mob == null ? null : mob.kind;
    }

    /** Null when there is no such mob. */
    public static Size size(String name) {
        Mob mob = ALL.get(name);
        return mob == null ? null : new Size(mob.width, mob.height);
    }
}
