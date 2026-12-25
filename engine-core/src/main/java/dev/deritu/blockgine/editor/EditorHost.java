package dev.deritu.blockgine.editor;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.minecraft.LiquidSheet;
import dev.deritu.blockgine.minecraft.ParticleSheet;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.scene.Blueprints;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import java.util.List;
import org.joml.Vector3f;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/** What a game tells the editor about itself. */
public interface EditorHost {
    /** Something that can be placed. {@code fill} prepares the new entity once it has a position. */
    record Item(String group, String name, Consumer<Entity> fill) {}

    /** Something wrong in a scene. {@code text} is a key for {@link Language#tr} with its {@code values}, {@code error} says that the level cannot start or be finished, and {@code entity} is null when it is about no object. */
    record Problem(String text, List<Object> values, boolean error, Entity entity) {}

    /** A part of a level, such as a room, that is seen as the edges of a box with its name. */
    record Outline(Entity entity, Box box, String name, int color) {}

    /** A signal that something outside of the level uses. {@code who} is a key for {@link Language#tr}: one of {@link #commons}, {@link #TASKS} or {@link #GAME}. Those of the last one keep their name. */
    record Outside(String signal, boolean sends, String who) {}

    String GAME = "The game", TASKS = "Tasks of the game", RULES = "Rules of the game";

    /** A file of the game that may have signals. */
    record Document(Kind kind, String name, String text) {
        public enum Kind { LEVEL, BLUEPRINT, OTHER }
    }

    /** A picture for a button, with its size in pixels of Minecraft. Those of an item have 16 on each side. */
    record Sign(String picture, int width, int height) {
        public Sign(String picture) {
            this(picture, 16, 16);
        }
    }

    AssetDatabase assets();

    SceneSerializer serializer();

    /** Read again from time to time, so new files show up by themselves. It is asked in {@link #worker()}, as well as {@link #levels()}. */
    List<Item> palette();

    /** How the palette calls a piece in the language of who plays. */
    default String label(Item item) {
        return language().tr(item.name());
    }

    /** What the palette shows next to a piece, for {@link dev.deritu.blockgine.ui.UiPainter#image}, or null. It is asked while drawing. */
    default String picture(Item item) {
        return null;
    }

    /** The model that stands for an entity without one, such as an enemy, or null. */
    String preview(Entity entity);

    /** The same when it does not come from a file. Null when there is none, or when it is not made yet: then {@link #preview} takes its place. */
    default BakedMesh shape(Entity entity) {
        return null;
    }

    /** Whether some {@link #shape} that was asked for is still being made. */
    default boolean making() {
        return false;
    }

    /** Where models are read, so that the editor does not stop. */
    default Executor worker() {
        return Runnable::run;
    }

    /** Changes when the player chooses other resource packs: then all the models are read again. */
    default int version() {
        return 0;
    }

    /** The pictures of the particles of Minecraft, or null when there are none or they are not made yet. */
    default ParticleSheet particles() {
        return null;
    }

    /** The water and the lava of Minecraft, or null as with {@link #particles}. */
    default LiquidSheet liquids() {
        return null;
    }

    /** The sun, the clouds and the rain of Minecraft, or null as with {@link #particles}. */
    default ModelData.Texture sky() {
        return null;
    }

    /** Whether plants stay as they are in the wind, for whoever feels sick when they move. */
    default boolean still() {
        return false;
    }

    /** Changes when a {@link #shape} is there at last, or is another one. */
    default int shapes() {
        return 0;
    }

    /** Somebody has just put a component on an entity by hand. The game fills it from what is already there, such as the size of the model. */
    default void added(Entity entity, Component component) {}

    /** What a text field of a component may say, to choose it without writing, or none when it can be anything. It is asked while drawing. */
    default List<String> choices(Entity entity, Component component, String field) {
        return List.of();
    }

    /** What one of the {@link #choices} is called on screen. The search looks in both. */
    default String name(String choice) {
        return choice;
    }

    /** What the players read of a text that somebody wrote in a scene. */
    default String said(String text) {
        return language().tr(text);
    }

    /** The picture of one of the {@link #choices} for {@link dev.deritu.blockgine.ui.UiPainter#image}, or null. */
    default String picture(String choice) {
        return null;
    }

    /** The names of the blocks to build with, in the order of the inventory. {@link #name} and {@link #picture} are asked for each one. */
    default List<String> blocks() {
        return List.of();
    }

    /** The room that the entity takes in the game when no {@link dev.deritu.blockgine.scene.BoxCollider} says it, or null. */
    default Box size(Entity entity) {
        return null;
    }

    /** The parts of the level to show, for {@link EditorView}. It is asked while drawing. */
    default List<Outline> outlines(Scene scene) {
        return List.of();
    }

    /** The signals that the game sends by itself. */
    default List<String> signals(Scene scene) {
        return List.of();
    }

    /** Who sends signals to the level, or waits for the ones of it, and is not in it. {@link #GAME} sends all the {@link #signals}. */
    default List<Outside> outside(Scene scene) {
        return signals(scene).stream().map(name -> new Outside(name, true, GAME)).toList();
    }

    /** Every file of the game that may have a signal, as it is on the disk. Throws {@link IllegalArgumentException} with the name of one that cannot be read, because a change of the whole game would forget it. It is asked in {@link #worker()}. */
    default List<Document> documents() {
        return List.of();
    }

    /** Writes again those of the {@link #documents} for which {@code change} gives another text, all of them or none, in order with the other things that are saved. */
    default void rewrite(java.util.function.Function<Document, String> change) {}

    /** A button or a line of the editor was pressed. */
    default void clicked() {}

    /** What is wrong in the scene, a copy of the one of the editor. It is asked after a change, in {@link #worker()}. */
    default List<Problem> problems(Scene scene) {
        return List.of();
    }

    /** The words of the panels. */
    default Language language() {
        return new Language();
    }

    /** The scene the game ships with. */
    String original();

    void save(String scene);

    /**
     * When the last {@link #save}, {@link #add}, {@link #keep} or {@link #saveBlueprint} is on the disk, or why it is not. They may be written on another thread
     * in their order, and then the editor says so and goes to another level or plays only once they are there.
     */
    default CompletableFuture<?> written() {
        return CompletableFuture.completedFuture(null);
    }

    /** The names of the levels of the project, or none when the game has a single one. */
    default List<String> levels() {
        return List.of();
    }

    /** The level that is saved and played. */
    default String level() {
        return "";
    }

    /** The saved scene of a level. */
    default String read(String level) {
        throw new UnsupportedOperationException();
    }

    /** From now on this one is saved and played. */
    default void choose(String level) {
        throw new UnsupportedOperationException();
    }

    /** Saves a scene as another level and returns the name it got. */
    default String add(String scene) {
        throw new UnsupportedOperationException();
    }

    /** Changes the name of the chosen level. Throws {@link IllegalArgumentException} with the reason when it cannot. */
    default void rename(String name) {
        throw new UnsupportedOperationException();
    }

    /** What a new level starts with. */
    default String blank(int rooms) {
        return original();
    }

    /** How many rooms a new level may have. With 0 there is nothing to choose. */
    default int maxRooms() {
        return 0;
    }

    /** What kinds of level the game can make by itself. */
    default List<String> kinds() {
        return List.of();
    }

    /** One of a kind, always the same for the same seed. */
    default String generate(String kind, String seed) {
        return original();
    }

    /** What a new level of any shape starts with, or null when the game has only the ones of {@link #blank}. */
    default String free() {
        return null;
    }

    /** Where the players begin in a level, to look at it when it opens, or null. */
    default Vector3f start(Scene scene) {
        return null;
    }

    /** The names of the finished levels that a new one may start from. */
    default List<String> samples() {
        return List.of();
    }

    default String sample(int which) {
        return original();
    }

    /** Keeps what {@link SceneEditor#pack} made for any level, in the palette, and returns the name it got. */
    default String keep(String name, String piece) {
        throw new UnsupportedOperationException();
    }

    /** The blueprints as their files are now, or null when the game has none. */
    default Blueprints blueprints() {
        return null;
    }

    /** The names of the blueprints of the project. It is asked in {@link #worker()}. */
    default List<String> blueprintNames() {
        return List.of();
    }

    /** The file of a blueprint, to change it. */
    default String readBlueprint(String name) {
        throw new UnsupportedOperationException();
    }

    /** A name like that one which no blueprint has. */
    default String freeBlueprint(String wanted) {
        throw new UnsupportedOperationException();
    }

    default void saveBlueprint(String name, String text) {
        throw new UnsupportedOperationException();
    }

    /** Whether the game has a place for its tasks. It is asked while drawing. */
    default boolean hasTasks() {
        return false;
    }

    /** The scene with the tasks of the game, which has one object. */
    default String readTasks() {
        throw new UnsupportedOperationException();
    }

    default void saveTasks(String scene) {
        throw new UnsupportedOperationException();
    }

    /** One of the parts in which the rules of a game are read. {@code title} and {@code text} are keys for {@link Language#tr}, and {@code fields} are those of the component. */
    record RulePart(String title, String picture, List<String> fields, String text) {}

    /** Whether the game has rules for all of it. The other methods for them are only asked then. */
    default boolean hasRules() {
        return false;
    }

    /** The scene with the rules of the game, which has one object with one component. */
    default String readRules() {
        throw new UnsupportedOperationException();
    }

    default void saveRules(String scene) {
        throw new UnsupportedOperationException();
    }

    /** The component as it is in a game that says nothing. */
    default Component usualRules() {
        throw new UnsupportedOperationException();
    }

    default List<RulePart> ruleParts() {
        return List.of();
    }

    /** Kinds of game to start from. They are keys for {@link Language#tr}. */
    default List<String> ruleStarts() {
        return List.of();
    }

    /** Changes all of the component to one of those. */
    default void startRules(Component rules, int which) {}

    /** A value of the rules as it is read, for whoever only looks at it: {@code said} is how the editor says it. */
    default String ruleSays(String field, String said) {
        return said;
    }

    /** What is odd in one part, as it is read. */
    default List<String> ruleProblems(Component rules, RulePart part) {
        return List.of();
    }

    /** The rules that one of the {@link #samples} needs, or null when it is played with any. */
    default String sampleRules(int which) {
        return null;
    }

    /** The screens that the author of the game may design, or null when there are none. */
    default ScreenHost screens() {
        return null;
    }

    /**
     * What the game has once for all its levels, such as "Items of the game". Each one is a scene where each object is one of them, and it is changed as a
     * blueprint is: it takes the place of the level, which waits. The names are keys for {@link Language#tr}, and the other methods get one of them.
     */
    default List<String> commons() {
        return List.of();
    }

    default String readCommon(String which) {
        throw new UnsupportedOperationException();
    }

    default void saveCommon(String which, String text) {
        throw new UnsupportedOperationException();
    }

    /**
     * Whether another program wrote the file of {@link #TASKS}, of {@link #RULES} or of one of the {@link #commons} since it was read here to be changed. It is
     * asked before each time that it is saved, and says it once for each change: after that whoever saves wants theirs, and the other one stays as a copy.
     */
    default boolean changedOutside(String document) {
        return false;
    }

    /** The {@link #palette} while they are changed. */
    default List<Item> commonPalette(String which) {
        return List.of();
    }

    /** What is seen while one of them is open, or null when it is their objects. */
    default Stage stage(String which) {
        return null;
    }

    /** Whether one of them can be tried by itself, in a place made for it. */
    default boolean triesCommon(String which) {
        return false;
    }

    /** Starts that place with {@code tried}, one of the objects of the saved scene. */
    default void tryCommon(String which, Entity tried) {
        throw new UnsupportedOperationException();
    }

    /** The same as {@link #problems} for them. */
    default List<Problem> commonProblems(String which, Scene scene) {
        return List.of();
    }

    /** As {@link #shows(Component, String)}, for one of the {@link dev.deritu.blockgine.scene.Parts} of a component. */
    default boolean shows(Component component, Object part, String field) {
        return true;
    }

    /** As {@link #choices(Entity, Component, String)}, for one of the parts of a component. */
    default List<String> choices(Entity entity, Component component, Object part, String field) {
        return List.of();
    }

    /** What the panels say of a part next to its number, or an empty text. */
    default String title(Component component, Object part) {
        return "";
    }

    /** Whether a type of component can be put on an object of a level by hand. */
    default boolean offers(String type) {
        return true;
    }

    /** Whether a field of a component means something with what its others say. The ones that do not are not shown. */
    default boolean shows(Component component, String field) {
        return true;
    }

    /** What the panels call an object. */
    default String title(Entity entity) {
        return entity.name;
    }

    /** What the lists call an object, in the language of who plays. Its {@link Entity#name} stays as it is, for scripts and teleporters. It is asked while drawing. */
    default String called(Entity entity) {
        return title(entity);
    }

    /** The picture of a button of the editor by its English name, or null to write it. */
    default Sign sign(String button) {
        return null;
    }

    /** What was copied in any program, or null without a clipboard. */
    default String clipboard() {
        return null;
    }

    /** False without a clipboard. */
    default boolean clipboard(String text) {
        return false;
    }

    /** What {@link Help} calls a component, a value or a button, in English, or null when there is nothing to say. It is asked while drawing. */
    default String help(String key) {
        return Help.of(key);
    }

    /** The same for a piece of the palette. */
    default String help(Item item) {
        return null;
    }

    /** What the game keeps of the first steps of somebody new, or null when it has none. */
    default Guide.Keeper steps() {
        return null;
    }

    /** Whether the game can become a file for others. */
    default boolean shares() {
        return false;
    }

    /** Makes that file of what is saved. */
    default void share() {
        throw new UnsupportedOperationException();
    }

    /** Starts the saved scene. {@code open} lets others join. */
    void play(boolean open);

    void exit();
}
