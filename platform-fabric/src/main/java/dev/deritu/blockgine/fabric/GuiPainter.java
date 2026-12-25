package dev.deritu.blockgine.fabric;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.GuiSprites;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import org.joml.Matrix3x2f;

/** Draws engine interfaces with Minecraft's GUI. It expects the pose to be in screen pixels. */
final class GuiPainter implements UiPainter {
    private final GuiGraphicsExtractor graphics;
    private final Font font;
    private final Images images;
    private final GuiSprites sprites;
    private final Runnable blur;
    private final Ready ready;
    private int unit;
    private boolean shadow = true, blurred;

    /** Gives the image with a name, or null while it is not there. {@code size} is how many pixels high it will be, for those that are made to measure. */
    interface Images {
        /** What the name of an item begins with. Its number or its name comes after, and then {@link #SHINES} if it is enchanted. */
        String ITEM = "item:", SHINES = "*";

        GpuTextureView get(String name, int size);

        /** One of a model, which is drawn as it is. */
        GpuTextureView get(ModelData.Texture texture);

        /** A title made of a block, with a pixel for each one of Minecraft and at most this size. Null when it cannot be written so. */
        GpuTextureView letters(String text, String block, int width, int height);
    }

    /** What is the same in every frame: letters in the order in which they are read, and names of files. One serves until the resource packs change. */
    static final class Ready {
        private static final int MOST = 1000;

        private record Line(FormattedCharSequence letters, int width) {}

        private final Map<String, Line> plain = new HashMap<>(), bold = new HashMap<>();
        private final Map<String, Identifier> names = new HashMap<>();

        private Line line(Font font, String text, boolean isBold) {
            Map<String, Line> lines = isBold ? bold : plain;
            Line line = lines.get(text);
            if (line != null) return line;
            // Some texts change all the time, such as a clock.
            if (lines.size() >= MOST) lines.clear();
            Component component = isBold ? Component.literal(text).withStyle(ChatFormatting.BOLD) : Component.literal(text);
            line = new Line(component.getVisualOrderText(), font.width(component));
            lines.put(text, line);
            return line;
        }

        private Identifier name(String path) {
            return names.computeIfAbsent(path, Identifier::withDefaultNamespace);
        }
    }

    /** {@code unit} is how many pixels of the screen each one of Minecraft takes. {@code blur} is called at most once. */
    GuiPainter(GuiGraphicsExtractor graphics, Font font, Images images, GuiSprites sprites, Ready ready, int unit, Runnable blur) {
        this.ready = ready;
        this.graphics = graphics;
        this.font = font;
        this.images = images;
        this.sprites = sprites;
        this.unit = unit;
        this.blur = blur;
    }

    @Override
    public void pixel(int size) {
        unit = size;
    }

    @Override
    public void shadow(boolean on) {
        shadow = on;
    }

    @Override
    public void clip(float x, float y, float width, float height) {
        graphics.enableScissor(Math.round(x), Math.round(y), Math.round(x + width), Math.round(y + height));
    }

    @Override
    public void unclip() {
        graphics.disableScissor();
    }

    @Override
    public void scaled(float x, float y, float scale, Runnable drawing) {
        int before = unit;
        boolean was = blurred;
        // It would blur all that is around too.
        blurred = true;
        graphics.pose().pushMatrix();
        try {
            graphics.pose().translate(x, y);
            graphics.pose().scale(scale, scale);
            drawing.run();
        } finally {
            graphics.pose().popMatrix();
            unit = before;
            blurred = was;
        }
    }

    @Override
    public void gradient(float x, float y, float width, float height, int top, int bottom) {
        graphics.fillGradient(Math.round(x), Math.round(y), Math.round(x + width), Math.round(y + height), top, bottom);
    }

    @Override
    public void blur() {
        if (!blurred) blur.run();
        blurred = true;
    }

    private void fill(float x0, float y0, float x1, float y1, int color) {
        int left = Math.round(x0), top = Math.round(y0), right = Math.round(x1), bottom = Math.round(y1);
        if (right > left && bottom > top) graphics.fill(left, top, right, bottom, color);
    }

    @Override
    public void rect(float x, float y, float width, float height, float radius, int color) {
        if (color >>> 24 == 0) return;
        int r = Math.round(radius);
        fill(x, y + r, x + width, y + height - r, color);
        // The corners are drawn row by row.
        for (int row = 0; row < r; row++) {
            float up = r - row - 0.5f, inset = r - (float) Math.sqrt(r * r - up * up);
            fill(x + inset, y + row, x + width - inset, y + row + 1, color);
            fill(x + inset, y + height - row - 1, x + width - inset, y + height - row, color);
        }
    }

    @Override
    public void ellipse(float x, float y, float width, float height, int color) {
        if (color >>> 24 == 0) return;
        int step = Math.max(1, Math.round(height / 240));
        for (int row = 0; row < height; row += step) {
            float t = (row + step / 2f) / height * 2 - 1, half = (float) Math.sqrt(Math.max(0, 1 - t * t)) * width / 2;
            fill(x + width / 2 - half, y + row, x + width / 2 + half, y + Math.min(height, row + step), color);
        }
    }

    /** The font is made of pixels, so it only looks right in whole steps. */
    private static int scale(float size) {
        return Math.max(1, Math.round(size / 10));
    }

    @Override
    public float textWidth(String text, float size, boolean bold) {
        return ready.line(font, text, bold).width * scale(size);
    }

    @Override
    public void text(String text, float x, float y, float width, float height, float size, int color, boolean bold, int align, int valign) {
        if (text.isEmpty() || color >>> 24 == 0) return;
        Ready.Line line = ready.line(font, text, bold);
        int scale = scale(size), natural = line.width;
        // The large ones become smaller, but never smaller than the rest.
        while (scale > unit && natural * scale > width + 1) scale--;
        float extra = natural * scale - width, top = y + (height - 8 * scale) * valign / 2, left = x - extra * align / 2;
        // What still does not fit comes and goes, as in the buttons of Minecraft. A few pixels more are read better in their place.
        boolean moves = extra > 4 * scale;
        if (moves) {
            double seconds = Util.getMillis() / 1000.0, period = Math.max(extra / scale * 0.5, 3);
            left = x - (float) (Math.sin(Math.PI / 2 * Math.cos(Math.PI * 2 * seconds / period)) / 2 + 0.5) * extra;
            clip(x, top - scale, width, 10 * scale);
        }
        graphics.pose().pushMatrix();
        graphics.pose().translate(Math.round(left), Math.round(top));
        graphics.pose().scale(scale, scale);
        graphics.text(font, line.letters, 0, 0, color, shadow && (color & 0xFFFFFF) != (GuiColors.LABEL & 0xFFFFFF));
        graphics.pose().popMatrix();
        if (moves) unclip();
    }

    @Override
    public void splash(String text, float x, float y, float size) {
        Ready.Line line = ready.line(font, text, false);
        float beat = (1.8f - Math.abs((float) Math.sin(Util.getMillis() % 1000 / 1000f * Math.PI * 2) * 0.1f)) * 100 / (line.width + 32);
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().rotate(-0.34906584f);
        graphics.pose().scale(beat * size / 10, beat * size / 10);
        graphics.text(font, line.letters, -line.width / 2, -4, GuiColors.YELLOW, true);
        graphics.pose().popMatrix();
    }

    @Override
    public boolean letters(String text, String block, float x, float y, float width, float height) {
        GpuTextureView view = images.letters(text, block, (int) (width / unit), (int) (height / unit));
        if (view == null) return false;
        int wide = view.getWidth(0) * unit, high = view.getHeight(0) * unit, left = Math.round(x + (width - wide) / 2), top = Math.round(y + (height - high) / 2);
        graphics.blit(view, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST), left, top, left + wide, top + high, 0, 1, 0, 1);
        return true;
    }

    @Override
    public void model(List<Triangle> triangles, float x, float y, float width, float height) {
        Matrix3x2f pose = new Matrix3x2f(graphics.pose());
        clip(x, y, width, height);
        ScreenRectangle scissor = graphics.scissorStack.peek();
        // One element for each stretch with the same picture, from the back to the front.
        for (int from = 0, to; from < triangles.size(); from = to) {
            ModelData.Texture picture = triangles.get(from).picture();
            for (to = from; to < triangles.size() && triangles.get(to).picture() == picture; to++);
            TextureSetup texture = TextureSetup.singleTexture(images.get(picture), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            graphics.guiRenderState.addGuiElement(new Model(triangles.subList(from, to), texture, pose, scissor, scissor));
        }
        unclip();
    }

    private record Model(List<Triangle> triangles, TextureSetup textureSetup, Matrix3x2f pose, ScreenRectangle scissorArea, ScreenRectangle bounds) implements GuiElementRenderState {
        @Override
        public GuiPipeline pipeline() {
            return GuiPipeline.TEXTURED;
        }

        @Override
        public void buildVertices(VertexConsumer out) {
            // Minecraft wants four corners, so the last one is there twice.
            for (Triangle t : triangles) for (int corner : new int[] {0, 1, 2, 2}) {
                float[] c = t.corners();
                out.addVertexWith2DPose(pose, c[corner * 4], c[corner * 4 + 1]).setUv(c[corner * 4 + 2], c[corner * 4 + 3]).setColor(t.tint());
            }
        }
    }

    @Override
    public void lines(List<Line> lines, float x, float y, float width, float height) {
        Matrix3x2f pose = new Matrix3x2f(graphics.pose());
        ScreenRectangle area = new ScreenRectangle(Math.round(x), Math.round(y), Math.round(width), Math.round(height)).transformMaxBounds(pose), scissor = graphics.scissorStack.peek();
        graphics.guiRenderState.addGuiElement(new Lines(lines, pose, scissor, scissor == null ? area : scissor.intersection(area)));
    }

    private record Lines(List<Line> lines, Matrix3x2f pose, ScreenRectangle scissorArea, ScreenRectangle bounds) implements GuiElementRenderState {
        @Override
        public GuiPipeline pipeline() {
            return GuiPipeline.DEFAULT;
        }

        @Override
        public TextureSetup textureSetup() {
            return TextureSetup.noTexture();
        }

        @Override
        public void buildVertices(VertexConsumer out) {
            for (Line line : lines) {
                float dx = line.toX() - line.fromX(), dy = line.toY() - line.fromY(), length = (float) Math.hypot(dx, dy);
                if (length == 0) continue;
                float nx = -dy / length * line.thick() / 2, ny = dx / length * line.thick() / 2;
                out.addVertexWith2DPose(pose, line.fromX() - nx, line.fromY() - ny).setColor(line.color());
                out.addVertexWith2DPose(pose, line.fromX() + nx, line.fromY() + ny).setColor(line.color());
                out.addVertexWith2DPose(pose, line.toX() + nx, line.toY() + ny).setColor(line.color());
                out.addVertexWith2DPose(pose, line.toX() - nx, line.toY() - ny).setColor(line.color());
            }
        }
    }

    @Override
    public boolean has(String image) {
        return sprites.shape(image) != null;
    }

    @Override
    public void part(String image, float x, float y, float width, float height, float part, int tint) {
        GuiSprites.Shape shape = sprites.shape(image);
        float left = x, wide = width;
        if (shape != null) {
            GuiSprites.Fit fit = GuiSprites.fit(shape, x, y, width, height, unit);
            left = fit.x();
            wide = fit.width();
        }
        // It ends where a pixel of the picture does.
        graphics.enableScissor(Math.round(left), Math.round(y), Math.round(left + Math.max(unit, Math.round(wide * part / unit) * unit)), Math.round(y + height));
        image(image, x, y, width, height, tint);
        graphics.disableScissor();
    }

    /** Minecraft draws its own pictures, with their edges, in its own pixels. */
    private void sprite(String name, GuiSprites.Shape shape, float x, float y, float width, float height, int tint) {
        GuiSprites.Fit fit = GuiSprites.fit(shape, x, y, width, height, unit);
        if (fit.width() < 1 || fit.height() < 1) return;
        String path = name.substring(GuiSprites.GUI.length());
        boolean fixed = shape.kind() == GuiSprites.Kind.FIXED;
        int wide = fixed ? fit.width() : Math.round(fit.width() / fit.scale()), high = fixed ? fit.height() : Math.round(fit.height() / fit.scale());
        graphics.pose().pushMatrix();
        graphics.pose().translate(fit.x(), fit.y());
        if (!fixed) graphics.pose().scale(fit.scale(), fit.scale());
        Identifier file = ready.name(GuiSprites.file(shape.kind() == GuiSprites.Kind.WINDOW ? GuiSprites.CHEST : path));
        if (shape.kind() == GuiSprites.Kind.WINDOW) {
            for (GuiSprites.Piece p : GuiSprites.window(wide, high)) graphics.blit(GuiPipeline.TEXTURED, file, p.x(), p.y(), p.u(), p.v(), p.width(), p.height(), p.fromWidth(), p.fromHeight(), 256, 256, tint);
        } else if (shape.sprite()) graphics.blitSprite(GuiPipeline.TEXTURED, ready.name(path), 0, 0, wide, high, tint);
        else graphics.blit(GuiPipeline.TEXTURED, file, 0, 0, 0, 0, wide, high, fixed ? wide : shape.width(), fixed ? high : shape.height(), tint);
        graphics.pose().popMatrix();
    }

    @Override
    public void image(String image, float x, float y, float width, float height, int tint) {
        if (image.startsWith(GuiSprites.GUI)) {
            GuiSprites.Shape shape = sprites.shape(image);
            if (shape != null) sprite(image, shape, x, y, width, height, tint);
            return;
        }
        boolean item = image.startsWith(Images.ITEM);
        int left = Math.round(x), top = Math.round(y), size = Math.round(Math.min(width, height));
        GpuTextureView view = images.get(image, size);
        if (view == null) return;
        // Items are drawn pixel by pixel, in the middle of their box.
        if (item) graphics.blit(view, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST), left + (Math.round(width) - size) / 2, top + (Math.round(height) - size) / 2,
                left + (Math.round(width) - size) / 2 + size, top + (Math.round(height) - size) / 2 + size, 0, 1, 0, 1);
        else graphics.blit(view, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR), left, top, Math.round(x + width), Math.round(y + height), 0, 1, 0, 1);
    }
}
