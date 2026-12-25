package dev.deritu.blockgine.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import org.joml.Vector3f;

/** A part of {@link SelfTest} that goes through something in steps, as a player with a mouse. Without Minecraft a test goes through the same ones. */
abstract class Tour {
    static final int LEFT = 0, RIGHT = 1;
    final BuildingTour.Hands hands;

    Tour(BuildingTour.Hands hands) {
        this.hands = hands;
    }

    /** One step, once what the last one did has been drawn. The editor must be open. Returns false when there is nothing more to do. */
    abstract boolean next();

    void press(String label) {
        Vector3f at = hands.app().editor().find(label);
        hands.move(at.x, at.y);
        click(LEFT);
    }

    boolean there(String label) {
        try {
            return hands.app().editor().find(label) != null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    void click(int button) {
        hands.button(button, true);
        hands.button(button, false);
    }

    void key(int key) {
        key(key, 0);
    }

    void key(int key, int modifiers) {
        hands.key(key, modifiers, true);
        hands.key(key, modifiers, false);
    }

    /** Takes the pointer to a place of the scene. */
    void point(float x, float y, float z) {
        Vector3f on = hands.app().editor().camera().project(new Vector3f(x, y, z), hands.width(), hands.height());
        hands.move(on.x, on.y);
    }

    /** Writes in a box in the place of what it had. */
    void write(String label, String text) {
        press(label);
        for (int i = 0; i < 40; i++) key(InputConstants.KEY_BACKSPACE);
        hands.type(text);
        key(InputConstants.KEY_RETURN);
    }
}
