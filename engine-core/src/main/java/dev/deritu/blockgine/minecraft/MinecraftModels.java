package dev.deritu.blockgine.minecraft;

import java.util.List;

/** What the Minecraft that is running gives to the engine: its files and the shapes of its mobs, which are code and not files. Nothing of it is ever kept or shared. */
public interface MinecraftModels extends MinecraftFiles {
    /** Without Minecraft, as in the tests and in a dedicated server: every model is a plain stand-in of about the same size. */
    MinecraftModels NONE = new MinecraftModels() {
        @Override
        public byte[] read(String path) {
            return null;
        }

        @Override
        public Part mob(String layer) {
            return null;
        }
    };

    /**
     * A part of a mob, in sixteenths of a block with Y down, as Minecraft has them. The place and the turn, in radians and applied in the
     * order Z, Y, X, are those at rest, next to the part that has it.
     */
    record Part(String name, float x, float y, float z, float turnX, float turnY, float turnZ, float scaleX, float scaleY, float scaleZ, List<Face> faces, List<Part> children) {}

    /** Four corners in order, each with x, y, z, u and v, where the picture goes from 0 to 1. */
    record Face(float[] corners, float normalX, float normalY, float normalZ) {}

    /** The shape of a layer such as {@code zombie} or {@code sheep#wool}, or null when there is none. */
    Part mob(String layer);

    /** Changes when the player chooses other resource packs. Whatever was made before is old. */
    default int version() {
        return 0;
    }
}
