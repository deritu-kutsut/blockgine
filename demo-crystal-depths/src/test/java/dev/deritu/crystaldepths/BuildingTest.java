package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.editor.EditorView;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.ui.UiPainter;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.HashSet;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Building with blocks in the editor, with the mouse and the keys of who does it. */
class BuildingTest {
    private static final float W = 1920, H = 1080;
    @TempDir
    Path folder;
    private DepthsApp app;
    private EditorView view;
    private final Set<String> texts = new HashSet<>();

    @BeforeEach
    void open() {
        app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder, "Ana", "en_us", () -> {});
        app.action("editor");
        view = app.editor();
        // Where the tests know what is under each place of the screen.
        view.camera().target.set(10, 0, 8);
        view.camera().pitch = 0.85f;
        frame();
        click("Build");
    }

    private void frame() {
        app.frame(0.05f, W, H);
        view.still();
        view.draw();
        texts.clear();
        app.drawInterface(new UiPainter() {
            public void rect(float x, float y, float w, float h, float radius, int color) {}

            public void ellipse(float x, float y, float w, float h, int color) {}

            public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
                texts.add(text);
            }

            public void lines(List<Line> lines, float x, float y, float w, float h) {}

            public void image(String image, float x, float y, float w, float h, int tint) {}

            public float textWidth(String text, float size, boolean bold) {
                return 0;
            }
        });
    }

    private void click(String label) {
        frame();
        Vector3f at = view.find(label);
        view.pointer(at.x, at.y);
        view.press(0, false);
        view.release(0);
        frame();
    }

    private void point(float x, float y, float z) {
        Vector3f on = view.camera().project(new Vector3f(x, y, z), W, H);
        view.pointer(on.x, on.y);
        frame();
    }

    private void click(int button, boolean shift, float x, float y, float z) {
        point(x, y, z);
        view.press(button, shift);
        view.release(button);
    }

    private void drag(boolean shift, float x0, float y0, float z0, float x1, float y1, float z1) {
        point(x0, y0, z0);
        view.press(0, shift);
        point((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2);
        point(x1, y1, z1);
        view.release(0);
    }

    private BlockGrid grid() {
        List<BlockGrid> all = view.editor().scene().all(BlockGrid.class);
        return all.isEmpty() ? null : all.getFirst();
    }

    private int count() {
        return grid() == null ? 0 : grid().freeze().blocks();
    }

    @Test
    void placesBreaksPicksAndUndoes() {
        assertNull(grid());
        click(0, false, 10.5f, 0, 8.5f);
        assertEquals("minecraft:stone", grid().get(10, 0, 8), "the first block makes the grid");
        // On top of it, and on its south side, which the camera sees.
        click(0, false, 10.5f, 1, 8.5f);
        assertEquals("minecraft:stone", grid().get(10, 1, 8));
        view.key("key.4", false, false);
        click(0, false, 10.5f, 0.5f, 9);
        assertEquals("minecraft:cobblestone", grid().get(10, 0, 9));
        // The middle button takes the one that is there.
        click(2, false, 10.5f, 2, 8.5f);
        click(0, false, 13.5f, 0, 8.5f);
        assertEquals("minecraft:stone", grid().get(13, 0, 8));
        click(1, false, 10.5f, 2, 8.5f);
        assertNull(grid().get(10, 1, 8));
        click(0, true, 13.5f, 1, 8.5f);
        assertNull(grid().get(13, 0, 8));
        // Turning the camera breaks nothing.
        point(10.5f, 1, 8.5f);
        view.press(1, false);
        view.pointer(900, 500);
        view.release(1);
        assertEquals(2, count());
        for (int i = 0; i < 6; i++) assertTrue(view.editor().undo());
        assertNull(grid());
        assertFalse(view.editor().unsaved());
        for (int i = 0; i < 6; i++) assertTrue(view.editor().redo());
        assertEquals(2, count());
    }

    @Test
    void aStrokeIsOneStep() {
        drag(false, 6.5f, 0, 8.5f, 13.5f, 0, 8.5f);
        assertEquals(8, count(), "without gaps");
        drag(true, 6.5f, 1, 8.5f, 9.5f, 1, 8.5f);
        assertEquals(4, count());
        assertTrue(view.editor().undo());
        assertEquals(8, count());
        assertTrue(view.editor().undo());
        assertEquals(0, count());
    }

    @Test
    void theToolsBuildAndChange() {
        click("Box");
        click("Height");
        for (int i = 0; i < 3; i++) view.key("key.backspace", false, false);
        view.typed("3");
        view.key("key.enter", false, false);
        drag(false, 6.5f, 0, 6.5f, 9.5f, 0, 9.5f);
        assertEquals(4 * 4 * 3, count());
        // The planks go over the top side.
        view.key("key.3", false, false);
        click("Paint");
        drag(false, 6.5f, 3, 9.5f, 9.5f, 3, 9.5f);
        assertEquals("minecraft:oak_planks", grid().get(8, 2, 9));
        click("Region");
        drag(false, 6.5f, 3, 6.5f, 9.5f, 3, 9.5f);
        assertTrue(shown("Region: 4 x 1 x 4"), () -> texts.toString());
        // Only in the region, and then everywhere.
        view.key("key.4", false, false);
        click("Replace");
        click(0, false, 7.5f, 3, 7.5f);
        assertEquals("minecraft:cobblestone", grid().get(7, 2, 7));
        assertEquals("minecraft:stone", grid().get(7, 1, 7));
        assertEquals("minecraft:oak_planks", grid().get(8, 2, 9));
        // A quarter: the row of planks of the south goes to the west.
        view.key("key.r", false, false);
        assertEquals("minecraft:oak_planks", grid().get(6, 2, 7));
        assertEquals("minecraft:cobblestone", grid().get(8, 2, 9));
        view.key("key.m", false, false);
        assertEquals("minecraft:oak_planks", grid().get(9, 2, 7));
        view.key("key.c", true, false);
        view.key("key.v", true, false);
        click(0, false, 14.5f, 0, 8.5f);
        assertEquals(48 + 16, count());
        view.key("key.escape", false, false);
        view.key("key.delete", false, false);
        assertEquals(48, count());
        assertTrue(view.editor().undo());
        assertEquals(64, count());
    }

    private boolean shown(String text) {
        frame();
        return texts.contains(text);
    }

    @Test
    void theInventoryIsSearched() {
        assertTrue(shown("Blocks"));
        click("Search");
        view.typed("cherry_pl");
        click("minecraft:cherry_planks");
        click(0, false, 10.5f, 0, 8.5f);
        assertEquals("minecraft:cherry_planks", grid().get(10, 0, 8));
        view.key("key.escape", false, false);
        assertTrue(shown("Add"), "the palette is back");
        // The blocks are chosen like anything else of the scene.
        click(0, false, 10.5f, 1, 8.5f);
        assertSame(grid().entity(), view.editor().selected());
    }

    private void until(BooleanSupplier done) throws InterruptedException {
        for (int i = 0; i < 1000 && !done.getAsBoolean(); i++) {
            frame();
            Thread.sleep(5);
        }
        assertTrue(done.getAsBoolean());
    }

    @Test
    void aBuildingOfMinecraftIsDropped() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.write(new byte[] {10, 0, 0});
        for (String side : List.of("Width", "Height", "Length")) {
            out.writeByte(2);
            out.writeUTF(side);
            out.writeShort(2);
        }
        out.writeByte(10);
        out.writeUTF("Palette");
        out.writeByte(3);
        out.writeUTF("minecraft:bricks");
        out.writeInt(0);
        out.writeByte(0);
        out.writeByte(7);
        out.writeUTF("BlockData");
        out.writeInt(8);
        out.write(new byte[8]);
        out.writeByte(0);
        Path house = folder.resolve("house.schem"), broken = folder.resolve("broken.nbt");
        Files.write(house, bytes.toByteArray());
        Files.write(broken, new byte[] {10, 0});
        view.key("key.escape", false, false);
        app.drop(List.of(broken));
        until(() -> texts.contains("Cannot open broken.nbt: Damaged file"));
        app.drop(List.of(house));
        until(() -> texts.contains("house.schem: 8 blocks. Click to place them"));
        click(0, false, 10.5f, 0, 8.5f);
        assertEquals(8, count());
        assertEquals("minecraft:bricks", grid().get(10, 1, 8));
        app.drop(List.of(folder.resolve("song.ogg")));
        assertTrue(shown("Close the editor to install a game"));
    }

    @Test
    void aLargeGridIsEditedAtOnce() {
        view.editor().change(() -> {
            BlockGrid grid = view.editor().scene().create("Blocks").add(new BlockGrid());
            for (int y = -10; y < 0; y++) for (int z = -50; z < 50; z++) for (int x = -50; x < 50; x++) grid.set(x, y, z, "minecraft:stone");
        });
        assertEquals(100_000, count());
        int strokes = 60;
        long[] took = new long[strokes];
        for (int i = 0; i < strokes; i++) {
            long before = System.nanoTime();
            click(0, false, 4.5f + i % 10, i / 10, 8.5f);
            took[i] = System.nanoTime() - before;
        }
        Arrays.sort(took);
        long placed = System.nanoTime();
        for (int i = 0; i < strokes; i++) assertTrue(view.editor().undo());
        System.out.printf("100,000 blocks: a click takes %.2f ms with its frame, the worst %.2f ms, and undoing it %.2f ms%n", took[strokes / 2] / 1e6, took[strokes - 1] / 1e6, (System.nanoTime() - placed) / 1e6 / strokes);
        assertEquals(100_000, count());
        // The one in the middle: other programs may stop a few, and a slow editor is slow in all.
        assertTrue(took[strokes / 2] / 1e6 < 100, "a click takes " + took[strokes / 2] / 1e6 + " ms");
    }
}
