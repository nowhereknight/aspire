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
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<div class="no-print">
    <h1><c:out value="${t['report.matrix']}"/></h1>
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
                    <c:otherwise><c:forEach items="${shifts}" var="s"><c:if test="${s.code == matrix.shift}"><c:out value="${ui:local(t, s.name)}"/></c:if></c:forEach>
                        &middot; <c:out value="${t['report.noShiftIncluded']}"/></c:otherwise>
                </c:choose>
            </p>
        </div>
    </header>

    <c:choose>
        <c:when test="${empty matrix.columns}"><p class="notice"><c:out value="${t['coverage.noSections']}"/></p></c:when>
        <c:otherwise>
        <div class="table-wrap">
        <table class="data matrix">
            <thead>
                <%-- Main line and each subline over their sections. --%>
                <c:if test="${fn:length(matrix.lineGroups) > 1}">
                    <tr class="matrix-lines">
                        <th colspan="2"></th>
                        <c:forEach items="${matrix.lineGroups}" var="g"><th colspan="${g.span}"><c:out value="${g.name}"/></th></c:forEach>
                        <th></th>
                    </tr>
                </c:if>
                <tr>
                    <th><c:out value="${t['users.col.id']}"/></th>
                    <th><c:out value="${t['users.col.name']}"/></th>
                    <c:forEach items="${matrix.columns}" var="col">
                        <th class="matrix-section ${col.section.critical ? 'critical' : ''}">
                            <c:out value="${col.section.name}"/>
                            <c:if test="${not empty col.section.stationNames}"><span class="stations"><c:out value="${col.section.stationNames}"/></span></c:if>
                            <c:if test="${col.section.critical}"><span class="badge critical"><c:out value="${t['structure.critical']}"/></span></c:if>
                        </th>
                    </c:forEach>
                    <th><c:out value="${t['report.qualifiedOn']}"/></th>
                </tr>
            </thead>
            <tbody>
                <c:if test="${empty matrix.rows}">
                    <tr><td colspan="${fn:length(matrix.columns) + 3}"><c:out value="${t['report.noPeople']}"/></td></tr>
                </c:if>
                <c:forEach items="${matrix.rows}" var="r">
                    <tr>
                        <td><c:out value="${r.associateId}"/></td>
                        <td class="matrix-name"><a href="<c:url value='/certs/worker'><c:param name='id' value='${r.employeeId}'/></c:url>"><c:out value="${r.name}"/></a>
                            <c:if test="${empty matrix.shift and not empty r.shiftCode}"><span class="hint inline"><c:out value="${r.shiftCode}"/></span></c:if></td>
                        <c:forEach items="${matrix.columns}" var="col">
                            <c:set var="cell" value="${r.cells[col.section.sectionId]}"/>
                            <c:choose>
                                <c:when test="${empty cell}"><td class="matrix-cell"></td></c:when>
                                <c:otherwise>
                                    <c:set var="cellTitle" value="${cell.expired ? ui:fmt1(t, 'report.expiredOn', cell.expiresOnText) : (cell.expiringSoon ? ui:fmt1(t, 'report.expiresOn', cell.expiresOnText) : '')}"/>
                                    <td class="matrix-cell lvl-${empty cell.levelCode ? 'none' : cell.levelCode}${cell.expired ? ' expired' : ''}${cell.expiringSoon ? ' soon' : ''}"
                                        title="<c:out value='${cellTitle}'/>">
                                        <c:if test="${not empty cell.levelCode}"><strong><c:out value="${cell.levelCode}"/></strong></c:if>
                                        <c:if test="${cell.expired}"><span class="matrix-flag">!</span></c:if>
                                        <c:if test="${not empty cell.pendingLevel}"><span class="matrix-pending" title="<c:out value="${t['report.pending']}"/>">&rarr;<c:out value="${cell.pendingLevel}"/></span></c:if>
                                    </td>
                                </c:otherwise>
                            </c:choose>
                        </c:forEach>
                        <td class="matrix-count"><c:out value="${r.qualifiedCount}"/></td>
                    </tr>
                </c:forEach>
            </tbody>
            <tfoot>
                <tr>
                    <th colspan="2"><c:out value="${t['report.qualifiedCount']}"/></th>
                    <c:forEach items="${matrix.columns}" var="col">
                        <td class="matrix-count ${col.belowMinimum ? 'below' : ''}"><c:out value="${col.qualifiedCount}"/></td>
                    </c:forEach>
                    <td></td>
                </tr>
                <tr>
                    <th colspan="2"><c:out value="${t['report.minimum']}"/></th>
                    <c:forEach items="${matrix.columns}" var="col">
                        <td class="matrix-count"><c:out value="${col.section.critical ? col.section.minQualified : '-'}"/></td>
                    </c:forEach>
                    <td></td>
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
        <span><span class="matrix-cell lvl-O"><strong>O</strong></span> = <c:out value="${t['report.legend.O']}"/></span>
        <span><span class="matrix-cell lvl-U"><strong>U</strong></span> = <c:out value="${t['report.legend.U']}"/></span>
        <span><span class="matrix-cell lvl-L"><strong>L</strong></span> = <c:out value="${t['report.legend.L']}"/></span>
        <span><span class="matrix-cell lvl-I"><strong>I</strong></span> = <c:out value="${t['report.legend.I']}"/></span>
        <span><span class="matrix-cell soon"><strong>U</strong></span> = <c:out value="${t['report.legend.soon']}"/></span>
        <span><span class="matrix-cell expired"><strong>U</strong><span class="matrix-flag">!</span></span> = <c:out value="${t['report.legend.expired']}"/></span>
        <span class="matrix-legend-pending"><span class="matrix-cell"><span class="matrix-pending">&rarr;U</span></span> = <c:out value="${t['report.legend.pending']}"/></span>
    </div>

    <footer class="record-foot">
        <c:out value="${ui:fmt2(t, 'record.printed', ui:ampm(t, printedAt), user.displayName)}"/>
    </footer>
</article>
<script src="<c:url value='/js/print-button.js'/>" defer></script>
</c:if>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
