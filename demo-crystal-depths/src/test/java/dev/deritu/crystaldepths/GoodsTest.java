package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class GoodsTest {
    @Test
    void everyItemOfMinecraftIsHere() {
        assertEquals(1685, Goods.all().size());
        Set<String> ids = new HashSet<>();
        Set<Goods.Use> uses = EnumSet.noneOf(Goods.Use.class);
        for (Goods goods : Goods.all()) {
            assertTrue(ids.add(goods.id), goods.id);
            assertSame(goods, Goods.at(goods.number));
            assertSame(goods, Goods.of(goods.name()));
            assertTrue(goods.stack >= 1 && goods.stack <= 99, goods.id);
            uses.add(goods.use);
        }
        assertEquals(EnumSet.complementOf(EnumSet.of(Goods.Use.KEY)), uses);
        assertEquals(Goods.Use.WEAPON, Goods.of("diamond_sword").use);
        assertEquals(Goods.Use.WEAPON, Goods.of("wooden_hoe").use);
        assertEquals(Goods.Use.WEAPON, Goods.of("diamond_hoe").use);
        assertEquals(Goods.Use.WEAPON, Goods.of("mace").use);
        assertEquals(Goods.Use.THROW, Goods.of("diamond_block").use);
        assertEquals(Goods.Use.THROW, Goods.of("iron_horse_armor").use);
        assertEquals(Goods.Worn.HEAD, Goods.of("carved_pumpkin").worn);
        assertEquals("minecraft:netherite", Goods.of("netherite_boots").look);
        assertNull(Goods.at(0));
        assertNull(Goods.of("a sword"));
    }

    @Test
    void aLookAndAnOrderArriveAsTheyLeft() {
        Look look = new Look(Goods.of("bow").number, 0, 5, 0, 1685, 3);
        assertEquals(look, Look.of(look.type()));
        assertEquals(new Look(0, 0, 2, 0, 0, 0), Look.of("hero:-4.99999.2.x."));
        Look shines = new Look(1, 2, 3, 4, 5, 6, 37);
        assertEquals(shines, Look.of(shines.type()));
        assertEquals(new Look(1, 2, 3, 4, 5, 6, 0), Look.of("hero:1.2.3.4.5.6.-9"));
        assertEquals(63, Look.of("hero:1.2.3.4.5.6.4095").enchanted());
        assertNull(Look.of("minion"));
        assertEquals("minecraft:stone", Look.goods("goods:" + Goods.of("stone").number, Look.DROP).id);
        Random random = new Random(3);
        for (int i = 0; i < 2000; i++) {
            int slot = random.nextInt(Orders.HANDS), what = random.nextInt(4), from = random.nextInt(Orders.SLOTS), to = random.nextInt(Orders.SLOTS);
            int buttons = random.nextInt(32) | Orders.hold(slot) | Orders.order(what, from, to);
            assertEquals(slot, Orders.held(buttons));
            assertEquals(what, Orders.what(buttons));
            assertEquals(from, Orders.from(buttons));
            assertEquals(to, Orders.to(buttons));
        }
        assertEquals(-1, Orders.held(31));
        assertEquals(-1, Orders.held(-1));
    }
}
