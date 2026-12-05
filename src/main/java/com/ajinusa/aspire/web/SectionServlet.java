package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.SectionRow;
import com.ajinusa.aspire.service.StructureService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * One section at /admin/section?id=: minimum qualified per shift, active switch,
 * and for each station: critical (a critical station makes the section critical)
 * and active (ADMIN).
 */
@WebServlet("/admin/section")
public class SectionServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        Long id = longParam(req, "id");
        if (id == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        StructureService service = new StructureService(dataSource());
        try {
            SectionRow section = service.section(id);
            req.setAttribute("section", section);
            req.setAttribute("line", service.line(section.getLineId()));
            req.setAttribute("stations", service.stations(id));
        } catch (UserException e) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "admin/section.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        Long id = longParam(req, "id");
        if (id == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        StructureService service = new StructureService(dataSource());
        long actor = user(req).getEmployeeId();
        try {
            String action = req.getParameter("action");
            boolean changed = true;
            if ("addStation".equals(action)) {
                // New station in this section (owner, 2026-12-02).
                service.createStation(actor, id, req.getParameter("name"));
                Flash.set(req, Msg.of("structure.stationAdded"));
                redirect(req, resp, "/admin/section?id=" + id);
                return;
            }
            if ("maxPeople".equals(action)) {
                // "+ Add second person" / "Remove second person" (owner, 2026-12-03).
                int n = "2".equals(req.getParameter("value")) ? 2 : 1;
                boolean did = service.setSectionMaxPeople(actor, id, n);
                Flash.set(req, Msg.of(!did ? "user.nothingChanged" : n == 2 ? "structure.secondAdded"
                        : "structure.secondRemoved"));
                redirect(req, resp, "/admin/section?id=" + id);
                return;
            }
            if ("stations".equals(action)) {
                // The page's ONE Save for all stations (owner, 2026-12-01): fields <name>_<stationId>.
                java.util.Map<Long, StructureService.StationEdit> edits =
                        new java.util.LinkedHashMap<Long, StructureService.StationEdit>();
                String[] ids = req.getParameterValues("station");
                for (String s : ids == null ? new String[0] : ids) {
                    long st;
                    try {
                        st = Long.parseLong(s);
                    } catch (NumberFormatException e) {
                        throw new UserException("error.invalidInput");
                    }
                    edits.put(st, new StructureService.StationEdit(req.getParameter("name_" + st),
                            checked(req, "critical_" + st),
                            checked(req, "buffing_" + st), checked(req, "welding_" + st), checked(req, "taping_" + st),
                            checked(req, "co2_" + st), checked(req, "active_" + st), req.getParameter("reason_" + st),
                            req.getParameter("descriptor_" + st)));
                }
                changed = service.saveStations(actor, id, edits) > 0;
            } else if ("station".equals(action) || "stationDetails".equals(action)) {
                Long stationId = longParam(req, "stationId");
                if (stationId == null) {
                    throw new UserException("error.invalidInput");
                }
                if ("station".equals(action)) {
                    service.setStationActive(actor, stationId, checked(req, "active"));
                } else {
                    // Critical, kinds of work and descriptor (owner, 2026-12-01).
                    changed = service.saveStation(actor, stationId, checked(req, "critical"), checked(req, "buffing"),
                            checked(req, "welding"), checked(req, "taping"), req.getParameter("criticalReason"),
                            req.getParameter("descriptor"));
                }
            } else {
                changed = service.updateSection(actor, id, req.getParameter("name"), req.getParameter("minQualified"),
                        checked(req, "active"), checked(req, "optional")); // optional: owner, 2026-12-04
            }
            // Never "Saved" when nothing changed.
            Flash.set(req, Msg.of(changed ? "common.saved" : "areas.nothingChanged"));
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, "/admin/section?id=" + id);
    }
}
