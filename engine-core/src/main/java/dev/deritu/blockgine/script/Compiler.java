package dev.deritu.blockgine.script;

import dev.deritu.blockgine.script.Program.Function;
import dev.deritu.blockgine.script.Program.Op;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reads the text of a script once, from the beginning to the end, and writes its steps on the way. */
final class Compiler {
    private static final int MAX_NESTING = 40, MAX_VALUES = 200;
    private static final Set<String> KEYWORDS = Set.of("let", "on", "every", "function", "end", "if", "else", "while", "for", "in", "from", "to", "step", "break", "continue", "return", "wait",
            "send", "and", "or", "not", "true", "false", "nothing");
    private static final Set<String> OPENERS = Set.of("on", "every", "function", "if", "while", "for");
    private static final String[] SYMBOLS = {"==", "!=", "<=", ">=", "+=", "-=", "=", "<", ">", "+", "-", "*", "/", "%", "(", ")", "[", "]", ","};

    private enum Kind {LINE, NAME, WORD, NUMBER, TEXT, SYMBOL, END}

    private record Token(Kind kind, String text, double number, int line, int from, int to) {
        boolean is(String wanted) {
            return (kind == Kind.WORD || kind == Kind.SYMBOL) && text.equals(wanted);
        }
    }

    private static final class Loop {
        final List<Integer> breaks = new ArrayList<>(), continues = new ArrayList<>();
    }

    private final List<Token> tokens = new ArrayList<>();
    private int at, nesting;
    private final Map<String, Integer> globals = new HashMap<>();
    private final Map<String, Function> functions = new HashMap<>();
    private final List<Function> numbered = new ArrayList<>();
    private final Program program = new Program();

    private Op[] ops = new Op[256];
    private int[] args = new int[256], lines = new int[256], depths = new int[256];
    private int count, depth;
    private final List<Object> constants = new ArrayList<>();
    private final Map<Object, Integer> known = new HashMap<>();

    private Function function;
    /** The names of the variables of the function, at the place that each one has. Those that the script does not see have none. */
    private final List<String> locals = new ArrayList<>();
    private final List<Loop> loops = new ArrayList<>();

    Compiler(String source) {
        if (source.length() > Program.MAX_SOURCE) throw new ScriptException(1, "A script has at most {0} letters", Program.MAX_SOURCE);
        split(source);
    }

    // ---- Words ----

    private void split(String source) {
        int line = 1, open = 0;
        for (int i = 0; i < source.length(); ) {
            char c = source.charAt(i);
            int from = i;
            if (c == '\n') {
                // Inside of brackets a line may go on in the next one.
                if (open == 0) tokens.add(new Token(Kind.LINE, "", 0, line, i, i + 1));
                line++;
                i++;
            } else if (c == '#') {
                while (i < source.length() && source.charAt(i) != '\n') i++;
            } else if (Character.isWhitespace(c)) {
                i++;
            } else if (c == '"') {
                i = text(source, i, line);
            } else if (c >= '0' && c <= '9') {
                while (i < source.length() && (digit(source.charAt(i)) || source.charAt(i) == '.' && i + 1 < source.length() && digit(source.charAt(i + 1)))) i++;
                try {
                    if (i < source.length() && letter(source.charAt(i))) throw new NumberFormatException();
                    tokens.add(new Token(Kind.NUMBER, source.substring(from, i), Values.finite(Double.parseDouble(source.substring(from, i))), line, from, i));
                } catch (NumberFormatException | ScriptException e) {
                    throw new ScriptException(line, "This number is not possible");
                }
            } else if (letter(c)) {
                while (i < source.length() && (letter(source.charAt(i)) || digit(source.charAt(i)))) i++;
                String word = source.substring(from, i);
                tokens.add(new Token(KEYWORDS.contains(word) ? Kind.WORD : Kind.NAME, word, 0, line, from, i));
            } else {
                String symbol = Arrays.stream(SYMBOLS).filter(each -> source.startsWith(each, from)).findFirst().orElse(null);
                if (symbol == null) throw new ScriptException(line, "{0} means nothing here", source.substring(i, source.offsetByCodePoints(i, 1)));
                if (symbol.equals("(") || symbol.equals("[")) open++;
                if (symbol.equals(")") || symbol.equals("]")) open = Math.max(0, open - 1);
                i += symbol.length();
                tokens.add(new Token(Kind.SYMBOL, symbol, 0, line, from, i));
            }
        }
        tokens.add(new Token(Kind.LINE, "", 0, line, source.length(), source.length()));
        tokens.add(new Token(Kind.END, "", 0, line, source.length(), source.length()));
    }

    private int text(String source, int from, int line) {
        StringBuilder out = new StringBuilder();
        for (int i = from + 1; i < source.length() && source.charAt(i) != '\n'; i++) {
            char c = source.charAt(i);
            if (c == '"') {
                if (out.length() > Values.MAX_TEXT) throw new ScriptException(line, "A text has at most {0} letters", Values.MAX_TEXT);
                tokens.add(new Token(Kind.TEXT, out.toString(), 0, line, from, i + 1));
                return i + 1;
            }
            if (c == '\\' && i + 1 < source.length() && "\"\\n".indexOf(source.charAt(i + 1)) >= 0) c = source.charAt(++i) == 'n' ? '\n' : source.charAt(i);
            out.append(c);
        }
        throw new ScriptException(line, "This text has no quotes at its end");
    }

    static String quoted(String text) {
        return '"' + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + '"';
    }

    private static boolean letter(char c) {
        return c == '_' || Character.isLetter(c);
    }

    private static boolean digit(char c) {
        return c >= '0' && c <= '9';
    }

    private Token now() {
        return tokens.get(at);
    }

    private boolean take(String text) {
        if (!now().is(text)) return false;
        at++;
        return true;
    }

    private void need(String text) {
        if (!take(text)) throw expected(text);
    }

    private ScriptException expected(String text) {
        Token found = now();
        if (found.kind == Kind.LINE || found.kind == Kind.END) return wrong("{0} is missing here", text);
        return wrong("{0} is missing before {1}", text, found.kind == Kind.TEXT ? quoted(found.text) : found.text);
    }

    private ScriptException wrong(String text, Object... values) {
        return new ScriptException(now().line, text, values);
    }

    private String name() {
        Token found = now();
        if (found.kind == Kind.WORD) throw wrong("{0} is a word of the language, so it cannot be a name", found.text);
        if (found.kind != Kind.NAME) throw wrong("A name is missing here");
        at++;
        return found.text;
    }

    private void line() {
        if (now().kind != Kind.LINE) throw wrong("{0} means nothing here", now().kind == Kind.TEXT ? quoted(now().text) : now().text);
        at++;
    }

    // ---- The whole ----

    Program program() {
        List<Program.Handler> handlers = new ArrayList<>();
        program.spots = new ArrayList<>();
        program.uses = new ArrayList<>();
        program.shifts = new ArrayList<>();
        program.top = new Function("");
        numbered.add(program.top);
        announce();
        // What is at the top goes last, because its steps have to be together.
        List<Integer> lets = new ArrayList<>();
        while (now().kind != Kind.END) {
            if (now().kind == Kind.LINE) {
                at++;
            } else if (now().is("let")) {
                lets.add(at);
                while (now().kind != Kind.LINE) at++;
            } else if (now().is("function")) {
                at++;
                Function made = functions.get(name());
                begin(made);
                need("(");
                while (!take(")")) {
                    if (!locals.isEmpty()) need(",");
                    declare(name());
                }
                line();
                body();
                finish();
            } else if (now().is("on") || now().is("every")) {
                if (handlers.size() == Program.MAX_HANDLERS) throw wrong("A script has at most {0} parts that begin with on or every", Program.MAX_HANDLERS);
                handlers.add(handler());
            } else if (now().is("end")) {
                throw wrong("This end closes nothing");
            } else {
                throw wrong("Outside of on, every and function there is only let");
            }
        }
        begin(program.top);
        for (int let : lets) {
            at = let + 1;
            int place = globals.get(name());
            need("=");
            expression();
            line();
            emit(Op.STORE_GLOBAL, place, -1);
        }
        finish();
        program.ops = Arrays.copyOf(ops, count);
        program.args = Arrays.copyOf(args, count);
        program.lines = Arrays.copyOf(lines, count);
        program.depths = Arrays.copyOf(depths, count);
        program.constants = constants.toArray();
        program.functions = List.copyOf(numbered);
        program.handlers = List.copyOf(handlers);
        program.globals = globals.size();
        program.spots.sort(java.util.Comparator.comparingInt(Program.Spot::from));
        program.uses = List.copyOf(program.uses);
        program.shifts = List.copyOf(program.shifts);
        return program;
    }

    /** Finds the variables and the functions of the whole script, that may be used before they are written. */
    private void announce() {
        int deep = 0;
        for (int i = 0; i < tokens.size() - 1; i++) {
            if (i > 0 && tokens.get(i - 1).kind != Kind.LINE) continue;
            Token first = tokens.get(i);
            at = i + 1;
            if (deep == 0 && first.is("let")) {
                String name = fresh(name());
                if (globals.size() == Program.MAX_GLOBALS) throw wrong("Too many variables");
                globals.put(name, globals.size());
            } else if (deep == 0 && first.is("function")) {
                Function made = new Function(fresh(name()));
                if (functions.size() == Program.MAX_FUNCTIONS) throw wrong("A script has at most {0} functions", Program.MAX_FUNCTIONS);
                need("(");
                for (; now().kind != Kind.LINE && !now().is(")"); at++) if (now().kind == Kind.NAME) made.parameters++;
                functions.put(made.name, made);
                numbered.add(made);
            }
            if (first.kind == Kind.WORD && OPENERS.contains(first.text)) deep++;
            else if (first.is("end")) deep = Math.max(0, deep - 1);
        }
        at = 0;
    }

    private String fresh(String name) {
        Builtin builtin = Builtin.of(name);
        if (globals.containsKey(name) || functions.containsKey(name) || builtin != null && !builtin.mayBeOwn() || locals.contains(name)) throw new ScriptException(tokens.get(at - 1).line, "There is already something called {0}", name);
        return name;
    }

    private Program.Handler handler() {
        List<String> signals = null;
        double every = 0;
        if (take("every")) {
            Token number = now();
            if (number.kind != Kind.NUMBER) throw wrong("After every there is a number, such as every 2 seconds");
            if (number.number < 0.1 || number.number > 3600) throw wrong("Every has from 0.1 to 3600 seconds");
            every = number.number;
            at++;
            seconds();
        } else {
            at++;
            Token what = now();
            if (what.kind != Kind.NAME || !what.text.equals("start") && !what.text.equals("signal")) throw wrong("After on there is start, or signal and its name");
            at++;
            if (what.text.equals("signal")) {
                if (now().kind != Kind.TEXT) throw wrong("The name of the signal goes in quotes");
                signals = dev.deritu.blockgine.logic.SignalUser.names(now().text);
                if (signals.isEmpty()) throw wrong("The name of the signal goes in quotes");
                program.spots.add(new Program.Spot(now().from, now().to, now().text, false));
                at++;
            }
        }
        Function made = new Function("");
        numbered.add(made);
        begin(made);
        line();
        body();
        finish();
        return new Program.Handler(made, signals, every);
    }

    private void seconds() {
        if (now().kind == Kind.NAME && (now().text.equals("seconds") || now().text.equals("second"))) at++;
    }

    private void begin(Function made) {
        function = made;
        made.start = count;
        locals.clear();
        depth = 0;
    }

    private void finish() {
        emit(Op.CONST, constant(null), 1);
        emit(Op.RETURN, 0, -1);
        function.end = count;
    }

    // ---- Lines ----

    /** Everything up to the {@code end} that belongs to what was opened. */
    private void body() {
        int from = tokens.get(at - 1).line;
        block();
        if (!take("end")) throw new ScriptException(from, "What begins here has no end");
        line();
    }

    /** Lines up to an {@code end} or an {@code else}. Its variables are forgotten after it. */
    private void block() {
        if (++nesting > MAX_NESTING) throw wrong("Too many things inside of others");
        int before = locals.size();
        while (!now().is("end") && !now().is("else") && now().kind != Kind.END) {
            if (now().kind == Kind.LINE) at++;
            else statement();
        }
        locals.subList(before, locals.size()).clear();
        nesting--;
    }

    private int declare(String name) {
        if (name != null) fresh(name);
        if (locals.size() == Program.MAX_LOCALS) throw wrong("Too many variables");
        locals.add(name);
        function.locals = Math.max(function.locals, locals.size());
        return locals.size() - 1;
    }

    private void statement() {
        Token first = now();
        at++;
        if (first.kind == Kind.NAME) {
            named(first);
            line();
            return;
        }
        switch (first.kind == Kind.WORD ? first.text : "") {
            case "let" -> {
                String name = name();
                need("=");
                expression();
                emit(Op.STORE, declare(name), -1);
                line();
            }
            case "if" -> {
                List<Integer> ends = new ArrayList<>();
                int from = first.line;
                boolean last = false;
                while (true) {
                    int skip = -1;
                    if (!last) {
                        expression();
                        skip = jump(Op.JUMP_IF_NOT, -1);
                    }
                    line();
                    block();
                    boolean more = now().is("else") && !last;
                    if (more) ends.add(jump(Op.JUMP, 0));
                    if (skip >= 0) land(skip);
                    if (!more) break;
                    at++;
                    last = !take("if");
                }
                if (now().is("else")) throw wrong("There is nothing after the last else");
                if (!take("end")) throw new ScriptException(from, "What begins here has no end");
                ends.forEach(this::land);
                line();
            }
            case "while" -> {
                int top = count;
                expression();
                int out = jump(Op.JUMP_IF_NOT, -1);
                line();
                Loop loop = new Loop();
                loops.add(loop);
                body();
                loops.removeLast();
                loop.continues.forEach(step -> args[step] = top);
                emit(Op.JUMP, top, 0);
                land(out);
                loop.breaks.forEach(this::land);
            }
            case "for" -> loop();
            case "break", "continue" -> {
                if (loops.isEmpty()) throw new ScriptException(first.line, "{0} is only for while and for", first.text);
                (first.text.equals("break") ? loops.getLast().breaks : loops.getLast().continues).add(jump(Op.JUMP, 0));
                line();
            }
            case "return" -> {
                if (now().kind == Kind.LINE) emit(Op.CONST, constant(null), 1);
                else expression();
                emit(Op.RETURN, 0, -1);
                line();
            }
            case "wait" -> {
                expression();
                seconds();
                emit(Op.WAIT, 0, -1);
                line();
            }
            case "send" -> {
                Token name = now();
                boolean plain = name.kind == Kind.TEXT && tokens.get(at + 1).kind == Kind.LINE;
                if (plain && dev.deritu.blockgine.logic.SignalUser.names(name.text).isEmpty()) throw wrong("The name of the signal goes in quotes");
                if (plain) program.spots.add(new Program.Spot(name.from, name.to, name.text, true));
                else program.unknown = true;
                expression();
                emit(Op.SEND, 0, -1);
                line();
            }
            case "on", "every", "function" -> throw new ScriptException(first.line, "{0} cannot be inside of another part. Is an end missing before?", first.text);
            default -> throw new ScriptException(first.line, "{0} means nothing here", first.kind == Kind.TEXT ? quoted(first.text) : first.text);
        }
    }

    private void loop() {
        String name = name();
        int before = locals.size();
        Loop loop = new Loop();
        int top, out, own, index;
        if (take("in")) {
            expression();
            emit(Op.NEEDS_LIST, 0, 0);
            int list = declare(null);
            emit(Op.STORE, list, -1);
            index = declare(null);
            emit(Op.CONST, constant(1.0), 1);
            emit(Op.STORE, index, -1);
            own = declare(name);
            top = count;
            emit(Op.LOAD, index, 1);
            emit(Op.LOAD, list, 1);
            emit(Op.BUILTIN, Builtin.LENGTH.ordinal() | 1 << 8, 0);
            emit(Op.UP_TO, 0, -1);
            out = jump(Op.JUMP_IF_NOT, -1);
            emit(Op.LOAD, list, 1);
            emit(Op.LOAD, index, 1);
            emit(Op.INDEX, 0, -1);
            emit(Op.STORE, own, -1);
            line();
            loops.add(loop);
            body();
            loops.removeLast();
            loop.continues.forEach(this::land);
            emit(Op.LOAD, index, 1);
            emit(Op.CONST, constant(1.0), 1);
        } else {
            if (!take("from")) throw expected("in");
            expression();
            index = declare(null);
            emit(Op.STORE, index, -1);
            need("to");
            expression();
            int limit = declare(null);
            emit(Op.STORE, limit, -1);
            if (take("step")) expression();
            else emit(Op.CONST, constant(1.0), 1);
            int step = declare(null);
            emit(Op.STORE, step, -1);
            // The loop counts apart, so whatever is done with its variable changes nothing.
            own = declare(name);
            top = count;
            emit(Op.LOAD, index, 1);
            emit(Op.LOAD, limit, 1);
            emit(Op.LOAD, step, 1);
            emit(Op.FOR, 0, -2);
            out = jump(Op.JUMP_IF_NOT, -1);
            emit(Op.LOAD, index, 1);
            emit(Op.STORE, own, -1);
            line();
            loops.add(loop);
            body();
            loops.removeLast();
            loop.continues.forEach(this::land);
            emit(Op.LOAD, index, 1);
            emit(Op.LOAD, step, 1);
        }
        emit(Op.ADD, 0, -1);
        emit(Op.STORE, index, -1);
        emit(Op.JUMP, top, 0);
        land(out);
        loop.breaks.forEach(this::land);
        locals.subList(before, locals.size()).clear();
    }

    /** A line that begins with a name: something that is called or a variable that changes. */
    private void named(Token first) {
        if (now().is("(")) {
            call(first);
            emit(Op.POP, 0, -1);
            return;
        }
        if (now().is("+=") || now().is("-=")) {
            Op op = now().is("+=") ? Op.ADD : Op.SUBTRACT;
            at++;
            variable(first, false);
            expression();
            emit(op, 0, -1);
            variable(first, true);
            return;
        }
        int path = 0;
        if (now().is("[")) variable(first, false);
        while (take("[")) {
            if (++path > ScriptList.MAX_DEPTH) throw wrong("Too many things inside of others");
            expression();
            need("]");
        }
        need("=");
        if (path == 0) check(first);
        expression();
        if (path > 0) emit(Op.SET, path, -path - 1);
        variable(first, true);
    }

    private void check(Token name) {
        if (locals.contains(name.text) || globals.containsKey(name.text)) return;
        if (functions.containsKey(name.text) || Builtin.of(name.text) != null) throw new ScriptException(name.line, "{0} is a function, so it needs ( and ) after it", name.text);
        throw new ScriptException(name.line, "There is no variable {0}. The first time it needs let", name.text);
    }

    private void variable(Token name, boolean store) {
        check(name);
        int local = locals.lastIndexOf(name.text);
        if (local >= 0) emit(store ? Op.STORE : Op.LOAD, local, store ? -1 : 1);
        else emit(store ? Op.STORE_GLOBAL : Op.LOAD_GLOBAL, globals.get(name.text), store ? -1 : 1);
    }

    // ---- Values ----

    private void expression() {
        if (++nesting > MAX_NESTING) throw wrong("Too many things inside of others");
        both();
        while (take("or")) {
            int right = jump(Op.JUMP_IF_NOT, -1);
            emit(Op.CONST, constant(true), 1);
            int done = jump(Op.JUMP, 0);
            depth--;
            land(right);
            both();
            emit(Op.BOOL, 0, 0);
            land(done);
        }
        nesting--;
    }

    private void both() {
        negation();
        while (take("and")) {
            int no = jump(Op.JUMP_IF_NOT, -1);
            negation();
            emit(Op.BOOL, 0, 0);
            int done = jump(Op.JUMP, 0);
            depth--;
            land(no);
            emit(Op.CONST, constant(false), 1);
            land(done);
        }
    }

    private void negation() {
        boolean not = false, any = false;
        while (take("not")) {
            not = !not;
            any = true;
        }
        comparison();
        if (any) emit(not ? Op.NOT : Op.BOOL, 0, 0);
    }

    private void comparison() {
        sum();
        Op op = switch (now().kind == Kind.SYMBOL ? now().text : "") {
            case "==" -> Op.SAME;
            case "!=" -> Op.OTHER;
            case "<" -> Op.LESS;
            case "<=" -> Op.UP_TO;
            case ">" -> Op.MORE;
            case ">=" -> Op.FROM;
            case "=" -> throw wrong("Two values are compared with ==");
            default -> null;
        };
        if (op == null) return;
        at++;
        sum();
        emit(op, 0, -1);
    }

    private void sum() {
        product();
        while (now().is("+") || now().is("-")) {
            Op op = now().is("+") ? Op.ADD : Op.SUBTRACT;
            at++;
            product();
            emit(op, 0, -1);
        }
    }

    private void product() {
        sign();
        while (now().is("*") || now().is("/") || now().is("%")) {
            Op op = now().is("*") ? Op.MULTIPLY : now().is("/") ? Op.DIVIDE : Op.REST;
            at++;
            sign();
            emit(op, 0, -1);
        }
    }

    private void sign() {
        boolean minus = false, any = false;
        while (take("-")) {
            minus = !minus;
            any = true;
        }
        single();
        if (any) emit(Op.MINUS, minus ? 1 : 0, 0);
    }

    private void single() {
        Token first = now();
        at++;
        switch (first.kind) {
            case NUMBER -> emit(Op.CONST, constant(first.number), 1);
            case TEXT -> emit(Op.CONST, constant(first.text), 1);
            case NAME -> {
                if (now().is("(")) call(first);
                else variable(first, false);
            }
            default -> {
                switch (first.kind == Kind.LINE || first.kind == Kind.END ? "" : first.text) {
                    case "true" -> emit(Op.CONST, constant(true), 1);
                    case "false" -> emit(Op.CONST, constant(false), 1);
                    case "nothing" -> emit(Op.CONST, constant(null), 1);
                    case "(" -> {
                        expression();
                        need(")");
                    }
                    case "[" -> {
                        int size = values("]", null);
                        emit(Op.LIST, size, 1 - size);
                    }
                    default -> {
                        at--;
                        throw first.kind == Kind.LINE || first.kind == Kind.END ? wrong("A value is missing here") : wrong("A value is missing before {0}", first.text);
                    }
                }
            }
        }
        while (take("[")) {
            expression();
            need("]");
            emit(Op.INDEX, 0, -1);
        }
    }

    /** Values with commas between them, up to a bracket. */
    private int values(String end, Builtin of) {
        int size = 0;
        while (!take(end)) {
            if (size > 0 && !take(",")) throw expected(end);
            if (++size > MAX_VALUES) throw wrong("Too many values in one place");
            Token first = now(), next = tokens.get(Math.min(at + 1, tokens.size() - 1));
            if (of != null && first.kind == Kind.TEXT && (next.is(",") || next.is(end))) program.uses.add(new Program.Use(of, size - 1, first.text, first.line));
            expression();
        }
        return size;
    }

    private void call(Token name) {
        need("(");
        Function own = functions.get(name.text);
        Builtin builtin = own == null ? Builtin.of(name.text) : null;
        if (own == null && builtin == null) throw new ScriptException(name.line, "There is no function {0}", name.text);
        int first = count, size = values(")", builtin);
        if (own != null ? size != own.parameters : size < builtin.least || size > builtin.most) {
            throw new ScriptException(name.line, "{0} takes {1} values", name.text, own != null ? own.parameters : builtin.least == builtin.most ? builtin.least : builtin.least + "-" + builtin.most);
        }
        if (builtin == Builtin.MOVE || builtin == Builtin.TURN) shift(builtin, first);
        lineOf = name.line;
        if (own != null) emit(Op.CALL, numbered.indexOf(own), 1 - size);
        else emit(Op.BUILTIN, builtin.ordinal() | size << 8, 1 - size);
        lineOf = 0;
    }

    /** Writes down a move whose values are all there, for whoever looks at the level without playing it. */
    private void shift(Builtin builtin, int first) {
        List<Object> values = new ArrayList<>();
        boolean plain = true;
        for (int i = first; i < count; i++) {
            if (ops[i] == Op.CONST) values.add(constants.get(args[i]));
            else if (ops[i] == Op.MINUS && values.getLast() instanceof Double number) values.set(values.size() - 1, args[i] == 1 ? -number : number);
            else plain = false;
        }
        int amounts = builtin == Builtin.MOVE ? 3 : 1;
        if (plain && values.getFirst() instanceof String name && values.subList(1, 1 + amounts).stream().allMatch(Double.class::isInstance)) {
            program.shifts.add(new Program.Shift(name, builtin == Builtin.TURN, values.subList(1, 1 + amounts).stream().map(Double.class::cast).toList()));
        } else {
            program.loose = true;
        }
    }

    // ---- Steps ----

    private int lineOf;

    private int constant(Object value) {
        return known.computeIfAbsent(value == null ? this : value, key -> {
            constants.add(value);
            return constants.size() - 1;
        });
    }

    private void emit(Op op, int arg, int change) {
        if (count == ops.length) {
            ops = Arrays.copyOf(ops, count * 2);
            args = Arrays.copyOf(args, count * 2);
            lines = Arrays.copyOf(lines, count * 2);
            depths = Arrays.copyOf(depths, count * 2);
        }
        ops[count] = op;
        args[count] = arg;
        lines[count] = lineOf > 0 ? lineOf : tokens.get(Math.max(0, at - 1)).line;
        depths[count++] = depth;
        depth += change;
        function.stack = Math.max(function.stack, depth);
    }

    private int jump(Op op, int change) {
        emit(op, 0, change);
        return count - 1;
    }

    private void land(int jump) {
        args[jump] = count;
    }
}
