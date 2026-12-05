package com.ajinusa.aspire.util;

import java.io.PrintWriter;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.logging.Logger;

import javax.sql.DataSource;

import com.ajinusa.aspire.model.ImportResult;
import com.ajinusa.aspire.service.StructureImportService;

/**
 * Command-line tool: runs the structure CSV import on a file, exactly as the
 * ADMIN upload does (same checks, logged in adp_import and audit_log with no
 * actor). dev\setup-local.ps1 uses it to load the plant structure every time
 * the local database is rebuilt.
 *
 * Usage:
 *   java -cp ... com.ajinusa.aspire.util.ImportStructureFile JDBC_URL DB_USER CSV_FILE
 *
 * The database password is read from the environment variable
 * ASPIRE_DB_PASSWORD (blank if not set). Exit code 0 = OK or PARTIAL, 1 = FAILED.
 */
public final class ImportStructureFile {

    private ImportStructureFile() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 3) {
            System.err.println("Usage: ImportStructureFile JDBC_URL DB_USER CSV_FILE");
            System.exit(2);
        }
        Path file = Paths.get(args[2]);
        String text = TextDecoding.decode(Files.readAllBytes(file));
        String dbPassword = System.getenv("ASPIRE_DB_PASSWORD");
        DataSource ds = new SimpleDataSource(args[0], args[1], dbPassword == null ? "" : dbPassword);

        ImportResult r = new StructureImportService(ds).importCsv(new StringReader(text),
                file.getFileName().toString(), null, "UPLOAD");
        System.out.println("Structure import " + r.getStatus() + ": " + r.getRowsRead() + " rows read, "
                + r.getRowsSkipped() + " skipped; added " + r.getLinesAdded() + " lines, " + r.getSectionsAdded()
                + " sections, " + r.getStationsAdded() + " stations");
        for (String p : r.getProblems()) {
            System.out.println("  " + p);
        }
        System.exit("FAILED".equals(r.getStatus()) ? 1 : 0);
    }

    /** The smallest DataSource that works: a new connection each time (also used by RemoveSharedCrews). */
    static final class SimpleDataSource implements DataSource {
        private final String url;
        private final String user;
        private final String password;

        SimpleDataSource(String url, String user, String password) {
            this.url = url;
            this.user = user;
            this.password = password;
        }

        @Override
        public Connection getConnection() throws SQLException {
            return DriverManager.getConnection(url, user, password);
        }

        @Override
        public Connection getConnection(String u, String p) throws SQLException {
            return DriverManager.getConnection(url, u, p);
        }

        @Override
        public PrintWriter getLogWriter() {
            return null;
        }

        @Override
        public void setLogWriter(PrintWriter out) {
        }

        @Override
        public void setLoginTimeout(int seconds) {
        }

        @Override
        public int getLoginTimeout() {
            return 0;
        }

        @Override
        public Logger getParentLogger() throws SQLFeatureNotSupportedException {
            throw new SQLFeatureNotSupportedException();
        }

        @Override
        public <T> T unwrap(Class<T> iface) throws SQLException {
            throw new SQLException("Not a wrapper");
        }

        @Override
        public boolean isWrapperFor(Class<?> iface) {
            return false;
        }
    }
}
