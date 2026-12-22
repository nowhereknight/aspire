package com.ajinusa.aspire.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.Page;
import com.ajinusa.aspire.model.PageRequest;
import com.ajinusa.aspire.model.PersonName;
import com.ajinusa.aspire.model.Role;
import com.ajinusa.aspire.model.UserRow;

/** SQL for employees, their sign-in details, the lines TLs lead and who they report to. */
public class EmployeeDao {

    /** What sign-in needs to know about an employee. */
    public static final class Account {
        public final long employeeId;
        public final String status;
        public final String role;
        public final String passwordHash;

        Account(long employeeId, String status, String role, String passwordHash) {
            this.employeeId = employeeId;
            this.status = status;
            this.role = role;
            this.passwordHash = passwordHash;
        }
    }

    // ------------------------------------------------------------ sign-in

    /** The account for an Associate ID (exact match), or null. */
    public Account findAccountByAssociateId(Connection conn, String associateId) throws SQLException {
        return account(conn, "WHERE associate_id = ?", associateId, 0);
    }

    /** The account for an employee_id, or null. */
    public Account findAccount(Connection conn, long employeeId) throws SQLException {
        return account(conn, "WHERE employee_id = ?", null, employeeId);
    }

    private Account account(Connection conn, String where, String associateId, long employeeId)
            throws SQLException {
        String sql = "SELECT employee_id, status, role_code, password_hash FROM employee " + where;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            if (associateId != null) {
                ps.setString(1, associateId);
            } else {
                ps.setLong(1, employeeId);
            }
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new Account(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4))
                        : null;
            }
        }
    }

    /** The signed-in person with their line scope, or null if the employee does not exist. */
    public CurrentUser loadCurrentUser(Connection conn, long employeeId) throws SQLException {
        String sql = "SELECT e.employee_id, e.associate_id, " + NameColumns.first("e") + ", "
                + NameColumns.last("e") + ", e.role_code FROM employee e WHERE e.employee_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, employeeId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                String role = rs.getString(5);
                return new CurrentUser(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        role, scope(conn, employeeId, role));
            }
        }
    }

    /**
     * Line scope: line_id -> shift codes this person manages the line on
     * (the management matrix, see model.LineLeaders):
     *  - TL: lines where they are the line's own TL for their shift, plus sublines
     *    without a TL of their own on that shift (they follow their parent line).
     *  - SV: the same, for every TL who reports to them.
     *    TLs who were terminated still count until ADMIN moves their lines, so a
     *    line never drops out of its SV's hands just because its TL left.
     *  - Anyone else: empty.
     * A TL with no shift on record leads nothing (the Users screen prevents it).
     */
    public Map<Long, Set<String>> scope(Connection conn, long employeeId, String role) throws SQLException {
        if (!(Role.TL.equals(role) || Role.SV.equals(role))) {
            return new LinkedHashMap<Long, Set<String>>();
        }
        return new LeaderDao().load(conn).scopeOf(employeeId, Role.SV.equals(role));
    }

    /**
     * Sets the person's password. Since 2026-12-19 it is ONE password shared with AJIN Connect
     * (hr_common.employee), so it changes there too (one list of employees for both apps).
     * Every "Remember me" sign-in of the person is forgotten too (owner, 2026-12-21): a new
     * or removed password must ask for the password again on every browser.
     */
    public void setPasswordHash(Connection conn, long employeeId, String hash) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE hr_common.employee SET password_hash = ?, updated_at = CURRENT_TIMESTAMP WHERE employee_id = ?")) {
            ps.setString(1, hash);
            ps.setLong(2, employeeId);
            ps.executeUpdate();
        }
        new RememberDao().deleteAllFor(conn, employeeId);
    }

    /**
     * Adds ASPIRE's own row for someone in the shared list who has none yet (AJIN Connect added
     * them, ASPIRE has kept nothing about them). Nothing happens if it exists or the person does not.
     * Called before every write to aspire_employee (one list of employees, owner 2026-12-19).
     */
    public void ensureOwn(Connection conn, long employeeId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO aspire_employee (employee_id) SELECT employee_id FROM hr_common.employee "
                + "WHERE employee_id = ? AND NOT EXISTS (SELECT 1 FROM aspire_employee a WHERE a.employee_id = ?)")) {
            ps.setLong(1, employeeId);
            ps.setLong(2, employeeId);
            ps.executeUpdate();
        }
    }

    /** True if ASPIRE's employee import has the person already (they have ASPIRE's own row). */
    public boolean knownToImport(Connection conn, String associateId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*) FROM aspire_employee a JOIN hr_common.employee c ON c.employee_id = a.employee_id "
                + "WHERE c.associate_id = ?")) {
            ps.setString(1, associateId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    /**
     * The home page style the person picked last ("1", "2" or "3"; owner, 2026-12-04:
     * kept from one sign-in to the next). Null = never picked (default style).
     */
    public String homeStyle(Connection conn, long employeeId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT home_style FROM employee WHERE employee_id = ?")) {
            ps.setLong(1, employeeId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    /** Remembers the home page style a person picked ("1", "2" or "3"). A preference: not audited. */
    public void setHomeStyle(Connection conn, long employeeId, String style) throws SQLException {
        ensureOwn(conn, employeeId);
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE aspire_employee SET home_style = ? WHERE employee_id = ?")) {
            ps.setString(1, style);
            ps.setLong(2, employeeId);
            ps.executeUpdate();
        }
    }

    /** The home page background a person picked last ("0" plain, "1"-"3" picture styles), or null. */
    public String homeBackground(Connection conn, long employeeId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT home_background FROM employee WHERE employee_id = ?")) {
            ps.setLong(1, employeeId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    /** Remembers the home page background a person picked. A preference: not audited. */
    public void setHomeBackground(Connection conn, long employeeId, String background) throws SQLException {
        ensureOwn(conn, employeeId);
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE aspire_employee SET home_background = ? WHERE employee_id = ?")) {
            ps.setString(1, background);
            ps.setLong(2, employeeId);
            ps.executeUpdate();
        }
    }

    /** The Plain look's page colour a person picked (owner, 2026-12-11), or null (= white). */
    public String plainTint(Connection conn, long employeeId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT plain_tint FROM employee WHERE employee_id = ?")) {
            ps.setLong(1, employeeId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    /** Remembers the Plain look's page colour. A preference: not audited. */
    public void setPlainTint(Connection conn, long employeeId, String tint) throws SQLException {
        ensureOwn(conn, employeeId);
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE aspire_employee SET plain_tint = ? WHERE employee_id = ?")) {
            ps.setString(1, tint);
            ps.setLong(2, employeeId);
            ps.executeUpdate();
        }
    }

    // ------------------------------------------------------------ ADP import

    /** What the ADP import compares and updates (role and password are never touched by it). */
    public static final class ImportView {
        public final long employeeId;
        public final PersonName name;
        public final String department;
        public final java.time.LocalDate hireDate;
        public final String status;
        public final String shiftCode;
        /** Read only (the import never changes roles): used for notes about TLs and SVs. */
        public final String role;
        /** ADP Position ID on file, or null (owner, 2026-12-21). */
        public final String positionId;

        ImportView(long employeeId, PersonName name, String department,
                   java.time.LocalDate hireDate, String status, String shiftCode, String role, String positionId) {
            this.employeeId = employeeId;
            this.name = name;
            this.department = department;
            this.hireDate = hireDate;
            this.status = status;
            this.shiftCode = shiftCode;
            this.role = role;
            this.positionId = positionId;
        }
    }

    private static final String IMPORT_VIEW_SQL = "SELECT e.employee_id, e.last_name, e.first_name, e.last_name_ko, "
            + "e.first_name_ko, e.name_en_typed_yn, e.department, e.hire_date, e.status, e.shift_code, e.role_code, "
            + "a.position_id FROM employee e LEFT JOIN aspire_employee a ON a.employee_id = e.employee_id ";

    public ImportView findForImport(Connection conn, String associateId) throws SQLException {
        return importView(conn, IMPORT_VIEW_SQL + "WHERE e.associate_id = ?", associateId);
    }

    /**
     * The person with this ADP Position ID (owner, 2026-12-21: the clock-in report "Daily
     * Attendance Total" names people by Position ID, not Associate ID), or null.
     */
    public ImportView findByPositionId(Connection conn, String positionId) throws SQLException {
        return importView(conn, IMPORT_VIEW_SQL + "WHERE a.position_id = ?", positionId);
    }

    private static ImportView importView(Connection conn, String sql, String key) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                java.sql.Date hire = rs.getDate(8);
                return new ImportView(rs.getLong(1), new PersonName(rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), "Y".equals(rs.getString(6))), rs.getString(7),
                        hire == null ? null : hire.toLocalDate(), rs.getString(9), rs.getString(10), rs.getString(11),
                        rs.getString(12));
            }
        }
    }

    /**
     * Stores a person's ADP Position ID (employee import). A Position ID is one person's at a time:
     * whoever had it before loses it. Returns how many other people lost it (0 or 1).
     */
    public int setPositionId(Connection conn, long employeeId, String positionId) throws SQLException {
        ensureOwn(conn, employeeId);
        int cleared;
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE aspire_employee SET position_id = NULL WHERE position_id = ? AND employee_id <> ?")) {
            ps.setString(1, positionId);
            ps.setLong(2, employeeId);
            cleared = ps.executeUpdate();
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE aspire_employee SET position_id = ? WHERE employee_id = ?")) {
            ps.setString(1, positionId);
            ps.setLong(2, employeeId);
            ps.executeUpdate();
        }
        return cleared;
    }

    /**
     * Adds an employee from ADP as an OPERATOR (ADMIN gives other roles on screen).
     * The person may already be in the shared table (AJIN Connect's import added them):
     * then their shared details are updated and only ASPIRE's own row and role are added.
     */
    public long insertFromImport(Connection conn, String associateId, PersonName name,
                                 String department, java.time.LocalDate hireDate, String status, String shiftCode)
            throws SQLException {
        Long id = sharedId(conn, associateId);
        if (id == null) {
            String sql = "INSERT INTO hr_common.employee (last_name, first_name, last_name_ko, first_name_ko, "
                    + "name_en_typed_yn, department, hire_date, status, associate_id) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                bindShared(ps, name, department, hireDate, status);
                ps.setString(9, associateId);
                ps.executeUpdate();
                id = Ids.generated(ps);
            }
        } else {
            updateShared(conn, id, name, department, hireDate, status);
        }
        // ASPIRE's own row may exist already (a look picked before ASPIRE's import saw them).
        ensureOwn(conn, id);
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE aspire_employee SET shift_code = ?, updated_at = CURRENT_TIMESTAMP WHERE employee_id = ?")) {
            ps.setString(1, shiftCode);
            ps.setLong(2, id);
            ps.executeUpdate();
        }
        // OPERATOR, unless ADMIN already gave them an ASPIRE role.
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO hr_common.employee_role (employee_id, app_code, role_code) SELECT ?, 'ASPIRE', ? "
                + "FROM hr_common.employee WHERE employee_id = ? AND NOT EXISTS (SELECT 1 FROM hr_common.employee_role r "
                + "WHERE r.employee_id = ? AND r.app_code = 'ASPIRE')")) {
            ps.setLong(1, id);
            ps.setString(2, Role.OPERATOR);
            ps.setLong(3, id);
            ps.setLong(4, id);
            ps.executeUpdate();
        }
        return id;
    }

    /** The shared number of a person by Associate ID, or null (not in either app yet). */
    private static Long sharedId(Connection conn, String associateId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT employee_id FROM hr_common.employee WHERE associate_id = ?")) {
            ps.setString(1, associateId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Long.valueOf(rs.getLong(1)) : null;
            }
        }
    }

    /** Updates the ADP fields of an employee (never role, password or led lines). */
    public void updateFromImport(Connection conn, long employeeId, PersonName name,
                                 String department, java.time.LocalDate hireDate, String status, String shiftCode)
            throws SQLException {
        updateShared(conn, employeeId, name, department, hireDate, status);
        ensureOwn(conn, employeeId);
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE aspire_employee SET shift_code = ?, updated_at = CURRENT_TIMESTAMP WHERE employee_id = ?")) {
            ps.setString(1, shiftCode);
            ps.setLong(2, employeeId);
            ps.executeUpdate();
        }
    }

    /** The shared details (also AJIN Connect's): names, department, hire date, status. */
    private static void updateShared(Connection conn, long employeeId, PersonName name,
                                     String department, java.time.LocalDate hireDate, String status)
            throws SQLException {
        String sql = "UPDATE hr_common.employee SET last_name = ?, first_name = ?, last_name_ko = ?, "
                + "first_name_ko = ?, name_en_typed_yn = ?, department = ?, hire_date = ?, status = ?, "
                + "updated_at = CURRENT_TIMESTAMP WHERE employee_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            bindShared(ps, name, department, hireDate, status);
            ps.setLong(9, employeeId);
            ps.executeUpdate();
        }
    }

    /** Binds name (1-5), department, hire date and status (6-8). */
    private static void bindShared(PreparedStatement ps, PersonName name, String department,
                                   java.time.LocalDate hireDate, String status) throws SQLException {
        int i = bindName(ps, 1, name);
        ps.setString(i++, department);
        ps.setDate(i++, hireDate == null ? null : java.sql.Date.valueOf(hireDate));
        ps.setString(i, status);
    }

    /** Gives the person this ASPIRE role (exactly one per person; AJIN Connect's roles stay). */
    private static void setRole(Connection conn, long employeeId, String role) throws SQLException {
        try (PreparedStatement del = conn.prepareStatement(
                "DELETE FROM hr_common.employee_role WHERE employee_id = ? AND app_code = 'ASPIRE'")) {
            del.setLong(1, employeeId);
            del.executeUpdate();
        }
        try (PreparedStatement ins = conn.prepareStatement(
                "INSERT INTO hr_common.employee_role (employee_id, app_code, role_code) VALUES (?, 'ASPIRE', ?)")) {
            ins.setLong(1, employeeId);
            ins.setString(2, role);
            ins.executeUpdate();
        }
    }

    /** Saves the English spelling of a name (ADMIN typed it, or back to automatic). */
    public void updateEnglishName(Connection conn, long employeeId, String lastName, String firstName,
                                  boolean typed) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE hr_common.employee SET last_name = ?, first_name = ?, name_en_typed_yn = ?, "
                + "updated_at = CURRENT_TIMESTAMP WHERE employee_id = ?")) {
            ps.setString(1, lastName);
            ps.setString(2, firstName);
            ps.setString(3, typed ? "Y" : "N");
            ps.setLong(4, employeeId);
            ps.executeUpdate();
        }
    }

    /** Binds last, first, last_ko, first_ko, typed from position i; returns the next position. */
    private static int bindName(PreparedStatement ps, int i, PersonName n) throws SQLException {
        ps.setString(i++, n.getLast());
        ps.setString(i++, n.getFirst());
        ps.setString(i++, n.getLastKo());
        ps.setString(i++, n.getFirstKo());
        ps.setString(i++, n.isTyped() ? "Y" : "N");
        return i;
    }

    // ------------------------------------------------------------ users screens

    /**
     * The Users columns. Names are in the screen's language (see NameColumns);
     * columns 18-22 are both stored spellings, for the "Name in English letters" form;
     * column 23 the hire date (Users list, owner 2026-11-30).
     */
    private static String userSelect() {
        return "SELECT e.employee_id, e.associate_id, " + NameColumns.last("e") + ", " + NameColumns.first("e")
            + ", e.department, e.status, "
            + "e.role_code, e.shift_code, CASE WHEN e.password_hash IS NULL THEN 'N' ELSE 'Y' END, "
            + "(SELECT GROUP_CONCAT(l.name ORDER BY l.name SEPARATOR ', ') "
            + "   FROM leader_line ll JOIN line l ON l.line_id = ll.line_id WHERE ll.employee_id = e.employee_id), "
            + "e.supervisor_id, s.associate_id, " + NameColumns.last("s") + ", " + NameColumns.first("s")
            + ", s.status, s.role_code, "
            + "(SELECT COUNT(*) FROM employee t WHERE t.supervisor_id = e.employee_id AND t.role_code = 'TL'), "
            + "e.last_name, e.first_name, e.last_name_ko, e.first_name_ko, e.name_en_typed_yn, e.hire_date "
            + "FROM employee e LEFT JOIN employee s ON s.employee_id = e.supervisor_id ";
    }

    /** Sort by name, in the screen's language. */
    private static String byName(String dir) {
        return NameColumns.last("e") + " " + dir + ", " + NameColumns.first("e") + " " + dir;
    }

    public UserRow findUser(Connection conn, long employeeId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(userSelect() + "WHERE e.employee_id = ?")) {
            ps.setLong(1, employeeId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? toUser(rs) : null;
            }
        }
    }

    /** Sort keys the Users list accepts (anything else falls back to the default). */
    public static final List<String> USER_SORT_KEYS = java.util.Arrays.asList("id", "name", "role", "dept", "hired");

    /**
     * One batch of the Users list.
     *
     * @param search      part of an Associate ID or name (null = everyone)
     * @param status      ACTIVE, TERMINATED or null for both
     * @param signInOnly  true = only roles that sign in (TL, SV, QUALITY, ADMIN)
     */
    public Page<UserRow> searchUsers(Connection conn, String search, String status, boolean signInOnly,
                                     PageRequest req) throws SQLException {
        return searchUsers(conn, search, status, signInOnly, null, null, req);
    }

    /**
     * Same, also filtered by department and role (Users screen).
     *
     * @param department exact department (as ADP writes it), or null for all
     * @param role       one role code (OPERATOR, TL ...), or null for all
     */
    public Page<UserRow> searchUsers(Connection conn, String search, String status, boolean signInOnly,
                                     String department, String role, PageRequest req) throws SQLException {
        // The WHERE clause is assembled ONLY from the fixed pieces below; the
        // person's input always goes in as a ? parameter.
        StringBuilder where = new StringBuilder("WHERE 1 = 1 ");
        List<String> params = new ArrayList<String>();
        if (department != null) {
            where.append("AND e.department = ? ");
            params.add(department);
        }
        if (role != null) {
            where.append("AND e.role_code = ? ");
            params.add(role);
        }
        if (search != null) {
            // Matches the ID or either spelling of the name (English or Korean letters).
            where.append("AND (UPPER(e.associate_id) LIKE ? OR UPPER(e.last_name) LIKE ? OR UPPER(e.first_name) LIKE ? "
                    + "OR e.last_name_ko LIKE ? OR e.first_name_ko LIKE ?) ");
            String like = "%" + search.toUpperCase() + "%";
            params.add(like);
            params.add(like);
            params.add(like);
            params.add("%" + search + "%");
            params.add("%" + search + "%");
        }
        if (status != null) {
            where.append("AND e.status = ? ");
            params.add(status);
        }
        if (signInOnly) {
            where.append("AND e.role_code <> 'OPERATOR' ");
        }

        long total;
        try (PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM employee e " + where)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                total = rs.getLong(1);
            }
        }
        PageRequest page = req.within(total);

        String dir = page.isAscending() ? "ASC" : "DESC";
        String order;
        if ("name".equals(page.getSort())) {
            order = byName(dir);
        } else if ("role".equals(page.getSort())) {
            order = "e.role_code " + dir + ", " + byName("ASC");
        } else if ("dept".equals(page.getSort())) {
            order = "e.department " + dir + ", " + byName("ASC");
        } else if ("hired".equals(page.getSort())) {
            order = "(e.hire_date) IS NULL, e.hire_date " + dir + ", " + byName("ASC"); // no hire date: always at the end
        } else {
            order = "e.associate_id " + dir;
        }
        String sql = userSelect() + where + "ORDER BY " + order + ", e.employee_id "
                + "LIMIT ?, ?";
        List<UserRow> rows = new ArrayList<UserRow>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            int i = bind(ps, params);
            ps.setInt(i++, page.getOffset());
            ps.setInt(i, page.getSize());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(toUser(rs));
                }
            }
        }
        return new Page<UserRow>(rows, total, page);
    }

    /** Every department in use (as ADP writes it), A-Z: the choices of the Users filter. */
    public List<String> departments(Connection conn) throws SQLException {
        List<String> out = new ArrayList<String>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT DISTINCT department FROM employee WHERE department IS NOT NULL ORDER BY department");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(rs.getString(1));
            }
        }
        return out;
    }

    /** Saves role, shift and the SV a TL reports to (null = none). */
    public void updateProfile(Connection conn, long employeeId, String role, String shiftCode, Long supervisorId)
            throws SQLException {
        ensureOwn(conn, employeeId);
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE aspire_employee SET shift_code = ?, supervisor_id = ?, "
                + "updated_at = CURRENT_TIMESTAMP WHERE employee_id = ?")) {
            ps.setString(1, shiftCode);
            if (supervisorId == null) {
                ps.setNull(2, java.sql.Types.BIGINT);
            } else {
                ps.setLong(2, supervisorId);
            }
            ps.setLong(3, employeeId);
            ps.executeUpdate();
        }
        setRole(conn, employeeId, role);
    }

    /** Active team leaders, by name (choices in the management matrix). */
    public List<UserRow> activeTeamLeaders(Connection conn) throws SQLException {
        return users(conn, userSelect() + "WHERE e.role_code = 'TL' AND e.status = 'ACTIVE' "
                + "ORDER BY " + byName("ASC") + ", e.employee_id", null);
    }

    /** Active supervisors, by name (choices for "Reports to"). */
    public List<UserRow> activeSupervisors(Connection conn) throws SQLException {
        return users(conn, userSelect() + "WHERE e.role_code = 'SV' AND e.status = 'ACTIVE' "
                + "ORDER BY " + byName("ASC") + ", e.employee_id", null);
    }

    /** The TLs who report to this SV (terminated ones too, so ADMIN can move their lines). */
    public List<UserRow> teamOf(Connection conn, long supervisorId) throws SQLException {
        return users(conn, userSelect() + "WHERE e.supervisor_id = ? AND e.role_code = 'TL' "
                + "ORDER BY e.status, " + byName("ASC") + ", e.employee_id", supervisorId);
    }

    /**
     * Another ACTIVE TL who already leads this line on this shift, as
     * "associate ID last, first", or null if none (one TL per line per shift).
     */
    public String otherLeader(Connection conn, long lineId, String shiftCode, long notEmployeeId)
            throws SQLException {
        String sql = "SELECT e.associate_id, " + NameColumns.last("e") + ", " + NameColumns.first("e")
                + " FROM leader_line ll "
                + "JOIN employee e ON e.employee_id = ll.employee_id "
                + "WHERE ll.line_id = ? AND e.shift_code = ? AND e.role_code = 'TL' AND e.status = 'ACTIVE' "
                + "AND e.employee_id <> ? ORDER BY e.associate_id";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, lineId);
            ps.setString(2, shiftCode);
            ps.setLong(3, notEmployeeId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) + " " + rs.getString(2) + ", " + rs.getString(3) : null;
            }
        }
    }

    private List<UserRow> users(Connection conn, String sql, Long param) throws SQLException {
        List<UserRow> out = new ArrayList<UserRow>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            if (param != null) {
                ps.setLong(1, param);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(toUser(rs));
                }
            }
        }
        return out;
    }

    /** IDs of the lines this employee leads. */
    public Set<Long> lineIds(Connection conn, long employeeId) throws SQLException {
        Set<Long> out = new LinkedHashSet<Long>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT line_id FROM leader_line WHERE employee_id = ? ORDER BY line_id")) {
            ps.setLong(1, employeeId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getLong(1));
                }
            }
        }
        return out;
    }

    /** Replaces the lines this employee leads with the given ones. */
    public void replaceLines(Connection conn, long employeeId, Collection<Long> lineIds) throws SQLException {
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM leader_line WHERE employee_id = ?")) {
            del.setLong(1, employeeId);
            del.executeUpdate();
        }
        try (PreparedStatement ins = conn.prepareStatement(
                "INSERT INTO leader_line (employee_id, line_id) VALUES (?, ?)")) {
            for (Long lineId : lineIds) {
                ins.setLong(1, employeeId);
                ins.setLong(2, lineId);
                ins.addBatch();
            }
            ins.executeBatch();
        }
    }

    private static int bind(PreparedStatement ps, List<String> params) throws SQLException {
        int i = 1;
        for (String p : params) {
            ps.setString(i++, p);
        }
        return i;
    }

    private static UserRow toUser(ResultSet rs) throws SQLException {
        String lines = rs.getString(10);
        long supId = rs.getLong(11);
        UserRow.Supervisor sup = rs.wasNull() ? null : new UserRow.Supervisor(supId, rs.getString(12),
                rs.getString(13), rs.getString(14), rs.getString(15), rs.getString(16));
        UserRow row = new UserRow(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                rs.getString(6), rs.getString(7), rs.getString(8), "Y".equals(rs.getString(9)),
                lines == null ? "" : lines, sup, rs.getInt(17),
                new PersonName(rs.getString(18), rs.getString(19), rs.getString(20), rs.getString(21),
                        "Y".equals(rs.getString(22))));
        java.sql.Date hired = rs.getDate(23);
        row.setHireDate(hired == null ? null : hired.toLocalDate());
        return row;
    }
}
