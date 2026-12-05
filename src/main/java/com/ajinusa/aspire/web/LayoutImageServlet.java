package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.LayoutImage;
import com.ajinusa.aspire.service.LayoutService;

/**
 * Sends a layout picture (/layout/image?id=&v=) to anyone signed in. The address
 * carries the picture's version (v), so the browser may keep it for a day and still
 * fetches a new picture as soon as one is uploaded.
 */
@WebServlet("/layout/image")
public class LayoutImageServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Long id = longParam(req, "id");
        Object[] picture;
        try {
            picture = id == null ? null : new LayoutService(dataSource()).picture(id);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        if (picture == null || picture[1] == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        LayoutImage image = (LayoutImage) picture[0];
        byte[] bytes = (byte[]) picture[1];
        resp.setContentType(image.getContentType());
        resp.setContentLength(bytes.length);
        resp.setHeader("Cache-Control", "private, max-age=86400");
        resp.setHeader("X-Content-Type-Options", "nosniff");
        resp.getOutputStream().write(bytes);
    }
}
