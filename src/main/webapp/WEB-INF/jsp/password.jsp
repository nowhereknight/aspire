<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Change my own password. Passwords are never re-filled or shown by the server.
     Each box has a show/hide eye; the new password is checked while typing
     (length, both the same; js/password-check.js). The server checks again. --%>
<c:set var="pageTitle" value="${t['password.title']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>
<script src="<c:url value='/js/password-toggle.js'/>" defer></script>
<script src="<c:url value='/js/password-check.js'/>" defer></script>

<h1><ic:icon name="lock"/><c:out value="${t['password.title']}"/></h1>
<p class="hint"><c:out value="${ui:fmt1(t, 'password.rules', 12)}"/></p>

<form method="post" action="<c:url value='/account/password'/>" class="form narrow" autocomplete="off"
      data-password-check data-min="12" data-max-bytes="72"
      data-msg-short="<c:out value="${t['password.needMore']}"/>"
      data-msg-too-long="<c:out value="${t['password.tooLong']}"/>"
      data-msg-long-enough="<c:out value="${t['password.longEnough']}"/>"
      data-msg-mismatch="<c:out value="${t['password.mismatch']}"/>"
      data-msg-same="<c:out value="${t['password.same']}"/>">
    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">

    <label for="current"><c:out value="${t['password.current']}"/></label>
    <c:set var="pwId" value="current"/><c:set var="pwName" value="current"/><c:set var="pwAuto" value="current-password"/><c:set var="pwMin" value=""/>
    <%@ include file="/WEB-INF/jspf/password-input.jspf" %>

    <label for="password"><c:out value="${t['password.new']}"/></label>
    <c:set var="pwId" value="password"/><c:set var="pwName" value="password"/><c:set var="pwAuto" value="new-password"/><c:set var="pwMin" value="12"/>
    <%@ include file="/WEB-INF/jspf/password-input.jspf" %>

    <label for="confirm"><c:out value="${t['password.confirm']}"/></label>
    <c:set var="pwId" value="confirm"/><c:set var="pwName" value="confirm"/><c:set var="pwAuto" value="new-password"/><c:set var="pwMin" value="12"/>
    <%@ include file="/WEB-INF/jspf/password-input.jspf" %>

    <button type="submit" class="button"><c:out value="${t['common.save']}"/></button>
</form>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
