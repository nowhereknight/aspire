package com.ajinusa.aspire.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.Base64;
import java.util.List;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.RememberDao;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.dao.EmployeeDao.Account;
import com.ajinusa.aspire.dao.Settings;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.Role;
import com.ajinusa.aspire.model.SignInResult;
import com.ajinusa.aspire.util.AssociateIds;
import com.ajinusa.aspire.util.PasswordHasher;
import com.ajinusa.aspire.util.Texts;

/**
 * Sign-in for TL, SV, QUALITY and ADMIN (employee ID + personal password).
 *
 * Someone may sign in only if ALL are true:
 *  - the employee exists, has a role that signs in, and has a password set
 *  - the typed password matches
 *  - the employee is ACTIVE (with the right password but not ACTIVE, the
 *    person is told "You no longer have access to this system.")
 *
 * Cooldown, not lockout: after LOGIN_MAX_FAILED_ATTEMPTS failures for one
 * typed ID within LOGIN_COOLDOWN_MINUTES, that ID must wait
 * LOGIN_COOLDOWN_MINUTES from its last failure. Counted from audit_log;
 * a successful sign-in starts the count again. While waiting, the password
 * is not even checked.
 *
 * Every attempt is written to audit_log, never the password.
 */
public class AuthService {

    private static final String ACTIVE = "ACTIVE";

    private final DataSource dataSource;
    private final Clock clock;
    private final AuditDao auditDao;
    private final EmployeeDao employeeDao = new EmployeeDao();

    public AuthService(DataSource dataSource) {
        this(dataSource, com.ajinusa.aspire.util.AppClock.INSTANCE); // real time (moved only by a tester on a dev server)
    }

    public AuthService(DataSource dataSource, Clock clock) {
        this.dataSource = dataSource;
        this.clock = clock;
        this.auditDao = new AuditDao(clock);
    }

    /**
     * Checks a sign-in attempt.
     *
     * @param typedId     what was typed in the employee ID box
     * @param fromAddress the browser's network address, for the audit log (may be null)
     */
    public SignInResult signIn(String typedId, String password, String fromAddress) throws SQLException {
        // Same form as the ADP import stores it ("123" -> "0123", upper case).
        String id = AssociateIds.normalize(typedId);
        // The cooldown counts per typed ID (in that form), cut to the column size.
        String key = Texts.fitChars(id, AuditDao.MAX_TYPED_ID);
        String from = fromAddress == null ? "" : " from " + fromAddress;

        try (Connection conn = dataSource.getConnection()) {
            int wait = cooldownMinutesLeft(conn, key);
            if (wait > 0) {
                auditDao.log(conn, null, key, "LOGIN_COOLDOWN", null, null,
                        "Sign-in refused: too many failures, " + wait + " min left" + from);
                return SignInResult.cooldown(wait);
            }

            boolean plausible = AssociateIds.isValid(id);
            Account account = plausible ? employeeDao.findAccountByAssociateId(conn, id) : null;

            String problem = credentialProblem(account);
            // Always run the password check (even when we already know the
            // answer is no) so every attempt takes the same time.
            boolean passwordOk = PasswordHasher.matches(password, problem == null ? account.passwordHash : null);
            if (problem == null && !passwordOk) {
                problem = "wrong password";
            }
            if (problem != null) {
                auditDao.log(conn, null, key, "LOGIN_FAIL", null, null, "Sign-in failed: " + problem + from);
                return SignInResult.failed();
            }
            if (!ACTIVE.equals(account.status)) {
                auditDao.log(conn, null, key, "LOGIN_INACTIVE", "EMPLOYEE", account.employeeId,
                        "Sign-in refused: employee status is " + account.status + from);
                return SignInResult.inactive();
            }
            auditDao.log(conn, account.employeeId, key, "LOGIN_OK", "EMPLOYEE", account.employeeId,
                    "Signed in" + from);
            return SignInResult.ok(account.employeeId);
        }
    }

    /**
     * Re-checks a signed-in person on every request: returns them again if
     * they may still use the app, or null if they were terminated, lost their
     * role, or had their password removed since signing in.
     */
    public CurrentUser loadUser(Long employeeId) throws SQLException {
        if (employeeId == null) {
            return null;
        }
        try (Connection conn = dataSource.getConnection()) {
            Account account = employeeDao.findAccount(conn, employeeId);
            if (credentialProblem(account) != null || !ACTIVE.equals(account.status)) {
                return null;
            }
            return employeeDao.loadCurrentUser(conn, employeeId);
        }
    }

    // ----- "Remember me" (owner, 2026-12-21: lasts one day) -----------------------------

    /** How long a "Remember me" sign-in lasts: one day. */
    public static final int REMEMBER_SECONDS = 24 * 60 * 60;

    private static final SecureRandom RANDOM = new SecureRandom();
    private final RememberDao rememberDao = new RememberDao();

    /**
     * After a successful sign-in with "Remember me" ticked: makes a new random token for the
     * browser's cookie and stores only its hash, valid for REMEMBER_SECONDS. Returns the token.
     */
    public String remember(long employeeId) throws SQLException {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        long now = clock.millis();
        try (Connection conn = dataSource.getConnection()) {
            rememberDao.deleteExpired(conn, new Timestamp(now));
            rememberDao.insert(conn, hash(token), employeeId, new Timestamp(now),
                    new Timestamp(now + REMEMBER_SECONDS * 1000L));
        }
        return token;
    }

    /**
     * Signs someone in from their "Remember me" cookie. Returns the employee, or null when the
     * token is unknown or expired, or the person may no longer sign in (same checks as every
     * request: ACTIVE, a role that signs in, a password). A token that fails is forgotten.
     * Audited LOGIN_REMEMBERED (not LOGIN_OK, so the cooldown count is not touched).
     */
    public Long signInRemembered(String token, String fromAddress) throws SQLException {
        if (token == null || token.isEmpty() || token.length() > 100) {
            return null;
        }
        String tokenHash = hash(token);
        try (Connection conn = dataSource.getConnection()) {
            Long employeeId = rememberDao.findValid(conn, tokenHash, new Timestamp(clock.millis()));
            if (employeeId == null) {
                rememberDao.delete(conn, tokenHash); // expired (or never existed): nothing to keep
                return null;
            }
            Account account = employeeDao.findAccount(conn, employeeId);
            if (credentialProblem(account) != null || !ACTIVE.equals(account.status)) {
                rememberDao.delete(conn, tokenHash);
                return null;
            }
            String from = fromAddress == null ? "" : " from " + fromAddress;
            auditDao.log(conn, employeeId, null, "LOGIN_REMEMBERED", "EMPLOYEE", employeeId,
                    "Signed in by \"Remember me\"" + from);
            return employeeId;
        }
    }

    /** Sign-out: forgets this browser's "Remember me" token (nothing happens for null). */
    public void forget(String token) throws SQLException {
        if (token == null || token.isEmpty() || token.length() > 100) {
            return;
        }
        try (Connection conn = dataSource.getConnection()) {
            rememberDao.delete(conn, hash(token));
        }
    }

    /** SHA-256 of the token, as 64 hex characters (what remember_token stores). */
    static String hash(String token) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(64);
            for (byte b : d) {
                sb.append(String.format("%02x", b & 0xff));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is part of every Java", e);
        }
    }

    /** Idle timeout for a new session, in seconds (setting IDLE_TIMEOUT_MINUTES). */
    public int idleTimeoutSeconds() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return Settings.getInt(conn, Settings.IDLE_TIMEOUT_MINUTES) * 60;
        }
    }

    /**
     * Minutes this typed ID must still wait (0 = may try).
     * Blocked when the last MAX failures (since the last successful sign-in)
     * all happened within COOLDOWN minutes, until COOLDOWN minutes after the
     * newest of them.
     */
    int cooldownMinutesLeft(Connection conn, String key) throws SQLException {
        int max = Settings.getInt(conn, Settings.LOGIN_MAX_FAILED_ATTEMPTS);
        long windowMs = Settings.getInt(conn, Settings.LOGIN_COOLDOWN_MINUTES) * 60_000L;
        if (max < 1) {
            return 0;
        }
        Timestamp lastOk = auditDao.lastLoginOk(conn, key);
        List<Timestamp> failures = auditDao.recentFailures(conn, key,
                lastOk != null ? lastOk : new Timestamp(0L), max);
        if (failures.size() < max) {
            return 0;
        }
        long newest = failures.get(0).getTime();
        long oldest = failures.get(max - 1).getTime();
        if (newest - oldest > windowMs) {
            return 0; // the failures were spread out over more than the window
        }
        long left = newest + windowMs - clock.millis();
        return left <= 0 ? 0 : (int) ((left + 59_999L) / 60_000L); // round up to whole minutes
    }

    /**
     * Null if this account has sign-in details (exists, a role that signs in,
     * a password), otherwise the reason (for the audit log). Status is checked
     * separately, after the password, so a correct password for a non-ACTIVE
     * employee can be told apart.
     */
    private static String credentialProblem(Account account) {
        if (account == null) {
            return "unknown employee ID";
        }
        if (!Role.canSignIn(account.role)) {
            return "role " + account.role + " does not sign in";
        }
        if (account.passwordHash == null) {
            return "no password set";
        }
        return null;
    }
}
