<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="fmt" uri="http://java.sun.com/jsp/jstl/fmt" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- ADP employee import (ADMIN): upload form, the result of this upload, recent runs
     (uploads and drop folder). Problem and note lines are English on purpose (they
     are stored in adp_import, see CLAUDE.md). --%>
<c:set var="pageTitle" value="${t['adp.title']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<h1><ic:icon name="sheet"/><c:out value="${t['adp.title']}"/></h1>
<p class="lead"><c:out value="${t['adp.intro']}"/></p>
<ul class="hint-list">
    <li><c:out value="${ui:fmt1(t, 'adp.columns', columns)}"/></li>
    <li><c:out value="${ui:fmt2(t, 'adp.shiftFromDept', deptDay, deptNight)}"/></li>
    <li><c:out value="${t['adp.rules']}"/></li>
    <li><strong><c:out value="${t['adp.privacy']}"/></strong></li>
</ul>
<p class="${folderImport ? 'notice' : 'warning'}"><c:out value="${folderImport ? t['adp.folderOn'] : t['adp.folderOff']}"/></p>

<c:if test="${not empty error}">
    <p class="error" role="alert"><c:out value="${ui:msg(t, error)}"/></p>
</c:if>

<%-- Tomcat reads the hidden csrf field of this "multipart" form for CsrfFilter
     because the servlet is marked @MultipartConfig. --%>
<form method="post" enctype="multipart/form-data" class="form narrow" action="<c:url value='/admin/import'/>">
    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
    <label for="file"><c:out value="${t['adp.file']}"/></label>
    <input id="file" name="file" type="file" accept=".csv,.xls,.xlsx,text/csv,application/vnd.ms-excel,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" required>
    <button type="submit" class="button"><ic:icon name="users"/><c:out value="${t['import.upload']}"/></button>
</form>

<c:if test="${not empty result}">
    <section class="result ${result.status == 'OK' ? 'ok' : (result.status == 'PARTIAL' ? 'warn' : 'bad')}">
        <h2><c:out value="${t['import.status.'.concat(result.status)]}"/></h2>
        <p><c:out value="${ui:fmt2(t, 'adp.counts', result.rowsRead, result.skipped)}"/></p>
        <c:if test="${result.processed}">
            <p><c:out value="${ui:fmt3(t, 'adp.changes', result.added, result.updated, result.terminated)}"/>
               <c:out value="${ui:fmt2(t, 'adp.changes2', result.rehired, result.unchanged)}"/></p>
            <p><c:out value="${ui:fmt1(t, 'adp.shiftsChanged', result.shiftsChanged)}"/></p>
        </c:if>
        <c:if test="${not empty result.problems}">
            <h3><c:out value="${t['import.problems']}"/></h3>
            <ul class="problems">
                <c:forEach items="${result.problems}" var="p">
                    <li lang="en"><c:out value="${p}"/></li>
                </c:forEach>
            </ul>
        </c:if>
        <c:if test="${not empty result.notes}">
            <h3><c:out value="${t['adp.notes']}"/></h3>
            <ul class="problems">
                <c:forEach items="${result.notes}" var="n">
                    <li lang="en"><c:out value="${n}"/></li>
                </c:forEach>
            </ul>
        </c:if>
        <p><a href="<c:url value='/admin/users'/>"><c:out value="${t['nav.users']}"/> &rarr;</a></p>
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
