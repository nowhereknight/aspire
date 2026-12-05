package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.LinkedHashMap;
import java.util.Map;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.TestData;
import com.ajinusa.aspire.TestDb;
import com.ajinusa.aspire.util.UserException;

/** Settings screen: values checked against their rules, only changes saved, all audited. */
class SettingsServiceTest {

    private DataSource ds;
    private SettingsService settings;
    private long admin;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        settings = new SettingsService(ds);
        admin = TestData.employee(ds, "1000", "ADMIN", "ACTIVE", null);
    }

    private String value(String key) throws Exception {
        return TestData.one(ds, "SELECT setting_value FROM app_setting WHERE setting_key = ?", key);
    }

    @Test
    void everySettingOnScreenExistsInTheDatabase() throws Exception {
        for (SettingsService.Setting s : settings.list()) {
            assertEquals(true, s.getValue() != null, s.getKey());
        }
        assertEquals("90", value("NEW_EMPLOYEE_DAYS"));
    }

    @Test
    void onlyChangedValuesAreSavedAndAudited() throws Exception {
        Map<String, String> v = new LinkedHashMap<String, String>();
        v.put("RECERT_MONTHS", " 18 ");
        v.put("ALLOW_SELF_APPROVAL", "n"); // seeded Y (owner, 2026-12-03)
        v.put("EXPIRY_WARNING_DAYS", "30"); // unchanged
        assertEquals(2, settings.save(admin, v));
        assertEquals("18", value("RECERT_MONTHS"));
        assertEquals("N", value("ALLOW_SELF_APPROVAL"));
        assertEquals("RECERT_MONTHS: 12 -> 18",
                TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'SETTING_UPDATE' ORDER BY audit_id"));
    }

    @Test
    void oneWrongValueSavesNothing() throws Exception {
        Map<String, String> v = new LinkedHashMap<String, String>();
        v.put("RECERT_MONTHS", "24");
        v.put("NEW_EMPLOYEE_DAYS", "-5");
        UserException e = assertThrows(UserException.class, () -> settings.save(admin, v));
        assertEquals("settings.badNumber", e.getMsg().getKey());
        assertEquals("12", value("RECERT_MONTHS"));
        Map<String, String> yn = new LinkedHashMap<String, String>();
        yn.put("ALLOW_SELF_APPROVAL", "maybe");
        assertEquals("settings.badYesNo", assertThrows(UserException.class, () -> settings.save(admin, yn))
                .getMsg().getKey());
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'SETTING_UPDATE'"));
    }
}
