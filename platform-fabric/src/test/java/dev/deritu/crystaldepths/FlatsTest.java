package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.fabric.MobShapes;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.minecraft.GridView;
import dev.deritu.blockgine.minecraft.ItemModels;
import dev.deritu.blockgine.minecraft.MinecraftModels;
import dev.deritu.blockgine.minecraft.Mobs;
import dev.deritu.blockgine.render.ModelInstance;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.Scene;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.function.Function;
import net.minecraft.SharedConstants;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.server.Bootstrap;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Nothing flickers: no two faces that look the same way are in the same place without an order between them. */
class FlatsTest {
    private static final MinecraftModels MINECRAFT = new MinecraftModels() {
        private final EntityModelSet shapes = EntityModelSet.vanilla();

        @Override
        public byte[] read(String path) {
            return MinecraftPainter.FILES.read(path);
        }

        @Override
        public Part mob(String layer) {
            return MobShapes.read(shapes, layer);
        }
    };
    /** Moments of the match before what is seen is looked at. */
    private static final int STEPS = 20;
    private static AssetDatabase assets;

    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        assets = DepthsAssets.open(MINECRAFT);
    }

    /** Those that look the other way are only seen from the other side. */
    private static Map<String, String> clashes(Flats flats) {
        Map<String, String> found = new TreeMap<>();
        flats.clashes(true).forEach((names, clash) -> {
            if (!clash.opposite) found.put(names, clash.toString());
        });
        return found;
    }

    private static void alone(List<String> ids, Function<String, ModelData> models) {
        Map<String, String> all = new ConcurrentSkipListMap<>();
        ids.parallelStream().forEach(id -> {
            BakedMesh mesh = new BakedMesh(models.apply(id));
            ModelInstance playing = ModelInstance.playing(mesh, "idle");
            RenderQueue queue = new RenderQueue();
            (playing == null ? new ModelInstance(mesh) : playing).draw(queue, new Matrix4f(), 0xFFFFFFFF, 0);
            Flats flats = new Flats();
            flats.add(id, queue);
            all.putAll(clashes(flats));
        });
        assertEquals(Map.of(), all);
    }

    @Test
    void models() {
        List<String> all = new ArrayList<>(Mobs.names().stream().map(name -> "minecraft:mob/" + name + ".mob").toList());
        for (File file : new File("../demo-crystal-depths/src/main/resources/crystal-depths/models").listFiles()) all.add("crystal-depths:models/" + file.getName());
        alone(all, id -> assets.model(ResourceId.parse(id)));
    }

    @Test
    void items() {
        ItemModels items = new ItemModels(MINECRAFT);
        List<String> ids = Goods.all().stream().map(goods -> goods.id).toList();
        Map<String, ModelData> models = new HashMap<>();
        for (String id : ids) models.put(id, items.model(id));
        alone(ids, models::get);
    }

    /** What a player sees when the match begins, with something of each effect on the floor. */
    private static Map<String, String> match(Scene level, boolean contrast) {
        return match(level, contrast, List.of());
    }

    private static Map<String, String> match(Scene level, boolean contrast, List<EntityState> more) {
        CrystalDepthsGame game = new CrystalDepthsGame(level, new Progress(), progress -> { });
        game.join(1, "Ana");
        DepthsView view = new DepthsView(assets, level, AudioOutput.SILENT);
        // With the edges of the danger and the rings of the enemies, or without them.
        Comfort comfort = new Comfort();
        comfort.contrast = contrast;
        Sight sight = new Sight();
        sight.set(comfort);
        view.sight(sight);
        EntityState me = null;
        // How long the blocks take depends on the computer, so meanwhile no time passes: what is seen has to be the same each time.
        for (int i = 0, steps = 0; steps < STEPS; i++) {
            Map<Integer, EntityState> states = new HashMap<>();
            for (EntityState state : game.entities()) states.put(state.id(), state);
            me = states.get(1);
            states.put(9001, new EntityState(9001, "minion", me.x() + 3, me.y(), me.z(), 0, 0, "idle", 0, 1));
            for (EntityState state : more) states.put(state.id(), state);
            boolean ready = i > 1 && view.ready();
            view.update(states, 1, ready ? 0.02f : 0);
            view.still();
            if (ready) {
                steps++;
                continue;
            }
            assertTrue(i < 12_000, "The blocks are never ready");
            try {
                Thread.sleep(5);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
        for (String name : List.of("slam_warning", "slam", "spin", "upgrade", "slam_warning")) view.event(new GameEvent(name, me.id(), me.x(), me.y(), me.z(), 3));
        // The sparks fly at random and all of them look to the same sides, so now and then two cross in one plane for a moment. There is no order to give them.
        view.particles.update(1e6f);
        assertEquals(0, view.particles.count());
        Flats flats = new Flats();
        List<RenderQueue> still = view.still();
        for (int i = 0; i < still.size(); i++) flats.add("still " + i, still.get(i));
        flats.add("moving", view.draw());
        return clashes(flats);
    }

    /** The warnings of the enemies of a game, many at once and some of them one over another. */
    @Test
    void ownEnemies() {
        Scene level = Level.blank(1);
        GameFoe foe = level.create("all of it").add(new GameFoe());
        foe.name = "Tester";
        foe.boss = true;
        for (String kind : GameFoe.KINDS.subList(0, GameFoe.MOST_MOVES)) {
            foe.moves.add(new GameFoe.Attack());
            foe.moves.getLast().kind = kind;
            foe.moves.getLast().windup = 5;
            foe.moves.getLast().range = 6;
        }
        GameFoe rest = level.create("the others").add(new GameFoe());
        rest.name = "Others";
        for (String kind : GameFoe.KINDS.subList(GameFoe.MOST_MOVES, GameFoe.KINDS.size())) {
            rest.moves.add(new GameFoe.Attack());
            rest.moves.getLast().kind = kind;
            rest.moves.getLast().windup = 5;
        }
        List<GameFoe> all = level.all(GameFoe.class);
        Scene only = Level.blank(1);
        for (GameFoe each : all) only.create(each.name).add(new Foe()).kind = each.name;
        var serializer = Level.serializer();
        Scene played = serializer.read(OwnFoes.play(serializer, serializer.write(only), all, model -> assets.model(ResourceId.parse(model))));
        List<EntityState> states = new ArrayList<>();
        for (Foe placed : played.all(Foe.class)) {
            if (OwnFoes.onlySays(placed.entity())) continue;
            GameFoe kind = OwnFoes.of(played).find(placed.kind);
            for (int i = 0; i < kind.moves.size(); i++) {
                states.add(new EntityState(9100 + states.size(), Foe.TYPE + placed.entity().id(), 4 + states.size() % 5 * 2.3f, 0, 2 + states.size() / 5 * 2.1f, states.size() * 0.4f, 0, kind.moves.get(i).animation(i), 0, 1));
            }
        }
        assertEquals(Move.values().length, states.size());
        for (int i = 0; i < 6; i++) states.add(new EntityState(9200 + i, Warnings.MARK + "20:50", 5 + i * 1.3f, 0, 5 + i * 0.7f, 0, 0, "warning", 0, 1));
        for (boolean contrast : new boolean[] {false, true}) {
            // More than what a queue tells apart is more than what a match has at once.
            assertEquals(Map.of(), match(played, contrast, states.subList(0, 11)));
            assertEquals(Map.of(), match(played, contrast, states.subList(11, states.size())));
        }
    }

    /** The circles that the abilities of a game leave, as many as a match may have and one over another, with their helpers in the middle. */
    @Test
    void ownAbilities() {
        Scene level = Level.blank(1);
        for (int i = 0; i < 2; i++) {
            GameAbility ability = level.create("ability").add(new GameAbility());
            ability.name = "Rain " + i;
            ability.shape = "Pointer";
            ability.stays = 9;
            ability.radius = 2 + i;
            ability.does.add(new GameAbility.Effect());
            if (i == 1) ability.does.getFirst().kind = "Heal";
        }
        List<EntityState> states = new ArrayList<>();
        for (int i = 0; i < 16; i++) states.add(new EntityState(9300 + i, Look.ZONE + (OwnAbilities.FIRST + i % 2), 4 + i % 5 * 1.3f, 0, 4 + i / 5 * 1.1f, 0, 0, "idle", 0, 1));
        for (int i = 0; i < GameAbility.HELPERS.size(); i++) states.add(new EntityState(9400 + i, Look.ALLY + GameAbility.HELPERS.get(i), 9 + i % 6 * 1.6f, 0, 2 + i / 6 * 1.9f, i, 0, i % 2 == 0 ? "run" : "idle", 0, 1));
        for (boolean contrast : new boolean[] {false, true}) assertEquals(Map.of(), match(level, contrast, states));
    }

    /** The middle of the window of the abilities, with the shape of each one on its floor all along. */
    @Test
    void theStageOfTheAbilities() {
        AbilityStage stage = new AbilityStage(assets, new Things(), Runnable::run, new Sight());
        Scene document = new Scene();
        dev.deritu.blockgine.render.Camera camera = new dev.deritu.blockgine.render.Camera();
        stage.frame(camera);
        int revision = 0;
        Map<String, String> found = new TreeMap<>();
        for (String shape : GameAbility.SHAPES) for (boolean back : new boolean[] {false, true}) {
            GameAbility ability = document.create(shape).add(new GameAbility());
            ability.shape = shape;
            ability.back = back;
            ability.stays = 3;
            ability.radius = 2;
            ability.howMany = 3;
            ability.does.add(new GameAbility.Effect());
            ability.does.getFirst().kind = back ? "Call" : "Hurt";
            revision++;
            for (int i = 0; i < 100; i++) {
                stage.show(ability.entity(), revision, camera, 0.034f);
                if (i % 5 != 0) continue;
                stage.view.particles.update(1e6f);
                Flats flats = new Flats();
                List<RenderQueue> still = stage.still();
                for (int j = 0; j < still.size(); j++) flats.add("still " + j, still.get(j));
                flats.add("moving", stage.draw());
                clashes(flats).forEach((names, clash) -> found.putIfAbsent(shape + " " + names, clash));
            }
        }
        assertEquals(Map.of(), found);
    }

    /** Two grids in the same place, and the blocks that the editor shows before they are put. */
    @Test
    void gridsInTheSamePlace() throws InterruptedException {
        Scene scene = new Scene(), shown = new Scene();
        for (Scene of : List.of(scene, scene, shown)) {
            BlockGrid grid = of.create("grid").add(new BlockGrid());
            for (int x = 0; x < 3; x++) grid.set(x, 0, 0, x == 0 ? "minecraft:oak_stairs" : "minecraft:stone");
        }
        Flats flats = new Flats();
        for (Scene of : List.of(scene, shown)) {
            GridView view = new GridView(assets.extensions().grids, of == shown);
            for (int i = 0; i < 2000 && (i < 2 || !view.ready()); i++) {
                view.update(of, new Vector3f(), 100);
                Thread.sleep(2);
            }
            assertEquals(of == shown ? 1 : 2, view.queues().size());
            for (RenderQueue queue : view.queues()) flats.add("grid", queue);
        }
        assertEquals(Map.of(), clashes(flats));
    }

    @Test
    void matches() {
        Map<String, Map<String, String>> found = new ConcurrentSkipListMap<>();
        Map<String, Scene> levels = new TreeMap<>(Map.of("hand made", Level.build(), "blank", Level.blank(3), "free", Level.free()));
        for (Theme theme : Theme.values()) levels.put(theme.id, Dungeons.make(3, theme.ordinal() + 1, theme));
        levels.entrySet().parallelStream().forEach(level -> {
            for (boolean contrast : new boolean[] {false, true}) {
                Map<String, String> wrong = match(level.getValue(), contrast);
                if (!wrong.isEmpty()) found.put(level.getKey() + (contrast ? " with contrast" : ""), wrong);
            }
        });
        assertEquals(Map.of(), found);
    }
}
