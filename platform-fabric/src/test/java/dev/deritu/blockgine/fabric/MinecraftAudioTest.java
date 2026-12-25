package dev.deritu.blockgine.fabric;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.minecraft.Mobs;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class MinecraftAudioTest {
    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static boolean exists(String id) {
        return BuiltInRegistries.SOUND_EVENT.containsKey(Identifier.withDefaultNamespace(id));
    }

    @Test
    void everySoundIsInMinecraft() {
        List<String> missing = new ArrayList<>();
        MinecraftAudio.SOUNDS.forEach((name, sound) -> {
            if (!exists(sound.id())) missing.add(name + " = " + sound.id());
        });
        assertEquals(List.of(), missing);
        for (String mob : List.of("zombie", "wither_skeleton", "evoker", "iron_golem")) {
            for (String what : List.of("hurt", "death", "attack")) assertTrue(MinecraftAudio.SOUNDS.containsKey(mob + "." + what) || exists("entity." + mob + "." + what), mob + " " + what);
        }
        // A few of Minecraft are silent, such as the giant.
        long heard = Mobs.kinds().stream().filter(mob -> exists("entity." + mob + ".hurt")).count();
        assertTrue(heard > 75, heard + " mobs are heard");
    }
}
