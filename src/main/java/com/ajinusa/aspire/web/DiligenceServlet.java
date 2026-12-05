package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAdjusters;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.service.DiligenceService;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.UserException;

/**
 * TL/SV due-diligence report (Phase 9, owner 2026-12-03; read only):
 *   /reports/diligence?from=&to=&role=&sv=&tl=  one row per TL/SV the user may see (filters:
 *                                            role SV/TL, a supervisor + their TLs, a TL)
 *   /reports/diligence/person?id=&from=&to=  the lists behind one person's numbers
 * ADMIN, SV and TL only (DiligenceService decides who sees whom). Period = work dates,
 * default the last 30 days; quick choices: this week, last week, this month.
 */
@WebServlet({"/reports/diligence", "/reports/diligence/person"})
public class DiligenceServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        CurrentUser user = user(req);
        if (!DiligenceService.canOpen(user)) {
            resp.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        DiligenceService service = new DiligenceService(dataSource());
        LocalDate today = service.today();
        LocalDate defaultFrom = today.minusDays(DiligenceService.DEFAULT_DAYS - 1);
        LocalDate from = date(req.getParameter("from"), defaultFrom);
        LocalDate to = date(req.getParameter("to"), today);
        try {
            DiligenceService.checkPeriod(from, to, today);
        } catch (UserException e) {
            req.setAttribute("flashError", e.getMsg());
            from = defaultFrom;
            to = today;
        }
        req.setAttribute("fromText", from.toString());
        req.setAttribute("toText", to.toString());
        req.setAttribute("todayText", today.toString());
        req.setAttribute("quick", quick(today));
        LocalDateTime now = LocalDateTime.now(AppClock.INSTANCE);
        req.setAttribute("printedAt", now.toLocalDate() + " " + String.format("%02d:%02d", now.getHour(), now.getMinute()));
        try {
            req.setAttribute("shiftNames", service.shiftNames());
            if ("/reports/diligence/person".equals(req.getServletPath())) {
                Long id = longParam(req, "id");
                if (id == null) {
                    resp.sendError(HttpServletResponse.SC_NOT_FOUND);
                    return;
                }
                req.setAttribute("row", service.person(user, id, from, to));
                render(req, resp, "reports/diligence-person.jsp");
            } else {
                // Filters (owner, 2026-12-03): supervisors / team leaders only, one supervisor with
                // their team leaders, or one team leader. Only people the user may see are offered.
                DiligenceService.Filter filter = new DiligenceService.Filter();
                String role = req.getParameter("role");
                filter.role = "SV".equals(role) || "TL".equals(role) ? role : null;
                filter.supervisorId = longParam(req, "sv");
                filter.teamLeaderId = longParam(req, "tl");
                req.setAttribute("filter", filter);
                req.setAttribute("report", service.report(user, from, to, filter));
                render(req, resp, "reports/diligence.jsp");
            }
        } catch (UserException e) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    private static LocalDate date(String text, LocalDate fallback) {
        if (text == null || text.trim().isEmpty()) {
            return fallback;
        }
        try {
            return LocalDate.parse(text.trim());
        } catch (DateTimeParseException e) {
            return fallback;
        }
    }

    /** Quick periods: name -> {from, to}. */
    private static Map<String, String[]> quick(LocalDate today) {
        Map<String, String[]> out = new LinkedHashMap<String, String[]>();
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        out.put("last30", new String[] {today.minusDays(DiligenceService.DEFAULT_DAYS - 1).toString(), today.toString()});
        out.put("thisWeek", new String[] {monday.toString(), today.toString()});
        out.put("lastWeek", new String[] {monday.minusDays(7).toString(), monday.minusDays(1).toString()});
        out.put("thisMonth", new String[] {today.withDayOfMonth(1).toString(), today.toString()});
        return out;
    }
}
