package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.service.AbsenceService;
import com.ajinusa.aspire.service.PlanService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * Planned absences at /roster/absences (owner, 2026-12-05, Phase 11): arrive late, leave early,
 * out and back, whole day(s). TL / SV / ADMIN see the list; SV and ADMIN add (pop-up) and cancel.
 */
@WebServlet("/roster/absences")
public class AbsencesServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!AbsenceService.maySee(user(req))) {
            resp.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        try {
            AbsenceService service = new AbsenceService(dataSource());
            // Filters, sorting and batches (owner, 2026-12-05).
            java.util.List<com.ajinusa.aspire.model.PlannedAbsence> all = service.list(user(req));
            String fq = blank(req.getParameter("q"));
            String fkind = blank(req.getParameter("kind"));
            String freason = blank(req.getParameter("reason"));
            String fshift = blank(req.getParameter("fshift"));
            com.ajinusa.aspire.model.PageRequest pr = com.ajinusa.aspire.model.PageRequest.parse(
                    req.getParameter("page"), req.getParameter("size"), req.getParameter("sort"), req.getParameter("dir"),
                    AbsenceService.SORT_KEYS, AbsenceService.DEFAULT_SORT, true);
            com.ajinusa.aspire.model.Page<com.ajinusa.aspire.model.PlannedAbsence> pg = AbsenceService
                    .page(all, fq, fkind, freason, fshift, pr)
                    .withFilters(com.ajinusa.aspire.model.Page.query("q", fq, "kind", fkind, "reason", freason, "fshift", fshift));
            req.setAttribute("pg", pg);
            req.setAttribute("absences", pg.getRows());
            req.setAttribute("allCount", all.size());
            req.setAttribute("fq", fq);
            req.setAttribute("fkind", fkind);
            req.setAttribute("freason", freason);
            req.setAttribute("fshift", fshift);
            req.setAttribute("canRecord", AbsenceService.mayRecord(user(req)));
            req.setAttribute("firstDate", service.firstPlannable().toString());
            PlanService plans = new PlanService(dataSource());
            req.setAttribute("shifts", plans.shifts());
            req.setAttribute("myShift", plans.shiftOf(user(req)));
            req.setAttribute("slots", service.slots());
            req.setAttribute("slotHours", service.slotHours());
            req.setAttribute("reasons", com.ajinusa.aspire.model.PlannedAbsence.REASONS);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "roster/absences.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!AbsenceService.mayRecord(user(req))) {
            resp.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        String action = req.getParameter("action");
        try {
            AbsenceService service = new AbsenceService(dataSource());
            if ("add".equals(action)) {
                AbsenceService.Request r = new AbsenceService.Request();
                r.pickId = longParam(req, "pick");
                r.typed = req.getParameter("who");
                r.kind = req.getParameter("kind");
                r.dateFrom = CalendarServlet.date(req.getParameter("dateFrom"));
                r.dateTo = CalendarServlet.date(req.getParameter("dateTo"));
                r.shiftCode = req.getParameter("shift");
                // Each kind has its own time lists on the form (minutes from the shift start;
                // only the shown ones are used).
                r.fromMin = minutes(req, "EARLY".equals(r.kind) ? "leaveAt" : "outFrom");
                r.toMin = minutes(req, "arriveAt"); // out and back: the back time follows from outFrom
                r.reason = req.getParameter("reason");
                r.note = req.getParameter("note");
                String name = service.record(user(req), r);
                Flash.set(req, Msg.of("absence.saved", name));
            } else if ("cancel".equals(action)) {
                Long id = longParam(req, "absence");
                if (id == null) {
                    throw new UserException("error.invalidInput");
                }
                Flash.set(req, Msg.of("absence.cancelled", service.cancel(user(req), id)));
            } else {
                throw new UserException("error.invalidInput");
            }
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, "/roster/absences");
    }

    /** Trimmed text, or null when blank. */
    private static String blank(String s) {
        return s == null || s.trim().isEmpty() ? null : s.trim();
    }

    /** A time list's value (minutes from the shift start), or null. */
    private Integer minutes(HttpServletRequest req, String name) {
        Long v = longParam(req, name);
        return v == null || v < 0 || v > 1440 ? null : Integer.valueOf(v.intValue());
    }
}
