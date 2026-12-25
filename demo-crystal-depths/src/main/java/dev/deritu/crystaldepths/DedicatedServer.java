package dev.deritu.crystaldepths;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.net.Connection;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.Invitation;
import dev.deritu.blockgine.net.PlayerKey;
import dev.deritu.blockgine.net.Secret;
import dev.deritu.blockgine.net.TcpListener;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * A match without a screen. Arguments: address, port, save folder and the address that the players use, if it is another one. It only
 * listens to this computer unless told otherwise.
 *
 * <p>Its secret is in {@code secret.txt} of the save folder, made the first time and kept after that; without the file the next start
 * makes another. {@code invitation.txt}, beside it, is what the players paste, written in each start. Neither is ever printed, because
 * what a server prints ends in a log.
 */
public final class DedicatedServer {
    private static final int SECONDS_AFTER_THE_END = Integer.getInteger("crystaldepths.restart", 20);

    private DedicatedServer() {}

    /** After a restart it goes on where it was, and players come back by their names. After a victory the saved progress starts over and keeps the loot; after a defeat it is the beginning of the level. */
    private static CrystalDepthsGame game(AssetDatabase assets, Progress progress, SaveStore saves) {
        return CrystalDepthsGame.open(assets, progress, p -> saves.saveLater("progress", p));
    }

    private static Progress progress(SaveStore saves) {
        Progress progress = Dungeons.ready(saves.load("progress", Progress.class));
        String difficulty = System.getProperty("crystaldepths.difficulty");
        if (difficulty != null) progress.difficulty = Difficulty.of(difficulty).id;
        return progress;
    }

    private static Secret secret(Path file) throws IOException {
        if (Files.isRegularFile(file)) {
            try {
                return Secret.parse(Files.readString(file));
            } catch (IllegalArgumentException e) {
                // Another one in its place would leave out those who were invited, and nobody would know why.
                throw new IOException("The secret in " + file + " is not whole. Delete the file to get a new one");
            }
        }
        Secret made = Secret.random();
        PlayerKey.writePrivate(file, made.text().getBytes(StandardCharsets.UTF_8));
        return made;
    }

    public static void main(String[] args) throws Exception {
        String address = args.length > 0 ? args[0] : "127.0.0.1";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : DepthsSession.PORT;
        Path folder = Path.of(args.length > 2 ? args[2] : "crystal-depths-server").toAbsolutePath();
        SaveStore saves = new SaveStore(folder);
        AssetDatabase assets = DepthsAssets.open();
        Progress progress = progress(saves);
        AssetDatabase match = Dungeons.open(assets, progress);
        CrystalDepthsGame game = game(match, progress, saves);
        GameServer server = new GameServer(game, DepthsSession.TICK_RATE, match, DepthsSession.manifest(match));
        Secret secret = secret(folder.resolve("secret.txt"));
        int overTicks = 0;
        // Stopping the server ends the loop, which saves on its way out.
        Thread main = Thread.currentThread();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            main.interrupt();
            try {
                main.join(5000);
            } catch (InterruptedException e) {
                // Nobody is left to wait for.
            }
        }));
        try (TcpListener listener = new TcpListener(InetAddress.getByName(address), port, secret)) {
            Invitation here = listener.invitation(), invitation = args.length > 3 ? Invitation.parse(args[3] + "/" + secret.text(), listener.port()) : here;
            PlayerKey.writePrivate(folder.resolve("invitation.txt"), invitation.text().getBytes(StandardCharsets.UTF_8));
            System.out.println("Crystal Depths server on " + address + ":" + listener.port());
            System.out.println("Players join with the text in " + folder.resolve("invitation.txt"));
            long step = 1_000_000_000L / DepthsSession.TICK_RATE, next = System.nanoTime();
            while (!Thread.interrupted()) {
                for (Connection joined; (joined = listener.poll()) != null; ) server.accept(joined);
                server.tick();
                if (game.over() && overTicks++ > SECONDS_AFTER_THE_END * DepthsSession.TICK_RATE) {
                    server.close("The match is over. Join again for a new one");
                    progress = progress(saves);
                    match = Dungeons.open(assets, progress);
                    game = game(match, progress, saves);
                    server = new GameServer(game, DepthsSession.TICK_RATE, match, DepthsSession.manifest(match));
                    overTicks = 0;
                }
                next += step;
                long wait = next - System.nanoTime();
                if (wait > 0) Thread.sleep(wait / 1_000_000, (int) (wait % 1_000_000));
                else next = System.nanoTime();
            }
        } catch (InterruptedException e) {
            // The same as leaving the loop.
        } catch (RuntimeException e) {
            // Or the next start could fail at the same point.
            game.forget();
            throw e;
        } finally {
            game.keep();
            saves.finish();
        }
    }
}
