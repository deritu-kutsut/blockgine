package dev.deritu.blockgine.fabric;

import dev.deritu.crystaldepths.DepthsAssets;
import dev.deritu.crystaldepths.DepthsView;
import dev.deritu.crystaldepths.Goods;
import dev.deritu.crystaldepths.Look;
import dev.deritu.crystaldepths.Things;
import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.render.RenderView;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Vector3f;

/** Players and items in the first room of the dungeon, close to the camera, for the pictures of the {@link SelfTest}. */
final class Showcase {
    /** What each player holds, wears from head to feet and has in the other hand, and what it does. */
    private static final String[][] HEROES = {
            {"diamond_sword", "diamond_helmet", "diamond_chestplate", "diamond_leggings", "diamond_boots", "shield", "idle"},
            {"iron_axe", "carved_pumpkin", "leather_chestplate", "leather_leggings", "leather_boots", "torch", "run"},
            {"", "", "", "", "", "", "idle"},
            {"bow", "chainmail_helmet", "chainmail_chestplate", "chainmail_leggings", "chainmail_boots", "", "shoot"},
            {"netherite_sword", "netherite_helmet", "elytra", "netherite_leggings", "netherite_boots", "totem_of_undying", "attack"},
            {"trident", "turtle_helmet", "golden_chestplate", "golden_leggings", "golden_boots", "apple", "throw"},
            {"grass_block", "creeper_head", "", "iron_leggings", "iron_boots", "shield", "block"}};
    private static final List<String> ITEMS = List.of("apple", "diamond", "golden_apple", "enchanted_golden_apple", "potion", "iron_pickaxe", "bow", "shield", "grass_block", "oak_stairs", "chest",
            "glass", "poppy", "oak_sapling", "torch", "lantern", "red_bed", "skeleton_skull", "dragon_egg", "nether_star", "trident", "white_banner", "anvil", "bread");
    private static final List<String> THROWN = List.of("arrow", "trident", "snowball", "tnt", "ender_pearl", "oak_planks");
    /** Three for the floor and two for the air, by the code of a {@link dev.deritu.crystaldepths.Ware}. */
    private static final List<String> ENCHANTED = List.of(number("diamond_sword") + ".17", number("trident") + ".17", number("iron_chestplate") + ".28", number("trident") + ".17", number("iron_axe") + ".17");
    /** What happens in each place, with its amount. */
    private static final Object[][] EVENTS = {{"hit", 20}, {"hit", 60}, {"hurt", 5}, {"death", 0}, {"taken", 9}, {"teleport", 0}, {"upgrade", 0}, {"upgrade", 1}, {"upgrade", 2}, {"summon", 0},
            {"totem", 0}, {"chest", 0}, {"smash", 0}, {"spin", 3}, {"burst", 2}, {"potion", 1}, {"coin", 1}, {"found", 1}};
    private final DepthsView view;
    /** In the middle of the first room of the dungeon. */
    private final Vector3f start = new Vector3f(7, 0, 6);
    private final Map<Integer, EntityState> states = new HashMap<>();
    private float time, effects;

    Showcase(AssetDatabase assets, Things things) {
        view = new DepthsView(assets, DepthsAssets.level(assets), AudioOutput.SILENT, things);
    }

    private static int number(String id) {
        Goods goods = Goods.of(id);
        return goods == null ? 0 : goods.number;
    }

    private void put(int id, String type, float x, float y, float z, float yaw, String animation) {
        // What does not loop begins again every second.
        states.put(id, new EntityState(id, type, start.x + x, y, start.z + z, yaw, 0, animation, animation.equals("idle") || animation.equals("run") ? 0 : (int) time, 1));
    }

    /** {@code page} is 0 for the players, 1 for the items on the floor, 2 for those in the air, 3 for the effects and 4 for the players with all of it enchanted. */
    RenderView frame(int page, float seconds) {
        // Just before the picture, which comes 2.1 seconds after the page.
        boolean now = page == 3 && effects < 1.95f && effects + seconds >= 1.95f;
        if (page == 3) effects += seconds;
        time += seconds;
        states.clear();
        view.camera.distance = page == 0 || page == 4 ? 11 : page == 3 ? 16 : 9;
        for (int i = 0; (page == 0 || page == 4) && i < HEROES.length; i++) {
            String[] h = HEROES[i];
            put(1 + i, new Look(number(h[0]), number(h[1]), number(h[2]), number(h[3]), number(h[4]), number(h[5]), page == 4 ? 63 : 0, 0).type(), (i - 3) * 1.45f, 0, 0, 0.4f, h[6]);
        }
        for (int i = 0; page == 4 && i < ENCHANTED.size(); i++) put(300 + i, (i < 3 ? Look.DROP : Look.THROWN) + ENCHANTED.get(i), (i - 2) * 1.5f, i < 3 ? 0 : 1, 2.2f, 0.6f, "idle");
        for (int i = 0; page == 1 && i < ITEMS.size(); i++) put(100 + i, Look.DROP + number(ITEMS.get(i)), (i % 8 - 3.5f) * 1.2f, 0, (i / 8 - 1) * 1.5f, 0, "idle");
        for (int i = 0; page == 2 && i < THROWN.size(); i++) put(200 + i, Look.THROWN + number(THROWN.get(i)), (i - 2.5f) * 1.3f, 1, 0.5f, 0.6f, "idle");
        for (int i = 0; now && i < EVENTS.length; i++) {
            view.event(new GameEvent((String) EVENTS[i][0], 0, start.x + (i % 6 - 2.5f) * 2.4f, 0, start.z + (i / 6 - 1) * 2.8f, (Integer) EVENTS[i][1]));
        }
        // Nobody is seen here: it is only where the camera looks.
        int player = page == 0 || page == 4 ? 4 : 99;
        if (player == 99) put(player, "nobody", -1, -5, 0, 0, "idle");
        view.update(states, player, seconds);
        return view;
    }
}
