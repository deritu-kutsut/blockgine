package dev.deritu.blockgine;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.script.Builtin;
import dev.deritu.blockgine.script.Program;
import dev.deritu.blockgine.script.ScriptException;
import dev.deritu.blockgine.script.ScriptRun;
import dev.deritu.blockgine.script.Values;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** The language of scripts, what it refuses, and how it goes on from a save. */
class ScriptTest {
    private static final double TICK = 1 / 30.0;
    private static final Gson GSON = new GsonBuilder().serializeSpecialFloatingPointValues().create();

    /** A script alone. What it shows and sends is written down. */
    private static final class Play implements ScriptRun.Host {
        final String source;
        final List<String> said = new ArrayList<>();
        final ScriptRun run;

        Play(String source) {
            this.source = source;
            run = new ScriptRun(Program.of(source), 7, this);
        }

        public void send(String names) {
            said.add("> " + names);
        }

        public Object call(Builtin builtin, Object[] values) {
            if (builtin == Builtin.SHOW) said.add(Values.text(values[0]));
            return null;
        }

        Play tick(int times) {
            for (int i = 0; i < times; i++) run.tick(TICK);
            return this;
        }

        Play fine() {
            if (run.error() != null) fail(run.error().getMessage() + "\n" + source);
            return this;
        }

        Play again() {
            Play next = new Play(source);
            next.run.restore(GSON.fromJson(GSON.toJson(run.save(1)), ScriptRun.State.class), 1);
            next.said.addAll(said);
            return next;
        }
    }

    private static List<String> said(String source) {
        return new Play(source).tick(1).fine().said;
    }

    /** What some values are, one by one. */
    private static void is(String expected, String value) {
        assertEquals(List.of(expected), said("on start\nshow(" + value + ")\nend"), value);
    }

    private static ScriptException wrong(String source) {
        return assertThrows(ScriptException.class, () -> Program.of(source), source);
    }

    private static ScriptException fails(String source) {
        Play play = new Play(source).tick(3);
        assertNotNull(play.run.error(), source + " said " + play.said);
        return play.run.error();
    }

    @Test
    void countsAsAtSchool() {
        is("14", "2 + 3 * 4");
        is("20", "(2 + 3) * 4");
        is("-1", "2 - 3");
        is("5", "2 - -3");
        is("1", "10 - 5 - 4");
        is("0.3", "0.1 + 0.2");
        is("2", "-7 % 3");
        is("3.3333", "10 / 3");
        is("0", "-0");
        is("true", "1 + 1 == 2 and not 2 < 1");
        is("true", "false or 3 >= 3");
        is("false", "not true or 3 != 3");
        is("true", "false and false or true");
        is("[1, [2, x], nothing]", "[1, [2, \"x\"], nothing]");
        is("a1b", "\"a\" + 1 + \"b\"");
        is("[1, 2, 3]", "[1] + [2, 3]");
        is("true", "[1, [2]] == [1, [2]]");
        is("b", "\"abc\"[2]");
        is("4", "[[1, 2], [3, 4]][2][2]");
        is("say \"hi\" \\", "\"say \\\"hi\\\" \\\\\"");
    }

    @Test
    void knowsWhatIsBuiltIn() {
        is("3", "length([1, 2, 3])");
        is("2", "length(\"ab\")");
        is("3", "round(2.5)");
        is("2.35", "round(2.349, 2)");
        is("2 3 4", "floor(2.9) + \" \" + ceil(2.1) + \" \" + abs(-4)");
        is("3 1 5", "sqrt(9) + \" \" + min(4, 1, 5) + \" \" + max(4, 1, 5)");
        is("1 0.5", "sin(90) + \" \" + cos(60)");
        is("true", "contains([1, 2], 2) and not contains([1, 2], 3) and contains(\"Hello\", \"ELL\")");
        is("[1, 3]", "remove([1, 2, 3], 2)");
        is("12.5", "number(\" 12.5 \")");
        is("nothing", "number(\"1e9\")");
        is("nothing", "pick([])");
        is("12", "text(1) + text(2)");
        List<String> dice = said("on start\nfor i from 1 to 300\nlet d = random(1, 6)\nif d < 1 or d > 6 or d != floor(d)\nshow(\"bad\")\nend\nend\nlet seen = []\nfor i from 1 to 200\nlet d = random(6)\nif not contains(seen, d)\nseen = seen + [d]\nend\nend\nshow(length(seen))\nend");
        assertEquals(List.of("6"), dice);
        String two = "on start\nshow([random(), random(100), pick([1, 2, 3, 4, 5, 6, 7, 8])])\nend";
        assertEquals(said(two), said(two), "the same seed gives the same");
    }

    @Test
    void goesThroughItsLines() {
        assertEquals(List.of("one", "two", "many", "many"), said("""
                function word(n)
                  if n == 1
                    return "one"
                  else if n == 2
                    return "two"
                  else
                    return "many"
                  end
                end

                on start   # the beginning
                  for i from 1 to 4
                    show(word(i))
                  end
                end
                """));
        assertEquals(List.of("3 2 1 ", "13 ", "aAbB", "1 1", "nothing"), said("""
                let out = ""
                function nothing_back()
                end
                on start
                  for i from 3 to 1 step -1
                    out += i + " "
                  end
                  show(out)
                  out = ""
                  for n in [1, 2, 3, 4]
                    if n == 2
                      continue
                    end
                    if n == 4
                      break
                    end
                    out = out + n
                  end
                  show(out + " ")
                  out = ""
                  for pair in [["a", "A"],
                               ["b", "B"]]
                    for each in pair
                      out += each
                    end
                  end
                  show(out)
                  let a = 1
                  while true
                    if a >= 1
                      break
                    end
                  end
                  let b = a
                  show(a + " " + b)
                  show(nothing_back())
                end
                """));
    }

    @Test
    void listsAreValues() {
        assertEquals(List.of("[1, 2]", "[9, 2]", "[[1, 7], 2]", "[1, [5, 6]]"), said("""
                on start
                  let a = [1, 2]
                  let b = a
                  b[1] = 9
                  show(a)
                  show(b)
                  let c = [[1, 2], 2]
                  c[1][2] = 7
                  show(c)
                  let d = [1, 2]
                  d[2] = [5, 6]
                  show(d)
                end
                """));
    }

    @Test
    void functionsMayBeWrittenLaterAndCallThemselves() {
        assertEquals(List.of("120 6"), said("on start\nshow(factorial(5) + \" \" + more)\nend\nlet more = factorial(3)\nfunction factorial(n)\nif n <= 1\nreturn 1\nend\nreturn n * factorial(n - 1)\nend"));
    }

    @Test
    void hearsSignalsAndWaits() {
        Play play = new Play("""
                let times = 0
                on signal "Bell, gong"
                  times += 1
                  let mine = times
                  wait 1 second
                  send "after " + mine
                end
                every 0.5 seconds
                  show("tick")
                end
                """);
        play.tick(1);
        play.run.signal("bell");
        play.run.signal("nobody");
        play.tick(10);
        play.run.signal("gong");
        play.tick(19);
        assertEquals(List.of("tick"), play.fine().said);
        play.tick(30);
        assertEquals(List.of("tick", "tick", "> after 1", "> after 2", "tick"), play.said);
    }

    @Test
    void saysWhatIsWrongAndWhere() {
        assertEquals(3, wrong("on start\nshow(\nend").line);
        for (Object[] each : new Object[][] {
                {1, "x = 1"}, {2, "on start\nx = 1\nend"}, {2, "on start\nshow(1 +)\nend"}, {2, "on start\nshow \"a\"\nend"}, {1, "on start\nshow(1)"}, {2, "on start\nif 1 = 1\nend\nend"},
                {2, "on start\nshow(\"a)\nend"}, {1, "on signal bell\nend"}, {1, "every x seconds\nend"}, {1, "every 0 seconds\nend"}, {2, "let a = 1\nlet a = 2"}, {1, "let show = 1"},
                {2, "on start\nbreak\nend"}, {2, "on start\nlength()\nend"}, {4, "function f(a, b)\nend\non start\nf(1)\nend"}, {2, "on start\nfly(1)\nend"}, {3, "on start\nend\nend"},
                {2, "on start\non signal \"a\"\nend\nend"}, {2, "on start\nlet if = 2\nend"}, {2, "on start\nshow(1) show(2)\nend"}, {2, "on start\nshow(1 $ 2)\nend"}, {2, "on start\nlet x = 12abc\nend"},
                {2, "on start\nsend \"\"\nend"}, {4, "on start\nif true\nlet a = 1\nelse if a == 1\nend\nend"}, {2, "on start\nshow(\uD83D\uDE00)\nend"}, {1, "function f(a a)\nend"}, {1, "\"text\""}}) {
            assertEquals(each[0], wrong((String) each[1]).line, (String) each[1]);
        }
        for (Object[] each : new Object[][] {
                {2, "on start\nshow(1 / 0)\nend"}, {2, "on start\nshow(1 + true)\nend"}, {3, "on start\nlet a = [1]\nshow(a[2])\nend"}, {2, "on start\nif 1\nend\nend"},
                {2, "on start\nshow([1][1.5])\nend"}, {2, "on start\nfor i from 1 to 2 step 0\nend\nend"}, {2, "on start\nfor i in 5\nend\nend"}, {4, "let a = f()\nfunction f()\n\nwait 1\nend"},
                {2, "on start\nsend 5\nend"}, {2, "on start\nlet a = 1 < \"b\"\nend"}, {2, "on start\nlet a = not 1\nend"}, {2, "on start\nlet a = true and 1\nend"}, {3, "function f()\n\nreturn 1 - nothing\nend\non start\nf()\nend"}}) {
            assertEquals(each[0], fails((String) each[1]).line, (String) each[1]);
        }
    }

    @Test
    void aFailedScriptStopsForGood() {
        Play play = new Play("every 0.1 seconds\nshow(\"a\")\nend\non signal \"x\"\nshow([][1])\nend");
        play.tick(4).fine();
        int before = play.said.size();
        assertTrue(before > 0);
        play.run.signal("x");
        play.tick(30);
        assertEquals(before, play.said.size());
        assertEquals(5, play.again().tick(30).run.error().line);
    }

    // ---- Those that want to do harm ----

    @Test
    void nothingRunsForever() {
        for (String source : new String[] {"on start\nwhile true\nend\nend", "function f()\nf()\nend\non start\nf()\nend", "let a = f()\nfunction f()\nwhile true\nend\nend", "on start\nfor i from 1 to 1000000000\nend\nend",
                "function f(n)\nif n > 0\nf(n - 1)\nf(n - 1)\nend\nend\non start\nf(30)\nend", "on start\nwhile true\nshow(1)\nend\nend"}) {
            Play play = new Play(source);
            for (int i = 0; i < 5; i++) assertTrue(play.run.tick(TICK) <= ScriptRun.MAX_STEPS + 5000, source);
            assertNotNull(play.run.error(), source);
            assertTrue(play.said.size() <= ScriptRun.MAX_STEPS / 50, "the level is not asked without end");
        }
        // With a wait it may go on as long as it wants.
        new Play("on start\nwhile true\nwait 0\nend\nend").tick(500).fine();
    }

    @Test
    void nothingFillsTheMemory() {
        for (String source : new String[] {"on start\nlet a = \"aaaaaaaa\"\nwhile true\na = a + a\nend\nend", "on start\nlet a = [1]\nwhile true\na = a + a\nend\nend", "on start\nlet a = []\nwhile true\na = [a, a]\nend\nend",
                "on start\nlet a = []\nwhile true\na = [a]\nend\nend", "on signal \"a\"\nwait 100\nend\nevery 0.1 seconds\nend\non start\nwait 100\nend",
                "let a = []\nlet b = []\nlet c = []\nlet d = []\nevery 0.1 seconds\na = a + [\"" + "x".repeat(200) + "\"]\nb = a\nc = a\nd = a\nend"}) {
            Play play = new Play(source);
            for (int i = 0; i < 3000 && play.run.error() == null; i++) {
                play.run.signal("a");
                play.run.tick(TICK);
                assertTrue(GSON.toJson(play.run.save(1)).length() < 200_000, source);
            }
            assertNotNull(play.run.error(), source);
        }
    }

    @Test
    void theTextItselfHasLimits() {
        assertThrows(ScriptException.class, () -> Program.of("#".repeat(Program.MAX_SOURCE + 1)));
        for (String source : new String[] {"on start\nshow(" + "(".repeat(7000) + "1" + ")".repeat(7000) + ")\nend", "on start\nshow(" + "[".repeat(7000) + "]".repeat(7000) + ")\nend", "on start\n" + "if true\n".repeat(1900) + "end",
                "on start\nlet a = \"" + "x".repeat(5000) + "\"\nend", "on start\nshow([" + "1,".repeat(5000) + "1])\nend", "on start\nlet a = " + "9".repeat(400) + "\nend", numbered("let v# = 1\n", 200),
                "on start\n" + numbered("let v# = 1\n", 60) + "end", numbered("function f#()\nend\n", 100), numbered("on start\nend\n", 100)}) wrong(source);
        // Long rows that are no nesting are fine.
        new Play("on start\nlet a = 1" + " + 1".repeat(2000) + "\nlet b = " + "not ".repeat(500) + "true\nlet c = " + "-".repeat(1000) + "1\nshow(a)\nend").tick(1).fine();
    }

    private static String numbered(String line, int times) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < times; i++) out.append(line.replace("#", "" + i));
        return out.toString();
    }

    /** Pieces of the language in any order: it understands them or says why not, and running them ends. */
    @Test
    void rubbishOnlyMakesMistakes() {
        String[] pieces = {"on start\n", "every 1 seconds\n", "on signal \"a\"\n", "end\n", "\n", "if ", "else ", "while ", "for i in ", "for i from 1 to ", "let a = ", "a = ", "a", "[", "]", "(", ")", ",", "1", "2.5", "\"t\"", "+", "-", "*", "/", "%",
                "==", "<", "and ", "or ", "not ", "true", "nothing", "show(", "length(", "wait ", "send ", "break\n", "continue\n", "return ", "function f(b)\n", "f(", "b", "+=", "#", "\"", "random()", "pick(", "[1, 2]"};
        Random random = new Random(5);
        int good = 0;
        for (int i = 0; i < 60_000; i++) {
            StringBuilder source = new StringBuilder(i % 2 == 0 ? "let a = 1\non start\n" : "");
            for (int n = random.nextInt(12); n >= 0; n--) source.append(pieces[random.nextInt(pieces.length)]);
            if (i % 2 == 0) source.append("\nend");
            try {
                Play play = new Play(source.toString());
                play.tick(2).again().tick(2);
                if (play.run.error() != null) assertFalse(play.run.error().text.contains("had an error"), source.toString());
                good++;
            } catch (ScriptException e) {
                assertTrue(e.line >= 1 && e.line <= source.toString().split("\n", -1).length, source + " " + e.getMessage());
            }
        }
        assertTrue(good > 300, "only " + good + " were understood");
    }

    // ---- Saves ----

    private static final String LONG = """
            let total = 0
            let seen = []

            function add(n, times)
              for i from 1 to times
                wait 0.2 seconds
                total += n
                seen = seen + ["n" + n]
              end
              return n * 100
            end

            on start
              for n in [1, 2, 3]
                show([n, add(n, 2) + add(n, 1), total])
              end
              show("done " + random(1000) + " " + round(time(), 1))
            end

            every 0.7 seconds
              show("every " + total)
            end

            on signal "ask"
              let was = total
              wait 0.5
              show(was + " then " + total + " of " + length(seen))
            end
            """;

    @Test
    void aSaveInAnyMomentChangesNothing() {
        Play whole = new Play(LONG);
        for (int i = 0; i < 120; i++) {
            if (i % 25 == 3) whole.run.signal("ask");
            whole.tick(1);
        }
        whole.fine();
        assertTrue(whole.said.stream().anyMatch(text -> text.startsWith("done")) && whole.said.stream().anyMatch(text -> text.contains(" then ")), whole.said.toString());
        Play cut = new Play(LONG);
        for (int i = 0; i < 120; i++) {
            if (i % 25 == 3) cut.run.signal("ask");
            cut = cut.again();
            cut.tick(1);
            cut = cut.again();
        }
        assertEquals(whole.said, cut.fine().said);
    }

    @Test
    void anotherTextBeginsAnew() {
        Play play = new Play("on start\nshow(\"hello\")\nend").tick(1);
        Play other = new Play(play.source);
        other.run.restore(play.run.save(1), 2);
        assertEquals(List.of("hello"), other.tick(1).said);
        assertEquals(List.of("hello"), play.again().tick(5).said, "but the same one goes on");
    }

    /** A save that somebody edited: every value of it is changed for others, and nothing breaks. */
    @Test
    void damagedSavesDoNoHarm() {
        Play play = new Play(LONG);
        play.tick(4);
        play.run.signal("ask");
        play.tick(4);
        JsonObject good = GSON.toJsonTree(play.run.save(1)).getAsJsonObject();
        Random random = new Random(3);
        String[] texts = {"", "_", "n1;", "n1;n2;", "nNaN;", "n1e999;", "t99999:a", "t-1:", "l1000000:", "l1:".repeat(3000), "yf_", "t3:abcy", "l2:n1;n2;l0:n1;n1;n1;n1;", "p3:Anan1;", "x"};
        for (int i = 0; i < 20_000; i++) {
            JsonObject bad = good.deepCopy();
            for (int n = random.nextInt(3); n >= 0; n--) damage(bad, random, texts);
            Play next = new Play(LONG);
            try {
                next.run.restore(GSON.fromJson(bad, ScriptRun.State.class), 1);
            } catch (com.google.gson.JsonParseException | NumberFormatException e) {
                // SaveStore sets those aside.
                continue;
            }
            next.tick(40);
            if (next.run.error() != null) assertFalse(next.run.error().text.contains("had an error"), bad.toString());
            next.run.save(1);
        }
    }

    private static void damage(JsonElement in, Random random, String[] texts) {
        JsonElement at = in;
        while (true) {
            if (at instanceof JsonObject object) {
                List<String> keys = List.copyOf(object.keySet());
                String key = keys.get(random.nextInt(keys.size()));
                JsonElement value = object.get(key);
                if (value.isJsonPrimitive() || random.nextInt(6) == 0) {
                    object.add(key, other(value, random, texts));
                    return;
                }
                at = value;
            } else if (at instanceof JsonArray array && !array.isEmpty()) {
                int i = random.nextInt(array.size());
                if (random.nextInt(5) == 0) {
                    array.add(array.get(i).deepCopy());
                    return;
                }
                if (array.get(i).isJsonPrimitive()) {
                    array.set(i, other(array.get(i), random, texts));
                    return;
                }
                at = array.get(i);
            } else {
                return;
            }
        }
    }

    private static JsonElement other(JsonElement value, Random random, String[] texts) {
        if (value instanceof JsonPrimitive was && was.isNumber()) return new JsonPrimitive(new Number[] {-1, 0, 1, 2, 5, 17, 60, 1_000_000, Integer.MAX_VALUE, Integer.MIN_VALUE, Double.NaN, Double.POSITIVE_INFINITY}[random.nextInt(12)]);
        if (value instanceof JsonPrimitive was && was.isString()) return new JsonPrimitive(texts[random.nextInt(texts.length)]);
        return com.google.gson.JsonNull.INSTANCE;
    }

    // ---- The component ----

    @Test
    void knowsAndRenamesItsSignals() {
        Script script = new Script();
        script.text = "# open\non signal \"Open, bell\"\n  send \"gate\"\n  show(\"open\")\n  send \"ga\" + \"te\"\nend\n";
        assertEquals(List.of("open", "bell"), script.hears());
        assertEquals(List.of("gate"), script.sends());
        assertTrue(script.program().sendsUnknown());
        script.rename(Map.of("open", "open 2", "gate", "gate \"2\""));
        assertEquals("# open\non signal \"open 2, bell\"\n  send \"gate \\\"2\\\"\"\n  show(\"open\")\n  send \"ga\" + \"te\"\nend\n", script.text);
        assertEquals(List.of("gate \"2\""), script.sends());
        script.text = "on start";
        script.rename(Map.of("open", "x"));
        assertEquals("on start", script.text);
        assertEquals(1, script.mistake().line);
        assertEquals(List.of(), script.hears());
        script.text = null;
        assertNotNull(script.program());
    }

    /** They came later, and a script from before may have used their names. */
    @Test
    void theOnesOfTheStoryLeaveTheirNamesToOldScripts() {
        Play play = new Play("let task = 2\nfunction talk(a)\n  return a * task\nend\non start\n  show(talk(4))\nend\n");
        assertEquals(List.of("8"), play.tick(2).fine().said);
        assertThrows(ScriptException.class, () -> Program.of("let show = 2\n"));
    }
}
