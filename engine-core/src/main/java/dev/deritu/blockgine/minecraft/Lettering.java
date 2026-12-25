package dev.deritu.blockgine.minecraft;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.deritu.blockgine.asset.AssetException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Titles as walls of a block, with the letters and the blocks of the running Minecraft. Each pixel of a letter is a square of the block, with
 * light on its upper edge and its side in shadow under it.
 */
public final class Lettering {
    /** The tallest letters without an accent, over the line that they stand on and under it, and the space between two words. */
    private static final int ASCENT = 7, SPACE = 4;
    private static final int LARGEST = 5, TILE = 16;

    private record Glyph(Sprite sheet, int x, int y, int width, int height, int ascent) {
        boolean has(int column, int row) {
            return column >= 0 && row >= 0 && column < width && row < height && Sprite.seen(sheet.pixels[(y + row) * sheet.width + x + column]);
        }
    }

    private final Map<Integer, Glyph> glyphs = new HashMap<>();

    /** Reads the font of Minecraft. Without it there are no letters. */
    public Lettering(MinecraftFiles files) {
        byte[] font = files.read("font/include/default.json");
        if (font == null) return;
        try {
            for (JsonElement each : JsonParser.parseString(new String(font, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("providers")) {
                JsonObject provider = each.getAsJsonObject();
                if (!provider.get("type").getAsString().equals("bitmap")) continue;
                byte[] file = files.read("textures/" + provider.get("file").getAsString().replace("minecraft:", ""));
                if (file != null) sheet(Sprite.read("font", file), provider);
            }
        } catch (RuntimeException e) {
            // A resource pack may bring anything. The title is then a plain text.
            glyphs.clear();
        }
    }

    private void sheet(Sprite sheet, JsonObject provider) {
        JsonArray rows = provider.getAsJsonArray("chars");
        int high = sheet.height / rows.size();
        // Those of a pack with more pixels would not be squares of the same size.
        if (high != (provider.has("height") ? provider.get("height").getAsInt() : 8)) return;
        for (int row = 0; row < rows.size(); row++) {
            int[] letters = rows.get(row).getAsString().codePoints().toArray();
            int wide = sheet.width / letters.length;
            for (int column = 0; column < letters.length; column++) {
                int width = wide;
                Glyph whole = new Glyph(sheet, column * wide, row * high, wide, high, provider.get("ascent").getAsInt());
                while (width > 0 && empty(whole, width - 1)) width--;
                if (width > 0) glyphs.putIfAbsent(letters[column], new Glyph(sheet, whole.x, whole.y, width, high, whole.ascent));
            }
        }
    }

    private static boolean empty(Glyph glyph, int column) {
        for (int row = 0; row < glyph.height; row++) if (glyph.has(column, row)) return false;
        return true;
    }

    /** A PNG where each pixel is one of Minecraft, as large as it fits in this size, or null when it does not fit or there is no such letter or block. */
    public byte[] write(MinecraftFiles files, String text, String block, int width, int height) {
        // Capitals, as on any sign of a title. Some letters become two, and others have none.
        int[] letters = text.strip().toUpperCase(Locale.ROOT).codePoints().toArray();
        byte[] file = files.read("textures/block/" + block + ".png");
        if (letters.length == 0 || file == null) return null;
        int columns = -1, above = ASCENT, below = 0;
        for (int letter : letters) {
            Glyph glyph = glyphs.get(letter);
            if (letter != ' ' && glyph == null) return null;
            columns += letter == ' ' ? SPACE : glyph.width + 1;
            if (letter == ' ') continue;
            for (int row = 0; row < glyph.height; row++) {
                for (int column = 0; column < glyph.width; column++) {
                    if (!glyph.has(column, row)) continue;
                    above = Math.max(above, glyph.ascent - row);
                    below = Math.max(below, row - glyph.ascent + 1);
                }
            }
        }
        boolean[][] wall = new boolean[above + below][columns];
        int at = 0;
        for (int letter : letters) {
            Glyph glyph = letter == ' ' ? null : glyphs.get(letter);
            for (int row = 0; glyph != null && row < wall.length; row++) for (int column = 0; column < glyph.width; column++) wall[row][at + column] = glyph.has(column, row + glyph.ascent - above);
            at += glyph == null ? SPACE : glyph.width + 1;
        }
        // Around it goes a black line, and under it the side of the wall, which is as deep as a square.
        int side = Math.min(LARGEST, Math.min((width - 2) / columns, (height - 2) / (wall.length + 1)));
        if (side < 1) return null;
        try {
            return paint(wall, side, Sprite.read(block, file));
        } catch (AssetException e) {
            return null;
        }
    }

    private static boolean at(boolean[][] wall, int side, int x, int y) {
        return x >= 0 && y >= 0 && y / side < wall.length && x / side < wall[0].length && wall[y / side][x / side];
    }

    private static byte[] paint(boolean[][] wall, int side, Sprite block) {
        int width = wall[0].length * side + 2, height = (wall.length + 1) * side + 2;
        int[] pixels = new int[width * height];
        for (int i = 0; i < pixels.length; i++) {
            int x = i % width - 1, y = i / width - 1;
            // An animated block has its pictures one under another, and only the first one is seen.
            int color = 0xFF000000 | block.at((Math.floorMod(x, TILE) + 0.5f) / TILE, (Math.floorMod(y, TILE) + 0.5f) / TILE * block.width / block.height);
            if (at(wall, side, x, y)) {
                boolean light = !at(wall, side, x, y - 1) || !at(wall, side, x - 1, y), dark = !at(wall, side, x, y + 1) || !at(wall, side, x + 1, y);
                pixels[i] = shade(color, light ? 1.35f : dark ? 0.75f : 1);
            } else if (under(wall, side, x, y)) pixels[i] = shade(color, 0.4f);
            else {
                for (int k = 0; k < 9 && pixels[i] == 0; k++) if (at(wall, side, x + k % 3 - 1, y + k / 3 - 1) || under(wall, side, x + k % 3 - 1, y + k / 3 - 1)) pixels[i] = 0xFF000000;
            }
        }
        return Sprite.encode(width, height, pixels);
    }

    private static boolean under(boolean[][] wall, int side, int x, int y) {
        for (int up = 1; up <= side; up++) if (at(wall, side, x, y - up)) return true;
        return false;
    }

    private static int shade(int color, float light) {
        int out = 0xFF;
        for (int shift = 16; shift >= 0; shift -= 8) out = out << 8 | Math.min(255, Math.round((color >> shift & 255) * light));
        return out;
    }
}
