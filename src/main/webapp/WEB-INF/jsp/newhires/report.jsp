<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- New hires report (owner, 2026-12-07): the people on the New hires list with its filters and
     order, as ONE landscape table: person, shift, hired, each follow-up (due date, state, the
     supervisor's and the team leader's rating, name, date and comment) and the initial training
     sessions attended. "Print" prints it or saves it as PDF (browser). --%>
<c:set var="pageTitle" value="${t['hire.reportTitle']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<div class="record-tools no-print">
    <a class="back-link" href="<c:url value='/newhires'><c:param name='q' value='${q}'/><c:param name='shift' value='${shift}'/><c:param name='show' value='${show}'/><c:param name='sort' value='${sort}'/><c:param name='dir' value='${asc ? "asc" : "desc"}'/></c:url>"><ic:icon name="arrow-left"/><c:out value="${t['hire.title']}"/></a>
    <button type="button" class="button" data-print><ic:icon name="printer"/><c:out value="${t['record.printNow']}"/></button>
</div>

<article class="record record-landscape">
    <header class="record-head">
        <img class="record-logo" src="<c:url value='/img/brand/ajin-usa-logo.svg'/>" alt="AJIN USA">
        <div>
            <h1><c:out value="${t['hire.reportTitle']}"/></h1>
            <p class="hint">
                <c:out value="${ui:fmt1(t, 'hire.reportCount', fn:length(rows))}"/>
                <c:if test="${not empty shift}"> &middot; <c:out value="${t['plan.shift']}"/>:
                    <c:choose>
                        <c:when test="${shift == 'none'}"><c:out value="${t['hire.noShift']}"/></c:when>
                        <c:otherwise><c:forEach items="${shifts}" var="s"><c:if test="${s.code == shift}"><c:out value="${ui:local(t, s.name)}"/></c:if></c:forEach></c:otherwise>
                    </c:choose></c:if>
                <c:if test="${not empty show}"> &middot; <c:out value="${t['hire.show.'.concat(show)]}"/></c:if>
                <c:if test="${not empty q}"> &middot; &ldquo;<c:out value="${q}"/>&rdquo;</c:if>
            </p>
        </div>
    </header>

    <c:choose>
        <c:when test="${empty rows}"><p class="notice"><c:out value="${t['hire.none']}"/></p></c:when>
        <c:otherwise>
            <%@ include file="/WEB-INF/jspf/hire-report-graphs.jspf" %>
            <table class="data record-table hire-report">
                <thead>
                <tr>
                    <th><c:out value="${t['warning.employee']}"/></th>
                    <th><c:out value="${t['hire.hired']}"/></th>
                    <th><c:out value="${t['hire.followup.30']}"/></th>
                    <th><c:out value="${t['hire.followup.60']}"/></th>
                    <th><c:out value="${t['hire.followup.90']}"/></th>
                    <th><c:out value="${t['hire.initialTraining']}"/></th>
                </tr>
                </thead>
                <tbody>
                <c:forEach items="${rows}" var="h">
                    <tr>
                        <td><strong><c:out value="${h.name}"/></strong>
                            <span class="cell-sub"><c:out value="${h.associateId}"/><c:if test="${not empty h.department}"> &middot; <c:out value="${h.department}"/></c:if></span>
                            <span class="cell-sub"><c:forEach items="${shifts}" var="s"><c:if test="${s.code == h.shiftCode}"><c:out value="${ui:local(t, s.name)}"/></c:if></c:forEach><c:if test="${empty h.shiftCode}"><c:out value="${t['hire.noShift']}"/></c:if></span></td>
                        <td class="nowrap"><c:out value="${h.hireDateText}"/><span class="cell-sub"><c:out value="${ui:fmt1(t, 'hire.daysAgo', h.daysSince)}"/></span></td>
                        <c:forEach items="${h.followups}" var="f">
                            <td class="hire-report-fu">
                                <span class="cell-sub"><c:out value="${ui:fmt1(t, 'hire.dueOn', f.dueDateText)}"/>
                                    <c:if test="${not f.done}"> &middot; <strong><c:out value="${t['hire.state.'.concat(f.state)]}"/></strong></c:if></span>
                                <c:forEach items="${['SV', 'TL']}" var="side">
                                    <c:set var="part" value="${side == 'SV' ? f.sv : f.tl}"/>
                                    <c:if test="${part.done}">
                                        <span class="hire-report-part"><strong><c:out value="${t['hire.part.'.concat(side)]}"/>:</strong>
                                            <span class="badge rating ${fn:toLowerCase(part.rating)}"><c:out value="${t['hire.rating.'.concat(part.rating)]}"/></span>
                                            <span class="cell-sub"><c:out value="${part.byName}"/> &middot; <c:out value="${ui:ampm(t, part.at)}"/></span>
                                            <span class="hire-report-comment"><c:out value="${part.comment}"/></span></span>
                                    </c:if>
                                </c:forEach>
                            </td>
                        </c:forEach>
                        <td>
                            <c:choose>
                                <c:when test="${empty sessionsOf[h.employeeId]}"><span class="cell-sub"><c:out value="${t['hire.noTraining']}"/></span></c:when>
                                <c:otherwise>
                                    <c:forEach items="${sessionsOf[h.employeeId]}" var="s">
                                        <span class="hire-report-part"><span class="nowrap"><c:out value="${s.heldOnText}"/></span> &middot; <c:out value="${s.topic}"/>
                                            <c:if test="${s.fileCount > 0}"><span class="cell-sub"><c:out value="${ui:fmt1(t, 'hire.pdfCount', s.fileCount)}"/></span></c:if></span>
                                    </c:forEach>
                                </c:otherwise>
                            </c:choose>
                        </td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
        </c:otherwise>
    </c:choose>

    <footer class="record-foot">
        <c:out value="${ui:fmt2(t, 'record.printed', ui:ampm(t, printedAt), user.displayName)}"/>
    </footer>
</article>
<script src="<c:url value='/js/print-button.js'/>" defer></script>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
