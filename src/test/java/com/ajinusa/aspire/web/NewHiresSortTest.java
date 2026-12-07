package com.ajinusa.aspire.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.model.NewHire;

/** New hires list sorting (owner, 2026-12-07): fixed keys, ties = newest hire first, then name. */
class NewHiresSortTest {

    private static NewHire hire(String name, String hired, String shift, int sessions) {
        NewHire h = new NewHire();
        h.setName(name);
        h.setHireDate(LocalDate.parse(hired));
        h.setShiftCode(shift);
        h.setSessions(sessions);
        return h;
    }

    private static String names(List<NewHire> list) {
        StringBuilder sb = new StringBuilder();
        for (NewHire h : list) {
            sb.append(sb.length() == 0 ? "" : ",").append(h.getName());
        }
        return sb.toString();
    }

    private static String sorted(String key, boolean asc, List<NewHire> people) {
        List<NewHire> list = new ArrayList<NewHire>(people);
        list.sort(asc ? NewHiresServlet.comparator(key) : NewHiresServlet.comparator(key).reversed());
        return names(list);
    }

    @Test
    void eachColumnSortsBothWays() {
        List<NewHire> people = Arrays.asList(
                hire("Cruz", "2026-11-01", "NIGHT", 1),
                hire("avila", "2026-12-01", "DAY", 0),
                hire("Brown", "2026-10-15", null, 2));
        assertEquals("avila,Brown,Cruz", sorted("name", true, people), "ignoring case");
        assertEquals("Cruz,Brown,avila", sorted("name", false, people));
        assertEquals("avila,Cruz,Brown", sorted("hired", false, people), "newest first");
        assertEquals("avila,Cruz,Brown", sorted("shift", true, people), "no shift last");
        assertEquals("avila,Cruz,Brown", sorted("training", true, people), "fewest sessions first");
        assertEquals(7, NewHiresServlet.SORT_KEYS.size());
    }
}
