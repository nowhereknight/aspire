<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Management matrix (ADMIN): lines and sublines x shifts. Each cell = the line's own
     team leader on that shift (TLs of that shift only). A subline left on "Follow parent
     line" follows its main line's TL; a different TL makes the subline theirs. One Save
     for the whole matrix (only changed cells are saved).
     Owner's picture (2026-12-07): one white card; search (no reload, js/row-filter.js) + area +
     model lists (these reload); sun / moon headings; each main line and its sublines boxed
     together; main line empty = amber "Unassigned" with a person icon; subline empty = "Follow
     parent line" with a link icon and "Current leader: ..."; a subline with its own TL = blue
     "Assigned directly"; "Supervisor: ..." under each (from the line's area). --%>
<c:set var="pageTitle" value="${t['nav.leaders']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<h1><ic:icon name="user-check"/><c:out value="${t['nav.leaders']}"/></h1>
<p class="lead"><c:out value="${t['leaders.intro']}"/></p>

<section class="area-card leaders-card">
    <%-- Area and model filters (owner, 2026-12-04; same rules as the structure screen). Saving
         changes only the lines shown; the others keep their leaders. --%>
    <form method="get" action="<c:url value='/admin/leaders'/>" class="area-filters" data-auto-submit data-row-filters data-for="leaders-table">
        <label class="search-box"><ic:icon name="search"/>
            <span class="visually-hidden"><c:out value="${t['areas.searchLines']}"/></span>
            <input type="search" data-row-search placeholder="<c:out value="${t['areas.searchLines']}"/>"></label>
        <label class="visually-hidden" for="area"><c:out value="${t['structure.area']}"/></label>
        <select id="area" name="area">
            <option value=""><c:out value="${t['areas.allAreas']}"/></option>
            <c:forEach items="${m.areas}" var="a">
                <option value="${a.areaId}" ${a.areaId == areaId ? 'selected' : ''}><c:out value="${a.name}"/></option>
            </c:forEach>
            <option value="0" ${areaId == 0 ? 'selected' : ''}><c:out value="${t['structure.noArea']}"/></option>
        </select>
        <label class="visually-hidden" for="model"><c:out value="${t['structure.model']}"/></label>
        <select id="model" name="model">
            <option value=""><c:out value="${t['leaders.allModels']}"/></option>
            <c:forEach items="${m.models}" var="md">
                <option value="<c:out value='${md}'/>" ${fn:toLowerCase(md) == fn:toLowerCase(model) ? 'selected' : ''}><c:out value="${md}"/></option>
            </c:forEach>
        </select>
        <noscript><button type="submit" class="button secondary"><c:out value="${t['structure.apply']}"/></button></noscript>
    </form>
    <c:if test="${empty m.rows}"><p class="notice"><c:out value="${t['leaders.noneMatch']}"/></p></c:if>

    <form method="post" action="<c:url value='/admin/leaders'/>">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <input type="hidden" name="area" value="<c:out value='${areaId}'/>">
        <input type="hidden" name="model" value="<c:out value='${model}'/>">
        <div class="table-wrap">
        <table class="data leaders-table" id="leaders-table">
            <thead>
            <tr>
                <th><c:out value="${t['structure.col.name']}"/></th>
                <c:forEach items="${m.shifts}" var="s">
                    <th><span class="th-icon"><ic:icon name="${night[s.code] ? 'moon' : 'sun'}"/><c:out value="${ui:local(t, s.name)}"/></span></th>
                </c:forEach>
            </tr>
            </thead>
            <%-- One tbody per main line and its sublines (boxed together). --%>
            <c:forEach items="${m.rows}" var="r" varStatus="st">
                <c:set var="sub" value="${r.line.depth > 0}"/>
                <c:if test="${st.first or not sub}">
                    <c:if test="${not st.first}"><c:out value="</tbody>" escapeXml="false"/></c:if>
                    <c:out value="<tbody class=\"lead-group\" data-row-group>" escapeXml="false"/>
                    <tr class="lead-gap" aria-hidden="true"><td colspan="${fn:length(m.shifts) + 1}"></td></tr>
                    <c:set var="groupName" value="${r.line.name}"/>
                </c:if>
                <tr data-row-text="<c:out value="${fn:toLowerCase(sub ? groupName.concat(' ').concat(r.line.name) : r.line.name)}"/>">
                    <td class="${sub ? 'area-subline' : 'area-mainline'} sub-depth-${r.line.depth > 3 ? 3 : r.line.depth}">
                        <c:choose>
                            <c:when test="${sub}">
                                <div class="lead-sub"><span class="sub-mark" aria-hidden="true">&#x2514;</span>
                                    <div><strong><c:out value="${r.line.name}"/></strong>
                                        <span class="hint"><c:out value="${ui:fmt1(t, 'leaders.sublineOf', r.line.parentName)}"/></span></div></div>
                            </c:when>
                            <c:otherwise><c:out value="${r.line.name}"/></c:otherwise>
                        </c:choose>
                    </td>
                    <c:forEach items="${r.cells}" var="cell">
                        <td>
                            <span class="pick-wrap ${sub ? 'follow' : 'warn'} ${empty cell.own ? 'empty' : ''}">
                                <span class="pick-icon"><ic:icon name="${sub ? 'link' : 'user'}"/></span>
                                <select id="lead_${r.line.lineId}_${cell.shift}" name="lead_${r.line.lineId}_${cell.shift}"
                                        aria-label="<c:out value="${r.line.name}"/>, <c:out value="${cell.shift}"/>">
                                    <option value=""><c:out value="${sub ? t['leaders.followParent'] : t['areas.unassigned']}"/></option>
                                    <%-- A TL who has left still shows while they hold the line, so ADMIN sees it. --%>
                                    <c:if test="${not empty cell.own and not cell.own.active}">
                                        <option value="<c:out value='${cell.own.employeeId}'/>" selected><c:out value="${cell.own.name}"/> (<c:out value="${t['status.TERMINATED']}"/>)</option>
                                    </c:if>
                                    <c:forEach items="${m.leadersByShift[cell.shift]}" var="tl">
                                        <option value="<c:out value='${tl.employeeId}'/>" ${tl.employeeId == cell.ownId ? 'selected' : ''}>
                                            <c:out value="${tl.lastName}"/>, <c:out value="${tl.firstName}"/></option>
                                    </c:forEach>
                                </select>
                            </span>
                            <c:choose>
                                <%-- Subline following its line: who that is. --%>
                                <c:when test="${sub and empty cell.own}">
                                    <span class="lead-note"><c:out value="${t['leaders.currentLeader']}"/>
                                        <c:choose>
                                            <c:when test="${empty cell.fromParent}"><strong class="amber-text"><c:out value="${t['areas.unassigned']}"/></strong></c:when>
                                            <c:otherwise><c:out value="${cell.fromParent.name}"/></c:otherwise>
                                        </c:choose></span>
                                </c:when>
                                <c:otherwise>
                                    <c:if test="${sub}"><span class="badge blue lead-direct"><c:out value="${t['leaders.assignedDirectly']}"/></span></c:if>
                                    <%-- The supervisor comes from the line's area (Areas screen). --%>
                                    <span class="lead-note"><c:out value="${t['leaders.svLabel']}"/>
                                        <c:choose>
                                            <c:when test="${empty cell.supervisor}"><strong class="amber-text"><c:out value="${t['areas.unassigned']}"/></strong></c:when>
                                            <c:otherwise><c:out value="${cell.supervisor.name}"/><c:if test="${not cell.supervisor.valid}"> <span class="tag-amber"><c:out value="${t['areas.needsReassignment']}"/></span></c:if></c:otherwise>
                                        </c:choose></span>
                                </c:otherwise>
                            </c:choose>
                        </td>
                    </c:forEach>
                </tr>
            </c:forEach>
            <c:if test="${not empty m.rows}"><c:out value="</tbody>" escapeXml="false"/></c:if>
        </table>
        </div>
        <p class="area-no-match" data-row-none hidden><c:out value="${t['areas.noMatch']}"/></p>
        <div class="area-card-foot end">
            <button type="submit" class="button"><c:out value="${t['leaders.save']}"/></button>
        </div>
    </form>
</section>

<script src="<c:url value='/js/auto-submit.js'/>" defer></script>
<script src="<c:url value='/js/row-filter.js'/>" defer></script>
<script src="<c:url value='/js/pick-state.js'/>" defer></script>
<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
