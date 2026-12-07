<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Warnings (owner, 2026-12-05): SV = people of their shift (issue and serve); HR / ADMIN = every
     warning (cancel), HR's attendance file. Filters, sortable headings, batches. --%>
<c:set var="pageTitle" value="${t['warning.title']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<div class="page-head">
    <h1><ic:icon name="file-warning"/><c:out value="${t['warning.title']}"/></h1>
    <div class="page-head-actions">
        <c:if test="${canImport}">
            <a class="button secondary" href="<c:url value='/warnings/import'/>"><ic:icon name="upload"/><c:out value="${t['warning.import']}"/></a>
        </c:if>
        <c:if test="${canIssue}">
            <a class="button" href="<c:url value='/warnings/new'/>">+ <c:out value="${t['warning.issue']}"/></a>
        </c:if>
    </div>
</div>
<p class="lead"><c:out value="${t['warning.intro']}"/></p>
<c:if test="${toServe > 0}">
    <p class="notice warn"><ic:icon name="triangle-alert"/><c:out value="${ui:fmt1(t, 'warning.toServeCount', toServe)}"/></p>
</c:if>

<section class="line-card">
    <c:if test="${allCount > 0}">
        <form method="get" action="<c:url value='/warnings'/>" class="form filters approvals-filters" data-auto-submit>
            <div>
                <label for="f-q"><c:out value="${t['common.search']}"/></label>
                <input id="f-q" name="q" type="search" value="<c:out value='${fq}'/>" placeholder="<c:out value="${t['warning.searchHint']}"/>">
            </div>
            <div>
                <label for="f-kind"><c:out value="${t['warning.kind']}"/></label>
                <select id="f-kind" name="kind">
                    <option value=""><c:out value="${t['warning.allKinds']}"/></option>
                    <c:forEach items="${kinds}" var="k">
                        <option value="${k}" ${k == fkind ? 'selected' : ''}><c:out value="${t['warning.kind.'.concat(k)]}"/></option>
                    </c:forEach>
                </select>
            </div>
            <div>
                <label for="f-status"><c:out value="${t['common.status']}"/></label>
                <select id="f-status" name="status">
                    <option value=""><c:out value="${t['warning.allStatuses']}"/></option>
                    <c:forEach items="${statuses}" var="s">
                        <option value="${s}" ${s == fstatus ? 'selected' : ''}><c:out value="${t['warning.status.'.concat(s)]}"/></option>
                    </c:forEach>
                </select>
            </div>
            <input type="hidden" name="sort" value="<c:out value='${pg.sort}'/>">
            <input type="hidden" name="dir" value="${pg.ascending ? 'asc' : 'desc'}">
            <input type="hidden" name="size" value="${pg.size}">
            <button type="submit" class="button"><c:out value="${t['structure.apply']}"/></button>
            <c:if test="${not empty fq or not empty fkind or not empty fstatus}">
                <a class="button secondary" href="<c:url value='/warnings'/>"><c:out value="${t['approvals.clear']}"/></a>
            </c:if>
        </form>
        <script src="<c:url value='/js/auto-submit.js'/>" defer></script>
    </c:if>
    <c:choose>
        <c:when test="${allCount == 0}"><p class="hint"><c:out value="${t['warning.none']}"/></p></c:when>
        <c:when test="${empty pg.rows}"><p class="hint"><c:out value="${t['approvals.noMatch']}"/></p></c:when>
        <c:otherwise>
            <table class="data">
                <thead><tr>
                    <c:forEach items="${['employee:warning.employee', 'date:warning.incidentDate', 'kind:warning.kind', 'level:warning.level', 'status:common.status']}" var="col">
                        <c:set var="key" value="${fn:substringBefore(col, ':')}"/>
                        <th aria-sort="${pg.sort == key ? (pg.ascending ? 'ascending' : 'descending') : 'none'}">
                            <a class="sort-link" href="<c:out value='${pg.sortUrl(key)}'/>"><c:out value="${t[fn:substringAfter(col, ':')]}"/></a>
                        </th>
                    </c:forEach>
                    <th><c:out value="${t['warning.reason']}"/></th>
                    <th></th>
                </tr></thead>
                <tbody>
                <c:forEach items="${pg.rows}" var="w">
                    <tr>
                        <td><c:out value="${w.name}"/> <span class="hint inline"><c:out value="${w.associateId}"/></span></td>
                        <td><c:out value="${w.incidentDateText}"/></td>
                        <td><c:out value="${t['warning.kind.'.concat(w.kind)]}"/><c:if test="${w.fromHr}"><br><span class="hint inline"><c:out value="${t['warning.fromHr']}"/></span></c:if></td>
                        <td><span class="badge warning-level ${fn:toLowerCase(w.levelCode)}"><c:out value="${t['warning.level.'.concat(w.levelCode)]}"/></span></td>
                        <td>
                            <span class="badge ${w.toServe ? 'pending-approval' : w.served ? 'green' : 'grey'}"><c:out value="${t['warning.status.'.concat(w.status)]}"/></span>
                            <c:if test="${w.toServe and w.daysWaiting > 0}"><br><span class="hint inline"><c:out value="${ui:fmt1(t, 'warning.waitingDays', w.daysWaiting)}"/></span></c:if>
                        </td>
                        <td class="warning-reason-cell"><c:out value="${fn:length(w.reason) > 90 ? fn:substring(w.reason, 0, 90).concat('…') : w.reason}"/></td>
                        <td><a class="button ${w.canServe ? '' : 'secondary'} small" href="<c:url value='/warnings/warning'><c:param name='id' value='${w.warningId}'/></c:url>"><c:out value="${w.canServe ? t['warning.serve'] : t['warning.open']}"/></a></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
            <%@ include file="/WEB-INF/jspf/pager.jspf" %>
        </c:otherwise>
    </c:choose>
</section>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
