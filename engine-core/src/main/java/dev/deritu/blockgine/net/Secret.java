package dev.deritu.blockgine.net;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;

/** What a host gives to those who may join: 128 random bits, written with 26 letters and numbers. */
public final class Secret {
    /** Without I, L, O and U, which are read wrong. */
    private static final String LETTERS = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    private static final int BYTES = 16, LENGTH = 26;
    private final byte[] bytes;

    private Secret(byte[] bytes) {
        this.bytes = bytes;
    }

    public static Secret random() {
        byte[] bytes = new byte[BYTES];
        new SecureRandom().nextBytes(bytes);
        return new Secret(bytes);
    }

    /** Throws {@link IllegalArgumentException} if it is not a whole one. The message never has the text. */
    public static Secret parse(String text) {
        String letters = text.strip().toUpperCase(java.util.Locale.ROOT).replace('O', '0').replace('I', '1').replace('L', '1');
        if (letters.length() != LENGTH) throw new IllegalArgumentException(Invitation.PART);
        byte[] bytes = new byte[BYTES];
        int left = 0, bits = 0, at = 0;
        for (int i = 0; i < LENGTH; i++) {
            int value = LETTERS.indexOf(letters.charAt(i));
            if (value < 0) throw new IllegalArgumentException(Invitation.PART);
            left = left << 5 | value;
            bits += 5;
            if (bits < 8) continue;
            bits -= 8;
            bytes[at++] = (byte) (left >> bits);
            left &= (1 << bits) - 1;
        }
        if (left != 0) throw new IllegalArgumentException(Invitation.PART);
        return new Secret(bytes);
    }

    /** The secret itself: for the screen, the clipboard and the file of a server, never for a log. */
    public String text() {
        StringBuilder text = new StringBuilder();
        int left = 0, bits = 0;
        for (byte b : bytes) {
            left = left << 8 | b & 255;
            bits += 8;
            while (bits >= 5) {
                bits -= 5;
                text.append(LETTERS.charAt(left >> bits & 31));
            }
            left &= (1 << bits) - 1;
        }
        return text.append(LETTERS.charAt(left << 5 - bits & 31)).toString();
    }

    /** The 32 bytes that the handshake asks for. */
    byte[] key() throws GeneralSecurityException {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        sha.update("Blockgine invitation".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        return sha.digest(bytes);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Secret secret && MessageDigest.isEqual(bytes, secret.bytes);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(bytes);
    }

    /** Not the secret, because this is what ends in a log. */
    @Override
    public String toString() {
        return "secret";
    }
}
