package dev.deritu.crystaldepths;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.deritu.blockgine.minecraft.Glint;
import dev.deritu.blockgine.minecraft.ItemModels;
import dev.deritu.blockgine.minecraft.MinecraftFiles;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.GuiSprites;
import dev.deritu.blockgine.ui.UiPainter;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/** Draws the interface into a picture with the files of the real Minecraft, its font too, by the rules of the painter of the platform. */
final class MinecraftPainter implements UiPainter {
    /** Read from the jar of Minecraft. Nothing of them is kept here. */
    static final MinecraftFiles FILES = path -> {
        try (InputStream in = MinecraftPainter.class.getResourceAsStream("/assets/minecraft/" + path)) {
            return in == null ? null : in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    };

    private record Glyph(BufferedImage sheet, int x, int y, int width, int height, int up, int advance) {}

    private static final GuiSprites SPRITES = new GuiSprites(FILES);
    private static final Map<String, BufferedImage> PICTURES = new HashMap<>();
    private static final Map<byte[], BufferedImage> MODELS = new java.util.IdentityHashMap<>();
    private static final Map<Integer, Glyph> FONT = font();
    private static final ItemModels ITEMS = new ItemModels(FILES);
    private static final Glint GLINT = new Glint(FILES);

    final BufferedImage out;
    /** The texts that had to be smaller than asked, with how much of their size was left. */
    final Map<String, Float> squeezed = new HashMap<>();
    /** The texts that somebody cut before or that were too wide, except inside of a {@link #clip}. */
    final java.util.Set<String> tight = new java.util.TreeSet<>();
    /** The pictures that Minecraft does not have. */
    final List<String> missing = new ArrayList<>();
    private final Graphics2D g;
    private int unit;
    /** What was cut before the last cuts, as Minecraft keeps them. */
    private final java.util.ArrayDeque<java.util.Optional<Shape>> cuts = new java.util.ArrayDeque<>();

    MinecraftPainter(int width, int height) {
        out = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        unit = GuiSprites.unit(width, height);
        // What the title of Minecraft has behind it.
        BufferedImage behind = picture("textures/gui/title/background/panorama_0.png");
        int high = Math.max(1, behind.getWidth() * height / width);
        g.drawImage(behind, 0, 0, width, height, 0, (behind.getHeight() - high) / 2, behind.getWidth(), (behind.getHeight() + high) / 2, null);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
    }

    static BufferedImage read(byte[] png) {
        try {
            // Some are grey or have a palette, which the canvas would brighten.
            BufferedImage read = ImageIO.read(new ByteArrayInputStream(png)), plain = new BufferedImage(read.getWidth(), read.getHeight(), BufferedImage.TYPE_INT_ARGB);
            boolean grey = read.getRaster().getNumBands() < 3 && !(read.getColorModel() instanceof java.awt.image.IndexColorModel);
            for (int y = 0; y < read.getHeight(); y++) {
                for (int x = 0; x < read.getWidth(); x++) {
                    int value = grey ? read.getRaster().getSample(x, y, 0) : 0;
                    int alpha = !grey ? 0 : read.getRaster().getNumBands() == 1 ? 255 : read.getRaster().getSample(x, y, 1);
                    plain.setRGB(x, y, grey ? alpha << 24 | value * 0x010101 : read.getRGB(x, y));
                }
            }
            return plain;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static BufferedImage picture(String path) {
        return PICTURES.computeIfAbsent(path, p -> read(FILES.read(p)));
    }

    private static Map<Integer, Glyph> font() {
        Map<Integer, Glyph> glyphs = new HashMap<>();
        for (JsonElement each : JsonParser.parseString(new String(FILES.read("font/include/default.json"), StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("providers")) {
            JsonObject provider = each.getAsJsonObject();
            BufferedImage sheet = picture("textures/" + provider.get("file").getAsString().replace("minecraft:", ""));
            List<int[]> rows = provider.getAsJsonArray("chars").asList().stream().map(row -> row.getAsString().codePoints().toArray()).toList();
            int high = sheet.getHeight() / rows.size();
            for (int row = 0; row < rows.size(); row++) {
                int wide = sheet.getWidth() / rows.get(row).length;
                for (int column = 0; column < rows.get(row).length; column++) {
                    int right = wide - 1;
                    while (right >= 0 && empty(sheet, column * wide + right, row * high, high)) right--;
                    glyphs.putIfAbsent(rows.get(row)[column], new Glyph(sheet, column * wide, row * high, right + 1, high, provider.get("ascent").getAsInt(), right + 2));
                }
            }
        }
        glyphs.put((int) ' ', new Glyph(null, 0, 0, 0, 0, 0, 4));
        return glyphs;
    }

    private static boolean empty(BufferedImage sheet, int x, int y, int high) {
        for (int i = 0; i < high; i++) if (sheet.getRGB(x, y + i) >>> 24 != 0) return false;
        return true;
    }

    private static int width(String text) {
        // The letters that only the large font of Minecraft has are eight pixels wide in it.
        return text.codePoints().map(c -> FONT.containsKey(c) ? FONT.get(c).advance : 9).sum();
    }

    private static float scale(float size) {
        return Math.max(1, Math.round(size / 10 * 2) / 2f);
    }

    void save(java.nio.file.Path file) throws IOException {
        java.nio.file.Files.createDirectories(file.getParent());
        ImageIO.write(out, "png", file.toFile());
    }

    @Override
    public void rect(float x, float y, float width, float height, float radius, int color) {
        g.setColor(new Color(color, true));
        int left = Math.round(x), top = Math.round(y);
        g.fillRect(left, top, Math.round(x + width) - left, Math.round(y + height) - top);
    }

    @Override
    public void ellipse(float x, float y, float width, float height, int color) {
        g.setColor(new Color(color, true));
        g.fill(new Ellipse2D.Float(x, y, width, height));
    }

    @Override
    public void lines(List<Line> lines, float x, float y, float width, float height) {
        for (Line line : lines) {
            g.setColor(new Color(line.color(), true));
            g.setStroke(new java.awt.BasicStroke(line.thick(), java.awt.BasicStroke.CAP_BUTT, java.awt.BasicStroke.JOIN_MITER));
            g.draw(new Line2D.Float(line.fromX(), line.fromY(), line.toX(), line.toY()));
        }
    }

    @Override
    public float textWidth(String text, float size, boolean bold) {
        return width(text) * scale(size);
    }

    @Override
    public void text(String text, float x, float y, float width, float height, float size, int color, boolean bold, int align, int valign) {
        if (text.isEmpty() || color >>> 24 == 0) return;
        float scale = scale(size), fits = width / width(text);
        if (cuts.isEmpty() && (fits < scale || text.endsWith("\u2026"))) tight.add(text);
        if (fits < scale) {
            float now = fits < 1 ? fits : (float) Math.floor(fits * 2) / 2;
            squeezed.put(text, now / scale);
            scale = now;
        }
        float left = Math.round(x + (width - width(text) * scale) * align / 2), top = Math.round(y + (height - 8 * scale) * valign / 2);
        if (shadow && (color & 0xFFFFFF) != (GuiColors.LABEL & 0xFFFFFF)) glyphs(text, left + scale, top + scale, scale, color & 0xFF000000 | (color & 0xFCFCFC) >> 2);
        glyphs(text, left, top, scale, color);
    }

    private boolean shadow = true;

    @Override
    public void shadow(boolean on) {
        shadow = on;
    }

    private void glyphs(String text, float x, float y, float scale, int color) {
        g.setColor(new Color(color, true));
        for (int c : text.codePoints().toArray()) {
            Glyph glyph = FONT.get(c);
            if (glyph == null) {
                rect(x, y, 8 * scale, 8 * scale, 0, color);
                x += 9 * scale;
                continue;
            }
            for (int v = 0; v < glyph.height; v++) {
                for (int u = 0; u < glyph.width; u++) {
                    if (glyph.sheet.getRGB(glyph.x + u, glyph.y + v) >>> 24 == 0) continue;
                    int left = Math.round(x + u * scale), top = Math.round(y + (v + 7 - glyph.up) * scale);
                    g.fillRect(left, top, Math.round(x + (u + 1) * scale) - left, Math.round(y + (v + 8 - glyph.up) * scale) - top);
                }
            }
            x += glyph.advance * scale;
        }
    }

    @Override
    public void model(List<Triangle> triangles, float x, float y, float width, float height) {
        for (Triangle triangle : triangles) {
            BufferedImage picture = MODELS.computeIfAbsent(triangle.picture().bytes(), MinecraftPainter::read);
            float[] c = triangle.corners();
            float area = (c[4] - c[0]) * (c[9] - c[1]) - (c[5] - c[1]) * (c[8] - c[0]);
            for (int py = Math.round(y); py < Math.round(y + height); py++) {
                for (int px = Math.round(x); px < Math.round(x + width); px++) {
                    float dx = px + 0.5f - c[0], dy = py + 0.5f - c[1];
                    float a = (dx * (c[9] - c[1]) - dy * (c[8] - c[0])) / area, b = (dy * (c[4] - c[0]) - dx * (c[5] - c[1])) / area;
                    if (a < 0 || b < 0 || a + b > 1) continue;
                    int color = picture.getRGB((int) ((c[2] + a * (c[6] - c[2]) + b * (c[10] - c[2])) * picture.getWidth()), (int) ((c[3] + a * (c[7] - c[3]) + b * (c[11] - c[3])) * picture.getHeight()));
                    if (color >>> 24 > 128) out.setRGB(px, py, color);
                }
            }
        }
    }

    @Override
    public void clip(float x, float y, float width, float height) {
        int left = Math.round(x), top = Math.round(y);
        cuts.push(java.util.Optional.ofNullable(g.getClip()));
        g.clipRect(left, top, Math.round(x + width) - left, Math.round(y + height) - top);
    }

    @Override
    public void unclip() {
        g.setClip(cuts.pop().orElse(null));
    }

    @Override
    public void scaled(float x, float y, float scale, Runnable drawing) {
        java.awt.geom.AffineTransform before = g.getTransform();
        int was = unit;
        g.translate(x, y);
        g.scale(scale, scale);
        drawing.run();
        g.setTransform(before);
        unit = was;
    }

    @Override
    public void pixel(int size) {
        unit = size;
    }

    @Override
    public boolean has(String image) {
        return SPRITES.shape(image) != null;
    }

    @Override
    public void part(String image, float x, float y, float width, float height, float part, int tint) {
        GuiSprites.Fit fit = GuiSprites.fit(SPRITES.shape(image), x, y, width, height, unit);
        Shape old = g.getClip();
        g.clipRect(fit.x(), fit.y(), Math.max(unit, Math.round(fit.width() * part / unit) * unit), fit.height());
        image(image, x, y, width, height, tint);
        g.setClip(old);
    }

    @Override
    public void image(String image, float x, float y, float width, float height, int tint) {
        if (image.startsWith("item:")) {
            boolean shines = image.endsWith("*");
            String item = image.substring(5, image.length() - (shines ? 1 : 0));
            int size = Math.round(Math.min(width, height));
            Ware ware = item.matches("[\\d.]+") ? Ware.read(item) : Ware.of(Goods.of(item));
            if (ware == null) missing.add(image);
            else g.drawImage(PICTURES.computeIfAbsent(image + "@" + size, key -> {
                BufferedImage icon = read(ITEMS.icon(ware.goods().id, size, ware.brew() == null ? 0 : ware.brew().color()));
                if (shines) icon.setRGB(0, 0, size, size, GLINT.over(icon.getRGB(0, 0, size, size, null, 0, size), size, 40_000, 0.5, 0.75), 0, size);
                return icon;
            }), Math.round(x) + (Math.round(width) - size) / 2, Math.round(y) + (Math.round(height) - size) / 2, null);
            return;
        }
        GuiSprites.Shape shape = SPRITES.shape(image);
        if (shape == null) {
            missing.add(image);
            return;
        }
        GuiSprites.Fit fit = GuiSprites.fit(shape, x, y, width, height, unit);
        String name = image.substring(GuiSprites.GUI.length());
        BufferedImage picture = picture(GuiSprites.file(shape.kind() == GuiSprites.Kind.WINDOW ? GuiSprites.CHEST : shape.sprite() ? "sprites/" + name : name));
        float scale = fit.scale();
        int wide = Math.round(fit.width() / scale), high = Math.round(fit.height() / scale);
        g.setComposite(AlphaComposite.SrcOver.derive((tint >>> 24) / 255f));
        switch (shape.kind()) {
            case FIXED -> g.drawImage(picture, fit.x(), fit.y(), fit.width(), fit.height(), null);
            case WINDOW -> {
                for (GuiSprites.Piece p : GuiSprites.window(wide, high)) copy(picture, p.u(), p.v(), p.fromWidth(), p.fromHeight(), fit, p.x(), p.y(), p.width(), p.height());
            }
            case TILED -> tiles(picture, 0, 0, shape.width(), shape.height(), fit, 0, 0, wide, high);
            case SLICED -> {
                int left = Math.min(shape.left(), wide / 2), right = Math.min(shape.right(), wide / 2), top = Math.min(shape.top(), high / 2), bottom = Math.min(shape.bottom(), high / 2);
                int[] fromX = {0, left, shape.width() - right, shape.width()}, fromY = {0, top, shape.height() - bottom, shape.height()}, toX = {0, left, wide - right, wide}, toY = {0, top, high - bottom, high};
                for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) tiles(picture, fromX[i], fromY[j], fromX[i + 1] - fromX[i], fromY[j + 1] - fromY[j], fit, toX[i], toY[j], toX[i + 1] - toX[i], toY[j + 1] - toY[j]);
            }
        }
        g.setComposite(AlphaComposite.SrcOver);
    }

    private void tiles(BufferedImage picture, int u, int v, int fromWidth, int fromHeight, GuiSprites.Fit fit, int x, int y, int width, int height) {
        if (fromWidth < 1 || fromHeight < 1) return;
        for (int i = 0; i < width; i += fromWidth) {
            for (int j = 0; j < height; j += fromHeight) {
                int w = Math.min(fromWidth, width - i), h = Math.min(fromHeight, height - j);
                copy(picture, u, v, w, h, fit, x + i, y + j, w, h);
            }
        }
    }

    private void copy(BufferedImage picture, int u, int v, int fromWidth, int fromHeight, GuiSprites.Fit fit, int x, int y, int width, int height) {
        int scale = (int) fit.scale(), left = fit.x() + x * scale, top = fit.y() + y * scale;
        g.drawImage(picture, left, top, left + width * scale, top + height * scale, u, v, u + fromWidth, v + fromHeight, null);
    }
}
