package dev.deritu.blockgine.game;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.minecraft.ParticleSheet;
import dev.deritu.blockgine.net.NetGame;
import dev.deritu.blockgine.render.Particles;

/**
 * A whole game that a plugin brings, with rules of its own. The engine gives it the network, the clock, the window and the
 * way out. {@link #rules} and {@link #view} may be in different computers, so they only share what the network carries.
 * A number {@code won} above 0 in {@link NetGame#stats} says that this player has won: it ends the match for the plugins that
 * listen to {@link dev.deritu.blockgine.plugin.MatchEnded}.
 */
public interface PluginGame {
    /**
     * What a match may use. {@code assets} reads the files in the {@code assets} folder of the jar as {@code <plugin id>:<path>},
     * and {@code saves} is a folder of this plugin alone, on this computer.
     */
    record Files(AssetDatabase assets, SaveStore saves) {
        /**
         * Particles with the pictures of Minecraft, for the kinds of {@link Particles.Kind}. It reads many small files, so ask once, when the
         * view is made. Without Minecraft they are plain sparks.
         */
        public Particles particles() {
            Particles particles = new Particles();
            particles.sheet = ParticleSheet.read(assets.extensions().minecraft);
            return particles;
        }
    }

    /** What the server runs. A new one for each match. */
    NetGame rules(Files files);

    /**
     * What one player sees and does. A new one for each match, made when the player is already in it, and another when the player chooses other
     * resource packs in the middle. It is called in a thread of its own, so read every model here and nothing will stop later. The rest of the
     * view is always called in the thread of the screen.
     */
    GameView view(Files files, AudioOutput audio);
}
