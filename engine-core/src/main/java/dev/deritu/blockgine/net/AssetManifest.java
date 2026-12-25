package dev.deritu.blockgine.net;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.AssetException;
import dev.deritu.blockgine.core.ResourceId;
import java.util.ArrayList;
import java.util.List;

/** The resources a server expects its players to have. */
public final class AssetManifest {
    public static final int MAX_ASSET = 32 * 1024 * 1024;
    public static final long MAX_TOTAL = 256L * 1024 * 1024;

    public record Entry(String id, int version, String hash, int size, boolean required) {}

    private AssetManifest() {}

    public static List<Entry> of(AssetDatabase assets, List<ResourceId> required, List<ResourceId> optional) {
        List<Entry> entries = new ArrayList<>();
        for (ResourceId id : required) entries.add(entry(assets, id, true));
        for (ResourceId id : optional) entries.add(entry(assets, id, false));
        return List.copyOf(entries);
    }

    private static Entry entry(AssetDatabase assets, ResourceId id, boolean required) {
        AssetDatabase.Entry entry = assets.register(id);
        if (entry.size() > MAX_ASSET) throw new AssetException(id + " is too large to share");
        return new Entry(id.toString(), entry.version(), entry.hash(), entry.size(), required);
    }
}
