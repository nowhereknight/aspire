package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.service.StructureService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * One line at /admin/line?id=: its sections and sublines, the line's
 * active switch, and its Model / Part type (ADMIN).
 */
@WebServlet("/admin/line")
public class LineServlet extends BaseServlet {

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
            req.setAttribute("line", service.lineWithShownValues(id));
            req.setAttribute("sections", service.sections(id));
            req.setAttribute("sublines", service.sublines(id));
            // "Edit line": models come from the list of models in use, plus "add a new model" (owner, 2026-12-02).
            req.setAttribute("allModels", service.allModels());
            // Layout picture with a box per station (owner, 2026-12-01).
            com.ajinusa.aspire.service.LayoutService layouts = new com.ajinusa.aspire.service.LayoutService(dataSource());
            req.setAttribute("layout", layouts.lineLayout(id));
            // Lines whose picture this line can use instead (owner, 2026-12-02: shared floor space).
            req.setAttribute("pictureSources", layouts.pictureSources());
            // Part produced video (owner, 2026-12-10): main lines only; upload time = null when none.
            // Its own video or picture (any line, owner 2026-12-10); a subline without one shows its main line's.
            com.ajinusa.aspire.service.PartVideoService parts = new com.ajinusa.aspire.service.PartVideoService(dataSource());
            com.ajinusa.aspire.service.PartVideoService.Media own = parts.own(id);
            if (own != null) {
                java.time.LocalDateTime at = own.getUploadedAt();
                req.setAttribute("partMediaOwn", own);
                req.setAttribute("partMediaDate", at.toLocalDate().toString());
                req.setAttribute("partMediaTime", String.format("%02d:%02d", at.getHour(), at.getMinute()));
            } else {
                req.setAttribute("partMediaInherited", parts.shown(id) != null);
            }
            // Roster groups (owner, 2026-12-04; e.g. the ROOF lines): "Roster together with".
            java.util.Map<Long, Long> groups = service.crewWith();
            req.setAttribute("groupWith", groups.get(id));
            java.util.List<com.ajinusa.aspire.model.LineRow> choices = new java.util.ArrayList<com.ajinusa.aspire.model.LineRow>();
            java.util.List<com.ajinusa.aspire.model.LineRow> members = new java.util.ArrayList<com.ajinusa.aspire.model.LineRow>();
            for (com.ajinusa.aspire.model.LineRow l : service.lineTree()) {
                if (l.getParentLineId() != null || l.getLineId() == id) {
                    continue;
                }
                if (id.equals(groups.get(l.getLineId()))) {
                    members.add(l); // joins this line's roster
                } else if (l.isActive() && !groups.containsKey(l.getLineId())) {
                    choices.add(l); // a main line not in another group itself
                }
            }
            req.setAttribute("groupChoices", choices);
            req.setAttribute("groupMembers", members);
        } catch (UserException e) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "admin/line.jsp");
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
        try {
            StructureService service = new StructureService(dataSource());
            if ("rosterGroup".equals(req.getParameter("action"))) {
                // Roster together with another main line, or "" = its own roster (owner, 2026-12-04).
                boolean changed = service.setCrewWith(user(req).getEmployeeId(), id, longParam(req, "with"));
                Flash.set(req, Msg.of(changed ? "common.saved" : "areas.nothingChanged"));
                redirect(req, resp, "/admin/line?id=" + id + "#roster-group");
                return;
            }
            if ("addSection".equals(req.getParameter("action"))) {
                // New section on this line (owner, 2026-12-02).
                long sectionId = service.createSection(user(req).getEmployeeId(), id, req.getParameter("name"));
                Flash.set(req, Msg.of("structure.sectionAdded"));
                redirect(req, resp, "/admin/section?id=" + sectionId);
                return;
            }
            // "Edit line" pop-up (owner, 2026-12-01): active, models and part type in one save.
            // Models (owner, 2026-12-02): the ticked ones from the list + a new one typed at the end.
            boolean changed = service.editLine(user(req).getEmployeeId(), id, modelsText(req),
                    req.getParameter("partType"), checked(req, "active"));
            // Never "Saved" when nothing changed.
            Flash.set(req, Msg.of(changed ? "common.saved" : "areas.nothingChanged"));
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, "/admin/line?id=" + id);
    }

    /** "MQ4a / MVa" from the ticked models (model=...) and the new one typed (newModel). */
    private static String modelsText(HttpServletRequest req) {
        java.util.List<String> models = new java.util.ArrayList<String>();
        String[] ticked = req.getParameterValues("model");
        if (ticked != null) {
            models.addAll(java.util.Arrays.asList(ticked));
        }
        String added = req.getParameter("newModel");
        if (added != null && !added.trim().isEmpty()) {
            models.add(added.trim());
        }
        return String.join(" / ", models);
    }
}
