package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.dao.EmployeeDao.Account;
import com.ajinusa.aspire.dao.ShiftDao;
import com.ajinusa.aspire.dao.StructureDao;
import com.ajinusa.aspire.model.LineRow;
import com.ajinusa.aspire.model.Page;
import com.ajinusa.aspire.model.PageRequest;
import com.ajinusa.aspire.model.PersonName;
import com.ajinusa.aspire.model.Role;
import com.ajinusa.aspire.model.ShiftOption;
import com.ajinusa.aspire.model.UserRow;
import com.ajinusa.aspire.util.KoreanNames;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.PasswordHasher;
import com.ajinusa.aspire.util.Texts;
import com.ajinusa.aspire.util.UserException;

/**
 * Users screens (ADMIN): role, shift, the lines a TL leads, the SV a TL reports
 * to, and passwords. Also "change my password" for every signed-in person.
 *
 * Rules:
 *  - Only TLs are given lines and a "reports to" SV; for any other role both are cleared.
 *    An SV's lines are those of their TLs (see EmployeeDao.scope).
 *  - Setting the role to OPERATOR removes the password (operators never sign in).
 *  - Nobody changes their own role (so the last ADMIN cannot lock everyone out).
 *  - Terminated employees cannot be given a password.
 * Every change is audited (never the password itself).
 */
public class UserService {

    private static final String TERMINATED = "TERMINATED";

    private final DataSource dataSource;
    private final AuditDao auditDao;
    private final EmployeeDao employeeDao = new EmployeeDao();
    private final ShiftDao shiftDao = new ShiftDao();
    private final StructureDao structureDao = new StructureDao();
    private final com.ajinusa.aspire.dao.AreaDao areaDao = new com.ajinusa.aspire.dao.AreaDao();

    public UserService(DataSource dataSource) {
        this(dataSource, new AuditDao());
    }

    public UserService(DataSource dataSource, AuditDao auditDao) {
        this.dataSource = dataSource;
        this.auditDao = auditDao;
    }

    // ------------------------------------------------------------ reading

    public Page<UserRow> search(String search, String status, boolean signInOnly, PageRequest req)
            throws SQLException {
        return search(search, status, signInOnly, null, null, req);
    }

    /** Users list with the department and role filters (null = all). */
    public Page<UserRow> search(String search, String status, boolean signInOnly, String department, String role,
                                PageRequest req) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return employeeDao.searchUsers(conn, Texts.clean(search), status, signInOnly, department, role, req);
        }
    }

    /** Departments in use, A-Z (Users filter). */
    public List<String> departments() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return employeeDao.departments(conn);
        }
    }

    public UserRow user(long employeeId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            UserRow u = employeeDao.findUser(conn, employeeId);
            if (u == null) {
                throw new UserException("error.notFound.text");
            }
            return u;
        }
    }

    public Set<Long> lineIds(long employeeId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return employeeDao.lineIds(conn, employeeId);
        }
    }

    public List<ShiftOption> shifts() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return shiftDao.active(conn);
        }
    }

    // ------------------------------------------------------------ changes

    /** Active SVs a TL can report to. */
    public List<UserRow> supervisors() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return employeeDao.activeSupervisors(conn);
        }
    }

    /** The TLs who report to this SV. */
    public List<UserRow> team(long supervisorId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return employeeDao.teamOf(conn, supervisorId);
        }
    }

    /**
     * Saves role, shift (null/blank = none), led lines and "reports to" for one employee.
     *
     * Org rules (owner, 2026-11-24):
     *  - Only TLs get lines; they lead them on their own shift, so a TL with lines needs a shift.
     *  - One active TL per line per shift.
     *  - A TL reports to one SV (or none yet); other roles report to nobody.
     *  - An SV with TLs reporting to them keeps the SV role until those TLs are moved.
     *
     * Lines and "reports to" for someone who is not (and was not) a TL are refused with a
     * message, never silently dropped (owner, 2026-11-30: "Saved" while nothing was saved
     * was misleading). Changing a TL to another role does clear them, and says so.
     *
     * @param actorId      the ADMIN making the change
     * @param supervisorId the SV this TL reports to (null = none)
     * @return the message to show: saved, saved with lines cleared, or nothing changed
     */
    public Msg updateProfile(final long actorId, final long employeeId, final String role, String shiftCode,
                             final Collection<Long> lineIds, final Long supervisorId) throws SQLException {
        if (!Role.isValid(role)) {
            throw new UserException("error.invalidInput");
        }
        final String shift = Texts.clean(shiftCode);
        final boolean tl = Role.leadsLines(role);
        final Set<Long> lines = tl ? new LinkedHashSet<Long>(lineIds) : new LinkedHashSet<Long>();
        final Long supId = tl ? supervisorId : null;

        return Tx.run(dataSource, new Tx.Work<Msg>() {
            @Override
            public Msg run(Connection conn) throws SQLException {
                UserRow u = employeeDao.findUser(conn, employeeId);
                if (u == null) {
                    throw new UserException("error.notFound.text");
                }
                // Lines or a supervisor chosen for someone who is not a team leader.
                if (!tl && !u.isTl() && (!lineIds.isEmpty() || supervisorId != null)) {
                    throw new UserException("user.linesTlOnly");
                }
                boolean clearsTlData = !tl && u.isTl()
                        && (!u.getLineNames().isEmpty() || u.getSupervisorId() != null);
                if (actorId == employeeId && !role.equals(u.getRole())) {
                    throw new UserException("user.ownRole");
                }
                if (shift != null && !shiftDao.isActive(conn, shift)) {
                    throw new UserException("error.invalidInput");
                }
                if (u.isSv() && !Role.SV.equals(role) && u.getTeamSize() > 0) {
                    throw new UserException("user.svHasTeam", u.getTeamSize());
                }
                // An area supervisor keeps role and shift until their areas have someone else.
                if (u.isSv() && (!Role.SV.equals(role) || !same(shift, u.getShiftCode()))) {
                    int areas = areaDao.areasOf(conn, employeeId);
                    if (areas > 0) {
                        throw new UserException("user.svHasAreas", areas);
                    }
                }
                if (!lines.isEmpty() && shift == null) {
                    throw new UserException("user.tlNeedsShift");
                }

                // "Reports to": must be an active SV (an unchanged choice is kept even if
                // that SV has since left, so ADMIN can still save other changes).
                String supText = "-";
                if (supId != null) {
                    if (supId == employeeId) {
                        throw new UserException("error.invalidInput");
                    }
                    UserRow sup = employeeDao.findUser(conn, supId);
                    boolean unchanged = supId.equals(u.getSupervisorId());
                    if (sup == null || (!unchanged && !(sup.isSv() && sup.isActive()))) {
                        throw new UserException("error.invalidInput");
                    }
                    supText = sup.getAssociateId();
                }

                Set<Long> oldLines = employeeDao.lineIds(conn, employeeId);
                boolean shiftChanged = !same(shift, u.getShiftCode());
                List<String> lineNames = new ArrayList<String>();
                for (Long lineId : lines) {
                    LineRow line = structureDao.findLine(conn, lineId);
                    if (line == null) {
                        throw new UserException("error.invalidInput");
                    }
                    lineNames.add(line.getName());
                    // One active TL per line per shift. Checked for lines that are new to
                    // this TL (or all of them if the shift changes).
                    if (u.isActive() && (shiftChanged || !oldLines.contains(lineId))) {
                        String other = employeeDao.otherLeader(conn, lineId, shift, employeeId);
                        if (other != null) {
                            throw new UserException("user.lineTaken", line.getName(), other);
                        }
                    }
                }

                List<String> changes = new ArrayList<String>();
                if (!role.equals(u.getRole())) {
                    changes.add("role " + u.getRole() + " -> " + role);
                }
                if (shiftChanged) {
                    changes.add("shift " + dash(u.getShiftCode()) + " -> " + dash(shift));
                }
                if (!oldLines.equals(lines)) {
                    java.util.Collections.sort(lineNames);
                    changes.add("lines " + dash(u.getLineNames()) + " -> "
                            + (lineNames.isEmpty() ? "-" : String.join(", ", lineNames)));
                }
                if (!same(supId, u.getSupervisorId())) {
                    changes.add("reports to " + (u.getSupervisor() == null ? "-" : u.getSupervisor().getAssociateId())
                            + " -> " + supText);
                }
                boolean dropPassword = Role.OPERATOR.equals(role) && u.isPasswordSet();
                if (dropPassword) {
                    changes.add("password removed (operators do not sign in)");
                }
                if (changes.isEmpty()) {
                    return Msg.of("user.nothingChanged");
                }
                employeeDao.updateProfile(conn, employeeId, role, shift, supId);
                employeeDao.replaceLines(conn, employeeId, lines);
                if (dropPassword) {
                    employeeDao.setPasswordHash(conn, employeeId, null);
                }
                auditDao.log(conn, actorId, null, "USER_UPDATE", "EMPLOYEE", employeeId,
                        "Employee " + u.getAssociateId() + ": " + String.join("; ", changes));
                return clearsTlData ? Msg.of("user.savedTlCleared") : Msg.of("common.saved");
            }
        });
    }

    /**
     * ADMIN types how a Korean name is spelled in English letters (owner, 2026-11-30),
     * or leaves both boxes blank to go back to ASPIRE's automatic spelling.
     * Only for names that ADP gives in Korean letters (others come from ADP as they are).
     */
    public void setEnglishName(final long actorId, final long employeeId, String lastText, String firstText)
            throws SQLException {
        final String last = Texts.clean(lastText);
        final String first = Texts.clean(firstText);
        if ((last == null) != (first == null)) {
            throw new UserException("user.englishNameBoth");
        }
        if (KoreanNames.hasKorean(last) || KoreanNames.hasKorean(first)) {
            throw new UserException("user.englishNameLetters");
        }
        if ((last != null && last.length() > 80) || (first != null && first.length() > 80)) {
            throw new UserException("error.invalidInput");
        }
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                UserRow u = employeeDao.findUser(conn, employeeId);
                if (u == null) {
                    throw new UserException("error.notFound.text");
                }
                PersonName now = u.getSpellings();
                if (!now.isKorean()) {
                    throw new UserException("error.invalidInput");
                }
                boolean typed = last != null;
                String newLast = typed ? last : KoreanNames.surname(now.getLastKo());
                String newFirst = typed ? first : KoreanNames.given(now.getFirstKo());
                if (newLast.equals(now.getLast()) && newFirst.equals(now.getFirst()) && typed == now.isTyped()) {
                    return null;
                }
                employeeDao.updateEnglishName(conn, employeeId, newLast, newFirst, typed);
                auditDao.log(conn, actorId, null, "USER_UPDATE", "EMPLOYEE", employeeId,
                        "Employee " + u.getAssociateId() + ": name in English letters " + now.getLast() + ", "
                        + now.getFirst() + " -> " + newLast + ", " + newFirst + (typed ? " (typed)" : " (automatic)"));
                return null;
            }
        });
    }

    /** ADMIN sets (or resets) someone's password. */
    public void setPassword(final Long actorId, final long employeeId, String password, String confirm)
            throws SQLException {
        checkConfirm(password, confirm);
        final String hash = PasswordHasher.hash(password); // also checks the password rules
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                UserRow u = employeeDao.findUser(conn, employeeId);
                if (u == null) {
                    throw new UserException("error.notFound.text");
                }
                savePassword(conn, actorId, employeeId, u.getAssociateId(), u.getStatus(), u.getRole(), hash,
                        "Password set by ADMIN");
                return null;
            }
        });
    }

    /** A signed-in person changes their own password (must type the current one). */
    public void changeOwnPassword(final long employeeId, String current, String password, String confirm)
            throws SQLException {
        checkConfirm(password, confirm);
        PasswordHasher.validate(password);
        try (Connection conn = dataSource.getConnection()) {
            Account account = employeeDao.findAccount(conn, employeeId);
            if (account == null || !PasswordHasher.matches(current, account.passwordHash)) {
                throw new UserException("password.currentWrong");
            }
        }
        final String hash = PasswordHasher.hash(password);
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                employeeDao.setPasswordHash(conn, employeeId, hash);
                auditDao.log(conn, employeeId, null, "PASSWORD_CHANGE", "EMPLOYEE", employeeId,
                        "Changed own password");
                return null;
            }
        });
    }

    /**
     * Command-line tool (first ADMIN): sets a password by Associate ID and
     * optionally the role, on a connection the tool provides. Audited with no actor.
     */
    public void setPasswordFromTool(Connection conn, String associateId, String password, String role)
            throws SQLException {
        if (role != null && !Role.canSignIn(role)) {
            throw new UserException("error.invalidInput");
        }
        String hash = PasswordHasher.hash(password);
        boolean oldAutoCommit = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try {
            Account account = employeeDao.findAccountByAssociateId(conn,
                    com.ajinusa.aspire.util.AssociateIds.normalize(associateId));
            if (account == null) {
                throw new UserException("error.notFound.text");
            }
            UserRow u = employeeDao.findUser(conn, account.employeeId);
            String newRole = role != null ? role : u.getRole();
            if (!newRole.equals(u.getRole())) {
                if (u.isSv() && u.getTeamSize() > 0) {
                    throw new UserException("user.svHasTeam", u.getTeamSize());
                }
                if (u.isSv() && areaDao.areasOf(conn, account.employeeId) > 0) {
                    throw new UserException("user.svHasAreas", areaDao.areasOf(conn, account.employeeId));
                }
                // Lines and "reports to" belong to TLs only; leave them for a TL, clear otherwise.
                boolean tl = Role.leadsLines(newRole);
                employeeDao.updateProfile(conn, account.employeeId, newRole, u.getShiftCode(),
                        tl ? u.getSupervisorId() : null);
                if (!tl) {
                    employeeDao.replaceLines(conn, account.employeeId, java.util.Collections.<Long>emptyList());
                }
                auditDao.log(conn, null, null, "USER_UPDATE", "EMPLOYEE", account.employeeId,
                        "Employee " + associateId + ": role " + u.getRole() + " -> " + newRole + " (command-line tool)");
            }
            savePassword(conn, null, account.employeeId, associateId, u.getStatus(), newRole, hash,
                    "Password set with the command-line tool");
            conn.commit();
        } catch (SQLException | RuntimeException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(oldAutoCommit);
        }
    }

    private void savePassword(Connection conn, Long actorId, long employeeId, String associateId, String status,
                              String role, String hash, String what) throws SQLException {
        if (TERMINATED.equals(status)) {
            throw new UserException("user.terminatedNoPassword");
        }
        if (!Role.canSignIn(role)) {
            throw new UserException("user.operatorNoPassword");
        }
        employeeDao.setPasswordHash(conn, employeeId, hash);
        auditDao.log(conn, actorId, null, "PASSWORD_SET", "EMPLOYEE", employeeId,
                what + " for employee " + associateId);
    }

    private static void checkConfirm(String password, String confirm) {
        if (password == null || !password.equals(confirm)) {
            throw new UserException("password.mismatch");
        }
    }

    private static boolean same(Object a, Object b) {
        return a == null ? b == null : a.equals(b);
    }

    private static String dash(String s) {
        return s == null || s.isEmpty() ? "-" : s;
    }
}
