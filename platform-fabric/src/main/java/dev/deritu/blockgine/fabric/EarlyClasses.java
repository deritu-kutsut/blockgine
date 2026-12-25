package dev.deritu.blockgine.fabric;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;

/** Reads the classes of the engine from the disk while the menu opens, because a frame that needs one for the first time would wait for it. */
final class EarlyClasses {
    private static boolean begun;

    private EarlyClasses() {}

    static synchronized void begin() {
        if (begun) return;
        begun = true;
        Thread thread = new Thread(() -> {
            long since = System.nanoTime();
            int many = 0;
            for (Path root : FabricLoader.getInstance().getModContainer("blockgine").orElseThrow().getRootPaths()) many += load(root, EarlyClasses.class.getClassLoader());
            BlockgineClient.LOG.info("{} classes are ready after {} ms", many, (System.nanoTime() - since) / 1_000_000);
        }, "Blockgine classes");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    /** Returns how many there were. Nothing in them runs yet, and one that cannot be read fails later, where it is used. */
    static int load(Path root, ClassLoader loader) {
        List<String> names;
        try (Stream<Path> files = Files.walk(root)) {
            // Only Fabric may load a mixin.
            names = files.map(file -> root.relativize(file).toString().replace('\\', '/')).filter(name -> name.startsWith("dev/deritu/") && name.endsWith(".class") && !name.contains("/mixin/"))
                    .map(name -> name.substring(0, name.length() - 6).replace('/', '.')).toList();
        } catch (IOException | UncheckedIOException e) {
            BlockgineClient.LOG.warn("The classes are read when they are needed", e);
            return 0;
        }
        int many = 0;
        for (String name : names) {
            try {
                Class.forName(name, false, loader);
                many++;
            } catch (ClassNotFoundException | LinkageError e) {
                BlockgineClient.LOG.debug("{} is read when it is needed", name, e);
            }
        }
        return many;
    }
}
