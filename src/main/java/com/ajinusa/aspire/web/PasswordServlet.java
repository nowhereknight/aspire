package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.service.UserService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/** "Change my password" at /account/password, for every signed-in person. */
@WebServlet("/account/password")
public class PasswordServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        render(req, resp, "password.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        try {
            new UserService(dataSource()).changeOwnPassword(user(req).getEmployeeId(),
                    req.getParameter("current"), req.getParameter("password"), req.getParameter("confirm"));
            Flash.set(req, Msg.of("password.changed"));
            redirect(req, resp, "/home");
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
            redirect(req, resp, "/account/password");
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }
}
