package com.ajinusa.aspire;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Production is MySQL 8, tests run on H2 in MySQL mode. H2 also accepts Oracle SQL that MySQL refuses or reads
 * differently (`a || b` is OR in MySQL, not "join the texts"), so the tests alone would not catch it. This test
 * reads the db/ scripts and every text in the Java code and fails on Oracle-only SQL.
 */
class MySqlPortabilityTest {

    /** Oracle-only SQL inside Java texts, with what to use instead. */
    private static final String[][] JAVA_RULES = {
        {"(?i)\\bFETCH\\s+(FIRST|NEXT)\\b", "paging: use LIMIT ? or LIMIT ?, ? (offset, count)"},
        {"(?i)\\bOFFSET\\s+\\S+\\s+ROWS\\b", "paging: use LIMIT ?, ? (offset, count)"},
        {"(?i)\\bNULLS\\s+(LAST|FIRST)\\b", "use (x) IS NULL, x ASC"},
        {"\\|\\|", "joining texts: use CONCAT(a, b)"},
        {"(?i)ESCAPE\\s+'\\\\","a backslash escape breaks in MySQL: use ESCAPE '!'"},
        {"(?i)\\b(NVL|NVL2|DECODE|TO_CHAR|TO_DATE|TO_NUMBER|ADD_MONTHS|MONTHS_BETWEEN|LISTAGG|TRUNC)\\s*\\(", "Oracle function"},
        {"(?i)\\b(SYSDATE|SYSTIMESTAMP|ROWNUM|VARCHAR2|MERGE\\s+INTO)\\b", "Oracle keyword"},
        {"(?i)(?<!CHAR_)\\bLENGTH\\s*\\(", "LENGTH counts bytes in MySQL (Korean = 3 each): use CHAR_LENGTH"},
        {"(?i)\\b(MINUS|CONNECT\\s+BY|RETURNING|UNISTR)\\b", "Oracle only"},
        {"(?i)\\bAS\\s+NUMBER\\b", "CAST AS NUMBER: use DECIMAL or SIGNED"},
        {"(?i)\\b(CURRENT_DATE|CURRENT_TIMESTAMP|LOCALTIMESTAMP)\\s*[-+]", "date + number is not days in MySQL: use DATE_ADD / DATEDIFF"},
    };

    /** Oracle-only DDL in the db/ scripts (comments removed first). */
    private static final String[][] SCRIPT_RULES = {
        {"(?i)\\bVARCHAR2\\b", "use VARCHAR(n)"},
        {"(?i)\\bNUMBER\\b", "use INT, BIGINT or DECIMAL(p,s)"},
        {"(?i)\\bIDENTITY\\b", "use BIGINT AUTO_INCREMENT"},
        {"(?i)\\bCLOB\\b", "use LONGTEXT"},
        {"(?i)(?<!LONG|MEDIUM|TINY)\\bBLOB\\b", "use LONGBLOB (a MySQL BLOB holds only 64 KB)"},
        {"\\|\\|", "use CONCAT(a, b)"},
        {"(?i)\\bTIMESTAMP\\b(?!\\s*\\()", "use DATETIME(6)"},
        {"(?i)\\b(NVL|DECODE|TO_CHAR|TO_DATE|SYSDATE|SYSTIMESTAMP)\\b", "Oracle function"},
    };

    @Test
    void javaCodeUsesNoOracleOnlySql() throws Exception {
        List<String> problems = new ArrayList<>();
        for (Path file : files(Paths.get("src/main/java"), ".java")) {
            String code = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            for (String text : stringLiterals(code)) {
                for (String[] rule : JAVA_RULES) {
                    if (Pattern.compile(rule[0]).matcher(text).find()) {
                        problems.add(file.getFileName() + ": \"" + text.trim() + "\" -> " + rule[1]);
                    }
                }
            }
            if (Pattern.compile("prepareStatement\\([^;]*new String\\[\\]").matcher(code).find()) {
                problems.add(file.getFileName() + ": generated keys by column name -> use Statement.RETURN_GENERATED_KEYS");
            }
        }
        assertTrue(problems.isEmpty(), "Oracle-only SQL in the Java code:\n" + String.join("\n", problems));
    }

    @Test
    void scriptsAreMySql() throws Exception {
        List<String> problems = new ArrayList<>();
        for (Path file : TestDb.scripts()) {
            String sql = withoutComments(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
            for (String[] rule : SCRIPT_RULES) {
                Matcher m = Pattern.compile(rule[0]).matcher(sql);
                while (m.find()) {
                    problems.add(file.getFileName() + ": " + m.group() + " -> " + rule[1]);
                }
            }
            // MySQL 8 silently IGNORES a REFERENCES written on the column: every link must be FOREIGN KEY (...) REFERENCES.
            int references = count(sql, "(?i)\\bREFERENCES\\b");
            int foreignKeys = count(sql, "(?i)FOREIGN\\s+KEY\\s*\\([^)]*\\)\\s*REFERENCES\\b");
            if (references != foreignKeys) {
                problems.add(file.getFileName() + ": " + (references - foreignKeys)
                        + " REFERENCES written on a column (MySQL ignores it) -> FOREIGN KEY (col) REFERENCES t (c)");
            }
        }
        assertTrue(problems.isEmpty(), "Oracle-only SQL in db/:\n" + String.join("\n", problems));
    }

    private static List<Path> files(Path root, String suffix) throws Exception {
        try (Stream<Path> s = Files.walk(root)) {
            return s.filter(p -> p.toString().endsWith(suffix)).sorted().collect(Collectors.toList());
        }
    }

    private static int count(String text, String regex) {
        Matcher m = Pattern.compile(regex).matcher(text);
        int n = 0;
        while (m.find()) {
            n++;
        }
        return n;
    }

    /** The SQL of a script without its -- comments (texts in quotes are kept). */
    static String withoutComments(String sql) {
        StringBuilder out = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < sql.length(); i++) {
            char c = sql.charAt(i);
            if (c == '\'') {
                quoted = !quoted;
            } else if (!quoted && c == '-' && i + 1 < sql.length() && sql.charAt(i + 1) == '-') {
                while (i < sql.length() && sql.charAt(i) != '\n') {
                    i++;
                }
                c = '\n';
            }
            out.append(c);
        }
        return out.toString();
    }

    /** Every "..." text in a Java source, skipping comments and 'x' characters. */
    static List<String> stringLiterals(String code) {
        List<String> texts = new ArrayList<>();
        int i = 0;
        while (i < code.length()) {
            char c = code.charAt(i);
            if (c == '/' && i + 1 < code.length() && code.charAt(i + 1) == '/') {
                i = code.indexOf('\n', i);
                if (i < 0) {
                    break;
                }
            } else if (c == '/' && i + 1 < code.length() && code.charAt(i + 1) == '*') {
                i = code.indexOf("*/", i + 2);
                if (i < 0) {
                    break;
                }
                i += 2;
                continue;
            } else if (c == '\'') {
                i += code.charAt(i + 1) == '\\' ? 4 : 3; // 'x' or '\x'
                while (i < code.length() && code.charAt(i - 1) != '\'') {
                    i++; // '\u0000' and similar
                }
                continue;
            } else if (c == '"') {
                StringBuilder s = new StringBuilder();
                i++;
                while (i < code.length() && code.charAt(i) != '"') {
                    if (code.charAt(i) == '\\') {
                        s.append(code.charAt(i)).append(code.charAt(i + 1));
                        i += 2;
                        continue;
                    }
                    s.append(code.charAt(i++));
                }
                texts.add(s.toString());
            }
            i++;
        }
        return texts;
    }
}
