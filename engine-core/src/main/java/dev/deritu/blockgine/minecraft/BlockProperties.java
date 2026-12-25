package dev.deritu.blockgine.minecraft;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Supplier;

/** Which properties a block has, and their values, as far as they change how it looks. */
public final class BlockProperties {
    private final Supplier<? extends MinecraftFiles> files;
    private final Map<String, Map<String, Set<String>>> known = new HashMap<>();

    public BlockProperties(Supplier<? extends MinecraftFiles> files) {
        this.files = files;
    }

    /** {@code id} goes without {@code minecraft:}. Null when Minecraft has no such block, or is not there. */
    public Map<String, Set<String>> of(String id) {
        if (known.size() > 4096) known.clear();
        return known.computeIfAbsent(id, key -> {
            byte[] file = id.matches("[a-z0-9_./-]+") ? files.get().read("blockstates/" + id + ".json") : null;
            if (file == null) return null;
            Map<String, Set<String>> all = new TreeMap<>();
            try {
                JsonObject json = JsonParser.parseString(new String(file, StandardCharsets.UTF_8)).getAsJsonObject();
                if (json.has("variants")) for (String variant : json.getAsJsonObject("variants").keySet()) {
                    for (String property : variant.split(",")) {
                        int equals = property.indexOf('=');
                        if (equals > 0) all.computeIfAbsent(property.substring(0, equals), name -> new TreeSet<>()).add(property.substring(equals + 1));
                    }
                }
                if (json.has("multipart")) for (JsonElement part : json.getAsJsonArray("multipart")) if (part.getAsJsonObject().has("when")) when(part.getAsJsonObject().get("when"), all);
            } catch (RuntimeException | StackOverflowError e) {
                // A damaged resource pack: it is placed as it comes.
            }
            return all;
        });
    }

    private static void when(JsonElement when, Map<String, Set<String>> all) {
        if (when.isJsonArray()) when.getAsJsonArray().forEach(each -> when(each, all));
        else when.getAsJsonObject().entrySet().forEach(entry -> {
            if (entry.getKey().equals("OR") || entry.getKey().equals("AND")) when(entry.getValue(), all);
            else all.computeIfAbsent(entry.getKey(), name -> new TreeSet<>()).addAll(Set.of(entry.getValue().getAsString().replace("!", "").split("\\|")));
        });
    }
}
