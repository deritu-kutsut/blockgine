package dev.deritu.examples.gemrush;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.game.GameView;
import dev.deritu.blockgine.game.PluginGame;
import dev.deritu.blockgine.input.InputMap;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.render.Layers;
import dev.deritu.blockgine.render.LightRig;
import dev.deritu.blockgine.render.ModelInstance;
import dev.deritu.blockgine.render.Particles;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** The picture and the sounds. It only knows what the network brings, and nothing here changes the match. */
final class ArenaView implements GameView {
    /** The wool of each place in the match, so that nobody shares it. */
    static final String[] DYES = {"orange", "light_blue", "lime", "pink", "yellow", "purple", "cyan", "red"};
    /** Items of Minecraft, which are also the names of their files. */
    static final String[] GEMS = {"emerald", "diamond", "amethyst_shard"};
    private static final int HURT = 0xFFFF8080;
    /** The pictures of Minecraft with its colours, and how much they shine. */
    private static final Particles.Kind SPARKLE = kind("happy_villager", 1), CRIT = kind("crit", 1), HEARTS = kind("damage_indicator", 1), GOLD = new Particles.Kind("end_rod", GuiColors.GOLD, GuiColors.YELLOW, 1),
            DUST = new Particles.Kind("poof", GuiColors.GRAY, GuiColors.WHITE, 0.4f);

    /** How a sheep looks now, which goes after what the server says. */
    private static final class Look {
        final Vector3f from = new Vector3f(), to = new Vector3f(), shown = new Vector3f();
        final ModelInstance sheep;
        float moving, speed, squash;

        /** Every {@code .mob} has these clips. */
        Look(BakedMesh mesh) {
            sheep = new ModelInstance(mesh);
            sheep.animator.state("idle", mesh.model.clip("idle"), true, 1).state("run", mesh.model.clip("run"), true, 1)
                    .state("attack", mesh.model.clip("attack"), false, 2.5f).state("hit", mesh.model.clip("hit"), false, 1);
        }
    }

    private final AudioOutput audio;
    private final Camera camera = new Camera();
    private final LightRig lights = new LightRig();
    private final Particles particles;
    private final Hud hud = new Hud();
    private final Prediction prediction = new Prediction();
    private final RenderQueue moving = new RenderQueue();
    private final List<RenderQueue> still;

    private final AssetDatabase assets;
    private final List<BakedMesh> sheep = new ArrayList<>(), gems = new ArrayList<>();
    private final BakedMesh arm, boulder, arrow;

    private final Map<Integer, Look> looks = new HashMap<>();
    private Map<Integer, EntityState> entities = Map.of();
    private int own;
    /** Seconds between what the server last said, plus the commands on their way, and what is being shown. */
    private float ahead;
    private float time, aspect = 16 / 9f;
    private int lastSecond, phase = -1;

    ArenaView(PluginGame.Files files, AudioOutput audio) {
        this.audio = audio;
        assets = files.assets();
        particles = files.particles();
        for (String dye : DYES) sheep.add(mesh("minecraft:mob/sheep_" + dye + ".mob"));
        for (String gem : GEMS) gems.add(own(gem));
        arm = own("arm");
        boulder = own("boulder");
        // The picture of this block is an arrow towards -Z.
        arrow = mesh("minecraft:block/magenta_glazed_terracotta.blocks");
        still = List.of(place());
        camera.pitch = 1.08f;
        // Noon in Minecraft: full light but for the shadows, and the colour of its sky far away.
        lights.sunDirection.set(-0.45f, -1, -0.35f).normalize();
        lights.sunColor.set(0.75f);
        lights.skyColor.set(0.62f);
        lights.groundColor.set(0.5f);
        lights.fogColor.set(0.53f, 0.69f, 1);
        lights.fogStart = 50;
        lights.fogEnd = 90;
    }

    private static Particles.Kind kind(String sprite, float glow) {
        return new Particles.Kind(sprite, GuiColors.WHITE, GuiColors.WHITE, glow);
    }

    private BakedMesh mesh(String id) {
        return new BakedMesh(assets.model(ResourceId.parse(id)));
    }

    /** One of the files in the {@code assets} of this plugin. */
    private BakedMesh own(String name) {
        return mesh("gem-rush:models/" + name + ".blocks");
    }

    // --- What the player does ---

    @Override
    public void bind(InputMap input) {
        input.bind("game", "left", "key.a", "key.left").bind("game", "right", "key.d", "key.right").bind("game", "up", "key.w", "key.up")
                .bind("game", "down", "key.s", "key.down").bind("game", "dash", "key.space", "mouse.left").bind("game", "again", "key.e");
        // What the window of the controls says.
        input.title("dash", "Dash and push").title("again", "Play again");
        hud.input = input;
    }

    @Override
    public void input(InputMap input, GameClient client, float pointerX, float pointerY, float width, float height) {
        // A quick tap counts even if the key is already up.
        int buttons = (input.down("dash") || input.pressed("dash") ? Motion.DASH : 0) | (input.pressed("again") ? Rules.AGAIN : 0);
        client.input(input.axis("left", "right"), input.axis("up", "down"), 0, buttons);
    }

    @Override
    public GameClient.Predictor predictor() {
        return prediction;
    }

    // --- What happens ---

    @Override
    public void event(GameEvent event) {
        float pan = Math.clamp((event.x() - camera.target.x) / 14, -1, 1);
        boolean mine = event.entity() == own;
        float near = mine ? 1 : 0.45f;
        Look look = looks.get(event.entity());
        switch (event.name()) {
            case "pickup" -> {
                audio.play("coin", near, 0.9f + event.amount() * 0.07f, pan);
                particles.burst(event.x(), event.y() + 0.3f, event.z(), 8, 2.5f, 0.15f, 0.5f, 3, SPARKLE);
                if (look != null) look.squash = 0.6f;
            }
            case "scored" -> {
                audio.play("minecraft:entity.player.levelup", near * 0.7f, 1 + Math.min(event.amount(), 36) / 60, pan);
                particles.burst(event.x(), 0.8f, event.z(), (int) (12 + event.amount() * 2), 5, 0.16f, 0.8f, 6, GOLD);
                hud.points(event, mine);
                if (look != null) look.squash = 1;
            }
            case "hit" -> {
                audio.play("minecraft:entity.sheep.hurt", near, 1, pan);
                if (event.amount() > 0) audio.play("fizzle", near, 0.9f, pan);
                particles.burst(event.x(), 0.9f, event.z(), 12, 5, 0.16f, 0.5f, 6, CRIT);
                particles.burst(event.x(), 0.9f, event.z(), 5, 3, 0.18f, 0.7f, 5, HEARTS);
                if (mine) camera.shake(0.5f + event.amount() * 0.05f);
                if (look != null) look.squash = -1;
            }
            case "dash" -> {
                audio.play("minecraft:entity.goat.long_jump", near, 1, pan);
                particles.burst(event.x(), 0.15f, event.z(), 10, 2.5f, 0.2f, 0.4f, -0.5f, DUST);
            }
            case "boulder" -> audio.play("minecraft:block.grindstone.use", 0.5f, 0.6f, pan);
            case "go" -> {
                audio.play("minecraft:block.bell.use", 1, 1.2f, 0);
                hud.banner("GO!", 1);
            }
            case "over" -> audio.play("victory", 0.8f, 1, 0);
            case "record" -> hud.record();
            default -> { }
        }
    }

    // --- What moves ---

    @Override
    public void update(GameClient client, float seconds) {
        time += seconds;
        own = client.player();
        entities = client.entities();
        Map<String, Float> stats = client.stats();
        // Hazards are drawn where they are for the own character, who is ahead of everything else on screen.
        float now = (client.latestTick() - client.shownTick() + client.pendingInputs()) / client.tickRate();
        ahead += (Math.clamp(now, 0, 0.5f) - ahead) * Math.min(1, seconds * 3);
        phase(stats);

        looks.keySet().removeIf(id -> !entities.containsKey(id));
        entities.forEach((id, state) -> {
            if (state.type().startsWith("player:")) look(id, state, seconds);
            if (state.type().equals("boulder") && state.verticalSpeed() > 0 && random(id, 20 * seconds)) {
                particles.crumbs(rolled(state, true), 0.1f, rolled(state, false), 2, 1.5f, 0.12f, 0.6f, 4, boulder, GuiColors.GRAY);
            }
        });
        Look me = looks.get(own);
        camera.distance = 31 * Math.max(1, 1.6f / aspect);
        // It hardly leaves the middle, because the whole arena matters.
        if (me != null) camera.follow(me.shown.x * 0.2f, 0, me.shown.z * 0.2f + 0.6f, 5, seconds);
        particles.update(seconds);
        hud.update(seconds);
    }

    /** Yes about that part of the times, from 0 to 1, and not at once for all. */
    private boolean random(int id, float times) {
        return Math.abs(Math.sin(time * 91.7 + id * 12.3)) < times;
    }

    private void phase(Map<String, Float> stats) {
        int now = stats.getOrDefault("phase", 0f).intValue(), second = (int) Math.ceil(stats.getOrDefault("time", 0f));
        if (now != phase) lastSecond = Integer.MAX_VALUE;
        phase = now;
        if (second >= lastSecond) return;
        if (phase == Rules.READY && second > 0) audio.play("minecraft:block.note_block.hat", 1, 0.8f, 0);
        if (phase == Rules.PLAY && second > 0 && second <= 10) audio.play("minecraft:block.note_block.pling", 0.5f, second <= 3 ? 1.6f : 1.2f, 0);
        lastSecond = second;
    }

    private void look(int id, EntityState state, float seconds) {
        Look look = looks.computeIfAbsent(id, key -> {
            Look made = new Look(sheep.get(slot(state)));
            made.from.set(state.x(), state.y(), state.z());
            made.to.set(made.from);
            made.shown.set(made.from);
            return made;
        });
        Vector3f before = new Vector3f(look.shown);
        if (id == own) {
            // The prediction advances in whole ticks and the screen may show several pictures in each one.
            if (!look.to.equals(state.x(), state.y(), state.z())) {
                look.to.set(state.x(), state.y(), state.z());
                look.from.set(look.shown.distance(look.to) > 3 ? look.to : look.shown);
                look.moving = 0;
            }
            look.moving = Math.min(1, look.moving + seconds * 30);
            look.from.lerp(look.to, look.moving, look.shown);
        } else {
            look.shown.set(state.x(), state.y(), state.z());
        }
        float speed = seconds > 0 ? Math.min(20, before.distance(look.shown) / seconds) : 0;
        look.speed += (speed - look.speed) * Math.min(1, seconds * 14);
        look.squash *= (float) Math.exp(-6 * seconds);
        String doing = switch (state.animation()) {
            case "stunned" -> "hit";
            case "dashing" -> "attack";
            default -> look.speed > 0.6f ? "run" : "idle";
        };
        look.sheep.animator.play(doing, 0.1f, false);
        // Its legs go as fast as the floor under them.
        look.sheep.animator.update(doing.equals("run") ? seconds * look.speed / 4 : seconds);
        if (state.animation().equals("stunned") && random(id, 25 * seconds)) particles.still(look.shown.x, look.shown.y + 1.6f, look.shown.z, 0.2f, 0.3f, CRIT);
    }

    /** Where a boulder is now for the own character. {@code alongX} chooses which coordinate. */
    private float rolled(EntityState state, boolean alongX) {
        float more = state.verticalSpeed() * ahead;
        return alongX ? state.x() + (float) Math.sin(state.yaw()) * more : state.z() + (float) Math.cos(state.yaw()) * more;
    }

    // --- The picture ---

    /** Everything that never moves. The rules only know the boxes of {@link Arena}, so what stands in one is as large as it. */
    private RenderQueue place() {
        RenderQueue queue = new RenderQueue();
        Layers layers = new Layers();
        queue.add(own("arena"), new Matrix4f(), -1, -1, layers);
        queue.add(own("base"), new Matrix4f(), -1, -1, layers);
        BakedMesh bales = own("obstacle");
        for (Box box : Arena.OBSTACLES) {
            float x = box.maxX() - box.minX(), z = box.maxZ() - box.minZ(), along = Math.max(x, z), across = Math.min(x, z);
            queue.add(bales, new Matrix4f().translation(box.centerX(), 0, box.centerZ()).rotateY(x > z ? 0 : (float) Math.PI / 2).scale(along / 2, 1, across), -1, -1, layers);
        }
        // Where the arms are held, and how far they reach.
        circle(queue, layers, "minecraft:block/iron_block.blocks", Arena.ARM_FROM, 24, 0.12f);
        circle(queue, layers, "minecraft:block/red_concrete.blocks", Arena.ARM_TO, 60, 0.08f);
        return queue;
    }

    /** Blocks around the middle, sunk in the floor. */
    private void circle(RenderQueue queue, Layers layers, String block, float radius, int count, float width) {
        BakedMesh mesh = mesh(block);
        float turn = (float) Math.PI * 2 / count, side = turn * radius * 1.02f;
        for (int i = 0; i < count; i++) queue.add(mesh, new Matrix4f().rotationY(i * turn).translate(0, 0.03f - 0.1f, radius).scale(side, 0.1f, width), -1, -1, layers);
    }

    @Override
    public RenderQueue draw() {
        moving.clear();
        entities.forEach((id, state) -> {
            if (state.type().startsWith("player:")) character(id, state);
            switch (state.type()) {
                case "gem" -> gem(id, state.x(), state.y() + 0.65f + bob(id), state.z(), 1);
                case "sweeper" -> sweeper(state.yaw() + state.verticalSpeed() * ahead);
                case "boulder" -> boulder(state);
                default -> { }
            }
        });
        particles.draw(moving, camera, time);
        return moving;
    }

    private float bob(int id) {
        return (float) Math.sin(time * 3 + id) * 0.07f;
    }

    private void gem(int number, float x, float y, float z, float size) {
        BakedMesh gem = gems.get(number % GEMS.length);
        // An item is flat, so it leans back towards the camera, which looks from above.
        moving.add(gem, new Matrix4f().translation(x, y, z).rotateX(-0.8f).rotateY(time * 1.6f + number).scale(size));
    }

    private void sweeper(float angle) {
        for (int i = 0; i < 2; i++) {
            // The file has six half blocks, a little longer than what hits.
            Matrix4f base = new Matrix4f().rotateY(angle + (float) Math.PI * i).translate((Arena.ARM_FROM + Arena.ARM_TO) / 2, 0.2f, 0).scale((Arena.ARM_TO - Arena.ARM_FROM) / 3, 1, 1);
            moving.add(arm, base);
        }
    }

    private void boulder(EntityState state) {
        if (state.verticalSpeed() == 0) {
            // Arrows light up along the whole way before it comes.
            for (int i = 0; i < 12; i++) {
                float along = 2.4f + i * 2.2f, x = state.x() + (float) Math.sin(state.yaw()) * along, z = state.z() + (float) Math.cos(state.yaw()) * along;
                if (Math.abs(x) > Arena.HALF_X || Math.abs(z) > Arena.HALF_Z) continue;
                float shine = 0.5f + 0.5f * (float) Math.sin(time * 14 - i * 0.9f), side = 0.9f + 0.4f * shine;
                moving.add(arrow, arrow.rest, new Matrix4f().translation(x, 0.05f - 0.1f, z).rotateY(state.yaw() + (float) Math.PI).scale(side, 0.1f, side), GuiColors.WHITE, shine);
            }
            return;
        }
        float x = rolled(state, true), z = rolled(state, false);
        float way = (float) (x * Math.sin(state.yaw()) + z * Math.cos(state.yaw()));
        moving.add(boulder, new Matrix4f().translation(x, Rules.BOULDER_RADIUS, z).rotateY(state.yaw()).rotateX(way / Rules.BOULDER_RADIUS));
    }

    private void character(int id, EntityState state) {
        Look look = looks.get(id);
        if (look == null) return;
        boolean stunned = state.animation().equals("stunned");
        float x = look.shown.x, z = look.shown.z, tall = 1 + look.squash * 0.22f, wide = 1 - look.squash * 0.12f;
        Matrix4f base = new Matrix4f().translation(x, look.shown.y, z).rotateY(state.yaw() + (stunned ? time * 9 : 0)).scale(wide, tall, wide);
        // Red when it is hurt, as in Minecraft, and then it blinks while nothing can hit it again.
        look.sheep.draw(moving, base, stunned ? HURT : GuiColors.WHITE, state.animation().equals("safe") && (int) (time * 14) % 2 == 0 ? 0.7f : 0);
        // What it carries goes around, for everybody to see who is worth a push.
        int load = Math.clamp((int) state.health(), 0, Motion.MAX_LOAD);
        for (int i = 0; i < load; i++) {
            double around = time * 2.2 + Math.PI * 2 * i / load;
            gem(i, x + (float) Math.cos(around) * 0.9f, 1.4f + bob(i * 2), z + (float) Math.sin(around) * 0.9f, 0.6f);
        }
        if (id == own) moving.ring(x, 0.05f, z, 0.8f, 0.9f, GuiColors.WHITE, 1);
    }

    private static int slot(EntityState player) {
        return Math.floorMod(player.type().charAt("player:".length()) - '0', DYES.length);
    }

    static String dye(EntityState player) {
        return DYES[slot(player)];
    }

    static String name(EntityState player) {
        return player.type().substring("player:0:".length());
    }

    @Override
    public void drawInterface(UiPainter painter, GameClient client, float width, float height) {
        aspect = width / Math.max(1, height);
        hud.draw(painter, client.stats(), entities, own, id -> looks.containsKey(id) ? looks.get(id).shown : null, camera, width, height);
    }

    @Override
    public Camera camera() {
        return camera;
    }

    @Override
    public LightRig lights() {
        return lights;
    }

    @Override
    public float time() {
        return time;
    }

    @Override
    public List<RenderQueue> still() {
        return still;
    }
}
