package dev.deritu.blockgine.core;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/**
 * The last warnings and errors that the engine wrote in its log, for the report of a player. It only remembers them: they go to the log as always,
 * and nothing is done while there are none.
 */
public final class Troubles {
    private static final int MOST = 40, FRAMES = 10, CAUSES = 4;
    /** How the names of the logs of the engine and of its game begin. */
    private static final List<String> OURS = List.of("Blockgine", "CrystalDepths");

    /** {@code times} is how often the same came one after another, and {@code when} the last one. */
    public record Trouble(Instant when, boolean error, String log, String text, List<Cause> causes, int times) {}

    /** What was thrown: its class, what it said and where. */
    public record Cause(String type, String text, List<String> places) {}

    private static final Deque<Trouble> LAST = new ArrayDeque<>();
    /** Java forgets a log that nobody holds, with what listens to it. */
    private static Logger root;

    private Troubles() {}

    /** From now on. Asking again changes nothing. */
    public static synchronized void listen() {
        if (root != null) return;
        root = Logger.getLogger("");
        root.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record != null && record.getLevel().intValue() >= Level.WARNING.intValue()) add(record.getLevel().intValue() >= Level.SEVERE.intValue(), record.getLoggerName(), record.getMessage(), record.getThrown());
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        });
    }

    /** Whoever has another kind of log says it here. What is not of the engine is left out. */
    public static void add(boolean error, String log, String text, Throwable thrown) {
        if (log == null || OURS.stream().noneMatch(log::startsWith)) return;
        // A plugin may write anything there, also what somebody said.
        String said = log.equals("Blockgine/Plugins") && text != null && text.startsWith("[") ? "A plugin wrote a line of its own" : String.valueOf(text);
        List<Cause> causes = new ArrayList<>();
        for (Throwable one = thrown; one != null && causes.size() < CAUSES; one = one.getCause() == one ? null : one.getCause()) {
            // Its text is only the name of the computer that was looked for.
            String why = one instanceof java.net.UnknownHostException || one.getMessage() == null ? "" : one.getMessage();
            causes.add(new Cause(one.getClass().getName(), why, Arrays.stream(one.getStackTrace()).limit(FRAMES).map(at -> at.getClassName() + "." + at.getMethodName() + ":" + at.getLineNumber()).toList()));
        }
        synchronized (LAST) {
            Trouble before = LAST.peekLast();
            boolean again = before != null && before.error == error && before.log.equals(log) && before.text.equals(said) && before.causes.equals(causes);
            if (again) LAST.removeLast();
            LAST.addLast(new Trouble(Instant.now(), error, log, said, List.copyOf(causes), again ? before.times + 1 : 1));
            if (LAST.size() > MOST) LAST.removeFirst();
        }
    }

    /** The oldest first. */
    public static List<Trouble> last() {
        synchronized (LAST) {
            return List.copyOf(LAST);
        }
    }
}
