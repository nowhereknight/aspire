package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.model.Page;
import com.ajinusa.aspire.model.PageRequest;
import com.ajinusa.aspire.model.Role;
import com.ajinusa.aspire.model.UserRow;
import com.ajinusa.aspire.service.UserService;
import com.ajinusa.aspire.util.Texts;

/**
 * Users list at /admin/users (ADMIN): search by ID or name, filter by status,
 * department, role and "people who sign in", shown in batches of 10/20/50.
 */
@WebServlet("/admin/users")
public class UsersServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!requireAdmin(req, resp)) {
            return;
        }
        String q = Texts.fitChars(Texts.clean(req.getParameter("q")), 50);
        // Only known values are used; anything else falls back to the default.
        String statusParam = req.getParameter("status");
        String status = "TERMINATED".equals(statusParam) ? "TERMINATED"
                : "ALL".equals(statusParam) ? "ALL" : "ACTIVE";
        boolean signInOnly = "signin".equals(req.getParameter("who"));
        // Role: one of the known codes, else all.
        String role = Role.isValid(req.getParameter("role")) ? req.getParameter("role") : null;

        PageRequest pageRequest = PageRequest.parse(req.getParameter("page"), req.getParameter("size"),
                req.getParameter("sort"), req.getParameter("dir"), EmployeeDao.USER_SORT_KEYS, "id", true);
        try {
            UserService users = new UserService(dataSource());
            // Department: only a department that is in use, else all.
            List<String> departments = users.departments();
            String dept = req.getParameter("dept");
            dept = departments.contains(dept) ? dept : null;

            Page<UserRow> page = users
                    .search(q, "ALL".equals(status) ? null : status, signInOnly, dept, role, pageRequest)
                    .withFilters(Page.query("q", q, "status", status, "who", signInOnly ? "signin" : null,
                            "dept", dept, "role", role));
            req.setAttribute("pg", page);
            req.setAttribute("departments", departments);
            req.setAttribute("dept", dept);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        req.setAttribute("q", q);
        req.setAttribute("status", status);
        req.setAttribute("signInOnly", signInOnly);
        req.setAttribute("role", role);
        req.setAttribute("roles", Role.ALL);
        render(req, resp, "admin/users.jsp");
    }
}
