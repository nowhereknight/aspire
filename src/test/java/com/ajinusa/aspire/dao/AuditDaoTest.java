package com.ajinusa.aspire.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.sql.Connection;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.TestData;
import com.ajinusa.aspire.TestDb;
import com.ajinusa.aspire.model.AuditRow;
import com.ajinusa.aspire.model.Page;
import com.ajinusa.aspire.model.PageRequest;

/** Audit log screen (owner, 2026-12-11): filters by user, action, dates and text; sorting; batches. */
class AuditDaoTest {

    private static final ZoneId ZONE = ZoneId.systemDefault();

    private DataSource ds;
    private long admin;
    private long sv;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        admin = TestData.employee(ds, "1000", "ADMIN", "ACTIVE", null);
        sv = TestData.employee(ds, "1001", "SV", "ACTIVE", null);
        try (Connection conn = ds.getConnection()) {
            at("2026-12-01T08:00:00").log(conn, admin, "1000", "LOGIN_OK", null, null, null);
            at("2026-12-02T09:00:00").log(conn, sv, null, "CERT_APPROVE", "CERTIFICATION", 7L, "Approved level U");
            at("2026-12-03T10:00:00").log(conn, null, "9999", "LOGIN_FAIL", null, null, null);
            at("2026-12-04T11:00:00").log(conn, sv, null, "ROSTER_EDIT", "ROSTER", 3L, "Moved Lee to Section 2");
            at("2026-12-05T06:30:00").log(conn, null, null, "ROSTER_START", "ROSTER", 4L, "Started by ASPIRE");
        }
    }

    private static AuditDao at(String localDateTime) {
        Instant i = java.time.LocalDateTime.parse(localDateTime).atZone(ZONE).toInstant();
        return new AuditDao(Clock.fixed(i, ZONE));
    }

    private Page<AuditRow> search(AuditDao.Filter f, String sort, String dir, String size, String page) throws Exception {
        try (Connection conn = ds.getConnection()) {
            return new AuditDao().search(conn, f, PageRequest.parse(page, size, sort, dir, AuditDao.SORT_KEYS, "when", false));
        }
    }

    @Test
    void newestFirstByDefaultWithNamesAndTypedIds() throws Exception {
        Page<AuditRow> pg = search(new AuditDao.Filter(), null, null, null, null);
        assertEquals(5, pg.getTotal());
        assertEquals("ROSTER_START", pg.getRows().get(0).getAction());
        assertNull(pg.getRows().get(0).getActorAssociateId()); // ASPIRE itself
        assertEquals("9999", pg.getRows().get(2).getTypedId()); // failed sign-in: the typed ID
        assertEquals("1001", pg.getRows().get(1).getActorAssociateId());
        assertEquals(Long.valueOf(3L), pg.getRows().get(1).getEntityId());
    }

    @Test
    void filtersByUserNobodyActionDatesAndText() throws Exception {
        AuditDao.Filter f = new AuditDao.Filter();
        f.actorId = sv;
        assertEquals(2, search(f, null, null, null, null).getTotal());

        f = new AuditDao.Filter();
        f.actorId = AuditDao.NOBODY;
        assertEquals(2, search(f, null, null, null, null).getTotal());

        f = new AuditDao.Filter();
        f.action = "LOGIN_OK";
        assertEquals(1, search(f, null, null, null, null).getTotal());

        f = new AuditDao.Filter();
        f.from = LocalDate.parse("2026-12-02");
        f.to = LocalDate.parse("2026-12-04"); // the whole last day counts
        assertEquals(3, search(f, null, null, null, null).getTotal());

        f = new AuditDao.Filter();
        f.text = "lee";
        assertEquals(1, search(f, null, null, null, null).getTotal());
    }

    @Test
    void sortsAndPages() throws Exception {
        Page<AuditRow> byAction = search(new AuditDao.Filter(), "action", "asc", null, null);
        assertEquals("CERT_APPROVE", byAction.getRows().get(0).getAction());

        Page<AuditRow> second = search(new AuditDao.Filter(), "when", "asc", "10", "1");
        assertEquals("LOGIN_OK", second.getRows().get(0).getAction());

        // A page past the end comes back to the last one.
        Page<AuditRow> far = search(new AuditDao.Filter(), null, null, "10", "9");
        assertEquals(1, far.getPage());
        assertEquals(5, far.getRows().size());
    }
}
