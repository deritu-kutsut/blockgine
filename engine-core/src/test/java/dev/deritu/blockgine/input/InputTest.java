package dev.deritu.blockgine.input;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class InputTest {
    /** A gamepad that does what the test says. */
    private static final class Pretended implements Pad {
        final State now = new State();
        boolean there = true;

        @Override
        public boolean read(State state) {
            if (!there) return false;
            System.arraycopy(now.down, 0, state.down, 0, now.down.length);
            state.leftX = now.leftX;
            state.leftY = now.leftY;
            state.rightX = now.rightX;
            state.rightY = now.rightY;
            state.leftTrigger = now.leftTrigger;
            state.rightTrigger = now.rightTrigger;
            return true;
        }

        void set(Button button, boolean down) {
            now.down[button.ordinal()] = down;
        }
    }

    private static InputMap map() {
        return new InputMap().bind("game", "left", "key.a", "key.left").bind("game", "right", "key.d", "key.right").bind("game", "jump", "key.space").bind("game", "wave", "key.h").bind("menu", "ok", "key.space");
    }

    @Test
    void aGameThatNamesNoButtonGetsThem() {
        InputMap input = map();
        assertEquals(Set.of("stick.left", "pad.left"), input.pads("left"));
        assertEquals(Set.of("pad.a"), input.pads("jump"));
        assertEquals(Set.of("pad.a"), input.pads("ok"), "another context has its own");
        // Its key says nothing, so it is the first free one.
        assertEquals(Set.of("pad.x"), input.pads("wave"));
        assertEquals(Set.of("key.a", "key.left"), input.inputs("left"));
        // One that is asked for is for nobody else, whoever comes first.
        input.bind("game", "map", "key.m", "pad.a").bind("game", "quiet", "key.k", InputMap.NONE);
        assertEquals(Set.of("pad.a"), input.pads("map"));
        assertFalse(input.pads("jump").contains("pad.a"));
        assertEquals(Set.of(), input.pads("quiet"));
        for (String action : input.actions()) assertEquals(List.of(), input.rivals(action, true), action);
    }

    @Test
    void whatThePlayerChoseStaysWhenTheGameBindsAgain() {
        InputMap input = new InputMap();
        input.choose("jump", false, "key.j");
        input.bind("game", "jump", "key.space").bind("game", "duck", "key.j");
        assertEquals(Set.of("key.j"), input.inputs("jump"));
        assertEquals(List.of("duck"), input.rivals("jump", false));
        assertEquals(List.of("jump"), input.rivals("duck", false));
        assertFalse(input.only("jump", "key.j"));
        input.bind("game", "jump", "key.space");
        input.press("key.j");
        assertTrue(input.down("jump") && input.down("duck"), "a key with two actions does both");
        input.choose("jump", false, "");
        assertEquals(Set.of(), input.inputs("jump"));
        assertEquals("Not bound", input.label("jump"));
        input.choose("jump", false, null);
        assertEquals("Space", input.label("jump"));
        assertEquals(List.of(), input.rivals("jump", false));
    }

    @Test
    void theNameOfAKeyFollowsWhatWasUsedLast() {
        InputMap input = map();
        assertEquals("Space", input.label("jump"));
        input.pad(true);
        assertEquals("A", input.label("jump"));
        input.names(name -> name.equals("pad.a") ? "Cross" : Keys.plain(name));
        assertEquals("Cross", input.label("jump"));
        input.pad(false);
        assertEquals("Space", input.label("jump"));
        assertEquals("", input.label("nothing like that"));
        assertEquals("A / Left", input.label("left", false));
    }

    @Test
    void aPressMayLastUntilTheNextOne() {
        InputMap input = map();
        input.toggles("jump", true);
        input.press("key.space");
        input.release("key.space");
        assertTrue(input.down("jump"));
        input.press("key.space");
        assertFalse(input.down("jump"));
        input.release("key.space");
        input.press("key.space");
        input.releaseAll();
        assertFalse(input.down("jump"), "a window ends it");
    }

    @Test
    void onlyNamesOfInputsAreTaken() {
        for (String good : List.of("key.a", "key.left.control", "mouse.4", "pad.lt", "stick.up", "key.page.up")) assertTrue(Keys.valid(good), good);
        for (String bad : new String[] {null, "", "key.", "a", "key.A", "key.a b", "key.escape", "pad.start", "../key.a", "key." + "a".repeat(60), "key.a.b.c.d.e.f", "door.a"}) assertFalse(Keys.valid(bad), "" + bad);
    }

    @Test
    void theStickIsAsFineAsItIsAndRestsInTheMiddle() {
        InputMap input = map();
        Pretended pad = new Pretended();
        PadInput pads = new PadInput();
        pad.now.leftX = 0.15f;
        pads.read(pad, 0.016f);
        pads.feed(input);
        assertEquals(0, input.axis("left", "right"));
        assertFalse(pads.moved(), "nobody touches it");
        pad.now.leftX = 0.4f;
        pads.read(pad, 0.016f);
        pads.feed(input);
        assertEquals((0.4f - PadInput.REST) / (PadInput.FULL - PadInput.REST), input.axis("left", "right"), 1e-5f);
        assertTrue(pads.moved());
        pad.now.leftX = -1;
        pads.read(pad, 0.016f);
        pads.feed(input);
        assertEquals(-1, input.axis("left", "right"));
        assertTrue(input.down("left"));
        // It says nothing that is not a number.
        pad.now.leftX = Float.NaN;
        pads.read(pad, 0.016f);
        pads.feed(input);
        assertEquals(0, input.axis("left", "right"));
        // Whoever pulls the cable lets everything go.
        pad.now.leftX = 1;
        pads.read(pad, 0.016f);
        pads.feed(input);
        pad.there = false;
        pads.read(pad, 0.016f);
        pads.feed(input);
        assertFalse(pads.connected());
        assertEquals(0, input.axis("left", "right"));
    }

    @Test
    void aTriggerDoesNotTremble() {
        Pretended pad = new Pretended();
        PadInput pads = new PadInput();
        int presses = 0;
        for (float value : new float[] {0.3f, 0.52f, 0.48f, 0.51f, 0.4f, 0.6f, 0.2f, 0.7f}) {
            pad.now.rightTrigger = value;
            pads.read(pad, 0.016f);
            for (int i = 0; i < pads.pressed(); i++) if (pads.pressed(i).equals("pad.rt")) presses++;
        }
        assertEquals(2, presses);
    }

    @Test
    void aDirectionThatIsHeldGoesOnInTheWindows() {
        Pretended pad = new Pretended();
        PadInput pads = new PadInput();
        pad.set(Pad.Button.DOWN, true);
        int steps = 0;
        for (int i = 0; i < 60; i++) {
            pads.read(pad, 1 / 60f);
            steps += pads.stepY();
            if (i == 0) assertEquals(1, steps, "at once");
            if (i == 20) assertEquals(1, steps, "and then it waits");
        }
        assertTrue(steps > 5 && steps < 9, "" + steps);
        pad.set(Pad.Button.DOWN, false);
        // Never two ways at once.
        pad.now.leftX = 0.8f;
        pad.now.leftY = 0.7f;
        pads.read(pad, 1 / 60f);
        assertEquals(1, pads.stepX());
        assertEquals(0, pads.stepY());
    }

    @Test
    void readingItLeavesNoGarbage() {
        ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        InputMap input = map();
        Pretended pad = new Pretended();
        PadInput pads = new PadInput();
        long before = 0;
        float moved = 0;
        for (int i = 0; i < 60_000; i++) {
            if (i == 30_000) before = threads.getCurrentThreadAllocatedBytes();
            pad.now.leftX = (float) Math.sin(i * 0.1f);
            pad.now.rightY = (float) Math.cos(i * 0.1f);
            pad.set(Pad.Button.A, i % 7 == 0);
            pads.read(pad, 1 / 60f);
            for (int p = 0; p < pads.pressed(); p++) moved += pads.pressed(p).length();
            pads.feed(input);
            moved += pads.aimY() + pads.stepX();
        }
        long each = (threads.getCurrentThreadAllocatedBytes() - before) / 30_000;
        assertEquals(0, each, each + " bytes in each frame, " + moved);
    }
}
