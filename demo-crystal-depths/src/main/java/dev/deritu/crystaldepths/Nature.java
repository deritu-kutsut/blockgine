package dev.deritu.crystaldepths;

import dev.deritu.blockgine.minecraft.MobFiles;
import dev.deritu.blockgine.minecraft.Mobs;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What each mob of Minecraft has of its own there: what it leaves on whoever it hits, and what does nothing to it. An enemy has the one of the mob
 * that it looks like, so nobody has to write it in a level.
 */
record Nature(List<Brew.Dose> gives, boolean undead, boolean arthropod, boolean fireproof, boolean witherproof) {
    static final Nature NONE = new Nature(List.of(), false, false, false, false);

    /** Shorter than in Minecraft, where a hero has less health and fewer enemies. */
    private static final Map<String, Brew.Dose> GIVES = Map.ofEntries(
            Map.entry("cave_spider", new Brew.Dose(Status.POISON, 1, 4)), Map.entry("bee", new Brew.Dose(Status.POISON, 1, 4)), Map.entry("bogged", new Brew.Dose(Status.POISON, 1, 4)),
            Map.entry("witch", new Brew.Dose(Status.POISON, 1, 4)), Map.entry("stray", new Brew.Dose(Status.SLOWNESS, 1, 4)), Map.entry("parched", new Brew.Dose(Status.WEAKNESS, 1, 6)),
            Map.entry("husk", new Brew.Dose(Status.HUNGER, 1, 7)), Map.entry("frostbite", new Brew.Dose(Status.FREEZING, 1, 3)), Map.entry("wither_skeleton", new Brew.Dose(Status.WITHER, 1, 4)),
            Map.entry("wither", new Brew.Dose(Status.WITHER, 1, 5)), Map.entry("blaze", new Brew.Dose(Status.FIRE, 1, 3)), Map.entry("ghast", new Brew.Dose(Status.FIRE, 1, 3)));
    private static final Set<String> UNDEAD = Set.of("zombie", "husk", "drowned", "frostbite", "zombie_villager", "zombified_piglin", "zoglin", "giant", "skeleton", "stray", "bogged", "parched", "wither_skeleton", "wither", "phantom",
            "zombie_nautilus", "zombie_horse", "skeleton_horse", "camel_husk"),
            ARTHROPODS = Set.of("spider", "cave_spider", "silverfish", "endermite", "bee"),
            FIREPROOF = Set.of("blaze", "ghast", "magma_cube", "wither_skeleton", "wither", "zombified_piglin", "zoglin", "ender_dragon", "warden", "shulker", "strider", "vex");

    static Nature of(String mob) {
        String kind = Mobs.kind(mob);
        if (kind == null) return NONE;
        Brew.Dose gives = GIVES.get(kind);
        return new Nature(gives == null ? List.of() : List.of(gives), UNDEAD.contains(kind), ARTHROPODS.contains(kind), FIREPROOF.contains(kind), kind.startsWith("wither"));
    }

    static Nature of(Foe foe) {
        ModelRenderer look = foe.entity().get(ModelRenderer.class);
        String mob = look == null || look.model == null ? null : MobFiles.mob(look.model);
        return mob == null ? NONE : of(mob);
    }

    /** Whether an object looks like this mob, or like one of its kind. */
    static boolean isMob(Entity entity, String mob) {
        ModelRenderer look = entity.get(ModelRenderer.class);
        String is = look == null || look.model == null ? null : MobFiles.mob(look.model);
        return is != null && (mob.equals(is) || mob.equals(Mobs.kind(is)));
    }

    /** What does nothing to it. As in Minecraft, poison does not hurt the dead nor spiders. */
    boolean stands(Status status) {
        return switch (status) {
            case POISON -> undead || arthropod;
            case FIRE -> fireproof;
            case WITHER -> witherproof;
            case REGENERATION -> undead;
            default -> false;
        };
    }
}
