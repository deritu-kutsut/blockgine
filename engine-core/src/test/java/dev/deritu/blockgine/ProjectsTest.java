package dev.deritu.blockgine;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.project.Projects;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProjectsTest {
    private static final String GAME = "{\"format\":1,\"name\":\"Cueva\"}";

    @TempDir
    Path root;
    private Projects projects;

    @BeforeEach
    void open() {
        projects = new Projects(root, "test 1", () -> "My game");
    }

    private List<String> names() {
        return projects.list().stream().map(Projects.Game::name).toList();
    }

    private static List<String> files(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(Files::isRegularFile).map(file -> folder.relativize(file).toString().replace('\\', '/')).sorted().toList();
        }
    }

    /** Pairs of path and text. */
    private Path zip(String... entries) throws IOException {
        Path file = root.resolve("sent.mygame");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
            for (int i = 0; i < entries.length; i += 2) {
                zip.putNextEntry(new ZipEntry(entries[i]));
                zip.write(entries[i + 1].getBytes());
            }
        }
        return file;
    }

    private void refused(String reason, Path file) throws IOException {
        var error = assertThrows(IllegalArgumentException.class, () -> projects.install(file, (path, bytes) -> {
            if (path.startsWith("ui/") && new String(bytes).equals("bad")) throw new IllegalArgumentException("The reason of the design");
            if (new String(bytes).equals("bad")) throw new IllegalStateException();
        }));
        assertTrue(error.getMessage().startsWith(reason), error.getMessage());
        assertEquals(List.of("My game"), names());
        assertEquals(List.of(), files(root.resolve("games")), "nothing is left behind");
        try (Stream<Path> left = Files.isDirectory(root.resolve("games")) ? Files.list(root.resolve("games")) : Stream.empty()) {
            assertEquals(0, left.count());
        }
    }

    @Test
    void gamesAreMadeRenamedAndDeleted() throws IOException {
        assertEquals(List.of("My game"), names(), "there is always one");
        Projects.Game a = projects.create("Zorro ñ", "dungeon", "one"), b = projects.create("Zorro ñ", "dungeon", "two");
        assertEquals("zorro-n", a.id());
        assertEquals(List.of("My game", "Zorro ñ", "Zorro ñ 2"), names());
        assertEquals("two", Files.readString(b.folder().resolve("scenes/dungeon.scene.json")));
        assertEquals("a", projects.rename(b, "a").name());
        assertEquals(b.folder(), projects.find(b.id()).folder(), "the folder stays");
        assertEquals(List.of("My game", "a", "Zorro ñ"), names());
        assertThrows(IllegalArgumentException.class, () -> projects.rename(b, "zorro Ñ"));
        for (String bad : List.of("", " a", "../x", "nul", "a/b", "x".repeat(33))) assertThrows(IllegalArgumentException.class, () -> projects.rename(b, bad), bad);
        projects.rename(projects.find(null), "Main one");
        assertEquals("Main one", names().getFirst());
        assertThrows(IllegalArgumentException.class, () -> projects.delete(projects.find(null)));
        Path kept = projects.delete(a);
        assertEquals("one", Files.readString(kept.resolve("scenes/dungeon.scene.json")));
        assertEquals(List.of("Main one", "a"), names());
        assertEquals("zorro-n-3", projects.create("Zorro ñ", "dungeon", "three").id(), "the deleted one can come back");
        assertEquals(Projects.FIRST, projects.find("gone").id());
        assertEquals(Projects.FIRST, projects.find("../deleted").id());
        Files.writeString(b.folder().resolve("game.json"), "{ no");
        assertTrue(names().contains(b.id()), "a damaged name does not hide the game");
    }

    @Test
    void aSharedGameArrivesWhole() throws IOException {
        Projects.Game game = projects.create("Cueva", "dungeon", "one");
        for (String path : List.of("scenes/Cueva ñ 2.scene.json", "pieces/bridge.piece.json", "models/a/rock.glb", "models/rock.PNG", "models/notes.txt", "models/bad name.obj", "secret.txt")) {
            Files.createDirectories(game.folder().resolve(path).getParent());
            Files.writeString(game.folder().resolve(path), path);
        }
        Path file = projects.share(game, List.of(), (path, bytes) -> {});
        assertEquals("Cueva.mygame", file.getFileName().toString());
        assertEquals(file, projects.share(game, List.of(), (path, bytes) -> {}));
        assertEquals(List.of("Cueva.mygame"), files(root.resolve("shared")), "sharing again replaces it");
        Projects other = new Projects(root.resolve("other"), "test 1", () -> "My game");
        Projects.Game arrived = other.install(file, (path, bytes) -> {});
        assertEquals("Cueva", arrived.name());
        assertEquals(List.of("game.json", "models/a/rock.glb", "models/rock.PNG", "pieces/bridge.piece.json", "scenes/Cueva ñ 2.scene.json", "scenes/dungeon.scene.json"), files(arrived.folder()));
        assertEquals("scenes/Cueva ñ 2.scene.json", Files.readString(arrived.folder().resolve("scenes/Cueva ñ 2.scene.json")));
        assertEquals("Cueva 2", other.install(file, (path, bytes) -> {}).name());
        assertThrows(IllegalArgumentException.class, () -> projects.share(projects.find(null), List.of(), (path, bytes) -> {}), "there is nothing to share yet");
    }

    private static String manifest(Path file) throws IOException {
        try (var zip = new java.util.zip.ZipFile(file.toFile())) {
            return new String(zip.getInputStream(zip.getEntry("game.json")).readAllBytes());
        }
    }

    @Test
    void theLookGoesWithTheGame() throws IOException {
        Projects.Game game = projects.create("Cueva", "dungeon", "one");
        assertTrue(manifest(projects.share(game, List.of(), (path, bytes) -> {})).contains("\"format\": 1"), "the version before can still install it");
        for (String path : List.of(Projects.HUD, Projects.TITLE, "ui/logo.png", "ui/photo.JPG", "ui/my logo.png", "ui/more/logo.png", "ui/notes.txt")) {
            Files.createDirectories(game.folder().resolve(path).getParent());
            Files.writeString(game.folder().resolve(path), path);
        }
        List<String> checked = new java.util.ArrayList<>();
        Path file = projects.share(game, List.of(), (path, bytes) -> {
            assertEquals(path, new String(bytes));
            checked.add(path);
        });
        List<String> look = List.of(Projects.HUD, "ui/logo.png", "ui/photo.JPG", Projects.TITLE);
        assertEquals(look, checked);
        assertTrue(manifest(file).contains("\"format\": 2"));
        assertTrue(files(projects.install(file, (path, bytes) -> {}).folder()).containsAll(look));
        assertThrows(IllegalArgumentException.class, () -> projects.share(game, List.of(), (path, bytes) -> {
            throw new IllegalArgumentException("no");
        }));
        assertEquals(List.of("Cueva.mygame"), files(root.resolve("shared")), "the one from before stays");
    }

    /** An older one would leave out what it does not know of a level, and all would play on the same side. */
    @Test
    void aGameWithTeamsNeedsThisVersion() throws IOException {
        Projects.Game game = projects.create("Arena", "dungeon", "one");
        Path level = game.folder().resolve("scenes/dungeon.scene.json"), hud = game.folder().resolve(Projects.HUD);
        String goal = "{\"type\": \"goal\", \"data\": {\"kind\": \"Falls\", \"teams\": [%s]}}";
        for (String with : List.of(goal.formatted("{\"color\": \"red\"}"), "{\"type\": \"team flag\"}", "{\"goal.teams\": [{}]}")) {
            Files.writeString(level, with);
            assertTrue(manifest(projects.share(game, List.of(), (path, bytes) -> {})).contains("\"format\": 8"), with);
        }
        for (String without : List.of(goal.formatted(""), "{\"text\": \"the teams go in\"}")) {
            Files.writeString(level, without);
            assertFalse(manifest(projects.share(game, List.of(), (path, bytes) -> {})).contains("\"format\": 8"), without);
        }
        Files.createDirectories(hud.getParent());
        Files.writeString(hud, "{\"text\": \"{team.points}\"}");
        assertTrue(manifest(projects.share(game, List.of(), (path, bytes) -> {})).contains("\"format\": 8"));
    }

    /** The version before says that such a design is wrong, when what it needs is a newer engine. */
    @Test
    void aDesignWithNewDataNeedsThisVersion() throws IOException {
        Projects.Game game = projects.create("Cueva", "dungeon", "one");
        Path hud = game.folder().resolve(Projects.HUD);
        Files.createDirectories(hud.getParent());
        for (String text : List.of("{\"text\": \"{player.health}\"}", "{\"text\": \"{coins.name}: {player.coins}\"}", "{\"text\": \"{energy.name}\"}", "{\"text\": \"{victory.text}\"}", "{\"look\": \"text:fit\"}")) {
            Files.writeString(hud, text);
            assertTrue(manifest(projects.share(game, List.of(), (path, bytes) -> {})).contains("\"format\": " + (text.contains("health") ? 2 : 7)), text);
        }
    }

    @Test
    void onlyAGameWithAStoryNeedsThisVersion() throws IOException {
        Projects.Game game = projects.create("Cueva", "dungeon", "{\"type\": \"talk\"}");
        assertTrue(manifest(projects.share(game, List.of(), (path, bytes) -> {})).contains("\"format\": 1"));
        Path level = game.folder().resolve("scenes/dungeon.scene.json");
        Files.writeString(level, "{\"type\": \"talker\"}");
        assertTrue(manifest(projects.share(game, List.of(), (path, bytes) -> {})).contains("\"format\": 4"));
        Files.writeString(level, "{}");
        Files.writeString(game.folder().resolve(Projects.TASKS), "the tasks");
        Path file = projects.share(game, List.of(), (path, bytes) -> {});
        assertTrue(manifest(file).contains("\"format\": 4"));
        assertEquals("the tasks", Files.readString(projects.install(file, (path, bytes) -> {}).folder().resolve(Projects.TASKS)));
        assertThrows(IllegalArgumentException.class, () -> projects.install(file, (path, bytes) -> {
            if (path.equals(Projects.TASKS)) throw new IllegalArgumentException("damaged");
        }));
    }

    @Test
    void namesThatLookTheSame() throws IOException {
        String apart = "Cafe\u0301", together = "Caf\u00e9";
        Projects.Game a = projects.create("x", "dungeon", "one");
        assertEquals(together, projects.rename(a, apart).name());
        Projects.Game sent = projects.install(zip("game.json", GAME.replace("Cueva", apart), "scenes/" + apart + ".scene.json", "ok"), (path, bytes) -> {});
        assertEquals(together + " 2", sent.name());
        assertTrue(files(sent.folder()).contains("scenes/" + together + ".scene.json"));

        // A game taken back by copying it, and then deleted and shared again.
        Path deleted = projects.delete(sent);
        Files.createDirectories(sent.folder().resolve("scenes"));
        for (String path : files(deleted)) Files.copy(deleted.resolve(path), sent.folder().resolve(path));
        assertNotEquals(deleted, projects.delete(sent));
        Files.move(deleted, sent.folder());
        Projects.Game twin = projects.create("twin", "dungeon", "two");
        Files.copy(sent.folder().resolve("game.json"), twin.folder().resolve("game.json"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        assertNotEquals(projects.share(projects.find(sent.id()), List.of(), (path, bytes) -> {}), projects.share(projects.find(twin.id()), List.of(), (path, bytes) -> {}), "one does not replace the other");
        Files.createDirectories(twin.folder().resolve("rocks"));
        Files.writeString(twin.folder().resolve("rocks/a.obj"), "x");
        assertTrue(assertThrows(IllegalArgumentException.class, () -> projects.share(twin, List.of("rocks/a.obj"), (path, bytes) -> {})).getMessage().startsWith("Move this model"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> projects.share(twin, List.of("models/a.voxel"), (path, bytes) -> {})).getMessage().startsWith("A plugin reads"));
    }

    @Test
    void aBadFileLeavesNothing() throws IOException {
        String level = "scenes/dungeon.scene.json";
        for (String path : List.of("../evil.scene.json", "scenes/../../evil.scene.json", "/scenes/a.scene.json", "C:/a.glb", "models/../../a.glb", "models/..\\a.glb", "models/a.jar", "models/con.glb", "models/nul/a.glb",
                "models/a./b.glb", "plugins/a.jar", "a.txt", "ui/menu.editorgui.json", "ui/a.svg", "ui/a/b.png", "ui/con.png", "ui/a b.png", "ui/.png", "ui/../a.png", "scenes/con.scene.json", "scenes/com\u00b9.scene.json", "models/LPT\u00b2.glb", "SCENES/DUNGEON.scene.json", "scenes/Dungeon.scene.json")) {
            refused("The game has a file that is not allowed", zip("game.json", GAME, level, "ok", path, "x"));
        }
        assertFalse(Files.exists(root.resolve("evil.scene.json")) || Files.exists(root.getParent().resolve("evil.scene.json")));
        refused("The file is not a game", zip(level, "ok"));
        refused("The file is not a game", zip("game.json", "{}", level, "ok"));
        refused("The file is damaged", zip("game.json", "{ no", level, "ok"));
        refused("The game needs a newer version", zip("game.json", "{\"format\":9}", level, "ok"));
        refused("The game has no levels", zip("game.json", GAME));
        refused("A level cannot be read: dungeon", zip("game.json", GAME, level, "bad"));
        refused("The game is too large", zip("game.json", GAME, level, "x".repeat(17_000_000)));
        String[] many = new String[8200];
        for (int i = 0; i < many.length; i += 2) {
            many[i] = i == 0 ? "game.json" : "models/" + i + ".glb";
            many[i + 1] = i == 0 ? GAME : "";
        }
        refused("The game has too many files", zip(many));
        Path file = zip("game.json", GAME, level, "ok", "models/a.glb", "abc".repeat(500));
        byte[] whole = Files.readAllBytes(file);
        for (int length = 0; length < whole.length; length += 7) {
            Files.write(file, java.util.Arrays.copyOf(whole, length));
            refused("The file is damaged", file);
        }
        refused("A piece cannot be read: bridge", zip("game.json", GAME, level, "ok", "pieces/bridge.piece.json", "bad"));
        refused("The game is too large", zip("game.json", GAME, level, "ok", "pieces/bridge.piece.json", "x".repeat(4_000_001)));
        refused("The reason of the design", zip("game.json", GAME, level, "ok", Projects.HUD, "bad"));
        refused("The game is too large", zip("game.json", GAME, level, "ok", Projects.HUD, "x".repeat(Projects.MAX_DESIGN + 1)));
        refused("The game is too large", zip("game.json", GAME, level, "ok", "ui/a.png", "x".repeat(Projects.MAX_PICTURE + 1)));
        for (int format = 1; format <= 8; format++) {
            assertEquals("Old", projects.install(zip("game.json", "{\"format\":" + format + ",\"name\":\"Old\"}", level, "ok"), (path, bytes) -> {}).name().split(" ")[0]);
        }
        // A name that no folder could have still gives a game.
        assertEquals("game", projects.install(zip("game.json", "{\"format\":1,\"name\":\"../..\"}", level, "ok"), (path, bytes) -> {}).name());
    }
}
