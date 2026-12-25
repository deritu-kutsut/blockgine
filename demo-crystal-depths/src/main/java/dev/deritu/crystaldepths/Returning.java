package dev.deritu.crystaldepths;

import dev.deritu.blockgine.net.Invitation;
import dev.deritu.blockgine.net.PlayerKey;
import dev.deritu.blockgine.net.TcpConnection;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/** Tries again and again to reach the match whose connection broke, in another thread, while the host still keeps the place of the player. */
final class Returning {
    /** The host keeps it for 60, from when it knows. */
    static final float SECONDS = 55;
    /** Between one attempt and the next. The last one is for all that come after. */
    private static final float[] WAITS = {0.5f, 1, 2, 4};
    /** What another attempt would not change. */
    private static final List<String> FINAL = List.of(TcpConnection.WRONG_SECRET, TcpConnection.OTHER_GAME, TcpConnection.IMPOSTOR);

    private final Invitation where;
    private final PlayerKey me;
    private CompletableFuture<TcpConnection> trying;
    private float left = SECONDS, wait = WAITS[0];
    private int tries;
    private String reason = "";

    Returning(Invitation where, PlayerKey me) {
        this.where = where;
        this.me = me;
    }

    /** Gives the connection when there is one, and otherwise null. */
    TcpConnection update(float seconds) {
        left -= seconds;
        if (trying == null) {
            wait -= seconds;
            if (wait > 0 || left <= 0) return null;
            tries++;
            CompletableFuture<TcpConnection> next = trying = new CompletableFuture<>();
            Thread.ofVirtual().name("Blockgine reconnection").start(() -> {
                try {
                    TcpConnection made = TcpConnection.connect(where, me, 3000);
                    // Nobody waits for it any more.
                    if (!next.complete(made)) made.close();
                } catch (IOException | RuntimeException e) {
                    next.completeExceptionally(e);
                }
            });
            return null;
        }
        if (!trying.isDone()) return null;
        CompletableFuture<TcpConnection> done = trying;
        trying = null;
        wait = WAITS[Math.min(tries, WAITS.length - 1)];
        try {
            return done.join();
        } catch (CompletionException e) {
            String said = String.valueOf(e.getCause().getMessage());
            if (!FINAL.contains(said)) return null;
            reason = said;
            left = 0;
            return null;
        }
    }

    /** Whether it stopped trying. */
    boolean over() {
        return left <= 0 && trying == null;
    }

    /** Why it is useless to go on, or nothing. */
    String reason() {
        return reason;
    }

    int secondsLeft() {
        return Math.max(0, (int) Math.ceil(left));
    }

    /** The player wants another attempt now. */
    void now() {
        left = Math.max(left, SECONDS / 2);
        wait = 0;
        reason = "";
    }

    void cancel() {
        left = 0;
        // One that arrives later is closed by its thread, and one that is already here, now.
        if (trying != null && !trying.cancel(false) && !trying.isCompletedExceptionally()) trying.join().close();
        trying = null;
    }
}
