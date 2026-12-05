package com.ajinusa.aspire.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.Test;

class SqlScriptRunnerTest {

    @Test
    void splitsOnSemicolons() {
        List<String> s = SqlScriptRunner.split("SELECT 1 FROM dual; SELECT 2 FROM dual;");
        assertEquals(2, s.size());
        assertEquals("SELECT 1 FROM dual", s.get(0));
    }

    @Test
    void ignoresSemicolonsInComments() {
        // The real schema has a comment containing ';'.
        List<String> s = SqlScriptRunner.split(
                "-- one; two\nSELECT 1 FROM dual;\n/* three; four */ SELECT 2 FROM dual;");
        assertEquals(2, s.size());
        assertEquals("SELECT 2 FROM dual", s.get(1));
    }

    @Test
    void keepsSemicolonsAndDashesInsideStrings() {
        List<String> s = SqlScriptRunner.split("INSERT INTO t VALUES ('a;b -- c', 'it''s');");
        assertEquals(1, s.size());
        assertEquals("INSERT INTO t VALUES ('a;b -- c', 'it''s')", s.get(0));
    }

    @Test
    void rejectsUnclosedQuote() {
        assertThrows(IllegalArgumentException.class,
                () -> SqlScriptRunner.split("SELECT 'oops FROM dual;"));
    }
}
