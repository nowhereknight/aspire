package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.service.OvertimeService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * Overtime planning (Phase 8, owner 2026-12-03) at /roster/overtime?roster=<ending roster>.
 * Everyone signed in may look; ADMIN or the SV of the line plans (see OvertimeService).
 *   POST action = needs    : section = the ticked sections (the others are taken off)
 *               = stay     : section + employee (someone of the ending shift stays)
 *               = unstay   : assignment (takes a stayer off)
 *               = propose  : section + employee (next-shift person) + stayer (optional)
 *               = confirm / refuse : swap
 */
@WebServlet("/roster/overtime")
public class OvertimeServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Long rosterId = longParam(req, "roster");
        if (rosterId == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        try {
            OvertimeService.Plan plan = new OvertimeService(dataSource()).plan(user(req), rosterId);
            req.setAttribute("plan", plan);
            req.setAttribute("back", RosterServlet.url(plan.getDay().getLineId(), plan.getDay().getWorkDate(),
                    plan.getDay().getShiftCode()));
        } catch (UserException e) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "roster/overtime.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Long rosterId = longParam(req, "roster");
        if (rosterId == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        OvertimeService service = new OvertimeService(dataSource());
        String action = req.getParameter("action");
        String anchor = "";
        try {
            if ("needs".equals(action)) {
                List<Long> sections = new ArrayList<Long>();
                String[] ticked = req.getParameterValues("section");
                if (ticked != null) {
                    for (String v : ticked) {
                        sections.add(parse(v));
                    }
                }
                int[] n = service.setNeeds(user(req), rosterId, sections);
                // Never "Saved" when nothing changed (owner, 2026-11-30).
                Flash.set(req, n[0] + n[1] == 0 ? Msg.of("overtime.needsSame") : Msg.of("overtime.needsSaved", n[0], n[1]));
            } else if ("stay".equals(action)) {
                Long section = longParam(req, "section");
                Long employee = longParam(req, "employee");
                if (section == null || employee == null) {
                    throw new UserException("overtime.pickPerson");
                }
                anchor = "#ot-" + section;
                service.addStayer(user(req), rosterId, section, employee);
                Flash.set(req, Msg.of("overtime.stayAdded"));
            } else if ("unstay".equals(action)) {
                Long assignment = longParam(req, "assignment");
                if (assignment == null) {
                    throw new UserException("error.invalidInput");
                }
                service.removeStayer(user(req), rosterId, assignment);
                Flash.set(req, Msg.of("overtime.stayRemoved"));
            } else if ("propose".equals(action)) {
                Long section = longParam(req, "section");
                Long employee = longParam(req, "employee");
                if (section == null || employee == null) {
                    throw new UserException("error.invalidInput");
                }
                anchor = "#ot-" + section;
                service.proposeSwap(user(req), rosterId, section, employee, longParam(req, "stayer"));
                Flash.set(req, Msg.of("overtime.swapProposed"));
            } else if ("confirm".equals(action) || "refuse".equals(action)) {
                Long swap = longParam(req, "swap");
                if (swap == null) {
                    throw new UserException("error.invalidInput");
                }
                boolean confirm = "confirm".equals(action);
                service.decideSwap(user(req), rosterId, swap, confirm);
                Flash.set(req, Msg.of(confirm ? "overtime.swapConfirmed" : "overtime.swapRefused"));
            } else {
                throw new UserException("error.invalidInput");
            }
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, "/roster/overtime?roster=" + rosterId + anchor);
    }

    private static long parse(String v) {
        try {
            return Long.parseLong(v);
        } catch (NumberFormatException e) {
            throw new UserException("error.invalidInput");
        }
    }
}
