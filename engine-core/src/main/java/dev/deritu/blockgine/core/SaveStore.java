package dev.deritu.blockgine.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonIOException;
import com.google.gson.JsonParseException;
import dev.deritu.blockgine.plugin.Meter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Stream;

/** Saved games as JSON. A crash while saving leaves the previous file intact. */
public final class SaveStore {
    private static final System.Logger LOG = System.getLogger("Blockgine/Saves");
    /** Far more than any game needs. A larger file is damaged, and reading it could take all the memory. */
    private static final long MAX_BYTES = 32 << 20;
    private static final int MAX_SLOTS = 100;

    /** A save of a contained plugin that waits to be written. */
    private record Text(String json) {}


    private final Path folder;
    /** A strange number in one place must not lose all the rest of a save. */
    private final Gson gson;
    /** The contained plugin that it belongs to, or null. */
    private final Meter plugin;
    /** Its only thread ends by itself when there is nothing to write, so nobody has to close it. */
    private final Executor writer;
    /** What each slot will have once everything is written. */
    private final Map<String, Object> pending = new ConcurrentHashMap<>();
    private volatile CompletableFuture<?> last = CompletableFuture.completedFuture(null);

    public SaveStore(Path folder) {
        this(folder, writer());
    }

    /** {@code writer} runs one task after the other, in their order. */
    public SaveStore(Path folder, Executor writer) {
        this(folder, writer, null);
    }

    private SaveStore(Path folder, Executor writer, Meter plugin) {
        this.folder = folder;
        this.writer = writer;
        this.plugin = plugin;
        GsonBuilder builder = new GsonBuilder().setPrettyPrinting().serializeSpecialFloatingPointValues();
        gson = (plugin == null ? builder : plugin.only(builder)).create();
    }

    /** The one that the plugin of {@code owner} gets. A contained plugin only saves classes of its own, and not more than fits. */
    public static SaveStore of(Object owner, Path folder) {
        Meter plugin = Meter.of(owner.getClass());
        return plugin == null ? new SaveStore(folder) : new SaveStore(folder, writer(), plugin);
    }

    /** Whether it is good for this object of a plugin, which may have been turned off and on. */
    public boolean belongs(Object owner) {
        return plugin == Meter.of(owner.getClass());
    }

    private static Executor writer() {
        return new ThreadPoolExecutor(0, 1, 1, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), task -> new Thread(task, "Blockgine saves"));
    }

    /** What a contained plugin saves is written out before another thread sees it, because its lists can run code of its own. */
    private String text(Object data) {
        if (plugin == null) return gson.toJson(data);
        return Meter.get(plugin, () -> {
            StringBuilder text = new StringBuilder();
            Writer out = new Writer() {
                @Override
                public void write(char[] from, int at, int count) throws IOException {
                    if (text.length() + count > MAX_BYTES / 4) throw new IOException("Too large");
                    text.append(from, at, count);
                }

                @Override
                public void flush() {}

                @Override
                public void close() {}
            };
            try {
                gson.toJson(data, out);
            } catch (JsonIOException e) {
                throw new IllegalStateException("It cannot be saved: " + e.getMessage(), e);
            }
            return text.toString();
        });
    }

    private <T> T made(String json, Class<T> type) {
        return Meter.load(plugin, () -> {
            try {
                return gson.fromJson(json, type);
            } catch (JsonIOException e) {
                // It is not the file, but a class that is not of the plugin.
                throw plugin == null ? e : new IllegalStateException("It cannot be loaded: " + e.getMessage(), e);
            }
        });
    }

    /** A contained plugin does not hear where the files are. */
    private RuntimeException failed(String slot, IOException e) {
        if (plugin == null) return new UncheckedIOException(e);
        LOG.log(System.Logger.Level.WARNING, "The save " + slot + " of a plugin failed", e);
        return new IllegalStateException("The save " + slot + " cannot be read or written");
    }

    private void write(String slot, Path file, String text) {
        try {
            if (plugin != null && !Files.exists(file) && Files.isDirectory(folder)) try (Stream<Path> files = Files.list(folder)) {
                if (files.limit(MAX_SLOTS).count() == MAX_SLOTS) throw new IOException("Too many saves");
            }
            write(file, text);
        } catch (IOException e) {
            throw failed(slot, e);
        } catch (UncheckedIOException e) {
            throw failed(slot, e.getCause());
        }
    }

    public void save(String slot, Object data) {
        finish();
        write(slot, file(slot), text(data));
    }

    /**
     * The same on another thread, in the order of the calls, so that a match does not wait for the disk. {@code what} must not change
     * any more. A failure only goes to the log.
     */
    public synchronized void saveLater(String slot, Object what) {
        Path file = file(slot);
        Object data = plugin == null ? what : new Text(text(what));
        pending.put(slot, data);
        later(() -> {
            try {
                write(slot, file, data instanceof Text(String json) ? json : gson.toJson(data));
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING, "The save " + slot + " was not written", e);
            }
            // Another one may have come since.
            pending.computeIfPresent(slot, (key, now) -> now == data ? null : now);
            return null;
        });
    }

    /** Does other work with files after the saves asked for before, which {@link #finish} waits for too. It must not use this store. */
    public synchronized <T> CompletableFuture<T> later(Supplier<T> work) {
        CompletableFuture<T> done = CompletableFuture.supplyAsync(work, writer);
        last = done.handle((made, error) -> {
            // Whoever asked may be gone, as when the game closes.
            if (error != null) LOG.log(System.Logger.Level.WARNING, "A file was not written", error);
            return null;
        });
        return done;
    }

    /** Waits until everything is written. */
    public void finish() {
        last.join();
    }

    /** Writes a whole file or leaves the one from before. */
    public static void write(Path file, String text) {
        try {
            Files.createDirectories(file.getParent());
            Path temporary = Files.createTempFile(file.getParent(), "save", ".tmp");
            try {
                Files.writeString(temporary, text);
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Null when there is no save. A damaged one is set aside as {@code .broken} instead of being lost. */
    public <T> T load(String slot, Class<T> type) {
        Path file = file(slot);
        Object coming = pending.get(slot);
        try {
            // Nobody waits for the disk to read what is still here.
            if (coming != null) return made(coming instanceof Text(String json) ? json : gson.toJson(coming), type);
        } catch (RuntimeException e) {
            // It cannot be written either, so the file from before stays.
        }
        finish();
        try {
            if (!Files.isRegularFile(file)) return null;
            try {
                if (Files.size(file) > MAX_BYTES) throw new JsonParseException("Too large");
                return made(Files.readString(file), type);
            } catch (JsonParseException | NumberFormatException | java.nio.charset.CharacterCodingException e) {
                Files.move(file, file.resolveSibling(slot + ".broken"), StandardCopyOption.REPLACE_EXISTING);
                return null;
            }
        } catch (IOException e) {
            throw failed(slot, e);
        }
    }

    public void delete(String slot) {
        finish();
        try {
            Files.deleteIfExists(file(slot));
        } catch (IOException e) {
            throw failed(slot, e);
        }
    }

    private Path file(String slot) {
        if (!slot.matches("[a-z0-9_-]{1,40}")) throw new IllegalArgumentException("Invalid save slot " + slot);
        return folder.resolve(slot + ".json");
    }
}
