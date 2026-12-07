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

import com.ajinusa.aspire.service.LeadershipService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * Management matrix at /admin/leaders (ADMIN): lines and sublines (rows) x shifts
 * (columns); each cell = the line's own TL on that shift, or empty (a subline then
 * follows its main line). One Save for the whole matrix; only changed cells are saved.
 * Form fields: lead_<lineId>_<shift> = TL employee_id or "".
 */
@WebServlet("/admin/leaders")
public class LeadersServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        // Area and model filters (owner, 2026-12-04): ?area= (0 = no area) &model=.
        String model = req.getParameter("model");
        model = model == null || model.trim().isEmpty() ? null : model.trim();
        Long areaId = longParam(req, "area");
        req.setAttribute("model", model);
        req.setAttribute("areaId", areaId);
        try {
            req.setAttribute("m", new LeadershipService(dataSource()).matrix(model, areaId));
            // Sun / moon per shift (owner's picture, 2026-12-07).
            req.setAttribute("night", new com.ajinusa.aspire.service.ShiftService(dataSource()).nightMap());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "admin/leaders.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        Map<String, Long> choices = new LinkedHashMap<String, Long>();
        try {
            for (String name : Collections.list(req.getParameterNames())) {
                if (!name.startsWith("lead_")) {
                    continue;
                }
                String[] parts = name.substring("lead_".length()).split("_", 2);
                if (parts.length != 2) {
                    throw new UserException("error.invalidInput");
                }
                long lineId;
                try {
                    lineId = Long.parseLong(parts[0]);
                } catch (NumberFormatException e) {
                    throw new UserException("error.invalidInput");
                }
                String value = req.getParameter(name);
                Long tl = null;
                if (value != null && !value.trim().isEmpty()) {
                    try {
                        tl = Long.valueOf(value.trim());
                    } catch (NumberFormatException e) {
                        throw new UserException("error.invalidInput");
                    }
                }
                choices.put(lineId + ":" + parts[1], tl);
            }
            int n = new LeadershipService(dataSource()).save(user(req).getEmployeeId(), choices);
            Flash.set(req, n == 0 ? Msg.of("areas.nothingChanged") : Msg.of("leaders.saved", n));
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        // Back to the same filters (hidden form fields "area" and "model").
        redirect(req, resp, "/admin/leaders?" + com.ajinusa.aspire.model.Page.query(
                "area", req.getParameter("area"), "model", req.getParameter("model")));
    }
}
