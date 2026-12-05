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

        ShiftView(ShiftOption shift, String startTime, String endTime, List<ShiftBreak> breaks) {
            this.shift = shift;
            this.startTime = startTime;
            this.endTime = endTime;
            this.breaks = breaks;
        }

        public ShiftOption getShift() { return shift; }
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
                out.add(new ShiftView(s, start, end, dao.breaks(conn, s.getCode(), true)));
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
