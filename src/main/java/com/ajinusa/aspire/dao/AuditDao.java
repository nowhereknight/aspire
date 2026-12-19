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
                + "AND logged_at > ? ORDER BY logged_at DESC LIMIT ?";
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

    // ---------- Audit log screen (owner, 2026-12-11; ADMIN, read only) ----------

    /** Columns the audit log list can be sorted by. */
    public static final List<String> SORT_KEYS = java.util.Arrays.asList("when", "user", "action", "record");

    /** "No person": actions ASPIRE did by itself and failed sign-ins (actor_id empty). */
    public static final long NOBODY = 0L;

    /** What to show: all optional (null = any). Dates are inclusive. */
    public static final class Filter {
        public Long actorId;          // a person, or NOBODY
        public String action;
        public java.time.LocalDate from;
        public java.time.LocalDate to;
        public String text;           // part of the details, the record or the typed sign-in ID
    }

    /** A person in the User filter. */
    public static final class Actor {
        private final long employeeId;
        private final String associateId;
        private final String name;
        public Actor(long employeeId, String associateId, String name) {
            this.employeeId = employeeId;
            this.associateId = associateId;
            this.name = name;
        }
        public long getEmployeeId() { return employeeId; }
        public String getAssociateId() { return associateId; }
        public String getName() { return name; }
    }

    /** People who appear in the log (as actor), A-Z: the choices of the User filter. */
    public List<Actor> actors(Connection conn) throws SQLException {
        String sql = "SELECT e.employee_id, e.associate_id, " + NameColumns.lastFirst("e") + " FROM employee e "
                + "WHERE e.employee_id IN (SELECT DISTINCT actor_id FROM audit_log WHERE actor_id IS NOT NULL) "
                + "ORDER BY " + NameColumns.last("e") + ", " + NameColumns.first("e") + ", e.employee_id";
        List<Actor> out = new ArrayList<Actor>();
        try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(new Actor(rs.getLong(1), rs.getString(2), rs.getString(3)));
            }
        }
        return out;
    }

    /** Every action code in the log, A-Z: the choices of the Action filter. */
    public List<String> actions(Connection conn) throws SQLException {
        List<String> out = new ArrayList<String>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT DISTINCT action FROM audit_log ORDER BY action");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(rs.getString(1));
            }
        }
        return out;
    }

    /** One batch of the log, filtered and sorted on the server (sort key from SORT_KEYS only). */
    public com.ajinusa.aspire.model.Page<com.ajinusa.aspire.model.AuditRow> search(
            Connection conn, Filter f, com.ajinusa.aspire.model.PageRequest req) throws SQLException {
        StringBuilder where = new StringBuilder("WHERE 1 = 1 ");
        List<Object> params = new ArrayList<Object>();
        if (f.actorId != null) {
            if (f.actorId == NOBODY) {
                where.append("AND a.actor_id IS NULL ");
            } else {
                where.append("AND a.actor_id = ? ");
                params.add(f.actorId);
            }
        }
        if (f.action != null) {
            where.append("AND a.action = ? ");
            params.add(f.action);
        }
        if (f.from != null) {
            where.append("AND a.logged_at >= ? ");
            params.add(Timestamp.valueOf(f.from.atStartOfDay()));
        }
        if (f.to != null) {
            where.append("AND a.logged_at < ? "); // to the end of that day
            params.add(Timestamp.valueOf(f.to.plusDays(1).atStartOfDay()));
        }
        if (f.text != null) {
            where.append("AND (UPPER(a.details) LIKE ? OR UPPER(a.entity) LIKE ? OR UPPER(a.typed_id) LIKE ?) ");
            String like = "%" + f.text.toUpperCase() + "%";
            params.add(like);
            params.add(like);
            params.add(like);
        }
        String from = "FROM audit_log a LEFT JOIN employee e ON e.employee_id = a.actor_id ";

        long total;
        try (PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) " + from + where)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                total = rs.getLong(1);
            }
        }
        com.ajinusa.aspire.model.PageRequest page = req.within(total);
        String dir = page.isAscending() ? "ASC" : "DESC";
        String order;
        if ("user".equals(page.getSort())) {
            // Nobody (ASPIRE / failed sign-in) at the end either way.
            order = "(" + NameColumns.last("e") + ") IS NULL, " + NameColumns.last("e") + " " + dir + ", " + NameColumns.first("e") + " " + dir
                    + ", a.logged_at DESC";
        } else if ("action".equals(page.getSort())) {
            order = "a.action " + dir + ", a.logged_at DESC";
        } else if ("record".equals(page.getSort())) {
            order = "(a.entity) IS NULL, a.entity " + dir + ", a.entity_id " + dir + ", a.logged_at DESC";
        } else {
            order = "a.logged_at " + dir;
        }
        String sql = "SELECT a.audit_id, a.logged_at, e.associate_id, "
                + "CASE WHEN e.employee_id IS NULL THEN NULL ELSE " + NameColumns.lastFirst("e") + " END, "
                + "a.typed_id, a.action, a.entity, a.entity_id, a.details " + from + where
                + "ORDER BY " + order + ", a.audit_id " + dir + " LIMIT ?, ?";
        List<com.ajinusa.aspire.model.AuditRow> rows = new ArrayList<com.ajinusa.aspire.model.AuditRow>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            int i = bind(ps, params);
            ps.setInt(i++, page.getOffset());
            ps.setInt(i, page.getSize());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long entityId = rs.getLong(8);
                    Long eid = rs.wasNull() ? null : entityId;
                    rows.add(new com.ajinusa.aspire.model.AuditRow(rs.getLong(1),
                            rs.getTimestamp(2).toLocalDateTime(), rs.getString(3), rs.getString(4), rs.getString(5),
                            rs.getString(6), rs.getString(7), eid, rs.getString(9)));
                }
            }
        }
        return new com.ajinusa.aspire.model.Page<com.ajinusa.aspire.model.AuditRow>(rows, total, page);
    }

    private static int bind(PreparedStatement ps, List<Object> params) throws SQLException {
        int i = 1;
        for (Object p : params) {
            if (p instanceof Long) {
                ps.setLong(i++, (Long) p);
            } else if (p instanceof Timestamp) {
                ps.setTimestamp(i++, (Timestamp) p);
            } else {
                ps.setString(i++, (String) p);
            }
        }
        return i;
    }

    static void setLong(PreparedStatement ps, int index, Long value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.NUMERIC);
        } else {
            ps.setLong(index, value);
        }
    }
}
