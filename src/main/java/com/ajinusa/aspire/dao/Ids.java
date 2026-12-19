package com.ajinusa.aspire.dao;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * Reads the ID the database generated for a new row.
 * The statement must be prepared with Statement.RETURN_GENERATED_KEYS
 * (MySQL returns the AUTO_INCREMENT value; converted from Oracle 2026-12-19).
 */
final class Ids {

    private Ids() {
    }

    static long generated(PreparedStatement ps) throws SQLException {
        try (ResultSet keys = ps.getGeneratedKeys()) {
            if (!keys.next()) {
                throw new SQLException("Database did not return the new row's ID");
            }
            return keys.getLong(1);
        }
    }
}
