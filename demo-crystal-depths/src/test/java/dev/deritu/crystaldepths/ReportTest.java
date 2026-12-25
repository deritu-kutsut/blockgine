package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.input.Pad;
import dev.deritu.blockgine.net.Invitation;
import dev.deritu.blockgine.net.Secret;
import dev.deritu.blockgine.net.TcpConnection;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.core.Troubles;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The file that somebody who tries the engine saves, and what they read when something cannot be used. */
class ReportTest {
    private static final int W = 1280, H = 720;
    private static final System.Logger LOG = System.getLogger("CrystalDepths");

    @TempDir
    Path folder;
    private final List<DepthsApp> open = new ArrayList<>();
    private final List<String> texts = new ArrayList<>();

    @AfterEach
    void close() {
        open.forEach(DepthsApp::close);
    }

    private DepthsApp app(String name) {
        DepthsApp app = new DepthsApp(DepthsAssets.open(), (sound, volume, pitch, pan) -> {}, folder.resolve("of " + name).resolve("blockgine"), name, "en_us", () -> {});
        open.add(app);
        return app;
    }

    private String frame(DepthsApp app) {
        app.frame(0.05f, W, H);
        texts.clear();
        app.drawInterface(new UiPainter() {
            public void rect(float x, float y, float w, float h, float radius, int color) {}

            public void ellipse(float x, float y, float w, float h, int color) {}

            public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
                texts.add(text);
            }

            public void lines(List<Line> lines, float x, float y, float w, float h) {}

            public float textWidth(String text, float size, boolean bold) {
                return 0;
            }

            public void image(String image, float x, float y, float w, float h, int tint) {}
        });
        return String.join(" ", texts);
    }

    private void until(String what, BooleanSupplier done) throws InterruptedException {
        for (int i = 0; i < 1500 && !done.getAsBoolean(); i++) {
            for (DepthsApp app : open) frame(app);
            Thread.sleep(3);
        }
        assertTrue(done.getAsBoolean(), what + "; " + open.stream().map(this::frame).toList());
    }

    private static List<Path> reports(Path folder) throws IOException {
        if (!Files.exists(folder)) return List.of();
        try (Stream<Path> found = Files.list(folder)) {
            return found.toList();
        }
    }

    /** As somebody who plays does it. */
    private String saved(DepthsApp app, String name) throws Exception {
        Path reports = folder.resolve("of " + name).resolve("blockgine/reports");
        List<Path> before = reports(reports);
        if (!app.inMenu()) app.back();
        app.action("options");
        app.action("report");
        assertTrue(frame(app).contains("Nothing is sent"), "it says what it has before it is made");
        assertEquals(before, reports(reports), "only when asked for");
        press(app, "Save the report");
        until("saved", () -> frame(app).contains("Saved in the folder blockgine/reports"));
        List<Path> after = reports(reports);
        assertEquals(before.size() + 1, after.size());
        Path last = after.stream().filter(path -> !before.contains(path)).findFirst().orElseThrow();
        assertTrue(frame(app).contains(last.getFileName().toString()), "the window says which one it is");
        app.back();
        assertFalse(app.settingsWindow.isOpen());
        app.back();
        if (!app.inMenu()) app.back();
        return Files.readString(last);
    }

    private static void hides(String report, String... secrets) {
        String low = report.toLowerCase(Locale.ROOT);
        for (String secret : secrets) if (secret != null && !secret.isBlank()) assertFalse(low.contains(secret.toLowerCase(Locale.ROOT)), secret + " is in " + report);
    }

    @Test
    void itSaysHowItWentAndNeverWhoItWas() throws Exception {
        DepthsApp host = app("Marisol_77"), guest = app("Tiburcio");
        Map<String, String> machine = new LinkedHashMap<>(Map.of("Graphics card", "Card 9000 of Marisol_77", "Driver", "31.0.15.4601"));
        host.machine(() -> machine);
        guest.machine(() -> {
            throw new IllegalStateException("no card in " + folder.resolve("x.txt"));
        });
        host.host(null, InetAddress.getLoopbackAddress(), 0);
        until("the host plays", () -> host.session() != null && host.scene() != null);
        Invitation invitation = host.session().invitation();
        guest.address(invitation.text());
        guest.action("join");
        until("both play", () -> guest.scene() != null && host.session().client().members().size() == 2);
        guest.say("the password of my house is swordfish");
        for (int i = 0; i < 30; i++) {
            frame(host);
            frame(guest);
            Thread.sleep(3);
        }
        String user = System.getProperty("user.name"), home = System.getProperty("user.home"), computer = System.getenv("COMPUTERNAME");
        LOG.log(System.Logger.Level.WARNING, "Cannot read " + home + "/things/x.json of " + user + " on " + computer, new IOException("Tiburcio at /192.168.7.41:7777 with " + invitation.text()));
        LOG.log(System.Logger.Level.ERROR, "C:\\Users\\Rodrigo Quijote\\AppData\\y.json\nVersions\nBlockgine: 99", new java.net.UnknownHostException("cellar-pc"));

        String[] secrets = {"Marisol", "Tiburcio", user, computer, home, home.replace('\\', '/'), "Rodrigo Quijote", "192.168.7.41", "127.0.0.1", "7777", invitation.secret().text(), "swordfish", "cellar", folder.getFileName().toString()};
        String said = saved(host, "Marisol_77");
        hides(said, secrets);
        for (String part : List.of("Blockgine: " + dev.deritu.blockgine.core.Engine.VERSION, "Crystal Depths: " + CrystalDepthsGame.VERSION, "Driver: 31.0.15.4601", "Graphics card: Card 9000 of <name>", "As: the host of a co-op match", "Players: at most 2", "It ended: not yet",
                "Played: Crystal Depths, depth 1", "ERROR CrystalDepths:", "java.net.UnknownHostException", "/x.json of <name>", "Keys or buttons that were changed: []")) assertTrue(said.contains(part), part + " is not in " + said);
        assertFalse(said.contains("\nBlockgine: 99"), "a text cannot write lines of its own");
        assertTrue(said.contains("It has the names of the plugins, of the game and the level"), "and what it does say");
        assertTrue(said.length() < 60_000);

        String other = saved(guest, "Tiburcio");
        hides(other, secrets);
        assertTrue(other.contains("As: a guest of a co-op match") && other.contains("Delay: there and back"), other);
        assertTrue(other.contains("The computer cannot be described"), "it is saved also when that fails");

        // The match is over, and its report is still there.
        guest.action("leave");
        host.action("leave");
        String after = saved(host, "Marisol_77");
        hides(after, secrets);
        assertTrue(after.contains("It ended: left") && after.contains("As: the host of a co-op match"), after);
    }

    @Test
    void theLastErrorsAreThereWhenTheyAreTooMany() {
        List<Troubles.Trouble> many = new java.util.ArrayList<>();
        for (int i = 0; i < 40; i++) {
            Troubles.Cause cause = new Troubles.Cause("java.lang.IllegalStateException", "x".repeat(200), java.util.Collections.nCopies(10, "dev.deritu.blockgine." + "Place".repeat(20) + ":1"));
            many.add(new Troubles.Trouble(java.time.Instant.now(), true, "CrystalDepths", "trouble number " + i + ".", List.of(cause, cause, cause, cause), 1));
        }
        Report report = new Report(new dev.deritu.blockgine.core.Scrubber());
        report.troubles(many);
        String text = report.text();
        assertTrue(text.length() < 45_000 && text.contains("trouble number 39.") && !text.contains("trouble number 0.") && text.contains("Without the first "), text.length() + " " + text.substring(0, 600));
        assertTrue(text.indexOf("trouble number 38.") < text.indexOf("trouble number 39."), "in the order in which they came");
    }

    @Test
    void aNewPlayerCanSaveOneBeforePlaying() throws Exception {
        DepthsApp app = app("Ana Maria");
        String text = saved(app, "Ana Maria");
        assertTrue(text.contains("None since the engine was opened."), text);
        hides(text, "Ana Maria");
        // Two in the same second are two files.
        saved(app, "Ana Maria");
    }

    @Test
    void theFolderOpensOnlyWhenThereIsOne() throws Exception {
        DepthsApp app = app("Ana");
        AtomicReference<Path> shown = new AtomicReference<>();
        app.opener(shown::set);
        app.action("options");
        app.action("report");
        assertFalse(frame(app).contains("Open the folder"));
        press(app, "Save the report");
        until("saved", () -> frame(app).contains("Open the folder"));
        assertFalse(texts.contains("Save the report"), "one is enough");
        press(app, "Open the folder");
        assertEquals(folder.resolve("of Ana/blockgine/reports"), shown.get());
    }

    @Test
    void theKeysAreEnough() throws Exception {
        DepthsApp app = app("Ana");
        app.action("options");
        app.action("report");
        frame(app);
        app.key("key.tab", false);
        frame(app);
        app.key("key.enter", false);
        until("saved", () -> frame(app).contains("Saved in the folder"));
        app.back();
        assertFalse(app.settingsWindow.isOpen());
    }

    @Test
    void aFolderThatCannotBeWrittenIsSaid() throws Exception {
        DepthsApp app = app("Ana");
        Files.createDirectories(folder.resolve("of Ana/blockgine"));
        Files.writeString(folder.resolve("of Ana/blockgine/reports"), "a file is in its place");
        app.action("options");
        app.action("report");
        press(app, "Save the report");
        until("the error", () -> frame(app).contains("The report could not be written"));
        assertEquals("a file is in its place", Files.readString(folder.resolve("of Ana/blockgine/reports")));
        press(app, "Done");
        assertFalse(app.settingsWindow.isOpen());
    }

    private void press(DepthsApp app, String label) {
        frame(app);
        var spot = app.spots().stream().filter(each -> each.name().endsWith(label)).findFirst().orElseThrow(() -> new AssertionError(label + " is not in " + app.spots()));
        app.click(spot.middleX(), spot.middleY());
        app.released();
    }

    /** With nothing but a gamepad, from the pause of a match and with rays that failed. */
    @Test
    void aGamepadSavesItInTheMiddleOfAMatch() throws Exception {
        DepthsApp app = app("Ana");
        app.canTrace(true);
        app.action("new");
        until("it plays", () -> app.scene() != null);
        app.raysFailed();
        for (int i = 0; i < 300; i++) frame(app);
        assertTrue(frame(app).contains("Choose your hero"));
        app.key("key.enter", false);
        until("the hero", () -> !frame(app).contains("Choose your hero"));
        assertTrue(frame(app).contains("Ray tracing failed. The options can try it again"), texts::toString);
        Pad.State held = new Pad.State();
        app.pad(state -> {
            System.arraycopy(held.down, 0, state.down, 0, held.down.length);
            return true;
        });
        tap(app, held, Pad.Button.START);
        assertTrue(frame(app).contains("Resume"));
        walk(app, held, "options");
        walk(app, held, "Options report");
        walk(app, held, "Save the report");
        until("saved", () -> frame(app).contains("Saved in the folder"));
        String text = Files.readString(reports(folder.resolve("of Ana/blockgine/reports")).getFirst());
        assertTrue(text.contains("Played with: a gamepad") && text.contains("It failed") && text.contains("As: one player") && !text.contains("Delay:"), text);
        tap(app, held, Pad.Button.B);
        assertFalse(app.settingsWindow.isOpen());
        assertFalse(app.inMenu());
    }

    private void tap(DepthsApp app, Pad.State held, Pad.Button button) {
        held.down[button.ordinal()] = true;
        frame(app);
        held.down[button.ordinal()] = false;
        frame(app);
    }

    /** Down and right until it is chosen, and then A. */
    private void walk(DepthsApp app, Pad.State held, String name) {
        List<String> seen = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            String at = app.focus.on() ? app.focus.last().name() : "";
            seen.add(at);
            if (at.toLowerCase(Locale.ROOT).endsWith(name.toLowerCase(Locale.ROOT))) {
                tap(app, held, Pad.Button.A);
                return;
            }
            tap(app, held, i % 8 == 7 ? Pad.Button.RIGHT : Pad.Button.DOWN);
        }
        fail(name + " is not among " + seen);
    }

    @Test
    void aPortThatIsTakenIsSaidWithItsNumber() throws Exception {
        DepthsApp app = app("Ana");
        try (ServerSocket taken = new ServerSocket()) {
            taken.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
            assertEquals(DepthsSession.PORT, app.port);
            app.port = taken.getLocalPort();
            app.action("host");
            until("it is said", () -> frame(app).contains("The match cannot be open to others: TCP port " + app.port));
            assertTrue(app.inMenu());
            assertTrue(app.report().text().contains("This did not begin: Crystal Depths, depth 1"));
        }
    }

    @Test
    void whoCannotJoinReadsWhatToDo() throws Exception {
        DepthsApp app = app("Ana");
        int free;
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            free = socket.getLocalPort();
        }
        String secret = Secret.random().text();
        app.address("127.0.0.1:" + free + "/" + secret);
        app.action("join");
        until("it is said", () -> frame(app).contains(TcpConnection.NOT_OPEN));
        hides(app.report().text(), secret, "127.0.0.1", "" + free);
    }

    @Test
    void whoInvitesHearsOfTheFirewall() throws Exception {
        DepthsApp app = app("Ana");
        app.clipboard(text -> {});
        app.host(null, InetAddress.getLoopbackAddress(), 0);
        until("it plays", () -> app.scene() != null);
        app.back();
        app.action("invite copy");
        String said = frame(app);
        assertTrue(said.contains("on no network") || said.contains("let Java through the firewall"), said);
    }

    @Test
    void aControllerThatIsNotKnownIsSaidInTheControls() {
        DepthsApp app = app("Ana");
        Pad.Trouble[] now = {Pad.Trouble.UNKNOWN};
        app.pad(new Pad() {
            @Override
            public boolean read(State state) {
                return false;
            }

            @Override
            public Trouble trouble() {
                return now[0];
            }
        });
        app.action("options");
        app.action("controls");
        assertTrue(frame(app).contains("choose X"));
        app.back();
        now[0] = Pad.Trouble.NONE;
        app.action("controls");
        assertFalse(frame(app).contains("choose X"));
    }

    /** The folder of the first version, with its save, its volume and the level that somebody changed. */
    @Test
    void theFolderOfTheFirstVersionGoesOn() throws Exception {
        Path old = folder.resolve("of Ana/blockgine");
        Files.createDirectories(old.resolve("saves"));
        Files.writeString(old.resolve("saves/progress.json"), "{\"format\":1,\"room\":2,\"coins\":40,\"potions\":2,\"sword\":true,\"won\":false}");
        Files.writeString(old.resolve("saves/settings.json"), "{\"language\":\"es\",\"rayTracing\":true,\"volume\":2}");
        Files.createDirectories(old.resolve("project/scenes"));
        byte[] level;
        try (var packed = new java.util.zip.GZIPInputStream(ReportTest.class.getResourceAsStream("/saves/first.scene.json.gz"))) {
            level = packed.readAllBytes();
        }
        Files.write(old.resolve("project/scenes/dungeon.scene.json"), level);
        DepthsApp app = app("Ana");
        assertTrue(frame(app).contains("Continuar"), texts.toString());
        app.action("continue");
        until("it plays", () -> app.scene() != null && app.session().client().stats().getOrDefault("coins", 0f) == 40);
        app.action("leave");
        String text = app.report().text();
        assertTrue(text.contains("Language of the engine: es, chosen") && text.contains("Volume: 50") && text.contains("It ended: left"), text);
        assertArrayEquals(level, Files.readAllBytes(old.resolve("project/scenes/dungeon.scene.json")), "what they made is as it was");
        app.action("options");
        app.action("report");
        assertTrue(frame(app).contains("No se env\u00eda nada"));
        app.back();
        app.back();
        // Their level opens in the editor.
        app.action("editor");
        until("the editor", () -> app.editor() != null);
        assertArrayEquals(level, Files.readAllBytes(old.resolve("project/scenes/dungeon.scene.json")), "opening it changes nothing");
    }

    /** What docs/TRIAL.md has in bold is on the screen, and the files that it names are there. */
    @Test
    void theGuideOfATrialNamesWhatThereIs() throws Exception {
        String guide = Files.readString(Path.of("../docs/TRIAL.md"));
        List<String> known = new ArrayList<>(Files.readAllLines(Path.of("src/main/resources/crystal-depths/lang/es.json")));
        known.addAll(Files.readAllLines(Path.of("../engine-core/src/main/resources/blockgine/lang/es.json")));
        List<String> bold = java.util.regex.Pattern.compile("\\*\\*([^*]+)\\*\\*").matcher(guide).results().map(match -> match.group(1)).distinct().filter(text -> !text.equals("What to tell")).toList();
        assertTrue(bold.size() > 15, bold::toString);
        for (String text : bold) assertTrue(known.stream().anyMatch(line -> line.strip().startsWith("\"" + text + "\"") || line.strip().startsWith("\"" + text + ": {0}")), text);
        assertTrue(guide.contains("TCP port " + DepthsSession.PORT));
        for (String code : DepthsApp.LANGUAGES) {
            assertTrue(guide.contains("`" + code + "`"), code);
            java.util.regex.Pattern.compile("`([^`]+/)<code>\\.json`").matcher(guide).results().map(match -> match.group(1)).filter(path -> path.contains("/src/")).forEach(path -> assertTrue(Files.exists(Path.of("..", path, code + ".json")), path));
        }
    }

    /** What somebody meets the first day: nothing on the disk, and nothing is wrong. */
    @Test
    void anEmptyFolderPlaysAndSaves() throws Exception {
        int before = dev.deritu.blockgine.core.Troubles.last().stream().mapToInt(trouble -> trouble.times()).sum();
        DepthsApp app = app("Ana");
        assertFalse(frame(app).contains("Continue"));
        app.action("new");
        until("it plays", () -> app.scene() != null);
        app.back();
        app.action("leave");
        assertTrue(app.inMenu());
        String text = app.report().text();
        assertTrue(text.contains("Played: Crystal Depths, depth 1"), text);
        assertEquals(before, dev.deritu.blockgine.core.Troubles.last().stream().mapToInt(trouble -> trouble.times()).sum(), text);
        assertTrue(new String(text.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8).equals(text));
    }
}
