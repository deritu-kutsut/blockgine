package dev.deritu.blockgine.ui;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class UiDesignTest {
    private static final String OTHERS = "\"options\": [\"A\", \"B\"], \"layout\": {\"kind\": \"grid\", \"gap\": 4.5}, \"shadow\": null, \"targets\": {\"minecraft\": {\"slot\": 3}}";

    private static String element(int id, Integer parent, String kind, double x, double y, double w, double h, String more) {
        return "{\"id\": " + id + ", \"name\": \"E" + id + "\", \"kind\": \"" + kind + "\", \"x\": " + x + ", \"y\": " + y + ", \"w\": " + w + ", \"h\": " + h + ", \"rot\": 0.0, \"parent\": " + parent + ", " + more + "}";
    }

    /** As Lienzo UI writes: two spaces, a point in every size and no line at the end. */
    private static String file(String... elements) {
        JsonObject root = JsonParser.parseString("{\"title\": \"Tienda <1> ñ\", \"width\": 1200, \"height\": 600, \"canvas_match\": 0.5, \"background\": [0, 0, 0, 0], \"next_id\": 40, \"pixel_art\": true, \"unity\": {\"canvas\": {\"order\": 7}}, \"elements\": [" + String.join(",", elements) + "]}").getAsJsonObject();
        return new com.google.gson.GsonBuilder().serializeNulls().disableHtmlEscaping().setPrettyPrinting().create().toJson(root);
    }

    private static final String SHOP = file(element(1, null, "Empty", 100, 100, 400, 200, "\"anchor_min\": [0.0, 1.0], \"anchor_max\": [0.0, 1.0], " + OTHERS),
            element(2, 1, "Text", 110, 110, 100, 30, "\"anchor_min\": [0.0, 1.0], \"anchor_max\": [0.0, 1.0], \"text\": \"12\", \"targets\": {\"minecraft\": {}, \"blockgine\": {\"text\": \"{player.coins}\"}}"),
            element(3, null, "Button", 900, 500, 200, 60, "\"anchor_min\": [1.0, 0.0], \"anchor_max\": [1.0, 0.0], \"text\": \"Buy\""), element(4, 1, "ScrollView", 300, 200, 200, 100, "\"anchor_min\": [0.5, 0.0], \"anchor_max\": [1.0, 1.0]"));

    private static UiDesign changed(Consumer<UiDesign> how) {
        UiDesign design = UiDesign.read(SHOP);
        how.accept(design);
        // Whatever was done, the engine still reads it.
        UiDesign again = UiDesign.read(design.write());
        assertEquals(design.write(), again.write());
        return again;
    }

    private static void same(double[] box, double... expected) {
        assertArrayEquals(expected, box, 1e-3);
    }

    @Test
    void aFileThatDoesNotChangeIsTheSameToTheLetter() {
        assertEquals(SHOP, UiDesign.read(SHOP).write());
        String one = "{\"width\":800,\"height\":600,\"elements\":[]}", lines = SHOP.replace("\n", "\r\n") + "\r\n";
        assertEquals(one, UiDesign.read(one).write());
        assertEquals(lines, UiDesign.read(lines).write());
    }

    @Test
    void whatThisEngineDoesNotKnowStaysAfterAChange() {
        String now = changed(design -> {
            design.move(List.of(1), 30, 0);
            design.own(1, "visible", "boss.visible");
            design.set(3, "text", "Sell");
        }).write();
        JsonObject before = JsonParser.parseString(SHOP).getAsJsonObject(), after = JsonParser.parseString(now).getAsJsonObject();
        for (var each : before.entrySet()) if (!each.getKey().equals("elements")) assertEquals(each.getValue(), after.get(each.getKey()), each.getKey());
        JsonObject first = after.getAsJsonArray("elements").get(0).getAsJsonObject(), was = before.getAsJsonArray("elements").get(0).getAsJsonObject();
        for (var each : was.entrySet()) {
            JsonElement value = first.get(each.getKey());
            switch (each.getKey()) {
                case "x" -> assertEquals("130.0", value.toString(), "written as the others are");
                case "targets" -> {
                    assertEquals("{\"slot\":3}", value.getAsJsonObject().get("minecraft").toString());
                    assertEquals("boss.visible", value.getAsJsonObject().getAsJsonObject("blockgine").get("visible").getAsString());
                }
                default -> assertEquals(each.getValue(), value, each.getKey());
            }
        }
        assertEquals(before.getAsJsonArray("elements").get(3).getAsJsonObject().get("kind"), after.getAsJsonArray("elements").get(3).getAsJsonObject().get("kind"));
    }

    @Test
    void whatIsInsideGoesAlongByItsAnchors() {
        UiDesign moved = changed(design -> design.move(List.of(1, 2), 50, -20));
        same(moved.box(1), 150, 80, 400, 200);
        same(moved.box(2), 160, 90, 100, 30);
        same(moved.box(3), 900, 500, 200, 60);
        UiDesign larger = changed(design -> design.put(1, new double[] {100, 100, 600, 300}));
        same(larger.box(2), 110, 110, 100, 30);
        // It begins 0 from the middle and ends where its parent does.
        same(larger.box(4), 400, 200, 300, 200);
        for (int id : larger.ids()) same(larger.offsets(id), UiDesign.read(SHOP).offsets(id)[0], UiDesign.read(SHOP).offsets(id)[1], larger.offsets(id)[2], larger.offsets(id)[3]);
    }

    /** The place that it says is the one where the engine draws. */
    @Test
    void itIsSeenWhereTheEngineDrawsIt() {
        UiDesign design = UiDesign.read(SHOP);
        UiView view = new UiView(design.convert().document(), new Bindings());
        for (int[] size : new int[][] {{1280, 720}, {640, 480}, {3440, 1440}}) {
            view.layout(size[0], size[1]);
            for (int id : design.ids()) {
                double[] seen = design.seen(id, size[0] / view.scale(), size[1] / view.scale());
                UiView.Rect box = view.box(id);
                assertArrayEquals(new double[] {box.x(), box.y(), box.width(), box.height()}, java.util.Arrays.stream(seen).map(v -> v * view.scale()).toArray(), 0.01, id + " in " + size[0]);
            }
        }
    }

    @Test
    void holdingToAnotherPlaceDoesNotMoveIt() {
        for (double[] window : new double[][] {{1200, 600}, {900, 700}}) for (double[] to : new double[][] {{0, 0, 0, 0}, {1, 1, 1, 1}, {0.5, 0, 0.5, 0}, {0, 0, 1, 1}}) {
            UiDesign before = UiDesign.read(SHOP);
            UiDesign held = changed(design -> design.hold(1, 0, to, window[0], window[1]));
            same(held.anchors(1), to);
            for (int id : List.of(1, 2, 4)) same(held.seen(id, window[0], window[1]), before.seen(id, window[0], window[1]));
            UiDesign inside = changed(design -> design.hold(3, 1, to, window[0], window[1]));
            assertEquals(1, inside.parent(3));
            same(inside.seen(3, window[0], window[1]), before.seen(3, window[0], window[1]));
        }
        UiDesign itself = changed(design -> design.hold(1, 4, new double[4], 1200, 600));
        assertEquals(0, itself.parent(1), "nothing goes inside of itself");
        UiDesign out = changed(design -> design.hold(2, 0, design.anchors(2), 1200, 600));
        assertEquals(0, out.parent(2));
        same(out.seen(2, 1200, 600), 110, 110, 100, 30);
    }

    @Test
    void theOrderChangesWithAllThatIsInside() {
        assertEquals(List.of(3, 1, 2, 4), changed(design -> assertTrue(design.step(1, 1))).ids());
        assertEquals(List.of(3, 1, 2, 4), changed(design -> assertTrue(design.step(3, -1))).ids());
        assertEquals(List.of(1, 3, 4, 2), changed(design -> assertTrue(design.step(2, 1))).ids());
        assertEquals(List.of(1, 2, 3, 4), changed(design -> assertFalse(design.step(3, 1) || design.step(1, -1))).ids());
        // An element that goes into one that was after it goes after that one too.
        assertEquals(List.of(3, 1, 2, 4), changed(design -> design.hold(1, 3, design.anchors(1), 1200, 600)).ids());
    }

    @Test
    void copiesAndNewOnesHaveNumbersOfTheirOwn() {
        UiDesign two = changed(design -> assertEquals(List.of(40), design.duplicate(List.of(1, 2), 10, 10)));
        assertEquals(List.of(1, 2, 3, 4, 40, 41, 42), two.ids());
        assertEquals("E1 2", two.name(40), "the first name that is free");
        assertEquals(List.of(40, 40), List.of(two.parent(41), two.parent(42)));
        same(two.box(41), 120, 120, 100, 30);
        assertTrue(two.write().contains("\"next_id\": 43"), "Lienzo UI goes on counting from there");
        UiDesign more = changed(design -> assertEquals(40, design.add("Text", "Coins", new double[] {1, 2, 3, 4})));
        same(more.box(40), 1, 2, 3, 4);
        assertEquals("Coins 2", more.free("Coins"));
        assertEquals(List.of(3), changed(design -> design.delete(List.of(2, 1))).ids());
    }

    @Test
    void theTextOfLienzoStaysAsAnExample() {
        UiDesign design = changed(d -> {
            d.say(2, "{player.coins} coins");
            d.say(3, "Buy {game.title}");
        });
        assertEquals(List.of("12", "{player.coins} coins"), List.of(design.text(2, "text"), design.said(2)));
        assertEquals(List.of("Buy {game.title}", "Buy {game.title}"), List.of(design.text(3, "text"), design.own(3, "text")));
        UiDesign plain = changed(d -> d.say(3, "Sell"));
        assertEquals("Sell", plain.text(3, "text"));
        assertFalse(plain.write().substring(plain.write().indexOf("\"id\": 3")).contains("blockgine"), "nothing for this engine that is not needed");
        assertEquals("", changed(d -> d.say(2, "")).said(2));
    }

    @Test
    void whatIsDamagedIsNoDesign() {
        for (String bad : List.of("", "no", "[]", "null", "{\"elements\":3}", "{\"elements\":[{}]}", file(element(2, 1, "Text", 0, 0, 1, 1, "\"a\": 1")))) assertThrows(IllegalArgumentException.class, () -> UiDesign.read(bad), bad);
        assertEquals(List.of(), UiDesign.read("{\"width\": 5}").ids());
        UiDesign empty = UiDesign.read(UiDesign.empty("HUD").write());
        assertEquals(3, empty.pixel());
        assertEquals(1284, empty.width());
    }

    @Test
    void aDesignOfBeforeTheEngineWasPublicKeepsItsData() {
        String old = "{\"width\":1280,\"height\":720,\"targets\":{\"NAME\":{\"pixel\":2}},\"elements\":[{\"id\":1,\"name\":\"Coins\",\"kind\":\"Text\",\"rect\":[0,0,10,10],\"targets\":{\"NAME\":{\"bind\":\"player.coins\"}}}]}".replace("NAME", "my" + "engine");
        UiDocument document = LienzoImporter.convert(old).document();
        assertEquals(2, document.pixel);
        assertEquals("player.coins", document.find("Coins").bindValue);
    }
}
