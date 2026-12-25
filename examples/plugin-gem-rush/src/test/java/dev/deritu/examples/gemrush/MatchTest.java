package dev.deritu.examples.gemrush;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.game.GameView;
import dev.deritu.blockgine.game.PluginGame;
import dev.deritu.blockgine.game.PluginMatch;
import dev.deritu.blockgine.input.InputMap;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.NetGame;
import dev.deritu.blockgine.net.PlayerKey;
import dev.deritu.blockgine.net.TcpConnection;
import dev.deritu.blockgine.ui.UiPainter;
import java.net.InetAddress;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Whole matches, as the window of the game runs them. */
class MatchTest {
    @TempDir
    Path folder;

    private final PluginMatch.Entry entry = new PluginMatch.Entry("gem-rush:arena", "Gem Rush", "1.0", new Seeded(7));
    private final Set<String> sounds = new HashSet<>();
    private final AudioOutput audio = (sound, volume, pitch, pan) -> {
        assertTrue(volume > 0 && volume <= 1.5f && pitch > 0.3f && pitch < 2.5f && Math.abs(pan) <= 1, sound);
        sounds.add(sound);
    };

    /** The game with the same luck each time: with some, the bot of the tests stays at the corner of an obstacle that it could walk round. */
    private record Seeded(long seed) implements PluginGame {
        @Override
        public NetGame rules(Files files) {
            return new Rules(files.saves(), new Random(seed));
        }

        @Override
        public GameView view(Files files, AudioOutput audio) {
            return new GemRushPlugin().view(files, audio);
        }
    }

    private PluginGame.Files files(String who) {
        return PluginMatch.files(entry, new AssetDatabase(), List.of(), folder.resolve(who));
    }

    /** Remembers the words and checks that nothing is drawn out of the screen. */
    private static final class Paper implements UiPainter {
        final Set<String> words = new HashSet<>();
        final float width, height;
        int pieces;

        Paper(float width, float height) {
            this.width = width;
            this.height = height;
        }

        private void piece(float x, float y, float w, float h) {
            assertTrue(Float.isFinite(x + y + w + h) && w >= 0 && h >= 0);
            pieces++;
        }

        private void inside(float x, float y, float w, float h) {
            piece(x, y, w, h);
            assertTrue(x >= -0.5f && y >= -0.5f && x + w <= width + 0.5f && y + h <= height + 0.5f, "out of the screen: " + x + " " + y + " " + w + " " + h);
        }

        @Override
        public void rect(float x, float y, float w, float h, float radius, int color) {
            inside(x, y, w, h);
        }

        @Override
        public void ellipse(float x, float y, float w, float h, int color) {
            inside(x, y, w, h);
        }

        /** Names and points follow things of the arena, so they may leave the screen with them. */
        @Override
        public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
            piece(x, y, w, h);
            assertTrue(size > 0);
            words.add(text);
        }

        @Override
        public void lines(List<Line> lines, float x, float y, float w, float h) {
            inside(x, y, w, h);
        }

        @Override
        public void image(String image, float x, float y, float w, float h, int tint) {
            assertTrue(image.startsWith("item:"), "ask first whether there is one: " + image);
            inside(x, y, w, h);
            words.add(image);
        }
    }

    private static void play(PluginMatch match, InputMap input) {
        GameClient client = match.client();
        Bot.press(input, client.entities().values(), client.stats(), client.player());
    }

    private static int phase(PluginMatch match) {
        return match.client().stats().getOrDefault("phase", 0f).intValue();
    }

    @Test
    void aBotPlaysAWholeRoundAloneAndTheViewDrawsIt() throws Exception {
        InputMap input = new InputMap();
        Paper[] papers = {new Paper(1280, 720), new Paper(3840, 2160), new Paper(800, 600), new Paper(500, 900), new Paper(3440, 1440)};
        List<GameEvent> events = new ArrayList<>();
        PluginGame.Files files = files("host");
        try (PluginMatch match = PluginMatch.host(entry, files, audio, input, "One", null, 0)) {
            match.onEvent(events::add);
            boolean results = false;
            // At 60 pictures per second, until the second round.
            for (int i = 0; i < 60 * 112; i++) {
                Paper paper = papers[i / 7 % papers.length];
                play(match, input);
                match.update(1 / 60f, paper.width, paper.height);
                assertFalse(match.failed());
                if (match.view() == null || match.client().entities().isEmpty()) continue;
                match.drawInterface(paper);
                assertFalse(match.failed());
                results |= phase(match) == Rules.RESULTS;
                if (results && phase(match) == Rules.PLAY) break;
                if (i % 4 != 0) continue;
                assertTrue(match.view().draw().batches().get("").indexCount() > 500);
                assertSame(match.view().still(), match.view().still());
                assertTrue(Float.isFinite(match.view().camera().position().length()));
            }
            assertTrue(results);
            assertEquals(Rules.PLAY, phase(match), "the next round begins by itself");
            float best = match.client().stats().get("best");
            assertTrue(best >= 20, "a bot that plays well enough: " + best);
            assertTrue(events.stream().filter(e -> e.name().equals("scored")).count() >= 3);
            for (Paper paper : papers) {
                assertTrue(paper.pieces > 1000);
                assertTrue(paper.words.containsAll(Set.of("One", "Best alone", "Space   Dash and push", "TIME!", "NEW BEST SCORE!", "0:45", "item:orange_wool", "item:emerald")), paper.words::toString);
            }
            assertTrue(sounds.containsAll(Set.of("coin", "victory", "minecraft:entity.player.levelup", "minecraft:block.bell.use", "minecraft:block.grindstone.use", "minecraft:block.note_block.hat", "minecraft:block.note_block.pling")), sounds::toString);
        }
        files.saves().finish();
        assertTrue(java.nio.file.Files.isRegularFile(folder.resolve("host/plugin-gem-rush/best.json")));
    }

    @Test
    void twoPlayAWholeMatchOverTheNetwork() throws Exception {
        InputMap one = new InputMap(), two = new InputMap();
        InetAddress here = InetAddress.getLoopbackAddress();
        Paper paper = new Paper(1280, 720);
        List<GameEvent> events = new ArrayList<>();
        try (PluginMatch host = PluginMatch.host(entry, files("host"), AudioOutput.SILENT, one, "One", here, 0);
                PluginMatch guest = PluginMatch.join(entry, files("guest"), audio, two, TcpConnection.connect(host.invitation(), PlayerKey.random(), 2000), "Two", "")) {
            guest.onEvent(events::add);
            // The network needs real time, so each tick waits a little.
            for (int i = 0; i < 30 * 125 && !(phase(guest) == Rules.READY && events.stream().anyMatch(e -> e.name().equals("over"))); i++) {
                play(host, one);
                play(guest, two);
                host.update(1 / 30f, 1280, 720);
                guest.update(1 / 30f, 1280, 720);
                if (guest.view() != null) {
                    guest.drawInterface(paper);
                    guest.view().draw();
                }
                assertFalse(host.failed() || guest.failed());
                assertEquals("", guest.client().closeReason());
                Thread.sleep(1);
            }
            assertNotEquals(host.client().player(), guest.client().player());
            Set<Integer> scored = new HashSet<>();
            events.stream().filter(e -> e.name().equals("scored")).forEach(e -> scored.add(e.entity()));
            assertEquals(Set.of(host.client().player(), guest.client().player()), scored, "both score and the guest sees it");
            assertEquals(1, events.stream().filter(e -> e.name().equals("over")).count());
            assertTrue(paper.words.containsAll(Set.of("One", "Two")), paper.words::toString);
            assertTrue(paper.words.stream().anyMatch(word -> word.equals("YOU WIN!") || word.equals("One wins!") || word.equals("IT'S A TIE!")));
        }
        assertFalse(java.nio.file.Files.exists(folder.resolve("host/plugin-gem-rush/best.json")), "it was not alone");
    }
}
