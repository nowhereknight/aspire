package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AbsenceDao;
import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.dao.Settings;
import com.ajinusa.aspire.dao.ShiftDao;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.PlannedAbsence;
import com.ajinusa.aspire.model.UserRow;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.AssociateIds;
import com.ajinusa.aspire.util.ShiftClock;
import com.ajinusa.aspire.util.UserException;

/**
 * Planned absences (owner, 2026-12-05; Phase 11): arrive late, leave early, out and back
 * (one date + shift), or whole day(s). Recorded and cancelled by an SV (people of their own
 * shift, or with no shift) or ADMIN; TL / SV / ADMIN see the list. On the roster the person
 * does not count while planned out (their spot shows empty then, so the empty-spot and critical
 * checks see the gap), and whole days off leave them off the copied crew. Nothing is deleted:
 * a cancelled absence stays as CANCELLED. Audited ABSENCE_ADD / ABSENCE_CANCEL.
 */
public class AbsenceService {

    /** Longest whole-days absence recorded at once. */
    static final int MAX_DAYS = 60;
    /** The list: from a week back to this many days ahead. */
    static final int LIST_DAYS_AHEAD = 120;

    private final DataSource dataSource;
    private final Clock clock;
    private final AbsenceDao dao = new AbsenceDao();
    private final EmployeeDao employeeDao = new EmployeeDao();
    private final ShiftDao shiftDao = new ShiftDao();
    private final AuditDao auditDao = new AuditDao();

    public AbsenceService(DataSource dataSource) {
        this(dataSource, AppClock.INSTANCE);
    }

    public AbsenceService(DataSource dataSource, Clock clock) {
        this.dataSource = dataSource;
        this.clock = clock;
    }

    /** Records and cancels: SV or ADMIN. */
    public static boolean mayRecord(CurrentUser user) {
        return user.isAdmin() || user.isSv();
    }

    /** Sees the list: TL, SV or ADMIN. */
    public static boolean maySee(CurrentUser user) {
        return user.isAdmin() || user.isSv() || user.isTl();
    }

    /**
     * What the form sends. Times are minutes from the shift start, one of the slots (every
     * ABSENCE_SLOT_HOURS); the ones a kind does not use are ignored. reason = one of
     * PlannedAbsence.REASONS; note = what "Other" is (required then).
     */
    public static final class Request {
        public Long pickId;
        public String typed;
        public String kind;
        public LocalDate dateFrom;
        public LocalDate dateTo;
        public String shiftCode;
        public Integer fromMin;
        public Integer toMin;
        public String reason;
        public String note;
    }

    /**
     * One time a person may arrive or leave (owner, 2026-12-05: only every 4 hours from the shift
     * start, e.g. 10:30 and 14:30 on days): minutes from the shift start, and its clock time
     * "HH:mm" per shift code (a shift too short for it is left out of the map).
     */
    public static final class Slot {
        private final int min;
        private final Map<String, String> texts = new java.util.LinkedHashMap<String, String>();

        Slot(int min) {
            this.min = min;
        }

        public int getMin() { return min; }
        public Map<String, String> getTexts() { return texts; }
    }

    /** The slots of every active shift, earliest first (the form's time lists). */
    public List<Slot> slots() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            int step = slotMinutes(conn);
            java.util.TreeMap<Integer, Slot> out = new java.util.TreeMap<Integer, Slot>();
            for (com.ajinusa.aspire.model.ShiftOption s : shiftDao.active(conn)) {
                ShiftClock sc = shiftDao.clock(conn, s.getCode());
                for (int m = step; m < sc.length(); m += step) {
                    out.computeIfAbsent(m, Slot::new).getTexts().put(s.getCode(), sc.text(m));
                }
            }
            return new java.util.ArrayList<Slot>(out.values());
        }
    }

    /** Hours between slots (setting ABSENCE_SLOT_HOURS), for the form's hint. */
    public int slotHours() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return slotMinutes(conn) / 60;
        }
    }

    /** The step between slots, in minutes (setting ABSENCE_SLOT_HOURS). */
    private static int slotMinutes(Connection conn) throws SQLException {
        return Math.max(1, Settings.getInt(conn, Settings.ABSENCE_SLOT_HOURS)) * 60;
    }

    /** Inside the shift (not its start or end) and on a slot. */
    private static boolean onSlot(Integer min, int step, int length) {
        return min != null && min > 0 && min < length && min % step == 0;
    }

    /** Records a planned absence. Returns the person's name (for the message). */
    public String record(final CurrentUser user, final Request r) throws SQLException {
        if (!mayRecord(user)) {
            throw new UserException("roster.notAllowed");
        }
        return Tx.run(dataSource, new Tx.Work<String>() {
            @Override
            public String run(Connection conn) throws SQLException {
                UserRow w = person(conn, r.pickId, r.typed);
                if (w == null || !w.isActive()) {
                    throw new UserException("absence.noPerson");
                }
                if (user.isSv()) {
                    UserRow me = employeeDao.findUser(conn, user.getEmployeeId());
                    String mine = me == null ? null : me.getShiftCode();
                    if (mine != null && w.getShiftCode() != null && !mine.equals(w.getShiftCode())) {
                        throw new UserException("absence.otherShift");
                    }
                }
                PlannedAbsence a = new PlannedAbsence();
                a.setEmployeeId(w.getEmployeeId());
                String kind = r.kind == null ? "" : r.kind;
                if (!PlannedAbsence.LATE.equals(kind) && !PlannedAbsence.EARLY.equals(kind)
                        && !PlannedAbsence.OUT.equals(kind) && !PlannedAbsence.DAYS.equals(kind)) {
                    throw new UserException("absence.pickKind");
                }
                a.setKind(kind);
                if (r.dateFrom == null) {
                    throw new UserException("absence.badDates");
                }
                if (r.dateFrom.isBefore(firstPlannable())) {
                    throw new UserException("absence.past");
                }
                a.setDateFrom(r.dateFrom);
                if (a.isDays()) {
                    LocalDate to = r.dateTo == null ? r.dateFrom : r.dateTo;
                    if (to.isBefore(r.dateFrom)) {
                        throw new UserException("absence.badDates");
                    }
                    if (to.toEpochDay() - r.dateFrom.toEpochDay() + 1 > MAX_DAYS) {
                        throw new UserException("absence.tooLong", MAX_DAYS);
                    }
                    a.setDateTo(to);
                } else {
                    // One date + shift: the shift defaults to the person's own.
                    String shift = r.shiftCode == null || r.shiftCode.isEmpty() ? w.getShiftCode() : r.shiftCode;
                    if (shift == null) {
                        throw new UserException("absence.pickShift");
                    }
                    ShiftClock sc = shiftDao.clock(conn, shift);
                    a.setDateTo(r.dateFrom);
                    a.setShiftCode(shift);
                    // Only on the slots: every ABSENCE_SLOT_HOURS from the shift start (owner).
                    int step = slotMinutes(conn);
                    int len = sc.length();
                    boolean ok;
                    if (a.isLate()) {
                        ok = onSlot(r.toMin, step, len);
                        a.setFromMin(0);
                        a.setToMin(r.toMin);
                    } else if (a.isEarly()) {
                        ok = onSlot(r.fromMin, step, len);
                        a.setFromMin(r.fromMin);
                        a.setToMin(len);
                    } else {
                        // Out and back (owner, 2026-12-05): one slot long, from a slot time to the
                        // next (4 h: 10:30-14:30 days, 22:30-02:30 nights); the back time follows.
                        ok = onSlot(r.fromMin, step, len) && onSlot(r.fromMin + step, step, len);
                        a.setFromMin(r.fromMin);
                        a.setToMin(r.fromMin == null ? null : r.fromMin + step);
                    }
                    if (!ok) {
                        throw new UserException("absence.badTimes", step / 60);
                    }
                }
                // The excuse (owner, 2026-12-05): from the list; "Other" needs the text.
                String reason = r.reason == null ? "" : r.reason;
                if (!PlannedAbsence.REASONS.contains(reason)) {
                    throw new UserException("absence.pickReason");
                }
                a.setReasonCode(reason);
                String note = r.note == null ? "" : r.note.trim();
                if (!PlannedAbsence.OTHER.equals(reason)) {
                    note = "";
                } else if (note.isEmpty()) {
                    throw new UserException("absence.otherNeedsNote");
                }
                a.setNote(note.isEmpty() ? null : note.length() > 200 ? note.substring(0, 200) : note);
                // Overlap: the same person may not be planned out twice at the same time.
                for (PlannedAbsence o : dao.between(conn, a.getDateFrom(), a.getDateTo(), false)) {
                    if (o.getEmployeeId() == a.getEmployeeId() && overlaps(o, a)) {
                        throw new UserException("absence.overlap");
                    }
                }
                long id = dao.insert(conn, a, user.getEmployeeId(), auditDao.now());
                auditDao.log(conn, user.getEmployeeId(), null, "ABSENCE_ADD", "EMPLOYEE", w.getEmployeeId(),
                        "Planned absence #" + id + " " + w.getAssociateId() + " " + describe(conn, a)
                        + ", reason " + a.getReasonCode() + (a.getNote() == null ? "" : ": " + a.getNote()));
                return w.getLastName() + ", " + w.getFirstName();
            }
        });
    }

    /** Cancels a planned absence (kept as CANCELLED). Returns the person's name. */
    public String cancel(final CurrentUser user, final long absenceId) throws SQLException {
        if (!mayRecord(user)) {
            throw new UserException("roster.notAllowed");
        }
        return Tx.run(dataSource, new Tx.Work<String>() {
            @Override
            public String run(Connection conn) throws SQLException {
                PlannedAbsence a = dao.find(conn, absenceId);
                if (a == null || dao.cancel(conn, absenceId, user.getEmployeeId(), auditDao.now()) == 0) {
                    throw new UserException("cert.changed");
                }
                auditDao.log(conn, user.getEmployeeId(), null, "ABSENCE_CANCEL", "EMPLOYEE", a.getEmployeeId(),
                        "Planned absence #" + absenceId + " cancelled: " + a.getAssociateId() + " " + describe(conn, a));
                return a.getName();
            }
        });
    }

    /** ACTIVE absences from a week back to LIST_DAYS_AHEAD ahead, with clock times filled in. */
    public List<PlannedAbsence> list(CurrentUser user) throws SQLException {
        if (!maySee(user)) {
            throw new UserException("roster.notAllowed");
        }
        LocalDate today = LocalDate.now(clock);
        try (Connection conn = dataSource.getConnection()) {
            List<PlannedAbsence> out = dao.between(conn, today.minusDays(7), today.plusDays(LIST_DAYS_AHEAD), false);
            Map<String, ShiftClock> clocks = new HashMap<String, ShiftClock>();
            for (PlannedAbsence a : out) {
                if (a.getShiftCode() != null && a.getFromMin() != null) {
                    ShiftClock sc = clocks.get(a.getShiftCode());
                    if (sc == null) {
                        sc = shiftDao.clock(conn, a.getShiftCode());
                        clocks.put(a.getShiftCode(), sc);
                    }
                    a.setTimes(sc.text(a.getFromMin()), sc.text(a.getToMin()));
                }
            }
            return out;
        }
    }

    // ------------------------------------------------------------------ list: filters, sorting, batches

    /** Sort keys of the list (owner, 2026-12-05); default = date, soonest first. */
    public static final List<String> SORT_KEYS = java.util.Collections.unmodifiableList(
            java.util.Arrays.asList("date", "employee", "kind", "reason", "by"));
    public static final String DEFAULT_SORT = "date";

    /**
     * Filters, sorts and cuts one batch of the list (owner, 2026-12-05). text = employee name or ID,
     * the "Other" text, recorded by; kind / reason / shift = codes (unknown or blank = all).
     */
    public static com.ajinusa.aspire.model.Page<PlannedAbsence> page(List<PlannedAbsence> all, String text, String kind,
            String reason, String shift, com.ajinusa.aspire.model.PageRequest request) {
        String q = ApprovalList.plain(text);
        List<PlannedAbsence> rows = new java.util.ArrayList<PlannedAbsence>();
        for (PlannedAbsence a : all) {
            if (!q.isEmpty() && !ApprovalList.plain(a.getAssociateId() + " " + a.getName() + " " + a.getNote() + " "
                    + a.getCreatedByName()).contains(q)) {
                continue;
            }
            if (kind != null && !kind.isEmpty() && !kind.equals(a.getKind())) {
                continue;
            }
            if (reason != null && !reason.isEmpty() && !reason.equals(a.getReasonCode())) {
                continue;
            }
            // Shift: whole days count for every shift.
            if (shift != null && !shift.isEmpty() && !a.isDays() && !shift.equals(a.getShiftCode())) {
                continue;
            }
            rows.add(a);
        }
        java.util.Comparator<PlannedAbsence> order;
        switch (request.getSort() == null ? DEFAULT_SORT : request.getSort()) {
            case "employee": order = java.util.Comparator.comparing((PlannedAbsence a) -> ApprovalList.plain(a.getName())); break;
            case "kind": order = java.util.Comparator.comparing((PlannedAbsence a) -> a.getKind()); break;
            case "reason": order = java.util.Comparator.comparing((PlannedAbsence a) -> a.getReasonCode() == null ? "~" : a.getReasonCode()); break;
            case "by": order = java.util.Comparator.comparing((PlannedAbsence a) -> ApprovalList.plain(a.getCreatedByName())); break;
            default: order = java.util.Comparator.comparing(PlannedAbsence::getDateFrom);
        }
        if (!request.isAscending()) {
            order = order.reversed();
        }
        // Ties: by date, then the time out, then id, so batches never overlap.
        order = order.thenComparing(PlannedAbsence::getDateFrom)
                .thenComparingInt((PlannedAbsence a) -> a.getFromMin() == null ? -1 : a.getFromMin())
                .thenComparingLong(PlannedAbsence::getAbsenceId);
        rows.sort(order);
        com.ajinusa.aspire.model.PageRequest within = request.within(rows.size());
        int from = Math.min(within.getOffset(), rows.size());
        int to = Math.min(from + within.getSize(), rows.size());
        return new com.ajinusa.aspire.model.Page<PlannedAbsence>(new java.util.ArrayList<PlannedAbsence>(rows.subList(from, to)),
                rows.size(), within);
    }

    /** The first work date that can still be planned (the one running now). */
    public LocalDate firstPlannable() throws SQLException {
        return new PlanService(dataSource, clock).firstPlannable();
    }

    /** The person picked from the list, else an exact employee ID typed. */
    private UserRow person(Connection conn, Long pickId, String typed) throws SQLException {
        if (pickId != null) {
            return employeeDao.findUser(conn, pickId);
        }
        if (typed == null || typed.trim().isEmpty()) {
            return null;
        }
        String text = typed.trim();
        int dot = text.indexOf('·');
        String idPart = dot > 0 ? text.substring(0, dot).trim() : text;
        EmployeeDao.Account account = employeeDao.findAccountByAssociateId(conn, AssociateIds.normalize(idPart));
        return account == null ? null : employeeDao.findUser(conn, account.employeeId);
    }

    /** Two absences of one person at the same time (whole days overlap anything on their dates). */
    static boolean overlaps(PlannedAbsence a, PlannedAbsence b) {
        if (a.getDateTo().isBefore(b.getDateFrom()) || b.getDateTo().isBefore(a.getDateFrom())) {
            return false;
        }
        if (a.isDays() || b.isDays()) {
            return true;
        }
        return a.getShiftCode().equals(b.getShiftCode()) && a.getFromMin() < b.getToMin() && b.getFromMin() < a.getToMin();
    }

    /** English, for the audit log. */
    private String describe(Connection conn, PlannedAbsence a) throws SQLException {
        if (a.isDays()) {
            return "whole day(s) " + a.getDateFrom() + (a.isSeveralDays() ? " to " + a.getDateTo() : "");
        }
        ShiftClock sc = shiftDao.clock(conn, a.getShiftCode());
        String when = a.getDateFrom() + " " + a.getShiftCode() + " ";
        if (a.isLate()) {
            return when + "arrives late at " + sc.text(a.getToMin());
        }
        if (a.isEarly()) {
            return when + "leaves early at " + sc.text(a.getFromMin());
        }
        return when + "out " + sc.text(a.getFromMin()) + "-" + sc.text(a.getToMin());
    }
}
