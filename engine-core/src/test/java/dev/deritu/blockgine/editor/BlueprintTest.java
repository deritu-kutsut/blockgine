package dev.deritu.blockgine.editor;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.logic.Counter;
import dev.deritu.blockgine.logic.Cutscene;
import dev.deritu.blockgine.logic.LevelLogic;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.Relay;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.logic.Teleporter;
import dev.deritu.blockgine.logic.Timer;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.scene.Blueprint;
import dev.deritu.blockgine.scene.Blueprints;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Part;
import dev.deritu.blockgine.scene.Placed;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class BlueprintTest {
    private final SceneSerializer serializer = new SceneSerializer();
    private final Map<String, String> files = new HashMap<>();
    private SceneEditor editor = new SceneEditor(serializer, serializer.write(new Scene()), library());

    private Blueprints library() {
        Map<String, String> now = Map.copyOf(files);
        return new Blueprints(serializer, now::get, name -> name.equals(LevelLogic.START) || name.startsWith("room "));
    }

    private Entity put(String name, float x, Component... components) {
        Entity[] made = new Entity[1];
        editor.change(() -> {
            made[0] = editor.scene().create(name);
            made[0].transform.position.x = x;
            for (Component component : components) made[0].add(component);
        });
        return made[0];
    }

    private static Trigger trigger(String signal) {
        Trigger trigger = new Trigger();
        trigger.signal = signal;
        return trigger;
    }

    private static Mover mover(String on) {
        Mover mover = new Mover();
        mover.on = on;
        mover.moveY = -4;
        return mover;
    }

    private Entity make(String name, Entity... parts) {
        editor.selectAll(List.of(parts));
        editor.make(name, text -> {
            files.put(name, text);
            return library();
        });
        return editor.selected();
    }

    private Entity place(String name, float x) {
        Entity[] made = new Entity[1];
        editor.change(() -> {
            made[0] = editor.scene().create(name);
            made[0].transform.position.x = x;
            editor.blueprints().place(made[0], name);
        });
        return made[0];
    }

    /** Changes a blueprint as its own editor does. */
    private void rewrite(String name, Consumer<Scene> change) {
        SceneEditor inside = new SceneEditor(serializer, files.get(name), editor.blueprints());
        inside.change(() -> change.accept(inside.scene()));
        files.put(name, inside.text());
        editor.blueprints(library());
    }

    private Entity child(Entity of, String name) {
        List<Entity> found = editor.scene().entities().stream().filter(e -> e.name.equals(name) && above(e, of)).toList();
        assertEquals(1, found.size(), name + " in " + editor.scene().entities().stream().map(e -> e.name + e.id()).toList());
        return found.getFirst();
    }

    private static boolean above(Entity entity, Entity of) {
        for (Entity e = entity; e != null; e = e.parent()) if (e.id() == of.id()) return true;
        return false;
    }

    private Entity now(Entity before) {
        return editor.scene().entity(before.id());
    }

    private Scene played() {
        return serializer.read(library().play(editor.text()));
    }

    private Entity door() {
        return make("door", put("button", 0, trigger("open")), put("gate", 2, mover("open"), new BoxCollider(1, 4, 4)));
    }

    // ---- What a placed one is ----

    @Test
    void whatIsMadeBecomesTheFirstPlacedOne() {
        Entity button = put("button", 5, trigger("open")), gate = put("gate", 7, mover("open"));
        int first = button.id(), second = gate.id();
        Entity door = make("door", button, gate);
        assertEquals(6, door.transform.position.x);
        assertEquals("open @" + door.id(), editor.scene().entity(first).get(Trigger.class).signal, "it keeps its number, and the signal is its own");
        assertEquals("open @" + door.id(), editor.scene().entity(second).get(Mover.class).on);
        assertEquals(5, SceneEditor.position(editor.scene().entity(first)).x);
        assertFalse(editor.text().contains("gate"), "the level only says where it is");
        assertTrue(editor.undo());
        assertEquals("open", editor.scene().entity(first).get(Trigger.class).signal);
        assertNull(editor.scene().entity(first).parent());
        assertTrue(editor.redo());
        assertEquals(1, editor.scene().all(Placed.class).size());
    }

    @Test
    void eachPlacedOneHasItsOwnSignals() {
        Entity one = door(), two = place("door", 20);
        assertEquals("open @" + one.id(), child(one, "button").get(Trigger.class).signal);
        assertEquals("open @" + two.id(), child(two, "button").get(Trigger.class).signal);
        assertEquals("open @" + two.id(), child(two, "gate").get(Mover.class).on);
        Scene played = played();
        assertTrue(played.entities().stream().allMatch(e -> e.get(Placed.class) == null && e.get(Part.class) == null && e.get(Blueprint.class) == null));
        assertEquals("open @" + two.id(), played.entity(child(two, "gate").id()).get(Mover.class).on);
        assertEquals("open @" + one.id(), played.entity(child(one, "gate").id()).get(Mover.class).on);
    }

    @Test
    void whatIsUsedOutsideStaysShared() {
        put("lever", 30, trigger("Power"));
        Entity one = make("lamp", put("switch", 0, trigger("click, start")), put("light", 1, mover("power, CLICK, room 2 cleared"))), two = place("lamp", 9);
        assertEquals("power, click @" + one.id() + ", room 2 cleared", child(one, "light").get(Mover.class).on);
        assertEquals("power, click @" + two.id() + ", room 2 cleared", child(two, "light").get(Mover.class).on);
        assertEquals("click @" + two.id() + ", start", child(two, "switch").get(Trigger.class).signal);
        rewrite("lamp", scene -> scene.all(Blueprint.class).getFirst().shared = "power, click");
        assertEquals("power, CLICK, room 2 cleared", child(now(two), "light").get(Mover.class).on);
        assertEquals("click, start", child(now(one), "switch").get(Trigger.class).signal);
    }

    /** With everything that talks with signals or names. */
    @Test
    void scriptsScenesAndNamesStayInside() {
        Relay relay = new Relay();
        relay.on = "a";
        relay.signal = "b";
        Counter counter = new Counter();
        counter.on = "b";
        counter.signal = "c";
        Timer timer = new Timer();
        timer.on = "c";
        timer.signal = "d";
        Cutscene shown = new Cutscene();
        shown.on = "d";
        Cutscene.Step step = new Cutscene.Step(Cutscene.Kind.SIGNAL, 1);
        step.text = "e";
        shown.steps.add(step);
        Script script = new Script();
        script.text = "on signal \"e\"\n  send \"a\"\n  move(\"gate\", 0, 1, 0)\n  show(\"e\")\nend";
        Teleporter pad = new Teleporter(), back = new Teleporter();
        pad.to = "arrival";
        Entity gate = put("gate", 0, mover("d"));
        back.to = "#" + gate.id();
        Entity one = make("machine", put("relay", 0, relay), put("counter", 0, counter), put("timer", 0, timer), put("scene", 0, shown), put("rules", 0, script), put("pad", 0, pad), put("arrival", 0), put("back", 0, back), gate);
        // Both hang from the same group, which is what they share.
        Entity two = place("machine", 9);
        editor.selectAll(List.of(now(one), now(two)));
        editor.group();
        for (Scene scene : List.of(editor.scene(), played())) for (Entity each : List.of(one, two)) {
            String own = " @" + each.id();
            List<Entity> parts = scene.entities().stream().filter(e -> above(e, each)).toList();
            java.util.function.Function<String, Entity> part = name -> parts.stream().filter(e -> e.name.equals(name)).findFirst().orElseThrow();
            assertEquals("a" + own, part.apply("relay").get(Relay.class).on);
            assertEquals("b" + own, part.apply("counter").get(Counter.class).on);
            assertEquals("d" + own, part.apply("timer").get(Timer.class).signal);
            assertEquals(List.of("e" + own), part.apply("scene").get(Cutscene.class).sends());
            Script code = part.apply("rules").get(Script.class);
            assertNull(code.mistake(), code.text + "\n" + (code.mistake() == null ? "" : code.mistake().text + " " + code.mistake().line));
            assertEquals(List.of("a" + own), code.sends());
            assertEquals(List.of("e" + own), code.hears());
            assertTrue(code.text.contains("show(\"e\")"), "that is what the players read");
            assertSame(part.apply("gate"), code.named("gate"));
            assertSame(part.apply("arrival"), part.apply("pad").get(Teleporter.class).target());
            assertSame(part.apply("gate"), part.apply("back").get(Teleporter.class).target());
        }
    }

    // ---- What changes ----

    @Test
    void aChangeInTheBlueprintGoesEverywhereAndWhatIsDifferentStays() {
        Entity one = door(), two = place("door", 20);
        editor.change(() -> {
            child(two, "gate").get(Mover.class).moveY = 7;
            child(two, "gate").transform.position.z = 3;
            child(two, "button").name = "lever";
            two.transform.yaw(1);
        });
        String level = editor.text();
        rewrite("door", scene -> {
            Entity gate = scene.entities().stream().filter(e -> e.name.equals("gate")).findFirst().orElseThrow();
            gate.get(Mover.class).moveY = -9;
            gate.get(Mover.class).seconds = 5;
            gate.transform.position.set(1, 1, 1);
            Entity bell = scene.create("bell");
            bell.parent(gate);
            bell.add(trigger("open, ring"));
        });
        assertEquals(level.replaceAll("\"parts\": \\{[^}]*}", ""), editor.text().replaceAll("\"parts\": \\{[^}]*}", ""), "the level says the same, but for the numbers of the new parts");
        Entity first = child(now(one), "gate"), second = child(now(two), "gate");
        assertEquals(-9, first.get(Mover.class).moveY);
        assertEquals(7, second.get(Mover.class).moveY);
        assertEquals(5, second.get(Mover.class).seconds);
        assertEquals(1, first.transform.position.z);
        assertEquals(3, second.transform.position.z);
        assertEquals("open @" + two.id() + ", ring @" + two.id(), child(now(two), "bell").get(Trigger.class).signal);
        assertEquals(child(now(two), "gate"), child(now(two), "bell").parent());
        child(now(two), "lever");
        // Undoing goes back in the level, and not in the blueprint.
        assertTrue(editor.undo());
        assertEquals(-9, child(now(two), "gate").get(Mover.class).moveY);
        child(now(two), "bell");
        assertTrue(editor.redo());
        assertEquals(7, child(now(two), "gate").get(Mover.class).moveY);
        assertTrue(editor.different(child(now(two), "gate")) && editor.different(now(two)) && !editor.different(now(one)));
        editor.select(child(now(two), "gate"));
        editor.restore();
        assertEquals(-9, child(now(two), "gate").get(Mover.class).moveY);
        child(now(two), "lever");
        editor.select(now(two));
        editor.restore();
        child(now(two), "button");
        assertFalse(editor.different(now(two)));
        assertEquals(20, now(two).transform.position.x);
    }

    @Test
    void theSignalsOfOneCanBeOthers() {
        door();
        Entity two = place("door", 20);
        editor.change(() -> child(two, "gate").get(Mover.class).on = "lever, open @" + two.id());
        editor = new SceneEditor(serializer, editor.text(), library());
        assertEquals("lever, open @" + two.id(), child(now(two), "gate").get(Mover.class).on);
        editor.select(now(two));
        editor.duplicate(5);
        Entity three = editor.selected();
        assertNotEquals(two.id(), three.id());
        assertEquals("lever, open @" + three.id(), child(three, "gate").get(Mover.class).on);
        assertEquals("open @" + three.id(), child(three, "button").get(Trigger.class).signal);
        String level = editor.text();
        assertEquals(3, editor.scene().all(Placed.class).size());
        assertEquals(level, new SceneEditor(serializer, level, library()).text());
    }

    @Test
    void copiesAndPiecesOfThem() {
        Entity one = door();
        Entity lever = put("lever", 9, trigger("open @" + one.id()));
        editor.selectAll(List.of(now(one), now(lever)));
        Scene piece = serializer.read(editor.pack());
        Entity[] pasted = new Entity[1];
        editor.change(() -> SceneEditor.unpack(serializer, piece, pasted[0] = editor.scene().create("pasted"), editor.blueprints()::shared));
        Entity copy = editor.scene().all(Placed.class).getLast().entity();
        assertNotEquals(one.id(), copy.id());
        assertEquals("open @" + copy.id(), child(pasted[0], "lever").get(Trigger.class).signal, "what was copied together still belongs together");
        assertEquals("open @" + copy.id(), child(copy, "gate").get(Mover.class).on);
        assertFalse(editor.different(copy));
        // In a file for any game there is nothing of the blueprint.
        editor.select(now(one));
        assertFalse(editor.packLoose().contains("\"placed\"") || editor.packLoose().contains("\"part\""));
        assertTrue(editor.packLoose().contains("gate"));
        // A part alone is one object more, that hangs from where it was.
        editor.select(child(now(one), "gate"));
        editor.duplicate(1);
        assertNull(editor.selected().get(Part.class));
        String level = editor.text();
        assertEquals(level, new SceneEditor(serializer, level, library()).text());
        Entity again = new SceneEditor(serializer, level, library()).scene().entity(editor.selected().id());
        assertEquals(one.id(), again.parent().id());
    }

    @Test
    void aSharedSignalIsTheSameInWhatIsPasted() {
        Entity one = door();
        rewrite("door", scene -> scene.all(Blueprint.class).getFirst().shared = "open");
        editor.select(now(one));
        Scene piece = serializer.read(editor.pack());
        editor.change(() -> SceneEditor.unpack(serializer, piece, editor.scene().create("pasted"), editor.blueprints()::shared));
        for (Placed placed : editor.scene().all(Placed.class)) assertEquals("open", child(placed.entity(), "gate").get(Mover.class).on);
        assertEquals(2, editor.scene().all(Placed.class).size());
    }

    @Test
    void cutLooseItIsOnlyObjects() {
        Entity inner = door();
        Entity house = make("house", now(inner), put("roof", 3, new BoxCollider(5, 1, 5)));
        Entity other = place("house", 40);
        editor.change(() -> child(other, "gate").get(Mover.class).moveY = 3);
        String before = serializer.write(played());
        editor.select(other);
        editor.loosen();
        assertEquals(before, serializer.write(played()).replace("\"scoped\": true,\n  ", "\"scoped\": true,\n  "), "nothing changes in the match");
        assertNull(now(other).get(Placed.class));
        // The door in it is still a door, with what was different.
        Entity door = child(now(other), "gate").parent();
        assertNotNull(door.get(Placed.class));
        assertEquals("open @" + door.id(), child(door, "gate").get(Mover.class).on);
        rewrite("door", scene -> scene.all(Mover.class).getFirst().seconds = 8);
        assertEquals(8, child(now(door), "gate").get(Mover.class).seconds);
        assertEquals(3, child(now(door), "gate").get(Mover.class).moveY);
        assertEquals(8, child(now(house), "gate").get(Mover.class).seconds);
        assertTrue(editor.undo());
        assertNotNull(now(other).get(Placed.class));
    }

    @Test
    void whatIsOfABlueprintStaysTogether() {
        Entity one = door(), gate = child(one, "gate");
        editor.select(gate);
        assertFalse(editor.delete());
        assertNotNull(now(gate));
        assertFalse(editor.group());
        assertFalse(editor.makes());
        assertFalse(SceneEditor.hang(gate, null));
        editor.select(null);
        assertSame(one, editor.whole(gate), "first all of it");
        editor.select(one);
        assertSame(gate, editor.whole(gate), "and then the part");
        // Something else may hang from a part, also after the part is gone.
        Entity lamp = put("lamp", 0);
        assertTrue(SceneEditor.hang(lamp, gate));
        editor = new SceneEditor(serializer, editor.text(), library());
        assertEquals("gate", now(lamp).parent().name);
        rewrite("door", scene -> scene.entities().stream().filter(e -> e.name.equals("gate")).findFirst().orElseThrow().remove());
        assertEquals(one.id(), now(lamp).parent().id());
    }

    // ---- One inside another ----

    @Test
    void oneInsideAnother() {
        door();
        Entity left = editor.selected(), right = place("door", 10);
        Entity house = make("house", now(left), now(right), put("bell", 0, trigger("open @" + left.id() + ", ring")), put("alarm", 0, mover("ring")));
        Entity other = place("house", 50);
        for (Entity each : List.of(now(house), now(other))) {
            List<Entity> gates = editor.scene().entities().stream().filter(e -> e.name.equals("gate") && above(e, each)).toList();
            assertEquals(2, gates.size());
            for (Entity gate : gates) assertEquals("open @" + gate.parent().id(), gate.get(Mover.class).on);
            assertEquals("open @" + gates.getFirst().parent().id() + ", ring @" + each.id(), child(each, "bell").get(Trigger.class).signal, "the bell of each house opens its first door");
        }
        // Three changes: in the door, of the house in one of its doors, and of the level in one house.
        rewrite("house", scene -> scene.all(Mover.class).stream().filter(m -> m.entity().name.equals("gate")).findFirst().orElseThrow().moveY = 5);
        editor.change(() -> child(now(other), "alarm").get(Mover.class).moveY = 6);
        rewrite("door", scene -> scene.all(Mover.class).getFirst().seconds = 7);
        List<Mover> all = editor.scene().all(Mover.class);
        assertEquals(6, all.size());
        assertEquals(List.of(5f, -4f, -4f, 5f, -4f, 6f), all.stream().map(m -> m.moveY).toList());
        assertEquals(4, all.stream().filter(m -> m.seconds == 7).count());
        String level = editor.text();
        assertEquals(level, new SceneEditor(serializer, level, library()).text());
        assertEquals(serializer.write(played()), serializer.write(played()), "always with the same numbers");
    }

    private static String file(String name, String... inside) {
        StringBuilder text = new StringBuilder("{\"format\":1,\"entities\":[{\"id\":1,\"name\":\"" + name + "\",\"position\":[0,0,0],\"rotation\":[0,0,0,1],\"scale\":[1,1,1],\"components\":[{\"type\":\"blueprint\",\"data\":{}}]}");
        for (int i = 0; i < inside.length; i++) text.append(",{\"id\":").append(i + 2).append(",\"name\":\"in\",\"parent\":1,\"position\":[0,0,0],\"rotation\":[0,0,0,1],\"scale\":[1,1,1],\"components\":[{\"type\":\"placed\",\"data\":{\"blueprint\":\"").append(inside[i]).append("\"}}]}");
        return text.append("]}").toString();
    }

    private static String level(String name, String data) {
        return "{\"format\":1,\"entities\":[{\"id\":7,\"name\":\"" + name + "\",\"position\":[0,0,0],\"rotation\":[0,0,0,1],\"scale\":[1,1,1],\"components\":[{\"type\":\"placed\",\"data\":{\"blueprint\":\"" + name + "\"" + data + "}}]}]}";
    }

    @Test
    void circlesAndTowersAreRefused() {
        files.put("a", file("a", "b"));
        files.put("b", file("b", "c"));
        files.put("c", file("c", "a"));
        files.put("self", file("self", "self"));
        for (String name : List.of("a", "b", "c", "self")) {
            assertTrue(library().wrong(name).startsWith("The blueprint contains itself: "), library().wrong(name));
            assertThrows(IllegalArgumentException.class, () -> library().play(level(name, "")));
        }
        files.put("t1", file("t1"));
        for (int i = 2; i <= 20; i++) files.put("t" + i, file("t" + i, "t" + (i - 1)));
        Blueprints library = library();
        assertNotNull(library.wrong("t20"));
        assertNull(library().wrong("t8"));
        assertNull(library.wrong("t8"), "those below are right, whoever asked first");
        assertNotNull(library.wrong("t9"));
        assertTrue(library.contains("t8", "t1") && !library.contains("t1", "t8"));
        // Eight files that together have as many parts as there are stars.
        files.put("s1", file("s1"));
        String[] many = new String[60];
        for (int i = 2; i <= 8; i++) {
            java.util.Arrays.fill(many, "s" + (i - 1));
            files.put("s" + i, file("s" + i, many));
        }
        assertTimeoutPreemptively(java.time.Duration.ofSeconds(5), () -> assertEquals("The blueprint is too large", library().wrong("s8")));
    }

    @Test
    void theEditorKeepsWhatItCannotPlace() {
        Entity one = door();
        editor.change(() -> child(now(one), "gate").get(Mover.class).moveY = 3);
        String level = editor.text(), door = files.remove("door");
        SceneEditor without = new SceneEditor(serializer, level, library());
        assertEquals(List.of(new Blueprints.Missing(one.id(), "There is no blueprint with the name door")), without.missing());
        assertEquals(1, without.scene().entities().size());
        without.change(() -> without.scene().create("tree"));
        String saved = without.text();
        assertEquals("There is no blueprint with the name door", assertThrows(IllegalArgumentException.class, () -> library().play(saved)).getMessage());
        files.put("door", door);
        without.blueprints(library());
        assertEquals(List.of(), without.missing());
        assertEquals(3, without.scene().all(Mover.class).getFirst().moveY);
        assertEquals(4, without.scene().entities().size());
    }

    /** Whatever a file says, it is refused or it is a level, and it never takes long. */
    @Test
    void hostileFiles() {
        door();
        String good = files.get("door"), level = editor.text();
        for (String data : List.of(",\"parts\":null", ",\"parts\":{\"2\":7}", ",\"parts\":{\"2\":-1}", ",\"parts\":{\"2\":2147483647}", ",\"parts\":{\"x\":3}", ",\"parts\":3", ",\"changes\":3", ",\"changes\":{\"\":{\"set\":{\"mover\":{\"moveY\":1e30}}}}",
                ",\"changes\":{\"2\":{\"position\":[1]}}", ",\"changes\":{\"2\":{\"name\":null}}", ",\"changes\":{\"9\":7}", ",\"changes\":{\"2\":{\"set\":{\"mover\":{\"moveY\":\"NaN\"}}}}", ",\"changes\":{\"2\":{\"set\":{\"trigger\":[]}}}")) {
            for (String id : List.of("2", child(editor.selected(), "gate").id() + "", child(editor.selected(), "button").id() + "")) tried(level("door", data.replace("\"2\"", "\"" + id + "\"")));
        }
        for (String name : List.of("null", "../../secret", "")) tried(level(name, ""));
        Random random = new Random(5);
        for (int round = 0; round < 1500; round++) {
            files.put("door", round % 2 == 0 ? damaged(good, random) : good);
            tried(round % 2 == 0 ? level : damaged(level, random));
        }
    }

    private static String damaged(String text, Random random) {
        String[] parts = {"\"", "{", "}", "1", "-9", "null", "[]", "{}", "\"placed\"", "\"part\"", "\"parent\": 99,", "1e99", "\"door\""};
        StringBuilder out = new StringBuilder(text);
        for (int i = random.nextInt(3); i >= 0; i--) {
            int at = random.nextInt(out.length()), until = Math.min(out.length(), at + random.nextInt(12));
            out.replace(at, until, parts[random.nextInt(parts.length)]);
        }
        return out.toString();
    }

    private void tried(String level) {
        try {
            serializer.read(library().play(level));
        } catch (IllegalArgumentException e) {
            if (e.getMessage() == null) throw new AssertionError(level, e);
        }
        try {
            SceneEditor opened = new SceneEditor(serializer, level, library());
            serializer.read(library().edit(opened.text(), new ArrayList<>()));
        } catch (IllegalArgumentException e) {
            if (e.getMessage() == null) throw new AssertionError(level, e);
        }
    }

    @Test
    void withSeveralSelectedNothingIsLost() {
        Entity one = door(), two = place("door", 20), lamp = put("lamp", 3);
        editor.change(() -> {
            child(now(one), "gate").get(Mover.class).moveY = 1;
            child(now(two), "gate").get(Mover.class).moveY = 2;
        });
        List<Integer> before = editor.scene().entities().stream().map(Entity::id).sorted().toList();
        editor.selectAll(List.of(now(lamp), now(one), now(two)));
        editor.restore();
        assertEquals(before, editor.scene().entities().stream().map(Entity::id).sorted().toList());
        assertEquals(3, editor.selection().size());
        assertEquals(1, child(now(one), "gate").get(Mover.class).moveY);
        assertEquals(-4, child(now(two), "gate").get(Mover.class).moveY);
        editor.loosen();
        assertEquals(before, editor.scene().entities().stream().map(Entity::id).sorted().toList());
        assertEquals(3, editor.selection().size());
        assertTrue(editor.scene().all(Placed.class).isEmpty() && editor.scene().all(Part.class).isEmpty());
    }

    @Test
    void changesOfWhatIsNoPartDoNothing() {
        door();
        for (String key : List.of("9", "", "1", "7", "/", "0", "9/9")) for (String value : List.of("{}", "{\"name\":\"x\",\"position\":[1,2,3]}", "{\"set\":{\"mover\":{\"moveY\":3}},\"unset\":{\"mover\":[\"on\"]}}")) {
            Scene scene = serializer.read(library().play(level("door", ",\"changes\":{\"" + key + "\":" + value + "},\"parts\":{\"" + key + "\":7}")));
            assertEquals(3, scene.entities().size(), key);
            assertEquals("door", scene.entity(7).name);
            assertEquals(0, scene.entity(7).transform.position.x);
        }
    }

    @Test
    void oneThatIsASingleObject() {
        Entity lone = make("lone", put("lone", 4, trigger("open"), new BoxCollider(1, 2, 3)));
        Entity other = place("lone", 9);
        lampOn(other);
        editor.change(() -> now(other).get(BoxCollider.class).height = 5);
        SceneEditor again = new SceneEditor(serializer, editor.text(), library());
        assertEquals(sorted(editor.scene()), sorted(again.scene()));
        for (Scene scene : List.of(again.scene(), played())) {
            assertEquals(5, scene.entity(other.id()).get(BoxCollider.class).height);
            assertEquals(2, scene.entity(lone.id()).get(BoxCollider.class).height);
            assertEquals("open @" + other.id(), scene.entity(other.id()).get(Trigger.class).signal);
            assertNull(scene.entity(other.id()).parent());
            assertEquals(3, scene.entities().size());
        }
    }

    private void lampOn(Entity of) {
        Entity lamp = put("lamp", 0);
        editor.change(() -> SceneEditor.hang(now(lamp), now(of)));
    }

    @Test
    void aCopiedPartIsNotLost() {
        Entity one = door();
        editor.select(child(now(one), "gate"));
        editor.duplicate(1);
        editor.duplicate(1);
        int count = editor.scene().entities().size();
        assertEquals(5, count);
        SceneEditor again = new SceneEditor(serializer, editor.text(), library());
        assertEquals(sorted(editor.scene()), sorted(again.scene()));
    }

    @Test
    void marksThatAreNoNumberBelongToNobody() {
        Entity one = door();
        put("a", 0, trigger("x @/, y @/5, z @999999999, w @0, v @1234567890"));
        for (String signal : List.of("x @/", "y @/5", "y @//", "z @999999999", "w @0", "v @1234567890", "@", " @")) assertFalse(Blueprints.isPrivate(editor.scene(), signal), signal);
        assertTrue(Blueprints.isPrivate(editor.scene(), "open @" + one.id()));
        editor.select(now(one));
        editor.duplicate(1);
        library().play(editor.text());
    }

    /** Neither hanging it from something nor taking it to a file turns what has another size. */
    @Test
    void whatIsScaledKeepsItsTurn() {
        Entity one = put("statue", 0), two = put("lamp", 3);
        editor.change(() -> {
            one.transform.rotation.rotationYXZ(0.7f, -0.6f, 0.2f);
            one.transform.scale.set(2, 3, 1.5f);
        });
        var before = one.worldMatrix();
        Entity made = make("both", one, two);
        assertTrue(before.equals(now(one).worldMatrix(), 1e-4f), before + " and " + now(one).worldMatrix());
        editor.select(made);
        editor.loosen();
        editor.select(now(one));
        Entity packed = SceneEditor.root(serializer.read(editor.pack()));
        assertTrue(before.setTranslation(0, 0, 0).equals(packed.worldMatrix().setTranslation(0, 0, 0), 1e-4f), before + " and " + packed.worldMatrix());
    }

    // ---- What was there before ----

    @Test
    void aLevelWithoutThemStaysTheSame() {
        put("button", 0, trigger("open"));
        String level = editor.text();
        assertSame(level, library().play(level));
        assertEquals(level, new SceneEditor(serializer, level, library()).text());
        assertFalse(level.contains("scoped") || level.contains("lean"));
    }

    /** Random work, saved and opened again after each step: it is always the same scene. */
    @Test
    void savingAndOpeningIsTheSameScene() {
        for (int seed = 0; seed < 12; seed++) {
            Random random = new Random(seed);
            files.clear();
            editor = new SceneEditor(serializer, serializer.write(new Scene()), library());
            door();
            for (int step = 0; step < 40; step++) {
                List<Entity> all = List.copyOf(editor.scene().entities());
                Entity any = all.isEmpty() ? null : all.get(random.nextInt(all.size()));
                List<String> names = List.copyOf(files.keySet());
                String name = names.get(random.nextInt(names.size()));
                editor.select(any);
                switch (random.nextInt(10)) {
                    case 0, 1 -> place(name, random.nextInt(40));
                    case 2 -> editor.duplicate(1);
                    case 3 -> {
                        if (any != null) editor.change(() -> any.transform.position.y += 1);
                    }
                    case 4 -> editor.turn(0.5f);
                    case 5 -> editor.loosen();
                    case 6 -> editor.undo();
                    case 7 -> editor.redo();
                    case 8 -> {
                        int id = random.nextInt(100);
                        rewrite(name, scene -> scene.create("new " + id).parent(scene.all(Blueprint.class).getFirst().entity()));
                    }
                    default -> {
                        if (any != null && editor.makes() && files.size() < 5) make("made " + files.size(), any);
                    }
                }
                if (editor.scene().entities().size() > 400) editor.undo();
                String told = "seed " + seed + ", step " + step, text = editor.text();
                SceneEditor again = new SceneEditor(serializer, text, library());
                assertEquals(List.of(), again.missing(), told);
                assertEquals(sorted(editor.scene()), sorted(again.scene()), told);
                assertEquals(text, again.text(), told);
            }
        }
    }

    /** The order of the objects may be another one. */
    private List<String> sorted(Scene scene) {
        List<String> all = new ArrayList<>();
        for (Entity entity : scene.entities()) {
            StringBuilder out = new StringBuilder(entity.id() + " " + entity.name + " " + (entity.parent() == null ? 0 : entity.parent().id()) + " " + entity.transform.position + entity.transform.rotation);
            for (Component component : entity.components()) if (!(component instanceof Placed)) out.append(" ").append(serializer.type(component)).append(component instanceof Trigger t ? t.signal : component instanceof Mover m ? m.on : "");
            all.add(out.toString());
        }
        all.sort(null);
        return all;
    }
}
