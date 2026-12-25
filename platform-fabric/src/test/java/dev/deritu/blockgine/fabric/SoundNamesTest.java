package dev.deritu.blockgine.fabric;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.crystaldepths.Foley;
import dev.deritu.crystaldepths.Goods;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.sounds.SoundSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Every sound that the game asks for is in this Minecraft. */
class SoundNamesTest {
    private static ThingSounds things;

    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        things = new ThingSounds();
        things.ready();
    }

    private static boolean exists(Identifier id) {
        return BuiltInRegistries.SOUND_EVENT.containsKey(id);
    }

    @Test
    void everyNameOfTheGameIsThere() {
        // Those with a point are of the mobs.
        assertEquals(new HashSet<>(Foley.NAMES), MinecraftAudio.SOUNDS.keySet().stream().filter(name -> !name.contains(".")).collect(Collectors.toSet()));
        List<String> missing = new ArrayList<>();
        MinecraftAudio.SOUNDS.forEach((name, sound) -> {
            if (!exists(Identifier.withDefaultNamespace(sound.id()))) missing.add(name + " = " + sound.id());
        });
        assertEquals(List.of(), missing);
        for (String music : List.of("menu", "creative", "game", "dragon", "overworld.dripstone_caves")) assertTrue(EngineScreen.music("minecraft:music." + music).replaceCurrentMusic());
        // The ones that the editor places.
        for (String name : List.of("block.campfire.crackle", "block.bell.use")) assertTrue(exists(Identifier.withDefaultNamespace(name)));
    }

    @Test
    void thingsSoundLikeTheyDoInMinecraft() {
        Map<String, String> expected = new TreeMap<>(Map.ofEntries(Map.entry("step/deepslate_bricks", "block.deepslate_bricks.step"), Map.entry("step/cobblestone", "block.stone.step"), Map.entry("step/red_carpet", "block.wool.step"),
                Map.entry("land/oak_planks", "block.wood.fall"), Map.entry("break/glass", "block.glass.break"), Map.entry("break/barrel", "block.wood.break"), Map.entry("hit/amethyst_block", "block.amethyst_block.hit"),
                Map.entry("throw/white_wool", "block.wool.place"), Map.entry("throw/ender_pearl", "entity.ender_pearl.throw"), Map.entry("throw/trident", "item.trident.throw"), Map.entry("throw/bone", "entity.snowball.throw"),
                Map.entry("throw/wind_charge", "entity.wind_charge.throw"), Map.entry("throw/splash_potion", "entity.splash_potion.throw"), Map.entry("open/dark_oak_door", "block.wooden_door.open"), Map.entry("open/iron_door", "block.iron_door.open"),
                Map.entry("open/chest", "block.chest.open"), Map.entry("open/barrel", "block.barrel.open"), Map.entry("press/light_weighted_pressure_plate", "block.metal_pressure_plate.click_on"), Map.entry("press/stone_button", "block.stone_button.click_on"),
                Map.entry("press/oak_pressure_plate", "block.wooden_pressure_plate.click_on"), Map.entry("equip/iron_helmet", "item.armor.equip_iron"), Map.entry("equip/diamond_chestplate", "item.armor.equip_diamond")));
        expected.putAll(Map.of("equip/leather_boots", "item.armor.equip_leather", "eat/bread", "entity.generic.eat", "eat/honey_bottle", "item.honey_bottle.drink"));
        Map<String, String> found = new TreeMap<>();
        for (String name : expected.keySet()) found.put(name, things.of(name).id().getPath());
        assertEquals(expected, found);
        assertNull(things.of("minecraft:block.bell.use"));
        assertNull(things.of("coin"));
        assertEquals("block.stone.step", things.of("step/no such block").id().getPath());
    }

    @Test
    void everyItemHasASoundForWhatIsDoneWithIt() {
        Set<String> places = new HashSet<>();
        for (Goods goods : Goods.all()) {
            for (String verb : List.of("throw", "break", "hit", "step", "land", "equip", "eat")) {
                ThingSounds.Sound sound = things.of(verb + "/" + goods.name());
                // Only a few blocks are silent, and what Minecraft has always exists.
                if (sound == null) continue;
                assertTrue(exists(sound.id()), goods.id + " " + verb + ": " + sound.id());
                assertTrue(sound.volume() > 0 && sound.volume() <= 2 && sound.pitch() > 0, goods.id + " " + verb);
                if (verb.equals("break")) places.add(sound.id().getPath());
            }
        }
        assertTrue(places.size() > 60, "blocks break in " + places.size() + " ways");
    }

    @Test
    void eachOneObeysItsSlider() {
        Map<String, SoundSource> sources = Map.of("ui.button.click", SoundSource.UI, "block.chest.open", SoundSource.BLOCKS, "ambient.cave", SoundSource.AMBIENT, "music_disc.cat", SoundSource.RECORDS,
                "music.menu", SoundSource.MUSIC, "entity.player.hurt", SoundSource.PLAYERS, "entity.zombie.hurt", SoundSource.HOSTILE, "entity.generic.eat", SoundSource.PLAYERS, "item.totem.use", SoundSource.PLAYERS, "entity.villager.trade", SoundSource.PLAYERS);
        sources.forEach((name, source) -> assertEquals(source, MinecraftAudio.source(Identifier.withDefaultNamespace(name)), name));
    }
}
