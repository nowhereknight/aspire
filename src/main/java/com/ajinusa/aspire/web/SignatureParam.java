package com.ajinusa.aspire.web;

import java.sql.SQLException;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;

import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.service.CertificationService;

/**
 * The signature sent with a form (owner, 2026-12-01; jspf/signature-pad.jspf):
 *  - "signature" = a new drawing ("data:image/png;base64,..."): stored, and remembered
 *    for this sign-in session so the next forms of a bundle can use it again;
 *  - "useSignature" = "1": the signature this person drew earlier in this session
 *    (one signature for a bundle of workers, owner 2026-12-01).
 * The id lives only in the server-side session; the service checks again that the
 * signature is this user's own. Signing out (or the idle timeout) forgets it.
 */
final class SignatureParam {

    /** Session attribute: id of the last signature this user drew. */
    static final String SESSION_KEY = "lastSignatureId";

    private SignatureParam() {
    }

    /** The signature id to use, or null if none was drawn or picked. */
    static Long resolve(HttpServletRequest req, CertificationService service, CurrentUser user) throws SQLException {
        String drawn = req.getParameter("signature");
        if (drawn != null && !drawn.trim().isEmpty()) {
            long id = service.saveSignature(user, drawn);
            req.getSession().setAttribute(SESSION_KEY, id);
            return id;
        }
        if ("1".equals(req.getParameter("useSignature"))) {
            return last(req);
        }
        return null;
    }

    /** The signature drawn earlier in this session, or null. */
    static Long last(HttpServletRequest req) {
        HttpSession s = req.getSession(false);
        Object v = s == null ? null : s.getAttribute(SESSION_KEY);
        return v instanceof Long ? (Long) v : null;
    }
}
