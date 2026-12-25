package dev.deritu.crystaldepths;

import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.net.Chat;
import java.util.function.BiConsumer;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.input.PadInput;
import dev.deritu.blockgine.input.Pad;
import dev.deritu.blockgine.input.Keys;
import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.AssetException;
import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.core.EventBus;
import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.core.Engine;
import dev.deritu.blockgine.core.Scrubber;
import dev.deritu.blockgine.core.Troubles;
import dev.deritu.blockgine.game.PluginMatch;
import dev.deritu.blockgine.input.InputMap;
import dev.deritu.blockgine.minecraft.Mobs;
import dev.deritu.blockgine.net.AssetCache;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.Invitation;
import dev.deritu.blockgine.net.Message;
import dev.deritu.blockgine.net.PlayerKey;
import dev.deritu.blockgine.net.Secret;
import dev.deritu.blockgine.net.TcpConnection;
import dev.deritu.blockgine.scene.Blueprints;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import dev.deritu.blockgine.script.ScriptException;
import dev.deritu.blockgine.ui.CutsceneOverlay;
import dev.deritu.blockgine.ui.Bindings;
import dev.deritu.blockgine.ui.GuiSprites;
import dev.deritu.blockgine.ui.LienzoImporter;
import dev.deritu.blockgine.ui.LoadingBar;
import dev.deritu.blockgine.ui.UiDocument;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.ui.UiView;
import dev.deritu.blockgine.editor.EditorView;
import dev.deritu.blockgine.editor.Guide;
import dev.deritu.blockgine.plugin.MatchEnded;
import dev.deritu.blockgine.plugin.MatchStarted;
import dev.deritu.blockgine.plugin.PluginFolder;
import dev.deritu.blockgine.plugin.PluginHost;
import dev.deritu.blockgine.project.Projects;
import dev.deritu.blockgine.render.RenderView;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.UnknownComponentException;
import java.util.ArrayList;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import org.joml.Vector3f;

/** The whole demo without a platform: menus, match, view and saves. A platform only draws it, feeds it input and plays its sounds. */
public final class DepthsApp implements AutoCloseable {
    private static final System.Logger LOG = System.getLogger("Blockgine/CrystalDepths");
    private static final String SLOT = "progress", NAME = "Crystal Depths";
    /** How the names of the pictures of a game start, for {@link #picture}. */
    public static final String PICTURE = GameScreens.PICTURE;
    /** The key that shows the players of a match, also in the games of plugins. */
    static final String LIST = "engine.players", CHAT = "engine.chat", TEAM_CHAT = "team chat";
    /** The names of what can be chosen without a mouse, and Tab with Shift. */
    private static final String ROW = "row ", BOX = "box ";
    public static final String BACK_TAB = "key.tab.back";
    private static final float NOTICE_SECONDS = 12, COPIED_SECONDS = 2;
    /** The name of the level at the start of a match, and the keys for who does not know them yet. */
    private static final float INTRO_SECONDS = 4, TIPS_SECONDS = 25;
    /** What fills the ten icons, as in Minecraft. */
    private static final float FULL_ARMOR = 20;

    /** The translations that come with the engine and the demo. More can be added as files in {@code blockgine/lang}. */
    /** What is said by its name, so that its translations are looked for. */
    static final List<String> SAID;
    static final List<String> LANGUAGES = List.of("de", "es", "fr", "ja", "pt_br", "zh_cn");

    /** What the platform says with {@link #noRays} when this computer cannot trace them. */
    public static final String RAYS_OF_VULKAN = "For ray tracing, choose Vulkan in the video settings", RAYS_WITHOUT_VULKAN = "No ray tracing: Minecraft could not start with Vulkan",
            RAYS_OF_CARD = "No ray tracing: the card or its driver cannot do it";
    private static final String FAILED = "The match had an error and was closed. With Save a report, in the options, you can tell what happened";

    static {
        SAID = List.of(RAYS_OF_VULKAN, RAYS_WITHOUT_VULKAN, RAYS_OF_CARD, FAILED, TcpConnection.WRONG_SECRET, TcpConnection.OTHER_GAME, TcpConnection.NOBODY, TcpConnection.IMPOSTOR, TcpConnection.SILENT, TcpConnection.NOT_OPEN,
                TcpConnection.NO_PLACE, TcpConnection.NO_WAY);
    }

    /** What the player chose. No language means the one of Minecraft. */
    private static final class Settings implements Cloneable {
        String language;
        boolean rayTracing;
        /** From 0 to 4, in quarters of the full volume. Only old files have nothing better: see {@link Comfort#general}. */
        int volume = 4;
        /** From 0, the fastest, to 2. */
        int rayQuality = 2;
        boolean noMap;
        /** The last level open in the editor, in the first game. */
        String level;
        /** The same for the other games, by id. */
        Map<String, String> levels = new TreeMap<>();
        /** The game on screen in the menu. */
        String game;
        /** The kind of hero that was chosen the last time, by its name. */
        String hero;
        /** The {@link Difficulty#id} that was chosen the last time in the menu, or null for normal. */
        String difficulty;
        DepthsSteps.State steps = new DepthsSteps.State();
        /** How far each tutorial of {@link DepthsTutorials} went, by its id. */
        Map<String, DepthsSteps.State> tutorials = new TreeMap<>();
        Comfort comfort = new Comfort();

        /** What another thread can write. */
        Settings copy() {
            try {
                Settings copy = (Settings) clone();
                copy.levels = new TreeMap<>(levels);
                copy.comfort = comfort.copy();
                copy.steps = steps.copy();
                copy.tutorials = new TreeMap<>();
                tutorials.forEach((course, state) -> copy.tutorials.put(course, state.copy()));
                // For an older version of the engine.
                copy.volume = Math.round(comfort.general / 25f);
                return copy;
            } catch (CloneNotSupportedException e) {
                throw new AssertionError(e);
            }
        }
    }

    /** The game with the levels of the player, one after another. */
    static final class Run {
        /** The last one played. */
        String level;
        /** The game of each level, finished or not. */
        Map<String, Progress> games = new TreeMap<>();
        /** Seconds of the fastest time in each level. */
        Map<String, Float> best = new TreeMap<>();
        /** The fewest falls in those where the time is always the same. */
        Map<String, Integer> fewest = new TreeMap<>(), fewestEasy = new TreeMap<>(), fewestHard = new TreeMap<>();
        /** The same on easy and on hard. */
        Map<String, Float> easy = new TreeMap<>(), hard = new TreeMap<>();

        /** What another thread can write while the game goes on. The games are never changed once they are here. */
        Run copy() {
            Run copy = new Run();
            copy.level = level;
            copy.games.putAll(games);
            copy.best.putAll(best);
            copy.fewest.putAll(fewest);
            copy.fewestEasy.putAll(fewestEasy);
            copy.fewestHard.putAll(fewestHard);
            copy.easy.putAll(easy);
            copy.hard.putAll(hard);
            return copy;
        }

        private Map<String, Float> times(Difficulty on) {
            return on == Difficulty.EASY ? easy : on == Difficulty.HARD ? hard : best;
        }

        private Map<String, Integer> falls(Difficulty on) {
            return on == Difficulty.EASY ? fewestEasy : on == Difficulty.HARD ? fewestHard : fewest;
        }

        float best(String name, Difficulty on) {
            Float seconds = times(on) == null ? null : times(on).get(name);
            return seconds == null || !Float.isFinite(seconds) ? 0 : Math.max(0, seconds);
        }
    }

    private static final String RUN = "levels";

    private final Language language;
    private Settings settings = new Settings();
    private boolean canTrace, raysFailed;
    private String noRays = RAYS_OF_CARD;
    /** What the computer is, for a {@link Report}, and what opens a folder on the screen, or null. */
    private Supplier<Map<String, String>> machine = Map::of;
    private Consumer<Path> opener;
    /** What is about to be played, what was the last one that did not begin, and how the last match went. */
    private String trying = "", unborn = "";
    private MatchNotes notes;
    /** The names of everybody who was in a match since the engine opened, so that none gets to a report. */
    private final Set<String> met = new HashSet<>();
    private CompletableFuture<Path> report;
    /** Where the matches of this computer are open to others. Only the tests have another one, because several run at once. */
    int port = DepthsSession.PORT;
    private final AssetDatabase assets;
    /** The sounds of the match, and those of the windows. Each one has its volume. */
    private final AudioOutput audio, windowSounds;
    private Supplier<List<String>> soundNames = List::of, lookNames = List::of;
    /** Whether the editor that is being read opens with the screens of the game. */
    private boolean wantsScreens;
    private Supplier<String> pasted = () -> null;
    private Consumer<String> copied;
    private final Things things;
    private final SaveStore saves;
    private final AssetCache cache;
    private final String playerName;
    private final Runnable exit;
    /** The windows go over the HUD and the title, and are always the ones of the engine: a game cannot take the way out. */
    private final UiView menu, windows;
    private final GameScreens screens;
    /** The ones that come with the engine. */
    private final GameScreens.Screen normalHud, normalTitle;
    private GameScreens.Screen hud;
    /** The title of the game that the player opened, or null. */
    private GameScreens.Screen title;
    private Set<String> pictures = Set.of();
    /** What is wrong with the HUD of the game, and for how long the match still says so. */
    private String problem = "";
    private float noticeSeconds;
    /** What the match on screen is called. */
    private String matchName = NAME;
    public final InputMap input = new InputMap();
    private DepthsSession session;
    private DepthsView view;
    /** The view of the match while another thread makes it. */
    private CompletableFuture<Prepared> loading;
    /** What the match on screen shows of its game. */
    private GameScreens.Dress dress;
    /** The words of the game in the list of levels or with its title, to have them back after a match. */
    private Language.Words listed = Language.Words.NONE;
    private record Prepared(DepthsView view, GameScreens.Dress dress) {}

    /** The match that another thread is starting, and what to do then. */
    private CompletableFuture<DepthsSession> starting;
    private Runnable then = () -> {};
    /** The editor that another thread is opening, or the work with the files of a game. It gives what is left to do here. */
    private CompletableFuture<Runnable> opening;
    /** Asked in each frame for something new to draw, until the platform says that all of it is on the graphics card. Null without one. */
    private Predicate<RenderView> ready;
    /** What is drawn now. */
    private RenderView drawn;
    /** How far a loading screen is, from 0 to 1, and the seconds that it has been there. */
    private float loaded, loadingSeconds;
    /** What happened before there was a view to show it, such as the message of the start. */
    private final List<GameEvent> early = new ArrayList<>();
    private EditorView editor;
    /** Whether the editor waits for the file of its game. */
    private boolean sharing;
    private DepthsEditor project;
    private final Path folder;
    /** Longer names are written smaller when a level begins. */
    private static final int INTRO_LETTERS = 14;
    private DepthsBot bot;
    /** Holds the controls in a level of the included game, which has more to do than the bot can. It has the bot inside. */
    private StoryBot hands;
    /** The map on screen and the rooms that it is of. */
    private MiniMap map;
    /** What the goal of the level shows, once the level is known. */
    private QuestPanel quest;
    private Rooms mapped;
    private boolean paused, saved, remote, inputWaits;
    /** What the player chose for a level that has not begun. */
    private Difficulty picked;
    private String pickedFor;
    /** {@link Difficulty#allowed} of the levels in the list, as they are read. */
    private final Map<String, CompletableFuture<List<Difficulty>>> limits = new HashMap<>();
    private List<String> mine = List.of();
    private Run run = new Run();
    private int chosen;
    private boolean choosing;
    private final Projects projects;
    /** The games of the player, while the menu shows them. */
    private List<Projects.Game> games = List.of();
    /** The chosen one before the list was read. */
    private Projects.Game current;
    /** The game that comes with the engine while its levels are on screen or played, or null. */
    private Projects.Game story;
    private boolean browsing, naming, sureToDelete;
    private String gameName = "";
    private final List<MenuList.Row> gameRows = new ArrayList<>();
    /** Whether the game on screen in the list has a title of its own. */
    private boolean hasTitle;
    /** What the plugins hear. */
    private final EventBus events = new EventBus();
    private final PluginFolder plugins;
    private List<PluginFolder.Entry> pluginList = List.of();
    private boolean showingPlugins;
    private int pluginAt;
    /** The games that the plugins bring. */
    final PluginGames plugged;
    private boolean showingPlugged;
    /** True from the start of a match until it is won or left. */
    private boolean announced;
    /** Whether the view of this match has already been on screen. */
    private boolean entered;
    /** The level of the player that is on screen, or null. */
    private String playing;
    /** What the level on screen is called, or null in Crystal Depths, which has depths. */
    private String levelName;
    final Arrows arrows = new Arrows();
    private static final String STUCK = "Stuck here? The difficulty can be lowered in the pause";
    /** What the player wrote in the window of a new game, and the one of the match on screen, or null when it is not from one. */
    private String seed = "";
    private Long playedSeed;
    private boolean beginning;
    private String address = "", token = "";
    /** What the menu and the pause say. */
    String message = "";
    /** Opens the matches of this computer until the player asks for another one or closes the engine. It is never written in a file nor in the log. */
    private Secret secret = Secret.random();
    /** Who this player is for the hosts. Read the first time that it is needed. */
    private PlayerKey me;
    /** Where the last join went. */
    private String joinedAt = "";
    /** What the points of the teams have no room for in the corner. */
    private boolean statusHidden, nameHidden;
    /** With large letters a long message comes as far as the box of the keys. */
    private boolean tipsHidden;
    /** What the message of this frame takes, or null. It is measured once, because it is translated for it. */
    private UiView.Rect words;
    private Invitation joinedWith;
    /** Goes back to the match that was lost, or null. */
    private Returning returning;
    private Consumer<String> clipboard = text -> {};
    private float copiedSeconds;
    private float mouseX, mouseY, width = 1, height = 1;
    /** Where the mouse was the last time that it moved. The pointer is somewhere else while the player has a gamepad or goes through a window with the keys. */
    private float realX, realY;
    private final Controls controls;
    final SettingsWindow settingsWindow;
    final TypingWindow typing;
    private final Sight sight = new Sight();
    /** Whether an option changed that is not on the disk. */
    private boolean unsaved;
    private Pad pad = state -> false;
    private final PadInput pads = new PadInput();
    final Focus focus = new Focus();
    /** How far the right stick scrolled, in parts of a step, and the seconds that the aim is still seen. */
    private float turned, aimed;
    /** A step that waits for the list to show its next row. */
    private int onward;
    /** Where a gamepad aims, from the hero to the right and down. */
    private float aimX, aimY = 1;
    private UnaryOperator<String> keyNames = input -> null;
    private BiConsumer<String, String> boxes = this::fill;
    /** The size of the interface in the options of Minecraft, or 0 for the largest. */
    private int guiScale;
    /** The windows that need no list, and whether the volume follows the pointer. */
    private boolean joining, options, sliding;
    /** The message that was already seen, and for how long more it is. */
    private String said = "";
    private final CutsceneOverlay overlay = new CutsceneOverlay();
    private float saidSeconds;
    private final MenuList list = new MenuList();
    final ItemScreens items;
    final HeroScreens heroes;
    final Company company;
    private final Collection collection;

    public DepthsApp(AssetDatabase assets, AudioOutput audio, Path folder, String playerName, String systemLanguage, Runnable exit) {
        this(assets, audio, folder, playerName, systemLanguage, exit, new Things());
    }

    /** {@code things} has the models of the Minecraft around the game, and is closed with it. */
    public DepthsApp(AssetDatabase assets, AudioOutput audio, Path folder, String playerName, String systemLanguage, Runnable exit, Things things) {
        this.assets = assets;
        this.things = things;
        this.folder = folder;
        this.audio = new AudioOutput() {
            @Override
            public void play(String name, float volume, float pitch, float pan) {
                float loud = settings.comfort.loud(name);
                if (loud > 0) audio.play(name, volume * loud, pitch, pan);
            }

            @Override
            public void stop() {
                audio.stop();
            }
        };
        windowSounds = (name, volume, pitch, pan) -> {
            float loud = settings.comfort.windowsLoud();
            if (loud > 0) audio.play(name, volume * loud, pitch, pan);
        };
        this.playerName = playerName;
        this.exit = exit;
        Troubles.listen();
        saves = things.saves(folder.resolve("saves"));
        cache = new AssetCache(folder.resolve("cache"));
        Progress last = saves.load(SLOT, Progress.class);
        saved = last != null;
        collection = new Collection(saves);
        if (saved) collection.share(last);
        language = new Language().addShipped(Language.class, "/blockgine/lang", LANGUAGES).addShipped(DepthsAssets.class, "/crystal-depths/lang", LANGUAGES).addShipped(DepthsAssets.class, DepthsTutorials.LANG, LANGUAGES).addFolder(folder.resolve("lang"));
        Settings loaded = saves.load("settings", Settings.class);
        if (loaded != null) settings = loaded;
        if (settings.levels == null) settings.levels = new TreeMap<>();
        if (settings.comfort == null) settings.comfort = new Comfort();
        settings.steps = settings.steps == null ? new DepthsSteps.State() : settings.steps.checked();
        if (settings.tutorials == null) settings.tutorials = new TreeMap<>();
        settings.tutorials.entrySet().removeIf(entry -> entry.getValue() == null || !DepthsTutorials.STEPS.containsKey(entry.getKey()));
        settings.tutorials.forEach((course, state) -> state.checked(DepthsTutorials.STEPS.get(course).size()));
        afterSteps();
        settings.comfort.checked(settings.volume);
        settings.rayQuality = Math.clamp(settings.rayQuality, 0, 2);
        language.use(settings.language == null ? systemLanguage : settings.language);
        items = new ItemScreens(language, this::stats, collection, this::context, things, () -> session == null ? 0 : session.client().player(), this::ownSkin, this::sound, saves);
        items.talk.level = items.tasks.level = () -> session == null ? null : session.level();
        items.teams.client = this::client;
        items.teams.goal = this::goal;
        items.teams.sight = sight;
        items.teams.leave = () -> action("leave");
        items.teams.again = () -> action("retry");
        items.teams.next = () -> action("next");
        items.teams.canAgain = () -> session != null && !remote;
        items.teams.canNext = this::canGoOn;
        items.talk.face = (painter, entity, x, y, w, h) -> view != null && view.face(painter, entity, x, y, w, h);
        heroes = new HeroScreens(language, this::stats, items.bag, items.texts);
        company = new Company(language, things, this::sound);
        plugins = new PluginFolder(folder.resolve("plugins"), saves, new PluginHost(assets, events));
        plugged = new PluginGames(assets, this.audio, folder.resolve("saves"), playerName, events, things);
        pluginAction(plugins::scan);
        controls = new Controls(saves);
        typing = new TypingWindow(language);
        controls.apply(bind(input), Controls.OWN);
        input.names(this::named);
        items.input(input);
        items.write(() -> {
            if (input.pad()) typing.open(items.search(), CollectionWindow.MAX_SEARCH, items::search);
        });
        plugged.prepares = (keys, game) -> {
            controls.apply(keys, game);
            keys.names(this::named);
            keys.pad(input.pad());
            keys.toggles(LIST, settings.comfort.listStays);
        };
        settingsWindow = new SettingsWindow(language, this::input, () -> controls.keep(input(), plugged.match() != null ? plugged.match().entry().id() : Controls.OWN));
        typing.board.sounds = settingsWindow.board.sounds = this::sound;
        projects = new Projects(folder, CrystalDepthsGame.VERSION, () -> tr("My game"));
        Bindings bindings = bindings();
        menu = screen("ui/menu.editorgui.json", bindings);
        windows = screen("ui/windows.editorgui.json", bindings);
        screens = new GameScreens(bindings, language);
        hud = normalHud = screens.shipped(assets, GameScreens.Kind.HUD);
        normalTitle = screens.shipped(assets, GameScreens.Kind.TITLE);
        comfort();
        unsaved = false;
    }

    /**
     * What the keys and the buttons do before the player chooses others. A new action only has to be here to be in the window of the controls, and in
     * {@code {key.<name>}} of a HUD. The ones behind of the gamepads that have them are free in a match.
     */
    static InputMap bind(InputMap input) {
        input.bind("game", "left", "key.a", "key.left", "stick.left").bind("game", "right", "key.d", "key.right", "stick.right").bind("game", "up", "key.w", "key.up", "stick.up")
                .bind("game", "down", "key.s", "key.down", "stick.down").bind("game", "attack", "mouse.left", "pad.rt").bind("game", "spin", "mouse.right", "key.q", "pad.lt").bind("game", "dodge", "key.space", "key.shift", "pad.a")
                .bind("game", "potion", "key.f", "pad.y").bind("game", "interact", "key.e", "pad.x").bind("game", "bag", "key.i", "key.tab", "pad.back")
                .bind("game", "item before", "pad.lb").bind("game", "item after", "pad.rb");
        for (int i = 1; i <= Orders.HANDS; i++) input.bind("game", "item " + i, "key." + i, InputMap.NONE);
        input.bind("game", "turn left", "key.z", "pad.left").bind("game", "turn right", "key.x", "pad.right").bind("game", "zoom", "key.c", "pad.l3")
                .bind("game", "map", "key.m", "pad.down").bind("game", "advancements", "key.l", InputMap.NONE).bind("game", "mark", "key.r", "mouse.middle", "pad.r3")
                // Without one for the gamepad: the pause window has a button to improve, and who swims dives with the one of the dodge.
                .bind("game", "ability2", "key.v", "pad.b").bind("game", "dive", "key.b", InputMap.NONE).bind("game", "improve", "key.u", InputMap.NONE).bind("game", "tasks", "key.j", InputMap.NONE).bind("game", TEAM_CHAT, "key.y", InputMap.NONE).title(TEAM_CHAT, "Chat of the team");
        talk(input);
        jumping(input, false);
        input.bind("bag", "take", "pad.x").bind("bag", "drop", "key.q", "pad.y").bind("bag", "sell", "key.x", "pad.r3");
        input.title("jump", "Jump").title("left", "Move left").title("right", "Move right").title("up", "Move up").title("down", "Move down").title("attack", "Use item").title("spin", "First ability").title("ability2", "Second ability").title("improve", "Choose an improvement").title("dive", "Dive").title("interact", "Open or talk")
                .title("item before", "Item before").title("item after", "Item after").title("map", "Map").title("tasks", "Tasks").title("take", "Use or move at once").title("drop", "Drop one").title("sell", "Sell all");
        return input.group("To move", "left", "right", "up", "down", "dodge", "jump", "dive").group("To fight", "attack", "spin", "ability2", "potion", "interact", "improve").group("Items", "bag", "item before", "item after", "item 1", "item 2", "item 3", "item 4", "item 5", "item 6", "item 7", "item 8", "item 9")
                .group("To look", "turn left", "turn right", "zoom", "map", "tasks", "advancements").group("In the bag", "take", "drop", "sell");
    }

    /** Where the players jump, that has the key that is only another one of the dodge elsewhere. A gamepad has one button for both: see {@link PlayerMotion#step}. */
    static void jumping(InputMap input, boolean on) {
        if (on) input.bind("game", "dodge", "key.shift", "pad.a").bind("game", "jump", "key.space", "pad.a");
        else input.bind("game", "dodge", "key.space", "key.shift", "pad.a").bind("no jump", "jump", "key.space", "pad.a");
    }

    /** What every match with others has, also those of the plugins. With a gamepad the chat has the list of players too. */
    static void talk(InputMap input) {
        input.bind("game", CHAT, "key.t", "key.enter", "pad.up").bind("game", LIST, "key.g", InputMap.NONE).title(CHAT, "Chat").title(LIST, "List of players");
        input.group("Company", CHAT, LIST);
        if (input.actions().contains("mark")) input.group("Company", "mark");
        if (input.actions().contains(TEAM_CHAT)) input.group("Company", TEAM_CHAT);
    }

    private UiView screen(String path, Bindings bindings) {
        LienzoImporter.Result result = LienzoImporter.convert(DepthsAssets.text(assets, path));
        UiDocument document = result.document();
        List<String> problems = document.validate(bindings);
        if (!problems.isEmpty()) throw new IllegalStateException(path + ": " + problems);
        for (String warning : result.warnings()) LOG.log(System.Logger.Level.WARNING, path + ": " + warning);
        return new UiView(document, bindings, language);
    }

    private float stat(String name, float fallback) {
        return session == null ? fallback : session.client().stats().getOrDefault(name, fallback);
    }

    /** Won or lost. */
    private boolean over() {
        return stat("won", 0) > 0 || stat("lost", 0) > 0 || stat("winner", -1) >= 0;
    }

    /** Whether it is a match of one team against another, whose end has a window of its own. */
    private boolean teams() {
        return stat("teams", 0) > 0;
    }

    /** Whom the hero aims at: the enemies, and the rivals that are up. */
    private boolean target(EntityState e) {
        return DepthsBot.enemy(e) || teams() && Look.of(e.type()) != null && e.health() > 0 && Sides.team(stats(), e.id()) != (int) stat("team", 0);
    }

    /** What there is on screen of the teams, or null. */
    private ContestPanel contest() {
        return teams() && quest() != null ? quest().contest : null;
    }

    /** The own team, or the rival that has the most points. Null without teams. */
    private Sides.Side side(boolean rival) {
        Sides.Side best = null;
        if (contest() != null) for (Sides.Side side : contest().sides) {
            if ((side.number() == (int) stat("team", 0)) == rival) continue;
            if (best == null || stat("points" + side.number(), 0) > stat("points" + best.number(), 0)) best = side;
        }
        return best;
    }

    private String side(boolean rival, boolean name) {
        Sides.Side side = side(rival);
        return side == null ? "" : name ? side.shown(language) : side.letter();
    }

    private String points(boolean rival) {
        Sides.Side side = side(rival);
        return side == null ? "" : "" + (int) stat("points" + side.number(), 0);
    }

    /** How much of what it needs the own team has. */
    private float teamPart() {
        return stat("pointsOf", 0) > 0 ? Math.clamp(stat("points" + (int) stat("team", 0), 0) / stat("pointsOf", 0), 0, 1) : 0;
    }

    /** The end that the design of a game and the windows of the engine show. */
    private boolean ended(String how) {
        return stat(how, 0) > 0 && !closed() && !teams();
    }

    private Goal goal() {
        return session == null ? null : session.goal();
    }

    private int lives() {
        return goal() == null ? 0 : goal().lives();
    }

    /** This end of the match on screen, whoever made its game, or null. */
    private GameClient client() {
        return session != null ? session.client() : plugged.match() != null ? plugged.match().client() : null;
    }

    private boolean closed() {
        return client() != null && client().phase() == GameClient.Phase.CLOSED;
    }

    Bindings bindings() {
        Bindings keys = new Bindings();
        // The names of the actions may have spaces, and those of the data may not.
        for (String action : input.actions()) keys.text(GameScreens.KEY + action.replace(' ', '_'), () -> input.label(action));
        heroes.bind(keys, () -> session != null && view != null && !paused && !closed() && !over() && !items.isOpen() && !watching(), this::listed, this::client,
                () -> input.pad() && input.pads("improve").isEmpty() ? named("pad.start") : input.label("improve"));
        return keys.number("player.health", () -> stat("health", 100) / stat("maxHealth", 100)).number("player.mana", () -> stat("mana", 100) / stat("maxMana", 100))
                .text("player.healthText", () -> (int) Math.ceil(stat("health", 100)) + " / " + (int) stat("maxHealth", 100) + (stat("guard", 0) > 0 ? " +" + (int) Math.ceil(stat("guard", 0)) : ""))
                .text("player.weapon", this::inHand).text("player.armor", () -> "" + items.bag.armor()).number("player.armorBar", () -> items.bag.armor() / FULL_ARMOR).flag("player.armored", () -> items.bag.armor() > 0)
                .text("player.manaText", () -> "" + (int) stat("mana", 100)).text("energy.name", () -> items.texts.energy()).text("coins.name", () -> items.texts.coins())
                .text("player.coins", () -> "" + (int) stat("coins", 0)).text("player.potions", () -> "" + (int) stat("potions", 0))
                .text("player.respawn", () -> "" + (int) Math.ceil(stat("respawn", 0))).flag("player.fallen", () -> stat("respawn", 0) > 0 && !closed() && !over() && !listed()).text("fallen.help", this::fallenHelp)
                .text("boss.name", this::bossName).number("boss.health", () -> stat("boss", 0)).flag("boss.visible", () -> stat("boss", -1) >= 0 && !listed()).flag("boss.away", () -> stat("boss", -1) < 0 && !nameHidden).number("game.intro", () -> view == null || over() || listed() ? 0 : Math.clamp(INTRO_SECONDS - view.time(), 0, 1)).flag("tips.visible", this::tips).flag("match.ours", () -> session != null).flag("feats.on", () -> session != null && items.texts.rules.advancements).flag("feats.off", () -> session != null && !items.texts.rules.advancements)
                .flag("collection.on", () -> session != null && items.texts.rules.collection).flag("collection.off", () -> session != null && !items.texts.rules.collection)
                .flag("chest.near", () -> stat("talk", 0) == 0 && (stat("chest", 0) > 0 || stat("use", 0) > 0 || stat("shrine", 0) > 0 || stat("trader", 0) > 0 || stat("table", 0) > 0 || stat("help", 0) > 0 || stat("speaker", 0) > 0)).text("hint.text", this::hint)
                .text("game.depth", this::depthName).flag("depth.short", () -> trying() == null && depthName().length() <= INTRO_LETTERS).flag("depth.long", () -> trying() == null && depthName().length() > INTRO_LETTERS).text("run.text", this::run).text("game.theme", () -> theme() == null || levelName != null ? "" : items.texts.theme(theme())).text("run.seed", () -> tr("Seed: {0}", playedSeed)).flag("run.seeded", () -> playedSeed != null)
                .flag("menu.new", () -> beginning && inMenu()).number("player.dodge", () -> 1 - stat("dodgeRest", 0) / PlayerMotion.DODGE_REST)
                .flag("game.next", this::canGoOn).text("game.title", () -> session == null ? gameTitle() : matchName).text("menu.title", () -> choosing ? gameTitle() : NAME)
                .flag("window.won", () -> ended("won") && !hud.view().offers("leave")).flag("window.lost", () -> ended("lost") && !hud.view().offers("leave"))
                .flag("title.message", () -> onTitle() && saidSeconds > 0).flag("title.back", () -> onTitle() && !title.view().offers("back"))
                .flag("title.saved", () -> resumed(chosenLevel()) != null).text("title.play", () -> resumed(chosenLevel()) != null ? tr("Continue") : tr("Play"))
                .text("mine.open", () -> hasTitle ? tr("Play") : tr("Levels"))
                .text("next.text", () -> playing != null ? tr("Next level") : tr("Next depth"))
                .flag("menu.main", () -> !choosing()).flag("menu.coop", () -> joining).flag("menu.options", () -> options && inMenu()).flag("pause.options", () -> options && paused && !closed() && !over())
                .flag("menu.games", () -> browsing && !choosing && !naming).flag("menu.naming", this::naming).flag("mine.extra", () -> !game().id().equals(Projects.FIRST)).flag("mine.first", () -> game().id().equals(Projects.FIRST))
                .flag("menu.plugins", () -> showingPlugins).text("plugins.text", this::pluginsButton).flag("plugins.new", () -> waitingPlugins() > 0)
                .text("plugin.wants", this::wants).text("plugin.warning", () -> tr("NOT contained: it can do anything on this computer that a program can, such as reading or deleting your files. Accept it only if you trust who made it."))
                .text("plugin.limits", () -> tr("Contained: it cannot open your files, use the internet, start programs or touch Minecraft. It only gets what it asks for here and a folder for its saves. It can still slow down or close the game.")).flag("plugin.contained", () -> runs(true)).flag("plugin.free", () -> runs(false))
                .flag("plugin.accept", () -> plugin() != null && plugin().canAccept()).flag("plugin.off", () -> plugin() != null && plugin().accepted()).flag("plugin.none", () -> plugin() == null || !plugin().canAccept() && !plugin().accepted())
                .flag("plugged.some", () -> plugged.count() > 0).flag("menu.plugged", () -> showingPlugged).flag("plugged.on", () -> plugged.match() != null)
                .text("pause.text", () -> plugged.match() != null ? tr("The match goes on while you rest.") : session != null && session.alone() ? tr("The dungeon waits for you.") : tr("The dungeon keeps moving while you rest."))
                .flag("menu.levels", () -> choosing).text("level.name", () -> tr(chosenLevel())).flag("level.story", () -> story != null).flag("level.mine", () -> story == null).text("levels.title", () -> story != null ? gameTitle() : tr("My levels")).text("levels.hint", () -> story != null ? tr("An adventure made with the scene editor") : game().name()).text("level.info", () -> levelInfo(chosen))
                .flag("level.saved", () -> choosing && resumed(chosenLevel()) != null).flag("level.unsaved", () -> choosing && resumed(chosenLevel()) == null)
                .flag("message.visible", () -> view != null && (noticeSeconds > 0 || !paused && !over() && !view.message().isEmpty()) && !listed()).text("message.text", () -> view == null ? "" : noticeSeconds > 0 ? problem : said(view.message()))
                .text("game.objective", this::objective).flag("game.won", () -> ended("won"))
                .text("victory.text", this::cleared).text("victory.title", () -> goal() != null && (goal().winsBySignal() || goal().special()) ? tr("Level complete") : tr("The crystal is yours"))
                .flag("game.lost", () -> ended("lost")).flag("game.retry", () -> ended("lost") && !remote).text("lost.text", this::defeat)
                .flag("lost.easier", () -> easier() != null).text("easier.text", () -> easier() == null ? "" : tr("Try again on {0}", tr(easier().title)))
                .text("difficulty.text", () -> named(session != null ? session.difficulty() : next())).flag("difficulty.free", () -> session != null ? session.difficulties().size() > 1 : beginning || limits(chosenLevel()).size() > 1)
                .flag("difficulty.fixed", () -> session != null ? session.difficulties().size() < 2 : !beginning && limits(chosenLevel()).size() < 2)
                .flag("difficulty.set", () -> session != null && session.difficulties().size() < 2).text("stuck.text", () -> tr(STUCK))
                .flag("stuck.offered", () -> session != null && stat("stuck", 0) > 0 && session.difficulties().size() > 1 && !paused && !closed() && !over() && !listed())
                .flag("lives.visible", () -> lives() > 0 && stat("falls", -1) >= 0 && !closed()).text("lives.text", () -> tr("Lives left: {0}", Math.max(0, lives() - (int) stat("falls", 0))))
                .flag("teams.on", this::teams).text("teams.points", () -> contest() != null ? contest().points(stats()) : "").text("teams.time", () -> contest() != null ? contest().time(stats()) : "")
                .text("teams.news", () -> contest() != null ? contest().news(stats()) : "").text("team.name", () -> side(false, true)).text("team.letter", () -> side(false, false)).text("team.points", () -> points(false)).number("team.part", this::teamPart).text("rival.name", () -> side(true, true)).text("rival.letter", () -> side(true, false)).text("rival.points", () -> points(true))
                .flag("tasks.any", () -> plugged.match() == null && items.tasks.any()).flag("tasks.none", () -> plugged.match() == null && !items.tasks.any()).flag("menu.paused", () -> paused && !options && !closed() && !over()).text("menu.message", () -> message).flag("menu.said", () -> saidSeconds > 0).flag("pause.said", () -> paused && !options && saidSeconds > 0).flag("save.exists", () -> saved).flag("save.none", () -> !saved)
                .flag("net.closed", this::closed).text("net.reason", this::whyClosed)
                .text("net.status", this::netStatus).flag("invite.open", () -> invitation() != null).text("invite.text", () -> invitation() == null ? "" : invitation().text())
                .text("invite.copy", () -> copiedSeconds > 0 ? tr("Copied") : tr("Copy invitation"))
                .text("language.name", () -> language.name(language.code())).text("language.label", () -> tr("Language: {0}", language.name(language.code()))).text("app.version", () -> NAME + CrystalDepthsGame.VERSION.substring(CrystalDepthsGame.VERSION.indexOf(' '))).flag("rays.on", this::rayTracing)
                .flag("rays.off", () -> canTrace && !raysFailed && !settings.rayTracing).flag("rays.missing", () -> !canTrace).text("rays.why", () -> tr(noRays)).flag("rays.failed", () -> canTrace && raysFailed)
                .text("sound.text", () -> settings.comfort.general == 0 ? tr("Sound: off") : tr("Sound: {0}%", settings.comfort.general)).number("sound.level", this::volume).text("rays.quality", this::quality);
    }

    private String inHand() {
        Ware held = items.bag.ware(items.bag.held());
        return held == null ? tr("Empty hand") : items.texts.name(held);
    }

    /** Names of the items in the language of the player, by id such as {@code minecraft:diamond_sword}. Null for those that it does not know. */
    public void itemNames(UnaryOperator<String> names) {
        items.texts.names = names;
    }

    /** The names of the sounds of Minecraft, for the editor. They are asked for when it opens. */
    public void soundNames(Supplier<List<String>> names) {
        soundNames = names;
    }

    /** The pictures of the interface and the textures of the blocks of Minecraft, as {@code gui:} and {@code block:} with their name, for the editor. They are asked for when somebody chooses one. */
    public void lookNames(Supplier<List<String>> names) {
        lookNames = names;
    }

    /** The clipboard of the computer, for the scripts of the editor. */
    public void clipboard(Supplier<String> read, Consumer<String> write) {
        pasted = read;
        copied = write;
        typing.pasted = read;
    }

    /** One of the interface. */
    private void sound(String name) {
        windowSounds.play(name, 1, 1, 0);
    }

    /** What the player chose with the <i>Sound</i> button, from 0 to 1. */
    public float volume() {
        return settings.comfort.general / 100f;
    }

    /** How loud the music is, under the slider of Minecraft. */
    public float musicVolume() {
        return settings.comfort.musicLoud();
    }

    /** The music of Minecraft for what is on screen. */
    public String music() {
        if (plugged.match() != null) return "minecraft:music.game";
        if (session != null) return stat("boss", -1) > 0 ? "minecraft:music.dragon" : "minecraft:" + (theme() == null ? "music.overworld.dripstone_caves" : theme().music);
        return editor != null ? "minecraft:music.creative" : "minecraft:music.menu";
    }

    /** Of the level on screen, or null. */
    private Theme theme() {
        return view == null ? null : view.theme;
    }

    /** Whether there is something to play after this victory. The host of a co-op match has to open it again. */
    private boolean canGoOn() {
        return stat("won", 0) > 0 && !closed() && !remote && editor == null && session.port() == 0 && (playing == null || following(playing) != null);
    }

    private String netStatus() {
        return statusHidden ? "" : status();
    }

    /** The points of the teams are in the middle of the top: what is long in the corner is not read through them, and the messages begin under them. */
    private void makeRoom(UiPainter painter) {
        ContestPanel contest = contest() == null || over() || listed() ? null : contest();
        UiView.Rect points = contest == null ? null : contest.place(painter, session.client().stats(), width, pixel(), letters());
        // The list says it too.
        statusHidden = listed() || points != null && meets(painter, "Net", status(), points);
        nameHidden = points != null && meets(painter, "Depth", depthName(), contest.placeOfNews(painter, session.client().stats(), width, pixel(), letters()));
        hud.view().lower("Message", points == null ? 0 : points.y() + points.height() + pixel());
        words = message(painter);
        UiView.Rect tips = hud.view().box("Skills");
        tipsHidden = tips != null && reaches(tips.x(), tips.y());
    }

    private boolean meets(UiPainter painter, String name, String text, UiView.Rect other) {
        UiView.Rect box = hud.view().box(name);
        return box != null && other != null && box.x() + painter.textWidth(text, 10 * letters(), false) + 4 * letters() > other.x() && box.y() < other.y() + other.height() && other.y() < box.y() + box.height();
    }

    private String status() {
        if (!inMatch()) return "";
        return invitation() != null ? tr("{0} to invite", input.pad() ? named("pad.start") : "Esc") : (session != null ? remote : plugged.remote()) ? tr("Playing on {0}", joinedAt) : "";
    }

    /** What others need to join the match on screen, or null. */
    private Invitation invitation() {
        return session != null ? session.invitation() : plugged.match() != null ? plugged.match().invitation() : null;
    }

    /** Where the invitation is copied to. */
    public void clipboard(Consumer<String> clipboard) {
        this.clipboard = clipboard;
    }

    private String quality() {
        return settings.rayQuality == 0 ? tr("Ray quality: Low") : settings.rayQuality == 1 ? tr("Ray quality: Medium") : tr("Ray quality: High");
    }

    // ---- Plugins ----

    /** The one on screen, or null. */
    private PluginFolder.Entry plugin() {
        return pluginAt < pluginList.size() ? pluginList.get(pluginAt) : null;
    }

    /** Those of the folder, as the last look at it found them. */
    public List<PluginFolder.Entry> plugins() {
        return plugins.entries();
    }

    private long waitingPlugins() {
        return pluginList.stream().filter(entry -> entry.state() == PluginFolder.State.WAITING).count();
    }

    private String pluginsButton() {
        long waiting = waitingPlugins();
        return waiting == 0 ? tr("Plugins") : tr("Plugins: {0} new", waiting);
    }

    private String state(PluginFolder.Entry plugin) {
        String state = switch (plugin.state()) {
            case WAITING -> tr("Waiting for your answer");
            case ON -> tr("It is on");
            case OFF -> tr("Turned off");
            case FAILED -> tr("It does not work");
        };
        return plugin.reason().isEmpty() ? state : state + "  -  " + language.sentence(plugin.reason());
    }

    /** What the chosen plugin asks for. */
    private String wants() {
        if (plugin() == null) return tr("There are no plugins") + ". " + tr("Put their jars in the folder blockgine/plugins");
        if (plugin().manifest() == null) return "";
        List<String> wanted = plugin().manifest().permissions().stream().distinct().map(permission -> switch (permission) {
            case IMPORTERS -> tr("To read more kinds of model files");
            case EVENTS -> tr("To know what happens in the matches");
            case GAMES -> tr("To add games of its own to the menu");
            case READ_ASSETS -> tr("To read the files of the game");
            case COMPONENTS -> tr("To add components and objects to the editor");
            case FULL_ACCESS -> tr("To do whatever a program can");
        }).toList();
        // There is room for six lines, and each one says that it is something asked for.
        return (wanted.size() > 5 ? "" : tr("What it asks for:") + "\n") + (wanted.isEmpty() ? tr("Nothing") : String.join("\n", wanted));
    }

    /** Whether the chosen one is a plugin that can run, contained or not. */
    private boolean runs(boolean contained) {
        return plugin() != null && plugin().runs() && plugin().manifest().contained() == contained;
    }

    /** Says the name of one that did not end, whatever was on screen. */
    private void tellStopped() {
        PluginFolder.Entry stopped = plugins.stopped();
        if (stopped == null) return;
        message = stopped.manifest().name() + ": " + language.sentence(stopped.reason());
        pluginList = plugins.entries();
        if (editor != null) editor.message(message);
    }

    /** Only in the menu, where no level is open: what is there would keep the old ones. */
    private void pluginAction(Runnable action) {
        if (!inMenu()) return;
        try {
            action.run();
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "The answers about the plugins failed", e);
            message = tr("The answer about the plugin could not be saved");
        }
        pluginList = plugins.entries();
        pluginAt = Math.clamp(pluginAt, 0, Math.max(0, pluginList.size() - 1));
        plugged.refresh();
    }

    // ---- The games of the plugins ----

    private String pluggedInfo(PluginMatch.Entry entry, int at) {
        // The version too, because the others need the same one.
        String plugin = pluginList.stream().filter(one -> one.state() == PluginFolder.State.ON && entry.id().startsWith(one.manifest().id() + ":"))
                .map(one -> one.manifest().name() + " " + one.manifest().version()).findFirst().orElse("");
        return tr("Game {0} of {1}", at + 1, plugged.count()) + "  -  " + tr("Plugin: {0}", plugin);
    }

    private void pluggedAction(String action) throws IOException {
        if (!inMenu() || plugged.count() == 0) return;
        switch (action) {
            case "plugged" -> showingPlugged = true;
            case "plugged back" -> showingPlugged = false;
            case "plugged play" -> hostPlugged(null, 0);
            case "plugged host" -> hostPlugged(InetAddress.getByName("0.0.0.0"), port);
            case "plugged join" -> joinPlugged(false);
            default -> throw new IllegalArgumentException("Unknown action " + action);
        }
    }

    private void hostPlugged(InetAddress bind, int port) throws IOException {
        try {
            trying = "the game of a plugin, " + plugged.chosen().id() + " " + plugged.chosen().version();
            ended();
            plugged.host(bind, port, secret);
            notes = new MatchNotes(trying, bind == null ? MatchNotes.Role.ALONE : MatchNotes.Role.HOST);
            unborn = "";
            company.begin(bind == null ? null : plugged.match().client(), plugged.match()::remove, false);
            pause(false);
        } catch (IllegalStateException e) {
            LOG.log(System.Logger.Level.ERROR, "The game of a plugin did not begin", e);
            unborn = trying;
            message = tr("The game cannot begin: its plugin had an error");
        }
    }

    private void joinPlugged(boolean back) throws IOException {
        TcpConnection connection = connect();
        if (connection == null) return;
        joinedPlugged(connection, back);
    }

    private void joinedPlugged(TcpConnection connection, boolean back) {
        if (back && notes != null && notes.end == null) notes.again();
        else {
            ended();
            notes = new MatchNotes("the game of a plugin of somebody else, " + plugged.chosen().id() + " " + plugged.chosen().version(), MatchNotes.Role.GUEST);
        }
        plugged.join(connection, back);
        company.begin(plugged.match().client(), null, back);
        pause(false);
    }

    /** The match of a plugin, or null. */
    public PluginMatch pluginMatch() {
        return plugged.match();
    }

    /** Runs what draws the scene. It uses code of the plugin when the game is of one, and that may fail in any way. */
    public void guard(Runnable drawing) {
        if (plugged.match() == null) {
            drawing.run();
            return;
        }
        plugged.match().guard(drawing);
        leaveFailed();
    }

    private void leaveFailed() {
        if (plugged.match() == null || !plugged.match().failed()) return;
        if (notes != null) notes.end = "with an error";
        leave();
        message = tr(FAILED);
        tellStopped();
    }

    // ---- The games of the player ----

    Projects.Game game() {
        if (story != null) return story;
        for (Projects.Game game : games) if (game.id().equals(settings.game)) return game;
        // The menu asks in each frame, so it is not read from the disk again.
        if (current == null || !current.id().equals(settings.game)) {
            current = projects.find(settings.game);
            settings.game = current.id();
        }
        return current;
    }

    private void browse() {
        story = null;
        browsing = true;
        naming = sureToDelete = false;
        title = null;
        dressed();
        games = projects.list();
        settings.game = game().id();
        hasTitle = Files.isRegularFile(game().folder().resolve(Projects.TITLE));
        gameRows.clear();
        for (Projects.Game game : games) {
            int levels = DepthsEditor.saved(game.folder()).size();
            gameRows.add(new MenuList.Row(game.id().equals(Projects.FIRST) ? "grass_block" : "crafting_table", game.name(),
                    tr("Game {0} of {1}", gameRows.size() + 1, games.size()) + "  -  " + (levels == 1 ? tr("1 level") : tr("{0} levels", levels)),
                    "blockgine/" + folder.relativize(game.folder()).toString().replace('\\', '/')));
        }
    }

    private void show(Projects.Game game) {
        settings.game = game.id();
        saveSettings();
        browse();
    }

    /** A game that did not exist has no saves, whatever another with its id left. */
    private void added(Projects.Game game) {
        saves.delete(runSlot(game));
        settings.levels.remove(game.id());
        show(game);
    }

    /** The game that comes with the engine, as it came. */
    private void openStory() {
        withFiles(() -> {
            Projects.Game included = Included.open(folder);
            return () -> {
                story = included;
                chooseLevel();
            };
        });
    }

    /** The name of the game on screen. That of the included one has translations. */
    private String gameTitle() {
        return story != null ? tr(story.name()) : game().name();
    }

    /** Makes a game of the player with the files of the included one, and opens it in the editor. */
    private void copyStory() {
        withFiles(() -> {
            Projects.Game copy = projects.copy(Included.open(folder));
            return () -> {
                closeLevels();
                added(copy);
                settings.levels.put(copy.id(), chosenLevel().isEmpty() ? DrownedBell.LEVELS.getFirst() : chosenLevel());
                saveSettings();
                edit();
            };
        });
    }

    /** Leaves the list of levels, and with it the included game. */
    private void closeLevels() {
        choosing = false;
        story = null;
        // The title of the game may be behind it.
        if (title == null) language.game(Map.of());
    }

    /** Writes the texts of a game that have no translation yet to the file of the language in use. */
    private void translate() {
        Projects.Game game = game();
        if (language.code().equals(Language.ENGLISH)) {
            message = tr("Choose the language to translate to with the button of the menu, and come back");
            return;
        }
        withFiles(() -> {
            String file = Projects.LANG + language.code() + ".json";
            int left = GameTexts.write(game.folder().resolve(file), GameTexts.of(game, assets.extensions()), language);
            String where = "blockgine/" + folder.relativize(game.folder().resolve(file)).toString().replace('\\', '/');
            return () -> message = left == 0 ? tr("Every text of the game has its translation in {0}", where) : tr("{0} texts wait for their translation in {1}", left, where);
        });
    }

    private void name() {
        naming = true;
        gameName = game().name();
    }

    private void deleteGame() {
        if (!sureToDelete) {
            sureToDelete = true;
            message = tr("Press Delete again to delete {0}", game().name());
            return;
        }
        Projects.Game game = game();
        withFiles(() -> {
            projects.delete(game);
            return () -> {
                show(projects.find(Projects.FIRST));
                message = tr("{0} is now in the folder blockgine/deleted", game.name());
            };
        });
    }

    /** Works on the thread that writes, after the saves. What it gives, and what went wrong, are for the menu, which waits. */
    private void withFiles(Supplier<Runnable> work) {
        opening = saves.later(() -> {
            try {
                Runnable done = work.get();
                return () -> gameAction(done);
            } catch (RuntimeException e) {
                return () -> gameAction(() -> {
                    throw e;
                });
            }
        });
        if (opening.isDone()) opened();
    }

    /** Whether the disk is still at work for what the player asked. */
    public boolean writing() {
        return opening != null || editor != null && editor.writing();
    }

    /** True while the menu asks for the name of a game. The platform shows a box for it. */
    public boolean naming() {
        return naming && browsing && !choosing && inMenu();
    }

    public String gameName() {
        return gameName;
    }

    public void gameName(String text) {
        gameName = text;
    }

    /** Files that the player dropped on the window: shared games are installed. */
    public void drop(List<Path> files) {
        if (inMatch() || opening != null) return;
        items.close();
        if (editor != null) {
            if (!editor.drop(files)) editor.message(tr("Close the editor to install a game"));
            return;
        }
        closeLevels();
        gameAction(this::browse);
        List<String> installed = new ArrayList<>();
        String wrong = "";
        for (Path file : files) {
            // A drive has no name.
            boolean shared = file.getFileName() != null && file.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(Projects.EXTENSION);
            message = shared ? "" : tr("Only {0} files can be installed", Projects.EXTENSION);
            if (shared) gameAction(() -> {
                added(projects.install(file, checked(new HashMap<>())));
                installed.add(game().name());
            });
            if (wrong.isEmpty()) wrong = message;
        }
        String done = installed.isEmpty() ? "" : tr("Installed {0}", String.join(", ", installed));
        message = wrong + (wrong.isEmpty() || done.isEmpty() ? "" : "  -  ") + done;
    }

    /** What each file of a shared game has to pass. {@code blueprints} keeps those that came, for the levels that need them. */
    private BiConsumer<String, byte[]> checked(Map<String, String> blueprints) {
        SceneSerializer serializer = Level.serializer(assets.extensions());
        Blueprints library = DepthsAssets.blueprints(serializer, blueprints::get);
        return (path, bytes) -> {
            if (path.startsWith("ui/")) {
                screens.check(path, bytes);
                return;
            }
            String text = new String(bytes, StandardCharsets.UTF_8);
            if (path.startsWith(Projects.LANG)) {
                Language.read(text);
                return;
            }
            if (path.equals(DepthsAssets.TASKS)) {
                DepthsAssets.tasks(text);
                return;
            }
            if (path.equals(DepthsAssets.RULES)) {
                DepthsAssets.rules(text);
                return;
            }
            if (path.equals(Projects.ITEMS)) {
                DepthsAssets.readItems(serializer, text);
                return;
            }
            if (path.equals(Projects.FOES)) {
                DepthsAssets.readFoes(serializer, text);
                return;
            }
            if (path.equals(Projects.ABILITIES)) {
                DepthsAssets.readAbilities(serializer, text);
                return;
            }
            if (path.startsWith("blueprints/")) blueprints.put(path.substring(path.indexOf('/') + 1, path.length() - DepthsAssets.BLUEPRINT.length()), text);
            else text = library.play(text);
            serializer.read(text);
        };
    }

    /** Shows what went wrong with a game instead of closing the menu. */
    private void gameAction(Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException e) {
            // The name of the plugin helps more than the name of the level that needs it.
            message = language.sentence(String.valueOf((e.getCause() instanceof UnknownComponentException missing ? missing : e).getMessage()));
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "The files of the game failed", e);
            message = tr("The files of the game could not be read or written");
        }
    }

    private AssetDatabase files(Projects.Game game) {
        return DepthsAssets.open(game.folder(), () -> DepthsAssets.MAIN, assets.extensions());
    }

    private void share() {
        Projects.Game game = game();
        withFiles(() -> {
            AssetDatabase files = files(game);
            // One that lacks a picture would only show it on the other computer.
            for (GameScreens.Kind kind : GameScreens.Kind.values()) screens.read(files, kind);
            // The same with a level that lacks a blueprint, which nobody could install.
            for (String level : DepthsEditor.saved(game.folder())) DepthsAssets.open(game.folder(), () -> level, assets.extensions()).read(DepthsAssets.id("scenes/dungeon.scene.json"));
            Path shared = projects.share(game, models(game), screens::check);
            return () -> {
                message = tr("Saved in the folder blockgine/shared: {0}", shared.getFileName());
                new Steps(game.id()).saw(Guide.SHARED);
            };
        });
    }

    /** The same from the editor, which says how it went. */
    private void shareOpen() {
        message = "";
        sharing = true;
        share();
        told();
    }

    private void told() {
        if (!sharing || opening != null) return;
        sharing = false;
        if (editor != null && !message.isEmpty()) editor.message(message);
        message = "";
    }

    // ---- The first steps in the editor ----

    /** For the editor of one game, whose steps are the first ones or those of a tutorial. */
    private final class Steps implements Guide.Keeper {
        private final String game;

        Steps(String game) {
            this.game = game;
        }

        @Override
        public List<Guide.Step> steps() {
            String course = courseOf(game);
            return course == null ? DepthsSteps.ALL : DepthsTutorials.STEPS.get(course);
        }

        private DepthsSteps.State state() {
            String course = courseOf(game);
            return course == null ? settings.steps : settings.tutorials.get(course);
        }

        @Override
        public List<Guide.Course> courses() {
            return DepthsTutorials.COURSES;
        }

        @Override
        public Guide.Course course() {
            String course = courseOf(game);
            return DepthsTutorials.COURSES.stream().filter(one -> one.id().equals(course)).findFirst().orElse(null);
        }

        @Override
        public boolean here() {
            return game.equals(state().game);
        }

        @Override
        public boolean offer() {
            boolean first = !settings.steps.offered && settings.steps.game == null && courseOf(game) == null;
            if (!settings.steps.offered) {
                settings.steps.offered = true;
                saveSettings();
            }
            return first;
        }

        @Override
        public int at() {
            return state().at;
        }

        @Override
        public boolean open() {
            return state().open;
        }

        @Override
        public void keep(int at, boolean open) {
            state().at = at;
            state().open = open;
            saveSettings();
        }

        @Override
        public void saw(String what) {
            if (here() && state().seen.add(what)) saveSettings();
        }

        @Override
        public boolean seen(String what) {
            return state().seen.contains(what);
        }

        @Override
        public void start() {
            start(null);
        }

        @Override
        public void start(String course) {
            gameAction(() -> startSteps(course));
            if (editor != null && !message.isEmpty()) editor.message(message);
        }
    }

    /** The tutorial that a game is for, or null. */
    private String courseOf(String game) {
        for (var entry : settings.tutorials.entrySet()) if (game != null && game.equals(entry.getValue().game)) return entry.getKey();
        return null;
    }

    /** Whether a game was made for the first steps or for a tutorial. */
    private boolean guided(String game) {
        return game != null && (game.equals(settings.steps.game) || courseOf(game) != null);
    }

    /**
     * Opens the game of the first steps, or with a {@code course} that of a tutorial. Each one is a game of its own, so what the player has made stays
     * as it is, and so does what was made in it before.
     */
    private void startSteps(String course) {
        DepthsSteps.State steps = course == null ? settings.steps : settings.tutorials.computeIfAbsent(course, id -> new DepthsSteps.State());
        int all = course == null ? DepthsSteps.ALL.size() : DepthsTutorials.STEPS.get(course).size();
        String name = course == null ? "First steps" : DepthsTutorials.COURSES.stream().filter(one -> one.id().equals(course)).findFirst().orElseThrow().title();
        Projects.Game game = steps.game == null ? null : projects.find(steps.game);
        message = "";
        if (game == null || !game.id().equals(steps.game)) {
            game = projects.create(tr(name), DepthsAssets.MAIN, Level.serializer().write(Level.first()));
            saves.delete(runSlot(game));
            settings.levels.remove(game.id());
            steps.game = game.id();
            steps.at = 0;
            steps.seen.clear();
        } else if (steps.at >= all) {
            settings.levels.put(game.id(), DepthsEditor.another(game.folder(), Level.serializer().write(Level.first())));
            steps.at = 0;
            steps.seen.clear();
        }
        steps.open = true;
        if (settings.steps.before == null && !game.id().equals(settings.game) && !guided(settings.game)) settings.steps.before = settings.game;
        settings.game = game.id();
        saveSettings();
        editor = null;
        edit();
    }

    /** The game that was chosen before them is chosen again. */
    private void afterSteps() {
        if (settings.steps.before == null) return;
        if (guided(settings.game)) settings.game = settings.steps.before;
        settings.steps.before = null;
        saveSettings();
    }

    // ---- The look of a game ----

    /** The editor, with the HUD and the title of the game in it. */
    private void ownLook() {
        wantsScreens = true;
        edit();
    }

    /** The title of the game if it has one, and its levels otherwise. */
    private void openGame() {
        if (Files.isRegularFile(game().folder().resolve(Projects.TITLE))) showTitle();
        else chooseLevel();
    }

    /** Reads it again each time, so that whoever makes it sees the changes. */
    private void showTitle() {
        if (!readLevels()) return;
        language.game(listed = screens.words(files(game())));
        try {
            title = screens.read(files(game()), GameScreens.Kind.TITLE);
        } catch (IllegalArgumentException e) {
            LOG.log(System.Logger.Level.WARNING, "The title of the game cannot be used", e);
            title = normalTitle;
            message = language.sentence(e.getMessage());
        }
        dressed();
    }

    /** The same with the HUD, at the start of each match. All of it was read while it loaded. */
    private void dress() {
        String sent = remote ? dress.title() : playing != null || editor != null ? game().name() : null;
        language.game(dress.words());
        matchName = sent == null ? NAME : story != null ? tr(sent) : sent;
        // The main one has no name that its author chose, so it is called like the game.
        levelName = remote ? dress.level() : playing != null ? playing : editor != null ? project.level() : null;
        if (levelName == null ? sent != null : levelName.equals(DepthsAssets.MAIN)) levelName = matchName;
        if (dress.hud() != null) hud = dress.hud();
        IllegalArgumentException e = dress.wrong();
        if (e != null) {
            LOG.log(System.Logger.Level.WARNING, "The HUD of the game cannot be used", e);
            // A guest cannot mend what the host made.
            if (!remote) {
                problem = language.sentence(e.getMessage());
                noticeSeconds = NOTICE_SECONDS;
            }
        }
        dress = null;
        dressed();
    }

    private void dressed() {
        Set<String> now = new HashSet<>(hud.pictures().keySet());
        if (title != null) now.addAll(title.pictures().keySet());
        // A click may arrive before the next frame.
        layout();
        if (!now.equals(pictures)) pictures = now;
    }

    private void layout() {
        hud.view().larger(settings.comfort.texts);
        for (UiView view : new UiView[] {menu, windows, hud.view()}) view.layout(width, height, guiScale);
        if (title != null) title.view().layout(width, height, guiScale);
    }

    /** The names of the pictures of the game that may be drawn now. Another object when they change. */
    public Set<String> pictures() {
        return editor() != null ? project.screens.painted() : pictures;
    }

    /** The file of a picture that the interface asks for. */
    public byte[] picture(String name) {
        if (plugged.match() != null && name.contains(":")) return plugged.picture(name);
        byte[] own = editor() != null ? project.screens.picture(name) : hud.pictures().get(name);
        if (own == null && title != null) own = title.pictures().get(name);
        return own != null ? own : assets.read(DepthsAssets.id("ui/" + name));
    }

    private boolean onTitle() {
        return title != null && !choosing && inMenu();
    }

    /** A window that takes all the clicks. */
    private boolean covered() {
        return closed() || (over() ? teams() || !hud.view().offers("leave") : paused || choosesHero());
    }

    /** The files that the editor offers as models. */
    private List<String> models(Projects.Game game) {
        return files(game).models(DepthsAssets.PROJECT).stream().map(id -> id.path()).toList();
    }

    private static String runSlot(Projects.Game game) {
        return game.id().equals(Projects.FIRST) ? RUN : RUN + "-" + game.id();
    }

    // ---- The levels of the player ----

    /** True while a window of the menu is open. */
    public boolean choosing() {
        return (choosing || browsing || beginning || showingPlugins || showingPlugged || joining || options || title != null || items.isOpen()) && inMenu();
    }

    /** Where the player writes the seed of a new game, or null when no window asks for it. */
    public UiView.Rect seedBox() {
        return inMenu() && beginning ? menu.box("Seed slot") : null;
    }

    public void seed(String text) {
        seed = text;
    }

    /** Where the player pastes the invitation of a host, or null when no window asks for it. */
    public UiView.Rect addressBox() {
        return !inMenu() || !joining && !showingPlugged ? null : menu.box(joining ? "Address slot" : "Address in the list");
    }

    // ---- The lists of the menu ----

    /** A list on screen: where it is, what it has, what a click does and the action of a double click, or null. */
    private record Shown(UiView.Rect box, List<MenuList.Row> rows, int chosen, IntConsumer choose, String action) {}

    private Shown shown() {
        if (choosesHero()) return new Shown(heroes.box(windows), heroes.rows(), heroes.row(), heroes::row, "hero take");
        if (!inMenu() || items.isOpen() || settingsWindow.isOpen()) return null;
        if (choosing) {
            List<MenuList.Row> rows = new ArrayList<>();
            for (int i = 0; i < mine.size(); i++) {
                Progress left = game(mine.get(i));
                boolean won = left != null && left.won;
                rows.add(new MenuList.Row(won ? "amethyst_cluster" : "filled_map", tr(mine.get(i)), levelInfo(i), won ? tr("Finished") : left != null ? tr("In progress") : ""));
            }
            return new Shown(menu.box("Levels list"), rows, chosen, at -> chosen = at, resumed(chosenLevel()) != null ? "level continue" : "level play");
        }
        if (title != null || naming) return null;
        if (browsing) return new Shown(menu.box("Games list"), gameRows, games.indexOf(game()), at -> gameAction(() -> show(games.get(at))), "game open");
        if (showingPlugins) {
            List<MenuList.Row> rows = new ArrayList<>();
            for (PluginFolder.Entry entry : pluginList) {
                String icon = switch (entry.state()) {
                    case WAITING -> "redstone_torch";
                    case ON -> "lime_dye";
                    case OFF -> "gray_dye";
                    case FAILED -> "barrier";
                };
                rows.add(new MenuList.Row(icon, entry.manifest() == null ? entry.file() : entry.manifest().name() + "  " + entry.manifest().version(),
                        tr("Plugin {0} of {1}", rows.size() + 1, pluginList.size()) + "  -  " + (!entry.runs() ? "" : tr(entry.manifest().contained() ? "Contained" : "Not contained") + "  -  ") + shorter(entry.file(), 30), state(entry)));
            }
            return new Shown(menu.box("Plugins list"), rows, pluginAt, at -> pluginAt = at, null);
        }
        if (!showingPlugged) return null;
        List<MenuList.Row> rows = new ArrayList<>();
        for (PluginMatch.Entry entry : plugged.entries()) rows.add(new MenuList.Row("jukebox", entry.title(), pluggedInfo(entry, rows.size()), ""));
        return new Shown(menu.box("Plugged list"), rows, plugged.at(), plugged::choose, "plugged play");
    }

    /** Whether one of the windows of {@link HeroScreens} is on screen. */
    private boolean choosesHero() {
        return session != null && view != null && heroes.isOpen() && !paused && !closed() && !over() && !items.isOpen() && !watching();
    }

    /** Returns true when the click was for a row. */
    private boolean clickList(float x, float y, boolean twice) {
        Shown shown = shown();
        int row = shown == null ? -1 : list.at(shown.box, pixel(), shown.rows.size(), x, y);
        if (row < 0) return false;
        boolean same = row == shown.chosen;
        shown.choose.accept(row);
        // The arrow over the picture plays it at once.
        if (shown.action != null && (twice && same || list.onPicture(shown.box, pixel(), x))) {
            sound("click");
            action(shown().action);
        }
        return true;
    }

    private String chosenLevel() {
        return chosen < mine.size() ? mine.get(chosen) : "";
    }

    private String levelInfo(int at) {
        float best = at < mine.size() ? run.best(mine.get(at), difficulty(mine.get(at))) : 0;
        Integer fewest = at < mine.size() ? run.falls(difficulty(mine.get(at))).get(mine.get(at)) : null;
        return tr("Level {0} of {1}", at + 1, mine.size()) + (fewest != null ? "  -  " + tr("Fewest falls {0}", fewest) : best > 0 ? "  -  " + tr("Best time {0}", clock(best)) : "");
    }

    /** On which one a level would begin: what was chosen for it now, or the one of its game, or the last one that was chosen. */
    private Difficulty difficulty(String level) {
        return wanted(level).within(limits(level));
    }

    private Difficulty wanted(String level) {
        if (picked != null && level.equals(pickedFor)) return picked;
        Progress left = game(level);
        int at = mine.indexOf(level);
        // The same as resumed.
        if (left != null && !left.won) return Difficulty.of(left.difficulty);
        Progress before = at < 1 ? null : game(mine.get(at - 1));
        return Difficulty.of(before != null && before.won ? before.difficulty : settings.difficulty);
    }

    /** Those that a level lets the players choose. Another thread reads it, and until then they are all. */
    private List<Difficulty> limits(String level) {
        if (level.isEmpty()) return Difficulty.allowed(null);
        CompletableFuture<List<Difficulty>> read = limits.get(level);
        if (read == null) {
            Path from = game().folder();
            limits.put(level, read = CompletableFuture.supplyAsync(() -> Difficulty.allowed(Goal.of(DepthsAssets.level(DepthsAssets.open(from, () -> level, assets.extensions())))), things.loader())
                    // Whoever plays it reads what is wrong.
                    .exceptionally(e -> Difficulty.allowed(null)));
        }
        return read.getNow(Difficulty.allowed(null));
    }

    /** The next one: of the match when there is one, and otherwise of what would begin. */
    private void changeDifficulty() {
        if (session != null) {
            List<Difficulty> some = session.difficulties();
            if (some.size() > 1) session.difficulty(session.difficulty().next(some));
            return;
        }
        if (beginning) {
            settings.difficulty = Difficulty.of(settings.difficulty).next(Difficulty.allowed(null)).id;
        } else if (choosing || onTitle()) {
            String level = chosenLevel();
            if (limits(level).size() < 2) return;
            picked = difficulty(level).next(limits(level));
            pickedFor = level;
            // The title of a game comes from anybody, and changes nothing that stays.
            if (!choosing) return;
            settings.difficulty = picked.id;
        } else {
            return;
        }
        saveSettings();
    }

    /** The difficulty that a button of the menu shows. */
    private Difficulty next() {
        return beginning ? Difficulty.of(settings.difficulty) : difficulty(chosenLevel());
    }

    private String named(Difficulty difficulty) {
        return tr("Difficulty: {0}", tr(difficulty.title));
    }

    /** What another try at a lost level could be played on, or null. */
    private Difficulty easier() {
        return session == null || editor != null || stat("lost", 0) == 0 || closed() ? null : session.difficulty().lower(session.difficulties());
    }

    private static String shorter(String text, int length) {
        return text.length() <= length ? text : text.substring(0, length - 1).strip() + "\u2026";
    }

    private void chooseLevel() {
        choosing = readLevels();
        if (choosing) language.game(listed = screens.words(files(game())));
        else story = null;
    }

    /** Also chooses the one that comes next. Without levels it says so and returns false. */
    private boolean readLevels() {
        try {
            mine = DepthsEditor.saved(game().folder());
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Cannot read the levels", e);
            mine = List.of();
        }
        if (mine.isEmpty()) {
            message = tr("Save a level in the scene editor first");
            return false;
        }
        Run loaded = saves.load(runSlot(game()), Run.class);
        run = loaded == null ? new Run() : loaded;
        if (run.best == null) run.best = new TreeMap<>();
        if (run.fewest == null) run.fewest = new TreeMap<>();
        if (run.fewestEasy == null) run.fewestEasy = new TreeMap<>();
        if (run.fewestHard == null) run.fewestHard = new TreeMap<>();
        if (run.easy == null) run.easy = new TreeMap<>();
        if (run.hard == null) run.hard = new TreeMap<>();
        limits.clear();
        if (run.games == null) run.games = new TreeMap<>();
        Progress last = game(run.level);
        String next = last != null && last.won ? following(run.level) : run.level;
        chosen = Math.max(0, mine.indexOf(next));
        return true;
    }

    /** The level after this one, or null. */
    private String following(String level) {
        int at = mine.indexOf(level);
        return at < 0 || at + 1 >= mine.size() ? null : mine.get(at + 1);
    }

    private Progress game(String level) {
        return level == null ? null : run.games.get(level);
    }

    /** What the player brings to a level: the game left there or, without one, what the level before gave. Null without either. */
    private Progress resumed(String level) {
        Progress left = game(level);
        if (left != null && !left.won) return left.copy();
        int at = mine.indexOf(level);
        return at < 1 ? null : carried(mine.get(at - 1));
    }

    /** The purse and the upgrades of a finished level, for the next one, or null. */
    private Progress carried(String finished) {
        Progress progress = game(finished);
        if (progress == null || !progress.won) return null;
        Progress brought = progress.fromTheStart();
        // The scenes of another level may have the same names.
        brought.scenes = List.of();
        return brought;
    }

    private void playLevel(String level, Progress from, boolean open) throws IOException {
        Projects.Game game = game();
        Run run = this.run;
        // What was brought may be of before there were any, which is a normal one.
        String difficulty = picked != null && level.equals(pickedFor) ? picked.id : from != null ? from.difficulty : wanted(level).id;
        picked = null;
        trying = (story != null ? "the included adventure" : "a game of the player, " + game.name()) + ", level " + level;
        try {
            InetAddress bind = open ? InetAddress.getByName("0.0.0.0") : null;
            begin(() -> {
                AssetDatabase assets = DepthsAssets.open(game.folder(), () -> level, this.assets.extensions());
                Progress progress = from == null ? begin(DepthsAssets.level(assets)) : from;
                progress.difficulty = difficulty;
                for (Difficulty on : Difficulty.values()) {
                    progress.best(on, run.best(level, on));
                    progress.fewest(on, run.falls(on).get(level));
                }
                collection.share(progress);
                return DepthsSession.host(assets, playerName, progress, p -> {
                    run.level = level;
                    run.games.put(level, p);
                    if (p.won) for (Difficulty on : Difficulty.values()) {
                        if (p.best(on) > 0) run.times(on).put(level, p.best(on));
                        if (p.fewest(on) != null) run.falls(on).put(level, p.fewest(on));
                    }
                    saves.saveLater(runSlot(game), run.copy());
                }, bind, open ? port : 0, secret);
            }, () -> {
                playing = level;
                // From the beginning: the other try cannot come back in the middle of this one.
                Progress left = run.games.get(level);
                if (from == null && left != null && left.moment != null) {
                    run.games.put(level, left.fromTheRoom());
                    saves.saveLater(runSlot(game), run.copy());
                }
            });
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "The level cannot be played", e);
            leave();
            unborn = trying;
            message = tr("Cannot play: {0}", language.sentence(String.valueOf(e.getMessage())));
        }
    }

    /** From the beginning of a level, where whoever plays it says what they are if it has several kinds of hero. */
    private static Progress begin(Scene level) {
        Progress progress = Goal.start(level);
        progress.heroes = HeroKind.of(level, false).size() > 1;
        return progress;
    }

    /** Has another thread read and check a level and start its match. {@code then} runs once it is on screen. */
    private void begin(Callable<DepthsSession> host, Runnable then) throws IOException {
        cancel();
        starting = CompletableFuture.supplyAsync(() -> {
            try {
                return host.call();
            } catch (Exception e) {
                throw new CompletionException(e);
            }
        }, things.loader());
        this.then = then;
        begun();
    }

    /** Puts the match of {@link #begin} on screen when it is there. What went wrong is thrown here, as if nobody else had done the work. */
    private void begun() throws IOException {
        if (starting == null || !starting.isDone()) return;
        CompletableFuture<DepthsSession> done = starting;
        starting = null;
        try {
            start(done.join(), false);
        } catch (CompletionException e) {
            if (e.getCause() instanceof IOException cause) throw cause;
            throw e.getCause() instanceof RuntimeException cause ? cause : e;
        }
        then.run();
    }

    private void cancel() {
        if (starting != null) starting.thenAccept(DepthsSession::close);
        starting = null;
    }

    /** The same level from its beginning, with what the players brought to it. */
    private void retry() throws IOException {
        if (session == null || remote || stat("lost", 0) == 0 && !(teams() && over())) return;
        boolean open = session.port() > 0;
        String level = playing;
        // Closed first, because the new match listens on the same port. Those who joined come back with Reconnect.
        session.close("The host started the level again. Reconnect to play");
        leave();
        if (editor != null) test(open);
        else if (level != null) playLevel(level, resumed(level), open);
        else host(saves.load(SLOT, Progress.class), open ? InetAddress.getByName("0.0.0.0") : null, open ? port : 0);
    }

    private String defeat() {
        if (remote) return tr("The host can start the level again");
        return lives() > 0 && stat("falls", 0) > lives() ? tr("There are no lives left") : stat("goalTime", 1) <= 0 ? tr("The time ran out") : guardedFell() ? tr("What you defended was destroyed") : tr("The level was lost");
    }

    private boolean guardedFell() {
        for (int i = 0; i < Guarded.MOST; i++) if (stat("guarded" + i, 1) <= 0) return true;
        return false;
    }

    /** What somebody on the floor can hope for. Alone it says nothing. */
    private String fallenHelp() {
        if (stat("raise" + (session == null ? 0 : session.client().player()), 0) > 0) return tr("A companion is raising you");
        return stat("hope", 0) == 0 ? "" : stat("hope", 0) == 1 ? tr("A companion can raise you") : tr("{0}  Back to the door now", input.label("interact"));
    }

    /** Why the match on screen is closed, and what is being done about it. */
    private String whyClosed() {
        if (client() == null) return "";
        if (returning != null && !returning.over()) return tr("Connection lost") + "\n" + tr("Trying again: {0} seconds left", returning.secondsLeft());
        return language.sentence(returning != null && !returning.reason().isEmpty() ? returning.reason() : client().closeReason());
    }

    /** What a victory says, with the coins that there are in this game. */
    private String cleared() {
        return items.texts.cleared(matchName, (int) stat("coins", 0));
    }

    /** As the HUDs that somebody copied say it too. */
    static final String CLEARED = "You cleared {game.title} with {player.coins} coins.";

    /** What the interact key would do. */
    /** Who would talk now. */
    private String speaker() {
        Entity who = session.level() == null ? null : session.level().entity((int) stat("speaker", 0));
        Talker talker = who == null ? null : who.get(Talker.class);
        return talker == null ? "" : shorter(tr(talker.called()), 24);
    }

    private String hint() {
        String key = input.label("interact");
        if (stat("help", 0) > 0) {
            var fallen = client().member((int) stat("help", 0));
            return tr(settings.comfort.helpStays ? "{0}  Raise {1}" : "Hold {0}  Raise {1}", key, fallen == null ? "" : fallen.name());
        }
        int shrine = (int) stat("shrine", 0), price = (int) stat("price", 0);
        if (stat("speaker", 0) > 0) return tr("{0}  Talk to {1}", key, speaker());
        if (shrine == 0 && stat("trader", 0) > 0) return tr("{0}  Trade", key);
        if (shrine == 0 && stat("table", 0) > 0) return tr("{0}  Enchant an item", key);
        if (shrine == 0) return tr("Press {0}", key);
        String name = shrine == 1 ? tr("Might: stronger blows") : shrine == 2 ? tr("Vigor: more health") : items.texts.mana("Spirit: mana comes back faster");
        if (price == 0) return tr("{0}  -  Complete", name);
        return stat("coins", 0) < price ? items.texts.coins("{0}  -  Needs {1} coins", 1, name, price) : items.texts.coins("{0}  {1}  -  {2} coins", 2, key, name, price);
    }

    private static String clock(float seconds) {
        return (int) seconds / 60 + ":" + String.format(java.util.Locale.ROOT, "%02d", (int) seconds % 60);
    }

    private String run() {
        return (session == null || session.difficulty() == Difficulty.NORMAL ? "" : tr(session.difficulty().title) + "  -  ") + times();
    }

    private String times() {
        if (playedSeed != null) return tr("Time {0}  -  Deepest {1}  -  Falls {2}", clock(stat("time", 0)), (int) stat("deepest", 0) + 1, (int) stat("falls", 0));
        if (stat("fewest", -1) >= 0) return tr("Time {0}  -  Falls {1}  -  Fewest falls {2}", clock(stat("time", 0)), (int) stat("falls", 0), (int) stat("fewest", 0));
        return tr("Time {0}  -  Best {1}  -  Falls {2}", clock(stat("time", 0)), clock(stat("best", 0)), (int) stat("falls", 0));
    }

    /** What the box for the invitation shows while it is empty. */
    public String addressHint() {
        return tr("address:port/secret");
    }

    private String tr(String english, Object... values) {
        return language.tr(english, values);
    }

    /** The platform says whether this computer can trace rays. */
    public void canTrace(boolean can) {
        canTrace = can;
    }

    /** Why it cannot, which is one of {@link #RAYS_OF_VULKAN} and the others. */
    public void noRays(String why) {
        noRays = why;
    }

    /** Whether the player wants ray traced light. */
    public boolean rayTracing() {
        return canTrace && !raysFailed && settings.rayTracing;
    }

    /** Share of the pixels that rays may draw, from 0 to 1. */
    public double rayPixels() {
        return new double[] {0.3, 0.6, 1}[settings.rayQuality];
    }

    /** The platform had to go back to the normal light. The player decides when to try again. */
    public void raysFailed() {
        raysFailed = true;
        String said = tr("Ray tracing failed. The options can try it again or save a report");
        if (view != null) {
            problem = said;
            noticeSeconds = NOTICE_SECONDS;
        } else message = said;
    }

    public Language language() {
        return language;
    }

    private void saveSettings() {
        saves.saveLater("settings", settings.copy());
    }

    /** An enemy made in the editor is called like its object, and one with the name of a mob, as in Minecraft. */
    String bossName() {
        int id = (int) stat("bossId", 0);
        Entity boss = id <= 0 || session == null || session.level() == null ? null : session.level().entity(id);
        // One that the game made has the name that its author gave it.
        GameFoe own = boss == null || view == null ? null : view.foes.seen(Foe.TYPE + id);
        if (own != null) return shorter(tr(own.name), 40);
        String name = boss == null || boss.name == null || boss.name.isBlank() ? "iron_golem" : boss.name.strip();
        return Mobs.names().contains(name) ? items.texts.mob(name) : shorter(tr(name), 40);
    }

    /** What the editor tries by itself, or null in any other match. */
    private String trying() {
        return remote || editor == null || project == null ? null : project.trying();
    }

    private String depthName() {
        if (trying() != null) return tr("Trying: {0}", shorter(tr(trying()), 32));
        return levelName != null ? shorter(tr(levelName), 40) : tr("Depth {0}", (int) stat("depth", 0) + 1);
    }

    private String objective() {
        if (session != null && session.client().phase() == GameClient.Phase.DOWNLOADING) return tr("Downloading {0}%", (int) (session.client().downloadProgress() * 100));
        if (session == null || session.client().stats().isEmpty()) return tr("Connecting");
        int enemies = (int) stat("enemies", 0), room = (int) stat("room", 0);
        if (over()) return "";
        Goal goal = goal();
        // It comes from the level, so it can be translated like its messages, and it must fit.
        if (goal != null && goal.text != null && !goal.text.isBlank()) return shorter(tr(goal.text.strip()), 60);
        if (goal != null && goal.special()) return shorter(QuestPanel.task(goal, session.level(), language, items.texts, view == null ? Items.USUAL : view.looks.items), 60);
        Rooms rooms = session.rooms();
        if (enemies > 0) return stat("boss", -1) >= 0 ? tr("Defeat the boss") : tr("Room {0} of {1}  -  Enemies {2}", room + 1, rooms.count(), enemies);
        if (room == rooms.last()) return session.hasAltar() ? tr("Take the crystal") : tr("Complete the level");
        return room == rooms.chest() && stat("sword", 0) == 0 ? tr("Open the golden chest") : rooms.free() ? tr("Find the next room") : tr("The door is open. Go right");
    }

    public boolean inMenu() {
        return !inMatch() && editor == null;
    }

    private boolean inMatch() {
        return session != null || plugged.match() != null;
    }

    /** Where the keys go now. The game of a plugin has its own. */
    public InputMap input() {
        return plugged.match() != null ? plugged.input() : input;
    }

    /** The match on screen, or null in the menu and while connecting. */
    public DepthsView view() {
        return view;
    }

    /** {@code ready} is asked in each frame for something new to draw, until it says that all of it is on the graphics card. A loading screen is seen meanwhile. */
    public void ready(Predicate<RenderView> ready) {
        this.ready = ready;
    }

    /** What must be drawn now, or null. */
    public RenderView scene() {
        // Nothing moves behind a loading screen.
        if (starting != null || opening != null) return drawn = null;
        PluginMatch match = plugged.match();
        RenderView next = match != null ? match.view() : session != null ? view : editor;
        if (next == null || next == drawn || next == view) return drawn = next;
        boolean[] there = new boolean[1];
        guard(() -> there[0] = ready == null || (next != editor || editor.ready()) && ready.test(next));
        if (there[0]) return drawn = next;
        // After a change of resource packs the game of a plugin has a new view, and the old one is still good.
        if (match == null || match != plugged.match() || drawn != match.last()) drawn = null;
        return drawn;
    }

    /** Whether something is on its way that is not on screen yet. */
    private boolean loading() {
        if (starting != null || opening != null) return true;
        if (ready == null) return session != null && loading != null;
        if (plugged.match() != null) return drawn == null && !plugged.match().failed() && plugged.match().client().phase() != GameClient.Phase.CLOSED;
        return session != null ? loading != null : editor != null && drawn != editor;
    }

    /** The view of a match, once it has all that it shows first. Another thread makes it, and the match of this computer waits. */
    private DepthsView prepared() {
        if (loading == null) {
            loaded = 0.1f;
            AssetDatabase files = session.assets();
            Scene level = session.level();
            loading = CompletableFuture.supplyAsync(() -> new Prepared(new DepthsView(files, level, audio, things), screens.dress(files, level, normalHud)), things.loader());
        }
        if (!loading.isDone()) return null;
        Prepared all;
        try {
            all = loading.join();
        } catch (CompletionException e) {
            throw e.getCause() instanceof RuntimeException cause ? cause : e;
        }
        DepthsView made = all.view;
        loaded = Math.max(loaded, 0.5f);
        boolean dressed = !things.making();
        // Only to know who is there and what each one wears.
        made.update(session.client(), 0);
        if (!dressed || things.making()) return null;
        loaded = 0.8f;
        if (ready != null && !(ready.test(made) & made.ready())) return null;
        loading = null;
        dress = all.dress;
        return made;
    }

    /** Whether the match of this computer waits for its view. It goes on until the server has said who is there. */
    private boolean waits() {
        return loading != null && !remote && session.client().entities().containsKey(session.client().player());
    }

    /** The editor, or null when it is closed or a match is on screen. */
    public EditorView editor() {
        return session == null ? editor : null;
    }

    private void edit() {
        Projects.Game game = game();
        List<String> sounds = soundNames.get();
        opening = CompletableFuture.supplyAsync(() -> open(game, sounds), things.loader());
        if (opening.isDone()) opened();
    }

    private void opened() {
        CompletableFuture<Runnable> done = opening;
        opening = null;
        done.join().run();
        if (wantsScreens && editor != null) editor.openScreens(true);
        wantsScreens = false;
        told();
    }

    /** Reads a project and its level. The rest is for the thread of the screen. */
    private Runnable open(Projects.Game game, List<String> sounds) {
        DepthsEditor project;
        try {
            boolean first = game.id().equals(Projects.FIRST);
            project = new DepthsEditor(assets.extensions(), game.folder(), first ? settings.level : settings.levels.get(game.id()), language, items.texts, things, saves, this::test, level -> {
                if (first) settings.level = level;
                else settings.levels.put(game.id(), level);
                saveSettings();
            }, () -> {
                editor = null;
                afterSteps();
                if (browsing) gameAction(this::browse);
            });
            project.clicked = () -> sound("click");
            project.still = settings.comfort.still;
            project.sight = sight;
            project.sounds = sounds;
            project.pasted = pasted;
            project.copied = copied;
            project.steps = new Steps(game.id());
            project.share = this::shareOpen;
            project.screens = new DepthsScreens(project, game.folder(), game.name(), screens, assets, language, items.texts, input, this::letter, lookNames, things.loader());
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.ERROR, "Cannot open the project folder", e);
            return () -> message = tr("Cannot open the project folder");
        }
        try {
            return shown(project, new EditorView(project, project.scene()), null);
        } catch (UnknownComponentException e) {
            // Nothing is damaged, so the original must not take its place.
            LOG.log(System.Logger.Level.WARNING, "The level " + project.level() + " needs a plugin", e);
            return another(project, tr("Cannot open the level: {0}", language.sentence(e.getMessage())));
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.ERROR, "Damaged scene", e);
            return shown(project, new EditorView(project, project.original()), tr("The saved scene is damaged, so this is the original. Saving replaces it"));
        }
    }

    private Runnable shown(DepthsEditor project, EditorView view, String said) {
        return () -> {
            this.project = project;
            editor = view;
            // Both halves of that level are seen, and neither is under the window that explains them.
            if (project.steps.here()) editor.camera().target.set(6, 0, 0);
            if (said != null) editor.message(said);
        };
    }

    /** Opens the first level that can be read, so that one without its plugin does not lock out the others. */
    private Runnable another(DepthsEditor project, String reason) {
        for (String level : project.levels()) {
            try {
                EditorView other = new EditorView(project, project.read(level));
                return () -> {
                    project.choose(level);
                    shown(project, other, reason).run();
                };
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING, "The level " + level + " cannot be read either", e);
            }
        }
        return () -> message = reason;
    }

    /** Plays the scene of the editor. It does not touch the saved game. */
    private void test(boolean open) {
        try {
            InetAddress bind = open ? InetAddress.getByName("0.0.0.0") : null;
            AssetDatabase assets = project.played();
            trying = "a level of the editor, " + project.level() + " of " + game().name();
            begin(() -> DepthsSession.host(assets, playerName, begin(DepthsAssets.level(assets)), p -> {}, bind, open ? port : 0, secret), () -> {});
        } catch (IOException | RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "The edited scene cannot be played", e);
            unborn = trying;
            editor.message(tr("Cannot play: {0}", language.sentence(String.valueOf(e.getMessage()))));
        }
    }

    public DepthsSession session() {
        return session;
    }

    public UiView menu() {
        return menu;
    }

    /** The windows over a match, such as the pause. */
    public UiView windows() {
        return windows;
    }

    /** The invitation that the player pasted. */
    public void address(String text) {
        address = text.strip();
    }

    /** Lets the bot hold the controls. */
    public void autoplay() {
        int part = story == null || remote || playing == null ? 0 : DrownedBell.LEVELS.indexOf(playing) + 1;
        if (session == null || part == 0) hands = null;
        else if (hands != null) hands.join(session.client());
        else hands = new StoryBot(session.client(), session::level, () -> session == null ? List.of() : session.gone()).script(part, true, false);
        bot = session == null ? null : hands != null ? hands.bot() : new DepthsBot(session.client(), session::level);
        // Whoever looks takes the improvements in their window.
        if (bot != null) {
            bot.improves = false;
            bot.asked = items.bag::next;
        }
    }

    /** Whether the window where the hero is chosen is there. */
    public boolean choosesKind() {
        return choosesHero() && heroes.choosing();
    }

    /** Whether the window of the improvements is there. */
    public boolean improves() {
        return choosesHero() && heroes.improving();
    }

    public void action(String action) {
        // What was asked for before is on its way.
        if (starting != null || opening != null) return;
        // The same message again is a new one.
        message = said = "";
        if (!action.equals("game delete")) sureToDelete = false;
        try {
            switch (action) {
                case "options" -> options = inMenu() || paused;
                case "options back" -> options = false;
                case "controls" -> settingsWindow.openControls(pad.trouble());
                case "sounds" -> settingsWindow.openSounds(settings.comfort, this::comfort);
                case "accessibility" -> settingsWindow.openAccess(settings.comfort, this::comfort);
                case "report" -> {
                    if (report != null && report.isDone()) report = null;
                    settingsWindow.openReport(this::saveReport, this::reported, () -> opener == null || report == null || !report.isDone() || report.isCompletedExceptionally() ? null : () -> opener.accept(report.join().getParent()));
                }
                case "coop" -> joining = inMenu();
                case "coop back" -> joining = false;
                case "invite copy" -> {
                    if (invitation() == null) return;
                    clipboard.accept(invitation().text());
                    copiedSeconds = COPIED_SECONDS;
                    // Nothing says when the firewall keeps the others out, so whoever is still alone hears of it.
                    if (invitation().where().startsWith("127.") || invitation().where().startsWith("[::1]") || invitation().where().startsWith("[0:0:0:0:0:0:0:1]")) message = tr("This computer is on no network, so only another Minecraft on it can join");
                    else if (client().members().size() < 2) message = tr("Copied. If nobody can join, let Java through the firewall of this computer. For somebody outside your home, open TCP port {0} in your router too", session != null ? session.port() : plugged.match().port());
                }
                case "invite new" -> {
                    secret = Secret.random();
                    message = tr("The invitations from before do not work any more");
                }
                case "plugins" -> {
                    showingPlugins = inMenu();
                    pluginAction(plugins::scan);
                }
                case "plugins back" -> showingPlugins = false;
                case "plugin accept" -> pluginAction(() -> {
                    if (plugin() != null) plugins.accept(plugin().file());
                });
                case "plugin off" -> pluginAction(() -> {
                    if (plugin() != null) plugins.turnOff(plugin().file());
                });
                case "plugged", "plugged back", "plugged play", "plugged host", "plugged join" -> pluggedAction(action);
                case "collection" -> {
                    boolean fromBag = items.isOpen();
                    if (paused) pause(false);
                    if (inMenu() || handsFree()) items.openCollection(fromBag);
                }
                case "advancements", "statistics" -> {
                    if (paused) pause(false);
                    if (!inMenu() && !handsFree()) return;
                    if (action.equals("statistics")) items.openRecords();
                    else items.openFeats(session != null);
                }
                case "tasks" -> {
                    if (paused) pause(false);
                    if (handsFree()) items.openTasks();
                }
                case "games" -> gameAction(this::browse);
                case "games back" -> browsing = false;
                case "game open" -> gameAction(this::openGame);
                case "game look" -> gameAction(this::ownLook);
                case "game create" -> gameAction(() -> {
                    added(projects.create(tr("My game"), DepthsAssets.MAIN, Level.serializer().write(Level.blank(3))));
                    name();
                });
                case "game rename" -> name();
                case "game name save" -> gameAction(() -> {
                    projects.rename(game(), gameName.strip());
                    browse();
                });
                case "game name cancel" -> gameAction(this::browse);
                case "game translate" -> gameAction(this::translate);
                case "story" -> gameAction(this::openStory);
                case "level copy" -> {
                    if (story != null) gameAction(this::copyStory);
                }
                case "game share" -> gameAction(this::share);
                case "game delete" -> gameAction(this::deleteGame);
                case "levels" -> chooseLevel();
                // What a title may ask for, and then a HUD. Those lists are in GameScreens.
                case "play" -> {
                    if (onTitle()) playLevel(chosenLevel(), resumed(chosenLevel()), false);
                }
                case "back" -> {
                    title = null;
                    language.game(Map.of());
                    dressed();
                }
                case "pause" -> {
                    if (session != null && !closed() && !over()) pause(true);
                }
                case "levels back" -> closeLevels();
                case "level continue" -> playLevel(chosenLevel(), resumed(chosenLevel()), false);
                case "level play" -> playLevel(chosenLevel(), null, false);
                case "level host" -> playLevel(chosenLevel(), resumed(chosenLevel()), true);
                case "next" -> {
                    // The button of a HUD may be there at any time.
                    if (!canGoOn()) return;
                    String next = playing == null ? null : following(playing);
                    if (next != null) {
                        Progress brought = carried(playing);
                        chosen = mine.indexOf(next);
                        playLevel(next, brought, false);
                    } else if (playing == null) {
                        host(saves.load(SLOT, Progress.class), null, 0);
                    }
                }
                case "retry" -> retry();
                case "retry easier" -> {
                    Difficulty easier = easier();
                    if (easier == null || playing == null) return;
                    picked = easier;
                    pickedFor = playing;
                    retry();
                }
                case "difficulty" -> changeDifficulty();
                case "continue" -> host(saves.load(SLOT, Progress.class), null, 0);
                case "new game" -> beginning = inMenu();
                case "new game back" -> beginning = false;
                case "new" -> fresh(Dungeons.seed(seed));
                case "today" -> fresh(Dungeons.today());
                case "host" -> host(saves.load(SLOT, Progress.class), InetAddress.getByName("0.0.0.0"), port);
                case "join" -> join("");
                case "reconnect" -> {
                    boolean ofPlugin = plugged.match() != null;
                    if (returning != null) returning.now();
                    else if (ofPlugin ? !plugged.remote() : !remote) leave();
                    else if (ofPlugin) joinPlugged(true);
                    else join(token);
                }
                case "editor" -> edit();
                case "language" -> {
                    language.next();
                    // The words of some keys are of the language.
                    input.renamed();
                    if (plugged.input() != null) plugged.input().renamed();
                    settings.language = language.code();
                    saveSettings();
                    current = null;
                    if (browsing && !naming) gameAction(this::browse);
                }
                case "rays" -> {
                    // After a failure the button means another try.
                    if (raysFailed) raysFailed = false;
                    else settings.rayTracing = !settings.rayTracing;
                    saveSettings();
                }
                case "ray quality" -> {
                    settings.rayQuality = (settings.rayQuality + 1) % 3;
                    saveSettings();
                }
                case "sound" -> {
                    sliding = true;
                    slide();
                }
                case "hero take" -> {
                    if (!choosesHero()) return;
                    if (heroes.choosing() && !heroes.chosen().name.equals(settings.hero)) {
                        settings.hero = heroes.chosen().name;
                        saveSettings();
                    }
                    heroes.answer();
                    context();
                }
                case "boon later" -> improve(false);
                case "improve" -> {
                    pause(false);
                    improve(true);
                }
                case "resume" -> pause(false);
                case "leave" -> leave();
                case "exit" -> exit.run();
                default -> throw new IllegalArgumentException("Unknown action " + action);
            }
        } catch (IOException e) {
            leave();
            message = why(e);
        }
    }

    /** Joining says its own reasons, so what the system says of a socket is of a match that this computer wanted to open. */
    private String why(IOException e) {
        if (e instanceof SocketException) {
            unborn = trying;
            return tr("The match cannot be open to others: TCP port {0} of this computer is in use or not allowed. Close the other match or program that has it, and try again", port);
        }
        return tr("Could not connect: {0}", language.sentence(String.valueOf(e.getMessage())));
    }

    // ---- The report ----

    /** What this computer is, by the name of each thing. It is asked for when a report is saved, on the thread that draws. */
    public void machine(Supplier<Map<String, String>> asked) {
        machine = asked;
    }

    /** Shows a folder in the program of the system. */
    public void opener(Consumer<Path> opener) {
        this.opener = opener;
    }

    /** How the last one is going, for its window. */
    private String reported() {
        if (report == null) return "";
        if (!report.isDone()) return tr("Saving");
        if (report.isCompletedExceptionally()) return tr("The report could not be written. See whether the disk is full, or whether the folder blockgine can be changed");
        return tr("Saved in the folder blockgine/reports: {0}", report.join().getFileName());
    }

    /** Another thread looks for what must not be in it and writes it. */
    private void saveReport() {
        if (report != null && !report.isDone()) return;
        Report made = report();
        report = saves.later(() -> Report.save(folder.resolve(Report.FOLDER), made.text()));
    }

    /** All that is known now. Nothing in here may fail because something else did. */
    Report report() {
        if (notes != null && notes.end == null && client() != null) notes.look(client(), session == null ? null : session.predictor(), met);
        Scrubber scrubber = new Scrubber().folder(folder.toAbsolutePath().getParent(), "<minecraft>").names(met).name(playerName).key(secret.text()).key(token);
        String home = System.getProperty("user.home");
        if (home != null && !home.isBlank()) {
            Path user = Path.of(home);
            scrubber.folder(user, Scrubber.FOLDER).name(user.getFileName() == null ? null : user.getFileName().toString());
        }
        scrubber.name(System.getProperty("user.name"));
        for (String variable : List.of("USERNAME", "USER", "LOGNAME", "COMPUTERNAME", "HOSTNAME", "USERDOMAIN")) scrubber.name(System.getenv(variable));
        if (joinedWith != null) scrubber.key(joinedWith.host()).key(joinedWith.secret().text());
        if (invitation() != null) scrubber.key(invitation().host());
        for (String part : address.split("/")) scrubber.key(part);

        Report report = new Report(scrubber).title("Versions").version("Blockgine", Engine.VERSION).version("Crystal Depths", CrystalDepthsGame.VERSION).line("Network protocol", Message.PROTOCOL);
        try {
            machine.get().forEach(report::version);
        } catch (RuntimeException | LinkageError e) {
            LOG.log(System.Logger.Level.WARNING, "The computer cannot be described", e);
        }
        Runtime java = Runtime.getRuntime();
        report.version("Java", System.getProperty("java.version") + ", " + System.getProperty("java.vendor")).version("System", System.getProperty("os.name") + " " + System.getProperty("os.version") + ", " + System.getProperty("os.arch"))
                .line("Processors", java.availableProcessors()).line("Memory of Java", (java.totalMemory() - java.freeMemory() >> 20) + " MB in use, " + (java.maxMemory() >> 20) + " MB at most");

        Comfort comfort = settings.comfort;
        report.title("Options").version("Language of the engine", language.code() + (settings.language == null ? ", the one of Minecraft" : ", chosen") + ", of " + String.join(" ", language.codes()))
                .line("Picture", (int) width + " x " + (int) height + ", " + pixel() + " for each pixel of the windows")
                .version("Ray tracing", (rayTracing() ? "on" : "off") + ", quality " + settings.rayQuality + " of 2" + (!canTrace ? ". " + noRays : raysFailed ? ". It failed" : ""))
                .line("Volume", comfort.general + ", music " + comfort.music + ", effects " + comfort.effects + ", voices " + comfort.voices + ", windows " + comfort.windows)
                .line("Accessibility", "contrast " + comfort.contrast + ", safe colours " + comfort.safe + ", texts " + comfort.texts + ", shake " + comfort.shake + ", flashes " + comfort.flashes + ", still plants " + comfort.still
                        + ", one attack each press " + comfort.once + ", keys that stay " + comfort.attackStays + " " + comfort.helpStays + " " + comfort.listStays)
                .line("Keys or buttons that were changed", input.actions().stream().filter(action -> input.chosen(action, false) != null || input.chosen(action, true) != null).toList())
                .line("Played with", input.pad() ? "a gamepad" : "keyboard and mouse").say("Difficulty chosen", Difficulty.of(settings.difficulty).id)
                .say("Plugins that are on", pluginList.stream().filter(plugin -> plugin.state() == PluginFolder.State.ON).map(plugin -> plugin.manifest().id() + " " + plugin.manifest().version()).toList().toString());

        report.match(notes);
        if (!unborn.isEmpty()) report.say("This did not begin", unborn);
        report.troubles(Troubles.last());
        return report;
    }

    /** How the match on screen ended, before it is gone. */
    private void ended() {
        GameClient client = client();
        if (notes == null || client == null) return;
        notes.look(client, session == null ? null : session.predictor(), met);
        if (notes.end == null) notes.end = closed() ? "the connection closed: " + client.closeReason() : stat("won", 0) > 0 ? "won" : stat("lost", 0) > 0 ? "lost" : "left";
    }

    private void improve(boolean open) {
        heroes.improve(open);
        context();
    }

    /** The volume goes where the pointer is on its slider. */
    private void slide() {
        settings.comfort.general = Math.round((inMatch() ? windows : menu).along("sound", mouseX) * 100 / Comfort.STEP) * Comfort.STEP;
    }

    /** The button of the mouse is up again. */
    public void released() {
        items.released();
        settingsWindow.released();
        if (!sliding) return;
        sliding = false;
        saveSettings();
    }

    void host(Progress progress, InetAddress bind, int port) throws IOException {
        host(progress, bind, port, () -> { });
    }

    /** {@code begun} runs when the match is there. */
    private void host(Progress progress, InetAddress bind, int port, Runnable begun) throws IOException {
        Progress from = Dungeons.ready(progress);
        collection.share(from);
        trying = "Crystal Depths, depth " + (from.depth + 1) + (from.seed == null ? "" : ", seed " + from.seed);
        // In another thread, because a depth has to be made first.
        begin(() -> DepthsSession.host(Dungeons.open(assets, from), playerName, from, p -> {
            saves.saveLater(SLOT, p);
            saved = true;
        }, bind, port, secret), () -> {
            playedSeed = from.seed;
            begun.run();
        });
    }

    /** From the first depth, with nothing. */
    private void fresh(long seed) throws IOException {
        Progress left = saves.load(SLOT, Progress.class), fresh = new Progress();
        fresh.seed = seed;
        fresh.heroes = true;
        fresh.difficulty = settings.difficulty;
        if (left != null) fresh.deepest = Math.max(left.deepest, left.depth);
        host(fresh, null, 0, () -> {
            // Until the first room is cleared the old game is still the saved one, but it cannot come back in the middle.
            if (left == null || left.moment == null) return;
            saves.saveLater(SLOT, left.fromTheRoom());
        });
    }

    private void join(String withToken) throws IOException {
        TcpConnection connection = connect();
        if (connection != null) start(DepthsSession.join(assets, connection, playerName, withToken, cache), true);
    }

    /** With the invitation that the player pasted. When it is not one it says so and returns null. */
    private TcpConnection connect() throws IOException {
        if (address.isEmpty()) {
            message = tr("Paste the invitation of the host first");
            return null;
        }
        Invitation invitation;
        try {
            invitation = Invitation.parse(address, DepthsSession.PORT);
        } catch (IllegalArgumentException e) {
            message = language.sentence(e.getMessage());
            return null;
        }
        if (me == null) me = PlayerKey.open(folder.resolve("player.key"));
        TcpConnection connection = TcpConnection.connect(invitation, me, 3000);
        joinedAt = invitation.where();
        joinedWith = invitation;
        return connection;
    }

    void start(DepthsSession next, boolean isRemote) {
        if (returning != null && notes != null && notes.end == null) notes.again();
        else {
            ended();
            notes = new MatchNotes(isRemote ? "a match of somebody else" : trying, isRemote ? MatchNotes.Role.GUEST : next.port() > 0 ? MatchNotes.Role.HOST : MatchNotes.Role.ALONE);
        }
        unborn = "";
        endMatch(false);
        if (session != null) session.close();
        plugged.leave();
        session = next;
        undress();
        playing = null;
        playedSeed = null;
        beginning = false;
        remote = isRemote;
        view = null;
        loading = null;
        entered = false;
        early.clear();
        quest = null;
        session.onEvent(event -> {
            if (view != null) happened(event);
            else if (early.size() < 1000) early.add(event);
        });
        items.begin(editor == null);
        company.begin(isRemote || next.port() > 0 ? next.client() : null, isRemote ? null : next::remove, returning != null);
        pause(false);
    }

    /** When the line of a guest breaks, it goes back by itself to the same hero. Whoever was told why the match ended stays out. */
    private void comeBack(float seconds) {
        GameClient client = client();
        if (client == null) return;
        if (!closed()) {
            if (returning != null && client.phase() == GameClient.Phase.PLAYING && !client.stats().isEmpty()) returning = null;
            return;
        }
        boolean ofPlugin = plugged.match() != null;
        if (!client.lost() || joinedWith == null || !(ofPlugin ? plugged.remote() : remote)) {
            returning = null;
            return;
        }
        if (returning == null) returning = new Returning(joinedWith, me);
        TcpConnection connection = returning.update(seconds);
        if (connection == null) return;
        if (ofPlugin) joinedPlugged(connection, true);
        else start(DepthsSession.join(assets, connection, playerName, token, cache), true);
        if (bot != null) autoplay();
    }

    /** Only what begins and what ends is said. The corner shows the rest. */
    private void task(int index, int step) {
        String title = items.tasks.title(index);
        if (title.isEmpty()) return;
        if (step < 0) view.show(tr("Task done: {0}", title), NOTICE_SECONDS);
        else if (step == 1) view.show(tr("New task: {0}", title), NOTICE_SECONDS);
        sound(step < 0 ? "level" : "page");
    }

    private void happened(GameEvent event) {
        view.event(event);
        company.happened(event);
        ScriptException mistake = ScriptNews.mistake(event);
        if (mistake != null) {
            Entity of = session.level().entity(event.entity());
            String said = tr("The script of {0} stopped at line {1}: {2}", of == null ? "?" : of.name, mistake.line, tr(mistake.text, mistake.values));
            view.show(said, NOTICE_SECONDS);
            // Whoever makes the level reads it again back in the editor, and the first one is the one to mend.
            if (editor != null && !remote && problem.isEmpty()) problem = said;
        }
        String news = view.message().isEmpty() && quest() != null ? quest().said(event) : null;
        if (news != null) view.show(news, 2);
        if (event.name().equals("task")) task(event.entity(), (int) event.amount());
        if (event.name().equals("pick") && event.entity() == session.client().player()) items.got(view.looks.items.at((int) event.amount()));
        if (event.name().equals("found") && event.entity() == session.client().player()) items.found(Goods.at((int) event.amount()));
        items.deeds.event(event, session.client().player(), session.client().entities(), session.client().stats());
        events.post(event);
    }

    /** The statistics and the advancements begin to count this match. */
    private void follow() {
        Scene level = session.level();
        boolean keeps = editor == null, own = playing != null && !remote;
        items.game(own || !keeps ? "game:" + game().id() : remote ? "guest:" + matchName : "", view.looks, GameRules.of(level));
        items.deeds.begin(level, own, playedSeed != null && playedSeed == Dungeons.today(), keeps);
        if (own || !keeps) items.deeds.book.begin("game:" + game().id(), game().name(), own ? playing : project.level(), level, keeps);
        // The host does not say which of its levels this is.
        else if (remote && !level.all(Advancement.class).isEmpty()) items.deeds.book.begin("guest:" + matchName, matchName, "", level, true);
        else items.deeds.book.begin();
    }

    private void endMatch(boolean won) {
        if (!announced) return;
        announced = false;
        events.post(new MatchEnded(won));
    }

    private void leave() {
        ended();
        cancel();
        jumping(input, false);
        endMatch(false);
        if (returning != null) returning.cancel();
        returning = null;
        company.end();
        items.deeds.end();
        if (session != null) session.close();
        plugged.leave();
        session = null;
        playing = null;
        playedSeed = null;
        view = null;
        loading = null;
        bot = null;
        hands = null;
        pause(false);
        audio.stop();
        undress();
        // The next level may be another one, and the title may have changed.
        if (title != null && !choosing) gameAction(this::showTitle);
    }

    private void undress() {
        items.end();
        hud = normalHud;
        // The list of levels goes on with the words of its game, whatever was played.
        language.game(choosing || title != null ? listed : Language.Words.NONE);
        dressed();
        noticeSeconds = 0;
        if (problem.isEmpty()) return;
        // Whoever makes the game reads it once more, where there is time.
        if (editor != null) editor.message(problem);
        else message = problem;
        problem = "";
    }

    private void pause(boolean on) {
        paused = on;
        options = false;
        items.close();
        settingsWindow.close();
        typing.close();
        company.write(false);
        context();
    }

    /** Opens or closes the line of the chat. The hero stands still meanwhile. */
    private void chat(boolean open) {
        company.write(open);
        typing.close();
        if (open && input.pad()) typing.open("", Chat.MAX, this::say);
        context();
    }

    /** Where the player writes to the others, or null. */
    public UiView.Rect chatBox() {
        return company.box(width, height, pixel());
    }

    /** What was written there, which may be nothing. */
    public void say(String text) {
        company.send(text);
        chat(false);
    }

    /** Whether the list of players is on screen. A game of a plugin that uses its key only has it with the chat. */
    private boolean listed() {
        return company.here() && !paused && !items.isOpen() && !watching() && (company.writing() || input().down(LIST) && input().rivals(LIST, input().pad()).isEmpty());
    }

    private void drawCompany(UiPainter painter) {
        company.drawChat(painter, width, height, pixel(), letters());
        if (listed()) company.drawList(painter, status(), width, height, pixel(), mouseX, mouseY);
    }

    /** With a window open the keys and the mouse do not reach the hero, who stands still while the match goes on. */
    private void context() {
        input.context(paused || items.isOpen() || choosesHero() || company.writing() ? "menu" : "game");
        if (plugged.match() != null) plugged.pause(paused || company.writing());
    }

    /** Whether the hero can use items now. */
    private boolean handsFree() {
        return session != null && view != null && !paused && !closed() && !over() && view.scene() == null && !choosesHero();
    }

    private Things.Skin ownSkin() {
        return company.skin(session == null ? 0 : session.client().player());
    }

    /** Whether everybody watches a scene, and the interface of the match is not there. */
    private boolean watching() {
        return view != null && view.scene() != null && !closed();
    }

    /** What the corner of a scene says. With several players it tells how many want to go on. */
    private String skip() {
        int skips = (int) stat("sceneSkips", 0), needs = (int) stat("sceneNeeds", 1);
        if (view.sceneTime() < CrystalDepthsGame.NO_SKIP) return "";
        if (stat("sceneSkip", 0) > 0) return tr("Waiting for the others: {0} of {1}", skips, needs);
        return needs > 1 ? tr("{0}  Skip ({1} of {2})", input.label("interact"), skips, needs) : tr("{0}  Skip", input.label("interact"));
    }

    /** The keys of the camera, of the map and of the advancements. */
    private boolean look(String key) {
        if (input.is("turn left", key)) view.turn(-1);
        else if (input.is("turn right", key)) view.turn(1);
        else if (input.is("zoom", key)) view.zoom();
        else if (input.is("advancements", key) && items.texts.rules.advancements) items.openFeats(true);
        else if (input.is("tasks", key)) items.openTasks();
        else if (input.is("map", key) && map() != null) {
            settings.noMap = !settings.noMap;
            sound("page");
            saveSettings();
        } else return false;
        return true;
    }

    /** The one of the level of this match, or null when it is a row of rooms. */
    private QuestPanel quest() {
        if (quest == null && session != null && session.level() != null) quest = new QuestPanel(session.level(), session.goal(), language);
        if (quest != null && quest.contest == null && session != null) {
            quest.contest = ContestPanel.of(session.level(), session.goal(), language, this::client);
            if (quest.contest != null) quest.contest.own = RuleHud.about(hud.view().document(), "team", "rival.");
        }
        return quest;
    }

    private MiniMap map() {
        Rooms rooms = session == null ? null : session.rooms();
        if (rooms == null || !rooms.free()) return null;
        if (mapped != rooms) map = new MiniMap(rooms);
        mapped = rooms;
        return map;
    }

    /** Whether the box with the keys is there. */
    private boolean tips() {
        return view != null && view.time() > INTRO_SECONDS && view.time() < TIPS_SECONDS && !paused && !heroes.isOpen() && !over() && !listed() && !tipsHidden && stat("respawn", 0) <= 0;
    }

    /** A message of the match. The name of an enemy of the game and what it says are two texts, and each one has its translation. */
    private String said(String message) {
        String text = tr(message);
        GameFoe who = text.equals(message) ? view.foes.speaker(message) : null;
        return who == null ? text : tr(who.name) + OwnFoes.SAYS + tr(message.substring(who.name.length() + OwnFoes.SAYS.length()));
    }

    private void drawMap(UiPainter painter) {
        float pixel = pixel(), y = 6 * pixel;
        if (map() != null && !settings.noMap) {
            map.looking = view.angle == Angle.BEHIND ? view.camera.yaw : Float.NaN;
            map.draw(painter, width, pixel, session.client().stats(), session.client().entities().values(), session.client().player(), dots -> {
                company.marks(dots);
                if (quest() != null) quest().marks(session.client().stats(), view::moved, dots, sight);
            }, sight);
            y += MiniMap.SIZE * pixel;
            arrows.block(new UiView.Rect(width - (MiniMap.SIZE + 8) * pixel, 0, (MiniMap.SIZE + 8) * pixel, y));
        }
        // The list of the players is wide, and it would be read through it.
        if (listed()) return;
        items.statuses.draw(painter, session.client().stats(), width - (map() != null && !settings.noMap ? MiniMap.SIZE + 10 : 4) * pixel, 6 * pixel, pixel);
        // The counter of a goal has the middle of the top.
        if (quest() != null) y = Math.max(y, quest().under(session.client().stats()) * pixel);
        float tips = y;
        y = items.tasks.corner(painter, width, y + 2 * pixel, pixel, letters(), tips() ? hud.view().box("Skills") : null);
        if (y > tips + 2 * pixel) arrows.block(new UiView.Rect(items.tasks.right - 124 * letters(), tips, 124 * letters(), y - tips));
        // In a narrow window they would be under the messages.
        if ((y <= tips + 2 * pixel || width > 400 * pixel) && view.time() > INTRO_SECONDS && view.time() < TIPS_SECONDS) {
            String left = input.label("turn left"), right = input.label("turn right"), zoom = input.label("zoom"), chat = input.label(CHAT), mark = input.label("mark");
            String keys = map() == null ? tr("{0} {1}  Turn    {2}  Zoom", left, right, zoom) : tr("{0} {1}  Turn    {2}  Zoom    {3}  Map", left, right, zoom, input.label("map"));
            if (session.goal() != null && session.goal().jump() > 0) keys = tr("{0}  Jump", input.label("jump")) + "    " + keys;
            float letters = letters(), wide = Math.min(260 * letters, width - 8 * pixel), from = items.tasks.right - 4 * pixel - wide;
            String others = !company.here() ? "" : input.pad() ? tr("{0}  Chat and players    {1}  Mark", chat, mark) : tr("{0}  Chat    {1}  Players    {2}  Mark", chat, input.label(LIST), mark);
            float longest = painter.textWidth(keys, 10 * letters, false), most = Math.min(wide, Math.max(longest, painter.textWidth(others, 10 * letters, false)));
            // A long message has two or three lines, and it goes first.
            if (reaches(from + wide - most, y)) return;
            painter.text(keys, from, y, wide, 8 * letters, 10 * letters, GuiColors.WHITE, false, 2, 1);
            if (company.here()) {
                painter.text(others, from, y + 9 * letters, wide, 8 * letters, 10 * letters, GuiColors.WHITE, false, 2, 1);
                longest = Math.max(longest, painter.textWidth(others, 10 * letters, false));
            }
            longest = Math.min(longest, wide);
            arrows.block(new UiView.Rect(from + wide - longest, y, longest, (company.here() ? 19 : 10) * letters));
        }
    }

    /** Whether the box of a message comes as far as what is written from there to the right. */
    private boolean reaches(float x, float y) {
        UiView.Rect box = words;
        return box != null && box.x() + box.width() > x && box.y() + box.height() > y;
    }

    /** The part of its place that a message takes, or null. */
    private UiView.Rect message(UiPainter painter) {
        UiView.Rect box = hud.view().seen("Message");
        if (box == null || view == null) return null;
        float letters = letters();
        String text = noticeSeconds > 0 ? problem : said(view.message());
        List<String> lines = Skin.wrap(painter, text, 10 * letters, box.width() - 16 * letters);
        float wide = 0;
        for (String line : lines) wide = Math.max(wide, painter.textWidth(line, 10 * letters, false));
        wide = Math.min(box.width(), wide + 20 * letters);
        return new UiView.Rect(box.x() + (box.width() - wide) / 2, box.y(), wide, (18 + 9 * lines.size()) * letters);
    }

    /** A key such as {@code key.i}, or a button of the mouse or of a gamepad, was pressed. Returns true when it was for a window or the items, and then it is not for {@link #input()}. */
    public boolean key(String key, boolean repeat) {
        boolean ofPad = Keys.ofPad(key);
        if (!ofPad) device(false);
        if (settingsWindow.waiting()) {
            if (!repeat) settingsWindow.give(key);
            return true;
        }
        if (typing.isOpen()) {
            if (key.equals("key.backspace")) typing.erase();
            else if (key.equals("key.enter")) typing.finish();
            else go(key);
            return true;
        }
        if (settingsWindow.isOpen()) {
            go(key);
            return true;
        }
        if (company.writing()) return true;
        // Enter also opens the chat, but in the window of the hero and in that of the improvements it answers.
        boolean windowed = items.isOpen() && !items.gathers();
        if (!repeat && company.here() && !loading() && !watching() && !paused && !windowed && !(key.equals("key.enter") && (choosesHero() || items.gathers())) && input().only(CHAT, key)) {
            chat(true);
            return true;
        }
        if (!repeat && company.here() && !loading() && !watching() && !paused && !windowed && teams() && input.only(TEAM_CHAT, key)) {
            chat(true);
            company.whisper();
            return true;
        }
        if (go(key)) return true;
        if (choosesHero()) {
            if (!repeat && key.equals("key.enter")) {
                sound("click");
                action("hero take");
                return true;
            }
            if (!repeat && heroes.key(key)) {
                context();
                return true;
            }
        }
        if (!repeat && items.isOpen() && input.is("take", key)) {
            clicked(mouseX, mouseY, true, false);
            return true;
        }
        if ((items.isOpen() || handsFree()) && items.key(key, repeat)) return true;
        return handsFree() && !repeat && look(key);
    }

    /** Returns true when a window took the text. */
    public boolean typed(String text) {
        if (typing.isOpen()) {
            typing.write(text);
            return true;
        }
        items.typed(text);
        return items.isOpen();
    }

    /** Up is more than 0. Returns true when the wheel moved something. */
    public boolean scroll(float amount) {
        if (settingsWindow.isOpen()) {
            settingsWindow.scroll(amount);
            return true;
        }
        if (company.writing()) {
            company.scroll(amount);
            return true;
        }
        Shown shown = shown();
        if (shown != null) list.scroll(shown.box, pixel(), shown.rows.size(), -amount);
        if (shown != null) return true;
        if (!items.isOpen() && !handsFree()) return false;
        items.scroll(amount);
        return true;
    }

    /** Escape. Returns false when the platform should close the demo. */
    public boolean back() {
        if (opening != null) return true;
        if (typing.isOpen()) {
            typing.close();
            if (company.writing()) chat(false);
            return true;
        }
        if (settingsWindow.waiting()) {
            settingsWindow.unbind();
            return true;
        }
        if (focus.grabbed) {
            focus.grabbed = false;
            return true;
        }
        if (settingsWindow.isOpen()) {
            settingsWindow.close();
            return true;
        }
        if (starting != null) {
            leave();
            return true;
        }
        if (company.writing()) {
            chat(false);
            return true;
        }
        if (items.isOpen() && !items.gathers()) {
            items.back();
            return true;
        }
        if (options) {
            options = false;
            return true;
        }
        if (choosing()) {
            if (joining) joining = false;
            else if (beginning) beginning = false;
            else if (choosing) closeLevels();
            else if (title != null) {
                title = null;
                language.game(Map.of());
                dressed();
            } else if (naming) gameAction(this::browse);
            else if (browsing) browsing = false;
            else if (showingPlugins) showingPlugins = false;
            else showingPlugged = false;
            message = "";
            sureToDelete = false;
            return true;
        }
        if (!inMatch()) return false;
        if (choosesHero() && heroes.improving()) {
            improve(false);
            return true;
        }
        if (closed() || over()) leave();
        else pause(!paused);
        return true;
    }

    /** Returns true if the click was for the interface. */
    public boolean click(float x, float y) {
        return click(x, y, false, false);
    }

    /** The same with Shift held, or the second of two quick clicks. */
    public boolean click(float x, float y, boolean shift, boolean twice) {
        realX = x;
        realY = y;
        device(false);
        focus.clear();
        return clicked(x, y, shift, twice);
    }

    private boolean clicked(float x, float y, boolean shift, boolean twice) {
        place(x, y);
        if (typing.isOpen()) {
            if (!typing.board.click(x, y) && listed()) company.click(x, y);
            return true;
        }
        if (settingsWindow.isOpen()) {
            settingsWindow.click(x, y);
            return true;
        }
        if (items.isOpen()) {
            items.click(x, y, shift, twice);
            return true;
        }
        if (listed() && company.click(x, y) || company.writing()) return true;
        if (clickList(x, y, twice)) return true;
        String action = inMatch() || onTitle() ? windows.click(x, y) : menu.click(x, y);
        boolean covered = inMatch() && covered();
        if (action == null && !covered && !watching()) action = session != null ? hud.view().click(x, y) : onTitle() ? title.view().click(x, y) : null;
        if (action != null) {
            // The one that changes the volume is heard with the new one.
            boolean volume = action.equals("sound");
            String heard = action.endsWith(" previous") || action.endsWith(" next") ? "page" : "click";
            if (!volume) sound(heard);
            action(action);
            if (volume) sound(heard);
        }
        return action != null || !inMatch() || covered;
    }

    /** Where the mouse is. While it does not move, what is chosen without it and the aim of a gamepad stay. */
    public void pointer(float x, float y) {
        boolean moved = x != realX || y != realY;
        if (!moved && (input.pad() || focus.on())) return;
        realX = x;
        realY = y;
        if (moved) {
            device(false);
            focus.clear();
        }
        place(x, y);
    }

    private void place(float x, float y) {
        mouseX = x;
        mouseY = y;
        if (sliding) slide();
        items.pointer(x, y);
        settingsWindow.pointer(x, y);
    }

    /** The size of the interface in the options of Minecraft: how many pixels of the screen each one of its own takes, or 0 for the largest that fits. */
    public void guiScale(int chosen) {
        guiScale = chosen;
    }

    /** The one of this interface, which follows the other. */
    public int pixel() {
        return Math.max(1, (int) GuiSprites.unit(width, height, guiScale));
    }

    /** Sizes are screen pixels. */
    public void frame(float seconds, float screenWidth, float screenHeight) {
        width = screenWidth;
        height = screenHeight;
        layout();
        readPad(seconds);
        if (unsaved && !settingsWindow.holds()) {
            unsaved = false;
            saveSettings();
        }
        saidSeconds = message.isEmpty() ? 0 : message.equals(said) ? Math.max(0, saidSeconds - seconds) : NOTICE_SECONDS;
        said = message;
        // It waits while something else is in its place, or nobody would read it.
        if (!loading() && !watching() && !(choosesHero() && heroes.choosing()) && !listed()) noticeSeconds = Math.max(0, noticeSeconds - seconds);
        copiedSeconds = Math.max(0, copiedSeconds - seconds);
        loadingSeconds = loading() ? loadingSeconds + seconds : 0;
        tellStopped();
        if (opening != null) {
            if (!opening.isDone()) return;
            opened();
        }
        if (starting != null) {
            try {
                begun();
            } catch (IOException | RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING, "The match cannot start", e);
                leave();
                unborn = trying;
                message = e instanceof IOException io ? why(io) : tr("Cannot play: {0}", language.sentence(String.valueOf(e.getMessage())));
                if (editor != null) editor.message(message);
            }
            if (starting != null) return;
        }
        comeBack(seconds);
        boolean wrote = company.writing();
        company.update(watching() ? 0 : seconds);
        if (wrote && !company.writing()) chat(false);
        if (plugged.match() != null) {
            plugged.frame(seconds, width, height, mouseX, mouseY);
            if (notes != null && plugged.match() != null && plugged.match().view() != null) notes.frame(seconds, rayTracing(), plugged.match().client(), null, met);
            leaveFailed();
            return;
        }
        if (session == null) {
            if (editor != null) {
                editor.guiScale(guiScale);
                editor.update(seconds, width, height);
            }
            return;
        }
        try {
            // Nobody else is in the match of who plays alone, so it stops with them.
            boolean rests = paused && session.alone();
            if (!waits() && !rests) session.update(seconds, this::sendInput);
            // The level may come from the server, so the view waits for it.
            if (view == null && session.client().phase() == GameClient.Phase.PLAYING) {
                view = prepared();
                if (view != null) {
                    view.skins(company::skin);
                    view.sight(sight);
                }
            }
            if (view != null && !announced && !entered) {
                entered = true;
                jumping(input, session.goal() != null && session.goal().jump() > 0);
                heroes.begin(HeroKind.of(session.level(), true), settings.hero);
                company.kinds = heroes.kinds();
                company.sides = Sides.of(session.goal());
                dress();
                follow();
                if (notes != null && notes.cuts == 0) notes.what += (remote ? ", " + (levelName != null ? levelName : "Crystal Depths, depth " + ((int) stat("depth", 0) + 1)) : "") + ", " + session.difficulty().id + ", " + session.level().entities().size() + " objects";
                announced = true;
                events.post(new MatchStarted(playing != null ? playing : editor != null ? project.level() : "", remote));
                early.forEach(this::happened);
                early.clear();
            }
            if (view != null && view.angle == Angle.BEHIND && !rests) steer(seconds);
            if (view != null) view.update(session.client(), rests ? 0 : seconds);
            if (notes != null && view != null && !rests) notes.frame(seconds, rayTracing(), session.client(), session.predictor(), met);
            // Nobody sees what they write there.
            if (watching() && company.writing()) chat(false);
            boolean asked = choosesHero();
            heroes.update(seconds);
            if (asked != inputWaits) context();
            inputWaits = asked;
            items.update(seconds);
            items.deeds.update(session.client().player(), session.client().entities(), session.client().stats(), items.bag, rests ? 0 : seconds);
            // What ended the match has to be seen.
            boolean told = teams() && over() && !closed() && view != null && view.scene() == null;
            if (items.isOpen() && !handsFree() && !(told && items.gathers())) items.close();
            if (handsFree() || told) items.gather();
            if (handsFree()) items.converse();
            if (stat("won", 0) > 0) endMatch(true);
            else if (closed() || over()) endMatch(false);
        } catch (RuntimeException e) {
            // Another computer may send anything: whatever fails ends this match, not Minecraft.
            LOG.log(System.Logger.Level.ERROR, "The match failed", e);
            if (notes != null) notes.end = "with an error";
            session.forget();
            leave();
            message = e instanceof UnknownComponentException ? tr("Cannot play: {0}", language.sentence(e.getMessage())) : tr(FAILED);
            if (editor != null) editor.message(message);
            return;
        }
        if (!session.client().token().isEmpty()) token = session.client().token();
    }

    /** With a villager or an enchanting table in front the key opens its window. What to do there is asked for with orders. */
    private void deal() {
        Scene level = session.level();
        int trader = (int) stat("trader", 0) - 1, table = (int) stat("table", 0) - 1;
        if (level == null || trader < 0 && table < 0) return;
        List<Merchant> merchants = level.all(Merchant.class);
        List<Enchanter> tables = level.all(Enchanter.class);
        if (trader >= 0 && trader < merchants.size()) items.openTrade(merchants.get(trader), trader);
        else if (table >= 0 && table < tables.size()) items.openEnchant(tables.get(table), table);
    }

    /** Turns the camera behind the hero: the pointer when it is far from the middle, or the right stick. Whoever only looks sees where the hero does. */
    private void steer(float seconds) {
        EntityState me = session.client().entities().get(session.client().player());
        if (bot != null) {
            if (me != null) view.trail(me.yaw(), seconds);
        } else if (handsFree() && !items.isOpen() && !company.writing() && stat("respawn", 0) <= 0) view.steer(input.pad() ? pads.aimX() : Angle.turning(mouseX, width), seconds);
    }

    /** How far the pointer is, for an ability that happens there. The one of a gamepad is at the height of the arms, see {@link #aim}. */
    private int pointer(EntityState me) {
        Vector3f at = view.angle.place(view.camera, mouseX, mouseY, width, height, me, input.pad() ? 0.9f : 0);
        return at == null ? 0 : Orders.pointer((float) Math.hypot(at.x - me.x(), at.z - me.z()));
    }

    private void sendInput() {
        if (view == null) return;
        if (bot != null) {
            if (hands != null) hands.tick();
            else bot.tick();
            // The bot leaves the improvements to whoever watches it.
            if (input.pressed("improve") && handsFree()) improve(true);
            input.endFrame();
            return;
        }
        GameClient client = session.client();
        if (over()) {
            EntityState still = client.entities().get(client.player());
            client.input(0, 0, still == null ? 0 : still.yaw(), 0);
            input.endFrame();
            return;
        }
        EntityState me = client.entities().get(client.player());
        if (watching()) {
            client.input(0, 0, me == null ? 0 : me.yaw(), input.pressed("interact") ? CrystalDepthsGame.INTERACT : 0);
            input.endFrame();
            return;
        }
        float x = input.axis("left", "right"), z = input.axis("up", "down");
        float sin = (float) Math.sin(view.camera.yaw), cos = (float) Math.cos(view.camera.yaw), aim = me == null ? 0 : me.yaw();
        if (me != null && !paused && !items.isOpen() && !choosesHero()) {
            aim = view.angle.aim(view.camera, mouseX, mouseY, width, height, pixel(), me, client.entities().values(), this::target);
        }
        if (stat("help", 0) <= 0) input.stop("interact");
        int buttons = (!settings.comfort.once && input.down("attack") || input.pressed("attack") ? CrystalDepthsGame.ATTACK : 0) | (input.pressed("spin") ? CrystalDepthsGame.SPIN : 0) | (input.pressed("ability2") ? CrystalDepthsGame.SECOND : 0)
                | (input.pressed("potion") ? CrystalDepthsGame.POTION : 0) | (input.pressed("interact") || input.down("interact") && stat("help", 0) > 0 ? CrystalDepthsGame.INTERACT : 0)
                | (input.pressed("dodge") ? CrystalDepthsGame.DODGE : 0) | (input.pressed("jump") ? CrystalDepthsGame.JUMP : 0) | (input.down("dive") || input.pad() && input.down("dodge") ? CrystalDepthsGame.DIVE : 0);
        // The client sends nothing before the first news of the match, and the server does not listen to a fallen hero: the orders wait.
        if (client.phase() == GameClient.Phase.PLAYING && !client.stats().isEmpty() && stat("respawn", 0) <= 0) buttons |= items.bag.next();
        if (me != null && heroes.pointed(buttons)) buttons |= pointer(me);
        client.input(x * cos + z * sin, z * cos - x * sin, aim, buttons);
        if (input.pressed("interact") && !items.isOpen()) deal();
        if (input.pressed("improve") && handsFree()) improve(true);
        if (input.pressed("mark")) company.mark(view.angle, view.camera, mouseX, mouseY, width, height, pixel(), DepthsBot::enemy);
        input.endFrame();
    }

    public void drawInterface(UiPainter painter) {
        drawAll(painter);
        if (editor() != null || loading()) return;
        if (typing.isOpen()) typing.draw(painter, width, height, pixel(), mouseX, mouseY);
        drawFocus(painter);
    }

    /** The windows of the engine over a match or a title, or the one of the options that is open. */
    private void drawWindows(UiPainter painter) {
        if (settingsWindow.isOpen()) settingsWindow.draw(painter, width, height, pixel(), mouseX, mouseY);
        else windows.draw(painter, mouseX, mouseY);
    }

    private void drawAll(UiPainter painter) {
        if (loading()) {
            // What takes no time does not blink.
            if (loadingSeconds > 0.1f) LoadingBar.draw(painter, tr("Loading"), starting != null || opening != null ? 0 : session == null ? 0.5f : loaded, width, height, pixel());
            if (paused) drawWindows(painter);
            return;
        }
        if (plugged.match() != null) {
            plugged.match().drawInterface(painter);
            leaveFailed();
            if (plugged.match() == null) return;
            drawCompany(painter);
            drawWindows(painter);
            return;
        }
        if (session == null && editor != null) {
            editor.drawInterface(painter);
            return;
        }
        if (session == null && settingsWindow.isOpen()) {
            drawWindows(painter);
            return;
        }
        if (session == null && items.isOpen()) {
            items.draw(painter, width, height, pixel(), mouseX, mouseY);
            return;
        }
        if (session == null) {
            (onTitle() ? title.view() : menu).draw(painter, mouseX, mouseY);
            if (onTitle()) windows.draw(painter, mouseX, mouseY);
            Shown shown = shown();
            if (shown != null) list.draw(painter, shown.box, pixel(), shown.rows, shown.chosen, shown.action != null, mouseX, mouseY);
            return;
        }
        if (watching()) {
            overlay.draw(painter, view.scene(), view.sceneTime(), 0, 0, width, height, pixel(), text -> Mobs.names().contains(text.strip()) ? items.texts.mob(text.strip()) : tr(text), paused ? "" : skip());
            drawWindows(painter);
            return;
        }
        if (choosesHero() && heroes.choosing()) {
            drawChoice(painter);
            return;
        }
        if (view != null) {
            view.drawBars(painter, session.client(), width, height, pixel(), letters() / pixel());
            arrows.begin(width, height, letters());
            company.drawWorld(painter, arrows, view.camera, width, height, letters());
            EntityState me = session.client().entities().get(session.client().player());
            if (quest() != null && me != null && !over() && !covered()) quest().drawWorld(painter, view::moved, arrows, view.camera, session.client().stats(), me, width, height, letters(), sight);
        }
        boolean covered = covered() || items.isOpen();
        makeRoom(painter);
        hud.view().draw(painter, covered ? -1 : mouseX, covered ? -1 : mouseY);
        if (view != null && !over() && !covered()) drawMap(painter);
        if (!over()) items.drawHotbar(painter, hud.view(), width, height, pixel());
        if (!over()) breath(painter);
        if (quest() != null && !over() && !listed()) quest().draw(painter, session.client().stats(), width, pixel(), letters(), sight);
        if (!over()) heroes.draw(painter, hud.view(), height, pixel(), letter("spin"), letter("ability2"));
        float raised = over() || closed() || listed() ? 0 : stat("raise" + session.client().player(), 0);
        if (raised > 0) Company.progress(painter, width / 2, height / 4 + 52 * pixel(), pixel(), raised);
        drawCompany(painter);
        if (view != null && !over() && !covered && !listed()) drawArrows(painter);
        items.draw(painter, width, height, pixel(), mouseX, mouseY);
        if (choosesHero()) drawChoice(painter);
        else drawWindows(painter);
        items.drawToasts(painter, width, pixel(), !over());
    }

    /** Where a part of the HUD is, for tests. */
    UiView.Rect box(String name) {
        return hud.view().box(name);
    }

    /** Once everything else is there. The map and the keys said where they are when they were drawn. */
    private void drawArrows(UiPainter painter) {
        float pixel = pixel(), letters = letters();
        arrows.block(company.written());
        if (quest() != null) arrows.block(quest().bars(pixel));
        if (tips()) arrows.block(hud.view().box("Skills"));
        // What the corner says of the hero, and what there is to do.
        arrows.block(new UiView.Rect(0, 0, 76 * pixel, 48 * pixel));
        arrows.block(written(painter, hud.view().seen("Objective"), objective()));
        arrows.block(written(painter, hud.view().seen("Hint"), hint()));
        arrows.block(windows.seen("Boon hint"));
        arrows.cover(words);
        arrows.block(written(painter, windows.seen("Stuck hint"), tr(STUCK)));
        arrows.draw(painter);
    }

    /** The part with letters of a box that has them in the middle. */
    private UiView.Rect written(UiPainter painter, UiView.Rect box, String text) {
        if (box == null) return null;
        float wide = Math.min(box.width(), painter.textWidth(text, 10 * letters(), false));
        return new UiView.Rect(box.x() + (box.width() - wide) / 2, box.y(), wide, box.height());
    }

    /** The bubbles of Minecraft over the bar, while the head of the hero is under water, and the key that dives while they swim. */
    private void breath(UiPainter painter) {
        float air = stat("air", 1), pixel = pixel();
        if (air >= 1 || stat("respawn", 0) > 0 || covered() || items.isOpen()) return;
        int left = Math.clamp((int) Math.ceil(air * 10), 0, 10);
        float x = width / 2 + 10 * pixel, y = height - 54 * pixel;
        for (int i = 0; i < 10; i++) {
            // They go from the left end, and the one that goes bursts.
            boolean full = i < left;
            String picture = full ? i == left - 1 && air * 10 - i < 0.25f ? "gui:hud/air_bursting" : "gui:hud/air" : "gui:hud/air_empty";
            float at = x + (9 - i) * 8 * pixel;
            if (!Skin.draw(painter, picture, at, y, 9 * pixel, 9 * pixel) && full) painter.rect(at + pixel, y + pixel, 7 * pixel, 7 * pixel, 3 * pixel, 0xFF7FB8FF);
        }
    }

    /** The windows of {@link HeroScreens}. */
    private void drawChoice(UiPainter painter) {
        windows.draw(painter, mouseX, mouseY);
        Shown shown = shown();
        list.draw(painter, shown.box, pixel(), shown.rows, shown.chosen, true, mouseX, mouseY);
        if (heroes.choosing()) heroes.drawAbilities(painter, windows, pixel());
        if (heroes.choosing()) drawCompany(painter);
    }

    // ---- Without a mouse ----

    /** The gamepad, which is read in each frame. */
    public void pad(Pad pad) {
        this.pad = pad;
    }

    /** What a key is called on this keyboard, or null when the platform does not know. */
    public void keyNames(UnaryOperator<String> names) {
        keyNames = names;
        input.renamed();
    }

    /** Hears what was written for a box without a keyboard: {@code address}, {@code seed} or {@code name}. The platform shows it in its box. */
    public void boxes(BiConsumer<String, String> written) {
        boxes = written;
    }

    private void fill(String box, String text) {
        switch (box) {
            case "address" -> address(text);
            case "seed" -> seed(text);
            default -> gameName(text);
        }
    }

    /** The box that was chosen without the mouse, or null. */
    public String box() {
        return focus.on() && focus.last().name().startsWith(BOX) ? focus.last().name().substring(BOX.length()) : null;
    }

    /** Whether a button was chosen without the mouse, and not one of the boxes. */
    public boolean choosesButton() {
        return inMenu() && focus.on() && box() == null;
    }

    /** Whether the player used a gamepad last. */
    public boolean usesPad() {
        return input.pad();
    }

    /** Whether the window of the controls waits for a key. It gets this button of the mouse, which is then for nobody else. */
    public boolean asks(String button) {
        if (!settingsWindow.waiting()) return false;
        settingsWindow.give(button);
        return true;
    }

    /** Whether the window of the options or the letters are over everything, and take all the keys. */
    public boolean overlaid() {
        return typing.isOpen() || settingsWindow.isOpen();
    }

    /** What an input is called for the player. */
    private String named(String name) {
        if (name.isEmpty()) return tr("Not bound");
        String written = Keys.written(name, pads.style()), word = Keys.word(name, pads.style());
        if (written != null) return written;
        if (word != null) return tr(word);
        if (name.startsWith("mouse.")) return tr("Mouse {0}", name.substring(6));
        String known = keyNames.apply(name);
        return known == null || known.isBlank() ? Keys.plain(name) : shorter(known.strip(), 24);
    }

    /** What is written on the key of an action, for a small place. The buttons of the mouse have no letter, so another one is better. */
    private String letter(String action) {
        if (input.pad()) return input.label(action);
        for (String name : input.inputs(action)) if (name.startsWith("key.")) return shorter(named(name), 5);
        return "";
    }

    /** What was used last: a gamepad, or the keys and the mouse. */
    private void device(boolean ofPad) {
        if (input.pad() == ofPad) return;
        input.pad(ofPad);
        if (plugged.input() != null) plugged.input().pad(ofPad);
    }

    /** The options about how a match looks, sounds and plays go where they are used. */
    private void comfort() {
        sight.set(settings.comfort);
        if (view != null) view.sight(sight);
        if (project != null) project.still = settings.comfort.still;
        input.toggles("attack", settings.comfort.attackStays && !settings.comfort.once);
        input.toggles("interact", settings.comfort.helpStays);
        for (InputMap each : plugged.input() == null ? List.of(input) : List.of(input, plugged.input())) each.toggles(LIST, settings.comfort.listStays);
        unsaved = true;
    }

    /** The pixel of the plain texts of a match. */
    float letters() {
        return pixel() * UiView.grown(pixel(), settings.comfort.texts);
    }

    private void readPad(float seconds) {
        boolean was = pads.connected();
        Keys.Style style = pads.style();
        pads.read(pad, seconds);
        aimed = Math.max(0, aimed - seconds);
        if (pads.style() != style) {
            input.renamed();
            if (plugged.input() != null) plugged.input().renamed();
        }
        if (was && !pads.connected()) unplugged();
        if (pads.moved()) device(true);
        if (editor() != null) {
            // It needs a mouse. Whoever got in without one can get out.
            for (int i = 0; i < pads.pressed(); i++) if (pads.pressed(i).equals("pad.start") || pads.pressed(i).equals("pad.b")) editor.exit();
            return;
        }
        for (int i = 0; i < pads.pressed(); i++) if (!button(pads.pressed(i))) input().press(pads.pressed(i));
        if (windowed() && pads.connected()) {
            if (pads.stepX() != 0 || pads.stepY() != 0) walk(pads.stepX(), pads.stepY());
            turned += pads.aimY() * seconds * 12;
            int steps = (int) turned;
            turned -= steps;
            if (steps != 0 && !typing.isOpen() && (settingsWindow.isOpen() || !items.isOpen() || items.scrolls())) scroll(-steps);
        }
        pads.feed(input());
        steady();
    }

    /** The match of who plays alone waits as it does for Escape. The others go on, and nobody can stop them. */
    private void unplugged() {
        input().releaseAll();
        if (!input.pad()) return;
        device(false);
        focus.clear();
        boolean alone = session != null ? !remote && session.port() == 0 : plugged.match() != null && !plugged.remote() && invitation() == null;
        if (alone && !windowed()) pause(true);
        message = tr("The gamepad was disconnected");
    }

    /** Whether there is something to choose on the screen, and the hero does not hear the keys. */
    boolean windowed() {
        return typing.isOpen() || settingsWindow.isOpen() || items.isOpen() || company.writing() || (inMatch() ? covered() || over() : editor == null);
    }

    /** A button of the gamepad. Returns false when it is for the hero. */
    private boolean button(String name) {
        if (settingsWindow.waiting()) {
            settingsWindow.give(name);
            return true;
        }
        if (name.equals("pad.start")) {
            if (typing.isOpen()) typing.finish();
            else back();
            return true;
        }
        if (!windowed()) return key(name, false);
        boolean items = !typing.isOpen() && !settingsWindow.isOpen() && this.items.isOpen();
        switch (name) {
            case "pad.a" -> press();
            case "pad.b" -> back();
            case "pad.lb", "pad.rb" -> {
                int step = name.equals("pad.lb") ? -1 : 1;
                if (!items || !this.items.page(step)) next(step);
            }
            default -> {
                if (typing.isOpen() && name.equals("pad.x")) typing.erase();
                else if (typing.isOpen() && name.equals("pad.y")) typing.write(" ");
                else if (settingsWindow.isOpen() && name.equals("pad.x") && focus.on()) settingsWindow.unbind(focus.last().name().substring(1 + focus.last().name().indexOf(' ')));
                else if (items) key(name, false);
            }
        }
        return true;
    }

    /** The keys that go through a window. Returns false when this one is for something else. */
    private boolean go(String key) {
        // A key may arrive before the first frame of what it opened.
        if (width <= 0) return false;
        if (windowed()) layout();
        switch (key) {
            case "key.left" -> {
                return walk(-1, 0);
            }
            case "key.right" -> {
                return walk(1, 0);
            }
            case "key.up" -> {
                return walk(0, -1);
            }
            case "key.down" -> {
                return walk(0, 1);
            }
            case "key.tab", BACK_TAB -> {
                // It closes the bag, and turns the pages of what has some.
                if (!windowed() || items.isOpen() && !settingsWindow.isOpen() && (items.walks() || input.is("bag", "key.tab") && !items.scrolls())) return false;
                next(key.equals(BACK_TAB) ? -1 : 1);
                return true;
            }
            case "key.enter" -> {
                return windowed() && focus.on() && press();
            }
            default -> {
                return false;
            }
        }
    }

    /** To the next thing on that side. */
    private boolean walk(int dx, int dy) {
        if (!windowed()) return false;
        List<Focus.Spot> spots = spots();
        Focus.Spot from = focus.find(spots), to;
        boolean walks = !typing.isOpen() && !settingsWindow.isOpen() && items.walks();
        if (from != null && focus.grabbed) {
            if (dx != 0) from.slide().accept(dx);
            return true;
        }
        if (from == null && walks) {
            if (items.step(dx, dy) || dy == 0) return true;
            to = null;
            for (Focus.Spot spot : spots) if (to == null || (spot.middleY() - to.middleY()) * dy > 0) to = spot;
        } else if (from == null) {
            Focus.Spot first = first(spots);
            // The list already shows which one is chosen.
            to = first == null || first.show() == null ? first : Focus.beside(first, spots, dx, dy);
            if (to == null) to = first;
        } else if (walks && dy != 0 && from.middleY() < height / 2 == dy > 0) {
            // Back to what is in the window.
            focus.clear();
            place(-1, -1);
            return true;
        } else to = Focus.beside(from, spots, dx, dy);
        String listed = items.name() + " item ";
        if (dy != 0 && !overlaid() && from != null && from.name().startsWith(listed) && (to == null || !to.name().startsWith(listed)) && items.further(dy)) {
            onward = dy;
            return true;
        }
        choose(to, spots);
        return true;
    }

    private void next(int step) {
        List<Focus.Spot> spots = spots();
        choose(Focus.next(focus.find(spots), spots, step), spots);
    }

    private void choose(Focus.Spot spot, List<Focus.Spot> spots) {
        if (spot == null) return;
        if (spot.show() != null) spot.show().run();
        focus.grabbed = false;
        focus.choose(spot, spots);
        if (!spot.far()) place(spot.middleX(), spot.middleY());
    }

    /** Where to begin in a window: the row that is chosen in a list, or else the first thing. */
    private Focus.Spot first(List<Focus.Spot> spots) {
        Shown shown = shown();
        String row = shown == null || settingsWindow.isOpen() ? "" : ROW + shown.chosen;
        for (Focus.Spot spot : spots) if (spot.name().equals(row)) return spot;
        for (Focus.Spot spot : spots) if (!spot.far()) return spot;
        return null;
    }

    private boolean press() {
        List<Focus.Spot> spots = spots();
        Focus.Spot spot = focus.find(spots);
        if (spot == null) return false;
        if (spot.slide() != null) {
            focus.grabbed = !focus.grabbed;
            sound("click");
        } else if (spot.press() != null) spot.press().run();
        else {
            clicked(spot.middleX(), spot.middleY(), false, false);
            released();
        }
        return true;
    }

    /** What is chosen goes with its window, and the pointer with it, so that it looks and works as under the mouse. */
    private void steady() {
        if (!focus.on() && !input.pad()) return;
        if (!windowed()) {
            focus.clear();
            if (input.pad()) aim();
            return;
        }
        List<Focus.Spot> spots = spots();
        Focus.Spot now = focus.find(spots);
        boolean walks = !typing.isOpen() && !settingsWindow.isOpen() && items.walks();
        if (now == null && input.pad() && !walks) choose(now = first(spots), spots);
        if (now != null && !now.far()) place(now.middleX(), now.middleY());
        else if (input.pad()) place(-1, -1);
    }

    /** Everything that can be pressed in the window on top. */
    List<Focus.Spot> spots() {
        List<Focus.Spot> found = new ArrayList<>();
        if (starting != null || opening != null) return found;
        if (typing.isOpen()) add(found, "typing ", typing.board.hots());
        else if (settingsWindow.isOpen()) add(found, "settings" + settingsWindow.page() + " ", settingsWindow.board.hots());
        else if (items.isOpen()) add(found, items.name() + " ", items.hots());
        if (company.writing()) company.spots(found);
        if (!found.isEmpty() || typing.isOpen() || settingsWindow.isOpen() || items.isOpen()) return found;
        if (inMatch()) {
            if (choosesHero()) rows(found);
            add(found, windows);
            if (found.isEmpty() && session != null && over()) add(found, hud.view());
            return found;
        }
        if (onTitle()) {
            add(found, title.view());
            add(found, windows);
            return found;
        }
        rows(found);
        box(found, "address", addressBox(), address, 300);
        box(found, "seed", seedBox(), seed, 32);
        box(found, "name", naming() ? menu.box("Game name slot") : null, gameName, 32);
        add(found, menu);
        return found;
    }

    /** Those of the list on the screen, if there is one. */
    private void rows(List<Focus.Spot> found) {
        Shown shown = shown();
        if (shown != null) for (int i = 0; i < shown.rows.size(); i++) {
            UiView.Rect at = list.place(shown.box, pixel(), i);
            int row = i;
            found.add(new Focus.Spot(ROW + i, at.x(), at.y(), at.width(), at.height(), () -> {
                if (shown.action == null) return;
                sound("click");
                action(shown().action);
            }, null, () -> {
                if (shown().chosen != row) shown().choose.accept(row);
                list.show(shown.box, pixel(), shown.rows.size(), row);
            }, !MenuList.whole(shown.box, at)));
        }
    }

    private static void add(List<Focus.Spot> found, String window, List<Board.Hot> hots) {
        for (Board.Hot hot : hots) {
            if (!hot.drags()) found.add(new Focus.Spot(window + hot.label(), hot.area().x(), hot.area().y(), hot.area().width(), hot.area().height(), null, hot.slide(), hot.show(), hot.far()));
        }
    }

    private void add(List<Focus.Spot> found, UiView view) {
        for (UiView.Spot spot : view.spots()) {
            // The only one of the designs is the volume.
            IntConsumer slide = !spot.slides() ? null : step -> {
                settings.comfort.general = Math.clamp(settings.comfort.general + step * Comfort.STEP, 0, 100);
                unsaved = true;
                sound("click");
            };
            found.add(new Focus.Spot((view == menu ? "menu " : view == windows ? "windows " : "game ") + spot.name(), spot.box().x(), spot.box().y(), spot.box().width(), spot.box().height(), null, slide, null, false));
        }
    }

    private void box(List<Focus.Spot> found, String name, UiView.Rect box, String text, int most) {
        if (box == null) return;
        found.add(new Focus.Spot(BOX + name, box.x(), box.y(), box.width(), box.height(), () -> {
            if (input.pad()) typing.open(text, most, written -> boxes.accept(name, written));
        }, null, null, false));
    }

    /** The pointer goes where the right stick says, seen from the hero, or ahead of whoever walks. The rest of the game knows nothing about it. */
    private void aim() {
        GameClient client = client();
        RenderView scene = session != null ? view : plugged.match() == null ? null : plugged.match().view();
        EntityState me = client == null ? null : client.entities().get(client.player());
        if (me == null || scene == null || watching()) return;
        float x = pads.aimX(), y = pads.aimY(), far = 4;
        if (pads.aim() > 0) {
            aimed = 1;
            far = 2 + 7 * pads.aim();
        } else if (aimed <= 0) {
            x = input().axis("left", "right");
            y = input().axis("up", "down");
        }
        float length = (float) Math.sqrt(x * x + y * y);
        if (length > 0.01f) {
            aimX = x / length;
            aimY = y / length;
        } else if (aimed > 0) return;
        Camera camera = scene.camera();
        Vector3f at = camera.project((session != null ? view.angle : Angle.TOP).ahead(camera, me, aimX, aimY, far, session != null ? 0.9f : 0), width, height);
        if (at != null) place(Math.clamp(at.x, 0, width), Math.clamp(at.y, 0, height));
    }

    /** The edge that Minecraft puts around what the keys chose, what the buttons do, and where a gamepad aims. */
    private void drawFocus(UiPainter painter) {
        if (onward != 0) {
            // The new row is only there now that it was drawn.
            int step = onward;
            onward = 0;
            walk(0, step);
        }
        float pixel = pixel();
        if (!windowed()) {
            if (input.pad() && inMatch() && aimed > 0 && !watching()) Skin.draw(painter, "gui:hud/crosshair", Math.round(mouseX - 7.5f * pixel), Math.round(mouseY - 7.5f * pixel), 15 * pixel, 15 * pixel);
            return;
        }
        Focus.Spot spot = focus.on() ? focus.last() : null;
        if (spot != null && !spot.far()) {
            float x = Math.round(spot.x()), y = Math.round(spot.y()), w = Math.round(spot.width()), h = Math.round(spot.height());
            for (int i = 1; i >= 0; i--) {
                int color = i == 1 ? GuiColors.BLACK : focus.grabbed ? GuiColors.YELLOW : GuiColors.WHITE;
                float out = i * pixel, wide = w + 2 * out, high = h + 2 * out;
                painter.rect(x - out, y - out, wide, pixel, 0, color);
                painter.rect(x - out, y + h + out - pixel, wide, pixel, 0, color);
                painter.rect(x - out, y - out, pixel, high, 0, color);
                painter.rect(x + w + out - pixel, y - out, pixel, high, 0, color);
            }
        }
        if (!input.pad()) return;
        String a = named("pad.a"), b = named("pad.b"), help;
        if (settingsWindow.waiting()) help = tr("{0}  Cancel", named("pad.start"));
        else if (typing.isOpen()) help = tr("{0}  Write    {1}  Erase    {2}  Space    {3}  Done    {4}  Cancel", a, named("pad.x"), named("pad.y"), named("pad.start"), b);
        else if (settingsWindow.page() == SettingsWindow.Page.CONTROLS) help = tr("{0}  Change    {1}  Leave without a key    {2}  Back", a, named("pad.x"), b);
        else if (!settingsWindow.isOpen() && items.name().equals("BAG")) help = tr("{0}  Take or put    {1}  Use    {2}  Drop    {3}  Sell    {4}  Close", a, input.label("take"), input.label("drop"), input.label("sell"), b);
        else help = tr("{0}  Choose    {1}  Back", a, b);
        painter.text(help, 4 * pixel, height - 9 * pixel, width - 8 * pixel, 8 * pixel, 10 * pixel, GuiColors.WHITE, false, inMatch() ? 0 : 2, 1);
    }

    /** What the interface would show, for tests. */
    Map<String, Float> stats() {
        return session == null ? Map.of() : session.client().stats();
    }

    @Override
    public void close() {
        leave();
        if (unsaved) saveSettings();
        // The last moment to wait for the disk.
        saves.finish();
        plugged.close();
        plugins.close();
        things.close();
    }
}
