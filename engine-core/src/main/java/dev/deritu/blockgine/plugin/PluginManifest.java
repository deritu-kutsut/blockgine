package dev.deritu.blockgine.plugin;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.util.List;

/** The {@code blockgine-plugin.json} at the root of a plugin. */
public record PluginManifest(String id, String name, String version, String engine, String main, List<String> dependencies, List<Permission> permissions) {
    public PluginManifest {
        if (id == null || !id.matches("[a-z0-9_-]{1,64}")) throw new IllegalArgumentException("Invalid plugin id: " + id);
        if (version == null || engine == null || main == null) throw new IllegalArgumentException(id + ": version, engine and main are required");
        name = name == null || name.isBlank() ? id : name;
        // They are shown to the person who has to decide, so they cannot hide anything.
        if (name.length() > 40 || version.length() > 20 || (name + version).chars().anyMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.FORMAT)) {
            throw new IllegalArgumentException(id + ": invalid name or version");
        }
        if (!engine.matches("\\d{1,4}(\\.\\d{1,4}){0,2}")) throw new IllegalArgumentException(id + ": invalid engine version");
        dependencies = dependencies == null ? List.of() : List.copyOf(dependencies);
        if (permissions != null && permissions.stream().anyMatch(java.util.Objects::isNull)) throw new IllegalArgumentException(id + ": unknown permission");
        permissions = permissions == null ? List.of() : List.copyOf(permissions);
    }

    public static PluginManifest parse(String json) {
        PluginManifest manifest;
        try {
            manifest = new Gson().fromJson(json, PluginManifest.class);
        } catch (JsonParseException e) {
            throw new IllegalArgumentException("Invalid plugin manifest", e);
        } catch (RuntimeException e) {
            // Gson hides the reason of the constructor inside its own exception.
            throw e.getCause() instanceof IllegalArgumentException reason ? reason : new IllegalArgumentException("Invalid plugin manifest", e);
        }
        if (manifest == null) throw new IllegalArgumentException("Invalid plugin manifest");
        return manifest;
    }

    /** Whether its code can only reach what the engine gives to plugins. If not it can do whatever a program can. */
    public boolean contained() {
        return !permissions.contains(Permission.FULL_ACCESS);
    }

    /** {@code engine} is the oldest version it works with; a different major version never matches. */
    public boolean supports(String engineVersion) {
        String[] need = engine.split("\\."), have = engineVersion.split("\\.");
        if (!need[0].equals(have[0])) return false;
        for (int i = 1; i < 3; i++) {
            int a = i < need.length ? Integer.parseInt(need[i]) : 0, b = i < have.length ? Integer.parseInt(have[i]) : 0;
            if (a != b) return b > a;
        }
        return true;
    }
}
