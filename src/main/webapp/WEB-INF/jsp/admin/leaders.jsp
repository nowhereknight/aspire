<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Management matrix (ADMIN): lines and sublines x shifts. Each cell = the line's own
     team leader on that shift (TLs of that shift only). A subline left on "same as main
     line" follows its main line's TL; a different TL makes the subline theirs. One Save
     for the whole matrix (only changed cells are saved). --%>
<c:set var="pageTitle" value="${t['nav.leaders']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<h1><c:out value="${t['nav.leaders']}"/></h1>
<p class="lead"><c:out value="${t['leaders.intro']}"/></p>

<%-- Area and model filters (owner, 2026-12-04; same rules as the structure screen). Saving
     changes only the lines shown; the others keep their leaders. --%>
<form method="get" action="<c:url value='/admin/leaders'/>" class="form filters" data-auto-submit>
    <div>
        <label for="area"><c:out value="${t['structure.area']}"/></label>
        <select id="area" name="area">
            <option value=""><c:out value="${t['structure.all']}"/></option>
            <c:forEach items="${m.areas}" var="a">
                <option value="${a.areaId}" ${a.areaId == areaId ? 'selected' : ''}><c:out value="${a.name}"/></option>
            </c:forEach>
            <option value="0" ${areaId == 0 ? 'selected' : ''}><c:out value="${t['structure.noArea']}"/></option>
        </select>
    </div>
    <div>
        <label for="model"><c:out value="${t['structure.model']}"/></label>
        <select id="model" name="model">
            <option value=""><c:out value="${t['structure.all']}"/></option>
            <c:forEach items="${m.models}" var="md">
                <option value="<c:out value='${md}'/>" ${fn:toLowerCase(md) == fn:toLowerCase(model) ? 'selected' : ''}><c:out value="${md}"/></option>
            </c:forEach>
        </select>
    </div>
    <noscript><button type="submit" class="button secondary"><c:out value="${t['structure.apply']}"/></button></noscript>
</form>
<c:if test="${empty m.rows}"><p class="notice"><c:out value="${t['leaders.noneMatch']}"/></p></c:if>

<form method="post" action="<c:url value='/admin/leaders'/>" class="form">
    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
    <input type="hidden" name="area" value="<c:out value='${areaId}'/>">
    <input type="hidden" name="model" value="<c:out value='${model}'/>">
    <p><button type="submit" class="button"><c:out value="${t['leaders.save']}"/></button></p>
    <div class="table-wrap">
    <table class="data leaders">
        <thead>
        <tr>
            <th><c:out value="${t['structure.col.name']}"/></th>
            <c:forEach items="${m.shifts}" var="s">
                <th><c:out value="${ui:local(t, s.name)}"/></th>
            </c:forEach>
        </tr>
        </thead>
        <tbody>
        <c:forEach items="${m.rows}" var="r">
            <tr>
                <td class="depth-${r.line.depth > 3 ? 3 : r.line.depth}"><c:out value="${r.line.name}"/></td>
                <c:forEach items="${r.cells}" var="cell">
                    <td class="${empty cell.effective ? 'nobody' : (empty cell.own ? 'inherited' : '')}">
                        <label class="visually-hidden" for="lead_${r.line.lineId}_${cell.shift}"><c:out value="${r.line.name}"/> ${cell.shift}</label>
                        <select id="lead_${r.line.lineId}_${cell.shift}" name="lead_${r.line.lineId}_${cell.shift}">
                            <option value="">
                                <c:choose>
                                    <c:when test="${r.line.depth == 0}"><c:out value="${t['leaders.nobody']}"/></c:when>
                                    <c:when test="${empty cell.fromParent}"><c:out value="${t['leaders.sameAsMainNobody']}"/></c:when>
                                    <c:otherwise><c:out value="${ui:fmt1(t, 'leaders.sameAsMain', cell.fromParent.name)}"/></c:otherwise>
                                </c:choose>
                            </option>
                            <%-- A TL who has left still shows while they hold the line, so ADMIN sees it. --%>
                            <c:if test="${not empty cell.own and not cell.own.active}">
                                <option value="<c:out value='${cell.own.employeeId}'/>" selected><c:out value="${cell.own.associateId}"/> &middot; <c:out value="${cell.own.name}"/> (<c:out value="${t['status.TERMINATED']}"/>)</option>
                            </c:if>
                            <c:forEach items="${m.leadersByShift[cell.shift]}" var="tl">
                                <option value="<c:out value='${tl.employeeId}'/>" ${tl.employeeId == cell.ownId ? 'selected' : ''}>
                                    <c:out value="${tl.associateId}"/> &middot; <c:out value="${tl.lastName}"/>, <c:out value="${tl.firstName}"/></option>
                            </c:forEach>
                        </select>
                        <%-- The supervisor comes from the line's area (Areas screen). --%>
                        <c:if test="${not empty cell.supervisor}">
                            <span class="hint"><c:out value="${ui:fmt1(t, 'leaders.sv', cell.supervisor.name)}"/></span>
                        </c:if>
                    </td>
                </c:forEach>
            </tr>
        </c:forEach>
        </tbody>
    </table>
    </div>
    <p><button type="submit" class="button"><c:out value="${t['leaders.save']}"/></button></p>
</form>

<script src="<c:url value='/js/auto-submit.js'/>" defer></script>
<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
