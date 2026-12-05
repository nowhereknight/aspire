package com.ajinusa.aspire.web;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.sql.SQLException;

import javax.servlet.ServletException;
import javax.servlet.annotation.MultipartConfig;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.Part;

import com.ajinusa.aspire.service.LayoutService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * Layout pictures (ADMIN, owner 2026-12-01).
 *
 * <ul>
 * <li>GET /admin/area-map?area=: an area's picture editor (a line's picture is edited on
 *     its line page).</li>
 * <li>POST /admin/layout: action = upload (file), removePicture, spot (station or target
 *     line + box x, y, w, h in percent), removeSpot, share (from = another area or line,
 *     blank = own picture), marker (direction, x, y, w, h: autoloader rectangle on a line
 *     picture), removeMarker (marker). "line" = the picture's line, else "area" = the
 *     picture's area.</li>
 * </ul>
 *
 * Uploads stay in memory (fileSizeThreshold above the limit); the service checks the file.
 */
@WebServlet({"/admin/layout", "/admin/area-map"})
@MultipartConfig(maxFileSize = LayoutAdminServlet.MAX_UPLOAD,
        maxRequestSize = LayoutAdminServlet.MAX_UPLOAD + 100_000,
        fileSizeThreshold = (int) LayoutAdminServlet.MAX_UPLOAD + 200_000)
public class LayoutAdminServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    /** A little above the service's 5 MB, so a slightly larger file gets the clear message. */
    static final long MAX_UPLOAD = 8L * 1024 * 1024;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        Long area = longParam(req, "area");
        if (!"/admin/area-map".equals(req.getServletPath()) || area == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        try {
            req.setAttribute("layout", new LayoutService(dataSource()).areaLayout(area));
            // Areas whose picture this one could use: active, with no "same as" of their own.
            req.setAttribute("areaPictures", new LayoutService(dataSource()).areaPictures());
            req.setAttribute("areas", new com.ajinusa.aspire.service.AreaService(dataSource()).view().getActiveAreas());
        } catch (UserException e) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        render(req, resp, "admin/area-map.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        Long line = longParam(req, "line");
        Long area = line == null ? longParam(req, "area") : null;
        if (line == null && area == null) {
            resp.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        long actor = user(req).getEmployeeId();
        LayoutService service = new LayoutService(dataSource());
        String action = req.getParameter("action");
        try {
            if ("upload".equals(action)) {
                Part part;
                try {
                    part = req.getPart("file");
                } catch (IllegalStateException e) {
                    throw new UserException("layout.tooBig", LayoutService.MAX_BYTES / (1024 * 1024));
                }
                service.upload(actor, line, area, part == null ? null : readAll(part.getInputStream()));
                Flash.set(req, Msg.of("layout.uploaded"));
            } else if ("removePicture".equals(action)) {
                boolean removed = service.removePicture(actor, line, area);
                Flash.set(req, Msg.of(removed ? "layout.pictureRemoved" : "areas.nothingChanged"));
            } else if ("spot".equals(action)) {
                service.saveSpot(actor, line, area, longParam(req, "station"), longParam(req, "target"),
                        number(req, "x"), number(req, "y"), number(req, "w"), number(req, "h"),
                        req.getParameter("points")); // polygon corners; empty = rectangle
                Flash.set(req, Msg.of("layout.spotSaved"));
            } else if ("removeSpot".equals(action)) {
                boolean removed = service.removeSpot(actor, line, area, longParam(req, "station"),
                        longParam(req, "target"));
                Flash.set(req, Msg.of(removed ? "layout.spotRemoved" : "areas.nothingChanged"));
            } else if ("marker".equals(action) && line != null) {
                // Autoloader (owner, 2026-12-02): way the IN arrow points + the rectangle.
                service.addMarker(actor, line, req.getParameter("direction"), number(req, "x"), number(req, "y"),
                        number(req, "w"), number(req, "h"));
                Flash.set(req, Msg.of("layout.markerSaved"));
            } else if ("removeMarker".equals(action) && line != null) {
                Long marker = longParam(req, "marker");
                boolean removed = marker != null && service.removeMarker(actor, line, marker);
                Flash.set(req, Msg.of(removed ? "layout.markerRemoved" : "areas.nothingChanged"));
            } else if ("share".equals(action)) {
                boolean changed = line != null ? service.setLineLayoutFrom(actor, line, longParam(req, "from"))
                        : service.setLayoutFrom(actor, area, longParam(req, "from"));
                Flash.set(req, Msg.of(changed ? "common.saved" : "areas.nothingChanged"));
            } else {
                resp.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return;
            }
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, line != null ? "/admin/line?id=" + line + "#layout" : "/admin/area-map?area=" + area + "#layout");
    }

    /** A decimal number from the form; NaN if missing or not a number (the service refuses it). */
    private static double number(HttpServletRequest req, String name) {
        try {
            return Double.parseDouble(req.getParameter(name).trim());
        } catch (RuntimeException e) {
            return Double.NaN;
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        try (InputStream input = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = input.read(buffer)) != -1) {
                out.write(buffer, 0, n);
                if (out.size() > MAX_UPLOAD) {
                    break;
                }
            }
            return out.toByteArray();
        }
    }
}
