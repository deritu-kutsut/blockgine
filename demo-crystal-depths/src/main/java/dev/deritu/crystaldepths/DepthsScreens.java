package dev.deritu.crystaldepths;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.editor.ScreenHost;
import dev.deritu.blockgine.input.InputMap;
import dev.deritu.blockgine.project.Projects;
import dev.deritu.blockgine.scene.SceneSerializer;
import dev.deritu.blockgine.ui.Bindings;
import dev.deritu.blockgine.ui.GuiSprites;
import dev.deritu.blockgine.ui.UiDocument;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.ui.UiView;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

/** The HUD and the title of a game for the editor: their files, what they may read and do, as {@link GameScreens} lists it, and examples of all of it. */
final class DepthsScreens implements ScreenHost {
    /** What people call the data. One that is not here is called like its path. */
    private static final Map<String, String> DATA = new LinkedHashMap<>();

    static {
        String[] names = {"game.title", "Name of the game", "game.depth", "Name of the level", "depth.short", "The name of the level is short", "depth.long", "The name of the level is long", "game.theme", "Kind of place", "game.objective", "What to do now", "game.intro", "The start of the level",
                "tips.visible", "Time to show the keys", "player.health", "Health", "player.healthText", "Health in points", "player.mana", "Mana", "player.manaText", "Mana in points", "energy.name", "Name of the energy", "coins.name", "Name of the coins", "player.dodge", "Rest of the dodge", "player.weapon", "Item in the hand", "player.armor", "Protection in points", "player.armorBar", "Protection",
                "player.armored", "The player wears armor", "player.coins", "Coins", "player.potions", "Potions", "player.fallen", "The player is down", "player.respawn", "Seconds to come back", "fallen.help", "Who can raise the player", "boss.visible", "There is a boss", "boss.away", "There is no boss", "boss.name", "Name of the boss",
                "boss.health", "Health of the boss", "chest.near", "There is something to use", "hint.text", "What it would do", "message.visible", "There is a message", "message.text", "Message of the level", "lives.visible", "The falls are counted", "lives.text", "Lives left", "growth.on", "The heroes get experience",
                "growth.level", "Level of the hero", "growth.part", "Experience for the next level", "ability.first", "First ability", "teams.on", "There are teams", "teams.points", "Points of all the teams", "teams.time", "Time left of the match of teams", "teams.news", "Where the flags and the places are", "team.name", "Name of the team", "team.letter", "Letter of the team", "team.points", "Points of the team", "team.part", "Points of the team as a part", "rival.name", "Name of the best rival", "rival.letter", "Letter of the best rival", "rival.points", "Points of the best rival", "game.won", "Victory", "victory.title", "Title of the victory", "victory.text", "What a victory says", "run.text", "Time and falls", "game.next", "There is another level", "next.text", "Next level or depth",
                "game.lost", "Defeat", "lost.text", "Why it was lost", "game.retry", "The player can try again", "lost.easier", "There is an easier difficulty", "easier.text", "Try again on an easier one", "net.status", "State of the co-op match",
                "title.play", "Play or continue", "title.saved", "There is a game to go on with", "level.name", "Level that is next", "level.info", "Number and best time", "difficulty.text", "Difficulty", "difficulty.free", "The difficulty can be chosen", "difficulty.fixed", "There is only one difficulty"};
        for (int i = 0; i < names.length; i += 2) DATA.put(names[i], names[i + 1]);
    }

    private static final Map<String, String> ACTIONS = Map.of("pause", "Open the pause", "leave", "Leave the match", "next", "Go to the next level", "retry", "Try the level again", "retry easier", "Try it on an easier difficulty", "play", "Play the next level", "levels", "Open the list of levels", "back", "Go back to My games", "difficulty", "Change the difficulty");
    /** The looks that games use most, by the kind of element. All the others go after them. */
    private static final Map<String, List<String>> USUAL = Map.of(
            "Text", List.of("text:outline", "text:caption", "text:splash", "gui:popup/background", "gui:toast/tutorial"),
            "Button", List.of("gui:widget/button", "gui:widget/slot_frame", "gui:widget/tab", "gui:widget/cross_button"),
            "Slider", List.of("gui:hud/heart", "gui:hud/armor", "gui:hud/food", "gui:hud/experience_bar", "gui:hud/hotbar_attack_indicator"),
            "Toggle", List.of("gui:widget/checkbox"),
            "Panel", List.of("gui:popup/background", "gui:container/window", "gui:toast/tutorial", "gui:toast/now_playing", "gui:advancements/challenge_frame_obtained", "shade:window", "shade:menu", "shade:death"));
    private static final Map<String, String> LOOKS = Map.ofEntries(Map.entry("text:outline", "With an edge"), Map.entry("text:caption", "On a dark box"), Map.entry("text:splash", "Turned and moving, as in the title of Minecraft"), Map.entry("shade:window", "Shade of a chest"), Map.entry("shade:menu", "Shade of the menus"), Map.entry("shade:death", "Red of a defeat"),
            Map.entry("gui:widget/button", "Button of Minecraft"), Map.entry("gui:popup/background", "Dark window"), Map.entry("gui:container/window", "Window of a chest"), Map.entry("gui:toast/tutorial", "Notice with a light edge"), Map.entry("gui:toast/now_playing", "Notice of the music"), Map.entry("gui:advancements/challenge_frame_obtained", "Golden frame"),
            Map.entry("gui:hud/heart", "Hearts"), Map.entry("gui:hud/armor", "Armor"), Map.entry("gui:hud/food", "Food"), Map.entry("gui:hud/experience_bar", "Bar of experience"), Map.entry("gui:hud/hotbar_attack_indicator", "Sword that fills"), Map.entry("gui:widget/checkbox", "Box to mark"));
    private static final String MAP = "Map", HANDS = "Hotbar";
    private static final List<Special> OWN = List.of(new Special(Hotbar.ELEMENT, HANDS, "The game draws the nine slots here, as large as they fit.", 182, 22), new Special(Hotbar.NAME, "Item name", "The game writes the name of the item in the hand here for a moment.", 182, 10),
            new Special(HeroScreens.ELEMENT, "Abilities", "The abilities of the hero go here, when they have more than the usual one.", 52, 24));
    /** What is read of the folder {@code ui}, in all. */
    private static final long MAX_PICTURES = 128 << 20;
    private static final int COPIES = 50;

    private final DepthsEditor project;
    private final GameScreens rules;
    private final AssetDatabase assets;
    private final Language language;
    private final ItemTexts texts;
    private final InputMap input;
    private final Path folder;
    private final String title;
    private final Executor reader;
    /** The key of an action, short enough for the box of an ability. */
    private final UnaryOperator<String> letter;
    /** The looks that this Minecraft has. */
    private final Supplier<List<String>> found;
    private List<String> looks;
    /** The bytes of each picture of the folder {@code ui}, by the name of its file, and what the painter calls it. Another thread begins them. */
    private volatile Map<String, byte[]> files = Map.of();
    private volatile Map<String, String> keys = Map.of();
    private volatile int version;
    private Set<String> painted = Set.of();
    private CompletableFuture<?> reading;
    private final ClientBag bag;
    private final Hotbar hands;
    private final HeroScreens hero;
    /** What the bag, the bars and the abilities of the example read. */
    private final Map<String, Float> stats = new LinkedHashMap<>();
    /** The title of the first ability that the example has. */
    private String first = "";

    /** {@code title} is the name of the game, and {@code found} gives the names of the sprites and of the textures of blocks of Minecraft, as looks. */
    DepthsScreens(DepthsEditor project, Path folder, String title, GameScreens rules, AssetDatabase assets, Language language, ItemTexts texts, InputMap input, UnaryOperator<String> letter, Supplier<List<String>> found, Executor reader) {
        this.project = project;
        this.folder = folder;
        this.title = title;
        this.rules = rules;
        this.assets = assets;
        this.language = language;
        // Of its own: those of the others change with each match.
        this.texts = new ItemTexts(language);
        this.texts.names = id -> texts.names.apply(id);
        this.input = input;
        this.letter = letter;
        this.found = found;
        this.reader = reader;
        bag = new ClientBag(() -> stats);
        hands = new Hotbar(bag, this.texts);
        hero = new HeroScreens(language, () -> stats, bag, this.texts);
        open();
    }

    /** What of the game cannot be read is as always here. The check of the level says what is wrong with it. */
    private static <T> T or(T usual, Supplier<T> read) {
        try {
            return read.get();
        } catch (IllegalArgumentException e) {
            return usual;
        }
    }

    @Override
    public void open() {
        SceneSerializer serializer = project == null ? Level.serializer() : project.serializer();
        GameRules game = texts.rules = or(GameRules.USUAL, () -> DepthsAssets.rules(DepthsAssets.rulesText(folder)).checked());
        bag.items = texts.items = or(Items.USUAL, () -> Items.of(DepthsAssets.readItems(serializer, DepthsAssets.itemsText(folder))));
        OwnAbilities abilities = or(OwnAbilities.USUAL, () -> OwnAbilities.of(DepthsAssets.readAbilities(serializer, DepthsAssets.abilitiesText(folder))));
        stats.clear();
        float health = points(game.health, 0.8f), energy = points(game.mostEnergy, 0.6f);
        stats.putAll(Map.of("health", health, "maxHealth", most(game.health), "mana", energy, "maxMana", most(game.mostEnergy)));
        // The first ones of the game, and those of the depths when it has none.
        List<Skill> skills = new ArrayList<>(abilities.own());
        for (Skill usual : List.of(Ability.SPIN, Ability.LEAP)) if (skills.size() < 2) skills.add(usual);
        for (int i = 0; i < 2 && game.abilities; i++) stats.put("ability" + (i + 1), (float) skills.get(i).number());
        first = tr(skills.getFirst().title());
        hero.begin(List.of(HeroKind.usual().checked(abilities)), null);
        // With what the heroes of the game carry, when its author said it.
        List<Items.Thing> carried = texts.items.list(game.carries.equals(GameRules.USUAL.carries) && game.fighting ? CARRIED : game.carries).stream().filter(thing -> thing.goods() != null).toList();
        for (int i = 0; i < Math.min(carried.size(), Math.min(game.slots, Orders.HANDS)); i++) {
            stats.put("bag" + i, (float) carried.get(i).goods().number);
            stats.put("many" + i, (float) Math.max(1, carried.get(i).many()));
        }
        // The name of the item stays, because no time goes by.
        hands.update(0);
    }

    private static final String CARRIED = "iron_sword, bow, arrow 24, golden_apple 2, bread 5, torch 12";

    private static float most(float points) {
        return Math.max(1, (int) points);
    }

    /** A part of them that is a whole number, and not all when there are several. */
    private static float points(float most, float part) {
        return Math.max(1, (float) Math.floor(most(most) * part));
    }

    private String part(String name) {
        return (int) (float) stats.get(name) + " / " + (int) (float) stats.get("max" + Character.toUpperCase(name.charAt(0)) + name.substring(1));
    }

    private float share(String name) {
        return stats.get(name) / stats.get("max" + Character.toUpperCase(name.charAt(0)) + name.substring(1));
    }

    @Override
    public String lacks(String what) {
        String place = what.equals(HeroScreens.ELEMENT) ? "ability.first" : what.equals(Hotbar.ELEMENT) || what.equals(Hotbar.NAME) ? "player.weapon" : what, why = RuleHud.lack(place, texts.rules);
        return why == null ? null : tr(why);
    }

    @Override
    public Map<Integer, String> lost(String screen, UiDocument design) {
        if (kind(screen) != GameScreens.Kind.HUD) return Map.of();
        Map<Integer, String> lost = RuleHud.lost(design, texts.rules);
        lost.replaceAll((id, why) -> tr(why));
        return lost;
    }

    @Override
    public UiDocument fitted(String screen, UiDocument design) {
        return kind(screen) == GameScreens.Kind.HUD ? RuleHud.fit(design, texts.rules) : design;
    }

    private static GameScreens.Kind kind(String screen) {
        return screen.equals("HUD") ? GameScreens.Kind.HUD : GameScreens.Kind.TITLE;
    }

    private Path file(String screen) {
        return folder.resolve(kind(screen).path);
    }

    private String tr(String text, Object... values) {
        return language.tr(text, values);
    }

    // ---- Files ----

    @Override
    public List<String> screens() {
        return List.of("HUD", "Title");
    }

    @Override
    public String read(String screen) {
        if (reading == null) reading = CompletableFuture.runAsync(this::readPictures, reader);
        Path file = file(screen);
        String name = file.getFileName().toString();
        try {
            if (Files.size(file) > Projects.MAX_DESIGN) throw new IllegalArgumentException("The design is too large: " + name);
            // What is not text would come back as something else.
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(Files.readAllBytes(file))).toString();
        } catch (NoSuchFileException e) {
            return null;
        } catch (IOException e) {
            throw new IllegalArgumentException("The design cannot be read: " + name, e instanceof CharacterCodingException ? null : e);
        }
    }

    @Override
    public String normal(String screen) {
        return DepthsAssets.text(assets, kind(screen).path);
    }

    @Override
    public void save(String screen, String text, boolean keep) {
        if (text != null && text.getBytes(StandardCharsets.UTF_8).length > Projects.MAX_DESIGN) throw new IllegalArgumentException("The design is too large: " + file(screen).getFileName());
        project.later(() -> {
            Path file = file(screen);
            try {
                if (keep && Files.exists(file)) Files.copy(file, copy(file), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                if (text == null) Files.deleteIfExists(file);
                else SaveStore.write(file, text);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return null;
        });
    }

    /** A free name next to it. Sharing a game leaves these out. */
    static Path copy(Path file) {
        for (int i = 1; ; i++) {
            Path copy = file.resolveSibling(file.getFileName() + (i == 1 ? ".bak" : "." + i + ".bak"));
            if (!Files.exists(copy) || i == COPIES) return copy;
        }
    }

    @Override
    public String wrong(String screen, String text) {
        try {
            // While they are read nobody knows yet which ones are missing.
            Map<String, byte[]> all = files;
            boolean ready = reading == null || reading.isDone();
            rules.screen(kind(screen), text.getBytes(StandardCharsets.UTF_8), name -> ready ? all.get(name) : all.getOrDefault(name, NOTHING));
            return null;
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }

    /** A picture of one pixel, for those that are on their way. */
    private static final byte[] NOTHING = pixel();

    private static byte[] pixel() {
        try {
            var bytes = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB), "png", bytes);
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void readPictures() {
        Map<String, byte[]> all = new TreeMap<>();
        long total = 0;
        try (Stream<Path> list = Files.isDirectory(folder.resolve("ui")) ? Files.list(folder.resolve("ui")) : Stream.empty()) {
            for (Path file : list.sorted().toList()) {
                String name = file.getFileName().toString();
                if (!Projects.validPicture(name) || !Files.isRegularFile(file) || Files.size(file) > Projects.MAX_PICTURE || (total += Files.size(file)) > MAX_PICTURES) continue;
                byte[] bytes = Files.readAllBytes(file);
                try {
                    rules.check("ui/" + name, bytes);
                    all.put(name, bytes);
                } catch (IllegalArgumentException e) {
                    // The game would not use it either.
                }
            }
        } catch (IOException | UncheckedIOException e) {
            System.getLogger("Blockgine/CrystalDepths").log(System.Logger.Level.WARNING, "The pictures of the game cannot be read", e);
        }
        put(all);
    }

    /** One that was brought while the others were being read stays. */
    private synchronized void put(Map<String, byte[]> more) {
        Map<String, byte[]> all = new TreeMap<>(files);
        all.putAll(more);
        Map<String, String> named = new LinkedHashMap<>();
        all.forEach((name, bytes) -> named.put(name, GameScreens.key(bytes)));
        files = all;
        keys = named;
        painted = Set.copyOf(named.values());
        version++;
    }

    @Override
    public List<String> pictures() {
        return List.copyOf(files.keySet());
    }

    @Override
    public String image(String file) {
        return keys.get(file);
    }

    @Override
    public int version() {
        return version;
    }

    /** What the painter calls all of them. The same object until they change. */
    synchronized Set<String> painted() {
        return painted;
    }

    /** The file of one of them, or null. */
    synchronized byte[] picture(String key) {
        for (var each : keys.entrySet()) if (each.getValue().equals(key)) return files.get(each.getKey());
        return null;
    }

    @Override
    public String add(Path from) {
        String whole = from.getFileName().toString(), end = whole.substring(whole.lastIndexOf('.')).toLowerCase(java.util.Locale.ROOT);
        byte[] bytes;
        try {
            if (Files.size(from) > Projects.MAX_PICTURE) throw new IllegalArgumentException("The picture is too large: " + whole);
            bytes = Files.readAllBytes(from);
        } catch (IOException e) {
            throw new IllegalArgumentException("The picture cannot be read: " + whole, e);
        }
        String start = java.text.Normalizer.normalize(whole.substring(0, whole.length() - end.length()), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("[^A-Za-z0-9_-]+", "_").replaceAll("^_+|_+$", "");
        if (start.length() > 60) start = start.substring(0, 60);
        if (!Projects.validPicture(start + end)) start = "picture" + (start.isEmpty() ? "" : "_" + start);
        rules.check("ui/" + start + end, bytes);
        String name = start + end;
        for (int i = 2; taken(name, bytes); i++) name = start + "-" + i + end;
        for (var known : files.entrySet()) if (known.getKey().equalsIgnoreCase(name)) return known.getKey();
        Path to = folder.resolve("ui").resolve(name);
        project.later(() -> {
            try {
                Files.createDirectories(to.getParent());
                Files.write(to, bytes, java.nio.file.StandardOpenOption.CREATE_NEW);
            } catch (java.nio.file.FileAlreadyExistsException e) {
                throw new UncheckedIOException(e);
            } catch (IOException e) {
                try {
                    // Half a picture is worse than none.
                    Files.deleteIfExists(to);
                } catch (IOException ignored) {
                    // The first reason is the one that counts.
                }
                throw new UncheckedIOException(e);
            }
            return null;
        });
        put(Map.of(name, bytes));
        return name;
    }

    /** Whether there is another picture with this name. Windows does not tell the case of the letters apart. */
    private boolean taken(String name, byte[] bytes) {
        for (var known : files.entrySet()) if (known.getKey().equalsIgnoreCase(name)) return !java.util.Arrays.equals(known.getValue(), bytes);
        return Files.exists(folder.resolve("ui").resolve(name));
    }

    // ---- What a design may read and do ----

    @Override
    public List<String> actions(String screen) {
        return kind(screen).actions;
    }

    /** All that this screen reads: the list of {@link GameScreens}, and then the keys in the order of the controls. */
    private List<String> paths(String screen) {
        List<String> all = new ArrayList<>(kind(screen).data);
        Bindings known = rules.data(kind(screen));
        for (String action : input.actions()) if (known.type(key(action)) != null) all.add(key(action));
        return all;
    }

    private static String key(String action) {
        return GameScreens.KEY + action.replace(' ', '_');
    }

    @Override
    public List<String> data(String screen, Class<?> type) {
        Bindings known = rules.data(kind(screen));
        return paths(screen).stream().filter(path -> type.isAssignableFrom(known.type(path))).toList();
    }

    /** Whether somebody gave this data a name for people. */
    static boolean named(String path) {
        return DATA.containsKey(path);
    }

    @Override
    public String name(String choice) {
        // With the name that the author gave to the energy or to the coins next to it.
        String own = choice.startsWith("player.mana") ? texts.rules.energyName : choice.equals("player.coins") ? texts.rules.coinName : "";
        if (DATA.containsKey(choice)) return tr(DATA.get(choice)) + (own.isEmpty() ? "" : " (" + tr(own).replaceAll("[{}]", "") + ")");
        if (ACTIONS.containsKey(choice)) return tr(ACTIONS.get(choice));
        if (LOOKS.containsKey(choice)) return tr(LOOKS.get(choice));
        if (choice.startsWith(GameScreens.KEY)) for (String action : input.actions()) if (key(action).equals(choice)) return tr("Key: {0}", tr(input.title(action)));
        int colon = choice.indexOf(':');
        if (colon < 0) return spaced(choice.replaceAll("([a-z])([A-Z])", "$1 $2").toLowerCase(java.util.Locale.ROOT));
        String rest = choice.substring(colon + 1);
        Goods goods = choice.startsWith("item:") || choice.startsWith("block:") ? Goods.of(rest) : null;
        String name = goods != null ? texts.name(goods) : spaced(rest);
        return choice.startsWith("block:") ? tr("Letters of {0}", name) : name;
    }

    private static String spaced(String path) {
        String words = path.replaceAll("[_./]+", " ").strip();
        return words.isEmpty() ? path : Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }

    @Override
    public List<String> looks(String kind) {
        if (looks == null) looks = found.get();
        Set<String> all = new LinkedHashSet<>(), there = new HashSet<>(looks);
        for (String look : USUAL.getOrDefault(kind, List.of())) if (!look.startsWith(GuiSprites.GUI) || has(there, look)) all.add(look);
        switch (kind) {
            case "Slider" -> {
                for (String look : looks) if (look.endsWith("_progress") && there.contains(cut(look) + "_background")) all.add(cut(look));
            }
            case "Toggle" -> {
                for (String look : looks) if (look.endsWith("_selected") && there.contains(cut(look))) all.add(cut(look));
            }
            case "Text" -> looks.stream().filter(look -> look.startsWith("block:")).forEach(all::add);
            default -> {
                for (Goods goods : Goods.all()) all.add("item:" + goods.name());
                looks.stream().filter(look -> look.startsWith(GuiSprites.GUI)).forEach(all::add);
            }
        }
        return List.copyOf(all);
    }

    /** Whether there is a picture for this look, which for a bar is one of its parts. */
    private static boolean has(Set<String> there, String look) {
        return there.contains(look) || there.contains(look + "_progress") || there.contains(look + "_full") || there.contains(look + "/full") || look.equals(GuiSprites.WINDOW);
    }

    private static String cut(String look) {
        return look.substring(0, look.lastIndexOf('_'));
    }

    @Override
    public String sign(String look) {
        if (look.startsWith("item:")) return look;
        if (look.startsWith("block:")) return Goods.of(look.substring(6)) == null ? null : "item:" + look.substring(6);
        if (!look.startsWith(GuiSprites.GUI)) return null;
        if (looks == null) looks = found.get();
        for (String end : new String[] {"", "_progress", "_full", "/full"}) if (looks.contains(look + end)) return look + end;
        return look.equals(GuiSprites.WINDOW) ? look : null;
    }

    // ---- What the game puts on it ----

    @Override
    public List<Special> specials(String screen) {
        return kind(screen) == GameScreens.Kind.HUD ? OWN : List.of();
    }

    /** All the data of a screen in its usual moment. */
    private Map<String, Object> examples(String screen) {
        Map<String, Object> all = new LinkedHashMap<>();
        Bindings known = rules.data(kind(screen));
        for (String path : paths(screen)) {
            Class<?> type = known.type(path);
            all.put(path, type == Boolean.class ? (Object) false : type == Float.class ? (Object) 0.5f : path.startsWith(GameScreens.KEY) ? input.label(path.substring(GameScreens.KEY.length()).replace('_', ' ')) : name(path));
        }
        String key = input.label("interact");
        GameRules game = texts.rules;
        Ware held = bag.ware(0);
        change(all, "game.title", title, "game.depth", tr("The old mine"), "depth.short", true, "game.theme", "", "game.objective", game.fighting ? tr("Room {0} of {1}  -  Enemies {2}", 2, 5, 3) : tr("Find the next room"), "game.intro", 0f, "player.health", share("health"), "player.healthText", part("health"), "player.mana", share("mana"), "player.manaText", "" + (int) (float) stats.get("mana"), "energy.name", texts.energy(), "coins.name", texts.coins(), "victory.text", texts.cleared(title, 125), "player.dodge", 0.6f,
                "player.weapon", held == null ? "" : texts.name(held.goods()), "player.armor", game.bag() ? "8" : "0", "player.armorBar", game.bag() ? 0.4f : 0f, "player.armored", game.bag(), "player.coins", "125", "player.potions", "2", "player.respawn", "3", "fallen.help", game.companionsRaise ? tr("A companion can raise you") : "", "boss.away", true, "boss.name", texts.mob("iron_golem"), "boss.health", 0.7f,
                "chest.near", true, "hint.text", tr("Press {0}", key), "message.text", tr("Something moves behind the wall..."), "lives.visible", true, "lives.text", tr("Lives left: {0}", game.lives > 0 ? Math.max(1, game.lives - 1) : 2), "growth.on", !game.experience.equals(GameRules.NEVER), "growth.level", tr("Level {0}", 4), "growth.part", 0.4f, "ability.first", first, "teams.on", true, "teams.points", "A 3   B 5", "teams.time", "2:31", "teams.news", tr("Flag {0} is on the floor", "A"), "team.name", tr("Red"), "team.letter", "A", "team.points", "3", "team.part", 0.3f, "rival.name", tr("Blue"), "rival.letter", "B", "rival.points", "5",
                "victory.title", tr("Level complete"), "run.text", tr("Time {0}  -  Best {1}  -  Falls {2}", "4:12", "3:58", 1), "game.next", true, "next.text", tr("Next level"), "lost.text", tr("There are no lives left"), "game.retry", true, "lost.easier", true, "easier.text", tr("Try again on {0}", tr(Difficulty.values()[0].title)),
                "net.status", "", "title.play", tr("Play"), "level.name", tr("The old mine"), "level.info", tr("Level {0} of {1}", 1, 5), "difficulty.text", tr("Difficulty: {0}", tr(Difficulty.NORMAL.title)), "difficulty.free", true);
        return all;
    }

    /** Only what the screen reads: the list is that of {@link GameScreens}. */
    private static Map<String, Object> change(Map<String, Object> all, Object... changes) {
        for (int i = 0; i < changes.length; i += 2) if (all.containsKey((String) changes[i])) all.put((String) changes[i], changes[i + 1]);
        return all;
    }

    private Moment moment(String name, String screen, Object... changes) {
        Bindings data = new Bindings();
        change(examples(screen), changes).forEach((path, value) -> {
            if (value instanceof Boolean flag) data.flag(path, () -> flag);
            else if (value instanceof Float number) data.number(path, () -> number);
            else data.text(path, () -> (String) value);
        });
        return new Moment(name, data);
    }

    @Override
    public List<Moment> moments(String screen) {
        if (kind(screen) == GameScreens.Kind.TITLE) return List.of(moment("The first time", screen),
                moment("With a game to go on", screen, "title.play", tr("Continue"), "title.saved", true, "level.info", tr("Level {0} of {1}", 3, 5) + "  -  " + tr("Best time {0}", "3:58")),
                moment("With only one difficulty", screen, "difficulty.free", false, "difficulty.fixed", true));
        return List.of(moment("During the level", screen), moment("The level begins", screen, "game.intro", 1f, "chest.near", false),
                moment("With the keys", screen, "tips.visible", true, "chest.near", false), moment("Against a boss", screen, "boss.visible", true, "boss.away", false, "chest.near", false),
                moment("With a message", screen, "message.visible", true), moment("In co-op", screen, "net.status", tr("{0} to invite", "Esc")), moment("The player is down", screen, "player.fallen", true, "player.health", 0f, "player.healthText", "0 / " + (int) most(texts.rules.health), "chest.near", false),
                moment("Victory", screen, "game.won", true, "game.objective", "", "chest.near", false), moment("Defeat", screen, "game.lost", true, "game.objective", "", "chest.near", false, "player.health", 0f, "player.healthText", "0 / " + (int) most(texts.rules.health)));
    }

    private static boolean over(UiView view) {
        return view.bindings().flag("game.won", false) || view.bindings().flag("game.lost", false);
    }

    @Override
    public void over(UiPainter painter, String screen, UiView view, float width, float height, float pixel) {
        if (kind(screen) != GameScreens.Kind.HUD || over(view)) return;
        hands.draw(painter, view.box(Hotbar.ELEMENT), view.box(Hotbar.NAME), width, height);
        hero.draw(painter, view, height, pixel, letter.apply("spin"), letter.apply("ability2"));
    }

    @Override
    public List<Zone> zones(String screen, Moment moment, UiView view, float width, float height, float pixel) {
        if (kind(screen) != GameScreens.Kind.HUD || over(view)) return List.of();
        List<Zone> zones = new ArrayList<>();
        zones.add(new Zone(MAP, new UiView.Rect(width - (MiniMap.SIZE + 8) * pixel, 0, (MiniMap.SIZE + 8) * pixel, (MiniMap.SIZE + 8) * pixel)));
        if (texts.rules.bag() && view.box(Hotbar.ELEMENT) == null) zones.add(new Zone(HANDS, Hotbar.place(width, height)));
        return zones;
    }

    @Override
    public List<String> misses(String screen, UiView view) {
        if (kind(screen) == GameScreens.Kind.TITLE) return view.offers("play") || view.offers("levels") ? List.of() : List.of(tr("There is no button to play"));
        if (texts.rules.oneHit) return List.of();
        Collection<Integer> seen = view.seen();
        for (UiDocument.Element e : view.document().elements) if (seen.contains(e.id) && (e.bindValue.startsWith("player.health") || e.text.contains("{player.health"))) return List.of();
        return List.of(tr("The players do not see their health"));
    }

    @Override
    public String tried(String screen, String action) {
        if (kind(screen) == GameScreens.Kind.HUD) return null;
        return switch (action) {
            case "" -> "";
            case "play" -> tr("Here the level would begin");
            case "levels" -> tr("Here the list of levels would open");
            case "difficulty" -> tr("Here the difficulty would change");
            default -> null;
        };
    }

    /** The texts that are made here from parts, for the test of the translations. */
    static List<String> texts() {
        List<String> all = new ArrayList<>(DATA.values());
        all.addAll(ACTIONS.values());
        all.addAll(LOOKS.values());
        all.addAll(RuleHud.texts());
        for (Special one : OWN) all.addAll(List.of(one.name(), one.about()));
        all.addAll(List.of(MAP, HANDS, "HUD", "Title", "The first time", "With a game to go on", "With only one difficulty", "During the level", "The level begins", "With the keys", "Against a boss", "With a message", "In co-op", "The player is down", "Victory", "Defeat"));
        return all;
    }
}
