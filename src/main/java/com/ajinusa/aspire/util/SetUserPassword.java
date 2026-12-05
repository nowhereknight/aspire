package com.ajinusa.aspire.util;

import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.Arrays;

import com.ajinusa.aspire.service.UserService;

/**
 * Command-line tool to set a password (and optionally the role) for one
 * employee. Used to create the FIRST ADMIN, before anyone can sign in to do
 * it on screen. (Adapted from the uniform app's SetAdminPassword.)
 *
 * Usage:
 *   java -cp ... com.ajinusa.aspire.util.SetUserPassword JDBC_URL DB_USER ASSOCIATE_ID [ADMIN|SV|TL|QUALITY]
 *
 * The database password is read from the environment variable
 * ASPIRE_DB_PASSWORD (blank if not set), so it never appears on the command
 * line. The new password is typed twice and hidden.
 */
public final class SetUserPassword {

    private SetUserPassword() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 3 || args.length > 4) {
            System.err.println("Usage: SetUserPassword JDBC_URL DB_USER ASSOCIATE_ID [ADMIN|SV|TL|QUALITY]");
            System.exit(2);
        }
        String url = args[0];
        String dbUser = args[1];
        String associateId = args[2];
        String role = args.length == 4 ? args[3].toUpperCase(java.util.Locale.ROOT) : null;

        String password = readPassword("New password for " + associateId + ": ");
        String confirm = readPassword("Type it again: ");
        if (password == null || !password.equals(confirm)) {
            System.err.println("The two passwords do not match. Nothing was changed.");
            System.exit(1);
        }

        String dbPassword = System.getenv("ASPIRE_DB_PASSWORD");
        try (Connection conn = DriverManager.getConnection(url, dbUser, dbPassword == null ? "" : dbPassword)) {
            new UserService(null).setPasswordFromTool(conn, associateId, password, role);
            System.out.println("Password set for employee " + associateId
                    + (role == null ? "" : " (role " + role + ")") + ".");
        } catch (UserException e) {
            System.err.println("Not changed: " + e.getMessage());
            System.exit(1);
        }
    }

    /**
     * Reads a password without showing it. If there is no interactive
     * console (e.g. input piped from a script), reads one line from input.
     */
    private static String readPassword(String prompt) throws IOException {
        Console console = System.console();
        if (console != null) {
            char[] chars = console.readPassword(prompt);
            if (chars == null) {
                return null;
            }
            String value = new String(chars);
            Arrays.fill(chars, ' ');
            return value;
        }
        System.out.print(prompt);
        System.out.flush();
        String line = STDIN.readLine();
        // Windows PowerShell may put an invisible byte-order mark before piped input.
        return line != null && line.startsWith("﻿") ? line.substring(1) : line;
    }

    private static final BufferedReader STDIN =
            new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
}
