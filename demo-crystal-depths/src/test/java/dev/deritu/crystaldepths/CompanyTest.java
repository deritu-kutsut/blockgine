package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.Invitation;
import dev.deritu.blockgine.ui.UiPainter;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Two players with the whole demo, through real sockets with their encryption and somebody in the middle who can cut them. */
class CompanyTest {
    private static final float W = 1280, H = 720;

    /** Carries the bytes both ways. */
    private static final class Wire implements AutoCloseable {
        final ServerSocket server = new ServerSocket(0, 10, InetAddress.getLoopbackAddress());
        final int to;
        final List<Socket> sockets = new ArrayList<>();
        volatile boolean broken;
        volatile int came;

        Wire(int to) throws IOException {
            this.to = to;
            Thread.ofVirtual().start(() -> {
                try {
                    while (true) {
                        Socket guest = server.accept();
                        came++;
                        if (broken) {
                            guest.close();
                            continue;
                        }
                        Socket host = new Socket(InetAddress.getLoopbackAddress(), to);
                        synchronized (sockets) {
                            sockets.add(guest);
                            sockets.add(host);
                        }
                        carry(guest, host);
                        carry(host, guest);
                    }
                } catch (IOException e) {
                    // Closed.
                }
            });
        }

        private static void carry(Socket from, Socket to) {
            Thread.ofVirtual().start(() -> {
                try (from; to) {
                    from.getInputStream().transferTo(to.getOutputStream());
                } catch (IOException e) {
                    // The same as the end.
                }
            });
        }

        void cut(boolean staysBroken) throws IOException {
            broken = staysBroken;
            synchronized (sockets) {
                for (Socket socket : sockets) socket.close();
                sockets.clear();
            }
        }

        @Override
        public void close() throws IOException {
            server.close();
            cut(true);
        }
    }

    @TempDir
    Path folder;
    private final List<AutoCloseable> open = new ArrayList<>();
    private final List<String> sounds = new ArrayList<>();
    private DepthsApp host, guest;
    private Wire wire;

    @AfterEach
    void close() throws Exception {
        letter = 0;
        for (AutoCloseable each : open.reversed()) each.close();
    }

    /** The skins of Ana and Leo, which may come later, or null. */
    private final java.util.Map<String, Things.Skin> skins = new java.util.concurrent.ConcurrentHashMap<>();
    /** What Ana opens. */
    private dev.deritu.blockgine.scene.Scene level;

    private static Things.Skin painted(int color) throws IOException {
        var picture = new java.awt.image.BufferedImage(64, 64, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 64 * 64; i++) picture.setRGB(i % 64, i / 64, color);
        var out = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(picture, "png", out);
        return new Things.Skin(out.toByteArray(), true);
    }

    private DepthsApp app(String name) {
        var assets = DepthsAssets.open();
        if (level != null) {
            byte[] file = Level.serializer().write(level).getBytes(java.nio.charset.StandardCharsets.UTF_8);
            var original = dev.deritu.blockgine.asset.AssetDatabase.classpath(DepthsAssets.class, "/crystal-depths");
            assets.mount(DepthsAssets.NAMESPACE, path -> DepthsAssets.id(path).toString().equals(Level.SCENE) ? file : original.read(path));
        }
        Things things = new Things(new Things.Source() {
            @Override
            public dev.deritu.blockgine.minecraft.MinecraftFiles files() {
                return path -> null;
            }

            @Override
            public Things.Skin skin() {
                return skins.get(name);
            }

            @Override
            public int version() {
                return 0;
            }
        }, Runnable::run, Runnable::run);
        DepthsApp made = new DepthsApp(assets, (sound, volume, pitch, pan) -> sounds.add(name + " " + sound), folder.resolve(name), name, "en_us", () -> {}, things);
        open.add(made);
        return made;
    }

    /** How wide a letter is, in parts of its height. Without any no text is cut into lines. */
    private static float letter;

    private static List<String> frame(DepthsApp app) {
        app.frame(0.05f, W, H);
        List<String> texts = new ArrayList<>();
        app.drawInterface(new UiPainter() {
            public void rect(float x, float y, float w, float h, float radius, int color) {}

            public void ellipse(float x, float y, float w, float h, int color) {}

            public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
                texts.add(text);
            }

            public void lines(List<Line> lines, float x, float y, float w, float h) {}

            public float textWidth(String text, float size, boolean bold) {
                return text.length() * size * letter;
            }

            public void image(String image, float x, float y, float w, float h, int tint) {}
        });
        return texts;
    }

    private void until(String what, BooleanSupplier done) throws InterruptedException {
        for (int i = 0; i < 1500 && !done.getAsBoolean(); i++) {
            frame(host);
            frame(guest);
            Thread.sleep(3);
        }
        assertTrue(done.getAsBoolean(), what + "; host " + frame(host) + "; guest " + frame(guest));
    }

    private void meet() throws Exception {
        host = app("Ana");
        guest = app("Leo");
        host.host(null, InetAddress.getLoopbackAddress(), 0);
        for (int i = 0; i < 500 && host.session() == null; i++) {
            frame(host);
            Thread.sleep(3);
        }
        Invitation real = host.session().invitation();
        wire = new Wire(real.port());
        open.add(wire);
        guest.address(new Invitation("127.0.0.1", wire.server.getLocalPort(), real.secret()).text());
        guest.action("join");
        until("both are there", () -> host.session().client().members().size() == 2 && guest.company.here() && guest.session().client().members().size() == 2 && guest.view() != null);
        until("both say what they are", () -> {
            if (host.choosesKind()) host.key("key.enter", false);
            if (guest.choosesKind()) guest.key("key.enter", false);
            return !host.stats().isEmpty() && !guest.stats().isEmpty() && !host.stats().containsKey("choose") && !guest.stats().containsKey("choose");
        });
    }

    private int leo() {
        return guest.session().client().player();
    }

    private static void click(DepthsApp app, int player, boolean removes) {
        frame(app);
        float[] at = app.company.button(player, removes);
        assertNotNull(at);
        assertTrue(app.click(at[0], at[1]));
    }

    @Test
    void theyTalkMuteAndMark() throws Exception {
        meet();
        assertTrue(frame(host).contains("Leo joined the match"), "" + frame(host));
        assertNull(guest.chatBox());
        assertTrue(guest.key("key.t", false));
        assertNotNull(guest.chatBox());
        assertTrue(guest.key("key.i", false), "the keys are for the text");
        assertFalse(guest.items.isOpen());
        guest.say("see https://example.com \u00A7chere");
        assertNull(guest.chatBox());
        until("the line arrives", () -> frame(host).contains("<Leo> see https://example.com chere"));
        // It fades, and is there again with the chat open.
        for (int i = 0; i < 230; i++) {
            frame(host);
            frame(guest);
        }
        assertFalse(frame(host).contains("<Leo> see https://example.com chere"));
        host.key("key.enter", false);
        assertTrue(frame(host).contains("<Leo> see https://example.com chere"));
        assertTrue(frame(host).contains("Players: 2"));
        click(host, leo(), false);
        host.back();
        assertNull(host.chatBox());
        guest.key("key.t", false);
        guest.say("can you read this?");
        until("the own screen has it", () -> guest.company.said().contains("<Leo> can you read this?"));
        for (int i = 0; i < 5; i++) frame(host);
        assertFalse(host.company.said().contains("<Leo> can you read this?"));
        // Marks go both ways, but the ones of who is muted are not seen.
        guest.pointer(700, 400);
        guest.input().press("key.r");
        until("the own mark", () -> guest.company.shownMarks().size() == 1);
        assertTrue(sounds.contains("Leo mark"));
        for (int i = 0; i < 5; i++) frame(host);
        assertTrue(host.company.shownMarks().isEmpty());
        host.pointer(700, 400);
        host.input().press("mouse.middle");
        until("the mark of the other", () -> guest.company.shownMarks().size() == 2);
        for (int i = 0; i < 130; i++) frame(guest);
        assertTrue(guest.company.shownMarks().isEmpty(), "they do not stay");
        // The list is also there while its key is held.
        assertFalse(frame(guest).contains("Players: 2"));
        guest.input().press("key.g");
        assertTrue(frame(guest).contains("Players: 2"));
        assertNull(guest.company.button(host.session().client().player(), true), "only the host removes");
        guest.input().release("key.g");
        assertFalse(frame(guest).contains("Players: 2"));
    }

    /** With the real keys: Enter is for the window while there is one, and for the chat after it. */
    @Test
    void rivalsDoNotReadWhatIsForTheTeam() throws Exception {
        level = TeamsTest.hall(Goal.FALLS, goal -> goal.points = 5);
        meet();
        until("both choose", () -> host.items.gathers() && guest.items.gathers());
        assertTrue(frame(guest).contains("Choose your team"));
        int me = leo();
        assertEquals(2, Sides.team(host.stats(), me));
        // A key of the window, which the other end sees, and back.
        guest.key("key.1", false);
        until("the other team", () -> Sides.team(host.stats(), me) == 1);
        guest.key("key.2", false);
        until("back", () -> Sides.team(host.stats(), me) == 2);
        guest.key("key.enter", false);
        assertNull(guest.chatBox());
        until("one is ready", () -> host.stats().getOrDefault("ready" + me, 0f) > 0);
        host.key("key.enter", false);
        until("it begins", () -> !host.stats().containsKey("gather") && !guest.stats().containsKey("gather") && !guest.items.isOpen() && !host.items.isOpen());

        guest.key("key.y", false);
        assertNotNull(guest.chatBox());
        assertTrue(frame(guest).contains("Only to your team: Blue"), "" + frame(guest));
        guest.say("behind the door");
        guest.key("key.enter", false);
        assertTrue(frame(guest).stream().anyMatch(text -> text.startsWith("To all.")), "" + frame(guest));
        guest.say("good luck");
        until("the line for all", () -> host.company.said().contains("<Leo> good luck"));
        assertTrue(guest.company.said().contains("[Blue] <Leo> behind the door"), "" + guest.company.said());
        host.key("key.t", false);
        host.say("/tm mine");
        until("the own one", () -> host.company.said().contains("[Red] <Ana> mine"));
        guest.pointer(700, 400);
        guest.input().press("key.r");
        until("the own mark", () -> guest.company.shownMarks().size() == 1);
        for (int i = 0; i < 20; i++) {
            frame(host);
            frame(guest);
            Thread.sleep(2);
        }
        assertTrue(host.company.shownMarks().isEmpty());
        assertTrue(host.company.said().stream().noneMatch(line -> line.contains("behind")), "" + host.company.said());
        assertTrue(guest.company.said().stream().noneMatch(line -> line.contains("mine")), "" + guest.company.said());
        host.input().press("key.g");
        List<String> list = frame(host);
        assertTrue(list.contains("[A] Ana") && list.contains("[B] Leo"), "" + list);
        // Nothing is read through it, and it says where they play, for which there is no room next to the points.
        guest.view().show("The match begins", 9);
        String points = "A  Red  0/5";
        letter = 0.6f;
        List<String> shown = frame(guest);
        assertTrue(shown.contains(points) && shown.contains("The match begins"), "" + shown);
        assertTrue(shown.stream().noneMatch(text -> text.startsWith("Playing on ")), "" + shown);
        guest.input().press("key.g");
        shown = frame(guest);
        assertTrue(shown.contains("Players: 2") && !shown.contains(points) && !shown.contains("The match begins"), "" + shown);
        assertEquals(1, shown.stream().filter(text -> text.startsWith("Playing on ")).count(), "" + shown);
        guest.input().release("key.g");
        assertTrue(frame(guest).contains(points));
    }

    /** Whoever leaves the window of the end is still in it, with their numbers. */
    @Test
    void whoLeavesAtTheEndKeepsTheirLine() throws Exception {
        level = TeamsTest.hall(Goal.FALLS, goal -> goal.seconds = 2);
        meet();
        until("both choose", () -> host.items.gathers() && guest.items.gathers());
        guest.key("key.enter", false);
        host.key("key.enter", false);
        until("the end", () -> host.stats().containsKey("winner"));
        assertTrue(frame(host).contains("Leo"), "" + frame(host));
        // The match waits a minute for somebody who only left, and forgets at once whom the host removes.
        host.session().remove(leo());
        until("they are gone", () -> host.session().client().members().size() == 1);
        List<String> shown = frame(host);
        assertTrue(shown.contains("Leo  Away") && !shown.contains("Nobody"), "" + shown);
    }

    @Test
    void theListIsNotUnderWhatAFallSays() throws Exception {
        level = Level.blank(1);
        var fire = level.create("fire").add(new dev.deritu.blockgine.logic.Hazard());
        fire.width = fire.depth = 60;
        fire.height = 6;
        fire.damage = 1000;
        meet();
        until("a fall", () -> frame(guest).contains("You fell"));
        guest.input().press("key.g");
        List<String> shown = frame(guest);
        assertTrue(shown.contains("Players: 2") && !shown.contains("You fell"), "" + shown);
        guest.input().release("key.g");
        until("it is said again", () -> frame(guest).contains("You fell"));
    }

    @Test
    void everybodyIsSeenTheSameOnBothScreens() throws Exception {
        skins.put("Ana", painted(0xFF123456));
        meet();
        int ana = host.session().client().player(), leo = leo();
        until("the one of the host", () -> guest.company.skin(ana) != null);
        assertArrayEquals(host.company.skin(ana).png(), guest.company.skin(ana).png());
        assertTrue(guest.company.skin(ana).slim());
        assertSame(guest.company.skin(ana), guest.company.skin(ana), "or its model would be made in each frame");
        assertNull(guest.company.skin(leo), "who has none is the same default at home");
        assertNull(host.company.skin(leo));
        // It is known late, and passes through a cut.
        skins.put("Leo", painted(0xFF654321));
        until("the one of the guest", () -> host.company.skin(leo) != null);
        assertArrayEquals(guest.company.skin(leo).png(), host.company.skin(leo).png());
        wire.cut(false);
        until("cut", () -> guest.session().client().phase() == GameClient.Phase.CLOSED);
        until("back with it", () -> guest.company.here() && guest.company.skin(ana) != null && host.company.skin(leo) != null);
        guest.key("key.t", false);
        click(guest, ana, false);
        assertNull(guest.company.skin(ana), "a muted one gets the default");
        assertNotNull(host.company.skin(leo));
        click(guest, ana, false);
        assertNotNull(guest.company.skin(ana));
        // One that cannot travel is not worn at home either.
        var large = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(128, 128, java.awt.image.BufferedImage.TYPE_INT_ARGB), "png", large);
        assertNotNull(host.company.skin(ana));
        skins.put("Ana", new Things.Skin(large.toByteArray(), false));
        frame(host);
        assertNull(host.company.skin(ana));
    }

    @Test
    void nothingInvisibleHappensInAScene() throws Exception {
        level = Level.blank(1);
        var gate = level.create("gate");
        gate.transform.position.set(12, 0, 8);
        var trigger = gate.add(new dev.deritu.blockgine.logic.Trigger());
        trigger.width = 4;
        trigger.depth = 40;
        trigger.signal = "go";
        var scene = level.create("scene").add(new dev.deritu.blockgine.logic.Cutscene());
        scene.on = "go";
        var text = new dev.deritu.blockgine.logic.Cutscene.Step(dev.deritu.blockgine.logic.Cutscene.Kind.TEXT, 0);
        text.text = "Once upon a time";
        text.seconds = 50;
        scene.steps.add(text);
        meet();
        guest.key("key.t", false);
        frame(guest);
        float[] mute = guest.company.button(host.session().client().player(), false);
        assertNotNull(mute);
        host.input().press("key.d");
        until("the scene", () -> frame(host).contains("Once upon a time") && frame(guest).contains("Once upon a time"));
        host.input().release("key.d");
        assertNull(guest.chatBox(), "the open chat does not take the keys of the scene");
        assertFalse(guest.key("key.t", false));
        assertFalse(guest.key("key.enter", false));
        assertNull(guest.chatBox());
        guest.input().press("key.g");
        guest.click(mute[0], mute[1]);
        guest.input().press("key.r");
        host.session().client().say("said during the scene");
        until("it arrives", () -> guest.company.said().contains("<Ana> said during the scene"));
        // Longer than a line stays.
        for (int i = 0; i < 260; i++) {
            frame(host);
            frame(guest);
        }
        assertTrue(frame(guest).contains("Once upon a time"));
        assertFalse(frame(guest).stream().anyMatch(line -> line.contains("said during")));
        guest.input().release("key.g");
        guest.input().release("key.r");
        for (DepthsApp one : List.of(host, guest)) one.input().press("key.e");
        until("the end", () -> frame(guest).contains("<Ana> said during the scene"));
        for (DepthsApp one : List.of(host, guest)) one.input().release("key.e");
        assertTrue(guest.company.shownMarks().isEmpty() && host.company.shownMarks().isEmpty(), "no mark");
        host.session().client().say("not muted");
        until("nobody was muted", () -> guest.company.said().contains("<Ana> not muted"));
    }

    @Test
    void aCutLineComesBackByItself() throws Exception {
        meet();
        int before = leo();
        guest.key("key.t", false);
        guest.say("hello");
        until("said", () -> host.company.said().contains("<Leo> hello"));
        wire.cut(true);
        until("the guest says so", () -> frame(guest).stream().anyMatch(text -> text.startsWith("Trying again: ")));
        until("the others know", () -> host.company.said().contains("Leo lost the connection"));
        assertTrue(host.session().client().member(before).ping() < 0);
        int came = wire.came;
        until("it tries more than once", () -> wire.came >= came + 2);
        wire.broken = false;
        until("it is back", () -> guest.session().client().phase() == GameClient.Phase.PLAYING && guest.view() != null && host.company.said().contains("Leo is back"));
        assertEquals(before, leo(), "the same hero");
        assertTrue(guest.company.said().contains("<Leo> hello"), "what was said is still there");
        guest.key("key.t", false);
        guest.say("I am back");
        until("and talks", () -> host.company.said().contains("<Leo> I am back"));
        // Whoever leaves while it tries is not brought back.
        wire.cut(true);
        until("lost again", () -> frame(guest).stream().anyMatch(text -> text.startsWith("Trying again: ")));
        guest.action("leave");
        wire.broken = false;
        for (int i = 0; i < 100; i++) {
            frame(guest);
            Thread.sleep(2);
        }
        assertTrue(guest.inMenu());
    }

    @Test
    void whoeverIsRemovedStaysOut() throws Exception {
        meet();
        int player = leo();
        host.key("key.t", false);
        click(host, player, true);
        frame(host);
        assertEquals(2, host.session().client().members().size(), "one click is not enough");
        click(host, player, true);
        until("out", () -> guest.session().client().phase() == GameClient.Phase.CLOSED);
        assertTrue(frame(guest).contains(GameServer.REMOVED));
        until("it is said", () -> host.company.said().contains("The host removed Leo from the match"));
        for (int i = 0; i < 100; i++) {
            frame(guest);
            Thread.sleep(2);
        }
        assertEquals(GameClient.Phase.CLOSED, guest.session().client().phase(), "it does not try by itself");
        guest.action("reconnect");
        until("answered", () -> guest.session() != null && guest.session().client().phase() == GameClient.Phase.CLOSED);
        assertEquals(GameServer.REMOVED, guest.session().client().closeReason());
        assertEquals(1, host.session().client().members().size());
    }

    /** The match does not wait for a guest, and may end behind the window of the pause. */
    @Test
    void whoIsPausedAtTheEndCanLeave() throws Exception {
        level = Level.blank(1);
        level.create("goal").add(new Goal()).win = "go";
        var timer = level.create("timer").add(new dev.deritu.blockgine.logic.Timer());
        timer.signal = "go";
        timer.every = 15;
        timer.times = 1;
        meet();
        guest.back();
        assertTrue(guest.windowed());
        until("the end", () -> guest.stats().getOrDefault("won", 0f) > 0);
        frame(guest);
        Focus.Spot leave = guest.spots().stream().filter(spot -> spot.name().contains("Leave")).findFirst().orElseThrow();
        guest.click(leave.middleX(), leave.middleY());
        assertNull(guest.session());
    }
}
