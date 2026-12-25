package dev.deritu.blockgine.fabric;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/** Before it was public the engine had another name, and the games, saves and plugins were in a folder with it. */
final class OldFolder {
    static final String NAME = "blockgine", BEFORE = "my" + "engine";

    private OldFolder() {}

    /** The folder of the engine in the one of Minecraft. The one of before takes the new name, whole, when there is no new one yet. */
    static Path moved(Path minecraft) {
        Path now = minecraft.resolve(NAME), before = minecraft.resolve(BEFORE);
        if (Files.exists(now, LinkOption.NOFOLLOW_LINKS) || !Files.isDirectory(before)) return now;
        try {
            return Files.move(before, now);
        } catch (IOException e) {
            // Something has it open: it goes on where it is, and nothing is lost.
            return before;
        }
    }
}
