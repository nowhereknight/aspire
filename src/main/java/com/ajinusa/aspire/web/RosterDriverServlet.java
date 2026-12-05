package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.service.DriverService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * The forklift driver card on a roster (owner, 2026-12-04): POST /roster/driver with
 * action = place (roster, line) | attendance (row, value PRESENT/ABSENT) | remove (row) |
 * replace (row, at "HH:mm", spare = employee_id). The service checks the user runs that
 * roster. Comes back to the roster page (back), at the driver card.
 */
@WebServlet("/roster/driver")
public class RosterDriverServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        String back = safeBack(req.getParameter("back"));
        DriverService service = new DriverService(dataSource());
        String action = req.getParameter("action");
        Long row = longParam(req, "row");
        try {
            if ("place".equals(action) && longParam(req, "roster") != null && longParam(req, "line") != null) {
                boolean placed = service.placeAssigned(user(req), longParam(req, "roster"), longParam(req, "line"));
                Flash.set(req, Msg.of(placed ? "drivers.placed" : "drivers.nothingChanged"));
            } else if ("attendance".equals(action) && row != null) {
                boolean changed = service.setAttendance(user(req), row, req.getParameter("value"));
                Flash.set(req, Msg.of(changed ? "drivers.attendanceSaved" : "drivers.nothingChanged"));
            } else if ("remove".equals(action) && row != null) {
                service.remove(user(req), row);
                Flash.set(req, Msg.of("drivers.removed"));
            } else if ("replace".equals(action) && row != null) {
                DriverService.Replaced r = service.replace(user(req), row, req.getParameter("at"),
                        longParam(req, "spare"));
                Flash.set(req, Msg.of("drivers.replaced", r.getSpareName(), r.getLinesText()));
            } else {
                throw new UserException("error.invalidInput");
            }
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, (back == null ? "/roster" : back) + "#drivers");
    }
}
