package com.ajinusa.aspire.util;

import java.nio.charset.StandardCharsets;

import org.mindrot.jbcrypt.BCrypt;

/**
 * Password hashing with bcrypt. (Copied from the uniform app; same rules.)
 *
 * bcrypt turns a password into a one-way "hash": we can check whether a
 * typed password matches, but nobody (including us) can turn the hash back
 * into the password. Each hash includes a random salt, so two people with
 * the same password get different hashes.
 */
public final class PasswordHasher {

    /** Shortest allowed password (same as the uniform app). */
    public static final int MIN_LENGTH = 12;

    /** bcrypt only looks at the first 72 bytes, so longer passwords are refused. */
    public static final int MAX_BYTES = 72;

    /** Work factor: higher = slower to guess. 12 takes roughly a quarter second. */
    private static final int COST = 12;

    /**
     * A hash of a throwaway value. When an employee ID is unknown, we still
     * check the typed password against this so the response takes the same
     * time, and nobody can learn which IDs exist by timing the page.
     */
    private static final String DUMMY_HASH = BCrypt.hashpw("not-a-real-password", BCrypt.gensalt(COST));

    private PasswordHasher() {
    }

    /** Checks the password rules; throws UserException with a translatable message if broken. */
    public static void validate(String password) {
        if (password == null || password.length() < MIN_LENGTH) {
            throw new UserException("password.tooShort", MIN_LENGTH);
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new UserException("password.tooLong");
        }
    }

    /** Returns a new bcrypt hash of the password (after checking the rules). */
    public static String hash(String password) {
        validate(password);
        return BCrypt.hashpw(password, BCrypt.gensalt(COST));
    }

    /**
     * True if the password matches the stored hash. If storedHash is null
     * (no password set), always false, but takes the same time.
     */
    public static boolean matches(String password, String storedHash) {
        String candidate = password == null ? "" : password;
        String hashToCheck = storedHash == null ? DUMMY_HASH : storedHash;
        boolean ok;
        try {
            ok = BCrypt.checkpw(candidate, hashToCheck);
        } catch (IllegalArgumentException e) {
            // Stored value is not a valid bcrypt hash: treat as no match.
            ok = false;
        }
        return ok && storedHash != null;
    }
}
