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
import com.ajinusa.aspire.dao.Settings;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * Settings screen (ADMIN): the values in app_setting, each checked against its own
 * rule (whole number in a range, or yes/no). Changes take effect at once (the app
 * reads settings fresh each time). Every change is audited.
 */
public class SettingsService {

    /** One setting the screen shows: its key, kind and allowed range. */
    public static final class Setting {
        private final String key;
        private final boolean yesNo;
        private final int min;
        private final int max;
        private String value;

        Setting(String key, boolean yesNo, int min, int max) {
            this.key = key;
            this.yesNo = yesNo;
            this.min = min;
            this.max = max;
        }

        public String getKey() { return key; }
        /** True = Y/N; false = a whole number from min to max. */
        public boolean isYesNo() { return yesNo; }
        public int getMin() { return min; }
        public int getMax() { return max; }
        public String getValue() { return value; }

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
                new Setting(Settings.RECERT_MONTHS, false, 1, 60),
                new Setting(Settings.EXPIRY_WARNING_DAYS, false, 0, 365),
                new Setting(Settings.VERSATILITY_O_PERCENT, false, 100, 400),
                // L and I count less than a U (owner, 2026-12-03: 50 and 25).
                new Setting(Settings.VERSATILITY_L_PERCENT, false, 0, 100),
                new Setting(Settings.VERSATILITY_I_PERCENT, false, 0, 100),
                new Setting(Settings.ALLOW_SELF_APPROVAL, true, 0, 0),
                new Setting(Settings.NEW_EMPLOYEE_DAYS, false, 0, 365),
                new Setting(Settings.ROSTER_CONFIRM_MINUTES, false, 5, 240),
                new Setting(Settings.LOGIN_MAX_FAILED_ATTEMPTS, false, 1, 20),
                new Setting(Settings.LOGIN_COOLDOWN_MINUTES, false, 1, 240),
                new Setting(Settings.IDLE_TIMEOUT_MINUTES, false, 1, 480),
                new Setting(Settings.IMPORT_POLL_MINUTES, false, 1, 1440),
                new Setting(Settings.PUNCH_EARLY_MINUTES, false, 0, 720),
                new Setting(Settings.PUNCH_LATE_MINUTES, false, 0, 720)));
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

    private final DataSource dataSource;
    private final AuditDao auditDao = new AuditDao();

    public SettingsService(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** Every setting with its current value. */
    public List<Setting> list() throws SQLException {
        List<Setting> out = new ArrayList<Setting>();
        try (Connection conn = dataSource.getConnection()) {
            Map<String, String> values = Settings.all(conn);
            for (Setting d : definitions()) {
                Setting s = new Setting(d.key, d.yesNo, d.min, d.max);
                s.value = values.get(d.key);
                out.add(s);
            }
        }
        return out;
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
