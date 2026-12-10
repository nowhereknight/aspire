<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- One TL/SV on the due-diligence report (Phase 9, owner 2026-12-03): the lists behind
     the numbers (which roster, which date, which person), each with a link to it. --%>
<c:set var="pageTitle" value="${row.name}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<p class="no-print"><a class="back-link" href="<c:url value='/reports/diligence'><c:param name='from' value='${fromText}'/><c:param name='to' value='${toText}'/></c:url>"><ic:icon name="arrow-left"/><c:out value="${t['diligence.title']}"/></a></p>

<div class="no-print">
    <form method="get" action="<c:url value='/reports/diligence/person'/>" class="form filters">
        <input type="hidden" name="id" value="<c:out value='${row.employeeId}'/>">
        <div>
            <label for="from"><c:out value="${t['diligence.from']}"/></label>
            <input id="from" name="from" type="date" required max="<c:out value='${todayText}'/>" value="<c:out value='${fromText}'/>">
        </div>
        <div>
            <label for="to"><c:out value="${t['diligence.to']}"/></label>
            <input id="to" name="to" type="date" required max="<c:out value='${todayText}'/>" value="<c:out value='${toText}'/>">
        </div>
        <button type="submit" class="button"><c:out value="${t['report.show']}"/></button>
        <button type="button" class="button secondary" data-print><ic:icon name="clipboard-check"/><c:out value="${t['record.printNow']}"/></button>
    </form>
</div>

<article class="report-diligence">
    <header class="record-head">
        <img class="record-logo" src="<c:url value='/img/brand/ajin-usa-logo.svg'/>" alt="AJIN USA">
        <div>
            <h1><ic:icon name="user-check"/><c:out value="${row.name}"/></h1>
            <p><c:out value="${row.associateId}"/> &middot; <c:out value="${t['role.'.concat(row.role)]}"/><c:if test="${not empty row.shiftCode}"> &middot; <c:out value="${ui:local(t, shiftNames[row.shiftCode])}"/></c:if>
                &middot; <c:out value="${ui:fmt2(t, 'diligence.period', fromText, toText)}"/></p>
        </div>
    </header>

    <p class="section-tags">
        <span class="badge"><c:out value="${ui:fmt2(t, 'diligence.sumOnTime', row.onTime, row.rostersDue)}"/></span>
        <span class="badge ${row.late > 0 ? 'red' : ''}"><c:out value="${t['diligence.col.late']}"/>: <c:out value="${row.late}"/></span>
        <span class="badge ${row.notConfirmed > 0 ? 'red' : ''}"><c:out value="${t['diligence.col.notConfirmed']}"/>: <c:out value="${row.notConfirmed}"/></span>
        <span class="badge ${row.emptySpots > 0 ? 'red' : ''}"><c:out value="${t['diligence.col.empty']}"/>: <c:out value="${row.emptySpots}"/></span>
        <span class="badge ${row.unqualified > 0 ? 'red' : ''}"><c:out value="${t['diligence.col.unqualified']}"/>: <c:out value="${row.unqualified}"/></span>
        <span class="badge ${row.questionnairesOpen > 0 ? 'red' : ''}"><c:out value="${t['diligence.col.openQuest']}"/>: <c:out value="${row.questionnairesOpen}"/></span>
    </p>
    <p class="hint"><c:out value="${t['diligence.note']}"/></p>

    <%-- Rosters confirmed late or not at all. --%>
    <h2><c:out value="${t['diligence.list.rosters']}"/></h2>
    <c:choose>
        <c:when test="${empty row.rosterItems}"><p class="hint"><c:out value="${t['diligence.nothing']}"/></p></c:when>
        <c:otherwise>
            <div class="table-wrap"><table class="data">
                <thead><tr><th><c:out value="${t['diligence.col.date']}"/></th><th><c:out value="${t['diligence.col.line']}"/></th><th></th></tr></thead>
                <tbody>
                <c:forEach items="${row.rosterItems}" var="x">
                    <tr>
                        <td><c:out value="${x.dateText}"/> &middot; <c:out value="${ui:local(t, shiftNames[x.shiftCode])}"/></td>
                        <td><a href="<c:url value='/roster/line'><c:param name='line' value='${x.lineId}'/><c:param name='date' value='${x.dateText}'/><c:param name='shift' value='${x.shiftCode}'/></c:url>"><c:out value="${x.lineName}"/></a></td>
                        <td><c:choose>
                            <c:when test="${x.late}"><span class="badge yellow"><c:out value="${t['diligence.col.late']}"/></span>
                                <c:out value="${ui:fmt3(t, 'diligence.confirmedLate', x.confirmedDateText.concat(' ').concat(ui:ampm(t, x.confirmedTimeText)), x.confirmedByName, ui:ampm(t, x.dueText))}"/></c:when>
                            <c:otherwise><span class="badge red"><c:out value="${t['diligence.col.notConfirmed']}"/></span>
                                <c:out value="${ui:fmt1(t, 'diligence.due', ui:ampm(t, x.dueText))}"/></c:otherwise>
                        </c:choose></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table></div>
        </c:otherwise>
    </c:choose>

    <%-- Gaps left on rosters (shift ended). --%>
    <h2 class="print-new-page"><c:out value="${t['diligence.list.gaps']}"/></h2>
    <c:choose>
        <c:when test="${empty row.gaps}"><p class="hint"><c:out value="${t['diligence.nothing']}"/></p></c:when>
        <c:otherwise>
            <div class="table-wrap"><table class="data">
                <thead><tr><th><c:out value="${t['diligence.col.date']}"/></th><th><c:out value="${t['diligence.col.line']}"/></th><th><c:out value="${t['diligence.col.section']}"/></th><th></th></tr></thead>
                <tbody>
                <c:forEach items="${row.gaps}" var="x">
                    <tr>
                        <td><c:out value="${x.dateText}"/> &middot; <c:out value="${ui:local(t, shiftNames[x.shiftCode])}"/></td>
                        <td><a href="<c:url value='/roster/line'><c:param name='line' value='${x.lineId}'/><c:param name='date' value='${x.dateText}'/><c:param name='shift' value='${x.shiftCode}'/></c:url>"><c:out value="${x.lineName}"/></a></td>
                        <td><c:choose>
                            <c:when test="${x.driver}"><span class="att-driver"><ic:icon name="truck"/><c:out value="${t['attendance.driverRole']}"/></span>
                                <c:if test="${x.sectionLabel != x.lineName}"> &middot; <c:out value="${x.sectionLabel}"/></c:if></c:when>
                            <c:otherwise><c:out value="${x.sectionLabel}"/></c:otherwise>
                        </c:choose></td>
                        <td><c:choose>
                            <%-- No forklift driver present at some time (owner, 2026-12-10). --%>
                            <c:when test="${x.driver}"><span class="badge red"><c:out value="${t['diligence.gap.driver']}"/></span>
                                <c:forEach items="${x.times}" var="tm" varStatus="st"><c:if test="${not st.first}">, </c:if><c:out value="${ui:ampm(t, tm.fromText)}"/>&ndash;<c:out value="${ui:ampm(t, tm.toText)}"/></c:forEach></c:when>
                            <c:when test="${x.emptySpot}"><span class="badge red"><c:out value="${t['diligence.gap.empty']}"/></span>
                                <c:forEach items="${x.times}" var="tm" varStatus="st"><c:if test="${not st.first}">, </c:if><c:out value="${ui:ampm(t, tm.fromText)}"/>&ndash;<c:out value="${ui:ampm(t, tm.toText)}"/></c:forEach></c:when>
                            <c:when test="${x.unqualified}"><span class="badge red"><c:out value="${t['diligence.gap.unqualified']}"/></span>
                                <c:out value="${x.associateId}"/> &middot; <c:out value="${x.personName}"/>
                                (<c:out value="${x.needsSupervision ? t['diligence.gap.needsSupervision'] : t['diligence.gap.notCertified']}"/>)</c:when>
                            <c:otherwise><span class="badge red"><c:out value="${t['diligence.gap.idle']}"/></span></c:otherwise>
                        </c:choose></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table></div>
        </c:otherwise>
    </c:choose>

    <%-- Questionnaires left open (shift ended). --%>
    <h2 class="print-new-page"><c:out value="${t['diligence.list.quest']}"/></h2>
    <c:choose>
        <c:when test="${empty row.questionnaires}"><p class="hint"><c:out value="${t['diligence.nothing']}"/></p></c:when>
        <c:otherwise>
            <div class="table-wrap"><table class="data">
                <thead><tr><th><c:out value="${t['diligence.col.date']}"/></th><th><c:out value="${t['diligence.col.line']}"/></th><th><c:out value="${t['diligence.col.worker']}"/></th><th><c:out value="${t['diligence.col.section']}"/></th></tr></thead>
                <tbody>
                <c:forEach items="${row.questionnaires}" var="x">
                    <tr>
                        <td><c:out value="${x.dateText}"/> &middot; <c:out value="${ui:local(t, shiftNames[x.shiftCode])}"/></td>
                        <td><c:out value="${x.lineName}"/></td>
                        <td><c:out value="${x.associateId}"/> &middot; <c:out value="${x.name}"/></td>
                        <td><a href="<c:url value='/roster/questionnaire'><c:param name='roster' value='${x.rosterId}'/><c:param name='employee' value='${x.employeeId}'/><c:param name='section' value='${x.sectionId}'/></c:url>"><c:out value="${x.sectionName}"/></a></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table></div>
        </c:otherwise>
    </c:choose>

    <%-- Edits after confirming (audit text, English: a record). --%>
    <h2 class="print-new-page"><c:out value="${t['diligence.list.edits']}"/></h2>
    <c:choose>
        <c:when test="${empty row.edits}"><p class="hint"><c:out value="${t['diligence.nothing']}"/></p></c:when>
        <c:otherwise>
            <div class="table-wrap"><table class="data">
                <thead><tr><th><c:out value="${t['diligence.col.when']}"/></th><th><c:out value="${t['diligence.col.what']}"/></th></tr></thead>
                <tbody>
                <c:forEach items="${row.edits}" var="x">
                    <tr>
                        <td class="nowrap"><c:out value="${x.dateText}"/> <c:out value="${ui:ampm(t, x.timeText)}"/></td>
                        <td><c:if test="${x.punchOverride}"><span class="badge yellow"><c:out value="${t['diligence.col.overrides']}"/></span> </c:if><c:out value="${x.details}"/></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table></div>
        </c:otherwise>
    </c:choose>

    <%-- People marked absent by hand. --%>
    <h2 class="print-new-page"><c:out value="${t['diligence.list.absences']}"/></h2>
    <c:choose>
        <c:when test="${empty row.absences}"><p class="hint"><c:out value="${t['diligence.nothing']}"/></p></c:when>
        <c:otherwise>
            <div class="table-wrap"><table class="data">
                <thead><tr><th><c:out value="${t['diligence.col.date']}"/></th><th><c:out value="${t['diligence.col.line']}"/></th><th><c:out value="${t['diligence.col.worker']}"/></th></tr></thead>
                <tbody>
                <c:forEach items="${row.absences}" var="x">
                    <tr>
                        <td><c:out value="${x.dateText}"/> &middot; <c:out value="${ui:local(t, shiftNames[x.shiftCode])}"/></td>
                        <td><a href="<c:url value='/roster/line'><c:param name='line' value='${x.lineId}'/><c:param name='date' value='${x.dateText}'/><c:param name='shift' value='${x.shiftCode}'/></c:url>"><c:out value="${x.lineName}"/></a></td>
                        <td><c:out value="${x.associateId}"/> &middot; <c:out value="${x.name}"/></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table></div>
        </c:otherwise>
    </c:choose>

    <%-- Assessments recorded, signed as TL, approved, rejected. --%>
    <h2 class="print-new-page"><c:out value="${t['diligence.list.certs']}"/></h2>
    <c:choose>
        <c:when test="${empty row.certs}"><p class="hint"><c:out value="${t['diligence.nothing']}"/></p></c:when>
        <c:otherwise>
            <c:if test="${not empty row.approveDaysText}"><p class="hint"><c:out value="${ui:fmt1(t, 'diligence.daysAvgLong', row.approveDaysText)}"/></p></c:if>
            <div class="table-wrap"><table class="data">
                <thead><tr><th><c:out value="${t['diligence.col.when']}"/></th><th><c:out value="${t['diligence.col.what']}"/></th><th><c:out value="${t['diligence.col.worker']}"/></th><th><c:out value="${t['diligence.col.section']}"/></th><th><c:out value="${t['certs.level']}"/></th></tr></thead>
                <tbody>
                <c:forEach items="${row.certs}" var="x">
                    <tr>
                        <td class="nowrap"><c:out value="${x.dateText}"/> <c:out value="${ui:ampm(t, x.timeText)}"/></td>
                        <td><c:out value="${t['diligence.what.'.concat(x.what)]}"/></td>
                        <td><c:out value="${x.associateId}"/> &middot; <c:out value="${x.name}"/></td>
                        <td><a href="<c:url value='/certs/cert'><c:param name='id' value='${x.certId}'/></c:url>"><c:out value="${x.lineName}"/>: <c:out value="${x.sectionName}"/></a></td>
                        <td><strong><c:out value="${x.levelCode}"/></strong></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table></div>
        </c:otherwise>
    </c:choose>

    <footer class="record-foot">
        <c:out value="${ui:fmt2(t, 'record.printed', ui:ampm(t, printedAt), user.displayName)}"/>
    </footer>
</article>
<script src="<c:url value='/js/print-button.js'/>" defer></script>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
