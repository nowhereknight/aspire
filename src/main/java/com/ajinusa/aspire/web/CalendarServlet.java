package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.service.PlanService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * Plant calendar at /admin/calendar (ADMIN; owner, 2026-12-05, Phase 11): holiday and shutdown
 * dates. They work like a weekend: lines run only when planned on the weekend plan.
 */
@WebServlet("/admin/calendar")
public class CalendarServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        try {
            PlanService service = new PlanService(dataSource());
            req.setAttribute("holidays", service.holidays());
            req.setAttribute("shifts", service.shifts());
            req.setAttribute("reasons", com.ajinusa.aspire.dao.PlanDao.REASONS);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "admin/calendar.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        String action = req.getParameter("action");
        try {
            PlanService service = new PlanService(dataSource());
            if ("add".equals(action)) {
                LocalDate from = date(req.getParameter("from"));
                LocalDate to = date(req.getParameter("to"));
                if (from == null) {
                    throw new UserException("plan.badDates");
                }
                PlanService.OffResult r = service.addHolidays(user(req), from, to, shiftsOf(req),
                        req.getParameter("reasonCode"), req.getParameter("reason"));
                flashOff(req, r);
            } else if ("remove".equals(action)) {
                LocalDate d = date(req.getParameter("date"));
                String shift = req.getParameter("shift");
                if (d == null || shift == null) {
                    throw new UserException("error.invalidInput");
                }
                service.removeHoliday(user(req), d, shift);
                Flash.set(req, Msg.of("plan.dayOffRemoved", d.toString()));
            } else {
                throw new UserException("error.invalidInput");
            }
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, "/admin/calendar");
    }

    /** The shift boxes ticked (name "shift", several). */
    static java.util.List<String> shiftsOf(HttpServletRequest req) {
        String[] v = req.getParameterValues("shift");
        return v == null ? java.util.Collections.<String>emptyList() : java.util.Arrays.asList(v);
    }

    /** The message after adding days off (owner, 2026-12-07): how many, and lines left running. */
    static void flashOff(HttpServletRequest req, PlanService.OffResult r) {
        if (r.getAdded() == 0) {
            Flash.set(req, Msg.of("plan.daysOffNone"));
        } else if (r.getLeftRunning().isEmpty()) {
            Flash.set(req, Msg.of("plan.daysOffAdded", r.getAdded()));
        } else {
            Flash.set(req, Msg.of("plan.daysOffLeftRunning", r.getAdded(), String.join(", ", r.getLeftRunning())));
        }
    }

    /** yyyy-MM-dd, or null when blank or not a date. */
    static LocalDate date(String s) {
        if (s == null || s.trim().isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(s.trim());
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
