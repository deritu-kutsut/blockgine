package dev.deritu.crystaldepths;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.blocks.Block;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.logic.MovingPart;
import dev.deritu.blockgine.minecraft.BlocksImporter;
import dev.deritu.blockgine.minecraft.BlocksImporter.Placed;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Which blocks of Minecraft a level is made of, because everything sounds like its block. */
final class Ground {
    /** What does not say its block sounds like this one. */
    static final String USUAL = "stone";
    /** How far under and over the feet a floor may be. */
    private static final float DEEP = 0.6f, HIGH = 0.15f;

    /** A model of the level. {@code reach} is the furthest that one of its blocks is from it, {@code from} takes the world to it, and {@code part} moves it, or is null. */
    private record Piece(Vector3f at, float reach, Matrix4f from, MovingPart part, List<Placed> blocks) {}

    private final AssetDatabase assets;
    private final Map<String, List<Placed>> read = new HashMap<>();
    private final List<Piece> pieces = new ArrayList<>();

    /** The blocks of a grid by their numbers, and where it is. */
    private record Built(Vector3f at, BlockGrid.Frozen blocks, List<Block> kinds) {}

    private final List<Built> grids = new ArrayList<>();

    Ground(AssetDatabase assets, Scene level) {
        this.assets = assets;
        List<MovingPart> parts = MovingPart.of(level, null);
        for (ModelRenderer look : level.all(ModelRenderer.class)) {
            List<Placed> blocks = blocks(look.model);
            // Enemies and items are not a floor.
            if (blocks.isEmpty() || look.entity().get(Foe.class) != null || look.entity().get(Pickup.class) != null) continue;
            Matrix4f world = look.entity().worldMatrix();
            float reach = 0;
            for (Placed block : blocks) reach = Math.max(reach, world.transformDirection(new Vector3f(block.min()).absolute().max(new Vector3f(block.max()).absolute())).length());
            Entity carrier = MovingPart.carrier(look.entity());
            MovingPart part = parts.stream().filter(p -> p.mover.entity() == carrier).findFirst().orElse(null);
            pieces.add(new Piece(world.getTranslation(new Vector3f()), reach, world.invert(new Matrix4f()), part, blocks));
        }
        for (BlockGrid grid : level.all(BlockGrid.class)) {
            BlockGrid.Frozen frozen = grid.freeze();
            List<Block> kinds = new ArrayList<>();
            for (String name : frozen.names()) kinds.add(name == null ? null : Block.of(name));
            grids.add(new Built(grid.entity().worldMatrix().getTranslation(new Vector3f()), frozen, kinds));
        }
    }

    /** The blocks of a model, or none when it is not made of them. */
    private List<Placed> blocks(String model) {
        return read.computeIfAbsent(model == null ? "" : model, name -> {
            if (!name.endsWith(".blocks")) return List.of();
            try {
                return BlocksImporter.placed(assets.read(ResourceId.parse(name)));
            } catch (RuntimeException e) {
                return List.of();
            }
        });
    }

    /** The first block of what an entity looks like that {@code wanted} takes, or null. */
    String of(Entity entity, Predicate<String> wanted) {
        ModelRenderer look = entity == null ? null : entity.get(ModelRenderer.class);
        return look == null ? null : of(look.model, wanted);
    }

    String of(String model, Predicate<String> wanted) {
        return blocks(model).stream().map(Placed::id).filter(wanted).findFirst().orElse(null);
    }

    /** Where there is one of these blocks, one place for each model and for each section of a grid. */
    List<Vector3f> places(Predicate<String> wanted) {
        List<Vector3f> places = new ArrayList<>();
        for (Piece piece : pieces) if (piece.blocks.stream().anyMatch(block -> wanted.test(block.id()))) places.add(piece.at);
        for (Built grid : grids) {
            List<Boolean> takes = grid.kinds.stream().map(kind -> kind != null && wanted.test(kind.id)).toList();
            if (takes.contains(true)) grid.blocks.sections().forEach((section, cells) -> {
                int i = 0, size = BlockGrid.SECTION;
                while (i < cells.length && !takes.get(cells[i])) i++;
                if (i < cells.length) places.add(new Vector3f(section.x() * size + i % size + 0.5f, section.y() * size + i / (size * size) + 0.5f, section.z() * size + i / size % size + 0.5f).add(grid.at));
            });
        }
        return places;
    }

    /** The block that somebody stands on. {@code states} says where the moving parts are. */
    String under(float x, float y, float z, Map<Integer, EntityState> states) {
        String found = USUAL;
        float highest = Float.NEGATIVE_INFINITY;
        for (Piece piece : pieces) {
            Vector3f point = new Vector3f(x, y, z);
            EntityState state = piece.part == null ? null : states.get(piece.part.id);
            if (state != null) piece.part.matrix(state).invert().transformPosition(point);
            if (point.distance(piece.at) > piece.reach + DEEP) continue;
            float down = piece.from.transformDirection(new Vector3f(0, 1, 0)).y;
            piece.from.transformPosition(point);
            for (Placed block : piece.blocks) {
                float over = block.max().y - point.y;
                if (point.x < block.min().x || point.x > block.max().x || point.z < block.min().z || point.z > block.max().z) continue;
                if (over > HIGH * down || over < -DEEP * down || over / down <= highest) continue;
                highest = over / down;
                found = block.id();
            }
        }
        for (Built grid : grids) {
            int cx = (int) Math.floor(x - grid.at.x), cz = (int) Math.floor(z - grid.at.z);
            // From the one that the feet are in down to the one that is deep under them: the carpet comes before its floor.
            for (int cy = (int) Math.floor(y - grid.at.y + HIGH); cy >= (int) Math.floor(y - grid.at.y - DEEP); cy--) {
                Block block = grid.kinds.get(grid.blocks.number(cx, cy, cz));
                if (block == null) continue;
                // Snow of a single layer is not solid, but it is heard.
                for (float[] box : block.id.equals("snow") && block.boxes().length == 0 ? new float[][] {new float[6]} : block.boxes()) {
                    float over = grid.at.y + cy + box[4] - y;
                    if (over > HIGH || over < -DEEP || over <= highest) continue;
                    highest = over;
                    found = block.id;
                }
            }
        }
        return found;
    }
}
