package dev.deritu.blockgine.project;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.core.ResourceId;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * The games that someone makes, each one in its folder, and the file that takes one to another computer. The first is in
 * {@code project} and is always there; the others are in {@code games/<id>}. The id never changes, so the saves of a game
 * survive a new name.
 *
 * <p>A shared file only holds data: scenes, pieces, blueprints, models and the look of the game. It comes from anyone, so {@link #install} takes nothing else
 * and leaves nothing behind when something is wrong.
 */
public final class Projects {
    public static final String FIRST = "project", EXTENSION = ".mygame";
    private static final String MANIFEST = "game.json", SCENE = ".scene.json", PIECE = ".piece.json", BLUEPRINT = ".blueprint.json";
    /** The designs that take the place of the normal ones. Their pictures go in the same folder. */
    /** What the author made once for all the levels. */
    public static final String ITEMS = "items/items.json";
    /** The enemies that somebody made for all the levels of a game. */
    public static final String FOES = "enemies/enemies.json";
    /** The abilities that somebody made for the heroes of a game. */
    public static final String ABILITIES = "abilities/abilities.json";
    public static final String HUD = "ui/hud.editorgui.json", TITLE = "ui/title.editorgui.json";
    public static final int MAX_DESIGN = 1024 * 1024, MAX_PICTURE = 4 * 1024 * 1024;
    /** The file with the tasks of a game. */
    public static final String TASKS = "tasks.json";
    /** The file with the rules of a game. */
    public static final String RULES = "rules.json";
    /** {@code lang/<code>.json} has the texts of the game in another language. */
    public static final String LANG = "lang/";
    private static final Pattern TRANSLATION = Pattern.compile("lang/" + Language.CODE + "\\.json");
    private static final Pattern TALKER = Pattern.compile("\"type\"\\s*:\\s*\"talker\"");
    /** A sky, somebody to defend, to race or to fight in waves, or a goal with one of the values that came with them, of its own or changed in a placed blueprint. */
    private static final Pattern MODES = Pattern.compile("\"type\"\\s*:\\s*\"(?:sky(?: change)?|checkpoint|wave place|guarded)\"|\"goal\"\\s*(?:,\\s*\"data\"\\s*)?:\\s*\\{(?:\\s*\"\\w+\"\\s*:\\s*(?:\"(?:[^\"\\\\]++|\\\\.)*+\"|[^\",{}\\[\\]]+),)*\\s*\"(?:kind|view|jump|friendlyFire|noFighting|carries)\"");
    /** A goal with teams, what they have in a level, or a design that shows their points. */
    private static final Pattern TEAMS = Pattern.compile("\"type\"\\s*:\\s*\"(?:team place|team flag|hold place)\"|\"(?:goal\\.)?teams\"\\s*:\\s*\\[\\s*\\{|\\b(?:teams?|rival)\\.(?:on|points|time|news|name|letter|part)\\b");
    /** An enemy that jumps, lets itself fall, climbs or swims, or an ability whose helpers do. The versions before would leave them behind the first gap. */
    private static final Pattern MOVES = Pattern.compile("\"(?:(?:game )?enemy|game ability)\"\\s*(?:,\\s*\"data\"\\s*)?:\\s*\\{(?:\\s*\"\\w+\"\\s*:\\s*(?:\"(?:[^\"\\\\]++|\\\\.)*+\"|[^\",{}\\[\\]]+),)*\\s*\"(?:jump|drop|climbs|water|agile)\"");
    /** What designs may read or look like since there are rules. The versions before refuse a design with it, and not the game for being newer. */
    private static final Pattern DESIGNS = Pattern.compile("\\b(?:energy\\.name|coins\\.name|victory\\.text|text:fit)\\b");
    /** Games with a look of their own say 2, those with blueprints 3 and those with items, tasks or people to talk to 4, those with enemies or translations 5, those with a sky or other goals 6, and those with abilities, rules or a design that names what came with them 7, and those with teams, or with enemies that jump, climb or swim, 8, because the versions before do not know them. */
    private static final int LOOK = 2, BLUEPRINTS = 3, STORY = 4, FOE = 5, OTHER_GOALS = 6, OWN_RULES = 7, FORMAT = 8, MAX_FILES = 4000, MAX_FILE = 32 * 1024 * 1024, MAX_SCENE = 16 * 1024 * 1024, MAX_PIECE = 4_000_000, MAX_ITEMS = 1_000_000, MAX_RULES = 100_000, MAX_TEXT = 64 * 1024 * 1024;
    private static final long MAX_TOTAL = 256L * 1024 * 1024;
    private static final Pattern ID = Pattern.compile("[a-z0-9][a-z0-9_-]{0,30}");
    private static final Set<String> MODEL_FILES = Set.of("blocks", "glb", "gltf", "bin", "obj", "mtl", "bbmodel", "mimodel", "miobject", "miframes", "mob", "png", "jpg", "jpeg"), PICTURES = Set.of("png", "jpg", "jpeg");

    /** {@code name} is what people see. */
    public record Game(String id, String name, Path folder) {}

    private static final class Manifest {
        int format;
        String name;
        /** The game with the rules that it was made for, and its version. */
        String made;
    }

    private final Path root;
    private final String made;
    private final Supplier<String> firstName;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** {@code made} goes into the shared files. {@code firstName} is for the first game until it gets another name. */
    public Projects(Path root, String made, Supplier<String> firstName) {
        this.root = root;
        this.made = made;
        this.firstName = firstName;
    }

    /** A name that is also a good file name. Windows keeps some for devices, even with an extension. */
    public static boolean validName(String name) {
        return name.matches("[\\p{L}\\p{N}]([\\p{L}\\p{N} _-]{0,30}[\\p{L}\\p{N}_-])?") && !device(name);
    }

    /** Macs write an accent apart from its letter, which looks the same and is another name. */
    private static String whole(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFC);
    }

    private static boolean device(String name) {
        return name.toLowerCase(Locale.ROOT).matches("(con|prn|aux|nul|conin\\$|conout\\$|(com|lpt)[0-9\u00b9\u00b2\u00b3])( *\\..*)?");
    }

    /** The first game and then the others by name. */
    public List<Game> list() {
        List<Game> games = new ArrayList<>();
        Path folder = root.resolve("games");
        if (Files.isDirectory(folder)) {
            try (Stream<Path> found = Files.list(folder)) {
                found.filter(path -> Files.isDirectory(path) && ID.matcher(path.getFileName().toString()).matches() && !path.getFileName().toString().equals(FIRST))
                        .forEach(path -> games.add(read(path.getFileName().toString(), path)));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        games.sort(Comparator.comparing((Game game) -> game.name.toLowerCase(Locale.ROOT)).thenComparing(Game::id));
        games.addFirst(first());
        return games;
    }

    private Game first() {
        return read(FIRST, root.resolve(FIRST));
    }

    /** The game with that id, or the first one when it is gone. */
    public Game find(String id) {
        if (id == null || id.equals(FIRST) || !ID.matcher(id).matches()) return first();
        Path folder = root.resolve("games").resolve(id);
        return Files.isDirectory(folder) ? read(id, folder) : first();
    }

    private Game read(String id, Path folder) {
        String name = null;
        try {
            Path file = folder.resolve(MANIFEST);
            if (Files.isRegularFile(file) && Files.size(file) < 100_000) {
                name = name(Files.readAllBytes(file));
            }
        } catch (IOException e) {
            // Without a readable name, the folder gives it one.
        }
        return new Game(id, name != null ? name : id.equals(FIRST) ? firstName.get() : id, folder);
    }

    /** The name in a {@code game.json}, or null without a good one. */
    public static String name(byte[] file) {
        try {
            Manifest manifest = new Gson().fromJson(new String(file, StandardCharsets.UTF_8), Manifest.class);
            return manifest != null && manifest.name != null && validName(manifest.name) ? manifest.name : null;
        } catch (JsonParseException e) {
            return null;
        }
    }

    /** Makes a game with one scene, {@code <level>}. */
    public Game create(String name, String level, String scene) {
        Path fresh = null;
        try {
            fresh = fresh();
            name = free(name);
            manifest(fresh, name);
            Files.createDirectories(fresh.resolve("scenes"));
            Files.writeString(fresh.resolve("scenes").resolve(level + SCENE), scene);
            return settle(fresh, name);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            erase(fresh);
        }
    }

    /** Another game with the same files, for whoever wants to change it. The first one stays as it is. */
    public Game copy(Game from) {
        Path fresh = null;
        try (Stream<Path> files = Files.walk(from.folder)) {
            fresh = fresh();
            for (Path file : files.filter(file -> Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)).toList()) {
                String path = from.folder.relativize(file).toString().replace('\\', '/');
                if (!allowed(path)) continue;
                Path to = fresh.resolve(path);
                Files.createDirectories(to.getParent());
                Files.copy(file, to);
            }
            String name = free(from.name);
            manifest(fresh, name);
            return settle(fresh, name);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            erase(fresh);
        }
    }

    public Game rename(Game game, String wanted) {
        String name = whole(wanted);
        if (!validName(name)) throw new IllegalArgumentException("Names have up to 32 letters, numbers, spaces and - or _");
        if (list().stream().anyMatch(other -> !other.id.equals(game.id) && other.name.equalsIgnoreCase(name))) throw new IllegalArgumentException("There is already a game with that name");
        try {
            Files.createDirectories(game.folder);
            manifest(game.folder, name);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new Game(game.id, name, game.folder);
    }

    /** Moves the game to {@code deleted}, where it can be taken back by hand. */
    public Path delete(Game game) {
        if (game.id.equals(FIRST)) throw new IllegalArgumentException("The first game cannot be deleted");
        try {
            Path deleted = Files.createDirectories(root.resolve("deleted")), to = deleted.resolve(game.id);
            for (int number = 2; Files.exists(to); number++) to = deleted.resolve(game.id + "-" + number);
            Files.move(game.folder, to);
            return to;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ---- Sharing ----

    /**
     * Writes {@code shared/<name>.mygame} in place of the one from before. Files that the engine cannot use stay out. {@code models} are the ones it can.
     * {@code check} gets what is in {@code ui} and {@code lang}, like in {@link #install}: what would be refused there must not go out.
     */
    public Path share(Game game, List<String> models, BiConsumer<String, byte[]> check) {
        // Without one of these the levels would not work on the other computer.
        for (String path : models) if (!allowed(path)) throw new IllegalArgumentException((path.startsWith("models/") ? "A plugin reads this model, so it cannot be shared: " : "Move this model to the folder models: ") + path);
        Path temporary = null;
        try {
            List<String> paths = new ArrayList<>();
            if (Files.isDirectory(game.folder)) {
                try (Stream<Path> files = Files.walk(game.folder)) {
                    for (Path file : files.filter(file -> Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)).toList()) {
                        String path = game.folder.relativize(file).toString().replace('\\', '/');
                        if (allowed(whole(path))) paths.add(path);
                    }
                    Collections.sort(paths);
                }
            }
            if (paths.stream().noneMatch(path -> path.endsWith(SCENE))) throw new IllegalArgumentException("Save a level in the scene editor first");
            if (paths.size() >= MAX_FILES) throw new IllegalArgumentException("The game has too many files");
            Path shared = Files.createDirectories(root.resolve("shared")), to = shared.resolve(game.name + (list().stream().filter(other -> other.name.equalsIgnoreCase(game.name)).count() > 1 ? " (" + game.id + ")" : "") + EXTENSION);
            temporary = Files.createTempFile(shared, "game", ".tmp");
            long total = 0, text = 0;
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(temporary), StandardCharsets.UTF_8)) {
                zip.putNextEntry(new ZipEntry(MANIFEST));
                zip.write(gson.toJson(manifest(game.name, uses(TEAMS, game.folder, paths) || uses(MOVES, game.folder, paths) || designs(TEAMS, game.folder, paths) ? FORMAT : paths.contains(ABILITIES) || paths.contains(RULES) || designs(DESIGNS, game.folder, paths) ? OWN_RULES : uses(MODES, game.folder, paths) ? OTHER_GOALS : paths.contains(FOES) || paths.stream().anyMatch(path -> path.startsWith(LANG)) ? FOE : paths.contains(ITEMS) || paths.contains(TASKS) || uses(TALKER, game.folder, paths) ? STORY : paths.stream().anyMatch(path -> path.startsWith("blueprints/")) ? BLUEPRINTS : paths.stream().anyMatch(path -> path.startsWith("ui/")) ? LOOK : 1)).getBytes(StandardCharsets.UTF_8));
                for (String path : paths) {
                    Path file = game.folder.resolve(path);
                    long size = Files.size(file);
                    total += size;
                    if (size > limit(path)) throw new IllegalArgumentException("A file is too large to share: " + path);
                    if (!path.startsWith("models/")) text += size;
                    if (total > MAX_TOTAL || text > MAX_TEXT) throw new IllegalArgumentException("The game is too large to share");
                    if (path.startsWith("ui/") || path.startsWith(LANG)) check.accept(whole(path), Files.readAllBytes(file));
                    zip.putNextEntry(new ZipEntry(whole(path)));
                    Files.copy(file, zip);
                }
            }
            Files.move(temporary, to, StandardCopyOption.REPLACE_EXISTING);
            return to;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            erase(temporary);
        }
    }

    /**
     * Adds the game of a shared file under a name that is free. {@code check} gets the path and the bytes of each scene,
     * piece, blueprint, design and picture, and of the items, first these and the blueprints because the levels need them, and throws {@link RuntimeException} when it cannot be used. Throws {@link IllegalArgumentException} with a reason for people.
     */
    public Game install(Path file, BiConsumer<String, byte[]> check) {
        Path fresh = null;
        try {
            // Opening reads the whole index, which could be the largest part of the file.
            if (Files.size(file) > MAX_TOTAL + 16 * 1024 * 1024) throw new IllegalArgumentException("The game is too large");
            if (entries(file) > MAX_FILES) throw new IllegalArgumentException("The game has too many files");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        try (ZipFile zip = new ZipFile(file.toFile(), StandardCharsets.UTF_8)) {
            if (zip.size() > MAX_FILES) throw new IllegalArgumentException("The game has too many files");
            ZipEntry entry = zip.getEntry(MANIFEST);
            if (entry == null) throw new IllegalArgumentException("The file is not a game of Blockgine");
            Manifest manifest = gson.fromJson(new String(read(zip, entry, 100_000), StandardCharsets.UTF_8), Manifest.class);
            if (manifest == null || manifest.format < 1) throw new IllegalArgumentException("The file is not a game of Blockgine");
            if (manifest.format > FORMAT) throw new IllegalArgumentException("The game needs a newer version of Blockgine");
            fresh = fresh();
            Set<String> seen = new HashSet<>();
            long total = 0, text = 0;
            boolean scenes = false;
            List<? extends ZipEntry> entries = Collections.list(zip.entries());
            entries.sort(Comparator.comparing(next -> !next.getName().startsWith("blueprints/") && !next.getName().equals(ITEMS) && !next.getName().equals(FOES) && !next.getName().equals(ABILITIES)));
            for (ZipEntry next : entries) {
                String path = whole(next.getName());
                if (path.equals(MANIFEST) || next.isDirectory()) continue;
                // Two names that only differ in case are one file on Windows.
                if (!allowed(path) || !seen.add(path.toLowerCase(Locale.ROOT))) throw new IllegalArgumentException("The game has a file that is not allowed: " + path);
                boolean model = path.startsWith("models/"), scene = path.endsWith(SCENE), look = path.startsWith("ui/");
                byte[] bytes = read(zip, next, (int) Math.min(limit(path), model ? MAX_TOTAL - total : Math.min(MAX_TOTAL - total, MAX_TEXT - text)));
                total += bytes.length;
                if (!model) {
                    text += bytes.length;
                    scenes |= scene;
                    try {
                        check.accept(path, bytes);
                    } catch (RuntimeException e) {
                        // The check of a design says by itself what is wrong.
                        if (look || path.equals(TASKS) || path.equals(RULES) || path.startsWith(LANG)) throw e instanceof IllegalArgumentException wrong ? wrong : new IllegalArgumentException("The game has a file that is not allowed: " + path, e);
                        if (path.equals(ITEMS)) throw new IllegalArgumentException("The items of the game cannot be read", e);
                        if (path.equals(FOES)) throw new IllegalArgumentException("The enemies of the game cannot be read", e);
                        if (path.equals(ABILITIES)) throw new IllegalArgumentException("The abilities of the game cannot be read", e);
                        String name = path.substring(path.indexOf('/') + 1);
                        throw new IllegalArgumentException((scene ? "A level cannot be read: " : path.endsWith(BLUEPRINT) ? "A blueprint cannot be read: " : "A piece cannot be read: ") + name.substring(0, name.indexOf('.')), e);
                    }
                }
                Path to = fresh.resolve(path).normalize();
                if (!to.startsWith(fresh)) throw new IllegalArgumentException("The game has a file that is not allowed: " + path);
                Files.createDirectories(to.getParent());
                Files.write(to, bytes);
            }
            if (!scenes) throw new IllegalArgumentException("The game has no levels");
            String sent = manifest.name == null ? "" : whole(manifest.name), name = free(validName(sent) ? sent : "game");
            manifest(fresh, name);
            return settle(fresh, name);
        } catch (ZipException | EOFException | JsonParseException e) {
            throw new IllegalArgumentException("The file is damaged", e);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            erase(fresh);
        }
    }

    /** How many headers of the index there are, without keeping them: the number written at the end may lie. */
    private static long entries(Path file) throws IOException {
        long found = 0;
        try (InputStream in = new java.io.BufferedInputStream(Files.newInputStream(file), 1 << 16)) {
            int last = 0;
            for (int next = in.read(); next >= 0; next = in.read()) {
                last = last << 8 | next;
                // "PK" 1 2, which starts each one.
                if (last == 0x504B0102 && ++found > MAX_FILES) break;
            }
        }
        return found;
    }

    /** Counts the real bytes: the sizes written in the file may lie. */
    private static byte[] read(ZipFile zip, ZipEntry entry, int limit) throws IOException {
        byte[] bytes;
        try (InputStream in = zip.getInputStream(entry)) {
            bytes = in.readNBytes(limit + 1);
        }
        if (bytes.length > limit) throw new IllegalArgumentException("The game is too large");
        CRC32 sum = new CRC32();
        sum.update(bytes);
        if (sum.getValue() != entry.getCrc()) throw new ZipException("Damaged " + entry.getName());
        return bytes;
    }

    /** Whether some level, piece, enemy or ability of a game has what an older version would not understand. */
    private static boolean uses(Pattern what, Path folder, List<String> paths) throws IOException {
        for (String path : paths) {
            if (!path.endsWith(SCENE) && !path.endsWith(PIECE) && !path.endsWith(BLUEPRINT) && !path.equals(FOES) && !path.equals(ABILITIES)) continue;
            if (Files.size(folder.resolve(path)) <= MAX_SCENE && what.matcher(new String(Files.readAllBytes(folder.resolve(path)), StandardCharsets.UTF_8)).find()) return true;
        }
        return false;
    }

    private static boolean designs(Pattern what, Path folder, List<String> paths) throws IOException {
        for (String path : List.of(HUD, TITLE)) {
            if (paths.contains(path) && Files.size(folder.resolve(path)) <= MAX_DESIGN && what.matcher(new String(Files.readAllBytes(folder.resolve(path)), StandardCharsets.UTF_8)).find()) return true;
        }
        return false;
    }

    private static int limit(String path) {
        if (path.equals(RULES)) return MAX_RULES;
        if (path.equals(TASKS) || path.startsWith(LANG)) return MAX_DESIGN;
        if (path.startsWith("ui/")) return path.endsWith(".json") ? MAX_DESIGN : MAX_PICTURE;
        return path.startsWith("models/") ? MAX_FILE : path.equals(ITEMS) || path.equals(FOES) || path.equals(ABILITIES) ? MAX_ITEMS : path.endsWith(PIECE) || path.endsWith(BLUEPRINT) ? MAX_PIECE : MAX_SCENE;
    }

    /** The name of a picture in {@code ui}: a good file name everywhere, without folders. */
    public static boolean validPicture(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 && name.matches("[A-Za-z0-9_-][A-Za-z0-9_.-]{0,79}") && !device(name) && PICTURES.contains(name.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    /** Only the files that make a game, and none with a name that some system reads in another way. */
    private static boolean allowed(String path) {
        int slash = path.indexOf('/');
        if (slash < 0) return path.equals(TASKS) || path.equals(RULES);
        String name = path.substring(slash + 1);
        switch (path.substring(0, slash)) {
            case "scenes": return name.endsWith(SCENE) && validName(name.substring(0, name.length() - SCENE.length()));
            case "pieces": return name.endsWith(PIECE) && validName(name.substring(0, name.length() - PIECE.length()));
            case "blueprints": return name.endsWith(BLUEPRINT) && validName(name.substring(0, name.length() - BLUEPRINT.length()));
            case "items": return path.equals(ITEMS);
            case "enemies": return path.equals(FOES);
            case "abilities": return path.equals(ABILITIES);
            case "lang": return TRANSLATION.matcher(path).matches() && !device(name);
            case "ui": return path.equals(HUD) || path.equals(TITLE) || validPicture(name);
            case "models": break;
            default: return false;
        }
        try {
            new ResourceId(FIRST, path);
        } catch (IllegalArgumentException e) {
            return false;
        }
        for (String part : name.split("/")) if (device(part) || part.endsWith(".")) return false;
        return MODEL_FILES.contains(name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT));
    }

    // ---- Folders ----

    private Manifest manifest(String name, int format) {
        Manifest manifest = new Manifest();
        manifest.format = format;
        manifest.name = name;
        manifest.made = made;
        return manifest;
    }

    private void manifest(Path folder, String name) throws IOException {
        Path temporary = Files.createTempFile(folder, "game", ".tmp");
        try {
            Files.writeString(temporary, gson.toJson(manifest(name, 1)));
            Files.move(temporary, folder.resolve(MANIFEST), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /** A folder to prepare a game in. {@link #list} does not see it. */
    private Path fresh() throws IOException {
        Path games = Files.createDirectories(root.resolve("games"));
        // Those of a day ago are from a Minecraft that was closed in the middle.
        try (Stream<Path> old = Files.list(games)) {
            for (Path path : old.filter(path -> path.getFileName().toString().startsWith(".new")).toList()) {
                if (Files.getLastModifiedTime(path).toMillis() < System.currentTimeMillis() - 86_400_000L) erase(path);
            }
        }
        return Files.createTempDirectory(games, ".new");
    }

    private Game settle(Path fresh, String name) throws IOException {
        String id = id(name);
        Path folder = root.resolve("games").resolve(id);
        Files.move(fresh, folder);
        return new Game(id, name, folder);
    }

    private String free(String name) {
        Set<String> taken = new HashSet<>();
        for (Game game : list()) taken.add(game.name.toLowerCase(Locale.ROOT));
        String free = name;
        for (int number = 2; taken.contains(free.toLowerCase(Locale.ROOT)); number++) free = (name.length() > 27 ? name.substring(0, 27).strip() : name) + " " + number;
        return free;
    }

    /** One that no game has, nor had while it is in {@code deleted}, so that it can come back. */
    private String id(String name) {
        String plain = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        if (plain.length() > 24) plain = plain.substring(0, 24);
        if (plain.isEmpty() || device(plain) || plain.equals(FIRST)) plain = "game";
        String id = plain;
        for (int number = 2; Files.exists(root.resolve("games").resolve(id)) || Files.exists(root.resolve("deleted").resolve(id)); number++) id = plain + "-" + number;
        return id;
    }

    /** Removes what was half made. Nothing is left when it was finished, because it moved. */
    private static void erase(Path made) {
        if (made == null || !Files.exists(made)) return;
        try (Stream<Path> files = Files.walk(made)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
        } catch (IOException e) {
            System.getLogger("Blockgine").log(System.Logger.Level.WARNING, "Cannot remove " + made, e);
        }
    }
}
