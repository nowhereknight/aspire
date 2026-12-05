package com.ajinusa.aspire.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

import com.ajinusa.aspire.util.Texts;

/**
 * Writes and reads audit_log (English text only).
 *
 * Takes the caller's Connection so the audit entry is saved in the same
 * transaction as the change it describes: both are saved, or neither.
 * The time comes from the app's clock (so tests can control it and the
 * sign-in cooldown always compares like with like).
 *
 * NEVER pass passwords or password hashes in any field.
 */
public class AuditDao {

    /** audit_log.typed_id and details sizes (see db/01). */
    public static final int MAX_TYPED_ID = 20;
    private static final int MAX_DETAILS_BYTES = 2000;

    private final Clock clock;

    public AuditDao() {
        this(com.ajinusa.aspire.util.AppClock.INSTANCE); // real time (moved only by a tester on a dev server)
    }

    public AuditDao(Clock clock) {
        this.clock = clock;
    }

    /** The app's current time as a database timestamp. */
    public Timestamp now() {
        return Timestamp.from(clock.instant());
    }

    /**
     * @param actorId  who acted (null for system jobs and failed sign-ins)
     * @param typedId  ID typed at sign-in (sign-in actions only; cut to 20 characters)
     * @param action   short code, e.g. LOGIN_OK, SECTION_UPDATE
     * @param entity   what was affected, e.g. SECTION, EMPLOYEE (may be null)
     * @param entityId its ID (may be null)
     * @param details  English text for people reading the log (may be null)
     */
    public void log(Connection conn, Long actorId, String typedId, String action, String entity,
                    Long entityId, String details) throws SQLException {
        String sql = "INSERT INTO audit_log (logged_at, actor_id, typed_id, action, entity, entity_id, details) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setTimestamp(1, now());
            setLong(ps, 2, actorId);
            ps.setString(3, Texts.fitChars(typedId, MAX_TYPED_ID));
            ps.setString(4, action);
            ps.setString(5, entity);
            setLong(ps, 6, entityId);
            ps.setString(7, Texts.fitBytes(details, MAX_DETAILS_BYTES));
            ps.executeUpdate();
        }
    }

    /** Time of the last successful sign-in for this typed ID, or null. */
    public Timestamp lastLoginOk(Connection conn, String typedId) throws SQLException {
        String sql = "SELECT MAX(logged_at) FROM audit_log WHERE typed_id = ? AND action = 'LOGIN_OK'";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, typedId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getTimestamp(1);
            }
        }
    }

    /** The most recent failed sign-ins for this typed ID after a given time, newest first. */
    public List<Timestamp> recentFailures(Connection conn, String typedId, Timestamp after, int limit)
            throws SQLException {
        String sql = "SELECT logged_at FROM audit_log WHERE typed_id = ? AND action = 'LOGIN_FAIL' "
                + "AND logged_at > ? ORDER BY logged_at DESC FETCH FIRST ? ROWS ONLY";
        List<Timestamp> out = new ArrayList<Timestamp>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, typedId);
            ps.setTimestamp(2, after);
            ps.setInt(3, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getTimestamp(1));
                }
            }
        }
        return out;
    }

    static void setLong(PreparedStatement ps, int index, Long value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.NUMERIC);
        } else {
            ps.setLong(index, value);
        }
    }
}
