package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.service.SettingsService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * Settings at /admin/settings (ADMIN): certification expiry, self-approval, the new
 * employee (probation) days, sign-in protection, import timing. One Save; only
 * changed values are saved; every change is audited.
 */
@WebServlet("/admin/settings")
public class SettingsServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        try {
            // Grouped as in the owner's picture (2026-12-07), with worked examples.
            SettingsService service = new SettingsService(dataSource());
            java.util.List<SettingsService.Setting> list = service.list();
            req.setAttribute("groups", SettingsService.groups(list));
            req.setAttribute("examples", service.examples(list));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "admin/settings.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        SettingsService service = new SettingsService(dataSource());
        try {
            Map<String, String> values = new LinkedHashMap<String, String>();
            for (SettingsService.Setting s : service.list()) {
                String v = req.getParameter(s.getKey());
                if (v != null) {
                    values.put(s.getKey(), v);
                }
            }
            int n = service.save(user(req).getEmployeeId(), values);
            Flash.set(req, Msg.of("settings.saved", n));
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, "/admin/settings");
    }
}
