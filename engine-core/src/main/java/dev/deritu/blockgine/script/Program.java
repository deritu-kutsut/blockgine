package dev.deritu.blockgine.script;

import java.util.List;

/** A script that was understood, as a list of small steps. It never changes, so any number of matches may use it. */
public final class Program {
    /** The longest script, in letters. */
    public static final int MAX_SOURCE = 16_000;
    static final int MAX_GLOBALS = 100, MAX_LOCALS = 50, MAX_FUNCTIONS = 64, MAX_HANDLERS = 64;

    enum Op {
        CONST, LOAD, STORE, LOAD_GLOBAL, STORE_GLOBAL, POP, ADD, SUBTRACT, MULTIPLY, DIVIDE, REST, MINUS, NOT, SAME, OTHER, LESS, UP_TO, MORE, FROM, JUMP, JUMP_IF_NOT,
        BOOL, LIST, NEEDS_LIST, INDEX, SET, FOR, CALL, BUILTIN, RETURN, WAIT, SEND
    }

    /** One of {@code function}, {@code on} or {@code every}, or the values at the top. */
    static final class Function {
        final String name;
        int parameters, locals, start, end, stack;

        Function(String name) {
            this.name = name;
        }
    }

    /** When it runs: with one of the signals, every so many seconds, or, without any of them, when the level begins. */
    record Handler(Function function, List<String> signals, double every) {}

    /** A signal in the text of the script, between its quotes. */
    record Spot(int from, int to, String names, boolean sent) {}

    /** A text that is written as a value of one of the {@link Builtin}, for whoever looks for mistakes before it runs. */
    public record Use(Builtin builtin, int value, String text, int line) {}

    /** A move or a turn that is written with plain numbers: how far along x, y and z, or how many degrees. */
    public record Shift(String name, boolean turns, List<Double> amounts) {}

    Op[] ops;
    int[] args, lines, depths;
    Object[] constants;
    Function top;
    List<Function> functions;
    List<Handler> handlers;
    int globals;
    List<Spot> spots;
    List<Use> uses;
    /** Whether it sends signals whose name is only known while it runs. */
    boolean unknown;
    List<Shift> shifts;
    /** Whether it moves or turns things in a way that is only known while it runs. */
    boolean loose;

    Program() {}

    /** Reads a script. Whatever is wrong is a {@link ScriptException} with its line. */
    public static Program of(String source) {
        return new Compiler(source).program();
    }

    /** Whether a word is one of the {@link Builtin}. */
    public static boolean builtin(String word) {
        return Builtin.of(word) != null;
    }

    public List<Use> uses() {
        return uses;
    }

    /** Whether something of it is called anywhere. */
    public boolean calls(Builtin builtin) {
        for (int i = 0; i < ops.length; i++) if (ops[i] == Op.BUILTIN && (args[i] & 0xFF) == builtin.ordinal()) return true;
        return false;
    }

    public boolean sendsUnknown() {
        return unknown;
    }

    public List<Shift> shifts() {
        return shifts;
    }

    public boolean movesUnknown() {
        return loose;
    }

    /** Every text between quotes, but for the names of its signals. */
    public List<String> texts() {
        return java.util.Arrays.stream(constants).filter(String.class::isInstance).map(String.class::cast).toList();
    }

    /** The signals written in it, as they are there. */
    public List<String> signals(boolean sent) {
        return spots.stream().filter(spot -> spot.sent == sent).map(Spot::names).toList();
    }

    /** The same script with other signals. {@code rename} gets what each pair of quotes has and gives what to put there. */
    public String renamed(String source, java.util.function.UnaryOperator<String> rename) {
        StringBuilder out = new StringBuilder(source);
        for (int i = spots.size() - 1; i >= 0; i--) {
            Spot spot = spots.get(i);
            String next = rename.apply(spot.names);
            if (!next.equals(spot.names)) out.replace(spot.from, spot.to, Compiler.quoted(next));
        }
        return out.toString();
    }
}
