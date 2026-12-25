package dev.deritu.blockgine.scene;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.deritu.blockgine.logic.Counter;
import dev.deritu.blockgine.logic.Cutscene;
import dev.deritu.blockgine.logic.Hazard;
import dev.deritu.blockgine.logic.Liquid;
import dev.deritu.blockgine.logic.Message;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.ParticleEmitter;
import dev.deritu.blockgine.logic.Push;
import dev.deritu.blockgine.logic.Pushable;
import dev.deritu.blockgine.logic.Relay;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.logic.Sky;
import dev.deritu.blockgine.logic.SkyChange;
import dev.deritu.blockgine.logic.SoundEmitter;
import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.Tasks;
import dev.deritu.blockgine.logic.Teleporter;
import dev.deritu.blockgine.logic.Timer;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.plugin.Meter;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;

/** Scenes as JSON. Only component types registered here can be read, so a file can never create other classes. */
public final class SceneSerializer {
    private static final int FORMAT = 1;
    private static final int MAX_ENTITIES = 50_000, MAX_CLIMB = 200_000;
    private static final float MAX_VALUE = 1_000_000;
    private static final List<Class<?>> BLUEPRINTS = List.of(Blueprint.class, Placed.class, Part.class);
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private final Map<Meter, Gson> contained = new HashMap<>();
    private final Map<String, Class<? extends Component>> types = new HashMap<>();
    private final Map<Class<?>, String> names = new HashMap<>();
    /** By the class, see {@link #later(Class)}. Scenes are read and written on several threads. */
    private final Map<Class<?>, JsonObject> later = new ConcurrentHashMap<>();
    private UnaryOperator<String> models = UnaryOperator.identity();

    /** Knows the components of the engine. A game adds its own. */
    public SceneSerializer() {
        register("model", ModelRenderer.class).register("collider", BoxCollider.class).register("light", PointLight.class).register("blocks", BlockGrid.class)
                .register("trigger", Trigger.class).register("mover", Mover.class).register("hazard", Hazard.class).register("relay", Relay.class).register("message", Message.class)
                .register("particles", ParticleEmitter.class).register("sound", SoundEmitter.class)
                .register("timer", Timer.class).register("counter", Counter.class).register("teleporter", Teleporter.class).register("liquid", Liquid.class).register("push", Push.class).register("pushable", Pushable.class).register("script", Script.class).register("cutscene", Cutscene.class).register("talker", Talker.class).register("tasks", Tasks.class)
                .register("sky", Sky.class).register("sky change", SkyChange.class)
                .register("blueprint", Blueprint.class).register("placed", Placed.class).register("part", Part.class);
    }

    public SceneSerializer register(String name, Class<? extends Component> type) {
        types.put(name, type);
        // The first name stays, so nobody can change how the scenes of the game are saved.
        names.putIfAbsent(type, name);
        return this;
    }

    /** Gives the model that a scene names, for those that have changed their name since it was saved. */
    public SceneSerializer models(UnaryOperator<String> now) {
        models = now;
        return this;
    }

    /** The names of every component that somebody may add, in alphabetical order. Those of the blueprints come and go by themselves. */
    public List<String> types() {
        return types.keySet().stream().filter(name -> !BLUEPRINTS.contains(types.get(name))).sorted().toList();
    }

    public String type(Component component) {
        return names.get(component.getClass());
    }

    /** A component with its default values. */
    public Component create(String type) {
        return made(new JsonObject(), types.get(type));
    }

    public Component copy(Component component) {
        if (component instanceof BlockGrid grid) {
            BlockGrid copy = new BlockGrid();
            copy.restore(grid.freeze());
            copy.swimAndClimb = grid.swimAndClimb;
            return copy;
        }
        return made(tree(component), component.getClass());
    }

    /** The one for a class of a contained plugin only opens classes of its own. */
    private Gson gson(Class<?> type) {
        Meter meter = Meter.of(type);
        return meter == null ? gson : contained.computeIfAbsent(meter, m -> m.only(new GsonBuilder()).create());
    }

    private <T extends Component> T made(JsonElement json, Class<T> type) {
        return Meter.get(type, () -> gson(type).fromJson(json, type));
    }

    /** What the fields that came {@link Later} say in a new one. */
    private JsonObject later(Class<?> type) {
        JsonObject usual = new JsonObject();
        for (Field field : type.getFields()) {
            if (!field.isAnnotationPresent(Later.class)) continue;
            if (usual.isEmpty()) usual = gson.toJsonTree(made(new JsonObject(), type.asSubclass(Component.class))).getAsJsonObject();
        }
        if (!usual.isEmpty()) for (Field field : type.getFields()) if (!field.isAnnotationPresent(Later.class)) usual.remove(field.getName());
        return usual;
    }

    /** The fields of a component. When the code of a plugin fails they are lost, but not the scene. */
    private JsonElement tree(Component component) {
        return Component.safely(component, () -> {
            component.saving();
            JsonElement tree = gson(component.getClass()).toJsonTree(component);
            JsonObject usual = later.computeIfAbsent(component.getClass(), this::later);
            for (Map.Entry<String, JsonElement> field : usual.entrySet()) {
                if (field.getValue().equals(tree.getAsJsonObject().get(field.getKey()))) tree.getAsJsonObject().remove(field.getKey());
            }
            return tree;
        }, new JsonObject());
    }

    public String write(Scene scene) {
        return write(scene, null);
    }

    /** A scene as text, but for its grids of blocks, which are too large to be written after each change. */
    public record Snapshot(String text, List<BlockGrid.Frozen> grids) {
        public boolean same(Snapshot o) {
            if (!text.equals(o.text) || grids.size() != o.grids.size()) return false;
            for (int i = 0; i < grids.size(); i++) if (!grids.get(i).same(o.grids.get(i))) return false;
            return true;
        }
    }

    /** It costs little: the grids share with it all that does not change later. */
    public Snapshot snapshot(Scene scene) {
        List<BlockGrid.Frozen> grids = new ArrayList<>();
        return new Snapshot(write(scene, grids), grids);
    }

    /** The scene as it was then. */
    public Scene read(Snapshot from) {
        Scene scene = read(from.text);
        int next = 0;
        for (Entity entity : scene.entities()) for (Component component : entity.components()) if (component instanceof BlockGrid grid) grid.restore(from.grids.get(next++));
        return scene;
    }

    /** With {@code apart} the grids go there. */
    private String write(Scene scene, List<BlockGrid.Frozen> apart) {
        JsonObject root = new JsonObject();
        root.addProperty("format", FORMAT);
        if (scene.scoped()) root.addProperty("scoped", true);
        JsonArray entities = new JsonArray();
        for (Entity entity : scene.entities()) entities.add(saved(entity, apart));
        root.add("entities", entities);
        return gson.toJson(root);
    }

    JsonObject saved(Entity entity, List<BlockGrid.Frozen> apart) {
        JsonObject out = new JsonObject();
        out.addProperty("id", entity.id());
        out.addProperty("name", entity.name);
        if (entity.parent() != null) out.addProperty("parent", entity.parent().id());
        Transform t = entity.transform;
        out.add("position", gson.toJsonTree(new float[] {t.position.x, t.position.y, t.position.z}));
        out.add("rotation", gson.toJsonTree(new float[] {t.rotation.x, t.rotation.y, t.rotation.z, t.rotation.w}));
        out.add("scale", gson.toJsonTree(new float[] {t.scale.x, t.scale.y, t.scale.z}));
        JsonArray components = new JsonArray();
        for (Component component : entity.components()) {
            if (apart != null && component instanceof BlockGrid grid) {
                apart.add(grid.freeze());
                JsonObject saved = new JsonObject();
                saved.addProperty("type", type(component));
                saved.add("data", new JsonObject());
                components.add(saved);
            } else {
                components.add(saved(component));
            }
        }
        out.add("components", components);
        return out;
    }

    /** A component as it is in a file, with its type. */
    JsonObject saved(Component component) {
        String type = names.get(component.getClass());
        if (type == null) throw new IllegalStateException("Component not registered: " + component.getClass().getName());
        JsonObject saved = new JsonObject();
        saved.addProperty("type", type);
        saved.add("data", tree(component));
        return saved;
    }

    /** The class behind a name of a file, or null. */
    Class<? extends Component> type(String name) {
        return types.get(name);
    }

    String text(JsonObject root) {
        return gson.toJson(root);
    }

    /** What a file says of one entity, written as this class writes it. It throws what {@link #read} would. */
    JsonObject canonical(JsonObject in) {
        Scene scene = new Scene();
        Entity entity = scene.create(1, in.get("name").getAsString());
        fill(entity, in);
        return saved(entity, null);
    }

    /** Throws IllegalArgumentException if the text is not a valid scene, whatever is wrong with it. */
    public Scene read(String json) {
        try {
            return parse(json);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Damaged scene: " + e.getMessage(), e);
        }
    }

    /** A file may say anything, and a single number that is not one would spread through the whole game. */
    private static void check(Object component, String owner) {
        for (Field field : component.getClass().getFields()) {
            if (Modifier.isStatic(field.getModifiers()) || Modifier.isTransient(field.getModifiers())) continue;
            try {
                if (field.getType() == String.class && field.get(component) == null) field.set(component, "");
                if (field.getType() == float.class && !(Math.abs(field.getFloat(component)) <= MAX_VALUE)) throw new IllegalArgumentException(owner + " has no valid " + field.getName());
                Parts parts = field.getAnnotation(Parts.class);
                if (parts == null) continue;
                List<?> list = (List<?>) field.get(component);
                if (list != null && list.size() > parts.most()) throw new IllegalArgumentException(owner + " has too many " + field.getName());
                List<Object> whole = new ArrayList<>();
                if (list != null) for (Object part : list) if (parts.of().isInstance(part)) whole.add(part);
                for (Object part : whole) check(part, owner);
                field.set(component, whole);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    /** The place and the components that a file gives to an entity. */
    void fill(Entity entity, JsonObject in) {
        entity.transform.position.set(numbers(in, "position"));
        float[] r = numbers(in, "rotation");
        entity.transform.rotation.set(r[0], r[1], r[2], r[3]);
        entity.transform.scale.set(numbers(in, "scale"));
        for (JsonElement saved : in.getAsJsonArray("components")) entity.add(component(saved.getAsJsonObject(), entity.name));
    }

    private float[] numbers(JsonObject in, String field) {
        try {
            return gson.fromJson(in.get(field), float[].class);
        } catch (IllegalArgumentException e) {
            // Gson does not say why when one of them is null.
            throw new IllegalArgumentException("Damaged scene: " + field, e);
        }
    }

    Component component(JsonObject saved, String owner) {
        String name = saved.get("type").getAsString();
        Class<? extends Component> type = types.get(name);
        if (type == null) throw new UnknownComponentException(name);
        Component component = made(saved.get("data"), type);
        if (component == null) throw new IllegalArgumentException("Component without data: " + name);
        check(component, owner);
        // A damaged one is found now, not in the middle of a match.
        if (component instanceof BlockGrid grid) grid.sections();
        if (component instanceof Cutscene shown) shown.check(owner);
        if (component instanceof Talker talker) talker.check(owner);
        if (component instanceof Tasks tasks) tasks.check(owner);
        if (component instanceof ModelRenderer look) look.model = models.apply(look.model);
        return component;
    }

    /** Each matrix goes up to the root, so a long chain of a hostile file would take minutes. */
    private static int climb(Entity from, int climbed) {
        for (Entity e = from; e != null; e = e.parent()) if (++climbed > MAX_CLIMB) throw new IllegalArgumentException("The entities hang from too many others");
        return climbed;
    }

    private Scene parse(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        if (root.get("format").getAsInt() != FORMAT) throw new IllegalArgumentException("Unsupported scene format " + root.get("format"));
        if (root.getAsJsonArray("entities").size() > MAX_ENTITIES) throw new IllegalArgumentException("The scene has too many entities");
        Scene scene = new Scene();
        scene.scoped(root.has("scoped") && root.get("scoped").getAsBoolean());
        for (JsonElement element : root.getAsJsonArray("entities")) {
            JsonObject in = element.getAsJsonObject();
            Entity entity = scene.create(in.get("id").getAsInt(), in.get("name").getAsString());
            fill(entity, in);
        }
        int climbed = 0;
        for (JsonElement element : root.getAsJsonArray("entities")) {
            JsonObject in = element.getAsJsonObject();
            if (!in.has("parent")) continue;
            Entity parent = scene.entity(in.get("parent").getAsInt());
            if (parent == null) throw new IllegalArgumentException("Missing parent entity " + in.get("parent"));
            climbed = climb(parent, climbed);
            scene.entity(in.get("id").getAsInt()).parent(parent);
        }
        climbed = 0;
        for (Entity entity : scene.entities()) climbed = climb(entity.parent(), climbed);
        return scene;
    }
}
