<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Settings (ADMIN): one field per setting with its meaning; one Save. Values are
     checked on the server (whole numbers in a range, or yes/no) and take effect at once. --%>
<c:set var="pageTitle" value="${t['nav.settings']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<h1><c:out value="${t['nav.settings']}"/></h1>
<p class="lead"><c:out value="${t['settings.intro']}"/></p>

<form method="post" action="<c:url value='/admin/settings'/>" class="form narrow">
    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
    <c:forEach items="${settings}" var="s">
        <label for="${s.key}"><c:out value="${t['setting.'.concat(s.key)]}"/></label>
        <c:choose>
            <c:when test="${s.yesNo}">
                <select id="${s.key}" name="${s.key}">
                    <option value="Y" ${s.value == 'Y' ? 'selected' : ''}><c:out value="${t['common.yes']}"/></option>
                    <option value="N" ${s.value == 'N' ? 'selected' : ''}><c:out value="${t['common.no']}"/></option>
                </select>
            </c:when>
            <c:otherwise>
                <input id="${s.key}" name="${s.key}" type="number" inputmode="numeric" required
                       min="${s.min}" max="${s.max}" value="<c:out value='${s.value}'/>">
            </c:otherwise>
        </c:choose>
        <p class="hint"><c:out value="${t['setting.'.concat(s.key).concat('.help')]}"/></p>
    </c:forEach>
    <button type="submit" class="button"><c:out value="${t['leaders.save']}"/></button>
</form>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
