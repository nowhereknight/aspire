package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.service.DriverService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.Texts;
import com.ajinusa.aspire.util.UserException;

/**
 * Forklift drivers at /admin/drivers (ADMIN; owner, 2026-12-04): the driver pool (add by
 * look-up, take out) and the driver of each main line per shift (like the management
 * matrix). Drivers with no line on their shift are the spares.
 * POST action = add (who / pick) | remove (employee) | save (drv_<lineId>_<shift> = employee_id or "").
 */
@WebServlet("/admin/drivers")
public class DriversServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        try {
            req.setAttribute("d", new DriverService(dataSource()).admin());
            // Sun / moon per shift (owner's picture, 2026-12-07).
            req.setAttribute("night", new com.ajinusa.aspire.service.ShiftService(dataSource()).nightMap());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "admin/drivers.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        DriverService service = new DriverService(dataSource());
        String action = req.getParameter("action");
        try {
            if ("add".equals(action)) {
                String name = service.addToPool(user(req), Texts.fitChars(req.getParameter("who"), 120),
                        longParam(req, "pick"));
                Flash.set(req, Msg.of("drivers.added", name));
            } else if ("remove".equals(action) && longParam(req, "employee") != null) {
                service.removeFromPool(user(req), longParam(req, "employee"));
                Flash.set(req, Msg.of("drivers.takenOut"));
            } else if ("save".equals(action)) {
                Map<String, Long> choices = new LinkedHashMap<String, Long>();
                for (String name : Collections.list(req.getParameterNames())) {
                    if (!name.startsWith("drv_")) {
                        continue;
                    }
                    String[] parts = name.substring("drv_".length()).split("_", 2);
                    if (parts.length != 2) {
                        throw new UserException("error.invalidInput");
                    }
                    long lineId;
                    Long driver = null;
                    try {
                        lineId = Long.parseLong(parts[0]);
                        String v = req.getParameter(name);
                        if (v != null && !v.trim().isEmpty()) {
                            driver = Long.valueOf(v.trim());
                        }
                    } catch (NumberFormatException e) {
                        throw new UserException("error.invalidInput");
                    }
                    choices.put(lineId + ":" + parts[1], driver);
                }
                int n = service.saveAssignments(user(req), choices);
                Flash.set(req, n == 0 ? Msg.of("drivers.nothingChanged") : Msg.of("drivers.saved", n));
            } else {
                throw new UserException("error.invalidInput");
            }
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, "/admin/drivers");
    }
}
