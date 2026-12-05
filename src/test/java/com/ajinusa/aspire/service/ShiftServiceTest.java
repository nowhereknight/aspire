package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.TestData;
import com.ajinusa.aspire.TestDb;
import com.ajinusa.aspire.model.ShiftBreak;
import com.ajinusa.aspire.util.UserException;

/** Break windows per shift (ADMIN): inside the shift, end after start, audited, never deleted. */
class ShiftServiceTest {

    private DataSource ds;
    private ShiftService shifts;
    private long admin;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        shifts = new ShiftService(ds);
        admin = TestData.employee(ds, "1000", "ADMIN", "ACTIVE", null);
    }

    @Test
    void seededLunchWindowsLieInsideTheirShifts() throws Exception {
        for (ShiftService.ShiftView s : shifts.shifts()) {
            assertEquals(1, s.getBreaks().size(), s.getShift().getCode());
            assertEquals(true, s.getBreaks().get(0).isUsable());
        }
    }

    @Test
    void breaksMustLieInsideTheShift() throws Exception {
        shifts.addBreak(admin, "NIGHT", "Break", null, " ", "02:00", "02:15"); // after midnight: fine
        assertThrows(UserException.class, () -> shifts.addBreak(admin, "DAY", "Late", null, null, "19:00", "19:30"));
        assertThrows(UserException.class, () -> shifts.addBreak(admin, "DAY", "Back", null, null, "12:00", "11:00"));
        assertThrows(UserException.class, () -> shifts.addBreak(admin, "DAY", " ", null, null, "09:00", "09:10"));
        ShiftBreak added = shifts.shifts().get(1).getBreaks().get(1);
        assertEquals("Break", added.getName().get("es")); // Spanish/Korean default to English
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'SHIFT_BREAK_ADD'"));
    }

    @Test
    void breaksAreChangedAndSwitchedOffNotDeleted() throws Exception {
        long id = Long.parseLong(TestData.one(ds, "SELECT break_id FROM shift_break WHERE shift_code = 'DAY'"));
        shifts.updateBreak(admin, id, "Lunch", "Comida", "점심", "11:45", "12:15", false);
        ShiftBreak b = shifts.shifts().get(0).getBreaks().get(0);
        assertEquals("11:45", b.getStartTime());
        assertFalse(b.isActive());
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM shift_break"));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'SHIFT_BREAK_UPDATE'"));
    }
}
