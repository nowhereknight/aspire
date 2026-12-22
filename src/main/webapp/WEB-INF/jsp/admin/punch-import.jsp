<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="fmt" uri="http://java.sun.com/jsp/jstl/fmt" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Clock-in import (ADMIN; Phase 5, owner 2026-12-01): upload the clock-in (ATD) report,
     see what it did, recent runs. Problem lines are English on purpose (stored in
     adp_import, see CLAUDE.md). --%>
<c:set var="pageTitle" value="${t['punch.title']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<h1><ic:icon name="file-clock"/><c:out value="${t['punch.title']}"/></h1>
<p class="lead"><c:out value="${t['punch.intro']}"/></p>
<ul class="hint-list">
    <li><c:out value="${ui:fmt1(t, 'punch.colId', idNames)}"/></li>
    <li><c:out value="${ui:fmt1(t, 'punch.colTime', timeNames)}"/></li>
    <li><c:out value="${ui:fmt1(t, 'punch.colDate', dateNames)}"/></li>
    <li><c:out value="${ui:fmt2(t, 'punch.window', early, late)}"/></li>
    <li><c:out value="${t['punch.rules']}"/></li>
</ul>
<p class="${folderImport ? 'notice' : 'warning'}"><c:out value="${folderImport ? t['adp.folderOn'] : t['adp.folderOff']}"/></p>

<c:if test="${not empty error}">
    <p class="error" role="alert"><c:out value="${ui:msg(t, error)}"/></p>
</c:if>

<%-- Tomcat reads the hidden csrf field of this "multipart" form because the servlet is
     marked @MultipartConfig. --%>
<form method="post" enctype="multipart/form-data" class="form narrow" action="<c:url value='/admin/punch-import'/>">
    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
    <label for="file"><c:out value="${t['punch.file']}"/></label>
    <input id="file" name="file" type="file" accept=".csv,.xls,.xlsx,text/csv,application/vnd.ms-excel,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" required>
    <button type="submit" class="button"><ic:icon name="clock"/><c:out value="${t['import.upload']}"/></button>
</form>

<c:if test="${not empty result}">
    <section class="result ${result.status == 'OK' ? 'ok' : (result.status == 'PARTIAL' ? 'warn' : 'bad')}">
        <h2><c:out value="${t['import.status.'.concat(result.status)]}"/></h2>
        <p><c:out value="${ui:fmt2(t, 'adp.counts', result.rowsRead, result.skipped)}"/></p>
        <c:if test="${result.processed}">
            <p><c:out value="${ui:fmt2(t, 'punch.saved', result.saved, result.alreadyHad)}"/></p>
            <p><c:out value="${ui:fmt2(t, 'punch.marked', result.markedPresent, result.markedAbsent)}"/></p>
            <c:if test="${not empty result.shifts}">
                <ul class="plain">
                    <c:forEach items="${result.shifts}" var="s"><li lang="en"><c:out value="${s}"/></li></c:forEach>
                </ul>
            </c:if>
        </c:if>
        <c:if test="${not empty result.problems}">
            <h3><c:out value="${t['import.problems']}"/></h3>
            <ul class="problems">
                <c:forEach items="${result.problems}" var="p">
                    <li lang="en"><c:out value="${p}"/></li>
                </c:forEach>
            </ul>
        </c:if>
        <p><a href="<c:url value='/roster'/>"><c:out value="${t['nav.roster']}"/> &rarr;</a></p>
    </section>
</c:if>

<h2><c:out value="${t['import.recent']}"/></h2>
<c:choose>
    <c:when test="${empty runs}">
        <p><c:out value="${t['import.noRuns']}"/></p>
    </c:when>
    <c:otherwise>
        <div class="table-wrap">
        <table class="data">
            <thead>
            <tr>
                <th><c:out value="${t['import.when']}"/></th>
                <th><c:out value="${t['import.fileName']}"/></th>
                <th><c:out value="${t['import.who']}"/></th>
                <th><c:out value="${t['common.status']}"/></th>
                <th class="num"><c:out value="${t['import.rowsOk']}"/></th>
                <th class="num"><c:out value="${t['import.rowsSkipped']}"/></th>
            </tr>
            </thead>
            <tbody>
            <c:forEach items="${runs}" var="r">
                <tr>
                    <td><fmt:formatDate value="${r.startedAt}" pattern="yyyy-MM-dd h:mm a"/></td>
                    <td><c:out value="${r.fileName}"/></td>
                    <td><c:out value="${empty r.startedBy ? t['import.folder'] : r.startedBy}"/></td>
                    <td><c:out value="${t['import.status.'.concat(r.status)]}"/></td>
                    <td class="num"><c:out value="${r.rowsOk}"/></td>
                    <td class="num"><c:out value="${r.rowsSkipped}"/></td>
                </tr>
            </c:forEach>
            </tbody>
        </table>
        </div>
    </c:otherwise>
</c:choose>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
