package dev.deritu.blockgine.minecraft;

import dev.deritu.blockgine.asset.AssetException;
import dev.deritu.blockgine.blocks.Block;
import dev.deritu.blockgine.blocks.BlockLinks;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.Volume;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.BlockGrid.Section;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Makes the geometry of the sections of a {@link BlockGrid} from the blocks of the Minecraft that is running, away from the thread that draws. */
public final class GridMesher {
    private static final int SIZE = BlockGrid.SECTION, INNER = SIZE + 2, AROUND = 3, OUTER = SIZE + 2 * AROUND, MAX_FAMILIES = 8;
    /** Less than a pixel, so that rounding never shows the picture that is next in the page. */
    private static final float INSET = 0.02f;
    private static final int STONE = 0x8C8C8C;

    /** {@code queue} is null when there is nothing to see, and {@code pages} is the version of the pictures. {@code liquids} are apart when they are more than a picture. */
    record Built(RenderQueue queue, int pages, List<Volume> liquids) {}

    /** A block in one of its states: its shapes, the sides that hide what is behind them, and its light. */
    private record Kind(Block block, List<BlockStates.Choice> choices, int closed, float glow, boolean clear, boolean leaves, boolean wet) {}

    /** The blocks of a grid by number, and those with a state that comes from their neighbours. */
    private static final class Table {
        Block[] blocks = {null};
        final Map<Block, Kind> kinds = new java.util.IdentityHashMap<>();
    }

    private final Supplier<MinecraftModels> minecraft;
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), task -> {
        Thread thread = new Thread(task, "Blockgine blocks");
        thread.setDaemon(true);
        return thread;
    });
    // From here on, only the worker.
    private MinecraftModels from;
    private BlockStates states;
    private int version;
    private AtlasPages pages = new AtlasPages();
    private final Map<List<Object>, Sprite> layered = new java.util.HashMap<>();
    private final Block water = Block.of("minecraft:water"), falling = Block.of("minecraft:water[level=8]");
    private final Map<Object, Table> tables = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Object, Table> eldest) {
            return size() > MAX_FAMILIES;
        }
    };

    public GridMesher(Supplier<MinecraftModels> minecraft) {
        this.minecraft = minecraft;
        worker.allowCoreThreadTimeOut(true);
    }

    /** It changes with the resource packs. */
    int version() {
        return minecraft.get().version();
    }

    /** {@code apart}: whether its water and its lava are given as boxes, for {@link LiquidSheet}, instead of being drawn. */
    CompletableFuture<Built> build(BlockGrid.Frozen grid, Section section, Vector3f origin, int layer, boolean apart) {
        return CompletableFuture.supplyAsync(() -> make(grid, section, origin, layer, apart), worker);
    }

    private Built make(BlockGrid.Frozen grid, Section section, Vector3f origin, int layer, boolean apart) {
        MinecraftModels now = minecraft.get();
        int packs = now.version();
        if (states == null || from != now || version != packs) {
            from = now;
            version = packs;
            states = new BlockStates(now);
            pages = new AtlasPages();
            tables.clear();
            layered.clear();
        }
        Table table = tables.computeIfAbsent(grid.family(), key -> new Table());
        if (table.blocks.length < grid.names().size()) read(table, grid.names());
        short[] near = near(grid, section);
        Vector3f corner = new Vector3f(section.x(), section.y(), section.z()).mul(SIZE).add(origin);
        RenderQueue queue = from == MinecraftModels.NONE ? plain(table, near, corner, layer) : drawn(table, near, section, corner, layer, apart);
        return new Built(queue.batches().isEmpty() ? null : queue, pages.version(), apart ? liquids(table, near, corner) : List.of());
    }

    /** The water and the lava of a section, in boxes that grow along X, then along Z and then up. */
    private static List<Volume> liquids(Table table, short[] near, Vector3f corner) {
        // How high the liquid of each place is, less than 0 for lava.
        float[] depths = new float[SIZE * SIZE * SIZE];
        boolean any = false;
        for (int i = 0; i < depths.length; i++) {
            int x = i % SIZE, z = i / SIZE % SIZE, y = i / (SIZE * SIZE);
            Block block = table.blocks[near[outer(x, y, z)]], above = table.blocks[near[outer(x, y + 1, z)]];
            boolean lava = block != null && block.id.equals("lava");
            if (block == null || !lava && !block.wet()) continue;
            depths[i] = (above != null && (lava ? above.id.equals("lava") : above.wet()) ? 1 : block.depth()) * (lava ? -1 : 1);
            any = true;
        }
        if (!any) return List.of();
        List<Volume> out = new ArrayList<>();
        for (int i = 0; i < depths.length; i++) {
            float depth = depths[i];
            if (depth == 0) continue;
            int x = i % SIZE, z = i / SIZE % SIZE, y = i / (SIZE * SIZE), x1 = x + 1, z1 = z + 1, y1 = y + 1;
            while (x1 < SIZE && depths[i + x1 - x] == depth) x1++;
            while (z1 < SIZE && same(depths, depth, x, x1, y, z1)) z1++;
            up:
            while (Math.abs(depth) == 1 && y1 < SIZE) {
                for (int row = z; row < z1; row++) if (!same(depths, depth, x, x1, y1, row)) break up;
                y1++;
            }
            for (int cy = y; cy < y1; cy++) for (int cz = z; cz < z1; cz++) java.util.Arrays.fill(depths, (cy * SIZE + cz) * SIZE + x, (cy * SIZE + cz) * SIZE + x1, 0);
            out.add(new Volume(depth < 0 ? Volume.Kind.LAVA : Volume.Kind.WATER, new Box(corner.x + x, corner.y + y, corner.z + z, corner.x + x1, corner.y + y1 - 1 + Math.abs(depth), corner.z + z1)));
        }
        return out;
    }

    private static boolean same(float[] depths, float depth, int x0, int x1, int y, int z) {
        for (int x = x0; x < x1; x++) if (depths[(y * SIZE + z) * SIZE + x] != depth) return false;
        return true;
    }

    /** All the pictures of the new names go into the pages at once: a page that changes is another picture for the card. */
    private void read(Table table, List<String> names) {
        Block[] blocks = java.util.Arrays.copyOf(table.blocks, names.size());
        for (int i = table.blocks.length; i < blocks.length; i++) {
            blocks[i] = Block.of(names.get(i));
            if (from == MinecraftModels.NONE) continue;
            for (BlockStates.Choice choice : kind(table, blocks[i]).choices) for (BlockStates.Shape shape : choice.shapes()) for (BlockStates.Face face : shape.faces()) pages.spot(face.sprite());
        }
        table.blocks = blocks;
    }

    private Kind kind(Table table, Block block) {
        Kind kind = table.kinds.get(block);
        if (kind != null) return kind;
        List<BlockStates.Choice> choices = block.air() || from == MinecraftModels.NONE ? List.of() : states.of(block.id, block.state, -1, new ArrayList<>()).stream().map(this::flat).toList();
        int closed = 0;
        for (BlockStates.Choice choice : choices) {
            int always = 63;
            for (BlockStates.Shape shape : choice.shapes()) always &= shape.closed();
            closed |= always;
        }
        kind = new Kind(block, choices, closed, BlocksImporter.glow(block.id, block.state), BlocksImporter.clear(block.id), block.id.endsWith("_leaves"), block.wet());
        table.kinds.put(block, kind);
        return kind;
    }

    private BlockStates.Choice flat(BlockStates.Choice choice) {
        return new BlockStates.Choice(choice.shapes().stream().map(this::flat).toList(), choice.until());
    }

    /** The same shape with a single face where one lies over another, such as the grass over the side of its block: cutting it out would take many triangles. */
    private BlockStates.Shape flat(BlockStates.Shape shape) {
        List<BlockStates.Face> faces = new ArrayList<>();
        for (BlockStates.Face face : shape.faces()) {
            int under = -1;
            for (int i = 0; i < faces.size() && !face.sprite().opaque(); i++) {
                BlockStates.Face other = faces.get(i);
                ItemModels.Side a = face.side(), b = other.side();
                if (other.sprite().opaque() && other.cull() == face.cull() && other.glow() == face.glow() && a.a().equals(b.a(), 1e-4f) && a.b().equals(b.b(), 1e-4f) && a.d().equals(b.d(), 1e-4f)
                        && java.util.Arrays.equals(a.uv(), b.uv())) under = i;
            }
            if (under < 0) faces.add(face);
            else {
                BlockStates.Face other = faces.get(under);
                Sprite both = layered.computeIfAbsent(List.of(other.sprite(), other.color(), face.sprite(), face.color()), key -> Sprite.over(List.of(other.sprite(), face.sprite()), List.of(other.color(), face.color())));
                faces.set(under, new BlockStates.Face(both, 0xFFFFFF, face.glow(), other.side(), other.cull()));
            }
        }
        return new BlockStates.Shape(faces, shape.closed(), shape.specials(), shape.turn());
    }

    /** The numbers of the blocks of a section and of the three around it on each side: the state of a neighbour depends on those that are up to two places from it. */
    private static short[] near(BlockGrid.Frozen grid, Section section) {
        short[] near = new short[OUTER * OUTER * OUTER];
        for (int sy = -1; sy <= 1; sy++) for (int sz = -1; sz <= 1; sz++) for (int sx = -1; sx <= 1; sx++) {
            short[] cells = grid.sections().get(new Section(section.x() + sx, section.y() + sy, section.z() + sz));
            if (cells == null) continue;
            for (int y = Math.max(-AROUND, sy * SIZE); y < Math.min(SIZE + AROUND, sy * SIZE + SIZE); y++) for (int z = Math.max(-AROUND, sz * SIZE); z < Math.min(SIZE + AROUND, sz * SIZE + SIZE); z++) {
                int x = Math.max(-AROUND, sx * SIZE), end = Math.min(SIZE + AROUND, sx * SIZE + SIZE);
                System.arraycopy(cells, BlockGrid.cell(x, y, z), near, outer(x, y, z), end - x);
            }
        }
        return near;
    }

    private static int outer(int x, int y, int z) {
        return ((y + AROUND) * OUTER + z + AROUND) * OUTER + x + AROUND;
    }

    private RenderQueue drawn(Table table, short[] near, Section section, Vector3f corner, int layer, boolean apart) {
        Mesh mesh = new Mesh();
        Kind[] linked = new Kind[INNER * INNER * INNER];
        int bx = section.x() * SIZE, by = section.y() * SIZE, bz = section.z() * SIZE;
        List<String> warnings = new ArrayList<>();
        try {
            // From above, where the camera is, so that a graphics card finds first what covers the rest.
            for (int y = SIZE - 1; y >= 0; y--) for (int z = 0; z < SIZE; z++) for (int x = 0; x < SIZE; x++) {
                Kind kind = linked(table, near, linked, x, y, z);
                if (kind == null) continue;
                int hidden = 0, dry = 0;
                for (int i = 0; i < 6; i++) {
                    int[] side = BlockStates.SIDES[i];
                    Kind next = linked(table, near, linked, x + side[0], y + side[1], z + side[2]);
                    if (next == null) continue;
                    // The names of the sides go in pairs.
                    boolean closed = (next.closed >> (i ^ 1) & 1) != 0;
                    if (closed || next.block.id.equals(kind.block.id) && (kind.clear || kind.leaves && (outside(table, near, x, y, z) || !outside(table, near, x + side[0], y + side[1], z + side[2])))) hidden |= 1 << i;
                    if (closed || next.wet) dry |= 1 << i;
                }
                if (hidden == 63 && kind.closed == 63 || apart && (kind.block.id.equals("water") || kind.block.id.equals("lava"))) continue;
                Matrix4f to = new Matrix4f().translation(corner.x + x, corner.y + y, corner.z + z);
                int chance = BlocksImporter.chance(bx + x, by + y, bz + z) >>> 8;
                boolean liquid = kind.block.id.equals("water");
                // There is no wind under water.
                mesh.sway = kind.wet ? Sway.NONE : Sway.of(kind.block);
                mesh.floor = corner.y + y;
                if (!liquid) for (BlockStates.Choice choice : kind.choices) BlocksImporter.add(mesh, states, choice.at(chance), to, hidden, kind.glow, "", warnings);
                mesh.sway = Sway.NONE;
                if (!kind.wet || apart) continue;
                Kind over = linked(table, near, linked, x, y + 1, z);
                Kind pool = over != null && over.wet ? kind(table, falling) : liquid ? kind : kind(table, water);
                for (BlockStates.Choice choice : pool.choices) BlocksImporter.add(mesh, states, choice.at(0), to, dry, 0, "", warnings);
            }
        } catch (AssetException e) {
            // Too many faces: what there is of them is seen.
        }
        RenderQueue queue = new RenderQueue();
        // All of them first, so that a page is not used before it is whole.
        mesh.each((sprite, color, glow, roughness, metallic, positions, normals, uvs, indices, sways) -> pages.spot(sprite));
        mesh.each((sprite, color, glow, roughness, metallic, positions, normals, uvs, indices, sways) -> {
            AtlasPages.Spot spot = pages.spot(sprite);
            for (float uv : uvs) if (uv < -1e-3f || uv > 1.001f) spot = null;
            if (spot == null) {
                queue.add(pages.alone(sprite), positions, normals, uvs, indices, color, glow, roughness, metallic, layer, sways);
                return;
            }
            for (int i = 0; i < uvs.length; i += 2) {
                uvs[i] = (spot.x() + Math.clamp(uvs[i] * sprite.width, INSET, sprite.width - INSET)) / AtlasPages.SIDE;
                uvs[i + 1] = (spot.y() + Math.clamp(uvs[i + 1] * sprite.height, INSET, sprite.height - INSET)) / AtlasPages.SIDE;
            }
            queue.add(pages.texture(spot.page()), positions, normals, uvs, indices, color, glow, roughness, metallic, layer, sways);
        });
        return queue;
    }

    /** Whether leaves are at the outside of the tree. The next ones are seen through their holes, and those behind are not. */
    private static boolean outside(Table table, short[] near, int x, int y, int z) {
        for (int[] side : BlockStates.SIDES) {
            int ox = x + side[0], oy = y + side[1], oz = z + side[2];
            Block next = table.blocks[near[outer(ox, oy, oz)]];
            if (next == null || !next.full()) return true;
        }
        return false;
    }

    /** What there is up to one place outside of the section, with its state. */
    private Kind linked(Table table, short[] near, Kind[] linked, int x, int y, int z) {
        Block block = table.blocks[near[outer(x, y, z)]];
        if (block == null) return null;
        int at = ((y + 1) * INNER + z + 1) * INNER + x + 1;
        if (linked[at] == null) linked[at] = kind(table, BlockLinks.of(block, (dx, dy, dz) -> table.blocks[near[outer(x + dx, y + dy, z + dz)]]));
        return linked[at];
    }

    /** Without Minecraft, grey boxes where it is solid. */
    private RenderQueue plain(Table table, short[] near, Vector3f corner, int layer) {
        RenderQueue queue = new RenderQueue();
        Kind[] linked = new Kind[INNER * INNER * INNER];
        for (int y = 0; y < SIZE; y++) for (int z = 0; z < SIZE; z++) for (int x = 0; x < SIZE; x++) {
            Kind kind = linked(table, near, linked, x, y, z);
            if (kind == null) continue;
            for (float[] box : kind.block.boxes()) for (int i = 0; i < 6; i++) {
                int[] side = BlockStates.SIDES[i];
                Block next = table.blocks[near[outer(x + side[0], y + side[1], z + side[2])]];
                if (next != null && next.full() && kind.block.full()) continue;
                ItemModels.Side face = ItemModels.side(new Matrix4f(), BlockStates.NAMES.get(i), new Vector3f(box[0], box[1], box[2]), new Vector3f(box[3], box[4], box[5]), new com.google.gson.JsonObject());
                float[] positions = new float[12], normals = new float[12];
                Vector3f[] corners = {face.a(), face.b(), new Vector3f(face.b()).add(face.d()).sub(face.a()), face.d()};
                for (int c = 0; c < 4; c++) for (int k = 0; k < 3; k++) {
                    positions[c * 3 + k] = corners[c].get(k) + corner.get(k) + (k == 0 ? x : k == 1 ? y : z);
                    normals[c * 3 + k] = side[k];
                }
                queue.add(null, positions, normals, new float[8], new int[] {0, 1, 2, 0, 2, 3}, STONE, 0, 1, 0, layer);
            }
        }
        return queue;
    }
}
