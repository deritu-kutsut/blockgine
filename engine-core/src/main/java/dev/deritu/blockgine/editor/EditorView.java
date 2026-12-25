package dev.deritu.blockgine.editor;

import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.blocks.GridRay;
import dev.deritu.blockgine.blocks.StructureFile;
import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.logic.Cutscene;
import dev.deritu.blockgine.logic.CutsceneTrack;
import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.Hazard;
import dev.deritu.blockgine.logic.LevelEffects;
import dev.deritu.blockgine.logic.Liquid;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.ParticleEmitter;
import dev.deritu.blockgine.logic.Push;
import dev.deritu.blockgine.logic.Pushable;
import dev.deritu.blockgine.logic.Roofs;
import dev.deritu.blockgine.minecraft.GridView;
import dev.deritu.blockgine.minecraft.LiquidSheet;
import dev.deritu.blockgine.minecraft.ParticleSheet;
import dev.deritu.blockgine.render.ModelInstance;
import dev.deritu.blockgine.render.Particles;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.logic.SignalUser;
import dev.deritu.blockgine.logic.Sky;
import dev.deritu.blockgine.logic.Teleporter;
import dev.deritu.blockgine.logic.Weather;
import dev.deritu.blockgine.logic.Zone;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.Volume;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.render.Heaven;
import dev.deritu.blockgine.render.Layers;
import dev.deritu.blockgine.render.LightRig;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.RenderView;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.Blueprint;
import dev.deritu.blockgine.scene.Blueprints;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.Part;
import dev.deritu.blockgine.scene.Parts;
import dev.deritu.blockgine.scene.Placed;
import dev.deritu.blockgine.scene.PointLight;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.Slide;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.GuiSprites;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiPainter;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** The visual scene editor: a free camera, handles to move things, and panels with the objects, the palette and the properties. */
public final class EditorView implements RenderView {
    private static final int[] AXIS_COLORS = {GuiColors.RED, GuiColors.GREEN, GuiColors.BLUE};
    private static final Vector3f[] AXES = {new Vector3f(1, 0, 0), new Vector3f(0, 1, 0), new Vector3f(0, 0, 1)};
    private static final float[] SNAPS = {0.5f, 0.25f, 1, 0};
    private static final int NONE = -1, PLANE = 3;

    /** Those that are {@code quiet} are to write in. */
    private record Hot(String label, float x, float y, float width, float height, boolean quiet, Runnable action) {
        Hot(String label, float x, float y, float width, float height, Runnable action) {
            this(label, x, y, width, height, false, action);
        }

        boolean contains(float px, float py) {
            return px >= x && py >= y && px < x + width && py < y + height;
        }
    }

    /** One editable value. {@code step} 0 means that it has no plus and minus buttons, and below 0 that it is a yes or no. With {@code choices} those buttons go through them, and what was written is one of them. When it is {@code free} it can be any other, and there are no buttons. {@code way} is for the signals, and null for anything else. */
    record Property(String key, String label, Supplier<String> get, Predicate<String> set, float step, List<String> choices, boolean free, Signals.Way way, Slide slide) {
        Property(String key, String label, Supplier<String> get, Predicate<String> set, float step, List<String> choices, boolean free) {
            this(key, label, get, set, step, choices, free, null, null);
        }

        Property(String key, String label, Supplier<String> get, Predicate<String> set, float step, List<String> choices) {
            this(key, label, get, set, step, choices, false);
        }

        Property(String key, String label, Supplier<String> get, Predicate<String> set, float step) {
            this(key, label, get, set, step, List.of());
        }
    }

    private final EditorHost host;
    private final Language language;
    private SceneEditor editor;
    private final Camera camera = new Camera();
    private final LightRig lights = new LightRig();
    private RenderQueue dynamic = new RenderQueue();
    private final SceneModels models;
    private final Set<String> held = new HashSet<>();
    private final List<Hot> hots = new ArrayList<>();
    private final List<Property> properties = new ArrayList<>();
    /** What can be chosen for the value that is being written, drawn over the panel. */
    private final List<Hot> offered = new ArrayList<>();
    /** Where the box of that value ends, or below 0 when it cannot be seen. */
    private float offeredY, offeredScroll;
    /** What a queue was made from: meshes and matrices, in turns. */
    private record Group(List<Object> content, RenderQueue queue) {}

    private Map<Integer, Group> built = Map.of();
    private List<RenderQueue> still = List.of(), fixed = List.of();
    private final GridView grids;
    private final BuildMode build;
    /** Where the right button or the middle one was pressed. */
    private float pressedX, pressedY;
    private List<EditorHost.Item> palette = List.of(), foundIn;
    private List<Object> found = List.of(), foundFor;
    private List<String> levelNames = List.of();

    private record Lists(List<EditorHost.Item> palette, List<String> levels, List<String> blueprints, boolean common) {}

    /** What waits while a blueprint is changed: the level, or the blueprint that has it inside. {@code blueprint} is null for the level. */
    private record Outer(SceneEditor editor, String blueprint, boolean common, Vector3f target, float distance) {}

    private final java.util.ArrayDeque<Outer> outside = new java.util.ArrayDeque<>();
    /** The blueprint that is being changed, or null in a level. */
    private String blueprint;
    /** Whether what is being changed is {@link EditorHost#commons}. Its objects are only a list: where they are says nothing. */
    private boolean common, clipboardCommon;
    /** What is in the middle instead of the objects, or null, and the yaw and the pitch of the camera before it. */
    private Stage stage;
    private float yawBefore, pitchBefore;
    /** Which one of {@link EditorHost#commons}, while {@link #common}. */
    private String commonName = "";
    /** The only one of the {@link Parts} that shows its fields. */
    private String openPart = "";
    /** It was just opened, and may be further down than what is seen. */
    private boolean showPart;
    private List<String> blueprintNames = List.of();
    /** The name for the one that is about to be made, and of which things. */
    private String newBlueprint = "";
    private List<Entity> newBlueprintOf = List.of();
    private static final String BLUEPRINTS = "My blueprints";
    /** Whether that thing was not as in its blueprint, and when it was looked at. */
    private Entity differentFrom;
    private int differentAt;
    private boolean different;

    /** Those that are being read, or null. */
    private CompletableFuture<Lists> listing;
    private int builtRevision = -1, builtShapes, builtModels, renewals, snap, handle = NONE, orbit = NONE;
    /**
     * The panels are measured in thirds of a pixel of Minecraft, {@code unit}: how many each pixel has, how large its letters are, and how high a line, a
     * line with a picture are, and how wide the list of choices is. On a screen with less than this many pixels they become smaller than whole ones.
     */
    private static final float PIXEL = 3, TEXT = 30, ROW = 36, ICON_ROW = 54, TITLE = 33, OFFER = 690;
    private static final int LEAST_WIDTH = 512, LEAST_HEIGHT = 300;
    private float time, nextRefresh, width = 1, height = 1, unit = 1, mouseX, mouseY, objectsScroll, paletteScroll, propertiesScroll;
    private boolean solids;

    /** What the panel on the right shows. Whatever is selected takes the place of the others until one of them is chosen again. */
    private enum Panel {
        OBJECT("Object"), SIGNALS("Signals"), LEVELS("Levels"), CHECK("Check");

        final String label;

        Panel(String label) {
            this.label = label;
        }
    }

    private Panel panel = Panel.OBJECT;
    /** Whether something was selected after that panel was chosen, and what there was. */
    private boolean picked;
    private List<Integer> selection = List.of();
    private final Signals signals;
    /** What the files of the game have of {@link SceneEditor#everywhere}, and what they had before the last writing. */
    private List<Map<String, String>> named = List.of(), namedBefore;
    /** Which of the {@link #offered} the arrows are on, or below 0. */
    private int offeredAt = -1;
    /** One line of the list of problems. {@code problem} is null for the lines that head a group. */
    private record Row(EditorHost.Problem problem, String text, boolean title) {}

    private List<Row> problems = List.of();
    private int problemsRevision = -1, guiScale;
    private float problemsWidth;
    private List<EditorHost.Problem> wrong = List.of();
    /** The look for problems that is still going on, or null. */
    private CompletableFuture<List<EditorHost.Problem>> looking;
    /** Whether they were looked for in this level, and whether it was because it did not start. */
    private boolean looked, explaining;
    private float problemsScroll;
    /** From Play until the editor is back: a message in between says that the level did not start or broke. */
    private boolean trying;
    private int newRooms = 5, newKind, newSample;
    /** How much goes under the list of levels, as it was in the last frame. */
    private float underLevels = 700;
    /** How many lines of buttons were saved with smaller texts, and how many it takes in a window that is so low. */
    private int saved, tight;
    /** In a window that is so low the buttons say by themselves what they are for, without a title over them. */
    private boolean untitled;
    private String newSeed = "";
    /** What the host is writing, what to say once it is there, and what waits for it. */
    private CompletableFuture<?> writing;
    private boolean writingLevel;
    private String written;
    private Runnable afterwards;
    /** What was pressed with unsaved changes. Pressing it again goes on without them. */
    private String leaving = "";
    private String message = "", search = "", typing = "";
    private float messageUntil;
    private Property focus;
    /** The script that is being written, or null. */
    private ScriptView script;
    /** The scene whose time line is open, or null, and the last step that was copied from one. */
    private CutsceneView film;
    /** What takes the place of the scene, or null: the conversation of somebody, or the tasks of the game, which are the scene that is open then. */
    private Page page;
    private boolean panning;
    Cutscene.Step copiedStep;
    /** What was copied from one, when the platform has no clipboard. */
    private String copied = "";
    /** The last one that drew, which knows how wide the letters are. */
    private UiPainter measure;
    private final GridRay blocks = new GridRay();
    private EditorHost.Item placing;
    /** What was copied, and with which blueprints. It stays when another level opens. */
    private String clipboard;
    private Blueprints clipboardFrom;
    /** What is about to be placed, seen before it is, and which piece it belongs to. */
    private Scene ghost;
    private EditorHost.Item ghostOf;
    private Object dragged;
    /** The value whose slider is held, or null, and where that slider is. */
    private Property sliding;
    private float slideX, slideWidth;
    /** What the level looks like at its hour, or null without a {@link Sky}. The roofs are of a revision, and are only looked at again after a moment. */
    private Heaven heaven;
    private int roofsRevision;
    private float nextRoofs;
    private Vector3f dragStart, dragFrom;
    /** Where each thing was when the drag began. */
    private final Map<Entity, Vector3f> dragAll = new HashMap<>();
    /** Where a rectangle to select began, or null. */
    private float[] marquee;
    private boolean shifted;
    private final Map<String, ModelInstance> animated = new HashMap<>();
    private final Particles particles = new Particles();
    private LevelEffects effects;
    private int effectsRevision = -1;
    private float dragAlong;
    /** The first steps, or null in a game without them. */
    private final Guide guide;
    /** What the pointer is on, and what there is to say of it. */
    private String tipName, tipText;
    /** When the pointer moved or pressed something for the last time. */
    private float rested;
    /** Whether the value that is being written is explained too, and where it is. */
    private boolean explains;
    private float focusY;
    private static final float REST = 0.5f;

    public EditorView(EditorHost host, String scene) {
        this.host = host;
        language = host.language();
        grids = new GridView(host.assets().extensions().grids);
        models = new SceneModels(host);
        build = new BuildMode(this, host);
        signals = new Signals(this, host);
        editor = new SceneEditor(host.serializer(), scene, blueprints());
        camera.target.set(10, 0, 8);
        camera.yaw = 0.3f;
        camera.pitch = 0.85f;
        camera.distance = 28;
        camera.far = 400;
        lights.fogStart = 250;
        lights.fogEnd = 400;
        plainLight();
        frameStart();
        guide = host.steps() == null ? null : new Guide(this, host.steps());
    }

    /** White and full from above, so that everything has the colours of its picture. */
    private void plainLight() {
        lights.sunColor.set(0.6f);
        lights.skyColor.set(0.75f);
        lights.groundColor.set(0.6f);
    }

    /** The level as it is at the hour and with the weather that it begins with. At night there is a little more light than in a match, to work in. */
    private void sky(float seconds) {
        Sky sky = Sky.of(editor.scene());
        if (sky == null) {
            if (heaven == null) return;
            LightRig fresh = new LightRig();
            lights.sunDirection.set(fresh.sunDirection);
            lights.fogColor.set(fresh.fogColor);
            plainLight();
            lights.fogStart = 250;
            lights.fogEnd = 400;
            lights.heaven = heaven = null;
            return;
        }
        if (heaven == null) {
            heaven = new Heaven(sky);
            roofsRevision = -1;
        }
        heaven.set(sky);
        heaven.still = host.still();
        heaven.sheet = host.sky();
        if (sky.falls() != Weather.CLEAR && roofsRevision != editor.revision() && time >= nextRoofs) {
            heaven.roofs = new Roofs(editor.scene());
            roofsRevision = editor.revision();
            nextRoofs = time + 1;
        }
        heaven.update(seconds);
        lights.sunColor.set(0.3f, 0.34f, 0.48f);
        lights.skyColor.set(0.27f, 0.31f, 0.42f);
        lights.groundColor.set(0.2f, 0.22f, 0.3f);
        lights.fogColor.set(0.03f, 0.04f, 0.08f);
        lights.fogStart = 250;
        lights.fogEnd = 400;
        heaven.light(lights);
    }

    public SceneEditor editor() {
        return editor;
    }

    private Blueprints blueprints() {
        Blueprints all = host.blueprints();
        return all == null ? new Blueprints(host.serializer()) : all;
    }

    /** The blueprint that is being changed, or null in a level. */
    public String blueprint() {
        return blueprint;
    }

    /** Null selects nothing. */
    public void select(Entity entity) {
        commit();
        editor.select(entity);
    }

    String tr(String english, Object... values) {
        return language.tr(english, values);
    }

    /** What an error says, with the name at its end. */
    String sentence(String english) {
        return language.sentence(english);
    }

    public void message(String text) {
        message = text;
        messageUntil = time + 6;
        if (!trying) return;
        trying = false;
        explaining = true;
        check();
    }

    /** Shows why the level did not start, if it is the fault of the level and not, for example, of a port in use. */
    private void explain() {
        explaining = false;
        if (wrong.stream().noneMatch(EditorHost.Problem::error)) return;
        problemsScroll = 0;
        // Not a press of its button, which would close it.
        panel = Panel.OBJECT;
        show(Panel.CHECK);
    }

    // ---- What the platform draws ----

    @Override
    public Camera camera() {
        return camera;
    }

    @Override
    public LightRig lights() {
        return stage != null ? stage.lights() : lights;
    }

    @Override
    public float time() {
        return stage != null ? stage.time() : time;
    }

    private BakedMesh mesh(String id) {
        return models.get(id);
    }

    /** Whether everything in the scene has its model already. */
    public boolean ready() {
        for (Entity entity : editor.scene().entities()) mesh(entity);
        if (!models.ready() || host.making()) return false;
        // This is what asks for the blocks.
        still();
        return grids.ready();
    }

    /** The entity with the animation that it plays, or null. */
    private ModelInstance playing(Entity entity) {
        ModelRenderer look = entity.get(ModelRenderer.class);
        if (look == null || look.animation == null || look.animation.isBlank()) return null;
        if (animated.size() > 500) animated.clear();
        if (mesh(look.model) == null) return null;
        return animated.computeIfAbsent(entity.id() + "/" + look.model + "/" + look.animation, key -> ModelInstance.playing(mesh(look.model), look.animation));
    }

    private BakedMesh mesh(Entity entity) {
        ModelRenderer renderer = entity.get(ModelRenderer.class);
        if (renderer != null) return mesh(renderer.model);
        BakedMesh shape = host.shape(entity);
        return shape != null ? shape : mesh(host.preview(entity));
    }

    @Override
    public List<RenderQueue> still() {
        if (stage != null) return stage.still();
        List<RenderQueue> now = fixed();
        if (grids.update(editor.scene(), camera.position(), camera.far) | build.still(camera.position(), camera.far) | now != fixed) {
            fixed = now;
            still = new ArrayList<>(fixed);
            still.addAll(grids.queues());
            still.addAll(build.queues());
        }
        return still;
    }

    @Override
    public boolean visible(int part) {
        if (stage != null) return stage.visible(part);
        int grid = part - fixed.size();
        return grid < 0 || grid >= grids.queues().size() || grids.visible(grid);
    }

    /** Everything but the blocks. A new list means that it changed. */
    private List<RenderQueue> fixed() {
        int shapes = host.shapes();
        String problem = models.update();
        if (problem != null) message(language.sentence(problem));
        if (renewals != models.renewals()) {
            renewals = models.renewals();
            animated.clear();
            // It remembers the pictures of before.
            dynamic = new RenderQueue();
        }
        if (builtRevision == editor.revision() && builtShapes == shapes && builtModels == models.changes()) return fixed;
        // The selected entity goes with what moves, so dragging it does not upload the whole scene again.
        if (dragged != null && !fixed.isEmpty()) return fixed;
        builtRevision = editor.revision();
        builtShapes = shapes;
        builtModels = models.changes();
        // In groups, so that a change only builds and uploads the group it touches.
        Map<Integer, List<Object>> groups = new java.util.TreeMap<>();
        Layers layers = new Layers();
        for (Entity entity : editor.scene().entities()) {
            if (playing(entity) != null) continue;
            BakedMesh mesh = mesh(entity);
            // The chosen ones keep their layer, so that choosing one does not change the others.
            int layer = mesh == null ? 0 : layers.of(mesh, entity.worldMatrix());
            if (editor.chosen(entity)) continue;
            ModelRenderer look = entity.get(ModelRenderer.class);
            if (mesh != null) java.util.Collections.addAll(groups.computeIfAbsent(entity.id() / 32, id -> new ArrayList<>()), mesh, entity.worldMatrix(),
                    look == null ? -1f : look.roughness, look == null ? -1f : look.metallic, layer);
        }
        Map<Integer, Group> next = new java.util.TreeMap<>();
        groups.forEach((id, content) -> {
            Group old = built.get(id);
            if (old != null && old.content.equals(content)) {
                next.put(id, old);
                return;
            }
            RenderQueue queue = new RenderQueue(dynamic);
            for (int i = 0; i < content.size(); i += 5) {
                BakedMesh mesh = (BakedMesh) content.get(i);
                queue.add(mesh, (Matrix4f) content.get(i + 1), (Float) content.get(i + 2), (Float) content.get(i + 3), (Integer) content.get(i + 4));
            }
            next.put(id, new Group(content, queue));
        });
        built = next;
        return next.values().stream().map(Group::queue).toList();
    }

    @Override
    public RenderQueue draw() {
        if (stage != null) return stage.draw();
        dynamic.clear();
        List<Entity> selected = editor.selection();
        for (Entity entity : editor.scene().entities()) {
            ModelRenderer look = entity.get(ModelRenderer.class);
            ModelInstance playing = playing(entity);
            if (playing != null) {
                playing.draw(dynamic, entity.worldMatrix(), GuiColors.WHITE, selected.contains(entity) ? 0.25f : 0, look.roughness, look.metallic);
                continue;
            }
            BakedMesh mesh = editor.chosen(entity) ? mesh(entity) : null;
            if (mesh != null) dynamic.add(mesh, mesh.rest, entity.worldMatrix(), GuiColors.WHITE, selected.contains(entity) ? 0.25f : 0, look == null ? -1 : look.roughness, look == null ? -1 : look.metallic);
        }
        for (Entity entity : editor.scene().entities()) {
            // A scene plays as the players see it.
            Vector3f p = film != null && film.playing() ? null : marker(entity);
            if (p != null) dynamic.spark(p.x, p.y, p.z, 0.14f, entity.get(PointLight.class) != null ? GuiColors.YELLOW : GuiColors.AQUA, 1);
        }
        particles.sheet = host.particles();
        particles.draw(dynamic, camera, time);
        liquids();
        if (placing != null) {
            Vector3f at = placement();
            if (at != null) {
                dynamic.ring(at.x, at.y + 0.03f, at.z, 0.35f, 0.5f, GuiColors.YELLOW, 1);
                if (ghostOf != placing) {
                    ghostOf = placing;
                    ghost = new Scene();
                    placing.fill().accept(ghost.create("ghost"));
                }
                for (Entity entity : ghost.entities()) {
                    BakedMesh model = mesh(entity);
                    if (model != null) dynamic.add(model, model.rest, new Matrix4f().translation(at).mul(entity.worldMatrix()), GuiColors.WHITE, 0.4f);
                }
            }
        }
        return dynamic;
    }

    private final List<Volume> liquids = new ArrayList<>();

    /** All that there is, also what waits for a signal. */
    private void liquids() {
        LiquidSheet sheet = host.liquids();
        if (sheet == null) return;
        liquids.clear();
        liquids.addAll(grids.liquids());
        for (Entity entity : editor.scene().entities()) {
            Liquid liquid = entity.get(Liquid.class);
            if (liquid == null || !(liquid.width > 0 && liquid.height > 0 && liquid.depth > 0)) continue;
            Volume volume = new Volume(liquid.lava ? Volume.Kind.LAVA : Volume.Kind.WATER, liquid.box());
            volume.push.set(liquid.currentX, liquid.currentY, liquid.currentZ);
            if (liquid.followTurn) volume.push.rotateY(Entity.yaw(entity.worldMatrix()));
            liquids.add(volume);
        }
        if (!liquids.isEmpty()) sheet.draw(dynamic, liquids, camera, time, camera.far);
    }

    /** The size of the interface in the options of Minecraft, or 0 for the largest that fits. */
    public void guiScale(int chosen) {
        guiScale = chosen;
    }

    public void update(float seconds, float screenWidth, float screenHeight) {
        time += seconds;
        if (trying && !common) happened(Guide.PLAYED);
        trying = false;
        settle();
        if (explaining) check();
        signals.update();
        width = Math.max(1, screenWidth);
        height = Math.max(1, screenHeight);
        unit = GuiSprites.unit(width, height, guiScale, LEAST_WIDTH, LEAST_HEIGHT) / PIXEL;
        if (listing == null && time >= nextRefresh) {
            nextRefresh = time + 2;
            // It looks through folders, which takes long on a busy disk.
            boolean common = this.common;
            String which = commonName;
            listing = CompletableFuture.supplyAsync(() -> new Lists(common ? host.commonPalette(which) : host.palette(), host.levels(), host.blueprintNames(), common), host.worker());
        }
        if (listing != null && listing.isDone()) {
            CompletableFuture<Lists> done = listing;
            listing = null;
            try {
                Lists lists = done.join();
                levelNames = lists.levels;
                blueprintNames = lists.blueprints;
                // It may have been asked before another scene opened.
                if (lists.common == common) palette = lists.palette;
                else nextRefresh = 0;
                offerBlueprints();
                signals.again();
            } catch (CompletionException e) {
                message(tr("Cannot list the models: {0}", e.getCause().getMessage()));
            }
        }
        build.update();
        if (focus == null && script == null && page == null) {
            float side = axis("key.a", "key.d"), ahead = axis("key.w", "key.s"), speed = camera.distance * seconds;
            float sin = (float) Math.sin(camera.yaw), cos = (float) Math.cos(camera.yaw);
            camera.target.add((side * cos + ahead * sin) * speed, 0, (ahead * cos - side * sin) * speed);
        }
        if (film != null) film.update(seconds);
        for (Entity entity : editor.scene().entities()) {
            ModelInstance playing = playing(entity);
            if (playing != null) playing.animator.update(seconds);
        }
        if (effectsRevision != editor.revision()) {
            try {
                effects = new LevelEffects(editor.scene());
            } catch (IllegalArgumentException e) {
                effects = null;
                message(e.getMessage());
            }
        }
        effectsRevision = editor.revision();
        if (effects != null) effects.preview(seconds, camera.target, particles);
        particles.update(seconds);
        sky(seconds);
        lights.points.clear();
        float dark = heaven == null ? 1 : heaven.night();
        for (PointLight light : editor.scene().all(PointLight.class)) {
            float lit = light.atNight ? dark : 1;
            if (lit <= 0) continue;
            Vector3f p = SceneEditor.position(light.entity());
            lights.points.add(new LightRig.Point(p.x, p.y + light.offsetY, p.z, light.radius, light.red * lit, light.green * lit, light.blue * lit));
        }
        if (guide != null) guide.update(seconds);
        if (stage != null) stage.show(editor.selected(), editor.revision(), camera, seconds);
    }

    // ---- For the first steps ----

    /** Something that the scene does not show, such as {@link Guide#SHARED}. */
    public void happened(String what) {
        if (guide != null) guide.saw(what);
    }

    /** Leaves what is open for something else, once it is saved or its author does not mind. */
    void leaveFor(Runnable action) {
        if (mayLose("First steps", tr("There are unsaved changes. Press again to lose them"))) onceWritten(action);
    }

    boolean inLevel() {
        return blueprint == null && !common;
    }

    boolean building() {
        return build.on;
    }

    boolean placing() {
        return placing != null;
    }

    /** The English name of what the panel on the right shows. */
    String panelName() {
        return panel().label;
    }

    String type(Component component) {
        return host.serializer().type(component);
    }

    /** Whether the hand is in the middle of something. */
    boolean busy() {
        return dragged != null || orbit != NONE || focus != null || !held.isEmpty();
    }

    boolean blinks() {
        return time % 1 < 0.7f;
    }

    /** Whether a button or a line with this English name is on screen. */
    public boolean shows(String label) {
        return hots.stream().anyMatch(hot -> hot.label.equals(label));
    }

    void frame(UiPainter painter, String label) {
        for (Hot hot : hots) if (hot.label.equals(label)) {
            frame(painter, hot.x, hot.y, hot.width, hot.height);
            return;
        }
    }

    /** Where a place of the level is on the screen, or null if it is behind the camera. */
    Vector3f seen(Vector3f place) {
        return camera.project(place, width, height);
    }

    void frame(UiPainter painter, Vector3f place) {
        Vector3f at = seen(place);
        float half = 36 * unit;
        if (at != null && at.x > side() + half && at.x < width - side() - half && at.y > bar() + half && at.y < height - half) frame(painter, at.x - half, at.y - half, half * 2, half * 2);
    }

    private void frame(UiPainter painter, float x, float y, float w, float h) {
        frame(painter, x, y, w, h, 2 * edge(), GuiColors.YELLOW);
    }

    private void frame(UiPainter painter, float x, float y, float w, float h, float thick, int color) {
        painter.rect(x, y, w, thick, 0, color);
        painter.rect(x, y + h - thick, w, thick, 0, color);
        painter.rect(x, y + thick, thick, h - 2 * thick, 0, color);
        painter.rect(x + w - thick, y + thick, thick, h - 2 * thick, 0, color);
    }

    // ---- What things are ----

    /** Remembers what to say if the pointer stays in this place. {@code name} is already in the language of the player and {@code text} is not. */
    private void tip(String name, String text, float x, float y, float w, float h) {
        if (text == null || !pointed(x, y, w, h)) return;
        tipName = name;
        tipText = text;
    }

    /** The name that {@link Help} has for a value of the panel, or null. */
    /** One of the {@link Parts}, whichever it is, is explained as {@code type.list.value}. */
    private static final java.util.regex.Pattern PART = java.util.regex.Pattern.compile("/(\\w+)/\\d+$");

    private String topic(Property property) {
        int first = property.key.indexOf('/'), last = property.key.lastIndexOf('/');
        return first < 0 ? null : first == last ? "object" + "." + property.key.substring(first + 1) : PART.matcher(property.key.substring(first + 1, last)).replaceFirst(".$1") + "." + property.key.substring(last + 1);
    }

    private void explain(UiPainter painter) {
        if (focus != null) {
            String topic = topic(focus), text = explains && topic != null ? host.help(topic) : null;
            // Next to the panel, where it does not cover the choices.
            if (text != null && offeredY >= 0) said(painter, tr(focus.label), text, width - side(), focusY);
        } else if (tipText != null && time - rested >= REST && dragged == null && orbit == NONE && marquee == null) {
            // Beside the panels and under the bar, where it does not cover what it speaks of.
            boolean left = mouseX < side(), right = mouseX > width - side();
            float y = mouseY < bar() ? bar() + 20 * edge() : mouseY;
            said(painter, tipName, tipText, mouseY < bar() ? mouseX : left ? side() : right ? width - side() : mouseX, y);
        }
    }

    private void said(UiPainter painter, String name, String text, float x, float y) {
        Skin.tooltip(painter, List.of(new Skin.Line(name, GuiColors.WHITE), new Skin.Line(tr(text), GuiColors.GRAY)), x, y, width, height, edge());
    }

    // ---- For the building mode ----

    /** Whether the pointer is over the scene and nothing else. */
    boolean free() {
        return overScene() && orbit == NONE && hots.stream().noneMatch(hot -> hot.contains(mouseX, mouseY));
    }

    Vector3f[] ray() {
        return camera.ray(mouseX, mouseY, width, height);
    }

    String search() {
        return search;
    }

    boolean pointed(float x, float y, float w, float h) {
        return mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + h;
    }

    void hot(String label, float x, float y, float w, float h, Runnable action) {
        hots.add(new Hot(label, x, y, w, h, action));
    }

    /** The first line on screen of a list in the place of the palette. */
    int scrolled(int all, int rows, float row) {
        paletteScroll = Math.clamp(paletteScroll, 0, Math.max(0, (all - rows) * row));
        return Math.round(paletteScroll / row);
    }

    void heading(UiPainter painter, String text, float x, float y, float w) {
        painter.text(text, x, y, w, ROW * unit, TEXT * unit, GuiColors.YELLOW, false, 0, 1);
    }

    /** A whole number with its buttons. Returns where the next line goes. */
    float number(UiPainter painter, String key, String label, java.util.function.IntSupplier get, java.util.function.IntConsumer set, int least, int most, float x, float y, float w) {
        Property property = new Property("build " + key, label, () -> "" + get.getAsInt(), text -> {
            if (!text.matches("-?\\d{1,6}")) return false;
            set.accept(Math.clamp(Integer.parseInt(text), least, most));
            return true;
        }, 1);
        return rows(painter, List.of(property), x, y, w, ROW * unit, 6 * unit, y, height);
    }

    void tooltip(UiPainter painter, String name, String detail) {
        Skin.tooltip(painter, List.of(new Skin.Line(name, GuiColors.WHITE), new Skin.Line(detail, GuiColors.DARK_GRAY)), mouseX, mouseY, width, height, edge());
    }

    void wire(Box box, int color) {
        wire(corners(box), color);
    }

    /** Files dropped on the window. Returns false when there is no building of Minecraft among them. */
    public boolean drop(List<java.nio.file.Path> files) {
        if (page != null && page.drop(files)) return true;
        if (page != null && page.apart()) return false;
        for (java.nio.file.Path file : files) {
            if (file.getFileName() == null || !StructureFile.is(file.getFileName().toString())) continue;
            commit();
            closeCutscene();
            closePage();
            build.open(file);
            return true;
        }
        return false;
    }

    private float axis(String negative, String positive) {
        return (held.contains(positive) ? 1 : 0) - (held.contains(negative) ? 1 : 0);
    }

    // ---- Input ----

    /** The parts of the screen without panels. */
    private boolean overScene() {
        return mouseY > bar() && mouseX > side() && mouseX < width - side() && (film == null || mouseY < film.top()) && page == null;
    }

    private float side() {
        return 432 * unit;
    }

    private float bar() {
        return 66 * unit;
    }

    private Vector3f placement() {
        if (!overScene()) return null;
        Vector3f at = camera.pointOnPlane(mouseX, mouseY, width, height, 0);
        return at == null || at.distance(camera.target) > 200 ? null : snapped(at, true, false, true);
    }

    private Vector3f snapped(Vector3f at, boolean x, boolean y, boolean z) {
        float step = SNAPS[snap];
        if (step == 0) return at;
        if (x) at.x = Math.round(at.x / step) * step;
        if (y) at.y = Math.round(at.y / step) * step;
        if (z) at.z = Math.round(at.z / step) * step;
        return at;
    }

    public void pointer(float x, float y) {
        float dx = x - mouseX, dy = y - mouseY;
        mouseX = x;
        mouseY = y;
        if (dx == 0 && dy == 0) return;
        rested = time;
        if (script != null) script.drag(measure, x, y);
        if (film != null) film.drag();
        if (panning && page != null) page.pan(dx, dy);
        else if (page != null) page.drag();
        if (orbit == 1) {
            camera.yaw -= dx / height * 4;
            camera.pitch = Math.clamp(camera.pitch + dy / height * 4, 0.05f, 1.55f);
        } else if (orbit == 2) {
            float scale = camera.distance / height, sin = (float) Math.sin(camera.yaw), cos = (float) Math.cos(camera.yaw);
            camera.target.add((-dx * cos - dy * sin) * scale, 0, (-dy * cos + dx * sin) * scale);
        }
        if (sliding != null) slide();
        else if (dragged != null) drag();
        build.drag();
    }

    /** The value goes where the pointer is on its slider, in steps that are easy to read. */
    private void slide() {
        Slide of = sliding.slide;
        float share = Math.clamp((mouseX - slideX) / slideWidth, 0, 1), step = of.to() - of.from() > 2 ? 0.25f : 0.05f;
        sliding.set.test(number(of.from() + Math.round(share * (of.to() - of.from()) / step) * step));
        editor.touch();
    }

    private void drag() {
        Entity entity = editor.selected();
        if (entity == null) return;
        Vector3f to = new Vector3f(dragStart);
        if (handle == PLANE) {
            Vector3f at = camera.pointOnPlane(mouseX, mouseY, width, height, dragStart.y);
            if (at == null || at.distance(camera.target) > 300) return;
            snapped(to.add(at.x - dragFrom.x, 0, at.z - dragFrom.z), true, false, true);
        } else {
            Vector3f[] ray = camera.ray(mouseX, mouseY, width, height);
            float now = SceneEditor.along(dragStart, AXES[handle], ray[0], ray[1]);
            if (Float.isNaN(now) || Math.abs(now) > 300) return;
            snapped(to.fma(now - dragAlong, AXES[handle]), handle == 0, handle == 1, handle == 2);
        }
        Vector3f way = to.sub(dragStart);
        dragAll.forEach((each, from) -> SceneEditor.moveTo(each, way.add(from, new Vector3f())));
        editor.touch();
    }

    /** The middle of a button or a line of the panels, by its text. For automatic tests. */
    public Vector3f find(String label) {
        for (Hot hot : hots) if (hot.label.equals(label)) return new Vector3f(hot.x + hot.width / 2, hot.y + hot.height / 2, 0);
        throw new IllegalArgumentException("Not on screen: " + label);
    }

    /** {@code button}: 0 left, 1 right, 2 middle. */
    public void press(int button, boolean shift) {
        rested = time;
        if (script != null && (button != 0 || script.press(measure, mouseX, mouseY, shift, time))) return;
        if (film != null && film.playing()) {
            film.stop();
            return;
        }
        if (button != 0 && page != null) {
            panning = true;
            return;
        }
        if (button != 0) {
            if (overScene() && !build.busy()) orbit = button;
            if (film != null && orbit != NONE) film.free(false);
            pressedX = mouseX;
            pressedY = mouseY;
            return;
        }
        for (Hot hot : offered) {
            if (focus == null || !hot.contains(mouseX, mouseY)) continue;
            shifted = shift;
            host.clicked();
            hot.action.run();
            return;
        }
        commit();
        shifted = shift;
        String wasLeaving = leaving;
        // The last ones are drawn on top.
        for (int i = hots.size() - 1; i >= 0; i--) {
            if (!hots.get(i).contains(mouseX, mouseY)) continue;
            if (!hots.get(i).quiet) host.clicked();
            hots.get(i).action.run();
            if (leaving.equals(wasLeaving)) leaving = "";
            return;
        }
        leaving = "";
        if (page != null && mouseX > side() && mouseX < width - side() && mouseY > bar() && page.press(shift)) return;
        panning = page != null && mouseX > side() && mouseX < width - side();
        if (!overScene() || script != null || stage != null) return;
        if (film != null) {
            film.press();
            return;
        }
        if (build.on) {
            build.press(shift);
            return;
        }
        if (placing != null) {
            place(shift);
            return;
        }
        if (shift) {
            marquee = new float[] {mouseX, mouseY};
            return;
        }
        Entity selected = editor.selected();
        handle = selected == null ? NONE : handleAt(selected);
        if (handle == NONE) {
            editor.select(editor.whole(pick()));
            return;
        }
        dragStart = SceneEditor.position(selected);
        if (handle == PLANE) {
            dragFrom = camera.pointOnPlane(mouseX, mouseY, width, height, dragStart.y);
            if (dragFrom == null) return;
        } else {
            Vector3f[] ray = camera.ray(mouseX, mouseY, width, height);
            dragAlong = SceneEditor.along(dragStart, AXES[handle], ray[0], ray[1]);
            if (Float.isNaN(dragAlong)) return;
        }
        dragAll.clear();
        for (Entity entity : editor.roots()) dragAll.put(entity, SceneEditor.position(entity));
        dragged = editor.begin();
    }

    public void release(int button) {
        panning = false;
        if (button != 0) {
            if (orbit != button) return;
            orbit = NONE;
            if (build.on && Math.hypot(mouseX - pressedX, mouseY - pressedY) < 6 * unit + 2) build.click(button);
            return;
        }
        build.release();
        if (page != null) page.release();
        if (script != null) script.release();
        if (film != null) film.end();
        if (marquee != null) choose();
        if (dragged != null) editor.end(dragged);
        dragged = null;
        sliding = null;
        handle = NONE;
    }

    /** Ends a click or a rectangle made with Shift. */
    private void choose() {
        float x0 = Math.min(marquee[0], mouseX), x1 = Math.max(marquee[0], mouseX), y0 = Math.min(marquee[1], mouseY), y1 = Math.max(marquee[1], mouseY);
        marquee = null;
        if (Math.max(x1 - x0, y1 - y0) < 6 * unit + 2) {
            Entity entity = editor.whole(pick());
            if (entity != null) editor.toggle(entity);
            return;
        }
        Set<Entity> all = new java.util.LinkedHashSet<>(editor.selection());
        for (Entity entity : editor.scene().entities()) {
            BakedMesh mesh = mesh(entity);
            // Solid boxes alone are not seen, so they are left out. The tiles of the floor are under everything: they are only taken one by one.
            if (mesh != null) {
                Matrix4f world = entity.worldMatrix();
                float top = Float.NEGATIVE_INFINITY;
                for (Vector3f corner : corners(new Box(mesh.min.x, mesh.min.y, mesh.min.z, mesh.max.x, mesh.max.y, mesh.max.z))) top = Math.max(top, world.transformPosition(corner).y);
                if (top < 0.1f) continue;
            }
            Vector3f at = mesh == null ? marker(entity) : entity.worldMatrix().transformPosition(new Vector3f(mesh.min).add(mesh.max).mul(0.5f));
            Vector3f on = at == null ? null : camera.project(at, width, height);
            if (on != null && visible(on) && on.x >= x0 && on.x <= x1 && on.y >= y0 && on.y <= y1) all.add(entity.get(Part.class) != null && entity.get(Part.class).owner() != null ? entity.get(Part.class).owner() : entity);
        }
        editor.selectAll(all);
    }

    private void place(boolean again) {
        Vector3f at = placement();
        if (at == null) return;
        place(placing, at);
        if (!again) placing = null;
    }

    private void place(EditorHost.Item item, Vector3f at) {
        editor.change(() -> {
            Entity entity = editor.scene().create(item.name());
            entity.transform.position.set(at);
            try {
                item.fill().accept(entity);
                editor.select(entity);
            } catch (IllegalArgumentException e) {
                entity.remove();
                message(language.sentence(String.valueOf(e.getMessage())));
            }
        });
    }

    /** Where the spark of a light, of a piece of logic without a model or of a model that is still being read goes, or null. */
    private Vector3f marker(Entity entity) {
        PointLight light = entity.get(PointLight.class);
        if (light != null) return SceneEditor.position(entity).add(0, light.offsetY, 0);
        boolean logic = entity.components().stream().anyMatch(c -> c instanceof SignalUser || c instanceof Zone);
        ModelRenderer look = entity.get(ModelRenderer.class);
        return (logic || look != null && models.making(look.model)) && mesh(entity) == null ? SceneEditor.position(entity).add(0, 0.5f, 0) : null;
    }

    /** What the pointer touches first, or null. */
    private Entity pick() {
        Vector3f[] ray = camera.ray(mouseX, mouseY, width, height);
        Entity best = null;
        float nearest = Float.POSITIVE_INFINITY;
        for (BlockGrid grid : editor.scene().all(BlockGrid.class)) {
            Vector3f from = new Vector3f(ray[0]).sub(grid.entity().worldMatrix().getTranslation(new Vector3f()));
            GridRay.Hit hit = blocks.cast(grid.freeze(), from, ray[1], camera.far, true);
            if (hit == null || hit.distance() >= nearest) continue;
            nearest = hit.distance();
            best = grid.entity();
        }
        for (Entity entity : editor.scene().entities()) {
            Vector3f spark = marker(entity), at = spark == null ? null : camera.project(spark, width, height);
            if (at != null && Math.hypot(at.x - mouseX, at.y - mouseY) < 10 * unit + 4) return entity;
            BakedMesh mesh = mesh(entity);
            float t = mesh != null ? SceneEditor.hit(mesh, entity.worldMatrix(), ray[0], ray[1]) : Float.POSITIVE_INFINITY;
            if (t >= nearest) continue;
            nearest = t;
            best = entity;
        }
        return best;
    }

    private float handleLength() {
        return camera.distance * 0.1f;
    }

    private int handleAt(Entity entity) {
        Vector3f base = SceneEditor.position(entity), from = camera.project(base, width, height);
        if (from == null) return NONE;
        if (Math.hypot(mouseX - from.x, mouseY - from.y) < 12 * unit + 3) return PLANE;
        int best = NONE;
        double nearest = 9 * unit + 3;
        for (int i = 0; i < 3; i++) {
            Vector3f to = camera.project(new Vector3f(base).fma(handleLength(), AXES[i]), width, height);
            if (to == null) continue;
            double vx = to.x - from.x, vy = to.y - from.y, length = vx * vx + vy * vy;
            if (length < 25) continue;
            double t = Math.clamp(((mouseX - from.x) * vx + (mouseY - from.y) * vy) / length, 0, 1);
            double distance = Math.hypot(from.x + vx * t - mouseX, from.y + vy * t - mouseY);
            if (distance < nearest) {
                nearest = distance;
                best = i;
            }
        }
        return best;
    }

    public void scroll(float amount) {
        if (script != null) {
            script.scroll(amount);
        } else if (focus != null && offered.stream().anyMatch(hot -> hot.contains(mouseX, mouseY))) {
            offeredScroll -= amount * 108 * unit;
        } else if (page != null) {
            if (mouseX >= width - side()) page.scroll(amount);
            else if (mouseX < side()) paletteScroll -= amount * 108 * unit;
            else if (!page.wheel(amount)) page.pan(0, amount * 108 * unit);
        } else if (overScene()) {
            if (film != null) film.free(false);
            camera.distance = Math.clamp(camera.distance * (float) Math.pow(0.88, amount), 3, 150);
        } else if (film != null && mouseX >= width - side()) {
            film.scroll(amount);
        } else if (mouseX >= width - side() && panel() == Panel.CHECK) {
            problemsScroll -= amount * 108 * unit;
        } else if (mouseX >= width - side() && (panel() == Panel.SIGNALS || panel() == Panel.OBJECT && editor.selected() == null)) {
            signals.scroll(amount * 108 * unit);
        } else if (mouseX >= width - side()) {
            propertiesScroll -= amount * 63 * unit;
        } else if (mouseY < split() && !build.on && film == null) {
            objectsScroll -= amount * 108 * unit;
        } else {
            paletteScroll -= amount * 108 * unit;
        }
    }

    /** Returns false when Escape has nothing left to cancel. */
    public boolean key(String key, boolean control, boolean shift) {
        // Undoing or deleting now would leave the mouse moving things that are no longer there.
        if (dragged != null || page != null && page.dragging() || build.busy() || film != null && film.dragging()) return true;
        if (script != null) {
            if (key.equals("key.escape")) closeScript();
            else if (control && key.equals("key.s")) save();
            else script.key(key, control, shift);
            return true;
        }
        if (focus != null) {
            switch (key) {
                case "key.enter" -> {
                    List<String> matches = offeredAt < 0 ? List.of() : matches();
                    shifted = false;
                    if (offeredAt >= 0 && offeredAt < matches.size()) take(matches.get(offeredAt));
                    else commit();
                }
                case "key.up", "key.down" -> {
                    int all = matches().size();
                    if (all > 0) offeredAt = key.equals("key.down") ? (offeredAt + 1) % all : (Math.max(offeredAt, 0) + all - 1) % all;
                }
                case "key.escape" -> focus = null;
                case "key.backspace" -> {
                    if (!typing.isEmpty()) typing = typing.substring(0, typing.offsetByCodePoints(typing.length(), -1));
                    searching();
                }
                case "key.tab" -> next(shift ? -1 : 1);
                case "key.f1" -> explains = !explains;
                default -> { }
            }
            return true;
        }
        if (page != null && (page.key(key, control, shift) || !control)) return true;
        if (film != null) {
            if (film.key(key, control)) return true;
            if (!control) {
                held.add(key);
                return true;
            }
        }
        if (build.on && build.key(key, control)) return true;
        if (control) {
            switch (key) {
                case "key.z" -> travel(!shift);
                case "key.y" -> travel(false);
                case "key.d" -> editor.duplicate(duplicateOffset());
                case "key.s" -> save();
                case "key.g" -> group();
                case "key.c" -> copy();
                case "key.v" -> paste();
                default -> { }
            }
            return true;
        }
        held.add(key);
        switch (key) {
            case "key.escape" -> {
                if (placing != null) placing = null;
                else if (editor.selected() != null) editor.select(null);
                else return false;
            }
            case "key.delete" -> delete();
            case "key.r" -> turn(shift ? -15 : 15);
            case "key.g" -> snap = (snap + 1) % SNAPS.length;
            case "key.f" -> {
                if (stage != null) stage.frame(camera);
                else focusSelected();
            }
            case "key.b" -> build();
            default -> { }
        }
        return true;
    }

    private void build() {
        if (common) return;
        // What was looked for among the pieces is not a block.
        search = "";
        placing = null;
        panel = Panel.OBJECT;
        paletteScroll = 0;
        build.toggle();
    }

    private void delete() {
        if (!editor.delete()) message(tr("A part of a blueprint is taken out in the blueprint, or after Cut loose"));
    }

    private void group() {
        if (common) return;
        if (!editor.group()) message(tr("A part of a blueprint cannot hang from something else"));
    }

    private void copy() {
        String copied = editor.pack();
        if (copied == null) return;
        clipboard = copied;
        clipboardCommon = common;
        clipboardFrom = editor.blueprints();
        message(tr("Copied. Ctrl+V places it, in this level or in another"));
    }

    private void paste() {
        if (clipboard == null) {
            message(tr("Nothing copied yet"));
            return;
        }
        if (clipboardCommon != common) {
            message(tr("What was copied does not belong here"));
            return;
        }
        // The files of the blueprints may have changed since.
        Scene read = host.serializer().read(clipboard), piece = clipboardFrom == editor.blueprints() ? read : editor.blueprints().moved(read, clipboardFrom, new ArrayList<>());
        placing = new EditorHost.Item("", SceneEditor.root(piece).name, entity -> SceneEditor.unpack(host.serializer(), piece, entity, editor.blueprints()::shared));
    }

    private void keep() {
        if (common) return;
        try {
            String name = host.keep(editor.selection().size() == 1 ? editor.selected().name : "piece", editor.packLoose());
            writing(false, tr("Saved in My pieces as {0}", name));
        } catch (RuntimeException e) {
            message(tr("Could not save: {0}", language.sentence(String.valueOf(e.getMessage()))));
        }
    }

    public void keyUp(String key) {
        held.remove(key);
    }

    public void typed(String text) {
        if (script != null) {
            script.typed(text);
            return;
        }
        // What is said in a scene may be longer than a name.
        if (focus == null || typing.length() > (film == null && page == null ? 100 : Cutscene.MAX_TEXT)) return;
        typing += text;
        searching();
    }

    private void searching() {
        offeredScroll = 0;
        offeredAt = -1;
        if (focus != null && focus.key.equals("search")) {
            search = typing;
            objectsScroll = paletteScroll = 0;
        }
    }

    private float duplicateOffset() {
        return Math.max(1, SNAPS[snap]);
    }

    private void travel(boolean back) {
        if (!(back ? editor.undo() : editor.redo())) message(tr(back ? "Nothing to undo" : "Nothing to redo"));
        names("");
    }

    private void turn(float degrees) {
        editor.turn((float) Math.toRadians(degrees));
    }

    private void focusSelected() {
        Entity entity = editor.selected();
        if (entity == null) return;
        camera.target.set(SceneEditor.position(entity));
        camera.distance = Math.min(camera.distance, 16);
    }

    // ---- Scripts ----

    /** Opens the script of the entity that is selected, at the line of its mistake if it has one. */
    private void openScript(Entity entity) {
        Script edited = entity.get(Script.class);
        if (edited == null) return;
        held.clear();
        script = new ScriptView(this, entity.id(), edited.text == null ? "" : edited.text);
        if (script.mistake() != null) script.show(script.mistake().line);
    }

    /** Puts what was written in the scene, as one step. */
    private void keepScript() {
        Entity entity = script == null ? null : editor.scene().entity(script.entity);
        Script edited = entity == null ? null : entity.get(Script.class);
        String text = script == null ? null : script.area.text();
        if (edited != null && !text.equals(edited.text)) editor.change(() -> edited.text = text);
    }

    private void closeScript() {
        keepScript();
        script = null;
    }

    // ---- Scenes ----

    private void openCutscene(Entity entity) {
        held.clear();
        if (build.on) build.toggle();
        placing = null;
        paletteScroll = 0;
        film = new CutsceneView(this, entity.id());
    }

    void closeCutscene() {
        if (film == null) return;
        CutsceneView closed = film;
        // First, because it leaves the camera where it was.
        film = null;
        focus = null;
        closed.close();
        held.clear();
        paletteScroll = 0;
    }

    // ---- Conversations and tasks ----

    private void openTalk(Entity entity) {
        held.clear();
        if (build.on) build.toggle();
        placing = null;
        paletteScroll = 0;
        page = new TalkView(this, entity.id());
    }

    void closePage() {
        if (page == null) return;
        page = null;
        focus = null;
        panning = false;
        held.clear();
        paletteScroll = 0;
    }

    /** Whether there are tasks to change from here. */
    boolean tasks() {
        return !common && !(page != null && page.apart()) && host.hasTasks();
    }

    /** Opens the rules of the game as {@link #openTasks} does. */
    void openRules() {
        onceWritten(() -> {
            try {
                openPage(new SceneEditor(host.serializer(), host.readRules(), blueprints()), new RulesView(this));
            } catch (RuntimeException e) {
                message(tr("Cannot open the rules: {0}", language.sentence(String.valueOf(e.getMessage()))));
            }
        });
    }

    private void openPage(SceneEditor next, Page shown) {
        closeCutscene();
        closeScript();
        closePage();
        if (build.on) build.toggle();
        outside.push(new Outer(editor, blueprint, common, new Vector3f(camera.target), camera.distance));
        swap(next);
        blueprint = null;
        page = shown;
    }

    /** Opens the tasks of the game in the place of the level, which waits with everything that it can undo. */
    void openTasks() {
        onceWritten(() -> {
            try {
                SceneEditor next = new SceneEditor(host.serializer(), host.readTasks(), blueprints());
                Scene level = editor.scene();
                openPage(next, new TaskView(this, level, host.outlines(level).stream().filter(outline -> outline.entity() != null).map(outline -> outline.entity().name.strip()).toList()));
            } catch (RuntimeException e) {
                message(tr("Cannot open the tasks: {0}", language.sentence(String.valueOf(e.getMessage()))));
            }
        });
    }

    /** Whether the game has screens to design from here. */
    private boolean designs() {
        return !common && !(page != null && page.apart()) && host.screens() != null;
    }

    /** Whether the editor was opened only for its screens. */
    private boolean onlyScreens;

    /** Opens the screens of the game in the place of the level. {@code only}: going back leaves the editor. */
    public void openScreens(boolean only) {
        onceWritten(() -> {
            if (!designs()) return;
            closeCutscene();
            closeScript();
            closePage();
            if (build.on) build.toggle();
            onlyScreens = only;
            ScreenView screens = new ScreenView(this, host.screens());
            outside.push(new Outer(editor, blueprint, common, new Vector3f(camera.target), camera.distance));
            swap(screens.begin());
            blueprint = null;
            page = screens;
        });
    }

    /** What the page wrote goes to the disk. */
    boolean written(String said) {
        return writing(true, said);
    }

    /** Whether the level that waits has changes that a match would not have. */
    boolean levelUnsaved() {
        return outside.stream().anyMatch(outer -> outer.editor.unsaved());
    }

    /** Plays the saved level, once what is being written is there. The page waits for the player to come back. */
    void tryLevel() {
        held.clear();
        onceWritten(() -> {
            trying = true;
            host.play(false);
        });
    }

    /** Back to the level. */
    void leavePage() {
        leave();
    }

    /** Says that another program changed it, the first time. */
    private boolean changedOutside(String document) {
        if (!host.changedOutside(document)) return false;
        message(tr("Another program has changed {0} since you opened it. Press Save again to write yours in its place: the other one stays as a copy", tr(document)));
        return true;
    }

    /** Writes the tasks or the rules, whichever is open. */
    boolean saveOfGame() {
        try {
            if (changedOutside(page.document())) return false;
            editor.save(page instanceof RulesView ? host::saveRules : host::saveTasks);
            // The check of the level knows of them too.
            return writing(true, tr("Saved"));
        } catch (RuntimeException e) {
            message(tr("Could not save: {0}", language.sentence(String.valueOf(e.getMessage()))));
            return false;
        }
    }

    float width() {
        return width;
    }

    float height() {
        return height;
    }

    float unit() {
        return unit;
    }

    float mouseX() {
        return mouseX;
    }

    float mouseY() {
        return mouseY;
    }

    /** Whether Shift was held in the last press. */
    boolean shifted() {
        return shifted;
    }

    /** The size of the interface that the player chose, or 0. */
    int scale() {
        return guiScale;
    }

    Language language() {
        return language;
    }

    boolean told() {
        return time < messageUntil && !message.isEmpty();
    }

    String message() {
        return message;
    }

    /** A text or a name of a scene as the players read it. */
    String said(String text) {
        return host.said(text);
    }

    List<String> choices(Component component, String field) {
        return host.choices(component.entity(), component, field);
    }

    /** Something to press without the sound of a button. */
    void quiet(String label, float x, float y, float w, float h, Runnable action) {
        hots.add(new Hot(label, x, y, w, h, true, action));
    }

    /** A mark over the scene, where {@code world} is. */
    void point(Vector3f world, int color) {
        Vector3f on = camera.project(world, width, height);
        float half = Math.max(3, 6 * unit);
        if (on != null) segment(new Vector3f(on.x - half, on.y, 0), new Vector3f(on.x + half, on.y, 0), 2 * half, color);
    }

    void copied(String text) {
        if (!host.clipboard(text)) copied = text;
    }

    String copied() {
        String text = host.clipboard();
        return text == null ? copied : text;
    }

    private void script(UiPainter painter, float bar) {
        Entity entity = editor.scene().entity(script.entity);
        if (entity == null) {
            script = null;
            return;
        }
        float pad = 9 * unit, row = ROW * unit, y = bar + pad, line = 30 * unit;
        painter.rect(0, bar, width, height - bar, 0, GuiColors.SHADE);
        Skin.draw(painter, "gui:inworld_menu_list_background", 0, bar, width, height - bar);
        Skin.draw(painter, "gui:inworld_header_separator", 0, bar, width, 2 * edge());
        float wide = 240 * unit;
        painter.text(tr("Script of {0}", entity.name), pad, y, width - wide - 3 * pad, row, TEXT * unit, GuiColors.YELLOW, false, 0, 1);
        button(painter, "Done", width - pad - wide, y, wide, row, false, this::closeScript);
        y += row + pad;
        boolean told = time < messageUntil && !message.isEmpty();
        List<String> lines = told ? Skin.wrap(painter, message, TEXT * unit, width - 2 * pad) : script.state(painter, width - 2 * pad);
        float top = height - 2 * line - pad;
        script.draw(painter, pad, y, width - 2 * pad, top - y - pad, unit, time, mouseX, mouseY);
        for (int i = 0; i < Math.min(2, lines.size()); i++) painter.text(lines.get(i), pad, top + i * line, width - 2 * pad, line, TEXT * unit, told ? GuiColors.YELLOW : script.mistake() != null ? GuiColors.RED : GuiColors.GRAY, false, 0, 0);
    }

    private boolean save() {
        keepScript();
        names("");
        if (page != null && page.apart()) return page.save();
        if (blueprint != null) return saveBlueprint();
        try {
            if (common && changedOutside(commonName)) return false;
            editor.save(common ? text -> host.saveCommon(commonName, text) : host::save);
            return writing(true, tr("Saved"));
        } catch (RuntimeException e) {
            message(tr("Could not save: {0}", e.getMessage()));
            return false;
        }
    }

    /** The host is writing. {@code level} says that it is the one being edited, and {@code said} is for when it is there. Returns false when it failed already. */
    private boolean writing(boolean level, String said) {
        writing = writing == null ? host.written() : CompletableFuture.allOf(writing, host.written());
        writingLevel |= level;
        written = said;
        return settle();
    }

    private boolean settle() {
        if (writing == null || !writing.isDone()) return true;
        CompletableFuture<?> done = writing;
        Runnable next = afterwards;
        boolean level = writingLevel;
        writing = null;
        afterwards = null;
        writingLevel = false;
        try {
            done.join();
        } catch (CompletionException e) {
            if (level || namedBefore != null) editor.notSaved();
            // They go with the next save, all of them again.
            if (namedBefore != null) named = namedBefore;
            namedBefore = null;
            message(tr("Could not save: {0}", language.sentence(String.valueOf(e.getCause().getMessage()))));
            return false;
        }
        namedBefore = null;
        nextRefresh = 0;
        if (!written.isEmpty()) message(written);
        if (next != null) next.run();
        return true;
    }

    /** Gives the files of the game the names that signals have here, after one changed in all of them or an undo took that back. */
    void names(String said) {
        List<Map<String, String>> now = editor.everywhere();
        if (now.equals(named)) return;
        List<Map<String, String>> steps = SceneEditor.between(named, now);
        Blueprints blueprints = editor.blueprints();
        host.rewrite(document -> {
            String text = document.text();
            for (Map<String, String> names : steps) text = blueprints.renamed(text, names, document.kind() == EditorHost.Document.Kind.BLUEPRINT);
            return text;
        });
        if (namedBefore == null) namedBefore = named;
        named = now;
        // The problems are of the names before.
        problemsRevision = -1;
        writing(false, said);
    }

    /** Whether something is not on the disk yet. */
    public boolean writing() {
        return writing != null;
    }

    /** Runs it once all is on the disk, and not at all when that fails: what was not saved is only here. */
    private void onceWritten(Runnable action) {
        if (writing == null) action.run();
        else afterwards = action;
    }

    private void play(boolean open) {
        held.clear();
        if (!save()) return;
        onceWritten(() -> {
            trying = true;
            host.play(open);
        });
    }

    /** The one that is selected, or the first. */
    private void tryIt() {
        List<Entity> some = List.copyOf(editor.selection().isEmpty() ? editor.scene().entities() : editor.selection());
        held.clear();
        if (some.isEmpty()) message(tr("Choose one, or add another from the list on the left"));
        else if (save()) onceWritten(() -> {
            trying = true;
            host.tryCommon(commonName, some.getFirst());
        });
    }

    public void exit() {
        if (mayLose("Exit", tr("There are unsaved changes. Press Exit again to lose them"))) onceWritten(host::exit);
    }

    private boolean mayLose(String what, String warning) {
        if (!editor.unsaved() && outside.stream().noneMatch(outer -> outer.editor.unsaved()) || leaving.equals(what)) return true;
        leaving = what;
        message(warning);
        return false;
    }

    // ---- Levels ----

    private void open(String level) {
        if (level.equals(host.level())) return;
        if (mayLose("level " + level, tr("There are unsaved changes. Press the level again to lose them"))) onceWritten(() -> load(level));
    }

    private void load(String level) {
        try {
            script = null;
            page = null;
            // Only changes to it once it is known to be good.
            SceneEditor next = new SceneEditor(host.serializer(), host.read(level), blueprints());
            host.choose(level);
            swap(next);
            frameStart();
            message(tr("Now editing {0}", level));
        } catch (RuntimeException e) {
            message(tr("Cannot open the level: {0}", language.sentence(String.valueOf(e.getMessage()))));
        }
    }

    /** Looks at where the players begin, from as high as it takes to see it over the walls around. */
    private void frameStart() {
        Vector3f start = host.start(editor.scene());
        if (start == null) return;
        camera.target.set(start);
        camera.yaw = 0.3f;
        camera.distance = 28;
        for (float pitch = 0.85f; pitch < 1.45f; pitch += 0.12f) {
            camera.pitch = pitch;
            if (!hidden(new Vector3f(start).add(0, 1, 0))) return;
        }
    }

    /** Whether a block is between the camera and a place. */
    private boolean hidden(Vector3f place) {
        Vector3f way = camera.position().sub(place, new Vector3f());
        float far = way.length();
        way.div(far);
        for (BlockGrid grid : editor.scene().all(BlockGrid.class)) {
            Vector3f from = new Vector3f(place).sub(grid.entity().worldMatrix().getTranslation(new Vector3f()));
            if (blocks.cast(grid.freeze(), from, way, far, false) != null) return true;
        }
        return false;
    }

    /** From now on it is another scene. */
    private void swap(SceneEditor next) {
        editor = next;
        named = next.everywhere();
        selection = List.of();
        picked = !next.selection().isEmpty();
        builtRevision = problemsRevision = effectsRevision = -1;
        looking = null;
        wrong = List.of();
        looked = explaining = false;
        placing = null;
        build.reset();
        handle = NONE;
        nextRefresh = 0;
        animated.clear();
    }

    // ---- Blueprints ----

    /** Those of the project go first in the palette, except the ones that would end inside of themselves. */
    private void offerBlueprints() {
        if (blueprintNames.isEmpty() || common) return;
        List<EditorHost.Item> all = new ArrayList<>();
        for (String name : blueprintNames) if (blueprint == null || !editor.blueprints().contains(name, blueprint)) all.add(new EditorHost.Item(BLUEPRINTS, name, entity -> editor.blueprints().place(entity, name)));
        all.addAll(palette.stream().filter(item -> !item.group().equals(BLUEPRINTS)).toList());
        palette = all;
    }

    private void choose(EditorHost.Item item) {
        String wrong = item.group().equals(BLUEPRINTS) ? editor.blueprints().wrong(item.name()) : null;
        // Where it is means nothing, so there is no place to choose.
        if (wrong == null && stage != null) place(item, new Vector3f());
        else if (wrong == null) placing = item;
        else message(language.sentence(wrong));
    }

    /** The name that is in the box for the next one: the one of what is selected until somebody writes another. */
    private String newBlueprint() {
        if (!editor.selection().equals(newBlueprintOf)) {
            newBlueprintOf = editor.selection();
            newBlueprint = newBlueprintOf.size() == 1 ? newBlueprintOf.getFirst().name : "blueprint";
        }
        return newBlueprint;
    }

    private void makeBlueprint() {
        try {
            String name = host.freeBlueprint(newBlueprint());
            editor.make(name, text -> {
                Blueprints with = editor.blueprints().with(name, text);
                if (with.wrong(name) != null) throw new IllegalArgumentException(with.wrong(name));
                host.saveBlueprint(name, text);
                return with;
            });
            for (Outer outer : outside) outer.editor.blueprints(editor.blueprints());
            writing(false, tr("The blueprint {0} is in My blueprints", name));
        } catch (RuntimeException e) {
            message(tr("Could not save: {0}", language.sentence(String.valueOf(e.getMessage()))));
        }
    }

    /** Opens the file of a blueprint in the place of the level, which waits with everything that it can undo. */
    private void enter(String name) {
        onceWritten(() -> {
            try {
                SceneEditor next = new SceneEditor(host.serializer(), host.readBlueprint(name), editor.blueprints());
                Entity root = next.scene().all(Blueprint.class).isEmpty() ? null : next.scene().all(Blueprint.class).getFirst().entity();
                if (root == null) next.scene().entities().stream().filter(entity -> entity.parent() == null).findFirst().orElseThrow(() -> new IllegalArgumentException("Damaged blueprint: " + name)).add(new Blueprint());
                outside.push(new Outer(editor, blueprint, common, new Vector3f(camera.target), camera.distance));
                swap(next);
                blueprint = name;
                panel = Panel.OBJECT;
                camera.target.zero();
                camera.distance = Math.min(camera.distance, 20);
                offerBlueprints();
                message(tr("What changes here changes in every level that has {0}", name));
            } catch (RuntimeException e) {
                message(tr("Cannot open the blueprint: {0}", language.sentence(String.valueOf(e.getMessage()))));
            }
        });
    }

    /** Opens one of {@link EditorHost#commons} in the same way. */
    private void enterCommon(String which) {
        onceWritten(() -> {
            try {
                SceneEditor next = new SceneEditor(host.serializer(), host.readCommon(which), blueprints());
                outside.push(new Outer(editor, blueprint, common, new Vector3f(camera.target), camera.distance));
                swap(next);
                blueprint = null;
                common = true;
                commonName = which;
                build.on = false;
                panel = Panel.OBJECT;
                search = "";
                palette = host.commonPalette(which);
                camera.target.zero();
                camera.distance = Math.min(camera.distance, 20);
                stage = host.stage(which);
                if (stage != null) {
                    yawBefore = camera.yaw;
                    pitchBefore = camera.pitch;
                    stage.frame(camera);
                }
                message(tr("What changes here changes in every level of the game"));
            } catch (RuntimeException e) {
                message(tr("Cannot open it: {0}", language.sentence(String.valueOf(e.getMessage()))));
            }
        });
    }

    private boolean saveBlueprint() {
        try {
            Entity root = editor.scene().all(Blueprint.class).getFirst().entity();
            // Whatever was put here is part of it.
            List<Entity> loose = editor.scene().entities().stream().filter(entity -> entity.parent() == null && entity != root).toList();
            if (!loose.isEmpty()) editor.change(() -> loose.forEach(entity -> SceneEditor.hang(entity, root)));
            Blueprints with = editor.blueprints().with(blueprint, editor.text());
            // Also those that have this one inside.
            for (String name : Stream.concat(Stream.of(blueprint), blueprintNames.stream()).toList()) {
                String wrong = with.wrong(name);
                if (wrong != null && (name.equals(blueprint) || editor.blueprints().wrong(name) == null)) throw new IllegalArgumentException(wrong);
            }
            editor.save(text -> host.saveBlueprint(blueprint, text));
            editor.blueprints(with);
            for (Outer outer : outside) outer.editor.blueprints(with);
            return writing(true, tr("Saved"));
        } catch (RuntimeException e) {
            message(tr("Could not save: {0}", language.sentence(String.valueOf(e.getMessage()))));
            return false;
        }
    }

    private void leave() {
        if (editor.unsaved() && !leaving.equals("blueprint")) {
            leaving = "blueprint";
            message(tr("There are unsaved changes. Press Back again to lose them"));
            return;
        }
        onceWritten(() -> {
            boolean tasks = page != null && page.apart(), screens = page instanceof ScreenView;
            if (tasks) closePage();
            Outer outer = outside.pop();
            swap(outer.editor);
            if (common) palette = List.of();
            blueprint = outer.blueprint;
            common = outer.common;
            // The tasks are opened from the panel of the levels, which is where one goes back to.
            if (!tasks) panel = Panel.OBJECT;
            camera.target.set(outer.target);
            camera.distance = outer.distance;
            if (stage != null) {
                stage = null;
                camera.yaw = yawBefore;
                camera.pitch = pitchBefore;
            }
            offerBlueprints();
            // Whoever came only for them has nothing to do in the level.
            if (screens && onlyScreens) host.exit();
        });
    }

    /** What can be done with the blueprint of something that is selected, or to make one of it. */
    private float blueprint(UiPainter painter, Entity entity, float x, float y, float w, float row, float gap, float start, float limit) {
        Part part = entity.get(Part.class);
        Entity owner = part == null ? entity : part.owner();
        Placed placed = owner == null ? null : owner.get(Placed.class);
        if (placed != null) {
            String name = placed.blueprint;
            for (String line : Skin.wrap(painter, tr("Blueprint: {0}", name), TEXT * unit, w)) {
                if (inside(y, row, start, limit)) painter.text(line, x, y, w, row, TEXT * unit, GuiColors.AQUA, false, 0, 1);
                y += row;
            }
            if (inside(y, row, start, limit)) button(painter, "Edit blueprint", x, y, w, row, false, () -> enter(name));
            y += row + gap;
            if (different(entity)) {
                if (inside(y, row, start, limit)) button(painter, "As in the blueprint", x, y, w, row, false, editor::restore);
                y += row + gap;
            }
            if (part == null) {
                if (inside(y, row, start, limit)) button(painter, "Cut loose", x, y, w, row, false, editor::loosen);
                y += row + gap;
            }
            return y;
        }
        // A group is what most of them are made of. For anything else it is at the end.
        return parent(entity) && editor.makes() ? maker(painter, x, y, w, row, gap, start, limit) : y;
    }

    /** Asked while drawing, and compared again only after a change. */
    private boolean different(Entity entity) {
        if (dragged == null && (differentFrom != entity || differentAt != editor.revision())) {
            differentFrom = entity;
            differentAt = editor.revision();
            different = editor.different(entity);
        }
        return different;
    }

    private boolean parent(Entity entity) {
        return editor.scene().entities().stream().anyMatch(other -> other.parent() == entity);
    }

    private float maker(UiPainter painter, float x, float y, float w, float row, float gap, float start, float limit) {
        if (host.blueprints() == null) return y;
        y = rows(painter, List.of(new Property("blueprint name", "Blueprint", this::newBlueprint, text -> {
            newBlueprint = text;
            return !text.isBlank();
        }, 0)), x, y, w, row, gap, start, limit);
        if (inside(y, row, start, limit)) button(painter, "Make blueprint", x, y, w, row, false, this::makeBlueprint);
        return y + row + gap;
    }

    /** Which signals of a blueprint are the same in each placed one. */
    private float shared(UiPainter painter, Blueprint about, float x, float y, float w, float row, float gap, float start, float limit) {
        Set<String> shared = new java.util.TreeSet<>(SignalUser.names(about.shared)), names = new java.util.TreeSet<>(editor.blueprints().signals(editor.scene()));
        names.addAll(shared);
        for (String part : Skin.wrap(painter, tr(names.isEmpty() ? "It has no signals of its own" : "Signals shared with the level. The others are private to each placed one"), TEXT * unit, w)) {
            if (inside(y, row, start, limit)) painter.text(part, x, y, w, row, TEXT * unit, GuiColors.GRAY, false, 0, 1);
            y += row;
        }
        y += gap;
        for (String name : names) {
            boolean on = shared.contains(name);
            float label = Math.round(w * 0.6f / edge()) * edge();
            if (inside(y, row, start, limit)) {
                painter.text(name, x, y, label, row, TEXT * unit, GuiColors.WHITE, false, 0, 1);
                Hot hot = new Hot("Share " + name, x + label, y, w - label, row, () -> editor.change(() -> {
                    if (!shared.remove(name)) shared.add(name);
                    about.shared = String.join(", ", shared);
                }));
                Skin.button(painter, hot.x, y, hot.width, row, edge(), true, hot.contains(mouseX, mouseY));
                painter.text(tr(on ? "Yes" : "No"), hot.x, y, hot.width, row, TEXT * unit, on ? GuiColors.YELLOW : GuiColors.WHITE, false, 1, 1);
                hots.add(hot);
            }
            y += row + gap;
        }
        return y;
    }

    private void add(String scene) {
        onceWritten(() -> {
            try {
                String name = host.add(scene);
                if (writing(false, "")) onceWritten(() -> load(name));
            } catch (RuntimeException e) {
                message(tr("Could not save: {0}", language.sentence(String.valueOf(e.getMessage()))));
            }
        });
    }

    private void levels(UiPainter painter, float x, float y, float w, float row) {
        float gap = 6 * unit;
        Property name = new Property("level name", "Level name", host::level, text -> true, 0);
        box(painter, name, x, y, w, row, host.level());
        y += row + gap;
        List<String> kinds = host.kinds(), samples = host.samples(), commons = host.commons();
        // The list takes what the rest leaves: the levels are what one looks for most.
        int least = Math.clamp(levelNames.size(), 1, 2), rows = Math.clamp((int) ((height - 9 * unit - y - underLevels * unit) / row), least, Math.max(2, levelNames.size()));
        propertiesScroll = Math.clamp(propertiesScroll, 0, Math.max(0, (levelNames.size() - rows) * row));
        int first = Math.round(propertiesScroll / row);
        for (int i = first; i < Math.min(levelNames.size(), first + rows); i++) {
            String level = levelNames.get(i);
            line(painter, level, x, y + (i - first) * row, w, row, level.equals(host.level()), () -> open(level));
        }
        bar(painter, x + w + 3 * unit, y, rows * row, first, rows, levelNames.size());
        y += rows * row + gap;
        float list = y;
        saved = 0;

        // The copy takes the unsaved changes with it, so nothing is lost.
        List<Choice> choices = new ArrayList<>(List.of(new Choice("Copy level", () -> add(editor.text())), new Choice("Original level", () -> {
            editor.replace(host.original());
            frameStart();
        })));
        y = beside(painter, choices, x, y, w, row, gap);

        if (!untitled) y = title(painter, "A new level", x, y, w);
        choices.add(new Choice("New level", () -> {
            if (mayLose("new level", tr("There are unsaved changes. Press New level again to lose them"))) add(host.blank(Math.min(newRooms, host.maxRooms())));
        }));
        if (host.free() != null) choices.add(new Choice("New free level", () -> {
            if (mayLose("new free level", tr("There are unsaved changes. Press New free level again to lose them"))) add(host.free());
        }));
        y = beside(painter, choices, x, y, w, row, gap);
        if (host.maxRooms() > 0) {
            Property count = new Property("new rooms", "Rooms", () -> "" + newRooms, text -> {
                if (!text.matches("\\d{1,4}")) return false;
                int wanted = Integer.parseInt(text);
                if (wanted < 1 || wanted > host.maxRooms()) return false;
                newRooms = wanted;
                return true;
            }, 1);
            y = rows(painter, List.of(count), x, y, w, row, gap, y, height);
        }

        boolean starts = !samples.isEmpty() || !kinds.isEmpty();
        if (starts && !untitled) y = title(painter, "Start from", x, y, w);
        if (!samples.isEmpty()) {
            int sample = Math.floorMod(newSample, samples.size());
            choice(painter, "Example", samples.get(sample), x, y, w, row, way -> newSample += way);
            y += row + gap;
            button(painter, "Start from this example", x, y, w, row, false, () -> {
                String rules = host.sampleRules(sample);
                if (!leaving.equals("sample rules") && !mayLose("new sample", tr("There are unsaved changes. Press Start from this example again to lose them"))) return;
                if (rules != null && !leaving.equals("sample rules")) {
                    leaving = "sample rules";
                    message(tr("This example is another kind of game: its rules take the place of those of the whole game. Press Start from this example again to go on"));
                    return;
                }
                if (rules != null) {
                    host.saveRules(rules);
                    // The level that comes now waits for them, and says it if they fail.
                    writing(false, "");
                }
                add(host.sample(sample));
            });
            y += row + gap;
        }
        if (!kinds.isEmpty()) {
            String kind = kinds.get(Math.floorMod(newKind, kinds.size()));
            choice(painter, "Theme", kind, x, y, w, row, way -> newKind += way);
            y += row + gap;
            Property seed = new Property("new seed", "Seed", () -> newSeed, text -> {
                newSeed = text;
                return true;
            }, 0);
            y = rows(painter, List.of(seed), x, y, w, row, gap, y, height);
            button(painter, "Generate level", x, y, w, row, false, () -> {
                if (mayLose("generate", tr("There are unsaved changes. Press Generate level again to lose them"))) add(host.generate(kind, newSeed));
            });
            y += row + gap;
        }

        y = title(painter, "The game", x, y, w);
        if (tasks()) choices.add(new Choice(EditorHost.TASKS, this::openTasks));
        if (host.hasRules()) choices.add(new Choice(EditorHost.RULES, this::openRules));
        if (designs()) choices.add(new Choice("Screens of the game", () -> openScreens(false)));
        for (String which : commons) choices.add(new Choice(which, () -> enterCommon(which)));
        if (guide != null && !guide.open()) choices.add(new Choice("First steps", guide::begin));
        if (guide != null && guide.offersCourses()) choices.add(new Choice("Tutorials", guide::choose));
        if (host.shares()) choices.add(new Choice("Share game", () -> {
            if (save()) onceWritten(host::share);
        }));
        y = beside(painter, choices, x, y, w, row, gap);
        underLevels = (y - list + gap) / unit;
        float titles = (starts ? 2 : 1) * TITLE * unit, over = y - (rows - least) * row + saved * (row + gap) + (untitled ? titles : 0) - height + 6 * unit;
        untitled = over > 0;
        tight = Math.max(0, (int) Math.ceil((over - titles) / (row + gap)));
    }

    /** One of the buttons that go side by side. */
    private record Choice(String label, Runnable action) {
        /** Under the title that says it, "of the game" is too much. */
        String brief() {
            return label.replace(" of the game", "").replace("Share game", "Share");
        }
    }

    /** As many in a line as fit with their whole text. Takes them out of the list, and returns where the next thing goes. */
    private float beside(UiPainter painter, List<Choice> choices, float x, float y, float w, float row, float gap) {
        while (!choices.isEmpty()) {
            int count = choices.size(), most = count;
            float each = w;
            for (; count > 1; count--) {
                each = (float) Math.floor((w - gap * (count - 1)) / count / edge()) * edge();
                float longest = 0;
                for (Choice choice : choices.subList(0, count)) longest = Math.max(longest, painter.textWidth(tr(choice.brief()), TEXT * unit, false));
                if (longest + 9 * unit <= each) break;
            }
            // With small texts they fit in two.
            boolean small = count == 1 && most > 1 && saved < tight;
            if (small) {
                count = 2;
                saved++;
            }
            each = count == 1 ? w : (float) Math.floor((w - gap * (count - 1)) / count / edge()) * edge();
            if (small) {
                // Each gets what its text needs.
                float one = painter.textWidth(tr(choices.get(0).brief()), TEXT * unit, false) + 9 * unit, two = painter.textWidth(tr(choices.get(1).brief()), TEXT * unit, false) + 9 * unit;
                each = Math.round((w - gap) * one / (one + two) / edge()) * edge();
            }
            for (int i = 0; i < count; i++) {
                Choice choice = choices.removeFirst();
                button(painter, choice.label, tr(choice.brief()), x + i * (each + gap), y, i == count - 1 ? w - i * (each + gap) : each, row, false, choice.action);
            }
            y += row + gap;
        }
        return y;
    }

    /** What the buttons under it are about. Returns where they begin. */
    private float title(UiPainter painter, String text, float x, float y, float w) {
        painter.text(tr(text), x, y, w, TITLE * unit, TEXT * unit, GuiColors.YELLOW, false, 0, 1);
        return y + TITLE * unit;
    }

    /** One of several, with an arrow at each side. {@code go} gets -1 or 1. */
    private void choice(UiPainter painter, String label, String shown, float x, float y, float w, float row, java.util.function.IntConsumer go) {
        float name = Math.round(Math.clamp(painter.textWidth(tr(label), TEXT * unit, false) + 4 * unit, w * 0.25f, w * 0.4f) / edge()) * edge();
        painter.text(tr(label), x, y, name, row, TEXT * unit, GuiColors.GRAY, false, 0, 1);
        button(painter, label + " <", "<", x + name, y, row, row, false, () -> go.accept(-1));
        button(painter, label + " >", ">", x + w - row, y, row, row, false, () -> go.accept(1));
        Skin.field(painter, x + name + row, y, w - name - row * 2, row, edge(), false);
        painter.text(shown, x + name + row + 6 * unit, y, w - name - row * 2 - 12 * unit, row, TEXT * unit, GuiColors.WHITE, false, 1, 1);
    }

    // ---- Problems ----

    /** In the language of the player. A problem may be a value of another one, such as where it is and what it is. */
    private String said(EditorHost.Problem problem) {
        return tr(problem.text(), problem.values().stream().map(value -> value instanceof EditorHost.Problem inside ? said(inside) : value).toArray());
    }

    /** Asks the game what is wrong, only if something changed since the last time. Looking takes a while, so it is done apart with a copy of the scene. */
    private void check() {
        if (looking == null && problemsRevision != editor.revision()) {
            problemsRevision = editor.revision();
            String scene = host.serializer().write(editor.scene());
            boolean common = this.common;
            String which = commonName;
            looking = CompletableFuture.supplyAsync(() -> {
                try {
                    Scene read = host.serializer().read(scene);
                    return common ? host.commonProblems(which, read) : host.problems(read);
                } catch (RuntimeException e) {
                    // Whatever a level has, looking for mistakes never closes the editor.
                    return List.of(new EditorHost.Problem(String.valueOf(e.getMessage()), List.of(), true, null));
                }
            }, host.worker());
        }
        if (looking != null && looking.isDone()) {
            wrong = new ArrayList<>(looking.join());
            blueprintProblems(wrong);
            looking = null;
            looked = true;
            problemsWidth = -1;
        }
        if (explaining && looking == null) explain();
    }

    /** What only the editor knows, because a match never hears of blueprints. */
    private void blueprintProblems(List<EditorHost.Problem> all) {
        for (Blueprints.Missing missing : editor.missing()) all.addFirst(new EditorHost.Problem(language.sentence(missing.text()), List.of(), true, editor.scene().entity(missing.entity())));
        Set<String> seen = new HashSet<>();
        for (Placed placed : editor.scene().all(Placed.class)) {
            if (seen.add(placed.blueprint) && editor.blueprints().unsure(placed.blueprint)) all.add(new EditorHost.Problem("A script of this blueprint makes up the name of a signal while it runs, so that signal is not private", List.of(), false, placed.entity()));
        }
    }

    /** The problems in lines that fit in the panel. */
    private void lines(UiPainter painter, float w) {
        if (problemsWidth == w) return;
        problemsWidth = w;
        List<Row> rows = new ArrayList<>();
        for (boolean error : new boolean[] {true, false}) {
            boolean first = true;
            for (EditorHost.Problem problem : wrong) {
                if (problem.error() != error) continue;
                rows.add(new Row(null, first ? tr(error ? common ? "This does not work:" : "The level does not work:" : "Perhaps a mistake:") : "", true));
                first = false;
                if (problem.entity() != null) rows.add(new Row(problem, called(problem.entity()) + "  #" + problem.entity().id(), true));
                for (String part : Skin.wrap(painter, said(problem), TEXT * unit, w)) rows.add(new Row(problem, part, false));
            }
        }
        problems = rows;
    }

    private void problems(UiPainter painter, float x, float y, float w, float row) {
        check();
        lines(painter, w - 12 * unit);
        painter.text(tr("Problems ({0})", wrong.size()), x, y, w, row, TEXT * unit, GuiColors.YELLOW, false, 0, 1);
        y += row + 3 * unit;
        if (looked && problems.isEmpty()) painter.text(tr("Nothing wrong found"), x, y, w, row, TEXT * unit, GuiColors.WHITE, false, 0, 1);
        float line = 30 * unit;
        int rows = Math.max(1, (int) ((height - 9 * unit - y) / line));
        problemsScroll = Math.clamp(problemsScroll, 0, Math.max(0, (problems.size() - rows) * line));
        int first = Math.round(problemsScroll / line), end = Math.min(problems.size(), first + rows);
        EditorHost.Problem before = null;
        for (int i = first; i < end; i++) {
            Row shown = problems.get(i);
            EditorHost.Problem problem = shown.problem;
            float top = y + (i - first) * line;
            if (problem != null && problem != before && problem.entity() != null) {
                int last = i;
                while (last < end && problems.get(last).problem == problem) last++;
                Hot hot = new Hot(said(problem), x, top, w, (last - i) * line, () -> goTo(problem.entity().id()));
                if (hot.contains(mouseX, mouseY)) Skin.framed(painter, x, top, w, hot.height, edge(), GuiColors.DARK_GRAY, GuiColors.BLACK);
                hots.add(hot);
            }
            before = problem;
            int color = problem == null ? GuiColors.GRAY : !shown.title ? GuiColors.WHITE : problem.error() ? GuiColors.RED : GuiColors.YELLOW;
            painter.text(shown.text, x + 6 * unit, top, w - 12 * unit, line, TEXT * unit, color, false, 0, 1);
        }
        bar(painter, x + w + 3 * unit, y, rows * line, first, rows, problems.size());
    }

    // ---- Properties ----

    private void focus(Property property) {
        focus = property;
        offeredAt = -1;
        typing = property.get.get();
        offeredScroll = 0;
        held.clear();
    }

    static String plain(String text) {
        return text.toLowerCase(Locale.ROOT).replace('_', ' ').strip();
    }

    /** What one of the choices of a value is called, by the page that is open or by the game. */
    private String named(String choice) {
        if (page != null && page.ready.contains(choice)) return choice;
        String name = page == null ? null : page.name(choice);
        return name == null ? host.name(choice) : name;
    }

    private String pictured(String choice) {
        String picture = page == null ? null : page.picture(choice);
        return picture == null ? host.picture(choice) : picture;
    }

    /** What the name of a colour begins with in {@link Page#picture}. Eight digits come after it. */
    static final String COLOR = "color:";

    /** One of those pictures, or a square of a colour. */
    private void icon(UiPainter painter, String picture, float x, float y, float side) {
        if (picture.startsWith(COLOR)) Skin.framed(painter, x, y, side, side, edge(), GuiColors.FIELD_EDGE, (int) Long.parseLong(picture.substring(COLOR.length()), 16));
        else if (!picture.startsWith(GuiSprites.GUI)) painter.image(picture, x, y, side, side, GuiColors.WHITE);
        else Skin.draw(painter, picture, x, y, side, side);
    }

    /** The choices with what was written, or all of them before writing. */
    private List<String> matches() {
        if (typing.equals(focus.get.get())) return focus.choices;
        String wanted = plain(typing);
        if (focus.way != null) {
            // Several go with commas, and what counts is the one being written.
            String last = plain(typing.substring(typing.lastIndexOf(',') + 1));
            return focus.choices.stream().filter(choice -> plain(choice).contains(last)).toList();
        }
        return focus.choices.stream().filter(choice -> (page == null || page.name(choice) == null) && plain(choice).contains(wanted) || plain(named(choice)).contains(wanted)).toList();
    }

    /** What was written stands for the choice with that name, or else for the first one in the list. Without any it stays as it is. */
    private String written() {
        String text = typing.strip();
        if (text.isEmpty() || focus.choices.isEmpty() || focus.way != null) return text;
        for (String choice : focus.choices) if (choice.equalsIgnoreCase(text) || named(choice).equalsIgnoreCase(text)) return choice;
        if (focus.free) return text;
        List<String> matches = matches();
        return matches.isEmpty() ? text : matches.getFirst();
    }

    void offer(UiPainter painter, float x, float w, float row) {
        if (focus == null || focus.choices.isEmpty() || offeredY < 0) return;
        List<String> matches = matches();
        // Wider than the panel, because the names go next to what they stand for.
        float wide = Math.min(OFFER * unit, width - 18 * unit);
        x -= wide - w;
        w = wide;
        row = ICON_ROW * unit;
        Signals.Way way = focus.way;
        if (way != null) row = ROW * unit;
        // The name that is being written and that nobody has.
        String fresh = way == null || typing.equals(focus.get.get()) ? "" : typing.substring(typing.lastIndexOf(',') + 1).strip();
        if (!fresh.isEmpty() && signals.known(fresh.toLowerCase(Locale.ROOT))) fresh = "";
        int more = fresh.isEmpty() ? 0 : 1, rows = Math.min(10 - more, matches.size());
        // Over the box when there is no room under it.
        float high = (rows + more) * row, y = offeredY + high <= height ? offeredY : offeredY - ROW * unit - high;
        if (offeredAt >= 0 && rows > 0) offeredScroll = Math.clamp(offeredScroll, (offeredAt - rows + 1) * row, offeredAt * row);
        offeredScroll = Math.clamp(offeredScroll, 0, (matches.size() - rows) * row);
        int first = Math.round(offeredScroll / row);
        List<String> now = way == null ? List.of() : SignalUser.names(focus.get.get());
        painter.rect(x, y, w, high, 0, GuiColors.FIELD_EDGE);
        for (int i = 0; i < rows; i++) {
            String choice = matches.get(first + i), name = way != null ? signals.shown(choice) : named(choice), picture = way != null ? null : pictured(choice);
            boolean on = first + i == offeredAt;
            Hot hot = new Hot(choice, x, y + i * row, w, row, () -> take(choice));
            painter.rect(x + unit, hot.y, w - 2 * unit, row, 0, on || hot.contains(mouseX, mouseY) ? GuiColors.DARK_GRAY : GuiColors.BLACK);
            if (picture != null) icon(painter, picture, x + 6 * unit, hot.y + edge(), 16 * edge());
            String other = way != null ? signals.answers(choice, way) : name.equals(choice) || page != null && page.name(choice) != null ? null : choice;
            float left = picture == null ? 6 * unit : row + 6 * unit, room = w - left - 12 * unit;
            painter.text(name, x + left, hot.y, other != null ? room * 0.55f : room, row, TEXT * unit, now.contains(choice) ? GuiColors.YELLOW : GuiColors.WHITE, false, 0, 1);
            if (other != null) painter.text(other, x + left + room * 0.58f, hot.y, room * 0.42f, row, TEXT * unit, GuiColors.GRAY, false, 2, 1);
            offered.add(hot);
            hots.add(hot);
        }
        if (more > 0) {
            Hot hot = new Hot("New signal", x, y + rows * row, w, row, this::commit);
            painter.rect(x + unit, hot.y, w - 2 * unit, row, 0, hot.contains(mouseX, mouseY) ? GuiColors.DARK_GRAY : GuiColors.BLACK);
            painter.text(tr("New signal: {0}", fresh), x + 6 * unit, hot.y, w - 12 * unit, row, TEXT * unit, GuiColors.GREEN, false, 0, 1);
            offered.add(hot);
            hots.add(hot);
        }
        bar(painter, x + w - 6 * unit, y, rows * row, first, rows, matches.size());
    }

    /** Puts one of the choices in the value that is being written. With Shift a signal comes or goes among others, and the list stays. */
    private void take(String choice) {
        Property property = focus;
        String before = property.get.get(), value = property.way == null ? choice : Signals.put(before, typing, choice, shifted);
        focus = null;
        editor.change(() -> property.set.test(value));
        noticed(property, before);
        if (property.way != null && shifted) focus(property);
    }

    private void noticed(Property property, String before) {
        String notice = property.way == null ? null : signals.notice(before, property.get.get(), property.way);
        if (notice != null) message(notice);
    }

    private void commit() {
        Property property = focus;
        if (property == null) return;
        String value = written(), before = property.get.get();
        focus = null;
        if (property.key.equals("search") || typing.equals(property.get.get())) return;
        if (property.key.equals("level name")) {
            // The file has to be there to get another name.
            onceWritten(() -> {
                try {
                    host.rename(value);
                    nextRefresh = 0;
                } catch (RuntimeException e) {
                    message(language.sentence(String.valueOf(e.getMessage())));
                }
            });
            return;
        }
        if (property.key.startsWith(Signals.RENAME)) {
            signals.rename(property.key.substring(Signals.RENAME.length()), value);
            return;
        }
        boolean[] valid = {false};
        editor.change(() -> valid[0] = property.set.test(value));
        if (!valid[0]) message(tr("Not a valid value: {0}", value));
        else noticed(property, before);
    }

    private void next(int step) {
        String key = focus.key;
        commit();
        for (int i = 0; i < properties.size(); i++) {
            if (properties.get(i).key.equals(key)) {
                do i = Math.floorMod(i + step, properties.size());
                while (properties.get(i).step < 0);
                focus(properties.get(i));
                return;
            }
        }
    }

    private static String number(float value) {
        String text = String.format(Locale.ROOT, "%.3f", value);
        return text.replaceAll("0+$", "").replaceAll("\\.$", "").replaceAll("^-0$", "0");
    }

    /** Accepts a comma too, which is what many keyboards write. */
    static Property number(String key, String label, Supplier<Float> get, java.util.function.Consumer<Float> set, float step) {
        return new Property(key, label, () -> number(get.get()), text -> {
            try {
                float value = Float.parseFloat(text.replace(',', '.'));
                if (!Float.isFinite(value) || Math.abs(value) > 100_000) return false;
                set.accept(value);
                return true;
            } catch (NumberFormatException e) {
                return false;
            }
        }, step);
    }

    static Property text(String key, String label, Supplier<String> get, java.util.function.Consumer<String> set) {
        return new Property(key, label, get, text -> {
            set.accept(text);
            return true;
        }, 0);
    }

    /** {@code text} is a name, a number such as #12, or nothing to let go. The entity stays where it is. */
    private boolean hang(Entity entity, String text) {
        Entity parent = null;
        java.util.regex.Matcher number = java.util.regex.Pattern.compile("(?:^|#)(\\d{1,9})$").matcher(text.strip());
        if (!text.isBlank()) {
            List<Entity> named = editor.scene().entities().stream().filter(e -> e.name.equalsIgnoreCase(text.strip())).toList();
            if (named.size() == 1) parent = named.getFirst();
            else if (number.find()) parent = editor.scene().entity(Integer.parseInt(number.group(1)));
            if (parent == null) return false;
        }
        return SceneEditor.hang(entity, parent);
    }

    private List<Property> transform(Entity entity) {
        List<Property> list = new ArrayList<>();
        String id = entity.id() + "/";
        list.add(new Property(id + "name", "Name", () -> entity.name, text -> {
            if (text.isEmpty()) return false;
            entity.name = text;
            return true;
        }, 0));
        list.add(new Property(id + "parent", "Hangs from", () -> entity.parent() == null ? "" : called(entity.parent()) + "  #" + entity.parent().id(), text -> hang(entity, text), 0));
        float step = SNAPS[snap] == 0 ? 0.1f : SNAPS[snap];
        String[] names = {"X", "Y", "Z"};
        for (int i = 0; i < 3; i++) {
            int axis = i;
            list.add(number(id + "p" + i, "Position " + names[i], () -> entity.transform.position.get(axis), v -> entity.transform.position.setComponent(axis, v), step));
        }
        for (int i : new int[] {1, 0, 2}) {
            int axis = i;
            list.add(number(id + "r" + i, i == 1 ? "Turn" : "Tilt " + names[i],
                    () -> (float) Math.toDegrees(entity.transform.rotation.getEulerAnglesYXZ(new Vector3f()).get(axis)), v -> {
                        Vector3f angles = entity.transform.rotation.getEulerAnglesYXZ(new Vector3f()).setComponent(axis, (float) Math.toRadians(v));
                        entity.transform.rotation.rotationYXZ(angles.y, angles.x, angles.z);
                    }, 15));
        }
        for (int i = 0; i < 3; i++) {
            int axis = i;
            list.add(number(id + "s" + i, "Scale " + names[i], () -> entity.transform.scale.get(axis), v -> entity.transform.scale.setComponent(axis, Math.abs(v) < 0.01f ? 0.01f : v), 0.1f));
        }
        return list;
    }

    /** The public fields of any component, including the ones a game adds. */
    private List<Property> fields(Entity entity, Component component, String type) {
        return fields(entity, component, null, entity.id() + "/" + type);
    }

    /** Some of them, for a page. */
    List<Property> fields(Entity entity, Component component, List<String> some) {
        List<Property> all = fields(entity, component, null, entity.id() + "/" + host.serializer().type(component));
        return some.stream().flatMap(name -> all.stream().filter(property -> property.key.endsWith("/" + name))).toList();
    }

    /** A value as it is read, for whoever only looks. */
    String valued(Property property) {
        String now = property.get.get();
        return property.step < 0 ? tr(now.equals("true") ? "Yes" : "No") : property.choices.isEmpty() ? now : host.name(now);
    }

    EditorHost host() {
        return host;
    }

    /** {@code part} is one of the {@link Parts} of the component, or null for its own fields. */
    private List<Property> fields(Entity entity, Component owner, Object part, String of) {
        Object component = part == null ? owner : part;
        List<Property> list = new ArrayList<>();
        // Many lines do not fit in a box, and it has a place of its own.
        if (component instanceof Script) return list;
        for (Field field : component.getClass().getFields()) {
            if (Modifier.isStatic(field.getModifiers()) || Modifier.isTransient(field.getModifiers())) continue;
            String key = of + "/" + field.getName(), label = label(field.getName());
            if (part == null ? !host.shows(owner, field.getName()) : !host.shows(owner, part, field.getName())) continue;
            Class<?> kind = field.getType();
            if (kind == float.class) {
                Property number = number(key, label, () -> (Float) read(field, component), v -> write(field, component, v), 0.1f);
                Slide slide = field.getAnnotation(Slide.class);
                list.add(slide == null ? number : new Property(key, label, number.get, number.set, 0.1f, List.of(), false, null, slide));
            } else if (kind == int.class) list.add(number(key, label, () -> ((Integer) read(field, component)).floatValue(), v -> write(field, component, Math.round(v)), 1));
            else if (kind == String.class) {
                Signals.Way way = signals.way(owner, part, field);
                if (way != null) list.add(signal(key, label, way, () -> read(field, component) instanceof String text ? text : "", text -> write(field, component, text)));
                else list.add(new Property(key, label, () -> String.valueOf(read(field, component)), text -> {
                    write(field, component, text);
                    return true;
                }, 0, part == null ? choices(entity, owner, field.getName()) : host.choices(entity, owner, part, field.getName())));
            } else if (kind == boolean.class || kind == Boolean.class) {
                // The large one is null in the scenes from before it was there, which means no.
                list.add(new Property(key, label, () -> String.valueOf(Boolean.TRUE.equals(read(field, component))), text -> {
                    write(field, component, text.equals("true") ? Boolean.TRUE : kind == boolean.class ? Boolean.FALSE : null);
                    return true;
                }, -1));
            }
        }
        return list;
    }

    /** A value that says one signal or more: those that there are can be chosen, and any other can be written. */
    Property signal(String key, String label, Signals.Way way, Supplier<String> get, java.util.function.Consumer<String> set) {
        return new Property(key, label, get, text -> {
            set.accept(text);
            return true;
        }, 0, signals.choices(way), true, way, null);
    }

    private List<String> choices(Entity entity, Component component, String field) {
        if ((component instanceof ParticleEmitter || component instanceof Push) && field.equals("sprite")) return ParticleSheet.NAMES;
        if (!(component instanceof ModelRenderer look) || !field.equals("animation")) return host.choices(entity, component, field);
        BakedMesh model = mesh(look.model);
        return model == null ? List.of() : model.model.clips.stream().map(clip -> clip.name()).toList();
    }

    private static String label(String name) {
        String spaced = name.replaceAll("([a-z])([A-Z])", "$1 $2");
        return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1).toLowerCase(Locale.ROOT);
    }

    private static Object read(Field field, Object component) {
        try {
            return field.get(component);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void write(Field field, Object component, Object value) {
        try {
            field.set(component, value);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private String title(Entity entity) {
        return host.title(entity);
    }

    /** The name that is read. The other one is for scripts, for the search and for tests. */
    private String called(Entity entity) {
        return host.called(entity);
    }

    // ---- For the signals ----

    Page page() {
        return page;
    }

    boolean dragging() {
        return dragged != null;
    }

    /** The level that is open, also while its tasks or the items of the game are changed over it. A blueprint is on its own. */
    Scene levelScene() {
        return blueprint == null && !inLevel() && !outside.isEmpty() || page != null && page.apart() ? outside.getLast().editor.scene() : editor.scene();
    }

    /** What is being changed, by the name that {@link EditorHost.Outside} gives it, or an empty text in a level or a blueprint. */
    String document() {
        return page != null && page.apart() ? page.document() : common ? commonName : "";
    }

    boolean opens(String who) {
        return who.equals(EditorHost.TASKS) ? tasks() : inLevel() && host.commons().contains(who);
    }

    void openOutside(String who) {
        if (who.equals(EditorHost.TASKS)) openTasks();
        else enterCommon(who);
    }

    void goTo(int entity) {
        editor.select(editor.scene().entity(entity));
        // Also when it was selected already.
        picked = true;
        propertiesScroll = 0;
        focusSelected();
    }

    boolean writes(String key) {
        return focus != null && focus.key.equals(key);
    }

    void write(Property property) {
        focus(property);
    }

    void writing(UiPainter painter, Property property, float x, float y, float w, float h) {
        box(painter, property, x, y, w, h, property.get.get());
    }

    /** A place of the screen that belongs to the scene. */
    boolean over(float x, float y) {
        return x >= side() && x < width - side() && y >= bar() && y < height;
    }

    /** A line over the scene that says where it goes. */
    void arrow(Vector3f from, Vector3f to, int color) {
        float thick = Math.max(1, 3 * unit), dx = to.x - from.x, dy = to.y - from.y, length = (float) Math.hypot(dx, dy), head = 18 * unit;
        segment(from, to, thick, color);
        if (length < 2 * head) return;
        dx *= head / length;
        dy *= head / length;
        for (int side = -1; side <= 1; side += 2) segment(to, new Vector3f(to.x - dx - side * dy * 0.6f, to.y - dy + side * dx * 0.6f, 0), thick, color);
    }

    // ---- The panel on the right ----

    /** What it shows now. */
    private Panel panel() {
        List<Integer> now = editor.selection().stream().map(Entity::id).toList();
        if (!now.equals(selection)) {
            selection = now;
            picked = !now.isEmpty();
        }
        return picked && !now.isEmpty() ? Panel.OBJECT : panel;
    }

    void showSignals() {
        panel = Panel.OBJECT;
        show(Panel.SIGNALS);
    }

    /** Opens one, or goes back to the object when it is open. What is selected stays so. */
    private void show(Panel which) {
        boolean open = panel() == which;
        panel = open ? Panel.OBJECT : which;
        picked = false;
        propertiesScroll = 0;
        // A file may have changed since the last time.
        if (which == Panel.CHECK) problemsRevision = -1;
    }

    /** The buttons that choose what is under them, always there. Returns where that begins. */
    private float tabs(UiPainter painter, float x, float y, float w) {
        List<Panel> all = new ArrayList<>(List.of(Panel.OBJECT));
        if (!common) all.add(Panel.SIGNALS);
        if (inLevel() && !levelNames.isEmpty()) all.add(Panel.LEVELS);
        if (blueprint == null) all.add(Panel.CHECK);
        float gap = 6 * unit, high = 54 * unit, wide = (w - gap) / 2;
        for (int i = 0; i < all.size(); i++) {
            Panel which = all.get(i);
            tool(painter, new Tool(which.label, true, panel() == which, true, () -> show(which)), x + i % 2 * (wide + gap), y + i / 2 * (high + gap), wide, high, true);
        }
        return y + (all.size() + 1) / 2 * (high + gap);
    }

    private void addComponent(Entity entity, String type) {
        editor.change(() -> {
            Component component = host.serializer().create(type);
            BakedMesh mesh = mesh(entity);
            if (component instanceof BoxCollider box && mesh != null) {
                // The size of the model as it stands, which is what people expect.
                Matrix4f world = entity.worldMatrix();
                Vector3f at = world.getTranslation(new Vector3f()), min = new Vector3f(), max = new Vector3f();
                world.transformAab(mesh.min, mesh.max, min, max);
                float yaw = Entity.yaw(world);
                Vector3f scale = world.getScale(new Vector3f());
                boolean upright = Math.abs(world.m11() - scale.y) < 1e-3f * scale.y;
                if (!upright || Math.abs(yaw) > 1e-3f) {
                    // The box turns with it, and leans too if it does not stand straight.
                    if (upright) box.followTurn = true;
                    else box.lean = true;
                    new Matrix4f().scaling(scale).transformAab(mesh.min, mesh.max, min, max);
                    at.zero();
                }
                box.width = max.x - min.x;
                box.height = max.y - min.y;
                box.depth = max.z - min.z;
                box.offsetX = (min.x + max.x) / 2 - at.x;
                box.offsetY = min.y - at.y;
                box.offsetZ = (min.z + max.z) / 2 - at.z;
            }
            entity.add(component);
            host.added(entity, component);
        });
    }

    // ---- Panels ----

    private float split() {
        return Math.round(height / 2 / edge()) * edge();
    }

    public void drawInterface(UiPainter painter) {
        measure = painter;
        hots.clear();
        offered.clear();
        offeredY = -1;
        tipText = null;
        if (script != null) {
            painter.pixel(Math.max(1, Math.round(edge())));
            script(painter, bar());
            toolbar(painter, bar());
            if (script != null) return;
        }
        if (film != null && film.scene() == null) closeCutscene();
        if (page != null && !page.there()) closePage();
        painter.pixel(Math.max(1, Math.round(edge())));
        if (film != null && film.playing()) {
            film.overlay(painter, 0, 0, width, height, tr("Any key: stop"));
            return;
        }
        float side = side(), bar = bar();
        if (page != null) {
            properties.clear();
            page.draw(painter, bar, side);
            if (page instanceof ScreenView screens && screens.trying()) return;
            toolbar(painter, bar);
            if (page.apart()) explain(painter);
            return;
        }
        if (film != null) {
            film.overlay(painter, side, bar, width - side * 2, film.top() - bar, "");
            film.path();
            flush(painter);
            properties.clear();
            film.draw(painter, bar, side);
            toolbar(painter, bar);
            return;
        }
        // Before anything asks for it: the selection may have changed.
        panel();
        overlay(painter);
        panel(painter, 0, bar, side);
        panel(painter, width - side, bar, side);
        if (marquee != null) painter.rect(Math.min(marquee[0], mouseX), Math.min(marquee[1], mouseY), Math.abs(mouseX - marquee[0]), Math.abs(mouseY - marquee[1]), 0, GuiColors.alpha(GuiColors.WHITE, 0x40));
        if (build.on) {
            float pad = 9 * unit, row = ROW * unit, y = bar + pad;
            heading(painter, tr("Blocks"), pad, y, side - pad * 2);
            y += row + 3 * unit;
            searchBox(painter, pad, y, side - pad * 2, row);
            y += row + 6 * unit;
            build.inventory(painter, pad, y, side - pad * 2, height - pad - y);
        } else {
            objects(painter, side, bar);
            palette(painter, side);
        }
        inspector(painter, width - side, bar, side);
        toolbar(painter, bar);
        String hint = focus != null && focus.way != null ? tr("Choose a signal, or write another   Up and Down, Enter: choose   Shift and click: several   Esc: leave it as it was") : focus != null && topic(focus) != null ? tr("Enter: done   Tab: the next value   Esc: leave it as it was   F1: what it is") : build.on ? build.hint() : placing != null ? tr("Click to place {0}   Shift: several   Esc: cancel", tr(placing.name()))
                : stage != null ? tr("Right drag: turn   Wheel: zoom   F: as at first   Ctrl+D: duplicate   Del: delete") : tr("Right drag: turn   Middle drag or WASD: move   Wheel: zoom   F: focus   R: rotate   Ctrl+D: duplicate   Del: delete   Shift: select several");
        boolean told = time < messageUntil && !message.isEmpty();
        float w = width - side * 2, line = 30 * unit;
        List<String> lines = Skin.wrap(painter, told ? message : hint, TEXT * unit, w - 12 * unit);
        float top = height - lines.size() * line - 3 * unit;
        painter.rect(side, top, w, height - top, 0, GuiColors.SHADE);
        for (int i = 0; i < lines.size(); i++) painter.text(lines.get(i), side + 6 * unit, top + 3 * unit + i * line, w - 12 * unit, line, TEXT * unit, told ? GuiColors.YELLOW : GuiColors.GRAY, false, 1, 0);
        if (guide != null && marquee == null) guide.draw(painter, side, bar(), w);
        if (build.on) {
            build.bar(painter, width / 2, top);
            build.tooltip(painter);
        }
        explain(painter);
    }

    private void searchBox(UiPainter painter, float x, float y, float w, float row) {
        float clear = search.isEmpty() ? 0 : row;
        box(painter, new Property("search", "Search", () -> search, text -> true, 0), x, y, w - clear, row, search.isEmpty() ? tr("Search") : search);
        if (clear > 0) cross(painter, "Clear the search", x + w - row, y, row, row, () -> {
            search = "";
            objectsScroll = paletteScroll = 0;
        });
    }

    /** The dark background of the lists of Minecraft, twice so that it can be read over any scene. */
    private void panel(UiPainter painter, float x, float y, float w) {
        panel(painter, x, y, w, height);
    }

    void panel(UiPainter painter, float x, float y, float w, float bottom) {
        painter.rect(x, y, w, bottom - y, 0, GuiColors.SHADE);
        Skin.draw(painter, "gui:inworld_menu_list_background", x, y, w, bottom - y);
        Skin.draw(painter, "gui:inworld_header_separator", x, y, w, 2 * edge());
    }

    /** A pixel of Minecraft. */
    float edge() {
        return unit * PIXEL;
    }

    /** {@code on} is for what stays pressed. */
    void button(UiPainter painter, String label, float x, float y, float w, float h, boolean on, Runnable action) {
        button(painter, label, shown(label), x, y, w, h, on, action);
    }

    void button(UiPainter painter, String label, String shown, float x, float y, float w, float h, boolean on, Runnable action) {
        Hot hot = new Hot(label, x, y, w, h, action);
        Skin.button(painter, x, y, w, h, edge(), true, hot.contains(mouseX, mouseY));
        painter.text(shown, x + 6 * unit, y, w - 12 * unit, h, TEXT * unit, on ? GuiColors.YELLOW : GuiColors.WHITE, false, 1, 1);
        if (hot.contains(mouseX, mouseY)) tip(shown(label), host.help("button." + (label.startsWith("Snap") ? "Snap" : label.startsWith("Solids") ? "Solids" : label.replace(' ', '_'))), x, y, w, h);
        hots.add(hot);
    }

    /** A small one that takes something away. {@code label} is its name for the tests. */
    void cross(UiPainter painter, String label, float x, float y, float w, float h, Runnable action) {
        Hot hot = new Hot(label, x, y, w, h, action);
        Skin.button(painter, x, y, w, h, edge(), true, hot.contains(mouseX, mouseY));
        painter.text("x", x, y, w, h, TEXT * unit, GuiColors.WHITE, false, 1, 1);
        hots.add(hot);
    }

    /** Buttons keep their English name inside, and only what is drawn changes with the language. */
    private String shown(String label) {
        return label.startsWith("+ ") ? "+ " + tr(label.substring(2)) : label.startsWith("Snap ") && !label.equals("Snap off") ? tr("Snap {0}", label.substring(5)) : tr(label);
    }

    /** A button with a picture. {@code on} is for what stays pressed, and one that is not {@code able} still says why. */
    private record Tool(String label, boolean main, boolean on, boolean able, Runnable action) {}

    private static String about(String label) {
        return label.startsWith("Snap") ? "Snap" : label.startsWith("Solids") ? "Solids" : label.startsWith("Save") ? "Save" : label;
    }

    private float wide(UiPainter painter, Tool tool, boolean words) {
        EditorHost.Sign sign = host.sign(about(tool.label));
        return (sign == null ? 6 * unit : (sign.width() + 4) * edge()) + (words || sign == null ? painter.textWidth(shown(tool.label), TEXT * unit, false) + 9 * unit : 0);
    }

    private void tool(UiPainter painter, Tool tool, float x, float y, float w, float h, boolean words) {
        Hot hot = new Hot(tool.label, x, y, w, h, tool.action);
        boolean over = hot.contains(mouseX, mouseY), play = tool.label.equals("Play") || tool.label.equals("Try");
        Skin.button(painter, x, y, w, h, edge(), tool.able, over);
        if (play) frame(painter, x, y, w, h, edge(), GuiColors.GREEN);
        // Not in the yellow of the first steps.
        if (tool.on) frame(painter, x, y, w, h, edge(), GuiColors.WHITE);
        EditorHost.Sign sign = host.sign(about(tool.label));
        words |= sign == null;
        float left = 6 * unit;
        if (sign != null) {
            float iw = sign.width() * edge(), ih = sign.height() * edge();
            // Alone it is in the middle.
            left = words ? 2 * edge() : (w - iw) / 2;
            painter.image(sign.picture(), x + left, Math.round(y + (h - ih) / 2), iw, ih, tool.able ? GuiColors.WHITE : GuiColors.DARK_GRAY);
            left += iw + 3 * unit;
        }
        int color = !tool.able ? GuiColors.GRAY : play ? GuiColors.GREEN : tool.on || tool.label.equals("Save *") ? GuiColors.YELLOW : GuiColors.WHITE;
        if (words) painter.text(shown(tool.label), x + left, y, w - left - 6 * unit, h, TEXT * unit, color, false, sign == null ? 1 : 0, 1);
        if (over) {
            String help = host.help("button." + about(tool.label).replace(' ', '_'));
            tip(shown(tool.label), help == null ? "" : help, x, y, w, h);
        }
        hots.add(hot);
    }

    /** The groups of buttons, from the left and from the right. The ones that matter most say their name first, and the others when there is room for it. */
    private void toolbar(UiPainter painter, float bar) {
        painter.rect(0, 0, width, bar, 0, GuiColors.POPUP);
        boolean tasks = page != null && page.apart(), busy = script != null || film != null || page != null, some = !editor.selection().isEmpty();
        String step = SNAPS[snap] == 0 ? "Snap off" : "Snap " + number(SNAPS[snap]);
        List<List<Tool>> left = new ArrayList<>(), right = new ArrayList<>();
        if (blueprint != null || common || tasks) left.add(List.of(new Tool("Back", true, false, true, this::leave)));
        left.add(List.of(new Tool(editor.unsaved() || script != null && script.changed(editor.scene()) ? "Save *" : "Save", true, false, true, this::save)));
        left.add(List.of(new Tool("Undo", false, false, busy || editor.undoes(), () -> travel(true)), new Tool("Redo", false, false, busy || editor.redoes(), () -> travel(false))));
        // These are for objects, and nobody sees them now.
        if (!busy) left.add(List.of(new Tool("Duplicate", false, false, some, () -> editor.duplicate(duplicateOffset())), new Tool("Delete", false, false, some, this::delete)));
        if (!busy && !common) left.add(List.of(new Tool(step, true, false, true, () -> snap = (snap + 1) % SNAPS.length), new Tool(solids ? "Solids on" : "Solids off", false, solids, true, () -> solids = !solids)));
        if (!common && !tasks) left.add(List.of(new Tool("Build", true, build.on, true, this::build)));
        if (levelNames.isEmpty() && inLevel() && !tasks) left.add(List.of(new Tool("Original level", true, false, true, () -> editor.replace(host.original()))));
        right.add(List.of(new Tool("Exit", false, false, true, this::exit)));
        if (inLevel() && !tasks) {
            right.add(List.of(new Tool("Play co-op", false, false, true, () -> play(true))));
            right.add(List.of(new Tool("Play", true, false, true, () -> play(false))));
        }
        if (common && host.triesCommon(commonName)) right.add(List.of(new Tool("Try", true, false, true, this::tryIt)));
        float gap = 3 * unit, apart = 18 * unit, free = width - 12 * unit;
        Set<Tool> named = new HashSet<>();
        for (List<List<Tool>> side : List.of(left, right)) for (List<Tool> group : side) {
            free -= apart - gap;
            for (Tool tool : group) free -= wide(painter, tool, tool.main) + gap;
        }
        for (List<List<Tool>> side : List.of(right, left)) for (List<Tool> group : side) {
            // Two that go together both say their name, or neither does.
            float more = 0;
            for (Tool tool : group) more += wide(painter, tool, true) - wide(painter, tool, tool.main);
            if (more <= free) named.addAll(group);
            else for (Tool tool : group) if (tool.main) named.add(tool);
            if (more <= free) free -= more;
        }
        float x = 6 * unit, y = 3 * unit, h = bar - 6 * unit;
        for (List<Tool> group : left) {
            if (x > 6 * unit) painter.rect(x + (apart - gap) / 2, y + 6 * unit, edge() / 3, h - 12 * unit, 0, GuiColors.DARK_GRAY);
            if (x > 6 * unit) x += apart - gap;
            for (Tool tool : group) {
                float w = wide(painter, tool, named.contains(tool));
                tool(painter, whileWriting(tool), x, y, w, h, named.contains(tool));
                x += w + gap;
            }
        }
        x = width - 6 * unit;
        for (List<Tool> group : right) for (Tool tool : group) {
            float w = wide(painter, tool, named.contains(tool));
            x -= w;
            tool(painter, whileWriting(tool), x, y, w, h, named.contains(tool));
            x -= 2 * gap;
        }
    }

    private Tool whileWriting(Tool tool) {
        return script == null && film == null && page == null ? tool : new Tool(tool.label, tool.main, tool.on, tool.able, whileWriting(tool.label, tool.action));
    }

    /** What a button of the bar does with a script open: some are for the text, and before the others the script is done. With a scene open those change the level as always. */
    private Runnable whileWriting(String button, Runnable action) {
        if (page != null) return page.apart() || List.of("Undo", "Redo", "Save", "Save *").contains(button) ? action : () -> {
            closePage();
            action.run();
        };
        if (film != null) return List.of("Undo", "Redo", "Save", "Save *").contains(button) ? action : () -> {
            closeCutscene();
            action.run();
        };
        return switch (button) {
            case "Undo" -> () -> script.travel(true);
            case "Redo" -> () -> script.travel(false);
            case "Save", "Save *", "Play", "Play co-op", "Try" -> action;
            default -> () -> {
                closeScript();
                action.run();
            };
        };
    }

    private void objects(UiPainter painter, float side, float top) {
        float pad = 9 * unit, row = ROW * unit, y = top + pad;
        List<Entity> found = new ArrayList<>();
        String wanted = search.toLowerCase(Locale.ROOT);
        List<Entity> chosen = editor.selection();
        for (Entity entity : editor.scene().entities()) {
            if (!wanted.isEmpty() && !called(entity).toLowerCase(Locale.ROOT).contains(wanted) && !entity.name.toLowerCase(Locale.ROOT).contains(wanted) && !("#" + entity.id()).equals(wanted)) continue;
            // What is in a placed one is only listed while that one is selected, or when it is looked for.
            Part part = wanted.isEmpty() ? entity.get(Part.class) : null;
            Entity owner = part == null ? null : part.owner();
            if (owner == null || chosen.contains(owner) || chosen.stream().anyMatch(other -> other.get(Part.class) != null && other.get(Part.class).owner() == owner)) found.add(entity);
        }
        painter.text(tr("Objects ({0})", found.size()), pad, y, side - pad * 2, row, TEXT * unit, GuiColors.YELLOW, false, 0, 1);
        y += row + 3 * unit;
        searchBox(painter, pad, y, side - pad * 2, row);
        y += row + 6 * unit;
        int rows = Math.max(1, (int) ((split() - y - pad) / row));
        objectsScroll = Math.clamp(objectsScroll, 0, Math.max(0, (found.size() - rows) * row));
        int first = Math.round(objectsScroll / row);
        for (int i = first; i < Math.min(found.size(), first + rows); i++) {
            Entity entity = found.get(i);
            float inner = entity.get(Part.class) == null ? 0 : 18 * unit;
            tip(called(entity) + "  #" + entity.id(), tr("Its name for scripts and teleporters: {0}", entity.name), pad + inner, y, side - pad * 2 - inner, row);
            line(painter, title(entity) + "  #" + entity.id(), called(entity) + "  #" + entity.id(), pad + inner, y, side - pad * 2 - inner, row, 0, chosen.contains(entity), () -> {
                if (shifted) {
                    editor.toggle(entity);
                    return;
                }
                editor.select(entity);
                focusSelected();
            });
            y += row;
        }
        bar(painter, side - 6 * unit, split() - pad - rows * row, rows * row, first, rows, found.size());
    }

    /** What the palette shows. With all the blocks of Minecraft in it, looking through it in every frame would be slow. */
    private List<Object> found() {
        List<Object> asked = List.of(search, host.language().code());
        if (foundIn == palette && asked.equals(foundFor)) return found;
        foundIn = palette;
        foundFor = asked;
        found = new ArrayList<>();
        String group = "", wanted = search.toLowerCase(Locale.ROOT);
        for (EditorHost.Item item : palette) {
            if (!item.name().toLowerCase(Locale.ROOT).contains(wanted) && !host.label(item).toLowerCase(Locale.ROOT).contains(wanted)) continue;
            if (!item.group().equals(group)) found.add(group = item.group());
            found.add(item);
        }
        return found;
    }

    private void palette(UiPainter painter, float side) {
        float pad = 9 * unit, row = ROW * unit, y = split();
        painter.rect(pad, y, side - pad * 2, edge(), 0, GuiColors.DARK_GRAY);
        y += 6 * unit;
        painter.text(tr("Add"), pad, y, side - pad * 2, row, TEXT * unit, GuiColors.YELLOW, false, 0, 1);
        y += row + 3 * unit;
        List<Object> lines = found();
        float top = y;
        // As high as a slot, for the pictures.
        row = ICON_ROW * unit;
        int rows = Math.max(1, (int) ((height - y - pad) / row));
        paletteScroll = Math.clamp(paletteScroll, 0, Math.max(0, (lines.size() - rows) * row));
        int first = Math.round(paletteScroll / row);
        for (int i = first; i < Math.min(lines.size(), first + rows); i++) {
            if (lines.get(i) instanceof EditorHost.Item item) {
                String picture = host.picture(item);
                boolean chosen = placing != null && placing.name().equals(item.name());
                line(painter, "+ " + item.name(), host.label(item), pad, y, side - pad * 2, row, picture == null ? 0 : row, chosen, () -> choose(item));
                if (pointed(pad, y, side - pad * 2, row)) tip(host.label(item), host.help(item), pad, y, side - pad * 2, row);
                if (picture != null) painter.image(picture, pad + edge(), y + edge(), 16 * edge(), 16 * edge(), GuiColors.WHITE);
            } else {
                painter.text(tr((String) lines.get(i)), pad, y, side - pad * 2, row, TEXT * unit, GuiColors.YELLOW, false, 0, 1);
            }
            y += row;
        }
        bar(painter, side - 6 * unit, top, rows * row, first, rows, lines.size());
    }

    void bar(UiPainter painter, float x, float y, float h, int first, int rows, int total) {
        if (total > rows) Skin.scroller(painter, x, y, 6 * unit, h, (float) first / total, (float) rows / total);
    }

    void line(UiPainter painter, String label, float x, float y, float w, float h, boolean chosen, Runnable action) {
        line(painter, label, label, x, y, w, h, 0, chosen, action);
    }

    /** {@code shown} is what is read, in any language, after {@code room} for a picture. */
    void line(UiPainter painter, String label, String shown, float x, float y, float w, float h, float room, boolean chosen, Runnable action) {
        line(painter, label, shown, x, y, w, h, room, chosen, GuiColors.WHITE, action);
    }

    void line(UiPainter painter, String label, String shown, float x, float y, float w, float h, float room, boolean chosen, int color, Runnable action) {
        Hot hot = new Hot(label, x, y, w, h, action);
        // As in the lists of Minecraft.
        if (chosen || hot.contains(mouseX, mouseY)) Skin.framed(painter, x, y, w, h, edge(), chosen ? GuiColors.WHITE : GuiColors.DARK_GRAY, GuiColors.BLACK);
        painter.text(shown, x + room + 6 * unit, y, w - room - 12 * unit, h, TEXT * unit, color, false, 0, 1);
        hots.add(hot);
    }

    /** A value that can be written. */
    private void box(UiPainter painter, Property property, float x, float y, float w, float h, String shown) {
        boolean active = focus != null && focus.key.equals(property.key);
        Skin.field(painter, x, y, w, h, edge(), active);
        String text = active ? typing + (time % 1 < 0.5f ? "_" : "") : shown;
        // While it is written the end of it is what matters.
        while (active && text.length() > 1 && painter.textWidth(text, TEXT * unit, false) > w - 12 * unit) text = text.substring(text.offsetByCodePoints(0, 1));
        if (page != null && !active) text = page.fit(painter, text, w - 12 * unit);
        // Under half of its size nobody can read it, so the end of what is longer is cut.
        if (page == null && !active && painter.textWidth(text, TEXT * unit, false) / 2 > w - 12 * unit) {
            int end = text.length();
            while (end > 0 && painter.textWidth(text.substring(0, end) + "...", TEXT * unit, false) / 2 > w - 12 * unit) end = text.offsetByCodePoints(end, -1);
            text = text.substring(0, end) + "...";
        }
        boolean empty = !active && property.key.equals("search") && search.isEmpty();
        painter.text(text, x + 6 * unit, y, w - 12 * unit, h, TEXT * unit, empty ? GuiColors.DETAIL : GuiColors.WHITE, false, 0, 1);
        hots.add(new Hot(property.label, x, y, w, h, true, () -> focus(property)));
    }

    private void inspector(UiPainter painter, float x, float top, float side) {
        properties.clear();
        Entity entity = editor.selected();
        float pad = 9 * unit, row = ROW * unit, gap = 6 * unit, w = side - pad * 2;
        x += pad;
        top = tabs(painter, x, top + pad, w) - pad / 2;
        Panel shown = panel();
        if (entity == null || shown != Panel.OBJECT) {
            if (shown == Panel.CHECK) problems(painter, x, top + pad, w, row);
            else if (shown == Panel.LEVELS && !levelNames.isEmpty()) levels(painter, x, top + pad, w, row);
            else if (shown == Panel.SIGNALS) signals.list(painter, x, top + pad, w, height - pad);
            else if (build.on) build.panel(painter, x, top + pad, w, row, gap);
            else nothing(painter, x, top + pad, w, row);
            return;
        }
        if (editor.selection().size() > 1) {
            several(painter, x, top + pad, w, row, gap);
            return;
        }
        float limit = height - pad, start = top + pad, y = start - propertiesScroll;
        painter.text(called(entity) + "  #" + entity.id(), x, y, y >= start ? w : 0, row, TEXT * unit, GuiColors.YELLOW, false, 0, 1);
        // First of all, or nobody would look for them under all the values.
        y = signals.links(painter, entity, x, y + row + gap, w, start, limit);
        if (!common) {
            y = rows(painter, transform(entity), x, y, w, row, gap, start, limit);
            if (inside(y, row, start, limit)) button(painter, "Save as piece", x, y, w, row, false, this::keep);
            y = blueprint(painter, entity, x, y + row + gap, w, row, gap, start, limit);
        }
        boolean tied = Blueprints.tied(entity);
        for (Component component : entity.components()) {
            if (component instanceof Placed || component instanceof Part) continue;
            if (component instanceof Blueprint about) {
                y = shared(painter, about, x, y, w, row, gap, start, limit);
                continue;
            }
            String type = host.serializer().type(component);
            if (inside(y, row, start, limit)) {
                painter.rect(x, y, w, edge(), 0, GuiColors.DARK_GRAY);
                painter.text(tr(label(type)), x, y + gap, w - row, row, TEXT * unit, GuiColors.YELLOW, false, 0, 1);
                tip(tr(label(type)), host.help(type), x, y + gap, w - row, row);
                if (!tied && !common) button(painter, "x", x + w - row, y + gap, row, row - gap, false, () -> editor.change(() -> entity.remove(component)));
            }
            y += row + gap * 2;
            // What it is about goes before its values.
            if (component instanceof Cutscene) {
                if (inside(y, row, start, limit)) button(painter, "Edit scene", x, y, w, row, false, () -> openCutscene(entity));
                y += row + gap;
            }
            if (component instanceof Talker) {
                if (inside(y, row, start, limit)) button(painter, "Edit conversation", x, y, w, row, false, () -> openTalk(entity));
                y += row + gap;
            }
            y = rows(painter, fields(entity, component, type), x, y, w, row, gap, start, limit);
            y = parts(painter, entity, component, type, x, y, w, row, gap, start, limit);
            if (component instanceof Script edited) {
                if (inside(y, row, start, limit)) button(painter, "Edit script", x, y, w, row, false, () -> openScript(entity));
                y += row + gap;
                if (edited.mistake() != null) {
                    for (String part : Skin.wrap(painter, tr("Line {0}: {1}", edited.mistake().line, tr(edited.mistake().text, edited.mistake().values)), TEXT * unit, w)) {
                        if (inside(y, row, start, limit)) painter.text(part, x, y, w, row, TEXT * unit, GuiColors.RED, false, 0, 1);
                        y += row;
                    }
                    y += gap;
                }
            }
            if (component instanceof Teleporter teleporter && teleporter.target() == null) {
                if (inside(y, row, start, limit)) painter.text(tr("It leads nowhere: no object has that name"), x, y, w, row, TEXT * unit, GuiColors.GRAY, false, 0, 1);
                y += row + gap;
            }
            BakedMesh model = component instanceof ModelRenderer look ? mesh(look.model) : null;
            if (model == null || model.model.clips.isEmpty()) continue;
            // The names that the field of the animation takes.
            String names = String.join(", ", model.model.clips.stream().map(clip -> clip.name()).toList());
            for (String part : Skin.wrap(painter, tr("Animations: {0}", names.length() > 120 ? names.substring(0, 119) + "\u2026" : names), TEXT * unit, w)) {
                if (inside(y, row, start, limit)) painter.text(part, x, y, w, row, TEXT * unit, GuiColors.GRAY, false, 0, 1);
                y += row;
            }
            y += gap;
        }
        if (tied) {
            for (String part : Skin.wrap(painter, tr("Edit the blueprint to add or take away components"), TEXT * unit, w)) {
                if (inside(y, row, start, limit)) painter.text(part, x, y, w, row, TEXT * unit, GuiColors.GRAY, false, 0, 1);
                y += row;
            }
        }
        for (String type : tied || common ? List.<String>of() : host.serializer().types()) {
            if (entity.components().stream().anyMatch(c -> host.serializer().type(c).equals(type))) continue;
            if (!host.offers(type)) continue;
            if (inside(y, row, start, limit)) {
                button(painter, "+ " + label(type), x, y, w, row, false, () -> addComponent(entity, type));
                tip(tr(label(type)), host.help(type), x, y, w, row);
            }
            y += row + gap;
        }
        if (!common && !tied && !parent(entity) && editor.makes()) y = maker(painter, x, y, w, row, gap, start, limit);
        propertiesScroll = Math.clamp(propertiesScroll, 0, Math.max(0, y + propertiesScroll - limit));
        offer(painter, x, w, row);
    }

    /** The lists of a component whose elements have fields of their own. Only one element is open at a time, or nobody would find anything. */
    private float parts(UiPainter painter, Entity entity, Component component, String type, float x, float y, float w, float row, float gap, float start, float limit) {
        for (Field field : component.getClass().getFields()) {
            Parts about = field.getAnnotation(Parts.class);
            if (about == null || !host.shows(component, field.getName()) || !(read(field, component) instanceof List<?> list)) continue;
            @SuppressWarnings("unchecked")
            List<Object> all = (List<Object>) list;
            String of = entity.id() + "/" + type + "/" + field.getName() + "/";
            for (int i = 0; i < all.size(); i++) {
                Object part = all.get(i);
                String key = of + i, called = host.title(component, part);
                boolean open = key.equals(openPart);
                if (inside(y, row, start, limit)) {
                    String shown = called.isEmpty() ? tr("{0} {1}", tr(about.name()), i + 1) : tr("{0} {1}: {2}", tr(about.name()), i + 1, called);
                    line(painter, about.name() + " " + (i + 1), shown, x, y, w - row - gap, row, 0, open, () -> {
                        openPart = open ? "" : key;
                        showPart = !open;
                    });
                    cross(painter, "Delete " + about.name() + " " + (i + 1), x + w - row, y, row, row, () -> {
                        openPart = "";
                        editor.change(() -> all.remove(part));
                    });
                }
                float top = y;
                y += row + gap;
                if (!open) continue;
                y = rows(painter, fields(entity, component, part, key), x + 2 * gap, y, w - 2 * gap, row, gap, start, limit);
                if (showPart && y > limit) propertiesScroll += Math.min(y - limit, top - start);
                showPart = false;
            }
            if (all.size() < about.most()) {
                if (inside(y, row, start, limit)) button(painter, "+ " + about.name(), x, y, w, row, false, () -> {
                    editor.change(() -> all.add(made(about.of())));
                    openPart = of + (all.size() - 1);
                    showPart = true;
                });
                y += row + gap;
            }
        }
        return y;
    }

    private static Object made(Class<?> part) {
        try {
            return part.getConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** What can be done with several things at once. */
    private void several(UiPainter painter, float x, float y, float w, float row, float gap) {
        List<Entity> all = editor.selection();
        painter.text(tr("{0} selected", all.size()), x, y, w, row, TEXT * unit, GuiColors.YELLOW, false, 0, 1);
        y += row + gap;
        if (!common) {
            button(painter, "Group", x, y, w, row, false, this::group);
            y += row + gap;
            button(painter, "Save as piece", x, y, w, row, false, this::keep);
            y += row + gap;
        }
        if (all.stream().anyMatch(entity -> entity.get(Placed.class) != null)) {
            button(painter, "Cut loose", x, y, w, row, false, editor::loosen);
            y += row + gap;
        }
        if (editor.makes() && !common) y = maker(painter, x, y, w, row, gap, y, height);
        y += gap;
        for (Entity entity : all) {
            if (y + row > height) break;
            line(painter, title(entity) + "  #" + entity.id(), called(entity) + "  #" + entity.id(), x, y, w, row, 0, false, () -> {
                if (shifted) editor.toggle(entity);
                else editor.select(entity);
            });
            y += row;
        }
    }

    /** What there is to do with nothing selected, and the signals of the scene. */
    private void nothing(UiPainter painter, float x, float y, float w, float row) {
        painter.text(common ? tr(commonName) : blueprint == null ? tr("Nothing selected") : tr("Blueprint: {0}", blueprint), x, y, w, row, TEXT * unit, blueprint == null && !common ? GuiColors.GRAY : GuiColors.AQUA, false, 0, 1);
        if (common) {
            y += row * 1.5f;
            for (String part : Skin.wrap(painter, tr("Choose one, or add another from the list on the left"), TEXT * unit, w)) {
                painter.text(part, x, y, w, row, TEXT * unit, GuiColors.GRAY, false, 0, 1);
                y += row;
            }
            return;
        }
        if (blueprint == null && guide != null && !guide.open()) {
            y += row * 1.25f;
            button(painter, "First steps", x, y, w, row, false, guide::begin);
        }
        if (blueprint == null && guide != null && guide.offersCourses()) {
            y += row * 1.25f;
            button(painter, "Tutorials", x, y, w, row, false, guide::choose);
        }
        if (blueprint == null) for (String which : host.commons()) {
            y += row * 1.25f;
            button(painter, which, x, y, w, row, false, () -> enterCommon(which));
        }
        signals.list(painter, x, y + row * 1.5f, w, height - 9 * unit);
    }

    static boolean inside(float y, float row, float start, float limit) {
        return y >= start - 1 && y + row <= limit;
    }

    float rows(UiPainter painter, List<Property> list, float x, float y, float w, float row, float gap, float start, float limit) {
        for (Property property : list) {
            properties.add(property);
            if (inside(y, row, start, limit)) {
                if (pointed(x, y, w, row) && topic(property) != null) tip(tr(property.label), host.help(topic(property)), x, y, w, row);
                float label = Math.round(Math.clamp(painter.textWidth(tr(property.label), TEXT * unit, false) + 4 * unit, w * 0.4f, w * 0.6f) / edge()) * edge(), small = property.slide != null || property.step <= 0 && (property.choices.isEmpty() || property.free) ? 0 : row;
                painter.text(tr(property.label), x, y, label, row, TEXT * unit, GuiColors.GRAY, false, 0, 1);
                if (small > 0) {
                    button(painter, property.step > 0 ? "-" : "<", x + label, y, small, row, false, () -> step(property, -1));
                    button(painter, property.step > 0 ? "+" : ">", x + w - small, y, small, row, false, () -> step(property, 1));
                }
                float inner = small > 0 ? small + gap : 0;
                if (property.step < 0) {
                    boolean on = property.get.get().equals("true");
                    button(painter, on ? "Yes" : "No", x + label, y, w - label, row, on, () -> editor.change(() -> property.set.test(on ? "false" : "true")));
                } else if (property.slide != null) {
                    float bar = Math.round((w - label) * 0.62f / edge()) * edge(), from = property.slide.from(), at = Float.parseFloat(property.get.get());
                    Skin.slider(painter, x + label, y, bar, row, edge(), Math.clamp((at - from) / (property.slide.to() - from), 0, 1), sliding != null && sliding.key.equals(property.key) || pointed(x + label, y, bar, row));
                    float left = x + label;
                    hots.add(new Hot(property.label + " slider", left, y, bar, row, true, () -> {
                        commit();
                        dragged = editor.begin();
                        sliding = property;
                        slideX = left;
                        slideWidth = bar;
                        slide();
                    }));
                    box(painter, property, x + label + bar + gap, y, w - label - bar - gap, row, property.get.get());
                    if (focus != null && focus.key.equals(property.key)) {
                        offeredY = y + row;
                        focusY = y;
                    }
                } else {
                    String value = property.get.get(), picture = property.choices.isEmpty() || property.way != null ? null : pictured(value);
                    float icon = picture == null ? 0 : row;
                    if (picture != null) icon(painter, picture, x + label + inner, y, row);
                    box(painter, property, x + label + inner + icon, y, w - label - inner * 2 - icon, row, property.choices.isEmpty() || property.way != null ? value : named(value));
                    if (focus != null && focus.key.equals(property.key)) {
                        offeredY = y + row;
                        focusY = y;
                    }
                }
            }
            y += row + gap;
        }
        return y;
    }

    private void step(Property property, int direction) {
        if (!property.choices.isEmpty()) {
            // Before the first one goes nothing, which is also where an unknown name starts from.
            int at = 0;
            for (int i = 0; i < property.choices.size(); i++) if (property.choices.get(i).equalsIgnoreCase(property.get.get().strip())) at = i + 1;
            int next = Math.floorMod(at + direction, property.choices.size() + 1);
            editor.change(() -> property.set.test(next == 0 ? "" : property.choices.get(next - 1)));
            return;
        }
        editor.change(() -> property.set.test(number(Float.parseFloat(property.get.get()) + property.step * direction)));
    }

    // ---- Lines over the scene ----

    private final List<UiPainter.Line> lines = new ArrayList<>();

    private void overlay(UiPainter painter) {
        lines.clear();
        if (stage != null) return;
        if (build.on) build.lines();
        if (solids) for (BoxCollider collider : editor.scene().all(BoxCollider.class)) wire(corners(collider.box()), GuiColors.alpha(GuiColors.GOLD, 0x90));
        if (solids) for (Entity zone : editor.scene().entities()) zones(zone, 0x90);
        Entity entity = editor.selected();
        for (EditorHost.Outline part : host.outlines(editor.scene())) {
            wire(corners(part.box()), GuiColors.alpha(part.color(), part.entity() == entity ? 0xFF : 0xA0));
            Vector3f on = camera.project(new Vector3f(part.box().centerX(), part.box().minY(), part.box().centerZ()), width, height);
            // Over the button of the entity, which is in the same place.
            if (on != null && visible(on)) painter.text(part.name(), on.x - 60 * unit, on.y - 22 * unit, 120 * unit, 9 * unit, TEXT * unit, part.color(), false, 1, 1);
        }
        if (entity == null) {
            flush(painter);
            return;
        }
        logic(entity);
        BoxCollider collider = entity.get(BoxCollider.class);
        if (collider != null) wire(corners(collider.box()), GuiColors.GOLD);
        Box size = host.size(entity);
        if (size != null) wire(corners(size), GuiColors.RED);
        for (Entity each : editor.selection()) {
            BakedMesh mesh = mesh(each);
            if (mesh == null) continue;
            Vector3f[] corners = corners(new Box(mesh.min.x, mesh.min.y, mesh.min.z, mesh.max.x, mesh.max.y, mesh.max.z));
            Matrix4f world = each.worldMatrix();
            for (Vector3f corner : corners) world.transformPosition(corner);
            wire(corners, GuiColors.YELLOW);
        }
        Vector3f base = SceneEditor.position(entity), from = camera.project(base, width, height);
        flush(painter);
        signals.marks(painter);
        if (from == null) return;
        int over = dragged != null ? handle : overScene() && placing == null ? handleAt(entity) : NONE;
        for (int i = 0; i < 3; i++) {
            Vector3f to = camera.project(new Vector3f(base).fma(handleLength(), AXES[i]), width, height);
            if (to == null) continue;
            int color = over == i ? GuiColors.WHITE : AXIS_COLORS[i];
            float thick = Math.max(2, 4 * unit), tip = Math.max(6, 14 * unit);
            segment(from, to, thick, color);
            flush(painter);
            if (visible(to)) painter.rect(to.x - tip / 2, to.y - tip / 2, tip, tip, 0, color);
        }
        float centre = Math.max(8, 18 * unit);
        if (visible(from)) painter.rect(from.x - centre / 2, from.y - centre / 2, centre, centre, 0, over == PLANE ? GuiColors.WHITE : GuiColors.YELLOW);
    }

    private void zones(Entity entity, int alpha) {
        for (Component component : entity.components()) {
            if (component instanceof Zone zone) wire(corners(zone.box()), GuiColors.alpha(zone instanceof Hazard || zone instanceof Liquid liquid && liquid.lava ? GuiColors.RED : GuiColors.AQUA, alpha));
            if (component instanceof Pushable box) {
                Vector3f at = SceneEditor.position(entity);
                wire(corners(Box.centered(at.x, at.y, at.z, Math.max(0, box.width), Math.max(0, box.height), Math.max(0, box.width))), GuiColors.alpha(GuiColors.GOLD, alpha));
            }
        }
    }

    /** The zones of the selected entity, where it goes if it moves, and a line to everything it talks with. */
    private void logic(Entity entity) {
        zones(entity, 0xFF);
        Vector3f base = SceneEditor.position(entity);
        for (Component component : entity.components()) {
            if (component instanceof Push push) arrow(push, push.pushX, push.pushY, push.pushZ);
            if (component instanceof Liquid liquid) arrow(liquid, liquid.currentX, liquid.currentY, liquid.currentZ);
        }
        Mover mover = entity.get(Mover.class);
        if (mover != null) {
            Vector3f move = new Vector3f(mover.moveX, mover.moveY, mover.moveZ);
            link(base, new Vector3f(base).add(move), GuiColors.WHITE);
            BoxCollider box = entity.get(BoxCollider.class);
            if (box != null) {
                Box goal = box.turns() ? box.box().turn((float) Math.toRadians(mover.turn), base.x, base.z) : box.box();
                wire(corners(goal.move(move.x, move.y, move.z)), GuiColors.alpha(GuiColors.WHITE, 0x90));
            }
        }
        Cutscene scene = entity.get(Cutscene.class);
        if (scene != null) CutsceneView.path(this, scene, new CutsceneTrack(scene));
        Teleporter teleporter = entity.get(Teleporter.class);
        if (teleporter != null && teleporter.target() != null) link(base, SceneEditor.position(teleporter.target()), GuiColors.WHITE);
        signals.lines(entity);
    }

    /** Where it takes whoever is in it: a quarter of a metre for each metre per second. */
    private void arrow(Zone zone, float x, float y, float z) {
        Vector3f to = new Vector3f(x, y, z);
        if (!(to.length() > 0.01f) || !Float.isFinite(to.length())) return;
        if (zone.followTurn) to.rotateY(Entity.yaw(zone.entity().worldMatrix()));
        Box box = zone.box();
        Vector3f from = new Vector3f(box.centerX(), (box.minY() + box.maxY()) / 2, box.centerZ()), tip = new Vector3f(from).fma(Math.min(0.25f, 10 / to.length()), to);
        link(from, tip, GuiColors.GREEN);
        Vector3f side = new Vector3f(to).normalize().cross(Math.abs(to.y) > 0.9f * to.length() ? AXES[0] : AXES[1]).normalize(0.18f), back = to.normalize(0.35f);
        for (int way = -1; way <= 1; way += 2) link(tip, new Vector3f(tip).sub(back).fma(way, side), GuiColors.GREEN);
    }

    void link(Vector3f from, Vector3f to, int color) {
        Vector3f a = camera.project(from, width, height), b = camera.project(to, width, height);
        if (a != null && b != null) segment(a, b, Math.max(1, 2 * unit), color);
    }

    private static Vector3f[] corners(Box box) {
        Vector3f[] out = new Vector3f[8];
        for (int i = 0; i < 8; i++) out[i] = box.corner(i);
        return out;
    }

    private void wire(Vector3f[] corners, int color) {
        Vector3f[] on = new Vector3f[8];
        for (int i = 0; i < 8; i++) on[i] = camera.project(corners[i], width, height);
        for (int i = 0; i < 8; i++) {
            for (int bit = 1; bit < 8; bit <<= 1) {
                if ((i & bit) == 0 && on[i] != null && on[i | bit] != null) segment(on[i], on[i | bit], Math.max(1, 2 * unit), color);
            }
        }
    }

    private boolean visible(Vector3f p) {
        return p.x >= side() && p.x < width - side() && p.y >= bar() && p.y < (film == null ? height : film.top());
    }

    /** Keeps the part of a line that is over the scene for the next {@link #flush}. */
    private void segment(Vector3f a, Vector3f b, float thick, int color) {
        float dx = b.x - a.x, dy = b.y - a.y, start = 0, end = 1, edge = thick / 2;
        float[] moves = {-dx, dx, -dy, dy}, room = {a.x - side() - edge, width - side() - edge - a.x, a.y - bar() - edge, height - edge - a.y};
        for (int i = 0; i < 4; i++) {
            if (moves[i] == 0) {
                if (room[i] < 0) return;
            } else if (moves[i] < 0) start = Math.max(start, room[i] / moves[i]);
            else end = Math.min(end, room[i] / moves[i]);
        }
        if (start < end) lines.add(new UiPainter.Line(a.x + dx * start, a.y + dy * start, a.x + dx * end, a.y + dy * end, thick, color));
    }

    /** One call for all the lines: hundreds of loose ones made every frame slow. */
    private void flush(UiPainter painter) {
        if (!lines.isEmpty()) painter.lines(List.copyOf(lines), side(), bar(), width - side() * 2, height - bar());
        lines.clear();
    }
}
