package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.service.StructureService;
import com.ajinusa.aspire.util.LineLabels;

/**
 * Plant structure overview at /admin/structure: every line and subline (ADMIN).
 * Filters: ?model=&part= ; sorting: ?sort=name|model|part&dir=asc|desc.
 * Lines are shown by name only (the code says the same thing).
 */
@WebServlet("/admin/structure")
public class StructureServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        String model = LineLabels.clean(req.getParameter("model"));
        String part = LineLabels.clean(req.getParameter("part"));
        String sort = req.getParameter("sort");
        if (!StructureService.LINE_SORT_KEYS.contains(sort)) {
            sort = "name";
        }
        boolean asc = !"desc".equals(req.getParameter("dir"));
        // Area filter (owner, 2026-12-01): an area id, "none" = lines in no area, else all.
        String areaParam = req.getParameter("area");
        Long areaId = "none".equals(areaParam) ? Long.valueOf(StructureService.NO_AREA) : longParam(req, "area");
        try {
            StructureService.StructureView view =
                    new StructureService(dataSource()).structureView(model, part, areaId, sort, asc);
            req.setAttribute("view", view);
            req.setAttribute("lines", view.getLines());
            // "Layout" column (owner, 2026-12-01): has a layout picture been uploaded?
            com.ajinusa.aspire.service.LayoutService layouts = new com.ajinusa.aspire.service.LayoutService(dataSource());
            req.setAttribute("withLayout", layouts.linesWithPicture());
            // ... or does it use another line's picture (owner, 2026-12-02)? line_id -> that line's name.
            req.setAttribute("sharedLayout", layouts.linesSharingPicture());
            // "+ Add line" pop-up (owner, 2026-12-05): line above (for a subline) and models in use.
            StructureService structure = new StructureService(dataSource());
            java.util.List<com.ajinusa.aspire.model.LineRow> parents = new java.util.ArrayList<com.ajinusa.aspire.model.LineRow>();
            for (com.ajinusa.aspire.model.LineRow l : structure.lineTree()) {
                if (l.isActive()) {
                    parents.add(l);
                }
            }
            req.setAttribute("parentChoices", parents);
            req.setAttribute("allModels", structure.allModels());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        req.setAttribute("area", areaId == null ? "" : areaId == StructureService.NO_AREA ? "none" : String.valueOf(areaId));
        req.setAttribute("model", model);
        req.setAttribute("part", part);
        req.setAttribute("sort", sort);
        req.setAttribute("asc", asc);
        req.setAttribute("sortKeys", StructureService.LINE_SORT_KEYS);
        render(req, resp, "admin/structure.jsp");
    }

    /** "+ Add line" (owner, 2026-12-05): then opens the new line's page to add its sections. */
    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        try {
            java.util.List<String> models = new java.util.ArrayList<String>();
            String[] ticked = req.getParameterValues("model");
            if (ticked != null) {
                models.addAll(java.util.Arrays.asList(ticked));
            }
            String added = req.getParameter("newModel");
            if (added != null && !added.trim().isEmpty()) {
                models.add(added.trim());
            }
            long id = new StructureService(dataSource()).createLine(user(req).getEmployeeId(), req.getParameter("name"),
                    longParam(req, "parent"), longParam(req, "area"), String.join(" / ", models),
                    req.getParameter("partType"));
            Flash.set(req, com.ajinusa.aspire.util.Msg.of("structure.lineAdded"));
            redirect(req, resp, "/admin/line?id=" + id);
        } catch (com.ajinusa.aspire.util.UserException e) {
            Flash.setError(req, e.getMsg());
            redirect(req, resp, "/admin/structure");
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }
}
