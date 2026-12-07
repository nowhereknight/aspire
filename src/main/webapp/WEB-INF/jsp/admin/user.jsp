<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- One employee (ADMIN): role, shift, lines led and "reports to" (TL only),
     the TLs reporting to them (SV only), and password.
     Name, ID, department and status come from ADP and are read-only here
     (except how a Korean name is spelled in English letters). --%>
<c:set var="pageTitle" value="${u.associateId}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<p><a class="back-link" href="<c:url value='/admin/users'/>"><ic:icon name="arrow-left"/><c:out value="${t['users.title']}"/></a></p>
<h1><ic:icon name="user"/><c:out value="${u.lastName}"/>, <c:out value="${u.firstName}"/></h1>
<dl class="facts">
    <dt><c:out value="${t['common.employeeId']}"/></dt><dd><c:out value="${u.associateId}"/></dd>
    <dt><c:out value="${t['users.col.dept']}"/></dt><dd><c:out value="${empty u.department ? '-' : u.department}"/></dd>
    <dt><c:out value="${t['common.status']}"/></dt><dd><c:out value="${t['status.'.concat(u.status)]}"/></dd>
    <dt><c:out value="${t['users.col.signIn']}"/></dt><dd><c:out value="${u.canSignIn ? t['common.yes'] : t['common.no']}"/></dd>
</dl>

<%-- Names ADP gives in Korean letters: how they are spelled in English letters
     (English and Spanish screens). Blank both = ASPIRE's automatic spelling. --%>
<c:if test="${u.spellings.korean}">
    <h2><c:out value="${t['user.englishName']}"/></h2>
    <p class="hint"><c:out value="${ui:fmt2(t, 'user.englishNameHelp', u.spellings.lastKo, u.spellings.firstKo)}"/>
        <c:out value="${u.spellings.typed ? t['user.englishNameTyped'] : t['user.englishNameAuto']}"/></p>
    <form method="post" action="<c:url value='/admin/user'/>" class="form narrow">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <input type="hidden" name="id" value="<c:out value='${u.employeeId}'/>">
        <input type="hidden" name="action" value="englishName">

        <label for="lastName"><c:out value="${t['user.lastName']}"/></label>
        <input id="lastName" name="lastName" maxlength="80" value="<c:out value='${u.spellings.typed ? u.spellings.last : ""}'/>"
               placeholder="<c:out value='${u.spellings.last}'/>">

        <label for="firstName"><c:out value="${t['user.firstName']}"/></label>
        <input id="firstName" name="firstName" maxlength="80" value="<c:out value='${u.spellings.typed ? u.spellings.first : ""}'/>"
               placeholder="<c:out value='${u.spellings.first}'/>">

        <button type="submit" class="button"><c:out value="${t['common.save']}"/></button>
    </form>
</c:if>

<h2><c:out value="${t['user.profile']}"/></h2>
<form method="post" action="<c:url value='/admin/user'/>" class="form narrow">
    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
    <input type="hidden" name="id" value="<c:out value='${u.employeeId}'/>">
    <input type="hidden" name="action" value="profile">

    <label for="role"><c:out value="${t['users.col.role']}"/></label>
    <select id="role" name="role">
        <c:forEach items="${roles}" var="r">
            <option value="<c:out value='${r}'/>" ${r == u.role ? 'selected' : ''}><c:out value="${t['role.'.concat(r)]}"/></option>
        </c:forEach>
    </select>
    <c:if test="${u.employeeId == user.employeeId}">
        <p class="hint"><c:out value="${t['user.ownRoleHint']}"/></p>
    </c:if>

    <label for="shift"><c:out value="${t['users.col.shift']}"/></label>
    <select id="shift" name="shift">
        <option value=""><c:out value="${t['common.none']}"/></option>
        <c:forEach items="${shifts}" var="s">
            <option value="<c:out value='${s.code}'/>" ${s.code == u.shiftCode ? 'selected' : ''}><c:out value="${ui:local(t, s.name)}"/></option>
        </c:forEach>
    </select>
    <c:if test="${not empty adpShift}">
        <%-- Info box (owner's picture, 2026-12-07): icon, bold title, text. --%>
        <div class="info-box">
            <ic:icon name="info"/>
            <div>
                <strong><c:out value="${t['user.shiftFromAdpTitle']}"/></strong>
                <p><c:out value="${ui:fmt1(t, 'user.shiftFromAdp', u.department)}"/></p>
            </div>
        </div>
    </c:if>

    <%-- Supervisor and lines led: team leaders only, and only once the person is SAVED as a
         team leader (owner, 2026-12-03; like the password form). The server refuses them for
         anyone else anyway. No note for other roles (owner, 2026-12-07). --%>
    <c:choose>
    <c:when test="${not u.tl}"></c:when>
    <c:otherwise>
    <label for="supervisor"><c:out value="${t['user.supervisor']}"/></label>
    <select id="supervisor" name="supervisor">
        <option value=""><c:out value="${t['common.none']}"/></option>
        <%-- A supervisor who has left stays selectable so saving does not silently drop them. --%>
        <c:if test="${u.supervisor != null and not u.supervisor.valid}">
            <option value="<c:out value='${u.supervisor.employeeId}'/>" selected>
                <c:out value="${u.supervisor.associateId}"/> &middot; <c:out value="${u.supervisor.lastName}"/>, <c:out value="${u.supervisor.firstName}"/></option>
        </c:if>
        <c:forEach items="${supervisors}" var="s">
            <c:if test="${s.employeeId != u.employeeId}">
                <option value="<c:out value='${s.employeeId}'/>" ${s.employeeId == u.supervisorId ? 'selected' : ''}>
                    <c:out value="${s.associateId}"/> &middot; <c:out value="${s.lastName}"/>, <c:out value="${s.firstName}"/></option>
            </c:if>
        </c:forEach>
    </select>
    <p class="hint"><c:out value="${t['user.supervisorHelp']}"/></p>
    <c:if test="${u.tl and u.supervisor != null and not u.supervisor.valid}">
        <p class="notice"><c:out value="${ui:fmt1(t, 'user.supervisorInvalid', u.supervisor.associateId)}"/></p>
    </c:if>

    <fieldset>
        <legend><c:out value="${t['users.col.lines']}"/></legend>
        <p class="hint"><c:out value="${t['user.linesHelp']}"/></p>
        <div class="checklist">
            <c:forEach items="${lines}" var="l">
                <label class="check depth-${l.depth > 3 ? 3 : l.depth}">
                    <input type="checkbox" name="line" value="<c:out value='${l.lineId}'/>" ${myLines.contains(l.lineId) ? 'checked' : ''}>
                    <c:out value="${l.name}"/>
                </label>
            </c:forEach>
            <c:if test="${empty lines}"><p><c:out value="${t['structure.noLines']}"/></p></c:if>
        </div>
    </fieldset>    </c:otherwise>
    </c:choose>


    <button type="submit" class="button"><c:out value="${t['common.save']}"/></button>
</form>

<c:if test="${u.sv}">
    <h2><c:out value="${t['user.team']}"/></h2>
    <p class="hint"><c:out value="${t['user.teamHelp']}"/></p>
    <c:choose>
        <c:when test="${empty team}">
            <p class="notice"><c:out value="${t['user.teamNone']}"/></p>
        </c:when>
        <c:otherwise>
            <table class="data">
                <thead>
                <tr>
                    <th><c:out value="${t['users.col.id']}"/></th>
                    <th><c:out value="${t['users.col.name']}"/></th>
                    <th><c:out value="${t['users.col.shift']}"/></th>
                    <th><c:out value="${t['users.col.lines']}"/></th>
                </tr>
                </thead>
                <tbody>
                <c:forEach items="${team}" var="m">
                    <tr class="${m.active ? '' : 'inactive'}">
                        <td><a href="<c:url value='/admin/user'><c:param name='id' value='${m.employeeId}'/></c:url>"><c:out value="${m.associateId}"/></a></td>
                        <td><c:out value="${m.lastName}"/>, <c:out value="${m.firstName}"/>
                            <c:if test="${not m.active}">(<c:out value="${t['status.TERMINATED']}"/>)</c:if></td>
                        <td><c:out value="${empty m.shiftCode ? '-' : m.shiftCode}"/></td>
                        <td><c:out value="${empty m.lineNames ? '-' : m.lineNames}"/></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
        </c:otherwise>
    </c:choose>
</c:if>

<%-- Only once the person is SAVED as someone who signs in (owner, 2026-12-01): operators
     never sign in. The server refuses a password for an operator anyway. Operators get a card
     (owner's picture, 2026-12-07): lock icon, "Password", bold "Operators don’t sign in." + how. --%>
<c:choose>
<c:when test="${not u.signInRole}">
    <section class="pw-card">
        <h2><ic:icon name="lock"/><c:out value="${t['user.password']}"/></h2>
        <strong><c:out value="${t['user.operatorsNoSignIn']}"/></strong>
        <p><c:out value="${t['user.passwordAfterRole']}"/></p>
    </section>
</c:when>
<c:otherwise>
<h2><c:out value="${t['user.password']}"/></h2>
<p class="hint"><c:out value="${t['user.passwordHelp']}"/> <c:out value="${ui:fmt1(t, 'password.rules', 12)}"/></p>
<%-- Show/hide eye on each box, live check of length and match (same as Change password). --%>
<script src="<c:url value='/js/password-toggle.js'/>" defer></script>
<script src="<c:url value='/js/password-check.js'/>" defer></script>
<form method="post" action="<c:url value='/admin/user'/>" class="form narrow" autocomplete="off"
      data-password-check data-min="12" data-max-bytes="72"
      data-msg-short="<c:out value="${t['password.needMore']}"/>"
      data-msg-too-long="<c:out value="${t['password.tooLong']}"/>"
      data-msg-long-enough="<c:out value="${t['password.longEnough']}"/>"
      data-msg-mismatch="<c:out value="${t['password.mismatch']}"/>"
      data-msg-same="<c:out value="${t['password.same']}"/>">
    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
    <input type="hidden" name="id" value="<c:out value='${u.employeeId}'/>">
    <input type="hidden" name="action" value="password">

    <label for="password"><c:out value="${t['password.new']}"/></label>
    <c:set var="pwId" value="password"/><c:set var="pwName" value="password"/><c:set var="pwAuto" value="new-password"/><c:set var="pwMin" value="12"/>
    <%@ include file="/WEB-INF/jspf/password-input.jspf" %>

    <label for="confirm"><c:out value="${t['password.confirm']}"/></label>
    <c:set var="pwId" value="confirm"/><c:set var="pwName" value="confirm"/><c:set var="pwAuto" value="new-password"/><c:set var="pwMin" value="12"/>
    <%@ include file="/WEB-INF/jspf/password-input.jspf" %>

    <button type="submit" class="button"><c:out value="${t['user.setPassword']}"/></button>
</form>
</c:otherwise>
</c:choose>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
