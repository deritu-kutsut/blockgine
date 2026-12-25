package dev.deritu.blockgine.fabric;

import dev.deritu.blockgine.input.Pad;
import com.mojang.blaze3d.platform.InputConstants;
import dev.deritu.crystaldepths.DepthsApp;
import dev.deritu.crystaldepths.DepthsBot;
import dev.deritu.crystaldepths.Enchanter;
import dev.deritu.crystaldepths.Foe;
import dev.deritu.crystaldepths.Goal;
import dev.deritu.crystaldepths.Merchant;
import dev.deritu.crystaldepths.Pickup;
import dev.deritu.crystaldepths.Spawner;
import dev.deritu.blockgine.editor.EditorView;
import dev.deritu.blockgine.logic.Message;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.MovingPart;
import dev.deritu.blockgine.logic.Sky;
import dev.deritu.blockgine.logic.Weather;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.Teleporter;
import dev.deritu.blockgine.logic.Timer;
import dev.deritu.blockgine.minecraft.MobFiles;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.plugin.PluginFolder;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.ui.UiView;
import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.Label;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.util.Util;
import org.joml.Vector3f;

/**
 * Opens the engine without anyone at the keyboard and saves pictures, to check it in the real game.
 * It only runs with {@code -Dblockgine.selftest=<folder>}; {@code -Dblockgine.selftest.seconds} sets how long it plays
 * and {@code -Dblockgine.selftest.join} the invitation to join instead of playing alone, or @ and the file
 * that has it, so that the secret is not among the arguments of the program. {@code -Dblockgine.selftest.host=<file>} opens a match to others and
 * writes its invitation there, for a second Minecraft that joins with that file.
 */
final class SelfTest {
    private final Path folder;
    private final int seconds = Integer.getInteger("blockgine.selftest.seconds", 60);
    private OpeningScreen opening;
    private EngineScreen screen;
    private int ticks, wonAt = -1, bossAt = -1, titleTicks;
    private float startX;
    private int drawn;
    private static final int FREE_TICKS = 170 + 8 * 20;
    private SlowFrames slow;
    /** What Minecraft has played since the last line of the log, and how many times. */
    private final Map<String, Integer> heard = new TreeMap<>();

    private SelfTest(Path folder) {
        this.folder = folder;
    }

    static void registerIfAsked() {
        String folder = System.getProperty("blockgine.selftest");
        if (folder == null) return;
        SelfTest test = new SelfTest(Path.of(folder));
        ClientTickEvents.END_CLIENT_TICK.register(test::tick);
    }

    private void tick(Minecraft client) {
        if (opening != null && screen == null) {
            if (client.gui.screen() == opening) return;
            screen = opening.engine();
            screen.frameBegins = slow::frame;
            screen.frameEnds = slow::engine;
            screen.scripted = true;
        }
        if (screen == null) {
            if (!(client.gui.screen() instanceof TitleScreen) || client.gui.overlay() != null) return;
            if (++titleTicks == 40) picture(client, "title");
            if (titleTicks < 45) return;
            client.getSoundManager().addListener((sound, events, range, moving) -> heard.merge(sound.getIdentifier().getPath(), 1, Integer::sum));
            slow = new SlowFrames();
            slow.frame();
            client.gui.setScreen(opening = new OpeningScreen(client.gui.screen()));
            opening.frameBegins = slow::frame;
            // Nobody touches the keys, and Minecraft would draw less frames after a minute.
            client.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
            // The mouse of whoever is at the computer would show up in the pictures.
            return;
        }
        ticks++;
        if (ticks == 8) slow.doing("in the menu");
        if (ticks == 10 && screen.app().rayTracing() != Boolean.getBoolean("blockgine.selftest.rays")) screen.app().action("rays");
        String language = System.getProperty("blockgine.selftest.language", "en");
        for (int i = 0; ticks == 10 && i < 50 && !screen.app().language().code().equals(language); i++) screen.app().action("language");
        if (ticks == 20) picture(client, "menu");
        // They are offered once, in front of what the other tests click on.
        boolean steps = Boolean.getBoolean("blockgine.selftest.steps");
        if (!steps && screen.app().editor() instanceof EditorView view && view.shows("No, thanks")) press(client, view, "No, thanks");
        if (steps && ticks >= 30 && guideStep < GUIDE_STEPS) {
            if (screen.drawn != drawn && !screen.app().writing()) steps(client);
            drawn = screen.drawn;
            return;
        }
        if (Boolean.getBoolean("blockgine.selftest.breakrays")) {
            breakRays(client);
            return;
        }
        if (Boolean.getBoolean("blockgine.selftest.editor")) {
            // The buttons are where the last frame drew them, so each step waits for one, and for the disk.
            if (screen.drawn == drawn || screen.app().writing()) ticks--;
            else editor(client);
            // Rays go off and on again in the middle of a match.
            if (screen.drawn != drawn && (ticks == 236 || ticks == 242) && Boolean.getBoolean("blockgine.selftest.rays")) screen.app().action("rays");
            drawn = screen.drawn;
            return;
        }
        if (Boolean.getBoolean("blockgine.selftest.free") && ticks < FREE_TICKS) {
            // The buttons are where the last frame drew them.
            if (screen.drawn == drawn || screen.app().writing()) ticks--;
            else free(client);
            drawn = screen.drawn;
            return;
        }
        if (Boolean.getBoolean("blockgine.selftest.talk") && ticks >= 30 && talkStep < TALK_STEPS) {
            // As in the editor, whose buttons are where the last frame drew them.
            if (screen.drawn != drawn && !screen.app().writing()) talk(client);
            drawn = screen.drawn;
            ticks--;
            return;
        }
        if (Boolean.getBoolean("blockgine.selftest.ride") && ticks >= 30) {
            if (screen.drawn != drawn && !screen.app().writing()) ride(client);
            drawn = screen.drawn;
            ticks--;
            return;
        }
        if (Boolean.getBoolean("blockgine.selftest.sky") && ticks >= 30) {
            if (screen.drawn != drawn && !screen.app().writing()) sky(client);
            drawn = screen.drawn;
            ticks--;
            return;
        }
        if (STORY > 0 && ticks >= 30) {
            if (screen.drawn != drawn) story(client);
            drawn = screen.drawn;
            return;
        }
        if (Boolean.getBoolean("blockgine.selftest.windows")) {
            // What a step does is only seen in the next frame.
            if (screen.drawn == drawn) ticks--;
            else windows(client);
            drawn = screen.drawn;
            return;
        }
        if (Boolean.getBoolean("blockgine.selftest.pad")) {
            // What a button does is only seen in the next frame.
            if (screen.drawn == drawn) ticks--;
            else pad(client);
            drawn = screen.drawn;
            return;
        }
        if (HOST != null && !hosted) {
            host(client);
            return;
        }
        if (ticks == 30 && HOST == null && showStep < SHOW_PAGES * SHOW_TICKS && !Boolean.getBoolean("blockgine.selftest.continue") && System.getProperty("blockgine.selftest.join") == null) {
            show(client);
            ticks--;
            return;
        }
        if (ticks == 30) {
            slow.doing("a match starts");
            String server = System.getProperty("blockgine.selftest.join");
            if (server != null) screen.app().address(server.startsWith("@") ? invitation(server.substring(1)) : server);
            if (HOST != null) return;
            if (server != null) screen.app().action("join");
            // The button to start is in another place when there is a saved game.
            else screen.app().action(Boolean.getBoolean("blockgine.selftest.continue") ? "continue" : "new");
        }
        if (ticks > 30 && heroes(client)) {
            ticks--;
            return;
        }
        // Real key events move the hero first; then the bot takes over.
        if (ticks == 50 && screen.app().view() != null) {
            startX = screen.app().view().camera.target.x;
            key(InputConstants.KEY_D, true);
        }
        if (ticks == 70 && screen.app().view() != null) {
            key(InputConstants.KEY_D, false);
            BlockgineClient.LOG.info("Self test: the D key moved the camera {} m", screen.app().view().camera.target.x - startX);
        }
        if (ticks > 80 && (HOST != null || System.getProperty("blockgine.selftest.join") != null)) company(client);
        else if (ticks == 80 && HOST == null && System.getProperty("blockgine.selftest.join") == null) {
            slow.doing("playing");
            screen.app().autoplay();
        }
        if (Boolean.getBoolean("blockgine.selftest.reloads") && ticks >= 200) reload(client);
        boolean fighting = screen.app().session() != null && screen.app().session().client().stats().getOrDefault("boss", -1f) >= 0;
        if (fighting && bossAt < 0) {
            bossAt = ticks;
            slow.doing("the boss wakes");
        }
        film(client);
        if (bossAt >= 0 && ticks == bossAt + 60) slow.doing("fighting the boss");
        if (ticks > 30 && ticks % 60 == 0) {
            picture(client, "play-%03d".formatted((ticks - 30) / 20));
            BlockgineClient.LOG.info("Self test: {}, {} {}", screen.timing(), slow.garbage(), screen.app().session() == null ? "" : screen.app().session().client().stats());
            BlockgineClient.LOG.info("Self test: heard {}", heard);
            heard.clear();
        }
        // The doors, seen from further away.
        if (Boolean.getBoolean("blockgine.selftest.free")) {
            if (ticks < 480 && ticks % 5 == 0) picture(client, "free-way-" + ticks);
        } else if (HOST == null && System.getProperty("blockgine.selftest.join") == null) {
            windowsOfMatch(client);
        }
        boolean won = screen.app().session() != null && screen.app().session().client().stats().getOrDefault("won", 0f) > 0;
        if (won && wonAt < 0) {
            wonAt = ticks;
            BlockgineClient.LOG.info("Self test: the game was won");
        }
        if (wonAt >= 0 && ticks == wonAt + 20) picture(client, "victory");
        if (ticks > seconds * 20 || wonAt >= 0 && ticks > wonAt + 40) {
            BlockgineClient.LOG.info("Self test: finished, won={}", won);
            stop(client);
        }
    }

    private static String invitation(String file) {
        try {
            return Files.readString(Path.of(file));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static final String HOST = System.getProperty("blockgine.selftest.host");
    /** Ticks that the host waits for somebody, because another Minecraft takes a while to open. */
    private static final int GUEST_TICKS = 10 * 60 * 20;
    private boolean hosted;
    private int hosting, waited, together;

    /** Opens a match as a player does, copies its invitation with the button and leaves it in a file. The clipboard gets back what it had. */
    private void host(Minecraft client) {
        var app = screen.app();
        // The buttons are where the last frame drew them.
        if (screen.drawn == drawn || ticks < 30) return;
        drawn = screen.drawn;
        if (hosting == 6 && app.view() == null) return;
        if (TEAMS && hosting < 6) {
            arena(client);
            return;
        }
        switch (++hosting) {
            case 2 -> click(client, app.menu().box("Co-op"));
            case 5 -> click(client, app.menu().box("Host co-op"));
            case 30 -> key(InputConstants.KEY_ESCAPE);
            case 36 -> picture(client, "co-op invite");
            case 38 -> {
                String before = client.keyboardHandler.getClipboard();
                click(client, app.windows().box("Pause invite"));
                String copied = client.keyboardHandler.getClipboard();
                // What was not a text cannot come back, but the secret does not stay there either.
                client.keyboardHandler.setClipboard(before);
                Path file = Path.of(HOST).toAbsolutePath(), part = file.resolveSibling(file.getFileName() + ".part");
                try {
                    if (!copied.contains("/")) throw new IOException("the button copied no invitation");
                    Files.createDirectories(file.getParent());
                    Files.writeString(part, copied);
                    Files.move(part, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    BlockgineClient.LOG.info("Self test: the invitation is in {}", file);
                } catch (IOException e) {
                    BlockgineClient.LOG.error("Self test: there is no invitation: {}", e.getMessage());
                    stop(client);
                }
            }
            case 42 -> {
                key(InputConstants.KEY_ESCAPE);
                hosted = true;
                ticks = 80;
            }
            default -> { }
        }
    }

    /** Both Minecrafts play the example with two teams, instead of a depth. */
    private static final boolean TEAMS = Boolean.getBoolean("blockgine.selftest.teams");
    private int arenaStep, matchStep;

    /** From the editor to a match for others in the example, with its buttons. */
    private void arena(Minecraft client) {
        var app = screen.app();
        EditorView editor = app.editor();
        // It takes a while to open in a folder without anything.
        if (arenaStep >= 2 && (editor == null || arenaStep < 8 && !offers(editor, "Levels") && !offers(editor, "No, thanks"))) return;
        int others = dev.deritu.crystaldepths.Samples.TWO_BANNERS.ordinal(), step = ++arenaStep;
        if (step == 2) app.action("editor");
        else if (step == 8 && offers(editor, "No, thanks")) press(client, editor, "No, thanks");
        else if (step == 13 && !offers(editor, "Levels") && !offers(editor, "New level")) arenaStep--;
        else if (step == 14 && !offers(editor, "New level")) press(client, editor, "Levels");
        else if (step >= 20 && step < 20 + 4 * others) {
            if (step % 4 == 0) press(client, editor, "Example >");
        } else if (step == 24 + 4 * others) press(client, editor, "Start from this example");
        else if (step == 34 + 4 * others) picture(client, "teams editor");
        else if (step == 36 + 4 * others) {
            press(client, editor, "Play co-op");
            hosting = 6;
        }
    }

    private static boolean offers(EditorView editor, String label) {
        try {
            return editor.find(label) != null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** They choose, write to their own team, and the bots play until somebody wins. */
    private void teams(Minecraft client) {
        var app = screen.app();
        if (app.session() == null || app.view() == null) return;
        var stats = app.session().client().stats();
        switch (++matchStep) {
            case 1 -> slow.doing("a match of teams");
            case 20 -> picture(client, "teams window");
            case 24 -> key(InputConstants.KEY_RETURN);
            case 40 -> picture(client, "teams ready");
            case 41 -> {
                // The countdown, and whatever the other Minecraft takes to say that it is ready.
                if (stats.containsKey("gather")) matchStep--;
                else BlockgineClient.LOG.info("Self test: team {} of {}", stats.get("team"), app.session().client().members());
            }
            case 50 -> key(InputConstants.KEY_Y);
            case 54 -> {
                for (char c : "only for us".toCharArray()) screen.charTyped(new CharacterEvent(c));
            }
            case 56 -> picture(client, "teams chat");
            case 58 -> key(InputConstants.KEY_RETURN);
            case 70 -> app.autoplay();
            default -> {
                if (matchStep < 70 || stats.containsKey("winner")) {
                    if (stats.containsKey("winner") && matchStep < 100_000) {
                        matchStep = 100_000;
                        BlockgineClient.LOG.info("Self test: team {} won, and this one has {} points of {}", stats.get("winner"), stats.get("points" + stats.get("team").intValue()), stats.get("pointsOf"));
                    }
                    if (matchStep == 100_020) picture(client, "teams end");
                } else if (matchStep % 100 == 0) picture(client, "teams play " + matchStep / 100);
            }
        }
    }

    /** What the pretended gamepad does now. */
    private final Pad.State held = new Pad.State();
    private int padStep, padWait, fights;

    private void tap(Minecraft client, Pad.Button button) {
        for (boolean down : new boolean[] {true, false}) {
            held.down[button.ordinal()] = down;
            screen.app().frame(0, client.getWindow().getWidth(), client.getWindow().getHeight());
        }
    }

    /** A room and some windows with a gamepad that is not there, and nothing else. It goes through the same code as a real one, but for SDL. */
    private void pad(Minecraft client) {
        var app = screen.app();
        if (padStep == 0) app.pad(state -> {
            System.arraycopy(held.down, 0, state.down, 0, held.down.length);
            state.leftX = held.leftX;
            state.leftY = held.leftY;
            state.rightX = held.rightX;
            state.rightY = held.rightY;
            state.rightTrigger = held.rightTrigger;
            return true;
        });
        if (--padWait > 0) return;
        padWait = 6;
        switch (padStep++) {
            case 0 -> tap(client, Pad.Button.DOWN);
            case 1 -> picture(client, "pad menu");
            case 2 -> app.action("options");
            case 3 -> tap(client, Pad.Button.DOWN);
            case 4 -> picture(client, "pad options");
            case 5 -> app.action("controls");
            case 6 -> tap(client, Pad.Button.DOWN);
            case 7 -> picture(client, "controls");
            case 8 -> tap(client, Pad.Button.A);
            case 9 -> picture(client, "controls waiting");
            case 10 -> tap(client, Pad.Button.P1);
            case 11, 13, 15 -> tap(client, Pad.Button.B);
            case 12 -> app.action("accessibility");
            case 14 -> app.action("coop");
            case 16 -> {
                slow.doing("a match with a gamepad");
                app.action("new");
                padWait = 100;
            }
            case 17 -> {
                if (app.view() == null) {
                    padStep--;
                    return;
                }
                if (app.choosesKind()) {
                    // The second one, with the cross.
                    tap(client, Pad.Button.DOWN);
                    picture(client, "pad hero");
                    tap(client, Pad.Button.A);
                    padWait = 20;
                    padStep--;
                    return;
                }
                tap(client, Pad.Button.B);
                held.leftX = 0.6f;
                padWait = 30;
            }
            case 18 -> {
                picture(client, "pad walks");
                held.leftX = 0;
                held.rightX = 1;
                held.rightY = -0.3f;
                padWait = 10;
            }
            case 19 -> picture(client, "pad aims");
            case 20 -> {
                // Towards the nearest enemy, as a player does.
                if (fights++ > 20 * 25) return;
                fight(app);
                padWait = 1;
                if (fights == 60 || fights == 200) picture(client, "pad fights " + fights);
                padStep--;
            }
            case 21 -> tap(client, Pad.Button.BACK);
            case 22 -> {
                for (int i = 0; i < 4; i++) tap(client, Pad.Button.DOWN);
            }
            case 23 -> picture(client, "pad bag");
            case 24 -> tap(client, Pad.Button.B);
            case 25 -> tap(client, Pad.Button.START);
            case 26 -> picture(client, "pad pause");
            case 27 -> tap(client, Pad.Button.B);
            case 28 -> app.pad(state -> false);
            case 29 -> picture(client, "pad unplugged");
            default -> {
                BlockgineClient.LOG.info("Self test: the gamepad finished, {}", app.session() == null ? "without a match" : app.session().client().stats());
                stop(client);
            }
        }
    }

    private void fight(DepthsApp app) {
        held.leftX = held.leftY = held.rightX = held.rightY = held.rightTrigger = 0;
        if (app.session() == null || app.view() == null) return;
        var client = app.session().client();
        var me = client.entities().get(client.player());
        if (me == null) return;
        var near = client.entities().values().stream().filter(DepthsBot::enemy).min(java.util.Comparator.comparingDouble(e -> Math.hypot(e.x() - me.x(), e.z() - me.z()))).orElse(null);
        if (near == null) {
            held.leftX = 1;
            return;
        }
        // The camera may be turned, and the stick goes with the screen.
        float x = near.x() - me.x(), z = near.z() - me.z(), far = Math.max(0.01f, (float) Math.hypot(x, z)), yaw = app.view().camera.yaw;
        float right = (x * (float) Math.cos(yaw) - z * (float) Math.sin(yaw)) / far, down = (x * (float) Math.sin(yaw) + z * (float) Math.cos(yaw)) / far;
        held.rightX = right;
        held.rightY = down;
        if (far > 1.8f) {
            held.leftX = right;
            held.leftY = down;
        } else held.rightTrigger = 1;
    }

    /** What two players do with each other. Both sides run it from the moment that they see each other. */
    private void company(Minecraft client) {
        var app = screen.app();
        if (TEAMS && together > 0) {
            teams(client);
            return;
        }
        boolean here = app.view() != null && app.session() != null && app.session().client().members().size() > 1;
        if (together == 0 && !here) {
            // The seconds of the test begin with the guest.
            ticks--;
            if (++waited < GUEST_TICKS) return;
            BlockgineClient.LOG.error("Self test: nobody came");
            stop(client);
            return;
        }
        boolean host = HOST != null;
        switch (++together) {
            case 1 -> {
                slow.doing("two players talk");
                BlockgineClient.LOG.info("Self test: together with {}", app.session().client().members());
            }
            case 40 -> key(InputConstants.KEY_T);
            case 44 -> {
                for (char c : (host ? "Hello from the host" : "Hello from the guest").toCharArray()) screen.charTyped(new CharacterEvent(c));
            }
            case 48 -> picture(client, "co-op chat open");
            case 50 -> key(InputConstants.KEY_RETURN);
            case 70 -> picture(client, "co-op chat");
            case 80 -> {
                app.pointer(client.getWindow().getWidth() * 0.62f, client.getWindow().getHeight() * 0.45f);
                key(InputConstants.KEY_R);
            }
            case 95 -> picture(client, "co-op marks");
            case 100 -> key(InputConstants.KEY_G, true);
            case 106 -> picture(client, "co-op players");
            case 110 -> key(InputConstants.KEY_G, false);
            case 120 -> {
                slow.doing("playing");
                app.autoplay();
            }
            case 500 -> {
                // This end closes as if the line had broken. A real cut is in the tests.
                if (!host && app.session() != null) app.session().client().lose();
            }
            case 506 -> picture(client, host ? "co-op without the guest" : "co-op lost");
            case 700 -> {
                picture(client, "co-op again");
                BlockgineClient.LOG.info("Self test: after the cut {}", app.session() == null ? "there is no match" : app.session().client().members());
            }
            default -> { }
        }
    }

    /** The kinds as {@code -Phero=<number>} counts them, from 0. */
    private static final int HERO = Integer.getInteger("blockgine.selftest.hero", 0);
    private int heroStep, abilityStep, boonStep;

    /** Chooses a hero with the keys, tries its two abilities before the bot takes over, and takes the improvements in their window. Returns whether the rest has to wait. */
    private boolean heroes(Minecraft client) {
        var app = screen.app();
        if (app.view() == null) return false;
        if (app.choosesKind()) {
            heroStep++;
            // Up to the first one, wherever it was the last time.
            if (heroStep > 10 && heroStep <= 20) app.key("key.up", false);
            if (heroStep > 22 && heroStep <= 22 + HERO) app.key("key.down", false);
            if (heroStep == 32) picture(client, "hero choice");
            if (heroStep == 36) key(InputConstants.KEY_RETURN);
            return true;
        }
        if (ticks == 75 && heroStep > 0 && abilityStep < 50) {
            switch (++abilityStep) {
                case 1 -> slow.doing("the abilities");
                case 4 -> key(InputConstants.KEY_Q);
                case 8 -> picture(client, "hero first ability");
                case 26 -> key(InputConstants.KEY_V);
                case 30 -> picture(client, "hero second ability");
                case 49 -> BlockgineClient.LOG.info("Self test: hero {}, {}", HERO, app.session().client().stats());
                default -> { }
            }
            return true;
        }
        // From here on nothing waits, as in a match with others.
        if (ticks < 100 || ticks > 320 && ticks < 420 || app.session().client().stats().getOrDefault("boons", 0f) <= 0) {
            boonStep = 0;
            return false;
        }
        boonStep++;
        if (boonStep == 20) picture(client, "hero improvement waits");
        if (boonStep == 24) key(InputConstants.KEY_U);
        if (boonStep == 30) {
            BlockgineClient.LOG.info("Self test: the window of the improvements is {}", app.improves() ? "open" : "missing");
            picture(client, "hero improvements");
        }
        if (boonStep == 34) key(InputConstants.KEY_1);
        if (boonStep == 60) boonStep = 0;
        return false;
    }

    /** The pause and the bag in the middle of a match. */
    private void windowsOfMatch(Minecraft client) {
        if (ticks == 330) screen.app().back();
        if (ticks == 334) picture(client, "paused");
        if (ticks == 335) difficulty(client);
        if (ticks == 340) screen.app().back();
        // The bot goes on, so by now there may be something in the bag. The end of the match closes these windows.
        if (ticks == 350) {
            key(InputConstants.KEY_I, true);
            key(InputConstants.KEY_I, false);
        }
        if (ticks == 356) picture(client, "bag");
        if (ticks == 360) screen.app().action("collection");
        if (ticks == 366) picture(client, "collection");
        if (ticks == 370) screen.app().back();
        if (ticks == 372) screen.app().back();
        deeds(client);
    }

    /** The button of the pause goes through the three of them and back to the first. */
    private void difficulty(Minecraft client) {
        var box = screen.app().windows().box("Pause difficulty");
        for (int i = 0; i < 3; i++) {
            if (box != null) click(client, box);
        }
        BlockgineClient.LOG.info("Self test: the difficulty is {}", box == null ? "missing" : "in the pause");
    }

    /** The advancements and the statistics in a match, with the keys. The first toast comes a second after it begins. */
    private void deeds(Minecraft client) {
        if (ticks == 376) key(InputConstants.KEY_L);
        if (ticks == 380) key(InputConstants.KEY_RIGHT);
        if (ticks == 384) picture(client, "advancements");
        if (ticks == 386) key(InputConstants.KEY_TAB);
        if (ticks == 390) picture(client, "advancements battle");
        if (ticks == 392) key(InputConstants.KEY_L);
        if (ticks == 394) screen.app().action("statistics");
        if (ticks == 398) picture(client, "statistics");
        if (ticks == 400) key(InputConstants.KEY_RIGHT);
        if (ticks == 402) key(InputConstants.KEY_RIGHT);
        if (ticks == 406) picture(client, "statistics enemies");
        if (ticks == 408) screen.app().back();
    }

    private static final int RELOADS = 5;
    private static final String OTHER_PACK = "programmer_art";
    private CompletableFuture<Void> reloading;
    private int reloads, since;

    /** Changes the resource packs again and again, as F3 + T does, and says what is left on the graphics card each time. */
    private void reload(Minecraft client) {
        if (reloading != null && !reloading.isDone() || client.gui.overlay() != null || since++ < 100 || reloads > RELOADS) return;
        since = 0;
        System.gc();
        BlockgineClient.LOG.info("Self test: GPU objects after {} reloads: {}, {} MB of Java", reloads, screen.holds(), (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) >> 20);
        picture(client, "reload-" + reloads);
        if (reloads++ == RELOADS) return;
        slow.doing("changing the resource packs");
        // The old pictures of Minecraft and the new ones in turn, so that whatever stays behind is seen in the pictures.
        var packs = new ArrayList<>(client.getResourcePackRepository().getSelectedIds());
        if (!packs.remove(OTHER_PACK)) packs.add(OTHER_PACK);
        client.getResourcePackRepository().setSelected(packs);
        reloading = client.reloadResourcePacks();
    }

    private void stop(Minecraft client) {
        slow.report();
        client.stop();
    }

    /** The pointer over a place of a window in the middle of the screen, in pixels of Minecraft from its corner. */
    private void over(Minecraft client, int wide, int high, float x, float y) {
        int pixel = screen.app().pixel();
        screen.app().pointer((client.getWindow().getWidth() - wide * pixel) / 2f + x * pixel, (client.getWindow().getHeight() - high * pixel) / 2f + y * pixel);
    }

    private void over(UiView.Rect box) {
        screen.app().pointer(middleX(box), middleY(box));
    }

    /** Each window of the menu and of a match, one after another, as a player would see them. */
    private void windows(Minecraft client) {
        var app = screen.app();
        switch (ticks) {
            case 22 -> over(app.menu().box("Plugins"));
            case 26 -> picture(client, "menu tip");
            case 28 -> click(client, app.menu().box("Options button"));
            case 30 -> over(app.menu().box("Sound"));
            case 34 -> picture(client, "options");
            case 36 -> click(client, app.menu().box("Options done"));
            case 38 -> click(client, app.menu().box("Co-op"));
            case 42 -> picture(client, "co-op");
            // Without an address, to see what the menu says.
            case 44 -> click(client, app.menu().box("Join"));
            case 48 -> picture(client, "message");
            case 50 -> app.back();
            case 52 -> click(client, app.menu().box("My games"));
            case 54 -> click(client, app.menu().box("Game create"));
            case 58 -> picture(client, "name of a game");
            case 60 -> click(client, app.menu().box("Game name save"));
            case 64 -> {
                UiView.Rect list = app.menu().box("Games list");
                app.pointer(middleX(list) - 120 * app.pixel(), list.y() + 20 * app.pixel());
            }
            case 90 -> picture(client, "my games");
            case 92 -> click(client, app.menu().box("Game levels"));
            case 120 -> picture(client, "my levels");
            case 122 -> app.back();
            case 124 -> click(client, app.menu().box("Game look"));
            case 126 -> click(client, app.menu().box("Game levels"));
            case 134 -> picture(client, "own title");
            case 136 -> app.back();
            case 138, 140 -> click(client, app.menu().box("Game delete"));
            case 142 -> app.back();
            case 144 -> click(client, app.menu().box("Plugins"));
            case 170 -> picture(client, "plugins");
            case 172 -> click(client, app.menu().box("Plugins back"));
            case 174 -> {
                slow.doing("a match starts");
                app.action("new");
            }
            case 210 -> picture(client, "start");
            case 260 -> {
                slow.doing("playing");
                app.autoplay();
            }
            case 300 -> picture(client, "hud");
            case 340 -> app.back();
            case 346 -> picture(client, "paused");
            case 348 -> app.action("options");
            case 354 -> picture(client, "paused options");
            case 356 -> app.back();
            case 358 -> app.back();
            case 700 -> picture(client, "later");
            case 710 -> key(InputConstants.KEY_I);
            case 712 -> over(client, 176, 166, 16, 150);
            case 750 -> picture(client, "bag");
            case 752 -> over(client, 176, 166, 160, 70);
            case 756 -> picture(client, "bag sell");
            case 758 -> app.action("collection");
            case 760 -> over(client, 195, 136, 17, 26);
            case 790 -> picture(client, "collection");
            case 792 -> {
                for (char c : "sword".toCharArray()) screen.charTyped(new CharacterEvent(c));
            }
            case 830 -> picture(client, "collection search");
            case 832 -> app.back();
            case 834 -> app.back();
            case 836 -> {
                if (app.session() != null) app.session().client().close("The host ended the connection");
            }
            case 842 -> picture(client, "disconnected");
            case 900 -> stop(client);
            default -> {
                report(client);
                if (ticks > 260 && ticks % 60 == 0) BlockgineClient.LOG.info("Self test: {}", screen.timing());
            }
        }
    }

    /** The report of a player, with the keys, once a match is over. What the file says goes to the log, to be read. */
    private void report(Minecraft client) {
        var app = screen.app();
        switch (ticks) {
            case 844 -> app.action("leave");
            case 848 -> app.action("options");
            case 850 -> click(client, app.menu().box("Options report"));
            case 854 -> picture(client, "report");
            case 856 -> key(InputConstants.KEY_TAB);
            case 858 -> key(InputConstants.KEY_RETURN);
            case 880 -> picture(client, "report saved");
            case 882 -> {
                Path reports = client.gameDirectory.toPath().resolve("blockgine/reports");
                try (var files = Files.list(reports)) {
                    String text = Files.readString(files.max(java.util.Comparator.naturalOrder()).orElseThrow());
                    BlockgineClient.LOG.info("Self test: the report says\n{}", text);
                } catch (IOException | RuntimeException e) {
                    BlockgineClient.LOG.error("Self test: there is no report", e);
                }
            }
            case 884, 886 -> app.back();
            default -> {}
        }
    }

    private int scriptTicks;

    private void key(int key) {
        key(key, true);
        key(key, false);
    }

    /** The first pictures wait a little until the models are made. */
    private static final int SHOW_PAGES = 5 + Exhibits.Page.values().length, SHOW_TICKS = 50;
    private int showStep;
    private CompletableFuture<Showcase> showcase;

    /** Players, items and effects from close, one page after another. */
    private void show(Minecraft client) {
        int page = showStep / SHOW_TICKS, step = showStep++ % SHOW_TICKS;
        if (showcase == null) showcase = CompletableFuture.supplyAsync(() -> new Showcase(screen.assets(), screen.things()));
        if (!showcase.isDone()) {
            showStep--;
            return;
        }
        if (step == 0) slow.doing("showing the page " + page);
        if (step == 0 && page < 5) screen.shown = seconds -> showcase.join().frame(page, seconds);
        if (page >= 5 && !exhibit(page, step)) return;
        if (step == SHOW_TICKS - 8) picture(client, "show-" + (page < 5 ? List.of("players", "items", "thrown", "effects", "enchanted").get(page) : Exhibits.Page.values()[page - 5].name().toLowerCase(java.util.Locale.ROOT)));
        // The glint has moved from this one to the other.
        if (page == 4 && step == SHOW_TICKS / 2) picture(client, "show-enchanted before");
        if (showStep == SHOW_PAGES * SHOW_TICKS) screen.shown = null;
    }

    private CompletableFuture<Exhibits> exhibits;

    /** The pages of {@link Exhibits}, one after another. Returns false while they are being made. */
    private boolean exhibit(int page, int step) {
        if (step == 0 && exhibits == null) exhibits = CompletableFuture.supplyAsync(() -> new Exhibits(Exhibits.Page.values()[page - 5]));
        if (step == 0 && !exhibits.isDone()) {
            showStep--;
            return false;
        }
        if (step == 0) {
            Exhibits made = exhibits.join();
            exhibits = null;
            screen.shown = made::frame;
        }
        // The first ones wait for the images.
        if (step == SHOW_TICKS / 2) screen.timing();
        if (step == SHOW_TICKS - 9) BlockgineClient.LOG.info("Self test: page {}: {}", page, screen.timing());
        return true;
    }

    private int failures, calm, shown;

    /** Makes each creation of ray tracing fail in turn, and checks that everything already made is given back. */
    private void breakRays(Minecraft client) {
        if (ticks == 30) screen.app().action("new");
        if (ticks < 50 || screen.app().view() == null) return;
        // The first time, the pause with the button that offers another try.
        if (failures == 1 && RayTracer.failAt == 0 && shown < 40) {
            if (shown++ == 0) screen.app().back();
            if (shown == 20) picture(client, "rays-failed");
            if (shown == 39) screen.app().back();
            return;
        }
        if (failures == 0 || RayTracer.living == 0 && !screen.raysReady() && !screen.app().rayTracing()) {
            RayTracer.failAt = ++failures;
            screen.app().action("rays");
            calm = 0;
            return;
        }
        if (++calm < 60) return;
        if (RayTracer.failAt > 0) BlockgineClient.LOG.info("Self test: rays failed {} times, once in each step, and gave everything back. Now they work with {} things", failures - 1, RayTracer.living);
        else BlockgineClient.LOG.error("Self test: after failure {} there are {} things left, ready={}, on={}", failures, RayTracer.living, screen.raysReady(), screen.app().rayTracing());
        RayTracer.failAt = 0;
        stop(client);
    }

    private int gameStep, wonStep;
    private boolean low;
    private boolean gameDone;

    /** Plays the game of a plugin for a few seconds, if an accepted one brings any. Returns false when there is nothing more to do. */
    private boolean pluginGame(Minecraft client) {
        if (gameDone) return false;
        // One key after another, as a person who does not know the game would.
        int[] keys = {InputConstants.KEY_D, InputConstants.KEY_S, InputConstants.KEY_A, InputConstants.KEY_W, InputConstants.KEY_SPACE};
        int step = gameStep++, first = 30, each = 20, last = first + keys.length * each;
        UiView menu = screen.app().menu();
        if (step == 0 && !offers(menu.box("Plugin games"), "plugged")) {
            BlockgineClient.LOG.info("Self test: no plugin brings a game");
            gameDone = true;
            return false;
        }
        if (step == 0) click(client, menu.box("Plugin games"));
        if (step == 4) picture(client, "plugin games");
        if (step == 6) {
            slow.doing("the game of a plugin starts");
            click(client, menu.box("Plugged play"));
        }
        if (step == first) slow.doing("playing the game of a plugin");
        if (step == first - 2) picture(client, "plugin game");
        if (step >= first && step < last) {
            int at = (step - first) / each, inside = (step - first) % each;
            if (inside == 0) key(keys[at], true);
            if (inside == each - 2) picture(client, "plugin game " + (at + 1));
            if (inside == each - 1) key(keys[at], false);
        }
        if (step == last) {
            var match = screen.app().pluginMatch();
            if (match == null) BlockgineClient.LOG.error("Self test: the game of the plugin did not last");
            else BlockgineClient.LOG.info("Self test: playing {}, {} {}", match.entry().id(), screen.timing(), match.client().stats());
            if (match != null) screen.app().back();
        }
        if (step == last + 4) picture(client, "plugin game paused");
        if (step == last + 6 && screen.app().pluginMatch() != null) screen.app().action("leave");
        if (step == last + 10) click(client, menu.box("Plugged back"));
        gameDone = step == last + 12;
        return true;
    }

    private static final int GUIDE_STEPS = 17;
    private int guideStep, guideWait;

    /** The first steps of the editor, with what their window points at and what is said where the pointer rests. */
    private void steps(Minecraft client) {
        if (--guideWait > 0) return;
        guideWait = 12;
        EditorView editor = screen.app().editor();
        float width = client.getWindow().getWidth(), height = client.getWindow().getHeight();
        switch (guideStep++) {
            case 0 -> {
                slow.doing("the first steps");
                click(client, screen.app().menu().box("Scene editor"));
            }
            case 1 -> picture(client, "steps offer");
            case 2 -> press(client, editor, "Start");
            case 3 -> picture(client, "steps camera");
            case 4 -> {
                editor.pointer(width / 2, height / 2);
                editor.press(1, false);
                editor.pointer(width / 2 + 60, height / 2);
                editor.release(1);
                editor.scroll(-1);
            }
            // It says that it is done, and goes on by itself.
            case 5 -> {
                picture(client, "steps done");
                guideWait = 70;
            }
            case 6 -> write(client, editor, "Search", "barrel");
            case 7 -> picture(client, "steps piece");
            case 8 -> press(client, editor, "+ barrel");
            case 9 -> point(client, editor.camera().project(new Vector3f(3, 0, 5), width, height), true);
            case 10 -> {
                BlockgineClient.LOG.info("Self test: the first steps placed {}", editor.editor().selected() == null ? null : editor.editor().selected().name);
                guideWait = 70;
            }
            case 11 -> {
                picture(client, "steps move");
                Vector3f at = editor.find("Kind");
                editor.pointer(at.x, at.y);
                guideWait = 25;
            }
            case 12 -> picture(client, "steps help");
            case 13 -> press(client, editor, "Leave the first steps");
            case 14 -> editor.key("key.escape", false, false);
            case 15 -> picture(client, "steps left");
            default -> {
                press(client, editor, "Exit");
                BlockgineClient.LOG.info("Self test: after the first steps the menu is {}", screen.app().inMenu() ? "there" : "not there");
                stop(client);
            }
        }
    }

    /** The level of the included adventure to play, from 1 to 4, or 0. */
    private static final int STORY = Math.clamp(Integer.getInteger("blockgine.selftest.story", 0), 0, 4);
    private int storyStep, storyTicks;

    /** Opens the included adventure as a person would, looks at the first scene of a level and lets the bot win it, with a picture every five seconds. */
    private void story(Minecraft client) {
        DepthsApp app = screen.app();
        storyTicks++;
        switch (storyStep) {
            case 0 -> {
                slow.doing("the adventure opens");
                click(client, app.menu().box("Story"));
                storyStep++;
            }
            case 1 -> {
                if (!app.choosing() || storyTicks < 20) return;
                for (int i = 1; i < STORY; i++) app.key("key.down", false);
                storyStep++;
                storyTicks = 0;
            }
            case 2 -> {
                if (storyTicks < 10) return;
                picture(client, "story levels");
                slow.doing("a level of the adventure starts");
                app.action("level play");
                storyStep++;
                storyTicks = 0;
            }
            case 3 -> {
                if (app.view() == null) storyTicks = 0;
                if (storyTicks == 80) picture(client, "story begins");
                if (storyTicks < 100) return;
                slow.doing("the adventure is played");
                app.autoplay();
                storyStep++;
                storyTicks = 0;
            }
            default -> {
                if (storyTicks % 100 == 0) {
                    picture(client, "story %d-%03d".formatted(STORY, storyTicks / 20));
                    BlockgineClient.LOG.info("Self test: {}, {} {}", screen.timing(), slow.garbage(), app.session() == null ? "" : app.session().client().stats());
                }
                boolean won = app.session() != null && app.session().client().stats().getOrDefault("won", 0f) > 0;
                if (won && wonAt < 0) {
                    wonAt = ticks;
                    BlockgineClient.LOG.info("Self test: level {} of the adventure was won after {} s", STORY, storyTicks / 20);
                }
                if (wonAt >= 0 && ticks == wonAt + 20) picture(client, "story won");
                if (ticks > seconds * 20 || wonAt >= 0 && ticks > wonAt + 40) {
                    BlockgineClient.LOG.info("Self test: finished, won={}", won);
                    stop(client);
                }
            }
        }
    }

    private static final int TALK_STEPS = 26;
    private int talkStep, talkWait;

    /** Writes a conversation and a task in the editor, plays the level, talks, answers and opens the window of the tasks, all with the keys. */
    private void talk(Minecraft client) {
        if (--talkWait > 0) return;
        talkWait = 12;
        DepthsApp app = screen.app();
        EditorView editor = app.editor();
        switch (talkStep++) {
            case 0 -> {
                slow.doing("a conversation is written");
                click(client, app.menu().box("Scene editor"));
            }
            case 1 -> press(client, editor, "Levels");
            case 2 -> press(client, editor, "New level");
            case 3 -> editor.editor().change(() -> {
                Scene scene = editor.editor().scene();
                Entity begin = scene.create("start"), mira = scene.create("Mira");
                begin.transform.position.set(5, 0, 6);
                begin.add(new Spawner("start"));
                mira.transform.position.set(6.6f, 0, 6);
                mira.transform.scale.set(1.2f);
                mira.add(new ModelRenderer()).model = MobFiles.model("villager_librarian");
                Talker who = mira.add(new Talker());
                Talker.Line hello = new Talker.Line(1, "Good morning. A book is missing. Would you look for it?"), thanks = new Talker.Line(2, "Thank you! It must be further on.");
                hello.begins = true;
                hello.answers.add(new Talker.Answer("I will", 2));
                hello.answers.add(new Talker.Answer("", 0));
                thanks.does.add(new Talker.Deed(Talker.Deed.Kind.START, "task 1", 1));
                who.lines.add(hello);
                who.lines.add(thanks);
                editor.editor().select(mira);
            });
            case 4 -> press(client, editor, "Edit conversation");
            case 5 -> press(client, editor, "Line 1");
            case 6 -> picture(client, "talk editor");
            case 7 -> {
                editor.key("key.escape", false, false);
                // Without anything selected the levels are seen again.
                editor.key("key.escape", false, false);
            }
            case 8 -> press(client, editor, "Tasks of the game");
            case 9 -> press(client, editor, "+ Task");
            case 10 -> write(client, editor, "Title", "The missing book");
            case 11 -> editor.key("key.enter", false, false);
            case 12 -> picture(client, "talk tasks editor");
            case 13 -> press(client, editor, "Save *");
            case 14 -> press(client, editor, "Back");
            case 15 -> press(client, editor, "Play");
            // The match opens and the camera comes close.
            case 16 -> talkWait = 60;
            case 17 -> {
                slow.doing("somebody talks");
                picture(client, "talk mark");
                key(InputConstants.KEY_E);
            }
            case 18 -> picture(client, "talk");
            case 19 -> key(InputConstants.KEY_1);
            case 20 -> picture(client, "talk answered");
            case 21 -> key(InputConstants.KEY_E);
            case 22 -> picture(client, "talk task");
            case 23 -> key(InputConstants.KEY_J);
            case 24 -> picture(client, "talk tasks");
            default -> {
                key(InputConstants.KEY_J);
                BlockgineClient.LOG.info("Self test: after talking {}", app.session() == null ? "there is no match" : app.session().client().stats());
                stop(client);
            }
        }
    }

    private int rideStep, rideWait;
    private EntityState rideHero, ridePart;
    private float rideSlides, rideGoes;

    /** Stands on a platform that goes to and fro, with the delay of {@code -Plag}, and says how far the hero slides on it on the screen. */
    private void ride(Minecraft client) {
        DepthsApp app = screen.app();
        if (rideStep > 5 && app.session() != null) {
            EntityState hero = app.session().client().entities().get(app.session().client().player()), part = null;
            for (EntityState state : app.session().client().entities().values()) if (state.type().equals(MovingPart.TYPE)) part = state;
            if (rideHero != null && hero != null && part != null) {
                rideSlides = Math.max(rideSlides, Math.abs(hero.x() - part.x() - rideHero.x() + ridePart.x()));
                rideGoes = Math.max(rideGoes, Math.abs(part.x() - ridePart.x()));
            }
            rideHero = part == null ? null : hero;
            ridePart = part;
        }
        if (--rideWait > 0) return;
        rideWait = 12;
        EditorView editor = app.editor();
        switch (rideStep++) {
            case 0 -> {
                slow.doing("a platform is written");
                click(client, app.menu().box("Scene editor"));
            }
            case 1 -> press(client, editor, "Levels");
            case 2 -> press(client, editor, "New level");
            case 3 -> editor.editor().change(() -> {
                Scene scene = editor.editor().scene();
                Entity begin = scene.create("start"), platform = scene.create("platform");
                begin.transform.position.set(4, 0.5f, 6);
                begin.add(new Spawner("start"));
                platform.transform.position.set(4, 0.2f, 6);
                platform.add(new BoxCollider(3, 0.3f, 3));
                platform.add(new ModelRenderer("crystal-depths:models/platform.blocks"));
                Mover mover = platform.add(new Mover());
                mover.moveX = 5;
                mover.seconds = 2;
                mover.loop = true;
            });
            case 4 -> press(client, editor, "Play");
            // The match opens and the camera comes close.
            case 5 -> rideWait = 60;
            case 6, 7, 8, 9, 10, 11 -> {
                slow.doing("riding");
                picture(client, "ride " + (rideStep - 6));
            }
            default -> {
                BlockgineClient.LOG.info("Self test: on a platform that goes {} m in a tick at most, the hero slides {} m at most", rideGoes, rideSlides);
                stop(client);
            }
        }
    }

    private static final float[] HOURS = {6.2f, 12, 17.8f, 22};
    private int skyStep, skyWait;

    /** A free level with a sky: some hours and the four kinds of weather in the editor, and then a storm in a match. */
    private void sky(Minecraft client) {
        if (--skyWait > 0) return;
        skyWait = 30;
        EditorView editor = screen.app().editor();
        int step = skyStep++, all = HOURS.length + Weather.values().length;
        if (step > 4 && step <= 4 + all) {
            int shown = step - 5;
            picture(client, "sky " + (shown < HOURS.length ? "hour " + HOURS[shown] : Weather.values()[shown - HOURS.length].word()));
        }
        switch (step) {
            case 0 -> {
                slow.doing("a sky is written");
                click(client, screen.app().menu().box("Scene editor"));
            }
            case 1 -> press(client, editor, "Levels");
            case 2 -> press(client, editor, "New free level");
            case 3 -> editor.editor().change(() -> editor.editor().scene().create("sky").add(new Sky()));
            default -> {
                int next = step - 4;
                if (next < all) editor.editor().change(() -> {
                    Sky sky = Sky.of(editor.editor().scene());
                    sky.hour = next < HOURS.length ? HOURS[next] : 14;
                    sky.weather = next < HOURS.length ? Weather.CLEAR.word() : Weather.values()[next - HOURS.length].word();
                });
                else if (next == all) {
                    editor.editor().change(() -> Sky.of(editor.editor().scene()).weather = Weather.STORM.word());
                    press(client, editor, "Play");
                    skyWait = 80;
                } else if (next < all + 9) {
                    slow.doing("playing in a storm");
                    picture(client, "sky match " + (next - all - 1));
                } else {
                    BlockgineClient.LOG.info("Self test: the sky was seen, {}", screen.timing());
                    stop(client);
                }
            }
        }
    }

    /** Places a model, drags it, plays the scene and comes back, with a picture of each step. */
    /** Makes a level of any shape as a person would, plays it and looks at the same place from every side. Then the bot goes on. */
    private void free(Minecraft client) {
        EditorView editor = screen.app().editor();
        switch (ticks) {
            case 30 -> {
                slow.doing("the editor opens");
                click(client, screen.app().menu().box("Scene editor"));
            }
            case 60, 64, 80 -> {
                slow.doing(ticks == 80 ? "a free level starts" : "editing a free level");
                var button = editor.find(ticks == 60 ? "Levels" : ticks == 64 ? "New free level" : "Play");
                at(client, button.x, button.y, true);
            }
            case 74 -> picture(client, "free-editor");
            // To the wall in front, which would hide the hero.
            case 130 -> {
                slow.doing("playing a free level");
                key(InputConstants.KEY_S, true);
            }
            case 160 -> key(InputConstants.KEY_S, false);
            default -> {
                // The door goes down as soon as the match starts, because nobody guards the first room.
                if (ticks > 80 && ticks < 128 && ticks % 4 == 0) picture(client, "free-door-" + ticks);
                int step = ticks - 170;
                if (step < 0) return;
                if (step % 20 == 14) picture(client, "free-side-" + step / 20);
                if (step % 20 != 16) return;
                key(InputConstants.KEY_X);
                if (step / 20 != 7) return;
                key(InputConstants.KEY_C);
                screen.app().autoplay();
            }
        }
    }

    /**
     * With -Pendless there is one more plugin, the first in the list, that never ends when it is turned on. The screen stops for about ten seconds, then
     * it says why it was stopped, and the rest of the test goes on.
     */
    private static void endless() {
        if (!Boolean.getBoolean("blockgine.selftest.endless")) return;
        ClassDesc plugin = ClassDesc.of("dev.deritu.blockgine.plugin.Plugin"), context = ClassDesc.of("dev.deritu.blockgine.plugin.PluginContext");
        byte[] main = ClassFile.of().build(ClassDesc.of("Endless"), type -> type.withFlags(ClassFile.ACC_PUBLIC).withInterfaceSymbols(plugin)
                .withMethodBody("<init>", ConstantDescs.MTD_void, ClassFile.ACC_PUBLIC, code -> code.aload(0).invokespecial(ConstantDescs.CD_Object, "<init>", ConstantDescs.MTD_void).return_())
                .withMethodBody("enable", MethodTypeDesc.of(ConstantDescs.CD_void, context), ClassFile.ACC_PUBLIC, code -> {
                    Label again = code.newBoundLabel();
                    code.goto_(again);
                }));
        Path folder = FabricLoader.getInstance().getGameDir().resolve("blockgine/plugins");
        try {
            Files.createDirectories(folder);
            try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(folder.resolve("0-endless.jar")))) {
                out.putNextEntry(new ZipEntry("blockgine-plugin.json"));
                out.write("{\"id\":\"endless\",\"name\":\"Endless\",\"version\":\"1\",\"engine\":\"0.1\",\"main\":\"Endless\"}".getBytes(StandardCharsets.UTF_8));
                out.putNextEntry(new ZipEntry("Endless.class"));
                out.write(main);
            }
        } catch (IOException e) {
            BlockgineClient.LOG.error("Self test: the endless plugin was not written", e);
        }
    }

    /** What the window of the plugins says about each one. */
    private void contained() {
        for (PluginFolder.Entry entry : screen.app().plugins()) {
            BlockgineClient.LOG.info("Self test: plugin {}, {}, {} {}", entry.file(), entry.state(), entry.manifest() == null ? "" : entry.manifest().contained() ? "contained" : "NOT contained", entry.reason());
        }
    }

    /** The language of the engine may be another one than the one of Minecraft, and the names of the items and the biomes are in it. */
    private void names(Minecraft client) {
        BlockgineClient.LOG.info("Self test: names in {} while Minecraft is in {}: {}, {}, {}", screen.app().language().code(), client.options.languageCode, screen.nameOf("minecraft:stone_sword"), screen.nameOf("minecraft:iron_door"), screen.nameOf("minecraft:bread"));
    }

    private void editor(Minecraft client) {
        // By then they have been asked for and read, on another thread.
        if (ticks == 28 || ticks == 188) names(client);
        // The other steps wait for this one.
        if (ticks == 30 && pluginGame(client)) {
            ticks--;
            return;
        }
        if (ticks == 190 && scripting(client)) {
            ticks--;
            return;
        }
        if (ticks == 191 && filming(client)) {
            ticks--;
            return;
        }
        if (ticks == 497 && trading(client)) {
            ticks--;
            return;
        }
        if (ticks == 676 && touring(client)) {
            ticks--;
            return;
        }
        EditorView editor = screen.app().editor();
        float width = client.getWindow().getWidth(), height = client.getWindow().getHeight();
        // Four pieces of logic, each one searched, chosen and placed as a person would.
        Object[][] pieces = {{"button", 5f, 6f}, {"gate", 9f, 6f}, {"spikes", 5f, 11f}, {"platform", 4f, 3f}, {"message zone", 2.5f, 6f}};
        int step = ticks - 130;
        if (step >= 0 && step < pieces.length * 12) {
            Object[] piece = pieces[step / 12];
            switch (step % 12) {
                case 0 -> {
                    var box = editor.find("Search");
                    at(client, box.x, box.y, true);
                    for (int i = 0; i < 20; i++) editor.key("key.backspace", false, false);
                    for (char c : ((String) piece[0]).toCharArray()) screen.charTyped(new CharacterEvent(c));
                }
                case 3 -> {
                    var item = editor.find("+ " + piece[0]);
                    at(client, item.x, item.y, true);
                }
                case 6 -> point(client, editor.camera().project(new Vector3f((Float) piece[1], 0, (Float) piece[2]), width, height), true);
                case 10 -> picture(client, "logic-" + piece[0]);
                default -> { }
            }
            return;
        }
        switch (ticks) {
            case 20 -> endless();
            case 21 -> click(client, screen.app().menu().box("Plugins"));
            case 23 -> picture(client, "plugin asks");
            case 25 -> click(client, screen.app().menu().box("Plugin accept"));
            case 27 -> {
                picture(client, "plugin on");
                contained();
            }
            // There may be another jar, with a game. The button that turns one off is in the same place.
            case 28 -> {
                UiView.Rect accept = screen.app().menu().box("Plugin accept");
                key(InputConstants.KEY_DOWN);
                if (offers(accept, "plugin accept")) click(client, accept);
            }
            case 29 -> click(client, screen.app().menu().box("Plugins back"));
            case 30 -> {
                slow.doing("the editor opens");
                click(client, screen.app().menu().box("Scene editor"));
            }
            case 60 -> {
                slow.doing("editing");
                picture(client, "editor");
            }
            case 64 -> {
                var box = editor.find("Search");
                at(client, box.x, box.y, true);
                for (char c : "pillar_dec".toCharArray()) screen.charTyped(new CharacterEvent(c));
            }
            case 70 -> {
                var item = screen.app().editor().find("+ pillar_decorated.blocks");
                at(client, item.x, item.y, true);
            }
            case 72 -> point(client, editor.camera().project(new Vector3f(8, 0, 6), width, height), false);
            case 80 -> picture(client, "placing");
            case 84 -> point(client, editor.camera().project(new Vector3f(8, 0, 6), width, height), true);
            case 90 -> editor.key("key.r", false, false);
            case 100 -> picture(client, "placed");
            case 104 -> {
                Vector3f tip = editor.camera().project(new Vector3f(8 + editor.camera().distance * 0.08f, 0, 6), width, height);
                editor.pointer(tip.x, tip.y);
                editor.press(0, false);
            }
            case 105, 106, 107, 108, 109, 110 -> {
                Vector3f to = editor.camera().project(new Vector3f(8 + editor.camera().distance * 0.08f + (ticks - 104), 0, 6), width, height);
                editor.pointer(to.x, to.y);
            }
            case 112 -> picture(client, "dragging");
            case 114 -> {
                editor.release(0);
                BlockgineClient.LOG.info("Self test: the pillar is at {}", editor.editor().selected().transform.position);
                var solids = editor.find("Solids off");
                at(client, solids.x, solids.y, true);
            }
            case 124 -> picture(client, "solids");
            case 191 -> editor.select(null);
            case 200 -> picture(client, "signals");
            case 204 -> {
                slow.doing("playing the edited level");
                var play = editor.find("Play");
                at(client, play.x, play.y, true);
            }
            case 230 -> {
                picture(client, "playing");
                key(InputConstants.KEY_D, true);
            }
            case 246 -> {
                key(InputConstants.KEY_D, false);
                picture(client, "button");
            }
            case 280 -> picture(client, "gate");
            case 290 -> screen.app().action("leave");
            case 300 -> {
                slow.doing("editing more");
                picture(client, "back");
            }
            case 304 -> press(client, editor, "Levels");
            case 308 -> press(client, editor, "New level");
            case 318 -> picture(client, "levels");
            case 320 -> {
                press(client, editor, "Search");
                for (int i = 0; i < 20; i++) editor.key("key.backspace", false, false);
                for (char c : "turning".toCharArray()) screen.charTyped(new CharacterEvent(c));
            }
            case 323 -> press(client, editor, "+ turning wall");
            case 326 -> point(client, editor.camera().project(new Vector3f(5, 0, 5), width, height), true);
            // A polished metal, to see what it reflects.
            case 328 -> editor.editor().change(() -> {
                ModelRenderer look = editor.editor().selected().get(ModelRenderer.class);
                look.metallic = 1;
                look.roughness = 0.05f;
            });
            case 330 -> {
                press(client, editor, "Search");
                for (int i = 0; i < 20; i++) editor.key("key.backspace", false, false);
                for (char c : "carousel".toCharArray()) screen.charTyped(new CharacterEvent(c));
            }
            case 333 -> press(client, editor, "+ carousel");
            case 336 -> point(client, editor.camera().project(new Vector3f(12, 0, 7), width, height), true);
            case 342 -> picture(client, "carousel");
            case 344 -> {
                press(client, editor, "Search");
                for (int i = 0; i < 20; i++) editor.key("key.backspace", false, false);
                for (char c : "fountain".toCharArray()) screen.charTyped(new CharacterEvent(c));
            }
            case 347 -> press(client, editor, "+ fountain");
            case 350 -> point(client, editor.camera().project(new Vector3f(8, 0, 4), width, height), true);
            case 352 -> {
                press(client, editor, "Search");
                for (int i = 0; i < 20; i++) editor.key("key.backspace", false, false);
                for (char c : "morph".toCharArray()) screen.charTyped(new CharacterEvent(c));
            }
            // Only there if whoever tests put a model with shape keys and a JPEG texture in the project.
            case 355 -> {
                try {
                    press(client, editor, "+ morph.glb");
                } catch (IllegalArgumentException e) {
                    BlockgineClient.LOG.info("Self test: no morph.glb in the project");
                }
            }
            case 358 -> point(client, editor.camera().project(new Vector3f(8, 0, 8), width, height), true);
            case 360 -> editor.editor().change(() -> {
                ModelRenderer look = editor.editor().selected().get(ModelRenderer.class);
                if (look != null) look.animation = "blend";
            });
            case 366 -> picture(client, "effects");
            case 368 -> {
                Vector3f from = editor.camera().project(new Vector3f(3, 0, 3), width, height);
                editor.pointer(from.x, from.y);
                editor.press(0, true);
            }
            case 370 -> {
                Vector3f to = editor.camera().project(new Vector3f(14, 0, 9.5f), width, height);
                editor.pointer(to.x, to.y);
            }
            case 374 -> picture(client, "rectangle");
            case 376 -> editor.release(0);
            case 382 -> {
                BlockgineClient.LOG.info("Self test: {} selected", editor.editor().selection().size());
                picture(client, "several");
            }
            case 384 -> editor.select(null);
            case 386 -> {
                press(client, editor, "Search");
                for (int i = 0; i < 20; i++) editor.key("key.backspace", false, false);
                for (char c : "teleporter".toCharArray()) screen.charTyped(new CharacterEvent(c));
            }
            case 389 -> press(client, editor, "+ teleporter");
            case 392 -> point(client, editor.camera().project(new Vector3f(9, 0, 10), width, height), true);
            case 394 -> {
                editor.key("key.c", true, false);
                editor.key("key.v", true, false);
            }
            case 396 -> point(client, editor.camera().project(new Vector3f(4, 0, 10), width, height), true);
            case 400 -> press(client, editor, "Save as piece");
            // An item of Minecraft, found by its id because the names change with the language.
            case 404 -> write(client, editor, "Search", "minecraft item");
            case 407 -> press(client, editor, "+ Minecraft item");
            case 410 -> point(client, editor.camera().project(new Vector3f(6, 0, 8), width, height), true);
            case 413 -> write(client, editor, "Item", "trident");
            case 417 -> picture(client, "choosing an item");
            case 418 -> press(client, editor, "minecraft:trident");
            case 421 -> {
                picture(client, "item placed");
                BlockgineClient.LOG.info("Self test: placed {}", editor.editor().selected().get(Pickup.class).item);
            }
            case 424 -> write(client, editor, "Search", "teleporter");
            case 430 -> picture(client, "pieces");
            case 432 -> editor.select(null);
            case 434 -> {
                slow.doing("playing the new level");
                press(client, editor, "Play");
            }
            case 450 -> picture(client, "new level");
            case 490 -> picture(client, "carousel turned");
            case 494 -> screen.app().action("leave");
            // A level that is lost after six seconds, with enemies and a key of its own, and a teleporter without a target for the list of problems.
            case 498 -> editor.select(null);
            case 500 -> editor.editor().change(() -> {
                var scene = editor.editor().scene();
                Timer late = scene.create("late").add(new Timer());
                late.signal = "late";
                late.every = 6;
                Timer soon = scene.create("soon").add(new Timer());
                soon.signal = "soon";
                soon.every = 2;
                Message told = scene.create("told").add(new Message());
                told.on = "soon";
                told.text = "The golem guards the only key. Run around it, and never stand in front of its fists.";
                Goal goal = scene.create("goal").add(new Goal());
                goal.lose = "late";
                goal.lives = 3;
                var golem = put(scene, "little golem", "golem.mob", 6, 5, 0.5f).add(new Foe());
                golem.idle = "idle";
                golem.run = "run";
                golem.attack = "attack";
                golem.death = "death";
                golem.height = 2.1f;
                golem.boss = true;
                put(scene, "mimic", "chest_gold.blocks", 6, 12, 1).add(new Foe()).height = 1.1f;
                Foe shooter = put(scene, "living crystal", "crystal.blocks", 11, 8, 1.4f).add(new Foe());
                shooter.shoots = true;
                shooter.range = 8;
                put(scene, "key", "key_gold.blocks", 4, 10, 1).add(new Pickup()).signal = "key";
                Entity shelf = put(scene, "key out of reach", "key_gold.blocks", 8, 3, 1);
                shelf.transform.position.y = 9;
                shelf.add(new Pickup()).coins = 1;
                scene.create("lost pad").add(new Teleporter()).to = "nowhere";
            });
            case 502 -> press(client, editor, "Check");
            case 506 -> picture(client, "problems");
            case 508 -> {
                slow.doing("playing with own enemies");
                press(client, editor, "Play");
            }
            case 530 -> picture(client, "goal");
            case 570 -> picture(client, "enemies attack");
            case 600 -> picture(client, "enemies later");
            case 646 -> {
                picture(client, "defeat");
                BlockgineClient.LOG.info("Self test: lost={}", screen.app().session().client().stats().get("lost"));
            }
            case 648 -> screen.app().action("retry");
            case 668 -> {
                BlockgineClient.LOG.info("Self test: after trying again, lost={}", screen.app().session().client().stats().get("lost"));
                screen.app().action("leave");
            }
            case 670 -> editor.editor().change(() -> {
                Goal goal = editor.editor().scene().all(Goal.class).getFirst();
                goal.lose = "";
                goal.win = "late";
                for (Foe foe : editor.editor().scene().all(Foe.class)) if (foe.boss) foe.damage = 42;
            });
            // The other steps wait until it is won.
            case 672 -> {
                if (wonStep++ == 0) press(client, editor, "Play");
                var stats = screen.app().session() == null ? null : screen.app().session().client().stats();
                if (!low && stats != null && stats.getOrDefault("health", 100f) < 21) {
                    low = true;
                    picture(client, "low health");
                }
                if (wonStep == 160) picture(client, "victory");
                if (wonStep == 164) screen.app().action("leave");
                if (wonStep < 170) ticks--;
            }
            // The next run starts in the main level again.
            // With something chosen the button always opens the levels, and with nothing it may close them.
            case 680 -> editor.select(editor.editor().scene().entities().iterator().next());
            case 681 -> press(client, editor, "Levels");
            case 682 -> press(client, editor, "dungeon");
            case 684 -> press(client, editor, "Exit");
            // The same level from the menu.
            case 686 -> click(client, screen.app().menu().box("My games"));
            case 688 -> picture(client, "my games");
            case 690 -> click(client, screen.app().menu().box("Game levels"));
            case 694 -> key(InputConstants.KEY_DOWN);
            case 700 -> picture(client, "my levels");
            case 702 -> click(client, screen.app().menu().box("Level play"));
            case 730 -> picture(client, "my level");
            case 734 -> {
                BlockgineClient.LOG.info("Self test: playing from the menu={}", screen.app().session() != null);
                screen.app().action("leave");
            }
            // A game goes out as a file and comes back as another one, dropped on the window.
            case 736 -> screen.app().action("levels back");
            case 738 -> click(client, screen.app().menu().box("Game share"));
            case 742 -> {
                try (var files = Files.list(FabricLoader.getInstance().getGameDir().resolve("blockgine/shared"))) {
                    screen.onFilesDrop(files.toList());
                } catch (IOException e) {
                    BlockgineClient.LOG.error("Self test: nothing was shared", e);
                }
            }
            case 746 -> picture(client, "installed");
            case 748 -> click(client, screen.app().menu().box("Game rename"));
            case 754 -> picture(client, "rename");
            case 756 -> screen.app().gameName("Shared " + System.currentTimeMillis() % 100000);
            case 758 -> click(client, screen.app().menu().box("Game name save"));
            case 762 -> click(client, screen.app().menu().box("Game levels"));
            case 766 -> click(client, screen.app().menu().box("Level play"));
            case 796 -> {
                picture(client, "shared level");
                BlockgineClient.LOG.info("Self test: playing the installed game={}", screen.app().session() != null);
            }
            case 800 -> screen.app().action("leave");
            case 804 -> screen.app().action("levels back");
            // Its own title and HUD: the ones of the engine, copied.
            case 806 -> click(client, screen.app().menu().box("Game look"));
            case 810 -> picture(client, "own look");
            case 812 -> click(client, screen.app().menu().box("Game levels"));
            case 816 -> picture(client, "own title");
            case 818 -> screen.app().action("play");
            case 848 -> picture(client, "own hud");
            case 850 -> screen.app().action("leave");
            case 854 -> screen.app().action("back");
            case 858, 862 -> click(client, screen.app().menu().box("Game delete"));
            case 866 -> picture(client, "deleted");
            case 870 -> {
                BlockgineClient.LOG.info("Self test: editor finished, open={} {}", screen.app().choosing(), screen.timing());
                stop(client);
            }
            default -> { }
        }
    }

    private List<Tour> tours;

    /** Builds with blocks, then with blueprints and ramps, then makes an item and a boss, joins a button and a gate, then plays with water, boxes and pads, then the examples of other games, changes the rules of the game, and last designs a HUD. Returns false when it has finished. */
    private boolean touring(Minecraft client) {
        if (tours == null) {
            BuildingTour.Hands hands = hands(client);
            tours = new java.util.ArrayList<>(List.of(new BuildingTour(hands, folder), new BlueprintTour(hands), new ItemsTour(hands), new FoesTour(hands), new MovesTour(hands), new AbilitiesTour(hands), new SignalsTour(hands), new WaterTour(hands), new SamplesTour(hands), new RulesTour(hands), new ScreensTour(hands)));
            // Only some of them, to look at one thing again: -Pedits=Abilities,Screens
            String only = System.getProperty("blockgine.selftest.edits");
            if (only != null) tours.removeIf(tour -> List.of(only.split(",")).stream().noneMatch(tour.getClass().getSimpleName()::startsWith));
            if (tours.isEmpty()) return false;
        }
        if (!tours.getFirst().next()) tours.removeFirst();
        return !tours.isEmpty();
    }

    private BuildingTour.Hands hands(Minecraft client) {
        return new BuildingTour.Hands() {
            private float x, y;

            @Override
            public DepthsApp app() {
                return screen.app();
            }

            @Override
            public float width() {
                return client.getWindow().getWidth();
            }

            @Override
            public float height() {
                return client.getWindow().getHeight();
            }

            @Override
            public void move(float x, float y) {
                this.x = x;
                this.y = y;
                if (screen.app().editor() != null) screen.app().editor().pointer(x, y);
                else screen.app().pointer(x, y);
            }

            @Override
            public void button(int button, boolean down) {
                double scale = client.getWindow().getGuiScale();
                MouseButtonEvent event = new MouseButtonEvent(x / scale, y / scale, new MouseButtonInfo(button == 0 ? InputConstants.MOUSE_BUTTON_LEFT : InputConstants.MOUSE_BUTTON_RIGHT, 0));
                if (down) screen.mouseClicked(event, false);
                else screen.mouseReleased(event);
            }

            @Override
            public void key(int key, int modifiers, boolean down) {
                KeyEvent event = new KeyEvent(key, key, modifiers, false);
                if (down) screen.keyPressed(event);
                else screen.keyReleased(event);
            }

            @Override
            public void type(String text) {
                for (char c : text.toCharArray()) screen.charTyped(new CharacterEvent(c));
            }

            @Override
            public void drop(Path file) {
                screen.onFilesDrop(List.of(file));
            }

            @Override
            public void picture(String name) {
                SelfTest.this.picture(client, name);
            }

            @Override
            public void doing(String what) {
                slow.doing(what);
            }

            @Override
            public void wrong(String what) {
                BlockgineClient.LOG.error("Self test: {}", what);
            }
        };
    }

    private static Entity put(Scene scene, String name, String model, float x, float z, float size) {
        Entity entity = scene.create(name);
        entity.add(new ModelRenderer("crystal-depths:models/" + model));
        entity.transform.position.set(x, 0, z);
        entity.transform.scale.set(size);
        return entity;
    }

    private int tradeTicks;

    /** An enchantment and a purchase, with the villager and the table beside the start of a level without enemies. Returns whether there is more to do. */
    private boolean trading(Minecraft client) {
        EditorView editor = screen.app().editor();
        switch (++tradeTicks) {
            case 2 -> editor.editor().change(() -> {
                Scene scene = editor.editor().scene();
                Vector3f start = new Vector3f(15, 0, 13);
                Entity begin = scene.create("start");
                begin.transform.position.set(start);
                begin.add(new Spawner("start"));
                Entity villager = scene.create("cleric");
                villager.transform.position.set(start).add(3, 0, 0);
                Merchant merchant = villager.add(new Merchant());
                merchant.profession = "cleric";
                merchant.level = 5;
                Entity table = scene.create("table");
                table.transform.position.set(start).add(-1.5f, 0, 0);
                table.add(new Enchanter()).power = 3;
                scene.create("gifts").add(new Script()).text = """
                        on start
                          let first = players()[1]
                          give(first, "coins", 1000)
                          give(first, "lapis_lazuli", 9)
                          give(first, "diamond_sword", 1)
                        end
                        """;
            });
            case 4 -> {
                slow.doing("trading");
                press(client, editor, "Play");
            }
            case 40 -> picture(client, "market");
            case 42 -> key(InputConstants.KEY_E);
            case 46 -> clickAt(client, 176, 166, 16, 150);
            case 50 -> over(client, 176, 166, 110, 61);
            case 56 -> picture(client, "enchanting");
            case 58 -> clickAt(client, 176, 166, 110, 61);
            case 70 -> picture(client, "enchanted");
            case 72 -> key(InputConstants.KEY_E);
            case 80 -> picture(client, "glint 1");
            case 90 -> picture(client, "glint 2");
            case 92 -> key(InputConstants.KEY_D, true);
            case 98 -> key(InputConstants.KEY_D, false);
            case 104 -> key(InputConstants.KEY_E);
            case 112 -> picture(client, "trade");
            case 114 -> clickAt(client, 276, 166, 40, 66);
            case 117 -> clickAt(client, 276, 166, 228, 44);
            case 126 -> picture(client, "traded");
            case 128 -> key(InputConstants.KEY_E);
            case 130 -> key(InputConstants.KEY_D, true);
            case 134 -> key(InputConstants.KEY_D, false);
            case 140 -> {
                picture(client, "after trading");
                BlockgineClient.LOG.info("Self test: traded, {}", screen.app().session().client().stats());
            }
            case 142 -> screen.app().action("leave");
            case 146 -> editor.editor().undo();
            case 148 -> BlockgineClient.LOG.info("Self test: villagers left in the level: {}", editor.editor().scene().all(Merchant.class).size());
            default -> { }
        }
        return tradeTicks < 150;
    }

    /** On a point of a window of this size, as {@link #over} counts them. */
    private void clickAt(Minecraft client, int wide, int high, float x, float y) {
        int pixel = screen.app().pixel();
        over(client, wide, high, x, y);
        click(client, new UiView.Rect((client.getWindow().getWidth() - wide * pixel) / 2f + x * pixel, (client.getWindow().getHeight() - high * pixel) / 2f + y * pixel, 0, 0));
    }

    /** Writes a script with the keys of the computer. What it does is seen when the level is played. Returns whether there is more to do. */
    private boolean scripting(Minecraft client) {
        EditorView editor = screen.app().editor();
        float width = client.getWindow().getWidth(), height = client.getWindow().getHeight();
        switch (++scriptTicks) {
            case 1 -> {
                press(client, editor, "Search");
                for (int i = 0; i < 20; i++) editor.key("key.backspace", false, false);
                for (char c : "script".toCharArray()) screen.charTyped(new CharacterEvent(c));
            }
            case 4 -> press(client, editor, "+ script");
            case 7 -> point(client, editor.camera().project(new Vector3f(6, 0, 8), width, height), true);
            case 10 -> press(client, editor, "Edit script");
            case 13 -> {
                screen.keyPressed(new KeyEvent(InputConstants.KEY_A, InputConstants.KEY_A, InputConstants.MOD_CONTROL, false));
                String[] lines = {"on start", "let first = players()[1]", "for i from 1 to 6", "show(\"Written here: \" + i, 2)", "particles(\"flame\", first, 30)", "sound(\"block.bell.use\", first)", "wait 1 second", "end", "end"};
                for (String line : lines) {
                    for (char c : line.toCharArray()) screen.charTyped(new CharacterEvent(c));
                    key(InputConstants.KEY_RETURN);
                }
            }
            case 18 -> picture(client, "script");
            case 21 -> press(client, editor, "Done");
            case 24 -> editor.select(null);
            default -> { }
        }
        return scriptTicks < 26;
    }

    private int filmTicks;

    /** Makes a scene with the view of the editor, and sees it there. Nothing starts it later. Returns whether there is more to do. */
    private boolean filming(Minecraft client) {
        EditorView editor = screen.app().editor();
        float width = client.getWindow().getWidth(), height = client.getWindow().getHeight();
        switch (++filmTicks) {
            case 1 -> {
                press(client, editor, "Search");
                for (int i = 0; i < 20; i++) editor.key("key.backspace", false, false);
                for (char c : "scene".toCharArray()) screen.charTyped(new CharacterEvent(c));
            }
            case 4 -> press(client, editor, "+ scene");
            case 7 -> point(client, editor.camera().project(new Vector3f(8, 0, 8), width, height), true);
            case 10 -> press(client, editor, "Edit scene");
            case 13 -> write(client, editor, "On", "");
            case 14 -> key(InputConstants.KEY_RETURN);
            case 16 -> press(client, editor, "+ Camera");
            case 19 -> press(client, editor, "+ Text");
            case 22 -> write(client, editor, "Text", "The view of the editor is a point of the way");
            case 23 -> key(InputConstants.KEY_RETURN);
            case 25 -> write(client, editor, "Picture", "clock");
            case 26 -> key(InputConstants.KEY_RETURN);
            case 28 -> picture(client, "scene");
            case 31 -> press(client, editor, "Step 1");
            case 33 -> press(client, editor, "Play scene");
            case 85 -> picture(client, "scene-playing");
            case 88 -> key(InputConstants.KEY_SPACE);
            case 91 -> press(client, editor, "Done");
            case 94 -> editor.select(null);
            default -> { }
        }
        return filmTicks < 96;
    }

    private boolean filmed;

    /** The first scene of the match, once its camera is on its way. */
    private void film(Minecraft client) {
        if (filmed || screen.app().view() == null || screen.app().view().scene() == null || screen.app().view().sceneTime() < 0.3f) return;
        filmed = true;
        picture(client, "cutscene");
    }

    private void press(Minecraft client, EditorView editor, String label) {
        Vector3f at = editor.find(label);
        at(client, at.x, at.y, true);
    }

    /** In a box of the editor, instead of what it had. */
    private void write(Minecraft client, EditorView editor, String box, String text) {
        press(client, editor, box);
        for (int i = 0; i < 40; i++) editor.key("key.backspace", false, false);
        for (char c : text.toCharArray()) screen.charTyped(new CharacterEvent(c));
    }

    private void point(Minecraft client, Vector3f at, boolean press) {
        at(client, at.x, at.y, press);
    }

    private void at(Minecraft client, float x, float y, boolean press) {
        if (!press) {
            screen.app().editor().pointer(x, y);
            return;
        }
        double scale = client.getWindow().getGuiScale();
        MouseButtonEvent event = new MouseButtonEvent(x / scale, y / scale, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
        screen.mouseClicked(event, false);
        screen.mouseReleased(event);
    }

    /** Whether a click there would do this now. */
    private boolean offers(UiView.Rect box, String action) {
        return action.equals(screen.app().menu().click(middleX(box), middleY(box)));
    }

    private static float middleX(UiView.Rect box) {
        return box.x() + box.width() / 2;
    }

    private static float middleY(UiView.Rect box) {
        return box.y() + box.height() / 2;
    }

    private void click(Minecraft client, UiView.Rect box) {
        double scale = client.getWindow().getGuiScale();
        MouseButtonEvent event = new MouseButtonEvent(middleX(box) / scale, middleY(box) / scale, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
        screen.mouseClicked(event, false);
        screen.mouseReleased(event);
    }

    private void key(int key, boolean down) {
        KeyEvent event = new KeyEvent(key, key, 0, false);
        if (down) screen.keyPressed(event);
        else screen.keyReleased(event);
    }

    private void picture(Minecraft client, String name) {
        long began = System.nanoTime();
        // Writing it takes tens of milliseconds, and the game must not stop for the pictures.
        Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> Util.ioPool().execute(() -> {
            try (image) {
                Files.createDirectories(folder);
                image.writeToFile(folder.resolve(name + ".png"));
            } catch (IOException e) {
                BlockgineClient.LOG.error("Cannot save the picture", e);
            }
        }));
        if (slow != null) slow.picture(System.nanoTime() - began);
    }
}
