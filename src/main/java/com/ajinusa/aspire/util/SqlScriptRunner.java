package com.ajinusa.aspire.util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs a db/*.sql script against a database (used for the local H2 database
 * and the automated tests; in production IT runs the scripts with their own tools).
 *
 * The script is split into statements at each ';' that is not inside a quoted
 * string or a comment. Oracle PL/SQL blocks (ending with '/') are not supported,
 * so the db scripts must not use them.
 */
public final class SqlScriptRunner {

    private SqlScriptRunner() {
    }

    /** Reads a UTF-8 script file and runs every statement in it, in order. */
    public static void run(Connection con, Path scriptFile) throws IOException, SQLException {
        String script = new String(Files.readAllBytes(scriptFile), StandardCharsets.UTF_8);
        List<String> statements = split(script);
        try (Statement st = con.createStatement()) {
            for (int i = 0; i < statements.size(); i++) {
                String sql = statements.get(i);
                try {
                    st.execute(sql);
                } catch (SQLException e) {
                    // Say which statement failed so the script is easy to fix.
                    throw new SQLException(scriptFile.getFileName() + ", statement " + (i + 1)
                            + " failed: " + shorten(sql) + " -> " + e.getMessage(), e);
                }
            }
        }
    }

    /** Splits a script into statements, dropping comments and empty statements. */
    public static List<String> split(String script) {
        List<String> out = new ArrayList<String>();
        StringBuilder current = new StringBuilder();
        boolean inString = false;
        int i = 0;
        int n = script.length();

        while (i < n) {
            char c = script.charAt(i);
            char next = (i + 1 < n) ? script.charAt(i + 1) : '\0';

            if (inString) {
                current.append(c);
                if (c == '\'') {
                    if (next == '\'') {          // '' is an escaped quote inside a string
                        current.append(next);
                        i += 2;
                        continue;
                    }
                    inString = false;
                }
                i++;
            } else if (c == '\'') {
                inString = true;
                current.append(c);
                i++;
            } else if (c == '-' && next == '-') {  // line comment: skip to end of line
                while (i < n && script.charAt(i) != '\n') {
                    i++;
                }
            } else if (c == '/' && next == '*') {  // block comment: skip to */
                int end = script.indexOf("*/", i + 2);
                i = (end < 0) ? n : end + 2;
                current.append(' ');
            } else if (c == ';') {                 // end of statement
                addIfNotBlank(out, current);
                i++;
            } else {
                current.append(c);
                i++;
            }
        }
        if (inString) {
            throw new IllegalArgumentException("SQL script has a quote (') that is never closed");
        }
        addIfNotBlank(out, current);
        return out;
    }

    private static void addIfNotBlank(List<String> out, StringBuilder current) {
        String sql = current.toString().trim();
        if (!sql.isEmpty()) {
            out.add(sql);
        }
        current.setLength(0);
    }

    private static String shorten(String sql) {
        String oneLine = sql.replaceAll("\\s+", " ");
        return oneLine.length() <= 80 ? oneLine : oneLine.substring(0, 80) + "...";
    }
}
