package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.minecraft.Glint;
import dev.deritu.blockgine.minecraft.MinecraftFiles;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.VertexBatch;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** Players and items as they are seen, without Minecraft: only simple shapes, but the same ones all the time. */
class ThingsTest {
    private final AssetDatabase assets = DepthsAssets.open();
    private final Scene scene = new Scene();
    private final Map<Integer, EntityState> states = new HashMap<>();
    private final List<String> sounds = new ArrayList<>();
    private DepthsView view;

    private void open(Things things) {
        view = new DepthsView(assets, scene, (name, volume, pitch, pan) -> sounds.add(name), things);
    }

    private static int number(String id) {
        return Goods.of(id).number;
    }

    private static String hero(String held, String head, String offhand) {
        return new Look(held == null ? 0 : number(held), head == null ? 0 : number(head), 0, 0, 0, offhand == null ? 0 : number(offhand)).type();
    }

    private void state(int id, String type, String animation, int start) {
        states.put(id, new EntityState(id, type, 5, 0, 5, 0, 0, animation, start, 1));
    }

    private RenderQueue frame() {
        view.update(states, 1, 1 / 60f);
        return view.draw();
    }

    /** Vertices with a texture. Rings and sparks have none. */
    private int drawn() {
        int count = 0;
        for (var batch : frame().batches().entrySet()) if (!batch.getKey().isEmpty()) count += batch.getValue().vertexCount();
        return count;
    }

    private float top() {
        float top = -100;
        for (var batch : frame().batches().entrySet()) {
            if (batch.getKey().isEmpty()) continue;
            var vertices = batch.getValue().vertices();
            for (int i = 0; i < batch.getValue().vertexCount(); i++) top = Math.max(top, vertices.getFloat(i * VertexBatch.VERTEX_SIZE + 4));
        }
        return top;
    }

    @Test
    void aPlayerShowsWhatItHoldsAndWears() {
        open(new Things());
        state(1, hero(null, null, null), "idle", 0);
        int alone = drawn();
        assertTrue(alone > 0);
        assertEquals(2.3f, top(), 0.35f, "as tall as the other characters");
        state(1, hero("diamond_sword", null, null), "idle", 0);
        int armed = drawn();
        assertTrue(armed > alone);
        state(1, hero("diamond_sword", null, "torch"), "idle", 0);
        int both = drawn();
        assertTrue(both > armed);
        state(1, hero("diamond_sword", "carved_pumpkin", "torch"), "idle", 0);
        assertTrue(drawn() > both, "a block goes on the head");
        state(1, hero(null, null, null), "idle", 0);
        assertEquals(alone, drawn());
    }

    /** How many vertices of the last picture have each glint. */
    private Map<Integer, Integer> glints() {
        Map<Integer, Integer> count = new HashMap<>();
        for (var batch : frame().batches().values()) {
            var vertices = batch.vertices();
            for (int i = 0; i < batch.vertexCount(); i++) count.merge((int) vertices.get(i * VertexBatch.VERTEX_SIZE + VertexBatch.GLINT), 1, Integer::sum);
        }
        return count;
    }

    @Test
    void onlyWhatIsEnchantedShines() {
        open(new Things());
        int sword = number("diamond_sword"), torch = number("torch");
        state(1, new Look(sword, 0, 0, 0, 0, torch).type(), "idle", 0);
        int plain = drawn(), batches = frame().batches().size();
        assertEquals(Set.of(0), glints().keySet());
        state(1, new Look(sword, 0, 0, 0, 0, torch, 1).type(), "idle", 0);
        assertEquals(plain, drawn(), "the same triangles");
        assertEquals(batches, frame().batches().size(), "in the same batches, so it costs no other draw");
        int one = glints().get(Glint.ITEM);
        assertTrue(one > 0 && one < plain, "the sword and nothing else");
        state(1, new Look(sword, 0, 0, 0, 0, torch, 33).type(), "idle", 0);
        assertEquals(one * 2, glints().get(Glint.ITEM), "both hands");
        // On the floor and in the air it goes with the item.
        Ware sharp = Ware.of("diamond_sword").with(Enchant.SHARPNESS, 2);
        int id = 2;
        for (String where : List.of(Look.DROP, Look.THROWN)) {
            states.clear();
            state(id++, where + sharp.code(), "idle", 0);
            assertTrue(glints().getOrDefault(Glint.ITEM, 0) > 0, where);
            states.clear();
            state(id++, where + sword, "idle", 0);
            assertFalse(glints().containsKey(Glint.ITEM), where);
        }
    }

    @Test
    void everyItemIsSeenOnTheFloorAndInTheAir() {
        open(new Things());
        for (Goods goods : Goods.all()) {
            states.clear();
            state(1, Look.DROP + goods.number, "idle", 0);
            assertTrue(drawn() > 0, goods.id);
            states.clear();
            state(1, Look.THROWN + goods.number, "idle", 0);
            assertTrue(drawn() > 0, goods.id);
        }
        // The queue lets go of what is not seen any more.
        states.clear();
        for (int i = 0; i < 700; i++) frame();
        assertTrue(frame().batches().size() < 5);
    }

    @Test
    void anItemOfTheEditorLooksLikeWhatItGives() {
        Pickup gift = new Pickup();
        gift.item = "bread";
        gift.count = 1000;
        Entity entity = scene.create("gift");
        entity.add(gift);
        assertEquals(64, gift.checked(Items.USUAL).count);
        open(new Things());
        state(1, Pickup.TYPE + entity.id(), "idle", 0);
        int bread = drawn();
        states.clear();
        state(1, Look.DROP + number("bread"), "idle", 0);
        assertEquals(bread, drawn());
    }

    @Test
    void theRightSoundForWhoShoots() {
        open(new Things());
        state(1, hero("bow", null, null), "shoot", 0);
        state(2, "mage", "attack", 0);
        frame();
        for (int id = 1; id < 3; id++) view.event(new GameEvent("shoot", id, 5, 0, 5, 0));
        assertEquals(List.of("evoker.attack", "shoot", "evoker.shoot"), sounds);
        for (String name : List.of("eat", "throw", "pick", "totem", "wear", "block", "burst", "sell", "found")) view.event(new GameEvent(name, 1, 5, 0, 5, 3));
        assertTrue(sounds.containsAll(List.of("eat", "totem", "burst")));
        frame();
    }

    private void until(BooleanSupplier done) throws InterruptedException {
        for (int i = 0; i < 2000 && !done.getAsBoolean(); i++) Thread.sleep(5);
        assertTrue(done.getAsBoolean());
    }

    /** A Minecraft that knows the skin late and changes its resources. */
    private static final class Late implements Things.Source {
        volatile Things.Skin skin;
        volatile int version;

        @Override
        public MinecraftFiles files() {
            return path -> null;
        }

        @Override
        public Things.Skin skin() {
            return skin;
        }

        @Override
        public int version() {
            return version;
        }
    }

    private static byte[] picture() throws IOException {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB), "png", out);
        return out.toByteArray();
    }

    @Test
    void modelsAreMadeApartAndTheSkinMayComeLater() throws Exception {
        Late minecraft = new Late();
        try (Things things = new Things(minecraft)) {
            open(things);
            state(1, hero("diamond_sword", null, null), "run", 0);
            state(2, hero("diamond_sword", null, null), "run", 0);
            until(() -> drawn() > 0);
            Look look = Look.of(hero(null, null, null));
            assertEquals(things.outfit(look, 1, things.own()), things.outfit(look, 1, null));
            minecraft.skin = new Things.Skin(picture(), true);
            assertNotEquals(things.outfit(look, 1, things.own()), things.outfit(look, 1, null), "nobody else gets it");
            assertTrue(drawn() > 0, "the old one stays until the new one is made");
            until(() -> things.hero(things.outfit(look, 1, things.own())) != null);
            assertTrue(drawn() > 0);
            until(() -> things.item(1) != null);
            minecraft.version++;
            until(() -> things.item(number("bread")) != null);
            until(() -> drawn() > 0);
            byte[][] icon = {null};
            // Whoever gets a picture keeps it, so it is only given once.
            until(() -> icon[0] != null || (icon[0] = things.icon("bread", 32)) != null);
            assertNull(things.icon("0", 32));
            assertNull(things.icon("no_such_thing", 32));
            byte[][] numbered = {null};
            until(() -> numbered[0] != null || (numbered[0] = things.icon("" + number("bread"), 32)) != null);
            assertArrayEquals(icon[0], numbered[0], "by its number too");
        }
    }
}
