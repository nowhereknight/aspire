package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.Page;
import com.ajinusa.aspire.model.RosterDay;
import com.ajinusa.aspire.service.ClockService;
import com.ajinusa.aspire.service.RosterService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * "Move crew" on a shared-crew roster (owner, 2026-12-03) at /roster/crew?roster=&to=&at=
 * (TL/SV of a line on the roster, or ADMIN):
 *   GET  : everyone placed at that time on the other lines, each with a suggested section on
 *          line "to" (where they worked there before); at = "HH:mm", none = now / shift start.
 *   POST : move = the ticked assignment ids, section_<assignmentId> = section on line "to".
 */
@WebServlet("/roster/crew")
public class CrewServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Long rosterId = longParam(req, "roster");
        Long to = longParam(req, "to");
        if (rosterId == null || to == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        String at = req.getParameter("at");
        RosterService service = new RosterService(dataSource());
        try {
            RosterService.CrewMove move;
            try {
                move = service.crewMove(user(req), rosterId, to, at == null || at.trim().isEmpty() ? null : at,
                        new ClockService(dataSource()).now());
            } catch (UserException e) {
                if ("crew.confirmFirst".equals(e.getMsg().getKey())) {
                    // The starting line's crew is confirmed first (owner, 2026-12-03).
                    Flash.setError(req, e.getMsg());
                    RosterDay day = service.rosterDay(rosterId);
                    redirect(req, resp, day == null ? "/roster"
                            : RosterServlet.url(day.getLineId(), day.getWorkDate(), day.getShiftCode()));
                    return;
                }
                if (!"crew.badTime".equals(e.getMsg().getKey())) {
                    throw e;
                }
                // A bad time: say so, and show the list for the default time.
                req.setAttribute("timeProblem", e.getMsg());
                move = service.crewMove(user(req), rosterId, to, null, new ClockService(dataSource()).now());
            }
            req.setAttribute("move", move);
            RosterDay day = move.getRoster().getDay();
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
        render(req, resp, "roster/crew.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Long rosterId = longParam(req, "roster");
        Long to = longParam(req, "to");
        if (rosterId == null || to == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        String at = req.getParameter("at");
        RosterService service = new RosterService(dataSource());
        String back;
        try {
            Map<Long, Long> moves = new LinkedHashMap<Long, Long>();
            String[] ticked = req.getParameterValues("move");
            if (ticked != null) {
                for (String v : ticked) {
                    try {
                        long assignment = Long.parseLong(v);
                        Long section = longParam(req, "section_" + assignment);
                        if (section == null) {
                            throw new UserException("crew.pickSection");
                        }
                        moves.put(assignment, section);
                    } catch (NumberFormatException e) {
                        throw new UserException("error.invalidInput");
                    }
                }
            }
            int n = service.moveCrew(user(req), rosterId, to, at, moves);
            Flash.set(req, Msg.of("crew.moved", n));
            RosterDay day = service.rosterDay(rosterId);
            back = RosterServlet.url(day.getLineId(), day.getWorkDate(), day.getShiftCode());
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
            back = "/roster/crew?" + Page.query("roster", String.valueOf(rosterId), "to", String.valueOf(to),
                    "at", at == null ? "" : at);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, back);
    }
}
