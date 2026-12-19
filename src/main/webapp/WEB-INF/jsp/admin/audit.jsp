<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Audit log (owner, 2026-12-11; AuditServlet, ADMIN, read only): who did what and when.
     Filters user, action, dates, text; sortable headings; batches of 10/20/50.
     The action codes and details stay in English: they are the record. --%>
<c:set var="pageTitle" value="${t['audit.title']}"/>
<c:set var="bodyClass" value="wide"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<h1><ic:icon name="history"/><c:out value="${t['audit.title']}"/></h1>
<p class="lead"><c:out value="${t['audit.intro']}"/></p>

<form method="get" action="<c:url value='/admin/audit'/>" class="form filters" data-auto-submit>
    <div>
        <label for="user"><c:out value="${t['audit.user']}"/></label>
        <select id="user" name="user">
            <option value=""><c:out value="${t['audit.allUsers']}"/></option>
            <option value="none" ${userParam == 'none' ? 'selected' : ''}><c:out value="${t['audit.nobody']}"/></option>
            <c:forEach items="${actors}" var="p">
                <option value="${p.employeeId}" ${userParam == p.employeeId.toString() ? 'selected' : ''}><c:out value="${p.name}"/> (<c:out value="${p.associateId}"/>)</option>
            </c:forEach>
        </select>
    </div>
    <div>
        <label for="action"><c:out value="${t['audit.action']}"/></label>
        <select id="action" name="action">
            <option value=""><c:out value="${t['audit.allActions']}"/></option>
            <c:forEach items="${actions}" var="a">
                <option value="<c:out value='${a}'/>" ${a == action ? 'selected' : ''}><c:out value="${a}"/></option>
            </c:forEach>
        </select>
    </div>
    <div>
        <label for="from"><c:out value="${t['diligence.from']}"/></label>
        <input id="from" name="from" type="date" max="<c:out value='${todayText}'/>" value="<c:out value='${fromText}'/>">
    </div>
    <div>
        <label for="to"><c:out value="${t['diligence.to']}"/></label>
        <input id="to" name="to" type="date" value="<c:out value='${toText}'/>">
    </div>
    <div>
        <label for="q"><c:out value="${t['audit.search']}"/></label>
        <input id="q" name="q" type="search" maxlength="100" value="<c:out value='${q}'/>">
    </div>
    <button type="submit" class="button"><c:out value="${t['common.search']}"/></button>
</form>

<c:choose>
    <c:when test="${pg.total == 0}">
        <p class="notice"><c:out value="${t['audit.none']}"/></p>
    </c:when>
    <c:otherwise>
        <div class="table-wrap">
        <table class="data audit-table">
            <thead>
            <tr>
                <c:forEach items="${['when', 'user', 'action', 'record']}" var="key">
                    <th aria-sort="${pg.sort == key ? (pg.ascending ? 'ascending' : 'descending') : 'none'}">
                        <a class="sort-link" href="<c:out value='${pg.sortUrl(key)}'/>"><c:out value="${t['audit.col.'.concat(key)]}"/></a>
                    </th>
                </c:forEach>
                <th><c:out value="${t['audit.col.details']}"/></th>
            </tr>
            </thead>
            <tbody>
            <c:forEach items="${pg.rows}" var="r">
                <tr>
                    <td class="nowrap"><c:out value="${r.dateText}"/><br><span class="hint inline"><c:out value="${ui:ampm(t, r.timeText)}"/></span></td>
                    <td><c:choose>
                        <c:when test="${r.hasActor}"><strong><c:out value="${r.actorName}"/></strong><br><span class="hint inline"><c:out value="${r.actorAssociateId}"/></span></c:when>
                        <c:when test="${not empty r.typedId}"><span class="hint inline"><c:out value="${ui:fmt1(t, 'audit.typedId', r.typedId)}"/></span></c:when>
                        <c:otherwise><span class="hint inline"><c:out value="${t['audit.system']}"/></span></c:otherwise>
                    </c:choose></td>
                    <td class="nowrap"><code><c:out value="${r.action}"/></code></td>
                    <td class="nowrap"><c:if test="${not empty r.entity}"><c:out value="${r.entity}"/><c:if test="${not empty r.entityId}"> #<c:out value="${r.entityId}"/></c:if></c:if></td>
                    <td class="audit-details"><c:out value="${r.details}"/></td>
                </tr>
            </c:forEach>
            </tbody>
        </table>
        </div>
    </c:otherwise>
</c:choose>
<%@ include file="/WEB-INF/jspf/pager.jspf" %>

<script src="<c:url value='/js/auto-submit.js'/>" defer></script>
<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
