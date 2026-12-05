package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.RosterDay;
import com.ajinusa.aspire.service.RosterService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * Lunch cover planner at /roster/cover?roster=&break=&lend=..&lend=.. (TL/SV of the
 * receiving line on that shift, or ADMIN):
 *   GET  : which lines can lend people (lines that stop during the break), how many are
 *          present on each, and the suggested person for each place (lend = chosen
 *          lending rosters; none given = all of them).
 *   POST : accept the ticked suggestions (pick = "sectionId:employeeId"): the line runs
 *          during the break and those people get COVER slots for the window.
 */
@WebServlet("/roster/cover")
public class CoverServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Long rosterId = longParam(req, "roster");
        Long breakId = longParam(req, "break");
        if (rosterId == null || breakId == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        List<Long> lend = null;
        if (req.getParameter("chosen") != null) { // the lender boxes were sent (maybe none ticked)
            lend = new ArrayList<Long>();
            String[] values = req.getParameterValues("lend");
            if (values != null) {
                for (String v : values) {
                    try {
                        lend.add(Long.valueOf(v));
                    } catch (NumberFormatException e) {
                        // ignore
                    }
                }
            }
        }
        try {
            RosterService.CoverPlan plan = new RosterService(dataSource()).coverPlan(user(req), rosterId, breakId, lend);
            req.setAttribute("plan", plan);
            RosterDay day = plan.getRoster().getDay();
            req.setAttribute("back", RosterServlet.url(day.getLineId(), day.getWorkDate(), day.getShiftCode()));
        } catch (UserException e) {
            if ("roster.notAllowed".equals(e.getMsg().getKey())) {
                resp.sendError(HttpServletResponse.SC_FORBIDDEN);
            } else {
                resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            }
            return;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "roster/cover.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Long rosterId = longParam(req, "roster");
        Long breakId = longParam(req, "break");
        if (rosterId == null || breakId == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        RosterService service = new RosterService(dataSource());
        Map<Long, List<Long>> picks = new LinkedHashMap<Long, List<Long>>();
        String[] values = req.getParameterValues("pick");
        String back;
        try {
            if (values != null) {
                for (String v : values) {
                    String[] parts = v.split(":");
                    if (parts.length != 2) {
                        throw new UserException("error.invalidInput");
                    }
                    try {
                        picks.computeIfAbsent(Long.valueOf(parts[0]), k -> new ArrayList<Long>())
                                .add(Long.valueOf(parts[1]));
                    } catch (NumberFormatException e) {
                        throw new UserException("error.invalidInput");
                    }
                }
            }
            service.acceptCover(user(req), rosterId, breakId, picks);
            int n = 0;
            for (List<Long> l : picks.values()) {
                n += l.size();
            }
            Flash.set(req, Msg.of("cover.accepted", n));
            back = null;
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
            back = "/roster/cover?roster=" + rosterId + "&break=" + breakId;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        if (back == null) {
            try {
                RosterDay day = service.rosterDay(rosterId);
                back = day == null ? "/roster"
                        : RosterServlet.url(day.getLineId(), day.getWorkDate(), day.getShiftCode()) + "#breaks";
            } catch (SQLException e) {
                throw new ServletException(e);
            }
        }
        redirect(req, resp, back);
    }
}
