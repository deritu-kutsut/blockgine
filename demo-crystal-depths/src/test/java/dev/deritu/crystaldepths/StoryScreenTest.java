package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.input.Pad;
import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.Tasks;
import dev.deritu.blockgine.minecraft.MobFiles;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.UiPainter;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The windows of the conversations and of the tasks in a real match, with real keys and a pretended gamepad. */
class StoryScreenTest {
    @TempDir
    Path folder;
    private DepthsApp app;
    private final boolean[] held = new boolean[Pad.Button.values().length];
    private final List<String> texts = new ArrayList<>();
    private final java.util.Map<String, float[]> places = new java.util.HashMap<>();
    private final java.util.Set<String> sliding = new java.util.TreeSet<>();
    private String sounds = "";
    private int triangles;
    private boolean noticed;

    @BeforeEach
    void open() throws Exception {
        app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> sounds += name + " ", folder, "Ana", "en_us", () -> {});
        app.action("games");
        app.action("game create");
        app.gameName("Town");
        app.action("game name save");
        Path scenes = folder.resolve("games/my-game-2/scenes");
        try (var files = Files.list(scenes)) {
            Files.writeString(files.findFirst().orElseThrow(), Level.serializer().write(town()));
        }
        app.action("levels");
    }

    @AfterEach
    void close() {
        app.close();
    }

    private static Scene town() {
        Scene level = Level.blank(2);
        Vector3f start = Rooms.of(level).entrance(0);
        Entity mira = level.create("Mira");
        mira.transform.position.set(start.x, 0, start.z + 1.6f);
        mira.add(new ModelRenderer()).model = MobFiles.model("cow");
        Talker who = mira.add(new Talker());
        Talker.Line hello = new Talker.Line(1, "Good morning"), work = new Talker.Line(2, "Take this"), end = new Talker.Line(3, "How is it going?");
        hello.begins = end.begins = true;
        Talker.When fresh = new Talker.When(Talker.When.Kind.TASK_NEW, "gems", 1);
        hello.when.add(fresh);
        hello.answers.add(new Talker.Answer("Work?", 2));
        hello.answers.add(new Talker.Answer("Nothing", 0));
        work.does.add(new Talker.Deed(Talker.Deed.Kind.START, "gems", 1));
        work.does.add(new Talker.Deed(Talker.Deed.Kind.GIVE, "apple", 1));
        who.lines.addAll(List.of(hello, work, end));
        Tasks tasks = level.create("Tasks").add(new Tasks());
        Tasks.Step bring = new Tasks.Step(Tasks.Kind.BRING, "Two emeralds for Mira", "emerald", 2);
        bring.who = "Mira";
        Tasks.Task gems = new Tasks.Task("gems", "Green stones", bring);
        gems.coins = 20;
        tasks.tasks.add(gems);
        return level;
    }

    private void frame() throws Exception {
        app.frame(0.034f, 1280, 720);
        texts.clear();
        places.clear();
        triangles = 0;
        app.drawInterface(new UiPainter() {
            public void rect(float x, float y, float w, float h, float radius, int color) {}

            public void ellipse(float x, float y, float w, float h, int color) {}

            public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
                texts.add(text);
                if (align == 2 && textWidth(text, size, bold) > w + 0.01f) sliding.add(text);
                places.put(text, new float[] {align == 2 ? x + w - text.length() * size / 2 : x, y, align == 2 ? x + w : x + text.length() * size / 2, y + h});
                noticed |= text.equals("New task: Green stones");
            }

            public void lines(List<Line> lines, float x, float y, float w, float h) {}

            public void image(String image, float x, float y, float w, float h, int tint) {}

            public void model(List<Triangle> model, float x, float y, float w, float h) {
                triangles += model.size();
            }
        });
    }

    private void until(String what, BooleanSupplier done) throws Exception {
        for (int i = 0; i < 1500 && !done.getAsBoolean(); i++) {
            frame();
            Thread.sleep(1);
        }
        assertTrue(done.getAsBoolean(), what + ": " + texts);
    }

    /** As the platform does it: for the hero, and then for the windows. */
    private void press(String key) throws Exception {
        if (!app.key(key, false)) app.input().press(key);
        frame();
        app.input().release(key);
        for (int i = 0; i < 3; i++) frame();
    }

    private void press(Pad.Button button) throws Exception {
        held[button.ordinal()] = true;
        for (int i = 0; i < 3; i++) frame();
        held[button.ordinal()] = false;
        for (int i = 0; i < 3; i++) frame();
    }

    private boolean says(String text) {
        return texts.stream().anyMatch(each -> each.contains(text));
    }

    private void play() throws Exception {
        app.action("level play");
        until("the match", () -> app.view() != null && app.view().time() > 4 && says("Talk to Mira"));
    }

    @Test
    void somebodyIsTalkedToWithTheKeysAndTheTaskIsOnTheScreen() throws Exception {
        play();
        assertTrue(says("E  Talk to Mira") && texts.contains("!"), "a hint, and a mark over her: " + texts);
        assertFalse(says("Good morning"));
        press("key.e");
        until("her words", () -> says("Good morning"));
        assertEquals("TALK", app.items.name());
        assertTrue(says("Mira") && says("Work?") && says("Nothing") && triangles > 0, "and her picture: " + texts);
        assertTrue(sounds.contains("cow.ambient"), sounds);
        press("key.e");
        press("key.enter");
        assertTrue(says("Good morning"), "with two answers there is no only way to go on");
        press("key.1");
        until("the next words", () -> says("Take this") && says("Goodbye"));
        until("the task", () -> says("Green stones") && says("Two emeralds for") && says("Mira  0/2"));
        assertFalse(says("Talk to Mira"), "no hint while they talk");
        assertTrue(noticed, "and a message");
        press("key.enter");
        until("it is over", () -> !app.items.isOpen());
        assertTrue(texts.contains("!"), "she has something else to say");
        press("key.j");
        assertEquals("TASKS", app.items.name());
        assertTrue(texts.contains("Tasks") && says("Reward") && texts.contains("20"), texts.toString());
        assertTrue(texts.contains(">"), "the step of now has its mark: " + texts);
        press("key.j");
        assertFalse(app.items.isOpen());
        app.input().choose("tasks", false, "key.k");
        press("key.j");
        assertFalse(app.items.isOpen());
        press("key.k");
        assertEquals("TASKS", app.items.name());
        assertTrue(app.back() && !app.items.isOpen());
        // Escape ends it, and asks for no pause.
        press("key.e");
        until("again", () -> says("How is it going?"));
        assertTrue(app.back());
        until("it ends", () -> !app.items.isOpen());
        frame();
        assertFalse(says("Paused"));
        assertFalse(texts.contains("!"));
    }

    @Test
    void theGamepadTalksAndOpensTheTasksFromThePause() throws Exception {
        app.pad(state -> {
            System.arraycopy(held, 0, state.down, 0, held.length);
            return true;
        });
        play();
        press(Pad.Button.X);
        until("her words", () -> says("Good morning"));
        assertEquals("TALK Answer 1", app.focus.last().name());
        press(Pad.Button.DOWN);
        assertEquals("TALK Answer 2", app.focus.last().name());
        press(Pad.Button.UP);
        press(Pad.Button.A);
        until("the next words", () -> says("Take this"));
        press(Pad.Button.B);
        until("it ends", () -> !app.items.isOpen());
        press(Pad.Button.START);
        assertTrue(says("Paused") && texts.contains("Tasks"), texts.toString());
        for (int i = 0; i < 14 && !(app.focus.on() && app.focus.last().name().contains("Pause tasks")); i++) press(app.focus.on() && app.focus.last().name().contains("Leave") ? Pad.Button.LEFT : Pad.Button.DOWN);
        press(Pad.Button.A);
        assertEquals("TASKS", app.items.name(), app.focus.last().name());
        press(Pad.Button.B);
        assertFalse(app.items.isOpen());
        app.input().choose("tasks", true, "pad.r3");
        press(Pad.Button.R3);
        assertEquals("TASKS", app.items.name());
    }

    /** With others in the match Enter opens the chat. */
    @Test
    void enterAnswersAndDoesNotOpenTheChat() throws Exception {
        app.action("level host");
        until("the match", () -> app.view() != null && says("Talk to Mira"));
        press("key.e");
        until("her words", () -> says("Good morning"));
        press("key.1");
        until("the next words", () -> says("Take this"));
        press("key.enter");
        until("it is over", () -> !app.items.isOpen());
        frame();
        assertFalse(app.company.writing(), "the last words were answered");
        press("key.enter");
        assertTrue(app.company.writing());
    }

    @Test
    void theTaskIsNotUnderTheKeys() throws Exception {
        Scene level = town();
        // With an area there is a map, and the task goes under it.
        Entity room = level.create("room");
        room.transform.position.set(Rooms.of(level).entrance(0).x, 0, Rooms.of(level).entrance(0).z);
        room.add(new Area());
        Tasks.Task gems = Story.tasks(level).get(0);
        gems.on = "start";
        gems.steps.get(0).text = "Follow the shore to the old landing and look for whoever left the boat there";
        try (var files = Files.list(folder.resolve("games/my-game-2/scenes"))) {
            Files.writeString(files.findFirst().orElseThrow(), Level.serializer().write(level));
        }
        play();
        until("both", () -> says("Click  Use item") && says("Green stones") && says("Turn    "));
        for (String one : places.keySet()) for (String other : places.keySet()) {
            boolean task = one.equals("Green stones") || one.contains("Turn    ") || gems.steps.get(0).text.contains(one.replace("...", "")), key = other.matches("(Click|Right click|Space|F|E|I)  .+");
            float[] a = places.get(one), b = places.get(other);
            if (task && key) assertTrue(a[2] <= b[0] || b[2] <= a[0] || a[3] <= b[1] || b[3] <= a[1], one + " is over " + other);
        }
    }

    @Test
    void aLongTaskStaysStillInItsPlace() throws Exception {
        for (String text : List.of("Find the moon shells and take them to Marta, at the bottom of the lake", "Follow the shore to the old landing ".repeat(12), "a".repeat(400))) {
            Scene level = town();
            Tasks.Task gems = Story.tasks(level).get(0);
            gems.on = "start";
            gems.steps.get(0).text = text;
            gems.steps.get(0).count = 1;
            try (var files = Files.list(folder.resolve("games/my-game-2/scenes"))) {
                Files.writeString(files.findFirst().orElseThrow(), Level.serializer().write(level));
            }
            play();
            until("the task", () -> says("Green stones"));
            assertEquals(java.util.Set.of(), sliding, "too wide for their place");
            assertEquals(text.length() > 100, texts.stream().anyMatch(line -> line.endsWith("...") && text.startsWith(line.substring(0, 1))), texts.toString());
            if (text.length() < 100) assertTrue(says("bottom of") && says("lake"), texts.toString());
            app.action("leave");
            app.action("levels");
        }
    }

    @Test
    void aStepWithoutWordsLeavesNoLonelyMark() throws Exception {
        Scene level = town();
        Tasks.Task gems = Story.tasks(level).get(0);
        gems.steps.get(0).text = "";
        gems.steps.get(0).count = 1;
        try (var files = Files.list(folder.resolve("games/my-game-2/scenes"))) {
            Files.writeString(files.findFirst().orElseThrow(), Level.serializer().write(level));
        }
        play();
        press("key.e");
        until("her words", () -> says("Good morning"));
        press("key.1");
        until("the task", () -> says("Green stones"));
        press("key.enter");
        until("it is over", () -> !app.items.isOpen());
        press("key.j");
        assertTrue(texts.contains("Tasks") && says("Reward"), texts.toString());
        assertFalse(texts.contains(">"), texts.toString());
    }
}
