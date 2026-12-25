package dev.deritu.blockgine.fabric;

import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.RenderView;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Takes {@link RenderView#still()} to the graphics card little by little, so that no frame waits for it. When the view changes its list,
 * the old parts are drawn until all the new ones are there with their images, and those that are in both are kept.
 */
final class StillParts implements AutoCloseable {
    /** Nanoseconds of one frame for this while playing, and while a loading screen is all there is to see. */
    static final long PLAYING = 3_000_000, LOADING = 12_000_000;

    final RenderView view;
    private final SceneRenderer renderer;
    private List<RenderQueue> asked, coming = List.of();
    private final Map<RenderQueue, SceneRenderer.Uploaded> made = new IdentityHashMap<>();
    private List<SceneRenderer.Uploaded> shown = List.of();
    private boolean whole;

    StillParts(SceneRenderer renderer, RenderView view) {
        this.renderer = renderer;
        this.view = view;
    }

    /** Works for about {@code nanos}, and at least on one piece. Returns whether all that the view has now is there. */
    boolean update(long nanos) {
        long end = System.nanoTime() + nanos;
        List<RenderQueue> still = view.still();
        if (asked != still) {
            asked = still;
            whole = false;
            // A copy, because the game of a plugin may still change its list.
            coming = List.copyOf(still);
            Map<RenderQueue, SceneRenderer.Uploaded> used = new IdentityHashMap<>();
            for (RenderQueue queue : coming) if (made.containsKey(queue)) used.put(queue, made.get(queue));
            for (SceneRenderer.Uploaded part : shown) used.put(part.queue, part);
            // What was on its way for a list that is already old.
            made.forEach((queue, part) -> {
                if (!used.containsKey(queue)) part.close();
            });
            made.clear();
            made.putAll(used);
        }
        if (whole) return true;
        // The images first, because other threads decode them in the meantime.
        boolean images = true;
        for (RenderQueue queue : coming) images &= images(queue, queue.batches().keySet(), end);
        for (RenderQueue queue : coming) {
            SceneRenderer.Uploaded part = made.computeIfAbsent(queue, SceneRenderer::begin);
            while (!part.whole()) {
                SceneRenderer.more(part);
                if (System.nanoTime() > end) return false;
            }
        }
        if (!images) return false;
        List<SceneRenderer.Uploaded> now = new ArrayList<>();
        for (RenderQueue queue : coming) now.add(made.get(queue));
        // The old ones are drawn until rays can hit all of the new ones.
        if (!renderer.seenByRays(now)) return false;
        made.values().removeIf(part -> {
            if (now.contains(part)) return false;
            part.close();
            return true;
        });
        shown = now;
        return whole = true;
    }

    /** Whether what the view had in the last {@link #update} is all there. */
    boolean whole() {
        return whole;
    }

    /** Whether the images that a queue names are on the card. Takes there the ones that are decoded, until that time. */
    boolean images(RenderQueue queue, Iterable<String> keys, long end) {
        boolean all = true;
        for (String batch : keys) {
            String[] images = queue.images(batch);
            if (images == null) all &= image(queue, batch, end);
            else for (String each : images) if (each != null) all &= image(queue, each, end);
        }
        return all;
    }

    private boolean image(RenderQueue queue, String key, long end) {
        if (renderer.hasImage(key)) return true;
        if (!renderer.decoded(key, queue.texture(key)::bytes) || System.nanoTime() > end) return false;
        renderer.image(key, null);
        return true;
    }

    /** What must be drawn now. */
    List<SceneRenderer.Uploaded> visible() {
        // The view speaks of its new parts while the old ones are still drawn.
        if (!whole) return shown;
        List<SceneRenderer.Uploaded> visible = new ArrayList<>();
        for (int i = 0; i < shown.size(); i++) if (view.visible(i)) visible.add(shown.get(i));
        return visible;
    }

    /** Everything that is drawn, also out of sight. */
    List<SceneRenderer.Uploaded> all() {
        return shown;
    }

    /** Whether some part, also one on its way, has this image. */
    boolean uses(String key) {
        for (RenderQueue queue : coming) if (queue.texture(key) != null) return true;
        for (SceneRenderer.Uploaded part : shown) if (part.queue.texture(key) != null) return true;
        return false;
    }

    @Override
    public void close() {
        made.values().forEach(SceneRenderer.Uploaded::close);
        made.clear();
        shown = List.of();
        coming = List.of();
    }
}
