package com.ajinusa.aspire.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import com.ajinusa.aspire.model.ShiftBreak;
import com.ajinusa.aspire.model.ShiftOption;
import com.ajinusa.aspire.util.LocalText;
import com.ajinusa.aspire.util.ShiftClock;

/** Reads the shift reference table and the shifts' break windows (shift_break). */
public class ShiftDao {

    /** Active shifts, by start time. */
    public List<ShiftOption> active(Connection conn) throws SQLException {
        String sql = "SELECT shift_code, name_en, name_es, name_ko FROM shift WHERE active_yn = 'Y' "
                + "ORDER BY start_time, shift_code";
        List<ShiftOption> out = new ArrayList<ShiftOption>();
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(new ShiftOption(rs.getString(1),
                        new LocalText(rs.getString(2), rs.getString(3), rs.getString(4))));
            }
        }
        return out;
    }

    /**
     * For matching a shift value from ADP: every active shift's code and names
     * (upper case) mapped to its code, e.g. "DAY" / "DAY SHIFT" / "TURNO DE DÍA" -> DAY.
     */
    public java.util.Map<String, String> lookupByCodeOrName(Connection conn) throws SQLException {
        java.util.Map<String, String> out = new java.util.HashMap<String, String>();
        String sql = "SELECT shift_code, name_en, name_es, name_ko FROM shift WHERE active_yn = 'Y'";
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String code = rs.getString(1);
                for (int i = 1; i <= 4; i++) {
                    String v = rs.getString(i);
                    if (v != null) {
                        out.put(v.trim().toUpperCase(java.util.Locale.ROOT), code);
                    }
                }
            }
        }
        return out;
    }

    /** The shift's clock (start time and length), or null if the shift does not exist. */
    public ShiftClock clock(Connection conn, String shiftCode) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT start_time, end_time FROM shift WHERE shift_code = ?")) {
            ps.setString(1, shiftCode);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? ShiftClock.of(rs.getString(1), rs.getString(2)) : null;
            }
        }
    }

    /** Break windows of a shift (active ones only, unless all), by start time. */
    public List<ShiftBreak> breaks(Connection conn, String shiftCode, boolean all) throws SQLException {
        ShiftClock clock = clock(conn, shiftCode);
        List<ShiftBreak> out = new ArrayList<ShiftBreak>();
        if (clock == null) {
            return out;
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT break_id, shift_code, name_en, name_es, name_ko, start_time, end_time, active_yn "
                + "FROM shift_break WHERE shift_code = ?" + (all ? "" : " AND active_yn = 'Y'"))) {
            ps.setString(1, shiftCode);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new ShiftBreak(rs.getLong(1), rs.getString(2),
                            new LocalText(rs.getString(3), rs.getString(4), rs.getString(5)),
                            rs.getString(6), rs.getString(7), "Y".equals(rs.getString(8)),
                            clock.minutes(rs.getString(6), false), clock.minutes(rs.getString(7), true)));
                }
            }
        }
        out.sort((a, b) -> Integer.compare(a.getStartMin(), b.getStartMin()));
        return out;
    }

    /** One break window, or null. */
    public ShiftBreak findBreak(Connection conn, long breakId) throws SQLException {
        String shift;
        try (PreparedStatement ps = conn.prepareStatement("SELECT shift_code FROM shift_break WHERE break_id = ?")) {
            ps.setLong(1, breakId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                shift = rs.getString(1);
            }
        }
        for (ShiftBreak b : breaks(conn, shift, true)) {
            if (b.getBreakId() == breakId) {
                return b;
            }
        }
        return null;
    }

    public long insertBreak(Connection conn, String shiftCode, String nameEn, String nameEs, String nameKo,
                            String start, String end) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO shift_break (shift_code, name_en, name_es, name_ko, start_time, end_time) "
                + "VALUES (?, ?, ?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, shiftCode);
            ps.setString(2, nameEn);
            ps.setString(3, nameEs);
            ps.setString(4, nameKo);
            ps.setString(5, start);
            ps.setString(6, end);
            ps.executeUpdate();
            return Ids.generated(ps);
        }
    }

    public void updateBreak(Connection conn, long breakId, String nameEn, String nameEs, String nameKo,
                            String start, String end, boolean active) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE shift_break SET name_en = ?, name_es = ?, name_ko = ?, start_time = ?, end_time = ?, "
                + "active_yn = ? WHERE break_id = ?")) {
            ps.setString(1, nameEn);
            ps.setString(2, nameEs);
            ps.setString(3, nameKo);
            ps.setString(4, start);
            ps.setString(5, end);
            ps.setString(6, active ? "Y" : "N");
            ps.setLong(7, breakId);
            ps.executeUpdate();
        }
    }

    /** True when a roster ran through this break (roster_break_run): it is part of that record. */
    public boolean breakUsed(Connection conn, long breakId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM roster_break_run WHERE break_id = ?")) {
            ps.setLong(1, breakId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1) > 0;
            }
        }
    }

    /** Removes a break window (only one no roster used, see breakUsed). */
    public void deleteBreak(Connection conn, long breakId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM shift_break WHERE break_id = ?")) {
            ps.setLong(1, breakId);
            ps.executeUpdate();
        }
    }

    /** All shifts (active or not) with their times: code, name, start, end. */
    public List<String[]> shiftTimes(Connection conn) throws SQLException {
        List<String[]> out = new ArrayList<String[]>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT shift_code, start_time, end_time FROM shift WHERE active_yn = 'Y' ORDER BY start_time");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(new String[] {rs.getString(1), rs.getString(2), rs.getString(3)});
            }
        }
        return out;
    }

    /** True if this shift code exists and is active. */
    public boolean isActive(Connection conn, String shiftCode) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*) FROM shift WHERE shift_code = ? AND active_yn = 'Y'")) {
            ps.setString(1, shiftCode);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1) > 0;
            }
        }
    }
}
