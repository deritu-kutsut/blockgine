package dev.deritu.blockgine.net;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import javax.crypto.KDF;
import javax.crypto.spec.HKDFParameterSpec;

/**
 * The beginning of a connection, which is {@code Noise_XNpsk0_25519_ChaChaPoly_SHA256} of the Noise Protocol Framework (revision 34), with
 * the X25519, HKDF, SHA-256 and ChaCha20-Poly1305 of Java:
 * <pre>
 *   guest to host   psk, e     with the secret of the invitation
 *   host to guest   e, ee
 *   guest to host   s, se      the key of the player, which only the host can read
 * </pre>
 * Why this one: it is a pattern that others have studied and proved, and each part has a reason here. {@code psk0} mixes the secret before
 * anything else, so the first 48 bytes of a stranger are refused before any work with curves. {@code ee} gives forward secrecy: with
 * the secret and the keys of the players, nobody can read later what was recorded. {@code s, se} proves who the player is without a
 * password. Each message ends with a tag over all that was said until then, so both ends know that the other has the same keys: the guest
 * with the second message and the host with the third. The prologue has the version, so both agree on it too. In the end there is one key
 * for each direction, and {@link Records} counts the messages of each one.
 *
 * <p>The first message can be sent again by whoever recorded it. That only makes the host answer: without the key of its {@code e}
 * the third one cannot be made, and until the third nothing reaches the match.
 */
final class Handshake {
    /** Changes with anything here, in {@link Records} or in how they travel. */
    static final int VERSION = 1;
    private static final int KEY = PlayerKey.SIZE, TAG = Records.TAG;
    static final int FIRST = KEY + TAG, SECOND = KEY + TAG, THIRD = KEY + TAG + TAG;
    static final String NAME = "Noise_XNpsk0_25519_ChaChaPoly_SHA256";

    /** The ephemeral key of this end. The host has none until it knows that the guest has the secret. */
    private PlayerKey mine;
    /** The state of Noise: {@code ck}, {@code h}, {@code k} and {@code n}. */
    private byte[] chain, hash, key;
    private long count;
    private byte[] other;
    /** Of the player, once it is proved. */
    private byte[] player;

    Handshake(Secret secret) throws GeneralSecurityException {
        this(secret.key(), ("Blockgine co-op " + VERSION).getBytes(StandardCharsets.US_ASCII));
    }

    Handshake(byte[] secret, byte[] prologue) throws GeneralSecurityException {
        chain = hash = MessageDigest.getInstance("SHA-256").digest(NAME.getBytes(StandardCharsets.US_ASCII));
        mix(prologue);
        byte[] all = derive(secret, 3 * KEY);
        mix(Arrays.copyOfRange(all, KEY, 2 * KEY));
        key(Arrays.copyOfRange(all, 2 * KEY, 3 * KEY));
    }

    byte[] first(PlayerKey ephemeral) throws GeneralSecurityException {
        mine = ephemeral;
        say(mine.open);
        return join(mine.open, seal(new byte[0]));
    }

    void readFirst(byte[] message) throws GeneralSecurityException {
        if (message.length != FIRST) throw new GeneralSecurityException("Size");
        other = Arrays.copyOf(message, KEY);
        say(other);
        open(Arrays.copyOfRange(message, KEY, FIRST));
    }

    byte[] second(PlayerKey ephemeral) throws GeneralSecurityException {
        mine = ephemeral;
        say(mine.open);
        key(derive(mine.agree(other), 2 * KEY), KEY);
        return join(mine.open, seal(new byte[0]));
    }

    void readSecond(byte[] message) throws GeneralSecurityException {
        if (message.length != SECOND) throw new GeneralSecurityException("Size");
        other = Arrays.copyOf(message, KEY);
        say(other);
        key(derive(mine.agree(other), 2 * KEY), KEY);
        open(Arrays.copyOfRange(message, KEY, SECOND));
    }

    byte[] third(PlayerKey who) throws GeneralSecurityException {
        byte[] name = seal(who.open);
        key(derive(who.agree(other), 2 * KEY), KEY);
        return join(name, seal(new byte[0]));
    }

    void readThird(byte[] message) throws GeneralSecurityException {
        if (message.length != THIRD) throw new GeneralSecurityException("Size");
        byte[] who = open(Arrays.copyOf(message, KEY + TAG));
        key(derive(mine.agree(who), 2 * KEY), KEY);
        open(Arrays.copyOfRange(message, KEY + TAG, THIRD));
        player = who;
    }

    /** Who the guest is, for the host and after the third message. */
    String player() {
        return HexFormat.of().formatHex(player);
    }

    /** One key for what the guest sends and another for what the host sends. */
    Records[] records() throws GeneralSecurityException {
        byte[] all = derive(new byte[0], 2 * KEY);
        return new Records[] {new Records(Arrays.copyOf(all, KEY)), new Records(Arrays.copyOfRange(all, KEY, 2 * KEY))};
    }

    /** An ephemeral key travels. With a secret of both, Noise mixes it in the key as well. */
    private void say(byte[] ephemeral) throws GeneralSecurityException {
        mix(ephemeral);
        key(derive(ephemeral, 2 * KEY), KEY);
    }

    private void mix(byte[] data) throws GeneralSecurityException {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        sha.update(hash);
        hash = sha.digest(data);
    }

    /** HKDF as Noise uses it: the first 32 bytes are the next {@code ck}. */
    private byte[] derive(byte[] input, int length) throws GeneralSecurityException {
        byte[] all = KDF.getInstance("HKDF-SHA256").deriveData(HKDFParameterSpec.ofExtract().addSalt(chain).addIKM(input).thenExpand(null, length));
        chain = Arrays.copyOf(all, KEY);
        return all;
    }

    private void key(byte[] all, int from) {
        key(Arrays.copyOfRange(all, from, from + KEY));
    }

    private void key(byte[] next) {
        key = next;
        count = 0;
    }

    private byte[] seal(byte[] plain) throws GeneralSecurityException {
        byte[] sealed = Records.cipher(javax.crypto.Cipher.ENCRYPT_MODE, key, count++, hash).doFinal(plain);
        mix(sealed);
        return sealed;
    }

    private byte[] open(byte[] sealed) throws GeneralSecurityException {
        byte[] plain = Records.cipher(javax.crypto.Cipher.DECRYPT_MODE, key, count++, hash).doFinal(sealed);
        mix(sealed);
        return plain;
    }

    private static byte[] join(byte[] a, byte[] b) {
        byte[] all = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, all, a.length, b.length);
        return all;
    }
}
