<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Expiring certifications (Phase 6; ReportService.expiring): ACTIVE certifications that
     expire within EXPIRY_WARNING_DAYS, or have expired and are not recertified yet, by line,
     soonest first. "Recertification waiting" = a new assessment for it waits for approval.
     A line can be picked (blank = every line). Printable. --%>
<c:set var="pageTitle" value="${t['report.expiring']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<div class="no-print">
    <h1><ic:icon name="calendar-clock"/><c:out value="${t['report.expiring']}"/></h1>
    <p class="lead"><c:out value="${ui:fmt1(t, 'report.expiringIntro', report.warningDays)}"/></p>
    <form method="get" action="<c:url value='/reports/expiring'/>" class="form filters">
        <div>
            <label for="line"><c:out value="${t['structure.col.name']}"/></label>
            <select id="line" name="line">
                <option value=""><c:out value="${t['report.allLines']}"/></option>
                <c:forEach items="${lines}" var="l">
                    <option value="${l.lineId}" ${l.lineId == lineId ? 'selected' : ''}><c:out value="${l.name}"/></option>
                </c:forEach>
            </select>
        </div>
        <button type="submit" class="button"><c:out value="${t['report.show']}"/></button>
        <button type="button" class="button secondary" data-print><ic:icon name="clipboard-check"/><c:out value="${t['record.printNow']}"/></button>
    </form>
</div>

<article class="report-expiring">
    <header class="record-head">
        <img class="record-logo" src="<c:url value='/img/brand/ajin-usa-logo.svg'/>" alt="AJIN USA">
        <div>
            <h2><c:out value="${t['report.expiring']}"/></h2>
            <p class="section-tags">
                <span class="badge red"><c:out value="${ui:fmt1(t, 'report.expiredCount', report.expiredCount)}"/></span>
                <span class="badge"><c:out value="${ui:fmt2(t, 'report.soonCount', report.soonCount, report.warningDays)}"/></span>
            </p>
        </div>
    </header>

    <c:if test="${empty report.groups}"><p class="notice"><c:out value="${t['report.nothingExpiring']}"/></p></c:if>
    <c:forEach items="${report.groups}" var="g">
        <h3><c:out value="${g.lineName}"/></h3>
        <div class="table-wrap">
        <table class="data">
            <thead>
                <tr>
                    <th><c:out value="${t['certs.expiresOn']}"/></th>
                    <th><c:out value="${t['users.col.id']}"/></th>
                    <th><c:out value="${t['users.col.name']}"/></th>
                    <th><c:out value="${t['users.col.shift']}"/></th>
                    <th><c:out value="${t['report.section']}"/></th>
                    <th><c:out value="${t['certs.level']}"/></th>
                    <th></th>
                </tr>
            </thead>
            <tbody>
                <c:forEach items="${g.items}" var="it">
                    <tr class="${it.expired ? 'muted-row' : ''}">
                        <td><c:out value="${it.expiresOnText}"/><br>
                            <c:choose>
                                <c:when test="${it.expired}"><span class="badge red"><c:out value="${ui:fmt1(t, 'report.expiredDaysAgo', it.daysAgo)}"/></span></c:when>
                                <c:when test="${it.daysLeft == 0}"><span class="badge red"><c:out value="${t['report.expiresToday']}"/></span></c:when>
                                <c:otherwise><span class="badge"><c:out value="${ui:fmt1(t, 'report.daysLeft', it.daysLeft)}"/></span></c:otherwise>
                            </c:choose></td>
                        <td><c:out value="${it.associateId}"/></td>
                        <td><a href="<c:url value='/certs/worker'><c:param name='id' value='${it.employeeId}'/></c:url>"><c:out value="${it.name}"/></a></td>
                        <td><c:out value="${it.shiftCode}"/></td>
                        <td><c:if test="${it.subline}"><c:out value="${it.lineName}"/>: </c:if><c:out value="${it.sectionName}"/></td>
                        <td><strong><c:out value="${it.levelCode}"/></strong></td>
                        <td>
                            <c:choose>
                                <c:when test="${it.recertWaiting}"><span class="badge green"><c:out value="${t['report.recertWaiting']}"/></span></c:when>
                                <c:otherwise><a class="no-print" href="<c:url value='/certs/cert'><c:param name='id' value='${it.certId}'/></c:url>"><c:out value="${t['report.open']}"/></a></c:otherwise>
                            </c:choose>
                        </td>
                    </tr>
                </c:forEach>
            </tbody>
        </table>
        </div>
    </c:forEach>

    <footer class="record-foot">
        <c:out value="${ui:fmt2(t, 'record.printed', ui:ampm(t, printedAt), user.displayName)}"/>
    </footer>
</article>
<script src="<c:url value='/js/print-button.js'/>" defer></script>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
