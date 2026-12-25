package dev.deritu.blockgine.net;

/** Ordered, reliable messages between two ends. Game code never sees the transport behind it. */
public interface Connection {
    void send(byte[] message);

    /** The next message, or null. Never blocks. */
    byte[] poll();

    /** False once the other end is gone and every message that arrived was read. */
    boolean isOpen();

    void close();

    /** True when it ended without the goodbye of the other end: the line broke, or somebody cut or changed it. */
    default boolean cut() {
        return false;
    }

    /** Who is there, proved: the public half of a {@link PlayerKey}. Empty when nobody had to prove it, as inside one computer. */
    default String peer() {
        return "";
    }

    /** Whether the other end is in this same program. */
    default boolean here() {
        return false;
    }
}
