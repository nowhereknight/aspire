package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.sql.Connection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.TestData;
import com.ajinusa.aspire.TestDb;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.util.UserException;

/** Areas: names, supervisors per shift, lines in areas, and what that gives supervisors. */
class AreaServiceTest {

    private DataSource ds;
    private AreaService areas;
    private long admin;
    private long l1;
    private long sub;
    private long l2;
    private long svDay;
    private long svNight;
    private long tl;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        areas = new AreaService(ds);
        admin = TestData.employee(ds, "1000", "ADMIN", "ACTIVE", null);
        new StructureImportService(ds).importCsv(new StringReader(
                "Line code,Line name,Parent line code,Section code,Section name\n"
                + "L1,Line 1,,S1,Section 1\n"
                + "L1-SUB,Line 1 sub,L1,B1,Sub section\n"
                + "L2,Line 2,,T1,Other section\n"), "p.csv", admin, "UPLOAD");
        l1 = id("SELECT line_id FROM line WHERE line_code = 'L1'");
        sub = id("SELECT line_id FROM line WHERE line_code = 'L1-SUB'");
        l2 = id("SELECT line_id FROM line WHERE line_code = 'L2'");
        svDay = person("2001", "SV", "DAY");
        svNight = person("2002", "SV", "NIGHT");
        tl = person("2003", "TL", "DAY");
    }

    private long person(String associateId, String role, String shift) throws Exception {
        long id = TestData.employee(ds, associateId, role, "ACTIVE", null);
        TestData.exec(ds, "UPDATE aspire_employee SET shift_code = ? WHERE employee_id = ?", shift, id);
        return id;
    }

    private long id(String sql, Object... params) throws Exception {
        return Long.parseLong(TestData.one(ds, sql, params));
    }

    private CurrentUser user(long employeeId) throws Exception {
        try (Connection c = ds.getConnection()) {
            return new EmployeeDao().loadCurrentUser(c, employeeId);
        }
    }

    private int saveArea(long areaId, String name, boolean active, Long day, Long night) throws Exception {
        Map<String, Long> svs = new LinkedHashMap<String, Long>();
        svs.put("DAY", day);
        svs.put("NIGHT", night);
        return areas.saveAreas(admin, Collections.singletonMap(areaId, new AreaService.AreaEdit(name, active, svs)));
    }

    private int saveLine(long lineId, Long areaId) throws Exception {
        return areas.saveLines(admin, Collections.singletonMap(lineId, areaId));
    }

    private static String keyOf(Action a) throws Exception {
        try {
            a.run();
        } catch (UserException e) {
            return e.getMsg().getKey();
        }
        return "(no error)";
    }

    private interface Action {
        void run() throws Exception;
    }

    @Test
    void anAreasSupervisorsManageItsLinesPerShiftAndSublinesFollowOrGoElsewhere() throws Exception {
        long dash = areas.add(admin, " Dash ");
        long north = areas.add(admin, "North");
        assertEquals(2, saveArea(dash, "Dash", true, svDay, svNight));
        assertEquals(1, saveLine(l1, dash));

        // Line 1 and its subline (following it) belong to the Dash supervisors, per shift.
        assertTrue(user(svDay).leads(l1, "DAY") && user(svDay).leads(sub, "DAY"));
        assertTrue(!user(svDay).leads(l1, "NIGHT"));
        assertTrue(user(svNight).leads(sub, "NIGHT"));
        assertTrue(!user(svDay).leadsLine(l2));

        // The subline placed in another area leaves the Dash supervisors.
        assertEquals(1, saveLine(sub, north));
        assertTrue(!user(svDay).leads(sub, "DAY"));
        assertEquals(0, saveLine(sub, north)); // nothing changed

        // What the screen shows: line 2 has no area; North has no supervisors (2 shifts).
        AreaService.View v = areas.view();
        assertEquals(1, v.getLinesWithoutArea());
        assertEquals(2, v.getMissingSupervisors());
        assertEquals(3, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action IN ('LINE_AREA', 'AREA_SUPERVISOR') "
                + "AND details LIKE '%Dash%'"));
    }

    @Test
    void namesAreRequiredAndUniqueAndAnAreaWithLinesStaysActive() throws Exception {
        long dash = areas.add(admin, "Dash");
        assertEquals("areas.nameTaken", keyOf(() -> areas.add(admin, "DASH")));
        assertEquals("areas.nameRequired", keyOf(() -> areas.add(admin, "  ")));
        saveLine(l1, dash);
        assertEquals("areas.stillHasLines", keyOf(() -> saveArea(dash, "Dash", false, null, null)));
        saveLine(l1, null);
        assertEquals(1, saveArea(dash, "Dash floor", false, null, null));
        assertEquals("N", TestData.one(ds, "SELECT active_yn FROM area WHERE area_id = ?", dash));
        // An inactive area cannot be chosen for a line.
        assertEquals("error.invalidInput", keyOf(() -> saveLine(l1, dash)));
    }

    @Test
    void onlyActiveSupervisorsOfThatShift() throws Exception {
        long dash = areas.add(admin, "Dash");
        assertEquals("areas.badSupervisor", keyOf(() -> saveArea(dash, "Dash", true, svNight, null))); // night SV on days
        assertEquals("areas.badSupervisor", keyOf(() -> saveArea(dash, "Dash", true, tl, null)));      // not an SV
        saveArea(dash, "Dash", true, svDay, null);
        // A supervisor who leaves stays until someone else is picked (saving other things still works).
        TestData.exec(ds, "UPDATE hr_common.employee SET status = 'TERMINATED' WHERE employee_id = ?", svDay);
        assertEquals(0, saveArea(dash, "Dash", true, svDay, null));
        assertEquals(2, areas.view().getMissingSupervisors()); // DAY (left) + NIGHT (nobody)
        saveArea(dash, "Dash", true, null, null);
        assertNull(TestData.one(ds, "SELECT employee_id FROM area_supervisor WHERE area_id = ?", dash));
    }

    @Test
    void aSupervisorInChargeOfAnAreaKeepsRoleAndShift() throws Exception {
        long dash = areas.add(admin, "Dash");
        saveArea(dash, "Dash", true, svDay, null);
        UserService users = new UserService(ds);
        assertEquals("user.svHasAreas",
                keyOf(() -> users.updateProfile(admin, svDay, "QUALITY", "DAY", Collections.<Long>emptyList(), null)));
        assertEquals("user.svHasAreas",
                keyOf(() -> users.updateProfile(admin, svDay, "SV", "NIGHT", Collections.<Long>emptyList(), null)));
        saveArea(dash, "Dash", true, null, null);
        users.updateProfile(admin, svDay, "SV", "NIGHT", Collections.<Long>emptyList(), null);
        assertEquals("NIGHT", TestData.one(ds, "SELECT shift_code FROM employee WHERE employee_id = ?", svDay));
    }
}
