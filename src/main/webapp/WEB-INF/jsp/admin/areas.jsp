<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Areas (ADMIN): groups of lines by physical location. Part 1: the areas, each with a
     supervisor per shift (SVs of that shift only). Part 2: which area each line is in
     (a subline left on "inherits" follows the line above). Problems are flagged:
     lines in no area, areas with no supervisor (or one who left) on a shift.
     Owner's pictures (2026-12-07): amber banners at the top; white cards "Areas and supervisors"
     (sun / moon headings, amber box = nobody or a supervisor who left, "No longer active" under it,
     Layout = Uploaded pill / Not uploaded + "Edit layout" link), "Add area" (one row), and "Lines in
     each area" (search + area filter in js/area-lines.js, main lines bold, sublines "└", "Inherits X",
     "Unassigned" / "Needs reassignment" tags, info footer + Save lines). --%>
<c:set var="pageTitle" value="${t['nav.areas']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<h1><ic:icon name="layout-grid"/><c:out value="${t['nav.areas']}"/></h1>
<p class="lead"><c:out value="${t['areas.intro']}"/></p>

<c:if test="${v.missingSupervisors > 0}">
    <div class="area-banner"><ic:icon name="shield-alert"/><strong><c:out value="${ui:fmt1(t, 'areas.problemSupervisors', v.missingSupervisors)}"/></strong></div>
</c:if>
<c:if test="${v.linesWithoutArea > 0}">
    <div class="area-banner"><ic:icon name="shield-alert"/><strong><c:out value="${ui:fmt1(t, 'areas.problemLines', v.linesWithoutArea)}"/></strong></div>
</c:if>

<section class="area-card">
    <h2><c:out value="${t['areas.areasTitle']}"/></h2>
    <c:choose>
        <c:when test="${empty v.areas}">
            <p class="notice"><c:out value="${t['areas.none']}"/></p>
        </c:when>
        <c:otherwise>
            <form method="post" action="<c:url value='/admin/areas'/>">
                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                <input type="hidden" name="action" value="areas">
                <div class="table-wrap">
                <table class="data area-table">
                    <thead>
                    <tr>
                        <th><c:out value="${t['areas.col.name']}"/></th>
                        <c:forEach items="${v.shifts}" var="s">
                            <th><span class="th-icon"><ic:icon name="${v.night[s.code] ? 'moon' : 'sun'}"/><c:out value="${ui:fmt1(t, 'areas.col.supervisor', ui:local(t, s.name))}"/></span></th>
                        </c:forEach>
                        <th class="center"><c:out value="${t['areas.col.lines']}"/></th>
                        <th><c:out value="${t['layout.column']}"/></th>
                        <th class="center"><c:out value="${t['common.active']}"/></th>
                    </tr>
                    </thead>
                    <tbody>
                    <c:forEach items="${v.areas}" var="av">
                        <c:set var="a" value="${av.area}"/>
                        <tr class="${a.active ? '' : 'inactive'}">
                            <td>
                                <input type="hidden" name="area" value="<c:out value='${a.areaId}'/>">
                                <input id="name_${a.areaId}" name="name_${a.areaId}" maxlength="80" required value="<c:out value='${a.name}'/>"
                                       aria-label="<c:out value="${t['areas.col.name']}"/>">
                            </td>
                            <c:forEach items="${v.shifts}" var="s" varStatus="st">
                                <c:set var="cur" value="${av.supervisors[st.index]}"/>
                                <c:set var="svProblem" value="${a.active and (empty cur or not cur.valid)}"/>
                                <td>
                                    <select id="sv_${a.areaId}_${s.code}" name="sv_${a.areaId}_${s.code}" class="${svProblem ? 'needs-sv' : ''}" ${a.active ? '' : 'disabled'}
                                            aria-label="<c:out value="${a.name}"/>, <c:out value="${ui:local(t, s.name)}"/>">
                                        <option value=""><c:out value="${t['areas.unassigned']}"/></option>
                                        <%-- A supervisor who has left stays selected (flagged) until someone else is picked. --%>
                                        <c:if test="${not empty cur and not cur.valid}">
                                            <option value="<c:out value='${cur.employeeId}'/>" selected><c:out value="${cur.name}"/></option>
                                        </c:if>
                                        <c:forEach items="${v.supervisorsByShift[s.code]}" var="sv">
                                            <option value="<c:out value='${sv.employeeId}'/>" ${not empty cur and sv.employeeId == cur.employeeId ? 'selected' : ''}>
                                                <c:out value="${sv.lastName}"/>, <c:out value="${sv.firstName}"/></option>
                                        </c:forEach>
                                    </select>
                                    <c:if test="${not empty cur and not cur.valid}">
                                        <span class="sv-left" title="<c:out value="${t['areas.left']}"/>"><c:out value="${t['areas.noLongerActive']}"/></span>
                                    </c:if>
                                </td>
                            </c:forEach>
                            <td class="center"><c:out value="${a.lineCount}"/></td>
                            <%-- The area's building picture (owner, 2026-12-01): own, shared, or none. --%>
                            <td class="area-layout">
                                <c:choose>
                                    <c:when test="${not empty areaPictures.sharedFrom[a.areaId]}"><span class="badge blue"><c:out value="${ui:fmt1(t, 'layout.sameAs', areaPictures.sharedFrom[a.areaId])}"/></span></c:when>
                                    <c:when test="${areaPictures.own.contains(a.areaId)}"><span class="badge green"><c:out value="${t['layout.uploadedYes']}"/></span></c:when>
                                    <c:otherwise><span class="area-no-layout"><c:out value="${t['layout.uploadedNo']}"/></span></c:otherwise>
                                </c:choose>
                                <a href="<c:url value='/admin/area-map'><c:param name='area' value='${a.areaId}'/></c:url>"><c:out value="${t['layout.editLayout']}"/></a>
                            </td>
                            <td class="center">
                                <input type="checkbox" class="big-check" name="active_${a.areaId}" value="Y" ${a.active ? 'checked' : ''} aria-label="<c:out value="${t['common.active']}"/>">
                            </td>
                        </tr>
                    </c:forEach>
                    </tbody>
                </table>
                </div>
                <div class="area-card-foot">
                    <p class="hint"><c:out value="${t['areas.supervisorHelp']}"/></p>
                    <button type="submit" class="button"><c:out value="${t['areas.saveAreas']}"/></button>
                </div>
            </form>
        </c:otherwise>
    </c:choose>
</section>

<section class="area-card">
    <h2><c:out value="${t['areas.add']}"/></h2>
    <form method="post" action="<c:url value='/admin/areas'/>" class="area-add">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <input type="hidden" name="action" value="add">
        <label for="newArea"><c:out value="${t['areas.addLabel']}"/></label>
        <input id="newArea" name="name" maxlength="80" required>
        <button type="submit" class="button outline"><c:out value="${t['areas.add']}"/></button>
    </form>
</section>

<section class="area-card" id="lines">
    <div class="area-lines-head">
        <ic:icon name="factory"/>
        <div>
            <h2><c:out value="${t['areas.linesTitle']}"/></h2>
            <p class="hint"><c:out value="${t['areas.linesHelp']}"/></p>
        </div>
    </div>
    <c:choose>
        <c:when test="${empty v.activeAreas}">
            <p class="notice"><c:out value="${t['areas.addFirst']}"/></p>
        </c:when>
        <c:otherwise>
            <div class="area-filters" data-area-filters>
                <label class="search-box"><ic:icon name="search"/>
                    <span class="visually-hidden"><c:out value="${t['areas.searchLines']}"/></span>
                    <input type="search" data-area-search placeholder="<c:out value="${t['areas.searchLines']}"/>"></label>
                <label class="visually-hidden" for="area-filter"><c:out value="${t['areas.col.area']}"/></label>
                <select id="area-filter" data-area-filter>
                    <option value=""><c:out value="${t['areas.allAreas']}"/></option>
                    <c:forEach items="${v.activeAreas}" var="a"><option value="${a.areaId}"><c:out value="${a.name}"/></option></c:forEach>
                    <option value="0"><c:out value="${t['areas.noArea']}"/></option>
                </select>
            </div>
            <form method="post" action="<c:url value='/admin/areas'/>">
                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                <input type="hidden" name="action" value="lines">
                <div class="table-wrap">
                <table class="data area-lines-table">
                    <thead>
                    <tr>
                        <th><c:out value="${t['structure.col.name']}"/></th>
                        <th><c:out value="${t['areas.col.area']}"/></th>
                        <c:forEach items="${v.shifts}" var="s">
                            <th><span class="th-icon"><ic:icon name="${v.night[s.code] ? 'moon' : 'sun'}"/><c:out value="${ui:fmt1(t, 'areas.col.supervisor', ui:local(t, s.name))}"/></span></th>
                        </c:forEach>
                    </tr>
                    </thead>
                    <tbody>
                    <c:forEach items="${v.lines}" var="lv">
                        <c:set var="sub" value="${lv.line.depth > 0}"/>
                        <tr data-line-name="<c:out value="${fn:toLowerCase(lv.line.name)}"/>" data-line-area="${empty lv.area ? 0 : lv.area.areaId}">
                            <td class="${sub ? 'area-subline' : 'area-mainline'} sub-depth-${lv.line.depth > 3 ? 3 : lv.line.depth}">
                                <c:if test="${sub}"><span class="sub-mark" aria-hidden="true">&#x2514;</span></c:if><c:out value="${lv.line.name}"/></td>
                            <td>
                                <select id="line_${lv.line.lineId}" name="line_${lv.line.lineId}" class="${sub and empty lv.ownArea ? 'inherited' : ''}${empty lv.area ? ' needs-sv' : ''}"
                                        aria-label="<c:out value="${lv.line.name}"/>">
                                    <option value="">
                                        <c:choose>
                                            <c:when test="${not sub}"><c:out value="${t['areas.noArea']}"/></c:when>
                                            <c:when test="${empty lv.parentArea}"><c:out value="${t['areas.inheritsNone']}"/></c:when>
                                            <c:otherwise><c:out value="${ui:fmt1(t, 'areas.inherits', lv.parentArea.name)}"/></c:otherwise>
                                        </c:choose>
                                    </option>
                                    <c:forEach items="${v.activeAreas}" var="a">
                                        <option value="<c:out value='${a.areaId}'/>" ${a.areaId == lv.ownAreaId ? 'selected' : ''}><c:out value="${a.name}"/></option>
                                    </c:forEach>
                                </select>
                            </td>
                            <c:forEach items="${lv.supervisors}" var="sv">
                                <td>
                                    <c:choose>
                                        <c:when test="${empty sv}"><span class="tag-amber"><c:out value="${t['areas.unassigned']}"/></span></c:when>
                                        <c:otherwise><c:out value="${sv.name}"/><c:if test="${not sv.valid}"> <span class="tag-amber" title="<c:out value="${t['areas.left']}"/>"><c:out value="${t['areas.needsReassignment']}"/></span></c:if></c:otherwise>
                                    </c:choose>
                                </td>
                            </c:forEach>
                        </tr>
                    </c:forEach>
                    </tbody>
                </table>
                </div>
                <p class="area-no-match" data-area-none hidden><c:out value="${t['areas.noMatch']}"/></p>
                <div class="area-card-foot">
                    <p class="hint"><ic:icon name="info"/><c:out value="${t['areas.svFromAreas']}"/></p>
                    <button type="submit" class="button"><c:out value="${t['areas.saveLines']}"/></button>
                </div>
            </form>
        </c:otherwise>
    </c:choose>
</section>
<script src="<c:url value='/js/area-lines.js'/>" defer></script>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
