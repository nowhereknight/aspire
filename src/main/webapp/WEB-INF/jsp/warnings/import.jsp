<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="fmt" uri="http://java.sun.com/jsp/jstl/fmt" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- HR's attendance file (owner, 2026-12-05; HR and ADMIN): one row = one attendance warning
     for the SV to serve. "Download sample CSV" for testing. Problem lines are English on purpose
     (stored in adp_import). --%>
<c:set var="pageTitle" value="${t['warning.importTitle']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<p><a class="back-link" href="<c:url value='/warnings'/>"><ic:icon name="arrow-left"/><c:out value="${t['warning.title']}"/></a></p>
<h1><ic:icon name="upload"/><c:out value="${t['warning.importTitle']}"/></h1>
<p class="lead"><c:out value="${t['warning.importIntro']}"/></p>
<ul class="hint-list">
    <li><c:out value="${ui:fmt1(t, 'warning.colId', idNames)}"/></li>
    <li><c:out value="${ui:fmt1(t, 'warning.colDate', dateNames)}"/></li>
    <li><c:out value="${ui:fmt1(t, 'warning.colType', typeNames)}"/></li>
    <li><c:out value="${ui:fmt1(t, 'warning.colText', textNames)}"/></li>
    <li><c:out value="${t['warning.importRules']}"/></li>
</ul>
<p><a class="button secondary small" href="<c:url value='/warnings/import'><c:param name='sample' value='1'/></c:url>"><ic:icon name="sheet"/><c:out value="${t['warning.sample']}"/></a></p>

<c:if test="${not empty error}">
    <p class="error" role="alert"><c:out value="${ui:msg(t, error)}"/></p>
</c:if>

<form method="post" enctype="multipart/form-data" class="form narrow" action="<c:url value='/warnings/import'/>">
    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
    <label for="file"><c:out value="${t['warning.file']}"/></label>
    <input id="file" name="file" type="file" accept=".csv,text/csv" required>
    <button type="submit" class="button"><ic:icon name="upload"/><c:out value="${t['import.upload']}"/></button>
</form>

<c:if test="${not empty result}">
    <section class="result ${result.status == 'OK' ? 'ok' : (result.status == 'PARTIAL' ? 'warn' : 'bad')}">
        <h2><c:out value="${t['import.status.'.concat(result.status)]}"/></h2>
        <p><c:out value="${ui:fmt2(t, 'adp.counts', result.rowsRead, result.skipped)}"/></p>
        <p><c:out value="${ui:fmt2(t, 'warning.importCounts', result.created, result.alreadyHad)}"/></p>
        <c:if test="${not empty result.problems}">
            <h3><c:out value="${t['import.problems']}"/></h3>
            <ul class="problems">
                <c:forEach items="${result.problems}" var="p"><li lang="en"><c:out value="${p}"/></li></c:forEach>
            </ul>
        </c:if>
        <p><a href="<c:url value='/warnings'><c:param name='status' value='TO_SERVE'/></c:url>"><c:out value="${t['warning.title']}"/> &rarr;</a></p>
    </section>
</c:if>

<h2><c:out value="${t['import.recent']}"/></h2>
<c:choose>
    <c:when test="${empty runs}"><p><c:out value="${t['import.noRuns']}"/></p></c:when>
    <c:otherwise>
        <div class="table-wrap">
        <table class="data">
            <thead><tr>
                <th><c:out value="${t['import.when']}"/></th>
                <th><c:out value="${t['import.fileName']}"/></th>
                <th><c:out value="${t['import.who']}"/></th>
                <th><c:out value="${t['common.status']}"/></th>
                <th class="num"><c:out value="${t['import.rowsOk']}"/></th>
                <th class="num"><c:out value="${t['import.rowsSkipped']}"/></th>
            </tr></thead>
            <tbody>
            <c:forEach items="${runs}" var="r">
                <tr>
                    <td><fmt:formatDate value="${r.startedAt}" pattern="yyyy-MM-dd h:mm a"/></td>
                    <td><c:out value="${r.fileName}"/></td>
                    <td><c:out value="${r.startedBy}"/></td>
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
