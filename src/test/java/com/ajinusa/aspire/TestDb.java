package com.ajinusa.aspire;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.h2.jdbcx.JdbcDataSource;

import com.ajinusa.aspire.util.SqlScriptRunner;

/**
 * Test helper: a fresh in-memory H2 database in MySQL mode (production is MySQL 8;
 * empty values sort first, as in MySQL) with every
 * db/*.sql script run in file-name order (01_, 02_, ...), just like production.
 */
public final class TestDb {

    private static final AtomicInteger COUNTER = new AtomicInteger();

    private TestDb() {
    }

    /** Creates a new, empty-but-seeded database that no other test shares. */
    public static JdbcDataSource create() throws Exception {
        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:aspire_test_" + COUNTER.incrementAndGet()
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=LOW;DB_CLOSE_DELAY=-1");
        try (Connection con = ds.getConnection()) {
            for (Path script : scripts()) {
                SqlScriptRunner.run(con, script);
            }
        }
        return ds;
    }

    /** All db/*.sql files, sorted by name. */
    public static List<Path> scripts() throws IOException {
        List<Path> list = new ArrayList<Path>();
        try (DirectoryStream<Path> dir = Files.newDirectoryStream(Paths.get("db"), "*.sql")) {
            for (Path p : dir) {
                list.add(p);
            }
        }
        Collections.sort(list);
        return list;
    }
}
