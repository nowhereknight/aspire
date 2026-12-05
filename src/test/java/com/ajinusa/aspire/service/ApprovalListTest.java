package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.model.CertRow;
import com.ajinusa.aspire.model.Page;
import com.ajinusa.aspire.model.PageRequest;

/** Approvals list in batches, with filters and sorting (owner, 2026-12-03). */
class ApprovalListTest {

    private static CertRow row(long id, String last, String first, long lineId, String line,
                               String section, String level, long minute) {
        return new CertRow(id, id, "A" + id, last, first, "DAY", "ACTIVE", id, "S" + id, section, lineId, line,
                level, null, false, "PENDING", 9003, "Lider, José", new Timestamp(minute * 60000L), null,
                null, null, null, null, null, null, null, null, null);
    }

    private static List<CertRow> sample() {
        return Arrays.asList(
                row(1, "Núñez", "Ana", 10, "DASH No. 1", "Section 1", "U", 30),
                row(2, "Baker", "Bob", 20, "Cva QTR", "Weld", "L", 10),
                row(3, "Cruz", "Carla", 10, "DASH No. 1", "Section 2", "U", 20));
    }

    private static List<Long> ids(Page<CertRow> p) {
        List<Long> out = new ArrayList<Long>();
        for (CertRow c : p.getRows()) {
            out.add(c.getCertId());
        }
        return out;
    }

    private static PageRequest req(String sort, String dir, String size, String page) {
        return PageRequest.parse(page, size, sort, dir, ApprovalList.SORT_KEYS, ApprovalList.DEFAULT_SORT, true);
    }

    @Test
    void oldestFirstByDefaultAndFiltersNarrowTheList() {
        assertEquals(Arrays.asList(2L, 3L, 1L), ids(ApprovalList.page(null, sample(), null, null, null, null, req(null, null, null, null))));
        // Text ignores accents and case; line and level filters.
        assertEquals(Arrays.asList(1L), ids(ApprovalList.page(null, sample(), "nunez", null, null, null, req(null, null, null, null))));
        assertEquals(Arrays.asList(3L, 1L), ids(ApprovalList.page(null, sample(), null, 10L, null, null, req(null, null, null, null))));
        assertEquals(Arrays.asList(2L), ids(ApprovalList.page(null, sample(), null, null, "L", null, req(null, null, null, null))));
        // No TL signature on any of them.
        assertEquals(3, ApprovalList.page(null, sample(), null, null, null, "waitingTl", req(null, null, null, null)).getTotal());
        assertEquals(0, ApprovalList.page(null, sample(), null, null, null, "signed", req(null, null, null, null)).getTotal());
    }

    @Test
    void sortsAndPages() {
        assertEquals(Arrays.asList(1L, 3L, 2L), ids(ApprovalList.page(null, sample(), null, null, null, null, req("worker", "desc", null, null))));
        // 10 per page over 25 rows: page 3 has the last 5; a page past the end shows the last one.
        List<CertRow> many = new ArrayList<CertRow>();
        for (int i = 1; i <= 25; i++) {
            many.add(row(i, "W" + i, "X", 10, "L", "S", "U", i));
        }
        Page<CertRow> p3 = ApprovalList.page(null, many, null, null, null, null, req(null, null, "10", "3"));
        assertEquals(5, p3.getRows().size());
        assertEquals(21L, p3.getRows().get(0).getCertId());
        assertEquals(3, ApprovalList.page(null, many, null, null, null, null, req(null, null, "10", "9")).getPage());
        // Line choices by name: "Cva QTR" before "DASH No. 1".
        assertEquals(Arrays.asList(20L, 10L), lineIds(ApprovalList.lines(sample())));
    }

    private static List<Long> lineIds(List<ApprovalList.LineChoice> lines) {
        List<Long> out = new ArrayList<Long>();
        for (ApprovalList.LineChoice l : lines) {
            out.add(l.getLineId());
        }
        return out;
    }
}
