package dev.deritu.crystaldepths;

import dev.deritu.blockgine.animation.AnimationClip;
import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.editor.EditorHost;
import dev.deritu.blockgine.editor.Stage;
import dev.deritu.blockgine.editor.Guide;
import dev.deritu.blockgine.editor.SceneEditor;
import dev.deritu.blockgine.editor.ScreenHost;
import dev.deritu.blockgine.logic.Counter;
import dev.deritu.blockgine.logic.Cutscene;
import dev.deritu.blockgine.logic.Hazard;
import dev.deritu.blockgine.logic.LevelLogic;
import dev.deritu.blockgine.logic.Liquid;
import dev.deritu.blockgine.logic.Message;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.minecraft.MobFiles;
import dev.deritu.blockgine.minecraft.LiquidSheet;
import dev.deritu.blockgine.minecraft.ParticleSheet;
import dev.deritu.blockgine.logic.ParticleEmitter;
import dev.deritu.blockgine.logic.Push;
import dev.deritu.blockgine.logic.Pushable;
import dev.deritu.blockgine.logic.SoundEmitter;
import dev.deritu.blockgine.logic.Relay;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.Tasks;
import dev.deritu.blockgine.logic.Teleporter;
import dev.deritu.blockgine.logic.Sky;
import dev.deritu.blockgine.logic.SkyChange;
import dev.deritu.blockgine.logic.Timer;
import dev.deritu.blockgine.logic.Weather;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.minecraft.BlocksImporter;
import dev.deritu.blockgine.minecraft.Mobs;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.plugin.Extensions;
import dev.deritu.blockgine.project.Projects;
import dev.deritu.blockgine.scene.Blueprints;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.PointLight;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import dev.deritu.blockgine.ui.GuiColors;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Crystal Depths inside the scene editor. The project is a folder with the scene and the models of whoever edits it. */
final class DepthsEditor implements EditorHost {
    /** Items that place something with another name, such as the seeds. */
    private static final Set<String> NOT_BUILT = Set.of("air", "barrier", "light", "structure_void", "redstone", "string", "powder_snow_bucket", "cocoa_beans", "wheat_seeds", "pumpkin_seeds",
            "melon_seeds", "torchflower_seeds", "beetroot_seeds", "pitcher_pod", "carrot", "potato", "sweet_berries", "glow_berries");

    private final Language language;
    private final Path folder;
    private final AssetDatabase assets;
    private final SceneSerializer serializer;
    private final Consumer<Boolean> play;
    private final Runnable exit;
    private final Consumer<String> chosen;
    private volatile String level;
    /** The names of the items of Minecraft. */
    private final ItemTexts texts;
    private final Things things;
    private final SaveStore files;
    private CompletableFuture<?> written = CompletableFuture.completedFuture(null);
    /** The pieces already given a name, whose files may still be on their way. */
    private final Set<Path> named = new HashSet<>();
    /** The items of Minecraft of the level by {@link Goods#number}, and those that are still being made. */
    private final Map<Integer, BakedMesh> lying = new HashMap<>();
    private final Set<Integer> waiting = new HashSet<>();
    private int shapes, version;
    /** What a press of a button does besides its work, and the names of the sounds of Minecraft, or none without it. */
    Runnable clicked = () -> {};
    List<String> sounds = List.of();
    /** The clipboard of the computer, to read and to write. */
    Supplier<String> pasted = () -> null;
    Consumer<String> copied;
    /** The first steps of somebody new, and what makes a file of the game, or null without them. */
    Guide.Keeper steps;
    Runnable share;
    /** The HUD and the title of the game, or null without them. */
    DepthsScreens screens;

    /** One without plugins. */
    DepthsEditor(Path folder, String level, Language language, Consumer<Boolean> play, Consumer<String> chosen, Runnable exit) {
        this(new Extensions(), folder, level, language, new ItemTexts(language), new Things(), new SaveStore(folder, Runnable::run), play, chosen, exit);
    }

    /** {@code level} is the one to open and may be gone. {@code files} writes in its order, on its thread. {@code chosen} hears each time that it changes. */
    DepthsEditor(Extensions extensions, Path folder, String level, Language language, ItemTexts texts, Things things, SaveStore files, Consumer<Boolean> play, Consumer<String> chosen, Runnable exit) {
        this.level = level != null && Projects.validName(level) && Files.isRegularFile(DepthsAssets.scene(folder, level)) ? level : DepthsAssets.MAIN;
        this.chosen = chosen;
        this.language = language;
        this.texts = texts;
        this.things = things;
        this.files = files;
        this.folder = folder;
        this.extensions = extensions;
        this.play = play;
        this.exit = exit;
        assets = DepthsAssets.open(folder, this::level, extensions);
        serializer = Level.serializer(extensions);
        try {
            Files.createDirectories(folder.resolve("models"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The scene saved before, or the one of the game. */
    String scene() {
        // Not the one of a match, which has everything of the blueprints in it.
        return read(level);
    }

    @Override
    public AssetDatabase assets() {
        return assets;
    }

    @Override
    public SceneSerializer serializer() {
        return serializer;
    }

    private final Extensions extensions;

    // ---- The items of the game ----

    private static final String MINE = "My items";
    /** What {@link #palette} read last: the text of the items, and how they look. */
    private volatile OwnLooks looks;
    private String looksOf;
    /** The names for the fields that say an item, with those of the game first, and the models of the project and of the game. */
    private volatile List<String> itemNames = ITEMS, modelNames = List.of(), flying = ITEMS;

    /** On the thread that reads. */
    private void items(List<Item> palette) {
        List<String> models = assets.models(DepthsAssets.PROJECT).stream().map(ResourceId::toString).toList();
        try {
            String text = DepthsAssets.itemsText(folder), asked = text + models;
            if (!asked.equals(looksOf)) {
                List<GameItem> all = DepthsAssets.readItems(serializer, text);
                looks = new OwnLooks(Items.of(all), assets, things);
                looksOf = asked;
            }
        } catch (RuntimeException e) {
            // The check and the window of the items say what is wrong with them.
            looks = new OwnLooks(things);
            looksOf = null;
        }
        List<Goods> own = looks.items.own();
        itemNames = own.isEmpty() ? ITEMS : Stream.concat(own.stream().map(goods -> goods.own.name), ITEMS.stream()).toList();
        modelNames = Stream.concat(models.stream(), assets.models(DepthsAssets.NAMESPACE).stream().map(ResourceId::toString)).toList();
        flying = Stream.concat(ITEMS.stream(), modelNames.stream()).toList();
        for (Goods goods : own) palette.add(new Item(MINE, goods.own.name, e -> {
            e.add(new Pickup()).item = goods.own.name;
            e.transform.position.y += 0.6f;
        }));
    }

    static final String GAME_ITEMS = "Items of the game", GAME_FOES = "Enemies of the game", GAME_ABILITIES = "Abilities of the game";

    @Override
    public List<String> commons() {
        return List.of(GAME_ITEMS, GAME_FOES, GAME_ABILITIES);
    }

    /** What is known of the file of a document since it was opened: what it had then or got here, what somebody else wrote and was told, and whether that one has to be kept. Whoever writes the file holds it, so that nobody sees half of it. */
    private static final class Known {
        String text, told;
        boolean keep;
    }

    private final Map<Path, Known> opened = new ConcurrentHashMap<>();

    private Path file(String document) {
        return folder.resolve(switch (document) {
            case GAME_ITEMS -> Projects.ITEMS;
            case GAME_FOES -> Projects.FOES;
            case GAME_ABILITIES -> Projects.ABILITIES;
            case RULES -> DepthsAssets.RULES;
            default -> DepthsAssets.TASKS;
        });
    }

    /** All that a file has, also when it is damaged, and an empty text when there is none. */
    private static String disk(Path file) {
        try {
            if (!Files.isRegularFile(file)) return "";
            long size = Files.size(file);
            // Nothing of the engine is so large, and only whether it is another one is asked.
            return size > DepthsAssets.MAX_ITEMS ? size + " bytes of " + Files.getLastModifiedTime(file) : new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String bytes(String text) {
        return new String(text.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1);
    }

    private void open(String document) {
        Known known = new Known();
        known.text = disk(file(document));
        opened.put(file(document), known);
    }

    @Override
    public boolean changedOutside(String document) {
        Path file = file(document);
        Known known = opened.get(file);
        if (known == null) return false;
        synchronized (known) {
            String now = disk(file);
            if (known.text.equals(now)) return false;
            // It was told, and they want theirs.
            known.keep = now.equals(known.told);
            known.told = now;
            return !known.keep;
        }
    }

    /** Writes one of the documents, or takes its file away when it is {@code gone}, after all that was asked before. */
    private void write(Path file, String text, boolean gone) {
        Known known = opened.getOrDefault(file, new Known());
        written = files.later(() -> {
            synchronized (known) {
                put(file, text, gone, known);
            }
            return null;
        });
    }

    private static void put(Path file, String text, boolean gone, Known known) {
        try {
            if (known.keep && Files.isRegularFile(file)) Files.copy(file, DepthsScreens.copy(file), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            known.keep = false;
            if (gone) Files.deleteIfExists(file);
            else SaveStore.write(file, text);
            known.text = gone ? "" : bytes(text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public String readCommon(String which) {
        open(which);
        String text = which.equals(GAME_FOES) ? DepthsAssets.foesText(folder) : which.equals(GAME_ABILITIES) ? DepthsAssets.abilitiesText(folder) : DepthsAssets.itemsText(folder);
        return text == null ? serializer.write(new Scene()) : text;
    }

    @Override
    public void saveCommon(String which, String text) {
        boolean enemies = which.equals(GAME_FOES), skills = which.equals(GAME_ABILITIES);
        if (text.length() > DepthsAssets.MAX_ITEMS / 3 && text.getBytes(StandardCharsets.UTF_8).length > DepthsAssets.MAX_ITEMS) throw new IllegalArgumentException(enemies ? "The enemies of the game are too many" : skills ? "The abilities of the game are too many" : "The items of the game are too many");
        // A game without any is as one that never had them.
        boolean none = (enemies ? DepthsAssets.readFoes(serializer, text) : skills ? DepthsAssets.readAbilities(serializer, text) : DepthsAssets.readItems(serializer, text)).isEmpty();
        write(file(which), text, none);
    }

    private Item made(String name, String kind, String item, Consumer<GameItem> fill) {
        return new Item("New item", name, e -> {
            GameItem made = e.add(new GameItem());
            made.kind = kind;
            made.look = "minecraft:" + item;
            fill.accept(made);
            Set<String> taken = new HashSet<>();
            for (GameItem other : e.scene().all(GameItem.class)) if (other != made) taken.add(Items.key(other.name));
            made.name = language.tr(name);
            for (int number = 2; taken.contains(Items.key(made.name)); number++) made.name = language.tr(name) + " " + number;
        });
    }

    private static final Map<String, String> MADE_SIGNS = Map.of("sword", "iron_sword", "hammer", "mace", "gun", "crossbow", "wand", "blaze_rod", "bomb", "fire_charge", "food", "apple", "drink", "honey_bottle",
            "armor", "leather_chestplate", "boots", "golden_boots", "key item", "trial_key");
    private final List<Item> made = List.of(made("sword", GameItem.MELEE, "iron_sword", item -> { }), made("hammer", GameItem.MELEE, "mace", item -> {
        item.damage = 60;
        item.speed = 0.8f;
        item.reach = 3;
        item.arc = 200;
        item.push = 8;
        item.price = 60;
    }), made("gun", GameItem.RANGED, "crossbow", item -> {
        item.projectile = "minecraft:iron_nugget";
        item.ammo = "minecraft:iron_nugget";
        item.flies = 30;
        item.speed = 3;
        item.damage = 14;
        item.spread = 4;
        item.price = 60;
    }), made("wand", GameItem.RANGED, "blaze_rod", item -> {
        item.projectile = "minecraft:fire_charge";
        item.cost = 8;
        item.flies = 14;
        item.speed = 1.5f;
        item.damage = 30;
        item.radius = 1.5f;
        item.effect = "fire";
        item.price = 80;
    }), made("bomb", GameItem.THROWN, "fire_charge", item -> {
        item.stack = 16;
        item.damage = 45;
        item.speed = 1;
        item.flies = 14;
        item.radius = 3;
        item.push = 6;
        item.price = 8;
    }), made("food", GameItem.FOOD, "apple", item -> {
        item.stack = 16;
        item.health = 25;
        item.price = 5;
    }), made("drink", GameItem.DRINK, "honey_bottle", item -> {
        item.stack = 8;
        item.mana = 50;
        item.effect = "speed";
        item.seconds = 20;
        item.price = 10;
    }), made("armor", GameItem.WORN, "leather_chestplate", item -> item.price = 40), made("boots", GameItem.WORN, "golden_boots", item -> {
        item.slot = "feet";
        item.armor = 1;
        item.pace = 1.2f;
        item.price = 50;
    }), made("key item", GameItem.KEY, "trial_key", item -> {
        item.signal = "open";
        item.price = 0;
    }));

    // ---- The enemies of the game ----

    private static final String MY_FOES = "My enemies", NEW_FOE = "New enemy";
    /** Those of the game, read with the palette. */
    private volatile OwnFoes foes = OwnFoes.USUAL;
    private String foesOf;

    /** How one of them looks in the editor, where it stands still, and the room that it takes. Without a mesh when its model cannot be used. */
    private record Standing(BakedMesh mesh, OwnFoes.Body body) {}

    private final Map<String, Standing> standing = new ConcurrentHashMap<>();
    private final Set<String> dressing = ConcurrentHashMap.newKeySet();
    private int stood;

    /** On the thread that reads. */
    private void foes(List<Item> palette) {
        try {
            String text = DepthsAssets.foesText(folder);
            if (text == null || !text.equals(foesOf)) foes = OwnFoes.of(DepthsAssets.readFoes(serializer, text));
            foesOf = text;
        } catch (RuntimeException e) {
            // The check and their window say what is wrong with them.
            foes = OwnFoes.USUAL;
            foesOf = null;
        }
        for (GameFoe foe : foes.all()) palette.add(new Item(MY_FOES, foe.name, e -> e.add(new Foe()).kind = foe.name));
    }

    /** What the game says of an object, or null when it is no enemy of its own. */
    private GameFoe foe(Entity entity) {
        GameFoe made = entity.get(GameFoe.class);
        return made != null ? made.checked() : entity.get(Foe.class) == null ? null : foes.find(entity.get(Foe.class).kind);
    }

    /** Null while it is being made. */
    private Standing standing(GameFoe foe) {
        String key = foe.look + " " + foe.size + " " + foe.width + " " + foe.height;
        Standing known = standing.get(key);
        if (known == null && dressing.add(key)) worker().execute(() -> {
            BakedMesh mesh = null;
            try {
                mesh = Things.still(new BakedMesh(assets.model(ResourceId.parse(foe.look))), new Matrix4f().scaling(OwnFoes.scale(foe)));
            } catch (RuntimeException e) {
                // The check says it.
            }
            // Whoever tries many sizes does not fill the memory.
            if (standing.size() > 2 * OwnFoes.MOST) standing.clear();
            standing.put(key, new Standing(mesh, OwnFoes.body(foe, name -> assets.model(ResourceId.parse(name)))));
            dressing.remove(key);
        });
        return known;
    }

    // ---- The abilities of the game ----

    /** Those of the game, read with the palette. */
    private volatile OwnAbilities abilities = OwnAbilities.USUAL;
    private String abilitiesOf;
    private List<Item> newAbilities;
    /** The level where one of them is tried, or null. */
    private volatile String trial, trying;
    private AssetDatabase tried;

    /** On the thread that reads. */
    private void readAbilities() {
        try {
            String text = DepthsAssets.abilitiesText(folder);
            if (text == null || !text.equals(abilitiesOf)) abilities = OwnAbilities.of(DepthsAssets.readAbilities(serializer, text));
            abilitiesOf = text;
        } catch (RuntimeException e) {
            // The check and their window say what is wrong with them.
            abilities = OwnAbilities.USUAL;
            abilitiesOf = null;
        }
    }

    /** The signals of the abilities that the heroes of a level have. */
    private Set<String> abilitySignals(Scene scene) {
        Set<String> all = new java.util.LinkedHashSet<>();
        for (HeroKind hero : scene.all(HeroKind.class)) for (String name : new String[] {hero.first, hero.second}) if (abilities.find(Foe.text(name)) instanceof GameAbility ability) all.addAll(ability.sends());
        return all;
    }

    @Override
    public boolean triesCommon(String which) {
        return which.equals(GAME_ABILITIES);
    }

    /** What the player chose about colours, for what is shown here as in a match. */
    Sight sight = new Sight();

    @Override
    public Stage stage(String which) {
        return which.equals(GAME_ABILITIES) ? new AbilityStage(assets, things, worker(), sight) : null;
    }

    /** What is being tried in a place of its own, or null when what is played is the level. */
    String trying() {
        return trial == null ? null : trying;
    }

    @Override
    public void tryCommon(String which, Entity chosen) {
        GameAbility ability = chosen.get(GameAbility.class);
        trying = ability.checked().name;
        trial = serializer.write(AbilityShelf.trial(ability));
        play.accept(false);
    }

    /** What a match started from here is played with: the level that is open, or the place where something is tried. */
    AssetDatabase played() {
        if (trial == null) return assets;
        if (tried == null) tried = DepthsAssets.open(folder, this::level, () -> trial, extensions);
        return tried;
    }

    private Item foe(String name, String mob, Consumer<GameFoe> fill) {
        return new Item(NEW_FOE, name, e -> {
            GameFoe made = e.add(new GameFoe());
            made.look = MobFiles.model(mob);
            MobFoes.agile(made, mob);
            fill.accept(made);
            Set<String> taken = new HashSet<>();
            for (GameFoe other : e.scene().all(GameFoe.class)) if (other != made) taken.add(OwnFoes.key(other.name));
            made.name = language.tr(name);
            for (int number = 2; taken.contains(OwnFoes.key(made.name)); number++) made.name = language.tr(name) + " " + number;
        });
    }

    private static GameFoe.Attack attack(Move move, float damage, float windup, float rest, float range) {
        GameFoe.Attack attack = new GameFoe.Attack();
        attack.kind = GameFoe.KINDS.get(move.ordinal());
        attack.damage = damage;
        attack.windup = windup;
        attack.rest = rest;
        attack.range = range;
        return attack;
    }

    private static final Map<String, String> FOE_MOBS = Map.of("fighter", "zombie", "archer", "skeleton", "brute", "ravager", "summoner", "evoker", "healer", "witch", "own boss", "warden");
    private final List<Item> newFoes = List.of(foe("fighter", "zombie", foe -> {
        foe.moves.add(attack(Move.BLOW, 10, 0.5f, 1.2f, 1.8f));
        foe.moves.add(attack(Move.LEAP, 14, 0.8f, 2, 7));
    }), foe("archer", "skeleton", foe -> {
        foe.holds = "minecraft:bow";
        foe.health = 45;
        GameFoe.Attack shot = attack(Move.SHOT, 9, 0.6f, 1.4f, 10), volley = attack(Move.VOLLEY, 7, 0.9f, 2, 9);
        shot.ammo = volley.ammo = "minecraft:arrow";
        volley.howMany = 3;
        foe.moves.addAll(List.of(shot, volley));
    }), foe("brute", "ravager", foe -> {
        foe.health = 160;
        foe.speed = 2.4f;
        foe.armor = 8;
        foe.coins = 25;
        foe.moves.add(attack(Move.BLOW, 16, 0.7f, 1.4f, 2.4f));
        foe.moves.add(attack(Move.CHARGE, 22, 1, 2, 10));
    }), foe("summoner", "evoker", foe -> {
        foe.health = 70;
        foe.coins = 20;
        GameFoe.Attack call = attack(Move.SUMMON, 0, 1.2f, 4, 30);
        call.calls = "minion";
        call.howMany = 2;
        foe.moves.add(attack(Move.SHOT, 10, 0.6f, 1.6f, 9));
        foe.moves.add(call);
    }), foe("healer", "witch", foe -> {
        foe.health = 50;
        foe.coins = 15;
        GameFoe.Attack heal = attack(Move.HEAL, 0, 1, 3, 10), shield = attack(Move.SHIELD, 0, 0.8f, 4, 10);
        heal.limit = shield.limit = 4;
        foe.moves.addAll(List.of(attack(Move.SHOT, 6, 0.6f, 2, 9), heal, shield));
    }), foe("own boss", "warden", foe -> {
        foe.boss = true;
        foe.health = 600;
        foe.speed = 2.6f;
        foe.coins = 100;
        foe.moves.add(attack(Move.BLOW, 18, 0.6f, 1.3f, 2.8f));
        foe.moves.add(attack(Move.SLAM, 22, 1, 1.6f, 4.5f));
        GameFoe.Attack marks = attack(Move.CIRCLES, 16, 1.1f, 1.8f, 14), ring = attack(Move.RING, 12, 1, 1.8f, 12);
        marks.sincePhase = 1;
        ring.sincePhase = 2;
        ring.howMany = 12;
        foe.moves.addAll(List.of(marks, ring));
        GameFoe.Phase angry = new GameFoe.Phase(), last = new GameFoe.Phase();
        angry.below = 0.6f;
        angry.speed = 1.2f;
        last.below = 0.25f;
        last.speed = 1.5f;
        foe.phases.addAll(List.of(angry, last));
    }));

    @Override
    public boolean shows(Component component, Object part, String field) {
        return part instanceof GameAbility.Effect effect ? effect.uses(field) : !(part instanceof GameFoe.Attack attack) || attack.uses(field);
    }

    @Override
    public List<String> choices(Entity entity, Component component, Object part, String field) {
        if (part instanceof GameFoe.Weakness && field.equals("against")) return GameFoe.AGAINST;
        if (part instanceof Goal.Wave && field.equals("enemy")) return enemies(entity.scene());
        if (part instanceof Goal.Thing && field.equals("item")) return itemNames;
        if (part instanceof Goal.Team && field.equals("color")) return Sides.COLORS;
        if (part instanceof GameAbility.Effect) return switch (field) {
            case "kind" -> GameAbility.DOES;
            case "status" -> STATUSES;
            case "calls" -> GameAbility.HELPERS;
            default -> List.of();
        };
        if (!(part instanceof GameFoe.Attack)) return List.of();
        return switch (field) {
            case "kind" -> GameFoe.KINDS;
            case "ammo" -> itemNames;
            case "effect" -> GameItem.HITS;
            // Whoever is called calls nobody, and a boss is not called.
            case "calls" -> Stream.concat(entity.scene().all(GameFoe.class).stream().filter(foe -> !foe.boss && foe != component && !Foe.text(foe.name).isBlank()).map(foe -> foe.name), GameFoe.HELPERS.stream()).toList();
            default -> List.of();
        };
    }

    @Override
    public String title(Component component, Object part) {
        if (part instanceof Goal.Wave wave) return wave.number() + ": " + wave.many() + " " + (Mobs.names().contains(Foe.text(wave.enemy)) ? texts.mob(wave.enemy) : Foe.text(wave.enemy));
        if (component instanceof Goal goal && part instanceof Goal.Team team) {
            int at = goal.teams.indexOf(team);
            List<Sides.Side> sides = Sides.of(goal);
            return at < 0 || at >= sides.size() ? "" : sides.get(at).letter() + ": " + sides.get(at).shown(language);
        }
        if (part instanceof Goal.Thing thing) return thing.many() + " " + Foe.text(thing.item);
        if (part instanceof GameAbility.Effect effect) {
            GameAbility.Effect made = effect.checked();
            String kind = language.tr(GameAbility.DOES.get(made.does().ordinal()));
            return switch (made.does()) {
                case STATUS -> made.status() == null ? kind : texts.status(made.status(), made.level);
                case CALL -> kind + ": " + texts.mob(made.calls);
                case SIGNAL -> kind + ": " + made.signal;
                default -> kind;
            };
        }
        if (part instanceof GameFoe.Attack attack) return language.tr(GameFoe.KINDS.get(attack.move().ordinal()));
        if (part instanceof GameFoe.Weakness weakness) return GameFoe.AGAINST.contains(weakness.against()) ? name(weakness.against()) : "";
        return part instanceof GameFoe.Phase phase ? Math.round(phase.checked().below * 100) + " %" : "";
    }

    @Override
    public List<Item> commonPalette(String which) {
        if (which.equals(GAME_ABILITIES)) {
            if (newAbilities == null) newAbilities = AbilityShelf.items(ability -> (GameAbility) serializer.copy(ability), language::tr);
            return newAbilities;
        }
        // What they hold and shoot may be of the game too.
        if (which.equals(GAME_FOES)) items(new ArrayList<>());
        return which.equals(GAME_FOES) ? newFoes : made;
    }

    @Override
    public List<Problem> commonProblems(String which, Scene scene) {
        damaged.clear();
        if (which.equals(GAME_ABILITIES)) return LevelCheck.ofAbilities(scene, serializer, this::sounds);
        if (which.equals(GAME_FOES)) {
            Items items = Items.USUAL;
            try {
                items = Items.of(DepthsAssets.readItems(serializer, DepthsAssets.itemsText(folder)));
            } catch (RuntimeException e) {
                // Each level says it.
            }
            return LevelCheck.ofFoes(scene, serializer, items, this::loads);
        }
        // Read only once, and only when something asks for an object.
        Set<String> objects = new HashSet<>();
        if (scene.all(GameItem.class).stream().anyMatch(item -> !Foe.text(item.near).isBlank())) for (String level : levels()) {
            try {
                for (Entity entity : serializer.read(blueprints().play(read(level))).entities()) objects.add(entity.name);
            } catch (RuntimeException e) {
                // That level has its own problems.
            }
        }
        return LevelCheck.ofItems(scene, serializer, this::loads, name -> objects.contains(name));
    }

    @Override
    public boolean offers(String type) {
        return !type.equals("game item") && !type.equals("game enemy") && !type.equals("game ability") && !type.equals("game rules");
    }

    @Override
    public String help(String key) {
        return DepthsHelp.of(key);
    }

    @Override
    public String help(Item item) {
        return DepthsHelp.item(item.name());
    }

    @Override
    public Guide.Keeper steps() {
        return steps;
    }

    @Override
    public boolean shares() {
        return share != null;
    }

    @Override
    public void share() {
        share.run();
    }

    @Override
    public boolean shows(Component component, String field) {
        if (component instanceof GameItem item) return item.uses(field);
        if (component instanceof GameAbility ability) return ability.uses(field);
        if (component instanceof Goal goal) return goal.uses(field);
        if (component instanceof GameRules rules) return rules.uses(field);
        // The kind says the rest.
        if (component instanceof Foe foe && !Foe.text(foe.kind).isBlank()) return Set.of("kind", "on", "signal").contains(field);
        if (component instanceof Foe && field.equals("kind")) return !foes.all().isEmpty();
        return !(component instanceof Spawner spawner) || !field.equals("gives") || Set.of("chest", "treasure").contains(Foe.text(spawner.kind));
    }

    @Override
    public String title(Entity entity) {
        GameItem item = entity.get(GameItem.class);
        GameFoe foe = entity.get(GameFoe.class);
        if (foe != null && !Foe.text(foe.name).isBlank()) return foe.name;
        if (entity.get(GameAbility.class) instanceof GameAbility ability && !Foe.text(ability.name).isBlank()) return ability.name;
        return item == null || Foe.text(item.name).isBlank() ? entity.name : item.name;
    }

    // ---- Names that are read ----

    /** What the files of the models show, in words. Any other is read as it is written, with spaces. */
    private static final Map<String, String> READABLE = Map.ofEntries(Map.entry("arch", "arch"), Map.entry("amethysts", "amethysts"), Map.entry("banner_blue", "blue banner"), Map.entry("banner_red", "red banner"), Map.entry("barrel_large", "large barrel"),
            Map.entry("bars", "iron bars"), Map.entry("bolt", "magic bolt"), Map.entry("bones", "bones"), Map.entry("bookshelf", "bookshelf"), Map.entry("box", "box"), Map.entry("candles", "candles"), Map.entry("chest_gold", "golden chest"), Map.entry("cobweb", "cobweb"),
            Map.entry("coin_stack_medium", "pile of coins"), Map.entry("crates_stacked", "stack of crates"), Map.entry("crystal", "crystal"), Map.entry("enchanting_table", "enchanting table"), Map.entry("floor", "floor"), Map.entry("floor_tile_dark", "dark floor"),
            Map.entry("floor_tile_large", "floor"), Map.entry("floor_tile_large_rocks", "floor with rocks"), Map.entry("floor_tile_small_decorated", "decorated floor"), Map.entry("golem_cracked_low", "cracked golem"), Map.entry("golem_cracked_medium", "cracked golem"),
            Map.entry("golem_cracked_high", "cracked golem"), Map.entry("hero", "hero"), Map.entry("jump_pad", "jump pad"), Map.entry("key_gold", "key"), Map.entry("lantern_chain", "hanging lantern"), Map.entry("mushrooms", "mushrooms"), Map.entry("pillar", "pillar"),
            Map.entry("pillar_decorated", "decorated pillar"), Map.entry("pot", "pot"), Map.entry("potion", "healing flask"), Map.entry("raft", "raft"), Map.entry("rocks_gold", "rocks with gold"), Map.entry("rubble_large", "rubble"), Map.entry("rug", "carpet"),
            Map.entry("shrine_might", "shrine of might"), Map.entry("shrine_spirit", "shrine of spirit"), Map.entry("shrine_vigor", "shrine of vigor"), Map.entry("torch_lit", "torch"), Map.entry("torch_mounted", "torch on a wall"), Map.entry("torch_soul", "soul torch"),
            Map.entry("wall", "wall"), Map.entry("wall_corner", "corner of a wall"), Map.entry("wall_cracked", "cracked wall"), Map.entry("wall_crypt", "wall of a crypt"), Map.entry("wall_dark", "dark wall"), Map.entry("wall_doorway", "wall with a doorway"),
            Map.entry("wall_endcap", "end of a wall"), Map.entry("wall_gated", "gate"), Map.entry("wall_geode", "wall of a geode"), Map.entry("wall_shelves", "wall with shelves"), Map.entry("wall_window", "wall with a window"),
            Map.entry("secret gate", "secret gate"), Map.entry("secret button", "secret button"), Map.entry("secret lock", "secret lock"), Map.entry("boss room", "room of the boss"), Map.entry("seat", "seat"), Map.entry("group", "group"), Map.entry("blocks", "Blocks"),
            Map.entry("advancement", "advancement"));
    /** What was already read, in {@link #calledIn}. */
    private final Map<String, String> called = new HashMap<>();
    private String calledIn;

    static java.util.Collection<String> readable() {
        return READABLE.values();
    }

    @Override
    public String called(Entity entity) {
        // The words of its author.
        if (entity.get(GameItem.class) != null || entity.get(GameFoe.class) != null || entity.get(GameAbility.class) != null) return title(entity);
        return called(entity.name);
    }

    /** The names that the game and the editor give are read in the language of the player, with the number that they end with. The others stay. */
    private String called(String name) {
        if (!language.code().equals(calledIn) || called.size() > 5000) called.clear();
        calledIn = language.code();
        return called.computeIfAbsent(name, raw -> {
            int end = raw.length();
            while (end > 0 && Character.isDigit(raw.charAt(end - 1))) end--;
            String word = end > 1 && end < raw.length() && raw.charAt(end - 1) == ' ' ? raw.substring(0, end - 1) : raw, said = said(word, word.toLowerCase(Locale.ROOT));
            return said == null || said.isBlank() ? raw : Character.toUpperCase(said.charAt(0)) + said.substring(1) + raw.substring(word.length());
        });
    }

    private String words(String word) {
        return said(word, word.toLowerCase(Locale.ROOT)) instanceof String said ? said : word;
    }

    private String said(String raw, String word) {
        // A piece of the game has the name of its file.
        for (String kind : new String[] {".blocks", ".mob"}) if (word.endsWith(kind)) return words(raw.substring(0, raw.length() - kind.length()));
        if (READABLE.containsKey(word)) return language.tr(READABLE.get(word));
        if (SIGNS.containsKey(word)) return language.tr(word);
        if (word.startsWith("boss ")) return language.tr("boss: {0}", words(word.substring(5)));
        if (word.startsWith("door_")) for (Theme theme : Theme.values()) if (theme.id.equals(word.substring(5))) return language.tr("door of {0}", texts.theme(theme));
        if (Mobs.kind(word.replace(' ', '_')) != null) return texts.mob(word.replace(' ', '_'));
        if (Trades.PROFESSIONS.contains(word)) return texts.profession(word);
        return raw.indexOf('_') > 0 ? raw.replace('_', ' ').strip() : null;
    }

    /** The pictures of the buttons of the editor. */
    private static final Map<String, Sign> BUTTONS = new HashMap<>();
    static {
        Map.of("Save", "writable_book", "Duplicate", "crafter", "Solids", "barrier", "Build", "bricks", "Exit", "oak_door", "Object", "armor_stand", "Signals", "redstone_torch", "Levels", "filled_map")
                .forEach((button, item) -> BUTTONS.put(button, new Sign(ItemTexts.icon(Goods.of(item)))));
        BUTTONS.put("Screens of the game", new Sign(ItemTexts.icon(Goods.of("painting"))));
        BUTTONS.put("Undo", new Sign("gui:recipe_book/page_backward", 23, 13));
        BUTTONS.put("Redo", new Sign("gui:recipe_book/page_forward", 23, 13));
        BUTTONS.put("Delete", new Sign("gui:pending_invite/reject", 18, 18));
        BUTTONS.put("Check", new Sign("gui:pending_invite/accept", 18, 18));
        BUTTONS.put("Play", new Sign("gui:spectator/scroll_right"));
        BUTTONS.put("Back", new Sign("gui:spectator/scroll_left"));
        BUTTONS.put("Play co-op", new Sign("gui:pause_menu/other_players"));
    }

    @Override
    public Sign sign(String button) {
        return BUTTONS.get(button);
    }

    // ---- Signals of the whole game ----

    @Override
    public List<Outside> outside(Scene scene) {
        List<Outside> all = new ArrayList<>();
        OwnLooks looks = this.looks;
        Set<String> known = new HashSet<>();
        if (looks != null) for (Goods goods : looks.items.own()) for (String name : goods.own.sends()) if (known.add(name)) all.add(new Outside(name, true, GAME_ITEMS));
        for (Foe placed : scene.all(Foe.class)) if (foes.find(placed.kind) instanceof GameFoe foe) for (String name : foe.sends()) if (known.add(name)) all.add(new Outside(name, true, GAME_FOES));
        for (String name : abilitySignals(scene)) if (known.add(name)) all.add(new Outside(name, true, GAME_ABILITIES));
        for (String name : signals(scene)) if (!known.contains(name)) all.add(new Outside(name, true, GAME));
        Tasks tasks = this.tasks;
        for (String name : tasks.sends()) all.add(new Outside(name, true, TASKS));
        for (String name : tasks.hears()) all.add(new Outside(name, false, TASKS));
        return all;
    }

    /** The file of one of the {@link #documents}. */
    private Path file(Document document) {
        return switch (document.kind()) {
            case LEVEL -> DepthsAssets.scene(folder, document.name());
            case BLUEPRINT -> DepthsAssets.blueprint(folder, document.name());
            case OTHER -> file(document.name());
        };
    }

    @Override
    public List<Document> documents() {
        List<Document> all = new ArrayList<>();
        for (String level : levels()) document(all, Document.Kind.LEVEL, level, () -> read(level));
        for (String name : blueprintNames()) document(all, Document.Kind.BLUEPRINT, name, () -> DepthsAssets.blueprintText(folder, name));
        document(all, Document.Kind.OTHER, GAME_ITEMS, () -> DepthsAssets.itemsText(folder));
        document(all, Document.Kind.OTHER, GAME_FOES, () -> DepthsAssets.foesText(folder));
        document(all, Document.Kind.OTHER, GAME_ABILITIES, () -> DepthsAssets.abilitiesText(folder));
        document(all, Document.Kind.OTHER, TASKS, () -> DepthsAssets.tasksText(folder));
        return all;
    }

    private static void document(List<Document> all, Document.Kind kind, String name, Supplier<String> read) {
        try {
            String text = read.get();
            if (text != null) all.add(new Document(kind, name, text));
            // Those are only asked for when the file is there.
            else if (kind != Document.Kind.OTHER) throw new IllegalArgumentException(name);
        } catch (IllegalArgumentException | UncheckedIOException e) {
            throw new IllegalArgumentException("Nothing changed, because a file of the game cannot be read: " + name, e);
        }
    }

    @Override
    public void rewrite(Function<Document, String> change) {
        written = files.later(() -> {
            Map<Path, String> texts = new java.util.LinkedHashMap<>(), before = new java.util.LinkedHashMap<>();
            for (Document document : documents()) {
                String now;
                try {
                    now = change.apply(document);
                } catch (RuntimeException e) {
                    // What is damaged stays as it is, and whoever changed the name was told.
                    continue;
                }
                if (now.equals(document.text())) continue;
                int most = document.kind() == Document.Kind.BLUEPRINT ? DepthsAssets.MAX_BLUEPRINT : document.name().equals(TASKS) ? DepthsAssets.MAX_TASKS : DepthsAssets.MAX_ITEMS;
                if (document.kind() != Document.Kind.LEVEL && now.getBytes(StandardCharsets.UTF_8).length > most) throw new IllegalArgumentException(document.name() + " is too large");
                texts.put(file(document), now);
                before.put(file(document), document.text());
            }
            // Only when all of them are ready.
            List<Path> done = new ArrayList<>();
            try {
                texts.forEach((file, text) -> {
                    rewrite(file, text);
                    done.add(file);
                });
            } catch (RuntimeException e) {
                // Those before it get back what they had, or half of the game would call the signal something else.
                for (Path file : done) try {
                    rewrite(file, before.get(file));
                } catch (RuntimeException again) {
                    e.addSuppressed(again);
                }
                throw e;
            }
            return null;
        });
    }

    /** What somebody else put in one that is open goes on being theirs. */
    private void rewrite(Path file, String text) {
        Known known = opened.getOrDefault(file, new Known());
        synchronized (known) {
            boolean own = known.text != null && known.text.equals(disk(file));
            SaveStore.write(file, text);
            if (own) known.text = bytes(text);
        }
    }

    /** The blocks of the palette by the name that they have in it. */
    private final Map<String, Goods> blocks = new ConcurrentHashMap<>();

    @Override
    public List<Item> palette() {
        // Whoever corrects a file expects it to count.
        damaged.clear();
        try {
            String text = DepthsAssets.tasksText(folder);
            tasks = text == null ? new Tasks() : DepthsAssets.tasks(text);
        } catch (RuntimeException e) {
            // To open them says what is wrong.
            tasks = new Tasks();
        }
        List<Item> items = new ArrayList<>();
        items(items);
        foes(items);
        readAbilities();
        for (ResourceId id : assets.models(DepthsAssets.PROJECT)) items.add(model("My models", id));
        pieces(items);
        for (String kind : new String[] {"minion", "warrior", "mage", "golem"}) items.add(new Item("Enemies", kind, e -> e.add(new Spawner(kind))));
        // The model of an enemy can be any: these show one with clips, one without them and one that shoots.
        items.add(new Item("Enemies", "little golem", e -> {
            Foe foe = e.add(new Foe());
            foe.health = 60;
            foe.damage = 14;
            foe.speed = 2.6f;
            foe.range = 2;
            foe.windup = 0.7f;
            foe.cooldown = 1.8f;
            foe.width = 1.1f;
            foe.height = 2.1f;
            foe.coins = 12;
            foe.idle = "idle";
            foe.run = "run";
            foe.attack = "attack";
            foe.death = "death";
            e.add(own("golem.mob"));
            e.transform.scale.set(0.5f);
        }));
        items.add(new Item("Enemies", "mimic", e -> {
            Foe foe = e.add(new Foe());
            foe.health = 45;
            foe.damage = 10;
            foe.speed = 3.8f;
            foe.width = 1.2f;
            foe.height = 1.4f;
            foe.coins = 20;
            e.add(own("chest_gold.blocks"));
        }));
        items.add(new Item("Enemies", "living crystal", e -> {
            Foe foe = e.add(new Foe());
            foe.health = 30;
            foe.speed = 1.6f;
            foe.range = 8;
            foe.windup = 0.6f;
            foe.cooldown = 2;
            foe.shoots = true;
            foe.height = 1.9f;
            foe.coins = 8;
            e.add(own("crystal.blocks"));
            e.add(new PointLight(0.9f, 0.6f, 2, 4, 1, 0.2f));
            e.transform.scale.set(1.4f);
        }));
        for (String mob : Mobs.kinds()) items.add(mob(MOBS, mob));
        items.add(new Item("Items", "key", e -> {
            e.add(new Pickup()).signal = "key " + e.id();
            e.add(own("key_gold.blocks"));
            e.transform.position.y += 0.6f;
        }));
        items.add(new Item("Items", "healing flask", e -> {
            Pickup flask = e.add(new Pickup());
            flask.health = 40;
            flask.again = 20;
            e.add(own("potion.blocks"));
            e.transform.scale.set(1.6f);
        }));
        items.add(new Item("Items", "pile of coins", e -> {
            e.add(new Pickup()).coins = 10;
            e.add(own("coin_stack_medium.blocks"));
        }));
        // Without a model, so that it looks like the item.
        items.add(new Item("Items", "Minecraft item", e -> {
            e.add(new Pickup()).item = "minecraft:diamond_sword";
            e.transform.position.y += 0.6f;
        }));
        items.add(new Item("Logic", "button", e -> {
            String name = "button " + e.id();
            Trigger trigger = e.add(new Trigger());
            trigger.signal = name;
            trigger.width = trigger.depth = 1.4f;
            Mover mover = e.add(new Mover());
            mover.on = name;
            mover.moveY = -0.1f;
            mover.seconds = 0.2f;
            e.add(own("button.blocks"));
        }));
        items.add(new Item("Logic", "gate", e -> {
            Mover mover = e.add(new Mover());
            mover.on = lastSignal(e);
            mover.moveY = -4.2f;
            mover.seconds = 2;
            e.add(own("wall_gated.blocks"));
            e.add(solid(4, 4, 1));
        }));
        items.add(new Item("Logic", "turning wall", e -> {
            Mover mover = e.add(new Mover());
            mover.turn = 180;
            mover.seconds = 5;
            mover.loop = true;
            e.add(own("wall.blocks"));
            e.add(solid(4, 4, 1));
        }));
        items.add(new Item("Logic", "platform", e -> {
            Mover mover = e.add(new Mover());
            mover.moveX = 6;
            mover.seconds = 4;
            mover.loop = true;
            e.add(own("platform.blocks"));
            // Low enough to step on it.
            e.add(solid(3, 0.3f, 3));
        }));
        items.add(new Item("Logic", "carousel", e -> {
            Mover turn = e.add(new Mover());
            turn.turn = 360;
            turn.seconds = 14;
            turn.loop = true;
            e.add(own("pillar.blocks"));
            e.add(solid(1.6f, 4, 1.6f));
            for (int i = 0; i < 3; i++) {
                Entity seat = e.scene().create("seat " + (i + 1));
                seat.parent(e);
                double angle = Math.PI * 2 * i / 3;
                seat.transform.position.set((float) Math.sin(angle) * 4, 0, (float) Math.cos(angle) * 4);
                Mover rise = seat.add(new Mover());
                rise.moveY = 1.5f;
                rise.seconds = 2 + i * 0.5f;
                rise.loop = true;
                seat.add(own("platform.blocks"));
                seat.add(solid(3, 0.3f, 3));
            }
        }));
        items.add(new Item("Logic", "spikes", e -> {
            Hazard hazard = e.add(new Hazard());
            hazard.height = 0.8f;
            Mover mover = e.add(new Mover());
            mover.moveY = -0.9f;
            mover.loop = true;
            e.add(own("spikes.blocks"));
        }));
        items.add(new Item("Logic", "water", e -> {
            Liquid water = e.add(new Liquid());
            water.width = water.depth = 4;
            water.followTurn = true;
        }));
        items.add(new Item("Logic", "lava", e -> {
            Liquid lava = e.add(new Liquid());
            lava.lava = true;
            lava.width = lava.depth = 3;
            lava.height = 0.4f;
            lava.followTurn = true;
        }));
        items.add(new Item("Logic", "wind", e -> {
            Push wind = e.add(new Push());
            wind.width = wind.depth = 4;
            wind.height = 3;
            wind.pushX = 3;
            wind.followTurn = true;
        }));
        items.add(new Item("Logic", "jump pad", e -> {
            Push push = e.add(new Push());
            push.pad = push.followTurn = true;
            push.width = push.depth = 1.2f;
            push.height = 0.4f;
            push.pushY = 13;
            e.add(own("jump_pad.blocks"));
        }));
        items.add(new Item("Logic", "box to push", e -> {
            e.add(new Pushable());
            e.add(own("box.blocks"));
        }));
        // Against a wall that holds it: in Minecraft no ladder hangs in the air either.
        items.add(new Item("Logic", "ladder", e -> {
            BlockGrid grid = e.add(new BlockGrid());
            grid.swimAndClimb = true;
            for (int y = 0; y < 4; y++) {
                grid.set(-1, y, 0, "minecraft:ladder[facing=west]");
                grid.set(0, y, 0, "minecraft:oak_planks");
            }
        }));
        items.add(new Item("Logic", "message zone", e -> {
            Trigger trigger = e.add(new Trigger());
            trigger.signal = "message " + e.id();
            trigger.width = trigger.depth = 4;
            Message message = e.add(new Message());
            message.on = trigger.signal;
            message.text = "Write your text here";
        }));
        items.add(new Item("Logic", "somebody to talk to", e -> {
            Talker who = e.add(new Talker());
            who.name = "Villager";
            Talker.Line hello = new Talker.Line(1, "Hello! What brings you here?");
            hello.begins = true;
            hello.answers.add(new Talker.Answer("I am looking for the crystal", 2));
            hello.answers.add(new Talker.Answer("", 0));
            who.lines.add(hello);
            who.lines.add(new Talker.Line(2, "Then take care. It is not alone."));
            e.add(new ModelRenderer()).model = MobFiles.model("villager");
            e.add(solid(0.8f, 1.8f, 0.8f));
            e.transform.scale.set(MobFoes.SIZE);
        }));
        items.add(new Item("Logic", "relay", e -> e.add(new Relay())));
        items.add(new Item("Logic", "timer", e -> e.add(new Timer()).signal = "timer " + e.id()));
        items.add(new Item("Logic", "counter", e -> {
            Counter counter = e.add(new Counter());
            counter.on = lastSignal(e);
            counter.signal = "counter " + e.id();
        }));
        // Two, and each one leads to the other.
        items.add(new Item("Logic", "script", e -> e.add(new Script()).text = Script.EXAMPLE));
        items.add(new Item("Logic", "scene", e -> {
            Cutscene scene = e.add(new Cutscene());
            // It comes closer to where it was put, to have something to begin with.
            for (int i = 0; i < 2; i++) {
                Cutscene.Step step = new Cutscene.Step(Cutscene.Kind.CAMERA, i * 3);
                step.y = 6 - 3 * i;
                step.z = 9 - 4 * i;
                step.lookY = 1;
                scene.steps.add(step);
            }
        }));
        items.add(new Item("Logic", "teleporter", e -> {
            e.name = "teleporter " + e.id();
            Entity other = e.scene().create("");
            other.name = "teleporter " + other.id();
            other.transform.position.set(e.transform.position).add(4, 0, 0);
            pad(e, other);
            pad(other, e);
        }));
        items.add(new Item("Logic", "goal", e -> e.add(new Goal()).win = lastSignal(e)));
        items.add(new Item("Logic", "place for waves", e -> {
            e.add(new WavePlace());
            ParticleEmitter glow = e.add(new ParticleEmitter());
            glow.sprite = "portal";
            glow.size = 0.12f;
            Palette.tint(glow, Palette.AMETHYST);
            glow.rate = 25;
            glow.spread = 1.2f;
        }));
        items.add(new Item("Logic", "checkpoint", e -> {
            int last = e.scene().all(Checkpoint.class).stream().mapToInt(point -> Math.min(point.order, 100_000)).max().orElse(0);
            e.add(new Checkpoint()).order = last + 1;
            // A banner on each side, out of the way.
            for (int side = -1; side <= 1; side += 2) {
                Entity banner = e.scene().create("banner");
                banner.parent(e);
                banner.transform.position.x = side * 2.2f;
                banner.add(own("banner_blue.blocks"));
            }
        }));
        items.add(new Item("Logic", "something to defend", e -> {
            e.add(new Guarded());
            e.add(own("crystal.blocks"));
            e.add(solid(1.6f, 2, 1.6f));
            e.transform.scale.set(1.6f);
        }));
        items.add(new Item("Logic", "place of a team", e -> {
            int team = nextTeam(e, e.scene().all(TeamPlace.class).stream().map(place -> place.team).toList());
            e.add(new TeamPlace()).team = team;
        }));
        items.add(new Item("Logic", "flag of a team", e -> {
            int team = nextTeam(e, e.scene().all(TeamFlag.class).stream().map(flag -> flag.team).toList());
            e.add(new TeamFlag()).team = team;
        }));
        items.add(new Item("Logic", "place to hold", e -> e.add(new HoldPlace())));
        items.add(new Item("Logic", "advancement", e -> {
            Advancement advancement = e.add(new Advancement());
            advancement.on = lastSignal(e);
            advancement.title = "Advancement " + e.id();
        }));
        for (HeroKind kind : HeroKind.ALL) items.add(new Item("Heroes", kind.name, e -> e.add(serializer.copy(kind))));
        items.add(new Item("Effects", "sky", e -> e.add(new Sky())));
        items.add(new Item("Effects", "sky change", e -> {
            SkyChange change = e.add(new SkyChange());
            change.on = lastSignal(e);
            change.weather = Weather.RAIN.word();
        }));
        items.add(new Item("Effects", "embers", e -> e.add(Level.embers(14)).spread = 0.4f));
        items.add(new Item("Effects", "magic dust", e -> {
            ParticleEmitter dust = e.add(new ParticleEmitter());
            dust.sprite = "end_rod";
            Palette.tint(dust, Palette.AMETHYST);
            dust.rate = 25;
            dust.spread = 1.5f;
            dust.speed = 0.3f;
            dust.rise = 0.2f;
            dust.life = 2.5f;
            dust.size = 0.12f;
        }));
        items.add(new Item("Effects", "fountain", e -> {
            ParticleEmitter water = e.add(new ParticleEmitter());
            water.sprite = "splash";
            water.size = 0.14f;
            Palette.tint(water, Palette.WATER);
            water.rate = 90;
            water.speed = 6;
            water.rise = -9;
            water.life = 1.3f;
            water.spread = 0.1f;
        }));
        items.add(new Item("Effects", "fire sound", e -> {
            SoundEmitter fire = e.add(new SoundEmitter());
            fire.sound = "minecraft:block.campfire.crackle";
            fire.every = 1.2f;
            fire.radius = 10;
        }));
        items.add(new Item("Effects", "sound on signal", e -> {
            SoundEmitter bell = e.add(new SoundEmitter());
            bell.on = lastSignal(e);
            bell.sound = "minecraft:block.bell.use";
        }));
        items.add(new Item("Pieces", "light", e -> e.add(new PointLight(1.7f, 1.2f, 0.75f, 9, 2, 0.2f))));
        items.add(new Item("Pieces", "solid box", e -> e.add(solid(2, 3, 2))));
        items.add(new Item("Pieces", "ramp", e -> {
            // Four metres along the floor and three up: its top edge ends at a floor that is so high.
            e.transform.rotation.rotationX((float) -Math.atan2(3, 4));
            e.add(own("ramp.blocks"));
            BoxCollider plank = e.add(new BoxCollider(3, 0.5f, 5));
            plank.offsetY = -0.5f;
            plank.offsetZ = 2.5f;
            plank.lean = true;
        }));
        items.add(new Item("Pieces", "door", e -> {
            e.transform.yaw((float) Math.PI / 2);
            e.add(new Spawner("door"));
            e.add(new BoxCollider(1, 4, 2));
        }));
        items.add(new Item("Pieces", "room", e -> {
            // The one after the last, which is then the room of the goal.
            int order = e.scene().all(Area.class).stream().mapToInt(area -> area.order + 1).max().orElse(0);
            e.add(new Area()).order = Math.clamp(order, 0, Rooms.MAX_FREE - 1);
        }));
        items.add(new Item("Pieces", "start", e -> e.add(new Spawner("start"))));
        items.add(new Item("Pieces", "chest", e -> {
            e.add(new Spawner("chest"));
            e.add(solid(1.6f, 1.1f, 1.3f));
        }));
        items.add(new Item("Pieces", "barrel", e -> {
            e.add(new Spawner("barrel"));
            e.add(solid(1.5f, 2, 1.5f));
        }));
        items.add(new Item("Pieces", "treasure", e -> e.add(new Spawner("treasure"))));
        String[] shrines = {"shrine of might", "shrine of vigor", "shrine of spirit"};
        for (int i = 0; i < shrines.length; i++) {
            String kind = CrystalDepthsGame.SHRINES.get(i);
            items.add(new Item("Pieces", shrines[i], e -> {
                e.add(new Spawner(kind));
                e.add(new BoxCollider(1, 1, 1));
            }));
        }
        items.add(new Item("Pieces", "altar", e -> {
            e.add(new Spawner("altar"));
            e.add(solid(2, 1.2f, 2));
        }));
        for (String profession : Trades.PROFESSIONS) items.add(new Item(VILLAGERS, profession, e -> {
            e.add(new Merchant()).profession = profession;
            // Each one with other offers.
            e.get(Merchant.class).seed = (int) e.id();
            e.add(solid(0.8f, 1.8f, 0.8f));
        }));
        items.add(new Item("Pieces", "enchanting table", e -> {
            e.add(new Enchanter()).seed = (int) e.id();
            e.add(solid(1, 0.75f, 1));
        }));
        for (Item item : assets.extensions().items()) items.add(new Item(item.group(), item.name(), e -> {
            Extensions.fill(item.fill(), serializer, e);
            // A plugin may be older than the models.
            for (ModelRenderer look : e.scene().all(ModelRenderer.class)) look.model = OldModels.now(look.model);
        }));
        for (ResourceId id : assets.models(DepthsAssets.NAMESPACE)) items.add(model("Models of the game", id));
        for (Goods goods : Goods.all()) if (goods.block && !NOT_BUILT.contains(goods.name())) {
            items.add(new Item("Blocks", texts.name(goods), e -> block(e, goods.name())));
            blocks.put(texts.name(goods), goods);
        }
        for (String mob : Mobs.names()) if (!mob.equals(Mobs.kind(mob))) items.add(mob(LOOKS, mob));
        return items;
    }

    /** A block of Minecraft, solid if there is something in it to stand on: neither plants nor carpets nor torches. */
    private void block(Entity entity, String name) {
        String model = BlocksImporter.NAMESPACE + ":block/" + name + ".blocks";
        entity.add(new ModelRenderer(model));
        if (!loads(model)) return;
        BakedMesh mesh = new BakedMesh(assets.model(ResourceId.parse(model)));
        Vector3f size = mesh.max.sub(mesh.min, new Vector3f());
        if (size.y <= 0.1f || top(mesh) < 0.1f) return;
        BoxCollider box = entity.add(solid(size.x, size.y, size.z));
        box.offsetX = (mesh.min.x + mesh.max.x) / 2;
        box.offsetY = mesh.min.y;
        box.offsetZ = (mesh.min.z + mesh.max.z) / 2;
    }

    /** How many square metres look up. */
    private static float top(BakedMesh mesh) {
        float twice = 0;
        for (int i = 0; i < mesh.indices.length; i += 3) {
            int a = mesh.indices[i] * BakedMesh.STRIDE, b = mesh.indices[i + 1] * BakedMesh.STRIDE, c = mesh.indices[i + 2] * BakedMesh.STRIDE;
            float[] at = mesh.rest;
            twice += Math.max(0, (at[b + 2] - at[a + 2]) * (at[c] - at[a]) - (at[b] - at[a]) * (at[c + 2] - at[a + 2]));
        }
        return twice / 2;
    }


    /** The groups of the palette with the mobs of Minecraft. */
    private static final String MOBS = "Mobs", LOOKS = "Other looks of the mobs", VILLAGERS = "Villagers";

    private static Item mob(String group, String mob) {
        return new Item(group, mob.replace('_', ' '), e -> {
            MobFoes.fill(e, mob);
            if (e.get(Foe.class) != null) MobFoes.agile(e.get(Foe.class), mob);
        });
    }

    /** The mobs have their name in Minecraft. */
    @Override
    public String label(Item item) {
        // The words of its author.
        if (item.group().equals(MINE) || item.group().equals(MY_FOES)) return item.name();
        if (item.group().equals(VILLAGERS)) return texts.profession(item.name());
        String mob = item.name().replace(' ', '_');
        if (item.group().equals("Models of the game")) return words(item.name());
        return (item.group().equals(MOBS) || item.group().equals(LOOKS)) && Mobs.kind(mob) != null ? texts.mob(mob) : EditorHost.super.label(item);
    }

    /** The items of Minecraft that stand for the pieces of the game. */
    /** Those of the game, read with the palette. */
    private volatile Tasks tasks = new Tasks();
    private static final Map<String, String> SIGNS = Map.ofEntries(Map.entry("minion", "skeleton_skull"), Map.entry("warrior", "iron_axe"), Map.entry("mage", "blaze_rod"), Map.entry("golem", "amethyst_block"),
            Map.entry("little golem", "carved_pumpkin"), Map.entry("mimic", "trapped_chest"), Map.entry("living crystal", "amethyst_cluster"), Map.entry("key", "trial_key"), Map.entry("healing flask", "potion"),
            Map.entry("pile of coins", "gold_nugget"), Map.entry("Minecraft item", "diamond_sword"), Map.entry("button", "stone_button"), Map.entry("gate", "iron_door"), Map.entry("turning wall", "cracked_stone_bricks"),
            Map.entry("platform", "piston"), Map.entry("carousel", "minecart"), Map.entry("spikes", "pointed_dripstone"), Map.entry("water", "water_bucket"), Map.entry("lava", "lava_bucket"), Map.entry("wind", "wind_charge"), Map.entry("jump pad", "slime_block"), Map.entry("box to push", "lodestone"), Map.entry("ladder", "ladder"), Map.entry("message zone", "oak_sign"), Map.entry("somebody to talk to", "book"), Map.entry("relay", "repeater"), Map.entry("timer", "clock"), Map.entry("script", "writable_book"), Map.entry("scene", "spyglass"),
            Map.entry("counter", "comparator"), Map.entry("teleporter", "ender_pearl"), Map.entry("goal", "target"), Map.entry("place for waves", "spawner"), Map.entry("checkpoint", "white_banner"), Map.entry("something to defend", "bell"), Map.entry("place of a team", "respawn_anchor"), Map.entry("flag of a team", "red_banner"), Map.entry("place to hold", "lodestone"), Map.entry("embers", "campfire"), Map.entry("magic dust", "glowstone_dust"), Map.entry("fountain", "water_bucket"),
            Map.entry("fire sound", "note_block"), Map.entry("sound on signal", "bell"), Map.entry("light", "lantern"), Map.entry("sky", "sunflower"), Map.entry("sky change", "daylight_detector"), Map.entry("solid box", "barrier"), Map.entry("ramp", "polished_blackstone_brick_stairs"), Map.entry("door", "oak_door"), Map.entry("room", "map"), Map.entry("start", "compass"),
            Map.entry("chest", "chest"), Map.entry("barrel", "barrel"), Map.entry("treasure", "gold_ingot"), Map.entry("shrine of might", "anvil"), Map.entry("shrine of vigor", "golden_apple"),
            Map.entry("shrine of spirit", "enchanting_table"), Map.entry("altar", "beacon"), Map.entry("enchanting table", "enchanting_table"));

    @Override
    public String picture(Item item) {
        Goods goods = switch (item.group()) {
            case "Blocks" -> blocks.get(item.name());
            case MINE -> made(item.name());
            case MY_FOES -> Goods.of(egg(foes.find(item.name())));
            case NEW_FOE -> Goods.of(FOE_MOBS.get(item.name()) + "_spawn_egg");
            case AbilityShelf.NEW -> Goods.of(AbilityShelf.picture(item.name()));
            case "New item" -> Goods.of(MADE_SIGNS.get(item.name()));
            case MOBS, LOOKS -> Goods.of(Mobs.kind(item.name().replace(' ', '_')) + "_spawn_egg");
            case VILLAGERS -> Goods.of("villager_spawn_egg");
            case "Heroes" -> Goods.of(HeroKind.find(HeroKind.ALL, item.name()).item);
            case "My pieces" -> Goods.of("bundle");
            case "My blueprints" -> Goods.of("cartography_table");
            case "My models", "Models of the game" -> Goods.of("armor_stand");
            default -> SIGNS.containsKey(item.name()) ? Goods.of(SIGNS.get(item.name())) : Goods.of("command_block");
        };
        return goods == null ? null : ItemTexts.icon(goods);
    }

    private static String egg(GameFoe foe) {
        String mob = foe == null ? null : MobFiles.mob(foe.look);
        return mob == null ? "armor_stand" : Mobs.kind(mob) + "_spawn_egg";
    }

    private static void pad(Entity entity, Entity to) {
        Teleporter teleporter = entity.add(new Teleporter());
        teleporter.width = teleporter.depth = 1.2f;
        teleporter.to = to.name;
        entity.add(own("button.blocks"));
        ParticleEmitter glow = entity.add(new ParticleEmitter());
        glow.sprite = "portal";
        glow.size = 0.12f;
        Palette.tint(glow, Palette.AMETHYST);
        glow.rate = 20;
        glow.spread = 0.6f;
    }

    /** Turns with what it is on, so R works on it as people expect. */
    private static BoxCollider solid(float width, float height, float depth) {
        BoxCollider box = new BoxCollider(width, height, depth);
        box.followTurn = true;
        return box;
    }

    private static ModelRenderer own(String file) {
        return new ModelRenderer(DepthsAssets.id("models/" + file).toString());
    }

    /** The first team that has none of these yet, or 1 when all have. */
    private static int nextTeam(Entity entity, List<Integer> taken) {
        int teams = Math.max(2, Sides.of(entity.scene()).size());
        for (int team = 1; team <= teams; team++) if (!taken.contains(team)) return team;
        return 1;
    }

    /** The signal of the newest trigger, enemy or item with one, which is most likely the one meant for the next gate. */
    private static String lastSignal(Entity entity) {
        String signal = "";
        for (Entity other : entity.scene().entities()) {
            for (Component component : other.components()) {
                String sends = component instanceof Trigger trigger ? trigger.signal : component instanceof Foe foe ? foe.signal : component instanceof Pickup item ? item.signal : "";
                if (sends != null && !sends.isBlank()) signal = sends;
            }
        }
        return signal;
    }

    @Override
    public Language language() {
        return language;
    }

    @Override
    public List<String> signals(Scene scene) {
        List<String> signals = new ArrayList<>(List.of(LevelLogic.START));
        long doors = scene.all(Spawner.class).stream().filter(spawner -> spawner.kind.equals("door")).count();
        int last = scene.all(Area.class).isEmpty() ? (int) Math.min(doors, Rooms.MAX - 1) : scene.all(Area.class).stream().mapToInt(area -> Math.clamp(area.order, 0, Rooms.MAX_FREE - 1)).max().orElse(0);
        for (int room = 0; room <= last; room++) signals.add(CrystalDepthsGame.clearedSignal(room));
        signals.addAll(Contest.signals(scene));
        // Whoever has a key may have brought it from another level.
        OwnLooks looks = this.looks;
        if (looks != null) for (Goods goods : looks.items.own()) for (String name : goods.own.sends()) if (!signals.contains(name)) signals.add(name);
        // Only of those that are here.
        for (Foe placed : scene.all(Foe.class)) if (foes.find(placed.kind) != null) for (String name : foes.find(placed.kind).sends()) if (!signals.contains(name)) signals.add(name);
        for (String name : abilitySignals(scene)) if (!signals.contains(name)) signals.add(name);
        return signals;
    }

    /** Models that were tried. The damaged ones are tried again from time to time. */
    private final Set<String> sound = ConcurrentHashMap.newKeySet(), damaged = ConcurrentHashMap.newKeySet();

    @Override
    public boolean hasTasks() {
        return true;
    }

    @Override
    public String readTasks() {
        open(TASKS);
        String text = DepthsAssets.tasksText(folder);
        if (text == null) return DepthsAssets.noTasks();
        Scene scene = new Scene();
        scene.create("Tasks").add(serializer.copy(DepthsAssets.tasks(text)));
        return serializer.write(scene);
    }

    @Override
    public void saveTasks(String scene) {
        if (scene.length() > DepthsAssets.MAX_TASKS / 3 && scene.getBytes(StandardCharsets.UTF_8).length > DepthsAssets.MAX_TASKS) throw new IllegalArgumentException("The tasks of the game are too many");
        Tasks all = DepthsAssets.tasks(scene);
        // A game without any has no file, as those from before there were tasks.
        write(file(TASKS), scene, all.tasks.isEmpty());
        tasks = all;
    }

    @Override
    public boolean hasRules() {
        return true;
    }

    @Override
    public String readRules() {
        open(RULES);
        return DepthsAssets.write(DepthsAssets.rules(DepthsAssets.rulesText(folder)));
    }

    @Override
    public void saveRules(String scene) {
        GameRules all = DepthsAssets.rules(scene);
        // As with the tasks, a game that is as always has no file.
        write(file(RULES), DepthsAssets.write(all), all.usual());
    }

    @Override
    public Component usualRules() {
        return new GameRules();
    }

    private static RulePart part(String title, String picture, String text, String... fields) {
        return new RulePart(title, ItemTexts.icon(Goods.of(picture)), List.of(fields), text);
    }

    private static final List<RulePart> PARTS = List.of(
            part("Health", "golden_apple", "In a level with several heroes each one keeps its part: one with 120 has 120% of this health.", "oneHit", "health", "hearts", "eachWound", "healthEachSecond"),
            part("Energy", "lapis_lazuli", "What the abilities and some items cost. Without it they are free, and only the wait between two uses is left.", "energy", "energyName", "energyColor", "mostEnergy", "energyEachSecond"),
            part("Movement", "rabbit_foot", "How the heroes move. The goal of a level may say another jump.", "speed", "weight", "jump", "dodge"),
            part("Fighting", "iron_sword", "Without fighting nobody strikes, and who has to be defeated never is.", "fighting", "abilities", "experience", "drops"),
            part("Bag", "bundle", "The first nine slots are those at hand. Without any there are no items, no armor and nobody who sells them.", "slots", "carries"),
            part("Coins and potions", "gold_nugget", "What is not in the game is not in its levels either: its shops, its chests and what lies on the floor are not there.", "coins", "coinName", "coinItem", "potions"),
            part("Falls", "totem_of_undying", "What happens when a hero has no health left. The goal of a level may say other lives.", "lives", "comesBack", "secondsDown", "companionsRaise"),
            part("Notices", "writable_book", "What the game tells beside the level.", "collection", "advancements"));

    @Override
    public List<RulePart> ruleParts() {
        return PARTS;
    }

    @Override
    public List<String> ruleStarts() {
        return GameRules.STARTS;
    }

    @Override
    public void startRules(Component rules, int which) {
        ((GameRules) rules).set(GameRules.start(which));
    }

    /** The items by their names. In the box to write in, they are as they are saved. */
    @Override
    public String ruleSays(String field, String said) {
        if (!field.equals("carries")) return said;
        OwnLooks looks = this.looks;
        return String.join(", ", (looks == null ? Items.USUAL : looks.items).list(said).stream().map(thing -> thing.goods() == null ? thing.said() : thing.many() == 1 ? texts.name(thing.goods()) : texts.name(thing.goods()) + " " + thing.many()).toList());
    }

    @Override
    public List<String> ruleProblems(Component rules, RulePart part) {
        GameRules all = (GameRules) rules;
        List<String> wrong = new ArrayList<>();
        if (part.fields().contains("carries") && all.slots > 0) {
            OwnLooks looks = this.looks;
            for (Items.Thing thing : (looks == null ? Items.USUAL : looks.items).list(all.carries)) if (thing.goods() == null) wrong.add(language.tr("There are no items like this: {0}", thing.said()));
        }
        if (part.fields().contains("coinItem") && all.coins && !all.coinItem.isBlank() && Goods.of(all.coinItem.strip()) == null) wrong.add(language.tr("There is no item called {0}", all.coinItem.strip()));
        return wrong;
    }

    @Override
    public String sampleRules(int which) {
        GameRules rules = Samples.values()[which].rules();
        return rules == null ? null : DepthsAssets.write(rules);
    }

    @Override
    public String clipboard() {
        return pasted.get();
    }

    @Override
    public boolean clipboard(String text) {
        if (copied != null) copied.accept(text);
        return copied != null;
    }

    @Override
    public List<Problem> problems(Scene scene) {
        Items items = Items.USUAL;
        List<Problem> problems = new ArrayList<>();
        try {
            items = Items.of(DepthsAssets.readItems(serializer, DepthsAssets.itemsText(folder)));
        } catch (RuntimeException e) {
            problems.add(new Problem("The items of the game cannot be read", List.of(), true, null));
        }
        OwnFoes foes = OwnFoes.USUAL;
        try {
            foes = OwnFoes.of(DepthsAssets.readFoes(serializer, DepthsAssets.foesText(folder)));
        } catch (RuntimeException e) {
            problems.add(new Problem("The enemies of the game cannot be read", List.of(), true, null));
        }
        OwnAbilities abilities = OwnAbilities.USUAL;
        try {
            abilities = OwnAbilities.of(DepthsAssets.readAbilities(serializer, DepthsAssets.abilitiesText(folder)));
        } catch (RuntimeException e) {
            problems.add(new Problem("The abilities of the game cannot be read", List.of(), true, null));
        }
        List<String> sent = signals(scene);
        GameRules rules = null;
        try {
            rules = DepthsAssets.rules(DepthsAssets.rulesText(folder));
        } catch (RuntimeException e) {
            problems.add(new Problem("The rules of the game are damaged", List.of(), true, null));
        }
        // As they are played. The scene is a copy.
        OwnFoes.fill(scene, foes, name -> assets.model(ResourceId.parse(name)));
        if (rules != null && !rules.usual()) {
            problems.addAll(LevelCheck.ofRules(scene, rules, serializer, items, tasks));
            Set<Entity> own = Set.copyOf(scene.entities());
            rules.play(scene);
            // Whatever the rules put there is not in the editor.
            for (Problem problem : LevelCheck.of(scene, serializer, items, foes, abilities, sent, rules.tasks(tasks), this::loads, this::clips, this::sounds)) problems.add(problem.entity() == null || own.contains(problem.entity()) ? problem : new Problem(problem.text(), problem.values(), problem.error(), null));
            return problems;
        }
        problems.addAll(LevelCheck.of(scene, serializer, items, foes, abilities, sent, tasks, this::loads, this::clips, this::sounds));
        return problems;
    }

    private List<AnimationClip> clips(String model) {
        return assets.model(ResourceId.parse(model)).clips;
    }

    @Override
    public List<String> choices(Entity entity, Component component, String field) {
        if (component instanceof Pickup && field.equals("item") || component instanceof Foe && Set.of("ammo", "holds").contains(field)) return itemNames;
        if (component instanceof Foe && field.equals("kind")) return foes.all().stream().map(foe -> foe.name).toList();
        if (component instanceof Foe && field.equals("climbs") || component instanceof GameFoe && field.equals("climbs")) return Gait.CLIMBS;
        if (component instanceof Foe && field.equals("water") || component instanceof GameFoe && field.equals("water")) return Gait.WATERS;
        if (component instanceof GameFoe) return switch (field) {
            case "holds" -> itemNames;
            case "look" -> Stream.concat(MOB_MODELS.stream(), modelNames.stream()).toList();
            default -> List.of();
        };
        if (component instanceof GameAbility) return switch (field) {
            case "shape" -> GameAbility.SHAPES;
            case "item", "throwsItem" -> ITEMS;
            case "particles" -> dev.deritu.blockgine.minecraft.ParticleSheet.NAMES;
            case "sound" -> Stream.concat(Foley.NAMES.stream(), sounds.stream()).toList();
            default -> List.of();
        };
        if (component instanceof GameItem item) return switch (field) {
            case "kind" -> GameItem.KINDS;
            case "rarity" -> GameItem.RARITIES;
            case "slot" -> GameItem.SLOTS;
            case "effect" -> item.effects();
            case "look" -> ITEMS;
            case "ammo" -> itemNames;
            case "projectile" -> flying;
            case "model" -> modelNames;
            default -> List.of();
        };
        if (component instanceof GameRules) return switch (field) {
            case "energyColor" -> GameRules.BARS;
            case "coinItem" -> ITEMS;
            case "experience" -> GameRules.GROWTHS;
            case "comesBack" -> GameRules.BACKS;
            default -> List.of();
        };
        if (component instanceof Goal && field.equals("kind")) return Goal.KINDS;
        if (component instanceof TeamFlag && field.equals("item")) return itemNames;
        if (component instanceof Goal && field.equals("view")) return Angle.NAMES;
        if (component instanceof Goal && field.equals("item")) return Stream.concat(Stream.of("coins", "potions"), itemNames.stream()).toList();
        if (component instanceof Goal && field.equals("difficulty")) return Difficulty.LIMITS;
        if (component instanceof Merchant && field.equals("profession")) return Trades.PROFESSIONS;
        if ((component instanceof Advancement || component instanceof HeroKind) && field.equals("item")) return ITEMS;
        if (component instanceof HeroKind && Set.of("first", "second").contains(field)) return abilities.names();
        if (component instanceof Advancement && field.equals("frame")) return Advancement.FRAMES;
        if (component instanceof Cutscene && field.equals("picture")) return ITEMS;
        if (component instanceof Talker && field.equals("picture")) return ITEMS;
        if ((component instanceof Talker || component instanceof Tasks) && field.equals("item")) return itemNames;
        if (component instanceof Talker && field.equals("task")) return tasks.tasks.stream().map(task -> task.name).toList();
        if (component instanceof Talker && field.equals("scene")) return entity.scene().all(Cutscene.class).stream().map(scene -> scene.entity().name).toList();
        if (component instanceof Tasks && field.equals("enemy")) return Stream.concat(foes.all().stream().map(foe -> foe.name), LevelCheck.ENEMIES.stream()).toList();
        if ((component instanceof SoundEmitter || component instanceof Cutscene) && field.equals("sound")) return Stream.concat(Foley.NAMES.stream(), sounds.stream()).toList();
        if ((component instanceof Sky || component instanceof SkyChange) && field.equals("weather")) return Weather.NAMES;
        ModelRenderer look = entity.get(ModelRenderer.class);
        if (!(component instanceof Foe) || !Set.of("idle", "run", "attack", "death").contains(field) || look == null || !loads(look.model)) return List.of();
        return clips(look.model).stream().map(AnimationClip::name).toList();
    }

    /** Who may come in a wave: those of the game, the own ones, and those that the level has with a name. */
    private List<String> enemies(Scene scene) {
        Set<String> names = new java.util.LinkedHashSet<>(foes.all().stream().map(foe -> foe.name).toList());
        for (Foe foe : scene.all(Foe.class)) if (!Foe.text(foe.entity().name).isBlank()) names.add(foe.entity().name);
        names.addAll(List.of("minion", "warrior", "mage"));
        return List.copyOf(names);
    }

    @Override
    public String said(String text) {
        return Mobs.names().contains(text.strip()) ? texts.mob(text.strip()) : EditorHost.super.said(text);
    }

    @Override
    public ModelData.Texture sky() {
        return things.sky();
    }

    /** Whether the player chose that plants do not move in the wind. */
    boolean still;

    @Override
    public boolean still() {
        return still;
    }

    @Override
    public LiquidSheet liquids() {
        return things.liquids();
    }

    @Override
    public ParticleSheet particles() {
        return things.particles();
    }

    /** Without Minecraft its sounds are not known, so they are taken for good. */
    private boolean sounds(String name) {
        return name.contains(":") ? sounds.isEmpty() || sounds.contains(name) : Foley.NAMES.contains(name);
    }

    @Override
    public void clicked() {
        clicked.run();
    }

    private static final List<String> MOB_MODELS = Mobs.names().stream().sorted().map(MobFiles::model).toList();
    private static final List<String> ITEMS = Goods.all().stream().map(goods -> goods.id).toList();

    /** Blocks that the inventory of Minecraft has as another item, or as none. */
    private static final Map<String, String> BUILT_AS = Map.of("water", "water_bucket", "lava", "lava_bucket", "powder_snow", "powder_snow_bucket", "redstone_wire", "redstone", "wheat", "wheat_seeds",
            "carrots", "carrot", "potatoes", "potato", "beetroots", "beetroot_seeds", "sweet_berry_bush", "sweet_berries");
    private static final List<String> BUILDING = Stream.concat(Goods.all().stream().filter(goods -> goods.block && !NOT_BUILT.contains(goods.name())).map(goods -> goods.id),
            BUILT_AS.keySet().stream().sorted().map(name -> "minecraft:" + name)).toList();

    @Override
    public List<String> blocks() {
        return BUILDING;
    }

    /** The names of the animations never have a namespace. */
    private Goods goods(String choice) {
        Goods own = made(choice);
        if (own != null) return own;
        String item = choice.startsWith("minecraft:") ? BUILT_AS.get(choice.substring(10)) : null;
        return item != null ? Goods.of("minecraft:" + item) : choice.startsWith("minecraft:") ? Goods.of(choice) : null;
    }

    /** An own item by its name, or null. */
    private Goods made(String name) {
        OwnLooks looks = this.looks;
        Goods goods = looks == null || name.startsWith("minecraft:") ? null : looks.items.find(name);
        return goods == null || goods.own == null ? null : goods;
    }

    private static final List<String> STATUSES = Stream.of(Status.values()).map(status -> status.id).toList();
    /** The words that the fields of an own item may say. */
    static final Set<String> WORDS = Stream.of(GameItem.KINDS, GameItem.RARITIES, GameItem.SLOTS, GameItem.HITS, GameItem.MEALS, Goal.KINDS, Angle.NAMES, GameFoe.KINDS, GameFoe.AGAINST, GameFoe.HELPERS, Gait.CLIMBS, Gait.WATERS, Weather.NAMES, GameAbility.SHAPES, GameAbility.DOES, STATUSES, GameRules.BARS, GameRules.GROWTHS, GameRules.BACKS).flatMap(List::stream).collect(java.util.stream.Collectors.toSet());

    @Override
    public String name(String choice) {
        Status status = Status.of(choice);
        if (Sides.COLORS.contains(choice)) return language.tr(Sides.title(choice));
        if (WORDS.contains(choice)) return status != null ? texts.status(status, 1) : language.tr(choice);
        if (Trades.PROFESSIONS.contains(choice)) return texts.profession(choice);
        if (MobFiles.mob(choice) != null) return texts.mob(MobFiles.mob(choice));
        if (GameAbility.HELPERS.contains(choice)) return texts.mob(choice);
        Goods goods = goods(choice);
        return goods == null ? choice : texts.name(goods);
    }

    @Override
    public String picture(String choice) {
        String mob = GameAbility.HELPERS.contains(choice) ? choice : MobFiles.mob(choice);
        Goods goods = abilities.find(choice) instanceof GameAbility own ? Goods.of(own.item) : mob != null ? Goods.of(Mobs.kind(mob) + "_spawn_egg") : goods(choice);
        return goods == null ? null : ItemTexts.icon(goods);
    }

    /** An enemy or an item takes its size from the model, and the clips whose names say what they are. */
    @Override
    public void added(Entity entity, Component component) {
        ModelRenderer look = entity.get(ModelRenderer.class);
        if (!(component instanceof Foe || component instanceof Pickup) || look == null || !loads(look.model)) return;
        ModelData model = assets.model(ResourceId.parse(look.model));
        BakedMesh mesh = new BakedMesh(model);
        if (mesh.vertexCount == 0) return;
        Vector3f min = new Vector3f(), max = new Vector3f();
        Matrix4f world = entity.worldMatrix();
        // Without the turn, or a turned one would be wider.
        new Matrix4f().rotateY(-Entity.yaw(world)).mul(world).transformAab(mesh.min, mesh.max, min, max);
        Vector3f size = max.sub(min);
        if (component instanceof Pickup item) {
            item.radius = MobFoes.tenths(Math.max(size.x, size.z) / 2 + 0.7f, 1.2f, 5);
            return;
        }
        Foe foe = (Foe) component;
        // The narrow side: characters are modelled with their arms open.
        foe.width = MobFoes.tenths(Math.min(size.x, size.z), 0.4f, 4);
        foe.height = MobFoes.tenths(size.y, 0.4f, 8);
        foe.range = MobFoes.tenths(foe.width / 2 + 1.2f, 1.6f, 4);
        List<AnimationClip> clips = model.clips;
        foe.idle = name(Clips.like(clips, "idle", "stand"));
        foe.run = name(Clips.like(clips, "walk", "run", "move"));
        foe.attack = name(Clips.like(clips, "attack", "slash", "slam", "bite", "shoot", "punch"));
        foe.death = name(Clips.like(clips, "death", "die", "dead"));
    }

    private static String name(AnimationClip clip) {
        return clip == null ? "" : clip.name();
    }

    @Override
    public Box size(Entity entity) {
        Vector3f at = entity.worldMatrix().getTranslation(new Vector3f());
        GameFoe made = foe(entity);
        if (made != null) {
            Standing standing = standing(made);
            float grown = entity.worldMatrix().getScale(new Vector3f()).x;
            return standing == null ? null : Box.centered(at.x, at.y, at.z, standing.body.width() * grown, standing.body.height() * grown, standing.body.width() * grown);
        }
        if (entity.get(Foe.class) == null) return null;
        Foe foe = entity.get(Foe.class).checked();
        return Box.centered(at.x, at.y, at.z, foe.width, foe.height, foe.width);
    }

    private boolean loads(String model) {
        if (sound.contains(model)) return true;
        if (damaged.contains(model)) return false;
        try {
            // The same that the match does with it.
            new BakedMesh(assets.model(ResourceId.parse(model)));
            return sound.add(model);
        } catch (RuntimeException e) {
            damaged.add(model);
            return false;
        }
    }

    private static Item model(String group, ResourceId id) {
        String file = id.path().substring(id.path().lastIndexOf('/') + 1);
        return new Item(group, file, e -> e.add(new ModelRenderer(id.toString())));
    }

    @Override
    public String preview(Entity entity) {
        if (entity.get(GameItem.class) != null) return Foe.text(entity.get(GameItem.class).model).isBlank() ? DepthsAssets.id("models/crystal.blocks").toString() : entity.get(GameItem.class).model.strip();
        if (entity.get(Merchant.class) != null) return MobFiles.model(entity.get(Merchant.class).mob());
        if (entity.get(Enchanter.class) != null) return DepthsAssets.id("models/enchanting_table.blocks").toString();
        Spawner spawner = entity.get(Spawner.class);
        // The same that the match draws for them.
        if (spawner == null && (entity.get(Foe.class) != null || entity.get(Pickup.class) != null)) return DepthsAssets.id("models/crystal.blocks").toString();
        if (spawner == null || spawner.kind == null) return null;
        String file = switch (spawner.kind) {
            case "minion" -> "minion.mob";
            case "warrior" -> "warrior.mob";
            case "mage" -> "mage.mob";
            case "golem" -> "golem.mob";
            case "start" -> "hero.mob";
            case "door" -> "wall_doorway.blocks";
            case "chest" -> "chest_gold.blocks";
            case "altar" -> "altar.blocks";
            case "barrel" -> "barrel_large.blocks";
            case "treasure" -> "coin_stack_medium.blocks";
            case "shrine_might", "shrine_vigor", "shrine_spirit" -> spawner.kind + ".blocks";
            default -> null;
        };
        return file == null ? null : DepthsAssets.id("models/" + file).toString();
    }

    @Override
    public BakedMesh shape(Entity entity) {
        Pickup item = entity.get(Pickup.class);
        GameItem made = entity.get(GameItem.class);
        GameFoe foe = foe(entity);
        if (foe != null) return standing(foe) == null ? null : standing(foe).mesh;
        OwnLooks looks = this.looks;
        Items items = looks == null ? Items.USUAL : looks.items;
        Goods goods = made != null ? shown(items, made) : item == null || entity.get(Foe.class) != null ? null : item.goods(items);
        if (goods == null) return null;
        BakedMesh mesh = lying.get(goods.number);
        if (mesh == null) waiting.add(goods.number);
        return mesh;
    }

    /** What {@link #lying} has the own items of. */
    private OwnLooks lyingOf;

    /** How an item looks while somebody makes it: as it was saved, or as its picture. Null when it has a model that was not saved yet. */
    private static Goods shown(Items items, GameItem made) {
        String model = Foe.text(made.model).strip();
        if (model.isEmpty()) return Goods.of(Foe.text(made.look).strip());
        Goods saved = items.find(Items.OWN + made.name);
        return saved != null && saved.own.model.equals(model) && saved.own.size == made.checked().size ? saved : null;
    }

    @Override
    public boolean making() {
        shapes();
        return things.making() || !dressing.isEmpty();
    }

    @Override
    public Executor worker() {
        return things.loader();
    }

    @Override
    public int version() {
        return things.version();
    }

    @Override
    public int shapes() {
        if (stood != standing.size()) {
            stood = standing.size();
            shapes++;
        }
        if (version != things.version()) {
            standing.clear();
            version = things.version();
            // The old ones are seen until the new ones are made.
            waiting.addAll(lying.keySet());
        }
        if (lyingOf != looks) {
            lyingOf = looks;
            // Their numbers may mean others now.
            lying.keySet().removeIf(Items::isOwn);
            shapes++;
        }
        waiting.removeIf(number -> {
            OwnLooks looks = this.looks;
            // One that is gone.
            if (Items.isOwn(number) && (looks == null || looks.items.at(number) == null)) return true;
            Things.Item item = looks == null ? things.item(number) : looks.item(number, false);
            if (item == null) return false;
            // Air has nothing to see, and keeps the usual crystal.
            if (item.mesh().vertexCount == 0) return true;
            lying.put(number, Things.lying(item));
            shapes++;
            return true;
        });
        return shapes;
    }

    @Override
    public String original() {
        return DepthsAssets.text(DepthsAssets.open(), ResourceId.parse(Level.SCENE).path());
    }

    // ---- Pieces ----

    private static final int[] ROOMS = {GuiColors.GREEN, GuiColors.AQUA, GuiColors.LIGHT_PURPLE, GuiColors.GOLD, GuiColors.BLUE, GuiColors.RED, GuiColors.YELLOW, GuiColors.WHITE};
    /** What {@link #free} gives, which is asked while drawing. */
    private String free;
    private static final String PIECE = ".piece.json";
    private static final int MAX_PIECES = 1000, MAX_PIECE_BYTES = 4_000_000;

    /** A piece already read. The file is only read again when it changes. {@code scene} is null when it is damaged. */
    private record Kept(long time, long size, Scene scene) {}

    private final Map<Path, Kept> kept = new HashMap<>();

    /** The pieces of the project, for every level. Damaged files are left out. */
    private void pieces(List<Item> items) {
        Path pieces = folder.resolve("pieces");
        if (!Files.isDirectory(pieces)) return;
        List<Path> found;
        try (Stream<Path> files = Files.list(pieces)) {
            found = files.filter(file -> Files.isRegularFile(file) && file.getFileName().toString().endsWith(PIECE))
                    .sorted(Comparator.comparing(file -> order(file.getFileName().toString()))).limit(MAX_PIECES).toList();
        } catch (IOException e) {
            return;
        }
        kept.keySet().retainAll(found);
        for (Path file : found) {
            Scene piece = piece(file);
            String name = file.getFileName().toString();
            if (piece != null) items.add(new Item("My pieces", name.substring(0, name.length() - PIECE.length()), e -> SceneEditor.unpack(serializer, piece, e)));
        }
    }

    private Scene piece(Path file) {
        try {
            long time = Files.getLastModifiedTime(file).toMillis(), size = Files.size(file);
            Kept known = kept.get(file);
            if (known != null && known.time == time && known.size == size) return known.scene;
            Scene scene = null;
            try {
                if (size <= MAX_PIECE_BYTES) scene = serializer.read(Files.readString(file));
                if (scene != null) SceneEditor.root(scene);
            } catch (IllegalArgumentException | IOException e) {
                scene = null;
            }
            kept.put(file, new Kept(time, size, scene));
            return scene;
        } catch (IOException e) {
            return null;
        }
    }

    @Override
    public String keep(String name, String piece) {
        Path folder = this.folder.resolve("pieces");
        String free = free(name, "piece", each -> folder.resolve(each + PIECE));
        write(folder.resolve(free + PIECE), piece);
        return free;
    }

    // ---- Blueprints ----

    @Override
    public Blueprints blueprints() {
        return DepthsAssets.blueprints(serializer, name -> DepthsAssets.blueprintText(folder, name));
    }

    @Override
    public List<String> blueprintNames() {
        Path blueprints = folder.resolve("blueprints");
        if (!Files.isDirectory(blueprints)) return List.of();
        try (Stream<Path> files = Files.list(blueprints)) {
            return files.filter(Files::isRegularFile).map(file -> file.getFileName().toString()).filter(file -> file.endsWith(DepthsAssets.BLUEPRINT))
                    .map(file -> file.substring(0, file.length() - DepthsAssets.BLUEPRINT.length())).filter(Projects::validName)
                    .sorted(Comparator.comparing(DepthsEditor::order).thenComparing(Comparator.naturalOrder())).limit(MAX_PIECES).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public String readBlueprint(String name) {
        String text = DepthsAssets.blueprintText(folder, name);
        if (text == null) throw new IllegalArgumentException("There is no blueprint with the name " + name);
        return text;
    }

    @Override
    public String freeBlueprint(String wanted) {
        return free(wanted, "blueprint", name -> DepthsAssets.blueprint(folder, name));
    }

    @Override
    public void saveBlueprint(String name, String text) {
        if (text.length() > DepthsAssets.MAX_BLUEPRINT / 3 && text.getBytes(StandardCharsets.UTF_8).length > DepthsAssets.MAX_BLUEPRINT) throw new IllegalArgumentException("The blueprint is too large");
        write(DepthsAssets.blueprint(folder, name), text);
    }

    /** A good file name like that one, which nothing has. */
    private String free(String name, String other, Function<String, Path> file) {
        String clean = name.replaceAll("[^\\p{L}\\p{N} _-]", " ").strip();
        if (clean.length() > 28) clean = clean.substring(0, 28).strip();
        if (!Projects.validName(clean)) clean = other;
        String free = clean;
        for (int number = 2; Files.exists(file.apply(free)) || !named.add(file.apply(free)); number++) free = clean + " " + number;
        return free;
    }

    // ---- Levels ----

    @Override
    public List<String> levels() {
        List<String> names = saved(folder);
        if (!names.contains(DepthsAssets.MAIN)) names.addFirst(DepthsAssets.MAIN);
        return names;
    }

    /** The levels that have a file: the main one first and the others by name, with level 10 after level 2. */
    static List<String> saved(Path folder) {
        List<String> names = new ArrayList<>();
        Path scenes = folder.resolve("scenes");
        if (!Files.isDirectory(scenes)) return names;
        try (Stream<Path> files = Files.list(scenes)) {
            files.filter(Files::isRegularFile).map(file -> file.getFileName().toString()).filter(file -> file.endsWith(".scene.json"))
                    .map(file -> file.substring(0, file.length() - ".scene.json".length())).filter(name -> Projects.validName(name) && !name.equalsIgnoreCase(DepthsAssets.MAIN))
                    .sorted(Comparator.comparing(DepthsEditor::order).thenComparing(Comparator.naturalOrder())).forEach(names::add);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (Files.isRegularFile(DepthsAssets.scene(folder, DepthsAssets.MAIN))) names.addFirst(DepthsAssets.MAIN);
        return names;
    }

    /** Numbers of the same length compare by value. */
    private static String order(String name) {
        return Pattern.compile("[0-9]+").matcher(name.toLowerCase(Locale.ROOT)).replaceAll(m -> "0".repeat(Math.max(0, 32 - m.group().length())) + m.group());
    }

    @Override
    public String level() {
        return level;
    }

    @Override
    public String read(String level) {
        Path file = DepthsAssets.scene(folder, level);
        if (level.equals(DepthsAssets.MAIN) && !Files.isRegularFile(file)) return original();
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void choose(String level) {
        this.level = level;
        chosen.accept(level);
    }

    @Override
    public String add(String scene) {
        int number = 2;
        while (Files.exists(DepthsAssets.scene(folder, "level " + number))) number++;
        write("level " + number, scene);
        return "level " + number;
    }

    /** Writes a scene as one more level of a game that is not open, and returns its name. */
    static String another(Path folder, String scene) {
        int number = 2;
        while (Files.exists(DepthsAssets.scene(folder, "level " + number))) number++;
        SaveStore.write(DepthsAssets.scene(folder, "level " + number), scene);
        return "level " + number;
    }

    @Override
    public void rename(String name) {
        if (level.equals(DepthsAssets.MAIN)) throw new IllegalArgumentException("The main level keeps its name. Copy it to give it another");
        if (!Projects.validName(name)) throw new IllegalArgumentException("Names have up to 32 letters, numbers, spaces and - or _");
        Path from = DepthsAssets.scene(folder, level), to = DepthsAssets.scene(folder, name);
        // On Windows a change of case finds the same file.
        if (name.equalsIgnoreCase(DepthsAssets.MAIN) || Files.exists(to) && !name.equalsIgnoreCase(level)) throw new IllegalArgumentException("There is already a level with that name");
        try {
            Files.move(from, to);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        choose(name);
    }

    /** As they were last on screen. Their names may change at any moment, when those of Minecraft in another language are there. */
    private List<String> kinds = List.of();

    @Override
    public List<String> kinds() {
        return kinds = Arrays.stream(Theme.values()).map(texts::theme).toList();
    }

    @Override
    public String generate(String kind, String seed) {
        Scene dungeon = Dungeons.make(Dungeons.seed(seed), 1, Theme.values()[(kinds.contains(kind) ? kinds : kinds()).indexOf(kind)]);
        // Its vines and lakes are for the eye, as when it is played. Not in the dungeon itself, whose text tells old saves whether it is still the same.
        for (BlockGrid grid : dungeon.all(BlockGrid.class)) grid.swimAndClimb = false;
        return serializer.write(dungeon);
    }

    @Override
    public int maxRooms() {
        return Rooms.MAX;
    }

    @Override
    public String blank(int rooms) {
        return serializer.write(Level.blank(rooms));
    }

    @Override
    public String free() {
        if (free == null) free = serializer.write(Level.free());
        return free;
    }

    @Override
    public Vector3f start(Scene scene) {
        try {
            return Rooms.of(scene).entrance(0);
        } catch (IllegalArgumentException e) {
            // Its rooms are wrong, but there may be a start.
        }
        return scene.all(Spawner.class).stream().filter(spawner -> "start".equals(spawner.kind)).findFirst().map(spawner -> spawner.entity().worldMatrix().getTranslation(new Vector3f())).orElse(null);
    }

    @Override
    public List<String> samples() {
        return Arrays.stream(Samples.values()).map(sample -> language.tr(sample.title)).toList();
    }

    @Override
    public String sample(int which) {
        return serializer.write(Samples.values()[which].make());
    }

    /** With a colour for each room, so that the boxes of one are seen to go together. */
    @Override
    public List<Outline> outlines(Scene scene) {
        List<Outline> all = new ArrayList<>();
        for (Area area : scene.all(Area.class)) all.add(new Outline(area.entity(), area.box(), language.tr("Room {0}", area.order), ROOMS[Math.floorMod(area.order, ROOMS.length)]));
        return all;
    }

    @Override
    public void save(String scene) {
        write(level, scene);
    }

    private void write(String level, String scene) {
        write(DepthsAssets.scene(folder, level), scene);
    }

    /** Writes something else of the game, after all that was asked before. */
    void later(Supplier<?> work) {
        written = files.later(work);
    }

    @Override
    public ScreenHost screens() {
        return screens;
    }

    private void write(Path file, String scene) {
        written = files.later(() -> {
            SaveStore.write(file, scene);
            return null;
        });
    }

    @Override
    public CompletableFuture<?> written() {
        return written;
    }

    @Override
    public void play(boolean open) {
        trial = null;
        play.accept(open);
    }

    @Override
    public void exit() {
        exit.run();
    }
}
