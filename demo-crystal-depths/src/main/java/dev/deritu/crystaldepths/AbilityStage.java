package dev.deritu.crystaldepths;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.editor.Stage;
import dev.deritu.blockgine.minecraft.MobFiles;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.render.Cutaway;
import dev.deritu.blockgine.render.LightRig;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.BlockGrid;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;

/**
 * What an ability of the game does, again and again, while its author changes it: a small match with its rules and its view, where a hero uses it on two
 * who only stand there. Nobody plays it and nothing sounds. Another thread makes the view, and each match before the one on screen ends.
 */
final class AbilityStage implements Stage {
    private static final float EAST = (float) Math.PI / 2, HALF_ARC = 1.05f, LINE = 0.06f, OVER = 0.02f;
    /** Seconds before it is used, after it ended, without a change before it is shown, and the most that one lasts. */
    private static final float READY = 0.7f, ENDED = 1.1f, SETTLED = 0.25f, MOST = 9;
    /** Longer steps than this would not be as those of a match. */
    private static final float STEP = 0.034f;
    private static final RenderQueue NOTHING = new RenderQueue();

    /** One time. {@code at} is where the pointer is, in metres. */
    record Take(CrystalDepthsGame game, OwnAbilities all, GameAbility ability, float at, float seconds, int revision, Entity of) {}

    private final AssetDatabase assets;
    private final Executor worker;
    private final CompletableFuture<DepthsView> made;
    private final LightRig dark = new LightRig();
    private final Sight sight;
    DepthsView view;
    Take take;
    private CompletableFuture<Take> coming;
    private float clock, since;
    private int sent, asked = -1;
    private Entity of;
    private final Map<Integer, EntityState> states = new HashMap<>();

    AbilityStage(AssetDatabase assets, Things things, Executor worker, Sight sight) {
        this.assets = assets;
        this.worker = worker;
        this.sight = sight;
        made = CompletableFuture.supplyAsync(() -> new DepthsView(assets, place(null, 3), AudioOutput.SILENT, things), worker);
    }

    /** A floor by day, a hero with that ability and two who do nothing, with that many metres to the first one. The objects are always the same ones, so one view does for all. */
    private static Scene place(GameAbility ability, float at) {
        Scene scene = new Scene();
        Entity floor = scene.create("floor");
        floor.transform.position.set(0, -1, 0);
        BlockGrid grid = floor.add(new BlockGrid());
        for (int x = -7; x < 17; x++) for (int z = -8; z < 8; z++) grid.set(x, 0, z, Math.floorMod(x + z, 2) == 0 ? "minecraft:polished_andesite" : "minecraft:smooth_stone");
        Level.area(scene, 0, 5, -1, 0, 24, 16);
        Entity start = scene.create("start");
        start.add(new Spawner("start"));
        start.transform.yaw(EAST);
        // It never comes, so this never ends.
        scene.create("goal").add(new Goal()).win = "the end of the stage";
        scene.create("sky").add(new dev.deritu.blockgine.logic.Sky()).hour = 10;
        for (int i = 0; i < 2; i++) {
            Entity stands = scene.create("stands " + i);
            stands.transform.position.set(at + i * 1.1f, 0, i * 0.9f);
            stands.transform.yaw(-EAST);
            stands.add(new ModelRenderer(MobFiles.model("zombie")));
            Foe foe = stands.add(new Foe());
            foe.idle = "idle";
            foe.run = "run";
            foe.death = "death";
            foe.health = 100_000;
            foe.damage = foe.speed = 0;
            foe.coins = 0;
        }
        HeroKind hero = scene.create("hero").add(new HeroKind());
        hero.health = hero.mana = 1000;
        hero.recovery = 100;
        hero.first = hero.second = "";
        if (ability != null) {
            GameAbility own = scene.create("ability").add((GameAbility) Level.serializer().copy(ability));
            // Whatever it is called: another one may have its name, or it has none yet.
            own.name = hero.first = "the one of the stage";
            own.cost = 0;
            own.rest = 0.3f;
        }
        return scene;
    }

    /** Where somebody has to be for it to be seen well, and how long all of it takes. */
    private static Take take(AssetDatabase assets, GameAbility ability, int revision, Entity of) {
        float at = ability == null ? 3 : Math.clamp(switch (ability.shape()) {
            case AROUND -> ability.radius * 0.6f;
            case AHEAD -> ability.range * 0.7f;
            case LINE, THROWN, POINTER, DASH -> ability.range * 0.6f;
            case LEAP, BLINK -> ability.back ? 2 : ability.range;
        }, 1.3f, 9), seconds = READY + ENDED;
        if (ability != null) {
            seconds += ability.prepare + (ability.shape() == GameAbility.Shape.POINTER ? ability.stays : ability.shape() == GameAbility.Shape.THROWN ? ability.range / ability.speed : 0.6f);
            for (GameAbility.Effect effect : ability.does) {
                if (effect.does() != GameAbility.Does.CALL) continue;
                seconds += 3;
                // Read here, and not in the frame in which it comes.
                assets.model(ResourceId.parse(MobFiles.model(effect.calls)));
            }
        }
        Scene level = place(ability, at);
        CrystalDepthsGame game = new CrystalDepthsGame(level, new Progress(), progress -> { });
        game.join(1, "");
        return new Take(game, OwnAbilities.of(level), ability, at, Math.min(seconds, MOST), revision, of);
    }

    @Override
    public void frame(Camera camera) {
        camera.target.set(3.5f, 0.6f, 0);
        camera.yaw = 0.35f;
        camera.pitch = 0.75f;
        camera.distance = 17;
    }

    @Override
    public void show(Entity chosen, int revision, Camera camera, float seconds) {
        if (view == null) {
            if (!made.isDone()) return;
            view = made.join();
            view.sight(sight);
        }
        since += seconds;
        if (revision != asked || chosen != of) {
            asked = revision;
            of = chosen;
            since = 0;
        }
        clock += seconds;
        boolean old = take == null || take.revision != asked || take.of != of;
        if (coming == null && (old ? since >= SETTLED || take == null : clock > take.seconds - 1)) {
            GameAbility ability = of == null ? null : of.get(GameAbility.class);
            // A copy, because its author goes on meanwhile.
            GameAbility now = ability == null ? null : ability.checked();
            int number = asked;
            Entity from = of;
            coming = CompletableFuture.supplyAsync(() -> take(assets, now, number, from), worker);
        }
        if (coming != null && coming.isDone() && (old || clock >= take.seconds)) begin();
        if (take != null) play(Math.min(seconds, STEP));
        view.camera.target.set(camera.target);
        view.camera.yaw = camera.yaw;
        view.camera.pitch = camera.pitch;
        view.camera.distance = camera.distance;
        view.camera.fov = camera.fov;
    }

    private void begin() {
        CompletableFuture<Take> done = coming;
        coming = null;
        try {
            take = done.join();
        } catch (CompletionException e) {
            // The next change tries again. The check says what is wrong with it.
            System.getLogger(AbilityStage.class.getName()).log(System.Logger.Level.WARNING, "The ability cannot be shown", e.getCause());
            if (take == null) return;
            take = new Take(take.game, take.all, null, take.at, MOST, asked, of);
        }
        clock = 0;
        sent = 0;
        view.abilities(take.all);
    }

    private void play(float seconds) {
        boolean now = take.ability != null && clock >= READY;
        int buttons = !now ? 0 : CrystalDepthsGame.SPIN | (take.ability.shape() == GameAbility.Shape.POINTER ? Orders.pointer(take.at) : 0);
        take.game.input(1, new InputCommand(++sent, 0, 0, EAST, clock < READY + 0.2f ? buttons : 0), seconds);
        take.game.tick(seconds);
        states.clear();
        for (EntityState state : take.game.entities()) states.put(state.id(), state);
        view.update(states, 1, seconds);
        for (GameEvent event : take.game.drainEvents()) if (!event.name().startsWith("message")) view.event(event);
    }

    @Override
    public Camera camera() {
        return view == null ? new Camera() : view.camera;
    }

    @Override
    public LightRig lights() {
        return view == null ? dark : view.lights;
    }

    @Override
    public float time() {
        return view == null ? 0 : view.time();
    }

    @Override
    public List<RenderQueue> still() {
        return view == null ? List.of() : view.still();
    }

    @Override
    public boolean visible(int part) {
        return true;
    }

    @Override
    public Cutaway cutaway() {
        return null;
    }

    @Override
    public RenderQueue draw() {
        if (view == null) return NOTHING;
        RenderQueue queue = view.draw();
        if (take != null && take.ability != null) shape(queue, take.ability, take.at);
        return queue;
    }

    /** Whom it can reach, from where the hero begins. */
    private void shape(RenderQueue queue, GameAbility ability, float at) {
        int color = sight.contrast ? Palette.WHITE : ability.fights() ? Palette.GOLD : sight.friend();
        float side = ability.back ? -EAST : EAST, way = ability.back ? -1 : 1;
        switch (ability.shape()) {
            case AROUND -> circle(queue, 0, ability.radius, color);
            case AHEAD -> {
                for (int i = -1; i <= 1; i += 2) queue.strip(0, OVER, 0, EAST + i * HALF_ARC, 0.5f, ability.range, LINE, color, 1);
                int parts = 8;
                for (int i = 0; i < parts; i++) {
                    float from = EAST - HALF_ARC + 2 * HALF_ARC * i / parts, to = from + 2 * HALF_ARC / parts;
                    float x = (float) Math.sin(from) * ability.range, z = (float) Math.cos(from) * ability.range, dx = (float) Math.sin(to) * ability.range - x, dz = (float) Math.cos(to) * ability.range - z;
                    queue.strip(x, OVER + 0.004f, z, (float) Math.atan2(dx, dz), 0.05f, (float) Math.hypot(dx, dz) - 0.05f, LINE, color, 1);
                }
            }
            case LINE -> lane(queue, EAST, ability.range, ability.width, color);
            case DASH -> lane(queue, side, ability.range, ability.width, color);
            case THROWN -> {
                lane(queue, EAST, ability.range, 0.5f, color);
                if (ability.radius > 0) circle(queue, at, ability.radius, color);
            }
            case POINTER -> circle(queue, at, ability.radius, color);
            case LEAP, BLINK -> {
                queue.strip(0, OVER, 0, side, 0.5f, ability.range, LINE, color, 1);
                circle(queue, ability.range * way, Math.max(0.4f, ability.radius), color);
            }
        }
    }

    private static void circle(RenderQueue queue, float x, float radius, int color) {
        queue.ring(x, OVER + 0.01f, 0, radius - LINE, radius, color, 1);
    }

    private static void lane(RenderQueue queue, float yaw, float range, float width, int color) {
        for (int i = -1; i <= 1; i += 2) queue.strip(0, OVER, i * width / 2, yaw, 0, range, LINE, color, 1);
        queue.strip((float) Math.sin(yaw) * range, OVER + 0.004f, -width / 2, 0, 0, width, LINE, color, 1);
    }
}
