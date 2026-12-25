package dev.deritu.blockgine.minecraft;

/**
 * Reads the resources of the Minecraft that is running, with the resource packs of the player: {@code textures/item/apple.png} is the one of
 * {@code assets/minecraft}. Null when there is none. Blockgine never carries files of Minecraft.
 */
@FunctionalInterface
public interface MinecraftFiles {
    byte[] read(String path);
}
