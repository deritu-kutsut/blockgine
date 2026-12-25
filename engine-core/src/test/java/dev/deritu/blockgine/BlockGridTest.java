package dev.deritu.blockgine;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class BlockGridTest {
    private static final SceneSerializer SERIALIZER = new SceneSerializer();

    private static String save(BlockGrid grid) {
        Scene scene = new Scene();
        scene.create("grid").add(grid);
        return SERIALIZER.write(scene);
    }

    private static BlockGrid load(String text) {
        return SERIALIZER.read(text).all(BlockGrid.class).getFirst();
    }

    @Test
    void whatIsBuiltComesBack() {
        BlockGrid grid = new BlockGrid();
        Map<List<Integer>, String> expected = new HashMap<>();
        Random random = new Random(4);
        String[] names = new String[300];
        for (int i = 0; i < names.length; i++) names[i] = "minecraft:block_" + i + (i % 3 == 0 ? "[axis=x,lit=true]" : "");
        for (int i = 0; i < 5000; i++) {
            int x = random.nextInt(-40, 40), y = random.nextInt(-20, 20), z = random.nextInt(-40, 40);
            String name = random.nextInt(5) == 0 ? null : names[random.nextInt(names.length)];
            assertEquals(!java.util.Objects.equals(expected.get(List.of(x, y, z)), name), grid.set(x, y, z, name));
            expected.put(List.of(x, y, z), name);
        }
        String text = save(grid);
        BlockGrid back = load(text);
        expected.forEach((at, name) -> assertEquals(name, back.get(at.get(0), at.get(1), at.get(2))));
        assertEquals(grid.sections().stream().toList(), back.sections().stream().toList());
        assertEquals(text, save((BlockGrid) SERIALIZER.copy(back)));
    }

    @Test
    void aSectionSaysWhenItChanges() {
        BlockGrid grid = new BlockGrid();
        assertTrue(grid.set(-1, 0, 16, "minecraft:stone"));
        var section = new BlockGrid.Section(-1, 0, 1);
        assertEquals(List.of(section), List.copyOf(grid.sections()));
        int before = grid.version(section);
        assertFalse(grid.set(-1, 0, 16, "minecraft:stone"));
        assertEquals(before, grid.version(section));
        assertTrue(grid.set(-1, 0, 16, null));
        assertNotEquals(before, grid.version(section));
        assertTrue(grid.sections().isEmpty());
        assertNull(grid.get(-1, 0, 16));
        assertTrue(load(save(grid)).sections().isEmpty());
    }

    @Test
    void aFloorTakesLittleRoom() {
        BlockGrid grid = new BlockGrid();
        for (int x = 0; x < 128; x++) for (int z = 0; z < 128; z++) grid.set(x, 0, z, "minecraft:deepslate_bricks");
        assertTrue(save(new BlockGrid()).length() + 2500 > save(grid).length());
    }

    @Test
    void damagedOnesAreRefused() {
        for (String wrong : List.of("minecraft:stone", "Stone\n0 0 0 gCAB", "minecraft:stone\n0 0 0 gCAC", "minecraft:stone\n0 0 0 gCAB\n0 0 0 gCAB", "minecraft:stone\n0 0 0 AQE", "minecraft:stone\n0 0 0 //8",
                "minecraft:stone\n99 0 0 gCAB", "minecraft:stone\n0 0 gCAB", "minecraft:stone\n0 0 0 *", "minecraft:stone\nx 0 0 gCAB", "minecraft:stone\n0 0 0 gA")) {
            String text = save(new BlockGrid()).replace("\"blocks\": \"\"", "\"blocks\": \"" + wrong.replace("\n", "\\n") + "\"");
            if (wrong.equals("minecraft:stone")) assertTrue(load(text).sections().isEmpty());
            else assertThrows(IllegalArgumentException.class, () -> load(text), wrong);
        }
        BlockGrid whole = load(save(new BlockGrid()).replace("\"blocks\": \"\"", "\"blocks\": \"minecraft:stone\\n0 0 0 gCAB\""));
        assertEquals("minecraft:stone", whole.get(15, 15, 15));
        assertThrows(IllegalArgumentException.class, () -> whole.set(0, 0, 0, "a b"));
        assertThrows(IllegalArgumentException.class, () -> whole.set(600, 0, 0, "minecraft:stone"));
        assertNull(whole.get(Integer.MAX_VALUE, Integer.MIN_VALUE, 0));
    }
}
