package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.ShiftOption;
import com.ajinusa.aspire.service.PlanService;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * Weekend plan at /roster/weekend?view=&date=&shift= (owner, 2026-12-05, Phase 11): on a day off
 * (its shift's weekend, a holiday or shutdown) lines do not run unless planned here. An SV ticks
 * the lines of their areas for their shift, ADMIN any line. At the shift start the lines not
 * ticked start as "Line won’t start now" (no alarms); a line that runs anyway is started by its TL.
 * <p>
 * Shown as a calendar (owner, 2026-12-05): view = month (default), week or day; tapping a day
 * opens its day view, where the lines are ticked (one form per shift). shift = a shift code or
 * "all" (default: an SV's own shift, ADMIN all shifts).
 */
@WebServlet("/roster/weekend")
public class WeekendPlanServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!PlanService.mayPlan(user(req))) {
            resp.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        try {
            PlanService service = new PlanService(dataSource());
            String view = req.getParameter("view");
            view = "week".equals(view) || "day".equals(view) ? view : "month";
            LocalDate date = CalendarServlet.date(req.getParameter("date"));
            if (date == null) {
                date = LocalDate.now(AppClock.INSTANCE);
            }
            List<ShiftOption> shifts = service.shifts();
            String shift = req.getParameter("shift");
            if (shift == null) {
                // Default: an SV's own shift; ADMIN (or no shift on record) every shift.
                shift = user(req).isAdmin() ? null : shiftParam(service.shiftOf(user(req)), shifts);
            } else {
                shift = shiftParam(shift, shifts);
            }
            List<String> codes = shift == null ? Collections.<String>emptyList() : Collections.singletonList(shift);
            req.setAttribute("view", view);
            req.setAttribute("shifts", shifts);
            req.setAttribute("shift", shift == null ? "all" : shift);
            req.setAttribute("today", LocalDate.now(AppClock.INSTANCE).toString());
            req.setAttribute("cal", service.calendar(user(req), view, date, codes));
            if ("day".equals(view)) {
                // The day view: one plan (tick boxes) per shift shown.
                List<PlanService.Plan> plans = new ArrayList<PlanService.Plan>();
                for (ShiftOption s : shifts) {
                    if (shift == null || shift.equals(s.getCode())) {
                        plans.add(service.plan(user(req), date, s.getCode()));
                    }
                }
                req.setAttribute("plans", plans);
                req.setAttribute("reasons", com.ajinusa.aspire.dao.PlanDao.REASONS);
            }
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "roster/weekend.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!PlanService.mayPlan(user(req))) {
            resp.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        LocalDate date = CalendarServlet.date(req.getParameter("date"));
        String shift = req.getParameter("shift");
        try {
            PlanService service = new PlanService(dataSource());
            String action = req.getParameter("action");
            if ("cancelProduction".equals(action)) {
                // ADMIN (owner, 2026-12-07): a normal weekday becomes a holiday / cancelled production
                // for the shifts ticked, with a reason; then the lines are ticked like a weekend.
                if (date == null) {
                    throw new UserException("error.invalidInput");
                }
                CalendarServlet.flashOff(req, service.addHolidays(user(req), date, null, CalendarServlet.shiftsOf(req),
                        req.getParameter("reasonCode"), req.getParameter("reason")));
                throw new Done();
            }
            if ("restore".equals(action)) {
                // ADMIN: back to normal production for this shift.
                if (date == null || shiftParam(shift, service.shifts()) == null) {
                    throw new UserException("error.invalidInput");
                }
                service.removeHoliday(user(req), date, shift);
                Flash.set(req, Msg.of("plan.restored"));
                throw new Done();
            }
            if (date == null || shiftParam(shift, service.shifts()) == null) {
                throw new UserException("error.invalidInput");
            }
            Set<Long> runs = new HashSet<Long>();
            String[] ticked = req.getParameterValues("run");
            for (String s : ticked == null ? new String[0] : ticked) {
                try {
                    runs.add(Long.parseLong(s));
                } catch (NumberFormatException e) {
                    throw new UserException("error.invalidInput");
                }
            }
            PlanService.SaveResult r = service.savePlan(user(req), date, shift, runs);
            if (r.getChanged() == 0) {
                Flash.set(req, Msg.of("user.nothingChanged"));
            } else if (r.getLeftRunning().isEmpty()) {
                Flash.set(req, Msg.of("plan.saved", r.getChanged()));
            } else {
                Flash.set(req, Msg.of("plan.savedLeftRunning", r.getChanged(), String.join(", ", r.getLeftRunning())));
            }
        } catch (Done ignored) {
            // message already set
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        // Back to the same day view and shift filter.
        String filter = req.getParameter("filter");
        redirect(req, resp, "/roster/weekend?view=day&date=" + (date == null ? "" : date) + "&shift="
                + java.net.URLEncoder.encode(filter == null || filter.isEmpty() ? (shift == null ? "all" : shift) : filter, "UTF-8"));
    }

    /** Ends a POST action early (its message is set); not an error. */
    private static final class Done extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    /** The shift code when it is one of the active shifts, else null. */
    static String shiftParam(String code, List<ShiftOption> shifts) {
        for (ShiftOption s : shifts) {
            if (s.getCode().equals(code)) {
                return code;
            }
        }
        return null;
    }
}
