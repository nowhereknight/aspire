package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;

import javax.sql.DataSource;

/**
 * Runs a piece of work inside one database transaction. (Adapted from the uniform app.)
 *
 * If the work finishes normally, everything is saved (commit). If it throws
 * anything, nothing is saved (rollback). Services use this so a change and
 * its audit row are always saved together.
 */
public final class Tx {

    /** The work to run. It gets the transaction's connection. */
    public interface Work<T> {
        T run(Connection conn) throws SQLException;
    }

    private Tx() {
    }

    public static <T> T run(DataSource ds, Work<T> work) throws SQLException {
        try (Connection conn = ds.getConnection()) {
            boolean oldAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                T result = work.run(conn);
                conn.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            } finally {
                // Pooled connections are reused: put the setting back.
                conn.setAutoCommit(oldAutoCommit);
            }
        }
    }
}
