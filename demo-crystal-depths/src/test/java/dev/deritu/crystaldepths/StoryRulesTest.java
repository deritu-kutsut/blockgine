package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.Talker.Answer;
import dev.deritu.blockgine.logic.Talker.Deed;
import dev.deritu.blockgine.logic.Talker.Line;
import dev.deritu.blockgine.logic.Talker.When;
import dev.deritu.blockgine.logic.TaskBook;
import dev.deritu.blockgine.logic.Tasks;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Conversations and tasks as the server has them, with clients that may send anything. */
class StoryRulesTest {
    private static final float STEP = 1 / 60f;

    private static final class Play {
        final CrystalDepthsGame game;
        final Items items;
        final List<GameEvent> events = new ArrayList<>();
        Progress saved;
        int sequence;

        Play(Scene level, Progress progress, String... players) {
            items = Items.of(level);
            game = new CrystalDepthsGame(Level.serializer().read(Level.serializer().write(level)), "file", progress, p -> saved = p);
            for (int i = 0; i < players.length; i++) game.join(i + 1, players[i]);
            run(0.2f);
        }

        void press(int id, int buttons) {
            press(id, 0, buttons);
            tick();
        }

        void press(int id, float x, int buttons) {
            game.input(id, new InputCommand(++sequence, x, 0, 0, buttons), STEP);
        }

        void tick() {
            game.tick(STEP);
            events.addAll(game.drainEvents());
        }

        void run(float seconds) {
            for (int i = 0; i < Math.round(seconds / STEP); i++) tick();
        }

        void talk(int id) {
            press(id, CrystalDepthsGame.INTERACT);
            press(id, 0);
        }

        void answer(int id, int index) {
            press(id, Orders.order(Orders.ANSWER, index, (int) stat(id, "talkTurn")));
            press(id, 0);
        }

        float stat(int id, String name) {
            return game.stats(id).getOrDefault(name, 0f);
        }

        long events(String name) {
            return events.stream().filter(e -> e.name().equals(name)).count();
        }

        int has(int id, String item) {
            Map<String, Float> stats = game.stats(id);
            int count = 0;
            for (int slot = 0; slot < Orders.BAG; slot++) if (DepthsBot.at(stats, slot, items) == items.find(item)) count += Math.max(1, DepthsBot.slot(stats, "many" + slot));
            return count;
        }
    }

    private static Entity put(Scene level, String name, float x, float z, Component component) {
        Entity entity = level.create(name);
        entity.transform.position.set(x, 0, z);
        entity.add(component);
        return entity;
    }

    private static Line line(int id, String text, boolean begins, Answer... answers) {
        Line line = new Line(id, text);
        line.begins = begins;
        line.answers.addAll(List.of(answers));
        return line;
    }

    /** Next to where the players start, somebody who gives an apple and coins once, sells nothing for a diamond, and starts a task. */
    private static Talker mira(Scene level) {
        Talker who = put(level, "Mira", start(level).x, start(level).z + 1.6f, new Talker()).get(Talker.class);
        who.lines.add(line(1, "Hello", true, new Answer("Give me something", 2), new Answer("For a diamond", 3), new Answer("Bye", 0), new Answer("Work?", 4)));
        Line gift = line(2, "Here", false, new Answer("Back", 1), new Answer("", 0));
        gift.does.add(new Deed(Deed.Kind.GIVE, "apple", 2));
        gift.does.add(new Deed(Deed.Kind.COINS, "", 7));
        gift.does.add(new Deed(Deed.Kind.SIGNAL, "gift", 1));
        Line buys = line(3, "Thanks", false);
        buys.does.add(new Deed(Deed.Kind.TAKE, "minecraft:diamond", 1));
        Line work = line(4, "Bring me two emeralds", false);
        work.when.add(new When(When.Kind.TASK_NEW, "gems", 1));
        work.does.add(new Deed(Deed.Kind.START, "gems", 1));
        who.lines.addAll(List.of(gift, buys, work));
        return who;
    }

    private static org.joml.Vector3f start(Scene level) {
        return Rooms.of(level).entrance(0);
    }

    private static Tasks tasks(Scene level) {
        Tasks tasks = put(level, "Tasks", 0, 0, new Tasks()).get(Tasks.class);
        Tasks.Step bring = new Tasks.Step(Tasks.Kind.BRING, "Two emeralds for Mira", "emerald", 2);
        bring.who = "Mira";
        Tasks.Task gems = new Tasks.Task("gems", "Green stones", bring);
        gems.coins = 20;
        gems.item = "iron_sword";
        gems.signal = "paid";
        tasks.tasks.add(gems);
        return tasks;
    }

    @Test
    void aGiftIsGivenOnceAndOnlyWhatWasOfferedCanBeAnswered() {
        Scene level = Level.blank(1);
        mira(level);
        tasks(level);
        Play play = new Play(level, new Progress(), "Ana");
        int mira = (int) play.stat(1, "speaker");
        assertEquals("Mira", level.entity(mira).name);
        assertEquals(Story.NEWS, play.stat(1, "mark" + mira));
        // Nobody talks yet, so there is nothing to answer.
        play.press(1, Orders.order(Orders.ANSWER, 0, 1));
        play.press(1, 0);
        assertEquals(0, play.has(1, "apple"));
        assertEquals(1, play.events("refuse"));
        play.talk(1);
        assertEquals(mira, play.stat(1, "talk"));
        assertEquals(1, play.stat(1, "talkLine"));
        assertEquals(0b1101, (int) play.stat(1, "talkOffers"), "Without a diamond the second one is not offered");
        for (int index : new int[] {1, 4, 9, 62}) play.answer(1, index);
        assertEquals(1, play.stat(1, "talkLine"));
        // The answer to another turn, which could be one that was on its way.
        play.press(1, Orders.order(Orders.ANSWER, 0, 5));
        play.press(1, 0);
        assertEquals(1, play.stat(1, "talkLine"));
        play.answer(1, 0);
        assertEquals(2, play.stat(1, "talkLine"));
        assertEquals(2, play.has(1, "apple"));
        assertEquals(7, play.stat(1, "coins"));
        for (int i = 0; i < 5; i++) {
            play.answer(1, 0);
            play.answer(1, 0);
        }
        assertEquals(2, play.has(1, "apple"));
        assertEquals(7, play.stat(1, "coins"));
        play.answer(1, Story.LEAVE);
        assertEquals(0, play.stat(1, "talk"));
        assertEquals(0, play.stat(1, "mark" + mira));
        assertNotNull(play.saved);
        // Also from the door of the room, where the match forgets how it was, and for the one with the same name.
        Play again = new Play(level, new Gson().fromJson(new Gson().toJson(play.saved.fromTheRoom()), Progress.class), "Ana");
        again.talk(1);
        again.answer(1, 0);
        assertEquals(2, again.stat(1, "talkLine"));
        assertEquals(2, again.has(1, "apple"));
        // In another level the same numbers are other lines.
        assertNull(play.saved.fromTheStart().heard);
    }

    @Test
    void whatTheAuthorMadeIsGivenAskedForAndPaid() {
        Scene level = Level.blank(1);
        for (String name : new String[] {"Old Page", "Moon Hammer"}) {
            GameItem item = put(level, "game item " + name, 0, 0, new GameItem()).get(GameItem.class);
            item.name = name;
            item.kind = name.equals("Old Page") ? GameItem.KEY : GameItem.MELEE;
            item.stack = name.equals("Old Page") ? 16 : 1;
        }
        Talker who = put(level, "Mira", start(level).x, start(level).z + 1.6f, new Talker()).get(Talker.class);
        who.lines.add(line(1, "Take these", true, new Answer("", 2), new Answer("Keep one", 3)));
        Line gives = line(2, "Here", false, new Answer("", 1)), keeps = line(3, "Good", false);
        gives.does.add(new Deed(Deed.Kind.GIVE, "Old Page", 3));
        gives.does.add(new Deed(Deed.Kind.START, "pages", 1));
        keeps.when.add(new When(When.Kind.ITEM, "own:old_page", 1));
        keeps.does.add(new Deed(Deed.Kind.TAKE, "old page", 1));
        who.lines.addAll(List.of(gives, keeps));
        Tasks tasks = put(level, "Tasks", 0, 0, new Tasks()).get(Tasks.class);
        Tasks.Step bring = new Tasks.Step(Tasks.Kind.BRING, "Two pages", "old page", 2);
        bring.who = "Mira";
        Tasks.Task pages = new Tasks.Task("pages", "Pages", bring);
        pages.item = "moon hammer";
        tasks.tasks.add(pages);
        assertEquals(List.of(), LevelCheck.of(level, Level.serializer(), List.of(), model -> true, model -> List.of(), sound -> true).stream().map(LevelCheckTest::text).filter(text -> text.contains("item")).toList());

        Play play = new Play(level, new Progress(), "Ana");
        play.talk(1);
        assertEquals(0b01, (int) play.stat(1, "talkOffers"), "no page yet");
        play.answer(1, 0);
        assertEquals(3, play.has(1, "old page"));
        play.answer(1, 0);
        assertEquals(0b11, (int) play.stat(1, "talkOffers"));
        play.answer(1, 1);
        assertEquals(2, play.has(1, "old page"));
        play.answer(1, Story.LEAVE);
        play.talk(1);
        assertEquals(0, play.has(1, "old page"));
        assertEquals(-1, play.stat(1, "task0"));
        assertEquals(1, play.has(1, "moon hammer"));
    }

    @Test
    void aTaskIsOfTheTeamAndPaysEverybodyOnce() {
        Scene level = Level.blank(1);
        mira(level);
        tasks(level);
        Script script = put(level, "script", 0, 0, new Script()).get(Script.class);
        script.text = "on start\n  give(players()[2], \"emerald\", 5)\nend\non signal \"paid\"\n  show(\"paid \" + task(\"gems\"))\nend\n";
        Play play = new Play(level, new Progress(), "Ana", "Bo");
        play.talk(1);
        play.answer(1, 3);
        assertEquals(1, play.stat(1, "task0"));
        assertEquals(1, play.stat(2, "task0"), "The team has it, and not only who took it");
        assertEquals(0, play.stat(1, "talkOffers"));
        play.answer(1, Story.LEAVE);
        play.run(0.3f);
        int mira = (int) play.stat(1, "speaker");
        assertEquals(Story.ASKED, play.stat(2, "mark" + mira), "Bo has the emeralds");
        play.talk(2);
        assertEquals(-1, play.stat(1, "task0"));
        assertEquals(3, play.has(2, "emerald"));
        for (int id = 1; id <= 2; id++) {
            assertEquals(20, play.stat(id, "coins"));
            assertEquals(1, play.has(id, "iron_sword"));
        }
        play.run(0.3f);
        assertTrue(play.events.stream().anyMatch(e -> "paid -1".equals(ScriptNews.of(ScriptNews.SHOW, e))));
        play.answer(2, Story.LEAVE);
        play.talk(2);
        assertEquals(3, play.has(2, "emerald"));
        assertEquals(20, play.stat(1, "coins"));
    }

    @Test
    void theStepsAreSignalsEnemiesPlacesAndTalk() {
        Scene level = Level.blank(1);
        org.joml.Vector3f start = start(level);
        Talker who = put(level, "Old man", start.x + 1.2f, start.z, new Talker()).get(Talker.class);
        who.name = "Bruno";
        Tasks tasks = put(level, "Tasks", 0, 0, new Tasks()).get(Tasks.class);
        Tasks.Task way = new Tasks.Task("way", "The way", new Tasks.Step(Tasks.Kind.SIGNAL, "", "bell", 1), new Tasks.Step(Tasks.Kind.DEFEAT, "", "zombie", 2),
                new Tasks.Step(Tasks.Kind.REACH, "", "spot", 1), new Tasks.Step(Tasks.Kind.BRING, "", "stick", 3), new Tasks.Step(Tasks.Kind.TALK, "", "bruno", 1));
        way.on = "start";
        tasks.tasks.add(way);
        put(level, "spot", start.x, start.z, new Trigger()).get(Trigger.class).width = 6;
        for (int i = 0; i < 2; i++) {
            Entity foe = level.create("foe " + i);
            foe.transform.position.set(start.x + 6, 0, start.z);
            MobFoes.fill(foe, "zombie");
            foe.get(Foe.class).on = "go";
        }
        Script script = put(level, "script", 0, 0, new Script()).get(Script.class);
        script.text = "on signal \"go\"\n  wait 0.2 seconds\n  for e in enemies()\n    hurt(e, 1000)\n  end\n  wait 0.2 seconds\n  give(players()[1], \"stick\", 3)\nend\non start\n  send \"bell\"\nend\n";
        Play play = new Play(level, new Progress(), "Ana");
        assertEquals(2, play.stat(1, "task0"), "The bell rang");
        assertEquals(0, play.stat(1, "speaker"), "Nothing to say");
        send(play, "go");
        play.run(1);
        assertEquals(5, play.stat(1, "task0"), () -> "Two fell, the place was reached and the sticks are there " + play.events);
        int bruno = (int) play.stat(1, "speaker");
        assertTrue(bruno > 0);
        play.talk(1);
        assertEquals(-1, play.stat(1, "task0"));
        assertEquals(3, play.has(1, "stick"), "Nobody asked for them");
    }

    /** As if something of the level sent it. */
    private static void send(Play play, String signal) {
        try {
            var field = CrystalDepthsGame.class.getDeclaredField("logic");
            field.setAccessible(true);
            ((dev.deritu.blockgine.logic.LevelLogic) field.get(play.game)).send(signal, 0);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    void aConversationEndsFarAwayAndNeverStopsTheOthers() {
        Scene level = Level.blank(1);
        mira(level);
        tasks(level);
        Play play = new Play(level, new Progress(), "Ana", "Bo");
        play.game.alone = true;
        float before = play.stat(1, "time");
        play.talk(1);
        assertTrue(play.stat(1, "talk") > 0);
        play.run(0.5f);
        assertTrue(play.stat(1, "time") > before + 0.4f, "With two the match goes on");
        for (int i = 0; i < 120 && play.stat(1, "talk") > 0; i++) {
            play.press(1, 1, 0);
            play.tick();
        }
        assertEquals(0, play.stat(1, "talk"), "They went away");
        play = new Play(level, new Progress(), "Ana");
        play.game.alone = true;
        play.talk(1);
        before = play.stat(1, "time");
        play.run(0.5f);
        assertEquals(before, play.stat(1, "time"), "Alone everything waits");
        play.answer(1, Story.LEAVE);
        play.run(0.5f);
        assertTrue(play.stat(1, "time") > before + 0.4f);
    }

    @Test
    void savesKeepWhatWasHeardAndHowFarTheTasksAre() {
        Scene level = Level.blank(1);
        mira(level);
        tasks(level);
        Play play = new Play(level, new Progress(), "Ana", "Bo");
        play.talk(2);
        play.answer(2, 0);
        play.answer(2, 0);
        play.answer(2, 3);
        play.game.keep();
        Progress saved = new Gson().fromJson(new Gson().toJson(play.saved), Progress.class);
        assertNotNull(saved.moment);
        assertTrue(saved.moment.signals().contains("gift"));
        Play again = new Play(level, saved, "Ana");
        assertEquals(1, again.stat(1, "task0"));
        again.game.join(2, "Bo");
        again.run(0.3f);
        assertEquals(0, again.stat(2, "talk"), "A conversation is not saved");
        again.talk(2);
        assertEquals(0b0101, (int) again.stat(2, "talkOffers"));
        again.answer(2, 0);
        assertEquals(2, again.has(2, "apple"));
        assertEquals(0, again.has(1, "apple"));
        // The next level keeps the tasks, and one that is not there is forgotten.
        assertEquals(1, new Play(level, saved.fromTheStart(), "Ana").stat(1, "task0"));
        Scene other = Level.blank(1);
        assertEquals(0, new Play(other, saved.fromTheStart(), "Ana").stat(1, "task0"));
        // Of an edited file only what is possible counts.
        saved.moment = null;
        saved.heard = new ArrayList<>(Collections.singletonList(null));
        saved.tasks = List.of(new TaskBook.Was(null, 3, 1), new TaskBook.Was("GEMS ", 99, -5));
        assertEquals(-1, new Play(level, saved, "Ana").stat(1, "task0"));
    }

    @Test
    void scriptsTalkAndChangeTasks() {
        Scene level = Level.blank(1);
        Talker who = mira(level);
        tasks(level);
        Script script = put(level, "script", 0, 0, new Script()).get(Script.class);
        script.text = "on start\n  wait 0.1 seconds\n  show(text(talk(players()[1], \"Mira\")) + text(talk(players()[1], \"Mira\")))\n  show(text(starttask(\"gems\")) + task(\"gems\"))\n  show(text(nexttask(\"gems\")) + task(\"gems\") + text(endtask(\"gems\")))\n  task(\"nothing\")\nend\n";
        Play play = new Play(level, new Progress(), "Ana");
        play.run(0.3f);
        assertEquals(who.entity().id(), play.stat(1, "talk"));
        List<String> said = play.events.stream().map(e -> ScriptNews.of(ScriptNews.SHOW, e)).filter(java.util.Objects::nonNull).toList();
        assertEquals(List.of("truefalse", "true1", "true-1false"), said);
        assertTrue(play.events.stream().anyMatch(e -> e.name().startsWith("script ") && e.name().contains("nothing")), "There is no such task");
    }

    @Test
    void theOrdersOfBeforeStayAsTheyWere() {
        assertEquals(Orders.HERO, Orders.what(Orders.order(Orders.HERO, 5, 6)));
        int answer = Orders.order(Orders.ANSWER, Story.LEAVE, 63);
        assertEquals(Orders.ANSWER, Orders.what(answer));
        assertEquals(63, Orders.from(answer));
        assertEquals(63, Orders.to(answer));
        assertEquals(0, answer & ~Orders.WHOLE);
    }

    @Test
    void nobodyIsTwoThingsAndThereAreNotTooMany() {
        Scene level = Level.blank(1);
        mira(level).entity().add(new Merchant());
        assertThrows(IllegalArgumentException.class, () -> new CrystalDepthsGame(level, new Progress(), p -> {}));
        Scene many = Level.blank(1);
        for (int i = 0; i <= Talker.MAX; i++) put(many, "a " + i, 5, 5, new Talker());
        assertThrows(IllegalArgumentException.class, () -> new CrystalDepthsGame(many, new Progress(), p -> {}));
    }

    /** Two emeralds pay for the step of the task or for the diamond, never for both. */
    @Test
    void whatATaskTookCannotPayForTheFirstLineToo() {
        for (int emeralds : new int[] {2, 4}) {
            Scene level = Level.blank(1);
            Talker who = put(level, "Mira", start(level).x, start(level).z + 1.6f, new Talker()).get(Talker.class);
            Line sells = line(1, "Two emeralds for a diamond", true, new Answer("", 0));
            sells.again = true;
            sells.does.add(new Deed(Deed.Kind.TAKE, "emerald", 2));
            sells.does.add(new Deed(Deed.Kind.GIVE, "diamond", 1));
            who.lines.add(sells);
            who.lines.add(line(2, "Come back with more", true, new Answer("", 0)));
            tasks(level).tasks.getFirst().on = "start";
            Script script = put(level, "script", 0, 0, new Script()).get(Script.class);
            script.text = "on start\n  give(players()[1], \"emerald\", " + emeralds + ")\nend\n";
            Play play = new Play(level, new Progress(), "Ana");
            assertEquals(1, play.stat(1, "task0"));
            assertEquals(emeralds, play.has(1, "emerald"));
            play.talk(1);
            assertEquals(-1, play.stat(1, "task0"));
            assertEquals(0, play.has(1, "emerald"));
            assertEquals(emeralds == 4 ? 1 : 0, play.has(1, "diamond"));
            assertEquals(emeralds == 4 ? 1 : 2, play.stat(1, "talkLine"));
        }
    }

    /** A friend may end a task while somebody still thinks about what to be. */
    @Test
    void theRewardStaysWithWhoHadNotChosenAHero() {
        Scene level = Level.blank(1);
        for (int i = 0; i < 2; i++) put(level, "kind " + i, 0, 0, Level.serializer().copy(HeroKind.ALL.get(i + 1)));
        tasks(level);
        put(level, "script", 0, 0, new Script()).get(Script.class).text = "on signal \"done\"\n  starttask(\"gems\")\n  endtask(\"gems\")\nend\n";
        Progress progress = new Progress();
        progress.heroes = true;
        Play play = new Play(level, progress, "Ana", "Bo");
        play.press(1, Orders.order(Orders.HERO, 0, 0));
        play.press(1, 0);
        assertEquals(0, play.stat(1, "choose"));
        assertEquals(2, play.stat(2, "choose"));
        send(play, "done");
        play.run(0.3f);
        assertEquals(-1, play.stat(1, "task0"));
        assertEquals(1, play.has(1, "iron_sword"));
        assertEquals(1, play.has(2, "iron_sword"));
        play.press(2, Orders.order(Orders.HERO, 1, 0));
        play.press(2, 0);
        assertEquals(0, play.stat(2, "choose"));
        assertEquals(20, play.stat(2, "coins"));
        assertEquals(1, play.has(2, "iron_sword"));
        // Nothing of what everybody begins with comes along.
        Bag own = HeroKind.ALL.get(2).bag(false, play.items);
        for (String item : new String[] {"bread", "stone_sword"}) assertEquals(own.count(Goods.of(item)), play.has(2, item), item);
    }

    @Test
    void tasksThatCouldNotBeOpenedAgainAreNotSaved() throws java.io.IOException {
        Tasks all = new Tasks();
        for (int i = 0; i < Tasks.MAX; i++) {
            Tasks.Task task = new Tasks.Task("task " + i, "");
            for (int k = 0; k < Tasks.MAX_STEPS; k++) task.steps.add(new Tasks.Step(Tasks.Kind.SIGNAL, "\u6c34".repeat(Tasks.MAX_SAID), "\u6c34".repeat(Talker.MAX_WORD), 1));
            all.tasks.add(task);
        }
        Scene scene = new Scene();
        scene.create("Tasks").add(all);
        String text = Level.serializer().write(scene);
        DepthsEditor editor = new DepthsEditor(folder, null, new dev.deritu.blockgine.core.Language(), open -> {}, name -> {}, () -> {});
        try {
            editor.saveTasks(text);
            editor.written().join();
        } catch (IllegalArgumentException e) {
            assertFalse(java.nio.file.Files.exists(folder.resolve(DepthsAssets.TASKS)));
            return;
        }
        DepthsAssets.tasksText(folder);
        fail("The test needs more tasks");
    }

    // ---- The guides ----

    @org.junit.jupiter.api.io.TempDir
    java.nio.file.Path folder;

    private List<String> problems(Scene level) {
        return new DepthsEditor(folder, null, new dev.deritu.blockgine.core.Language(), open -> {}, name -> {}, () -> {}).problems(level).stream().map(problem -> problem.text() + problem.values()).toList();
    }

    /** The people and tasks of docs/MAKING_GAMES.md, in the same order as there. */
    @Test
    void theExampleOfTheGuideIsAWholeTask() {
        Scene level = Level.blank(2);
        Talker tom = put(level, "Old Tom", start(level).x, start(level).z + 1.6f, new Talker()).get(Talker.class);
        tom.entity().add(new dev.deritu.blockgine.scene.ModelRenderer()).model = dev.deritu.blockgine.minecraft.MobFiles.model("villager");
        for (int i = 0; i < 3; i++) {
            Entity foe = level.create("silverfish");
            foe.transform.position.set(Rooms.of(level).entrance(1).x + 4, 0, start(level).z + i - 1);
            MobFoes.fill(foe, "silverfish");
        }
        Tasks.Task cellar = new Tasks.Task("cellar", "Noises in the cellar", new Tasks.Step(Tasks.Kind.DEFEAT, "Clear the cellar of Old Tom", "silverfish", 3), new Tasks.Step(Tasks.Kind.TALK, "Go back to Old Tom", "Old Tom", 1));
        cellar.coins = 20;
        put(level, "Tasks", 0, 0, new Tasks()).get(Tasks.class).tasks.add(cellar);
        Line ask = line(1, "Something is moving in my cellar. Would you have a look?", true, new Answer("I will", 2), new Answer("Not now", 0)), care = line(2, "Take care. They bite.", false), still = line(3, "They are still there. I can hear them.", true),
                quiet = line(4, "So quiet! Here, you have earned it.", true), stone = line(5, "I sleep like a stone now.", true);
        care.does.add(new Deed(Deed.Kind.START, "cellar", 1));
        still.when.add(new When(When.Kind.TASK_ON, "cellar", 1));
        quiet.when.add(new When(When.Kind.TASK_STEP, "cellar", 2));
        stone.when.add(new When(When.Kind.TASK_DONE, "cellar", 1));
        tom.lines.addAll(List.of(quiet, stone, still, ask, care));
        assertEquals(List.of(), problems(level));
        put(level, "script", 0, 0, new Script()).get(Script.class).text = "on signal \"go\"\n  for e in enemies()\n    hurt(e, 1000)\n  end\nend\n";

        Play play = new Play(level, new Progress(), "Ana");
        play.talk(1);
        assertEquals(1, play.stat(1, "talkLine"));
        play.answer(1, 0);
        assertEquals(2, play.stat(1, "talkLine"));
        play.answer(1, Story.LEAVE);
        assertEquals(1, play.stat(1, "task0"));
        play.talk(1);
        assertEquals(3, play.stat(1, "talkLine"));
        play.game.join(2, "Leo");
        play.run(0.2f);
        assertEquals(1, play.stat(2, "task0"), "Who comes later has the task too");
        assertEquals(0, play.stat(2, "talk"), "and nobody speaks to them");
        play.game.leave(2);
        play.answer(1, Story.LEAVE);
        send(play, "go");
        play.run(1);
        assertEquals(2, play.stat(1, "task0"));
        assertEquals(2, play.stat(1, "mark" + tom.entity().id()), "He is asked for");
        float coins = play.stat(1, "coins");
        play.talk(1);
        assertEquals(4, play.stat(1, "talkLine"));
        assertEquals(-1, play.stat(1, "task0"));
        assertEquals(coins + 20, play.stat(1, "coins"));
        play.answer(1, Story.LEAVE);
        play.talk(1);
        assertEquals(5, play.stat(1, "talkLine"));
    }

    /** The guard of docs/SCRIPTING.md. */
    @Test
    void theGuardOfTheGuideAsksForThePassword() throws java.io.IOException {
        String text = java.util.regex.Pattern.compile("(?ms)^```\n(on signal \"gate\".*?)^```$").matcher(java.nio.file.Files.readString(java.nio.file.Path.of("../docs/SCRIPTING.md")).replace("\r", "")).results().findFirst().orElseThrow().group(1);
        Scene level = Level.blank(1);
        Trigger trigger = put(level, "gate", start(level).x, start(level).z, new Trigger()).get(Trigger.class);
        trigger.signal = "gate";
        trigger.width = trigger.depth = 4;
        Entity door = put(level, "gate door", start(level).x + 6, start(level).z, new dev.deritu.blockgine.logic.Mover());
        Talker guard = put(level, "guard", start(level).x, start(level).z + 1.6f, new Talker()).get(Talker.class);
        guard.entity().add(new dev.deritu.blockgine.scene.ModelRenderer()).model = dev.deritu.blockgine.minecraft.MobFiles.model("villager");
        Line open = line(2, "Go on", false);
        open.does.add(new Deed(Deed.Kind.SIGNAL, "password", 1));
        guard.lines.addAll(List.of(line(1, "The password?", true, new Answer("Crystal", 2), new Answer("", 0)), open));
        put(level, "Tasks", 0, 0, new Tasks()).get(Tasks.class).tasks.add(new Tasks.Task("get in", "Get in", new Tasks.Step(Tasks.Kind.SIGNAL, "Say the password", "password", 1)));
        put(level, "script", 0, 0, new Script()).get(Script.class).text = text;
        assertEquals(List.of(), problems(level).stream().filter(problem -> !problem.contains("numbers")).toList());
        Play play = new Play(level, new Progress(), "Ana");
        play.run(0.5f);
        assertEquals(1, play.stat(1, "talkLine"), "He spoke first");
        assertEquals(1, play.stat(1, "task0"));
        play.answer(1, 0);
        play.run(0.5f);
        play.answer(1, Story.LEAVE);
        play.run(3);
        assertEquals(-1, play.stat(1, "task0"));
    }
}
