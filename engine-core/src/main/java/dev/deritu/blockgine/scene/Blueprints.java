package dev.deritu.blockgine.scene;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.deritu.blockgine.logic.LevelLogic;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.logic.SignalUser;
import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.Teleporter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The blueprints of a game: groups of objects with a name, each one a scene in a file of its own, that are placed many times. The file
 * of a level only says where each one is and what is different in it, so what changes in a blueprint changes in every level.
 *
 * <p>A level is <b>expanded</b> when it is read. For a match that gives a scene like any other, where nothing says that there ever was a
 * blueprint, so the rules, the network and the saves know nothing of them. In the editor each part also has a {@link Part}, and {@link #collapse}
 * goes back to what is saved, comparing the parts with the ones of the blueprint.
 *
 * <p>The signals inside of one are private: {@code open} is {@code open @41} in the one with the number 41, unless it is in
 * {@link Blueprint#shared} or the game itself sends it. In the files, what belongs to a placed one is written with its number in the
 * blueprint after a slash, {@code open @/} for its own signals and {@code open @/5} for those of the one that is placed in it as 5, so
 * that it means the same in each copy.
 *
 * <p>One of these never changes. When a file does, another one is made, and {@link #moved} takes a scene from the old one to the new one.
 */
public final class Blueprints {
    /** How many may be one inside another. */
    public static final int MAX_DEPTH = 8;
    /** Parts of one, with everything placed in it, and letters that they and a level may take. */
    static final int MAX_PARTS = 4000;
    private static final long MAX_LETTERS = 4_000_000, MAX_LEVEL_LETTERS = 12_000_000;
    private static final int MAX_ENTITIES = 50_000;
    private static final Pattern PRIVATE = Pattern.compile("(.*) @(\\d{1,9}|/[\\d/]*)"), NUMBER = Pattern.compile("(\\s*)#(\\d{1,9}|/[\\d/]*)(\\s*)"), QUOTED = Pattern.compile("\"(\\s*#(?:\\d{1,9}|/[\\d/]*)\\s*)\"");

    private final SceneSerializer serializer;
    private final Function<String, String> source;
    private final Predicate<String> game;
    private final Map<String, Drawn> drawn = new HashMap<>();
    private final Map<String, String> wrong = new HashMap<>();

    /** One that was read. {@code parts} has them by their number, as they are in any placed one, and the root as the empty one. {@code placed} says which ones are in it by the same number, and {@code inside} has those in them too. */
    private record Drawn(Map<String, JsonObject> parts, Set<String> shared, Set<String> names, int depth, long letters, Set<String> inside, Map<String, String> placed, boolean unsure) {}

    /** What a scene could not have, and the object with it. */
    public record Missing(int entity, String text) {}

    /** {@code source} gives the text of a blueprint, or null if there is none. {@code game} says which signals are of the game itself. */
    public Blueprints(SceneSerializer serializer, Function<String, String> source, Predicate<String> game) {
        this.serializer = serializer;
        this.source = source;
        this.game = game;
    }

    /** Without any. */
    public Blueprints(SceneSerializer serializer) {
        this(serializer, name -> null, LevelLogic.START::equals);
    }

    /** The same with another text for one of them. */
    public Blueprints with(String name, String text) {
        return new Blueprints(serializer, other -> other.equals(name) ? text : source.apply(other), game);
    }

    /** Whether a level may have one placed. A false yes only costs time. */
    public static boolean in(String level) {
        return level.contains("\"placed\"");
    }

    // ---- The files ----

    private synchronized Drawn drawn(String name) {
        return drawn(name, new LinkedHashSet<>());
    }

    private Drawn drawn(String name, Set<String> above) {
        Drawn known = drawn.get(name);
        if (known != null) return known;
        if (wrong.containsKey(name)) throw new IllegalArgumentException(wrong.get(name));
        // Whoever is inside of itself has nothing wrong to remember until the first one ends.
        if (!above.add(name)) throw new IllegalArgumentException("The blueprint contains itself: " + name);
        try {
            if (above.size() > 8 * MAX_DEPTH) throw new IllegalArgumentException("Too many blueprints one inside another: " + name);
            String text = source.apply(name);
            if (text == null) throw new IllegalArgumentException("There is no blueprint with the name " + name);
            known = draw(name, text, above);
        } catch (IllegalArgumentException e) {
            wrong.put(name, String.valueOf(e.getMessage()));
            throw e;
        } catch (RuntimeException e) {
            String why = "Damaged blueprint: " + name;
            wrong.put(name, why);
            throw new IllegalArgumentException(why, e);
        } finally {
            above.remove(name);
        }
        drawn.put(name, known);
        return known;
    }

    /** What is wrong with a blueprint, or null. */
    public String wrong(String name) {
        try {
            drawn(name);
            return null;
        } catch (IllegalArgumentException e) {
            return String.valueOf(e.getMessage());
        }
    }

    /** Whether one has another one in it, at any depth, or is the same. */
    public boolean contains(String name, String other) {
        return name.equals(other) || wrong(name) == null && drawn(name).inside.contains(other);
    }

    /** Whether some script in it puts the name of a signal together, so that nobody knows which one it is and it cannot be private. */
    public boolean unsure(String name) {
        return wrong(name) == null && drawn(name).unsure;
    }

    private Drawn draw(String called, String text, Set<String> above) {
        JsonObject file = JsonParser.parseString(text).getAsJsonObject();
        if (file.get("format").getAsInt() != 1) throw new IllegalArgumentException("Unsupported scene format " + file.get("format"));
        Map<Integer, JsonObject> entities = new LinkedHashMap<>();
        Map<Integer, String> keys = new HashMap<>();
        Integer root = null;
        for (JsonElement element : file.getAsJsonArray("entities")) {
            JsonObject in = element.getAsJsonObject();
            int id = in.get("id").getAsInt();
            if (id <= 0 || entities.size() >= MAX_PARTS || entities.put(id, in) != null) throw new IllegalArgumentException("Damaged blueprint: too many parts, or two with the same number");
            if (!in.has("parent")) {
                if (root != null) throw new IllegalArgumentException("A blueprint needs exactly one object that the others hang from");
                root = id;
            }
            keys.put(id, in.has("parent") ? "" + id : "");
        }
        if (root == null) throw new IllegalArgumentException("A blueprint needs exactly one object that the others hang from");
        for (Map.Entry<Integer, JsonObject> each : entities.entrySet()) {
            Placed placed = placed(each.getValue());
            if (placed != null) placed.parts.forEach((key, id) -> keys.putIfAbsent(id, keys.get(each.getKey()) + "/" + key));
        }
        Map<String, JsonObject> parts = new LinkedHashMap<>();
        // The first one, wherever it is in the file.
        parts.put("", null);
        Set<String> shared = new TreeSet<>(), names = new TreeSet<>(), inside = new TreeSet<>();
        // Inside it is as in the file. What is of its own gets its mark at the end.
        UnaryOperator<String> own = mark -> mark.startsWith("/") ? mark : keys.containsKey(number(mark)) ? "/" + keys.get(number(mark)) : mark;
        Map<String, String> others = new HashMap<>();
        int depth = 1;
        long letters = 0;
        boolean unsure = false;
        for (Map.Entry<Integer, JsonObject> each : entities.entrySet()) {
            String key = keys.get(each.getKey());
            Placed placed = placed(each.getValue());
            if (placed != null && key.isEmpty()) throw new IllegalArgumentException("Damaged blueprint: it is only another one");
            JsonObject raw = each.getValue().deepCopy();
            if (placed != null) raw.add("components", new JsonArray());
            JsonObject entity = serializer.canonical(raw);
            entity.remove("id");
            if (!key.isEmpty()) entity.addProperty("parent", keys.getOrDefault(each.getValue().get("parent").getAsInt(), ""));
            if (placed == null) {
                JsonArray components = new JsonArray();
                for (JsonElement component : entity.getAsJsonArray("components")) {
                    JsonObject one = component.getAsJsonObject();
                    if (one.get("type").getAsString().equals("blueprint")) {
                        if (key.isEmpty()) shared.addAll(SignalUser.names(((Blueprint) serializer.component(one, "")).shared));
                    } else if (!one.get("type").getAsString().equals("part")) {
                        components.add(marked(one, own));
                    }
                }
                entity.add("components", components);
                letters += letters(entity);
                parts.put(key, entity);
            } else {
                Drawn other = drawn(placed.blueprint, above);
                others.put(key, placed.blueprint);
                inside.add(placed.blueprint);
                inside.addAll(other.inside);
                depth = Math.max(depth, other.depth + 1);
                unsure |= other.unsure;
                letters += other.letters;
                // Before they are made: a few files that place each other many times would fill any memory.
                if (parts.size() + other.parts.size() > MAX_PARTS || letters > MAX_LETTERS) throw new IllegalArgumentException("The blueprint is too large");
                Map<String, JsonObject> made = changed(other, placed.changes);
                made.forEach((inner, part) -> {
                    JsonObject copy = part.deepCopy();
                    if (inner.isEmpty()) for (String field : new String[] {"name", "parent", "position", "rotation", "scale"}) copy.add(field, entity.get(field));
                    else copy.addProperty("parent", join(key, part.get("parent").getAsString()));
                    // First what it was in the other one, and then what the changes name of this one.
                    marked(copy, mark -> mark.startsWith("/") ? "/" + join(key, mark.substring(1)) : own.apply(mark));
                    parts.put(join(key, inner), copy);
                });
            }
            if (parts.size() > MAX_PARTS || letters > MAX_LETTERS || depth > MAX_DEPTH) throw new IllegalArgumentException(depth > MAX_DEPTH ? "Too many blueprints one inside another: " + called : "The blueprint is too large");
        }
        for (JsonObject part : parts.values()) {
            JsonArray components = new JsonArray();
            for (JsonElement element : part.getAsJsonArray("components")) {
                JsonObject component = element.getAsJsonObject();
                if (component(component) instanceof SignalUser user) {
                    for (String name : names(user)) if (!PRIVATE.matcher(name).matches() && !game.test(name)) names.add(name);
                    if (user instanceof Script script && script.program() != null) unsure |= script.program().sendsUnknown();
                }
                components.add(named(component, name -> PRIVATE.matcher(name).matches() || shared.contains(name) || game.test(name) ? name : name + " @/"));
            }
            part.add("components", components);
        }
        return new Drawn(parts, shared, names, depth, letters, inside, others, unsure);
    }

    private static int number(String mark) {
        return Integer.parseInt(mark);
    }

    private static long letters(JsonObject entity) {
        return entity.toString().length();
    }

    private static String join(String key, String inner) {
        return key.isEmpty() ? inner : inner.isEmpty() ? key : key + "/" + inner;
    }

    /** The placed one that a file has on an object, with nothing in it that cannot be, or null. */
    private Placed placed(JsonObject entity) {
        if (!entity.has("components")) return null;
        for (JsonElement element : entity.getAsJsonArray("components")) {
            JsonObject component = element.getAsJsonObject();
            if (!component.get("type").getAsString().equals("placed")) continue;
            Placed placed = (Placed) serializer.component(component, "");
            if (placed.parts == null) placed.parts = new TreeMap<>();
            placed.parts.entrySet().removeIf(part -> part.getValue() == null || part.getValue() <= 0 || !part.getKey().matches("\\d{1,9}(/\\d{1,9}){0,7}"));
            return placed;
        }
        return null;
    }

    // ---- Names ----

    private Component component(JsonObject component) {
        Class<? extends Component> type = serializer.type(component.get("type").getAsString());
        // The others say nothing of signals nor of other objects, and there are many more of them.
        return type != null && (SignalUser.class.isAssignableFrom(type) || type == Teleporter.class) ? serializer.component(component, "") : null;
    }

    private static Set<String> names(SignalUser user) {
        Set<String> names = new LinkedHashSet<>(SignalUser.sent(user));
        names.addAll(SignalUser.heard(user));
        return names;
    }

    /** The same component with other names for its signals. */
    private JsonObject named(JsonObject component, UnaryOperator<String> names) {
        Component made = component(component);
        return made != null && rename(made, names) ? serializer.saved(made) : component;
    }

    private static boolean rename(Component component, UnaryOperator<String> names) {
        if (!(component instanceof SignalUser user)) return false;
        Map<String, String> others = new HashMap<>();
        for (String name : names(user)) {
            String other = names.apply(name);
            if (!other.equals(name)) others.put(name, other);
        }
        if (!others.isEmpty()) SignalUser.rename(user, others);
        return !others.isEmpty();
    }

    /** Changes the numbers that signals have after {@code @} and that the names of objects are after {@code #}. */
    private static boolean remark(Component component, UnaryOperator<String> marks) {
        boolean changed = rename(component, name -> {
            Matcher mark = PRIVATE.matcher(name);
            return mark.matches() ? mark.group(1) + " @" + marks.apply(mark.group(2)) : name;
        });
        if (component instanceof Teleporter teleporter && teleporter.to != null) {
            Matcher number = NUMBER.matcher(teleporter.to);
            String to = number.matches() ? number.group(1) + "#" + marks.apply(number.group(2)) + number.group(3) : teleporter.to;
            changed |= !to.equals(teleporter.to);
            teleporter.to = to;
        }
        if (component instanceof Talker talker) for (Talker.Line line : talker.lines) for (Talker.Deed deed : line.does) {
            Matcher number = NUMBER.matcher(deed.text);
            if (deed.kind != Talker.Deed.Kind.SCENE || !number.matches()) continue;
            String to = number.group(1) + "#" + marks.apply(number.group(2)) + number.group(3);
            changed |= !to.equals(deed.text);
            deed.text = to;
        }
        if (component instanceof Script script && script.text != null && script.text.contains("#")) {
            String text = QUOTED.matcher(script.text).replaceAll(match -> {
                Matcher number = NUMBER.matcher(match.group(1));
                return Matcher.quoteReplacement(number.matches() ? "\"" + number.group(1) + "#" + marks.apply(number.group(2)) + number.group(3) + "\"" : match.group());
            });
            changed |= !text.equals(script.text);
            script.text = text;
        }
        return changed;
    }

    /** The same component, or an entity with its components, whose numbers are others. */
    private JsonObject marked(JsonObject what, UnaryOperator<String> marks) {
        if (what.has("components")) {
            JsonArray components = new JsonArray();
            for (JsonElement component : what.getAsJsonArray("components")) components.add(marked(component.getAsJsonObject(), marks));
            what.add("components", components);
            return what;
        }
        Component made = component(what);
        return made != null && remark(made, marks) ? serializer.saved(made) : what;
    }

    // ---- What is different in a placed one ----

    private static final String[] OWN = {"name", "position", "rotation", "scale"};

    /** The parts of a blueprint with the changes of a placed one. Those without any are the same objects, so whoever writes in them has to copy them. */
    private Map<String, JsonObject> changed(Drawn from, JsonObject changes) {
        if (changes == null || changes.isEmpty()) return from.parts;
        Map<String, JsonObject> all = new LinkedHashMap<>(from.parts);
        for (Map.Entry<String, JsonElement> each : changes.entrySet()) {
            JsonObject part = all.get(each.getKey()), change = each.getValue().getAsJsonObject();
            // It is no longer in the blueprint.
            if (part == null) continue;
            part = part.deepCopy();
            if (!each.getKey().isEmpty()) for (String field : OWN) if (change.has(field)) part.add(field, change.get(field));
            for (JsonElement element : part.getAsJsonArray("components")) {
                JsonObject component = element.getAsJsonObject(), data = component.getAsJsonObject("data");
                String type = component.get("type").getAsString();
                if (change.has("set") && change.getAsJsonObject("set").get(type) instanceof JsonObject set) for (Map.Entry<String, JsonElement> field : set.entrySet()) data.add(field.getKey(), field.getValue());
                if (change.has("unset") && change.getAsJsonObject("unset").get(type) instanceof JsonArray unset) for (JsonElement field : unset) data.remove(field.getAsString());
            }
            // From here on it is written as always, and what cannot be is found now.
            JsonObject read = serializer.canonical(part);
            read.remove("id");
            if (part.has("parent")) read.add("parent", part.get("parent"));
            all.put(each.getKey(), read);
        }
        return all;
    }

    // ---- Other names for the signals of a game ----

    /** The signals that a file uses. {@code shared} are those that a blueprint says so, and {@code lost} is a script that has a mistake, so nobody knows its signals, and a word that was asked for. {@code users} are copies of what has them. */
    public record Uses(Set<String> names, Set<String> shared, boolean lost, List<SignalUser> users) {}

    /** What a file of the game has: a level, a blueprint, or anything else with components. The signals that are private to a placed one are left out. */
    public Uses uses(String text, String asked) {
        Set<String> names = new HashSet<>(), shared = new HashSet<>();
        List<SignalUser> users = new ArrayList<>();
        boolean[] lost = {false};
        each(text, component -> {
            Component made = component(component);
            if (made instanceof SignalUser user) {
                names.addAll(names(user));
                users.add(user);
            }
            if (made instanceof Script script) lost[0] |= script.mistake() != null && script.text.toLowerCase(java.util.Locale.ROOT).contains(asked);
            if (component.get("type").getAsString().equals("blueprint")) shared.addAll(SignalUser.names(((Blueprint) serializer.component(component, "")).shared));
            return component;
        });
        names.removeIf(name -> PRIVATE.matcher(name).matches());
        names.addAll(shared);
        return new Uses(names, shared, lost[0], users);
    }

    /**
     * The same file with other names for its signals. {@code names} goes from the old one, in small letters, to the new one. In a {@code blueprint} only
     * those that it shares are the ones of the game, and one that shares none of them comes back as it was. What is not renamed stays letter by letter.
     */
    public String renamed(String text, Map<String, String> names, boolean blueprint) {
        if (blueprint && uses(text, "").shared.stream().noneMatch(names::containsKey)) return text;
        boolean[] changed = {false};
        JsonObject root = each(text, component -> {
            JsonObject now = named(component, name -> names.getOrDefault(name, name));
            if (component.get("type").getAsString().equals("blueprint")) {
                Blueprint about = (Blueprint) serializer.component(component, "");
                String shared = SignalUser.renamed(about.shared, names);
                if (!shared.equals(about.shared)) {
                    about.shared = shared;
                    now = serializer.saved(about);
                }
            }
            changed[0] |= now != component;
            return now;
        });
        return changed[0] ? serializer.text(root) : text;
    }

    /** These blueprints with other names for the signals that they share, as {@link #renamed(String, Map, boolean)} does with their files. */
    public Blueprints renamed(Map<String, String> names) {
        return new Blueprints(serializer, name -> {
            String text = source.apply(name);
            return text == null ? null : renamed(text, names, true);
        }, game);
    }

    /** Whether the game sends a signal by itself, so that it cannot have another name. */
    public boolean ofGame(String signal) {
        return game.test(signal);
    }

    /** Goes through the components of a file, also those that say what is different in a placed one, and puts what {@code change} gives in their place. */
    private JsonObject each(String text, UnaryOperator<JsonObject> change) {
        JsonObject root = JsonParser.parseString(text).getAsJsonObject();
        for (JsonElement element : root.getAsJsonArray("entities")) {
            JsonObject entity = element.getAsJsonObject();
            if (!entity.has("components")) continue;
            JsonArray components = new JsonArray();
            for (JsonElement one : entity.getAsJsonArray("components")) {
                JsonObject component = one.getAsJsonObject();
                if (component.get("type").getAsString().equals("placed") && component.getAsJsonObject("data").get("changes") instanceof JsonObject changes) {
                    for (Map.Entry<String, JsonElement> part : changes.entrySet()) if (part.getValue().getAsJsonObject().get("set") instanceof JsonObject set) for (Map.Entry<String, JsonElement> type : set.entrySet()) {
                        // Only the fields that are not as in the blueprint, each one with all that it says.
                        JsonObject fields = type.getValue().getAsJsonObject(), whole = new JsonObject();
                        whole.addProperty("type", type.getKey());
                        whole.add("data", fields);
                        JsonObject now = change.apply(whole);
                        // One with its first value may not be written, and that is not a signal.
                        if (now != whole) for (String field : List.copyOf(fields.keySet())) if (now.getAsJsonObject("data").has(field)) fields.add(field, now.getAsJsonObject("data").get(field));
                    }
                }
                components.add(change.apply(component));
            }
            entity.add("components", components);
        }
        return root;
    }

    /** What one part has that is not as in the blueprint, or null. */
    private static JsonObject difference(JsonObject now, JsonObject pristine, boolean root) {
        JsonObject change = new JsonObject(), set = new JsonObject(), unset = new JsonObject();
        if (!root) for (String field : OWN) if (!now.get(field).toString().equals(pristine.get(field).toString())) change.add(field, now.get(field));
        for (JsonElement element : pristine.getAsJsonArray("components")) {
            JsonObject before = element.getAsJsonObject(), after = null;
            String type = before.get("type").getAsString();
            for (JsonElement other : now.getAsJsonArray("components")) if (after == null && other.getAsJsonObject().get("type").getAsString().equals(type)) after = other.getAsJsonObject();
            // Nobody builds in one that is placed, and to compare all its blocks would take long.
            if (after == null || type.equals("blocks")) continue;
            JsonObject was = before.getAsJsonObject("data"), is = after.getAsJsonObject("data"), fields = new JsonObject();
            JsonArray gone = new JsonArray();
            for (Map.Entry<String, JsonElement> field : is.entrySet()) if (!was.has(field.getKey()) || !was.get(field.getKey()).toString().equals(field.getValue().toString())) fields.add(field.getKey(), field.getValue());
            for (String field : was.keySet()) if (!is.has(field)) gone.add(field);
            if (!fields.isEmpty()) set.add(type, fields);
            if (!gone.isEmpty()) unset.add(type, gone);
        }
        if (!set.isEmpty()) change.add("set", set);
        if (!unset.isEmpty()) change.add("unset", unset);
        return change.isEmpty() ? null : change;
    }

    // ---- Levels ----

    /** The level of a match, where what was placed is only objects. A level without blueprints is the same text. It throws IllegalArgumentException with the reason if it cannot. */
    public String play(String level) {
        return expand(level, null);
    }

    /** The level for the editor. What cannot be placed stays without its parts, and goes to {@code missing}. */
    public String edit(String level, List<Missing> missing) {
        return expand(level, missing);
    }

    private String expand(String level, List<Missing> missing) {
        if (!in(level)) return level;
        JsonObject root;
        try {
            root = JsonParser.parseString(level).getAsJsonObject();
            return serializer.text(expand(root, missing));
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Damaged scene: " + e.getMessage(), e);
        }
    }

    private JsonObject expand(JsonObject root, List<Missing> missing) {
        JsonArray entities = root.getAsJsonArray("entities"), out = new JsonArray();
        Set<Integer> used = new HashSet<>();
        Map<Integer, Placed> all = new LinkedHashMap<>();
        for (JsonElement element : entities) {
            JsonObject entity = element.getAsJsonObject();
            used.add(entity.get("id").getAsInt());
            Placed placed = placed(entity);
            if (placed != null) all.put(entity.get("id").getAsInt(), placed);
        }
        if (all.isEmpty()) return root;
        // Where something hangs whose part is gone.
        Map<Integer, Integer> owners = new HashMap<>();
        for (Map.Entry<Integer, Placed> each : all.entrySet()) {
            // Two that say to have the same part, or a part with the number of something else.
            each.getValue().parts.values().removeIf(id -> !used.add(id));
            for (int id : each.getValue().parts.values()) owners.put(id, each.getKey());
        }
        int[] next = {used.stream().mapToInt(id -> id).max().orElse(0) + 1};
        long letters = 0;
        Set<Integer> there = new HashSet<>();
        for (JsonElement element : entities) {
            JsonObject entity = element.getAsJsonObject();
            int id = entity.get("id").getAsInt();
            Placed placed = all.get(id);
            there.add(id);
            out.add(entity);
            if (placed == null) continue;
            try {
                Drawn from = drawn(placed.blueprint);
                if ((letters += from.letters) > MAX_LEVEL_LETTERS || out.size() + from.parts.size() > MAX_ENTITIES) throw new IllegalArgumentException("The level is too large with everything that its blueprints have");
                List<JsonObject> made = grown(from, placed, id, next, missing != null);
                entity.add("components", made.getFirst().get("components"));
                if (missing != null) entity.getAsJsonArray("components").add(serializer.saved(kept(placed)));
                for (JsonObject part : made.subList(1, made.size())) {
                    there.add(part.get("id").getAsInt());
                    out.add(part);
                }
            } catch (RuntimeException e) {
                if (missing == null) throw e;
                missing.add(new Missing(id, e instanceof IllegalArgumentException ? e.getMessage() : "Damaged blueprint: " + placed.blueprint));
            }
        }
        for (JsonElement element : out) {
            JsonObject entity = element.getAsJsonObject();
            if (!entity.has("parent")) continue;
            Integer parent = entity.get("parent").getAsInt(), owner = owners.get(parent);
            if (!there.contains(parent) && owner != null && owner != entity.get("id").getAsInt()) entity.addProperty("parent", owner);
        }
        root.add("entities", out);
        root.addProperty("scoped", true);
        return root;
    }

    /** What stays of a placed one in the editor. */
    private static Placed kept(Placed placed) {
        Placed kept = new Placed();
        kept.blueprint = placed.blueprint;
        kept.parts = placed.parts;
        return kept;
    }

    /** The parts of one, the root first. {@code placed} remembers the numbers of those that were new. */
    private List<JsonObject> grown(Drawn from, Placed placed, int root, int[] next, boolean editor) {
        placed.parts.keySet().retainAll(from.parts.keySet());
        for (String key : from.parts.keySet()) if (!key.isEmpty() && !placed.parts.containsKey(key)) {
            if (next[0] <= 0) throw new IllegalArgumentException("The level is too large with everything that its blueprints have");
            placed.parts.put(key, next[0]++);
        }
        UnaryOperator<String> numbers = mark -> !mark.startsWith("/") ? mark : mark.length() == 1 ? "" + root : placed.parts.containsKey(mark.substring(1)) ? "" + placed.parts.get(mark.substring(1)) : mark;
        List<JsonObject> made = new ArrayList<>();
        changed(from, placed.changes).forEach((key, part) -> {
            JsonObject out = new JsonObject();
            out.addProperty("id", key.isEmpty() ? root : placed.parts.get(key));
            out.add("name", part.get("name"));
            if (!key.isEmpty()) out.addProperty("parent", part.get("parent").getAsString().isEmpty() ? root : placed.parts.get(part.get("parent").getAsString()));
            for (String field : OWN) out.add(field, part.get(field));
            out.add("components", part.get("components"));
            marked(out, numbers);
            if (editor && !key.isEmpty()) {
                Part tie = new Part();
                tie.key = key;
                tie.of = root;
                out.getAsJsonArray("components").add(serializer.saved(tie));
            }
            made.add(out);
        });
        return made;
    }

    /** The scene of the editor as it is saved. */
    public String collapse(String scene) {
        if (!in(scene)) return scene;
        JsonObject root = JsonParser.parseString(scene).getAsJsonObject();
        collapse(root);
        return serializer.text(root);
    }

    private void collapse(JsonObject root) {
        Map<Integer, Placed> all = new HashMap<>();
        Map<Integer, Map<String, JsonObject>> parts = new HashMap<>();
        for (JsonElement element : root.getAsJsonArray("entities")) {
            Placed placed = placed(element.getAsJsonObject());
            // One that could not be placed is still as it was in the file.
            if (placed != null && wrong(placed.blueprint) == null) all.put(element.getAsJsonObject().get("id").getAsInt(), placed);
        }
        JsonArray out = new JsonArray();
        for (JsonElement element : root.getAsJsonArray("entities")) {
            JsonObject entity = element.getAsJsonObject();
            Part part = part(entity);
            if (part != null && all.containsKey(part.of)) parts.computeIfAbsent(part.of, id -> new LinkedHashMap<>()).put(part.key, entity);
            else out.add(entity);
        }
        for (JsonElement element : out) {
            JsonObject entity = element.getAsJsonObject();
            int id = entity.get("id").getAsInt();
            Placed placed = all.get(id);
            if (placed == null) continue;
            Map<String, JsonObject> mine = parts.getOrDefault(id, Map.of()), pristine = drawn(placed.blueprint).parts;
            if (mine.isEmpty() && pristine.size() > 1) continue;
            Map<Integer, String> keys = new HashMap<>(Map.of(id, ""));
            Placed saved = kept(placed);
            saved.parts = new TreeMap<>();
            mine.forEach((key, part) -> {
                keys.put(part.get("id").getAsInt(), key);
                saved.parts.put(key, part.get("id").getAsInt());
            });
            UnaryOperator<String> own = mark -> mark.startsWith("/") || !keys.containsKey(number(mark)) ? mark : "/" + keys.get(number(mark));
            JsonObject changes = new JsonObject();
            for (Map.Entry<String, JsonObject> each : pristine.entrySet()) {
                JsonObject now = each.getKey().isEmpty() ? entity : mine.get(each.getKey());
                if (now == null) continue;
                JsonObject change = difference(marked(now.deepCopy(), own), each.getValue(), each.getKey().isEmpty());
                if (change != null) changes.add(each.getKey(), change);
            }
            if (!changes.isEmpty()) saved.changes = changes;
            JsonArray components = new JsonArray();
            components.add(serializer.saved(saved));
            entity.add("components", components);
        }
        root.add("entities", out);
        if (!all.isEmpty()) root.remove("scoped");
    }

    private Part part(JsonObject entity) {
        for (JsonElement element : entity.getAsJsonArray("components")) if (element.getAsJsonObject().get("type").getAsString().equals("part")) return (Part) serializer.component(element.getAsJsonObject(), "");
        return null;
    }

    // ---- For the editor ----

    /** Whether an object belongs to a placed one, or is one: then what it has is decided by its blueprint. */
    public static boolean tied(Entity entity) {
        return entity.get(Placed.class) != null || entity.get(Part.class) != null;
    }

    /** The scene of an editor that knew other blueprints, with these. */
    public Scene moved(Scene scene, Blueprints from, List<Missing> missing) {
        return scene.all(Placed.class).isEmpty() ? scene : serializer.read(edit(from.collapse(serializer.write(scene)), missing));
    }

    /** Places one in an entity that already has its place. */
    public void place(Entity root, String name) {
        Drawn from = drawn(name);
        Scene scene = root.scene();
        if (scene.entities().size() + from.parts.size() > MAX_ENTITIES) throw new IllegalArgumentException("The level is too large with everything that its blueprints have");
        Placed placed = new Placed();
        placed.blueprint = name;
        int[] next = {scene.next()};
        List<JsonObject> made = grown(from, placed, root.id(), next, true);
        float[] scale = new float[3];
        for (int i = 0; i < 3; i++) scale[i] = made.getFirst().getAsJsonArray("scale").get(i).getAsFloat();
        root.name = name;
        root.transform.scale.set(scale);
        for (JsonElement component : made.getFirst().getAsJsonArray("components")) root.add(serializer.component(component.getAsJsonObject(), name));
        root.add(placed);
        List<JsonObject> parts = made.subList(1, made.size());
        for (JsonObject part : parts) serializer.fill(scene.create(part.get("id").getAsInt(), part.get("name").getAsString()), part);
        for (JsonObject part : parts) scene.entity(part.get("id").getAsInt()).parent(scene.entity(part.get("parent").getAsInt()));
        scene.scoped(true);
    }

    /** The blueprint that something is in the scene of, and what is left of the scene. */
    public record Made(String blueprint, String level) {}

    /**
     * Makes a blueprint of an object with everything that hangs from it, which becomes the first placed one. {@code level} is the text of a scene of
     * the editor, and what comes back is as it is saved. The signals that something outside uses too stay shared.
     */
    public Made make(String scene, int id, String name) {
        JsonObject root = JsonParser.parseString(scene).getAsJsonObject();
        collapse(root);
        Map<Integer, Integer> parents = new HashMap<>();
        for (JsonElement element : root.getAsJsonArray("entities")) {
            JsonObject entity = element.getAsJsonObject();
            if (entity.has("parent")) parents.put(entity.get("id").getAsInt(), entity.get("parent").getAsInt());
            Placed placed = placed(entity);
            // Whatever hangs from a part goes with it.
            if (placed != null) for (int part : placed.parts.values()) parents.putIfAbsent(part, entity.get("id").getAsInt());
        }
        JsonArray inside = new JsonArray(), outside = new JsonArray();
        Set<String> own = new TreeSet<>(), others = new HashSet<>();
        Placed first = new Placed();
        first.blueprint = name;
        JsonObject kept = null;
        for (JsonElement element : root.getAsJsonArray("entities")) {
            JsonObject entity = element.getAsJsonObject();
            int number = entity.get("id").getAsInt();
            boolean in = false;
            for (Integer at = number, steps = 0; at != null && !in && steps < 1000; at = parents.get(at), steps++) in = at == id;
            for (JsonElement part : entity.getAsJsonArray("components")) {
                JsonObject component = part.getAsJsonObject();
                if (component(component) instanceof SignalUser user) (in ? own : others).addAll(names(user));
                // What a blueprint shares is used by whoever is outside of it.
                if (component.get("type").getAsString().equals("blueprint")) others.addAll(SignalUser.names(((Blueprint) serializer.component(component, "")).shared));
            }
            Placed placed = placed(entity);
            if (placed != null && wrong(placed.blueprint) == null) (in ? own : others).addAll(outer(placed));
            if (!in) {
                outside.add(entity);
                continue;
            }
            if (number != id) {
                first.parts.put("" + number, number);
                if (placed != null) placed.parts.forEach((key, part) -> first.parts.put(number + "/" + key, part));
                inside.add(entity);
                continue;
            }
            if (placed != null) throw new IllegalArgumentException("Damaged blueprint: it is only another one");
            kept = entity.deepCopy();
            entity.remove("parent");
            entity.addProperty("name", name);
            entity.add("position", numbers(0, 0, 0));
            entity.add("rotation", numbers(0, 0, 0, 1));
            inside.add(entity);
            JsonArray only = new JsonArray();
            only.add(serializer.saved(first));
            kept.add("components", only);
            outside.add(kept);
        }
        if (kept == null) throw new IllegalArgumentException("Damaged scene: it has no object " + id);
        // Now that all its parts are known.
        JsonArray only = new JsonArray();
        only.add(serializer.saved(first));
        kept.add("components", only);
        own.retainAll(others);
        own.removeIf(game);
        Blueprint about = new Blueprint();
        about.shared = String.join(", ", own);
        for (JsonElement element : inside) if (element.getAsJsonObject().get("id").getAsInt() == id) element.getAsJsonObject().getAsJsonArray("components").add(serializer.saved(about));
        JsonObject blueprint = new JsonObject();
        blueprint.addProperty("format", 1);
        blueprint.add("entities", inside);
        root.add("entities", outside);
        return new Made(serializer.text(blueprint), serializer.text(root));
    }

    private static JsonArray numbers(float... values) {
        JsonArray array = new JsonArray();
        for (float value : values) array.add(value);
        return array;
    }

    /** The signals of a placed one that whoever is outside can use without a number. */
    private Set<String> outer(Placed placed) {
        Set<String> names = new HashSet<>();
        for (JsonObject part : changed(drawn(placed.blueprint), placed.changes).values()) {
            for (JsonElement component : part.getAsJsonArray("components")) if (component(component.getAsJsonObject()) instanceof SignalUser user) names.addAll(names(user));
        }
        names.removeIf(name -> PRIVATE.matcher(name).matches());
        return names;
    }

    /** The signals of a placed one that are shared, which keep their name wherever it is copied. */
    public Set<String> shared(String name) {
        return wrong(name) == null ? drawn(name).shared : Set.of();
    }

    /** From now on a placed one is only its objects. Those that were placed in it stay placed. */
    public void loosen(Entity root) {
        Placed placed = root.get(Placed.class);
        if (placed == null) return;
        Scene scene = root.scene();
        Map<String, String> inner = wrong(placed.blueprint) == null ? drawn(placed.blueprint).placed : Map.of();
        Map<String, Placed> others = new HashMap<>();
        for (Entity entity : List.copyOf(scene.entities())) {
            Part part = entity.get(Part.class);
            if (part == null || part.of != root.id()) continue;
            entity.remove(part);
            if (inner.containsKey(part.key)) {
                Placed other = others.computeIfAbsent(part.key, key -> new Placed());
                other.blueprint = inner.get(part.key);
                entity.add(other);
            }
        }
        for (Map.Entry<String, Integer> each : placed.parts.entrySet()) {
            int slash = each.getKey().indexOf('/');
            String above = slash < 0 ? "" : each.getKey().substring(0, slash);
            Integer owner = placed.parts.get(above);
            Entity entity = scene.entity(each.getValue());
            if (!others.containsKey(above) || owner == null || entity == null) continue;
            Part part = new Part();
            part.key = each.getKey().substring(slash + 1);
            part.of = owner;
            entity.add(part);
            others.get(above).parts.put(part.key, each.getValue());
        }
        root.remove(placed);
    }

    /** Puts a part, or a whole placed one, back to what its blueprint says. Only its place stays, when it is the whole one. */
    public Scene restored(Scene scene, int id) {
        JsonObject root = JsonParser.parseString(serializer.write(scene)).getAsJsonObject();
        Entity entity = scene.entity(id);
        Part part = entity.get(Part.class);
        int owner = part == null ? id : part.of;
        collapse(root);
        for (JsonElement element : root.getAsJsonArray("entities")) {
            JsonObject one = element.getAsJsonObject();
            if (one.get("id").getAsInt() != owner) continue;
            Placed placed = placed(one);
            if (placed == null || placed.changes == null) continue;
            if (part == null) placed.changes = null;
            else placed.changes.remove(part.key);
            JsonArray components = new JsonArray();
            components.add(serializer.saved(placed));
            one.add("components", components);
        }
        return serializer.read(serializer.text(expand(root, new ArrayList<>())));
    }

    /** Whether a part, or something in a whole placed one, is not as in its blueprint. */
    public boolean different(Entity entity) {
        Part part = entity.get(Part.class);
        Entity root = part == null ? entity : part.owner();
        if (root == null || root.get(Placed.class) == null || wrong(root.get(Placed.class).blueprint) != null) return false;
        Map<Integer, String> keys = new HashMap<>(Map.of(root.id(), ""));
        Map<String, Entity> all = new HashMap<>(Map.of("", root));
        for (Part one : root.scene().all(Part.class)) if (one.of == root.id()) {
            keys.put(one.entity().id(), one.key);
            all.put(one.key, one.entity());
        }
        UnaryOperator<String> own = mark -> mark.startsWith("/") || !keys.containsKey(number(mark)) ? mark : "/" + keys.get(number(mark));
        for (Map.Entry<String, JsonObject> each : drawn(root.get(Placed.class).blueprint).parts.entrySet()) {
            Entity now = all.get(each.getKey());
            if (now == null || part != null && now != entity) continue;
            // The blocks would be written for nothing.
            JsonObject text = serializer.saved(now, new ArrayList<>());
            if (difference(marked(text, own), each.getValue(), each.getKey().isEmpty()) != null) return true;
        }
        return false;
    }

    /** After objects were copied: what is placed among them has its own numbers now, and so its own signals. A part that was copied without the rest is only an object. */
    public static void copied(Map<Entity, Entity> copies) {
        Map<Integer, Integer> numbers = new HashMap<>();
        Collection<Entity> all = copies.values();
        copies.forEach((from, to) -> numbers.put(from.id(), to.id()));
        Set<Integer> whole = new HashSet<>();
        for (Entity entity : all) if (entity.get(Placed.class) != null) whole.add(entity.id());
        boolean any = false;
        for (Entity entity : all) {
            Placed placed = entity.get(Placed.class);
            if (placed != null) {
                placed.parts.values().removeIf(id -> !numbers.containsKey(id));
                placed.parts.replaceAll((key, id) -> numbers.get(id));
                entity.scene().scoped(true);
                any = true;
            }
            Part part = entity.get(Part.class);
            if (part == null) continue;
            Integer owner = numbers.get(part.of);
            if (owner == null || !whole.contains(owner)) entity.remove(part);
            else part.of = owner;
        }
        if (!any) return;
        Set<Integer> placed = new HashSet<>(whole);
        for (Entity entity : all) if (entity.get(Part.class) != null) placed.add(entity.id());
        for (Entity entity : all) for (Component component : entity.components()) {
            // Only what is of a placed one: other numbers mean what they always meant.
            remark(component, mark -> mark.startsWith("/") || !numbers.containsKey(number(mark)) || !placed.contains(numbers.get(number(mark))) ? mark : "" + numbers.get(number(mark)));
        }
    }

    /** Whether a signal is private to something placed in the scene. */
    public static boolean isPrivate(Scene scene, String signal) {
        Matcher mark = PRIVATE.matcher(signal);
        return mark.matches() && !mark.group(2).startsWith("/") && scene.entity(number(mark.group(2))) instanceof Entity entity && tied(entity);
    }

    /** The signals of a scene that is a blueprint, which can be shared or not. */
    public Set<String> signals(Scene blueprint) {
        Set<String> names = new TreeSet<>();
        for (Entity entity : blueprint.entities()) for (Component component : entity.components()) if (component instanceof SignalUser user) names.addAll(names(user));
        names.removeIf(name -> game.test(name) || isPrivate(blueprint, name));
        return names;
    }
}
