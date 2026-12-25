package dev.deritu.blockgine.plugin;

import dev.deritu.blockgine.core.Engine;
import dev.deritu.blockgine.core.SaveStore;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * The plugins that someone put in a folder. None of their code runs until {@link #accept}, and the answer is only for that
 * very jar: any change in it asks again. Nothing here ever writes a jar, so what comes from a server or in a shared game
 * cannot become a plugin.
 */
public final class PluginFolder implements AutoCloseable {
    public enum State { WAITING, ON, OFF, FAILED }

    /**
     * {@code manifest} is null when the jar cannot be read. {@code reason} explains a failure, or why it asks again, and may
     * be empty. {@code accepted} is true while the person wants it on, although it may have failed.
     */
    public record Entry(String file, PluginManifest manifest, State state, String reason, boolean accepted) {
        /** Whether there is nothing in the jar itself that keeps it from running. */
        public boolean runs() {
            return state != State.FAILED || accepted;
        }

        public boolean canAccept() {
            return state == State.WAITING || state == State.OFF;
        }
    }

    private static final System.Logger LOG = System.getLogger("Blockgine/Plugins");
    private static final String SLOT = "plugins";
    private static final int MAX_PLUGINS = 50, MAX_LISTED = 200, MAX_REASON = 160;

    private static final class Answer {
        String hash;
        Set<Permission> permissions;
        /** What the person was told about it. Null in the answers from before plugins were contained. */
        Boolean contained;
        boolean on;
    }

    /** What is saved: the answers by the id of the plugin. */
    private static final class Answers {
        Map<String, Answer> plugins = new TreeMap<>();
    }

    private static final class Found {
        final String file;
        String hash = "";
        PluginManifest manifest;
        /** Why it can never start, why it did not, or null. */
        String broken, failed;
        /** The plugin that has to be on before this one, or null. */
        String needs;
        /** Whether somebody knows that it was stopped. */
        boolean told;

        Found(String file) {
            this.file = file;
        }
    }

    private final Path folder;
    private final SaveStore saves;
    private final PluginHost host;
    private final Answers answers;
    private List<Found> found = List.of();
    /** The hash of each one that this folder started. */
    private final Map<String, String> running = new HashMap<>();
    /** What is wrong with the code of each jar, by its hash. */
    private final Map<String, Optional<String>> checked = new HashMap<>();

    public PluginFolder(Path folder, SaveStore saves, PluginHost host) {
        this.folder = folder;
        this.saves = saves;
        this.host = host;
        Answers read = saves.load(SLOT, Answers.class);
        answers = read == null || read.plugins == null ? new Answers() : read;
        // Half an answer is none.
        answers.plugins.values().removeIf(answer -> answer == null || answer.hash == null || answer.permissions == null);
    }

    /** Looks at the folder again. It starts what was accepted before, and stops what is gone or has changed. */
    public void scan() {
        List<Found> next = new ArrayList<>();
        Map<String, Found> ids = new HashMap<>();
        for (Path file : jars()) {
            Found one = new Found(file.getFileName().toString());
            next.add(one);
            if (next.size() > MAX_PLUGINS) {
                one.broken = "There are too many plugins";
                continue;
            }
            PluginJar jar;
            try {
                jar = PluginJar.read(file);
                one.manifest = jar.manifest;
                one.hash = jar.hash;
            } catch (IOException e) {
                LOG.log(System.Logger.Level.WARNING, "Cannot read " + file, e);
                one.broken = "The jar cannot be read";
                continue;
            } catch (IllegalArgumentException e) {
                LOG.log(System.Logger.Level.WARNING, "Not a plugin: " + file, e);
                one.broken = shorter(e.getMessage());
                continue;
            }
            one.broken = refused(jar);
            if (!one.manifest.supports(Engine.VERSION)) one.broken = "It needs another version of Blockgine: " + one.manifest.engine();
            // Neither of the two: nothing tells which one the person means.
            Found twin = ids.putIfAbsent(one.manifest.id(), one);
            if (twin == null) continue;
            one.broken = "Another jar has the same id: " + twin.file;
            twin.broken = "Another jar has the same id: " + one.file;
        }
        for (String id : List.copyOf(running.keySet())) {
            if (next.stream().noneMatch(one -> one.broken == null && one.manifest.id().equals(id) && one.hash.equals(running.get(id)))) host.unload(id);
        }
        found = next;
        start();
    }

    /** Why the code of a jar cannot run, or null. It takes some time, so it is only looked at once. */
    private String refused(PluginJar jar) {
        return checked.computeIfAbsent(jar.hash, hash -> {
            try {
                jar.check();
                return Optional.empty();
            } catch (JarCheck.Refused e) {
                LOG.log(System.Logger.Level.WARNING, "The plugin " + jar.manifest.id() + " cannot be contained: " + e.getMessage());
                return Optional.of(shorter("It uses something that a contained plugin cannot: " + e.getMessage()));
            } catch (IllegalArgumentException e) {
                return Optional.of(shorter(e.getMessage()));
            }
        }).orElse(null);
    }

    private List<Path> jars() {
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(file -> Files.isRegularFile(file) && file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar"))
                    .sorted(Comparator.comparing(file -> file.getFileName().toString().toLowerCase(Locale.ROOT))).limit(MAX_LISTED).toList();
        } catch (IOException | UncheckedIOException e) {
            LOG.log(System.Logger.Level.WARNING, "Cannot list " + folder, e);
            return List.of();
        }
    }

    /** Starts whatever is accepted and still is not on, each one after those it depends on. */
    private void start() {
        running.keySet().retainAll(host.loaded());
        for (boolean again = true; again; ) {
            again = false;
            for (Found one : found) {
                one.needs = null;
                if (one.broken != null || one.failed != null || !accepted(one) || running.containsKey(one.manifest.id())) continue;
                Set<String> loaded = host.loaded();
                one.needs = one.manifest.dependencies().stream().filter(id -> !loaded.contains(id)).findFirst().orElse(null);
                if (one.needs == null) again |= start(one);
            }
        }
    }

    private boolean start(Found one) {
        try {
            PluginJar jar = PluginJar.read(folder.resolve(one.file));
            // It may have changed since the person saw it.
            if (!jar.hash.equals(one.hash)) {
                one.broken = "The jar has just changed. Open the plugins again";
                return false;
            }
            host.load(jar, answers.plugins.get(one.manifest.id()).permissions);
            running.put(one.manifest.id(), one.hash);
            return true;
        } catch (IOException | RuntimeException e) {
            LOG.log(System.Logger.Level.ERROR, "The plugin " + one.manifest.id() + " did not start", e);
            Throwable cause = e;
            while (cause.getCause() != null && cause.getCause() != cause) cause = cause.getCause();
            String kind = cause instanceof PluginFailed failed ? failed.kind().substring(failed.kind().lastIndexOf('.') + 1) : cause.getClass().getSimpleName();
            one.failed = cause instanceof PluginFailed failed && failed.stopped() ? cause.getMessage() : shorter("It failed to start: " + kind + (cause.getMessage() == null ? "" : " - " + cause.getMessage()));
            return false;
        }
    }

    /** One line that fits, whatever a plugin says. */
    private static String shorter(String text) {
        String line = text.replaceAll("[\\p{Cntrl}\\p{Cf}]+", " ");
        return line.length() <= MAX_REASON ? line : line.substring(0, MAX_REASON - 1) + "\u2026";
    }

    /** True when the answer of the person is for this very jar and all that it asks for. */
    private boolean known(Found one) {
        Answer answer = answers.plugins.get(one.manifest.id());
        return answer != null && answer.hash.equals(one.hash) && answer.permissions.containsAll(one.manifest.permissions()) && told(one, answer);
    }

    /** Whether the person knew then whether it is contained. */
    private static boolean told(Found one, Answer answer) {
        return answer.contained != null && answer.contained == one.manifest.contained();
    }

    private boolean accepted(Found one) {
        return known(one) && answers.plugins.get(one.manifest.id()).on;
    }

    /** Every jar of the last {@link #scan}, by name. */
    public List<Entry> entries() {
        return found.stream().map(this::entry).toList();
    }

    /** One that has just been stopped, or null. Each one is told once. */
    public Entry stopped() {
        if (running.isEmpty()) return null;
        for (Found one : found) {
            if (one.told || one.manifest == null || !running.containsKey(one.manifest.id()) || host.stopped(one.manifest.id()) == null) continue;
            one.told = true;
            return entry(one);
        }
        return null;
    }

    private Entry entry(Found one) {
        if (one.broken != null) return new Entry(one.file, one.manifest, State.FAILED, one.broken, false);
        String id = one.manifest.id();
        Answer answer = answers.plugins.get(id);
        if (!known(one)) {
            String why = answer == null ? "" : !answer.hash.equals(one.hash) ? "The jar has changed since you answered" : "What plugins can do has changed since you answered";
            return new Entry(one.file, one.manifest, State.WAITING, why, false);
        }
        if (!accepted(one)) return new Entry(one.file, one.manifest, State.OFF, "", false);
        String stopped = host.stopped(id);
        if (stopped != null) return new Entry(one.file, one.manifest, State.FAILED, stopped, true);
        if (running.containsKey(id)) return new Entry(one.file, one.manifest, State.ON, "", true);
        return new Entry(one.file, one.manifest, State.FAILED, one.failed != null ? one.failed : "It needs another plugin to be on: " + one.needs, true);
    }

    /** The person read what {@link #entries} says about this jar and wants it. From here on its code runs. */
    public void accept(String file) {
        Found one = find(file);
        if (one == null || one.broken != null) return;
        Answer answer = new Answer();
        answer.hash = one.hash;
        answer.permissions = new HashSet<>(one.manifest.permissions());
        answer.contained = one.manifest.contained();
        answer.on = true;
        change(one.manifest.id(), answer);
        one.failed = null;
        start();
    }

    /** Stops it, with those that need it, until the person accepts it again. */
    public void turnOff(String file) {
        Found one = find(file);
        if (one == null || one.manifest == null) return;
        Answer old = answers.plugins.get(one.manifest.id());
        if (old == null) return;
        Answer answer = new Answer();
        answer.hash = old.hash;
        answer.permissions = old.permissions;
        answer.contained = old.contained;
        stop(one, answer);
    }

    /** Stops it and loses the answer, as if the jar had just arrived. */
    public void forget(String file) {
        Found one = find(file);
        if (one != null && one.manifest != null) stop(one, null);
    }

    private void stop(Found one, Answer answer) {
        if (running.containsKey(one.manifest.id())) host.unload(one.manifest.id());
        one.failed = null;
        one.told = false;
        try {
            change(one.manifest.id(), answer);
        } finally {
            start();
        }
    }

    /** Null forgets it. When it cannot be saved nothing changes. */
    private void change(String id, Answer answer) {
        Answer old = answer == null ? answers.plugins.remove(id) : answers.plugins.put(id, answer);
        try {
            saves.save(SLOT, answers);
        } catch (RuntimeException e) {
            if (old == null) answers.plugins.remove(id);
            else answers.plugins.put(id, old);
            throw e;
        }
    }

    private Found find(String file) {
        return found.stream().filter(one -> one.file.equals(file)).findFirst().orElse(null);
    }

    /** Stops all of them. The answers stay for the next time. */
    @Override
    public void close() {
        for (String id : List.copyOf(running.keySet())) host.unload(id);
        running.clear();
    }
}
