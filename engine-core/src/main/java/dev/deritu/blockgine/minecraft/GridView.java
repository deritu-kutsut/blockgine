package dev.deritu.blockgine.minecraft;

import dev.deritu.blockgine.physics.Volume;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.BlockGrid.Section;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import org.joml.Vector3f;

/**
 * What is seen of the grids of blocks of a scene, to put into {@link dev.deritu.blockgine.render.RenderView#still}. Only the sections that changed are made
 * again, in another thread, and the old ones are seen meanwhile.
 */
public final class GridView {
    private static final int SIZE = BlockGrid.SECTION;
    /** The closest sections are drawn, and a few more are kept. With ray tracing a frame has room for about a thousand pieces. */
    private static final int MAX_SHOWN = 400, MAX_KEPT = 600, WORKING = 8;
    /** Metres beyond what is seen where the geometry waits for the camera. */
    private static final float AHEAD = 24;
    /** Two sections that change together are seen together, unless it takes longer than so many frames. */
    private static final int TOGETHER = 4;
    /** More versions of the pictures than these at once are not worth the memory. */
    private static final int MAX_PAGES = 12;

    private record Key(int entity, Section section) {}

    private static final class Grid {
        BlockGrid.Frozen blocks;
        Vector3f at;
        /** Whether its liquids are more than a picture. */
        boolean wet;
        final int layer;

        Grid(int layer) {
            this.layer = layer;
        }
    }

    private static final class Part {
        final Key key;
        final Grid grid;
        final Vector3f middle;
        RenderQueue queue;
        List<Volume> liquids = List.of();
        CompletableFuture<GridMesher.Built> work;
        boolean dirty = true;
        int pages = -1;
        float away;

        Part(Key key, Grid grid) {
            this.key = key;
            this.grid = grid;
            middle = new Vector3f(key.section.x(), key.section.y(), key.section.z()).add(0.5f, 0.5f, 0.5f).mul(SIZE).add(grid.at);
        }
    }

    private final GridMesher mesher;
    private final Map<Integer, Grid> grids = new HashMap<>();
    private final Map<Key, Part> parts = new HashMap<>();
    private List<Part> near = List.of(), shown = List.of();
    private List<RenderQueue> queues = List.of();
    private List<Volume> liquids = List.of();
    private final Vector3f from = new Vector3f(Float.NaN);
    private float reach;
    private int held, version, made;
    private final boolean ghost;

    public GridView(GridMesher mesher) {
        this(mesher, false);
    }

    /** A {@code ghost} is seen instead of what is in the same place. */
    public GridView(GridMesher mesher, boolean ghost) {
        this.mesher = mesher;
        this.ghost = ghost;
    }

    /** Looks for changes. Nothing further than {@code reach} from {@code eye} is drawn. Returns whether {@link #queues} is another list. */
    public boolean update(Scene scene, Vector3f eye, float reach) {
        boolean moved = look(scene);
        if (parts.isEmpty() && !moved) return false;
        if (version != (version = mesher.version())) for (Part part : parts.values()) part.dirty = true;
        boolean sort = moved || !(from.distance(eye) < 4) || this.reach != reach, changed = moved;
        this.reach = reach;
        if (sort) {
            from.set(eye);
            sort();
        }
        changed |= take();
        int working = 0;
        for (Part part : near) if (part.work != null) working++;
        for (Part part : near) {
            if (working >= WORKING) break;
            if (!part.dirty || part.work != null) continue;
            part.dirty = false;
            part.work = mesher.build(part.grid.blocks, part.key.section, part.grid.at, part.grid.layer, part.grid.wet);
            working++;
        }
        if (!changed && !sort) return false;
        liquids = near.stream().flatMap(part -> part.liquids.stream()).toList();
        List<Part> now = near.stream().filter(part -> part.queue != null).toList();
        List<RenderQueue> list = now.stream().map(part -> part.queue).toList();
        // The order does not matter to whoever draws them.
        boolean other = list.size() != queues.size() || !new HashSet<>(list).equals(new HashSet<>(queues));
        if (other) {
            shown = now;
            queues = list;
        }
        return other;
    }

    /** The geometry of the sections, near and far. */
    public List<RenderQueue> queues() {
        return queues;
    }

    /** The water and the lava of the grids where they are more than a picture, which {@link LiquidSheet} draws. */
    public List<Volume> liquids() {
        return liquids;
    }

    /** False when that one of {@link #queues} is too far. */
    public boolean visible(int queue) {
        return shown.get(queue).away <= reach;
    }

    /** Whether everything that can be seen is already as it is in the scene. */
    public boolean ready() {
        for (Part part : near) if (part.dirty || part.work != null) return false;
        return true;
    }

    private boolean look(Scene scene) {
        boolean any = false;
        Set<Integer> there = new HashSet<>();
        for (BlockGrid grid : scene.all(BlockGrid.class)) {
            int id = grid.entity().id();
            there.add(id);
            Grid known = grids.computeIfAbsent(id, key -> new Grid(ghost ? RenderQueue.GHOST : RenderQueue.grid(made++)));
            BlockGrid.Frozen now = grid.freeze(), before = known.blocks;
            Vector3f at = grid.entity().worldMatrix().getTranslation(new Vector3f());
            boolean wet = !ghost && Boolean.TRUE.equals(grid.swimAndClimb);
            if (now == before && at.equals(known.at) && wet == known.wet) continue;
            any = true;
            known.blocks = now;
            if (!at.equals(known.at) || wet != known.wet) {
                known.at = at;
                known.wet = wet;
                parts.keySet().removeIf(key -> key.entity == id);
                before = null;
            }
            for (Section section : now.sections().keySet()) parts.computeIfAbsent(new Key(id, section), key -> new Part(key, known));
            if (before == null || before.family() != now.family()) {
                for (Part part : parts.values()) part.dirty |= part.key.entity == id;
                parts.keySet().removeIf(key -> key.entity == id && !now.sections().containsKey(key.section));
                continue;
            }
            Set<Section> all = new HashSet<>(before.sections().keySet());
            all.addAll(now.sections().keySet());
            for (Section section : all) if (before.sections().get(section) != now.sections().get(section)) touch(id, section, before.sections().get(section), now.sections().get(section));
            parts.keySet().removeIf(key -> key.entity == id && !now.sections().containsKey(key.section));
        }
        if (grids.keySet().retainAll(there)) {
            any = true;
            parts.keySet().removeIf(key -> !there.contains(key.entity));
        }
        return any;
    }

    /** Marks a section that changed, and those around it when the change is near their edge: up to three places away, because the state of a neighbour hides or shows faces too. */
    private void touch(int id, Section section, short[] before, short[] now) {
        boolean[] around = new boolean[27];
        for (int i = 0; i < SIZE * SIZE * SIZE; i++) {
            if ((before == null ? 0 : before[i]) == (now == null ? 0 : now[i])) continue;
            int x = i % SIZE, z = i / SIZE % SIZE, y = i / (SIZE * SIZE);
            for (int sy = y < 3 ? -1 : 0; sy <= (y >= SIZE - 3 ? 1 : 0); sy++) for (int sz = z < 3 ? -1 : 0; sz <= (z >= SIZE - 3 ? 1 : 0); sz++) {
                for (int sx = x < 3 ? -1 : 0; sx <= (x >= SIZE - 3 ? 1 : 0); sx++) around[(sy + 1) * 9 + (sz + 1) * 3 + sx + 1] = true;
            }
        }
        for (int i = 0; i < 27; i++) {
            Part part = around[i] ? parts.get(new Key(id, new Section(section.x() + i % 3 - 1, section.y() + i / 9 - 1, section.z() + i / 3 % 3 - 1))) : null;
            if (part != null) part.dirty = true;
        }
    }

    private void sort() {
        // The corner may be seen when the middle is too far.
        for (Part part : parts.values()) part.away = Math.max(0, part.middle.distance(from) - SIZE * 0.87f);
        List<Part> all = new ArrayList<>(parts.values());
        all.sort(Comparator.<Part>comparingDouble(part -> part.away).thenComparing(part -> part.key.section).thenComparingInt(part -> part.key.entity));
        near = new ArrayList<>();
        for (Part part : all) {
            if (near.size() < MAX_KEPT && part.away <= reach + AHEAD) {
                near.add(part);
                if (near.size() > MAX_SHOWN) part.away = Float.MAX_VALUE;
            } else if (part.queue != null || !part.liquids.isEmpty()) {
                part.queue = null;
                part.liquids = List.of();
                part.dirty = true;
            }
        }
    }

    /** Takes what is made. */
    private boolean take() {
        int working = 0, done = 0;
        Set<Integer> pages = new HashSet<>();
        Part oldest = null;
        for (Part part : near) {
            if (part.queue != null) {
                pages.add(part.pages);
                if (oldest == null || part.pages < oldest.pages) oldest = part;
            }
            if (part.work == null) continue;
            working++;
            if (part.work.isDone()) done++;
        }
        if (pages.size() > MAX_PAGES && working == 0) for (Part part : near) if (part.queue != null && part.pages == oldest.pages) part.dirty = true;
        if (done == 0) return false;
        if (done < working && ++held < TOGETHER) return false;
        held = 0;
        boolean changed = false;
        for (Part part : near) {
            if (part.work == null || !part.work.isDone()) continue;
            CompletableFuture<GridMesher.Built> work = part.work;
            part.work = null;
            // Only a mistake of the engine ends here. What was seen stays.
            if (work.isCompletedExceptionally()) throw new IllegalStateException("Could not draw blocks", work.exceptionNow());
            changed |= part.queue != null || work.join().queue() != null || !part.liquids.isEmpty() || !work.join().liquids().isEmpty();
            part.liquids = work.join().liquids();
            part.queue = work.join().queue();
            part.pages = work.join().pages();
        }
        return changed;
    }
}
