package dev.deritu.crystaldepths;

import dev.deritu.blockgine.minecraft.MobFiles;
import dev.deritu.blockgine.minecraft.Mobs;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import java.util.HashMap;
import java.util.Map;

/** The mobs of Minecraft as the editor puts them: those that fight are enemies ready to play with, and the others decorate. */
final class MobFoes {
    /** Next to the players, who are a little larger than in Minecraft too. */
    static final float SIZE = 1.2f;
    private static final Map<String, Fighter> FIGHTERS = new HashMap<>();

    /** {@code reach} is 0 for those that hit from close, and {@code size} is next to the one of Minecraft. */
    private record Fighter(float health, float damage, float speed, float windup, float cooldown, float reach, float size) {}

    static {
        // From the health, the damage and the speed that each one has in Minecraft, where a zombie has 20, 3 and 0.23.
        near("zombie", 40, 8, 3.2f, 0.4f, 1.3f);
        near("husk", 45, 9, 3.2f, 0.4f, 1.3f);
        near("drowned", 40, 9, 3.2f, 0.4f, 1.3f);
        near("frostbite", 48, 8, 2.9f, 0.4f, 1.3f);
        near("zombie_villager", 40, 8, 3.2f, 0.4f, 1.3f);
        near("zombified_piglin", 40, 13, 3.2f, 0.45f, 1.3f);
        near("wither_skeleton", 60, 16, 3.4f, 0.5f, 1.5f);
        near("piglin", 32, 13, 4.2f, 0.45f, 1.3f);
        near("piglin_brute", 100, 20, 4.2f, 0.55f, 1.6f);
        near("vindicator", 48, 20, 4.2f, 0.5f, 1.5f);
        near("enderman", 80, 18, 4.6f, 0.4f, 1.4f);
        near("creaking", 90, 9, 5, 0.5f, 1.5f);
        near("creeper", 40, 30, 3.4f, 1, 2.5f);
        near("spider", 32, 6, 4.6f, 0.3f, 1);
        near("cave_spider", 24, 6, 4.8f, 0.3f, 1);
        near("silverfish", 16, 3, 4, 0.25f, 0.8f);
        near("endermite", 16, 5, 4, 0.25f, 0.8f);
        near("vex", 28, 10, 5, 0.3f, 1);
        near("phantom", 40, 6, 5, 0.4f, 1.4f);
        near("bee", 20, 5, 4.4f, 0.3f, 1.4f);
        near("wolf", 30, 10, 4.6f, 0.3f, 1);
        near("polar_bear", 60, 16, 3.8f, 0.5f, 1.5f);
        near("hoglin", 80, 16, 4, 0.5f, 1.5f);
        near("zoglin", 80, 16, 4, 0.5f, 1.4f);
        near("zombie_nautilus", 30, 8, 3.6f, 0.4f, 1.3f);
        near("ravager", 200, 32, 2.2f, 0.8f, 2.2f);
        near("iron_golem", 200, 36, 2.6f, 0.7f, 2);
        near("warden", 600, 45, 3.4f, 0.8f, 2);
        // One of Minecraft is as small as these two only after it splits.
        FIGHTERS.put("slime", new Fighter(32, 6, 2.6f, 0.4f, 1.3f, 0, 1.6f));
        FIGHTERS.put("magma_cube", new Fighter(32, 10, 2.8f, 0.4f, 1.3f, 0, 1.6f));
        // Twelve metres tall in Minecraft, and rooms are not that high.
        FIGHTERS.put("giant", new Fighter(300, 45, 1.8f, 1, 2.5f, 0, 0.4f));
        far("skeleton", 40, 8, 3.4f, 0.6f, 2, 9);
        far("stray", 40, 8, 3.4f, 0.6f, 2, 9);
        far("bogged", 32, 8, 3.4f, 0.6f, 2.4f, 9);
        far("parched", 32, 8, 3.4f, 0.6f, 2.4f, 9);
        far("pillager", 48, 11, 3.8f, 0.7f, 2.4f, 9);
        far("evoker", 48, 14, 2.8f, 0.7f, 2.4f, 9);
        far("illusioner", 64, 9, 2.8f, 0.6f, 2, 9);
        far("witch", 52, 10, 2.6f, 0.6f, 2.2f, 8);
        far("blaze", 40, 12, 3, 0.5f, 1.8f, 9);
        far("breeze", 60, 8, 4.8f, 0.5f, 1.8f, 9);
        far("snow_golem", 16, 3, 2.8f, 0.4f, 1.3f, 8);
        far("shulker", 60, 10, 0, 0.6f, 2.2f, 10);
        far("guardian", 60, 14, 2.6f, 0.8f, 2.4f, 9);
        far("elder_guardian", 160, 20, 2, 0.9f, 2.6f, 10);
        far("wither", 600, 20, 3, 0.5f, 1.4f, 11);
        FIGHTERS.put("ghast", new Fighter(30, 24, 1.6f, 0.9f, 2.6f, 12, 0.6f));
        FIGHTERS.put("ender_dragon", new Fighter(800, 30, 3, 0.9f, 2.2f, 12, 0.5f));
    }

    /** What each one can do to get to somebody, see {@link Gait}: as in Minecraft, where all jump one block but the heavy ones. */
    private record Limbs(float jump, float drop, String climbs, String water) {}

    private static final String LADDERS = "Ladders", WALLS = "Walls", NEVER = "Never", FLOATS = "Floats", SWIMS = "Swims", AVOIDS = "Avoids";
    private static final Limbs USUAL = new Limbs(1.25f, 3, LADDERS, FLOATS), BEAST = new Limbs(1.25f, 3, NEVER, FLOATS), HEAVY = new Limbs(0, 3, NEVER, AVOIDS), FISH = new Limbs(0, 0, LADDERS, SWIMS), NONE = new Limbs(0, 0, LADDERS, FLOATS);
    private static final Map<String, Limbs> LIMBS = new HashMap<>();

    static {
        limbs(USUAL, "zombie", "husk", "frostbite", "zombie_villager", "zombified_piglin", "wither_skeleton", "piglin", "piglin_brute", "vindicator", "creeper", "skeleton", "stray", "bogged", "parched", "pillager", "evoker", "illusioner", "witch", "villager");
        limbs(BEAST, "wolf", "fox", "cat", "ocelot", "goat", "pig", "sheep", "chicken", "armadillo", "polar_bear", "hoglin", "zoglin");
        limbs(HEAVY, "iron_golem", "ravager", "warden", "creaking", "giant");
        limbs(FISH, "guardian", "elder_guardian", "zombie_nautilus");
        limbs(new Limbs(1.25f, 3, LADDERS, SWIMS), "drowned");
        limbs(new Limbs(1.25f, 3, NEVER, SWIMS), "axolotl", "frog");
        limbs(new Limbs(1.25f, 3, LADDERS, AVOIDS), "enderman", "snow_golem");
        limbs(new Limbs(1.5f, 8, WALLS, FLOATS), "spider", "cave_spider");
        limbs(new Limbs(1.8f, 6, NEVER, FLOATS), "slime", "magma_cube");
        limbs(new Limbs(0, 2, NEVER, FLOATS), "silverfish", "endermite");
    }

    private static void limbs(Limbs limbs, String... mobs) {
        for (String mob : mobs) LIMBS.put(mob, limbs);
    }

    /** Those that fly go as always. */
    private static Limbs limbs(String mob) {
        return LIMBS.getOrDefault(Mobs.kind(mob), NONE);
    }

    /** How a helper of that mob goes with its hero, or null when it only walks. */
    static Gait gait(String mob, Body body, float speed) {
        Limbs limbs = limbs(mob);
        return Gait.of(body.width, body.height, speed, limbs.jump, limbs.drop, limbs.climbs, limbs.water);
    }

    /** Gives a new enemy what its mob can do. Not {@link #fill}, because the levels that are made again each time have to be as they were. */
    static void agile(Foe foe, String mob) {
        Limbs limbs = limbs(mob);
        foe.jump = limbs.jump;
        foe.drop = limbs.drop;
        foe.climbs = limbs.climbs;
        foe.water = limbs.water;
    }

    static void agile(GameFoe foe, String mob) {
        Limbs limbs = limbs(mob);
        foe.jump = limbs.jump;
        foe.drop = limbs.drop;
        foe.climbs = limbs.climbs;
        foe.water = limbs.water;
    }

    private MobFoes() {}

    /** The usual size of a mob here, next to the one of Minecraft. */
    static float size(String mob) {
        Fighter fighter = FIGHTERS.get(Mobs.kind(mob));
        return SIZE * (fighter == null ? 1 : fighter.size);
    }

    private static void near(String mob, float health, float damage, float speed, float windup, float cooldown) {
        FIGHTERS.put(mob, new Fighter(health, damage, speed, windup, cooldown, 0, 1));
    }

    private static void far(String mob, float health, float damage, float speed, float windup, float cooldown, float reach) {
        FIGHTERS.put(mob, new Fighter(health, damage, speed, windup, cooldown, reach, 1));
    }

    static boolean fights(String mob) {
        return FIGHTERS.containsKey(Mobs.kind(mob));
    }

    /** Makes an entity one of {@link Mobs#names}. */
    static void fill(Entity entity, String mob) {
        ModelRenderer look = entity.add(new ModelRenderer(MobFiles.model(mob)));
        Fighter fighter = FIGHTERS.get(Mobs.kind(mob));
        float size = size(mob);
        entity.transform.scale.set(size);
        if (fighter == null) {
            look.animation = "idle";
            return;
        }
        Mobs.Size room = Mobs.size(mob);
        Foe foe = entity.add(new Foe());
        foe.health = fighter.health;
        foe.damage = fighter.damage;
        foe.speed = fighter.speed;
        foe.windup = fighter.windup;
        foe.cooldown = fighter.cooldown;
        foe.shoots = fighter.reach > 0;
        // Players need some room to hit the small ones, and to go around the large ones.
        foe.width = tenths(room.width() * size, 0.6f, 4);
        foe.height = tenths(room.height() * size, 0.6f, 8);
        foe.range = foe.shoots ? fighter.reach : tenths(foe.width / 2 + 1.2f, 1.6f, 4);
        foe.coins = Math.round(fighter.health / 8);
        foe.idle = "idle";
        foe.run = "run";
        foe.attack = foe.shoots ? "shoot" : "attack";
        foe.death = "death";
    }

    static float tenths(float value, float least, float most) {
        return Math.round(Math.clamp(value, least, most) * 10) / 10f;
    }
}
