package dev.deritu.blockgine.asset;

import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.minecraft.MobImporter;
import dev.deritu.blockgine.minecraft.MinecraftModels;
import dev.deritu.blockgine.minecraft.MobFiles;
import dev.deritu.blockgine.plugin.Extensions;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/** Registry of every resource: where it comes from, its hash, version, dependencies and the loaded copy. */
public final class AssetDatabase {
    /** Where the bytes of a namespace live. Returns null when the file does not exist. */
    @FunctionalInterface
    public interface Source {
        byte[] read(String path) throws IOException;

        /** The paths it holds, for tools that let people choose. Empty when it cannot tell. */
        default List<String> list() throws IOException {
            return List.of();
        }
    }

    /** {@code version} goes up each time the content changes. */
    public record Entry(ResourceId id, String type, int version, String hash, int size, Set<ResourceId> dependencies) {}

    private final Map<String, Source> sources = new ConcurrentHashMap<>();
    private final Map<ResourceId, Entry> entries = new TreeMap<>();
    /** {@code version} is the one of {@link MinecraftModels#version}. */
    private record Loaded(ModelData model, ModelImporter importer, int version) {}

    private final Map<ResourceId, Loaded> models = new HashMap<>();
    private final Map<String, ModelImporter> importers = new ConcurrentHashMap<>();

    private final Extensions extensions;

    public AssetDatabase() {
        this(new Extensions());
    }

    /** One that also reads what the plugins read. */
    public AssetDatabase(Extensions extensions) {
        this.extensions = extensions;
        addImporter(new GltfImporter());
        addImporter(new ObjImporter());
        addImporter(new BlockbenchImporter());
        addImporter(new MineImatorImporter(() -> extensions.minecraft));
        addImporter(extensions.blocks);
        addImporter(new MobImporter(() -> extensions.minecraft));
        mount(MobFiles.NAMESPACE, new MobFiles());
    }

    public static Source classpath(Class<?> owner, String root) {
        return new Source() {
            @Override
            public byte[] read(String path) throws IOException {
                try (InputStream stream = owner.getResourceAsStream(root + "/" + path)) {
                    return stream == null ? null : stream.readAllBytes();
                }
            }

            /** A program cannot list its own resources, so the build leaves an index. */
            @Override
            public List<String> list() throws IOException {
                byte[] index = read("index.txt");
                return index == null ? List.of() : new String(index, java.nio.charset.StandardCharsets.UTF_8).lines().toList();
            }
        };
    }

    public static Source folder(Path root) {
        Path base = root.toAbsolutePath().normalize();
        return new Source() {
            @Override
            public byte[] read(String path) throws IOException {
                Path file = base.resolve(path).normalize();
                return file.startsWith(base) && Files.isRegularFile(file) ? Files.readAllBytes(file) : null;
            }

            @Override
            public List<String> list() throws IOException {
                if (!Files.isDirectory(base)) return List.of();
                try (var files = Files.walk(base)) {
                    return files.filter(Files::isRegularFile).map(file -> base.relativize(file).toString().replace('\\', '/')).sorted().toList();
                }
            }
        };
    }

    public synchronized void addImporter(ModelImporter importer) {
        for (String extension : importer.extensions()) importers.put(extension, importer);
    }

    public synchronized void removeImporter(ModelImporter importer) {
        importers.values().removeIf(other -> other == importer);
    }

    public Extensions extensions() {
        return extensions;
    }

    /** Whether it can read model files with this extension. It never waits for a model that another thread reads. */
    public boolean imports(String extension) {
        return importer(extension.toLowerCase(Locale.ROOT)) != null;
    }

    private ModelImporter importer(String extension) {
        ModelImporter own = importers.get(extension);
        return own != null ? own : extensions.importer(extension);
    }

    public void mount(String namespace, Source source) {
        sources.put(namespace, source);
    }

    /** The model files of a namespace that can be loaded. Files whose name is not a valid resource id are left out. */
    public List<ResourceId> models(String namespace) {
        List<ResourceId> found = new ArrayList<>();
        Source source = sources.get(namespace);
        if (source == null) return found;
        try {
            for (String path : source.list()) {
                try {
                    ResourceId id = new ResourceId(namespace, path);
                    if (imports(extension(id))) found.add(id);
                } catch (IllegalArgumentException e) {
                    // Spaces and accents are not allowed in resource names.
                }
            }
        } catch (IOException e) {
            throw new AssetException("Cannot list " + namespace, e);
        }
        return found;
    }

    public byte[] read(ResourceId id) {
        Source source = sources.get(id.namespace());
        if (source == null) throw new AssetException("Unknown namespace: " + id);
        try {
            byte[] bytes = source.read(id.path());
            if (bytes == null) throw new AssetException("Missing resource: " + id);
            return bytes;
        } catch (IOException e) {
            throw new AssetException("Cannot read " + id, e);
        }
    }

    /** Registers a resource, or checks it again. The version only changes when the content does. */
    public synchronized Entry register(ResourceId id) {
        return register(id, read(id), Set.of());
    }

    private Entry register(ResourceId id, byte[] bytes, Set<ResourceId> dependencies) {
        String hash = hash(bytes);
        Entry old = entries.get(id);
        if (old != null && old.hash().equals(hash) && old.dependencies().containsAll(dependencies)) return old;
        int version = old == null ? 1 : old.hash().equals(hash) ? old.version() : old.version() + 1;
        Entry entry = new Entry(id, extension(id), version, hash, bytes.length, Set.copyOf(dependencies));
        entries.put(id, entry);
        if (old != null && !old.hash().equals(hash)) invalidate(id);
        return entry;
    }

    /** Drops the loaded copy of a resource and of everything that uses it. */
    private void invalidate(ResourceId id) {
        models.remove(id);
        for (Entry entry : List.copyOf(entries.values())) {
            if (entry.dependencies().contains(id) && models.containsKey(entry.id())) invalidate(entry.id());
        }
    }

    public synchronized ModelData model(ResourceId id) {
        ModelImporter importer = importer(extension(id));
        if (importer == null) throw new AssetException("No importer for " + id);
        Loaded cached = models.get(id);
        int version = extensions.minecraft.version();
        if (cached != null && cached.importer == importer && cached.version == version) return cached.model;
        byte[] bytes = read(id);
        Set<ResourceId> dependencies = new TreeSet<>();
        String folder = id.path().contains("/") ? id.path().substring(0, id.path().lastIndexOf('/') + 1) : "";
        ModelImporter.Siblings reading = path -> {
            ResourceId sibling;
            try {
                sibling = new ResourceId(id.namespace(), folder + path);
            } catch (IllegalArgumentException e) {
                throw ImportText.error(ImportText.FILE_NAME, id + " (" + path + ")");
            }
            byte[] data = read(sibling);
            register(sibling, data, Set.of());
            dependencies.add(sibling);
            return data;
        };
        ModelData model = importer.load(id.toString(), bytes, new ModelImporter.Siblings() {
            @Override
            public byte[] read(String path) {
                return reading.read(path);
            }

            @Override
            public List<String> list() {
                try {
                    return sources.get(id.namespace()).list().stream().filter(path -> path.startsWith(folder)).map(path -> path.substring(folder.length())).toList();
                } catch (IOException e) {
                    return List.of();
                }
            }
        });
        model.validate();
        register(id, bytes, dependencies);
        models.put(id, new Loaded(model, importer, version));
        return model;
    }

    public synchronized Entry entry(ResourceId id) {
        return entries.get(id);
    }

    public synchronized Collection<Entry> entries() {
        return new ArrayList<>(entries.values());
    }

    public static String extension(ResourceId id) {
        int dot = id.path().lastIndexOf('.');
        return dot < 0 ? "" : id.path().substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    public static String hash(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
