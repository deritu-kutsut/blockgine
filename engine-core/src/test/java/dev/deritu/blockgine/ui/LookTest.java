package dev.deritu.blockgine.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The look of Minecraft in the designs, with and without its pictures. */
class LookTest {
    /** Writes what is drawn. */
    private static final class Notes implements UiPainter {
        final List<String> drawn = new ArrayList<>();
        final Set<String> pictures;

        Notes(String... pictures) {
            this.pictures = Set.of(pictures);
        }

        @Override
        public boolean has(String image) {
            return pictures.contains(image);
        }

        @Override
        public void rect(float x, float y, float width, float height, float radius, int color) {
            drawn.add("rect " + Math.round(width) + " " + Integer.toHexString(color));
        }

        @Override
        public void ellipse(float x, float y, float width, float height, int color) {}

        @Override
        public void text(String text, float x, float y, float width, float height, float size, int color, boolean bold, int align, int valign) {}

        @Override
        public void lines(List<Line> lines, float x, float y, float width, float height) {}

        @Override
        public void image(String image, float x, float y, float width, float height, int tint) {
            drawn.add(image + " " + Math.round(width));
        }
    }

    private static List<String> draw(Notes notes, String kind, String look, float value, boolean over) {
        String json = """
                {"width":1000,"height":1000,"background":[0,0,0,0],"elements":[{"id":1,"name":"a","kind":"%s","x":0,"y":0,"w":600,"h":60,"anchor_min":[0,1],"anchor_max":[0,1],"fill":[255,0,0,255],"fill2":[0,0,0,255],"value":%s,
                "targets":{"blockgine":{"look":"%s","action":"leave"}}}]}""".formatted(kind, value, look);
        UiView view = new UiView(LienzoImporter.convert(json).document(), new Bindings());
        view.layout(1000, 1000);
        view.draw(notes, over ? 10 : -1, over ? 10 : -1);
        return notes.drawn;
    }

    @Test
    void aDesignAsksForThePicturesOfMinecraft() {
        String button = "gui:widget/button";
        assertEquals(List.of(button + " 600"), draw(new Notes(button, button + "_highlighted"), "Button", button, 1, false));
        assertEquals(List.of(button + "_highlighted 600"), draw(new Notes(button, button + "_highlighted"), "Button", button, 1, true));
        assertEquals(List.of("rect 600 ffff0000"), draw(new Notes(), "Button", button, 1, false), "without Minecraft its fill is seen");
        assertEquals(List.of("item:potion 600"), draw(new Notes(), "Panel", "item:potion", 1, false));
        assertEquals(List.of("gui:hud/experience_bar_background 600", "gui:hud/experience_bar_progress 150"),
                draw(new Notes("gui:hud/experience_bar_background", "gui:hud/experience_bar_progress"), "Slider", "gui:hud/experience_bar", 0.25f, false));
        assertEquals(List.of("rect 600 ff000000", "rect 150 ffff0000"), draw(new Notes(), "Slider", "gui:hud/experience_bar", 0.25f, false));
    }

    @Test
    void anyLifeAtAllIsHalfAHeart() {
        for (var each : Map.of(0f, "0 0", 0.001f, "0 1", 0.5f, "5 0", 0.55f, "5 1", 1f, "10 0").entrySet()) {
            List<String> drawn = draw(new Notes("gui:hud/heart/container", "gui:hud/heart/full", "gui:hud/heart/half"), "Slider", "gui:hud/heart", each.getKey(), false);
            assertEquals(10, drawn.stream().filter(name -> name.startsWith("gui:hud/heart/container")).count());
            assertEquals(each.getValue(), drawn.stream().filter(name -> name.startsWith("gui:hud/heart/full")).count() + " " + drawn.stream().filter(name -> name.startsWith("gui:hud/heart/half")).count());
        }
    }

    @Test
    void aNameNeverLeavesTheFolderOfThePictures() {
        for (String bad : List.of("gui:", "gui:../a", "gui:a//b", "gui:/a", "gui:a.png", "widget/button", "gui:A", "item:", "item:a/b", "http://a")) {
            assertFalse(GuiSprites.valid(bad), bad);
            var read = LienzoImporter.convert("{\"width\":10,\"height\":10,\"elements\":[{\"id\":1,\"name\":\"a\",\"kind\":\"Panel\",\"x\":0,\"y\":0,\"w\":1,\"h\":1,\"targets\":{\"blockgine\":{\"look\":\"" + bad + "\"}}}]}");
            assertEquals("", read.document().elements.getFirst().look);
            assertEquals(List.of("a: there is no look " + bad), read.warnings());
        }
        assertTrue(GuiSprites.valid("gui:hud/heart/full"));
    }

    @Test
    void picturesGrowByWholePixels() {
        byte[] png = ByteBuffer.allocate(24).putInt(16, 200).putInt(20, 20).array();
        Map<String, byte[]> files = Map.of("textures/gui/sprites/a.png", png, "textures/gui/sprites/b.png", png, "textures/gui/c.png", png,
                "textures/gui/sprites/b.png.mcmeta", "{\"gui\":{\"scaling\":{\"type\":\"nine_slice\",\"width\":100,\"height\":20,\"border\":3}}}".getBytes(StandardCharsets.UTF_8));
        GuiSprites sprites = new GuiSprites(files::get);
        GuiSprites.Shape icon = sprites.shape("gui:a"), sliced = sprites.shape("gui:b");
        assertEquals(new GuiSprites.Shape(GuiSprites.Kind.FIXED, true, 200, 20, 0, 0, 0, 0), icon);
        assertEquals(new GuiSprites.Shape(GuiSprites.Kind.SLICED, true, 100, 20, 3, 3, 3, 3), sliced);
        assertEquals(new GuiSprites.Shape(GuiSprites.Kind.TILED, false, 200, 20, 0, 0, 0, 0), sprites.shape("gui:c"));
        assertNull(sprites.shape("gui:d"));
        assertEquals(new GuiSprites.Fit(50, 5, 400, 40, 2), GuiSprites.fit(icon, 0, 0, 500, 50, 3), "in the middle");
        assertEquals(new GuiSprites.Fit(0, 0, 600, 60, 3), GuiSprites.fit(sliced, 0, 0, 601, 62, 3));
        assertEquals(1, GuiSprites.fit(sliced, 0, 0, 30, 15, 3).scale(), "a small box has thinner edges");
        assertEquals(List.of(2, 3, 4, 6, 1), List.of(GuiSprites.unit(1280, 720), GuiSprites.unit(1920, 1080), GuiSprites.unit(2560, 1440), GuiSprites.unit(3840, 2160), GuiSprites.unit(300, 200)));
        // The nine pieces of the window cover it once.
        assertEquals(60 * 50, GuiSprites.window(60, 50).stream().mapToInt(piece -> piece.width() * piece.height()).sum());
    }
}
