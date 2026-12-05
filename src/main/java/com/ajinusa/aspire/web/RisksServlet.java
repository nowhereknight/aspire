package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.Page;
import com.ajinusa.aspire.model.PageRequest;
import com.ajinusa.aspire.model.ShiftOption;
import com.ajinusa.aspire.service.CoverageService;
import com.ajinusa.aspire.service.VersatilityService;

/**
 * Single points of failure at /coverage/risks (Phase 5; everyone signed in): every
 * critical section with its qualified headcount per shift against its minimum.
 *
 * Filters, sorting and batches (owner, 2026-12-04):
 *   ?show=short|all   below the minimum (default) or every critical section
 *   &shift=DAY        "below the minimum" judged on that shift only (blank = any shift)
 *   &area= &line=     an area, a main line (its sublines included)
 *   &q=               part of a line, section or station name
 *   &sort=gap|line|section|min|s0|s1...|noshift &dir= &page= &size=
 * Default order: worst gap first, then line and section name.
 */
@WebServlet("/coverage/risks")
public class RisksServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        CoverageService coverage = new CoverageService(dataSource());
        boolean onlyShort = !"all".equals(req.getParameter("show"));
        String shift = trim(req.getParameter("shift"));
        Long lineId = longParam(req, "line");
        Long areaId = longParam(req, "area");
        String q = trim(req.getParameter("q"));
        try {
            CoverageService.Risks risks = coverage.risks();
            List<ShiftOption> shifts = risks.getShifts();
            int shiftIndex = -1;
            for (int i = 0; i < shifts.size(); i++) {
                if (shifts.get(i).getCode().equals(shift)) {
                    shiftIndex = i;
                }
            }
            if (shiftIndex < 0) {
                shift = "";
            }

            // Filter.
            String needle = q.toLowerCase(Locale.ROOT);
            List<CoverageService.Risk> all = new ArrayList<CoverageService.Risk>();
            for (CoverageService.Risk r : risks.getRows()) {
                boolean shortHere = shiftIndex < 0 ? r.isBelowMinimum() : r.countOn(shiftIndex) < r.getMinQualified();
                if (onlyShort && !shortHere) {
                    continue;
                }
                if (lineId != null && r.getMainLineId() != lineId) {
                    continue;
                }
                if (areaId != null && !areaId.equals(r.getAreaId())) {
                    continue;
                }
                if (!needle.isEmpty() && !(r.getLineName() + " " + r.getSectionName() + " " + r.getStations())
                        .toLowerCase(Locale.ROOT).contains(needle)) {
                    continue;
                }
                all.add(r);
            }

            // Sort (fixed keys; one per shift column: s0, s1, ...).
            List<String> keys = new ArrayList<String>();
            keys.add("gap");
            keys.add("line");
            keys.add("section");
            keys.add("min");
            for (int i = 0; i < shifts.size(); i++) {
                keys.add("s" + i);
            }
            keys.add("noshift");
            PageRequest pr = PageRequest.parse(req.getParameter("page"), req.getParameter("size"),
                    req.getParameter("sort"), req.getParameter("dir"), keys, "gap", false).within(all.size());
            Comparator<CoverageService.Risk> byName = Comparator
                    .comparing(CoverageService.Risk::getLineName, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(CoverageService.Risk::getSectionName, String.CASE_INSENSITIVE_ORDER);
            Comparator<CoverageService.Risk> order = comparator(pr.getSort());
            if (!pr.isAscending()) {
                order = order.reversed();
            }
            all.sort(order.thenComparing(byName)); // ties: by line, then section

            int from = Math.min(pr.getOffset(), all.size());
            int to = Math.min(from + pr.getSize(), all.size());
            String filters = Page.query("show", onlyShort ? null : "all", "shift", shift,
                    "area", areaId == null ? null : areaId.toString(),
                    "line", lineId == null ? null : lineId.toString(), "q", q);
            req.setAttribute("pg", new Page<CoverageService.Risk>(
                    new ArrayList<CoverageService.Risk>(all.subList(from, to)), all.size(), pr).withFilters(filters));
            req.setAttribute("risks", risks);
            req.setAttribute("onlyShort", onlyShort);
            req.setAttribute("shift", shift);
            req.setAttribute("lineId", lineId);
            req.setAttribute("areaId", areaId);
            req.setAttribute("q", q);
            req.setAttribute("lines", coverage.mainLines());
            req.setAttribute("areas", new VersatilityService(dataSource()).areas());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "coverage/risks.jsp");
    }

    /** The order of a heading, ascending (the gap: the most short last). */
    private static Comparator<CoverageService.Risk> comparator(String key) {
        switch (key) {
            case "line": return Comparator.comparing(CoverageService.Risk::getLineName, String.CASE_INSENSITIVE_ORDER);
            case "section": return Comparator.comparing(CoverageService.Risk::getSectionName, String.CASE_INSENSITIVE_ORDER);
            case "min": return Comparator.comparingInt(CoverageService.Risk::getMinQualified);
            case "noshift": return Comparator.comparingInt(CoverageService.Risk::getNoShift);
            case "gap": return Comparator.comparingInt(CoverageService.Risk::getWorstGap);
            default: // s0, s1, ...: qualified people on that shift
                final int i = Integer.parseInt(key.substring(1));
                return Comparator.comparingInt(r -> r.countOn(i));
        }
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }
}
