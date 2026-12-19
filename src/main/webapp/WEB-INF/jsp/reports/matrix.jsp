<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Line training matrix (Phase 6; ReportService.matrix): pick a line (its sublines come
     with it) and a shift (or everyone). People (rows) x sections (columns, with their
     stations), the ILUO level of each person's current certification per cell; expired,
     expiring soon and an assessment waiting for approval are marked. Bottom rows: qualified
     people per section against the minimum (critical sections). Printable (landscape). --%>
<c:set var="pageTitle" value="${t['report.matrix']}"/>
<c:set var="bodyClass" value="wide"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<div class="no-print">
    <h1><ic:icon name="grid"/><c:out value="${t['report.matrix']}"/></h1>
    <p class="lead"><c:out value="${t['report.matrixIntro']}"/></p>
    <form method="get" action="<c:url value='/reports/matrix'/>" class="form filters">
        <div>
            <label for="line"><c:out value="${t['structure.col.name']}"/></label>
            <select id="line" name="line" required>
                <option value=""></option>
                <c:forEach items="${lines}" var="l">
                    <option value="${l.lineId}" ${l.lineId == lineId ? 'selected' : ''}><c:out value="${l.name}"/></option>
                </c:forEach>
            </select>
        </div>
        <div>
            <label for="shift"><c:out value="${t['users.col.shift']}"/></label>
            <select id="shift" name="shift">
                <option value=""><c:out value="${t['report.allShifts']}"/></option>
                <c:forEach items="${shifts}" var="s">
                    <option value="<c:out value='${s.code}'/>" ${s.code == shift ? 'selected' : ''}><c:out value="${ui:local(t, s.name)}"/></option>
                </c:forEach>
            </select>
        </div>
        <button type="submit" class="button"><c:out value="${t['report.show']}"/></button>
        <c:if test="${not empty matrix}">
            <button type="button" class="button secondary" data-print><ic:icon name="clipboard-check"/><c:out value="${t['record.printNow']}"/></button>
        </c:if>
    </form>
</div>

<c:if test="${not empty matrix}">
<article class="report-matrix">
    <header class="record-head">
        <img class="record-logo" src="<c:url value='/img/brand/ajin-usa-logo.svg'/>" alt="AJIN USA">
        <div>
            <h2><c:out value="${t['report.matrix']}"/>: <c:out value="${matrix.mainLine.name}"/></h2>
            <p class="hint">
                <c:choose>
                    <c:when test="${empty matrix.shift}"><c:out value="${t['report.allShifts']}"/></c:when>
                    <c:otherwise><c:forEach items="${shifts}" var="s"><c:if test="${s.code == matrix.shift}"><c:out value="${ui:local(t, s.name)}"/></c:if></c:forEach></c:otherwise>
                </c:choose>
            </p>
        </div>
        <%-- Ratio health bar (owner, 2026-12-07): qualified people / sections; 3+ green, 2 yellow,
             under 2 red; ticks at 2 and 3 on a 0-4 bar. --%>
        <c:if test="${not empty matrix.columns}">
            <div class="mx-health ${matrix.ratioState}" title="<c:out value="${t['analysis.ratioHint']}"/>">
                <div class="mx-health-top">
                    <span><c:out value="${t['analysis.col.ratio']}"/></span>
                    <strong><c:out value="${matrix.ratio}"/></strong>
                    <span class="mx-health-state"><c:out value="${t['report.ratio.'.concat(matrix.ratioState)]}"/></span>
                </div>
                <div class="mx-health-bar" role="meter" aria-valuemin="0" aria-valuemax="4" aria-valuenow="${matrix.ratio}">
                    <span class="mx-health-fill" data-size="${matrix.ratioPercent}" data-size-prop="width"></span>
                    <span class="mx-health-tick t2"></span><span class="mx-health-tick t3"></span>
                </div>
                <div class="mx-health-sub"><c:out value="${ui:fmt2(t, 'report.ratioOf', matrix.qualifiedPeople, fn:length(matrix.columns))}"/></div>
            </div>
        </c:if>
    </header>

    <c:choose>
        <c:when test="${empty matrix.columns}"><p class="notice"><c:out value="${t['coverage.noSections']}"/></p></c:when>
        <c:otherwise>
        <%-- Owner, 2026-12-11: no employee ID column; the Shift column only when every shift is shown (one
             shift picked = it is named in the header). mxLead = columns before the sections. --%>
        <c:set var="mxShowShift" value="${empty matrix.shift}"/>
        <c:set var="mxLead" value="${mxShowShift ? 2 : 1}"/>
        <div class="table-wrap">
        <table class="data matrix">
            <thead>
                <%-- Main line and each subline over their sections. --%>
                <%-- Owner's picture (2026-12-07): line names over their sections, a divider between lines,
                     critical sections tinted cream down the column, level as a pill, Shift column. --%>
                <c:if test="${fn:length(matrix.lineGroups) > 1}">
                    <tr class="matrix-lines">
                        <th colspan="${mxLead}" class="mx-corner"></th>
                        <c:forEach items="${matrix.lineGroups}" var="g"><th colspan="${g.span}" class="mx-group"><c:out value="${g.name}"/></th></c:forEach>
                        <th class="mx-corner"></th>
                    </tr>
                </c:if>
                <tr>
                    <th><c:out value="${t['users.col.name']}"/></th>
                    <c:if test="${mxShowShift}"><th><c:out value="${t['users.col.shift']}"/></th></c:if>
                    <c:set var="prevLine" value=""/>
                    <c:forEach items="${matrix.columns}" var="col">
                        <th class="matrix-section${col.section.critical ? ' critical' : ''}${col.lineName != prevLine ? ' mx-start' : ''}">
                            <c:out value="${col.section.name}"/>
                            <c:if test="${not empty col.section.stationNames}"><span class="stations"><c:out value="${col.section.stationNames}"/></span></c:if>
                            <c:if test="${col.section.critical}"><span class="mx-crit-pill"><c:out value="${t['structure.critical']}"/></span></c:if>
                            <%-- Trainings the stations need (owner, 2026-12-10). --%>
                            <c:if test="${not empty col.trainings}"><span class="mx-train-pill" title="<c:out value="${t['coverage.trainingCounted']}"/>"><ic:icon name="graduation-cap"/><c:forEach items="${col.trainings}" var="tr" varStatus="st"><c:if test="${not st.first}">, </c:if><c:out value="${ui:local(t, tr)}"/></c:forEach></span></c:if>
                        </th>
                        <c:set var="prevLine" value="${col.lineName}"/>
                    </c:forEach>
                    <th class="mx-total"><c:out value="${t['report.qualifiedSections']}"/></th>
                </tr>
            </thead>
            <tbody>
                <c:if test="${empty matrix.rows}">
                    <tr><td colspan="${fn:length(matrix.columns) + mxLead + 1}"><c:out value="${t['report.noPeople']}"/></td></tr>
                </c:if>
                <c:forEach items="${matrix.rows}" var="r">
                    <tr>
                        <td class="matrix-name"><a href="<c:url value='/certs/worker'><c:param name='id' value='${r.employeeId}'/></c:url>"><c:out value="${r.name}"/></a></td>
                        <c:if test="${mxShowShift}"><td class="mx-shift"><c:forEach items="${shifts}" var="s"><c:if test="${s.code == r.shiftCode}"><c:out value="${ui:local(t, s.name)}"/></c:if></c:forEach><c:if test="${empty r.shiftCode}">&mdash;</c:if></td></c:if>
                        <c:set var="prevLine" value=""/>
                        <c:forEach items="${matrix.columns}" var="col">
                            <c:set var="cell" value="${r.cells[col.section.sectionId]}"/>
                            <c:set var="colClass" value="matrix-cell${col.section.critical ? ' critical' : ''}${col.lineName != prevLine ? ' mx-start' : ''}"/>
                            <c:set var="prevLine" value="${col.lineName}"/>
                            <c:choose>
                                <c:when test="${empty cell}"><td class="${colClass}"></td></c:when>
                                <c:otherwise>
                                    <c:set var="cellTitle" value="${cell.expired ? ui:fmt1(t, 'report.expiredOn', cell.expiresOnText) : (cell.expiringSoon ? ui:fmt1(t, 'report.expiresOn', cell.expiresOnText) : '')}"/>
                                    <%-- U/O without a training the section needs (owner, 2026-12-10): marked, not counted. --%>
                                    <c:if test="${cell.untrained}"><c:set var="cellTitle"><c:out value="${t['coverage.missingTraining']}"/>: <c:forEach items="${cell.missingTrainings}" var="mt" varStatus="st"><c:if test="${not st.first}">, </c:if><c:out value="${ui:local(t, mt)}"/></c:forEach></c:set></c:if>
                                    <td class="${colClass}" title="<c:out value='${cellTitle}'/>">
                                        <c:if test="${not empty cell.levelCode}"><span class="mx-pill lvl-${cell.levelCode}${cell.expired ? ' expired' : ''}${cell.expiringSoon ? ' soon' : ''}${cell.untrained ? ' untrained' : ''}"><c:out value="${cell.levelCode}"/><c:if test="${cell.expired or cell.untrained}"><span class="matrix-flag">!</span></c:if></span></c:if>
                                        <c:if test="${not empty cell.pendingLevel}"><span class="matrix-pending" title="<c:out value="${t['report.pending']}"/>">&rarr;<c:out value="${cell.pendingLevel}"/></span></c:if>
                                    </td>
                                </c:otherwise>
                            </c:choose>
                        </c:forEach>
                        <td class="matrix-count mx-total"><c:out value="${r.qualifiedCount}"/></td>
                    </tr>
                </c:forEach>
            </tbody>
            <tfoot>
                <tr>
                    <th colspan="${mxLead}"><c:out value="${t['report.qualifiedCount']}"/></th>
                    <c:set var="prevLine" value=""/>
                    <c:forEach items="${matrix.columns}" var="col">
                        <td class="matrix-count${col.section.critical ? ' critical' : ''}${col.belowMinimum ? ' below' : ''}${col.lineName != prevLine ? ' mx-start' : ''}"><c:out value="${col.qualifiedCount}"/></td>
                        <c:set var="prevLine" value="${col.lineName}"/>
                    </c:forEach>
                    <td class="mx-total"></td>
                </tr>
                <tr>
                    <th colspan="${mxLead}"><c:out value="${t['report.minimum']}"/></th>
                    <c:set var="prevLine" value=""/>
                    <c:forEach items="${matrix.columns}" var="col">
                        <td class="matrix-count${col.section.critical ? ' critical' : ''}${col.belowMinimum ? ' below' : ''}${col.lineName != prevLine ? ' mx-start' : ''}"><c:out value="${col.hasMinimum ? col.section.minQualified : '—'}"/></td>
                        <c:set var="prevLine" value="${col.lineName}"/>
                    </c:forEach>
                    <td class="mx-total"></td>
                </tr>
            </tfoot>
        </table>
        </div>
        </c:otherwise>
    </c:choose>

    <%-- What the cells mean. --%>
    <%-- Printed with the matrix (owner, 2026-12-02): every symbol spelled out, "→" included. --%>
    <div class="matrix-legend">
        <strong><c:out value="${t['report.legend.title']}"/></strong>
        <span><span class="mx-pill lvl-O">O</span> = <c:out value="${t['report.legend.O']}"/></span>
        <span><span class="mx-pill lvl-U">U</span> = <c:out value="${t['report.legend.U']}"/></span>
        <span><span class="mx-pill lvl-L">L</span> = <c:out value="${t['report.legend.L']}"/></span>
        <span><span class="mx-pill lvl-I">I</span> = <c:out value="${t['report.legend.I']}"/></span>
        <span><span class="mx-pill lvl-U soon">U</span> = <c:out value="${t['report.legend.soon']}"/></span>
        <span><span class="mx-pill lvl-U expired">U<span class="matrix-flag">!</span></span> = <c:out value="${t['report.legend.expired']}"/></span>
        <span><span class="mx-pill lvl-U untrained">U<span class="matrix-flag">!</span></span> = <c:out value="${t['report.legend.untrained']}"/></span>
        <span class="matrix-legend-pending"><span class="matrix-pending">&rarr;U</span> = <c:out value="${t['report.legend.pending']}"/></span>
    </div>

    <footer class="record-foot">
        <c:out value="${ui:fmt2(t, 'record.printed', ui:ampm(t, printedAt), user.displayName)}"/>
    </footer>
</article>
<script src="<c:url value='/js/print-button.js'/>" defer></script>
<script src="<c:url value='/js/chart-sizes.js'/>" defer></script>
</c:if>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
