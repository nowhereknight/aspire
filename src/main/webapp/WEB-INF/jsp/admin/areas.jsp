<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Areas (ADMIN): groups of lines by physical location. Part 1: the areas, each with a
     supervisor per shift (SVs of that shift only). Part 2: which area each line is in
     (a subline left on "same as the line above" follows it). Problems are flagged:
     lines in no area, areas with no supervisor (or one who left) on a shift. --%>
<c:set var="pageTitle" value="${t['nav.areas']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<h1><c:out value="${t['nav.areas']}"/></h1>
<p class="lead"><c:out value="${t['areas.intro']}"/></p>

<c:if test="${v.linesWithoutArea > 0}">
    <p class="error"><c:out value="${ui:fmt1(t, 'areas.problemLines', v.linesWithoutArea)}"/></p>
</c:if>
<c:if test="${v.missingSupervisors > 0}">
    <p class="error"><c:out value="${ui:fmt1(t, 'areas.problemSupervisors', v.missingSupervisors)}"/></p>
</c:if>

<h2><c:out value="${t['areas.areasTitle']}"/></h2>
<c:choose>
    <c:when test="${empty v.areas}">
        <p class="notice"><c:out value="${t['areas.none']}"/></p>
    </c:when>
    <c:otherwise>
        <form method="post" action="<c:url value='/admin/areas'/>" class="form">
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="action" value="areas">
            <div class="table-wrap">
            <table class="data leaders">
                <thead>
                <tr>
                    <th><c:out value="${t['areas.col.name']}"/></th>
                    <c:forEach items="${v.shifts}" var="s">
                        <th><c:out value="${ui:fmt1(t, 'areas.col.supervisor', ui:local(t, s.name))}"/></th>
                    </c:forEach>
                    <th><c:out value="${t['areas.col.lines']}"/></th>
                    <th><c:out value="${t['layout.column']}"/></th>
                    <th><c:out value="${t['common.active']}"/></th>
                </tr>
                </thead>
                <tbody>
                <c:forEach items="${v.areas}" var="av">
                    <c:set var="a" value="${av.area}"/>
                    <tr class="${a.active ? '' : 'inactive'}">
                        <td>
                            <input type="hidden" name="area" value="<c:out value='${a.areaId}'/>">
                            <label class="visually-hidden" for="name_${a.areaId}"><c:out value="${t['areas.col.name']}"/></label>
                            <input id="name_${a.areaId}" name="name_${a.areaId}" maxlength="80" required value="<c:out value='${a.name}'/>">
                        </td>
                        <c:forEach items="${v.shifts}" var="s" varStatus="st">
                            <c:set var="cur" value="${av.supervisors[st.index]}"/>
                            <td class="${a.active and (empty cur or not cur.valid) ? 'nobody' : ''}">
                                <label class="visually-hidden" for="sv_${a.areaId}_${s.code}"><c:out value="${a.name}"/> <c:out value="${s.code}"/></label>
                                <select id="sv_${a.areaId}_${s.code}" name="sv_${a.areaId}_${s.code}" ${a.active ? '' : 'disabled'}>
                                    <option value=""><c:out value="${t['areas.nobody']}"/></option>
                                    <%-- A supervisor who has left stays selected (flagged) until someone else is picked. --%>
                                    <c:if test="${not empty cur and not cur.valid}">
                                        <option value="<c:out value='${cur.employeeId}'/>" selected><c:out value="${cur.associateId}"/> &middot; <c:out value="${cur.name}"/> (<c:out value="${t['areas.left']}"/>)</option>
                                    </c:if>
                                    <c:forEach items="${v.supervisorsByShift[s.code]}" var="sv">
                                        <option value="<c:out value='${sv.employeeId}'/>" ${not empty cur and sv.employeeId == cur.employeeId ? 'selected' : ''}>
                                            <c:out value="${sv.associateId}"/> &middot; <c:out value="${sv.lastName}"/>, <c:out value="${sv.firstName}"/></option>
                                    </c:forEach>
                                </select>
                            </td>
                        </c:forEach>
                        <td><c:out value="${a.lineCount}"/></td>
                        <%-- The area's building picture (owner, 2026-12-01): own, shared, or none. --%>
                        <td class="nowrap">
                            <c:choose>
                                <c:when test="${not empty areaPictures.sharedFrom[a.areaId]}"><span class="badge blue"><c:out value="${ui:fmt1(t, 'layout.sameAs', areaPictures.sharedFrom[a.areaId])}"/></span></c:when>
                                <c:when test="${areaPictures.own.contains(a.areaId)}"><span class="badge green"><c:out value="${t['layout.uploadedYes']}"/></span></c:when>
                                <c:otherwise><span class="badge grey"><c:out value="${t['layout.uploadedNo']}"/></span></c:otherwise>
                            </c:choose>
                            <a class="button secondary small" href="<c:url value='/admin/area-map'><c:param name='area' value='${a.areaId}'/></c:url>"><c:out value="${t['layout.editLayout']}"/></a>
                        </td>
                        <td>
                            <label class="check"><input type="checkbox" name="active_${a.areaId}" value="Y" ${a.active ? 'checked' : ''}>
                                <span class="visually-hidden"><c:out value="${t['common.active']}"/></span></label>
                        </td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
            </div>
            <p class="hint"><c:out value="${t['areas.supervisorHelp']}"/></p>
            <p><button type="submit" class="button"><c:out value="${t['areas.saveAreas']}"/></button></p>
        </form>
    </c:otherwise>
</c:choose>

<form method="post" action="<c:url value='/admin/areas'/>" class="form narrow">
    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
    <input type="hidden" name="action" value="add">
    <label for="newArea"><c:out value="${t['areas.addLabel']}"/></label>
    <input id="newArea" name="name" maxlength="80" required>
    <button type="submit" class="button secondary"><c:out value="${t['areas.add']}"/></button>
</form>

<h2 id="lines"><c:out value="${t['areas.linesTitle']}"/></h2>
<p class="hint"><c:out value="${t['areas.linesHelp']}"/></p>
<c:choose>
    <c:when test="${empty v.activeAreas}">
        <p class="notice"><c:out value="${t['areas.addFirst']}"/></p>
    </c:when>
    <c:otherwise>
        <form method="post" action="<c:url value='/admin/areas'/>" class="form">
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="action" value="lines">
            <p><button type="submit" class="button"><c:out value="${t['areas.saveLines']}"/></button></p>
            <div class="table-wrap">
            <table class="data leaders">
                <thead>
                <tr>
                    <th><c:out value="${t['structure.col.name']}"/></th>
                    <th><c:out value="${t['areas.col.area']}"/></th>
                    <c:forEach items="${v.shifts}" var="s">
                        <th><c:out value="${ui:fmt1(t, 'areas.col.supervisor', ui:local(t, s.name))}"/></th>
                    </c:forEach>
                </tr>
                </thead>
                <tbody>
                <c:forEach items="${v.lines}" var="lv">
                    <tr>
                        <td class="depth-${lv.line.depth > 3 ? 3 : lv.line.depth}"><c:out value="${lv.line.name}"/></td>
                        <td class="${empty lv.area ? 'nobody' : (empty lv.ownArea ? 'inherited' : '')}">
                            <label class="visually-hidden" for="line_${lv.line.lineId}"><c:out value="${lv.line.name}"/></label>
                            <select id="line_${lv.line.lineId}" name="line_${lv.line.lineId}">
                                <option value="">
                                    <c:choose>
                                        <c:when test="${lv.line.depth == 0}"><c:out value="${t['areas.noArea']}"/></c:when>
                                        <c:when test="${empty lv.parentArea}"><c:out value="${t['areas.sameAsAboveNone']}"/></c:when>
                                        <c:otherwise><c:out value="${ui:fmt1(t, 'areas.sameAsAbove', lv.parentArea.name)}"/></c:otherwise>
                                    </c:choose>
                                </option>
                                <c:forEach items="${v.activeAreas}" var="a">
                                    <option value="<c:out value='${a.areaId}'/>" ${a.areaId == lv.ownAreaId ? 'selected' : ''}><c:out value="${a.name}"/></option>
                                </c:forEach>
                            </select>
                        </td>
                        <c:forEach items="${lv.supervisors}" var="sv">
                            <td class="${empty sv or not sv.valid ? 'nobody' : ''}">
                                <c:choose>
                                    <c:when test="${empty sv}">-</c:when>
                                    <c:otherwise><c:out value="${sv.name}"/><c:if test="${not sv.valid}"> (<c:out value="${t['areas.left']}"/>)</c:if></c:otherwise>
                                </c:choose>
                            </td>
                        </c:forEach>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
            </div>
            <p><button type="submit" class="button"><c:out value="${t['areas.saveLines']}"/></button></p>
        </form>
    </c:otherwise>
</c:choose>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
