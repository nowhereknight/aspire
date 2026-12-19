package com.ajinusa.aspire.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;

/**
 * SQL for line_part_video (owner, 2026-12-10): the spinning 3D video (MP4) or still picture (PNG / JPEG)
 * of the part a line makes. One row per line (main line or subline); a new upload replaces the old one.
 */
public class PartVideoDao {

    /** Content type and upload time of the line's own file, or null when it has none (the file is not read). */
    public Object[] info(Connection conn, long lineId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT content_type, uploaded_at FROM line_part_video WHERE line_id = ?")) {
            ps.setLong(1, lineId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new Object[] {rs.getString(1), rs.getTimestamp(2)} : null;
            }
        }
    }

    /** Content type and bytes of the line's own file, or null. */
    public Object[] content(Connection conn, long lineId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT content_type, video_data FROM line_part_video WHERE line_id = ?")) {
            ps.setLong(1, lineId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new Object[] {rs.getString(1), rs.getBytes(2)} : null;
            }
        }
    }

    /** Stores the file, replacing an older one. True if one was replaced. */
    public boolean save(Connection conn, long lineId, String contentType, byte[] data, long by, Timestamp at)
            throws SQLException {
        boolean replaced = delete(conn, lineId);
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO line_part_video "
                + "(line_id, content_type, video_data, byte_size, uploaded_by, uploaded_at) VALUES (?, ?, ?, ?, ?, ?)")) {
            ps.setLong(1, lineId);
            ps.setString(2, contentType);
            ps.setBytes(3, data);
            ps.setLong(4, data.length);
            ps.setLong(5, by);
            ps.setTimestamp(6, at);
            ps.executeUpdate();
        }
        return replaced;
    }

    /** Removes the line's file. False if it had none. */
    public boolean delete(Connection conn, long lineId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM line_part_video WHERE line_id = ?")) {
            ps.setLong(1, lineId);
            return ps.executeUpdate() > 0;
        }
    }

    /** The line's name and its line above (null = main line), or null if there is no such line. */
    public Object[] line(Connection conn, long lineId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT name, parent_line_id FROM line WHERE line_id = ?")) {
            ps.setLong(1, lineId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                String name = rs.getString(1);
                long parent = rs.getLong(2);
                return new Object[] {name, rs.wasNull() ? null : parent};   // wasNull = the parent column
            }
        }
    }
}
