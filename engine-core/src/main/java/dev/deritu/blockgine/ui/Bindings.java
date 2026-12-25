package dev.deritu.blockgine.ui;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The game data an interface may read. It is a closed list: a design cannot reach anything that is not registered. */
public final class Bindings {
    @FunctionalInterface
    public interface Number {
        float get();
    }

    private record Source(Class<?> type, Supplier<Object> value) {}

    private static final Pattern PATH = Pattern.compile("\\{([A-Za-z0-9_.]+)}");
    private final Map<String, Source> sources = new HashMap<>();

    public Bindings number(String path, Number value) {
        sources.put(path, new Source(Float.class, value::get));
        return this;
    }

    public Bindings flag(String path, BooleanSupplier value) {
        sources.put(path, new Source(Boolean.class, value::getAsBoolean));
        return this;
    }

    public Bindings text(String path, Supplier<String> value) {
        sources.put(path, new Source(String.class, value::get));
        return this;
    }

    /** The same data with only these paths, for a design that must not read the rest. */
    public Bindings only(Collection<String> paths) {
        Bindings some = new Bindings();
        for (String path : paths) {
            Source source = sources.get(path);
            if (source == null) throw new IllegalArgumentException("Unknown data path " + path);
            some.sources.put(path, source);
        }
        return some;
    }

    /** The paths that begin so. */
    public List<String> known(String start) {
        return sources.keySet().stream().filter(path -> path.startsWith(start)).toList();
    }

    public Class<?> type(String path) {
        Source source = sources.get(path);
        return source == null ? null : source.type;
    }

    public float number(String path, float fallback) {
        Source source = sources.get(path);
        return source != null && source.value.get() instanceof Float number ? number : fallback;
    }

    public boolean flag(String path, boolean fallback) {
        Source source = sources.get(path);
        return source != null && source.value.get() instanceof Boolean flag ? flag : fallback;
    }

    /** Replaces every {path}. Unknown ones stay as written, which makes the mistake visible. */
    public String format(String text) {
        if (text.indexOf('{') < 0) return text;
        return PATH.matcher(text).replaceAll(match -> {
            Source source = sources.get(match.group(1));
            if (source == null) return Matcher.quoteReplacement(match.group());
            Object value = source.value.get();
            if (value instanceof Float number) {
                value = number == Math.rint(number) ? Integer.toString(Math.round(number)) : String.format(Locale.ROOT, "%.1f", number);
            }
            return Matcher.quoteReplacement(String.valueOf(value));
        });
    }

    static List<String> paths(String text) {
        List<String> found = new ArrayList<>();
        Matcher matcher = PATH.matcher(text);
        while (matcher.find()) found.add(matcher.group(1));
        return found;
    }
}
