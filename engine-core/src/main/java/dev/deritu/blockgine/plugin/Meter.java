package dev.deritu.blockgine.plugin;

import dev.deritu.blockgine.asset.AssetException;
import com.google.gson.GsonBuilder;
import com.google.gson.ReflectionAccessFilter;
import dev.deritu.blockgine.scene.Component;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.lang.management.MemoryUsage;
import java.lang.management.ThreadMXBean;
import java.text.MessageFormat;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.DoubleStream;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import java.util.stream.Stream;

/**
 * Stops a contained plugin that does not end or that asks for too much memory. The engine opens a window each time that it calls the plugin, and
 * {@link Rewriter} makes the code of the plugin count its loops and calls here. When the time of the window is over the code gets an error that it cannot
 * catch, and from then on each call has very little time until somebody turns the plugin off and on.
 */
public final class Meter {
    /** The methods that the code of a plugin calls. */
    @Retention(RetentionPolicy.RUNTIME)
    @interface Called {}

    private static final System.Logger LOG = System.getLogger("Blockgine/Plugins");
    static final String ENDLESS = "It ran without end, so it was stopped", HUNGRY = "It asked for too much memory, so it was stopped";
    /** How long each call may take, in nanoseconds: those of a picture or a tick, and those that load something. The tests make them shorter. */
    static volatile long frame = 3_000_000_000L, loading = 10_000_000_000L;
    /** What the processor has to have worked on it after that. A computer that was asleep or busy with something else is no fault of the plugin. */
    private static final long SURE = 250_000_000L, BRIEF = 50_000_000L;
    private static final long HEAP = Runtime.getRuntime().maxMemory();
    private static final int BIG = 1 << 16, MAX_SLICE = 1023, MAX_TEXT = 2000, MAX_LINES = 200;
    private static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();
    private static final com.sun.management.ThreadMXBean MEMORY = memory();
    private static final ThreadLocal<Window> WINDOW = new ThreadLocal<>();

    /** One call of the engine to a plugin. */
    private static final class Window {
        final Meter meter;
        final Window outer;
        final boolean loads, brief;
        long end, worked = -1, before = -1, taken;

        Window(Meter meter, Window outer, boolean loads, boolean brief) {
            this.meter = meter;
            this.outer = outer;
            this.loads = loads;
            this.brief = brief;
            end = System.nanoTime() + (brief ? BRIEF : loads ? loading : frame);
        }
    }

    /** The same outside of a window, where the engine only expects what any code may throw. */
    private static final class Late extends IllegalStateException {
        Late(String reason) {
            super(reason);
        }
    }

    /** What ends the code. Whatever the plugin catches throws it again. */
    private static final class Stop extends Error {
        Stop(String reason) {
            super(reason);
        }
    }

    final String id;
    /** How many more loops and calls until {@link #more}. Several threads may lose some, which does not matter. */
    public int left = 16;
    private int slice = 16;
    private long last, busy, total, minute;
    private int lines;
    private volatile String stopped;

    Meter(String id) {
        this.id = id;
    }

    /** Not every Java has it. Without it only what is asked for at once is limited. */
    private static com.sun.management.ThreadMXBean memory() {
        try {
            return THREADS instanceof com.sun.management.ThreadMXBean more && more.isThreadAllocatedMemorySupported() ? more : null;
        } catch (LinkageError e) {
            return null;
        }
    }

    /** The one of the plugin that a class belongs to, or null if it is not a contained one. */
    public static Meter of(Class<?> type) {
        return type.getClassLoader() instanceof PluginJar.Contained loader ? loader.meter : null;
    }

    private static Meter owner(Object of) {
        return of == null ? null : of instanceof Meter meter ? meter : of(of instanceof Class<?> type ? type : of.getClass());
    }

    /** Why it was stopped, or null. */
    String stopped() {
        return stopped;
    }

    // ---- What the engine calls ----

    /**
     * Runs code of the plugin that {@code of} belongs to, which is an object or a class. What it throws comes out as a {@link PluginFailed}, or as an
     * {@link AssetException}. With something that no contained plugin made this only runs the code.
     */
    public static void run(Object of, Runnable code) {
        Meter meter = owner(of);
        if (meter == null) code.run();
        else meter.window(false, () -> {
            code.run();
            return null;
        });
    }

    public static <T> T get(Object of, Supplier<T> code) {
        Meter meter = owner(of);
        return meter == null ? code.get() : meter.window(false, code);
    }

    /** The same with more time, for what is not done in every picture. */
    public static <T> T load(Object of, Supplier<T> code) {
        Meter meter = owner(of);
        return meter == null ? code.get() : meter.window(true, code);
    }

    private <T> T window(boolean loads, Supplier<T> code) {
        Window outer = WINDOW.get();
        // It is already counted, and what it throws reaches whoever began.
        if (outer != null && outer.meter == this) return code.get();
        Window window = new Window(this, outer, loads, stopped != null);
        WINDOW.set(window);
        left = slice = 16;
        last = System.nanoTime();
        try {
            return code.get();
        } catch (Throwable e) {
            throw clean(e);
        } finally {
            if (outer == null) WINDOW.remove();
            else WINDOW.set(outer);
        }
    }

    /** Takes the text out of an error, still with the time counting because asking for it may run code of the plugin. */
    private RuntimeException clean(Throwable error) {
        try {
            return clean(error, 0);
        } catch (Stop e) {
            return failed(e.getMessage());
        } catch (Throwable e) {
            return new PluginFailed("Error", "An error that cannot be read", false, new StackTraceElement[0], null);
        }
    }

    private RuntimeException clean(Throwable error, int depth) {
        if (error instanceof Stop || error instanceof Late) return new PluginFailed("Stopped", error.getMessage(), true, error.getStackTrace(), null);
        String text = error.getMessage();
        if (text != null && text.length() > MAX_TEXT) text = text.substring(0, MAX_TEXT);
        if (error.getClass() == AssetException.class) return new AssetException(text);
        Throwable cause = depth < 5 ? error.getCause() : null;
        String kind = error instanceof PluginFailed already ? already.kind() : error.getClass().getName();
        return new PluginFailed(kind, text, error instanceof PluginFailed already && already.stopped(), error.getStackTrace(), cause == null || cause == error ? null : clean(cause, depth + 1));
    }

    private static PluginFailed failed(String reason) {
        return new PluginFailed("Stopped", reason, true, new StackTraceElement[0], null);
    }

    /** Makes a Gson that only opens classes of this plugin, and what the engine means for plugins to save. Any other would show its private fields, or be made with false ones. */
    public GsonBuilder only(GsonBuilder builder) {
        ReflectionAccessFilter filter = type -> {
            boolean open = of(type) == this || Component.class.isAssignableFrom(type) || type.isRecord() || type.isEnum() || type.getName().startsWith("org.joml.");
            return of(type) == this || open && Allowed.type(type.getName().replace('.', '/')) ? ReflectionAccessFilter.FilterResult.ALLOW : ReflectionAccessFilter.FilterResult.BLOCK_ALL;
        };
        return builder.addReflectionAccessFilter(filter);
    }

    // ---- What the code of the plugin calls ----

    private Stop stop(String reason) {
        if (stopped == null) {
            stopped = reason;
            LOG.log(System.Logger.Level.ERROR, "Plugin " + id + ": " + reason);
        }
        return new Stop(stopped);
    }

    /** Looks at the clock and the memory, and says when to look again. */
    public void more() {
        Window window = WINDOW.get();
        long now = System.nanoTime(), took = now - last;
        last = now;
        // Often enough where each loop does much, and seldom where it does little.
        left = slice = took > 1_000_000 ? slice / 8 : Math.min(slice * 2 + 1, MAX_SLICE);
        if (window == null) {
            loose(took);
            return;
        }
        // Not the calls that began later: those have little time, and a level with components of this plugin has to be saved and closed.
        if (stopped != null && !(window.brief && window.meter == this)) throw new Stop(stopped);
        if (now - window.end > 0) late(window);
        memory(window);
    }

    private void late(Window window) {
        long worked = THREADS.isCurrentThreadCpuTimeSupported() ? THREADS.getCurrentThreadCpuTime() : System.nanoTime();
        if (window.worked < 0) window.worked = worked;
        else if (worked - window.worked > (window.brief ? BRIEF : SURE)) throw stop(ENDLESS);
    }

    /** Code that the engine did not know it was calling, such as an {@code equals}. It has no beginning, so what counts is how much of the time it takes. */
    private void loose(long took) {
        busy = took < 5_000_000 ? busy + took : Math.max(0, busy - took / 2);
        if (busy > frame) {
            busy = 0;
            throw new Late(stop(ENDLESS).getMessage());
        }
    }

    private void memory(Window window) {
        if (MEMORY == null) return;
        long taken = MEMORY.getCurrentThreadAllocatedBytes();
        if (window.before < 0) window.before = window.taken = taken;
        total += taken - window.taken;
        window.taken = taken;
        if (!window.loads && taken - window.before > HEAP / 4) throw stop(HUNGRY);
        if (total < HEAP / 16) return;
        total = 0;
        if (full()) throw stop(HUNGRY);
    }

    /** Whether what nobody can take away leaves no room for the rest of the game. */
    private static boolean full() {
        Runtime now = Runtime.getRuntime();
        if (now.totalMemory() - now.freeMemory() < HEAP / 100 * 85) return false;
        long kept = 0;
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            MemoryUsage after = pool.getType() == MemoryType.HEAP ? pool.getCollectionUsage() : null;
            if (after != null) kept += after.getUsed();
        }
        return kept > HEAP / 100 * 75;
    }

    /** At the start of every handler of errors. It counts too, because a "try" can go round with nothing else. */
    @Called
    public void caught(Throwable error) {
        if (error instanceof Stop stop) throw stop;
        if (error instanceof Late late) throw late;
        if (--left < 0) more();
    }

    /** Before something that takes as much as it is told to. */
    @Called
    public void room(int count, int bytes) {
        long size = (long) count * bytes;
        if (size < BIG) return;
        if (size > HEAP / 8) throw stop(HUNGRY);
        more();
        Window window = WINDOW.get();
        if (window != null && MEMORY != null && !window.loads && window.taken - window.before + size > HEAP / 4) throw stop(HUNGRY);
    }

    /** How many there are in a table with this many rows. */
    @Called
    public int times(int rows, int columns) {
        if (rows < 0 || columns < 0) return 0;
        return (int) Math.min(Integer.MAX_VALUE, (long) rows * Math.max(1, columns));
    }

    /** Before something that copies a whole collection, which is this one if it is known. */
    @Called
    public void heavy(Object all) {
        if (all instanceof Collection<?> each) room(each.size(), 16);
        else if (all instanceof Map<?, ?> each) room(each.size(), 64);
        if ((left -= 64) < 0) more();
    }

    /** After something that gives a text. */
    @Called
    public void grew(CharSequence text) {
        if (text != null && text.length() >= BIG / 2) room(text.length(), 2);
    }

    private void tick() {
        if (--left < 0) more();
    }

    @Called
    public <T> Stream<T> watch(Stream<T> of) {
        return of.peek(each -> tick());
    }

    @Called
    public IntStream watch(IntStream of) {
        return of.peek(each -> tick());
    }

    @Called
    public LongStream watch(LongStream of) {
        return of.peek(each -> tick());
    }

    @Called
    public DoubleStream watch(DoubleStream of) {
        return of.peek(each -> tick());
    }

    // ---- Texts ----

    /** A pattern may try more ways than there is time for, always looking at the text. */
    private final class Counted implements CharSequence {
        private final CharSequence text;

        Counted(CharSequence text) {
            this.text = text;
        }

        @Override
        public int length() {
            return text.length();
        }

        @Override
        public char charAt(int at) {
            tick();
            return text.charAt(at);
        }

        @Override
        public CharSequence subSequence(int from, int to) {
            return text.subSequence(from, to);
        }

        @Override
        public String toString() {
            return text.toString();
        }
    }

    @Called
    public Matcher matcher(Pattern pattern, CharSequence text) {
        return pattern.matcher(new Counted(text.toString()));
    }

    @Called
    public boolean matches(String pattern, CharSequence text) {
        return matcher(Pattern.compile(pattern), text).matches();
    }

    @Called
    public boolean matches(String text, String pattern) {
        return matches(pattern, (CharSequence) text);
    }

    @Called
    public String[] split(Pattern pattern, CharSequence text, int limit) {
        return pattern.split(new Counted(text.toString()), limit);
    }

    @Called
    public String[] split(Pattern pattern, CharSequence text) {
        return split(pattern, text, 0);
    }

    @Called
    public String[] split(String text, String pattern, int limit) {
        // With one plain letter Java does not use a pattern.
        if (pattern.length() == 1 && ".$|()[{^?*+\\".indexOf(pattern.charAt(0)) < 0) return text.split(pattern, limit);
        return split(Pattern.compile(pattern), text, limit);
    }

    @Called
    public String[] split(String text, String pattern) {
        return split(text, pattern, 0);
    }

    @Called
    public String replaceAll(String text, String pattern, String with) {
        return matcher(Pattern.compile(pattern), text).replaceAll(with);
    }

    @Called
    public String replaceFirst(String text, String pattern, String with) {
        return matcher(Pattern.compile(pattern), text).replaceFirst(with);
    }

    @Called
    public String repeat(String text, int times) {
        room(times(times, text.length()), 2);
        return text.repeat(times);
    }

    @Called
    public String format(String pattern, Object... values) {
        return format(Locale.getDefault(Locale.Category.FORMAT), pattern, values);
    }

    /** "%999999999d" would be a text of a gigabyte. */
    @Called
    public String format(Locale locale, String pattern, Object... values) {
        int digits = 0;
        boolean inside = false;
        for (int i = 0; i < pattern.length(); i++) {
            char c = pattern.charAt(i);
            digits = inside && c >= '0' && c <= '9' ? digits + 1 : 0;
            if (digits > 4) throw new IllegalArgumentException("A number that is too wide: " + pattern.substring(0, Math.min(40, pattern.length())));
            inside = c == '%' ? !inside : inside && "-#+ 0,(<$.123456789".indexOf(c) >= 0;
        }
        return String.format(locale, pattern, values);
    }

    // ---- The log ----

    @Called
    public System.Logger logger(String name) {
        return new Lines(name == null ? "" : line(name, 40));
    }

    private static String line(String text, int most) {
        String cut = text.length() > most ? text.substring(0, most) + "\u2026" : text;
        return cut.replaceAll("[\\p{Cntrl}\\p{Cf}\\u2028\\u2029]+", " ");
    }

    /** Writes in the log of the game under the name of the plugin: whole lines, and not so many that they fill the disk. */
    private final class Lines implements System.Logger {
        private final String name;

        Lines(String name) {
            this.name = name;
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public boolean isLoggable(Level level) {
            return LOG.isLoggable(level);
        }

        @Override
        public void log(Level level, ResourceBundle bundle, String text, Throwable error) {
            write(level, error == null ? text : text + " - " + error);
        }

        @Override
        public void log(Level level, ResourceBundle bundle, String text, Object... values) {
            write(level, values == null || values.length == 0 || text == null ? text : new MessageFormat(text, Locale.ROOT).format(values));
        }

        private void write(Level level, String text) {
            String shown = line(String.valueOf(text), MAX_TEXT);
            synchronized (Meter.this) {
                long now = System.nanoTime() / 60_000_000_000L;
                if (now != minute) lines = 0;
                minute = now;
                if (++lines > MAX_LINES) return;
            }
            LOG.log(level, "[" + id + (name.isEmpty() ? "" : " " + name) + "] " + shown);
        }
    }
}
