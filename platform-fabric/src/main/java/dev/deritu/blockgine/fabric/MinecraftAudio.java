package dev.deritu.blockgine.fabric;

import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.audio.Voices;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;

/**
 * Gives each sound name of the demo one that the player already has in Minecraft, so no audio file is shipped. The volumes go through the
 * sliders of Minecraft: each sound belongs to the same one as there.
 */
final class MinecraftAudio implements AudioOutput {
    record Sound(String id, float volume, float pitch) {}

    static final Map<String, Sound> SOUNDS = new HashMap<>();

    static {
        add("swing", "entity.player.attack.weak", 0.7f, 1);
        add("sweep", "entity.player.attack.sweep", 0.7f, 1);
        add("fist", "entity.player.attack.nodamage", 0.7f, 1);
        add("mace", "item.mace.smash_air", 0.6f, 1);
        add("spear", "item.spear.attack", 0.8f, 1);
        add("wooden spear", "item.spear_wood.attack", 0.8f, 1);
        add("spin", "entity.player.attack.sweep", 0.9f, 0.7f);
        add("leap", "entity.goat.long_jump", 0.8f, 0.9f);
        add("landed", "item.mace.smash_ground", 0.9f, 0.9f);
        add("cry", "item.goat_horn.sound.0", 0.5f, 1.2f);
        add("retreat", "entity.breeze.jump", 0.7f, 1.2f);
        add("blink", "entity.enderman.teleport", 0.6f, 1.2f);
        add("bash", "item.shield.block", 0.9f, 0.7f);
        add("stand", "entity.iron_golem.repair", 0.8f, 0.8f);
        add("dodge", "entity.player.attack.nodamage", 0.6f, 0.7f);
        add("upgrade", "block.enchantment_table.use", 0.9f, 1);
        add("level", "entity.player.levelup", 0.5f, 1);
        add("refuse", "block.dispenser.fail", 0.5f, 1.2f);
        add("mark", "block.note_block.bell", 0.8f, 1.2f);
        add("raised", "block.beacon.activate", 0.7f, 1.4f);
        add("no", "entity.villager.no", 0.7f, 1);
        add("hit", "entity.player.attack.strong", 0.8f, 1);
        add("crit", "entity.player.attack.crit", 0.8f, 1);
        add("knock", "entity.player.attack.knockback", 0.5f, 1);
        add("mace hit", "item.mace.smash_ground", 0.8f, 1);
        add("mace crush", "item.mace.smash_ground_heavy", 0.8f, 1);
        add("spear hit", "item.spear.hit", 0.8f, 1);
        add("wooden spear hit", "item.spear_wood.hit", 0.8f, 1);
        add("trident hit", "item.trident.hit", 0.8f, 1);
        add("trident land", "item.trident.hit_ground", 0.7f, 1);
        add("burn", "entity.generic.burn", 0.3f, 1.2f);
        add("hurt", "entity.player.hurt", 0.7f, 1);
        add("heart", "entity.warden.heartbeat", 0.6f, 1);
        add("fallen", "entity.player.death", 0.8f, 0.8f);
        add("death", "entity.generic.death", 0.8f, 0.9f);
        add("cast", "entity.illusioner.cast_spell", 0.6f, 1.3f);
        add("shoot", "entity.arrow.shoot", 0.8f, 1);
        add("crossbow", "item.crossbow.shoot", 0.8f, 1);
        add("load", "item.crossbow.loading_start", 0.5f, 1);
        add("loading", "item.crossbow.loading_middle", 0.5f, 1);
        add("loaded", "item.crossbow.loading_end", 0.6f, 1);
        add("land", "entity.arrow.hit", 0.5f, 1);
        add("throw", "entity.snowball.throw", 0.5f, 0.5f);
        add("fuse", "entity.tnt.primed", 0.8f, 1);
        add("rocket", "entity.firework_rocket.launch", 0.8f, 1);
        add("ignite", "item.firecharge.use", 0.7f, 1);
        add("flint", "item.flintandsteel.use", 0.8f, 1);
        add("pour", "item.bucket.empty", 0.8f, 1);
        add("pour lava", "item.bucket.empty_lava", 0.8f, 1);
        add("pour snow", "item.bucket.empty_powder_snow", 0.8f, 1);
        add("eat", "entity.generic.eat", 0.6f, 1);
        add("burp", "entity.player.burp", 0.4f, 1);
        add("pick", "entity.item.pickup", 0.3f, 1.8f);
        add("block", "item.shield.block", 0.9f, 1);
        add("totem", "item.totem.use", 0.8f, 1);
        add("burst", "entity.generic.explode", 0.8f, 0.8f);
        add("shatter", "entity.splash_potion.break", 0.9f, 1);
        add("gust", "entity.wind_charge.wind_burst", 0.8f, 1);
        add("firework", "entity.firework_rocket.blast", 0.9f, 1);
        add("dragon", "entity.dragon_fireball.explode", 0.7f, 1);
        add("anvil", "block.anvil.land", 0.4f, 1);
        add("sell", "entity.villager.trade", 0.7f, 1);
        add("fizzle", "block.amethyst_block.break", 0.6f, 1.2f);
        add("slam_warning", "block.respawn_anchor.charge", 0.8f, 0.6f);
        add("slam", "item.mace.smash_ground_heavy", 1, 0.8f);
        add("sonic_warning", "entity.warden.sonic_charge", 1, 1.4f);
        add("sonic", "entity.warden.sonic_boom", 1, 1);
        add("beam_warning", "entity.guardian.attack", 1, 1.3f);
        add("beam", "block.conduit.attack.target", 1, 0.8f);
        add("charge_warning", "entity.ravager.roar", 0.8f, 1.2f);
        add("charge", "entity.ravager.attack", 1, 0.8f);
        add("crash", "entity.ravager.stunned", 0.9f, 1);
        add("fangs_warning", "entity.evoker.prepare_attack", 0.9f, 1.2f);
        add("fangs_call", "entity.evoker.cast_spell", 0.9f, 1);
        add("fangs", "entity.evoker_fangs.attack", 0.6f, 1);
        add("volley_warning", "entity.wither.ambient", 0.8f, 1.2f);
        add("breath_warning", "entity.ender_dragon.growl", 0.7f, 1.2f);
        add("breath_call", "entity.ender_dragon.shoot", 0.8f, 1);
        add("breath", "entity.dragon_fireball.explode", 0.7f, 0.9f);
        add("darkness_warning", "entity.warden.listening_angry", 1, 1);
        add("darkness", "block.sculk_shrieker.shriek", 0.9f, 0.9f);
        add("summon", "entity.evoker.prepare_summon", 0.8f, 1);
        add("trigger", "block.tripwire.click_on", 0.4f, 0.8f);
        add("mover", "block.piston.extend", 0.5f, 0.7f);
        add("bars", "block.iron_trapdoor.open", 0.9f, 0.8f);
        add("teleport", "entity.player.teleport", 0.6f, 1);
        add("message", "ui.toast.in", 0.7f, 1);
        add("coin", "entity.experience_orb.pickup", 0.3f, 1);
        add("potion", "entity.item.pickup", 0.4f, 1.5f);
        add("taken", "entity.item.pickup", 0.5f, 1.2f);
        add("drink", "entity.generic.drink", 0.6f, 1);
        add("trade", "entity.villager.yes", 0.7f, 1);
        add("trade open", "entity.villager.trade", 0.7f, 1);
        add("enchant", "block.enchantment_table.use", 0.8f, 1);
        add("thorns", "enchant.thorns.hit", 0.6f, 1);
        add("crystal", "block.amethyst_block.resonate", 1, 0.8f);
        add("beacon", "block.beacon.activate", 0.8f, 1);
        add("victory", "ui.toast.challenge_complete", 0.9f, 1);
        add("respawn", "block.respawn_anchor.set_spawn", 0.8f, 1);
        add("small fall", "entity.player.small_fall", 0.4f, 1);
        add("rain", "weather.rain", 1, 1);
        add("rain above", "weather.rain.above", 1, 1);
        add("thunder", "entity.lightning_bolt.thunder", 1, 1);
        add("lightning", "entity.lightning_bolt.impact", 1, 1);
        add("cave", "ambient.cave", 0.6f, 1);
        add("splash in", "entity.player.splash", 0.4f, 1);
        add("plunge", "entity.player.splash.high_speed", 0.5f, 1);
        add("swim", "entity.player.swim", 0.3f, 1);
        add("drown", "entity.player.hurt_drown", 0.7f, 1);
        add("extinguish", "entity.generic.extinguish_fire", 0.6f, 1.2f);
        add("sizzle", "block.lava.extinguish", 0.5f, 1);
        add("lava", "block.lava.pop", 0.4f, 1);
        add("stream", "block.water.ambient", 0.5f, 1);
        add("wind", "entity.breeze.idle_air", 0.25f, 0.8f);
        add("pad", "entity.breeze.jump", 0.6f, 1.1f);
        add("crackle", "block.campfire.crackle", 0.5f, 1);
        add("soul fire", "block.fire.ambient", 0.4f, 0.7f);
        add("souls", "particle.soul_escape", 0.6f, 1);
        add("chime", "block.amethyst_block.chime", 0.6f, 1);
        add("click", "ui.button.click", 0.25f, 1);
        add("page", "item.book.page_turn", 0.6f, 1);
        add("bag open", "item.bundle.remove_one", 0.6f, 1);
        add("bag close", "item.bundle.insert", 0.6f, 1);
        add("toast in", "ui.toast.in", 0.7f, 1);
        add("toast out", "ui.toast.out", 0.7f, 1);
        // Mobs that attack without a sound of their own in Minecraft, or with another name for it.
        add("zombie.attack", "entity.zombie.ambient", 0.7f, 1.25f);
        add("wither_skeleton.attack", "entity.wither_skeleton.ambient", 0.7f, 1.2f);
        add("evoker.attack", "entity.evoker.prepare_attack", 0.6f, 1.2f);
        add("evoker.shoot", "entity.evoker.cast_spell", 0.7f, 1.2f);
        add("illusioner.shoot", "entity.illusioner.cast_spell", 0.7f, 1.2f);
        add("witch.shoot", "entity.witch.throw", 0.8f, 1);
        add("pillager.shoot", "item.crossbow.shoot", 0.8f, 1);
        for (String archer : new String[] {"stray", "bogged", "parched"}) add(archer + ".shoot", "entity.skeleton.shoot", 0.8f, 1);
    }

    private static void add(String name, String id, float volume, float pitch) {
        SOUNDS.put(name, new Sound(id, volume, pitch));
    }

    /** How many are heard at once, how many of them may be the same, and how many of those that last long. */
    private static final int MOST = 32, ALIKE = 4, LONG = 1;

    private final ThingSounds things = new ThingSounds();
    private final Voices<SoundInstance> voices = new Voices<>(MOST, sound -> Minecraft.getInstance().getSoundManager().isActive(sound));

    @Override
    public void play(String name, float volume, float pitch, float pan) {
        ThingSounds.Sound thing = things.of(name);
        if (thing != null) {
            play(thing.id(), thing.volume() * volume, thing.pitch() * pitch, pan);
            return;
        }
        Sound sound = SOUNDS.get(name);
        if (sound == null) {
            // A level may ask for any sound of Minecraft. What does not exist is not heard.
            Identifier id = name.contains(":") ? Identifier.tryParse(name) : null;
            if (id != null) play(id, volume, pitch, pan);
            else if (name.contains(".")) mob(name, volume, pitch, pan);
            return;
        }
        play(Identifier.withDefaultNamespace(sound.id), sound.volume * volume, sound.pitch * pitch, pan);
    }

    /** What a mob says, such as {@code zombie.hurt}. Not all of them have every sound. */
    private void mob(String name, float volume, float pitch, float pan) {
        Identifier id = Identifier.tryBuild("minecraft", "entity." + name);
        if (id != null && BuiltInRegistries.SOUND_EVENT.containsKey(id)) play(id, volume * 0.7f, pitch, pan);
        else if (name.endsWith(".shoot")) play("cast", volume, pitch, pan);
        else if (name.endsWith(".death")) play("death", volume, pitch, pan);
    }

    private void play(Identifier id, float volume, float pitch, float pan) {
        SoundSource source = source(id);
        // The interface always answers, and is not part of a match.
        boolean ui = source == SoundSource.UI;
        if (!ui && !voices.room(id.toString(), source == SoundSource.AMBIENT || source == SoundSource.RECORDS || source == SoundSource.MUSIC ? LONG : ALIKE)) return;
        float variation = ui ? 1 : 0.95f + (float) Math.random() * 0.1f;
        // A position next to the listener places the sound left or right.
        SoundInstance sound = new SimpleSoundInstance(id, source, volume, pitch * variation, SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.NONE, pan * 1.5, 0, -1, true);
        Minecraft.getInstance().getSoundManager().play(sound);
        if (!ui) voices.add(id.toString(), sound);
    }

    /** The slider of the options that it obeys, from what its name says. */
    static SoundSource source(Identifier id) {
        String[] name = id.getPath().split("\\.");
        if (name[0].equals("weather") || id.getPath().startsWith("entity.lightning_bolt.")) return SoundSource.WEATHER;
        return switch (name[0]) {
            case "ui" -> SoundSource.UI;
            case "block" -> SoundSource.BLOCKS;
            case "ambient" -> SoundSource.AMBIENT;
            case "music" -> SoundSource.MUSIC;
            case "music_disc" -> SoundSource.RECORDS;
            case "entity" -> name.length > 1 && BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.tryBuild(id.getNamespace(), name[1])).filter(type -> !type.getCategory().isFriendly()).isPresent() ? SoundSource.HOSTILE : SoundSource.PLAYERS;
            default -> SoundSource.PLAYERS;
        };
    }

    @Override
    public void stop() {
        voices.stop(Minecraft.getInstance().getSoundManager()::stop);
    }
}
