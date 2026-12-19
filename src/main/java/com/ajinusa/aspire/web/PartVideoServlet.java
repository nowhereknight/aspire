package com.ajinusa.aspire.web;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.sql.SQLException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.servlet.ServletException;
import javax.servlet.annotation.MultipartConfig;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.Part;

import com.ajinusa.aspire.service.PartVideoService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * "Part produced" videos and pictures (owner, 2026-12-10).
 *
 * <ul>
 * <li>GET /parts/video?line=&v=: the line's own video (or picture) to anyone signed in. Answers byte ranges
 *     (Range: bytes=a-b, 206): iPads only play a video served in pieces. The address carries the
 *     upload time (v), so the browser may keep it for a day.</li>
 * <li>POST /admin/part-video (ADMIN): action = upload (file) or remove; line = any line.
 *     Back to the line page.</li>
 * </ul>
 */
@WebServlet({"/parts/video", "/admin/part-video"})
@MultipartConfig(maxFileSize = PartVideoServlet.MAX_UPLOAD,
        maxRequestSize = PartVideoServlet.MAX_UPLOAD + 100_000,
        fileSizeThreshold = (int) PartVideoServlet.MAX_UPLOAD + 200_000)
public class PartVideoServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    /** A little above the service's limit, so a slightly larger file gets the clear message. */
    static final long MAX_UPLOAD = PartVideoService.MAX_BYTES + 4L * 1024 * 1024;

    private static final Pattern RANGE = Pattern.compile("bytes=(\\d*)-(\\d*)");

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Long line = longParam(req, "line");
        if (!"/parts/video".equals(req.getServletPath()) || line == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        Object[] content;
        try {
            content = new PartVideoService(dataSource()).content(line);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        if (content == null || content[1] == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        String type = (String) content[0];   // video/mp4, image/png or image/jpeg (checked on upload)
        byte[] video = (byte[]) content[1];
        int total = video.length;
        int start = 0;
        int end = total - 1;
        String range = req.getHeader("Range");
        boolean partial = false;
        if (range != null) {
            Matcher m = RANGE.matcher(range.trim());
            if (!m.matches() || (m.group(1).isEmpty() && m.group(2).isEmpty())) {
                resp.setHeader("Content-Range", "bytes */" + total);
                resp.sendError(HttpServletResponse.SC_REQUESTED_RANGE_NOT_SATISFIABLE);
                return;
            }
            try {
                if (m.group(1).isEmpty()) {          // "bytes=-500": the last 500 bytes
                    start = (int) Math.max(0, total - Long.parseLong(m.group(2)));
                } else {
                    start = (int) Math.min(Long.parseLong(m.group(1)), Integer.MAX_VALUE);
                    if (!m.group(2).isEmpty()) {
                        end = (int) Math.min(Long.parseLong(m.group(2)), total - 1);
                    }
                }
            } catch (NumberFormatException e) {
                start = total;                       // too big a number: not satisfiable below
            }
            if (start >= total || start > end) {
                resp.setHeader("Content-Range", "bytes */" + total);
                resp.sendError(HttpServletResponse.SC_REQUESTED_RANGE_NOT_SATISFIABLE);
                return;
            }
            partial = true;
        }
        resp.setContentType(type);
        resp.setHeader("Accept-Ranges", "bytes");
        resp.setHeader("Cache-Control", "private, max-age=86400");
        resp.setHeader("X-Content-Type-Options", "nosniff");
        if (partial) {
            resp.setStatus(HttpServletResponse.SC_PARTIAL_CONTENT);
            resp.setHeader("Content-Range", "bytes " + start + "-" + end + "/" + total);
        }
        resp.setContentLength(end - start + 1);
        resp.getOutputStream().write(video, start, end - start + 1);
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!"/admin/part-video".equals(req.getServletPath())) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        if (!requireAdmin(req, resp)) {
            return;
        }
        Long line = longParam(req, "line");
        if (line == null) {
            resp.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        long actor = user(req).getEmployeeId();
        PartVideoService service = new PartVideoService(dataSource());
        String action = req.getParameter("action");
        try {
            if ("upload".equals(action)) {
                Part part;
                try {
                    part = req.getPart("file");
                } catch (IllegalStateException e) {
                    throw new UserException("partVideo.tooBig", PartVideoService.MAX_BYTES / (1024 * 1024));
                }
                service.upload(actor, line, part == null ? null : readAll(part.getInputStream()));
                Flash.set(req, Msg.of("partVideo.uploaded"));
            } else if ("remove".equals(action)) {
                boolean removed = service.remove(actor, line);
                Flash.set(req, Msg.of(removed ? "partVideo.removed" : "areas.nothingChanged"));
            } else {
                resp.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return;
            }
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        redirect(req, resp, "/admin/line?id=" + line + "#part-video");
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
