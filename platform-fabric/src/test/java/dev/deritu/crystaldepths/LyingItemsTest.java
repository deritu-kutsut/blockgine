package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.minecraft.MinecraftFiles;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** With the resources of Minecraft, which the tests of the game do not have. */
class LyingItemsTest {
    @Test
    void everyItemIsSeenOnTheFloor() throws InterruptedException {
        MinecraftFiles files = path -> {
            try (InputStream in = LyingItemsTest.class.getResourceAsStream("/assets/minecraft/" + path)) {
                return in == null ? null : in.readAllBytes();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        };
        Things things = new Things(new Things.Source() {
            @Override
            public MinecraftFiles files() {
                return files;
            }

            @Override
            public Things.Skin skin() {
                return null;
            }

            @Override
            public int version() {
                return 0;
            }
        });
        List<String> wrong = new ArrayList<>();
        for (Goods goods : Goods.all()) {
            Things.Item item = things.item(goods.number);
            while (item == null) {
                Thread.sleep(0, 200_000);
                item = things.item(goods.number);
            }
            BakedMesh mesh = Things.lying(item);
            float side = Math.max(mesh.max.x - mesh.min.x, Math.max(mesh.max.y - mesh.min.y, mesh.max.z - mesh.min.z));
            // The smallest are the buttons.
            if (!(side > 0.15f && side < 1.2f && Math.abs(mesh.min.y) < 0.05f && Math.abs(mesh.min.x + mesh.max.x) < 0.1f)) wrong.add(goods.id + " " + mesh.min + mesh.max);
        }
        things.close();
        assertEquals(List.of(), wrong);
    }
}
