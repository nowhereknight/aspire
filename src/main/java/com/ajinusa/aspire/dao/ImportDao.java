package com.ajinusa.aspire.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import com.ajinusa.aspire.model.ImportRun;
import com.ajinusa.aspire.util.Texts;

/** Writes and reads adp_import (one row per import run; English messages). */
public class ImportDao {

    private static final int MAX_MESSAGE_BYTES = 4000;
    private static final int MAX_FILE_NAME = 200;

    /** Records a new run as RUNNING and returns its import_id. */
    public long start(Connection conn, String kind, String source, String fileName, Long startedBy,
                      java.sql.Timestamp startedAt) throws SQLException {
        String sql = "INSERT INTO adp_import (import_kind, source, file_name, status, started_by, started_at) "
                + "VALUES (?, ?, ?, 'RUNNING', ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, kind);
            ps.setString(2, source);
            ps.setString(3, Texts.fitChars(fileName, MAX_FILE_NAME));
            AuditDao.setLong(ps, 4, startedBy);
            ps.setTimestamp(5, startedAt);
            ps.executeUpdate();
            return Ids.generated(ps);
        }
    }

    /** Marks a run finished (OK / PARTIAL / FAILED) with its counts and problem report. */
    public void finish(Connection conn, long importId, String status, int read, int ok, int skipped,
                       String message, java.sql.Timestamp finishedAt) throws SQLException {
        String sql = "UPDATE adp_import SET status = ?, rows_read = ?, rows_ok = ?, rows_skipped = ?, "
                + "message = ?, finished_at = ? WHERE import_id = ? AND status = 'RUNNING'";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, status);
            ps.setInt(2, read);
            ps.setInt(3, ok);
            ps.setInt(4, skipped);
            ps.setString(5, Texts.fitBytes(message, MAX_MESSAGE_BYTES));
            ps.setTimestamp(6, finishedAt);
            ps.setLong(7, importId);
            ps.executeUpdate();
        }
    }

    /** The latest runs of one kind (e.g. STRUCTURE), newest first. */
    public List<ImportRun> recent(Connection conn, String kind, int limit) throws SQLException {
        String sql = "SELECT i.import_id, i.import_kind, i.source, i.file_name, i.status, i.rows_read, "
                + "i.rows_ok, i.rows_skipped, i.started_at, " + NameColumns.first("e") + ", " + NameColumns.last("e") + " "
                + "FROM adp_import i LEFT JOIN employee e ON e.employee_id = i.started_by "
                + "WHERE i.import_kind = ? ORDER BY i.started_at DESC, i.import_id DESC LIMIT ?";
        List<ImportRun> out = new ArrayList<ImportRun>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, kind);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String by = rs.getString(10) == null ? null : rs.getString(10) + " " + rs.getString(11);
                    out.add(new ImportRun(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            rs.getString(5), rs.getInt(6), rs.getInt(7), rs.getInt(8), rs.getTimestamp(9), by));
                }
            }
        }
        return out;
    }
}
