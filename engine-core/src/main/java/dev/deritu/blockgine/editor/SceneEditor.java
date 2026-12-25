package dev.deritu.blockgine.editor;

import dev.deritu.blockgine.logic.LevelLogic;
import dev.deritu.blockgine.logic.SignalUser;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.scene.Blueprint;
import dev.deritu.blockgine.scene.Blueprints;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Part;
import dev.deritu.blockgine.scene.Placed;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** The scene being edited: what is selected, every change and how to go back. It draws nothing. */
public final class SceneEditor {
    private static final int MAX_UNDO = 100;

    /** {@code blueprints} are those that it was made with, and {@code everywhere} what was renamed in the whole game until then. */
    private record Moment(SceneSerializer.Snapshot scene, List<Integer> selected, Blueprints blueprints, List<Map<String, String>> everywhere) {}

    private final SceneSerializer serializer;
    private final Deque<Moment> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private Scene scene;
    /** The ids of what is selected. The last one has the handles. */
    private final Set<Integer> selected = new LinkedHashSet<>();
    private int revision;
    private SceneSerializer.Snapshot saved;
    private int checked = -1;
    private boolean unsaved;

    private Blueprints blueprints;
    /** The signals that got another name in all the files of the game, one step after the other. */
    private List<Map<String, String>> everywhere = List.of();
    /** What could not be placed the last time that the scene was read. */
    private final List<Blueprints.Missing> missing = new ArrayList<>();

    public SceneEditor(SceneSerializer serializer, String json) {
        this(serializer, json, new Blueprints(serializer));
    }

    public SceneEditor(SceneSerializer serializer, String json, Blueprints blueprints) {
        this.serializer = serializer;
        this.blueprints = blueprints;
        scene = serializer.read(blueprints.edit(json, missing));
        saved = serializer.snapshot(scene);
    }

    // ---- Blueprints ----

    public Blueprints blueprints() {
        return blueprints;
    }

    /** What could not be placed, and why. */
    public List<Blueprints.Missing> missing() {
        return List.copyOf(missing);
    }

    /** The files of the blueprints have changed: from now on everything that is placed is as in them, also what is undone later. */
    public void blueprints(Blueprints now) {
        if (now == blueprints) return;
        boolean clean = !unsaved();
        missing.clear();
        scene = now.moved(scene, blueprints, missing);
        blueprints = now;
        saved = clean ? serializer.snapshot(scene) : null;
        checked = -1;
        revision++;
    }

    /** The scene as it goes to its file. */
    public String text() {
        return blueprints.collapse(serializer.write(scene));
    }

    /** The object to choose when somebody points at one: the whole placed one before any of its parts. */
    public Entity whole(Entity entity) {
        Part part = entity == null ? null : entity.get(Part.class);
        Entity owner = part == null ? null : part.owner();
        if (owner == null) return entity;
        for (Entity other : selection()) if (other == owner || other.get(Part.class) instanceof Part one && one.owner() == owner) return entity;
        return owner;
    }

    /** Whether something is not as in its blueprint. */
    public boolean different(Entity entity) {
        return Blueprints.tied(entity) && blueprints.different(entity);
    }

    /** What the selected object has is again what its blueprint says. */
    public void restore() {
        Entity entity = selected();
        if (entity != null && Blueprints.tied(entity)) change(() -> scene = blueprints.restored(scene, entity.id()));
    }

    /** The placed ones that are selected are from now on only objects. */
    public void loosen() {
        List<Entity> all = selection().stream().filter(entity -> entity.get(Placed.class) != null).toList();
        if (!all.isEmpty()) change(() -> all.forEach(blueprints::loosen));
    }

    /** Whether the selection can be a blueprint: no part of another one, unless it is there with all of it. */
    public boolean makes() {
        return !selection().isEmpty() && roots().stream().noneMatch(entity -> entity.get(Part.class) != null || entity.get(Blueprint.class) != null);
    }

    /**
     * Makes a blueprint of what is selected, which becomes the first placed one. {@code writer} gets the text of the blueprint, and gives the
     * blueprints with it. If it fails nothing has changed.
     */
    public void make(String name, java.util.function.Function<String, Blueprints> writer) {
        if (!makes()) return;
        Scene before = scene;
        Moment moment = now();
        try {
            // Several things need one to hang from, and one that is placed already is not itself another one.
            if (roots().size() > 1 || roots().getFirst().get(Placed.class) != null) {
                group(scene);
                roots().getFirst().name = name;
            }
            Entity root = roots().getFirst();
            Blueprints.Made made = blueprints.make(serializer.write(scene), root.id(), name);
            Blueprints with = writer.apply(made.blueprint());
            Scene next = serializer.read(with.edit(made.level(), new ArrayList<>()));
            scene = next;
            blueprints = with;
            select(scene.entity(root.id()));
        } catch (RuntimeException e) {
            scene = before == scene ? serializer.read(moment.scene) : before;
            selected.clear();
            selected.addAll(moment.selected);
            revision++;
            throw e;
        }
        remember(moment);
    }

    public Scene scene() {
        return scene;
    }

    /** Goes up each time the scene or the selection changes. */
    public int revision() {
        return revision;
    }

    /** The selected entity, or null. With several, the last one. */
    public Entity selected() {
        List<Entity> all = selection();
        return all.isEmpty() ? null : all.getLast();
    }

    public List<Entity> selection() {
        return selected.stream().map(id -> scene.entity(id)).filter(Objects::nonNull).toList();
    }

    /** The selected ones that do not hang from another that is selected too: what happens to these reaches them all. */
    public List<Entity> roots() {
        return selection().stream().filter(entity -> !chosen(entity.parent())).toList();
    }

    /** True if it is selected, or hangs from something that is. */
    public boolean chosen(Entity entity) {
        for (Entity e = entity; e != null; e = e.parent()) if (selected.contains(e.id())) return true;
        return false;
    }

    public void select(Entity entity) {
        selectAll(entity == null ? List.of() : List.of(entity));
    }

    public void selectAll(Collection<Entity> entities) {
        List<Integer> ids = entities.stream().map(Entity::id).toList();
        if (ids.equals(List.copyOf(selected))) return;
        selected.clear();
        selected.addAll(ids);
        revision++;
    }

    /** Adds an entity to the selection, or takes it out. */
    public void toggle(Entity entity) {
        if (!selected.remove(entity.id())) selected.add(entity.id());
        revision++;
    }

    /** Every change goes through here, so that it can be undone. */
    public void change(Runnable change) {
        Moment before = now();
        change.run();
        remember(before);
    }

    /** The start of a change that lasts several frames, such as a drag. */
    public Object begin() {
        return now();
    }

    /** Ends what {@link #begin} started. If nothing changed there is nothing to undo. */
    public void end(Object begun) {
        remember((Moment) begun);
    }

    /** Something moved during a drag. */
    public void touch() {
        revision++;
    }

    private Moment now() {
        return new Moment(serializer.snapshot(scene), List.copyOf(selected), blueprints, everywhere);
    }

    private void remember(Moment before) {
        revision++;
        if (before.scene.same(serializer.snapshot(scene))) return;
        undo.push(before);
        if (undo.size() > MAX_UNDO) undo.removeLast();
        redo.clear();
    }

    public boolean undo() {
        return travel(undo, redo);
    }

    public boolean redo() {
        return travel(redo, undo);
    }

    /** Whether there is something to undo. */
    public boolean undoes() {
        return !undo.isEmpty();
    }

    public boolean redoes() {
        return !redo.isEmpty();
    }

    private boolean travel(Deque<Moment> from, Deque<Moment> to) {
        if (from.isEmpty()) return false;
        to.push(now());
        Moment moment = from.pop();
        scene = serializer.read(moment.scene);
        missing.clear();
        for (Map<String, String> names : between(everywhere, moment.everywhere)) blueprints = blueprints.renamed(names);
        everywhere = moment.everywhere;
        // The files of the blueprints stay as they are now.
        if (moment.blueprints != blueprints) scene = blueprints.moved(scene, moment.blueprints, missing);
        else if (!scene.all(Placed.class).isEmpty()) for (Placed placed : scene.all(Placed.class)) if (blueprints.wrong(placed.blueprint) instanceof String why) missing.add(new Blueprints.Missing(placed.entity().id(), why));
        selected.clear();
        selected.addAll(moment.selected);
        revision++;
        return true;
    }

    // ---- Names of signals ----

    /** What {@link #rename} did in the whole game. It gets shorter with an undo, and then the files have to get their names back: {@link #between}. */
    public List<Map<String, String>> everywhere() {
        return everywhere;
    }

    /** The steps that take the files of the game from some names to others. */
    public static List<Map<String, String>> between(List<Map<String, String>> from, List<Map<String, String>> to) {
        int same = 0;
        while (same < Math.min(from.size(), to.size()) && from.get(same).equals(to.get(same))) same++;
        List<Map<String, String>> steps = new ArrayList<>();
        for (int i = from.size() - 1; i >= same; i--) from.get(i).forEach((old, now) -> steps.add(Map.of(now.toLowerCase(java.util.Locale.ROOT), old)));
        steps.addAll(to.subList(same, to.size()));
        return steps;
    }

    /**
     * Gives another name to a signal in all that uses it, as one step. {@code from} is in small letters. With {@code everywhere} the blueprints get it too, and
     * whoever keeps the files of the game has to do the same in them, now and after each undo. The new name must be of no other signal, or nobody could go back.
     */
    public void rename(String from, String to, boolean everywhere) {
        boolean clean = !unsaved();
        Map<String, String> names = Map.of(from, to);
        Moment before = now();
        for (Entity entity : scene.entities()) for (Component component : entity.components()) {
            if (component instanceof SignalUser user) SignalUser.rename(user, names);
            if (component instanceof Blueprint about) about.shared = SignalUser.renamed(about.shared, names);
        }
        if (everywhere) {
            List<Map<String, String>> all = new ArrayList<>(this.everywhere);
            all.add(names);
            this.everywhere = List.copyOf(all);
            blueprints = blueprints.renamed(names);
        }
        remember(before);
        if (!everywhere) return;
        // The file of the level gets the name at once, as all the others.
        saved = clean ? serializer.snapshot(scene) : null;
        checked = -1;
    }

    /** Changes the whole scene. It can be undone too. */
    public void replace(String json) {
        List<Blueprints.Missing> without = new ArrayList<>();
        Scene other = serializer.read(blueprints.edit(json, without));
        change(() -> {
            missing.clear();
            missing.addAll(without);
            scene = other;
            selected.clear();
        });
    }

    /** Returns false if something stayed: a part goes with its blueprint, and a blueprint needs its first object. */
    public boolean delete() {
        List<Entity> all = roots(), free = all.stream().filter(entity -> entity.get(Part.class) == null && entity.get(Blueprint.class) == null).toList();
        if (!free.isEmpty()) change(() -> free.forEach(Entity::remove));
        return free.size() == all.size();
    }

    /** Copies what is selected, with everything that hangs from it, and selects the copies. A blueprint has only one first object. */
    public void duplicate(float offset) {
        List<Entity> all = roots().stream().filter(entity -> entity.get(Blueprint.class) == null).toList();
        if (all.isEmpty()) return;
        change(() -> {
            selected.clear();
            Map<Entity, Entity> copies = new LinkedHashMap<>();
            for (Entity entity : all) {
                Entity copy = copy(entity, entity.parent(), copies);
                copy.transform.position.x += offset;
                selected.add(copy.id());
            }
            Blueprints.copied(copies);
        });
    }

    /** Hangs what is selected from a new entity in the middle, and selects it. False if something of it cannot hang from another. */
    public boolean group() {
        List<Entity> all = roots();
        if (all.isEmpty()) return true;
        if (all.stream().anyMatch(entity -> entity.get(Part.class) != null || entity.get(Blueprint.class) != null)) return false;
        change(() -> group(scene));
        return true;
    }

    private void group(Scene scene) {
        List<Entity> all = roots();
        Vector3f middle = new Vector3f();
        float floor = Float.POSITIVE_INFINITY;
        for (Entity entity : all) {
            Vector3f at = position(entity);
            middle.add(at.x / all.size(), 0, at.z / all.size());
            floor = Math.min(floor, at.y);
        }
        Entity group = scene.create("group");
        group.transform.position.set(middle.x, floor, middle.z);
        for (Entity entity : all) hang(entity, group);
        select(group);
    }

    /** What is selected as a scene with a single root, to put it somewhere else, or null if nothing is. Its height over the floor is kept. */
    public String pack() {
        Scene out = packed();
        return out == null ? null : serializer.write(out);
    }

    /** The same for a file that knows nothing of the blueprints of this game. */
    public String packLoose() {
        Scene out = packed();
        if (out == null) return null;
        for (boolean more = true; more; ) {
            List<Placed> all = out.all(Placed.class);
            more = !all.isEmpty();
            for (Placed placed : all) blueprints.loosen(placed.entity());
        }
        for (Blueprint about : out.all(Blueprint.class)) about.entity().remove(about);
        return serializer.write(out);
    }

    private Scene packed() {
        List<Entity> all = roots();
        if (all.isEmpty()) return null;
        Scene out = new Scene();
        out.scoped(scene.scoped());
        Map<Entity, Entity> copies = new LinkedHashMap<>();
        if (all.size() == 1) {
            Entity from = all.getFirst(), to = out.create(from.name);
            settle(to, from.worldMatrix());
            to.transform.position.x = to.transform.position.z = 0;
            contents(from, to, copies);
            Blueprints.copied(copies);
            return out;
        }
        Vector3f middle = new Vector3f();
        for (Entity entity : all) middle.add(position(entity).div(all.size()));
        Entity group = out.create("group");
        for (Entity entity : all) {
            Entity to = out.create(entity.name);
            to.parent(group);
            settle(to, entity.worldMatrix());
            to.transform.position.sub(middle.x, 0, middle.z);
            contents(entity, to, copies);
        }
        Blueprints.copied(copies);
        return out;
    }

    /** Puts what {@link #pack} made into an entity that already has its place. Signals that only the piece uses get another name if the scene has them already. */
    public static void unpack(SceneSerializer serializer, Scene piece, Entity into) {
        unpack(serializer, piece, into, name -> Set.of());
    }

    /** {@code shared} gives the signals of a blueprint that keep their name in every copy. */
    public static void unpack(SceneSerializer serializer, Scene piece, Entity into, java.util.function.Function<String, Set<String>> shared) {
        Entity root = root(piece);
        Set<String> used = new HashSet<>();
        for (Entity entity : into.scene().entities()) for (Component component : entity.components()) {
            if (!(component instanceof SignalUser user)) continue;
            used.addAll(SignalUser.sent(user));
            used.addAll(SignalUser.heard(user));
        }
        into.transform.position.add(root.transform.position);
        into.transform.rotation.set(root.transform.rotation);
        into.transform.scale.set(root.transform.scale);
        Map<Entity, Entity> copies = new LinkedHashMap<>();
        contents(serializer, root, into, copies);
        if (piece.scoped()) into.scene().scoped(true);
        Blueprints.copied(copies);
        List<SignalUser> users = new ArrayList<>();
        for (Entity entity : copies.values()) for (Component component : entity.components()) if (component instanceof SignalUser user) users.add(user);
        Set<String> own = new TreeSet<>(), heard = new HashSet<>();
        for (SignalUser user : users) {
            own.addAll(SignalUser.sent(user));
            heard.addAll(SignalUser.heard(user));
        }
        own.retainAll(heard);
        own.remove(LevelLogic.START);
        for (Entity entity : copies.values()) if (entity.get(Placed.class) instanceof Placed placed) own.removeAll(shared.apply(placed.blueprint));
        Map<String, String> names = new HashMap<>();
        Set<String> taken = new HashSet<>(used);
        taken.addAll(own);
        for (String name : own) {
            if (!used.contains(name)) continue;
            String base = name.replaceAll("\\s*@?\\d+$", "");
            int number = into.id();
            while (taken.contains((base + " " + number).strip())) number++;
            names.put(name, (base + " " + number).strip());
            taken.add((base + " " + number).strip());
        }
        if (!names.isEmpty()) users.forEach(user -> SignalUser.rename(user, names));
    }

    /** The only entity of a piece that hangs from nothing. */
    public static Entity root(Scene piece) {
        List<Entity> roots = piece.entities().stream().filter(entity -> entity.parent() == null).toList();
        if (roots.size() != 1) throw new IllegalArgumentException("A piece needs exactly one object that the others hang from");
        return roots.getFirst();
    }

    private static void settle(Entity entity, Matrix4f world) {
        world.getTranslation(entity.transform.position);
        world.getUnnormalizedRotation(entity.transform.rotation);
        world.getScale(entity.transform.scale);
    }

    private void contents(Entity from, Entity to, Map<Entity, Entity> copies) {
        contents(serializer, from, to, copies);
    }

    private static void contents(SceneSerializer serializer, Entity from, Entity to, Map<Entity, Entity> copies) {
        copies.put(from, to);
        // Outside of its file it is one object more.
        for (Component component : from.components()) if (!(component instanceof Blueprint)) to.add(serializer.copy(component));
        for (Entity child : from.scene().entities().stream().filter(e -> e.parent() == from).toList()) {
            Entity made = to.scene().create(child.name);
            made.transform.position.set(child.transform.position);
            made.transform.rotation.set(child.transform.rotation);
            made.transform.scale.set(child.transform.scale);
            made.parent(to);
            contents(serializer, child, made, copies);
        }
    }

    /** Hangs an entity from another, or from nothing, without moving it. Returns false if it cannot. */
    public static boolean hang(Entity entity, Entity parent) {
        if (entity.get(Part.class) != null || entity.get(Blueprint.class) != null) return false;
        for (Entity e = parent; e != null; e = e.parent()) if (e == entity) return false;
        Matrix4f local = entity.worldMatrix();
        if (parent != null) local = parent.worldMatrix().invert().mul(local);
        if (!local.isFinite()) return false;
        entity.parent(parent);
        local.getTranslation(entity.transform.position);
        local.getUnnormalizedRotation(entity.transform.rotation);
        local.getScale(entity.transform.scale);
        return true;
    }

    /** Turns what is selected around the vertical. Several turn together, around the last one. */
    public void turn(float radians) {
        List<Entity> all = roots();
        if (all.isEmpty()) return;
        change(() -> {
            Vector3f pivot = position(selected());
            for (Entity entity : all) {
                if (all.size() > 1) moveTo(entity, position(entity).sub(pivot).rotateY(radians).add(pivot));
                entity.transform.rotation.rotateLocalY(radians);
            }
        });
    }

    private Entity copy(Entity from, Entity parent, Map<Entity, Entity> copies) {
        Entity to = scene.create(from.name);
        to.transform.position.set(from.transform.position);
        to.transform.rotation.set(from.transform.rotation);
        to.transform.scale.set(from.transform.scale);
        to.parent(parent);
        contents(from, to, copies);
        return to;
    }

    public static Vector3f position(Entity entity) {
        return entity.worldMatrix().getTranslation(new Vector3f());
    }

    /** Moves an entity to a point of the world, whatever it hangs from. */
    public static void moveTo(Entity entity, Vector3f world) {
        Vector3f local = new Vector3f(world);
        if (entity.parent() != null) entity.parent().worldMatrix().invert().transformPosition(local);
        // Under a parent squashed to nothing there is no answer.
        if (local.isFinite()) entity.transform.position.set(local);
    }

    public boolean unsaved() {
        if (checked != revision) {
            checked = revision;
            unsaved = saved == null || !saved.same(serializer.snapshot(scene));
        }
        return unsaved;
    }

    /** Writes the scene. It only counts as saved if the writer does not fail. */
    public void save(Consumer<String> writer) {
        writer.accept(text());
        saved = serializer.snapshot(scene);
        checked = -1;
    }

    /** The writer failed after all. */
    public void notSaved() {
        saved = null;
        checked = -1;
    }

    /** Distance along the ray to the first triangle of the mesh, or infinity. */
    public static float hit(BakedMesh mesh, Matrix4f world, Vector3f origin, Vector3f direction) {
        if (Math.abs(world.determinant()) < 1e-9f) return Float.POSITIVE_INFINITY;
        Matrix4f inverse = world.invert(new Matrix4f());
        Vector3f o = inverse.transformPosition(new Vector3f(origin)), d = inverse.transformDirection(new Vector3f(direction));
        if (!touches(mesh.min, mesh.max, o, d)) return Float.POSITIVE_INFINITY;
        float best = Float.POSITIVE_INFINITY;
        Vector3f a = new Vector3f(), b = new Vector3f(), c = new Vector3f();
        for (int i = 0; i < mesh.indices.length; i += 3) {
            corner(mesh, i, a);
            corner(mesh, i + 1, b);
            corner(mesh, i + 2, c);
            best = Math.min(best, triangle(o, d, a, b.sub(a), c.sub(a)));
        }
        return best;
    }

    private static void corner(BakedMesh mesh, int index, Vector3f out) {
        int at = mesh.indices[index] * BakedMesh.STRIDE;
        out.set(mesh.rest[at], mesh.rest[at + 1], mesh.rest[at + 2]);
    }

    private static boolean touches(Vector3f min, Vector3f max, Vector3f o, Vector3f d) {
        float near = 0, far = Float.POSITIVE_INFINITY;
        for (int axis = 0; axis < 3; axis++) {
            float from = o.get(axis), way = d.get(axis);
            if (Math.abs(way) < 1e-9f) {
                if (from < min.get(axis) || from > max.get(axis)) return false;
                continue;
            }
            float t0 = (min.get(axis) - from) / way, t1 = (max.get(axis) - from) / way;
            near = Math.max(near, Math.min(t0, t1));
            far = Math.min(far, Math.max(t0, t1));
        }
        return near <= far;
    }

    /** Möller and Trumbore, for both sides of the triangle. The edges start at {@code a}. */
    private static float triangle(Vector3f o, Vector3f d, Vector3f a, Vector3f ab, Vector3f ac) {
        Vector3f p = d.cross(ac, new Vector3f());
        float det = ab.dot(p);
        if (Math.abs(det) < 1e-12f) return Float.POSITIVE_INFINITY;
        Vector3f s = new Vector3f(o).sub(a);
        float u = s.dot(p) / det;
        if (u < 0 || u > 1) return Float.POSITIVE_INFINITY;
        Vector3f q = s.cross(ab);
        float v = d.dot(q) / det, t = ac.dot(q) / det;
        return v < 0 || u + v > 1 || t < 0 ? Float.POSITIVE_INFINITY : t;
    }

    /** How far along an axis is the point closest to a ray. NaN when they are parallel. */
    public static float along(Vector3f base, Vector3f axis, Vector3f origin, Vector3f direction) {
        float mix = axis.dot(direction), det = 1 - mix * mix;
        if (det < 1e-4f) return Float.NaN;
        Vector3f w = new Vector3f(origin).sub(base);
        return (w.dot(axis) - mix * w.dot(direction)) / det;
    }
}
