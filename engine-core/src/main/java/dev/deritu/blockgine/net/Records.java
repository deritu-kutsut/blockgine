package dev.deritu.blockgine.net;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.GeneralSecurityException;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Seals or opens the messages of one direction with ChaCha20-Poly1305. The nonce is how many there were before and never travels, so one
 * that was changed, repeated, left out or moved does not open. For a single thread.
 *
 * <p>Before each one goes its head, four bytes that anybody can read and nobody can change: the kind and the length without the tag.
 */
final class Records {
    static final int TAG = 16, HEAD = 4;
    /** {@code END} says that there is nothing else, so that a cut is not taken for a goodbye. */
    static final int DATA = 0, END = 1;
    static final int MAX_LENGTH = (1 << 24) - 1;
    private final SecretKeySpec key;
    private final Cipher cipher;
    private long count;

    Records(byte[] key) throws GeneralSecurityException {
        this.key = new SecretKeySpec(key, "ChaCha20");
        cipher = Cipher.getInstance("ChaCha20-Poly1305");
    }

    static Cipher cipher(int mode, byte[] key, long count, byte[] seen) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("ChaCha20-Poly1305");
        cipher.init(mode, new SecretKeySpec(key, "ChaCha20"), nonce(count));
        cipher.updateAAD(seen);
        return cipher;
    }

    /** The one of Noise: four zeros and the count, with its lowest byte first. */
    private static IvParameterSpec nonce(long count) {
        return new IvParameterSpec(ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putInt(0).putLong(count).array());
    }

    private void next(int mode, int head) throws GeneralSecurityException {
        // At a million messages per second this takes 290,000 years, but the same number twice would open everything.
        if (count == Long.MAX_VALUE) throw new GeneralSecurityException("Too many messages");
        cipher.init(mode, key, nonce(count++));
        cipher.updateAAD(ByteBuffer.allocate(HEAD).putInt(head).flip());
    }

    /** The whole record, with its head. */
    byte[] seal(int kind, byte[] message) throws GeneralSecurityException {
        if (message.length > MAX_LENGTH) throw new GeneralSecurityException("Too long");
        int head = kind << 24 | message.length;
        next(Cipher.ENCRYPT_MODE, head);
        byte[] record = new byte[HEAD + message.length + TAG];
        ByteBuffer.wrap(record).putInt(head);
        cipher.doFinal(message, 0, message.length, record, HEAD);
        return record;
    }

    /** {@code sealed} comes after the head. Throws when it is not the next one of the other end. */
    byte[] open(int head, byte[] sealed) throws GeneralSecurityException {
        next(Cipher.DECRYPT_MODE, head);
        return cipher.doFinal(sealed);
    }
}
