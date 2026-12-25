package dev.deritu.blockgine.ui;

import dev.deritu.blockgine.asset.ModelData;
import java.util.List;

/** What a platform must draw. Coordinates are screen pixels and colours are 0xAARRGGBB. */
public interface UiPainter {
    void rect(float x, float y, float width, float height, float radius, int color);

    void ellipse(float x, float y, float width, float height, int color);

    /** Draws one line inside the box. {@code align} and {@code valign}: 0 start, 1 centre, 2 end. It has the shadow of Minecraft, but not with {@link GuiColors#LABEL}. */
    void text(String text, float x, float y, float width, float height, float size, int color, boolean bold, int align, int valign);

    /** A straight line between two points. */
    record Line(float fromX, float fromY, float toX, float toY, float thick, int color) {}

    /** Draws many lines at once. They must be inside the box. */
    void lines(List<Line> lines, float x, float y, float width, float height);

    /**
     * A picture by its name: one of the game, {@code item:diamond_sword} for the icon of an item, with {@code *} at its end if it is enchanted and shines, or {@code gui:widget/button} for one of the
     * interface of Minecraft. Ask {@link #has} before the last ones, or use {@link Skin}, which draws plain rectangles without them.
     */
    void image(String image, float x, float y, float width, float height, int tint);

    /** The same picture in the same place, but only its left part, from 0 to 1. It is for bars. */
    default void part(String image, float x, float y, float width, float height, float part, int tint) {
        image(image, x, y, width * part, height, tint);
    }

    /** Whether there is a picture of the interface of Minecraft with this name. There is none in the tests, without Minecraft. */
    default boolean has(String image) {
        return false;
    }

    /** How many pixels of the screen each one of Minecraft takes in what is drawn from now on. */
    default void pixel(int size) {}

    /** Whether the texts from now on have a shadow. */
    default void shadow(boolean on) {}

    /** From one colour at the top to another at the bottom. */
    default void gradient(float x, float y, float width, float height, int top, int bottom) {
        rect(x, y, width, height, 0, bottom);
    }

    /** Until {@link #unclip}, nothing is seen outside this box. */
    default void clip(float x, float y, float width, float height) {}

    default void unclip() {}

    /** All that {@code drawing} draws, this much larger or smaller and moved to here. Its pixels of Minecraft are its own, and nothing goes out of focus. */
    default void scaled(float x, float y, float scale, Runnable drawing) {
        drawing.run();
    }

    /** What was drawn before goes out of focus, as behind the menus of Minecraft. It only works once in each picture of the screen. */
    default void blur() {}

    /** The yellow text next to the title of Minecraft, turned and beating. The place is its middle. */
    default void splash(String text, float x, float y, float size) {}

    /** A title made of blocks: {@code block} is the name of a picture of {@code textures/block}. Returns false when it cannot be written so. */
    default boolean letters(String text, String block, float x, float y, float width, float height) {
        return false;
    }

    /** A flat piece of a model: the places on the screen of three corners and what they show of the picture, as x, y, u and v in turns. */
    record Triangle(ModelData.Texture picture, float[] corners, int tint) {}

    /** A model already placed on the screen, from the back to the front, inside a box. */
    default void model(List<Triangle> triangles, float x, float y, float width, float height) {}

    /** How wide a line of text is. What does not fit in its box moves from one side to the other, as in the buttons of Minecraft. */
    default float textWidth(String text, float size, boolean bold) {
        return text.length() * size * 0.6f;
    }
}
