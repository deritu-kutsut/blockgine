package dev.deritu.blockgine.editor;

import dev.deritu.blockgine.blocks.Block;
import dev.deritu.blockgine.blocks.BlockPiece;
import dev.deritu.blockgine.blocks.BlockPlace;
import dev.deritu.blockgine.blocks.GridRay;
import dev.deritu.blockgine.blocks.StructureFile;
import dev.deritu.blockgine.minecraft.BlockProperties;
import dev.deritu.blockgine.minecraft.GridView;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.Blueprints;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiPainter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import org.joml.Vector3f;

/** Building with blocks inside the editor: the inventory, the tools and what the mouse does with them. Each stroke of the mouse is undone at once. */
final class BuildMode {
    private enum Tool {
        PLACE("Place blocks", "Click: place   Right click or Shift: break   Middle click: pick   1-9: choose   Q, E: layer   B: stop building"),
        LINE("Line", "Drag from one end to the other   Shift: break"),
        BOX("Box", "Drag from corner to corner. The height is on the right   Shift: break"),
        PAINT("Paint", "Drag over blocks to change them for the chosen one"),
        REPLACE("Replace", "Click a block to change all those like it, in the region if there is one"),
        REGION("Region", "Drag from corner to corner   Ctrl+C: copy   R: rotate   M: mirror   Del: empty it");

        final String label, hint;

        Tool(String label, String hint) {
            this.label = label;
            this.hint = hint;
        }
    }

    private static final int SLOTS = 9, MAX_BRUSH = 32, MAX_FILL = 1_000_000, MAX_GHOST = 100_000, FAR = 300;
    private static final List<String> FIRST = List.of("stone", "grass_block", "oak_planks", "cobblestone", "oak_log", "glass", "oak_stairs", "oak_slab", "torch");

    /** What is under the pointer. {@code touched} is a block, or a place of the layer without one, {@code place} is where a new block goes, and {@code out} is the direction of the side along {@code axis}. */
    private record Spot(int[] touched, int[] place, int axis, int out, boolean high, float surface) {
        int[] side() {
            int[] side = new int[3];
            side[axis] = out;
            return side;
        }
    }

    /** From the press of the button to its release. It goes on along the side that was touched first. */
    private static final class Stroke {
        final Object before;
        final Spot start;
        final boolean breaks;
        final int[] from;
        int[] to;

        Stroke(Object before, Spot start, boolean breaks, boolean adds) {
            this.before = before;
            this.start = start;
            this.breaks = breaks;
            to = from = adds ? start.place : start.touched;
        }
    }

    boolean on;
    private final EditorView view;
    private final EditorHost host;
    private final BlockProperties properties;
    private final GridRay ray = new GridRay();
    private final String[] bar = new String[SLOTS];
    private Tool tool = Tool.PLACE;
    private int slot, grid, brush = 1, high = 1, layer;
    private boolean flat;
    private Stroke stroke;
    /** The lowest corner and the highest one, both inside, or null. */
    private int[] region;
    /** What was copied, and what goes with the pointer until Escape. */
    private BlockPiece copied, carried;
    private final Queue<Runnable> arrived = new ConcurrentLinkedQueue<>();
    /** What a click would do, made of blocks. */
    private final Scene ghost = new Scene();
    private final BlockGrid ghostGrid;
    private final BlockGrid.Frozen nothing;
    private final GridView ghostView;
    private Object ghostOf = "";
    private List<String> found = List.of();
    private Object foundFor;
    private String over;
    private BlockGrid.Frozen counted;
    private int count;

    BuildMode(EditorView view, EditorHost host) {
        this.view = view;
        this.host = host;
        properties = new BlockProperties(() -> host.assets().extensions().minecraft);
        ghostView = new GridView(host.assets().extensions().grids, true);
        ghostGrid = ghost.create("ghost").add(new BlockGrid());
        nothing = ghostGrid.freeze();
    }

    // ---- The grid ----

    void toggle() {
        on = !on;
        if (!on) {
            stop();
            return;
        }
        List<String> all = host.blocks();
        if (bar[0] == null) for (int i = 0; i < SLOTS; i++) if (all.contains("minecraft:" + FIRST.get(i))) bar[i] = "minecraft:" + FIRST.get(i);
        Entity selected = view.editor().selected();
        if (selected != null && selected.get(BlockGrid.class) != null && !Blueprints.tied(selected)) grid = selected.id();
        view.editor().select(null);
    }

    /** Another level was opened. */
    void reset() {
        grid = 0;
        region = null;
        stroke = null;
    }

    private void stop() {
        release();
        carried = null;
        ghostOf = "";
        ghostGrid.restore(nothing);
    }

    /** Whether the mouse is in the middle of something. */
    boolean busy() {
        return stroke != null;
    }

    /** The grid that is changed, or null when the scene has none yet. */
    private BlockGrid grid() {
        Entity entity = view.editor().scene().entity(grid);
        BlockGrid now = entity == null ? null : entity.get(BlockGrid.class);
        if (now != null && !Blueprints.tied(entity)) return now;
        for (BlockGrid first : grids()) {
            grid = first.entity().id();
            return first;
        }
        return null;
    }

    /** Those that can be changed here. The blocks of a blueprint are changed in it. */
    private List<BlockGrid> grids() {
        return view.editor().scene().all(BlockGrid.class).stream().filter(grid -> !Blueprints.tied(grid.entity())).toList();
    }

    private BlockGrid made() {
        BlockGrid now = grid();
        if (now != null) return now;
        Entity entity = view.editor().scene().create("Blocks");
        grid = entity.id();
        BlockGrid grid = entity.add(new BlockGrid());
        grid.swimAndClimb = true;
        return grid;
    }

    private Vector3f origin() {
        BlockGrid now = grid();
        return now == null ? new Vector3f() : now.entity().worldMatrix().getTranslation(new Vector3f());
    }

    /** Changes the grid, or leaves it as it was when it cannot be done. */
    private void edit(Consumer<BlockGrid> change) {
        boolean fresh = grid() == null;
        BlockGrid now = made();
        BlockGrid.Frozen before = now.freeze();
        try {
            change.accept(now);
        } catch (IllegalArgumentException e) {
            now.restore(before);
            view.message(host.language().sentence(String.valueOf(e.getMessage())));
        }
        if (fresh && now.sections().isEmpty()) view.editor().scene().remove(now.entity());
    }

    /** The same as a step of its own to undo. */
    private void change(Consumer<BlockGrid> change) {
        view.editor().change(() -> edit(change));
    }

    private String chosen() {
        return bar[slot];
    }

    // ---- What is under the pointer ----

    /** From the grid: where the ray begins and its direction. */
    private Vector3f[] ray() {
        Vector3f[] ray = view.ray();
        return new Vector3f[] {new Vector3f(ray[0]).sub(origin()), new Vector3f(ray[1]).normalize()};
    }

    private Spot spot(boolean wet) {
        if (!view.free()) return null;
        Vector3f[] ray = ray();
        BlockGrid now = grid();
        GridRay.Hit hit = now == null || flat ? null : this.ray.cast(now.freeze(), ray[0], ray[1], FAR, wet);
        if (hit != null) {
            int[] touched = {hit.x(), hit.y(), hit.z()}, place = touched;
            int axis = hit.outX() != 0 ? 0 : hit.outY() != 0 ? 1 : 2, out = hit.outX() + hit.outY() + hit.outZ();
            if (!BlockPlace.replaced(now.get(hit.x(), hit.y(), hit.z()))) place = new int[] {hit.x() + hit.outX(), hit.y() + hit.outY(), hit.z() + hit.outZ()};
            return new Spot(touched, place, axis, out, hit.at().y > 0.5f, touched[axis] + hit.at().get(axis));
        }
        int[] cell = along(ray, 1, layer, layer);
        return cell == null ? null : new Spot(cell, cell, 1, 1, false, layer);
    }

    /** The place where the ray crosses a plane, with {@code fixed} along its axis, or null. */
    private static int[] along(Vector3f[] ray, int axis, float surface, int fixed) {
        float distance = (surface - ray[0].get(axis)) / ray[1].get(axis);
        if (!(distance > 0 && distance < FAR)) return null;
        int[] cell = new int[3];
        for (int i = 0; i < 3; i++) cell[i] = i == axis ? fixed : (int) Math.floor(ray[0].get(i) + ray[1].get(i) * distance);
        return cell;
    }

    /** The corners of what the brush covers. */
    private int[] brushed(int[] cell, int axis) {
        int[] box = new int[6];
        for (int i = 0; i < 3; i++) {
            box[i] = cell[i] - (i == axis ? 0 : (brush - 1) / 2);
            box[i + 3] = cell[i] + (i == axis ? 0 : brush / 2);
        }
        return box;
    }

    private static int[] span(int[] a, int[] b) {
        int[] box = new int[6];
        for (int i = 0; i < 3; i++) {
            box[i] = Math.min(a[i], b[i]);
            box[i + 3] = Math.max(a[i], b[i]);
        }
        return box;
    }

    private static long volume(int[] box) {
        return (box[3] - box[0] + 1L) * (box[4] - box[1] + 1L) * (box[5] - box[2] + 1L);
    }

    private interface Cell {
        void at(int x, int y, int z);
    }

    private static void each(int[] box, Cell cell) {
        if (volume(box) > MAX_FILL) throw new IllegalArgumentException("Too many blocks at once");
        for (int y = box[1]; y <= box[4]; y++) for (int z = box[2]; z <= box[5]; z++) for (int x = box[0]; x <= box[3]; x++) cell.at(x, y, z);
    }

    /** All the places between two, without gaps. */
    private static List<int[]> line(int[] from, int[] to) {
        int steps = 0;
        for (int i = 0; i < 3; i++) steps = Math.max(steps, Math.abs(to[i] - from[i]));
        List<int[]> cells = new ArrayList<>();
        for (int step = 0; step <= steps; step++) {
            int[] cell = new int[3];
            for (int i = 0; i < 3; i++) cell[i] = from[i] + (steps == 0 ? 0 : Math.round((to[i] - from[i]) * (float) step / steps));
            cells.add(cell);
        }
        return cells;
    }

    /** The box that is being dragged, as many layers as the height says: out from the side that was touched, or into it to break. */
    private int[] dragged() {
        int[] end = stroke.to.clone();
        end[stroke.start.axis] += stroke.start.out * (stroke.breaks ? -1 : 1) * (high - 1);
        return span(stroke.from, end);
    }

    // ---- The mouse ----

    void press(boolean shift) {
        if (carried != null) {
            int[] at = carriedAt(spot(false));
            BlockPiece piece = carried;
            if (at != null) change(grid -> piece.put(grid, at[0], at[1], at[2]));
            return;
        }
        boolean breaks = shift && tool != Tool.REGION, building = !breaks && (tool == Tool.PLACE || tool == Tool.LINE || tool == Tool.BOX);
        Spot start = spot(!building);
        if (start == null) return;
        if (!breaks && tool != Tool.REGION && chosen() == null) {
            view.message(view.tr("Choose a block first"));
            return;
        }
        if (tool == Tool.REPLACE && !breaks) {
            replace(start);
            return;
        }
        if (tool == Tool.PLACE && building && doubled(start)) return;
        stroke = new Stroke(view.editor().begin(), start, breaks, building);
        go(stroke.from);
    }

    /** A slab on the other half of the same one makes it whole. */
    private boolean doubled(Spot spot) {
        BlockGrid now = grid();
        String there = now == null ? null : now.get(spot.touched[0], spot.touched[1], spot.touched[2]);
        if (there == null || !chosen().endsWith("_slab") || !there.startsWith(chosen() + "[") || spot.axis != 1 || !there.contains(spot.out > 0 ? "type=bottom" : "type=top")) return false;
        change(grid -> grid.set(spot.touched[0], spot.touched[1], spot.touched[2], chosen() + "[type=double]"));
        return true;
    }

    /** The pointer moved. */
    void drag() {
        if (stroke == null) return;
        if (tool == Tool.REGION || tool == Tool.PAINT && !stroke.breaks) {
            // These follow the shape of what there is.
            Spot now = spot(true);
            if (now != null) go(now.touched);
            return;
        }
        int[] to = along(ray(), stroke.start.axis, stroke.start.surface, stroke.from[stroke.start.axis]);
        if (to != null && !Arrays.equals(to, stroke.to)) go(to);
    }

    /** Takes the stroke to a place. Lines and boxes are only seen until the button is up. */
    private void go(int[] to) {
        List<int[]> way = line(stroke.to, to);
        stroke.to = to;
        if (tool == Tool.REGION) region = span(stroke.from, to);
        else if (tool == Tool.PAINT && !stroke.breaks) edit(grid -> way.forEach(cell -> paint(grid, cell)));
        else if (tool != Tool.LINE && tool != Tool.BOX) edit(grid -> way.forEach(cell -> stamp(grid, cell)));
    }

    void release() {
        if (stroke == null) return;
        if (tool == Tool.LINE) edit(grid -> line(stroke.from, stroke.to).forEach(cell -> stamp(grid, cell)));
        if (tool == Tool.BOX) edit(grid -> each(dragged(), (x, y, z) -> {
            if (!stroke.breaks) grid.set(x, y, z, null);
            put(grid, x, y, z);
        }));
        view.editor().end(stroke.before);
        stroke = null;
    }

    private void stamp(BlockGrid grid, int[] cell) {
        each(brushed(cell, stroke.start.axis), (x, y, z) -> put(grid, x, y, z));
    }

    /** One block of the stroke. */
    private void put(BlockGrid grid, int x, int y, int z) {
        if (stroke.breaks) {
            clear(grid, x, y, z);
            return;
        }
        List<BlockPlace.Part> parts = parts(grid, x, y, z, stroke.start);
        for (BlockPlace.Part part : parts) if (!BlockPlace.replaced(grid.get(x + part.x(), y + part.y(), z + part.z()))) return;
        for (BlockPlace.Part part : parts) grid.set(x + part.x(), y + part.y(), z + part.z(), part.name());
    }

    private List<BlockPlace.Part> parts(BlockGrid grid, int x, int y, int z, Spot spot) {
        int[] side = spot.side();
        Vector3f way = view.ray()[1];
        int look = Math.abs(way.x) > Math.abs(way.z) ? way.x > 0 ? 1 : 3 : way.z > 0 ? 2 : 0;
        return BlockPlace.parts(chosen(), properties::of, side[0], side[1], side[2], spot.high, look, (dx, dy, dz) -> grid == null ? null : grid.get(x + dx, y + dy, z + dz));
    }

    private void clear(BlockGrid grid, int x, int y, int z) {
        String there = grid.get(x, y, z);
        if (there == null) return;
        grid.set(x, y, z, null);
        int[] other = BlockPlace.partner(there);
        if (other == null) return;
        String half = grid.get(x + other[0], y + other[1], z + other[2]);
        if (half != null && Block.of(half).id.equals(Block.of(there).id)) grid.set(x + other[0], y + other[1], z + other[2], null);
    }

    private void paint(BlockGrid grid, int[] cell) {
        each(brushed(cell, stroke.start.axis), (x, y, z) -> {
            String there = grid.get(x, y, z);
            if (there != null) grid.set(x, y, z, BlockPlace.instead(there, chosen(), properties::of));
        });
    }

    private void replace(Spot spot) {
        BlockGrid now = grid();
        String there = now == null ? null : now.get(spot.touched[0], spot.touched[1], spot.touched[2]);
        if (there == null) return;
        String id = Block.of(there).id;
        int[] changed = {0};
        change(grid -> {
            BlockGrid.Frozen before = grid.freeze();
            String[] instead = new String[before.names().size()];
            for (int i = 1; i < instead.length; i++) if (Block.of(before.names().get(i)).id.equals(id)) instead[i] = BlockPlace.instead(before.names().get(i), chosen(), properties::of);
            before.sections().forEach((at, cells) -> {
                for (int i = 0; i < cells.length; i++) {
                    if (instead[cells[i]] == null) continue;
                    int size = BlockGrid.SECTION, x = at.x() * size + i % size, y = at.y() * size + i / (size * size), z = at.z() * size + i / size % size;
                    if (region != null && (x < region[0] || y < region[1] || z < region[2] || x > region[3] || y > region[4] || z > region[5])) continue;
                    if (grid.set(x, y, z, instead[cells[i]])) changed[0]++;
                }
            });
        });
        view.message(view.tr("{0} blocks changed", changed[0]));
    }

    /** The right button or the middle one was pressed and released without moving. */
    void click(int button) {
        if (stroke != null) return;
        Spot spot = spot(true);
        BlockGrid now = grid();
        String there = spot == null || now == null ? null : now.get(spot.touched[0], spot.touched[1], spot.touched[2]);
        if (there == null) return;
        if (button == 1) change(grid -> clear(grid, spot.touched[0], spot.touched[1], spot.touched[2]));
        else take(item(Block.of(there).id));
    }

    /** What the inventory calls a block: the torches on a wall are the same as the others. */
    private String item(String id) {
        String plain = "minecraft:" + id.replace("wall_", "");
        return !id.endsWith("_wall") && host.blocks().contains(plain) ? plain : id.indexOf(':') < 0 ? "minecraft:" + id : id;
    }

    /** Puts a block in the hand. If it is already in the bar that place is chosen. */
    private void take(String name) {
        int known = Arrays.asList(bar).indexOf(name);
        if (known >= 0) slot = known;
        else bar[slot] = name;
    }

    // ---- The region and what is copied ----

    /** Where a piece that goes with the pointer would begin: its middle at the pointer, on the side that is touched. */
    private int[] carriedAt(Spot spot) {
        if (spot == null) return null;
        int[] size = {carried.width(), carried.height(), carried.depth()}, at = spot.place.clone();
        for (int i = 0; i < 3; i++) at[i] -= i == spot.axis ? spot.out > 0 ? 0 : size[i] - 1 : i == 1 ? 0 : size[i] / 2;
        return at;
    }

    void copy() {
        BlockGrid now = grid();
        if (region == null || now == null) {
            view.message(view.tr("Mark a region first"));
            return;
        }
        try {
            copied = BlockPiece.of(now, region[0], region[1], region[2], region[3], region[4], region[5]);
            view.message(view.tr("{0} blocks copied. Ctrl+V places them, in this level or in another", copied.blocks()));
        } catch (IllegalArgumentException e) {
            view.message(host.language().sentence(e.getMessage()));
        }
    }

    void paste() {
        if (copied == null) view.message(view.tr("Nothing copied yet"));
        else carried = copied;
    }

    private void empty() {
        if (region != null && grid() != null) change(grid -> each(region, (x, y, z) -> grid.set(x, y, z, null)));
    }

    private void fill() {
        if (region != null && chosen() != null) change(grid -> each(region, (x, y, z) -> grid.set(x, y, z, chosen())));
    }

    /** Turns what goes with the pointer, or else the region where it is. */
    private void turn(boolean mirror) {
        if (carried != null) {
            carried = mirror ? carried.mirror() : carried.quarter();
            return;
        }
        if (region == null || grid() == null) return;
        int[] was = region;
        change(grid -> {
            BlockPiece piece = BlockPiece.of(grid, was[0], was[1], was[2], was[3], was[4], was[5]), turned = mirror ? piece.mirror() : piece.quarter();
            each(was, (x, y, z) -> grid.set(x, y, z, null));
            turned.put(grid, was[0], was[1], was[2]);
            region = new int[] {was[0], was[1], was[2], was[0] + turned.width() - 1, was[4], was[2] + turned.depth() - 1};
        });
    }

    /** Reads a building of Minecraft, which then goes with the pointer. */
    void open(Path file) {
        host.worker().execute(() -> {
            Runnable done;
            try {
                if (Files.size(file) > StructureFile.MAX_FILE) throw new IllegalArgumentException("The file is too large");
                StructureFile.Read read = StructureFile.read(Files.readAllBytes(file));
                done = () -> carry(file.getFileName().toString(), read);
            } catch (IOException | IllegalArgumentException e) {
                String why = e instanceof IOException ? "Damaged file" : e.getMessage();
                done = () -> view.message(view.tr("Cannot open {0}: {1}", file.getFileName(), host.language().sentence(why)));
            }
            arrived.add(done);
        });
    }

    private void carry(String file, StructureFile.Read read) {
        if (!on) toggle();
        release();
        carried = copied = read.piece();
        String said = view.tr("{0}: {1} blocks. Click to place them", file, carried.blocks());
        if (read.skipped() > 0) said += ". " + view.tr("{0} without a good name were left out", read.skipped());
        // Without Minecraft nothing is known of any of them.
        List<String> strange = properties.of("stone") == null ? List.of() : carried.names().stream().skip(1).map(name -> Block.of(name).id).distinct().filter(id -> properties.of(id) == null).toList();
        if (!strange.isEmpty()) said += ". " + view.tr("This Minecraft does not have: {0}", String.join(", ", strange.subList(0, Math.min(4, strange.size()))) + (strange.size() > 4 ? "\u2026" : ""));
        view.message(said);
    }

    // ---- Keys ----

    /** Returns whether it did something with it. */
    boolean key(String key, boolean control) {
        if (control) {
            switch (key) {
                case "key.c" -> copy();
                case "key.v" -> paste();
                // There is nothing selected for these.
                case "key.d", "key.g" -> { }
                default -> {
                    return false;
                }
            }
            return true;
        }
        if (key.matches("key\\.[1-9]")) {
            slot = key.charAt(4) - '1';
            return true;
        }
        switch (key) {
            case "key.escape" -> {
                if (carried != null) carried = null;
                else if (region != null) region = null;
                else toggle();
            }
            case "key.q" -> layer = Math.max(-BlockGrid.REACH, layer - 1);
            case "key.e" -> layer = Math.min(BlockGrid.REACH, layer + 1);
            case "key.r" -> turn(false);
            case "key.m" -> turn(true);
            case "key.delete" -> empty();
            default -> {
                return false;
            }
        }
        return true;
    }

    // ---- What is seen ----

    void update() {
        for (Runnable done; (done = arrived.poll()) != null; ) done.run();
        if (!on) return;
        Spot spot = stroke != null || carried == null && (tool != Tool.PLACE || chosen() == null) ? null : spot(false);
        BlockGrid now = grid();
        int[] at = spot == null ? null : carried != null ? carriedAt(spot) : spot.place;
        List<BlockPlace.Part> parts = spot == null || carried != null || brush > 1 ? List.of() : parts(now, at[0], at[1], at[2], spot);
        Object wanted = spot == null ? "" : List.of(carried == null ? parts : System.identityHashCode(carried), at[0], at[1], at[2], origin());
        if (wanted.equals(ghostOf)) return;
        ghostOf = wanted;
        ghostGrid.restore(nothing);
        ghostGrid.entity().transform.position.set(origin());
        try {
            for (BlockPlace.Part part : parts) ghostGrid.set(at[0] + part.x(), at[1] + part.y(), at[2] + part.z(), part.name());
            if (carried != null && spot != null && carried.cells().length <= MAX_GHOST) carried.put(ghostGrid, at[0], at[1], at[2]);
        } catch (IllegalArgumentException e) {
            // Beyond the end of the grid there is nothing to show.
            ghostGrid.restore(nothing);
        }
    }

    /** Returns whether {@link #queues} changed. */
    boolean still(Vector3f eye, float reach) {
        return ghostView.update(ghost, eye, reach);
    }

    List<RenderQueue> queues() {
        return ghostView.queues();
    }

    private void wire(int[] box, int color) {
        Vector3f o = origin();
        float out = 0.01f;
        view.wire(new Box(o.x + box[0] - out, o.y + box[1] - out, o.z + box[2] - out, o.x + box[3] + 1 + out, o.y + box[4] + 1 + out, o.z + box[5] + 1 + out), color);
    }

    /** The outlines over the scene. */
    void lines() {
        if (region != null) wire(region, GuiColors.AQUA);
        if (stroke != null) {
            if (tool == Tool.BOX) wire(dragged(), stroke.breaks ? GuiColors.RED : GuiColors.WHITE);
            if (tool == Tool.LINE) for (int[] cell : line(stroke.from, stroke.to)) wire(brushed(cell, stroke.start.axis), stroke.breaks ? GuiColors.RED : GuiColors.WHITE);
            return;
        }
        boolean adds = carried != null || tool == Tool.PLACE || tool == Tool.LINE || tool == Tool.BOX;
        Spot spot = spot(!adds);
        if (spot == null) return;
        if (carried != null) {
            int[] at = carriedAt(spot);
            wire(new int[] {at[0], at[1], at[2], at[0] + carried.width() - 1, at[1] + carried.height() - 1, at[2] + carried.depth() - 1}, GuiColors.YELLOW);
            return;
        }
        int[] cell = adds ? spot.place : spot.touched;
        wire(tool == Tool.BOX || tool == Tool.REGION || tool == Tool.REPLACE ? span(cell, cell) : brushed(cell, spot.axis), GuiColors.WHITE);
    }

    String hint() {
        return view.tr(carried != null ? "Click: place   R: rotate   M: mirror   Esc: stop" : tool.hint);
    }

    /** All the blocks, as in the creative inventory. */
    void inventory(UiPainter painter, float x, float y, float w, float h) {
        over = null;
        Object asked = List.of(view.search(), host.language().code(), host.blocks().size());
        if (!asked.equals(foundFor)) {
            foundFor = asked;
            String wanted = EditorView.plain(view.search());
            found = host.blocks().stream().filter(name -> EditorView.plain(name).contains(wanted) || EditorView.plain(host.name(name)).contains(wanted)).toList();
        }
        float side = view.edge() * 18;
        int columns = Math.max(1, (int) (w / side)), rows = Math.max(1, (int) (h / side)), all = (found.size() + columns - 1) / columns, first = view.scrolled(all, rows, side);
        for (int i = first * columns; i < Math.min(found.size(), (first + rows) * columns); i++) {
            String name = found.get(i);
            float sx = x + i % columns * side, sy = y + (i / columns - first) * side;
            Skin.slot(painter, sx, sy, side);
            if (item(painter, name, sx + view.edge(), sy + view.edge(), sx, sy, side)) over = name;
            view.hot(name, sx, sy, side, side, () -> take(name));
        }
        view.bar(painter, x + w + view.edge(), y, rows * side, first, rows, all);
    }

    /** Returns whether the pointer is over it. */
    private boolean item(UiPainter painter, String name, float x, float y, float slotX, float slotY, float side) {
        String picture = host.picture(name);
        float size = 16 * view.edge();
        if (picture != null) painter.image(picture, x, y, size, size, GuiColors.WHITE);
        if (!view.pointed(slotX, slotY, side, side)) return false;
        painter.rect(x, y, size, size, 0, GuiColors.alpha(GuiColors.WHITE, 0x50));
        return true;
    }

    /** The nine blocks at hand, over the line {@code bottom}. */
    void bar(UiPainter painter, float middle, float bottom) {
        float pixel = view.edge(), x = Math.round(middle - 91 * pixel), y = Math.round(bottom - 24 * pixel);
        boolean drawn = Skin.draw(painter, "gui:hud/hotbar", x, y, 182 * pixel, 22 * pixel);
        for (int i = 0; i < SLOTS; i++) {
            float at = x + (i * 20 + 1) * pixel;
            int number = i;
            if (!drawn) Skin.framed(painter, at, y + pixel, 20 * pixel, 20 * pixel, pixel, i == slot ? GuiColors.WHITE : GuiColors.DARK_GRAY, GuiColors.SLOT);
            else if (i == slot) Skin.draw(painter, "gui:hud/hotbar_selection", at - 2 * pixel, y - pixel, 24 * pixel, 23 * pixel);
            if (bar[i] != null && item(painter, bar[i], at + 2 * pixel, y + 3 * pixel, at, y, 20 * pixel)) over = bar[i];
            view.hot("slot " + (i + 1), at, y, 20 * pixel, 22 * pixel, () -> slot = number);
        }
    }

    void tooltip(UiPainter painter) {
        if (over != null) view.tooltip(painter, host.name(over), over);
    }

    /** The tools and their numbers. */
    void panel(UiPainter painter, float x, float y, float w, float row, float gap) {
        BlockGrid now = grid();
        if (now != null && counted != now.freeze()) count = (counted = now.freeze()).blocks();
        view.heading(painter, view.tr("Building: {0} blocks", now == null ? 0 : count), x, y, w);
        y += row + gap;
        for (Tool each : Tool.values()) {
            view.button(painter, each.label, x, y, w, row, tool == each, () -> tool = each);
            y += row + gap;
        }
        y += gap;
        y = view.number(painter, "brush", "Brush", () -> brush, value -> brush = value, 1, MAX_BRUSH, x, y, w);
        y = view.number(painter, "high", "Height", () -> high, value -> high = value, 1, BlockGrid.REACH, x, y, w);
        y = view.number(painter, "layer", "Layer", () -> layer, value -> layer = value, -BlockGrid.REACH, BlockGrid.REACH, x, y, w);
        view.button(painter, "Only this layer", x, y, w, row, flat, () -> flat = !flat);
        y += row + gap;
        List<BlockGrid> grids = grids();
        if (grids.size() > 1) {
            view.button(painter, "Next grid", x, y, w, row, false, () -> {
                grid = grids.get((grids.indexOf(grid()) + 1) % grids.size()).entity().id();
                region = null;
                view.message(view.tr("Building in {0}", grid().entity().name));
            });
            y += row + gap;
        }
        y += gap;
        if (region != null) {
            view.heading(painter, view.tr("Region: {0} x {1} x {2}", region[3] - region[0] + 1, region[4] - region[1] + 1, region[5] - region[2] + 1), x, y, w);
            y += row;
            y = view.number(painter, "top", "Top", () -> region[4], value -> region[4] = value, region[1], BlockGrid.REACH, x, y, w);
            y = view.number(painter, "bottom", "Bottom", () -> region[1], value -> region[1] = value, -BlockGrid.REACH, region[4], x, y, w);
            float half = (w - gap) / 2;
            view.button(painter, "Copy", x, y, half, row, false, this::copy);
            view.button(painter, "Fill", x + half + gap, y, half, row, false, this::fill);
            y += row + gap;
            view.button(painter, "Empty", x, y, half, row, false, this::empty);
        }
        if (region != null || carried != null) {
            float half = (w - gap) / 2;
            if (region == null) view.button(painter, "Stop", x, y, half, row, false, () -> carried = null);
            view.button(painter, "Rotate", x + half + gap, y, half, row, false, () -> turn(false));
            y += row + gap;
            view.button(painter, "Mirror", x, y, half, row, false, () -> turn(true));
            y += row + gap;
        }
        if (copied != null && carried == null) view.button(painter, "Paste", x, y, w, row, false, this::paste);
    }
}
