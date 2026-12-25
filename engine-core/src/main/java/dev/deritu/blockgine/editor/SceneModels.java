package dev.deritu.blockgine.editor;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.core.ResourceId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** The models that the editor shows. Another thread reads them, and reads all of them again when the player chooses other resource packs. */
final class SceneModels {
    /** {@code problem} says why there is no mesh. */
    private record Made(BakedMesh mesh, String problem) {}

    private static final Set<String> TOLD = Set.of("bbmodel", "gltf", "glb", "mimodel", "miobject");

    private final EditorHost host;
    private Map<String, CompletableFuture<Made>> made = new HashMap<>();
    /** The same models with other packs, until all of them are there. */
    private Map<String, CompletableFuture<Made>> next;
    private final List<CompletableFuture<Made>> waiting = new ArrayList<>();
    private int version, changes, renewals;
    private String problem;

    SceneModels(EditorHost host) {
        this.host = host;
        version = host.version();
    }

    private Made read(String id) {
        try {
            BakedMesh mesh = new BakedMesh(host.assets().model(ResourceId.parse(id)));
            if (mesh.indices.length == 0) throw new IllegalArgumentException(id + " has nothing to draw");
            return new Made(mesh.simplify(), warning(id));
        } catch (RuntimeException e) {
            // People bring any file here, and a damaged one can fail in any way.
            return new Made(null, String.valueOf(e.getMessage()));
        }
    }

    /** What a file of the creator lost on the way, or null. */
    private String warning(String id) {
        ResourceId resource = ResourceId.parse(id);
        if (!TOLD.contains(AssetDatabase.extension(resource))) return null;
        List<String> warnings = host.assets().model(resource).warnings;
        return warnings.isEmpty() ? null : warnings.getFirst();
    }

    private CompletableFuture<Made> ask(String id) {
        return CompletableFuture.supplyAsync(() -> read(id), host.worker());
    }

    /** Null while it is being read, and for one that cannot be. */
    BakedMesh get(String id) {
        if (id == null || id.isEmpty()) return null;
        CompletableFuture<Made> model = made.get(id);
        if (model == null) {
            made.put(id, model = ask(id));
            // Without another thread it is there at once, and nothing has to be drawn again.
            if (!model.isDone()) waiting.add(model);
            else if (model.join().problem != null) problem = model.join().problem;
        }
        Made now = model.getNow(null);
        return now == null ? null : now.mesh;
    }

    /** Whether it was asked for and is still being read. */
    boolean making(String id) {
        CompletableFuture<Made> model = made.get(id);
        return model != null && !model.isDone();
    }

    /** Call it in each frame. Returns what was wrong with the last one that could not be read, or null. */
    String update() {
        String told = problem;
        problem = null;
        for (var each = waiting.iterator(); each.hasNext(); ) {
            Made now = each.next().getNow(null);
            if (now == null) continue;
            each.remove();
            changes++;
            if (now.problem != null) told = now.problem;
        }
        if (version != host.version()) {
            version = host.version();
            next = new HashMap<>();
            for (String id : made.keySet()) next.put(id, ask(id));
        }
        if (next != null && next.values().stream().allMatch(CompletableFuture::isDone)) {
            made = next;
            next = null;
            waiting.clear();
            changes++;
            renewals++;
        }
        return told;
    }

    /** Whether all that was asked for is there. */
    boolean ready() {
        return waiting.stream().allMatch(CompletableFuture::isDone);
    }

    /** Goes up when a model arrives. */
    int changes() {
        return changes;
    }

    /** Goes up when all the models are others. */
    int renewals() {
        return renewals;
    }
}
