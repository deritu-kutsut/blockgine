package dev.deritu.crystaldepths;

import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.render.ModelInstance;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.ui.Figure;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.UiPainter;
import org.joml.Matrix4f;

/** The player in the window of the bag, with what it wears and holds, looking at the pointer as in the inventory of Minecraft. */
final class PlayerFigure {
    /** How large a metre is, in pixels of Minecraft, and how tall the player is. */
    private static final float METRE = 33, TALL = 1.8f;

    private final Things things;
    /** How the items of the match are seen, which another match has in another way. */
    private OwnLooks looks;
    private final RenderQueue queue = new RenderQueue();
    private ModelInstance model;
    private Things.Outfit outfit;
    private Look look;

    PlayerFigure(Things things) {
        this.things = things;
        looks = new OwnLooks(things);
    }

    void looks(OwnLooks looks) {
        this.looks = looks;
        look = null;
    }

    void wear(Look now, int player, Things.Skin skin) {
        Things.Outfit wanted = things.outfit(looks.items.shown(now), player, skin);
        if (!wanted.equals(outfit)) {
            BakedMesh mesh = things.hero(wanted);
            if (mesh == null) return;
            model = mesh.vertexCount == 0 ? null : model == null ? DepthsView.hero(mesh) : model.changed(mesh);
            if (model != null) model.animator.play("idle", 0, false);
            outfit = wanted;
            look = null;
        }
        if (model != null && !now.equals(look) && DepthsView.hold(model, now, looks)) look = now;
    }

    void update(float seconds) {
        if (model != null) model.animator.update(seconds);
    }

    /** In a box of the screen. */
    void draw(UiPainter painter, float x, float y, float width, float height, float pixel, float mouseX, float mouseY) {
        painter.rect(x, y, width, height, 0, GuiColors.BLACK);
        if (model == null) return;
        float middle = x + width / 2, eyes = y + height * 0.27f, size = METRE * pixel;
        float turn = (float) Math.atan((mouseX - middle) / (40 * pixel)) * 0.6f, nod = (float) Math.atan((mouseY - eyes) / (40 * pixel)) * 0.35f;
        Matrix4f place = new Matrix4f().translate(middle, y + height / 2, 0).scale(size, -size, size).rotateX(nod).rotateY(turn).translate(0, -TALL / 2, 0);
        queue.clear();
        model.draw(queue, place, GuiColors.WHITE, 0);
        painter.model(Figure.flat(queue), x, y, width, height);
    }
}
