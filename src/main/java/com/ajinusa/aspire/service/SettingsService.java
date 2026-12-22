package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.PunchDao;
import com.ajinusa.aspire.dao.Settings;
import com.ajinusa.aspire.dao.ShiftDao;
import com.ajinusa.aspire.util.AppConfig;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * Settings screen (ADMIN): the values in app_setting, each checked against its own
 * rule (whole number in a range, or yes/no). Changes take effect at once (the app
 * reads settings fresh each time). Every change is audited.
 */
public class SettingsService {

    /** Groups on the screen, in screen order (owner's picture, 2026-12-07); text keys settings.group.<code>. */
    public static final List<String> GROUPS = Collections.unmodifiableList(Arrays.asList(
            "CERTS", "VERSATILITY", "PEOPLE", "ROSTERS", "SIGNIN", "ADP"));

    /** One setting the screen shows: its key, kind, allowed range, group and unit. */
    public static final class Setting {
        private final String key;
        private final boolean yesNo;
        private final int min;
        private final int max;
        private final String group;
        private final String unit;
        private String value;
        private boolean inUse = true;

        Setting(String key, boolean yesNo, int min, int max, String group, String unit) {
            this.key = key;
            this.yesNo = yesNo;
            this.min = min;
            this.max = max;
            this.group = group;
            this.unit = unit;
        }

        public String getKey() { return key; }
        /** True = Y/N; false = a whole number from min to max. */
        public boolean isYesNo() { return yesNo; }
        public int getMin() { return min; }
        public int getMax() { return max; }
        public String getValue() { return value; }
        /** Group code (GROUPS). */
        public String getGroup() { return group; }
        /** Unit text key under settings.unit. ("" = none). */
        public String getUnit() { return unit; }
        /**
         * True when ASPIRE really uses the value now ("In use"); false = "Pending": the ADP drop
         * folder interval while IT has not set the folder, the clock-in windows while no
         * clock-in file was ever imported.
         */
        public boolean isInUse() { return inUse; }
        /** The value as a whole number (0 if not one). */
        public int getNumber() {
            try {
                return Integer.parseInt(value);
            } catch (NumberFormatException e) {
                return 0;
            }
        }

        /** The cleaned value if allowed, else null. */
        String check(String text) {
            String t = text == null ? "" : text.trim().toUpperCase();
            if (yesNo) {
                return "Y".equals(t) || "N".equals(t) ? t : null;
            }
            try {
                int n = Integer.parseInt(t);
                return n >= min && n <= max ? String.valueOf(n) : null;
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }

    /** The settings on screen, in screen order, with their rules. */
    private static List<Setting> definitions() {
        return Collections.unmodifiableList(Arrays.asList(
                new Setting(Settings.RECERT_MONTHS, false, 1, 60, "CERTS", "months"),
                new Setting(Settings.EXPIRY_WARNING_DAYS, false, 0, 365, "CERTS", "days"),
                new Setting(Settings.ALLOW_SELF_APPROVAL, true, 0, 0, "CERTS", ""),
                // Shown I, L, (U = 100, fixed), O. L and I count less than a U (owner, 2026-12-03: 50 and 25).
                new Setting(Settings.VERSATILITY_I_PERCENT, false, 0, 100, "VERSATILITY", "percent"),
                new Setting(Settings.VERSATILITY_L_PERCENT, false, 0, 100, "VERSATILITY", "percent"),
                new Setting(Settings.VERSATILITY_O_PERCENT, false, 100, 400, "VERSATILITY", "percent"),
                new Setting(Settings.NEW_EMPLOYEE_DAYS, false, 0, 365, "PEOPLE", "days"),
                new Setting(Settings.WARNING_COUNT_MONTHS, false, 1, 60, "PEOPLE", "months"),
                new Setting(Settings.ROSTER_CONFIRM_MINUTES, false, 5, 240, "ROSTERS", "minAfterStart"),
                // Owner, 2026-12-10: a line may start with at least 50 % of its spots covered.
                new Setting(Settings.ROSTER_MIN_START_PERCENT, false, 1, 100, "ROSTERS", "percent"),
                // Owner, 2026-12-21: still pending at 6:45 (15 min after the start) = absent.
                new Setting(Settings.ATTENDANCE_ABSENT_MINUTES, false, 1, 240, "ROSTERS", "minAfterStart"),
                // Planned absences: times every 4 h from the shift start (owner, 2026-12-05; may change).
                new Setting(Settings.ABSENCE_SLOT_HOURS, false, 1, 12, "ROSTERS", "hours"),
                new Setting(Settings.LOGIN_MAX_FAILED_ATTEMPTS, false, 1, 20, "SIGNIN", "attempts"),
                new Setting(Settings.LOGIN_COOLDOWN_MINUTES, false, 1, 240, "SIGNIN", "minutes"),
                new Setting(Settings.IDLE_TIMEOUT_MINUTES, false, 1, 480, "SIGNIN", "minutes"),
                new Setting(Settings.IMPORT_POLL_MINUTES, false, 1, 1440, "ADP", "minutes"),
                new Setting(Settings.PUNCH_EARLY_MINUTES, false, 0, 720, "ADP", "minBeforeStart"),
                new Setting(Settings.PUNCH_LATE_MINUTES, false, 0, 720, "ADP", "minAfterStart")));
    }

    /** Message key of a setting's name on screen (its help text adds ".help"). */
    public static String labelKey(String settingKey) {
        return "setting." + settingKey;
    }

    /** The keys of every setting on screen (I18nTest checks their names exist in all languages). */
    public static List<String> keys() {
        List<String> out = new ArrayList<String>();
        for (Setting d : definitions()) {
            out.add(d.key);
        }
        return out;
    }

    /** The units used on screen (I18nTest checks their texts exist). */
    public static List<String> units() {
        List<String> out = new ArrayList<String>();
        for (Setting d : definitions()) {
            if (!d.unit.isEmpty() && !out.contains(d.unit)) {
                out.add(d.unit);
            }
        }
        return out;
    }

    private final DataSource dataSource;
    private final AuditDao auditDao = new AuditDao();

    public SettingsService(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** Every setting with its current value and whether it is in use. */
    public List<Setting> list() throws SQLException {
        List<Setting> out = new ArrayList<Setting>();
        try (Connection conn = dataSource.getConnection()) {
            Map<String, String> values = Settings.all(conn);
            boolean folder = AppConfig.adpImportDir() != null;
            boolean punches = new PunchDao().any(conn);
            for (Setting d : definitions()) {
                Setting s = new Setting(d.key, d.yesNo, d.min, d.max, d.group, d.unit);
                s.value = values.get(d.key);
                if (Settings.IMPORT_POLL_MINUTES.equals(d.key)) {
                    s.inUse = folder;
                } else if (Settings.PUNCH_EARLY_MINUTES.equals(d.key) || Settings.PUNCH_LATE_MINUTES.equals(d.key)) {
                    s.inUse = punches;
                }
                out.add(s);
            }
        }
        return out;
    }

    /** One group of settings on the screen. */
    public static final class Group {
        private final String code;
        private final List<Setting> settings = new ArrayList<Setting>();

        Group(String code) {
            this.code = code;
        }

        public String getCode() { return code; }
        public List<Setting> getSettings() { return settings; }
        /** The group's icon (icon.tag name). */
        public String getIcon() {
            switch (code) {
                case "CERTS": return "award";
                case "VERSATILITY": return "chart-column";
                case "PEOPLE": return "user-plus";
                case "ROSTERS": return "calendar-days";
                case "SIGNIN": return "lock";
                default: return "file-clock";
            }
        }
    }

    /** The settings in their groups, screen order. */
    public static List<Group> groups(List<Setting> settings) {
        List<Group> out = new ArrayList<Group>();
        for (String code : GROUPS) {
            Group g = new Group(code);
            for (Setting s : settings) {
                if (code.equals(s.group)) {
                    g.settings.add(s);
                }
            }
            out.add(g);
        }
        return out;
    }

    /**
     * Worked examples under some settings, from the first shift's times and the saved values
     * (24-hour "HH:mm"; the page shows them as AM/PM): roster due time, planned absence times,
     * clock-in window.
     */
    public static final class Examples {
        private String shiftStart = "";
        private String dueAt = "";
        private String absentAt = "";
        private final List<String> absenceTimes = new ArrayList<String>();
        private String punchFrom = "";
        private String punchTo = "";

        public String getShiftStart() { return shiftStart; }
        public String getDueAt() { return dueAt; }
        /** When people still pending are marked absent (ATTENDANCE_ABSENT_MINUTES after the start). */
        public String getAbsentAt() { return absentAt; }
        public List<String> getAbsenceTimes() { return absenceTimes; }
        public String getPunchFrom() { return punchFrom; }
        public String getPunchTo() { return punchTo; }
        public boolean isReady() { return !shiftStart.isEmpty(); }
    }

    /** Examples for the first shift of the day (none when no shift is set up). */
    public Examples examples(List<Setting> settings) throws SQLException {
        Examples ex = new Examples();
        List<String[]> shifts;
        try (Connection conn = dataSource.getConnection()) {
            shifts = new ShiftDao().shiftTimes(conn);
        }
        if (shifts.isEmpty()) {
            return ex;
        }
        Map<String, Integer> n = new java.util.HashMap<String, Integer>();
        for (Setting s : settings) {
            n.put(s.key, s.getNumber());
        }
        int start = minutes(shifts.get(0)[1]);
        int end = minutes(shifts.get(0)[2]);
        int length = Math.floorMod(end - start, 24 * 60);
        if (length == 0) {
            length = 24 * 60;
        }
        ex.shiftStart = hhmm(start);
        ex.dueAt = hhmm(start + n.get(Settings.ROSTER_CONFIRM_MINUTES));
        ex.absentAt = hhmm(start + n.get(Settings.ATTENDANCE_ABSENT_MINUTES));
        int step = n.get(Settings.ABSENCE_SLOT_HOURS) * 60;
        for (int m = step; step > 0 && m < length; m += step) {
            ex.absenceTimes.add(hhmm(start + m));
        }
        ex.punchFrom = hhmm(start - n.get(Settings.PUNCH_EARLY_MINUTES));
        ex.punchTo = hhmm(start + n.get(Settings.PUNCH_LATE_MINUTES));
        return ex;
    }

    private static int minutes(String hhmm) {
        return Integer.parseInt(hhmm.substring(0, 2)) * 60 + Integer.parseInt(hhmm.substring(3, 5));
    }

    private static String hhmm(int minutes) {
        int m = Math.floorMod(minutes, 24 * 60);
        return String.format("%02d:%02d", m / 60, m % 60);
    }

    /**
     * Saves the values that changed (key -> text from the form). All are checked first:
     * one wrong value saves nothing. Returns how many changed.
     */
    public int save(final long actorId, final Map<String, String> values) throws SQLException {
        final List<String[]> changes = new ArrayList<String[]>();
        return Tx.run(dataSource, new Tx.Work<Integer>() {
            @Override
            public Integer run(Connection conn) throws SQLException {
                Map<String, String> current = Settings.all(conn);
                for (Setting d : definitions()) {
                    if (!values.containsKey(d.key)) {
                        continue;
                    }
                    String clean = d.check(values.get(d.key));
                    if (clean == null) {
                        // The setting's name in the reader's language.
                        Msg name = Msg.of(labelKey(d.key));
                        throw d.yesNo ? new UserException("settings.badYesNo", name)
                                : new UserException("settings.badNumber", name, d.min, d.max);
                    }
                    if (!clean.equals(current.get(d.key))) {
                        changes.add(new String[] {d.key, current.get(d.key), clean});
                    }
                }
                for (String[] c : changes) {
                    Settings.set(conn, c[0], c[2]);
                    auditDao.log(conn, actorId, null, "SETTING_UPDATE", "APP_SETTING", null,
                            c[0] + ": " + c[1] + " -> " + c[2]);
                }
                return changes.size();
            }
        });
    }
}
