package dev.deritu.blockgine.net;

import java.net.DatagramSocket;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Objects;

/** Where a match is and the {@link Secret} that opens it, in one text such as {@code 192.168.1.20:25580/7ZK...}. */
public record Invitation(String host, int port, Secret secret) {
    /** What {@link #parse} says. */
    public static final String ONLY_ADDRESS = "That is only an address. Ask the host for the whole invitation", PART = "The invitation is not complete. Copy all of it",
            LOOKS = "An invitation looks like address:port/secret";
    /** The longest name of a computer. */
    private static final int MAX_HOST = 253;

    public Invitation {
        Objects.requireNonNull(secret);
        if (host.isEmpty() || host.length() > MAX_HOST || host.chars().anyMatch(c -> c <= ' ' || c == '/' || c == '[' || c == ']') || port < 1 || port > 65535) throw new IllegalArgumentException(LOOKS);
    }

    /** Without a port it is {@code usualPort}. Throws {@link IllegalArgumentException} with a message for the player, which never has the secret. */
    public static Invitation parse(String text, int usualPort) {
        String all = text.strip();
        int slash = all.lastIndexOf('/');
        String where = slash < 0 ? all : all.substring(0, slash), host = where;
        int port = usualPort, colon = where.lastIndexOf(':');
        if (where.startsWith("[") && where.endsWith("]")) colon = -1;
        if (colon >= 0) {
            try {
                port = Integer.parseInt(where.substring(colon + 1));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException(LOOKS);
            }
            host = where.substring(0, colon);
        }
        if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);
        // Any secret, to look at the address first.
        new Invitation(host, port, Secret.random());
        if (slash < 0) throw new IllegalArgumentException(ONLY_ADDRESS);
        return new Invitation(host, port, Secret.parse(all.substring(slash + 1)));
    }

    /** The address, which anybody may see. */
    public String where() {
        return (host.contains(":") ? "[" + host + "]" : host) + ":" + port;
    }

    /** All of it, with the secret. */
    public String text() {
        return where() + "/" + secret.text();
    }

    @Override
    public String toString() {
        return where();
    }

    /**
     * How the others of the same network find a match that listens on {@code bound}. Behind a router nobody here knows the address that
     * is seen from outside, and no service is asked for it: whoever invites writes it instead.
     */
    static String address(InetAddress bound) {
        InetAddress found = bound;
        if (bound.isAnyLocalAddress()) {
            // Nothing is sent: this only asks the system from which address it would go out.
            try (DatagramSocket socket = new DatagramSocket()) {
                socket.connect(new InetSocketAddress(InetAddress.getByAddress(new byte[] {(byte) 192, 0, 2, 1}), 9));
                found = socket.getLocalAddress();
            } catch (java.io.IOException | RuntimeException e) {
                // Without a network there is only this computer.
            }
            if (found == null || found.isAnyLocalAddress()) found = InetAddress.getLoopbackAddress();
        }
        String text = found.getHostAddress();
        return found instanceof Inet6Address && text.contains("%") ? text.substring(0, text.indexOf('%')) : text;
    }
}
