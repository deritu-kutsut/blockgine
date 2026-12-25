package dev.deritu.blockgine.plugin;

import dev.deritu.blockgine.asset.AssetDatabase;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;

/**
 * A jar read once into memory. What was hashed is what runs, whatever happens to the file later, and on Windows the file
 * stays free to be replaced. Reading one runs nothing of it.
 */
final class PluginJar {
    private static final String MANIFEST = "blockgine-plugin.json";
    private static final int MAX_FILES = 10_000, MAX_MANIFEST = 1 << 16;
    static final int MAX_JAR = 32 << 20, MAX_CONTENT = 96 << 20;

    final PluginManifest manifest;
    /** SHA-256 of the whole file. */
    final String hash;
    private final Map<String, byte[]> files;

    private PluginJar(PluginManifest manifest, String hash, Map<String, byte[]> files) {
        this.manifest = manifest;
        this.hash = hash;
        this.files = files;
    }

    /** Throws {@link IllegalArgumentException} with a reason for people when it is not a plugin. */
    static PluginJar read(Path file) throws IOException {
        byte[] jar;
        try (InputStream in = Files.newInputStream(file)) {
            jar = in.readNBytes(MAX_JAR + 1);
        }
        if (jar.length > MAX_JAR) throw new IllegalArgumentException("The jar is too large");
        Map<String, byte[]> files = new HashMap<>();
        int total = 0, count = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(jar), StandardCharsets.UTF_8)) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                if (++count > MAX_FILES) throw new IllegalArgumentException("The jar is too large");
                if (entry.isDirectory()) continue;
                byte[] content = zip.readNBytes(MAX_CONTENT - total + 1);
                total += content.length;
                if (total > MAX_CONTENT) throw new IllegalArgumentException("The jar is too large");
                if (files.put(entry.getName(), content) != null) throw new ZipException("Two files called " + entry.getName());
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("The jar is damaged", e);
        }
        // Without a single entry it is not a jar at all.
        if (count == 0) throw new IllegalArgumentException("The jar is damaged");
        byte[] json = files.get(MANIFEST);
        if (json == null) throw new IllegalArgumentException("It is not a plugin: it has no blockgine-plugin.json");
        if (json.length > MAX_MANIFEST) throw new IllegalArgumentException("Its blockgine-plugin.json has an error: too large");
        try {
            return new PluginJar(PluginManifest.parse(new String(json, StandardCharsets.UTF_8)), AssetDatabase.hash(jar), files);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Its blockgine-plugin.json has an error: " + e.getMessage(), e);
        }
    }

    /** Throws {@link JarCheck.Refused} when a contained plugin uses something that it cannot. Those with {@link Permission#FULL_ACCESS} may use anything. */
    JarCheck check() {
        if (!manifest.contained()) return null;
        JarCheck check = JarCheck.of(files, PluginJar.class.getClassLoader());
        if (!check.classes.containsKey(manifest.main().replace('.', '/'))) throw new IllegalArgumentException("The jar does not have its main class: " + manifest.main());
        return check;
    }

    Loader loader(ClassLoader parent) {
        JarCheck check = check();
        if (check == null) return new Loader(manifest.id(), files, parent);
        Map<String, byte[]> ready = new HashMap<>();
        // Nothing but its own classes comes from the jar, and those only as they were made again.
        files.forEach((name, bytes) -> {
            if (!name.endsWith(".class")) ready.put(name, bytes);
        });
        return new Contained(manifest.id(), ready, new Rewriter(check).all(), parent);
    }

    static class Loader extends ClassLoader {
        private final String id;
        private final Map<String, byte[]> files;

        Loader(String id, Map<String, byte[]> files, ClassLoader parent) {
            super("plugin " + id, parent);
            this.id = id;
            this.files = files;
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            byte[] bytes = files.get(name.replace('.', '/') + ".class");
            if (bytes == null) throw new ClassNotFoundException(name);
            return defineClass(name, bytes, 0, bytes.length);
        }

        @Override
        protected URL findResource(String name) {
            byte[] bytes = files.get(name);
            if (bytes == null) return null;
            try {
                return URL.of(new URI("plugin", null, "/" + id + "/" + name, null), new URLStreamHandler() {
                    @Override
                    protected URLConnection openConnection(URL url) {
                        return new URLConnection(url) {
                            @Override
                            public void connect() {}

                            @Override
                            public InputStream getInputStream() {
                                return new ByteArrayInputStream(bytes);
                            }
                        };
                    }
                });
            } catch (MalformedURLException | URISyntaxException e) {
                return null;
            }
        }

        @Override
        protected Enumeration<URL> findResources(String name) {
            URL found = findResource(name);
            return Collections.enumeration(found == null ? List.of() : List.of(found));
        }
    }

    /**
     * The one of a contained plugin. {@link JarCheck} has read what the classes say, and this one makes sure of it while they run: whatever is not in
     * the list does not exist for them.
     */
    static final class Contained extends Loader {
        static {
            registerAsParallelCapable();
        }

        final Meter meter;
        private final Map<String, byte[]> classes;

        Contained(String id, Map<String, byte[]> files, Map<String, byte[]> classes, ClassLoader parent) {
            super(id, files, parent);
            this.classes = classes;
            meter = new Meter(id);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!classes.containsKey(name)) {
                if (Allowed.loads(name.replace('.', '/'))) return getParent().loadClass(name);
                throw new ClassNotFoundException(name + " is not for contained plugins");
            }
            synchronized (getClassLoadingLock(name)) {
                Class<?> found = findLoadedClass(name);
                return found != null ? found : findClass(name);
            }
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            byte[] bytes = classes.get(name);
            if (bytes == null) throw new ClassNotFoundException(name);
            return defineClass(name, bytes, 0, bytes.length);
        }

        @Override
        public URL getResource(String name) {
            return findResource(name);
        }

        @Override
        public Enumeration<URL> getResources(String name) {
            return findResources(name);
        }
    }
}
