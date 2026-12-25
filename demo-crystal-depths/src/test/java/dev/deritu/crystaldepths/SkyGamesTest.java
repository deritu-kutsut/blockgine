package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.logic.Downpour;
import dev.deritu.blockgine.logic.Sky;
import dev.deritu.blockgine.logic.SkyChange;
import dev.deritu.blockgine.logic.SkyClock;
import dev.deritu.blockgine.logic.Timer;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.LocalConnection;
import dev.deritu.blockgine.project.Projects;
import dev.deritu.blockgine.scene.PointLight;
import dev.deritu.blockgine.scene.Scene;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The sky in whole matches: together, late, saved and as a player sees it. */
class SkyGamesTest {
    private static final float STEP = 1 / 30f;
    private final Scene level = Level.free();
    private final Sky sky = level.create("sky").add(new Sky());
    private Progress saved;

    @BeforeEach
    void changes() {
        sky.hour = 16;
        Timer timer = level.create("clock").add(new Timer());
        timer.signal = "night falls";
        timer.every = 1;
        timer.times = 1;
        SkyChange change = level.create("change").add(new SkyChange());
        change.on = "night falls";
        change.weather = "storm";
        change.toHour = 22;
        change.seconds = 10;
    }

    private Scene copy() {
        return Level.serializer().read(Level.serializer().write(level));
    }

    private static EntityState sky(GameClient client) {
        return client.entities().values().stream().filter(state -> state.type().equals(SkyClock.TYPE)).findFirst().orElse(null);
    }

    @Test
    void whoeverJoinsLateSeesTheSameSky() {
        long[] now = {0};
        GameServer server = new GameServer(new CrystalDepthsGame(copy(), new Progress(), p -> saved = p), 30, DepthsAssets.open(), List.of());
        List<GameClient> clients = new ArrayList<>();
        List<List<GameEvent>> events = new ArrayList<>();
        for (int tick = 0; tick < 40 * 30; tick++) {
            // The second one comes in the middle of the change.
            if (tick == 0 || tick == 6 * 30) {
                LocalConnection[] pair = LocalConnection.pair(() -> now[0], 20, 5);
                server.accept(pair[0]);
                clients.add(new GameClient(pair[1], CrystalDepthsGame.VERSION, "Bot " + clients.size(), "", new HeroPredictor(this::copy), null));
                List<GameEvent> heard = new ArrayList<>();
                events.add(heard);
                clients.getLast().onEvent(heard::add);
            }
            now[0] += 33;
            server.tick();
            for (GameClient client : clients) {
                client.poll();
                client.advance(STEP);
            }
            if (tick == 8 * 30) {
                EntityState first = sky(clients.getFirst()), late = sky(clients.getLast());
                assertTrue(first.x() > 18 && first.x() < 22 && first.y() > 0.3f && first.y() < 0.9f, "" + first);
                assertEquals(first.x(), late.x(), 0.1f);
                assertEquals(first.y(), late.y(), 0.03f);
            }
        }
        EntityState first = sky(clients.getFirst()), late = sky(clients.getLast());
        assertEquals(22, first.x());
        assertEquals("storm", late.animation());
        assertEquals(first.health(), late.health());
        List<GameEvent> bolts = events.getFirst().stream().filter(event -> event.name().equals(Downpour.STRIKE)).toList();
        assertTrue(bolts.size() >= 2, "" + bolts.size());
        assertEquals(bolts, events.getLast().stream().filter(event -> event.name().equals(Downpour.STRIKE)).toList(), "the same lightning in the same places");
    }

    @Test
    void theSkyIsSavedWithTheMatch() {
        Scene file = copy();
        CrystalDepthsGame game = new CrystalDepthsGame(file, "the file", new Progress(), p -> saved = p);
        game.join(1, "Ana");
        for (int i = 0; i < 6 * 30; i++) game.tick(STEP);
        game.keep();
        EntityState before = state(game);
        assertTrue(before.x() > 17 && before.x() < 21);
        CrystalDepthsGame again = new CrystalDepthsGame(copy(), "the file", saved, p -> {});
        again.join(1, "Ana");
        assertEquals(before, state(again));
        for (int i = 0; i < 8 * 30; i++) again.tick(STEP);
        assertEquals(22, state(again).x());
        assertEquals(1, state(again).health());
    }

    private static EntityState state(CrystalDepthsGame game) {
        return game.entities().stream().filter(state -> state.type().equals(SkyClock.TYPE)).findFirst().orElseThrow();
    }

    @Test
    void aLevelWithoutASkySaysNothingOfIt() {
        CrystalDepthsGame game = new CrystalDepthsGame(Level.free(), "the file", new Progress(), p -> saved = p);
        game.join(1, "Ana");
        game.tick(STEP);
        assertTrue(game.entities().stream().noneMatch(state -> state.type().equals(SkyClock.TYPE)));
    }

    @Test
    void theOptionsOfComfortCountForTheSky() {
        Comfort comfort = new Comfort();
        Sight sight = new Sight();
        sight.set(comfort);
        assertTrue(sight.sways);
        comfort.still = true;
        comfort.flashes = Comfort.OFF;
        sight.set(comfort);
        assertFalse(sight.sways);
        assertEquals(0, sight.flash);
    }

    /** What a player sees and hears, with a real match behind. */
    @Test
    void theViewFollowsTheSkyOfTheMatch() {
        PointLight lamp = level.create("lamp").add(new PointLight(1, 1, 1, 9, 0, 0));
        lamp.entity().transform.position.set(6, 2, 8);
        lamp.atNight = true;
        List<String> heard = new ArrayList<>();
        DepthsView view = new DepthsView(DepthsAssets.open(), copy(), (name, volume, pitch, pan) -> heard.add(name));
        GameServer server = new GameServer(new CrystalDepthsGame(copy(), new Progress(), p -> saved = p), 30, DepthsAssets.open(), List.of());
        LocalConnection[] pair = LocalConnection.pair();
        server.accept(pair[0]);
        GameClient client = new GameClient(pair[1], CrystalDepthsGame.VERSION, "Ana", "", new HeroPredictor(this::copy), null);
        client.onEvent(view::event);
        int day = 0, night = 0;
        float light = 0;
        for (int tick = 0; tick < 30 * 30; tick++) {
            server.tick();
            client.poll();
            client.advance(STEP);
            view.update(client, STEP);
            view.draw();
            if (tick == 30) {
                day = view.lights().points.size();
                light = view.lights().skyColor.length();
                assertTrue(heard.stream().noneMatch(Downpour.RAIN::equals));
            }
            if (tick == 13 * 30) night = view.lights().points.size();
        }
        assertSame(view.heaven, view.lights().heaven);
        assertEquals(1, view.heaven.rain);
        assertTrue(view.lights().skyColor.length() < light * 0.7f);
        assertEquals(day + 1, night, "the lamp is lit");
        assertTrue(heard.contains(Downpour.RAIN) && heard.contains(Downpour.THUNDER), "" + new java.util.TreeSet<>(heard));
    }

    @Test
    void lampsOfTheNightAndOldOnes() {
        PointLight old = Level.serializer().read(Level.serializer().write(level)).all(PointLight.class).getFirst();
        assertFalse(old.atNight);
        String text = Level.serializer().write(level);
        // Those from before have no such value.
        assertFalse(Level.serializer().read(text.replaceAll(",\\s*\"atNight\": false|\"atNight\": false,", "")).all(PointLight.class).getFirst().atNight);
    }

    /** A version from before says that it needs a newer one, and only for the games that have a sky. */
    @Test
    void aSharedGameWithASkySaysSo(@TempDir Path folder) throws Exception {
        Projects projects = new Projects(folder, Level.serializer().write(Level.free()), () -> "Game");
        for (String type : List.of("", "sky", "sky change")) {
            Scene made = Level.free();
            if (!type.isEmpty()) made.create("it").add(Level.serializer().create(type));
            Projects.Game game = projects.create("Garden" + type.replace(' ', '-'), "dungeon", Level.serializer().write(made));
            try (ZipFile zip = new ZipFile(projects.share(game, List.of(), (path, bytes) -> { }).toFile())) {
                String manifest = new String(zip.getInputStream(zip.getEntry("game.json")).readAllBytes(), StandardCharsets.UTF_8);
                assertTrue(manifest.contains("\"format\": " + (type.isEmpty() ? 1 : 6)), type + manifest);
            }
        }
    }
}
