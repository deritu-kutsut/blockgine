package dev.deritu.blockgine.fabric;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * The words of Minecraft in the language of the engine. Minecraft only has those of its own language in memory, and the engine may be in another one: then
 * another thread reads them from the files that Minecraft has, and until they are there the ones of Minecraft are given.
 */
final class Names {
    /** {@code engine} and {@code running} are the languages for which it was asked, and {@code words} is null for those that Minecraft has in memory. */
    private record Asked(String engine, String running, int version, UnaryOperator<String> words) {}

    private final Supplier<String> engine, running;
    private final Supplier<Integer> version;
    private final UnaryOperator<String> closest, memory;
    private final Function<String, UnaryOperator<String>> read;
    private final Executor worker;
    private volatile Asked asked;

    /**
     * {@code engine} and {@code running} say the languages of the engine and of Minecraft, {@code closest} which one the engine would take for one of Minecraft,
     * and {@code read} gives the words of one of the engine, or null when Minecraft does not have it. A new {@code version} is that the files changed.
     */
    Names(Supplier<String> engine, Supplier<String> running, Supplier<Integer> version, UnaryOperator<String> closest, UnaryOperator<String> memory, Function<String, UnaryOperator<String>> read, Executor worker) {
        this.engine = engine;
        this.running = running;
        this.version = version;
        this.closest = closest;
        this.memory = memory;
        this.read = read;
        this.worker = worker;
    }

    /** The text of a key of Minecraft, or an empty one. It is asked in each frame and by several threads. */
    String of(String key) {
        String to = engine.get(), from = running.get();
        int now = version.get();
        Asked last = asked;
        if (last == null || !last.engine.equals(to) || !last.running.equals(from) || last.version != now) last = ask(to, from, now);
        return (last.words == null ? memory : last.words).apply(key);
    }

    private synchronized Asked ask(String to, String from, int now) {
        Asked last = asked;
        if (last != null && last.engine.equals(to) && last.running.equals(from) && last.version == now) return last;
        // After a change of the resource packs the old ones are better than those of another language.
        Asked next = new Asked(to, from, now, last != null && last.engine.equals(to) && last.running.equals(from) ? last.words : null);
        asked = next;
        if (closest.apply(from).equals(to)) return next;
        worker.execute(() -> {
            UnaryOperator<String> words;
            try {
                words = read.apply(to);
            } catch (RuntimeException e) {
                BlockgineClient.LOG.warn("The names of Minecraft in the language {} cannot be read, so they are in its own", to, e);
                return;
            }
            synchronized (this) {
                if (asked == next && words != null) asked = new Asked(to, from, now, words);
            }
        });
        return asked;
    }

    /** Which language of Minecraft is one of the engine, or null: {@code de} is {@code de_de}. */
    static String file(String engine, Collection<String> all) {
        for (String each : List.of(engine.equals("en") ? "en_us" : engine, engine + "_" + engine)) if (all.contains(each)) return each;
        return all.stream().filter(each -> each.startsWith(engine + "_")).sorted().findFirst().orElse(null);
    }
}
