package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.editor.EditorHost;
import dev.deritu.blockgine.minecraft.Mobs;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.Scene;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The mobs of Minecraft in the editor. */
class MobFoesTest {
    @TempDir
    Path folder;

    @Test
    void everyMobIsReadyToPlace() {
        DepthsEditor editor = new DepthsEditor(folder, null, new Language(), open -> {}, level -> {}, () -> {});
        List<EditorHost.Item> palette = editor.palette(), mobs = palette.stream().filter(item -> item.group().equals("Mobs")).toList();
        assertEquals(Mobs.kinds().size(), mobs.size());
        assertEquals(Mobs.names().size() - Mobs.kinds().size(), palette.stream().filter(item -> item.group().equals("Other looks of the mobs")).count());
        List<String> peaceful = new ArrayList<>();
        for (EditorHost.Item item : mobs) {
            Scene scene = Level.blank(2);
            Entity mob = scene.create(item.name());
            mob.transform.position.set(8, 0, 6);
            item.fill().accept(mob);
            assertEquals(List.of(), editor.problems(scene), item.name());
            Foe foe = mob.get(Foe.class);
            if (foe == null) {
                peaceful.add(item.name());
                assertEquals("idle", mob.get(ModelRenderer.class).animation);
                continue;
            }
            // What the match does with it is what its author sees.
            Foe checked = foe.checked();
            assertEquals(List.of(foe.health, foe.damage, foe.speed, foe.range, foe.width, foe.height), List.of(checked.health, checked.damage, checked.speed, checked.range, checked.width, checked.height));
            assertTrue(foe.windup >= 0.25f, "there is time to dodge " + item.name());
            assertTrue(foe.width <= 4 && foe.height <= 8, "it fits in a room: " + item.name());
        }
        assertTrue(peaceful.containsAll(List.of("cow", "pig", "sheep", "chicken", "villager", "player")), "" + peaceful);
        assertTrue(peaceful.stream().noneMatch(List.of("zombie", "skeleton", "creeper", "spider", "ravager", "warden", "iron golem", "wither")::contains), "" + peaceful);
        assertTrue(MobFoes.fights("wolf_angry"));
    }

    @Test
    void theirNamesAreThoseOfMinecraft() {
        ItemTexts texts = new ItemTexts(new Language());
        assertEquals("Wither skeleton", texts.mob("wither_skeleton"));
        texts.names = id -> id.equals("entity.minecraft.cow") ? "Vaca" : "";
        assertEquals("Vaca", texts.mob("cow"));
        assertEquals("Vaca (cold)", texts.mob("cow_cold"));
        assertEquals("Zombie", texts.mob("zombie"));
    }
}
