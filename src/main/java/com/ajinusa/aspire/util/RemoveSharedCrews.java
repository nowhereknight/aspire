package com.ajinusa.aspire.util;

import javax.sql.DataSource;

import com.ajinusa.aspire.model.ShiftMoment;
import com.ajinusa.aspire.service.ClockService;
import com.ajinusa.aspire.service.StructureService;

/**
 * Command-line tool, run once (owner, 2026-12-04: shared crews removed): undoes every
 * "crew shared with" bundle. Rosters of shifts that have ended stay as they are (the
 * record); the shift running now and later ones are split by section into each line's
 * own roster. Audited LINE_CREW with no actor. Safe to run again (nothing left to do).
 *
 * Usage:
 *   java -cp ... com.ajinusa.aspire.util.RemoveSharedCrews JDBC_URL DB_USER
 *
 * The database password is read from ASPIRE_DB_PASSWORD (blank if not set).
 */
public final class RemoveSharedCrews {

    private RemoveSharedCrews() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            System.err.println("Usage: RemoveSharedCrews JDBC_URL DB_USER");
            System.exit(2);
        }
        String dbPassword = System.getenv("ASPIRE_DB_PASSWORD");
        DataSource ds = new ImportStructureFile.SimpleDataSource(args[0], args[1],
                dbPassword == null ? "" : dbPassword);
        ShiftMoment now = new ClockService(ds).now();
        int n = new StructureService(ds).removeSharedCrews(null, now);
        System.out.println("Shared crews removed: " + n + " line(s) have their own roster again.");
    }
}
