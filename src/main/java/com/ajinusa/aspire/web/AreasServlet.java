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

import com.ajinusa.aspire.service.AreaService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * Areas at /admin/areas (ADMIN; owner, 2026-11-30): groups of lines by physical
 * location, the supervisor of each area per shift, and which area each line is in.
 * Three forms (action):
 *  - add:   name
 *  - areas: area = ids on the form; name_<id>, active_<id> (Y when ticked),
 *           sv_<id>_<shift> = SV employee_id or ""
 *  - lines: line_<lineId> = area_id or "" (none / follows the line above)
 */
@WebServlet("/admin/areas")
public class AreasServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        try {
            req.setAttribute("v", new AreaService(dataSource()).view());
            // Layout column (owner, 2026-12-01): own picture / same as another area / none.
            req.setAttribute("areaPictures", new com.ajinusa.aspire.service.LayoutService(dataSource()).areaPictures());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "admin/areas.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        AreaService areas = new AreaService(dataSource());
        long actor = user(req).getEmployeeId();
        String action = req.getParameter("action");
        String anchor = "";
        try {
            if ("add".equals(action)) {
                areas.add(actor, req.getParameter("name"));
                Flash.set(req, Msg.of("areas.added"));
            } else if ("areas".equals(action)) {
                Map<Long, AreaService.AreaEdit> edits = new LinkedHashMap<Long, AreaService.AreaEdit>();
                String[] ids = req.getParameterValues("area");
                if (ids != null) {
                    for (String idText : ids) {
                        long id = number(idText);
                        Map<String, Long> svs = new LinkedHashMap<String, Long>();
                        String prefix = "sv_" + id + "_";
                        for (String name : Collections.list(req.getParameterNames())) {
                            if (name.startsWith(prefix)) {
                                svs.put(name.substring(prefix.length()), optionalNumber(req.getParameter(name)));
                            }
                        }
                        edits.put(id, new AreaService.AreaEdit(req.getParameter("name_" + id),
                                "Y".equals(req.getParameter("active_" + id)), svs));
                    }
                }
                int n = areas.saveAreas(actor, edits);
                Flash.set(req, n == 0 ? Msg.of("areas.nothingChanged") : Msg.of("areas.saved", n));
            } else if ("lines".equals(action)) {
                Map<Long, Long> choices = new LinkedHashMap<Long, Long>();
                for (String name : Collections.list(req.getParameterNames())) {
                    if (name.startsWith("line_")) {
                        choices.put(number(name.substring("line_".length())), optionalNumber(req.getParameter(name)));
                    }
                }
                int n = areas.saveLines(actor, choices);
                Flash.set(req, n == 0 ? Msg.of("areas.nothingChanged") : Msg.of("areas.linesSaved", n));
                anchor = "#lines";
            } else {
                throw new UserException("error.invalidInput");
            }
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, "/admin/areas" + anchor);
    }

    private static long number(String text) {
        try {
            return Long.parseLong(text.trim());
        } catch (RuntimeException e) {
            throw new UserException("error.invalidInput");
        }
    }

    private static Long optionalNumber(String text) {
        return text == null || text.trim().isEmpty() ? null : number(text);
    }
}
