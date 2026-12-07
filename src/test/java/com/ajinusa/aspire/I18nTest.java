package com.ajinusa.aspire;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.model.Role;

/**
 * Screen text: every key must exist in English, Spanish and Korean, with a
 * value; each file must be valid UTF-8; and every key the pages and code
 * use must exist (so nobody ever sees "??key??").
 */
class I18nTest {

    private static final String[] FILES = {
        "messages.properties", "messages_es.properties", "messages_ko.properties"
    };

    @Test
    void allLanguagesHaveTheSameKeys() throws IOException {
        Set<String> english = keys(load(FILES[0]));
        for (int i = 1; i < FILES.length; i++) {
            Set<String> other = keys(load(FILES[i]));

            Set<String> missing = new TreeSet<String>(english);
            missing.removeAll(other);
            assertEquals(new TreeSet<String>(), missing, "Keys missing from " + FILES[i]);

            Set<String> extra = new TreeSet<String>(other);
            extra.removeAll(english);
            assertEquals(new TreeSet<String>(), extra, "Keys in " + FILES[i] + " but not in " + FILES[0]);
        }
    }

    @Test
    void noEmptyValues() throws IOException {
        for (String file : FILES) {
            Properties p = load(file);
            for (String key : p.stringPropertyNames()) {
                assertFalse(p.getProperty(key).trim().isEmpty(), "Empty value for " + key + " in " + file);
            }
        }
    }

    @Test
    void everyKeyUsedInPagesAndCodeExists() throws IOException {
        Set<String> used = new TreeSet<String>();
        // In JSPs:  t['key']  and  ui:fmtN(t, 'key', ...)
        collect(Paths.get("src/main/webapp"), ".jsp", Pattern.compile("t\\['([\\w.]+)'\\]"), used);
        collect(Paths.get("src/main/webapp"), ".jspf", Pattern.compile("t\\['([\\w.]+)'\\]"), used);
        collect(Paths.get("src/main/webapp"), ".jsp", Pattern.compile("fmt\\d\\(t, '([\\w.]+)'"), used);
        collect(Paths.get("src/main/webapp"), ".jspf", Pattern.compile("fmt\\d\\(t, '([\\w.]+)'"), used);
        // In Java:  Msg.of("key"  and  new UserException("key"
        collect(Paths.get("src/main/java"), ".java", Pattern.compile("Msg\\.of\\(\"([\\w.]+)\""), used);
        collect(Paths.get("src/main/java"), ".java", Pattern.compile("UserException\\(\"([\\w.]+)\""), used);
        // Keys the pages build from a value ('role.'.concat(...) and similar).
        for (String role : Role.ALL) {
            used.add("role." + role);
        }
        used.addAll(Arrays.asList("status.ACTIVE", "status.TERMINATED", "lang.en", "lang.es", "lang.ko",
                "import.status.OK", "import.status.PARTIAL", "import.status.FAILED", "import.status.RUNNING"));
        for (String col : Arrays.asList("id", "name", "dept", "role", "shift", "lines", "signIn")) {
            used.add("users.col." + col);
        }
        // Warnings and trainings (2026-12-05): names built from codes.
        for (String k : com.ajinusa.aspire.model.Warning.KINDS) {
            used.add("warning.kind." + k);
        }
        for (String k : com.ajinusa.aspire.model.Warning.LEVELS) {
            used.add("warning.level." + k);
        }
        for (String k : com.ajinusa.aspire.model.Warning.STATUSES) {
            used.add("warning.status." + k);
        }
        for (String k : com.ajinusa.aspire.model.Training.APPROVERS) {
            used.add("training.approver." + k);
        }
        for (String k : Arrays.asList("ACTIVE", "PENDING", "FAILED", "REJECTED", "VOIDED", "SUPERSEDED",
                "EXPIRED", "EXPIRING")) {
            used.add("training.status." + k);
        }
        for (String k : Arrays.asList("ACTIVE", "PENDING", "FAILED")) {
            used.add("training.recorded." + k);
        }
        // New hires (2026-12-05): follow-ups, parts, ratings, states, file kinds.
        for (int ms : com.ajinusa.aspire.model.HireFollowup.MILESTONES) {
            used.add("hire.followup." + ms);
        }
        for (String side : Arrays.asList("SV", "TL")) {
            used.add("hire.part." + side);
            used.add("hire.write." + side);
        }
        for (String r : com.ajinusa.aspire.model.HireFollowup.RATINGS) {
            used.add("hire.rating." + r);
        }
        for (String s : Arrays.asList("UPCOMING", "DUE", "OVERDUE", "DONE")) {
            used.add("hire.state." + s);
        }
        for (String k : com.ajinusa.aspire.model.HireTraining.FILE_KINDS) {
            used.add("hire.file." + k);
        }
        // Settings screen: each setting's name and help text.
        for (String key : com.ajinusa.aspire.service.SettingsService.keys()) {
            used.add(com.ajinusa.aspire.service.SettingsService.labelKey(key));
            used.add(com.ajinusa.aspire.service.SettingsService.labelKey(key) + ".help");
        }
        // Settings groups and units (owner's picture, 2026-12-07).
        for (String g : com.ajinusa.aspire.service.SettingsService.GROUPS) {
            used.add("settings.group." + g);
        }
        for (String u : com.ajinusa.aspire.service.SettingsService.units()) {
            used.add("settings.unit." + u);
        }

        Set<String> missing = new TreeSet<String>(used);
        missing.removeAll(keys(load(FILES[0])));
        assertEquals(new TreeSet<String>(), missing, "Keys used but missing from " + FILES[0]);
    }

    private static void collect(Path root, String suffix, Pattern pattern, Set<String> into) throws IOException {
        List<Path> files;
        try (Stream<Path> walk = Files.walk(root)) {
            files = walk.filter(p -> p.toString().endsWith(suffix)).collect(Collectors.toList());
        }
        for (Path f : new ArrayList<Path>(files)) {
            Matcher m = pattern.matcher(new String(Files.readAllBytes(f), StandardCharsets.UTF_8));
            while (m.find()) {
                into.add(m.group(1));
            }
        }
    }

    /** Loads a messages file strictly as UTF-8 (fails on bad bytes, e.g. a file saved as ANSI). */
    private static Properties load(String file) throws IOException {
        InputStream in = I18nTest.class.getClassLoader().getResourceAsStream(file);
        if (in == null) {
            throw new IOException("Missing " + file);
        }
        try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT))) {
            Properties p = new Properties();
            p.load(r);
            return p;
        }
    }

    private static Set<String> keys(Properties p) {
        return new TreeSet<String>(p.stringPropertyNames());
    }
}
