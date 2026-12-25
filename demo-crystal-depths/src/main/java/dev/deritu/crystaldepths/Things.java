package dev.deritu.crystaldepths;

import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.Images;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.minecraft.Avatar;
import dev.deritu.blockgine.minecraft.Glint;
import dev.deritu.blockgine.minecraft.ItemModels;
import dev.deritu.blockgine.minecraft.LiquidSheet;
import dev.deritu.blockgine.minecraft.MinecraftFiles;
import dev.deritu.blockgine.minecraft.ParticleSheet;
import dev.deritu.blockgine.minecraft.SkySheet;
import dev.deritu.blockgine.net.PlayerSkin;
import java.io.IOException;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The items and the players as Minecraft shows them. Another thread makes them, so whoever asks gets null in the first frames and
 * asks again. Only the last ones used are kept.
 */
public final class Things implements AutoCloseable {
    /** What the game takes from the Minecraft that runs it. */
    public interface Source {
        MinecraftFiles files();

        /** The skin of who plays on this computer, or null while it is not known. The same object until it changes. */
        Skin skin();

        /** Changes when the player chooses other resource packs. */
        int version();
    }

    /** A PNG of 64 x 64 pixels. {@code slim} is for thin arms. */
    public record Skin(byte[] png, boolean slim) {}

    /** {@code placed} takes the model to where it is seen: a hand, the head or the floor. {@code size} is how large it is on the floor, next to its model. */
    record Item(BakedMesh mesh, Map<ItemModels.Place, Matrix4f> placed, float size) {}

    /** What a player looks like. {@code skin} is null for the one that Minecraft gives to whoever has none, chosen by {@code number}. {@code enchanted} has a bit for each of the others. */
    record Outfit(Skin skin, int number, String head, String chest, String legs, String feet, int enchanted) {}

    /** Every enchantment looks the same, so {@code ware} never has one. */
    private record Model(Ware ware, boolean enchanted) {}

    /** The picture where the head of a player is, from the front at 8, 8 and, with a {@code hat}, at 40, 8. It is 64 pixels wide and so many {@code high}. */
    record Face(ModelData.Texture skin, int height, boolean hat) {}

    private record Icon(String code, int size) {}

    private static final System.Logger LOG = System.getLogger("CrystalDepths");
    private static final int ITEMS = 256, OUTFITS = 24, ICONS = 256;
    private static final float LARGEST = 0.6f;
    private static final Source NOTHING = new Source() {
        @Override
        public MinecraftFiles files() {
            return path -> null;
        }

        @Override
        public Skin skin() {
            return null;
        }

        @Override
        public int version() {
            return 0;
        }
    };

    private static final Executor ALONE = Runnable::run;

    private final Source source;
    private final Executor worker, loader;
    private final Map<Model, CompletableFuture<Item>> items = kept(ITEMS);
    private final Map<Outfit, CompletableFuture<BakedMesh>> outfits = kept(OUTFITS);
    private final Map<Outfit, CompletableFuture<Face>> faces = kept(OUTFITS);
    private final Map<Icon, CompletableFuture<byte[]>> icons = kept(ICONS);
    private final Map<Integer, CompletableFuture<ParticleSheet>> particles = kept(1);
    private final Map<Integer, CompletableFuture<LiquidSheet>> liquids = kept(1);
    private final Map<Integer, CompletableFuture<ModelData.Texture>> skies = kept(1);
    /** The own skin as the others get it, and from which one it was made. */
    private CompletableFuture<PlayerSkin> shared;
    private Skin sharedFrom, sharedSkin;
    private ItemModels models;
    private int version;

    /** Without Minecraft: everything is a simple shape, and it is there at once. */
    public Things() {
        this(NOTHING, ALONE, ALONE);
    }

    public Things(Source source) {
        this(source, thread("Crystal Depths models"), thread("Crystal Depths levels"));
    }

    Things(Source source, Executor worker, Executor loader) {
        this.source = source;
        this.worker = worker;
        this.loader = loader;
        version = source.version();
        models = new ItemModels(source.files());
        // The list of items is read the first time that somebody asks for one, which would be in the middle of a frame.
        Goods.at(1);
        // And what they are worth, when the first enemy falls.
        for (int i = 0; i < 8; i++) Drops.pick(new Random(i), 1, new BitSet());
    }

    private static Executor thread(String name) {
        return Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name(name).factory());
    }

    /** The saves in a folder, written on a thread of their own. Without Minecraft they are written at once, like all the rest. */
    SaveStore saves(Path folder) {
        return loader == ALONE ? new SaveStore(folder, ALONE) : new SaveStore(folder);
    }

    /** Where whole levels are prepared, while the models of the items go on being made. Without Minecraft it is the thread that asks. */
    Executor loader() {
        return loader;
    }

    /** Whether some item, player or particle that was asked for is not there yet. */
    synchronized boolean making() {
        for (var made : List.of(items, outfits, particles, liquids)) for (CompletableFuture<?> each : made.values()) if (!each.isDone()) return true;
        return false;
    }

    private static <K, V> Map<K, V> kept(int most) {
        return new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > most;
            }
        };
    }

    /** With another number, all that was given before is old. */
    public synchronized int version() {
        if (version != source.version()) {
            version = source.version();
            items.clear();
            outfits.clear();
            faces.clear();
            icons.clear();
            particles.clear();
            liquids.clear();
            models = new ItemModels(source.files());
        }
        return version;
    }

    private synchronized <K, V> V ask(Map<K, CompletableFuture<V>> made, K key, Supplier<V> maker) {
        version();
        return made.computeIfAbsent(key, k -> CompletableFuture.supplyAsync(maker, worker)).getNow(null);
    }

    /** A resource pack may bring anything: what cannot be drawn is not seen. */
    private static BakedMesh mesh(String name, Supplier<ModelData> maker) {
        try {
            ModelData model = maker.get().crisp();
            model.validate();
            return new BakedMesh(model);
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Cannot show " + name, e);
            return new BakedMesh(new ModelData(name));
        }
    }

    /** The particles of Minecraft, or null while there are none. */
    ParticleSheet particles() {
        MinecraftFiles files = source.files();
        return ask(particles, 0, () -> ParticleSheet.read(files));
    }

    /** The water and the lava of Minecraft, or null while they are not there. */
    LiquidSheet liquids() {
        MinecraftFiles files = source.files();
        return ask(liquids, 0, () -> LiquidSheet.read(files));
    }

    /** The sun, the clouds and the rain of Minecraft, or null while they are not there. */
    ModelData.Texture sky() {
        MinecraftFiles files = source.files();
        return ask(skies, 0, () -> SkySheet.read(files));
    }

    /** By {@link Goods#number}. */
    Item item(int number) {
        return item(Ware.of(Goods.at(number)));
    }

    /** The one of a {@link Look}, which shines or not. */
    Item item(int number, boolean enchanted) {
        Goods goods = Goods.at(number);
        return goods == null ? null : item(new Model(Ware.of(goods), enchanted));
    }

    /** How Minecraft holds one of its items there. Only while a level loads: it may read a file. */
    Matrix4f placed(String id, ItemModels.Place place) {
        ItemModels from;
        synchronized (this) {
            from = models;
        }
        return new Matrix4f(from.placed(id, place));
    }

    /** The colour of what a potion has inside, or 0. */
    private static int inside(Ware ware) {
        return ware.brew() == null ? 0 : ware.brew().color();
    }

    Item item(Ware ware) {
        return ware == null ? null : item(new Model(ware.enchanted() ? Ware.of(ware.goods()) : ware, ware.enchanted()));
    }

    private synchronized Item item(Model model) {
        Goods goods = model.ware.goods();
        ItemModels from = models;
        return ask(items, model, () -> {
            Map<ItemModels.Place, Matrix4f> placed = new EnumMap<>(ItemModels.Place.class);
            for (ItemModels.Place place : ItemModels.Place.values()) placed.put(place, from.placed(goods.id, place));
            BakedMesh mesh = mesh(goods.id, () -> model.enchanted ? Glint.on(copy(from.model(goods.id))) : from.model(goods.id, inside(model.ware)));
            Matrix4f ground = settled(mesh, placed.get(ItemModels.Place.GROUND));
            placed.put(ItemModels.Place.GROUND, ground);
            return new Item(mesh, placed, ground.getScale(new Vector3f()).y);
        });
    }

    /** Another one with the same shape, for the materials to change. */
    static ModelData copy(ModelData model) {
        ModelData copy = new ModelData(model.name);
        copy.nodes.addAll(model.nodes);
        copy.primitives.addAll(model.primitives);
        copy.materials.addAll(model.materials);
        copy.textures.addAll(model.textures);
        return copy;
    }

    /** The item as it lies on the floor of the game, in one piece. */
    static BakedMesh lying(Item item) {
        return still(item.mesh(), new Matrix4f().scaling(DepthsView.DROP_SIZE).mul(item.placed().get(ItemModels.Place.GROUND)));
    }

    /** A model at rest, moved and scaled, in one piece. */
    static BakedMesh still(BakedMesh mesh, Matrix4f ground) {
        ModelData model = new ModelData(mesh.model.name);
        model.nodes.add(new ModelData.Node("floor", -1, new Vector3f(), new Quaternionf(), new Vector3f(1)));
        model.materials.addAll(mesh.model.materials);
        model.textures.addAll(mesh.model.textures);
        Matrix3f turned = ground.normal(new Matrix3f());
        Vector3f v = new Vector3f();
        int at = 0;
        for (ModelData.Primitive p : mesh.model.primitives) {
            float[] positions = new float[p.vertexCount() * 3], normals = new float[positions.length];
            for (int i = 0; i < positions.length; i += 3, at += BakedMesh.STRIDE) {
                ground.transformPosition(v.set(mesh.rest[at], mesh.rest[at + 1], mesh.rest[at + 2]));
                for (int k = 0; k < 3; k++) positions[i + k] = v.get(k);
                turned.transform(v.set(mesh.rest[at + 3], mesh.rest[at + 4], mesh.rest[at + 5])).normalize();
                for (int k = 0; k < 3; k++) normals[i + k] = v.get(k);
            }
            model.primitives.add(new ModelData.Primitive(0, -1, p.material(), positions, normals, p.uvs(), p.indices(), null, null));
        }
        return new BakedMesh(model);
    }

    /** On the floor over its middle, and never larger than the usual: what is made for a hand, such as a trident, would lie far away. */
    static Matrix4f settled(BakedMesh mesh, Matrix4f placed) {
        if (mesh.vertexCount == 0) return placed;
        Vector3f min = new Vector3f(Float.POSITIVE_INFINITY), max = new Vector3f(Float.NEGATIVE_INFINITY), v = new Vector3f();
        for (int i = 0; i < mesh.rest.length; i += BakedMesh.STRIDE) {
            placed.transformPosition(v.set(mesh.rest[i], mesh.rest[i + 1], mesh.rest[i + 2]));
            min.min(v);
            max.max(v);
        }
        float side = Math.max(max.x - min.x, Math.max(max.y - min.y, max.z - min.z));
        return new Matrix4f().scaling(Math.min(1, LARGEST / Math.max(side, 1e-3f))).translate(-(min.x + max.x) / 2, -min.y, -(min.z + max.z) / 2).mul(placed);
    }

    /** The one of who plays on this computer, or null while it is not known. */
    Skin own() {
        return source.skin();
    }

    /** The same as the others see it in a match: null while it is not ready, and for one that cannot be sent, because then they see another. */
    synchronized Skin shared() {
        Skin own = source.skin();
        if (own == null || own.png == null) return null;
        if (own != sharedFrom) {
            sharedFrom = own;
            sharedSkin = null;
            shared = CompletableFuture.supplyAsync(() -> {
                try {
                    var picture = Images.read(own.png, PlayerSkin.SIDE, 0);
                    int width = picture.getWidth(), height = picture.getHeight();
                    return width != PlayerSkin.SIDE ? null : PlayerSkin.of(picture.getRGB(0, 0, width, height, null, 0, width), own.slim);
                } catch (IOException e) {
                    LOG.log(System.Logger.Level.WARNING, "The own skin cannot be shown to the others", e);
                    return null;
                }
            }, worker);
        }
        if (shared != null && shared.isDone()) {
            PlayerSkin made = shared.isCompletedExceptionally() ? null : shared.join();
            sharedSkin = made == null ? null : new Skin(made.png(), made.slim());
            shared = null;
        }
        return sharedSkin;
    }

    /** {@code skin} is null for whoever has none: they get one of Minecraft by their number, the same on every computer. Nobody is asked about it. */
    Outfit outfit(Look look, int player, Skin skin) {
        String head = worn(look.head(), Goods.Worn.HEAD), chest = worn(look.chest(), Goods.Worn.CHEST), legs = worn(look.legs(), Goods.Worn.LEGS), feet = worn(look.feet(), Goods.Worn.FEET);
        int seen = (head == null ? 0 : 1) | (chest == null ? 0 : 2) | (legs == null ? 0 : 4) | (feet == null ? 0 : 8);
        return new Outfit(skin, player, head, chest, legs, feet, look.enchanted() >> 1 & seen);
    }

    private static String worn(int number, Goods.Worn place) {
        Goods goods = Goods.at(number);
        return goods == null || goods.worn != place ? null : goods.look;
    }

    BakedMesh hero(Outfit outfit) {
        MinecraftFiles files = source.files();
        return ask(outfits, outfit, () -> mesh("player", () -> {
            Skin own = outfit.skin;
            return Avatar.model(files, own == null ? Avatar.defaultSkin(files, outfit.number) : own.png, own == null ? Avatar.defaultSlim(outfit.number) : own.slim, outfit.head, outfit.chest, outfit.legs, outfit.feet, outfit.enchanted);
        }));
    }

    /** Null while it is not there. */
    Face face(int player, Skin skin) {
        MinecraftFiles files = source.files();
        Outfit bare = new Outfit(skin, player, null, null, null, null, 0);
        return ask(faces, bare, () -> {
            byte[] png = bare.skin == null ? Avatar.defaultSkin(files, player) : bare.skin.png;
            // Very old skins are half as high, and their hat may be one solid colour.
            boolean old = png.length > 24 && ((png[22] & 255) << 8 | png[23] & 255) == 32;
            return new Face(new ModelData.Texture("face", png, true), old ? 32 : 64, !old);
        });
    }

    /** The picture of an item, a PNG, by its {@link Ware#code} or its name. Whoever gets it keeps it. */
    public byte[] icon(String item, int size) {
        return icon(item.matches("\\d{1,9}(\\.\\d{1,9})?") ? Ware.read(item) : Ware.of(item), size);
    }

    synchronized byte[] icon(Ware ware, int size) {
        if (ware == null) return null;
        ItemModels from = models;
        Icon icon = new Icon(ware.code(), size);
        byte[] png = ask(icons, icon, () -> from.icon(ware.goods().id, size, inside(ware)));
        if (png != null) icons.remove(icon);
        return png;
    }

    @Override
    public void close() {
        for (Executor each : List.of(worker, loader)) if (each instanceof ExecutorService service) service.shutdownNow();
    }
}
