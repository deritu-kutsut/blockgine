package dev.deritu.crystaldepths;

import java.util.ArrayList;
import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.AssetException;
import dev.deritu.blockgine.asset.Images;
import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.project.Projects;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.Bindings;
import dev.deritu.blockgine.ui.LienzoImporter;
import dev.deritu.blockgine.ui.UiDocument;
import dev.deritu.blockgine.ui.UiView;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * The title and the HUD that a game may bring in its folder {@code ui}. They come from anyone, in a shared game or from the host
 * of a match, so they only read and do what {@link Kind} lists, and a design that would be too slow to draw is refused. What is
 * wrong is thrown as {@link IllegalArgumentException} with a reason for people. {@code docs/SCREENS.md} explains them to authors.
 */
final class GameScreens {
    /** What each screen may do and read. Never add an action that changes settings, files, plugins or the network. */
    enum Kind {
        HUD(Projects.HUD, List.of("pause", "leave", "next", "retry", "retry easier"),
                List.of("game.title", "game.depth", "depth.short", "depth.long", "game.theme", "game.objective", "game.intro", "tips.visible", "player.health", "player.healthText", "player.mana", "player.manaText", "energy.name", "coins.name", "player.dodge", "player.weapon", "player.armor", "player.armorBar", "player.armored", "player.coins", "player.potions",
                        "player.fallen", "player.respawn", "fallen.help", "boss.visible", "boss.away", "boss.name", "boss.health", "chest.near", "hint.text", "message.visible", "message.text", "lives.visible", "lives.text", "growth.on", "growth.level", "growth.part", "ability.first", "teams.on", "teams.points", "teams.time", "teams.news", "team.name", "team.letter", "team.points", "team.part", "rival.name", "rival.letter", "rival.points",
                        "game.won", "victory.title", "victory.text", "run.text", "game.next", "next.text", "game.lost", "lost.text", "game.retry", "lost.easier", "easier.text", "net.status")),
        TITLE(Projects.TITLE, List.of("play", "levels", "back", "difficulty"), List.of("game.title", "title.play", "title.saved", "level.name", "level.info", "difficulty.text", "difficulty.free", "difficulty.fixed"));

        final String path;
        final List<String> actions, data;

        Kind(String path, List<String> actions, List<String> data) {
            this.path = path;
            this.actions = actions;
            this.data = data;
        }
    }

    /** {@code pictures} are those of the game, by the name that the painter gets. It has the hash, so a new picture is a new name. */
    record Screen(UiView view, Map<String, byte[]> pictures) {}

    static final String PICTURE = "game-", KEY = "key.";
    /** The HUDs copied from the engine of before say keys that the player may have changed since then. */
    private static final Map<String, String> OLD_KEYS = Map.of("Click  Use item", "{key.attack}  Use item", "Right click  Spin", "{key.spin}  Spin", "Space  Dodge", "{key.dodge}  Dodge", "F  Potion", "{key.potion}  Potion", "E  Open", "{key.interact}  Open", "I  Bag", "{key.bag}  Bag");
    private static final String OLD_LOGO = "gem.png", LOGO = "item:amethyst_cluster";
    static final int MAX_ELEMENTS = 300, MAX_TEXT = 300, MAX_SIDE = 4096, MAX_PIXELS = 4096 * 4096;
    /** Round corners and ellipses are drawn row by row. This many rows on a 4K screen, in all, are drawn without delay. */
    private static final int MAX_ROWS = 40_000;
    private static final System.Logger LOG = System.getLogger("Blockgine/CrystalDepths");

    private final Map<Kind, Bindings> data = new HashMap<>();
    private final Language language;
    /** The pixels of the pictures that were already decoded and are good, by hash. They are asked for again in each level. */
    private final Map<String, Integer> good = new ConcurrentHashMap<>();

    GameScreens(Bindings all, Language language) {
        for (Kind kind : Kind.values()) {
            List<String> paths = new ArrayList<>(kind.data);
            // The keys that the player has now, to say them.
            if (kind == Kind.HUD) paths.addAll(all.known(KEY));
            data.put(kind, all.only(paths));
        }
        this.language = language;
    }

    Bindings data(Kind kind) {
        return data.get(kind);
    }

    /** The one that comes with the engine, under the same rules. */
    Screen shipped(AssetDatabase assets, Kind kind) {
        return screen(kind, assets.read(DepthsAssets.id(kind.path)), name -> null);
    }

    /** A HUD as it is in a game with those rules. */
    Screen with(Screen hud, GameRules rules) {
        return rules.usual() ? hud : new Screen(new UiView(RuleHud.fit(hud.view().document(), rules), data.get(Kind.HUD), language), hud.pictures());
    }

    /** The one of the game in these assets, or null if it has none. */
    Screen read(AssetDatabase assets, Kind kind) {
        byte[] file = find(assets, kind.path);
        return file == null ? null : screen(kind, file, name -> find(assets, "ui/" + name));
    }

    /** {@code files} has the pictures of the folder {@code ui} by their name, and null for one that is not there. */
    Screen screen(Kind kind, byte[] file, Function<String, byte[]> files) {
        UiDocument document = check(kind, file);
        if (kind == Kind.HUD) for (UiDocument.Element element : document.elements) element.text = OLD_KEYS.getOrDefault(element.text, element.text);
        Map<String, byte[]> pictures = new HashMap<>();
        long pixels = 0;
        for (UiDocument.Element element : document.elements) {
            if (element.image.isEmpty()) continue;
            byte[] bytes = files.apply(element.image);
            if (bytes == null) {
                if (!element.image.equals(OLD_LOGO)) throw wrong("The design needs a picture that is not in the folder ui", element.image);
                // The titles copied from the engine of before ask for a picture that it had.
                element.image = LOGO;
                continue;
            }
            String key = key(bytes);
            if (!pictures.containsKey(key)) pixels += picture(element.image, bytes);
            if (pixels > MAX_PIXELS) throw wrong("The pictures of the design are too large", name(kind.path));
            pictures.put(key, bytes);
            element.image = key;
        }
        return new Screen(new UiView(document, data.get(kind), language), Map.copyOf(pictures));
    }

    /** What the painter calls a picture of a game. */
    static String key(byte[] bytes) {
        return PICTURE + AssetDatabase.hash(bytes);
    }

    /** Checks a file of the folder {@code ui} by itself, or a translation. */
    void check(String path, byte[] bytes) {
        if (path.startsWith(Projects.LANG)) {
            Language.read(new String(bytes, StandardCharsets.UTF_8));
            return;
        }
        for (Kind kind : Kind.values()) {
            if (!kind.path.equals(path)) continue;
            check(kind, bytes);
            return;
        }
        picture(name(path), bytes);
    }

    private UiDocument check(Kind kind, byte[] bytes) {
        UiDocument document = design(kind.path, bytes);
        for (UiDocument.Element element : document.elements) {
            if (!element.action.isEmpty() && !kind.actions.contains(element.action)) throw wrong("The design has an action that is not allowed", name(kind.path) + ": " + shorter(element.action));
        }
        document.paths().forEach((path, type) -> {
            Class<?> found = data.get(kind).type(path);
            if (found == null || !type.isAssignableFrom(found)) throw wrong("The design has data that does not exist or is of another kind", name(kind.path) + ": " + shorter(path));
        });
        return document;
    }

    /** Reads a design and refuses the ones that no screen could show well. */
    static UiDocument design(String path, byte[] bytes) {
        String file = name(path);
        if (bytes.length > Projects.MAX_DESIGN) throw wrong("The design is too large", file);
        LienzoImporter.Result result;
        try {
            result = LienzoImporter.convert(new String(bytes, StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("The design cannot be read: " + file, e);
        }
        for (String warning : result.warnings()) LOG.log(System.Logger.Level.WARNING, file + ": " + warning);
        UiDocument document = result.document();
        if (document.elements.size() > MAX_ELEMENTS) throw wrong("The design is too large", file);
        // Anything that is not a number fails these too.
        if (!(within(document.width, 320, 7680) && within(document.height, 180, 7680) && within(document.match, 0, 1))) throw wrong("The design has a number that is not possible", file);
        float scale = Math.max(3840 / document.width, 2160 / document.height);
        double rows = 0;
        for (UiDocument.Element e : document.elements) {
            boolean possible = within(e.left, -20000, 20000) && within(e.right, -20000, 20000) && within(e.top, -20000, 20000) && within(e.bottom, -20000, 20000)
                    && within(e.anchorLeft, 0, 1) && within(e.anchorRight, 0, 1) && within(e.anchorTop, 0, 1) && within(e.anchorBottom, 0, 1)
                    && within(e.fontSize, 1, 1000) && within(e.radius, 0, 10000) && within(e.strokeWidth, 0, 1000) && within(e.value, 0, 1)
                    && within(e.align, 0, 2) && within(e.valign, 0, 2) && e.text.length() <= MAX_TEXT;
            if (!possible) throw wrong("The design has a number that is not possible", file + ": " + shorter(e.name));
            rows += e.kind == UiDocument.Kind.ELLIPSE ? 800 : 4 * Math.min(e.radius * scale, 1080);
            // Only the name counts: the pictures are next to the design, wherever they were on the computer of the author.
            e.image = e.kind == UiDocument.Kind.IMAGE ? e.image.substring(Math.max(e.image.lastIndexOf('/'), e.image.lastIndexOf('\\')) + 1) : "";
            if (!e.image.isEmpty() && !Projects.validPicture(e.image)) throw wrong("Pictures are PNG or JPEG, with letters, digits, _, - and . in the name", shorter(e.image));
        }
        if (rows > MAX_ROWS) throw wrong("The design has too many round corners and ellipses", file);
        return document;
    }

    /** Returns its pixels. */
    private int picture(String name, byte[] bytes) {
        if (bytes.length > Projects.MAX_PICTURE) throw wrong("The picture is too large", name);
        String hash = AssetDatabase.hash(bytes);
        Integer known = good.get(hash);
        if (known != null) return known;
        // Images reads more formats than the platform.
        boolean png = bytes.length > 24 && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G';
        if (!png && !Images.isJpeg(bytes)) throw wrong("The picture is damaged, or it is not PNG or JPEG", name);
        if (Images.side(bytes) > MAX_SIDE) throw wrong("The picture is too large", name);
        try {
            var image = Images.read(bytes, MAX_SIDE, 0);
            good.put(hash, image.getWidth() * image.getHeight());
            return good.get(hash);
        } catch (IOException e) {
            throw new IllegalArgumentException("The picture is damaged, or it is not PNG or JPEG: " + name, e);
        }
    }

    /** In bytes. */
    private static final int MAX_LEVEL_NAME = 400;

    /** What the guests of a match get, by path: the HUD of the game with its pictures, and its name. They check it again. */
    static Map<String, byte[]> shared(AssetDatabase assets) {
        Map<String, byte[]> files = new LinkedHashMap<>();
        try {
            byte[] hud = find(assets, Projects.HUD);
            if (hud != null) {
                for (UiDocument.Element element : design(Projects.HUD, hud).elements) {
                    byte[] bytes = element.image.isEmpty() ? null : find(assets, "ui/" + element.image);
                    if (bytes != null && bytes.length > 0 && bytes.length <= Projects.MAX_PICTURE) files.put("ui/" + element.image, bytes);
                }
                files.put(Projects.HUD, hud);
            }
        } catch (IllegalArgumentException e) {
            // The host reads why on the screen.
            files.clear();
        }
        for (String code : codes()) {
            byte[] texts = translation(assets, code);
            if (texts != null) files.put(Projects.LANG + code + ".json", texts);
        }
        byte[] name = manifest(assets);
        if (name != null && Projects.name(name) != null) {
            files.put("game.json", name);
        }
        // A dungeon by depth is called by its depth.
        byte[] level = find(assets, DepthsAssets.LEVEL_NAME);
        if (level != null && level.length <= MAX_LEVEL_NAME && (files.containsKey("game.json") || !new String(level, StandardCharsets.UTF_8).equals(DepthsAssets.MAIN))) files.put(DepthsAssets.LEVEL_NAME, level);
        return files;
    }

    /** The languages that a game may bring: those of the engine. */
    private static List<String> codes() {
        List<String> codes = new ArrayList<>(DepthsApp.LANGUAGES);
        codes.add(Language.ENGLISH);
        return codes;
    }

    /** A translation of the game in these assets, or null without a good one. */
    private static byte[] translation(AssetDatabase assets, String code) {
        try {
            byte[] file = find(assets, Projects.LANG + code + ".json");
            if (file == null || file.length > Language.MAX_FILE) return null;
            Language.read(new String(file, StandardCharsets.UTF_8));
            return file;
        } catch (IllegalArgumentException e) {
            LOG.log(System.Logger.Level.WARNING, "A translation of the game cannot be used: " + code, e);
            return null;
        }
    }

    /** What the game in these assets says in each language. One that is damaged is left out, and the game goes on in English. */
    static Map<String, Map<String, String>> texts(AssetDatabase assets) {
        Map<String, Map<String, String>> all = new HashMap<>();
        for (String code : codes()) {
            byte[] file = translation(assets, code);
            if (file != null) all.put(code, Language.read(new String(file, StandardCharsets.UTF_8)));
        }
        return all;
    }

    /** All that a match shows of its game, read before it is on screen: its words, its name or null, that of the level or null, and its HUD, null when it is the one of the engine as it is. */
    record Dress(Language.Words words, String title, String level, Screen hud, IllegalArgumentException wrong) {}

    /** Any thread can ask for it. */
    Dress dress(AssetDatabase assets, Scene level, Screen usual) {
        GameRules rules = GameRules.of(level);
        Language.Words words = words(assets);
        String title = title(assets), called = level(assets);
        try {
            Screen own = read(assets, Kind.HUD);
            return new Dress(words, title, called, own == null && rules.usual() ? null : with(own == null ? usual : own, rules), null);
        } catch (IllegalArgumentException e) {
            return new Dress(words, title, called, rules.usual() ? null : with(usual, rules), e);
        }
    }

    /** What the game in these assets says, ready for {@link Language#game(Language.Words)}. */
    Language.Words words(AssetDatabase assets) {
        return language.sift(texts(assets));
    }

    private static byte[] manifest(AssetDatabase assets) {
        try {
            byte[] file = find(assets, "game.json");
            return file == null || file.length >= 100_000 ? null : file;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** The name of the game in these assets, or null. */
    static String title(AssetDatabase assets) {
        byte[] file = manifest(assets);
        return file == null ? null : Projects.name(file);
    }

    /** What the host calls the level that is played, or null. */
    static String level(AssetDatabase assets) {
        try {
            byte[] file = find(assets, DepthsAssets.LEVEL_NAME);
            if (file == null || file.length > MAX_LEVEL_NAME) return null;
            String name = new String(file, StandardCharsets.UTF_8).replaceAll("\\p{C}", "").strip();
            return name.isEmpty() ? null : name;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** A file of the game, or null when there is none. */
    private static byte[] find(AssetDatabase assets, String path) {
        try {
            return assets.read(new ResourceId(DepthsAssets.PROJECT, path));
        } catch (AssetException e) {
            // Without a cause it is only missing.
            if (e.getCause() != null) throw new IllegalArgumentException("The design cannot be read: " + name(path), e);
            return null;
        }
    }

    private static boolean within(float value, float min, float max) {
        return value >= min && value <= max;
    }

    private static String name(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private static String shorter(String text) {
        return text.length() <= 40 ? text : text.substring(0, 39) + "\u2026";
    }

    private static IllegalArgumentException wrong(String reason, String what) {
        return new IllegalArgumentException(reason + ": " + what);
    }
}
