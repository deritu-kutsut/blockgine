package dev.deritu.blockgine.editor;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class TextAreaTest {
    private static TextArea at(String text) {
        TextArea area = new TextArea(text.replace("|", ""), 1000);
        area.place(text.indexOf('|'), false);
        return area;
    }

    /** The text with the cursor in it. */
    private static String see(TextArea area) {
        return area.text().substring(0, area.cursor()) + "|" + area.text().substring(area.cursor());
    }

    @Test
    void theCursorGoesWhereItShould() {
        TextArea area = at("one two\n|x\nthree four");
        area.vertical(1, false);
        area.right(true, false);
        assertEquals("one two\nx\nthree |four", see(area));
        area.vertical(-1, false);
        assertEquals("one two\nx|\nthree four", see(area));
        area.vertical(-1, false);
        assertEquals("one tw|o\nx\nthree four", see(area), "it remembers the column over a short line");
        area.vertical(-1, false);
        assertEquals(0, area.cursor());
        area.end(false, true);
        assertEquals("one two", area.chosen());
        area.left(false, false);
        assertEquals(0, area.cursor(), "to the side of what was chosen");
        area.end(true, false);
        area.left(true, true);
        assertEquals("four", area.chosen());
        area = at("  if a\n|");
        area.vertical(-1, false);
        area.home(false, false);
        assertEquals("  |if a\n", see(area));
        area.home(false, false);
        assertEquals("|  if a\n", see(area));
        area.right(false, false);
        area.right(false, false);
        area.word();
        assertEquals("if", area.chosen());
        // Two halves of one letter are never apart.
        area = at("|\uD83D\uDC0D!");
        area.right(false, false);
        assertEquals(2, area.cursor());
        area.erase(false, false);
        assertEquals("!", area.text());
    }

    @Test
    void linesKeepTheirPlace() {
        TextArea area = at("on start|");
        area.enter();
        area.insert("wait 1");
        area.enter();
        assertEquals("on start\n  wait 1\n  |", see(area));
        area.erase(false, false);
        area.insert("end");
        assertEquals("on start\n  wait 1\nend", area.text());
        area.all();
        area.tab(false);
        assertEquals("  on start\n    wait 1\n  end", area.text());
        area.tab(true);
        area.tab(true);
        assertEquals("on start\nwait 1\nend", area.text());
        area.undo();
        area.undo();
        area.undo();
        assertEquals("on start\n  wait 1\nend", area.text());
    }

    @Test
    void wordsAreOneStepAndTheLimitHolds() {
        TextArea area = new TextArea("", 10);
        for (String letter : "let abc".split("")) area.insert(letter);
        area.undo();
        assertEquals("let", area.text());
        area.redo();
        assertEquals("let abc", area.text());
        assertFalse(area.insert("1234"));
        assertEquals("let abc", area.text());
        area.all();
        assertTrue(area.insert("a\r\nb\tc\u0000\u00A7"));
        assertEquals("a\nb  c", area.text());
        assertEquals(10, new TextArea("x".repeat(50), 10).text().length());
    }

    @Test
    void theColoursGoByParts() {
        String line = "let a1 = \"x \\\" #\" + b # \"c\"";
        List<String> parts = new ArrayList<>();
        for (int i = 0, next; i < line.length(); i = next) parts.add(line.substring(i, next = ScriptView.part(line, i)));
        assertEquals(List.of("let", " ", "a1", " = ", "\"x \\\" #\"", " + ", "b", " ", "# \"c\""), parts);
        for (String odd : List.of("\"", "\"\\", "\"" + "\\a".repeat(8000))) assertEquals(odd.length(), ScriptView.part(odd, 0));
    }

    @Test
    void anyChangeCanBeTakenBack() {
        for (int seed = 0; seed < 200; seed++) {
            Random random = new Random(seed);
            TextArea area = new TextArea("on start\n  wait 1\nend", 60);
            List<String> texts = new ArrayList<>(List.of(area.text()));
            for (int i = 0; i < 60; i++) {
                boolean choose = random.nextBoolean(), word = random.nextBoolean();
                switch (random.nextInt(9)) {
                    case 0 -> area.left(word, choose);
                    case 1 -> area.right(word, choose);
                    case 2 -> area.vertical(random.nextInt(-3, 4), choose);
                    case 3 -> area.home(word, choose);
                    case 4 -> area.insert(List.of("a", "\n", "x y", " ", "\uD83D\uDC0D").get(random.nextInt(5)));
                    case 5 -> area.enter();
                    case 6 -> area.erase(choose, word);
                    case 7 -> area.tab(choose);
                    default -> area.place(random.nextInt(80), choose);
                }
                assertTrue(area.text().length() <= 60 && area.from() >= 0 && area.to() <= area.text().length());
                assertEquals(area.lines().length - 1, area.line(area.text().length()));
                if (!area.text().equals(texts.getLast())) texts.add(area.text());
            }
            String last = area.text();
            while (area.undo()) assertTrue(texts.contains(area.text()), "seed " + seed);
            assertEquals(texts.getFirst(), area.text());
            while (area.redo()) {}
            assertEquals(last, area.text());
        }
    }
}
