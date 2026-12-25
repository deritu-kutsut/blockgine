package dev.deritu.crystaldepths;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.minecraft.MinecraftModels;
import dev.deritu.blockgine.plugin.Extensions;
import dev.deritu.blockgine.logic.LevelLogic;
import dev.deritu.blockgine.logic.Tasks;
import dev.deritu.blockgine.project.Projects;
import dev.deritu.blockgine.scene.Blueprints;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** The resources that ship with the demo. */
public final class DepthsAssets {
    public static final String NAMESPACE = "crystal-depths", PROJECT = "project";
    /** The level of a project that takes the place of the dungeon of the game. The others are {@code scenes/<name>.scene.json}. */
    static final String MAIN = "dungeon";

    /** Not a file: what the level that is played is called, for whoever joins. */
    static final String LEVEL_NAME = "level.txt";

    private DepthsAssets() {}

    public static AssetDatabase open() {
        return open(new Extensions());
    }

    /** With the blocks and the mobs of the Minecraft that is running. */
    public static AssetDatabase open(MinecraftModels minecraft) {
        Extensions extensions = new Extensions();
        extensions.minecraft = minecraft;
        return open(extensions);
    }

    /** What is inside of the program. The files of the included game are not offered as models of the engine. */
    private static AssetDatabase.Source shipped() {
        AssetDatabase.Source all = AssetDatabase.classpath(DepthsAssets.class, "/crystal-depths");
        return new AssetDatabase.Source() {
            @Override
            public byte[] read(String path) throws IOException {
                return all.read(path);
            }

            @Override
            public List<String> list() throws IOException {
                return all.list().stream().filter(path -> !path.startsWith("story/")).toList();
            }
        };
    }

    /** The same, with what the plugins add. */
    private static AssetDatabase open(Extensions extensions) {
        AssetDatabase assets = new AssetDatabase(extensions);
        assets.mount(NAMESPACE, shipped());
        return assets;
    }

    /** The game with the scene and the models that someone made with the editor. */
    public static AssetDatabase open(Path project) {
        return open(project, () -> MAIN, new Extensions());
    }

    static Path scene(Path project, String level) {
        return project.resolve("scenes").resolve(level + ".scene.json");
    }

    /** The same with another level of the project, which may change at any time. */
    static AssetDatabase open(Path project, Supplier<String> level, Extensions extensions) {
        return open(project, level, () -> null, extensions);
    }

    /** {@code instead} is the text of a level that is in no file, or null for the one of the project. */
    static AssetDatabase open(Path project, Supplier<String> level, Supplier<String> instead, Extensions extensions) {
        AssetDatabase assets = open(extensions);
        AssetDatabase.Source original = shipped();
        Expanded expanded = new Expanded(project, extensions, name -> assets.model(ResourceId.parse(name)));
        assets.mount(NAMESPACE, new AssetDatabase.Source() {
            @Override
            public byte[] read(String path) throws IOException {
                if (!id(path).toString().equals(Level.SCENE)) return original.read(path);
                Path scene = scene(project, level.get());
                String other = instead.get();
                return expanded.of(other != null ? other.getBytes(StandardCharsets.UTF_8) : Files.isRegularFile(scene) ? Files.readAllBytes(scene) : original.read(path), other != null);
            }

            @Override
            public List<String> list() throws IOException {
                return original.list();
            }
        });
        AssetDatabase.Source files = AssetDatabase.folder(project);
        assets.mount(PROJECT, new AssetDatabase.Source() {
            @Override
            public byte[] read(String path) throws IOException {
                return path.equals(LEVEL_NAME) ? level.get().getBytes(StandardCharsets.UTF_8) : files.read(path);
            }

            @Override
            public List<String> list() throws IOException {
                return files.list();
            }
        });
        return assets;
    }

    /** The file with the tasks of a game: a scene with one object that has them, so that the editor treats it as any other. */
    static final String TASKS = Projects.TASKS;
    static final int MAX_TASKS = 1_000_000;

    /** The text of the file with the tasks, or null when the game has none. */
    static String tasksText(Path project) {
        Path file = project.resolve(TASKS);
        try {
            if (!Files.isRegularFile(file)) return null;
            if (Files.size(file) > MAX_TASKS) throw new IllegalArgumentException("The tasks of the game are damaged");
            return Files.readString(file);
        } catch (IOException e) {
            throw new IllegalArgumentException("The tasks of the game are damaged", e);
        }
    }

    /** The tasks of such a text. Throws IllegalArgumentException when it is something else. */
    static Tasks tasks(String text) {
        try {
            List<Tasks> found = text.length() > MAX_TASKS ? List.of() : Level.serializer().read(text).all(Tasks.class);
            if (!found.isEmpty()) return found.getFirst();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("The tasks of the game are damaged", e);
        }
        throw new IllegalArgumentException("The tasks of the game are damaged");
    }

    /** What the file of a game without tasks would say. */
    static String noTasks() {
        Scene scene = new Scene();
        scene.create("Tasks").add(new Tasks());
        return Level.serializer().write(scene);
    }

    /** The level with the tasks of its game in one more object, so that they get to everybody with it. */
    private static byte[] with(byte[] level, String tasks) {
        if (tasks == null || tasks(tasks).tasks.isEmpty()) return level;
        Scene one = new Scene();
        one.create("Tasks").add(Level.serializer().copy(tasks(tasks)));
        JsonObject object = JsonParser.parseString(Level.serializer().write(one)).getAsJsonObject().getAsJsonArray("entities").get(0).getAsJsonObject(), root;
        try {
            root = JsonParser.parseString(new String(level, StandardCharsets.UTF_8)).getAsJsonObject();
            int most = 0;
            for (JsonElement each : root.getAsJsonArray("entities")) most = Math.max(most, each.getAsJsonObject().get("id").getAsInt());
            object.addProperty("id", most + 1);
            root.getAsJsonArray("entities").add(object);
        } catch (RuntimeException e) {
            // Whoever reads the level says what is wrong with it.
            return level;
        }
        return root.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** The file with the rules of a game: a scene with one object that has them. */
    static final String RULES = Projects.RULES;
    static final int MAX_RULES = 100_000;

    /** The text of that file, or null when the game is as always. */
    static String rulesText(Path project) {
        Path file = project.resolve(RULES);
        try {
            if (!Files.isRegularFile(file)) return null;
            if (Files.size(file) > MAX_RULES) throw new IllegalArgumentException("The rules of the game are damaged");
            return Files.readString(file);
        } catch (IOException e) {
            throw new IllegalArgumentException("The rules of the game are damaged", e);
        }
    }

    /** What such a text says, as it was written. Null is a game as always. Throws IllegalArgumentException when it is something else. */
    static GameRules rules(String text) {
        if (text == null) return new GameRules();
        try {
            List<GameRules> found = text.length() > MAX_RULES ? List.of() : Level.serializer().read(text).all(GameRules.class);
            if (!found.isEmpty()) return found.getFirst();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("The rules of the game are damaged", e);
        }
        throw new IllegalArgumentException("The rules of the game are damaged");
    }

    /** What the file of these rules says. */
    static String write(GameRules rules) {
        Scene scene = new Scene();
        scene.create("Rules").add(Level.serializer().copy(rules));
        return Level.serializer().write(scene);
    }

    static final String BLUEPRINT = ".blueprint.json";
    static final int MAX_BLUEPRINT = 4_000_000;

    static Path blueprint(Path project, String name) {
        return project.resolve("blueprints").resolve(name + BLUEPRINT);
    }

    /** All the items that somebody made for the game: a scene with a {@link GameItem} on each object. The levels get them when they are played. */
    static Path items(Path project) {
        return project.resolve("items").resolve("items.json");
    }

    static final int MAX_ITEMS = 1_000_000;

    /** What that file says, or null when the game has none of its own. */
    static String itemsText(Path project) {
        Path file = items(project);
        try {
            if (!Files.isRegularFile(file)) return null;
            if (Files.size(file) > MAX_ITEMS) throw new IllegalArgumentException("The items of the game are too many");
            return Files.readString(file);
        } catch (IOException e) {
            throw new IllegalArgumentException("The items of the game cannot be read", e);
        }
    }

    /** The items of such a file, in their order. */
    static List<GameItem> readItems(SceneSerializer serializer, String text) {
        if (text == null) return List.of();
        List<GameItem> all = serializer.read(text).all(GameItem.class);
        if (all.size() > Items.MOST) throw new IllegalArgumentException("The items of the game are too many");
        return all;
    }

    /** The same level with those items in it, which is how they reach the match, whoever joins it and its saves. */
    static String withItems(SceneSerializer serializer, String level, String items) {
        List<GameItem> all = readItems(serializer, items);
        if (all.isEmpty()) return level;
        Scene scene = serializer.read(level);
        for (GameItem item : all) scene.create("game item " + Items.key(item.name)).add(serializer.copy(item));
        return serializer.write(scene);
    }

    /** The same as {@link #items} for the enemies: a scene with a {@link GameFoe} on each object. */
    static Path foes(Path project) {
        return project.resolve(Projects.FOES);
    }

    static String foesText(Path project) {
        Path file = foes(project);
        try {
            if (!Files.isRegularFile(file)) return null;
            if (Files.size(file) > MAX_ITEMS) throw new IllegalArgumentException("The enemies of the game are too many");
            return Files.readString(file);
        } catch (IOException e) {
            throw new IllegalArgumentException("The enemies of the game cannot be read", e);
        }
    }

    static List<GameFoe> readFoes(SceneSerializer serializer, String text) {
        if (text == null) return List.of();
        List<GameFoe> all = serializer.read(text).all(GameFoe.class);
        if (all.size() > OwnFoes.MOST) throw new IllegalArgumentException("The enemies of the game are too many");
        return all;
    }

    /** The same as {@link #items} for the abilities: a scene with a {@link GameAbility} on each object. */
    static Path abilities(Path project) {
        return project.resolve(Projects.ABILITIES);
    }

    static String abilitiesText(Path project) {
        Path file = abilities(project);
        try {
            if (!Files.isRegularFile(file)) return null;
            if (Files.size(file) > MAX_ITEMS) throw new IllegalArgumentException("The abilities of the game are too many");
            return Files.readString(file);
        } catch (IOException e) {
            throw new IllegalArgumentException("The abilities of the game cannot be read", e);
        }
    }

    static List<GameAbility> readAbilities(SceneSerializer serializer, String text) {
        if (text == null) return List.of();
        List<GameAbility> all = serializer.read(text).all(GameAbility.class);
        if (all.size() > OwnAbilities.MOST) throw new IllegalArgumentException("The abilities of the game are too many");
        return all;
    }

    /** The text of a blueprint of the project, or null. A level may ask for any name, and not every one is a file. */
    static String blueprintText(Path project, String name) {
        if (name == null || !Projects.validName(name)) return null;
        Path file = blueprint(project, name);
        try {
            return Files.isRegularFile(file) && Files.size(file) <= MAX_BLUEPRINT ? Files.readString(file) : null;
        } catch (IOException e) {
            return null;
        }
    }

    /** {@code source} gives the text of a blueprint, or null. */
    static Blueprints blueprints(SceneSerializer serializer, Function<String, String> source) {
        return new Blueprints(serializer, source, name -> name.equals(LevelLogic.START) || name.matches("room \\d+ cleared"));
    }

    /** The level with what its blueprints, the items, the enemies and the abilities of the game have, which is the only one that a match sees. It is read several times for each match. */
    private static final class Expanded {
        private final Path project;
        private final Extensions extensions;
        /** What the last one was made of. */
        private byte[] level, made;
        private String tasks;
        private Map<String, String> used = Map.of();
        private String items, foes, abilities, rules;
        private final Function<String, ModelData> models;

        Expanded(Path project, Extensions extensions, Function<String, ModelData> models) {
            this.models = models;
            this.project = project;
            this.extensions = extensions;
        }

        /** {@code trial}: it is no level of the game, but a place to try an ability. */
        synchronized byte[] of(byte[] read, boolean trial) {
            String text = new String(read, StandardCharsets.UTF_8);
            String own = itemsText(project), wanted = tasksText(project), enemies = foesText(project), skills = abilitiesText(project), said = rulesText(project);
            if (!Blueprints.in(text) && own == null && wanted == null && enemies == null && skills == null && said == null) return read;
            if (Objects.equals(own, items) && Objects.equals(enemies, foes) && Objects.equals(skills, abilities) && Objects.equals(tasks, wanted) && Objects.equals(rules, said) && Arrays.equals(read, level) && used.entrySet().stream().allMatch(each -> Objects.equals(each.getValue(), blueprintText(project, each.getKey())))) return made;
            Map<String, String> asked = new HashMap<>();
            SceneSerializer serializer = Level.serializer(extensions);
            String whole = blueprints(serializer, name -> {
                String found = blueprintText(project, name);
                asked.put(name, found);
                return found;
            }).play(text);
            String with = OwnAbilities.play(serializer, OwnFoes.play(serializer, withItems(serializer, whole, own), readFoes(serializer, enemies), models), readAbilities(serializer, skills));
            made = with(with.equals(text) ? read : with.getBytes(StandardCharsets.UTF_8), wanted);
            GameRules all = rules(said);
            if (trial) {
                // Without these nothing could be tried.
                all.abilities = all.fighting = true;
                all.lives = 0;
            }
            // Last, because they also change what the rest brought.
            if (!all.usual()) {
                Scene level = serializer.read(new String(made, StandardCharsets.UTF_8));
                all.play(level);
                made = serializer.write(level).getBytes(StandardCharsets.UTF_8);
            }
            items = own;
            foes = enemies;
            abilities = skills;
            level = read;
            tasks = wanted;
            rules = said;
            used = asked;
            return made;
        }
    }

    public static ResourceId id(String path) {
        return new ResourceId(NAMESPACE, path);
    }

    public static String text(AssetDatabase assets, String path) {
        return new String(assets.read(id(path)), StandardCharsets.UTF_8);
    }

    public static Scene level(AssetDatabase assets) {
        return Level.serializer(assets.extensions()).read(new String(assets.read(ResourceId.parse(Level.SCENE)), StandardCharsets.UTF_8));
    }
}
