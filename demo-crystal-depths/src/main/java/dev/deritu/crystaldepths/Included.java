package dev.deritu.crystaldepths;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.project.Projects;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/**
 * The game that comes with the engine, The Drowned Bell. It is made of the same files as any other, so it is played from a folder too:
 * {@code included/bell}, which is written again from the program each time that it is opened. Whoever wants to change it gets a copy.
 */
final class Included {
    /** No game of a player can have this id, so nothing of theirs shares its saves. */
    static final String ID = "-bell";
    private static final String FOLDER = "bell", INSIDE = "story/bell/";

    private Included() {}

    static Projects.Game game(Path root) {
        return new Projects.Game(ID, DrownedBell.NAME, root.resolve("included").resolve(FOLDER));
    }

    /** Leaves the folder just as the engine brings it. What somebody put or changed there goes to {@code deleted/included-bell}, where they find it. */
    static Projects.Game open(Path root) {
        Projects.Game game = game(root);
        AssetDatabase.Source source = AssetDatabase.classpath(DepthsAssets.class, "/crystal-depths");
        try {
            List<String> files = source.list().stream().filter(name -> name.startsWith(INSIDE)).map(name -> name.substring(INSIDE.length())).toList();
            if (files.isEmpty()) throw new IOException("The included game is missing");
            for (String file : files) {
                byte[] bytes = source.read(INSIDE + file);
                Path to = game.folder().resolve(file);
                if (Files.isRegularFile(to) && Files.size(to) == bytes.length && Arrays.equals(Files.readAllBytes(to), bytes)) continue;
                Files.createDirectories(to.getParent());
                Path temporary = Files.createTempFile(to.getParent(), "new", ".tmp");
                try {
                    Files.write(temporary, bytes);
                    if (Files.isRegularFile(to)) keep(root, file, to);
                    Files.move(temporary, to, StandardCopyOption.REPLACE_EXISTING);
                } finally {
                    Files.deleteIfExists(temporary);
                }
            }
            List<Path> others;
            try (Stream<Path> found = Files.walk(game.folder())) {
                others = found.filter(path -> !Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS) && !files.contains(game.folder().relativize(path).toString().replace('\\', '/'))).toList();
            }
            for (Path other : others) keep(root, game.folder().relativize(other).toString(), other);
            return game;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Never on top of what was put there before. */
    private static void keep(Path root, String file, Path from) throws IOException {
        Path deleted = root.resolve("deleted"), to = deleted.resolve("included-" + FOLDER).resolve(file);
        for (int number = 2; Files.exists(to, LinkOption.NOFOLLOW_LINKS); number++) to = deleted.resolve("included-" + FOLDER + "-" + number).resolve(file);
        Files.createDirectories(to.getParent());
        Files.move(from, to);
    }
}
