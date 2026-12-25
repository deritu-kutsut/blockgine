package dev.deritu.blockgine.game;

import dev.deritu.blockgine.input.InputMap;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.render.RenderView;
import dev.deritu.blockgine.ui.UiPainter;

/** One match on the screen of one player. */
public interface GameView extends RenderView {
    /**
     * Binds the actions of the game, in the context {@code "game"}. Escape always belongs to the engine. There are
     * {@code key.a} to {@code key.z}, {@code key.0} to {@code key.9}, {@code key.up}, {@code key.down}, {@code key.left},
     * {@code key.right}, {@code key.space}, {@code key.shift}, {@code mouse.left}, {@code mouse.right}, {@code mouse.middle}
     * and {@code mouse.4} onwards. The player may choose others for each action, and use a gamepad: {@link InputMap#label} says which one it is now,
     * and {@link InputMap#title} what the window of the controls calls it.
     */
    void bind(InputMap input);

    /** One tick of what the player does: call {@link GameClient#input} once. The pointer is in pixels of a screen of {@code width} by {@code height}. */
    void input(InputMap input, GameClient client, float pointerX, float pointerY, float width, float height);

    /** Before each picture, even while the player has the menu open: the match goes on. */
    void update(GameClient client, float seconds);

    void event(GameEvent event);

    /** Whatever goes over the picture, in pixels. The images of the plugin are called {@code <plugin id>:<path>}. */
    void drawInterface(UiPainter painter, GameClient client, float width, float height);

    /** Moves the own character without waiting for the server, as in {@link GameClient.Predictor}. Null to wait. */
    default GameClient.Predictor predictor() {
        return null;
    }
}
