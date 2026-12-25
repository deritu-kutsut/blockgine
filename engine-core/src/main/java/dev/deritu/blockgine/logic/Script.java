package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.script.Program;
import dev.deritu.blockgine.script.ScriptException;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** Rules in the small language of {@code docs/SCRIPTING.md}. Only the server runs them, and they can do nothing outside of the level. */
public final class Script extends Component implements SignalUser {
    /** More of them in one level are refused. */
    public static final int MAX = 64;

    /** What a new one says, to be changed. */
    public static final String EXAMPLE = """
            on start
              wait 1 second
              show("Hello, " + players()[1])
            end
            """;

    public String text = "";

    /** The last text that was read, and what came of it: a {@link Program} or a {@link ScriptException}. */
    private transient String known;
    private transient Object read;

    private Object read() {
        String now = text == null ? "" : text;
        if (now.equals(known)) return read;
        try {
            read = Program.of(now);
        } catch (ScriptException e) {
            read = e;
        }
        known = now;
        return read;
    }

    /** Null when the text has a mistake. */
    public Program program() {
        return read() instanceof Program program ? program : null;
    }

    /** The first mistake of the text, or null. */
    public ScriptException mistake() {
        return read() instanceof ScriptException mistake ? mistake : null;
    }

    /** The entity that a name in this script means, or null. As in a {@link Teleporter}, one of its own group first. */
    public Entity named(String name) {
        return Teleporter.find(entity(), name, false);
    }

    private List<String> names(boolean sent) {
        Program program = program();
        return program == null ? List.of() : program.signals(sent).stream().flatMap(names -> SignalUser.names(names).stream()).distinct().toList();
    }

    @Override
    public List<String> sends() {
        return names(true);
    }

    @Override
    public List<String> hears() {
        return names(false);
    }

    /** Only the names in quotes right after {@code send} and {@code on signal}. */
    @Override
    public void rename(Map<String, String> names) {
        Program program = program();
        if (program != null && Stream.concat(sends().stream(), hears().stream()).anyMatch(names::containsKey)) text = program.renamed(text, old -> SignalUser.renamed(old, names));
    }
}
