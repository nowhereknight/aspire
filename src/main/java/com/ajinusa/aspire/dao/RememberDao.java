package com.ajinusa.aspire.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;

/**
 * SQL for "Remember me" sign-ins (table remember_token, owner 2026-12-21).
 * Only the SHA-256 hash of the browser's token is stored; the rules are in AuthService.
 */
public class RememberDao {

    /** Stores a new token hash for the person, valid until {@code expires}. */
    public void insert(Connection conn, String tokenHash, long employeeId, Timestamp now, Timestamp expires)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO remember_token (token_hash, employee_id, created_at, expires_at) VALUES (?, ?, ?, ?)")) {
            ps.setString(1, tokenHash);
            ps.setLong(2, employeeId);
            ps.setTimestamp(3, now);
            ps.setTimestamp(4, expires);
            ps.executeUpdate();
        }
    }

    /** The person a token hash belongs to, or null when unknown or expired at {@code now}. */
    public Long findValid(Connection conn, String tokenHash, Timestamp now) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT employee_id FROM remember_token WHERE token_hash = ? AND expires_at > ?")) {
            ps.setString(1, tokenHash);
            ps.setTimestamp(2, now);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : null;
            }
        }
    }

    /** Forgets one token (sign-out, or a token found expired or no longer allowed). */
    public void delete(Connection conn, String tokenHash) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM remember_token WHERE token_hash = ?")) {
            ps.setString(1, tokenHash);
            ps.executeUpdate();
        }
    }

    /** Forgets every token of a person (password changed or removed). Returns how many. */
    public int deleteAllFor(Connection conn, long employeeId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM remember_token WHERE employee_id = ?")) {
            ps.setLong(1, employeeId);
            return ps.executeUpdate();
        }
    }

    /** Clears tokens that ran out before {@code now} (housekeeping at each new remembered sign-in). */
    public int deleteExpired(Connection conn, Timestamp now) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM remember_token WHERE expires_at <= ?")) {
            ps.setTimestamp(1, now);
            return ps.executeUpdate();
        }
    }
}
