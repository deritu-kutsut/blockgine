package dev.deritu.crystaldepths;

import dev.deritu.blockgine.animation.AnimationClip;
import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.Cutscene;
import dev.deritu.blockgine.logic.CutsceneTrack;
import dev.deritu.blockgine.logic.Downpour;
import dev.deritu.blockgine.logic.LevelEffects;
import dev.deritu.blockgine.logic.LevelVolumes;
import dev.deritu.blockgine.logic.Message;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.MovingPart;
import dev.deritu.blockgine.logic.Pushable;
import dev.deritu.blockgine.logic.PushedBox;
import dev.deritu.blockgine.logic.Roofs;
import dev.deritu.blockgine.logic.Sky;
import dev.deritu.blockgine.logic.SkyClock;
import dev.deritu.blockgine.minecraft.GridView;
import dev.deritu.blockgine.minecraft.ItemModels;
import dev.deritu.blockgine.minecraft.MobFiles;
import dev.deritu.blockgine.minecraft.MobImporter;
import dev.deritu.blockgine.minecraft.ParticleSheet;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.render.Cutaway;
import dev.deritu.blockgine.render.Layers;
import dev.deritu.blockgine.render.Heaven;
import dev.deritu.blockgine.render.LightRig;
import dev.deritu.blockgine.render.ModelInstance;
import dev.deritu.blockgine.render.Particles;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.PointLight;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.ui.Figure;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Function;
import java.util.function.IntFunction;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import dev.deritu.blockgine.render.RenderView;

/** Everything the player sees and hears of a match. It never changes the rules. */
public final class DepthsView implements RenderView {
    /** What {@link Foley} and the wind take as straight ahead. */
    private static final float CAMERA_YAW = Angle.TOP.yaw;
    /** Metres that are seen when the camera looks far ahead, and those before them where the fog begins to hide them. */
    private static final float SEEN = 46, HAZE = 26;
    /** How a camera behind the hero looks over a wall that leaves no room for it, how fast it turns by itself, in radians each second, and what it stays away from a wall. */
    private static final float[] RAISED = {Angle.BEHIND.pitch, 0.6f, 0.85f, 1.1f, 1.35f};
    private static final float SPIN = 3, SPARE = 0.3f;
    /** The steps of the camera around the hero in a whole turn, and how fast it gets there. */
    private static final int STEPS = 8;
    private static final float TURN = 9;
    /** The hole in what hides the hero, the middle of his body, and how fast a ceiling opens. */
    private static final float HOLE = 1.9f, MIDDLE = 1, OPEN = 10;
    private static final System.Logger LOG = System.getLogger("CrystalDepths");

    private static final class Visual {
        ModelInstance model;
        EntityState state;
        float scale = 1, flash, age, spin;
        /** How much of a door is in the floor, because it hides the hero. */
        float sunk;
        /** What it looks like when the level says it, or null. */
        Body body;
        /** The animations that its model does not have: it moves as a whole. */
        final Set<String> whole = new HashSet<>();
        /** The mob of Minecraft that it is, for its sounds and how it falls, or null. {@link #voice} are the seconds until it is heard again. */
        String mob;
        float voice = silence();
        /** The item of Minecraft that it is, by its number, or 0. {@link #item} is null until it is made. */
        int goods;
        /** The same item with what it carries. */
        Ware ware;
        Things.Item item;
        /** Whether {@link #item} or {@link #outfit} are of other resource packs. They are seen until the new ones are made. */
        boolean old;
        /** What a player wears and holds in {@link #model}. */
        Things.Outfit outfit;
        Look look;
        /** What hangs from its entity. */
        final List<Animated> held = new ArrayList<>();
        /** For who talks: what the number of its mark is called, and how tall it is. */
        String mark;
        float tall;
        /** Seconds since its animation began, or those of an easier or harder match as if it were a normal one: see {@link #slow}. */
        float clock;
        int start = Integer.MIN_VALUE;
        boolean seen;
        /** An enemy that has in its hand what its author chose. */
        boolean armed;
    }

    /** Damage that floats up from whoever took it. */
    private record Number(float x, float y, float z, String text, int color, float size, float[] age) {}

    private static final float NUMBER_SECONDS = 0.8f, MOST_SINCE = 60;
    /** {@link Difficulty#warning} of the match. */
    private float warning = 1;
    private final List<Number> numbers = new ArrayList<>();

    private record Ring(float x, float y, float z, float radius, float life, int color, float[] age) {}

    private final AssetDatabase assets;
    private final AudioOutput audio;
    private final Things things;
    /** What each player looks like, or null in a match of one. */
    private IntFunction<Things.Skin> skins;
    private int thingsVersion;
    private Models models;
    /** Those with the resource packs that the player has just chosen, while another thread makes them. */
    private CompletableFuture<Models> next;
    private final Map<Integer, Visual> visuals = new HashMap<>();
    /** The blocks of the level, after the rooms in {@link #still}. */
    private final GridView grids;
    private List<RenderQueue> rooms, still;
    private record Piece(BakedMesh mesh, Matrix4f matrix, ModelRenderer look) {}

    /** A model of the level that plays an animation of its own. */
    private record Animated(ModelInstance model, Matrix4f matrix, Part part, ModelRenderer look) {}

    /** Something that takes along what hangs from its entity: a moving part, or a box that is pushed. */
    private record Part(int id, Entity carrier, Function<EntityState, Matrix4f> way) {
        Matrix4f matrix(EntityState place) {
            return way.apply(place);
        }
    }

    /** An enemy, an item or somebody to talk to of the level. The last ones have neither {@code foe} nor {@code item}. {@code root} takes the world to its place and direction, so that all of it can follow the state of the server. */
    private record Body(Entity entity, Foe foe, Pickup item, Matrix4f root, Matrix4f shape, List<ModelRenderer> looks) {}

    /** {@code body} is what carries it when it is an enemy or an item, which is not always there. */
    private record Torch(PointLight light, Vector3f home, float yaw, Part part, Body body) {}

    /** Seconds that a fallen mob is seen, and metres from which its voice is heard. */
    private static final float SMOKE = 1.2f, HEARD = 16;
    /** Far enough to be neither seen nor heard. */
    private static final Vector3f AWAY = new Vector3f(1e6f, 0, 0);
    /** The animations of a player that go on until another one comes. */
    private static final Set<String> LOOPS = Set.of("idle", "run");
    private static final Set<String> SWINGS = Set.of("attack", "attack2", "finisher");
    private static final AnimationClip STILL = new AnimationClip("idle", List.of());
    private static final BakedMesh NOTHING = new BakedMesh(new ModelData("nothing"));

    /** How tall players are, in metres. Their model has the size of Minecraft. */
    private static final float HERO_SIZE = 2.3f / 1.8f;
    /** Items on the floor and in the air are larger than in Minecraft, because the camera is far. */
    static final float DROP_SIZE = 1.8f, FLAG_SIZE = 3.4f;
    private static final float THROWN_SIZE = 1.8f;
    /** Items that point where they fly, instead of turning over. */
    private static final List<String> POINTED = List.of("arrow", "spear");

    private final Scene level;
    private final Rooms layout;
    private final Map<Integer, Part> parts = new HashMap<>();
    /** The enemies and the items of the level, by the id of their entity, and which of them are there now. */
    private final Map<Integer, Body> bodies = new HashMap<>();
    private final Map<Body, Visual> present = new IdentityHashMap<>();
    /** Where the moving parts are now. */
    private final Map<Integer, EntityState> places = new HashMap<>();
    private final List<Torch> torches = new ArrayList<>();
    private String message = "";
    private float messageUntil;
    private static final float FOG_START = new LightRig().fogStart, FOG_END = new LightRig().fogEnd;
    final Particles particles = new Particles();
    private final LevelEffects effects;
    /** For {@link #face}. */
    private final RenderQueue portrait = new RenderQueue();
    /** Who knows of the pictures of the particles before there is one. */
    private RenderQueue expecting;
    private final Foley foley;
    /** The items as they are seen in this level, with its own ones. */
    final OwnLooks looks;
    final OwnFoes foes;
    private OwnAbilities abilities;
    private final Ambience ambience;
    final Waters waters;
    private final List<Ring> rings = new ArrayList<>();
    public final Camera camera = new Camera();
    public final LightRig lights = new LightRig();
    /** Null in the first dungeon. */
    final Theme theme;
    /** The colours of the light, and where the fog begins and ends, while it is not darker: see {@link Move#DARKNESS}. */
    private final List<Vector3f> night;
    private final Vector3f fog, ownFog;
    /** Null in a level without a sky of its own. */
    final Heaven heaven;
    private final Downpour downpour;
    /** The colours of what is under water and under lava. */
    private static final Vector3f DEEP = new Vector3f(0.05f, 0.14f, 0.42f), MOLTEN = new Vector3f(0.6f, 0.12f, 0.01f);
    private float darkness;
    private float time;
    private boolean placed;
    /** From where the level is seen. */
    final Angle angle;
    /** What the camera has turned, in radians, and which of its distances it has. */
    private float turned;
    private int zoom = 1;
    /** The walls that a camera behind the hero cannot go through, or null. */
    private final PhysicsWorld walls;
    private Cutaway cutaway;
    /** The scene that is on, or null, its object, and its time here, which goes on between the news of the server. */
    private CutsceneTrack scene;
    private int sceneId;
    private float sceneTime;
    /** Whether the scene has the camera. Then nothing is cut away: its author sees and chooses what is in front of it. */
    private boolean filming;
    private final CutsceneTrack.Pose pose = new CutsceneTrack.Pose();
    /** Where the camera of the game goes on meanwhile. */
    private final Camera own = new Camera();

    /** Without Minecraft, items and players are simple shapes. */
    public DepthsView(AssetDatabase assets, Scene level, AudioOutput audio) {
        this(assets, level, audio, new Things());
    }

    public DepthsView(AssetDatabase assets, Scene level, AudioOutput audio, Things things) {
        this.assets = assets;
        this.things = things;
        thingsVersion = things.version();
        this.audio = audio;
        grids = new GridView(assets.extensions().grids);
        layout = Rooms.of(level);
        this.level = level;
        looks = new OwnLooks(Items.of(level), assets, things);
        foes = OwnFoes.of(level);
        abilities = OwnAbilities.of(level);
        for (MovingPart part : MovingPart.of(level, null)) parts.put(part.id, new Part(part.id, part.mover.entity(), part::matrix));
        for (PushedBox box : PushedBox.of(level, null)) parts.put(box.id, new Part(box.id, box.box.entity(), box::matrix));
        for (Entity entity : level.entities()) {
            Foe foe = entity.get(Foe.class);
            Pickup item = entity.get(Pickup.class);
            if (foe == null && item == null && entity.get(Talker.class) == null) continue;
            Matrix4f world = entity.worldMatrix();
            Matrix4f root = new Matrix4f().rotateY(-Entity.yaw(world)).translate(-world.m30(), -world.m31(), -world.m32());
            bodies.put(entity.id(), new Body(entity, foe == null ? null : foe.checked(), item == null ? null : item.checked(looks.items), root, root.mul(world, new Matrix4f()), new ArrayList<>()));
        }
        for (ModelRenderer renderer : level.all(ModelRenderer.class)) {
            Body body = body(renderer.entity());
            if (body != null) body.looks.add(renderer);
        }
        models = new Models();
        // What the game leaves on the floor, so that it is made before the first one falls.
        coin = GameRules.of(level).coin();
        sides = Sides.of(level);
        for (TeamFlag flag : level.all(TeamFlag.class)) if (!sides.isEmpty()) flags.put(TeamFlag.TYPE + flag.entity().id(), flag);
        List<Goal> goals = level.all(Goal.class);
        holds = !sides.isEmpty() && goals.getFirst().is(Goal.HOLD) ? level.all(HoldPlace.class) : List.of();
        for (Goods goods : List.of(coin, Goods.of("potion"))) things.item(goods.number);
        for (Body body : bodies.values()) if (body.item != null && body.looks.isEmpty() && goods(body.item) != null) looks.item(Ware.of(goods(body.item)));
        for (Body body : bodies.values()) if (body.foe != null && looks.items.find(body.foe.holds) != null) looks.item(Ware.of(looks.items.find(body.foe.holds)));
        things.particles();
        for (PointLight light : level.all(PointLight.class)) {
            Matrix4f world = light.entity().worldMatrix();
            torches.add(new Torch(light, world.getTranslation(new Vector3f()), Entity.yaw(world), part(light.entity()), body(light.entity())));
        }
        effects = new LevelEffects(level);
        Ground ground = new Ground(assets, level);
        foley = new Foley(audio, camera.target, level, ground);
        ambience = new Ambience(foley, ground);
        waters = foley.waters = new Waters(level, ground);
        if (waters.any()) things.liquids();
        angle = Angle.of(level);
        walls = angle == Angle.BEHIND ? Level.physics(level) : null;
        camera.yaw = angle.yaw;
        camera.pitch = angle.pitch;
        camera.fov = angle.fov;
        camera.distance = angle.zoom[zoom];
        // The night of Minecraft: a moon that is hardly blue, and shadows between blue and black.
        lights.sunColor.set(0.17f, 0.19f, 0.25f);
        lights.skyColor.set(0.19f, 0.21f, 0.28f);
        lights.groundColor.set(0.13f, 0.14f, 0.19f);
        theme = Theme.of(level);
        if (theme != null) {
            lights.sunColor.set(theme.sun);
            lights.skyColor.set(theme.sky);
            lights.groundColor.set(theme.ground);
            lights.fogColor.set(theme.fog);
            lights.fogStart = theme.fogStart;
            lights.fogEnd = theme.fogEnd;
        }
        fog = new Vector3f(lights.fogColor);
        ownFog = new Vector3f(fog);
        Sky sky = Sky.of(level);
        heaven = sky == null ? null : new Heaven(sky);
        downpour = heaven == null ? null : new Downpour(heaven);
        if (heaven != null) {
            heaven.roofs = new Roofs(level);
            things.sky();
        }
        night = List.of(new Vector3f(lights.sunColor), new Vector3f(lights.skyColor), new Vector3f(lights.groundColor), new Vector3f(lights.fogStart, lights.fogEnd, 0));
    }

    /** The models of the game that may appear at any moment, so that none has to be read in the middle of a fight. */
    private static final List<String> LATER = List.of("minion.mob", "warrior.mob", "mage.mob", "golem.mob", "golem_cracked_low.mob", "golem_cracked_medium.mob", "golem_cracked_high.mob", "wall_doorway.blocks",
            "chest_gold.blocks", "altar.blocks", "barrel_large.blocks", "shrine_might.blocks", "shrine_vigor.blocks", "shrine_spirit.blocks", "crystal.blocks", "bolt.mob");

    /** All that comes from the models of the level, with the resource packs of one moment. */
    private final class Models {
        private final Map<String, BakedMesh> meshes = new HashMap<>();
        /** From then on a frame waits for each model, so none is made simpler. */
        private boolean built;
        private final RenderQueue dynamic = new RenderQueue();
        /** Null in a row, where each room is one part. */
        private final Chunks chunks = layout.free() ? new Chunks(dynamic) : null;
        private final List<RenderQueue> rooms = chunks != null ? chunks.queues() : new ArrayList<>();
        private final List<Animated> animated = new ArrayList<>();
        private final Map<Part, List<Piece>> pieces = new HashMap<>();

        Models() {
            Layers layers = new Layers();
            for (int i = 0; chunks == null && i < layout.count(); i++) rooms.add(new RenderQueue(dynamic));
            for (ModelRenderer renderer : level.all(ModelRenderer.class)) {
                BakedMesh mesh = mesh(renderer.model);
                if (body(renderer.entity()) != null) {
                    dynamic.expect(mesh);
                    Foe foe = body(renderer.entity()).foe;
                    if (foe != null && looks.items.find(foe.holds) != null) dynamic.expect(empty(renderer.model));
                    continue;
                }
                Matrix4f matrix = renderer.entity().worldMatrix();
                Part part = part(renderer.entity());
                ModelInstance playing = ModelInstance.playing(mesh, renderer.animation);
                if (playing != null) animated.add(new Animated(playing, matrix, part, renderer));
                else if (part != null) pieces.computeIfAbsent(part, p -> new ArrayList<>()).add(new Piece(mesh, matrix, renderer));
                else {
                    RenderQueue queue = chunks != null ? chunks.at(mesh, matrix) : rooms.get(layout.at(matrix.m30() - 0.01f, matrix.m31(), matrix.m32()));
                    queue.add(mesh, matrix, renderer.roughness, renderer.metallic, layers);
                    continue;
                }
                dynamic.expect(mesh);
            }
            for (String file : LATER) dynamic.expect(own(file));
            helpers();
            built = true;
        }

        private void helpers() {
            for (GameAbility ability : abilities.own()) for (GameAbility.Effect effect : ability.does) if (effect.does() == GameAbility.Does.CALL) dynamic.expect(mesh(MobFiles.model(effect.calls)));
        }

        BakedMesh mesh(String id) {
            return meshes.computeIfAbsent(id, key -> {
                BakedMesh mesh = new BakedMesh(assets.model(ResourceId.parse(key)));
                return built ? mesh : mesh.simplify();
            });
        }

        /** The same without what a mob holds by its kind. */
        BakedMesh empty(String id) {
            BakedMesh whole = mesh(id);
            int hand = whole.model.nodeIndex("right_hand");
            if (hand < 0 || whole.model.primitives.stream().noneMatch(p -> p.node() == hand)) return whole;
            return meshes.computeIfAbsent(id + " empty", key -> {
                ModelData model = Things.copy(whole.model);
                model.skins.addAll(whole.model.skins);
                model.clips.addAll(whole.model.clips);
                model.primitives.removeIf(p -> p.node() == hand);
                return new BakedMesh(model);
            });
        }

        BakedMesh own(String file) {
            return mesh(DepthsAssets.NAMESPACE + ":models/" + file);
        }
    }

    /** Asks for everything again when the player chooses other resource packs, and shows it when it is made. */
    private void renew() {
        if (thingsVersion != things.version()) {
            thingsVersion = things.version();
            for (Visual v : visuals.values()) v.old = true;
            next = CompletableFuture.supplyAsync(Models::new, things.loader());
        }
        if (next == null || !next.isDone()) return;
        try {
            models = next.join();
        } catch (CompletionException e) {
            // A pack may bring anything, and the match can go on as it was.
            LOG.log(System.Logger.Level.WARNING, "The level stays with its old models", e);
        }
        next = null;
        visuals.replaceAll((id, v) -> v.goods > 0 || Look.of(v.state.type()) != null ? v : again(v));
    }

    /** The same in the same moment of what it does, with the models of now. */
    private Visual again(Visual v) {
        Visual now = create(v.state);
        now.state = v.state;
        now.flash = v.flash;
        now.age = v.age;
        now.voice = v.voice;
        now.clock = v.clock;
        now.start = v.start;
        if (!now.model.animator.has(v.state.animation())) return now;
        now.model.animator.play(v.state.animation(), 0, true);
        now.model.animator.update(v.clock);
        return now;
    }

    private Part part(Entity entity) {
        Entity box = Pushable.carrier(entity), carrier = box != null ? box : MovingPart.carrier(entity);
        for (Part part : parts.values()) if (part.carrier == carrier) return part;
        return null;
    }

    /** The enemy or the item that an entity is or hangs from, or null. What moves by itself in between goes its own way. */
    private Body body(Entity entity) {
        for (Entity e = entity; e != null; e = e.parent()) {
            Body body = bodies.get(e.id());
            if (body != null) return body;
            if (e.get(Mover.class) != null) return null;
        }
        return null;
    }

    /** The one that the server names, or null when the level has none like that. */
    private Body body(String type) {
        boolean enemy = type.startsWith(Foe.TYPE), talks = type.startsWith(CrystalDepthsGame.TALKER);
        if (!enemy && !talks && !type.startsWith(Pickup.TYPE)) return null;
        try {
            Body body = bodies.get(Integer.parseInt(type.substring((enemy ? Foe.TYPE : talks ? CrystalDepthsGame.TALKER : Pickup.TYPE).length())));
            return body == null || (enemy ? body.foe == null : talks ? body.entity.get(Talker.class) == null : body.item == null) ? null : body;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The text on screen, or an empty one. */
    public String message() {
        return time < messageUntil ? message : "";
    }

    private BakedMesh mesh(String id) {
        return models.mesh(id);
    }

    private BakedMesh own(String file) {
        return models.own(file);
    }

    /** The static geometry of each room, or of each piece of a level of any shape, which only changes with the resource packs, and then the blocks, which come little by little. */
    @Override
    public List<RenderQueue> still() {
        if (grids.update(level, camera.position(), lights.fogEnd) | rooms != models.rooms) {
            rooms = models.rooms;
            still = new ArrayList<>(rooms);
            still.addAll(grids.queues());
        }
        return still;
    }

    /** From now on the match has these, whose helpers may come at any moment. For {@link AbilityStage}. */
    void abilities(OwnAbilities now) {
        abilities = now;
        models.helpers();
    }

    /** Whether the blocks that {@link #still} last looked for are there. */
    boolean ready() {
        return grids.ready();
    }

    /** False when the room is far from the camera. */
    @Override
    public boolean visible(int room) {
        if (room >= rooms.size()) return grids.visible(room - rooms.size());
        float reach = angle == Angle.BEHIND ? SEEN : 26 * Math.max(1, camera.distance / angle.zoom[1]), x = camera.target.x;
        if (models.chunks != null) return models.chunks.near(room, camera.target, reach);
        return x > layout.west(room) - reach && x < layout.east(room) + reach;
    }

    /** Turns the camera around the hero, one step to the right or to the left. One behind him looks to that side, and one beside him stays. */
    public void turn(int side) {
        if (angle != Angle.SIDE) turned += (angle == Angle.BEHIND ? -side : side) * 2 * (float) Math.PI / STEPS;
    }

    /** Turns a camera behind the hero little by little, from -1, to the left, to 1. */
    void steer(float side, float seconds) {
        if (angle == Angle.BEHIND) turned -= side * SPIN * seconds;
    }

    /** Takes a camera behind the hero to his back, for whoever only watches. */
    void trail(float yaw, float seconds) {
        if (angle == Angle.BEHIND) turned += (float) Math.IEEEremainder(yaw + Math.PI - turned, 2 * Math.PI) * (1 - (float) Math.exp(-2 * seconds));
    }

    /** The next of the distances to the hero. */
    public void zoom() {
        zoom = (zoom + 1) % angle.zoom.length;
    }

    /** Null in a row seen from the front, where there is nothing between the camera and the hero. */
    @Override
    public Cutaway cutaway() {
        return filming ? null : cutaway;
    }

    // ---- Scenes ----

    /** More than this behind or ahead of the server, and it goes there at once. */
    private static final float ASTRAY = 0.4f;

    /** Follows the scene that the server has on. Whoever comes in the middle begins there. */
    void follow(Map<String, Float> stats, float seconds) {
        int id = Math.round(stats.getOrDefault("scene", 0f));
        if (id == 0) {
            scene = null;
            sceneId = 0;
            return;
        }
        float now = stats.getOrDefault("sceneTime", 0f), before = sceneTime;
        if (!Float.isFinite(now)) return;
        if (id != sceneId || now < sceneTime - 1) {
            Entity of = level.entity(id);
            Cutscene made = of == null ? null : of.get(Cutscene.class);
            sceneId = id;
            scene = made == null ? null : new CutsceneTrack(made);
            sceneTime = now;
            before = now < 0.5f ? -1 : now;
        } else {
            sceneTime += seconds;
            float late = now - sceneTime;
            sceneTime += Math.abs(late) > ASTRAY ? late : late * Math.min(0.9f, 2 * seconds);
        }
        // What was being said waits too.
        messageUntil += seconds;
        if (scene == null || sceneTime - before > 2) return;
        for (Cutscene.Step sound : scene.sounds(before, sceneTime)) if (sound(sound.text) instanceof String name) foley.play(name, 1, 1, 0);
    }

    /** One of the game keeps its name, and the others get the one that they have in Minecraft. Null when it cannot be one. */
    static String sound(String text) {
        String name = text.strip();
        return Foley.NAMES.contains(name) ? name : ScriptNews.sound(name);
    }

    /** The scene that is on, or null. */
    public CutsceneTrack scene() {
        return scene;
    }

    public float sceneTime() {
        return sceneTime;
    }

    private static void copy(Camera from, Camera to) {
        to.target.set(from.target);
        to.yaw = from.yaw;
        to.pitch = from.pitch;
        to.distance = from.distance;
        to.fov = from.fov;
    }

    /** The camera of the game goes on behind the scene, to be in its place when it ends. */
    private void film(EntityState me, float seconds) {
        if (filming) copy(own, camera);
        look(me, seconds);
        copy(camera, own);
        filming = scene != null && scene.pose(sceneTime, pose);
        if (!filming) return;
        pose.set(camera);
        foley.turned = effects.turned = camera.yaw - CAMERA_YAW;
    }

    private void look(EntityState me, float seconds) {
        // It begins at his back.
        if (angle == Angle.BEHIND && !placed && me != null) camera.yaw = turned = me.yaw() + (float) Math.PI;
        float goal = angle.yaw + turned, near = 1 - (float) Math.exp(-TURN * seconds);
        camera.yaw += (goal - camera.yaw) * near;
        if (angle == Angle.BEHIND && me != null) follow(me, seconds);
        else camera.distance += (angle.zoom[zoom] - camera.distance) * near;
        // The fog begins behind the hero, however far he is.
        float back = (camera.distance - angle.zoom[1]) * (float) Math.cos(camera.pitch);
        lights.fogStart = FOG_START + back;
        lights.fogEnd = FOG_END + back;
        float around = camera.yaw - CAMERA_YAW, sin = (float) Math.sin(around), cos = (float) Math.cos(around);
        foley.turned = effects.turned = around;
        if (me == null) return;
        // A little ahead of the hero, as a camera from above sees it.
        if (angle == Angle.SIDE) camera.follow(me.x(), 1.6f + (layout.free() ? me.y() : 0), me.z(), placed ? 7 : 1e6f, seconds);
        else if (angle == Angle.TOP) camera.follow(me.x() + cos - 0.5f * sin, 0.8f + (layout.free() ? me.y() : 0), me.z() - sin - 0.5f * cos, placed ? 7 : 1e6f, seconds);
        Vector3f hero = new Vector3f(me.x(), me.y() + MIDDLE, me.z());
        // Only from above has the ceiling to go.
        float ceiling = angle == Angle.TOP ? layout.ceiling(hero) : Float.POSITIVE_INFINITY;
        // It opens little by little, from the last one.
        if (placed && cutaway != null && cutaway.ceiling() < Float.POSITIVE_INFINITY) ceiling = cutaway.ceiling() + (ceiling - cutaway.ceiling()) * (1 - (float) Math.exp(-OPEN * seconds));
        cutaway = new Cutaway(hero, HOLE, ceiling);
        placed = true;
    }

    /** Behind the hero, as far as the walls let it, and higher where they leave no room. */
    private void follow(EntityState me, float seconds) {
        camera.follow(me.x(), me.y() + 1.9f, me.z(), placed ? 16 : 1e6f, seconds);
        float wanted = angle.zoom[zoom], best = 0, pitch = angle.pitch;
        for (float each : RAISED) {
            float free = room(each, wanted);
            if (free <= best + 0.5f) continue;
            best = free;
            pitch = each;
            if (free >= wanted * 0.6f) break;
        }
        camera.pitch += (pitch - camera.pitch) * (placed ? 1 - (float) Math.exp(-6 * seconds) : 1);
        // It goes in at once, so that no wall is before it, and comes back slowly.
        best = room(camera.pitch, wanted);
        camera.distance = best < camera.distance || !placed ? best : camera.distance + (best - camera.distance) * (1 - (float) Math.exp(-4 * seconds));
    }

    /** The metres that the camera has behind the hero before a wall. */
    private float room(float pitch, float wanted) {
        float flat = (float) Math.cos(pitch);
        Vector3f way = new Vector3f((float) Math.sin(camera.yaw) * flat, (float) Math.sin(pitch), (float) Math.cos(camera.yaw) * flat);
        PhysicsWorld.Hit wall = walls.raycast(camera.target, way, wanted + 2);
        // The more it slides along the wall, the sooner it has to stop.
        float free = wall == null ? wanted : Math.clamp(wall.distance() - SPARE / Math.max(0.1f, Math.abs(way.dot(wall.normal()))), 0.1f, wanted);
        for (Vector3f at = new Vector3f(); free > 0.4f; free -= 0.3f) {
            at.set(camera.target).fma(free, way);
            if (walls.free(Box.centered(at.x, at.y, at.z, SPARE / 2, SPARE / 2, SPARE / 2))) break;
        }
        return free;
    }

    /** Doors go into the floor instead of having a hole. */
    private void sink(Visual v, float seconds) {
        EntityState s = v.state;
        if (!s.type().equals("door")) return;
        boolean hides = false;
        if (filming) {
            v.sunk = 0;
            return;
        }
        Vector3f eye = camera.position();
        for (int side = -1; cutaway != null && side <= 1; side++) {
            for (float up : new float[] {1.5f, 3.5f}) hides |= cutaway.hides(eye, new Vector3f(s.x() + side * 1.5f * (float) Math.cos(s.yaw()), s.y() + up, s.z() - side * 1.5f * (float) Math.sin(s.yaw())));
        }
        v.sunk += ((hides ? 1 : 0) - v.sunk) * (1 - (float) Math.exp(-OPEN * seconds));
    }

    /** Whether something is out of sight: too far, or over the ceiling of the hero. In a row only its length counts. */
    private boolean away(float x, float y, float z, float reach) {
        if (angle == Angle.BEHIND) reach = Math.max(reach, SEEN);
        // A scene may look at something from far away, and what is beside the camera is seen too.
        if (filming) return Math.hypot(x - camera.target.x, z - camera.target.z) > reach + camera.distance;
        if (Math.abs(x - camera.target.x) > reach) return true;
        return layout.free() && (Math.abs(z - camera.target.z) > reach || cutaway != null && y > cutaway.ceiling());
    }

    private float side(float x, float z) {
        return AudioOutput.side(x - camera.target.x, z - camera.target.z, camera.yaw - CAMERA_YAW);
    }

    private Visual create(EntityState state) {
        Visual v = new Visual();
        Body body = body(state.type());
        if (body != null) {
            if (state.type().startsWith(CrystalDepthsGame.TALKER)) talks(v, body);
            else dress(v, body, state.type().startsWith(Foe.TYPE));
            return v;
        }
        if (Look.of(state.type()) != null) {
            v.model = new ModelInstance(NOTHING);
            v.scale = HERO_SIZE;
            return v;
        }
        Goods goods = goods(state.type());
        if (goods != null) {
            v.model = still(NOTHING);
            v.goods = goods.number;
            v.ware = ware(state.type());
            v.scale = state.type().startsWith(Look.THROWN) ? THROWN_SIZE : state.type().startsWith(TeamFlag.TYPE) ? FLAG_SIZE : DROP_SIZE;
            v.spin = state.type().startsWith(Look.THROWN) ? 0 : 1.5f;
            return v;
        }
        if (state.type().startsWith(Merchant.TYPE)) {
            Entity made = level.entity(Ware.number(state.type().substring(Merchant.TYPE.length())));
            Merchant merchant = made == null ? null : made.get(Merchant.class);
            v.model = new ModelInstance(mesh(MobFiles.model((merchant == null ? new Merchant() : merchant).mob())));
            v.scale = MobFoes.SIZE;
            return v;
        }
        if (state.type().startsWith(Enchanter.TYPE)) {
            v.model = still("enchanting_table.blocks");
            return v;
        }
        if (state.type().startsWith(Look.ALLY)) {
            String mob = state.type().substring(Look.ALLY.length());
            v.mob = GameAbility.HELPERS.contains(mob) ? mob : GameAbility.HELPERS.getFirst();
            v.model = new ModelInstance(mesh(MobFiles.model(v.mob)));
            List<AnimationClip> clips = v.model.mesh.model.clips;
            states(v, clips, Clips.find(clips, "idle"), Clips.find(clips, "run"), Clips.find(clips, "attack"), Clips.find(clips, "death"), 5, 0.2f);
            return v;
        }
        if (state.type().startsWith(Look.ZONE)) {
            v.model = still(NOTHING);
            return v;
        }
        switch (state.type()) {
            case "minion" -> enemy(v, "minion", "zombie", "attack", CrystalDepthsGame.Kind.MINION);
            case "warrior" -> enemy(v, "warrior", "wither_skeleton", "attack", CrystalDepthsGame.Kind.WARRIOR);
            case "mage" -> enemy(v, "mage", "evoker", "shoot", CrystalDepthsGame.Kind.MAGE);
            case "golem" -> enemy(v, "golem", "iron_golem", "attack", CrystalDepthsGame.Kind.GOLEM);
            case "door" -> {
                v.model = new ModelInstance(own(Theme.door(level)));
                // Two leaves, that open away from each other.
                hinge(v.model, Map.of("door_left", new Quaternionf().rotationY(1.5f), "door_right", new Quaternionf().rotationY(-1.5f)));
            }
            case "fangs" -> v.model = new ModelInstance(mesh(MobFiles.model("evoker_fangs")));
            case "breath" -> v.model = still(NOTHING);
            case "chest" -> {
                v.model = new ModelInstance(own("chest_gold.blocks"));
                hinge(v.model, Map.of("lid", new Quaternionf().rotationX(-1.9f)));
            }
            case "altar" -> {
                BakedMesh altar = own("altar.blocks");
                v.model = new ModelInstance(altar);
                for (AnimationClip clip : altar.model.clips) v.model.animator.state(clip.name(), clip, true, 1);
            }
            case "barrel" -> v.model = still("barrel_large.blocks");
            case "shrine_might", "shrine_vigor", "shrine_spirit" -> v.model = still(state.type() + ".blocks");
            case "crystal" -> {
                v.model = still("crystal.blocks");
                v.scale = 1.5f;
                v.spin = 1;
            }
            default -> {
                v.model = still("bolt.mob");
                v.spin = 12;
            }
        }
        return v;
    }

    /** The same with what it carries. */
    private Ware ware(String type) {
        if (type.startsWith(TeamFlag.TYPE)) return Ware.of(goods(type));
        Ware ware = looks.items.ware(type, type.startsWith(Look.DROP) ? Look.DROP : Look.THROWN);
        return ware == null ? Ware.of(goods(type)) : ware;
    }

    /** What is seen of something to pick up that has no model, or null. */
    private Goods goods(Pickup item) {
        Goods goods = item.goods(looks.items);
        return goods == null && item.coins > 0 && !GameRules.of(level).coinItem.isEmpty() ? coin : goods;
    }

    /** What a coin looks like in this game. */
    private final Goods coin;
    /** The teams of the level, their flags by the type of what is seen of them, and the places to hold. */
    private final List<Sides.Side> sides;
    private final Map<String, TeamFlag> flags = new HashMap<>();
    private final List<HoldPlace> holds;
    /** What the server said last, and who looks. */
    private Map<String, Float> told = Map.of();
    private int me;

    private Sides.Side side(int number) {
        return number < 1 || number > sides.size() ? null : sides.get(number - 1);
    }

    /** The team of a player here, or null. */
    private Sides.Side team(int player) {
        return sides.isEmpty() ? null : side(Sides.team(told, player));
    }

    private int paint(GameEvent e) {
        Sides.Side by = side((int) e.amount());
        return by == null ? Palette.WHITE : by.paint(sight);
    }

    /** What a match of teams has on the floor: a ring under each player, with a cross under the rivals, another under each flag, and the edge of the places to hold. */
    private void sides(RenderQueue queue) {
        if (sides.isEmpty()) return;
        Sides.Side mine = team(me);
        for (Visual v : visuals.values()) {
            EntityState s = v.state;
            if (away(s.x(), s.y(), s.z(), 34) || gone(v)) continue;
            TeamFlag flag = flags.get(s.type());
            Sides.Side side = flag != null ? side(flag.team) : Look.of(s.type()) != null && s.health() > 0 ? team(s.id()) : null;
            if (side == null || flag != null && s.animation().equals("carried")) continue;
            float wide = flag != null ? 0.9f : 0.55f;
            queue.ring(s.x(), s.y() + 0.03f, s.z(), wide - 0.09f, wide, side.paint(sight), 0.8f);
            if (flag == null && side != mine) for (int i = 0; i < 4; i++) queue.strip(s.x(), s.y() + 0.03f, s.z(), (float) Math.PI * (i / 2f + 0.25f), wide, wide + 0.28f, 0.1f, side.paint(sight), 0.8f);
        }
        for (int i = 0; i < Math.min(holds.size(), HoldPlace.MOST); i++) {
            Box box = holds.get(i).place();
            Sides.Side by = side(told.getOrDefault("hold" + i, 0f).intValue());
            int color = by == null ? GuiColors.WHITE : by.paint(sight);
            float sin = (float) Math.sin(box.yaw()), cos = (float) Math.cos(box.yaw()), x = (box.maxX() - box.minX()) / 2, z = (box.maxZ() - box.minZ()) / 2;
            Vector3f[] corners = new Vector3f[4];
            for (int c = 0; c < 4; c++) {
                float cx = c == 0 || c == 3 ? -x : x, cz = c < 2 ? -z : z;
                corners[c] = moved(holds.get(i).entity(), new Vector3f(box.centerX() + cx * cos + cz * sin, box.minY() + 0.04f, box.centerZ() - cx * sin + cz * cos));
            }
            if (away(corners[0].x, corners[0].y, corners[0].z, 60)) continue;
            for (int c = 0; c < 4; c++) {
                Vector3f from = corners[c], to = corners[(c + 1) % 4];
                queue.strip(from.x, from.y, from.z, (float) Math.atan2(to.x - from.x, to.z - from.z), 0, (float) Math.hypot(to.x - from.x, to.z - from.z), 0.14f, color, 0.8f);
            }
        }
    }

    /** The item that an entity is, or null. */
    private Goods goods(String type) {
        return switch (type) {
            case "coin" -> coin;
            case "potion" -> Goods.of("potion");
            default -> {
                if (type.startsWith(TeamFlag.TYPE)) {
                    TeamFlag flag = flags.get(type);
                    yield flag == null ? null : flag.goods(looks.items, side(flag.team));
                }
                Ware ware = looks.items.ware(type, type.startsWith(Look.DROP) ? Look.DROP : Look.THROWN);
                yield ware == null ? null : ware.goods();
            }
        };
    }

    /** Gives an item and a player their model as soon as it is made, and again when it changes. */
    private void dress(Visual v, boolean mine) {
        if (v.goods > 0 && (v.item == null || v.old)) {
            Things.Item item = v.state.type().startsWith(Look.THROWN) ? looks.thrown(v.ware) : looks.item(v.ware);
            if (item != null) {
                v.item = item;
                v.model = still(item.mesh());
                v.old = false;
            }
        }
        Look look = Look.of(v.state.type());
        if (look == null) return;
        Things.Outfit outfit = things.outfit(looks.items.shown(look), v.state.id(), skins == null ? mine ? things.own() : null : skins.apply(v.state.id()));
        if (v.old || !outfit.equals(v.outfit)) {
            BakedMesh mesh = things.hero(outfit);
            if (mesh != null) {
                // It goes on with what it was doing. Only the first model begins.
                if (v.outfit != null && mesh.vertexCount > 0) v.model = v.model.changed(mesh);
                else {
                    v.model = hero(mesh);
                    v.start = Integer.MIN_VALUE;
                }
                v.outfit = mesh.vertexCount > 0 ? outfit : null;
                v.look = null;
                v.old = false;
            }
        }
        if (v.outfit == null || look.equals(v.look)) return;
        if (hold(v.model, look, looks)) v.look = look;
    }

    /** Puts in the hands and on the head what is not part of the outfit. Returns false while the models are not made. */
    static boolean hold(ModelInstance hero, Look look, OwnLooks things) {
        Goods head = things.items.shown(look.head());
        // A helmet is part of the outfit. A block or a skull is an item on the head.
        int block = head == null || head.worn == Goods.Worn.HEAD && head.look != null ? 0 : look.head();
        Things.Item right = things.item(look.held(), (look.enchanted() & 1) != 0), left = things.item(look.offhand(), (look.enchanted() & 32) != 0), above = things.item(block, (look.enchanted() & 2) != 0);
        if (look.held() > 0 && right == null || look.offhand() > 0 && left == null || block > 0 && above == null) return false;
        hero.detach();
        hold(hero, "right_hand", right, ItemModels.Place.RIGHT_HAND);
        hold(hero, "left_hand", left, ItemModels.Place.LEFT_HAND);
        hold(hero, "head", above, ItemModels.Place.HEAD);
        return true;
    }

    private static void hold(ModelInstance hero, String bone, Things.Item item, ItemModels.Place place) {
        if (item != null) hero.attach(bone, item.mesh(), item.placed().get(place));
    }

    /** Puts in the hand of an enemy what its author chose, as soon as it is made, in the place of what its kind holds. */
    private void arm(Visual v) {
        if (v.armed || v.body == null || v.body.foe == null) return;
        Goods goods = looks.items.find(v.body.foe.holds);
        // A name is not looked for in each frame.
        if (v.armed = goods == null) return;
        int hand = v.model.mesh.model.nodeIndex("right_hand");
        Things.Item item = hand < 0 ? null : looks.item(Ware.of(goods));
        v.armed = hand < 0 || item != null;
        if (item == null) return;
        hold(v.model, "right_hand", item, ItemModels.Place.RIGHT_HAND);
    }

    /** The model of an enemy or an item, with the animations that it has. */
    private void dress(Visual v, Body body, boolean enemy) {
        v.body = body;
        ModelRenderer look = body.entity.get(ModelRenderer.class);
        hang(v, body);
        Goods goods = enemy || !body.looks.isEmpty() ? null : goods(body.item);
        if (goods != null) {
            v.model = still(NOTHING);
            v.goods = goods.number;
            v.ware = Ware.of(goods);
            v.scale = DROP_SIZE;
            if (body.item.spin) v.spin = 1.5f;
            return;
        }
        // Without any model, a crystal shows that something is there.
        BakedMesh mesh = look != null ? enemy && looks.items.find(body.foe.holds) != null ? models.empty(look.model) : mesh(look.model) : body.looks.isEmpty() ? own("crystal.blocks") : NOTHING;
        if (body.looks.isEmpty()) v.scale = (enemy ? body.foe.height : 0.7f) / Math.max(0.1f, mesh.max.y);
        v.model = new ModelInstance(mesh);
        List<AnimationClip> clips = mesh.model.clips;
        AnimationClip playing = look == null ? null : Clips.find(clips, look.animation);
        if (!enemy) {
            v.model.animator.state("idle", playing == null ? STILL : playing, true, 1);
            if (body.item.spin) v.spin = 1.5f;
            return;
        }
        Foe foe = body.foe;
        AnimationClip idle = Clips.find(clips, foe.idle), attack = Clips.find(clips, foe.attack);
        if (idle == null) idle = playing == null ? STILL : playing;
        v.mob = mob(look);
        states(v, clips, idle, Clips.find(clips, foe.run), attack, Clips.find(clips, foe.death), foe.speed, foe.windup);
        GameFoe own = foes.find(foe.kind);
        for (int i = 0; own != null && i < own.moves.size(); i++) {
            GameFoe.Attack move = own.moves.get(i);
            AnimationClip slam = Clips.find(clips, "slam"), shoot = Clips.find(clips, "shoot");
            AnimationClip made = move.move() == Move.BLOW || move.move() == Move.LEAP ? attack : move.move().close() || move.move() == Move.CHARGE || shoot == null ? slam == null ? attack : slam : shoot;
            state(v, move.animation(i), made, idle, false, blow(made, move.windup));
        }
    }

    /** Somebody to talk to. It plays its own animation, or the one of standing, and is heard as the mob that it is. */
    private void talks(Visual v, Body body) {
        v.body = body;
        hang(v, body);
        ModelRenderer look = body.entity.get(ModelRenderer.class);
        BakedMesh mesh = look != null ? mesh(look.model) : body.looks.isEmpty() ? own("crystal.blocks") : NOTHING;
        List<AnimationClip> clips = mesh.model.clips;
        AnimationClip playing = look == null ? null : Clips.find(clips, look.animation);
        if (playing == null) playing = Clips.find(clips, "idle");
        v.model = new ModelInstance(mesh);
        v.model.animator.state("idle", playing == null ? STILL : playing, true, 1);
        v.mob = mob(look);
        v.mark = "mark" + body.entity.id();
        float top = body.shape.transformPosition(new Vector3f(0, mesh.max.y, 0)).y;
        for (Animated held : v.held) top = Math.max(top, held.matrix.transformPosition(new Vector3f(0, held.model.mesh.max.y, 0)).y);
        v.tall = Math.clamp(top, 0.5f, 6);
    }

    /** The models of what hangs from its entity. */
    private void hang(Visual v, Body body) {
        for (ModelRenderer each : body.looks) {
            if (each.entity() == body.entity) continue;
            ModelInstance playing = ModelInstance.playing(mesh(each.model), each.animation);
            v.held.add(new Animated(playing == null ? new ModelInstance(mesh(each.model)) : playing, body.root.mul(each.entity().worldMatrix(), new Matrix4f()), null, each));
        }
    }

    private String mob(ModelRenderer look) {
        ResourceId id = look == null ? null : ResourceId.parse(look.model);
        return id == null || !AssetDatabase.extension(id).equals("mob") ? null : MobImporter.kind(assets.read(id));
    }

    /** One of the enemies that come with the game. */
    private void enemy(Visual v, String file, String mob, String attack, CrystalDepthsGame.Kind kind) {
        v.mob = mob;
        v.model = new ModelInstance(own(file + ".mob"));
        List<AnimationClip> clips = v.model.mesh.model.clips;
        states(v, clips, Clips.find(clips, "idle"), Clips.find(clips, "run"), Clips.find(clips, attack), Clips.find(clips, "death"), kind.speed(), kind.windup());
    }

    /** What the server may ask of an enemy. The clips are taken as made to give their blow half way, and it has to be seen when the rules give it. */
    private static void states(Visual v, List<AnimationClip> clips, AnimationClip idle, AnimationClip run, AnimationClip attack, AnimationClip death, float speed, float windup) {
        AnimationClip sleep = Clips.find(clips, "sleep"), spawn = Clips.find(clips, "spawn"), slam = Clips.find(clips, "slam"), hit = Clips.like(clips, "hit", "hurt", "damage");
        v.model.animator.state("idle", idle, true, 1).state("sleep", sleep == null ? idle : sleep, true, sleep == null ? 0.4f : 1)
                .state("spawn", spawn == null ? idle : spawn, spawn == null, 1);
        state(v, "run", run, idle, true, Math.clamp(speed / 3.2f, 0.5f, 2));
        state(v, "attack", attack, idle, false, blow(attack, windup));
        // Without a clip of their own it jumps, climbs and swims as it walks.
        for (String name : new String[] {"jump", "climb", "swim"}) {
            AnimationClip made = Clips.find(clips, name);
            if (made == null) made = Clips.like(clips, name.equals("jump") ? new String[] {"jump", "leap"} : new String[] {name});
            state(v, name, made == null ? run : made, idle, made == null || !name.equals("jump"), 1);
        }
        state(v, "slam", slam, idle, false, blow(slam, Move.SLAM.warning));
        for (Move move : Move.values()) {
            if (move == Move.SLAM) continue;
            AnimationClip shoot = Clips.find(clips, "shoot"), made = move == Move.CHARGE || shoot == null ? slam == null ? attack : slam : shoot;
            state(v, move.animation, made, idle, false, blow(made, move.warning));
        }
        state(v, "hit", hit, idle, false, hit == null ? 1 : Math.clamp(hit.duration() / 0.4f, 0.5f, 3));
        state(v, "death", death, idle, false, 1);
    }

    private static float blow(AnimationClip clip, float seconds) {
        return clip == null ? 1 : Math.clamp(clip.duration() / 2 / Math.max(0.05f, seconds), 0.4f, 3);
    }

    /** One animation of an enemy. Without its clip it keeps the pose that it had at rest and {@link #gesture} moves all of it. */
    private static void state(Visual v, String name, AnimationClip clip, AnimationClip idle, boolean loop, float speed) {
        if (clip == null) v.whole.add(name);
        v.model.animator.state(name, clip == null ? idle : clip, clip == null || loop, clip != null ? speed : name.equals("death") ? 0 : 1);
    }

    /** What a model does without a clip: it hops to walk, leans back and lunges to attack, and falls over when it dies. */
    private void gesture(Matrix4f matrix, Visual v) {
        String name = v.model.animator.current();
        if (v.body.foe == null || !v.whole.contains(name)) return;
        float size = Math.clamp(v.body.foe.height / 1.8f, 0.3f, 3), t = v.clock;
        GameFoe.Attack attack = foes.doing(v.state.type(), name);
        if (attack != null) name = "attack";
        switch (name) {
            case "run", "climb", "swim" -> matrix.translate(0, 0.14f * size * Math.abs((float) Math.sin(t * 8)), 0).rotateX(0.08f);
            case "attack" -> {
                float windup = Math.max(0.05f, attack == null ? v.body.foe.windup : attack.windup), back = Math.min(1, t / windup), out = Math.clamp((t - windup) / 0.4f, 0, 1), lunge = (float) Math.sin(Math.PI * out);
                matrix.translate(0, 0.25f * size * lunge, 0.4f * size * lunge).rotateX(-0.3f * back * (1 - out) + 0.4f * lunge);
            }
            // Down first, for as long as the match waits, and then stretched.
            case "jump" -> matrix.scale(1, t < Strides.READY ? 1 - 0.25f * (float) Math.sin(Math.PI * Math.min(1, t / Strides.READY)) : 1.05f, 1);
            case "hit" -> matrix.rotateX(-0.25f * (float) Math.sin(Math.PI * Math.min(1, t / 0.3f)));
            case "death" -> {
                // Around its back edge, so that it ends lying on the floor. What floated comes down.
                float[] edge = edge(v);
                float fall = Math.min(1, t / 0.5f);
                fall *= fall;
                matrix.translate(0, edge[0] * (1 - fall), edge[1]).rotateX(-fall * (float) Math.PI / 2).translate(0, -edge[0], -edge[1]);
            }
            default -> { }
        }
    }

    /** The lowest point of all that an enemy wears, and the one furthest back. */
    private static float[] edge(Visual v) {
        Vector3f min = new Vector3f(Float.POSITIVE_INFINITY), max = new Vector3f(Float.NEGATIVE_INFINITY), low = new Vector3f(), high = new Vector3f();
        if (v.model.mesh.vertexCount > 0) shape(v).transformAab(v.model.mesh.min, v.model.mesh.max, min, max);
        for (Animated held : v.held) {
            if (held.model.mesh.vertexCount == 0) continue;
            held.matrix.transformAab(held.model.mesh.min, held.model.mesh.max, low, high);
            min.min(low);
        }
        return min.isFinite() ? new float[] {min.y, min.z} : new float[2];
    }

    /** From the model of an enemy or an item to its place, with the size and the tilt that it has in the level. Only to be read. */
    private static Matrix4f shape(Visual v) {
        if (v.item != null) return ground(v);
        return v.body.looks.isEmpty() ? new Matrix4f().scaling(v.scale) : v.body.shape;
    }

    private static Matrix4f ground(Visual v) {
        return new Matrix4f().scaling(v.scale).mul(v.item.placed().get(ItemModels.Place.GROUND));
    }

    /** An item in the air, from its model to its place. */
    private Matrix4f thrown(Visual v) {
        EntityState s = v.state;
        String points = looks.points(v.ware.goods());
        Matrix4f matrix = new Matrix4f().translation(s.x(), s.y() + 0.2f, s.z()).rotateY(s.yaw());
        // A trident stands upright, and the others point to the upper right corner of their picture.
        if (points.isEmpty() || points.equals("trident")) matrix.rotateX((float) Math.PI / 2);
        else if (POINTED.stream().anyMatch(points::endsWith)) matrix.rotateY((float) -Math.PI / 2).rotateZ((float) -Math.PI / 4);
        else matrix.rotateX(v.age * 14);
        Vector3f middle = v.item.mesh().min.add(v.item.mesh().max, new Vector3f()).mul(-0.5f);
        return v.item.mesh().vertexCount == 0 ? matrix : matrix.scale(v.scale * v.item.size()).translate(middle);
    }

    /** Where the server has an enemy or an item, before its {@link #shape}. */
    private Matrix4f place(Visual v) {
        EntityState s = v.state;
        Matrix4f matrix = new Matrix4f().translation(s.x(), s.y() + hover(v), s.z()).rotateY(s.yaw() + v.age * v.spin);
        gesture(matrix, v);
        return matrix;
    }

    private static float hover(Visual v) {
        return v.spin > 0 && !v.state.type().equals("bolt") ? 0.25f + 0.1f * (float) Math.sin(v.age * 3) : 0;
    }

    private ModelInstance still(String file) {
        return still(own(file));
    }

    private static ModelInstance still(BakedMesh mesh) {
        ModelInstance instance = new ModelInstance(mesh);
        instance.animator.state("idle", STILL, true, 1);
        return instance;
    }

    /** Two states made by code: some parts of the model at rest, and each one turned. */
    private static void hinge(ModelInstance model, Map<String, Quaternionf> turns) {
        List<AnimationClip.Channel> channels = new ArrayList<>();
        turns.forEach((node, q) -> channels.add(new AnimationClip.Channel(node, AnimationClip.Target.ROTATION, new float[] {0, 0.8f}, new float[] {0, 0, 0, 1, q.x, q.y, q.z, q.w}, false)));
        model.animator.state("closed", new AnimationClip("closed", List.of()), true, 1).state("open", new AnimationClip("open", channels), false, 1);
    }

    /** A player with all the animations of its model. */
    static ModelInstance hero(BakedMesh mesh) {
        ModelInstance hero = new ModelInstance(mesh);
        // The rules give less time to these two than their clips last.
        for (AnimationClip clip : mesh.model.clips) hero.animator.state(clip.name(), clip, LOOPS.contains(clip.name()), clip.name().equals("eat") || clip.name().equals("shoot") ? 1.35f : 1);
        return hero;
    }


    /** How tall whoever an event is about is. */
    private static float height(Visual visual) {
        if (visual != null && visual.body != null && visual.body.foe != null) return visual.body.foe.height;
        return visual == null || visual.mob == null ? 1.8f : visual.model.mesh.max.y;
    }

    /** What each quarter of the health that a golem of iron loses leaves on it. */
    private static final List<String> CRACKED = List.of("golem_cracked_low.mob", "golem_cracked_medium.mob", "golem_cracked_high.mob");

    private void crack(Visual v) {
        if (!v.state.type().equals("golem")) return;
        int quarters = Math.clamp((int) ((1 - v.state.health()) * 4), 0, CRACKED.size());
        BakedMesh mesh = own(quarters == 0 ? "golem.mob" : CRACKED.get(quarters - 1));
        if (v.model.mesh != mesh) v.model = v.model.changed(mesh);
    }

    /** Mobs are heard now and then while nothing happens, as in Minecraft. */
    private void voice(Visual v, float seconds) {
        String doing = v.state.animation();
        if (v.mob == null || doing.equals("sleep") || doing.equals("death") || (v.voice -= seconds) > 0) return;
        v.voice = silence();
        say(v, "ambient");
    }

    private static float silence() {
        return 6 + (float) Math.random() * 12;
    }

    private void say(Visual v, String what) {
        float x = v.state.x() - camera.target.x, z = v.state.z() - camera.target.z;
        if (Math.hypot(x, z) < HEARD) audio.play(v.mob + "." + what, 1, 1, side(v.state.x(), v.state.z()));
    }

    /** Whether it is a mob that has already gone up in smoke. The golem stays on the floor, as the trophy that it is. */
    private static boolean gone(Visual v) {
        return v.mob != null && v.state.animation().equals("death") && v.clock > SMOKE && !v.state.type().equals("golem");
    }

    private void number(GameEvent e, int color) {
        int amount = Math.round(e.amount());
        // Side by side when several arrive at once.
        float side = numbers.size() % 3 * 0.35f - 0.35f;
        if (amount > 0 && numbers.size() < 64) numbers.add(new Number(e.x() + side, e.y() + height(visuals.get(e.entity())) + 0.3f, e.z(), "" + amount, color, amount >= 50 ? 1.35f : 1, new float[1]));
    }

    private void ring(Ring ring) {
        if (rings.size() < 64) rings.add(ring);
    }

    /** The text on screen for some seconds. */
    void show(String text, float seconds) {
        message = text;
        messageUntil = time + (Float.isNaN(seconds) ? 4 : Math.clamp(seconds, 0.5f, 60));
    }

    /** What a script shows. False when it is another event. */
    private boolean script(GameEvent e) {
        String text = ScriptNews.of(ScriptNews.SHOW, e), sound = ScriptNews.of(ScriptNews.SOUND, e), sprite = ScriptNews.of(ScriptNews.PARTICLES, e);
        if (text != null) {
            show(ScriptNews.clean(text), e.amount());
            foley.play("message", 1, 1, 0);
        } else if (sound != null && ScriptNews.sound(sound) != null) {
            if (e.amount() == 0) foley.play(ScriptNews.sound(sound), 1, 1, 0);
            else foley.at(ScriptNews.sound(sound), 1, 1, e.x(), e.z());
        } else if (sprite != null && ParticleSheet.NAMES.contains(sprite) && Float.isFinite(e.x() + e.y() + e.z())) {
            particles.burst(e.x(), e.y() + 0.6f, e.z(), Math.clamp((int) e.amount(), 1, 100), 2.5f, 0.2f, 1, 0, new Particles.Kind(sprite, Palette.WHITE, Palette.WHITE, 1));
        }
        return e.name().startsWith("script ");
    }

    /** What an ability of a game looks and sounds like: the particles and the sound that its author chose, or those of its shape. */
    private boolean ability(GameEvent e) {
        String name = e.name(), what = name.startsWith(Look.PREPARES) ? Look.PREPARES : name.startsWith(Look.LANDS) ? Look.LANDS : name.startsWith(Look.CASTS) ? Look.CASTS : null;
        if (what == null) return false;
        GameAbility made = abilities.own(Ware.number(name.substring(what.length())));
        if (made == null || !Float.isFinite(e.x() + e.y() + e.z() + e.amount())) return true;
        GameAbility.Shape shape = made.shape();
        Particles.Kind kind = ParticleSheet.NAMES.contains(made.particles) ? new Particles.Kind(made.particles, Palette.WHITE, Palette.WHITE, 1) : made.fights() ? Palette.CRIT : Palette.HAPPY;
        int color = made.fights() ? Palette.GOLD : sight.friend();
        float reach = Math.clamp(e.amount(), 0, 20);
        if (what.equals(Look.PREPARES)) {
            particles.burst(e.x(), e.y() + 1.6f, e.z(), 14, 1.5f, 0.16f, 0.6f, -1, kind);
            foley.at("charge_warning", 0.6f, 1.4f, e.x(), e.z());
        } else if (what.equals(Look.CASTS)) {
            String sound = ScriptNews.sound(made.sound);
            foley.at(sound != null ? sound : switch (shape) {
                case AROUND -> made.fights() ? "cry" : "stand";
                case AHEAD -> "sweep";
                case LINE -> "beam";
                case THROWN -> "ignite";
                case POINTER -> "cast";
                case DASH -> "bash";
                case LEAP -> "leap";
                case BLINK -> "blink";
            }, 1, 1, e.x(), e.z());
            if (shape == GameAbility.Shape.AHEAD) for (int i = -2; i <= 2; i++) {
                float yaw = e.amount() + i * 0.45f;
                for (float far = 1; far <= made.range; far += 1) particles.burst(e.x() + (float) Math.sin(yaw) * far, e.y() + 0.9f, e.z() + (float) Math.cos(yaw) * far, 2, 1, 0.18f, 0.4f, 0, kind);
            }
            else particles.burst(e.x(), e.y() + 1, e.z(), 14, 2.5f, 0.18f, 0.5f, 0, kind);
        } else if (shape == GameAbility.Shape.LINE) {
            Visual by = visuals.get(e.entity());
            float yaw = by == null ? 0 : by.state.yaw(), sin = (float) Math.sin(yaw), cos = (float) Math.cos(yaw);
            for (float far = 0.8f; far < reach; far += 0.4f) particles.burst(e.x() + sin * far, e.y() + 1.1f, e.z() + cos * far, 2, made.width * 0.6f, 0.18f, 0.5f, 0, kind);
        } else if (reach <= 0) {
            particles.burst(e.x(), e.y() + 1, e.z(), 10, 2, 0.16f, 0.4f, 2, kind);
        } else {
            ring(new Ring(e.x(), e.y(), e.z(), reach, 0.45f, color, new float[1]));
            for (int i = 0; i < 10; i++) {
                double angle = Math.PI * 2 * i / 10;
                particles.burst(e.x() + (float) Math.cos(angle) * reach * 0.6f, e.y() + 0.5f, e.z() + (float) Math.sin(angle) * reach * 0.6f, 3, 1.5f, 0.2f, 0.7f, 0, kind);
            }
            if (shape == GameAbility.Shape.LEAP || shape == GameAbility.Shape.THROWN) foley.at(shape == GameAbility.Shape.LEAP ? "landed" : "burst", 0.8f, 1, e.x(), e.z());
        }
        return true;
    }

    public void event(GameEvent e) {
        if (script(e) || ability(e)) return;
        if (e.name().equals(Downpour.STRIKE)) {
            if (downpour != null) downpour.strike(e.x(), e.y(), e.z());
            return;
        }
        Visual visual = visuals.get(e.entity());
        float pan = side(e.x(), e.z());
        switch (e.name()) {
            case "hit" -> {
                if (visual != null) visual.flash = 1;
                if (visual != null && visual.mob != null) say(visual, "hurt");
                // The blow that ends the game does more damage than anybody has life.
                if (e.amount() < 1000) number(e, e.amount() >= 50 ? Palette.GOLD : Palette.WHITE);
                particles.burst(e.x(), e.y() + height(visual) * 0.6f, e.z(), 10, 4, 0.16f, 0.4f, 9, e.amount() >= 50 ? Palette.MAGIC_CRIT : Palette.CRIT);
                particles.burst(e.x(), e.y() + height(visual) * 0.8f, e.z(), 3, 1.5f, 0.16f, 0.6f, 3, Palette.DAMAGE);
            }
            case "hurt" -> {
                if (visual != null) visual.flash = 1;
                number(e, sight.danger());
                particles.burst(e.x(), e.y() + 1.4f, e.z(), 6, 2, 0.16f, 0.6f, 5, Palette.DAMAGE);
                camera.shake(0.5f);
            }
            // A mob goes up in smoke a moment later.
            case "death" -> {
                if (visual == null || visual.mob == null) particles.burst(e.x(), e.y() + 0.8f, e.z(), 24, 2, 0.28f, 0.9f, -1, Palette.POOF);
            }
            case "dodge" -> particles.burst(e.x(), e.y() + 0.2f, e.z(), 10, 1.6f, 0.18f, 0.45f, -0.5f, Palette.POOF);
            case "smash" -> {
                particles.crumbs(e.x(), e.y() + 0.9f, e.z(), 40, 5, 0.14f, 0.9f, 12, visual == null ? NOTHING : visual.model.mesh, 0xFF8E6B3E);
                camera.shake(0.2f);
            }
            case "upgrade" -> {
                int color = Palette.SHRINES[Math.clamp((int) e.amount(), 0, 2)];
                particles.burst(e.x(), e.y() + 1.2f, e.z(), 50, 4, 0.2f, 1.2f, -1, Palette.swirl(color));
                ring(new Ring(e.x(), e.y(), e.z(), 2.5f, 0.6f, color, new float[1]));
            }
            case "spin" -> {
                for (int i = 0; i < 8; i++) {
                    double angle = Math.PI * 2 * i / 8;
                    float reach = e.amount() * 0.7f;
                    particles.still(e.x() + (float) Math.cos(angle) * reach, e.y() + 1, e.z() + (float) Math.sin(angle) * reach, 0.9f, 0.3f, Palette.SWEEP);
                }
            }
            // The amounts of these are how far they reach.
            case "cry" -> {
                ring(new Ring(e.x(), e.y(), e.z(), e.amount(), 0.5f, Palette.GOLD, new float[1]));
                particles.burst(e.x(), e.y() + 1.8f, e.z(), 20, 4, 0.2f, 0.7f, 0, Palette.CRIT);
            }
            case "stand" -> {
                ring(new Ring(e.x(), e.y(), e.z(), e.amount(), 0.6f, Palette.WHITE, new float[1]));
                particles.burst(e.x(), e.y() + 1, e.z(), 30, 2.5f, 0.16f, 1, -0.5f, Palette.glitter(Palette.WHITE));
            }
            case "landed" -> {
                ring(new Ring(e.x(), e.y(), e.z(), e.amount(), 0.35f, Palette.WHITE, new float[1]));
                particles.burst(e.x(), e.y() + 0.3f, e.z(), 24, 5, 0.24f, 0.6f, 1, Palette.POOF);
                camera.shake(0.3f);
            }
            case "leap", "retreat", "bash" -> particles.burst(e.x(), e.y() + 0.2f, e.z(), 12, 2, 0.2f, 0.5f, -0.5f, Palette.POOF);
            case "blink" -> particles.burst(e.x(), e.y() + 1, e.z(), 40, 2, 0.16f, 0.7f, -2, Palette.PORTAL);
            case "fireball" -> particles.burst(e.x(), e.y() + 1.2f, e.z(), 14, 2.5f, 0.18f, 0.4f, -1, Palette.FLAME);
            case "volley" -> particles.burst(e.x(), e.y() + 1.2f, e.z(), 10, 3, 0.14f, 0.35f, 4, Palette.CRIT);
            case "level up" -> particles.burst(e.x(), e.y() + 1.2f, e.z(), 30, 2.5f, 0.16f, 1.1f, -1, Palette.HAPPY);
            case "improved", "chosen" -> particles.burst(e.x(), e.y() + 1.2f, e.z(), 30, 2.2f, 0.16f, 1.2f, -1, Palette.ENCHANT);
            case "slam_warning" -> {
                // One that a game made shows it for as long as it lasts.
                if (visual == null || foes.doing(visual.state.type(), visual.state.animation()) == null) ring(new Ring(e.x(), e.y(), e.z(), e.amount(), warning, sight.danger(), new float[1]));
            }
            case "slam" -> {
                particles.burst(e.x(), e.y() + 0.6f, e.z(), 8, 6, 1, 0.6f, 0, Palette.EXPLOSION);
                particles.burst(e.x(), e.y() + 0.3f, e.z(), 40, 8, 0.28f, 0.9f, 2, Palette.POOF);
                camera.shake(1);
            }
            case "fizzle" -> particles.burst(e.x(), e.y() + 0.3f, e.z(), 12, 2, 0.16f, 0.4f, 2, visual != null && visual.goods > 0 ? Palette.POOF : Palette.WITCH);
            case "flag taken", "flag dropped", "flag back", "held" -> particles.burst(e.x(), e.y() + 1, e.z(), 16, 2, 0.14f, 0.8f, 1, Palette.glitter(paint(e)));
            case "flag brought" -> particles.burst(e.x(), e.y() + 1, e.z(), 60, 4, 0.16f, 1.3f, 3, Palette.glitter(paint(e)));
            case "match begins", "match over", "team" -> { }
            case "checkpoint" -> particles.burst(e.x(), e.y() + 1, e.z(), 40, 3, 0.16f, 1.1f, 2, Palette.HAPPY);
            case "guarded" -> particles.burst(e.x(), e.y() + 1, e.z(), 14, 3, 0.18f, 0.5f, 5, Palette.CRIT);
            case "wave" -> { }
            case "coin" -> particles.burst(e.x(), e.y() + 0.5f, e.z(), 8, 2.5f, 0.12f, 0.5f, 6, Palette.glitter(Palette.GOLD));
            case "taken" -> {
                // The amount is the health that it gave back.
                number(e, sight.friend());
                particles.burst(e.x(), e.y() + 0.6f, e.z(), 6, 1.5f, 0.2f, 0.8f, -1, Palette.HEART);
            }
            case "eat" -> {
                number(e, sight.friend());
                Things.Item food = visual == null || visual.look == null ? null : things.item(visual.look.held());
                particles.crumbs(e.x(), e.y() + 1.8f, e.z(), 14, 1.8f, 0.09f, 0.6f, 9, food == null ? NOTHING : food.mesh(), 0xFFD8A860);
                particles.burst(e.x(), e.y() + 2, e.z(), 3, 1, 0.2f, 0.8f, -1, Palette.HEART);
            }
            case "block" -> particles.burst(e.x(), e.y() + 1.2f, e.z(), 12, 3.5f, 0.14f, 0.35f, 6, Palette.CRIT);
            case "wear" -> particles.burst(e.x(), e.y() + 1.2f, e.z(), 10, 1.5f, 0.1f, 0.5f, -1, Palette.glitter(Palette.WHITE));
            case "totem" -> {
                particles.burst(e.x(), e.y() + 1.2f, e.z(), 75, 6, 0.18f, 1.6f, 4, Palette.TOTEM_GREEN);
                particles.burst(e.x(), e.y() + 1.2f, e.z(), 25, 6, 0.18f, 1.6f, 4, Palette.TOTEM_YELLOW);
            }
            case "burst" -> {
                // The amount is how far it reaches.
                float reach = Math.clamp(e.amount(), 1, 8);
                particles.burst(e.x(), e.y() + 0.7f, e.z(), 14, reach * 2, 1, 0.6f, 0, Palette.EXPLOSION);
                particles.burst(e.x(), e.y() + 0.5f, e.z(), 30, reach * 2, 0.25f, 1, -1, Palette.SMOKE);
                camera.shake(0.8f);
            }
            // What breaks over somebody. The amount is its number among the brews.
            case "splash" -> {
                int color = Brew.values()[Math.clamp((int) e.amount(), 0, Brew.values().length - 1)].color();
                particles.burst(e.x(), e.y() + 0.5f, e.z(), 40, 5, 0.2f, 1, -1, Palette.swirl(color));
                ring(new Ring(e.x(), e.y(), e.z(), 3, 0.4f, color, new float[1]));
            }
            // Each moment that something lasts on a body. The amount is its number.
            case "status" -> {
                Status status = Status.values()[Math.clamp((int) e.amount(), 0, Status.values().length - 1)];
                if (status == Status.FIRE) particles.stream(e.x(), e.y() + 0.3f, e.z(), 4, 0.4f, 0.9f, 0.18f, 0.6f, -1, Palette.FLAME);
                else particles.stream(e.x(), e.y() + 0.4f, e.z(), 2, 0.4f, 0.8f, 0.16f, 0.8f, -0.5f, Palette.swirl(status.color));
            }
            case "raised" -> particles.burst(e.x(), e.y() + 1, e.z(), 30, 2.5f, 0.16f, 1.2f, -0.5f, Palette.HAPPY);
            case "talk" -> {
                if (visual != null && visual.mob != null) say(visual, "ambient");
            }
            case "trade" -> particles.burst(e.x(), e.y() + 1.6f, e.z(), 8, 1.2f, 0.14f, 0.8f, -0.5f, Palette.HAPPY);
            case "enchant" -> particles.burst(e.x(), e.y() + 1.2f, e.z(), 30, 2.2f, 0.16f, 1.2f, -1, Palette.ENCHANT);
            case "thorns" -> particles.burst(e.x(), e.y() + 1, e.z(), 8, 3, 0.14f, 0.4f, 4, Palette.MAGIC_CRIT);
            case "found" -> {
                // The first one of its kind. The amount is its number.
                Goods goods = Goods.at((int) e.amount());
                particles.burst(e.x(), e.y() + 1.2f, e.z(), 24, 2.5f, 0.12f, 0.9f, -1, Palette.glitter(Palette.RARITY[goods == null ? 0 : goods.rarity]));
            }
            case "pick" -> particles.burst(e.x(), e.y() + 0.6f, e.z(), 4, 1.5f, 0.1f, 0.4f, -1, Palette.glitter(Palette.WHITE));
            case "sell" -> particles.burst(e.x(), e.y() + 1.2f, e.z(), 12, 2.5f, 0.12f, 0.5f, 6, Palette.glitter(Palette.GOLD));
            case "potion", "drink" -> particles.burst(e.x(), e.y() + 1, e.z(), 12, 1.6f, 0.18f, 0.8f, -2, Palette.swirl(Palette.HEALING));
            case "chest", "crystal", "victory" -> particles.burst(e.x(), e.y() + 1.2f, e.z(), 70, 5, 0.18f, 1.4f, 4, Palette.CRYSTAL);
            case "teleport" -> particles.burst(e.x(), e.y() + 1, e.z(), 50, 2.5f, 0.16f, 0.8f, -2, Palette.PORTAL);
            case "summon" -> particles.burst(e.x(), e.y() + 2, e.z(), 40, 4, 0.2f, 0.9f, 0, Palette.WITCH);
            default -> Warnings.event(e, visual == null ? 0 : visual.state.yaw(), particles);
        }
        Entity source = e.name().equals("message") ? level.entity(e.entity()) : null;
        Message text = source == null ? null : source.get(Message.class);
        if (text != null && text.text != null) {
            show(text.text.length() > 200 ? text.text.substring(0, 200) : text.text, text.seconds);
        }
        // The same sound as a fall, but deeper.
        if (e.name().equals("defeat")) audio.play("fallen", 1, 0.6f, pan);
        else if (visual != null && visual.mob != null && (e.name().equals("death") || e.name().equals("shoot"))) audio.play(visual.mob + "." + e.name(), 1, 1, pan);
        // The other enemies cast spells and the players have bows.
        else if (e.name().equals("shoot") && visual != null && visual.body != null) audio.play("cast", 1, 1, pan);
        else foley.event(e, visual == null ? null : visual.state);
    }

    public void update(GameClient client, float seconds) {
        told = client.stats();
        me = client.player();
        follow(client.stats(), seconds);
        darkness = Math.clamp(darkness + (client.stats().getOrDefault("dark", 0f) > 0 ? seconds : -seconds) * 1.5f, 0, 1);
        warning = Difficulty.of(client.stats()).warning;
        update(client.entities(), client.player(), seconds, client.shownTick(), client.tickRate());
    }

    /** {@code who} gives null for a player without a skin. */
    void skins(IntFunction<Things.Skin> who) {
        skins = who;
    }

    /** {@code player} is the entity that the camera follows. All that is new to this view begins now. */
    public void update(Map<Integer, EntityState> entities, int player, float seconds) {
        update(entities, player, seconds, Float.NEGATIVE_INFINITY, 1);
    }

    /** Whether it can go on with the same model. Only a player changes, with what they wear. */
    private static boolean same(String before, String now) {
        return before.equals(now) || Look.of(before) != null && Look.of(now) != null;
    }

    /** The seconds that an animation has lasted in the match. Whoever has just arrived sees it where it is, and a server may say anything. */
    private static float since(EntityState state, float tick, float tickRate) {
        return Math.clamp((tick - state.animationStart()) / tickRate, 0, MOST_SINCE);
    }

    /** How much slower than usual an entity does what it does now: an enemy that warns takes as long as the difficulty of the match says. */
    private float slow(EntityState state) {
        if (warning == 1) return 1;
        String type = state.type(), doing = state.animation();
        if (type.equals("fangs") || type.equals("breath")) return doing.equals("active") ? 1 : warning;
        return DepthsBot.enemy(state) && (doing.equals("attack") || Move.of(doing) != null || foes.doing(type, doing) != null) ? warning : 1;
    }

    /** {@code tick} is the one of the match that is seen. */
    private void update(Map<Integer, EntityState> entities, int player, float seconds, float tick, float tickRate) {
        time += seconds;
        for (Visual visual : visuals.values()) visual.seen = false;
        renew();
        for (EntityState state : entities.values()) {
            if (state.type().equals(MovingPart.TYPE)) {
                places.put(state.id(), state);
                continue;
            }
            if (state.type().equals(SkyClock.TYPE)) {
                if (heaven != null) heaven.follow(state, seconds);
                continue;
            }
            if (state.type().equals(LevelEffects.TYPE) || state.type().equals(LevelVolumes.TYPE)) continue;
            if (state.type().equals(PushedBox.TYPE)) {
                places.put(state.id(), state);
                continue;
            }
            Visual v = visuals.get(state.id());
            if (v == null || !same(v.state.type(), state.type())) visuals.put(state.id(), v = create(state));
            v.state = state;
            dress(v, state.id() == player);
            arm(v);
            boolean restart = v.start != state.animationStart();
            v.seen = true;
            // With itself and not with the news of the server, which are here a moment before it, and low enough to see it from the first moment.
            if (v.age == 0 && seconds > 0 && state.type().startsWith(Look.ALLY)) {
                particles.burst(state.x(), state.y() + 0.1f, state.z(), 14, 2, 0.16f, 0.6f, 0, Palette.POOF);
                foley.at("summon", 0.7f, 1.3f, state.x(), state.z());
            }
            v.age += seconds;
            v.flash = Math.max(0, v.flash - seconds * 6);
            float slow = slow(state), passed = seconds / slow;
            v.clock += passed;
            float late = 0;
            if (restart) {
                // A server may say anything.
                if (v.model.animator.has(state.animation())) v.model.animator.play(state.animation(), v.start == Integer.MIN_VALUE ? 0 : 0.12f, true);
                if (v.start != Integer.MIN_VALUE) sweep(v);
                v.start = state.animationStart();
                v.clock = since(state, tick, tickRate) / slow;
                late = v.clock;
                if (v.mob != null && state.animation().equals("attack") && late < 0.5f) say(v, "attack");
            }
            crack(v);
            voice(v, seconds);
            if (gone(v) && v.clock - passed <= SMOKE) particles.burst(state.x(), state.y() + 0.5f, state.z(), 20, 1.5f, 0.28f, 0.9f, -1, Palette.POOF);
            for (Animated held : v.held) held.model.animator.update(seconds);
            v.model.animator.update(passed + late);
            sparkle(v, seconds);
            if (state.type().equals("breath") && state.animation().equals("active")) particles.stream(state.x(), state.y() + 0.2f, state.z(), 1, 1.6f, 0.5f, 0.3f, 0.9f, 0, Palette.BREATH);
            if (state.type().equals("bolt")) particles.burst(state.x(), state.y() + 0.3f, state.z(), 1, 0.6f, 0.14f, 0.35f, 0, Palette.WITCH);
        }
        visuals.values().removeIf(v -> !v.seen);
        present.clear();
        for (Visual v : visuals.values()) if (v.body != null) present.put(v.body, v);
        for (Animated a : models.animated) a.model.animator.update(seconds);
        effects.update(seconds, entities, camera.target, particles, audio, this::moved);
        if (heaven != null) {
            heaven.update(seconds);
            heaven.roofs.follow(places);
            downpour.update(seconds, camera.target, cutaway() == null ? Float.POSITIVE_INFINITY : cutaway.ceiling(), particles, foley::weather);
        }
        particles.update(seconds);
        numbers.removeIf(n -> (n.age[0] += seconds) >= NUMBER_SECONDS);
        rings.removeIf(r -> (r.age[0] += seconds) >= r.life);
        EntityState me = entities.get(player);
        waters.update(entities, me, camera, particles, foley, seconds);
        film(me, seconds);
        for (Visual v : visuals.values()) sink(v, seconds);
        light(me);
        foley.update(entities, player, seconds);
        ambience.update(entities, camera.target, seconds);
    }

    /** What a sword leaves in the air. */
    private void sweep(Visual v) {
        EntityState s = v.state;
        Goods held = v.look == null ? null : looks.items.shown(v.look.held());
        if (held == null || !held.id.endsWith("_sword") || !SWINGS.contains(s.animation())) return;
        particles.still(s.x() + (float) Math.sin(s.yaw()) * 1.3f, s.y() + 1.2f, s.z() + (float) Math.cos(s.yaw()) * 1.3f, 1.1f, 0.25f, Palette.SWEEP);
    }

    /** Rare items on the floor give off sparks, and what flies leaves a trail. */
    private void sparkle(Visual v, float seconds) {
        if (v.goods == 0) return;
        EntityState s = v.state;
        boolean flies = s.type().startsWith(Look.THROWN);
        int rarity = v.ware.rarity();
        if (!flies && rarity == 0) return;
        float every = flies ? 0.03f : 0.4f / rarity;
        if ((int) (v.age / every) == (int) ((v.age - seconds) / every)) return;
        if (flies) particles.burst(s.x(), s.y() + 0.2f, s.z(), 1, 0.3f, 0.1f, 0.3f, 0, Palette.CRIT);
        else particles.stream(s.x(), s.y() + 0.1f, s.z(), 1, 0.4f, 0.9f, 0.1f, 0.9f, 0, Palette.glitter(Palette.RARITY[rarity]));
    }

    /** Where a point of an entity is after its mover, or after the enemy or the item that carries it. */
    Vector3f moved(Entity entity, Vector3f point) {
        Body body = body(entity);
        if (body != null) return moved(body, point);
        Part part = part(entity);
        EntityState place = part == null ? null : places.get(part.id);
        return place == null ? point : part.matrix(place).transformPosition(point);
    }

    private Vector3f moved(Body body, Vector3f point) {
        Visual v = present.get(body);
        return v == null ? AWAY : place(v).transformPosition(body.root.transformPosition(point));
    }

    private void light(EntityState me) {
        lights.points.clear();
        float left = 1 - 0.7f * darkness, fogStart = night.get(3).x, fogEnd = night.get(3).y;
        lights.sunColor.set(night.get(0));
        lights.skyColor.set(night.get(1));
        lights.groundColor.set(night.get(2));
        if (heaven != null) {
            lights.fogColor.set(ownFog);
            lights.fogStart = fogStart;
            lights.fogEnd = fogEnd;
            heaven.sheet = things.sky();
            heaven.sunk = Math.max(waters.sunk, waters.burning);
            heaven.light(lights);
            fog.set(lights.fogColor);
            fogStart = lights.fogStart;
            fogEnd = lights.fogEnd;
            downpour.light(lights);
        }
        lights.sunColor.mul(left);
        lights.skyColor.mul(left);
        lights.groundColor.mul(left);
        // From the camera, that is as far away as the hero is.
        lights.fogStart = fogStart + (12 - fogStart) * darkness;
        lights.fogEnd = fogEnd + (20 - fogEnd) * darkness;
        if (angle == Angle.BEHIND && !filming) {
            // It looks far ahead, and what is not drawn there must not be missed.
            lights.fogEnd = Math.min(lights.fogEnd, SEEN);
            lights.fogStart = Math.min(lights.fogStart, SEEN - HAZE);
        }
        soak();
        float dark = heaven == null ? 1 : heaven.night();
        for (Torch torch : torches) {
            PointLight light = torch.light;
            Vector3f p = new Vector3f(torch.home);
            EntityState place = torch.part == null || torch.body != null ? null : places.get(torch.part.id);
            if (place != null) torch.part.matrix(place).transformPosition(p);
            if (torch.body != null) p = moved(torch.body, p);
            if (p == AWAY) continue;
            if (light.atNight && dark <= 0) continue;
            float beat = (light.atNight ? dark : 1) * (1 - light.flicker * (0.5f + 0.5f * (float) (Math.sin(time * 11 + p.x * 3) * Math.sin(time * 7.3 + p.x))));
            // In front of its torch. Those of a row are all on the wall at the back.
            float ahead = layout.free() ? torch.yaw : 0;
            lights.points.add(new LightRig.Point(p.x + 0.9f * (float) Math.sin(ahead), p.y + light.offsetY, p.z + 0.9f * (float) Math.cos(ahead), light.radius, light.red * beat, light.green * beat, light.blue * beat));
        }
        if (me != null) lights.points.add(new LightRig.Point(me.x(), me.y() + 2.6f, me.z() + 0.6f, 9, 0.85f, 0.8f, 0.75f));
        for (Visual v : visuals.values()) {
            EntityState s = v.state;
            switch (s.type()) {
                case "bolt" -> lights.points.add(Palette.light(s.x(), s.y() + 0.4f, s.z(), 5, Palette.LIGHT_PURPLE, 1.2f));
                case "shrine_might" -> lights.points.add(Palette.light(s.x(), s.y() + 1.7f, s.z() + 0.5f, 4, Palette.RED_DYE, 3));
                case "shrine_vigor" -> lights.points.add(Palette.light(s.x(), s.y() + 1.7f, s.z() + 0.5f, 4, Palette.LIME_DYE, 2));
                case "shrine_spirit" -> lights.points.add(Palette.light(s.x(), s.y() + 1.7f, s.z() + 0.5f, 4, Palette.LIGHT_BLUE_DYE, 2));
                case "crystal", "altar" -> lights.points.add(Palette.light(s.x(), s.y() + 2, s.z(), 9, Palette.AMETHYST, 2));
                default -> { }
            }
        }
        // Few, because the rig is shared with the torches.
        visuals.values().stream().filter(v -> v.goods > 0 && v.ware.rarity() > 1 && v.state.type().startsWith(Look.DROP))
                .sorted(java.util.Comparator.comparingDouble(v -> camera.target.distance(v.state.x(), v.state.y(), v.state.z()))).limit(3)
                .forEach(v -> lights.points.add(Palette.light(v.state.x(), v.state.y() + 0.9f, v.state.z() + 0.3f, 2.5f, Palette.RARITY[v.ware.rarity()], 1)));
    }

    /** What is seen through water is blue and does not reach far, and through lava hardly anything is seen. */
    private void soak() {
        float sunk = waters.sunk, burning = waters.burning;
        lights.fogColor.set(fog);
        if (sunk == 0 && burning == 0) return;
        lights.fogColor.lerp(sunk > 0 ? DEEP : MOLTEN, Math.max(sunk, burning) * 0.9f);
        lights.sunColor.lerp(sunk > 0 ? DEEP : MOLTEN, sunk * 0.6f + burning);
        lights.skyColor.lerp(sunk > 0 ? DEEP : MOLTEN, sunk * 0.7f + burning);
        // From the camera, which is as far away as the hero is.
        float far = camera.distance * (float) Math.cos(camera.pitch);
        lights.fogStart += (far - 2 - lights.fogStart) * Math.max(sunk, burning);
        lights.fogEnd += (far + (burning > 0 ? 5 : 16) - lights.fogEnd) * Math.max(sunk, burning);
    }

    private Sight sight = new Sight();

    /** Whoever takes a blow turns red for a moment, and a mob that falls stays so, as in Minecraft. */
    private int hurt(Visual v) {
        int rest = Math.round(255 * (1 - 0.6f * (v.mob != null && v.state.animation().equals("death") ? 1 : v.flash * sight.flash)));
        return 0xFFFF0000 | rest << 8 | rest;
    }

    /** What the player chose about colours and flashes. */
    void sight(Sight sight) {
        this.sight = sight;
        camera.shakes = sight.shake;
        if (heaven == null) return;
        heaven.flashes = sight.flash;
        heaven.still = !sight.sways;
    }

    /** Fills the queue of everything that moves. */
    @Override
    public RenderQueue draw() {
        RenderQueue dynamic = models.dynamic;
        dynamic.clear();
        for (Visual v : visuals.values()) {
            EntityState s = v.state;
            if (away(s.x(), s.y(), s.z(), 34) || gone(v)) continue;
            if (sight.contrast && DepthsBot.enemy(s)) Warnings.enemy(dynamic, s, 0.8f * v.scale, sight);
            if (v.body != null) {
                GameFoe.Attack attack = foes.doing(s.type(), s.animation());
                if (attack == null) Warnings.move(dynamic, s, v.clock, sight);
                else Warnings.attack(dynamic, s, attack, v.body.foe.width, v.clock, sight);
                Matrix4f place = place(v);
                ModelRenderer look = v.body.entity.get(ModelRenderer.class);
                v.model.draw(dynamic, place.mul(shape(v), new Matrix4f()), hurt(v), v.flash * sight.flash * 0.6f, look == null ? -1 : look.roughness, look == null ? -1 : look.metallic);
                for (Animated held : v.held) held.model.draw(dynamic, place.mul(held.matrix, new Matrix4f()), hurt(v), v.flash * sight.flash * 0.6f, held.look.roughness, held.look.metallic);
                continue;
            }
            if (v.goods > 0) {
                if (v.item == null) continue;
                boolean flies = s.type().startsWith(Look.THROWN);
                Matrix4f place = flies ? thrown(v) : new Matrix4f().translation(s.x(), s.y() + hover(v), s.z()).rotateY(v.age * v.spin).mul(ground(v));
                // A little light of its own, to be seen in the dark corners.
                v.model.draw(dynamic, place, 0xFFFFFFFF, 0.25f);
                // Only what is rare is marked. The others lie on their shadow, as in Minecraft.
                int rarity = v.ware.rarity();
                if (rarity > 0 && s.type().startsWith(Look.DROP)) dynamic.ring(s.x(), s.y() + 0.03f, s.z(), 0.42f, 0.48f, Palette.RARITY[rarity], 1);
                continue;
            }
            if (s.type().startsWith(Look.ZONE)) {
                GameAbility made = abilities.own(Ware.number(s.type().substring(Look.ZONE.length())));
                if (made != null) Warnings.zone(dynamic, s, made.radius, v.clock, made.fights() ? Palette.GOLD : sight.friend());
                continue;
            }
            if (s.type().startsWith(Warnings.MARK)) {
                Warnings.circle(dynamic, s, v.clock, sight);
                continue;
            }
            if (s.type().equals("fangs") || s.type().equals("breath")) {
                Warnings.mark(dynamic, s, v.clock, sight);
                if (!s.animation().equals("active")) continue;
            }
            Matrix4f matrix = new Matrix4f().translation(s.x(), s.y() + hover(v), s.z()).rotateY(s.yaw() + v.age * v.spin).scale(v.scale, v.scale * (1 - 0.9f * v.sunk), v.scale);
            // They come out of the floor and go back.
            if (s.type().equals("fangs")) matrix.translate(0, 0.9f * (float) Math.sin(Math.PI * Math.min(1, v.clock / 0.4f)) - 0.4f, 0).scale(1.5f);
            boolean magic = s.type().equals("bolt") || s.type().equals("crystal");
            v.model.draw(dynamic, matrix, hurt(v), Math.max(magic ? 0.85f : 0, v.flash * sight.flash * 0.6f));
        }
        for (Part part : parts.values()) {
            EntityState place = places.get(part.id);
            if (place == null || away(place.x(), place.y(), place.z(), 50)) continue;
            Matrix4f moved = part.matrix(place);
            for (Piece piece : models.pieces.getOrDefault(part, List.of())) dynamic.add(piece.mesh, piece.mesh.rest, moved.mul(piece.matrix, new Matrix4f()), 0xFFFFFFFF, 0, piece.look.roughness, piece.look.metallic);
        }
        for (Animated a : models.animated) {
            EntityState place = a.part == null ? null : places.get(a.part.id);
            Matrix4f matrix = place == null ? a.matrix : a.part.matrix(place).mul(a.matrix);
            if (!away(matrix.m30(), matrix.m31(), matrix.m32(), 34)) a.model.draw(dynamic, matrix, 0xFFFFFFFF, 0, a.look.roughness, a.look.metallic);
        }
        sides(dynamic);
        for (Ring ring : rings) {
            float t = ring.age[0] / ring.life;
            if (ring.color == sight.danger()) Warnings.edge(dynamic, ring.x, ring.y + 0.04f, ring.z, ring.radius, 0.12f, ring.color, sight);
            else dynamic.ring(ring.x, ring.y + 0.04f, ring.z, ring.radius - 0.12f, ring.radius, ring.color, 1);
            float grow = ring.radius * t;
            dynamic.ring(ring.x, ring.y + 0.03f, ring.z, Math.max(0, grow - 0.3f), grow, ring.color, 0.7f);
        }
        ParticleSheet sheet = things.particles();
        if (sheet != null && (particles.sheet != sheet || expecting != dynamic)) {
            particles.sheet = sheet;
            expecting = dynamic;
            // With the rest of the level, and not in the frame of the first particle.
            dynamic.expect(sheet.texture, true);
        }
        particles.draw(dynamic, camera, time);
        if (downpour != null) downpour.draw(dynamic);
        waters.draw(dynamic, things.liquids(), grids.liquids(), camera, time, Math.min(44, lights.fogEnd));
        return dynamic;
    }

    /** Health bars over wounded enemies and friends. */
    public void drawBars(UiPainter painter, GameClient client, float width, float height, float pixel) {
        drawBars(painter, client, width, height, pixel, 1);
    }

    /** Over whoever has something to say: ! for something new, and ? for a task that needs them. {@code pixel} is the one of the letters. */
    private void sign(UiPainter painter, GameClient client, Visual v, float width, float height, float pixel) {
        EntityState s = v.state;
        int mark = client.stats().getOrDefault(v.mark, 0f).intValue();
        if (mark != Story.NEWS && mark != Story.ASKED || away(s.x(), s.y(), s.z(), 34)) return;
        Vector3f at = camera.project(new Vector3f(s.x(), s.y() + v.tall + 0.45f + 0.08f * (float) Math.sin(time * 4), s.z()), width, height);
        if (at == null) return;
        float size = 18 * pixel;
        painter.text(mark == Story.ASKED ? "?" : "!", at.x - size / 2, at.y - size, size, size, size, sight.contrast ? GuiColors.WHITE : GuiColors.YELLOW, false, 1, 1);
    }

    /** What is said in a window: the model of somebody of the level from the front, in a box of the screen. Returns false when it is not there. */
    boolean face(UiPainter painter, int entity, float x, float y, float width, float height) {
        Body body = bodies.get(entity);
        Visual v = body == null ? null : present.get(body);
        if (v == null || v.model.mesh.vertexCount == 0 && v.held.isEmpty()) return false;
        // The upper part of whoever is tall, and all of what is not.
        float seen = Math.min(v.tall, Math.max(0.6f, v.tall * 0.45f)), scale = height / seen * 0.8f;
        portrait.clear();
        Matrix4f place = new Matrix4f().translate(x + width / 2, y + height * 0.12f, 0).scale(scale, -scale, scale).rotateX(0.12f).rotateY(-0.35f).translate(0, -v.tall, 0);
        v.model.draw(portrait, place.mul(body.shape, new Matrix4f()), GuiColors.WHITE, 0);
        for (Animated held : v.held) held.model.draw(portrait, place.mul(held.matrix, new Matrix4f()), GuiColors.WHITE, 0);
        painter.model(Figure.flat(portrait), x, y, width, height);
        return true;
    }

    /** {@code letters}: how much larger the numbers are. */
    void drawBars(UiPainter painter, GameClient client, float width, float height, float pixel, float letters) {
        for (Visual v : visuals.values()) {
            EntityState s = v.state;
            boolean hero = Look.of(s.type()) != null;
            if (v.mark != null) sign(painter, client, v, width, height, letters * pixel);
            // The one of a boss is at the top of the screen.
            if (s.type().equals("barrel") || v.goods > 0 || v.body != null && (v.body.foe == null || v.body.foe.boss)) continue;
            if (s.id() == client.player() || s.type().equals("golem") || s.health() <= 0 || s.health() >= 1 && !hero || away(s.x(), s.y(), s.z(), 34)) continue;
            Vector3f at = camera.project(new Vector3f(s.x(), s.y() + (hero ? 2.7f : height(v) + (v.body == null ? 0.2f : 0.5f)), s.z()), width, height);
            if (at == null) continue;
            // Like the one of a worn tool: its colour over black, which goes one pixel further down.
            float w = 22 * pixel, x = Math.round(at.x - w / 2), y = Math.round(at.y);
            painter.rect(x, y, w, 3 * pixel, 0, GuiColors.BLACK);
            painter.rect(x, y, Math.max(1, Math.round(22 * s.health())) * pixel, 2 * pixel, 0, hero && team(s.id()) == team(me) ? sight.friend() : sight.danger());
        }
        for (Number n : numbers) {
            float t = n.age[0] / NUMBER_SECONDS;
            Vector3f at = camera.project(new Vector3f(n.x, n.y + t * 1.1f, n.z), width, height);
            if (at == null) continue;
            float w = height * 0.2f, h = height * 0.05f;
            int alpha = Math.round(255 * Math.min(1, (1 - t) * 2.5f));
            if (alpha > 8) painter.text(n.text, at.x - w / 2, at.y - h / 2, w, h, height * 0.032f * n.size * letters, GuiColors.alpha(n.color, alpha), false, 1, 1);
        }
    }

    @Override
    public float time() {
        return time;
    }

    @Override
    public Camera camera() {
        return camera;
    }

    @Override
    public LightRig lights() {
        return lights;
    }
}
