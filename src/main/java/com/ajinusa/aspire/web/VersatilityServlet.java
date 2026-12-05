package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Collections;
import java.util.List;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.Page;
import com.ajinusa.aspire.model.PageRequest;
import com.ajinusa.aspire.service.CoverageService;
import com.ajinusa.aspire.service.VersatilityService;
import com.ajinusa.aspire.util.AppClock;

/**
 * Worker versatility ranking (Phase 10, owner 2026-12-03; read only, everyone signed in):
 *   /reports/versatility?shift=&line=&area=&q=&page=&size=&sort=&dir=
 * Sortable headings (owner, 2026-12-03): rank (default), ID, name, score, O, U, L, I, expiring.
 * Shown in batches (10/20/50); printing prints the batch shown (50 = the most at once).
 */
@WebServlet("/reports/versatility")
public class VersatilityServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    /** Sort keys of the headings (fixed). */
    static final List<String> SORT_KEYS = Arrays.asList("rank", "id", "name", "score", "o", "u", "l", "i", "expiring");

    /** The order for a heading; null = the ranking itself ("rank"). */
    private static Comparator<VersatilityService.Row> comparator(String key) {
        switch (key) {
            case "id": return Comparator.comparing(VersatilityService.Row::getAssociateId);
            case "name": return Comparator.comparing(VersatilityService.Row::getName, String.CASE_INSENSITIVE_ORDER);
            case "score": return Comparator.comparingDouble(VersatilityService.Row::getScore);
            case "o": return Comparator.comparingInt(VersatilityService.Row::getO);
            case "u": return Comparator.comparingInt(VersatilityService.Row::getU);
            case "l": return Comparator.comparingInt(VersatilityService.Row::getL);
            case "i": return Comparator.comparingInt(VersatilityService.Row::getI);
            case "expiring": return Comparator.comparingInt(VersatilityService.Row::getExpiringSoon);
            default: return null;
        }
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        VersatilityService service = new VersatilityService(dataSource());
        CoverageService coverage = new CoverageService(dataSource());
        String shift = req.getParameter("shift");
        shift = shift == null ? "" : shift.trim();
        Long lineId = longParam(req, "line");
        Long areaId = longParam(req, "area");
        String q = req.getParameter("q");
        q = q == null ? "" : q.trim();
        try {
            req.setAttribute("shifts", coverage.shifts());
            req.setAttribute("lines", coverage.mainLines());
            req.setAttribute("areas", service.areas());
            req.setAttribute("shift", shift);
            req.setAttribute("lineId", lineId);
            req.setAttribute("areaId", areaId);
            req.setAttribute("q", q);
            VersatilityService.Result result = service.ranking(shift, lineId, areaId, q);
            req.setAttribute("result", result);

            // Sortable headings (owner, 2026-12-03: sort by score). The rank stays the one of the
            // ranking; ties in any column keep the ranking order.
            PageRequest pr = PageRequest.parse(req.getParameter("page"), req.getParameter("size"),
                    req.getParameter("sort"), req.getParameter("dir"), SORT_KEYS, "rank", true)
                    .within(result.getRows().size());
            List<VersatilityService.Row> all = new ArrayList<VersatilityService.Row>(result.getRows());
            Comparator<VersatilityService.Row> order = comparator(pr.getSort());
            if (order != null) {
                all.sort(pr.isAscending() ? order : order.reversed()); // stable: ties keep the rank order
            } else if (!pr.isAscending()) {
                Collections.reverse(all);
            }
            int from = Math.min(pr.getOffset(), all.size());
            int to = Math.min(from + pr.getSize(), all.size());
            List<VersatilityService.Row> rows = new ArrayList<VersatilityService.Row>(all.subList(from, to));
            String filters = Page.query("shift", shift, "line", lineId == null ? null : lineId.toString(),
                    "area", areaId == null ? null : areaId.toString(), "q", q);
            req.setAttribute("pg", new Page<VersatilityService.Row>(rows, result.getRows().size(), pr).withFilters(filters));

            LocalDateTime now = LocalDateTime.now(AppClock.INSTANCE);
            req.setAttribute("printedAt", now.toLocalDate() + " " + String.format("%02d:%02d", now.getHour(), now.getMinute()));
            render(req, resp, "reports/versatility.jsp");
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }
}
