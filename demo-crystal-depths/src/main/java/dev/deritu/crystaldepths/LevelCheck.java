package dev.deritu.crystaldepths;

import dev.deritu.blockgine.animation.AnimationClip;
import dev.deritu.blockgine.editor.EditorHost.Problem;
import dev.deritu.blockgine.logic.Counter;
import dev.deritu.blockgine.logic.Cutscene;
import dev.deritu.blockgine.logic.CutsceneTrack;
import dev.deritu.blockgine.logic.Effect;
import dev.deritu.blockgine.logic.Hazard;
import dev.deritu.blockgine.logic.Liquid;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.MovingPart;
import dev.deritu.blockgine.logic.Push;
import dev.deritu.blockgine.logic.Pushable;
import dev.deritu.blockgine.logic.ParticleEmitter;
import dev.deritu.blockgine.logic.Relay;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.logic.SignalUser;
import dev.deritu.blockgine.logic.Sky;
import dev.deritu.blockgine.logic.SkyChange;
import dev.deritu.blockgine.logic.SoundEmitter;
import dev.deritu.blockgine.logic.Weather;
import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.Tasks;
import dev.deritu.blockgine.logic.Teleporter;
import dev.deritu.blockgine.logic.Timer;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.logic.Zone;
import dev.deritu.blockgine.minecraft.Mobs;
import dev.deritu.blockgine.minecraft.ParticleSheet;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.blocks.GridSolids;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import dev.deritu.blockgine.script.Builtin;
import dev.deritu.blockgine.script.Program;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.joml.Vector3f;

/** Finds what is wrong in a level before playing it. It only says what the scene proves. */
final class LevelCheck {
    private static final String NO_ALTAR = "The level lacks the altar, where the crystal appears", DOOR = "The door of room {0} needs a collider";
    /** What the rules say when they refuse a level, to translate it. Anything else they say is shown as it is. */
    private static final List<String> REFUSALS = List.of(NO_ALTAR, DOOR, "The level has two starts", "More than {0} rooms", "Two doors are too close: every door divides two rooms along X",
            "The start must be before the first door", "The level has two chests", "The level has two altars", "The barrel {0} needs a collider", "More than {0} barrels",
            "The level has two shrines called {0}", "There is no enemy called {0}", "More than {0} moving parts", "More than {0} effects", "More than {0} enemies", "More than {0} items", "{0} already has its own motion and cannot have a mover",
            "{0} can only be one thing: an enemy, an item or a piece of the game", "{0} has no valid position",
            "More than {0} areas", "More than {0} villagers", "More than {0} enchanting tables", "The order of a room goes from 0 to {0}", "More than {0} doors", "No room has the order 0, where the players start", "The start must be in the room of order 0", "More than {0} scripts", "More than {0} advancements", "More than {0} people to talk to", "More than {0} cutscenes",
            "There is no item called {0}", "More than {0} checkpoints", "There is nothing to collect", "The race has no checkpoints", "The goal has no waves", "The goal does not say how long to survive", "The waves have no place to come from",
            "More than {0} places for the waves", "There is nothing to defend", "More than {0} things to defend", "The goal has neither a time nor waves",
            "This goal needs teams", "One team has nobody to play against", "More than {0} places for the teams", "More than {0} teams", "This goal is not for teams", "The goal has neither points nor a time", "Nobody falls where nobody fights",
            "A team has two flags", "Each team needs a flag", "There is no place to hold", "More than {0} places to hold");
    private static final String GOALS = "The level has two goals", UNWINNABLE = "The level cannot be won: {0} never goes out, and there is no altar",
            GOLEM = "The crystal waits for this golem, and its signal never goes out: {0}", NO_FILE = "It has a model without a file", MODEL = "Its model cannot be loaded: {0}",
            NOWHERE = "It leads nowhere: no object has that name", UNSENT = "It waits for {0}, and nobody sends it", UNHEARD = "It sends {0}, and nobody waits for it",
            UNSENT_LIKE = "It waits for {0}, and nobody sends it. Perhaps it should be {1}", UNHEARD_LIKE = "It sends {0}, and nobody waits for it. Perhaps it should be {1}",
            GATE = "It closes the way out of room {0}, and its signal only goes out further on: {1}",
            NO_LOOK = "It has no model, so a crystal takes its place", NO_CLIP = "Its model has no animation called {0}", UNKNOWN = "There is no item called {0}", PEACE = "The waves have to fall, and nobody may fight in this level", NO_PARTICLE = "There is no particle called {0}", NO_SOUND = "There is no sound called {0}", PROFESSION = "There is no profession called {0}", GIVES_NOTHING = "It gives nothing, and nobody hears that it was taken",
            BOSS = "The crystal waits for this boss, and its signal never goes out: {0}", NOT_SOLID = "Its solid box does not count, because it is an enemy or an item, or hangs from one",
            SKIPPED = "No room has the order {0}, which comes before this one", OVERLAP = "It is inside the room {0} too, and what is there belongs to only one of them", OUTSIDE = "It is outside all the rooms, so it belongs to the closest one: {0}",
            JOINS_NOTHING = "This door has the same room on both sides, and joins nothing", NOT_LAST = "The goal is in the room with the highest order, {0}, and this is in another one",
            SCRIPT = "Line {0} of its script: {1}", NO_OBJECT = "There is no object called {0}", NO_ENEMY = "There is no enemy called {0}", NO_MOVER = "{0} needs a Mover to be moved by a script",
            NO_AREA = "{0} is no area. A Trigger or a room is one", NO_SCENE = "{0} has no scene to show", NO_STEPS = "This scene has no steps, so nothing is seen", NO_BEGINNING = "Nothing starts this scene: it waits for no signal, and no script shows it",
            AGAIN = "This scene starts itself again and again", EMPTY = "The step at {0} seconds is empty", TOO_SHORT = "There is no time to read the text at {0} seconds",
            BURIED = "The camera is inside something solid at {0} seconds", BLIND = "The camera looks at its own place at {0} seconds", STILL = "Its blocks stay where they are: what moves does not take them along", PICTURE = "The water, the lava and the ladders of its blocks are only a picture: turn on Swim and climb", NO_ROOM = "It has no size, so nobody is ever in it", NO_STRENGTH = "It pushes with no strength, so nobody notices it",
            BOX_MOVES = "Its mover does not take this box along: a box only rides what it stands on", ON_BOX = "It stays where it is: a box that is pushed only takes along what is seen of it", OWN_SIZE = "Its solid box does not count: a box that is pushed has its own size", STUCK = "This box begins inside something solid", NOT_GIVEN = "Nothing gives it: write a signal in On",
            SAME_HERO = "Another hero is called {0} too, and only the first one is offered", MANY_HEROES = "Only the first {0} heroes are offered", NO_ABILITY = "There is no ability called {0}", BAD_START = "A hero cannot begin with {0}",
            SAME_ABILITY = "Another ability is called {0} too, and only the first one counts", MANY_ABILITIES = "Only the first {0} abilities count", USUAL_ABILITY = "There is already an ability called {0}, and the heroes have that one", NO_EFFECT = "It has no effects, so it does nothing",
            EFFECT = "Effect {0}: {1}", NO_SENT = "It does not say which signal it sends", NO_STATUS = "There is no effect called {0}", NOT_CALLED = "{0} cannot be called";
    private static final String SKIES = "The level has two skies, and only the first one counts", NO_WEATHER = "There is no weather called {0}", NO_SKY = "It changes nothing, because the level has no sky", NO_CHANGE = "It has neither a weather nor an hour, so it changes nothing";
    private static final String NO_BEGIN = "It has nothing to say: no line of its conversation begins", ALONE = "Nobody gets to line {0} of its conversation", LOST = "An answer of line {0} goes to line {1}, which does not exist",
            NO_WORDS = "Line {0} of its conversation says nothing", HIDDEN = "Its conversation never begins with line {0}: line {1} goes first and always can", TALK = "Line {0} of its conversation: {1}", NO_LINE = "There is no line {0}", NO_ABOUT = "A condition or a deed does not say what it is about",
            NO_TASK = "There is no task called {0}", NO_STEP = "The task {0} has no step {1}", NOBODY = "Nobody can talk to {0}", TASK_EMPTY = "The task {0} has no steps, so it is done when it begins", TASK_ITEM = "The task {0} asks for an item that does not exist: {1}", TASK_GIVES = "The task {0} gives an item that does not exist: {1}",
            TASK_BLANK = "Step {1} of the task {0} does not say what it is about", TASK_SILENT = "Step {1} of the task {0} has no text for the players";
    /** What a task can ask to defeat, besides the enemies of the editor by their name. */
    static final List<String> ENEMIES = Stream.concat(Stream.of("minion", "warrior", "mage", "golem"), Mobs.kinds().stream()).toList();
    private static final String SAME_ITEM = "Another item is called {0} too, and only the first one counts", OF_MINECRAFT = "Minecraft has an item called {0} too. Only minecraft:{0} is that one now",
            NO_NAME = "It has no name, so nothing can ask for it", MANY_ITEMS = "Only the first {0} items count", BEYOND = "{0} goes from {1} to {2}", CANNOT_BE = "{0} cannot be {1}",
            NO_SIGNAL = "It is a key that sends no signal, so using it does nothing", NO_NEAR = "No level has an object called {0}", BAD_LIST = "There are no items like this: {0}";
    private static final String SAME_FOE = "Another enemy is called {0} too, and only the first one counts", MANY_FOES = "Only the first {0} enemies count", OF_GAME = "There is already an enemy called {0}, and scripts mean that one",
            NO_ATTACK = "It has no moves, so it only gives a blow", ATTACK = "Move {0}: {1}", NO_CALLS = "It calls nobody: write a name in Calls", CALLS_BOSS = "{0} is a boss, and a boss cannot be called", NO_PHASE = "There is no phase {0}",
            NEVER_USED = "It ends before it begins, so it is never used", EMPTY_PHASE = "It has no moves from phase {0} on, so it does nothing", FIRST_EMPTY = "It has no moves before phase 1, so it does nothing", SHORT_PHASE = "Phase {0} never lasts: phase {1} begins at the same time or before",
            SAME_WEAKNESS = "It says twice how much {0} hurts it, and only the first one counts";
    private static final String NO_PLACE = "Team {0} has no place to begin, so it begins where the level does", NO_TEAM = "There is no team {0}", NO_FLAGS = "The goal of the level is not to bring flags, so this one is not there", NO_HOLDING = "The goal of the level is not to hold a place, so this one gives no points",
            SAME_COLOUR = "Two teams have the same colour";
    private static final String TOO_FEW = "The level cannot be won: it asks for {0} and there are only {1}", NEVER_OUT = "The level cannot be won: this is one of those to collect, and it never comes out", TOO_FAR = "There is hardly time to get here: {0} metres in {1} seconds",
            NO_WAVE = "No wave has the number {0}, so nobody comes from here", NO_WAVES = "The goal of the level has no waves, so nobody comes from here", NOT_ATTACKED = "The goal of the level is not to defend, so nobody attacks this", NO_CRYSTAL = "The goal of the level is another one, so no crystal appears here";
    private static final String NOT_THERE = "It is not in the level when it is played: the rules of the game take it away", NOT_IN_GAME = "The rules of the game have no place for this: {0}",
            TASK_RULES = "The task {0} gives or asks for this, and the rules of the game have no place for it: {1}", RULES_GIVE = "The rules of the game give this at the start, and there are no items like it: {0}";
    private static final int NEVER = Integer.MAX_VALUE, MAX_REFUSALS = 20;
    /** Less than this between a gate and a door lets nobody through. */
    private static final float GAP = 0.5f;
    /** Metres from which a hero can wound an enemy with a blow. An arrow gets further, but nobody is sure to have one. */
    private static final float REACH = 4;

    private final Scene scene;
    private final SceneSerializer serializer;
    /** Those of the whole game. */
    private final Tasks tasks;
    private final Items items;
    private final OwnFoes foes;
    private final OwnAbilities abilities;
    private final List<Problem> problems = new ArrayList<>();

    private LevelCheck(Scene scene, SceneSerializer serializer, Items items, OwnFoes foes, OwnAbilities abilities, Tasks tasks) {
        this.foes = foes;
        this.abilities = abilities;
        this.items = items;
        this.scene = scene;
        this.tasks = new Tasks();
        this.tasks.tasks.addAll(tasks.tasks);
        // One that comes whole, such as those of the depths, has its own.
        for (Tasks own : scene.all(Tasks.class)) this.tasks.tasks.addAll(own.tasks);
        this.serializer = serializer;
    }

    /** Every text that a problem may have, for the test of the translations. */
    static List<String> texts() {
        List<String> all = new ArrayList<>(REFUSALS);
        all.addAll(List.of(GOALS, UNWINNABLE, GOLEM, NO_FILE, MODEL, NOWHERE, UNSENT, UNHEARD, UNSENT_LIKE, UNHEARD_LIKE, GATE, NO_LOOK, NO_CLIP, PEACE, UNKNOWN, NO_PARTICLE, NO_SOUND, PROFESSION, GIVES_NOTHING, BOSS, NOT_SOLID, SKIPPED, OVERLAP, OUTSIDE, JOINS_NOTHING, NOT_LAST, STILL, PICTURE, NO_ROOM, NO_STRENGTH, BOX_MOVES, ON_BOX, OWN_SIZE, STUCK, SCRIPT, NO_OBJECT, NO_ENEMY, NO_MOVER, NO_AREA, NOT_GIVEN, NO_SCENE, NO_STEPS, NO_BEGINNING, AGAIN, EMPTY, TOO_SHORT, BURIED, BLIND));
        all.addAll(List.of(SKIES, NO_WEATHER, NO_SKY, NO_CHANGE));
        all.addAll(List.of(SAME_HERO, MANY_HEROES, NO_ABILITY, BAD_START));
        all.addAll(List.of(SAME_ABILITY, MANY_ABILITIES, USUAL_ABILITY, NO_EFFECT, EFFECT, NO_SENT, NO_STATUS, NOT_CALLED));
        all.addAll(List.of(NO_BEGIN, ALONE, LOST, NO_WORDS, HIDDEN, TALK, NO_LINE, NO_ABOUT, NO_TASK, NO_STEP, NOBODY, TASK_EMPTY, TASK_ITEM, TASK_GIVES, TASK_BLANK, TASK_SILENT));
        all.addAll(List.of(SAME_ITEM, OF_MINECRAFT, NO_NAME, MANY_ITEMS, BEYOND, CANNOT_BE, NO_SIGNAL, NO_NEAR, BAD_LIST));
        all.addAll(List.of(SAME_FOE, MANY_FOES, OF_GAME, NO_ATTACK, ATTACK, NO_CALLS, CALLS_BOSS, NO_PHASE, NEVER_USED, EMPTY_PHASE, FIRST_EMPTY, SHORT_PHASE, SAME_WEAKNESS));
        all.addAll(List.of(NO_PLACE, NO_TEAM, NO_FLAGS, NO_HOLDING, SAME_COLOUR, TOO_FEW, NEVER_OUT, TOO_FAR, NO_WAVE, NO_WAVES, NOT_ATTACKED, NO_CRYSTAL));
        all.addAll(List.of(NOT_THERE, NOT_IN_GAME, TASK_RULES, RULES_GIVE, "coins"));
        all.addAll(WayCheck.texts());
        return all;
    }

    /** {@code sent} are the signals of the game itself, and {@code loads} says whether a model can be used. {@code clips} gives its animations, and {@code sounds} says whether there is one with that name. */
    static List<Problem> of(Scene scene, SceneSerializer serializer, List<String> sent, Predicate<String> loads, Function<String, List<AnimationClip>> clips, Predicate<String> sounds) {
        return of(scene, serializer, Items.of(scene), OwnFoes.of(scene), sent, new Tasks(), loads, clips, sounds);
    }

    /**
     * What is wrong in the items of a game, which are a scene of their own. {@code named} says whether some level has an object with a name.
     */
    static List<Problem> ofItems(Scene scene, SceneSerializer serializer, Predicate<String> loads, Predicate<String> named) {
        LevelCheck check = new LevelCheck(scene, serializer, Items.of(scene), OwnFoes.USUAL, OwnAbilities.USUAL, new Tasks());
        check.own(loads, named);
        return check.problems;
    }

    /** What a level or the tasks use and the rules of the game do not have. The scene is still as its author made it. */
    static List<Problem> ofRules(Scene scene, GameRules rules, SceneSerializer serializer, Items items, Tasks tasks) {
        LevelCheck check = new LevelCheck(scene, serializer, items, OwnFoes.of(scene), OwnAbilities.of(scene), tasks);
        GameRules all = rules.checked();
        if (all.bag()) for (Items.Thing thing : items.list(all.carries)) if (thing.goods() == null) check.add(false, null, RULES_GIVE, thing.said());
        for (Entity entity : scene.entities()) for (Component component : entity.components()) {
            if (GameRules.gone(component, all)) check.add(false, entity, NOT_THERE);
            if (component instanceof Goal goal && goal.is(Goal.COLLECT) && GameRules.gone(goal.item, all)) check.add(true, entity, NOT_IN_GAME, goal.item.strip());
            if (component instanceof Talker who) for (Talker.Line line : who.lines) {
                for (Talker.When when : line.when) if (when.kind == Talker.When.Kind.ITEM && GameRules.gone(when.text, all)) check.say(entity, line, because(NOT_IN_GAME, when.text.strip()));
                for (Talker.Deed deed : line.does) {
                    if (deed.kind == Talker.Deed.Kind.COINS && !all.coins) check.say(entity, line, because(NOT_IN_GAME, because("coins")));
                    if ((deed.kind == Talker.Deed.Kind.GIVE || deed.kind == Talker.Deed.Kind.TAKE) && GameRules.gone(deed.text, all)) check.say(entity, line, because(NOT_IN_GAME, deed.text.strip()));
                }
            }
            if (component instanceof Script script && script.mistake() == null) for (Program.Use use : script.program().uses()) {
                boolean item = switch (use.builtin()) {
                    case DROP -> use.value() == 0;
                    case GIVE, HAS, TAKE -> use.value() == 1;
                    default -> false;
                };
                if (item && GameRules.gone(use.text(), all)) check.add(false, entity, SCRIPT, use.line(), because(NOT_IN_GAME, use.text()));
            }
        }
        for (Tasks.Task task : check.tasks.tasks) {
            if (task.coins > 0 && !all.coins) check.add(false, null, TASK_RULES, task.name, because("coins"));
            if (GameRules.gone(task.item, all)) check.add(false, null, TASK_RULES, task.name, task.item.strip());
            for (Tasks.Step step : task.steps) if (step.kind == Tasks.Kind.BRING && GameRules.gone(step.what, all)) check.add(false, null, TASK_RULES, task.name, step.what.strip());
        }
        return check.problems;
    }

    /** What is wrong in the enemies of a game, which are another scene. */
    static List<Problem> ofFoes(Scene scene, SceneSerializer serializer, Items items, Predicate<String> loads) {
        LevelCheck check = new LevelCheck(scene, serializer, items, OwnFoes.of(scene.all(GameFoe.class)), OwnAbilities.USUAL, new Tasks());
        check.kinds(loads);
        return check.problems;
    }

    /** The same of its abilities. */
    static List<Problem> ofAbilities(Scene scene, SceneSerializer serializer, Predicate<String> sounds) {
        LevelCheck check = new LevelCheck(scene, serializer, Items.USUAL, OwnFoes.USUAL, OwnAbilities.USUAL, new Tasks());
        check.abilities(sounds);
        return check.problems;
    }

    static List<Problem> of(Scene scene, SceneSerializer serializer, Items items, OwnFoes foes, List<String> sent, Tasks tasks, Predicate<String> loads, Function<String, List<AnimationClip>> clips, Predicate<String> sounds) {
        return of(scene, serializer, items, foes, OwnAbilities.of(scene), sent, tasks, loads, clips, sounds);
    }

    /** {@code items} and {@code tasks} are the ones that the game has, which the scene of the editor does not. */
    static List<Problem> of(Scene scene, SceneSerializer serializer, Items items, OwnFoes foes, OwnAbilities abilities, List<String> sent, Tasks tasks, Predicate<String> loads, Function<String, List<AnimationClip>> clips, Predicate<String> sounds) {
        LevelCheck check = new LevelCheck(scene, serializer, items, foes, abilities, tasks);
        check.refusals();
        check.models(loads, clips);
        check.sounds(sounds);
        check.scenes(sounds);
        check.beings();
        check.forces();
        check.heroes();
        check.skies();
        check.talks();
        check.tasks();
        check.scripts(sounds);
        check.areas();
        Rooms rooms = null;
        try {
            rooms = Rooms.of(scene);
        } catch (IllegalArgumentException e) {
            // Already among the refusals.
        }
        Map<String, Integer> earliest = check.earliest(sent, rooms);
        Set<String> told = check.ending(earliest);
        check.signals(sent, told);
        if (rooms != null) check.gates(rooms, earliest);
        if (rooms != null) check.problems.addAll(WayCheck.of(scene, rooms, check.problems, check.tasks.sends(), check.foes));
        return check.problems;
    }

    private void add(boolean error, Entity entity, String text, Object... values) {
        problems.add(new Problem(text, List.of(values), error, entity));
    }

    // ---- What the rules refuse ----

    /** Builds the real game, takes out what it refuses and tries again, so that one mistake does not hide the others. */
    private void refusals() {
        List<Component> parts = new ArrayList<>();
        for (Entity entity : scene.entities()) for (Component component : entity.components()) if (component instanceof SignalUser || component instanceof Zone || component instanceof Merchant || component instanceof Enchanter || component instanceof WavePlace || component instanceof Guarded || component instanceof TeamPlace || component instanceof TeamFlag) parts.add(component);
        // Doors first and the start last: when they do not fit together, the start is the one out of place.
        // And after everything the goal, which asks for things that have to be there.
        parts.sort(Comparator.comparingInt(part -> part instanceof Goal ? 3 : !(part instanceof Spawner spawner) ? 1 : spawner.kind.equals("door") ? 0 : spawner.kind.equals("start") ? 2 : 1));
        boolean altarOut = false;
        for (int round = 0; round < MAX_REFUSALS; round++) {
            Problem refusal = round == 0 ? refusal(scene) : refusal(only(parts));
            if (refusal == null) return;
            if (same(refusal, List.of())) {
                // It lacks something. Not the altar if it is there and was taken out for another reason.
                if (!altarOut || !refusal.text().equals(NO_ALTAR)) problems.add(refusal);
                return;
            }
            // The fewest parts that are refused in the same way end in the one to blame.
            int fine = 0, refused = parts.size();
            while (refused - fine > 1) {
                int middle = (fine + refused) / 2;
                if (same(refusal, parts.subList(0, middle))) refused = middle;
                else fine = middle;
            }
            Component blamed = parts.remove(refused - 1);
            if (blamed instanceof Spawner spawner && spawner.kind.equals("altar") || blamed instanceof Goal goal && goal.special()) altarOut = true;
            // Everything over a limit is one mistake.
            if (refusal.text().startsWith("More than")) parts.subList(refused - 1, parts.size()).removeIf(part -> alike(part, blamed));
            // Without the doors taken out before, the rules count the rooms differently.
            List<Object> values = refusal.text().equals(DOOR) && scene.all(Area.class).isEmpty() ? List.of(west(blamed.entity()) + 1) : refusal.values();
            problems.add(new Problem(refusal.text(), values, true, blamed.entity()));
        }
    }

    private static boolean alike(Component a, Component b) {
        return a instanceof Spawner one && b instanceof Spawner other ? one.kind.equals(other.kind) : a instanceof Effect && b instanceof Effect || a.getClass() == b.getClass();
    }

    private long west(Entity door) {
        return scene.all(Spawner.class).stream().filter(s -> s.kind.equals("door") && s.entity().worldMatrix().m30() < door.worldMatrix().m30()).count();
    }

    private boolean same(Problem refusal, List<Component> parts) {
        Problem other = refusal(only(parts));
        return other != null && other.text().equals(refusal.text());
    }

    /** Why the rules do not take a scene, or null. */
    private Problem refusal(Scene scene) {
        try {
            new CrystalDepthsGame(scene, null, new Progress(), p -> {}, items, foes);
            return null;
        } catch (RuntimeException e) {
            String message = e.getMessage() == null ? e.toString() : e.getMessage();
            for (String text : REFUSALS) {
                Matcher matcher = Pattern.compile(Pattern.quote(text).replace("{0}", "\\E(.+)\\Q"), Pattern.DOTALL).matcher(message);
                if (matcher.matches()) return new Problem(text, matcher.groupCount() == 0 ? List.of() : List.of(matcher.group(1)), true, null);
            }
            return new Problem(message, List.of(), true, null);
        }
    }

    /** A copy with some of the parts, and all the solid boxes. The scene of the editor is never touched. */
    private Scene only(Collection<Component> parts) {
        Set<Component> kept = Collections.newSetFromMap(new IdentityHashMap<>());
        kept.addAll(parts);
        Scene copy = new Scene();
        Map<Entity, Entity> made = new HashMap<>();
        for (Entity from : scene.entities()) {
            Entity to = copy.create(from.name);
            to.transform.position.set(from.transform.position);
            to.transform.rotation.set(from.transform.rotation);
            to.transform.scale.set(from.transform.scale);
            for (Component component : from.components()) if (component instanceof BoxCollider || component instanceof Area || component instanceof GameRules || kept.contains(component)) to.add(serializer.copy(component));
            BlockGrid blocks = from.get(BlockGrid.class);
            if (blocks != null) to.add(new BlockGrid()).restore(blocks.freeze());
            made.put(from, to);
        }
        made.forEach((from, to) -> to.parent(made.get(from.parent())));
        return copy;
    }

    // ---- What it uses ----

    private void models(Predicate<String> loads, Function<String, List<AnimationClip>> clips) {
        for (ModelRenderer look : scene.all(ModelRenderer.class)) {
            if (look.model.isBlank()) add(true, look.entity(), NO_FILE);
            else if (!loads.test(look.model)) add(true, look.entity(), MODEL, look.model);
            else {
                Foe foe = look.entity().get(Foe.class);
                List<AnimationClip> known = clips.apply(look.model);
                Set<String> wanted = new LinkedHashSet<>(List.of(look.animation));
                if (foe != null) wanted.addAll(List.of(foe.idle, foe.run, foe.attack, foe.death));
                for (String name : wanted) if (!name.isBlank() && Clips.find(known, name) == null) add(false, look.entity(), NO_CLIP, name.strip());
            }
        }
        for (Teleporter teleporter : scene.all(Teleporter.class)) if (teleporter.target() == null) add(false, teleporter.entity(), NOWHERE);
        for (ParticleEmitter particles : scene.all(ParticleEmitter.class)) {
            String sprite = Foe.text(particles.sprite).strip();
            if (!sprite.isEmpty() && !ParticleSheet.NAMES.contains(sprite)) add(false, particles.entity(), NO_PARTICLE, sprite);
        }
        for (Push push : scene.all(Push.class)) {
            String sprite = Foe.text(push.sprite).strip();
            if (!sprite.isEmpty() && !ParticleSheet.NAMES.contains(sprite)) add(false, push.entity(), NO_PARTICLE, sprite);
        }
    }

    private void sounds(Predicate<String> known) {
        for (SoundEmitter emitter : scene.all(SoundEmitter.class)) {
            String name = Foe.text(emitter.sound);
            if (!name.isBlank() && !known.test(name)) add(false, emitter.entity(), NO_SOUND, name);
        }
    }

    /** Whether a script shows scenes. Which ones it is not always written in it, so then any of them may begin. */
    static boolean scenesCalled(Scene scene) {
        return scene.all(Script.class).stream().anyMatch(script -> script.program() != null && script.program().calls(Builtin.CUTSCENE))
                || scene.all(Talker.class).stream().flatMap(talker -> talker.lines.stream()).flatMap(line -> line.does.stream()).anyMatch(deed -> deed.kind == Talker.Deed.Kind.SCENE);
    }

    private void scenes(Predicate<String> sounds) {
        List<Cutscene> all = scene.all(Cutscene.class);
        if (all.isEmpty()) return;
        boolean called = scenesCalled(scene);
        List<Box> solids = new ArrayList<>();
        for (BoxCollider collider : scene.all(BoxCollider.class)) if (collider.entity().get(Spawner.class) == null && !Level.goesAway(collider.entity()) && MovingPart.carrier(collider.entity()) == null) solids.add(collider.box());
        for (BlockGrid grid : scene.all(BlockGrid.class)) solids.addAll(GridSolids.of(grid));
        for (Cutscene shown : all) {
            Entity entity = shown.entity();
            if (shown.steps.isEmpty()) add(false, entity, NO_STEPS);
            if (!called && shown.hears().isEmpty()) add(false, entity, NO_BEGINNING);
            if (!shown.once && shown.sends().stream().anyMatch(shown.hears()::contains)) add(false, entity, AGAIN);
            List<Cutscene.Step> texts = shown.ordered().stream().filter(step -> step.kind == Cutscene.Kind.TEXT).toList();
            for (Cutscene.Step step : shown.ordered()) {
                String at = String.format(java.util.Locale.ROOT, "%.1f", step.time);
                switch (step.kind) {
                    case CAMERA -> {
                        Vector3f eye = entity.worldMatrix().transformPosition(new Vector3f(step.x, step.y, step.z)), look = entity.worldMatrix().transformPosition(new Vector3f(step.lookX, step.lookY, step.lookZ));
                        if (eye.distance(look) < 0.05f) add(false, entity, BLIND, at);
                        Box point = Box.centered(eye.x, eye.y, eye.z, 0.01f, 0.01f, 0.01f);
                        if (solids.stream().anyMatch(point::overlaps)) add(false, entity, BURIED, at);
                    }
                    case TEXT -> {
                        int next = texts.indexOf(step) + 1;
                        float until = next < texts.size() ? Math.min(step.end(), texts.get(next).time) : step.end();
                        if (step.text.isBlank()) add(false, entity, EMPTY, at);
                        else if (step.text.strip().length() / CutsceneTrack.TYPED > until - step.time) add(false, entity, TOO_SHORT, at);
                        if (!step.picture.isBlank() && Goods.of(step.picture.strip()) == null) add(false, entity, UNKNOWN, step.picture.strip());
                    }
                    case SOUND -> {
                        String name = DepthsView.sound(step.text);
                        if (step.text.isBlank()) add(false, entity, EMPTY, at);
                        else if (name == null || !sounds.test(name)) add(false, entity, NO_SOUND, step.text.strip());
                    }
                    case SIGNAL -> {
                        if (SignalUser.names(step.text).isEmpty()) add(false, entity, EMPTY, at);
                    }
                    case FADE -> { }
                }
            }
        }
    }

    // ---- The items of the game ----

    private static Problem word(String field) {
        return new Problem(Character.toUpperCase(field.charAt(0)) + field.substring(1).replaceAll("([A-Z])", " $1").toLowerCase(java.util.Locale.ROOT), List.of(), false, null);
    }

    private static String number(float value) {
        return value == Math.rint(value) ? String.valueOf((int) value) : String.valueOf(value);
    }

    private void own(Predicate<String> loads, Predicate<String> named) {
        Set<String> names = new HashSet<>();
        for (GameItem item : scene.all(GameItem.class)) {
            Entity entity = item.entity();
            GameItem made = item.checked();
            String key = Items.key(made.name), name = made.name;
            if (key.isEmpty()) add(true, entity, NO_NAME);
            else if (names.contains(key)) add(true, entity, SAME_ITEM, name);
            else if (names.size() == Items.MOST) add(true, entity, MANY_ITEMS, Items.MOST);
            else names.add(key);
            if (Goods.of(key) != null) add(false, entity, OF_MINECRAFT, key);
            one(entity, "kind", item.kind, GameItem.KINDS);
            one(entity, "rarity", item.rarity, GameItem.RARITIES);
            if (item.uses("slot")) one(entity, "slot", item.slot, GameItem.SLOTS);
            if (item.uses("effect") && !Foe.text(item.effect).isBlank()) one(entity, "effect", item.effect, item.effects());
            for (GameItem.Limit limit : item.impossible()) add(true, entity, BEYOND, word(limit.field()), number(limit.least()), number(limit.most()));
            if (Goods.of(Foe.text(item.look).strip()) == null) add(true, entity, UNKNOWN, Foe.text(item.look).strip());
            if (!made.model.isEmpty() && !loads.test(made.model)) add(true, entity, MODEL, made.model);
            if (made.kind.equals(GameItem.RANGED)) {
                if (OwnLooks.isModel(made.projectile) ? !loads.test(made.projectile) : Goods.of(made.projectile) == null) {
                    add(true, entity, OwnLooks.isModel(made.projectile) ? MODEL : UNKNOWN, made.projectile);
                }
                if (!made.ammo.isEmpty() && items.find(made.ammo) == null) add(true, entity, UNKNOWN, made.ammo);
            }
            if (!made.kind.equals(GameItem.KEY)) continue;
            if (made.sends().isEmpty()) add(false, entity, NO_SIGNAL);
            if (!made.near.isEmpty() && !named.test(made.near)) add(false, entity, NO_NEAR, made.near);
        }
    }

    /** The enemies of the game. */
    private void kinds(Predicate<String> loads) {
        Set<String> names = new HashSet<>();
        for (GameFoe foe : scene.all(GameFoe.class)) {
            Entity entity = foe.entity();
            GameFoe made = foe.checked();
            String key = OwnFoes.key(made.name);
            if (key.isEmpty()) add(true, entity, NO_NAME);
            else if (names.contains(key)) add(true, entity, SAME_FOE, made.name);
            else if (names.size() == OwnFoes.MOST) add(true, entity, MANY_FOES, OwnFoes.MOST);
            else names.add(key);
            if (Set.of("minion", "warrior", "mage", "golem").contains(key)) add(true, entity, OF_GAME, key);
            if (made.look.isEmpty()) add(false, entity, NO_LOOK);
            else if (!loads.test(made.look)) add(true, entity, MODEL, made.look);
            if (!made.holds.isEmpty() && items.find(made.holds) == null) add(true, entity, UNKNOWN, made.holds);
            listed(entity, made.drops);
            for (GameFoe.Limit limit : foe.impossible()) add(true, entity, BEYOND, word(limit.field()), number(limit.least()), number(limit.most()));
            Set<String> weak = new HashSet<>();
            for (GameFoe.Weakness weakness : foe.weaknesses) {
                one(entity, "against", weakness.against, GameFoe.AGAINST);
                if (!weak.add(weakness.against())) add(false, entity, SAME_WEAKNESS, weakness.against());
            }
            if (foe.moves.isEmpty()) add(false, entity, NO_ATTACK);
            for (int i = 0; i < foe.moves.size(); i++) attack(foe, i + 1, foe.moves.get(i));
            phases(entity, made);
        }
    }

    /** The abilities of the game. */
    private void abilities(Predicate<String> sounds) {
        Set<String> names = new HashSet<>();
        for (GameAbility ability : scene.all(GameAbility.class)) {
            Entity entity = ability.entity();
            String name = ability.checked().name, key = Items.key(name), shape = Foe.text(ability.shape).strip().toLowerCase(java.util.Locale.ROOT), particles = Foe.text(ability.particles).strip(), sound = Foe.text(ability.sound).strip();
            if (key.isEmpty()) add(true, entity, NO_NAME);
            else if (OwnAbilities.usual(name)) add(true, entity, USUAL_ABILITY, name);
            else if (names.contains(key)) add(true, entity, SAME_ABILITY, name);
            else if (names.size() == OwnAbilities.MOST) add(true, entity, MANY_ABILITIES, OwnAbilities.MOST);
            else names.add(key);
            if (GameAbility.SHAPES.stream().noneMatch(shape::equalsIgnoreCase)) add(true, entity, CANNOT_BE, word("shape"), shape);
            for (String item : ability.uses("throwsItem") ? List.of(Foe.text(ability.item).strip(), Foe.text(ability.throwsItem).strip()) : List.of(Foe.text(ability.item).strip())) if (Goods.of(item) == null) add(true, entity, UNKNOWN, item);
            for (GameFoe.Limit limit : ability.impossible()) add(true, entity, BEYOND, word(limit.field()), number(limit.least()), number(limit.most()));
            if (!particles.isEmpty() && !ParticleSheet.NAMES.contains(particles)) add(false, entity, NO_PARTICLE, particles);
            if (!sound.isEmpty() && !sounds.test(sound)) add(false, entity, NO_SOUND, sound);
            // Those that take the hero somewhere already do something.
            if (ability.does.isEmpty() && !ability.moves()) add(false, entity, NO_EFFECT);
            for (int i = 0; i < ability.does.size(); i++) effect(entity, i + 1, ability.does.get(i));
        }
    }

    private void effect(Entity entity, int number, GameAbility.Effect effect) {
        String kind = Foe.text(effect.kind).strip();
        if (GameAbility.DOES.stream().noneMatch(kind::equalsIgnoreCase)) add(true, entity, EFFECT, number, because(CANNOT_BE, word("kind"), kind));
        for (GameFoe.Limit limit : effect.impossible()) add(true, entity, EFFECT, number, because(BEYOND, word(limit.field()), number(limit.least()), number(limit.most())));
        if (effect.does() == GameAbility.Does.STATUS && effect.status() == null) add(true, entity, EFFECT, number, because(NO_STATUS, Foe.text(effect.status).strip()));
        if (effect.does() == GameAbility.Does.CALL && !GameAbility.HELPERS.contains(effect.helper())) add(true, entity, EFFECT, number, because(NOT_CALLED, Foe.text(effect.calls).strip()));
        if (effect.does() == GameAbility.Does.SIGNAL && SignalUser.names(effect.signal).isEmpty()) add(false, entity, EFFECT, number, because(NO_SENT));
    }

    private void attack(GameFoe foe, int number, GameFoe.Attack attack) {
        Entity entity = foe.entity();
        GameFoe.Attack made = attack.checked();
        String kind = Foe.text(attack.kind).strip().toLowerCase(java.util.Locale.ROOT), effect = Foe.text(attack.effect).strip().toLowerCase(java.util.Locale.ROOT);
        if (!Move.IDS.contains(kind)) attack(true, entity, number, because(CANNOT_BE, word("kind"), kind));
        for (GameFoe.Limit limit : attack.impossible()) attack(true, entity, number, because(BEYOND, word(limit.field()), number(limit.least()), number(limit.most())));
        if (attack.uses("effect") && !effect.isEmpty() && !GameItem.HITS.contains(effect)) attack(true, entity, number, because(CANNOT_BE, word("effect"), effect));
        if (!made.ammo.isEmpty() && items.find(made.ammo) == null) attack(true, entity, number, because(UNKNOWN, made.ammo));
        if (made.move() == Move.SUMMON) {
            GameFoe called = foes.find(made.calls);
            if (made.calls.isEmpty()) attack(true, entity, number, because(NO_CALLS));
            else if (GameFoe.HELPERS.contains(made.calls.toLowerCase(java.util.Locale.ROOT))) return;
            else if (called == null && !made.calls.equalsIgnoreCase("golem")) attack(true, entity, number, because(NO_ENEMY, made.calls));
            else if (called == null || called.boss) attack(true, entity, number, because(CALLS_BOSS, made.calls));
        }
        int last = foe.phases.size();
        for (int phase : new int[] {attack.sincePhase, attack.untilPhase}) if (phase < 0 || phase > last) attack(true, entity, number, because(NO_PHASE, phase));
        if (attack.untilPhase > 0 && attack.untilPhase <= attack.sincePhase) attack(true, entity, number, because(NEVER_USED));
    }

    private void attack(boolean error, Entity entity, int number, Problem wrong) {
        add(error, entity, ATTACK, number, wrong);
    }

    /** One that has nothing to do is only a wall, and one that begins with the next is not seen. */
    private void phases(Entity entity, GameFoe foe) {
        for (int phase = 0; phase <= foe.phases.size(); phase++) {
            int now = phase;
            if (foe.moves.stream().anyMatch(attack -> attack.in(now))) continue;
            if (phase == 0) add(false, entity, FIRST_EMPTY);
            else add(false, entity, EMPTY_PHASE, phase);
            break;
        }
        for (int i = 1; i < foe.phases.size(); i++) if (foe.phases.get(i).below >= foe.phases.get(i - 1).below) add(false, entity, SHORT_PHASE, i, i + 1);
    }

    private void one(Entity entity, String field, String said, List<String> all) {
        String clean = Foe.text(said).strip().toLowerCase(java.util.Locale.ROOT);
        if (!all.contains(clean)) add(true, entity, CANNOT_BE, word(field), clean);
    }

    /** Every item of a list has to be one. */
    private void listed(Entity entity, String list) {
        for (Items.Thing thing : items.list(list)) if (thing.goods() == null) add(false, entity, BAD_LIST, thing.said());
    }

    /** The enemies and the items made in the editor. */
    private void beings() {
        // What hangs from one goes with it, and may be all that is seen of it.
        Set<Entity> seen = new HashSet<>();
        for (ModelRenderer look : scene.all(ModelRenderer.class)) for (Entity e = look.entity(); e != null; e = e.parent()) seen.add(e);
        for (Entity entity : scene.entities()) {
            Foe foe = entity.get(Foe.class);
            Pickup item = entity.get(Pickup.class);
            if (entity.get(BoxCollider.class) != null && Level.goesAway(entity)) add(false, entity, NOT_SOLID);
            if (entity.get(BlockGrid.class) != null && (Level.goesAway(entity) || MovingPart.carrier(entity) != null || Pushable.carrier(entity) != null)) add(false, entity, STILL);
            Merchant merchant = entity.get(Merchant.class);
            if (merchant != null && !Trades.PROFESSIONS.contains(Foe.text(merchant.profession).strip())) add(false, entity, PROFESSION, Foe.text(merchant.profession).strip());
            Advancement advancement = entity.get(Advancement.class);
            if (advancement != null && SignalUser.names(advancement.on).isEmpty()) add(false, entity, NOT_GIVEN);
            if (advancement != null && !Foe.text(advancement.item).isBlank() && Goods.of(advancement.item.strip()) == null) add(false, entity, UNKNOWN, advancement.item.strip());
            Spawner spawner = entity.get(Spawner.class);
            if (spawner != null && Set.of("chest", "treasure").contains(spawner.kind)) listed(entity, spawner.gives);
            if (merchant != null) listed(entity, merchant.sells);
            if (foe != null) {
                if (!Foe.text(foe.kind).isBlank() && foes.find(foe.kind) == null) add(true, entity, NO_ENEMY, foe.kind.strip());
                listed(entity, foe.drops);
                if (!Foe.text(foe.holds).isBlank() && items.find(foe.holds) == null) add(false, entity, UNKNOWN, foe.holds.strip());
            }
            if (foe == null && item == null) continue;
            if (!seen.contains(entity) && (item == null || item.goods(items) == null && !(item.coins > 0 && !GameRules.of(scene).coinItem.isEmpty()))) add(false, entity, NO_LOOK);
            boolean unknown = item != null && !Foe.text(item.item).isBlank() && item.goods(items) == null;
            if (unknown) add(false, entity, UNKNOWN, item.item.strip());
            if (item != null && !unknown && item.goods(items) == null && item.coins <= 0 && item.potions <= 0 && item.health <= 0 && item.sends().isEmpty()) add(false, entity, GIVES_NOTHING);
        }
    }

    /** Liquids, what pushes and what is pushed. */
    private void forces() {
        List<Zone> zones = new ArrayList<>(scene.all(Liquid.class));
        zones.addAll(scene.all(Push.class));
        for (Zone zone : zones) {
            if (!(zone.width > 0 && zone.height > 0 && zone.depth > 0)) add(false, zone.entity(), NO_ROOM);
            else if (zone instanceof Push push && Math.abs(push.pushX) + Math.abs(push.pushY) + Math.abs(push.pushZ) < 0.05f) add(false, zone.entity(), NO_STRENGTH);
        }
        // Null in those from before it was there. Whoever switched it off knows.
        for (BlockGrid grid : scene.all(BlockGrid.class)) if (grid.swimAndClimb == null && GridSolids.wouldWork(grid)) add(false, grid.entity(), PICTURE);
        List<Pushable> boxes = scene.all(Pushable.class);
        if (boxes.isEmpty()) return;
        List<Box> solids = new ArrayList<>();
        for (BoxCollider collider : scene.all(BoxCollider.class)) if (!Level.goesAway(collider.entity()) && Pushable.carrier(collider.entity()) == null) solids.add(collider.box());
        for (BlockGrid grid : scene.all(BlockGrid.class)) solids.addAll(GridSolids.of(grid));
        for (Pushable box : boxes) {
            Entity entity = box.entity();
            if (!(box.width > 0 && box.height > 0)) add(false, entity, NO_ROOM);
            else if (!(box.speed > 0)) add(false, entity, NO_STRENGTH);
            if (MovingPart.carrier(entity) != null) add(false, entity, BOX_MOVES);
            if (!(box.width > 0.2f && box.height > 0.2f)) continue;
            Vector3f at = entity.worldMatrix().getTranslation(new Vector3f());
            // It may touch the floor and what is beside it.
            Box place = Box.centered(at.x, at.y + 0.05f, at.z, box.width - 0.1f, box.height - 0.1f, box.width - 0.1f);
            if (solids.stream().anyMatch(place::overlaps)) add(false, entity, STUCK);
        }
        for (Entity entity : scene.entities()) {
            Entity carrier = Pushable.carrier(entity);
            if (carrier == null) continue;
            if (entity.get(BoxCollider.class) != null) add(false, entity, OWN_SIZE);
            if (entity.components().stream().anyMatch(c -> c instanceof Zone) || entity != carrier && MovingPart.carrier(entity) == entity) add(false, entity, ON_BOX);
        }
    }

    /** What the kinds of hero of the level say that does not count. */
    private void skies() {
        List<Sky> all = scene.all(Sky.class);
        for (Sky sky : all) {
            if (sky != all.getFirst()) add(false, sky.entity(), SKIES);
            if (!Foe.text(sky.weather).isBlank() && Weather.of(sky.weather) == null) add(false, sky.entity(), NO_WEATHER, sky.weather.strip());
        }
        for (SkyChange change : scene.all(SkyChange.class)) {
            if (all.isEmpty()) add(false, change.entity(), NO_SKY);
            else if (!Foe.text(change.weather).isBlank() && Weather.of(change.weather) == null) add(false, change.entity(), NO_WEATHER, change.weather.strip());
            else if (Foe.text(change.weather).isBlank() && change.toHour < 0) add(false, change.entity(), NO_CHANGE);
        }
    }

    private void heroes() {
        Set<String> names = new HashSet<>();
        for (HeroKind made : scene.all(HeroKind.class)) {
            Entity entity = made.entity();
            String name = made.checked().name;
            if (names.contains(name)) add(false, entity, SAME_HERO, name);
            else if (names.size() == HeroKind.MOST) add(false, entity, MANY_HEROES, HeroKind.MOST);
            else names.add(name);
            if (!Foe.text(made.item).isBlank() && Goods.of(made.item.strip()) == null) add(false, entity, UNKNOWN, made.item.strip());
            for (String ability : List.of(Foe.text(made.first), Foe.text(made.second))) if (!ability.isBlank() && abilities.find(ability) == null) add(false, entity, NO_ABILITY, ability.strip());
            for (Items.Thing thing : made.things(items)) if (thing.goods() == null) add(false, entity, BAD_START, thing.said());
        }
    }

    // ---- Conversations and tasks ----

    private void talks() {
        for (Talker who : scene.all(Talker.class)) {
            Entity entity = who.entity();
            Map<Integer, Integer> steps = who.steps();
            if (steps.isEmpty()) add(false, entity, NO_BEGIN);
            // The first line that begins and that nothing holds back.
            Talker.Line always = null;
            for (Talker.Line line : who.lines) {
                if (!steps.isEmpty() && !steps.containsKey(line.id)) add(false, entity, ALONE, line.id);
                if (line.text.isBlank()) add(false, entity, NO_WORDS, line.id);
                if (line.begins && always != null) add(false, entity, HIDDEN, line.id, always.id);
                else if (line.begins && line.when.isEmpty()) always = line;
                for (Talker.Answer answer : line.answers) if (answer.to != 0 && who.line(answer.to) == null) add(false, entity, LOST, line.id, answer.to);
                for (Talker.When when : line.when) say(entity, line, wrong(who, when));
                for (Talker.Deed deed : line.does) say(entity, line, wrong(deed));
            }
        }
    }

    private void say(Entity entity, Talker.Line line, Problem wrong) {
        if (wrong != null) add(false, entity, TALK, line.id, wrong);
    }

    private static Problem because(String text, Object... values) {
        return new Problem(text, List.of(values), false, null);
    }

    private Problem wrong(Talker who, Talker.When when) {
        if (when.kind == Talker.When.Kind.HEARD) return who.line(when.number) == null ? because(NO_LINE, when.number) : null;
        String name = when.text.strip();
        if (name.isEmpty()) return because(NO_ABOUT);
        if (when.kind == Talker.When.Kind.ITEM) return CrystalDepthsGame.item(name, items) == null ? because(UNKNOWN, name) : null;
        if (!when.kind.task()) return null;
        Tasks.Task task = tasks.find(name);
        return task == null ? because(NO_TASK, name) : when.kind == Talker.When.Kind.TASK_STEP && when.number > task.steps.size() ? because(NO_STEP, name, when.number) : null;
    }

    private Problem wrong(Talker.Deed deed) {
        String name = deed.text.strip();
        if (deed.kind == Talker.Deed.Kind.COINS) return null;
        if (name.isEmpty()) return because(NO_ABOUT);
        return switch (deed.kind) {
            case GIVE, TAKE -> CrystalDepthsGame.item(name, items) == null ? because(UNKNOWN, name) : null;
            case START, FINISH -> tasks.find(name) == null ? because(NO_TASK, name) : null;
            case SCENE -> {
                Entity shown = Story.named(scene, name);
                yield shown == null ? because(NO_OBJECT, name) : shown.get(Cutscene.class) == null ? because(NO_SCENE, name) : null;
            }
            default -> null;
        };
    }

    /** Only what no level can mend: who has to be talked to may be in another one. */
    private void tasks() {
        for (Tasks.Task task : tasks.tasks) {
            if (task.steps.isEmpty()) add(false, null, TASK_EMPTY, task.name);
            if (!task.item.isBlank() && CrystalDepthsGame.item(task.item, items) == null) add(false, null, TASK_GIVES, task.name, task.item.strip());
            for (int i = 0; i < task.steps.size(); i++) {
                Tasks.Step step = task.steps.get(i);
                if (step.text.isBlank()) add(false, null, TASK_SILENT, task.name, i + 1);
                if (step.what.isBlank() && step.kind != Tasks.Kind.DEFEAT) add(false, null, TASK_BLANK, task.name, i + 1);
                else if (step.kind == Tasks.Kind.BRING && CrystalDepthsGame.item(step.what, items) == null) add(false, null, TASK_ITEM, task.name, step.what.strip());
            }
        }
    }

    /** Their mistakes, and the names in them that mean nothing. Those that are put together while they run nobody knows. */
    private void scripts(Predicate<String> sounds) {
        for (Script script : scene.all(Script.class)) {
            if (script.mistake() != null) {
                add(true, script.entity(), SCRIPT, script.mistake().line, new Problem(script.mistake().text, List.of(script.mistake().values), true, null));
                continue;
            }
            for (Program.Use use : script.program().uses()) {
                String wrong = wrong(script, use, sounds);
                if (wrong != null) add(false, script.entity(), SCRIPT, use.line(), new Problem(wrong, List.of(use.text()), false, null));
            }
        }
    }

    private String wrong(Script script, Program.Use use, Predicate<String> sounds) {
        String text = use.text();
        Entity entity = script.named(text);
        return switch (use.builtin()) {
            case SOUND -> use.value() == 1 ? entity == null ? NO_OBJECT : null : ScriptNews.sound(text) == null || !sounds.test(ScriptNews.sound(text)) ? NO_SOUND : null;
            case PARTICLES -> use.value() == 1 ? entity == null ? NO_OBJECT : null : ParticleSheet.NAMES.contains(text.replaceFirst("^minecraft:", "")) ? null : NO_PARTICLE;
            case SPAWN -> use.value() == 1 ? entity == null ? NO_OBJECT : null : CrystalDepthsGame.spawns(text, entity, foes) ? null : NO_ENEMY;
            case DROP, GIVE -> use.value() == (use.builtin() == Builtin.DROP ? 0 : 1) ? CrystalDepthsGame.gives(text, items) ? null : UNKNOWN : use.builtin() == Builtin.DROP && entity == null ? NO_OBJECT : null;
            case HAS, TAKE -> use.value() != 1 || CrystalDepthsGame.gives(text, items) ? null : UNKNOWN;
            case MOVE, TURN -> entity == null ? NO_OBJECT : entity.get(Mover.class) == null ? NO_MOVER : null;
            case CUTSCENE -> entity == null ? NO_OBJECT : entity.get(Cutscene.class) == null ? NO_SCENE : null;
            case PLAYERS, ENEMIES -> entity == null ? NO_OBJECT : entity.get(Area.class) == null && entity.components().stream().noneMatch(Zone.class::isInstance) ? NO_AREA : null;
            case TALK -> use.value() == 0 ? null : entity == null ? NO_OBJECT : entity.get(Talker.class) == null ? NOBODY : null;
            case TASK, STARTTASK, NEXTTASK, ENDTASK -> tasks.find(text) == null ? NO_TASK : null;
            case HEAL, HURT, POSITION, DISTANCE, HEALTH, ALIVE, TEAM -> entity == null ? NO_OBJECT : null;
            default -> null;
        };
    }

    /** Whether a script sends names that nobody can read in it. */
    private boolean anySignal() {
        return scene.all(Script.class).stream().anyMatch(script -> script.program() != null && script.program().sendsUnknown());
    }

    // ---- Rooms that are not a row ----

    private void areas() {
        Rooms rooms;
        try {
            rooms = Rooms.of(scene);
        } catch (IllegalArgumentException e) {
            return;
        }
        if (!rooms.free()) return;
        List<Rooms.Place> places = rooms.places();
        Set<Integer> skipped = new HashSet<>();
        for (Rooms.Place place : places) {
            if (place.room() > 0 && !rooms.exists(place.room() - 1) && skipped.add(place.room())) add(false, place.entity(), SKIPPED, place.room() - 1);
            for (Rooms.Place other : places) {
                if (other.room() >= place.room() || !deep(place.box(), other.box())) continue;
                add(false, place.entity(), OVERLAP, other.room());
                break;
            }
        }
        for (Rooms.Door door : rooms.doors()) if (door.ahead() == door.behind()) add(false, door.entity(), JOINS_NOTHING);
        for (Entity entity : scene.entities()) {
            Spawner spawner = entity.get(Spawner.class);
            if (entity.get(Foe.class) == null && entity.get(Merchant.class) == null && entity.get(Talker.class) == null && entity.get(Enchanter.class) == null && (spawner == null || spawner.kind.equals("door"))) continue;
            Vector3f p = entity.worldMatrix().getTranslation(new Vector3f());
            if (spawner != null && spawner.kind.equals("altar") && rooms.at(p) != rooms.last()) add(false, entity, NOT_LAST, rooms.last());
            // A little under the floor is still in the room.
            if (places.stream().allMatch(place -> place.distance(p.x, p.y, p.z) > 0.5f)) add(false, entity, OUTSIDE, rooms.at(p));
        }
    }

    /** Whether two boxes share more than their walls. */
    private static boolean deep(Box a, Box b) {
        return a.minY() + 0.5f < b.maxY() && a.maxY() > b.minY() + 0.5f && a.exit(b) instanceof float[] exit && Math.hypot(exit[0], exit[1]) > 0.5f;
    }

    // ---- Signals ----

    /** The first room where each signal can go out, at best. Those that can never go out are missing. */
    private Map<String, Integer> earliest(List<String> sent, Rooms rooms) {
        Map<String, Integer> earliest = new HashMap<>();
        for (String name : sent) earliest.put(name, 0);
        for (String name : tasks.sends()) earliest.put(name, 0);
        if (anySignal()) for (Entity entity : scene.entities()) for (String name : SignalUser.heardBy(entity)) earliest.put(name, 0);
        // With areas a higher number does not mean later, so all of them may be the first.
        if (rooms != null) for (int room = 0; room < rooms.count(); room++) if (rooms.exists(room)) earliest.put(CrystalDepthsGame.clearedSignal(room), rooms.free() ? 0 : room);
        for (boolean changed = true; changed; ) {
            changed = false;
            for (Entity entity : scene.entities()) for (Component component : entity.components()) {
                List<String> sends = component instanceof SignalUser user ? SignalUser.sent(user) : List.of();
                if (sends.isEmpty()) continue;
                int room = switch (component) {
                    // A zone that travels may meet the players anywhere.
                    case Trigger trigger -> rooms == null || rooms.free() || MovingPart.carrier(entity) != null ? 0 : rooms.at(trigger.box().minX() - 1, 0, 0);
                    // Neither falls nor is taken before it exists. A blow or a hand may reach a little past a door.
                    case Foe foe -> Math.max(rooms == null || rooms.free() ? 0 : rooms.at(entity.worldMatrix().m30() - REACH, 0, 0), first(foe.on, 0, earliest));
                    case Pickup item -> Math.max(rooms == null || rooms.free() ? 0 : rooms.at(entity.worldMatrix().m30() - item.checked(items).radius - 0.5f, 0, 0), first(item.on, 0, earliest));
                    case Relay relay -> SignalUser.names(relay.on).stream().mapToInt(name -> earliest.getOrDefault(name, NEVER)).max().orElse(NEVER);
                    case Counter counter -> first(counter.on, NEVER, earliest);
                    case Timer timer -> first(timer.on, 0, earliest);
                    case Mover mover -> first(mover.on, 0, earliest);
                    case Cutscene shown -> scenesCalled(scene) ? 0 : first(shown.on, NEVER, earliest);
                    default -> 0;
                };
                if (room != NEVER) for (String name : sends) changed |= room < earliest.getOrDefault(name, NEVER) && earliest.merge(name, room, Math::min) == room;
            }
        }
        return earliest;
    }

    /** The first room where any of some signals goes out. */
    private static int first(String names, int without, Map<String, Integer> earliest) {
        return SignalUser.names(names).stream().mapToInt(name -> earliest.getOrDefault(name, NEVER)).min().orElse(without);
    }

    /** Whether it can be won. Returns the signals already told, each one after the number of its entity. */
    private Set<String> ending(Map<String, Integer> earliest) {
        Set<String> told = new HashSet<>();
        List<Goal> goals = scene.all(Goal.class);
        if (goals.size() > 1) {
            Entity second = goals.get(1).entity();
            // The rules may have refused it already.
            if (problems.stream().noneMatch(problem -> problem.entity() == second)) add(true, second, GOALS);
        }
        if (goals.size() == 1) task(goals.getFirst(), earliest);
        for (Guarded guarded : scene.all(Guarded.class)) if (goals.stream().noneMatch(goal -> goal.is(Goal.DEFEND))) add(false, guarded.entity(), NOT_ATTACKED);
        teams(goals.isEmpty() ? null : goals.getFirst());
        for (WavePlace place : scene.all(WavePlace.class)) if (goals.stream().noneMatch(Goal::fights)) add(false, place.entity(), NO_WAVES);
        if (goals.stream().anyMatch(goal -> goal.special() || goal.sides() && goal.points() + goal.seconds() > 0 || first(goal.win, NEVER, earliest) != NEVER)) return told;
        List<Spawner> spawners = scene.all(Spawner.class);
        if (spawners.stream().noneMatch(spawner -> spawner.kind.equals("altar"))) {
            for (Goal goal : goals) {
                List<String> wins = SignalUser.names(goal.win);
                if (wins.isEmpty()) continue;
                add(true, goal.entity(), UNWINNABLE, String.join(", ", wins));
                for (String name : wins) told.add(goal.entity().id() + " " + name);
            }
            return told;
        }
        // The crystal does not come out while a golem waits, unless another one dies. A boss of the player holds it too, but its fall does not bring it out. No other enemy that waits holds anything, nor does its room.
        List<Spawner> golems = spawners.stream().filter(spawner -> spawner.kind.equals("golem")).toList();
        if (golems.stream().anyMatch(golem -> first(golem.on, 0, earliest) != NEVER)) return told;
        for (Spawner golem : golems) {
            add(true, golem.entity(), GOLEM, String.join(", ", golem.hears()));
            for (String name : golem.hears()) told.add(golem.entity().id() + " " + name);
        }
        for (Foe foe : scene.all(Foe.class)) {
            if (!foe.boss || first(foe.on, 0, earliest) != NEVER) continue;
            add(true, foe.entity(), BOSS, String.join(", ", foe.hears()));
            for (String name : foe.hears()) told.add(foe.entity().id() + " " + name);
        }
        return told;
    }

    /** What the teams of a level lack, and what is for one that there is not. */
    private void teams(Goal goal) {
        List<Sides.Side> sides = Sides.of(goal);
        for (Sides.Side side : sides) {
            if (scene.all(TeamPlace.class).stream().noneMatch(place -> place.team == side.number())) add(false, goal.entity(), NO_PLACE, side.letter());
        }
        if (sides.stream().map(Sides.Side::color).distinct().count() < sides.size()) add(false, goal.entity(), SAME_COLOUR);
        for (TeamPlace place : scene.all(TeamPlace.class)) if (place.team < 1 || place.team > sides.size()) add(false, place.entity(), NO_TEAM, place.team);
        for (TeamFlag flag : scene.all(TeamFlag.class)) {
            if (goal == null || !goal.is(Goal.FLAGS)) add(false, flag.entity(), NO_FLAGS);
            else if (flag.team < 1 || flag.team > sides.size()) add(false, flag.entity(), NO_TEAM, flag.team);
        }
        for (HoldPlace place : scene.all(HoldPlace.class)) if (goal == null || !goal.is(Goal.HOLD)) add(false, place.entity(), NO_HOLDING);
        for (Entity entity : scene.entities()) for (Component component : entity.components()) {
            if (component instanceof Zone zone && zone.forTeam() != 0 && (zone.forTeam() < 0 || zone.forTeam() > sides.size())) add(false, entity, NO_TEAM, zone.forTeam());
        }
    }

    /** Whether a goal that is neither the crystal nor a signal can be done. */
    private void task(Goal goal, Map<String, Integer> earliest) {
        for (Goal.Thing thing : goal.carries) if (thing != null && CrystalDepthsGame.item(Foe.text(thing.item).strip(), items) == null) add(false, goal.entity(), UNKNOWN, Foe.text(thing.item).strip());
        // What burns or falls may do it instead.
        if (goal.noFighting && (goal.is(Goal.WAVES) || goal.is(Goal.DEFEND) && goal.seconds() <= 0) && scene.all(Hazard.class).isEmpty()) add(true, goal.entity(), PEACE);
        if (!goal.special()) return;
        for (Spawner spawner : scene.all(Spawner.class)) if (spawner.kind.equals("altar")) add(false, spawner.entity(), NO_CRYSTAL);
        if (goal.fights()) for (WavePlace place : scene.all(WavePlace.class)) {
            if (place.wave > 0 && goal.waves.stream().noneMatch(wave -> wave != null && wave.many() > 0 && wave.number() == place.wave)) add(false, place.entity(), NO_WAVE, place.wave);
        }
        if (goal.is(Goal.COLLECT)) collected(goal, earliest);
        if (goal.is(Goal.RACE) && goal.seconds() > 0) raced(goal);
    }

    private void collected(Goal goal, Map<String, Integer> earliest) {
        long there = 0;
        boolean endless = false;
        for (Pickup pickup : scene.all(Pickup.class)) {
            int worth = Quest.worth(goal, pickup, items);
            if (worth == 0) continue;
            if (first(pickup.on, 0, earliest) != NEVER) {
                there += worth;
                endless |= pickup.again > 0;
            } else if (goal.count <= 0) add(true, pickup.entity(), NEVER_OUT);
        }
        // What others leave or give may be any of those, also by chance. Without a name only what the level has counts.
        boolean given = !Foe.text(goal.item).isBlank() && (goal.fights() || !scene.all(Foe.class).isEmpty() || !scene.all(Script.class).isEmpty() || !scene.all(Talker.class).isEmpty() || !tasks.tasks.isEmpty()
                || scene.all(Spawner.class).stream().anyMatch(spawner -> !Set.of("start", "door", "altar").contains(spawner.kind)));
        if (goal.count > there && there > 0 && !endless && !given) add(true, goal.entity(), TOO_FEW, goal.count, there);
    }

    /** Whether somebody who runs straight ahead has the time. Something that carries or throws the players may be faster, so then it says nothing. */
    private void raced(Goal goal) {
        if (!scene.all(Teleporter.class).isEmpty() || !scene.all(Push.class).isEmpty() || !scene.all(Mover.class).isEmpty() || !scene.all(Liquid.class).isEmpty()) return;
        Entity start = scene.all(Spawner.class).stream().filter(spawner -> spawner.kind.equals("start")).map(Component::entity).findFirst().orElse(null);
        if (start == null) return;
        TreeMap<Integer, List<Checkpoint>> stages = new TreeMap<>();
        for (Checkpoint point : scene.all(Checkpoint.class)) stages.computeIfAbsent(point.order, key -> new ArrayList<>()).add(point);
        Map<Box, Float> from = Map.of(Box.centered(start.worldMatrix().m30(), 0, start.worldMatrix().m32(), 0.8f, 1, 0.8f), 0f);
        float time = goal.seconds();
        for (List<Checkpoint> stage : stages.values()) {
            Map<Box, Float> to = new HashMap<>();
            float least = Float.POSITIVE_INFINITY;
            for (Checkpoint point : stage) {
                Box box = point.place();
                float way = Float.POSITIVE_INFINITY;
                for (Map.Entry<Box, Float> before : from.entrySet()) way = Math.min(way, before.getValue() + apart(before.getKey(), box));
                to.put(box, way);
                least = Math.min(least, way);
            }
            if (least / PlayerMotion.SPEED > time) {
                add(false, stage.getFirst().entity(), TOO_FAR, Math.round(least), Math.round(time));
                return;
            }
            time += stage.getFirst().gives();
            from = to;
        }
    }

    /** Never more than what there is between two boxes, turned or not. */
    private static float apart(Box a, Box b) {
        float halves = (float) (Math.hypot(a.maxX() - a.minX(), a.maxZ() - a.minZ()) + Math.hypot(b.maxX() - b.minX(), b.maxZ() - b.minZ())) / 2;
        return Math.max(0, (float) Math.hypot(a.centerX() - b.centerX(), a.centerZ() - b.centerZ()) - halves);
    }

    /** One line for each signal without a partner, at the first object that uses it. */
    private void signals(List<String> sent, Set<String> told) {
        Map<String, Entity> senders = new TreeMap<>(), listeners = new TreeMap<>();
        for (Entity entity : scene.entities()) {
            for (String name : SignalUser.sentBy(entity)) senders.putIfAbsent(name, entity);
            for (String name : SignalUser.heardBy(entity)) listeners.putIfAbsent(name, entity);
        }
        // Those of the tasks count for all the levels of the game.
        List<String> given = tasks.sends(), awaited = tasks.hears();
        boolean any = anySignal();
        listeners.forEach((name, entity) -> {
            if (!any && !senders.containsKey(name) && !sent.contains(name) && !given.contains(name) && !told.contains(entity.id() + " " + name)) lonely(entity, name, UNSENT, UNSENT_LIKE, senders, given);
        });
        senders.forEach((name, entity) -> {
            if (!listeners.containsKey(name) && !awaited.contains(name)) lonely(entity, name, UNHEARD, UNHEARD_LIKE, listeners, awaited);
        });
    }

    /** {@code others} and {@code more} are the names at the other end. One of them with a letter or two of difference is probably the one that was meant. */
    private void lonely(Entity entity, String name, String text, String like, Map<String, Entity> others, List<String> more) {
        List<String> all = new ArrayList<>(others.keySet());
        all.addAll(more);
        String meant = SignalUser.like(name, all);
        if (meant == null) add(false, entity, text, name);
        else add(false, entity, like, name, meant);
    }

    /**
     * Gates that cover a door and wait for something that only happens behind it. Only a warning: whoever falls after
     * the door opened comes back on its other side.
     */
    private void gates(Rooms rooms, Map<String, Integer> earliest) {
        // With a teleporter there may be another way.
        if (scene.all(Teleporter.class).stream().anyMatch(teleporter -> teleporter.target() != null)) return;
        for (Mover mover : scene.all(Mover.class)) {
            Entity gate = mover.entity();
            BoxCollider solid = gate.get(BoxCollider.class);
            int opens = first(mover.on, 0, earliest);
            if (solid == null || opens == NEVER || MovingPart.carrier(gate.parent()) != null) continue;
            for (Spawner spawner : scene.all(Spawner.class)) {
                BoxCollider door = spawner.entity().get(BoxCollider.class);
                if (!spawner.kind.equals("door") || door == null || rooms.of(spawner.entity()) >= opens || !covers(solid.box(), door.box())) continue;
                add(false, gate, GATE, rooms.of(spawner.entity()) + 1, String.join(", ", SignalUser.names(mover.on)));
                break;
            }
        }
    }

    private static boolean covers(Box gate, Box door) {
        return gate.yaw() == 0 && door.yaw() == 0 && gate.minX() < door.maxX() + GAP && gate.maxX() > door.minX() - GAP
                && gate.minZ() <= door.minZ() && gate.maxZ() >= door.maxZ() && gate.minY() <= door.minY() && gate.maxY() >= door.maxY();
    }
}
