package dev.deritu.blockgine.fabric;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

/** Which words of Minecraft are given, and when they are read. */
class NamesTest {
    private String engine = "de", running = "en_us";
    private int version;
    private final List<String> read = new ArrayList<>();
    private final ArrayDeque<Runnable> work = new ArrayDeque<>();
    private UnaryOperator<String> found = key -> key + " " + engine;
    private final Names names = new Names(() -> engine, () -> running, () -> version, code -> code.equals("en_us") ? "en" : code.substring(0, 2), key -> key + " of memory", code -> {
        read.add(code);
        if (found == null) throw new IllegalStateException("a damaged pack");
        String at = code + version;
        return key -> key + " " + at;
    }, work::add);

    @Test
    void anotherLanguageIsReadOnceAndApart() {
        assertEquals("a of memory", names.of("a"), "nobody waits for the files");
        assertEquals("b of memory", names.of("b"));
        assertEquals(List.of(), read);
        assertEquals(1, work.size());
        work.remove().run();
        assertEquals("a de0", names.of("a"));
        assertEquals(List.of("de"), read);
        version++;
        assertEquals("a de0", names.of("a"), "the ones from before until the new ones are there");
        work.remove().run();
        assertEquals("a de1", names.of("a"));
        assertEquals(0, work.size());
    }

    @Test
    void theLanguageOfMinecraftIsInItsMemory() {
        engine = "en";
        assertEquals("a of memory", names.of("a"));
        assertEquals(0, work.size());
        engine = "fr";
        names.of("a");
        engine = "en";
        names.of("a");
        work.remove().run();
        assertEquals("a of memory", names.of("a"), "what comes late is of nobody");
    }

    @Test
    void whatCannotBeReadIsNotAskedForInEachFrame() {
        found = null;
        names.of("a");
        work.remove().run();
        assertEquals("a of memory", names.of("a"));
        assertEquals(0, work.size());
    }

    @Test
    void eachLanguageOfTheEngineIsOneOfMinecraft() {
        List<String> all = List.of("de_at", "de_ch", "de_de", "en_au", "en_us", "es_ar", "es_es", "fr_ca", "fr_fr", "ja_jp", "pt_br", "pt_pt", "zh_cn", "zh_tw");
        assertEquals(List.of("en_us", "de_de", "es_es", "fr_fr", "ja_jp", "pt_br", "zh_cn"), List.of("en", "de", "es", "fr", "ja", "pt_br", "zh_cn").stream().map(each -> Names.file(each, all)).toList());
        assertNull(Names.file("xx", all));
    }
}
