package dev.deritu.crystaldepths;

import dev.deritu.blockgine.minecraft.MobFiles;
import dev.deritu.blockgine.minecraft.Mobs;
import dev.deritu.blockgine.animation.AnimationClip;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.joml.Vector3f;

/**
 * The enemies that a game has of its own, for a match, a client or the editor. {@link #play} puts them in a level: each placed one gets the values and the
 * look of its kind, and each kind an object of its own at the end, with a {@link Foe} that nobody places, for those that are called later. So whoever draws,
 * predicts or counts enemies sees only {@link Foe}s, and only the attacks are asked for here.
 */
final class OwnFoes {
    static final int MOST = 100;
    /** Between the name of an enemy and what it says. */
    static final String SAYS = ": ";
    static final OwnFoes USUAL = new OwnFoes(List.of());

    private final Map<String, GameFoe> byKey = new LinkedHashMap<>();
    /** The object of each kind in a level that is played. */
    private final Map<String, Entity> objects = new HashMap<>();
    /** By the text that they were asked with, because it is asked in each frame. */
    private final Map<Integer, GameFoe> byEntity = new HashMap<>();

    private OwnFoes(List<GameFoe> made) {
        for (GameFoe each : made) {
            GameFoe foe = each.checked();
            String key = key(foe.name);
            // Of two with the same name the first one counts, and the check says so.
            if (key.isEmpty() || byKey.containsKey(key) || byKey.size() == MOST) continue;
            byKey.put(key, foe);
            if (each.entity().get(Foe.class) != null) objects.put(key, each.entity());
        }
    }

    static OwnFoes of(List<GameFoe> made) {
        return made.isEmpty() ? USUAL : new OwnFoes(made);
    }

    /** Those of a level that is played, or of the document of a game. */
    static OwnFoes of(Scene level) {
        if (level == null) return USUAL;
        OwnFoes all = of(level.all(GameFoe.class));
        if (all != USUAL) for (Foe foe : level.all(Foe.class)) if (all.find(foe.kind) != null) all.byEntity.put(foe.entity().id(), all.find(foe.kind));
        return all;
    }

    /** As for items: small letters, and one word. */
    static String key(String name) {
        return Items.key(name);
    }

    /** Null when nobody is called like that. */
    GameFoe find(String name) {
        return byKey.isEmpty() || Foe.text(name).isBlank() ? null : byKey.get(key(name));
    }

    /** What to copy to have one more in a level that is played, or null. */
    Foe model(String name) {
        Entity object = objects.get(key(name));
        return object == null ? null : object.get(Foe.class);
    }

    List<GameFoe> all() {
        return new ArrayList<>(byKey.values());
    }

    /** Who says a text of the server, {@code <name>: <what it says in a phase>}, or null. */
    GameFoe speaker(String text) {
        for (GameFoe foe : byKey.values()) if (text.startsWith(foe.name) && text.startsWith(SAYS, foe.name.length())) return foe;
        return null;
    }

    /** What an entity of the server is whose type is {@code enemy:<number>}, or null when it is not one of these. */
    GameFoe seen(String type) {
        return byEntity.isEmpty() || !type.startsWith(Foe.TYPE) ? null : byEntity.get(Ware.number(type.substring(Foe.TYPE.length())));
    }

    /** What such an entity is about to do, or null. */
    GameFoe.Attack doing(String type, String animation) {
        GameFoe foe = seen(type);
        return foe == null ? null : foe.doing(animation);
    }

    /** Whether this object is there only to say what a kind is like. */
    static boolean onlySays(Entity entity) {
        return entity.get(GameFoe.class) != null;
    }

    // ---- In a level ----

    /** The level with the enemies of a game in it. {@code models} gives a model, or throws. */
    static String play(SceneSerializer serializer, String level, List<GameFoe> made, Function<String, ModelData> models) {
        if (made.isEmpty()) return level;
        Scene scene = serializer.read(level);
        OwnFoes all = of(made);
        fill(scene, all, models);
        for (GameFoe foe : all.all()) {
            Entity entity = scene.create("game enemy " + key(foe.name));
            entity.add(serializer.copy(foe));
            entity.add(new Foe()).kind = foe.name;
            fill(entity, foe, models);
        }
        return serializer.write(scene);
    }

    /** Gives each placed one what its kind says. */
    static void fill(Scene scene, OwnFoes all, Function<String, ModelData> models) {
        for (Foe placed : scene.all(Foe.class)) {
            GameFoe foe = all.find(placed.kind);
            if (foe != null) fill(placed.entity(), foe, models);
        }
    }

    /** {@code foe} is a checked one. What the level says of the placed one is only where it is, its size and its signals. */
    private static void fill(Entity entity, GameFoe foe, Function<String, ModelData> models) {
        Foe placed = entity.get(Foe.class), usual = new Foe();
        Body body = body(foe, models);
        float grown = Foe.limit(entity.worldMatrix().getScale(new Vector3f()).x, 0.1f, 10, 1);
        placed.health = foe.health;
        placed.speed = foe.speed;
        placed.jump = foe.jump;
        placed.drop = foe.drop;
        placed.climbs = foe.climbs;
        placed.water = foe.water;
        placed.boss = foe.boss;
        placed.width = MobFoes.tenths(body.width * grown, 0.4f, 6);
        placed.height = MobFoes.tenths(body.height * grown, 0.4f, 10);
        placed.coins = foe.coins;
        placed.holds = foe.holds;
        placed.drops = foe.drops;
        placed.chance = foe.chance;
        placed.idle = body.idle;
        placed.run = body.run;
        placed.attack = body.attack;
        placed.death = body.death;
        GameFoe.Attack first = foe.moves.getFirst();
        placed.damage = first.damage;
        placed.range = first.range;
        placed.windup = first.windup;
        placed.cooldown = first.windup + first.rest;
        placed.shoots = usual.shoots;
        placed.moves = usual.moves;
        placed.ammo = usual.ammo;
        placed.angry = usual.angry;
        // One that got a model of its own in the level keeps it.
        if (entity.get(ModelRenderer.class) != null || !body.seen) return;
        entity.add(new ModelRenderer(foe.look));
        entity.transform.scale.mul(scale(foe));
    }

    /** From the size of its model to the one that it has in a level. */
    static float scale(GameFoe foe) {
        String mob = MobFiles.mob(foe.look);
        return foe.size * (mob == null ? 1 : MobFoes.size(mob));
    }

    /** The room that it takes, and its animations. {@code seen}: its model can be used. Without it a crystal takes its place, and the match goes on. */
    record Body(boolean seen, float width, float height, String idle, String run, String attack, String death) {}

    static Body body(GameFoe foe, Function<String, ModelData> models) {
        String mob = MobFiles.mob(foe.look);
        float width = 0.8f, height = 1.8f, scale = scale(foe);
        String idle = "", run = "", attack = "", death = "";
        boolean seen = mob != null;
        if (mob != null) {
            Mobs.Size size = Mobs.size(mob);
            width = Math.max(0.6f, size.width() * scale);
            height = Math.max(0.6f, size.height() * scale);
            idle = "idle";
            run = "run";
            attack = "attack";
            death = "death";
        } else if (!foe.look.isEmpty()) try {
            ModelData model = models.apply(foe.look);
            BakedMesh mesh = new BakedMesh(model);
            // The narrow side: characters are modelled with their arms open.
            width = Math.min(mesh.max.x - mesh.min.x, mesh.max.z - mesh.min.z) * scale;
            height = mesh.max.y * scale;
            idle = called(Clips.like(model.clips, "idle", "stand"));
            run = called(Clips.like(model.clips, "walk", "run", "move"));
            attack = called(Clips.like(model.clips, "attack", "slash", "slam", "bite", "shoot", "punch"));
            seen = true;
            death = called(Clips.like(model.clips, "death", "die", "dead"));
        } catch (RuntimeException e) {
            // The check says that the model is missing, and a crystal takes its place.
        }
        return new Body(seen, foe.width > 0 ? foe.width : width, foe.height > 0 ? foe.height : height, idle, run, attack, death);
    }

    private static String called(AnimationClip clip) {
        return clip == null ? "" : clip.name();
    }
}
