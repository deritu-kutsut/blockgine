package dev.deritu.blockgine.asset;

import java.util.List;

/** Turns one file format into {@link ModelData}. Plugins can add more. */
public interface ModelImporter {
    /** Reads a file that sits next to the model, such as its texture. */
    @FunctionalInterface
    interface Siblings {
        byte[] read(String relativePath);

        /** The files in the folder of the model and below it, for formats that find their animations by name. Empty when it cannot tell. */
        default List<String> list() {
            return List.of();
        }
    }

    List<String> extensions();

    ModelData load(String name, byte[] file, Siblings siblings);
}
