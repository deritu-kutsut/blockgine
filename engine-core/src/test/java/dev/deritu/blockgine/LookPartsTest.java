package dev.deritu.blockgine;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.Mips;
import dev.deritu.blockgine.render.LightRig;
import dev.deritu.blockgine.render.ShadowSlots;
import dev.deritu.blockgine.render.Surroundings;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** What the renderer decides without the graphics card: smaller images, whose shadow is drawn, and when it looks around. */
class LookPartsTest {
    private static int[] image(int width, int height, java.util.function.IntBinaryOperator pixel) {
        return IntStream.range(0, width * height).map(i -> pixel.applyAsInt(i % width, i / width)).toArray();
    }

    @Test
    void imagesShrinkToOnePixelOnTheirShorterSide() {
        assertEquals(1, Mips.levels(1, 64));
        assertEquals(3, Mips.levels(5, 300));
        int[][] all = Mips.of(image(5, 12, (x, y) -> 0xFF336699), 5, 12, Mips.Kind.COLOR);
        assertArrayEquals(new int[] {60, 12, 3}, Arrays.stream(all).mapToInt(a -> a.length).toArray());
        for (int[] level : all) for (int pixel : level) assertEquals(0xFF336699, pixel);
    }

    @Test
    void coloursMixAsLightDoes() {
        int[][] all = Mips.of(image(4, 4, (x, y) -> (x + y) % 2 == 0 ? 0xFFFFFFFF : 0xFF000000), 4, 4, Mips.Kind.COLOR);
        // Half of the light, which is 186 on the screen and not 128.
        for (int pixel : all[2]) assertEquals(186, pixel & 255, 1);
        // Two of each four are clear, and the rest of the image does not change.
        assertEquals(128, Mips.of(image(2, 2, (x, y) -> x == 0 ? 0xFF808080 : 0x00808080), 2, 2, Mips.Kind.COLOR)[1][0] >>> 24, 1);
    }

    @Test
    void lostBumpsAreWrittenDown() {
        int right = 0x00DA80DA, left = 0x002680DA, flat = 0x008080FF;
        int[][] rough = Mips.of(image(8, 8, (x, y) -> x % 2 == 0 ? right : left), 8, 8, Mips.Kind.NORMALS);
        for (int pixel : rough[0]) assertEquals(255, pixel >>> 24, "from close nothing is lost");
        for (int level = 1; level < 4; level++) for (int pixel : rough[level]) {
            assertEquals(128, pixel >> 16 & 255, 1);
            assertEquals(255, pixel & 255, 1, "as long as a normal");
            // Both lean 45 degrees, so their average is 0.71 long, and stays so however small it gets.
            assertEquals(255 * (1 - Math.sqrt(1 - 0.7071)), pixel >>> 24, 3);
        }
        for (int[] level : Mips.of(image(8, 8, (x, y) -> flat), 8, 8, Mips.Kind.NORMALS)) for (int pixel : level) assertEquals(0xFF8080FF, pixel);
    }

    @Test
    void polishedSpotsDoNotHideRoughOnes() {
        int pixel = Mips.of(image(2, 2, (x, y) -> x == 0 ? 0xFF00FF00 : 0xFFFF00FF), 2, 2, Mips.Kind.SURFACE)[1][0];
        assertEquals(180, pixel >> 8 & 255, 1);
        assertEquals(128, pixel >> 16 & 255, 1);
        assertEquals(128, pixel & 255, 1);
    }

    private static List<LightRig.Point> lamps(float... xs) {
        List<LightRig.Point> out = new ArrayList<>();
        for (float x : xs) out.add(new LightRig.Point(x, 2, 0, 8, 1, 1, 1));
        return out;
    }

    private static float[] ones(int count) {
        float[] out = new float[count];
        Arrays.fill(out, 1);
        return out;
    }

    @Test
    void theClosestLampsAreDrawnInEachFrameAndTheOthersTakeTurns() {
        ShadowSlots slots = new ShadowSlots(8);
        List<LightRig.Point> lamps = lamps(0, 1, 2, 3, 4, 5, 6, 7, 8, 9);
        int[] times = new int[10];
        for (int frame = 0; frame < 40; frame++) {
            slots.next(lamps, ones(8));
            assertTrue(slots.draws <= 5, "as much work as one more lamp");
            for (int i = 0; i < slots.draws; i++) times[slots.draw[i]]++;
            assertEquals(8, Arrays.stream(slots.place).distinct().count(), "two lamps in the same place");
        }
        assertArrayEquals(new int[] {40, 40, 40, 40, 10, 10, 10, 10, 0, 0}, times);
        for (float shown : slots.shown) assertEquals(1, shown);
    }

    @Test
    void aLampKeepsItsPlaceAndNeverShowsAShadowThatIsNotItsOwn() {
        ShadowSlots slots = new ShadowSlots(8);
        for (int i = 0; i < 40; i++) slots.next(lamps(0, 1, 2, 3, 4, 5, 6, 7), ones(8));
        int first = slots.place[0], last = slots.place[7];
        // The hero walks to the other side, so the order is the other way round.
        slots.next(lamps(7, 6, 5, 4, 3, 2, 1, 0), ones(8));
        assertEquals(last, slots.place[0]);
        assertEquals(first, slots.place[7]);
        for (float shown : slots.shown) assertEquals(1, shown);
        // The last one is another lamp now. Its shadow comes in little by little once it is drawn.
        slots.next(lamps(7, 6, 5, 4, 3, 2, 1, 50), ones(8));
        assertTrue(slots.shown[7] < 0.2f);
        // One that moves has no shadow until its turn, unless it is one of the closest.
        for (int i = 0; i < 40; i++) slots.next(lamps(0, 1, 2, 3, 4, 5, 6, 7), ones(8));
        int without = 0;
        for (int i = 0; i < 8; i++) {
            slots.next(lamps(0.3f, 1, 2, 3, 4, 5, 6, 7.3f + i * 0.1f), ones(8));
            assertEquals(1, slots.shown[0]);
            boolean drawn = IntStream.range(0, slots.draws).anyMatch(k -> slots.draw[k] == 7);
            if (!drawn) assertEquals(0, slots.shown[7]);
            if (!drawn) without++;
        }
        assertTrue(without > 4);
    }

    @Test
    void weakCardsStayWithFour() {
        ShadowSlots slots = new ShadowSlots(LightRig.MAX_SHADOWS);
        for (int i = 0; i < 5; i++) slots.next(lamps(0, 1, 2, 3, 4, 5), new float[] {1, 1, 0.5f, 0});
        assertEquals(3, slots.draws, "one that is not seen is not drawn");
        assertArrayEquals(new float[] {1, 1, 0.5f, 0}, slots.shown);
        slots.next(List.of(), new float[4]);
        assertEquals(0, slots.draws);
    }

    @Test
    void looksAroundOneStepInEachFrame() {
        Surroundings plan = new Surroundings(false);
        assertEquals(-1, plan.next(new Vector3f(), false));
        assertFalse(plan.needed());
        for (int step = 0; step < Surroundings.STEPS; step++) {
            assertEquals(step, plan.next(new Vector3f(step * 0.1f, 0, 0), true));
            assertEquals(0, plan.toWeight, "nobody sees half a picture");
            assertEquals(new Vector3f(), plan.making, "all of its sides from one place");
            plan.done();
        }
        assertEquals(1, plan.toWeight);
        int half = plan.half;
        plan.next(new Vector3f(1, 0, 0), true);
        assertEquals(new Vector3f(), plan.making, "a few steps are not worth another place");
        for (int step = 0; step < Surroundings.STEPS; step++) {
            plan.next(new Vector3f(5, 0, 0), true);
            plan.done();
        }
        assertEquals(1 - half, plan.half, "the last one stays while the next one is made");
        plan.next(new Vector3f(5, 0, 0), true);
        assertEquals(new Vector3f(5, 0, 0), plan.making);
        assertTrue(plan.blend() < 0.5f);
        // In another level the old ones are worth nothing.
        assertEquals(0, plan.next(new Vector3f(500, 0, 0), true));
        assertEquals(0, plan.toWeight);
        assertEquals(0, plan.fromWeight);
    }

    @Test
    void stopsLookingWhenNothingShines() {
        Surroundings plan = new Surroundings(false);
        plan.next(new Vector3f(), true);
        int frames = 0;
        while (plan.next(new Vector3f(), false) >= 0) {
            assertTrue(plan.needed(), "there is work only while the pictures are kept, frame " + frames);
            plan.done();
            assertTrue(++frames < 1000);
        }
        assertFalse(plan.needed());
        assertEquals(0, plan.toWeight);
        assertEquals(-1, plan.next(new Vector3f(Float.NaN), true));
    }

    @Test
    void weakCardsRestEveryOtherFrame() {
        Surroundings plan = new Surroundings(true);
        int worked = 0;
        for (int i = 0; i < Surroundings.STEPS + 40; i++) {
            if (plan.next(new Vector3f(), true) < 0) continue;
            plan.done();
            worked++;
        }
        assertEquals(Surroundings.STEPS + 20, worked);
        assertTrue(plan.needed());
    }
}
