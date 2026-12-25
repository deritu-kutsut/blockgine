package dev.deritu.blockgine.net;

import dev.deritu.blockgine.asset.AssetDatabase;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Downloaded resources, stored by hash. The name a server chose never becomes a file name. */
public final class AssetCache {
    private final Path folder;

    public AssetCache(Path folder) {
        this.folder = folder;
    }

    /** The content, or null if it is missing or no longer matches its hash. */
    public byte[] get(String hash) {
        Path file = file(hash);
        try {
            if (!Files.isRegularFile(file)) return null;
            byte[] bytes = Files.readAllBytes(file);
            if (AssetDatabase.hash(bytes).equals(hash)) return bytes;
            Files.delete(file);
            return null;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public void put(String hash, byte[] bytes) {
        if (!AssetDatabase.hash(bytes).equals(hash)) throw new IllegalArgumentException("The content does not match its hash");
        try {
            Files.createDirectories(folder);
            Path temporary = Files.createTempFile(folder, "download", ".tmp");
            try {
                Files.write(temporary, bytes);
                Files.move(temporary, file(hash), StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Path file(String hash) {
        if (!hash.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("Invalid hash");
        return folder.resolve(hash);
    }
}
