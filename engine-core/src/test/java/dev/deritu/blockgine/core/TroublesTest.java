package dev.deritu.blockgine.core;

import static org.junit.jupiter.api.Assertions.*;

import java.net.UnknownHostException;
import org.junit.jupiter.api.Test;

class TroublesTest {
    private static Troubles.Trouble last() {
        return Troubles.last().getLast();
    }

    @Test
    void theLastWarningsAreRemembered() {
        Troubles.listen();
        Troubles.listen();
        System.Logger log = System.getLogger("Blockgine/Test");
        log.log(System.Logger.Level.WARNING, "one", new IllegalStateException("outside", new UnknownHostException("salon-pc")));
        assertEquals("one", last().text());
        assertEquals(1, last().times(), "listening twice does not write it twice");
        assertEquals("outside", last().causes().getFirst().text());
        assertTrue(last().causes().getFirst().places().getFirst().startsWith("dev.deritu.blockgine.core.TroublesTest.theLastWarningsAreRemembered:"));
        assertEquals("", last().causes().getLast().text(), "it is only the name of a computer");
        assertFalse(last().error());

        log.log(System.Logger.Level.INFO, "not this");
        System.getLogger("SomebodyElse").log(System.Logger.Level.ERROR, "nor this");
        assertEquals("one", last().text());

        for (int i = 0; i < 5; i++) log.log(System.Logger.Level.ERROR, "again");
        assertEquals(5, last().times());
        assertTrue(last().error());
        for (int i = 0; i < 100; i++) log.log(System.Logger.Level.WARNING, "number " + i);
        assertEquals(40, Troubles.last().size());
        assertEquals("number 99", last().text());

        System.getLogger("Blockgine/Plugins").log(System.Logger.Level.WARNING, "[chatty] Ana said that she is at home");
        assertFalse(last().text().contains("Ana"), "a plugin writes what it wants");
    }

    @Test
    void anErrorWithoutAnEndDoesNotStayForever() {
        Exception a = new Exception("a"), b = new Exception("b", a);
        a.initCause(b);
        Troubles.add(true, "Blockgine", null, a);
        assertEquals(4, last().causes().size());
        Troubles.add(true, null, "nobody", null);
        assertEquals("null", last().text());
    }
}
