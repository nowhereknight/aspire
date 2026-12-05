package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.sql.DataSource;

/**
 * Checks that ASPIRE can reach its database and that the schema is installed.
 * Used by the /health page (English, technical, for IT).
 *
 * The page only says UP or DOWN; error details go to the Tomcat log so that
 * nothing about the database is shown to whoever opens the page.
 */
public final class HealthCheck {

    private static final Logger LOG = Logger.getLogger(HealthCheck.class.getName());

    /** Outcome of a health check: ok flag and the plain-text page body. */
    public static final class Result {
        public final boolean ok;
        public final String text;

        Result(boolean ok, String text) {
            this.ok = ok;
            this.text = text;
        }
    }

    private HealthCheck() {
    }

    /** Runs the check. A null dataSource means Tomcat has no connection configured. */
    public static Result check(DataSource dataSource) {
        if (dataSource == null) {
            return down("not configured");
        }
        // Reading app_setting proves both the connection and the installed schema.
        String sql = "SELECT COUNT(*) FROM app_setting";
        try (Connection con = dataSource.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            if (rs.getInt(1) == 0) {
                LOG.warning("Health check: app_setting is empty; was db/01_schema_and_seed.sql run?");
                return down("schema not seeded");
            }
            return new Result(true, "ASPIRE health\nstatus: UP\ndatabase: OK\n");
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Health check: database not reachable", e);
            return down("unavailable");
        }
    }

    private static Result down(String databaseState) {
        return new Result(false, "ASPIRE health\nstatus: DOWN\ndatabase: " + databaseState + "\n");
    }
}
