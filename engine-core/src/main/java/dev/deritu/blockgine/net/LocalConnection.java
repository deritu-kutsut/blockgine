package dev.deritu.blockgine.net;

import java.util.Queue;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.LongSupplier;

/** Both ends in one process: single player, and network tests with simulated delay. */
public final class LocalConnection implements Connection {
    private record Delayed(long at, byte[] message) {}

    private final Queue<Delayed> inbox = new ConcurrentLinkedQueue<>();
    private final LongSupplier clock;
    private final int latency, jitter;
    private final Random random = new Random(7);
    private LocalConnection other;
    private long lastDelivery;
    private volatile boolean closed;

    private LocalConnection(LongSupplier clock, int latency, int jitter) {
        this.clock = clock;
        this.latency = latency;
        this.jitter = jitter;
    }

    public static LocalConnection[] pair() {
        return pair(System::currentTimeMillis, 0, 0);
    }

    /** {@code latency} and {@code jitter} are milliseconds in each direction. */
    public static LocalConnection[] pair(LongSupplier clock, int latency, int jitter) {
        LocalConnection a = new LocalConnection(clock, latency, jitter), b = new LocalConnection(clock, latency, jitter);
        a.other = b;
        b.other = a;
        return new LocalConnection[] {a, b};
    }

    @Override
    public void send(byte[] message) {
        if (closed || other.closed) return;
        lastDelivery = Math.max(lastDelivery, clock.getAsLong() + latency + (jitter > 0 ? random.nextInt(jitter + 1) : 0));
        other.inbox.add(new Delayed(lastDelivery, message));
    }

    @Override
    public byte[] poll() {
        Delayed next = inbox.peek();
        if (closed || next == null || next.at > clock.getAsLong()) return null;
        return inbox.poll().message;
    }

    @Override
    public boolean isOpen() {
        return !closed && (!other.closed || !inbox.isEmpty());
    }

    @Override
    public void close() {
        closed = true;
    }

    @Override
    public boolean here() {
        // One with latency plays the part of a guest.
        return latency == 0;
    }
}
