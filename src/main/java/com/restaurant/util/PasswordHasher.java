package com.restaurant.util;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Salted PBKDF2 password hashing.
 *
 * <p>Stored format (the same string is understood by the web demo):</p>
 * <pre>pbkdf2_sha256$&lt;iterations&gt;$&lt;base64 salt&gt;$&lt;base64 hash&gt;</pre>
 *
 * <p>Passwords that were saved before hashing was introduced (plain text,
 * e.g. the two manager rows in {@code schema.sql}) are still accepted once;
 * {@link #needsRehash(String)} tells the login flow to replace them with a
 * hash straight after a successful sign-in.</p>
 *
 * <p><b>Single Responsibility:</b> this class only creates and checks hashes.</p>
 */
public final class PasswordHasher {

    private static final String PREFIX     = "pbkdf2_sha256";
    private static final String ALGORITHM  = "PBKDF2WithHmacSHA256";
    private static final int    ITERATIONS = 600_000;   // OWASP 2023 guidance for PBKDF2-HMAC-SHA256
    private static final int    SALT_BYTES = 16;
    private static final int    KEY_BITS   = 256;

    private static final SecureRandom RANDOM = new SecureRandom();

    private PasswordHasher() {}

    /** Hashes a plain-text password with a fresh random salt. */
    public static String hash(String password) {
        if (password == null) throw new IllegalArgumentException("Password must not be null");
        byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        byte[] key = derive(password, salt, ITERATIONS);
        Base64.Encoder b64 = Base64.getEncoder();
        return PREFIX + "$" + ITERATIONS + "$" + b64.encodeToString(salt) + "$" + b64.encodeToString(key);
    }

    /**
     * Checks a candidate password against a stored value.
     * Works for PBKDF2 hashes and for legacy plain-text values.
     */
    public static boolean verify(String candidate, String stored) {
        if (candidate == null || stored == null) return false;
        if (!isHashed(stored)) {
            // Legacy plain-text row — constant-time comparison
            return MessageDigest.isEqual(
                    candidate.getBytes(StandardCharsets.UTF_8),
                    stored.getBytes(StandardCharsets.UTF_8));
        }
        String[] parts = stored.split("\\$");
        if (parts.length != 4) return false;
        try {
            int iterations = Integer.parseInt(parts[1]);
            byte[] salt     = Base64.getDecoder().decode(parts[2]);
            byte[] expected = Base64.getDecoder().decode(parts[3]);
            byte[] actual   = derive(candidate, salt, iterations);
            return MessageDigest.isEqual(expected, actual);
        } catch (IllegalArgumentException e) {
            return false;   // malformed number or Base64
        }
    }

    /** True when the stored value is a PBKDF2 hash produced by this class. */
    public static boolean isHashed(String stored) {
        return stored != null && stored.startsWith(PREFIX + "$");
    }

    /** True when the stored value is plain text or uses fewer iterations than today's setting. */
    public static boolean needsRehash(String stored) {
        if (!isHashed(stored)) return true;
        String[] parts = stored.split("\\$");
        try {
            return parts.length != 4 || Integer.parseInt(parts[1]) < ITERATIONS;
        } catch (NumberFormatException e) {
            return true;
        }
    }

    private static byte[] derive(String password, byte[] salt, int iterations) {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS);
        try {
            return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PBKDF2 is not available in this JVM", e);
        } finally {
            spec.clearPassword();
        }
    }

    /** Prints a hash for a password — handy for writing seed SQL. */
    public static void main(String[] args) {
        if (args.length == 0) {
            System.out.println("Usage: PasswordHasher <password> [<password> ...]");
            return;
        }
        for (String pwd : args) System.out.println(pwd + " -> " + hash(pwd));
    }
}
