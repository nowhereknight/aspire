package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.LineRow;
import com.ajinusa.aspire.service.LayoutService;
import com.ajinusa.aspire.service.StructureService;
import com.ajinusa.aspire.util.LineLabels;

/**
 * Printable layout report (owner, 2026-12-05; ADMIN) at /admin/structure/layouts:
 * one page per ACTIVE line (sublines too, each on its own page) with its layout picture
 * (own or shared) and the list of its sections and stations.
 * <ul>
 *   <li>{@code ?line=<id>}: that line only ("Print layout" on the line page);</li>
 *   <li>otherwise the lines the structure list shows with the same filters
 *       ({@code area, model, part, sort, dir}), in the same order.</li>
 * </ul>
 * Lines with no picture still get a page (the section list) marked "No layout picture".
 * Printed with the browser (print or save as PDF), landscape; nothing is changed.
 */
@WebServlet("/admin/structure/layouts")
public class LayoutPrintServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    /** One printed page: the line, its area name and its layout (image null = no picture). */
    public static final class Page {
        private final LineRow line;
        private final String areaName;
        private final LayoutService.Layout layout;

        Page(LineRow line, String areaName, LayoutService.Layout layout) {
            this.line = line;
            this.areaName = areaName;
            this.layout = layout;
        }

        public LineRow getLine() { return line; }
        public String getAreaName() { return areaName; }
        public LayoutService.Layout getLayout() { return layout; }
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        Long lineId = longParam(req, "line");
        String model = lineId != null ? null : LineLabels.clean(req.getParameter("model"));
        String part = lineId != null ? null : LineLabels.clean(req.getParameter("part"));
        String sort = req.getParameter("sort");
        if (!StructureService.LINE_SORT_KEYS.contains(sort)) {
            sort = "name";
        }
        boolean asc = !"desc".equals(req.getParameter("dir"));
        String areaParam = lineId != null ? null : req.getParameter("area");
        Long areaId = "none".equals(areaParam) ? Long.valueOf(StructureService.NO_AREA)
                : (lineId != null ? null : longParam(req, "area"));
        try {
            // Same list as the structure screen (same filters and order); a line shown only
            // because a subline under it matches ("context") is not printed, nor inactive lines.
            StructureService.StructureView view =
                    new StructureService(dataSource()).structureView(model, part, areaId, sort, asc);
            LayoutService layouts = new LayoutService(dataSource());
            List<Page> pages = new ArrayList<Page>();
            int withPicture = 0;
            for (LineRow l : view.getLines()) {
                boolean wanted = lineId != null ? lineId.longValue() == l.getLineId()
                        : (l.isActive() && !l.isContext());
                if (!wanted) {
                    continue;
                }
                LayoutService.Layout lay = layouts.lineLayout(l.getLineId());
                if (lay.getImage() != null) {
                    withPicture++;
                }
                pages.add(new Page(l, view.getAreaNames().get(l.getLineId()), lay));
            }
            if (lineId != null && pages.isEmpty()) {
                resp.sendError(HttpServletResponse.SC_NOT_FOUND);
                return;
            }
            req.setAttribute("pages", pages);
            req.setAttribute("withPicture", withPicture);
            java.time.LocalDateTime now = java.time.LocalDateTime.now(com.ajinusa.aspire.util.AppClock.INSTANCE);
            req.setAttribute("printedAt", now.toLocalDate() + " " + String.format("%02d:%02d", now.getHour(), now.getMinute()));
            req.setAttribute("single", lineId != null);
            req.setAttribute("singleLineId", lineId);
            // The filters used, printed under the title (names, not ids).
            String areaName = null;
            if (areaId != null && areaId == StructureService.NO_AREA) {
                areaName = "none";
            } else if (areaId != null) {
                for (com.ajinusa.aspire.model.AreaRow a : view.getAreas()) {
                    if (a.getAreaId() == areaId.longValue()) {
                        areaName = a.getName();
                    }
                }
            }
            req.setAttribute("filterArea", areaName);
            req.setAttribute("filterModel", model);
            req.setAttribute("filterPart", part);
            req.setAttribute("area", areaId == null ? "" : areaId == StructureService.NO_AREA ? "none" : String.valueOf(areaId));
            req.setAttribute("model", model);
            req.setAttribute("part", part);
            req.setAttribute("sort", sort);
            req.setAttribute("asc", asc);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "admin/layout-print.jsp");
    }
}
