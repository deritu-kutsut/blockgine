package dev.deritu.examples.gemrush;

import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.game.GameView;
import dev.deritu.blockgine.game.PluginGame;
import dev.deritu.blockgine.net.NetGame;
import dev.deritu.blockgine.plugin.Plugin;
import dev.deritu.blockgine.plugin.PluginContext;
import java.util.Random;

/** Where the engine enters: one plugin with one game. */
public final class GemRushPlugin implements Plugin, PluginGame {
    @Override
    public void enable(PluginContext context) {
        context.addGame("arena", "Gem Rush", this);
    }

    @Override
    public NetGame rules(Files files) {
        return new Rules(files.saves(), new Random());
    }

    @Override
    public GameView view(Files files, AudioOutput audio) {
        return new ArenaView(files, audio);
    }
}
