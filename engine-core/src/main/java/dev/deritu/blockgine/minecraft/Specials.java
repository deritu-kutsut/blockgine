package dev.deritu.blockgine.minecraft;

import com.google.gson.JsonObject;
import dev.deritu.blockgine.asset.AssetException;
import java.util.Map;
import java.util.function.Function;
import org.joml.Matrix4f;

/** The items whose shape is not in a file of Minecraft but in its code. The measures are those of its boxes, in pixels. */
final class Specials {
    private static final float PI = (float) Math.PI;
    /** What a dye does to a banner. */
    private static final Map<String, Integer> DYES = Map.ofEntries(Map.entry("white", 0xF9FFFE), Map.entry("orange", 0xF9801D),
            Map.entry("magenta", 0xC74EBD), Map.entry("light_blue", 0x3AB3DA), Map.entry("yellow", 0xFED83D), Map.entry("lime", 0x80C71F),
            Map.entry("pink", 0xF38BAA), Map.entry("gray", 0x474F52), Map.entry("light_gray", 0x9D9D97), Map.entry("cyan", 0x169C9C),
            Map.entry("purple", 0x8932B8), Map.entry("blue", 0x3C44AA), Map.entry("brown", 0x835432), Map.entry("green", 0x5E7C16),
            Map.entry("red", 0xB02E26), Map.entry("black", 0x1D1D21));

    private final Mesh mesh;
    private final Function<String, Sprite> images;
    private final Matrix4f place;

    /** {@code images} gives an image by its path under textures/entity. {@code place} goes from blocks to where the item is. */
    Specials(Mesh mesh, Function<String, Sprite> images, Matrix4f place) {
        this.mesh = mesh;
        this.images = images;
        this.place = new Matrix4f(place).scale(1 / 16f);
    }

    static boolean isHead(JsonObject special) {
        String type = kind(special, "type", "");
        return type.equals("head") || type.equals("player_head");
    }

    private static String kind(JsonObject special, String key, String otherwise) {
        String value = special.has(key) ? special.get(key).getAsString() : otherwise;
        return value.startsWith("minecraft:") ? value.substring(10) : value;
    }

    private Boxes boxes(String image, float width, float height) {
        return boxes(image, width, height, 0xFFFFFF);
    }

    private Boxes boxes(String image, float width, float height, int color) {
        return new Boxes(mesh, images.apply(image), width, height, color, true).at(place, 0, 0, 0, 0, 0, 0);
    }

    void add(JsonObject special) {
        String type = kind(special, "type", "");
        switch (type) {
            case "chest" -> chest(kind(special, "texture", "normal"), kind(special, "piece", ""));
            // The box is a creature that stands on the ceiling of its block, 24 pixels away.
            case "shulker_box" -> boxes("shulker/" + kind(special, "texture", "shulker"), 64, 64).at(place, 0, 24, 0, 0, 0, 0)
                    .box(0, 0, -8, -16, -8, 16, 12, 16, 0).box(0, 28, -8, -8, -8, 16, 8, 16, 0);
            case "banner" -> {
                Boxes wood = boxes("banner/banner_base", 64, 64).box(0, 42, -10, -44, -1, 20, 2, 2, 0);
                // On a wall there is no pole.
                if (!special.has("wall")) wood.box(44, 0, -1, -42, -1, 2, 42, 2, 0);
                boxes("banner/base", 64, 64, DYES.getOrDefault(kind(special, "color", "white"), 0xFFFFFF)).at(place, 0, -44, 0, -0.0025f * PI, 0, 0)
                        .box(0, 0, -10, 0, -2, 20, 40, 1, 0);
            }
            case "shield" -> boxes("shield/shield_base_nopattern", 64, 64).box(0, 0, -6, -11, -2, 12, 22, 1, 0).box(26, 0, -1, -3, -1, 2, 6, 6, 0);
            case "trident" -> boxes("trident/trident", 32, 32).box(0, 6, -0.5f, 2, -0.5f, 1, 25, 1, 0).box(4, 0, -1.5f, 0, -0.5f, 3, 2, 1, 0)
                    .box(4, 3, -2.5f, -3, -0.5f, 1, 4, 1, 0).box(0, 0, -0.5f, -4, -0.5f, 1, 4, 1, 0).box(4, 3, 1.5f, -3, -0.5f, 1, 4, 1, 0, true);
            case "conduit" -> boxes("conduit/base", 32, 16).box(0, 0, -3, -3, -3, 6, 6, 6, 0);
            case "decorated_pot" -> pot();
            case "player_head" -> skull("player/wide/steve", true);
            case "head" -> head(kind(special, "kind", ""), special);
            case "copper_golem_statue" -> golem(kind(special, "texture", ""), kind(special, "pose", "standing"));
            default -> throw new AssetException("Unknown special model " + type);
        }
    }

    /** {@code piece} is the lid or the base, or nothing for both. */
    private void chest(String texture, String piece) {
        Boxes boxes = boxes("chest/" + texture, 64, 64);
        if (!piece.equals("lid")) boxes.box(0, 19, 1, 0, 1, 14, 10, 14, 0);
        if (!piece.equals("base")) boxes.at(place, 0, 9, 1, 0, 0, 0).box(0, 0, 1, 0, 0, 14, 5, 14, 0).box(0, 0, 7, -2, 14, 2, 4, 1, 0);
    }

    private void pot() {
        Boxes base = boxes("decorated_pot/decorated_pot_base", 32, 32).at(place, 0, 37, 16, PI, 0, 0)
                .box(0, 0, 4, 17, 4, 8, 3, 8, -0.1f).box(0, 5, 5, 20, 5, 6, 1, 6, 0.2f);
        base.at(place, 1, 16, 1, 0, 0, 0).box(-14, 13, 0, 0, 0, 14, 0, 14, 0);
        base.at(place, 1, 0, 1, 0, 0, 0).box(-14, 13, 0, 0, 0, 14, 0, 14, 0);
        Boxes side = boxes("decorated_pot/decorated_pot_side", 16, 16);
        side.at(place, 15, 16, 1, 0, 0, PI).north(1, 0, 0, 0, 0, 14, 16, 14, 16);
        side.at(place, 1, 16, 1, 0, -PI / 2, PI).north(1, 0, 0, 0, 0, 14, 16, 14, 16);
        side.at(place, 15, 16, 15, 0, PI / 2, PI).north(1, 0, 0, 0, 0, 14, 16, 14, 16);
        side.at(place, 1, 16, 15, PI, 0, 0).north(1, 0, 0, 0, 0, 14, 16, 14, 16);
    }

    private void skull(String image, boolean hat) {
        Boxes boxes = boxes(image, 64, hat ? 64 : 32).box(0, 0, -4, -8, -4, 8, 8, 8, 0);
        if (hat) boxes.box(32, 0, -4, -8, -4, 8, 8, 8, 0.25f);
    }

    private void head(String kind, JsonObject special) {
        String own = kind(special, "texture", "");
        Function<String, String> image = usual -> own.isEmpty() ? usual : own;
        switch (kind) {
            case "skeleton" -> skull(image.apply("skeleton/skeleton"), false);
            case "wither_skeleton" -> skull(image.apply("skeleton/wither_skeleton"), false);
            case "creeper" -> skull(image.apply("creeper/creeper"), false);
            case "zombie" -> skull(image.apply("zombie/zombie"), true);
            case "player" -> skull(image.apply("player/wide/steve"), true);
            case "piglin" -> {
                Boxes boxes = boxes(image.apply("piglin/piglin"), 64, 64).box(0, 0, -5, -8, -4, 10, 8, 8, 0).box(31, 1, -2, -4, -5, 4, 4, 1, 0)
                        .box(2, 4, 2, -2, -5, 1, 2, 1, 0).box(2, 0, -3, -2, -5, 1, 2, 1, 0);
                boxes.at(place, 4.5f, -6, 0, 0, 0, -0.7f).box(51, 6, 0, 0, -2, 1, 5, 4, 0);
                boxes.at(place, -4.5f, -6, 0, 0, 0, 0.7f).box(39, 6, -1, 0, -2, 1, 5, 4, 0);
            }
            case "dragon" -> {
                Matrix4f skull = new Matrix4f(place).translate(0, -7.986666f, 0).scale(0.75f);
                Boxes boxes = boxes(image.apply("enderdragon/dragon"), 256, 256).at(skull, 0, 0, 0, 0, 0, 0)
                        .box(176, 44, -6, -1, -24, 12, 5, 16, 0).box(112, 30, -8, -8, -10, 16, 16, 16, 0)
                        .box(0, 0, -5, -12, -4, 2, 4, 6, 0, true).box(112, 0, -5, -3, -22, 2, 2, 4, 0, true)
                        .box(0, 0, 3, -12, -4, 2, 4, 6, 0).box(112, 0, 3, -3, -22, 2, 2, 4, 0);
                boxes.at(skull, 0, 4, -8, 0.2f, 0, 0).box(176, 65, -6, 0, -16, 12, 4, 16, 0);
            }
            default -> throw new AssetException("Unknown head " + kind);
        }
    }

    /** Only the pose of a statue that nobody has touched: the other three need the state of a block that an item never brings by itself. */
    private void golem(String texture, String pose) {
        if (!pose.equals("standing")) throw new AssetException("Unknown pose of a statue: " + pose);
        Matrix4f whole = new Matrix4f(place).rotateZ(PI);
        // This one comes with its whole path.
        Boxes boxes = boxes(texture.replace("textures/entity/", "").replace(".png", ""), 64, 64).at(whole, 0, -5, 0, 0, 0, 0).box(0, 15, -4, -6, -3, 8, 6, 6, 0);
        boxes.at(whole, 0, -11, 0, 0, 0, 0).box(0, 0, -4, -5, -5, 8, 5, 10, 0.015f).box(56, 0, -1, -2, -6, 2, 3, 2, 0)
                .box(37, 8, -1, -9, -1, 2, 4, 2, -0.015f).box(37, 0, -2, -13, -2, 4, 4, 4, -0.015f);
        boxes.at(whole, -4, -11, 0, 0, 0, 0).box(36, 16, -3, -1, -2, 3, 10, 4, 0);
        boxes.at(whole, 4, -11, 0, 0, 0, 0).box(50, 16, 0, -1, -2, 3, 10, 4, 0);
        boxes.at(whole, 0, -5, 0, 0, 0, 0).box(0, 27, -4, 0, -2, 4, 5, 4, 0).box(16, 27, 0, 0, -2, 4, 5, 4, 0);
    }
}
