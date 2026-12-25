package dev.deritu.blockgine.script;

/** What is wrong with a script, and in which line. The text is a key of {@code Language}, with its values apart. */
public final class ScriptException extends RuntimeException {
    public final int line;
    public final String text;
    public final Object[] values;

    /** {@code line} begins at 1. With 0 the one that runs the script writes it down. */
    public ScriptException(int line, String text, Object... values) {
        super(text, null, false, false);
        this.line = line;
        this.text = text;
        this.values = values;
    }

    /** Something that goes wrong while it runs. */
    public static ScriptException of(String text, Object... values) {
        return new ScriptException(0, text, values);
    }

    ScriptException at(int line) {
        return this.line > 0 ? this : new ScriptException(line, text, values);
    }

    /** In English, for the log. */
    @Override
    public String getMessage() {
        String said = text;
        for (int i = 0; i < values.length; i++) said = said.replace("{" + i + "}", String.valueOf(values[i]));
        return "Line " + line + ": " + said;
    }
}
