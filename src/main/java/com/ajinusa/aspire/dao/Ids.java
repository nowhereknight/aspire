package com.ajinusa.aspire.dao;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * Reads the ID the database generated for a new row.
 * The statement must be prepared with the ID column's name in UPPER case,
 * e.g. prepareStatement(sql, new String[] {"LINE_ID"}): Oracle otherwise
 * returns its internal ROWID instead of the number.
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
