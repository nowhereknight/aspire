<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Certifications start page (every role; CertsServlet), owner's design 2026-12-03:
     - title row: "Certifications", "Find a worker" (pop-up: ID or name, also workers with no
       certification yet, to record one) and "Approvals";
     - EVERY certification: search + Line + Level + Status (lists send themselves on change,
       js/auto-submit.js) and the blue "Filters" button (applies); Shift and "include terminated"
       under "More filters"; sortable headings; batches of 10/20/50; newest first by default
       ("Last change" = voided, else decided, else recorded; who did it in the tooltip).
       Read only; "Open" goes to the certification page (approve / void buttons there). --%>
<c:set var="pageTitle" value="${t['certs.title']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<div class="page-head">
    <h1><ic:icon name="award"/><c:out value="${t['certs.title']}"/></h1>
    <div class="page-head-actions">
        <button type="button" class="button outline" data-open-dialog="find-worker"><ic:icon name="search"/><c:out value="${t['certs.findWorker']}"/></button>
        <a class="button secondary" href="<c:url value='/certs/approvals'/>"><ic:icon name="clipboard-check"/><c:out value="${t['nav.approvals']}"/></a>
    </div>
</div>

<%-- "Find a worker" pop-up. --%>
<dialog class="popup" id="find-worker" aria-labelledby="find-worker-title">
    <h2 id="find-worker-title"><c:out value="${t['certs.findWorker']}"/></h2>
    <p class="hint"><c:out value="${t['certs.searchHint']}"/></p>
    <form method="get" action="<c:url value='/certs'/>" class="form">
        <label for="q"><c:out value="${t['users.search']}"/></label>
        <input id="q" name="q" type="search" maxlength="50" value="<c:out value='${q}'/>" required>
        <label class="check"><input type="checkbox" name="all" value="Y" ${all ? 'checked' : ''}>
            <c:out value="${t['certs.includeTerminated']}"/></label>
        <p class="button-row">
            <button type="submit" class="button"><ic:icon name="search"/><c:out value="${t['common.search']}"/></button>
            <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
        </p>
    </form>
</dialog>

<c:choose>
    <%-- A worker search: the workers found (the certifications list comes back with "Show all"). --%>
    <c:when test="${not empty q}">
        <p><a class="pill-link" href="<c:url value='/certs'/>"><ic:icon name="arrow-left"/><c:out value="${t['certs.list.showAll']}"/></a></p>
        <h2><c:out value="${ui:fmt1(t, 'certs.foundFor', q)}"/></h2>
        <c:choose>
            <c:when test="${pg.total == 0}">
                <p class="notice"><c:out value="${t['users.none']}"/></p>
            </c:when>
            <c:otherwise>
                <div class="table-wrap">
                <table class="data">
                    <thead>
                    <tr>
                        <c:forEach items="${['id', 'name', 'dept']}" var="key">
                            <th class="${key == 'status' ? 'cell-status' : ''}" aria-sort="${pg.sort == key ? (pg.ascending ? 'ascending' : 'descending') : 'none'}">
                                <a class="sort-link" href="<c:out value='${pg.sortUrl(key)}'/>"><c:out value="${t['users.col.'.concat(key)]}"/></a>
                            </th>
                        </c:forEach>
                        <th><c:out value="${t['users.col.shift']}"/></th>
                        <th><c:out value="${t['common.status']}"/></th>
                    </tr>
                    </thead>
                    <tbody>
                    <c:forEach items="${pg.rows}" var="w">
                        <tr class="${w.active ? '' : 'inactive'}">
                            <td><a href="<c:url value='/certs/worker'><c:param name='id' value='${w.employeeId}'/></c:url>"><c:out value="${w.associateId}"/></a></td>
                            <td><a href="<c:url value='/certs/worker'><c:param name='id' value='${w.employeeId}'/></c:url>"><c:out value="${w.lastName}"/>, <c:out value="${w.firstName}"/></a></td>
                            <td><c:out value="${w.department}"/></td>
                            <td><c:out value="${w.shiftCode}"/></td>
                            <td><c:out value="${t['status.'.concat(w.status)]}"/></td>
                        </tr>
                    </c:forEach>
                    </tbody>
                </table>
                </div>
                <%@ include file="/WEB-INF/jspf/pager.jspf" %>
            </c:otherwise>
        </c:choose>
    </c:when>

    <c:otherwise>
        <form method="get" action="<c:url value='/certs'/>" class="form filters cert-filters" data-auto-submit>
            <div class="filter-search">
                <label for="find"><c:out value="${t['certs.list.find']}"/></label>
                <span class="search-box"><ic:icon name="search"/><input id="find" name="find" type="search" maxlength="50" value="<c:out value='${f.text}'/>"></span>
            </div>
            <div>
                <label for="line"><c:out value="${t['versatility.line']}"/></label>
                <select id="line" name="line">
                    <option value=""><c:out value="${t['approvals.allLines']}"/></option>
                    <c:forEach items="${lines}" var="l">
                        <option value="${l.lineId}" ${l.lineId == f.lineId ? 'selected' : ''}><c:out value="${l.name}"/></option>
                    </c:forEach>
                </select>
            </div>
            <div>
                <label for="level"><c:out value="${t['certs.level']}"/></label>
                <select id="level" name="level">
                    <option value=""><c:out value="${t['approvals.allLevels']}"/></option>
                    <c:forEach items="${levels}" var="lv">
                        <option value="<c:out value='${lv.code}'/>" ${lv.code == f.levelCode ? 'selected' : ''}><c:out value="${lv.code}"/> &middot; <c:out value="${ui:local(t, lv.name)}"/></option>
                    </c:forEach>
                </select>
            </div>
            <div>
                <label for="state"><c:out value="${t['common.status']}"/></label>
                <select id="state" name="state">
                    <option value=""><c:out value="${t['certs.list.allStates']}"/></option>
                    <c:forEach items="${states}" var="st">
                        <option value="${st}" ${st == f.state ? 'selected' : ''}><c:out value="${t['certs.list.state.'.concat(st)]}"/></option>
                    </c:forEach>
                </select>
            </div>
            <button type="submit" class="button filter-button"><ic:icon name="filter"/><c:out value="${t['certs.list.filters']}"/></button>

            <%-- Less used: shift and terminated workers (open while one of them is set). --%>
            <details class="more-filters" ${not empty f.shift or f.includeTerminated ? 'open' : ''}>
                <summary><c:out value="${t['certs.list.moreFilters']}"/></summary>
                <div class="more-filters-body">
                    <div>
                        <label for="shift"><c:out value="${t['users.col.shift']}"/></label>
                        <select id="shift" name="shift">
                            <option value=""><c:out value="${t['report.allShifts']}"/></option>
                            <c:forEach items="${shifts}" var="s">
                                <option value="<c:out value='${s.code}'/>" ${s.code == f.shift ? 'selected' : ''}><c:out value="${ui:local(t, s.name)}"/></option>
                            </c:forEach>
                        </select>
                    </div>
                    <label class="check"><input type="checkbox" name="term" value="Y" ${f.includeTerminated ? 'checked' : ''}>
                        <c:out value="${t['certs.includeTerminated']}"/></label>
                </div>
            </details>
            <c:if test="${filtered}"><a class="pill-link" href="<c:url value='/certs'/>"><c:out value="${t['approvals.clear']}"/></a></c:if>
            <input type="hidden" name="size" value="${pg.size}">
        </form>

        <c:choose>
            <c:when test="${pg.total == 0}">
                <p class="notice"><c:out value="${filtered ? t['certs.list.noMatch'] : t['certs.list.none']}"/></p>
            </c:when>
            <c:otherwise>
                <div class="table-wrap">
                <table class="data cert-list">
                    <thead>
                    <tr>
                        <%-- No Expires column (owner, 2026-12-11: not needed; "Expiring soon" / "Expired" still show as the status). --%>
                        <c:forEach items="${['date', 'worker', 'line', 'level', 'status']}" var="key">
                            <th class="${key == 'status' ? 'cell-status' : ''}" aria-sort="${pg.sort == key ? (pg.ascending ? 'ascending' : 'descending') : 'none'}">
                                <a class="sort-link" href="<c:out value='${pg.sortUrl(key)}'/>"><c:out value="${t['certs.list.col.'.concat(key)]}"/></a>
                            </th>
                        </c:forEach>
                        <th><span class="sr-only"><c:out value="${t['certs.open']}"/></span></th>
                    </tr>
                    </thead>
                    <tbody>
                    <c:forEach items="${pg.rows}" var="c">
                        <%-- What happened last and when; who did it in the tooltip. --%>
                        <c:choose>
                            <c:when test="${not empty c.voidedAtText}"><c:set var="lastAt" value="${c.voidedAtText}"/><c:set var="lastBy" value="${c.voidedByName}"/></c:when>
                            <c:when test="${not empty c.decidedAtText}"><c:set var="lastAt" value="${c.decidedAtText}"/><c:set var="lastBy" value="${c.decidedByName}"/></c:when>
                            <c:otherwise><c:set var="lastAt" value="${c.assessedAtText}"/><c:set var="lastBy" value="${c.assessedByName}"/></c:otherwise>
                        </c:choose>
                        <tr class="${c.employeeStatus == 'ACTIVE' ? '' : 'inactive'}">
                            <td class="nowrap" title="<c:out value='${lastBy}'/>"><c:out value="${ui:ampm(t, lastAt)}"/></td>
                            <td>
                                <a class="cell-main" href="<c:url value='/certs/worker'><c:param name='id' value='${c.employeeId}'/></c:url>"><c:out value="${c.employeeName}"/></a>
                                <span class="cell-sub"><c:out value="${c.associateId}"/></span>
                            </td>
                            <td>
                                <span class="cell-line"><c:out value="${c.lineName}"/></span>
                                <span class="cell-sub section"><c:out value="${c.sectionName}"/><c:if test="${not empty c.sectionStations}"> (<c:out value="${c.sectionStations}"/>)</c:if></span>
                            </td>
                            <td><strong><c:out value="${c.levelCode}"/></strong> &middot; <c:out value="${ui:local(t, c.levelName)}"/></td>
                            <td class="cell-status"><%@ include file="/WEB-INF/jspf/cert-status.jspf" %></td>
                            <td class="cell-action"><a class="button secondary small" href="<c:url value='/certs/cert'><c:param name='id' value='${c.certId}'/></c:url>"><c:out value="${t['certs.open']}"/></a></td>
                        </tr>
                    </c:forEach>
                    </tbody>
                </table>
                </div>
                <%@ include file="/WEB-INF/jspf/pager.jspf" %>
            </c:otherwise>
        </c:choose>
    </c:otherwise>
</c:choose>

<script src="<c:url value='/js/open-dialog.js'/>" defer></script>
<script src="<c:url value='/js/auto-submit.js'/>" defer></script>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
