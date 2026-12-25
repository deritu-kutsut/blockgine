package dev.deritu.blockgine.minecraft;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.ModelData;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Many pictures of blocks in a few large ones, so that a piece of a level is drawn at once. A picture keeps its place for ever: what was drawn with an older page stays right. */
final class AtlasPages {
    static final int SIDE = 512;
    /** Larger pictures, as in the packs in high resolution, go on their own. */
    private static final int LARGEST = 128;

    record Spot(int page, int x, int y) {}

    private static final class Page {
        final int[] pixels = new int[SIDE * SIDE];
        int x, y, row;
        ModelData.Texture texture;
    }

    private final List<Page> pages = new ArrayList<>();
    private final Map<ModelData.Texture, Spot> spots = new IdentityHashMap<>();
    private final Map<ModelData.Texture, ModelData.Texture> alone = new IdentityHashMap<>();
    private final Map<String, Spot> known = new HashMap<>();
    /** How many times a page got a new picture after it was used. */
    private int version;

    int version() {
        return version;
    }

    /** Where a picture is, or null when it is too large. */
    Spot spot(Sprite sprite) {
        if (Math.max(sprite.width, sprite.height) > LARGEST) return null;
        return spots.computeIfAbsent(sprite.texture, texture -> known.computeIfAbsent(AssetDatabase.hash(texture.bytes()), key -> put(sprite)));
    }

    private Spot put(Sprite sprite) {
        Page page = pages.isEmpty() ? null : pages.getLast();
        if (page != null && page.x + sprite.width > SIDE) {
            page.x = 0;
            page.y += page.row;
            page.row = 0;
        }
        if (page == null || page.y + sprite.height > SIDE) pages.add(page = new Page());
        for (int row = 0; row < sprite.height; row++) System.arraycopy(sprite.pixels, row * sprite.width, page.pixels, (page.y + row) * SIDE + page.x, sprite.width);
        Spot spot = new Spot(pages.size() - 1, page.x, page.y);
        page.x += sprite.width;
        page.row = Math.max(page.row, sprite.height);
        if (page.texture != null) version++;
        page.texture = null;
        return spot;
    }

    ModelData.Texture texture(int page) {
        Page of = pages.get(page);
        if (of.texture == null) of.texture = new ModelData.Texture("blocks " + page, Sprite.encode(SIDE, SIDE, of.pixels), true);
        return of.texture;
    }

    ModelData.Texture alone(Sprite sprite) {
        return alone.computeIfAbsent(sprite.texture, texture -> new ModelData.Texture(texture.name(), texture.bytes(), true));
    }
}
