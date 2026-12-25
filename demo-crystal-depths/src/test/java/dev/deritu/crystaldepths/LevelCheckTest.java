package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.editor.EditorHost.Problem;
import dev.deritu.blockgine.logic.Cutscene;
import dev.deritu.blockgine.logic.Hazard;
import dev.deritu.blockgine.logic.Liquid;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.Push;
import dev.deritu.blockgine.logic.Pushable;
import dev.deritu.blockgine.logic.ParticleEmitter;
import dev.deritu.blockgine.logic.Relay;
import dev.deritu.blockgine.logic.Teleporter;
import dev.deritu.blockgine.logic.Tasks;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.logic.Sky;
import dev.deritu.blockgine.logic.SkyChange;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.Scene;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LevelCheckTest {
    @TempDir
    Path folder;
    private DepthsEditor editor;
    private Scene scene;

    @BeforeEach
    void open() {
        editor = new DepthsEditor(folder, null, new Language(), open -> {}, level -> {}, () -> {});
        scene = Level.blank(3);
    }

    private List<Problem> problems() {
        return editor.problems(scene);
    }

    static String text(Problem problem) {
        return new Language().tr(problem.text(), problem.values().stream().map(value -> value instanceof Problem inside ? text(inside) : value).toArray());
    }

    /** Exactly these problems, in any order. The errors have a "! " in front. */
    private List<Problem> expect(String... texts) {
        List<Problem> found = problems();
        assertEquals(List.of(texts).stream().sorted().toList(), found.stream().map(p -> (p.error() ? "! " : "") + text(p)).sorted().toList());
        for (Problem problem : found) assertTrue(LevelCheck.texts().contains(problem.text()), "without a translation: " + problem.text());
        return found;
    }

    private void expect(Entity entity, String text) {
        assertSame(entity, expect(text).getFirst().entity());
    }

    private Entity put(float x, float z, Component... components) {
        Entity entity = scene.create("thing");
        entity.transform.position.set(x, 0, z);
        for (Component component : components) entity.add(component);
        return entity;
    }

    @Test
    void theSkyOfTheLevel() {
        SkyChange change = new SkyChange();
        change.on = "";
        change.weather = "rain";
        Entity entity = put(6, 6, change);
        expect(entity, "It changes nothing, because the level has no sky");
        Sky sky = new Sky();
        put(6, 7, sky);
        expect();
        change.weather = "";
        expect(entity, "It has neither a weather nor an hour, so it changes nothing");
        change.toHour = 5;
        expect();
        change.weather = "frogs";
        expect(entity, "There is no weather called frogs");
        change.weather = "Snow ";
        sky.weather = "hail";
        expect(sky.entity(), "There is no weather called hail");
        sky.weather = "storm";
        Entity second = put(6, 8, new Sky());
        expect(second, "The level has two skies, and only the first one counts");
    }

    private Entity spawner(String kind) {
        return scene.all(Spawner.class).stream().filter(s -> s.kind.equals(kind)).findFirst().orElseThrow().entity();
    }

    private static Spawner waiting(String kind, String on) {
        Spawner spawner = new Spawner(kind);
        spawner.on = on;
        return spawner;
    }

    private static Trigger trigger(String signal) {
        Trigger trigger = new Trigger();
        trigger.signal = signal;
        return trigger;
    }

    private static Mover mover(String on) {
        Mover mover = new Mover();
        mover.on = on;
        mover.moveY = -4.2f;
        return mover;
    }

    private static Goal goal(String win) {
        Goal goal = new Goal();
        goal.win = win;
        return goal;
    }

    @Test
    void theEditorShowsAnItemOfMinecraftAsItLiesInTheGame() {
        Entity entity = new Scene().create("item");
        Pickup item = entity.add(new Pickup());
        assertNull(editor.shape(entity));
        item.item = "minecraft:stone";
        assertNull(editor.shape(entity));
        int before = editor.shapes();
        var mesh = editor.shape(entity);
        assertTrue(before > 0 && mesh.min.y > -0.01f && mesh.max.y < 1.2f && mesh.max.y > 0.2f, mesh.min + " " + mesh.max);
        assertEquals(before, editor.shapes());
        item.item = "minecraft:diamond_sword";
        assertNull(editor.shape(entity));
        assertTrue(editor.shapes() > before);
        assertNotSame(mesh, editor.shape(entity));
    }

    @Test
    void whatShipsHasNoProblems() {
        assertEquals(List.of(), editor.problems(DepthsAssets.level(DepthsAssets.open())));
        for (int rooms : new int[] {1, 2, 8, Rooms.MAX}) assertEquals(List.of(), editor.problems(Level.blank(rooms)), rooms + " rooms");
    }

    @Test
    void whatTheRulesRefuseHasItsObject() {
        spawner("altar").remove();
        expect((Entity) null, "! The level lacks the altar, where the crystal appears");

        scene = Level.blank(3);
        expect(put(5, 5, new Spawner("nobody")), "! There is no enemy called nobody");
        scene = Level.blank(3);
        expect(put(5, 5, new Spawner("altar")), "! The level has two altars");
        scene = Level.blank(3);
        expect(put(5, 5, new Spawner("chest")), "! The level has two chests");
        scene = Level.blank(3);
        put(5, 5, new Spawner("start"));
        expect(put(6, 5, new Spawner("start")), "! The level has two starts");
        scene = Level.blank(3);
        put(5, 5, new Spawner("shrine_might"));
        expect(put(6, 5, new Spawner("shrine_might")), "! The level has two shrines called shrine_might");
        scene = Level.blank(3);
        expect(put(25, 5, new Spawner("start")), "! The start must be before the first door");
        scene = Level.blank(3);
        expect(put(22, 5, new Spawner("door"), new BoxCollider(1, 4, 2)), "! Two doors are too close: every door divides two rooms along X");
        scene = Level.blank(3);
        expect(put(5, 5, new Spawner("barrel")), "! The barrel thing needs a collider");
        scene = Level.blank(3);
        expect(put(5, 5, new Spawner("minion"), mover("")), "! thing already has its own motion and cannot have a mover");
        scene = Level.blank(Rooms.MAX);
        expect(put(410, 5, new Spawner("door"), new BoxCollider(1, 4, 2)), "! More than 20 rooms");
    }

    @Test
    void anUnknownParticleIsFound() {
        ParticleEmitter particles = new ParticleEmitter();
        Entity entity = put(5, 5, particles);
        particles.sprite = " flame ";
        expect();
        particles.sprite = "flames";
        expect(entity, "There is no particle called flames");
        particles.sprite = null;
        expect();
    }

    @Test
    void limitsAreFound() {
        for (int i = 0; i < 501; i++) put(5, 5, new ParticleEmitter());
        for (int i = 0; i < 501; i++) put(5, 5, mover(""));
        expect("! More than 500 effects", "! More than 500 moving parts");
        scene = Level.blank(3);
        for (int i = 0; i < 201; i++) put(5, 5, new Spawner("barrel"), new BoxCollider(1, 1, 1));
        expect("! More than 200 barrels");
    }

    @Test
    void oneMistakeDoesNotHideTheOthers() {
        for (Spawner spawner : scene.all(Spawner.class)) if (spawner.kind.equals("door")) spawner.entity().remove(spawner.entity().get(BoxCollider.class));
        spawner("altar").add(mover(""));
        Entity enemy = put(5, 5, new Spawner("nobody"));
        List<Problem> found = expect("! The door of room 1 needs a collider", "! The door of room 2 needs a collider", "! altar already has its own motion and cannot have a mover",
                "! There is no enemy called nobody");
        for (Problem problem : found) if (text(problem).contains("nobody")) assertSame(enemy, problem.entity());
        for (Problem problem : found) if (text(problem).contains("room 2")) assertEquals(40, problem.entity().transform.position.x);
        assertEquals("nobody", enemy.get(Spawner.class).kind, "the scene stays as it is");
    }

    @Test
    void signalsNeedAPartner() {
        Entity button = put(5, 5, trigger("one"));
        expect(button, "It sends one, and nobody waits for it");
        put(8, 5, mover("ONE"));
        expect();
        Entity gate = put(9, 5, mover("one, two"));
        expect(gate, "It waits for two, and nobody sends it");
        gate.get(Mover.class).on = "start, room 2 cleared";
        expect();
        gate.get(Mover.class).on = "room 3 cleared";
        expect(gate, "It waits for room 3 cleared, and nobody sends it");
    }

    /** Leaning is fine now also for what moves. */
    @Test
    void aRampMayMove() {
        List<Problem> before = problems();
        Entity ramp = RampTest.ramp(scene, 4, 0, 4, 0, 30, 4, 2);
        ramp.add(new Mover()).moveX = 1;
        assertEquals(before.size(), problems().size());
    }

    @Test
    void liquidsPushesAndBoxesWithOddValues() {
        Liquid water = new Liquid();
        Entity pool = put(5, 5, water);
        expect();
        water.height = 0;
        expect(pool, "It has no size, so nobody is ever in it");
        pool.remove();
        Push wind = new Push();
        Entity blows = put(5, 5, wind);
        expect(blows, "It pushes with no strength, so nobody notices it");
        wind.pushX = -2;
        expect();
        wind.sprite = "nothing";
        expect(blows, "There is no particle called nothing");
        blows.remove();
        BlockGrid grid = new BlockGrid();
        grid.set(5, 0, 5, "minecraft:water");
        Entity blocks = put(0, 0, grid);
        expect(blocks, "The water, the lava and the ladders of its blocks are only a picture: turn on Swim and climb");
        grid.swimAndClimb = false;
        expect();
        grid.swimAndClimb = true;
        expect();
        blocks.remove();
        Pushable push = new Pushable();
        Entity box = put(5, 5, push);
        expect();
        push.width = -1;
        expect(box, "It has no size, so nobody is ever in it");
        push.width = 1;
        push.speed = 0;
        expect(box, "It pushes with no strength, so nobody notices it");
        push.speed = 2;
        box.add(new BoxCollider());
        expect(box, "Its solid box does not count: a box that is pushed has its own size");
        box.remove(box.get(BoxCollider.class));
        box.add(new Mover()).moveX = 1;
        expect(box, "Its mover does not take this box along: a box only rides what it stands on");
        box.remove(box.get(Mover.class));
        Entity wall = put(5.5f, 5, new BoxCollider());
        expect(box, "This box begins inside something solid");
        wall.remove();
        Entity trigger = put(0, 0, new Hazard());
        trigger.parent(box);
        expect(trigger, "It stays where it is: a box that is pushed only takes along what is seen of it");
    }

    @Test
    void teleportersAndModelsThatAreNotThere() throws Exception {
        Teleporter teleporter = new Teleporter();
        teleporter.to = "nowhere";
        Entity from = put(5, 5, teleporter);
        expect(from, "It leads nowhere: no object has that name");
        teleporter.to = "altar";
        expect();

        ModelRenderer look = new ModelRenderer("project:models/mine.obj");
        Entity mine = put(5, 5, look);
        expect(mine, "! Its model cannot be loaded: project:models/mine.obj");
        for (String name : new String[] {"potion.obj", "potion.mtl"}) Files.write(folder.resolve("models/" + name), EditorTest.class.getResourceAsStream("/models/" + name).readAllBytes());
        Files.copy(folder.resolve("models/potion.obj"), folder.resolve("models/mine.obj"));
        editor.palette();
        expect();
        look.model = "no such model";
        expect(mine, "! Its model cannot be loaded: no such model");
        look.model = "";
        expect(mine, "! It has a model without a file");
    }

    @Test
    void aGolemThatNeverComesKeepsTheCrystal() {
        Entity golem = put(50, 5, waiting("golem", "never"));
        expect(golem, "! The crystal waits for this golem, and its signal never goes out: never");
        // A chain that begins with nothing is never sent either.
        Relay relay = new Relay();
        relay.on = "start, lost";
        relay.signal = "never";
        put(5, 5, relay);
        expect("! The crystal waits for this golem, and its signal never goes out: never", "It waits for lost, and nobody sends it");
        relay.on = "start";
        expect();
        relay.on = "start, lost";
        put(52, 5, new Spawner("golem"));
        expect("It waits for lost, and nobody sends it");
    }

    /** The claim of the test above, in the real rules: a golem holds the crystal, and any other enemy holds nothing. */
    @Test
    void onlyAWaitingGolemHoldsTheLevel() {
        for (String kind : new String[] {"minion", "golem"}) {
            scene = Level.blank(1);
            put(20, 5, waiting(kind, "never"));
            CrystalDepthsGame game = new CrystalDepthsGame(scene, new Progress(), p -> {});
            game.join(1, "Ana");
            for (int i = 0; i < 60; i++) game.tick(1 / 30f);
            assertEquals(kind.equals("minion"), game.entities().stream().anyMatch(e -> e.type().equals("crystal")), kind);
        }
    }

    @Test
    void goalsNeedASignal() {
        Entity goal = put(5, 5, goal("treasure found"));
        expect(goal, "It waits for treasure found, and nobody sends it");
        Entity second = put(6, 5, goal("start"));
        assertTrue(problems().stream().anyMatch(p -> p.error() && p.entity() == second), "two goals");
        second.remove();

        spawner("altar").remove();
        assertTrue(problems().stream().anyMatch(p -> p.error() && p.entity() == goal && text(p).equals("The level cannot be won: treasure found never goes out, and there is no altar")));
        put(5, 5, trigger("treasure found"));
        expect();
    }

    @Test
    void aGateOverADoorThatOpensFromBehind() {
        Entity gate = put(20, 6, mover("lever"), new BoxCollider(1, 4, 4)), lever = put(30, 6, trigger("lever"));
        expect(gate, "It closes the way out of room 1, and its signal only goes out further on: lever");
        lever.transform.position.x = 10;
        expect();
        lever.transform.position.x = 21;
        expect();
        gate.get(Mover.class).on = "lever, room 1 cleared";
        lever.transform.position.x = 30;
        expect(gate, "It closes the way out of room 1, and its signal only goes out further on: lever, room 1 cleared");
        gate.get(Mover.class).on = "lever, room 0 cleared";
        expect();
        // Beside the door, it is only a shortcut or a secret.
        gate.get(Mover.class).on = "lever";
        gate.transform.position.z = 9;
        expect();
        gate.transform.position.z = 6;
        Teleporter teleporter = new Teleporter();
        teleporter.to = "altar";
        put(5, 5, teleporter);
        expect();
    }

    private static ModelRenderer look(String file) {
        return new ModelRenderer("crystal-depths:models/" + file);
    }

    private static Pickup key(String signal) {
        Pickup key = new Pickup();
        key.signal = signal;
        return key;
    }

    @Test
    void enemiesAndItemsNeedAModelAndAReason() {
        Foe foe = new Foe();
        Entity enemy = put(5, 5, foe);
        expect(enemy, "It has no model, so a crystal takes its place");
        // One that hangs from it is enough.
        Entity body = put(0, 0, look("barrel_large.blocks"));
        body.parent(enemy);
        expect();
        body.remove();
        ModelRenderer look = enemy.add(look("minion.mob"));
        foe.idle = "Idle ";
        foe.run = "dance";
        foe.death = "fall";
        expect("Its model has no animation called dance", "Its model has no animation called fall");
        // The second one is the name that it had in levels from before.
        foe.run = "run";
        foe.death = "Skeletons_Death";
        expect();
        foe.idle = foe.run = foe.death = "";
        look.model = "crystal-depths:models/altar.blocks";
        look.animation = "dance";
        expect(enemy, "Its model has no animation called dance");
        look.animation = DepthsAssets.open().model(DepthsAssets.id("models/altar.blocks")).clips.getFirst().name();
        expect();
        enemy.add(new BoxCollider(1, 1, 1));
        expect(enemy, "Its solid box does not count, because it is an enemy or an item, or hangs from one");
        enemy.remove();

        Pickup item = new Pickup();
        Entity potion = put(5, 5, item, look("potion.blocks"));
        expect(potion, "It gives nothing, and nobody hears that it was taken");
        item.item = "diamond_swort";
        expect(potion, "There is no item called diamond_swort");
        item.item = "diamond_sword";
        expect();
        item.item = "";
        item.health = 5;
        expect();
        item.on = "horn";
        expect(potion, "It waits for horn, and nobody sends it");
        item.on = "";
        potion.add(new Foe());
        expect(potion, "! thing can only be one thing: an enemy, an item or a piece of the game");
        potion.remove(potion.get(Pickup.class));
        potion.add(new Spawner("minion"));
        expect(potion, "! thing can only be one thing: an enemy, an item or a piece of the game");
    }

    @Test
    void aPieceOnlyPlaysItsOwnAnimations() {
        ModelRenderer look = look("minion.mob"), still = look("wall.blocks");
        look.animation = still.animation = "idle";
        put(5, 5, look);
        expect(put(5, 9, still), "Its model has no animation called idle");
    }

    @Test
    void signalsOfEnemiesAndItemsCountInTheirRoom() {
        Entity gate = put(20, 6, mover("key"), new BoxCollider(1, 4, 4)), key = put(30, 6, key("key"), look("key_gold.blocks"));
        expect(gate, "It closes the way out of room 1, and its signal only goes out further on: key");
        key.transform.position.x = 10;
        expect();
        // It only appears once the second room is empty.
        key.get(Pickup.class).on = "room 2 cleared";
        expect(gate, "It closes the way out of room 1, and its signal only goes out further on: key");
        key.remove();
        Foe foe = new Foe();
        foe.signal = "key";
        Entity enemy = put(30, 6, foe, look("minion.mob"));
        expect(gate, "It closes the way out of room 1, and its signal only goes out further on: key");
        enemy.transform.position.x = 12;
        expect();

        spawner("altar").remove();
        gate.remove();
        put(5, 5, goal("key"));
        expect();
        foe.on = "never";
        assertTrue(problems().stream().anyMatch(p -> p.error() && text(p).startsWith("The level cannot be won: key")), "an enemy that never comes");
    }

    @Test
    void villagersAndTablesAreChecked() {
        Merchant merchant = new Merchant();
        merchant.level = -4;
        put(5, 5, merchant, new BoxCollider(0.8f, 1.8f, 0.8f));
        Enchanter table = new Enchanter();
        table.power = 1_000_000;
        put(7, 5, table, new BoxCollider(1, 0.75f, 1));
        expect();
        assertEquals(1, merchant.checked().level);
        assertEquals(Enchanter.STRONGEST, table.checked().power);
        merchant.profession = "wizard";
        expect(merchant.entity(), "There is no profession called wizard");
        merchant.profession = null;
        expect(merchant.entity(), "There is no profession called ");
        merchant.profession = "cleric";
        merchant.entity().add(mover(""));
        expect(merchant.entity(), "! thing already has its own motion and cannot have a mover");
        scene = Level.blank(3);
        expect(put(5, 5, new Merchant(), new Enchanter()), "! thing can only be one thing: an enemy, an item or a piece of the game");
        scene = Level.blank(3);
        expect(put(3e6f, 5, new Merchant()), "! thing has no valid position");
        scene = Level.blank(3);
        for (int i = 0; i <= Orders.MERCHANTS; i++) put(5, 5, new Merchant());
        for (int i = 0; i <= Orders.TABLES; i++) put(5, 5, new Enchanter());
        expect("! More than 16 enchanting tables", "! More than 64 villagers");
        // Each of the palette can be placed as it comes.
        scene = Level.blank(3);
        int many = 0;
        for (var item : editor.palette()) {
            if (!item.group().equals("Villagers") && !item.name().equals("enchanting table")) continue;
            Entity made = put(5 + 2 * many++, 5);
            item.fill().accept(made);
            assertNotNull(editor.preview(made), item.name());
            assertNotNull(editor.picture(item), item.name());
        }
        assertEquals(Trades.PROFESSIONS.size() + 1, many);
        expect();
        assertEquals(Trades.PROFESSIONS, editor.choices(scene.all(Merchant.class).getFirst().entity(), scene.all(Merchant.class).getFirst(), "profession"));
        assertEquals(Trades.PROFESSIONS, Level.serializer().read(Level.serializer().write(scene)).all(Merchant.class).stream().map(m -> m.profession).toList());
    }

    @Test
    void whatTheRulesRefuseOfEnemiesAndItems() {
        put(5, 5, look("wall.blocks"), mover("")).add(new Foe());
        expect("! thing already has its own motion and cannot have a mover");
        scene = Level.blank(3);
        for (int i = 0; i <= CrystalDepthsGame.MAX_FOES; i++) put(5, 5, new Foe(), look("wall.blocks"));
        for (int i = 0; i <= CrystalDepthsGame.MAX_ITEMS; i++) put(5, 5, key("horn"), look("key_gold.blocks"));
        put(5, 5, mover("horn"));
        expect("! More than 200 enemies", "! More than 200 items");
        scene = Level.blank(3);
        expect(put(3e6f, 5, new Foe(), look("wall.blocks")), "! thing has no valid position");
    }

    /** A boss of the player that waits holds the crystal like a golem, and only the fall of a golem brings it out anyway. */
    @Test
    void aBossThatNeverComesKeepsTheCrystal() {
        Foe foe = new Foe();
        foe.on = "never";
        Entity enemy = put(50, 5, foe, look("golem.mob"));
        expect(enemy, "It waits for never, and nobody sends it");
        foe.boss = true;
        expect(enemy, "! The crystal waits for this boss, and its signal never goes out: never");
        Foe other = new Foe();
        other.boss = true;
        Entity second = put(52, 5, other, look("golem.mob"));
        expect(enemy, "! The crystal waits for this boss, and its signal never goes out: never");
        other.signal = "never";
        expect();
        second.remove();
        put(52, 5, new Spawner("golem"));
        expect("It waits for never, and nobody sends it");
    }

    @Test
    void whatHangsFromAnEnemyLeavesNoWall() {
        Scene scene = Level.blank(1);
        Entity foe = scene.create("foe"), shield = scene.create("shield");
        foe.transform.position.set(8, 0, 8);
        shield.parent(foe);
        shield.add(new BoxCollider(2, 2, 2));
        var from = new org.joml.Vector3f(4, 0.5f, 8);
        assertNotNull(Level.physics(scene).raycast(from, new org.joml.Vector3f(1, 0, 0), 6));
        foe.add(new Foe());
        assertNull(Level.physics(scene).raycast(from, new org.joml.Vector3f(1, 0, 0), 6));
    }

    private static Cutscene.Step step(Cutscene.Kind kind, float time, String text) {
        Cutscene.Step step = new Cutscene.Step(kind, time);
        step.text = text;
        return step;
    }

    @Test
    void scenesThatCannotBeSeen() {
        Cutscene shown = new Cutscene();
        Entity entity = put(12, 6, shown);
        expect(entity, "This scene has no steps, so nothing is seen");
        Cutscene.Step camera = step(Cutscene.Kind.CAMERA, 0, "");
        camera.y = 3;
        camera.lookZ = -4;
        shown.steps.addAll(List.of(camera, step(Cutscene.Kind.TEXT, 0, "Hello"), step(Cutscene.Kind.SOUND, 1, "message"), step(Cutscene.Kind.SOUND, 1, "entity.wither.spawn"), step(Cutscene.Kind.FADE, 2, "")));
        expect();
        shown.on = "";
        expect(entity, "Nothing starts this scene: it waits for no signal, and no script shows it");
        dev.deritu.blockgine.logic.Script script = new dev.deritu.blockgine.logic.Script();
        script.text = "on start\n  cutscene(\"thing\")\n  cutscene(\"another\")\nend\n";
        Entity caller = put(12, 7, script);
        caller.name = "caller";
        inScript(caller, 3, "There is no object called another");
        script = caller.get(dev.deritu.blockgine.logic.Script.class);
        script.text = "on start\n  cutscene(\"caller\")\nend\n";
        inScript(caller, 2, "caller has no scene to show");
        caller.remove();
        shown.on = "start";
        shown.steps.add(step(Cutscene.Kind.TEXT, 3, " "));
        shown.steps.add(step(Cutscene.Kind.SIGNAL, 3.5f, ""));
        shown.steps.add(step(Cutscene.Kind.SOUND, 4, "no such thing"));
        Cutscene.Step fast = step(Cutscene.Kind.TEXT, 10, "It takes more than a moment to read all of this"), late = step(Cutscene.Kind.TEXT, 11, "Hi");
        late.picture = "sword of light";
        shown.steps.addAll(List.of(fast, late));
        expect("The step at 3.0 seconds is empty", "The step at 3.5 seconds is empty", "There is no sound called no such thing", "There is no time to read the text at 10.0 seconds", "There is no item called sword of light");
        shown.steps.clear();
        camera.y = -0.5f;
        shown.steps.add(camera);
        Cutscene.Step blind = step(Cutscene.Kind.CAMERA, 2, "");
        blind.y = blind.lookY = 2;
        shown.steps.add(blind);
        expect("The camera is inside something solid at 0.0 seconds", "The camera looks at its own place at 2.0 seconds");
        shown.steps.clear();
        shown.steps.add(step(Cutscene.Kind.SIGNAL, 1, "again"));
        shown.on = "start, again";
        expect();
        shown.once = false;
        expect(entity, "This scene starts itself again and again");
    }

    @Test
    void aGateMayWaitForAScene() {
        // It closes the only way out of the first room.
        Entity gate = put(20, 6, mover("shown"), new BoxCollider(1, 4, 4));
        assertTrue(problems().stream().anyMatch(p -> text(p).contains("shown")));
        Cutscene shown = new Cutscene();
        shown.atEnd = "shown";
        shown.steps.add(step(Cutscene.Kind.TEXT, 0, "Hello"));
        put(12, 6, shown);
        expect();
        shown.on = CrystalDepthsGame.clearedSignal(1);
        assertTrue(problems().stream().anyMatch(p -> p.entity() == gate), problems().toString());
        for (int i = 0; i < Cutscene.MAX; i++) put(12, 6, serializer(shown));
        assertTrue(problems().stream().anyMatch(p -> p.error() && text(p).equals("More than 64 cutscenes")));
    }

    private void inScript(Entity entity, int line, String text) {
        Problem found = problems().getFirst();
        assertEquals(1, problems().size());
        assertSame(entity, found.entity());
        assertEquals(line, found.values().getFirst());
        assertEquals(text, text((Problem) found.values().get(1)));
    }

    private static Cutscene serializer(Cutscene shown) {
        Cutscene other = new Cutscene();
        other.steps.addAll(shown.steps);
        return other;
    }

    private Talker talker(float x, float z) {
        Talker who = new Talker();
        put(x, z, who);
        Talker.Line hello = new Talker.Line(1, "Hello");
        hello.begins = true;
        who.lines.add(hello);
        return who;
    }

    @Test
    void aConversationHasNoLostWords() {
        Talker who = talker(5, 5);
        expect();
        Talker.Line other = new Talker.Line(2, " "), late = new Talker.Line(3, "Later");
        late.begins = true;
        who.lines.addAll(List.of(other, late));
        expect("Nobody gets to line 2 of its conversation", "Line 2 of its conversation says nothing", "Its conversation never begins with line 3: line 1 goes first and always can");
        other.text = "Well";
        who.lines.getFirst().when.add(new Talker.When(Talker.When.Kind.HEARD, "", 3));
        who.lines.getFirst().answers.add(new Talker.Answer("Yes", 2));
        who.lines.getFirst().answers.add(new Talker.Answer("No", 0));
        expect();
        who.lines.getFirst().answers.getLast().to = 8;
        who.lines.getFirst().when.getFirst().number = 9;
        expect("An answer of line 1 goes to line 8, which does not exist", "Line 1 of its conversation: There is no line 9");
        who.lines.clear();
        expect("It has nothing to say: no line of its conversation begins");
    }

    @Test
    void theNamesInAConversationMeanSomething() {
        Talker who = talker(5, 5);
        Talker.Line line = who.lines.getFirst();
        for (Talker.When.Kind kind : List.of(Talker.When.Kind.ITEM, Talker.When.Kind.TASK_NEW, Talker.When.Kind.TASK_STEP)) line.when.add(new Talker.When(kind, "no such", 5));
        for (Talker.Deed.Kind kind : List.of(Talker.Deed.Kind.GIVE, Talker.Deed.Kind.START, Talker.Deed.Kind.SCENE, Talker.Deed.Kind.SIGNAL)) line.does.add(new Talker.Deed(kind, kind == Talker.Deed.Kind.SIGNAL ? "" : "none", 1));
        expect("Line 1 of its conversation: There is no item called no such", "Line 1 of its conversation: There is no task called no such", "Line 1 of its conversation: There is no task called no such",
                "Line 1 of its conversation: There is no item called none", "Line 1 of its conversation: There is no task called none", "Line 1 of its conversation: There is no object called none", "Line 1 of its conversation: A condition or a deed does not say what it is about");
        // The tasks are of the game, and the level only uses them.
        Tasks tasks = new Tasks();
        tasks.tasks.add(new Tasks.Task("no such", "One", new Tasks.Step(Tasks.Kind.SIGNAL, "Ring", "bell", 1)));
        tasks.tasks.add(new Tasks.Task("none", "Two"));
        tasks.tasks.getLast().item = "stick of nothing";
        tasks.tasks.getLast().signal = "gate";
        line.does.removeIf(deed -> deed.kind == Talker.Deed.Kind.GIVE || deed.kind == Talker.Deed.Kind.SCENE || deed.text.isEmpty());
        line.when.removeFirst();
        put(6, 5, trigger("bell"));
        put(12, 5, mover("gate"));
        assertEquals(List.of("Line 1 of its conversation: The task no such has no step 5", "The task none gives an item that does not exist: stick of nothing", "The task none has no steps, so it is done when it begins"),
                LevelCheck.of(scene, Level.serializer(), Items.USUAL, OwnFoes.USUAL, List.of(), tasks, model -> true, model -> List.of(), sound -> true).stream().map(LevelCheckTest::text).sorted().toList());
        assertTrue(problems().stream().map(LevelCheckTest::text).anyMatch("It waits for gate, and nobody sends it"::equals), "without the tasks of the game");
    }

    @Test
    void aScriptNamesPeopleAndTasksThatAreThere() {
        Script script = new Script();
        script.text = "on start\n  starttask(\"one\")\n  talk(players()[1], \"thing\")\nend\n";
        put(5, 5, script);
        expect("Line 2 of its script: There is no task called one", "Line 3 of its script: Nobody can talk to thing");
        put(6, 5, new Tasks()).get(Tasks.class).tasks.add(new Tasks.Task("One", "One", new Tasks.Step(Tasks.Kind.DEFEAT, "", "", 3)));
        script.text = "on start\n  starttask(\"one\")\nend\n";
        expect("Step 1 of the task One has no text for the players");
    }

    @Test
    void thereAreNotTooManyPeople() {
        for (int i = 0; i <= Talker.MAX; i++) talker(5 + i % 8 * 0.5f, 3 + i / 8 * 0.5f);
        expect("! More than 64 people to talk to");
    }

    // ---- Goals of other kinds ----

    private Goal task(String kind) {
        scene = QuestTest.hall();
        return QuestTest.goal(scene, kind);
    }

    @Test
    void aGoalWithoutWhatItNeedsIsTold() {
        Goal goal = task("Waves");
        expect(goal.entity(), "! The goal has no waves");
        QuestTest.wave(goal, 1, "minion", 2);
        expect(goal.entity(), "! The waves have no place to come from");
        WavePlace place = QuestTest.put(scene, 5, 5, new WavePlace());
        expect();
        place.wave = 3;
        expect(place.entity(), "No wave has the number 3, so nobody comes from here");
        place.wave = 0;
        goal.waves.getFirst().enemy = "dragon";
        expect(goal.entity(), "! There is no enemy called dragon");

        expect(task("Survive").entity(), "! The goal does not say how long to survive");
        expect(task("Race").entity(), "! The race has no checkpoints");
        expect(task("Collect").entity(), "! There is nothing to collect");
        goal = task("Defend");
        expect(goal.entity(), "! There is nothing to defend");
        QuestTest.put(scene, 20, 20, new Guarded());
        expect(goal.entity(), "! The goal has neither a time nor waves");
        goal.seconds = 10;
        expect();
    }

    @Test
    void aGoalThatNobodyCanReachIsTold() {
        Goal goal = task("Collect");
        goal.count = 5;
        QuestTest.put(scene, 5, 5, new Pickup()).coins = 1;
        QuestTest.put(scene, 5, 8, new Pickup()).coins = 1;
        for (Pickup pickup : scene.all(Pickup.class)) pickup.entity().add(new ModelRenderer(DepthsAssets.id("models/key_gold.blocks").toString()));
        expect(goal.entity(), "! The level cannot be won: it asks for 5 and there are only 2");
        scene.all(Pickup.class).getFirst().again = 3;
        expect();
        goal.count = 0;
        Pickup hidden = scene.all(Pickup.class).getLast();
        hidden.on = "never";
        expect("! The level cannot be won: this is one of those to collect, and it never comes out", "It waits for never, and nobody sends it");
        goal.item = "minecraft:nothing";
        hidden.on = "";
        expect(goal.entity(), "! There is no item called minecraft:nothing");

        goal = task("Race");
        goal.seconds = 2;
        Checkpoint near = QuestTest.put(scene, 15, 20, new Checkpoint()), far = QuestTest.put(scene, 3, 3, new Checkpoint());
        far.order = 2;
        expect(far.entity(), "There is hardly time to get here: 19 metres in 2 seconds");
        near.seconds = 9;
        expect();
        // Behind a wall.
        FreeLevels.wall(scene, 0, 0, 6, 30, 4, 7);
        assertSame(far.entity(), problems().getFirst().entity());
    }

    @Test
    void whatTheGoalDoesNotUseIsTold() {
        scene = Level.blank(1);
        put(8, 4, new Guarded());
        put(8, 6, new WavePlace());
        expect("The goal of the level is not to defend, so nobody attacks this", "The goal of the level has no waves, so nobody comes from here");
        scene = Level.blank(1);
        Goal goal = QuestTest.goal(scene, "Survive");
        goal.seconds = 5;
        expect(spawner("altar"), "The goal of the level is another one, so no crystal appears here");
    }

    @Test
    void thePiecesForTheGoalsAreReady() {
        Goal goal = task("Defend");
        QuestTest.wave(goal, 1, "minion", 2);
        for (String name : List.of("place for waves", "something to defend", "checkpoint", "checkpoint")) {
            Entity entity = scene.create(name);
            entity.transform.position.set(5 + 5 * scene.all(Checkpoint.class).size(), 0, name.startsWith("place") ? 5 : 20);
            editor.palette().stream().filter(item -> item.name().equals(name)).findFirst().orElseThrow().fill().accept(entity);
        }
        assertEquals(List.of(1, 2), scene.all(Checkpoint.class).stream().map(point -> point.order).toList());
        expect();
        assertTrue(editor.choices(goal.entity(), goal, goal.waves.getFirst(), "enemy").contains("mage"));
        assertEquals(Goal.KINDS, editor.choices(goal.entity(), goal, "kind"));
        assertTrue(editor.shows(goal, "waves") && !editor.shows(goal, "count"));
    }

    @Test
    void aLevelWithTeams() {
        scene = TeamsTest.hall(Goal.FALLS, goal -> goal.points = 3);
        expect();
        TeamPlace red = scene.all(TeamPlace.class).getFirst();
        red.team = 3;
        expect("Team A has no place to begin, so it begins where the level does", "There is no team 3");
        red.team = 1;
        Trigger trigger = new Trigger();
        trigger.team = 4;
        expect(put(8, 8, trigger), "There is no team 4");
        trigger.team = 2;
        Goal goal = scene.all(Goal.class).getFirst();
        goal.teams.get(1).color = "red";
        expect(goal.entity(), "Two teams have the same colour");
        goal.teams.get(1).color = "blue";
        goal.teams.removeLast();
        assertTrue(problems().stream().anyMatch(problem -> problem.error() && text(problem).equals("One team has nobody to play against") && problem.entity() == goal.entity()));
        goal.teams.clear();
        assertTrue(problems().stream().anyMatch(problem -> text(problem).equals("This goal needs teams")));
    }

    @Test
    void theFlagsAndThePlacesToHold() {
        scene = TeamsTest.hall(Goal.FLAGS, goal -> goal.points = 3);
        expect("! Each team needs a flag");
        TeamFlag first = new TeamFlag(), second = new TeamFlag();
        first.team = 1;
        put(5, 8, first);
        second.team = 1;
        Entity twice = put(25, 8, second);
        List<Problem> found = problems();
        assertTrue(found.stream().anyMatch(problem -> text(problem).equals("A team has two flags")), "" + found);
        second.team = 2;
        expect();
        // The signals that the match sends by itself.
        Mover gate = new Mover();
        gate.on = "team 2 took the flag of team 1";
        gate.moveY = 3;
        Entity door = put(15, 3, gate);
        expect();
        gate.on = "team 2 took the flag of team 3";
        assertEquals(door, problems().getFirst().entity());
        door.remove(gate);
        Goal goal = scene.all(Goal.class).getFirst();
        goal.kind = Goal.HOLD;
        expect("! There is no place to hold", "The goal of the level is not to bring flags, so this one is not there", "The goal of the level is not to bring flags, so this one is not there");
        twice.remove(second);
        first.entity().remove(first);
        Entity place = put(15, 15, new HoldPlace());
        expect();
        goal.kind = Goal.FALLS;
        expect(place, "The goal of the level is not to hold a place, so this one gives no points");
    }

    /** One of the teams behind a wall does not get to the other. */
    @Test
    void theWayFromOneTeamToTheOther() {
        scene = TeamsTest.hall(Goal.HOLD, goal -> goal.points = 3);
        Entity place = put(8, 15, new HoldPlace());
        BoxCollider wall = new BoxCollider();
        wall.width = 1;
        wall.height = 6;
        wall.depth = 80;
        put(15, 15, wall);
        List<Problem> found = problems();
        assertTrue(found.stream().anyMatch(problem -> problem.entity() == place && text(problem).equals("The players cannot reach it from where they start")), () -> "" + found.stream().map(LevelCheckTest::text).toList());
        assertEquals(1, found.stream().filter(problem -> problem.entity() == place).count());
    }

    @Test
    void theEditorOffersTheTeams() {
        scene = TeamsTest.hall(Goal.FALLS, goal -> goal.points = 3);
        Goal goal = scene.all(Goal.class).getFirst();
        assertEquals(Sides.COLORS, editor.choices(goal.entity(), goal, goal.teams.getFirst(), "color"));
        assertEquals("B: Blue", editor.title(goal, goal.teams.get(1)));
        assertEquals("Dark red", editor.name("dark_red"));
        assertTrue(editor.shows(goal, "points") && !editor.shows(goal, "lives"));
        // One after another gives each team its own.
        for (int team : new int[] {1, 2, 1}) {
            Entity flag = scene.create("");
            editor.palette().stream().filter(item -> item.name().equals("flag of a team")).findFirst().orElseThrow().fill().accept(flag);
            assertEquals(team, flag.get(TeamFlag.class).team);
        }
    }
}
