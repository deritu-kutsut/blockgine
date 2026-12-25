package dev.deritu.crystaldepths;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.minecraft.Glint;
import dev.deritu.blockgine.minecraft.ItemModels;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * What the items of a match look like: those of Minecraft as {@link Things} makes them, and the own ones as the item that their author chose, or as a
 * model of the game. The models are read when the level is prepared, never in a frame.
 */
final class OwnLooks {
    private static final System.Logger LOG = System.getLogger("CrystalDepths");
    /** An item of Minecraft that is held as a sword is, and how large the hand makes it. */
    private static final String HANDLE = "minecraft:iron_sword", BLOCK = "minecraft:stone";
    private static final float HELD = 0.85f, WORN = 0.625f;

    final Items items;
    private final Things things;
    /** By the number of the item: what is held, the same when it shines, and what flies out of it. */
    private final Map<Integer, Things.Item> plain = new HashMap<>(), shining = new HashMap<>(), flying = new HashMap<>();

    /** Without own items. */
    OwnLooks(Things things) {
        this.things = things;
        items = Items.USUAL;
    }

    OwnLooks(Items items, AssetDatabase assets, Things things) {
        this.items = items;
        this.things = things;
        for (Goods goods : items.own()) {
            ModelData model = read(assets, goods.own.model);
            if (model != null) {
                plain.put(goods.number, item(new BakedMesh(model), goods.own.size, things));
                if (goods.own.enchants) shining.put(goods.number, item(new BakedMesh(Glint.on(Things.copy(model))), goods.own.size, things));
            } else {
                // So that it is made before it is seen.
                things.item(goods.shown().number);
            }
            if (goods.use != Goods.Use.BOW) continue;
            ModelData shot = read(assets, goods.own.projectile);
            if (shot != null) flying.put(goods.number, item(new BakedMesh(shot), Math.min(1, goods.own.size), things));
            else if (projectile(goods) != null) things.item(projectile(goods).number);
        }
    }

    /** A model that is gone or damaged leaves the picture in its place. The check of the editor says so. */
    private static ModelData read(AssetDatabase assets, String model) {
        if (!isModel(model)) return null;
        try {
            ModelData read = assets.model(ResourceId.parse(model));
            return new BakedMesh(read).vertexCount == 0 ? null : read;
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "An item stays without its model " + model, e);
            return null;
        }
    }

    /** Whether a text is a model and not an item. Only models have folders. */
    static boolean isModel(String text) {
        return text.indexOf('/') > 0;
    }

    /** The item that flies out of an own weapon, or null when it is a model. */
    static Goods projectile(Goods weapon) {
        return isModel(weapon.own.projectile) ? null : Goods.of(weapon.own.projectile.strip().toLowerCase(java.util.Locale.ROOT));
    }

    /** A model stands up, with the hand at its foot. {@code size} are the metres of its longest side. */
    private static Things.Item item(BakedMesh mesh, float size, Things things) {
        Vector3f side = mesh.max.sub(mesh.min, new Vector3f()), middle = mesh.max.add(mesh.min, new Vector3f()).mul(0.5f);
        float scale = size / Math.max(1e-3f, Math.max(side.x, Math.max(side.y, side.z)));
        Map<ItemModels.Place, Matrix4f> placed = new EnumMap<>(ItemModels.Place.class);
        Matrix4f foot = new Matrix4f().scaling(scale).translate(-middle.x, -mesh.min.y, -middle.z);
        for (ItemModels.Place place : ItemModels.Place.values()) placed.put(place, switch (place) {
            // The handle of a sword is at the lower left corner of its picture, and it points to the other one.
            case RIGHT_HAND, LEFT_HAND -> things.placed(HANDLE, place).translate(-0.33f, -0.33f, 0).rotateZ((float) -Math.PI / 4).scale(1 / HELD).mul(foot);
            case HEAD -> things.placed(BLOCK, place).scale(1 / WORN).scale(scale).translate(-middle.x, -middle.y, -middle.z);
            default -> new Matrix4f(foot);
        });
        placed.put(ItemModels.Place.GROUND, Things.settled(mesh, placed.get(ItemModels.Place.GROUND)));
        return new Things.Item(mesh, placed, scale);
    }

    /** Null while it is not made, and for no item. */
    Things.Item item(int number, boolean enchanted) {
        Things.Item own = enchanted && shining.containsKey(number) ? shining.get(number) : plain.get(number);
        if (own != null) return own;
        Goods shown = items.shown(number);
        return shown == null ? null : things.item(shown.number, enchanted);
    }

    Things.Item item(Ware ware) {
        return ware.goods().own == null ? things.item(ware) : item(ware.goods().number, ware.enchanted());
    }

    /** The same for what is in the air. */
    Things.Item thrown(Ware ware) {
        Goods goods = ware.goods();
        if (goods.own == null || goods.use != Goods.Use.BOW) return item(ware);
        Things.Item model = flying.get(goods.number);
        Goods shot = projectile(goods);
        return model != null ? model : things.item(shot == null ? Ware.of("arrow") : Ware.of(shot));
    }

    /** What the item in the air points like, see {@link DepthsView}: its name in Minecraft, or empty for a model. */
    String points(Goods goods) {
        if (goods.own == null) return goods.name();
        if (goods.use != Goods.Use.BOW) return plain.containsKey(goods.number) ? "" : goods.shown().name();
        Goods shot = projectile(goods);
        return flying.containsKey(goods.number) ? "" : shot == null ? "arrow" : shot.name();
    }

    /** The models that a game has to bring for its items. */
    static List<String> models(GameItem made) {
        GameItem item = made.checked();
        return java.util.stream.Stream.of(item.model, item.kind.equals(GameItem.RANGED) ? item.projectile : "").filter(OwnLooks::isModel).toList();
    }
}
