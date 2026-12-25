package dev.deritu.blockgine.script;

import dev.deritu.blockgine.script.Program.Function;
import dev.deritu.blockgine.script.Program.Handler;
import dev.deritu.blockgine.script.Program.Op;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * One script of a match. It has no way to anything but its {@link Host}, every step is counted, and everything it keeps has a
 * limit, so whatever its text says it cannot hold the server or fill its memory. When something goes wrong it stops for good, and
 * {@link #error} says why.
 */
public final class ScriptRun {
    /** Steps in one tick. Long texts and lists count as several. */
    public static final int MAX_STEPS = 20_000;
    /** Parts of a script that wait at the same time, functions inside of functions, and signals that came and were not heard yet. */
    static final int MAX_TASKS = 32, MAX_CALLS = 32, MAX_INBOX = 100;
    /** What all variables together may hold between two ticks, as in {@link Values#weight}. */
    static final int MAX_KEPT = 8000;
    /** What it costs to ask the level for something. */
    private static final int LEVEL = 50;
    private static final System.Logger LOG = System.getLogger("Blockgine/Script");

    /** The level, as a script sees it. */
    public interface Host {
        void send(String names);

        /** One of those that need the level. It may throw a {@link ScriptException} without a line. */
        Object call(Builtin builtin, Object[] values);
    }

    private static final class Frame {
        final Function function;
        final Object[] locals, stack;
        int step, top;

        Frame(Function function) {
            this.function = function;
            locals = new Object[function.locals];
            stack = new Object[function.stack];
            step = function.start;
        }

        void push(Object value) {
            stack[top++] = value;
        }

        Object pop() {
            Object value = stack[--top];
            stack[top] = null;
            return value;
        }
    }

    private static final class Task {
        /** Which part of the script it is, or -1 for the values at the top. */
        final int handler;
        final List<Frame> frames = new ArrayList<>();
        double wait;

        Task(int handler) {
            this.handler = handler;
        }
    }

    private final Program program;
    private final Host host;
    private final Object[] globals;
    private final double[] every;
    private final List<Task> tasks = new ArrayList<>();
    private final ArrayDeque<String> inbox = new ArrayDeque<>();
    private long random;
    private double time;
    private boolean begun;
    private int steps;
    private ScriptException error;

    public ScriptRun(Program program, long seed, Host host) {
        this.program = program;
        this.host = host;
        random = seed;
        globals = new Object[program.globals];
        every = program.handlers.stream().mapToDouble(Handler::every).toArray();
    }

    /** Null while all goes well. */
    public ScriptException error() {
        return error;
    }

    /** It is heard in the next tick. {@code name} in small letters. */
    public void signal(String name) {
        if (error != null || program.handlers.stream().noneMatch(handler -> handler.signals() != null && handler.signals().contains(name))) return;
        if (inbox.size() == MAX_INBOX) stop(new ScriptException(1, "Too many signals at the same time"));
        else inbox.add(name);
    }

    /** Runs what is due and returns how many steps it took. */
    public int tick(double seconds) {
        steps = 0;
        if (error != null) return 0;
        time += seconds;
        try {
            List<Task> due = new ArrayList<>();
            if (!begun) {
                begun = true;
                Task top = new Task(-1);
                top.frames.add(new Frame(program.top));
                run(top);
                for (int i = 0; i < every.length; i++) if (program.handlers.get(i).every() == 0 && program.handlers.get(i).signals() == null) due.add(begin(i));
            }
            for (Task task : tasks) if (!due.contains(task) && (task.wait -= seconds) <= 0) due.add(task);
            for (int i = 0; i < every.length; i++) {
                double pace = program.handlers.get(i).every();
                if (pace == 0 || (every[i] -= seconds) > 0) continue;
                every[i] = Math.max(every[i], -pace) + pace;
                int which = i;
                // One that is still busy is not begun again on top.
                if (tasks.stream().noneMatch(task -> task.handler == which)) due.add(begin(i));
            }
            for (String name; (name = inbox.poll()) != null; ) {
                for (int i = 0; i < every.length; i++) {
                    List<String> signals = program.handlers.get(i).signals();
                    if (signals != null && signals.contains(name)) due.add(begin(i));
                }
            }
            for (Task task : due) {
                run(task);
                if (task.frames.isEmpty()) tasks.remove(task);
            }
            keep();
        } catch (ScriptException e) {
            stop(e);
        } catch (RuntimeException e) {
            // Of this engine or of a game, not of the script. The match goes on without it all the same.
            LOG.log(System.Logger.Level.ERROR, "A script failed", e);
            stop(new ScriptException(1, "The script had an error and was stopped"));
        }
        return steps;
    }

    private void stop(ScriptException e) {
        error = e.at(1);
        tasks.clear();
        inbox.clear();
        java.util.Arrays.fill(globals, null);
    }

    private Task begin(int handler) {
        Function function = program.handlers.get(handler).function();
        if (tasks.size() == MAX_TASKS) throw new ScriptException(program.lines[function.start], "Too many parts of the script wait at the same time");
        Task task = new Task(handler);
        task.frames.add(new Frame(function));
        tasks.add(task);
        return task;
    }

    /** What stays until the next tick has to fit in a save. */
    private void keep() {
        long kept = 0;
        for (Object value : globals) kept += Values.weight(value);
        for (Task task : tasks) {
            for (Frame frame : task.frames) {
                kept += 1;
                for (Object value : frame.locals) kept += Values.weight(value);
                for (int i = 0; i < frame.top; i++) kept += Values.weight(frame.stack[i]);
            }
        }
        if (kept > MAX_KEPT) throw new ScriptException(1, "The variables of the script hold too much");
    }

    /** Steps for something that takes longer the larger it is. */
    private void pay(int more) {
        steps += more;
        if (steps > MAX_STEPS) throw ScriptException.of("This goes on for too long without a wait");
    }

    private void run(Task task) {
        int step = 0;
        try {
            while (!task.frames.isEmpty()) {
                Frame frame = task.frames.getLast();
                step = frame.step++;
                pay(1);
                int arg = program.args[step];
                switch (program.ops[step]) {
                    case CONST -> frame.push(program.constants[arg]);
                    case LOAD -> frame.push(frame.locals[arg]);
                    case STORE -> frame.locals[arg] = frame.pop();
                    case LOAD_GLOBAL -> frame.push(globals[arg]);
                    case STORE_GLOBAL -> globals[arg] = frame.pop();
                    case POP -> frame.pop();
                    case ADD -> {
                        Object b = frame.pop(), a = frame.pop();
                        frame.push(add(a, b));
                    }
                    case SUBTRACT, MULTIPLY, DIVIDE, REST -> {
                        double b = Values.number(frame.pop()), a = Values.number(frame.pop());
                        Op op = program.ops[step];
                        if (b == 0 && (op == Op.DIVIDE || op == Op.REST)) throw ScriptException.of("Nothing can be divided by 0");
                        frame.push(Values.finite(op == Op.SUBTRACT ? a - b : op == Op.MULTIPLY ? a * b : op == Op.DIVIDE ? a / b : a - b * Math.floor(a / b)));
                    }
                    case MINUS -> {
                        double a = Values.number(frame.pop());
                        frame.push(arg == 1 ? Values.finite(-a) : a);
                    }
                    case NOT -> frame.push(!Values.bool(frame.pop()));
                    case BOOL -> frame.push(Values.bool(frame.pop()));
                    case SAME, OTHER -> {
                        Object b = frame.pop(), a = frame.pop();
                        pay(Math.min(Values.weight(a), Values.weight(b)) / 8);
                        frame.push(Objects.equals(a, b) == (program.ops[step] == Op.SAME));
                    }
                    case LESS, UP_TO, MORE, FROM -> {
                        double b = Values.number(frame.pop()), a = Values.number(frame.pop());
                        frame.push(switch (program.ops[step]) {
                            case LESS -> a < b;
                            case UP_TO -> a <= b;
                            case MORE -> a > b;
                            default -> a >= b;
                        });
                    }
                    case JUMP -> frame.step = arg;
                    case JUMP_IF_NOT -> {
                        if (!Values.bool(frame.pop())) frame.step = arg;
                    }
                    case LIST -> {
                        Object[] values = new Object[arg];
                        for (int i = arg - 1; i >= 0; i--) values[i] = frame.pop();
                        frame.push(ScriptList.own(values));
                    }
                    case NEEDS_LIST -> Values.list(frame.stack[frame.top - 1]);
                    case INDEX -> {
                        Object index = frame.pop(), from = frame.pop();
                        if (from instanceof String text) frame.push(String.valueOf(text.charAt(place(index, text.length()))));
                        else frame.push(Values.list(from).get(place(index, Values.list(from).size())));
                    }
                    case SET -> set(frame, arg);
                    case FOR -> {
                        double by = Values.number(frame.pop()), to = Values.number(frame.pop()), now = Values.number(frame.pop());
                        if (by == 0) throw ScriptException.of("With step 0 this would never end");
                        frame.push(by > 0 ? now <= to : now >= to);
                    }
                    case CALL -> {
                        Function called = program.functions.get(arg);
                        if (task.frames.size() == MAX_CALLS) throw ScriptException.of("Too many functions inside of others");
                        Frame next = new Frame(called);
                        pay((called.locals + called.stack) / 8);
                        for (int i = called.parameters - 1; i >= 0; i--) next.locals[i] = frame.pop();
                        task.frames.add(next);
                    }
                    case BUILTIN -> {
                        Object[] values = new Object[arg >> 8];
                        for (int i = values.length - 1; i >= 0; i--) values[i] = frame.pop();
                        frame.push(call(Builtin.values()[arg & 0xFF], values));
                    }
                    case RETURN -> {
                        Object value = frame.pop();
                        task.frames.removeLast();
                        if (!task.frames.isEmpty()) task.frames.getLast().push(value);
                    }
                    case WAIT -> {
                        double seconds = Values.number(frame.pop());
                        if (task.handler < 0) throw ScriptException.of("The values at the top of a script cannot wait");
                        if (seconds > 1e6) throw ScriptException.of("This number is not possible");
                        task.wait = Math.max(0, seconds);
                        return;
                    }
                    case SEND -> {
                        pay(LEVEL);
                        host.send(Values.string(frame.pop()));
                    }
                }
            }
        } catch (ScriptException e) {
            throw e.at(program.lines[step]);
        }
    }

    private Object add(Object a, Object b) {
        if (a instanceof Double x && b instanceof Double y) return Values.finite(x + y);
        if (a instanceof ScriptList x && b instanceof ScriptList y) {
            pay((x.weight + y.weight) / 8);
            return x.and(y);
        }
        if (!(a instanceof String) && !(b instanceof String)) throw ScriptException.of("Only numbers, texts and lists can be joined with +");
        pay((Values.weight(a) + Values.weight(b)) / 2);
        return Values.limited(Values.text(a) + Values.text(b));
    }

    /** From the numbers of a script, that begin at 1. */
    private static int place(Object index, int size) {
        double number = Values.number(index);
        if (number != Math.rint(number) || number < 1 || number > size) throw ScriptException.of("There is no number {0} in it, only {1}", Values.text(number), size);
        return (int) number - 1;
    }

    /** The list, where to go in it, and the value are on top of each other. */
    private void set(Frame frame, int path) {
        Object value = frame.pop();
        int[] places = new int[path];
        Object[] raw = new Object[path];
        for (int i = path - 1; i >= 0; i--) raw[i] = frame.pop();
        ScriptList[] lists = new ScriptList[path];
        lists[0] = Values.list(frame.pop());
        for (int i = 0; i < path; i++) {
            places[i] = place(raw[i], lists[i].size());
            if (i + 1 < path) lists[i + 1] = Values.list(lists[i].get(places[i]));
        }
        for (int i = path - 1; i >= 0; i--) {
            pay(lists[i].size() / 8);
            value = lists[i].with(places[i], value);
        }
        frame.push(value);
    }

    private double random() {
        // SplitMix64: one number is all it has to remember.
        long z = random += 0x9E3779B97F4A7C15L;
        z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L;
        z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
        return ((z ^ z >>> 31) >>> 11) * 0x1.0p-53;
    }

    private Object call(Builtin builtin, Object[] values) {
        if (builtin.needsLevel()) {
            pay(LEVEL);
            return host.call(builtin, values);
        }
        Object first = values.length == 0 ? null : values[0];
        return switch (builtin) {
            case LENGTH -> (double) (first instanceof String text ? text.length() : Values.list(first).size());
            case ROUND -> {
                double places = values.length < 2 ? 0 : Values.number(values[1]);
                if (places < 0 || places > 6) throw ScriptException.of("This number is not possible");
                double scale = Math.pow(10, Math.rint(places));
                yield Values.finite(Math.floor(Values.finite(Values.number(first) * scale) + 0.5) / scale);
            }
            case FLOOR -> Values.finite(Math.floor(Values.number(first)));
            case CEIL -> Values.finite(Math.ceil(Values.number(first)));
            case ABS -> Math.abs(Values.number(first));
            case SQRT -> Values.finite(Math.sqrt(Values.number(first)));
            case SIN -> Values.finite(Math.sin(Math.toRadians(Values.number(first))));
            case COS -> Values.finite(Math.cos(Math.toRadians(Values.number(first))));
            case MIN, MAX -> {
                double best = Values.number(first);
                for (Object value : values) best = builtin == Builtin.MIN ? Math.min(best, Values.number(value)) : Math.max(best, Values.number(value));
                yield best;
            }
            case RANDOM -> {
                if (values.length == 0) yield random();
                double from = values.length == 1 ? 1 : Values.number(first), to = Values.number(values[values.length - 1]);
                if (Math.abs(from) > 1e9 || Math.abs(to) > 1e9) throw ScriptException.of("This number is not possible");
                from = Math.ceil(from);
                to = Math.floor(to);
                if (to < from) throw ScriptException.of("There is no whole number between those two");
                yield from + Math.floor(random() * (to - from + 1));
            }
            case PICK -> {
                ScriptList list = Values.list(first);
                yield list.size() == 0 ? null : list.get((int) (random() * list.size()));
            }
            case TEXT -> {
                pay(Values.weight(first) / 2);
                yield Values.text(first);
            }
            case NUMBER -> {
                if (first instanceof Double) yield first;
                String text = Values.string(first).strip();
                yield text.matches("[+-]?\\d{1,15}(\\.\\d{1,15})?") ? (Object) Values.finite(Double.parseDouble(text)) : null;
            }
            case CONTAINS -> {
                pay(Values.weight(first) / 8);
                if (first instanceof String text) yield text.toLowerCase(Locale.ROOT).contains(Values.string(values[1]).toLowerCase(Locale.ROOT));
                ScriptList list = Values.list(first);
                boolean found = false;
                for (int i = 0; i < list.size() && !found; i++) found = Objects.equals(list.get(i), values[1]);
                yield found;
            }
            case REMOVE -> {
                ScriptList list = Values.list(first);
                pay(list.size() / 8);
                yield list.without(place(values[1], list.size()));
            }
            case TIME -> time;
            default -> throw new IllegalStateException(builtin.name());
        };
    }

    // ---- A level that goes on ----

    /** How it is between two ticks. Values are in the text of {@link Values#save}. */
    public record State(int source, boolean begun, double time, long random, String globals, List<Double> every, List<String> inbox, List<Waiting> waiting, Failed failed) {
        public record Waiting(int handler, double seconds, List<Call> calls) {}

        /** {@code step}: where it goes on. {@code values}: its variables and what it was counting. */
        public record Call(int function, int step, String values) {}

        public record Failed(int line, String text, List<String> values) {}
    }

    /** {@code source} is a number of the text of the script, which has to be the same to go on. */
    public State save(int source) {
        List<State.Waiting> waiting = new ArrayList<>();
        for (Task task : tasks) {
            List<State.Call> calls = new ArrayList<>();
            for (Frame frame : task.frames) {
                Object[] values = java.util.Arrays.copyOf(frame.locals, frame.locals.length + frame.top);
                System.arraycopy(frame.stack, 0, values, frame.locals.length, frame.top);
                calls.add(new State.Call(program.functions.indexOf(frame.function), frame.step, Values.save(values)));
            }
            waiting.add(new State.Waiting(task.handler, task.wait, calls));
        }
        State.Failed failed = error == null ? null : new State.Failed(error.line, error.text, java.util.Arrays.stream(error.values).map(String::valueOf).toList());
        return new State(source, begun, time, random, Values.save(globals), java.util.Arrays.stream(every).boxed().toList(), List.copyOf(inbox), waiting, failed);
    }

    /**
     * Goes on from there, before the first tick. The file may have been edited: what cannot come from this script is left out, a
     * part that waits as a whole.
     */
    public void restore(State state, int source) {
        // Another script begins anew.
        if (state == null || state.source != source) return;
        begun = state.begun;
        time = Double.isFinite(state.time) ? Math.max(0, state.time) : 0;
        random = state.random;
        Object[] read = Values.read(state.globals, globals.length);
        if (read != null) System.arraycopy(read, 0, globals, 0, read.length);
        if (state.every != null) {
            for (int i = 0; i < every.length && i < state.every.size(); i++) {
                Double left = state.every.get(i);
                if (left != null && Double.isFinite(left)) every[i] = Math.clamp(left, 0, program.handlers.get(i).every());
            }
        }
        if (state.inbox != null) state.inbox.stream().filter(Objects::nonNull).limit(MAX_INBOX).forEach(this::signal);
        if (state.waiting != null) for (State.Waiting was : state.waiting) {
            Task task = was == null || tasks.size() == MAX_TASKS ? null : task(was);
            if (task != null) tasks.add(task);
        }
        if (state.failed != null && state.failed.text != null) {
            List<String> values = state.failed.values == null ? List.of() : state.failed.values;
            stop(new ScriptException(Math.clamp(state.failed.line, 1, Program.MAX_SOURCE), cut(state.failed.text), values.stream().limit(4).map(value -> (Object) cut(String.valueOf(value))).toArray()));
        }
        try {
            keep();
        } catch (ScriptException e) {
            stop(e);
        }
    }

    private static String cut(String text) {
        return text.substring(0, Math.min(200, text.length()));
    }

    /** A part of the script that waits, or null when it could not be there. */
    private Task task(State.Waiting was) {
        if (was.handler < 0 || was.handler >= program.handlers.size() || was.calls == null || was.calls.isEmpty() || was.calls.size() > MAX_CALLS || !Double.isFinite(was.seconds)) return null;
        Task task = new Task(was.handler);
        task.wait = Math.clamp(was.seconds, 0, 1e6);
        Function expected = program.handlers.get(was.handler).function();
        for (int i = 0; i < was.calls.size(); i++) {
            State.Call call = was.calls.get(i);
            if (call == null || call.function < 0 || call.function >= program.functions.size() || program.functions.get(call.function) != expected) return null;
            if (call.step <= expected.start || call.step >= expected.end) return null;
            // Only the last one waits, and the others wait for the next one.
            boolean last = i == was.calls.size() - 1;
            if (program.ops[call.step - 1] != (last ? Op.WAIT : Op.CALL)) return null;
            Frame frame = new Frame(expected);
            frame.step = call.step;
            // What the call gives back is not there yet.
            frame.top = program.depths[call.step] - (last ? 0 : 1);
            Object[] values = Values.read(call.values, frame.locals.length + frame.top);
            if (values == null) return null;
            System.arraycopy(values, 0, frame.locals, 0, frame.locals.length);
            System.arraycopy(values, frame.locals.length, frame.stack, 0, frame.top);
            task.frames.add(frame);
            if (!last) expected = program.functions.get(program.args[call.step - 1]);
        }
        return task;
    }
}
