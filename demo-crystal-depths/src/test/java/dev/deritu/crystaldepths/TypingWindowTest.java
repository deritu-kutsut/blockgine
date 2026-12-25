package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.ui.UiPainter;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;

class TypingWindowTest {
    @Test
    void whatIsPastedIsNeverCutInTheMiddleOfALetter() {
        TypingWindow window = new TypingWindow(new Language());
        window.open("", 32, text -> { });
        window.pasted = () -> "a" + "\uD83D\uDE00".repeat(20);
        UiPainter painter = (UiPainter) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {UiPainter.class}, (proxy, method, given) -> method.getReturnType() == float.class ? (Object) 1f : method.getReturnType() == boolean.class ? false : null);
        window.draw(painter, 640, 360, 1, 0, 0);
        window.board.hots().stream().filter(hot -> hot.label().equals("Paste")).findFirst().orElseThrow().action().run();
        assertEquals("a" + "\uD83D\uDE00".repeat(15), window.text());
    }
}
