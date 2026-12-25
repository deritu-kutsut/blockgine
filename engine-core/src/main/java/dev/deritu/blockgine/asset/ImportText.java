package dev.deritu.blockgine.asset;

/**
 * What the creator reads about a model file. Each text is its own translation key and ends in {@code : {0}}, so that
 * {@link dev.deritu.blockgine.core.Language#sentence} translates the finished sentence.
 */
public final class ImportText {
    public static final String
            DAMAGED = "This model file is damaged or not of its kind: {0}",
            EMPTY = "This model has nothing to draw. Show at least one cube, mesh or plane: {0}",
            SKIPPED = "Some parts of this model are not supported and were left out: {0}",
            IMAGE = "An image of this model is not used, and the rest is shown: {0}",
            EMBED = "Put the textures inside the project in Blockbench, or next to the model file: {0}",
            EXPRESSION = "Animation values written as Molang formulas are read as 0: {0}",
            TOO_LONG = "This animation has too many keyframes: {0}",
            TOO_BIG = "This model has too many faces: {0}",
            COMPRESSED = "Export again from Blender with Compression off: {0}",
            IMAGE_FORMAT = "Export again with the images as PNG or JPEG: {0}",
            EXTENSION = "This glTF file needs an extension that is not supported: {0}",
            VERSION = "Only glTF 2.0 is supported. Export the model again: {0}",
            FILE_NAME = "Rename this file with letters, digits, _, - and . only, without spaces, or export a single .glb: {0}",
            VERTEX_COLORS = "Painted vertex colours are not shown. Bake them into a texture: {0}",
            UV_SET = "Only the first UV map is used: {0}",
            MISSING_TEXTURE = "A texture of this model was not found, so it is drawn plain: {0}",
            NO_MODEL_FILE = "This Mine-imator object has no model file of its own. Characters built into Mine-imator cannot be read: {0}",
            NO_PART = "The animation moves a part that the model does not have: {0}",
            TEXTURE_SIZE = "The sizes of this model are not possible: {0}";

    private ImportText() {}

    public static String of(String text, String detail) {
        return text.replace("{0}", detail);
    }

    public static AssetException error(String text, String detail) {
        return new AssetException(of(text, detail));
    }
}
