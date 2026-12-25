package dev.deritu.blockgine.net;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.HexFormat;
import javax.crypto.KeyAgreement;

/** A pair of X25519 keys. The one of a player stays in a file of this computer, so that nobody else can come back with the same name. */
public final class PlayerKey {
    static final int SIZE = 32;
    /** What Java writes around the 32 bytes of a key of X25519 (RFC 8410). */
    private static final byte[] PRIVATE = HexFormat.of().parseHex("302e020100300506032b656e04220420"), PUBLIC = HexFormat.of().parseHex("302a300506032b656e032100");
    private final PrivateKey secret;
    final byte[] open;

    private PlayerKey(PrivateKey secret, byte[] open) {
        this.secret = secret;
        this.open = open;
    }

    /** One that nobody has seen before. */
    public static PlayerKey random() {
        try {
            KeyPair pair = KeyPairGenerator.getInstance("X25519").generateKeyPair();
            byte[] encoded = pair.getPublic().getEncoded();
            return new PlayerKey(pair.getPrivate(), Arrays.copyOfRange(encoded, encoded.length - SIZE, encoded.length));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("This Java has no X25519", e);
        }
    }

    static PlayerKey of(byte[] bytes) throws GeneralSecurityException {
        byte[] encoded = Arrays.copyOf(PRIVATE, PRIVATE.length + SIZE), base = new byte[SIZE];
        System.arraycopy(bytes, 0, encoded, PRIVATE.length, SIZE);
        PrivateKey secret = KeyFactory.getInstance("X25519").generatePrivate(new PKCS8EncodedKeySpec(encoded));
        // The public half is the agreement with the base point.
        base[0] = 9;
        return new PlayerKey(secret, new PlayerKey(secret, base).agree(base));
    }

    /** The key in this file, or a new one written there when there is none or it is damaged. */
    public static PlayerKey open(Path file) throws IOException {
        try {
            if (Files.isRegularFile(file) && Files.size(file) == SIZE) return of(Files.readAllBytes(file));
        } catch (GeneralSecurityException e) {
            // Damaged.
        }
        PlayerKey made = random();
        byte[] encoded = made.secret.getEncoded();
        if (encoded.length != PRIVATE.length + SIZE) throw new IOException("Unknown format of a key");
        writePrivate(file, Arrays.copyOfRange(encoded, PRIVATE.length, encoded.length));
        return made;
    }

    /** Writes a whole file that, where the system can say so, only its owner reads. */
    public static void writePrivate(Path file, byte[] bytes) throws IOException {
        Path folder = file.toAbsolutePath().getParent();
        Files.createDirectories(folder);
        // The system already makes temporary files for their owner only.
        Path temporary = Files.createTempFile(folder, "key", ".tmp");
        try {
            if (Files.getFileStore(temporary).supportsFileAttributeView("posix")) Files.setPosixFilePermissions(temporary, PosixFilePermissions.fromString("rw-------"));
            Files.write(temporary, bytes);
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /** X25519 with the public key of another. A point that gives always the same result is refused by Java. */
    byte[] agree(byte[] other) throws GeneralSecurityException {
        byte[] encoded = Arrays.copyOf(PUBLIC, PUBLIC.length + SIZE);
        System.arraycopy(other, 0, encoded, PUBLIC.length, SIZE);
        KeyAgreement agreement = KeyAgreement.getInstance("X25519");
        agreement.init(secret);
        agreement.doPhase(KeyFactory.getInstance("X25519").generatePublic(new X509EncodedKeySpec(encoded)), true);
        return agreement.generateSecret();
    }

    /** The public half, which says who this is. */
    public String name() {
        return HexFormat.of().formatHex(open);
    }

    @Override
    public String toString() {
        return name();
    }
}
