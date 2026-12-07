<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- TL/SV due diligence (Phase 9, owner 2026-12-03; DiligenceService): one row per team
     leader / supervisor the user may see (ADMIN all, SV their TLs, TL themselves), the
     counts for a period of work dates, red where something needs a look; the name opens
     the lists behind the numbers. Printable. --%>
<c:set var="pageTitle" value="${t['diligence.title']}"/>
<c:set var="bodyClass" value="wide"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<div class="no-print">
    <h1><ic:icon name="user-check"/><c:out value="${t['diligence.title']}"/></h1>
    <p class="lead"><c:out value="${t['diligence.intro']}"/></p>
    <form method="get" action="<c:url value='/reports/diligence'/>" class="form filters">
        <div>
            <label for="from"><c:out value="${t['diligence.from']}"/></label>
            <input id="from" name="from" type="date" required max="<c:out value='${todayText}'/>" value="<c:out value='${fromText}'/>">
        </div>
        <div>
            <label for="to"><c:out value="${t['diligence.to']}"/></label>
            <input id="to" name="to" type="date" required max="<c:out value='${todayText}'/>" value="<c:out value='${toText}'/>">
        </div>
        <%-- Who (owner, 2026-12-03): only people the user may see; lists with one choice are hidden. --%>
        <c:if test="${not empty report.supervisors and not empty report.teamLeaders}">
            <div>
                <label for="role"><c:out value="${t['diligence.filter.role']}"/></label>
                <select id="role" name="role">
                    <option value=""><c:out value="${t['diligence.filter.everyone']}"/></option>
                    <option value="SV" ${filter.role == 'SV' ? 'selected' : ''}><c:out value="${t['diligence.filter.svOnly']}"/></option>
                    <option value="TL" ${filter.role == 'TL' ? 'selected' : ''}><c:out value="${t['diligence.filter.tlOnly']}"/></option>
                </select>
            </div>
        </c:if>
        <c:if test="${fn:length(report.supervisors) > 1}">
            <div>
                <label for="sv"><c:out value="${t['diligence.filter.sv']}"/></label>
                <select id="sv" name="sv">
                    <option value=""><c:out value="${t['diligence.filter.allSv']}"/></option>
                    <c:forEach items="${report.supervisors}" var="p">
                        <option value="${p.employeeId}" ${p.employeeId == filter.supervisorId ? 'selected' : ''}><c:out value="${p.name}"/></option>
                    </c:forEach>
                </select>
            </div>
        </c:if>
        <c:if test="${fn:length(report.teamLeaders) > 1}">
            <div>
                <label for="tl"><c:out value="${t['diligence.filter.tl']}"/></label>
                <select id="tl" name="tl">
                    <option value=""><c:out value="${t['diligence.filter.allTl']}"/></option>
                    <c:forEach items="${report.teamLeaders}" var="p">
                        <option value="${p.employeeId}" ${p.employeeId == filter.teamLeaderId ? 'selected' : ''}><c:out value="${p.name}"/></option>
                    </c:forEach>
                </select>
            </div>
        </c:if>
        <button type="submit" class="button"><c:out value="${t['report.show']}"/></button>
        <button type="button" class="button secondary" data-print><ic:icon name="clipboard-check"/><c:out value="${t['record.printNow']}"/></button>
    </form>
    <p class="quick-periods">
        <c:forEach items="${quick}" var="q">
            <c:set var="qOn" value="${q.value[0] == fromText and q.value[1] == toText}"/>
            <a class="pill-link ${qOn ? 'current' : ''}" href="<c:url value='/reports/diligence'><c:param name='from' value='${q.value[0]}'/><c:param name='to' value='${q.value[1]}'/><c:if test="${not empty filter.role}"><c:param name='role' value='${filter.role}'/></c:if><c:if test="${not empty filter.supervisorId}"><c:param name='sv' value='${filter.supervisorId}'/></c:if><c:if test="${not empty filter.teamLeaderId}"><c:param name='tl' value='${filter.teamLeaderId}'/></c:if></c:url>"><c:out value="${t['diligence.quick.'.concat(q.key)]}"/></a>
        </c:forEach>
    </p>
</div>

<article class="report-diligence">
    <header class="record-head">
        <img class="record-logo" src="<c:url value='/img/brand/ajin-usa-logo.svg'/>" alt="AJIN USA">
        <div>
            <h2><c:out value="${t['diligence.title']}"/></h2>
            <p><c:out value="${ui:fmt2(t, 'diligence.period', report.fromText, report.toText)}"/></p>
            <%-- The filter used, so a printout is not mistaken for the whole report. --%>
            <c:if test="${filter.any}">
                <p class="hint">
                    <c:if test="${filter.role == 'SV'}"><c:out value="${t['diligence.filter.svOnly']}"/>. </c:if>
                    <c:if test="${filter.role == 'TL'}"><c:out value="${t['diligence.filter.tlOnly']}"/>. </c:if>
                    <c:forEach items="${report.supervisors}" var="p"><c:if test="${p.employeeId == filter.supervisorId}"><c:out value="${ui:fmt1(t, 'diligence.filter.svShown', p.name)}"/> </c:if></c:forEach>
                    <c:forEach items="${report.teamLeaders}" var="p"><c:if test="${p.employeeId == filter.teamLeaderId}"><c:out value="${ui:fmt1(t, 'diligence.filter.tlShown', p.name)}"/></c:if></c:forEach>
                </p>
            </c:if>
        </div>
    </header>
    <p class="hint"><c:out value="${t['diligence.note']}"/></p>

    <c:choose>
        <c:when test="${empty report.rows}"><p class="notice"><c:out value="${filter.any ? t['diligence.filter.noMatch'] : t['diligence.none']}"/></p></c:when>
        <c:otherwise>
            <div class="table-wrap">
            <table class="data diligence-table">
                <thead>
                    <tr>
                        <th rowspan="2"><c:out value="${t['diligence.col.person']}"/></th>
                        <th colspan="4" class="group"><c:out value="${t['diligence.group.rosters']}"/></th>
                        <th colspan="2" class="group"><c:out value="${t['diligence.group.gaps']}"/></th>
                        <th colspan="3" class="group"><c:out value="${t['diligence.group.edits']}"/></th>
                        <th colspan="5" class="group"><c:out value="${t['diligence.group.training']}"/></th>
                    </tr>
                    <tr>
                        <th class="num"><c:out value="${t['diligence.col.due']}"/></th>
                        <th class="num"><c:out value="${t['diligence.col.onTime']}"/></th>
                        <th class="num"><c:out value="${t['diligence.col.late']}"/></th>
                        <th class="num"><c:out value="${t['diligence.col.notConfirmed']}"/></th>
                        <th class="num"><c:out value="${t['diligence.col.empty']}"/></th>
                        <th class="num"><c:out value="${t['diligence.col.unqualified']}"/></th>
                        <th class="num"><c:out value="${t['diligence.col.edits']}"/></th>
                        <th class="num"><c:out value="${t['diligence.col.overrides']}"/></th>
                        <th class="num"><c:out value="${t['diligence.col.absent']}"/></th>
                        <th class="num"><c:out value="${t['diligence.col.openQuest']}"/></th>
                        <th class="num"><c:out value="${t['diligence.col.assessed']}"/></th>
                        <th class="num"><c:out value="${t['diligence.col.signed']}"/></th>
                        <th class="num"><c:out value="${t['diligence.col.approved']}"/></th>
                        <th class="num"><c:out value="${t['diligence.col.rejected']}"/></th>
                    </tr>
                </thead>
                <tbody>
                    <c:forEach items="${report.rows}" var="r">
                        <tr class="${r.attention ? 'attention' : ''}">
                            <td><a href="<c:url value='/reports/diligence/person'><c:param name='id' value='${r.employeeId}'/><c:param name='from' value='${fromText}'/><c:param name='to' value='${toText}'/></c:url>"><strong><c:out value="${r.name}"/></strong></a>
                                <br><span class="hint inline"><c:out value="${r.associateId}"/> &middot; <c:out value="${t['role.'.concat(r.role)]}"/><c:if test="${not empty r.shiftCode}"> &middot; <c:out value="${ui:local(t, shiftNames[r.shiftCode])}"/></c:if></span></td>
                            <td class="num"><c:out value="${r.rostersDue}"/></td>
                            <td class="num"><c:out value="${r.onTime}"/><c:if test="${r.onTimePercent >= 0}"><br><span class="hint inline"><c:out value="${r.onTimePercent}"/>%</span></c:if></td>
                            <td class="num ${r.late > 0 ? 'bad' : ''}"><c:out value="${r.late}"/></td>
                            <td class="num ${r.notConfirmed > 0 ? 'bad' : ''}"><c:out value="${r.notConfirmed}"/></td>
                            <td class="num ${r.emptySpots > 0 ? 'bad' : ''}"><c:out value="${r.emptySpots}"/></td>
                            <td class="num ${r.unqualified > 0 ? 'bad' : ''}"><c:out value="${r.unqualified}"/></td>
                            <td class="num"><c:out value="${r.editsAfterConfirm}"/></td>
                            <td class="num"><c:out value="${r.punchOverrides}"/></td>
                            <td class="num"><c:out value="${r.manualAbsences}"/></td>
                            <td class="num ${r.questionnairesOpen > 0 ? 'bad' : ''}"><c:out value="${r.questionnairesOpen}"/></td>
                            <td class="num"><c:out value="${r.assessed}"/></td>
                            <td class="num"><c:out value="${r.signed}"/></td>
                            <td class="num"><c:out value="${r.approved}"/><c:if test="${not empty r.approveDaysText}"><br><span class="hint inline"><c:out value="${ui:fmt1(t, 'diligence.daysAvg', r.approveDaysText)}"/></span></c:if></td>
                            <td class="num"><c:out value="${r.rejected}"/></td>
                        </tr>
                    </c:forEach>
                </tbody>
            </table>
            </div>
        </c:otherwise>
    </c:choose>

    <footer class="record-foot">
        <c:out value="${ui:fmt2(t, 'record.printed', ui:ampm(t, printedAt), user.displayName)}"/>
    </footer>
</article>
<script src="<c:url value='/js/print-button.js'/>" defer></script>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
