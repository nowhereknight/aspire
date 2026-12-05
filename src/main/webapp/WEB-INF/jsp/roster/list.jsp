<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Daily rosters: pick date + shift, then a line. TL/SV see the lines they lead on
     that shift; ADMIN and Quality see all main lines.
     Layout (owner, 2026-12-03): the whole screen width, no page scrolling on a big enough
     screen; lines on the left (search box, sort by a column heading), the area pictures
     on the right, one at a time (tabs to move between plant layouts, zoom). --%>
<c:set var="pageTitle" value="${t['nav.roster']}"/>
<c:set var="bodyClass" value="fit-screen wide"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<div class="board-head">
    <h1><c:out value="${t['nav.roster']}"/></h1>
    <%-- Date and shift: the list reloads as soon as one is changed (js/auto-submit.js);
         the button stays for keyboards and when scripts are off. --%>
    <form method="get" action="<c:url value='/roster'/>" class="board-filters" data-auto-submit>
        <label class="visually-hidden" for="date"><c:out value="${t['roster.date']}"/></label>
        <input id="date" name="date" type="date" value="<c:out value='${date}'/>" required>
        <label class="visually-hidden" for="shift"><c:out value="${t['users.col.shift']}"/></label>
        <select id="shift" name="shift">
            <c:forEach items="${shifts}" var="s">
                <option value="<c:out value='${s.code}'/>" ${s.code == shift ? 'selected' : ''}><c:out value="${ui:local(t, s.name)}"/></option>
            </c:forEach>
        </select>
        <button type="submit" class="button secondary small"><c:out value="${t['structure.apply']}"/></button>
    </form>
    <%-- When the rosters shown are due: only for the shift running now. --%>
    <c:if test="${not empty moment.shift and moment.shiftCode == shift and moment.workDateText == date}">
        <span class="board-due"><c:out value="${ui:fmt1(t, 'time.confirmBy', ui:ampm(t, moment.confirmByText))}"/></span>
    </c:if>
    <%-- Clock-ins (Phase 5): people clocked in but on no roster (GREY flag). --%>
    <div class="board-clockins"><%@ include file="/WEB-INF/jspf/clock-ins.jspf" %></div>
</div>

<div class="board${empty areaLayouts ? '' : ' with-map'}">
    <section class="board-list">
        <c:choose>
            <c:when test="${empty rows}">
                <p class="notice"><c:out value="${t['roster.noLines']}"/></p>
            </c:when>
            <c:otherwise>
                <label class="visually-hidden" for="line-search"><c:out value="${t['roster.searchLines']}"/></label>
                <div class="board-search"><ic:icon name="search"/>
                    <input id="line-search" type="search" autocomplete="off"
                           placeholder="<c:out value="${t['roster.searchLines']}"/>" data-table-filter="roster-lines"></div>
                <div class="board-table">
                <table class="data" id="roster-lines" data-sortable>
                    <thead>
                    <tr>
                        <th aria-sort="ascending"><button type="button" class="sort-button" data-sort-col="0"><c:out value="${t['structure.col.name']}"/></button></th>
                        <th><button type="button" class="sort-button" data-sort-col="1"><c:out value="${t['common.status']}"/></button></th>
                        <th class="num"><button type="button" class="sort-button" data-sort-col="2" data-sort-num><c:out value="${t['roster.people']}"/></button></th>
                        <th></th>
                    </tr>
                    </thead>
                    <tbody>
                    <c:forEach items="${rows}" var="r">
                        <tr>
                            <td data-sort-value="<c:out value='${r.line.name}'/>"><c:out value="${r.line.name}"/>
                                <%-- Shared crew (Phase 7): the other lines on this roster. --%>
                                <c:if test="${not empty r.crewNames}"><br><span class="hint inline"><c:out value="${ui:fmt1(t, 'roster.crewAlso', r.crewNames)}"/></span></c:if></td>
                            <td>
                                <c:set var="rs" value="${r}"/>
                                <%@ include file="/WEB-INF/jspf/roster-status.jspf" %>
                            </td>
                            <td class="num" data-sort-value="${r.headcount}"><c:out value="${r.headcount}"/></td>
                            <td><a class="button ${r.canEdit ? '' : 'secondary'} small" href="<c:url value='/roster/line'><c:param name='line' value='${r.line.lineId}'/><c:param name='date' value='${date}'/><c:param name='shift' value='${shift}'/></c:url>"><c:out value="${t['certs.open']}"/></a></td>
                        </tr>
                    </c:forEach>
                    </tbody>
                </table>
                <p class="hint" data-filter-empty hidden><c:out value="${t['roster.searchNone']}"/></p>
                </div>
                <script src="<c:url value='/js/table-tools.js'/>" defer></script>
            </c:otherwise>
        </c:choose>
    </section>

    <%-- Area pictures (owner, 2026-12-01): my areas first, the area's lines lit and the
         other area's lines (same building) greyed out. Pointing at a line (or tapping it on
         a tablet) shows its roster status for the date and shift above, with "Open roster". --%>
    <c:if test="${not empty areaLayouts}">
        <c:set var="layEdit" value="${false}"/>
        <c:set var="layDate" value="${date}"/>
        <c:set var="layShift" value="${shift}"/>
        <c:set var="layStatus" value="${lineStatus}"/>
        <c:set var="panelLayouts" value="${areaLayouts}"/>
        <c:set var="panelNote" value=""/>
        <%@ include file="/WEB-INF/jspf/layout-panel.jspf" %>
    </c:if>
</div>
<script src="<c:url value='/js/auto-submit.js'/>" defer></script>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
