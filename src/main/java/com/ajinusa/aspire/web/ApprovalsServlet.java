package com.ajinusa.aspire.web;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.ajinusa.aspire.model.CertRow;
import com.ajinusa.aspire.model.Page;
import com.ajinusa.aspire.model.PageRequest;
import com.ajinusa.aspire.service.ApprovalList;
import com.ajinusa.aspire.service.CertificationService;
import com.ajinusa.aspire.util.Msg;
import com.ajinusa.aspire.util.UserException;

/**
 * Pending assessments at /certs/approvals: an SV sees the ones for their lines and
 * shifts (to approve or reject), a TL the ones they recorded and the ones waiting for
 * their signature, QUALITY and ADMIN all of them (read only). Oldest first.
 *
 * Bundles (owner, 2026-12-01): tick several rows and sign ONCE:
 *   action=approveMany (SV): approves every ticked assessment with that signature;
 *   action=signMany (TL): signs every ticked assessment as the worker's team leader.
 * Each one is checked on its own; the ones that cannot be done are listed with why.
 */
@WebServlet("/certs/approvals")
public class ApprovalsServlet extends BaseServlet {

    private static final long serialVersionUID = 1L;
    private static final String RESULT = "approvalsBundleResult";
    private static final int MAX_BUNDLE = 200;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        try {
            // In batches, with filters and sorting (owner, 2026-12-03). The list is first cut
            // down to what this user may see; the filters only narrow it further.
            List<CertRow> all = new CertificationService(dataSource()).pendingFor(user(req));
            String q = trim(req.getParameter("q"));
            Long line = null;
            try {
                line = q(req, "line") == null ? null : Long.valueOf(q(req, "line"));
            } catch (NumberFormatException e) {
                line = null;
            }
            String level = q(req, "level");
            String state = ApprovalList.STATES.contains(q(req, "state")) ? q(req, "state") : null;
            PageRequest pr = PageRequest.parse(req.getParameter("page"), req.getParameter("size"),
                    req.getParameter("sort"), req.getParameter("dir"),
                    ApprovalList.SORT_KEYS, ApprovalList.DEFAULT_SORT, true);
            String filters = Page.query("q", q, "line", line == null ? null : line.toString(),
                    "level", level, "state", state);
            Page<CertRow> pg = ApprovalList.page(user(req), all, q, line, level, state, pr).withFilters(filters);
            req.setAttribute("pg", pg);
            req.setAttribute("pending", pg.getRows());
            // Where on the line (owner, 2026-12-10): one picture per section of this batch
            // (section id -> its line's picture), opened from the row's "Layout" button.
            java.util.Map<Long, com.ajinusa.aspire.service.LayoutService.Layout> byLine =
                    new java.util.HashMap<Long, com.ajinusa.aspire.service.LayoutService.Layout>();
            java.util.Map<Long, com.ajinusa.aspire.service.LayoutService.Layout> layouts =
                    new java.util.LinkedHashMap<Long, com.ajinusa.aspire.service.LayoutService.Layout>();
            com.ajinusa.aspire.service.LayoutService ls = new com.ajinusa.aspire.service.LayoutService(dataSource());
            for (CertRow c : pg.getRows()) {
                if (layouts.containsKey(c.getSectionId())) {
                    continue;
                }
                com.ajinusa.aspire.service.LayoutService.Layout lay = byLine.get(c.getLineId());
                if (lay == null) {
                    lay = ls.lineLayout(c.getLineId());
                    byLine.put(c.getLineId(), lay);
                }
                if (lay.getImage() != null && CertServlet.marked(lay, c.getSectionId())) {
                    layouts.put(c.getSectionId(), lay);
                }
            }
            req.setAttribute("sectionLayouts", layouts);
            req.setAttribute("allCount", all.size());
            req.setAttribute("lineChoices", ApprovalList.lines(all));
            req.setAttribute("levelChoices", ApprovalList.levels(all));
            req.setAttribute("fq", q);
            req.setAttribute("fline", line);
            req.setAttribute("flevel", level);
            req.setAttribute("fstate", state);
            // Kept through a bundle (sign / approve) so the list comes back the same.
            String keep = req.getQueryString();
            req.setAttribute("keepQuery", keep == null ? "" : keep);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        // What the last bundle did (shown once).
        Object result = req.getSession().getAttribute(RESULT);
        if (result != null) {
            req.getSession().removeAttribute(RESULT);
            req.setAttribute("bundle", result);
        }
        render(req, resp, "certs/approvals.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        CertificationService service = new CertificationService(dataSource());
        String action = req.getParameter("action");
        try {
            List<Long> ids = ids(req);
            if (ids.isEmpty()) {
                throw new UserException("cert.bundleNone");
            }
            Long signature = SignatureParam.resolve(req, service, user(req));
            if (signature == null) {
                throw new UserException("cert.signRequired");
            }
            CertificationService.BundleResult r;
            if ("approveMany".equals(action)) {
                r = service.approveMany(user(req), ids, req.getParameter("note"), signature);
                Flash.set(req, Msg.of("cert.approvedMany", r.getDone()));
            } else if ("signMany".equals(action)) {
                r = service.signManyAsTl(user(req), ids, signature);
                Flash.set(req, Msg.of("cert.signedMany", r.getDone()));
            } else {
                throw new UserException("error.invalidInput");
            }
            if (!r.getFailed().isEmpty()) {
                req.getSession().setAttribute(RESULT, r);
            }
        } catch (UserException e) {
            Flash.setError(req, e.getMsg());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        // Back to the same batch and filters (only plain query characters are kept).
        String keep = req.getParameter("keep");
        redirect(req, resp, keep != null && keep.matches("[A-Za-z0-9=&%._+\\-]{1,500}")
                ? "/certs/approvals?" + keep : "/certs/approvals");
    }

    private static String trim(String s) {
        return s == null || s.trim().isEmpty() ? null : s.trim();
    }

    /** A request parameter, trimmed; null when blank. */
    private static String q(HttpServletRequest req, String name) {
        return trim(req.getParameter(name));
    }

    /** The ticked certifications (cert=1&cert=2...), at most MAX_BUNDLE. */
    private static List<Long> ids(HttpServletRequest req) {
        List<Long> out = new ArrayList<Long>();
        String[] values = req.getParameterValues("cert");
        if (values == null) {
            return out;
        }
        for (String v : values) {
            try {
                long id = Long.parseLong(v.trim());
                if (!out.contains(id) && out.size() < MAX_BUNDLE) {
                    out.add(id);
                }
            } catch (NumberFormatException e) {
                throw new UserException("error.invalidInput");
            }
        }
        return out;
    }
}
