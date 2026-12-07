package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.ShiftDao;
import com.ajinusa.aspire.model.ShiftBreak;
import com.ajinusa.aspire.model.ShiftOption;
import com.ajinusa.aspire.util.ShiftClock;
import com.ajinusa.aspire.util.UserException;

/**
 * Shift break windows (lunch etc.), set by ADMIN on screen. A break must lie inside
 * its shift and end after it starts. Nothing is deleted: a break is switched off.
 * Every change is audited.
 */
public class ShiftService {

    private static final int MAX_NAME = 50;

    private final DataSource dataSource;
    private final AuditDao auditDao = new AuditDao();
    private final ShiftDao dao = new ShiftDao();

    public ShiftService(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** One shift with its times and all its breaks (active or not). */
    public static final class ShiftView {
        private final ShiftOption shift;
        private final String startTime;
        private final String endTime;
        private final List<ShiftBreak> breaks;
        private final boolean night;

        ShiftView(ShiftOption shift, String startTime, String endTime, List<ShiftBreak> breaks, boolean night) {
            this.shift = shift;
            this.startTime = startTime;
            this.endTime = endTime;
            this.breaks = breaks;
            this.night = night;
        }

        public ShiftOption getShift() { return shift; }
        /** True when the shift runs past midnight (moon icon; else sun). */
        public boolean isNight() { return night; }
        public String getStartTime() { return startTime; }
        public String getEndTime() { return endTime; }
        public List<ShiftBreak> getBreaks() { return breaks; }
    }

    public List<ShiftView> shifts() throws SQLException {
        List<ShiftView> out = new ArrayList<ShiftView>();
        try (Connection conn = dataSource.getConnection()) {
            List<String[]> times = dao.shiftTimes(conn);
            for (ShiftOption s : dao.active(conn)) {
                String start = "";
                String end = "";
                for (String[] t : times) {
                    if (t[0].equals(s.getCode())) {
                        start = t[1];
                        end = t[2];
                    }
                }
                ShiftClock clock = dao.clock(conn, s.getCode());
                out.add(new ShiftView(s, start, end, dao.breaks(conn, s.getCode(), true),
                        clock != null && com.ajinusa.aspire.dao.PlanDao.isNight(clock)));
            }
        }
        return out;
    }

    /** Shift code -> runs past midnight (pages show a moon for those, a sun for the others). */
    public java.util.Map<String, Boolean> nightMap() throws SQLException {
        java.util.Map<String, Boolean> out = new java.util.LinkedHashMap<String, Boolean>();
        try (Connection conn = dataSource.getConnection()) {
            for (String[] s : dao.shiftTimes(conn)) {
                out.put(s[0], com.ajinusa.aspire.dao.PlanDao.isNight(ShiftClock.of(s[1], s[2])));
            }
        }
        return out;
    }

    /** Adds a break window to a shift. */
    public void addBreak(final long actorId, final String shiftCode, String nameEn, String nameEs, String nameKo,
                         final String start, final String end) throws SQLException {
        final String[] names = names(nameEn, nameEs, nameKo);
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                checkTimes(conn, shiftCode, start, end);
                long id = dao.insertBreak(conn, shiftCode, names[0], names[1], names[2], start.trim(), end.trim());
                auditDao.log(conn, actorId, null, "SHIFT_BREAK_ADD", "SHIFT_BREAK", id,
                        "Shift " + shiftCode + ": break " + names[0] + " " + start.trim() + "-" + end.trim());
                return null;
            }
        });
    }

    /** Changes a break window (names, times, active). */
    public void updateBreak(final long actorId, final long breakId, String nameEn, String nameEs, String nameKo,
                            final String start, final String end, final boolean active) throws SQLException {
        final String[] names = names(nameEn, nameEs, nameKo);
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                ShiftBreak b = dao.findBreak(conn, breakId);
                if (b == null) {
                    throw new UserException("error.notFound.text");
                }
                checkTimes(conn, b.getShiftCode(), start, end);
                dao.updateBreak(conn, breakId, names[0], names[1], names[2], start.trim(), end.trim(), active);
                auditDao.log(conn, actorId, null, "SHIFT_BREAK_UPDATE", "SHIFT_BREAK", breakId,
                        "Shift " + b.getShiftCode() + ": break " + b.getName() + " " + b.getStartTime() + "-"
                        + b.getEndTime() + (b.isActive() ? "" : " (off)") + " -> " + names[0] + " " + start.trim()
                        + "-" + end.trim() + (active ? "" : " (off)"));
                return null;
            }
        });
    }

    /** What the shift's table sends for one break. */
    public static final class BreakEdit {
        final long breakId;
        final String nameEn;
        final String nameEs;
        final String nameKo;
        final String start;
        final String end;
        final boolean active;

        public BreakEdit(long breakId, String nameEn, String nameEs, String nameKo, String start, String end,
                         boolean active) {
            this.breakId = breakId;
            this.nameEn = nameEn;
            this.nameEs = nameEs;
            this.nameKo = nameKo;
            this.start = start;
            this.end = end;
            this.active = active;
        }
    }

    /**
     * Saves every break of one shift's table at once (owner's picture, 2026-12-07: one
     * "Save day shift"). All or nothing; a problem names the break. Only changed breaks are
     * written and audited. Returns how many changed.
     */
    public int saveShift(final long actorId, final String shiftCode, final List<BreakEdit> edits) throws SQLException {
        return Tx.run(dataSource, new Tx.Work<Integer>() {
            @Override
            public Integer run(Connection conn) throws SQLException {
                int changed = 0;
                for (BreakEdit e : edits) {
                    ShiftBreak b = dao.findBreak(conn, e.breakId);
                    if (b == null || !b.getShiftCode().equals(shiftCode)) {
                        throw new UserException("error.invalidInput");
                    }
                    String[] names;
                    try {
                        names = names(e.nameEn, e.nameEs, e.nameKo);
                        checkTimes(conn, shiftCode, e.start, e.end);
                    } catch (UserException problem) {
                        throw new UserException("shifts.breakProblem", b.getName().get("en"), problem.getMsg());
                    }
                    String start = e.start.trim();
                    String end = e.end.trim();
                    if (names[0].equals(b.getName().get("en")) && names[1].equals(b.getName().get("es"))
                            && names[2].equals(b.getName().get("ko")) && start.equals(b.getStartTime())
                            && end.equals(b.getEndTime()) && e.active == b.isActive()) {
                        continue;
                    }
                    dao.updateBreak(conn, b.getBreakId(), names[0], names[1], names[2], start, end, e.active);
                    auditDao.log(conn, actorId, null, "SHIFT_BREAK_UPDATE", "SHIFT_BREAK", b.getBreakId(),
                            "Shift " + shiftCode + ": break " + b.getName().get("en") + " " + b.getStartTime() + "-"
                            + b.getEndTime() + (b.isActive() ? "" : " (off)") + " -> " + names[0] + " " + start
                            + "-" + end + (e.active ? "" : " (off)"));
                    changed++;
                }
                return changed;
            }
        });
    }

    /**
     * Deletes a break window (owner, 2026-12-07). Refused when a roster ran through it
     * (roster_break_run: part of that day's record): untick "In use" instead. Audited.
     * Returns the break's English name.
     */
    public String deleteBreak(final long actorId, final long breakId) throws SQLException {
        return Tx.run(dataSource, new Tx.Work<String>() {
            @Override
            public String run(Connection conn) throws SQLException {
                ShiftBreak b = dao.findBreak(conn, breakId);
                if (b == null) {
                    throw new UserException("error.notFound.text");
                }
                String name = b.getName().get("en");
                if (dao.breakUsed(conn, breakId)) {
                    throw new UserException("shifts.breakUsed", name);
                }
                dao.deleteBreak(conn, breakId);
                auditDao.log(conn, actorId, null, "SHIFT_BREAK_DELETE", "SHIFT_BREAK", breakId,
                        "Shift " + b.getShiftCode() + ": break " + name + " " + b.getStartTime() + "-"
                        + b.getEndTime() + (b.isActive() ? "" : " (off)") + " deleted");
                return name;
            }
        });
    }

    private void checkTimes(Connection conn, String shiftCode, String start, String end) throws SQLException {
        ShiftClock clock = dao.clock(conn, shiftCode);
        if (clock == null || !dao.isActive(conn, shiftCode)) {
            throw new UserException("error.invalidInput");
        }
        int from = clock.minutes(start, false);
        int to = clock.minutes(end, true);
        if (from < 0 || to < 0 || to <= from) {
            throw new UserException("roster.badTimes", clock.text(0), clock.text(clock.length()));
        }
    }

    /** English name required; Spanish and Korean default to it when blank. */
    private static String[] names(String en, String es, String ko) {
        String e = clean(en);
        if (e == null) {
            throw new UserException("shifts.nameRequired");
        }
        String s = clean(es);
        String k = clean(ko);
        String[] out = {e, s == null ? e : s, k == null ? e : k};
        for (String n : out) {
            if (n.length() > MAX_NAME) {
                throw new UserException("shifts.nameTooLong", MAX_NAME);
            }
        }
        return out;
    }

    private static String clean(String s) {
        String t = s == null ? "" : s.trim();
        return t.isEmpty() ? null : t;
    }
}
