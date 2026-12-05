<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%@ taglib prefix="ic" tagdir="/WEB-INF/tags" %>
<%-- Forklift drivers (ADMIN; owner, 2026-12-04): the pool of drivers, like the team leaders,
     and the driver of each main line per shift. Drivers of the pool with no line on their
     shift are the spares: on a roster, an absent driver is replaced by a spare. --%>
<c:set var="pageTitle" value="${t['nav.drivers']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<h1><c:out value="${t['nav.drivers']}"/></h1>
<p class="lead"><c:out value="${t['drivers.intro']}"/></p>

<h2><c:out value="${t['drivers.poolTitle']}"/></h2>
<form method="post" action="<c:url value='/admin/drivers'/>" class="form inline-form">
    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
    <input type="hidden" name="action" value="add">
    <input type="hidden" name="pick" id="driver-pick" value="">
    <label for="driver-who"><c:out value="${t['drivers.addWho']}"/></label>
    <input id="driver-who" name="who" type="text" maxlength="120" autocomplete="off" required
           placeholder="<c:out value="${t['roster.addId']}"/>" data-standalone
           data-picker-url="<c:url value='/roster/people'/>" data-pick-field="driver-pick"
           data-empty-text="<c:out value="${t['roster.noMatch']}"/>">
    <button type="submit" class="button"><ic:icon name="user-plus"/><c:out value="${t['drivers.add']}"/></button>
</form>

<c:choose>
    <c:when test="${empty d.pool}">
        <p class="notice"><c:out value="${t['drivers.poolEmpty']}"/></p>
    </c:when>
    <c:otherwise>
        <div class="table-wrap">
        <table class="data">
            <thead>
            <tr>
                <th><c:out value="${t['users.col.id']}"/></th>
                <th><c:out value="${t['users.col.name']}"/></th>
                <th><c:out value="${t['users.col.shift']}"/></th>
                <th><c:out value="${t['drivers.col.lines']}"/></th>
                <th></th>
            </tr>
            </thead>
            <tbody>
            <c:forEach items="${d.pool}" var="p">
                <tr>
                    <td><c:out value="${p.driver.associateId}"/></td>
                    <td><c:out value="${p.driver.name}"/>
                        <c:if test="${not p.driver.active}"> <span class="badge grey"><c:out value="${t['status.TERMINATED']}"/></span></c:if></td>
                    <td><c:out value="${empty p.driver.shiftCode ? t['drivers.noShift'] : p.driver.shiftCode}"/></td>
                    <td>
                        <c:choose>
                            <c:when test="${p.spare}"><span class="badge blue"><c:out value="${t['drivers.spare']}"/></span></c:when>
                            <c:otherwise><c:out value="${p.linesText}"/></c:otherwise>
                        </c:choose>
                    </td>
                    <td>
                        <form method="post" action="<c:url value='/admin/drivers'/>" class="inline" data-confirm="<c:out value="${t['drivers.takeOutConfirm']}"/>">
                            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                            <input type="hidden" name="action" value="remove">
                            <input type="hidden" name="employee" value="<c:out value='${p.driver.employeeId}'/>">
                            <button type="submit" class="button secondary small"><c:out value="${t['drivers.takeOut']}"/></button>
                        </form>
                    </td>
                </tr>
            </c:forEach>
            </tbody>
        </table>
        </div>
    </c:otherwise>
</c:choose>

<h2><c:out value="${t['drivers.linesTitle']}"/></h2>
<p class="hint"><c:out value="${t['drivers.linesHint']}"/></p>
<form method="post" action="<c:url value='/admin/drivers'/>" class="form">
    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
    <input type="hidden" name="action" value="save">
    <p><button type="submit" class="button"><c:out value="${t['drivers.save']}"/></button></p>
    <div class="table-wrap">
    <table class="data leaders">
        <thead>
        <tr>
            <th><c:out value="${t['structure.col.name']}"/></th>
            <c:forEach items="${d.shifts}" var="s">
                <th><c:out value="${ui:local(t, s.name)}"/></th>
            </c:forEach>
        </tr>
        </thead>
        <tbody>
        <c:forEach items="${d.lines}" var="r">
            <tr>
                <td><c:out value="${r.line.name}"/></td>
                <c:forEach items="${d.shifts}" var="s">
                    <c:set var="cur" value="${r.byShift[s.code]}"/>
                    <td class="${empty cur ? 'nobody' : ''}">
                        <label class="visually-hidden" for="drv_${r.line.lineId}_${s.code}"><c:out value="${r.line.name}"/> ${s.code}</label>
                        <select id="drv_${r.line.lineId}_${s.code}" name="drv_${r.line.lineId}_${s.code}">
                            <option value=""><c:out value="${t['drivers.noDriver']}"/></option>
                            <c:set var="listed" value="${false}"/>
                            <c:forEach items="${d.choices[s.code]}" var="dr">
                                <c:if test="${dr.employeeId == cur}"><c:set var="listed" value="${true}"/></c:if>
                                <option value="<c:out value='${dr.employeeId}'/>" ${dr.employeeId == cur ? 'selected' : ''}>
                                    <c:out value="${dr.associateId}"/> &middot; <c:out value="${dr.name}"/></option>
                            </c:forEach>
                            <%-- A driver who no longer fits (left, other shift) still shows while they hold the line. --%>
                            <c:if test="${not empty cur and not listed}">
                                <option value="<c:out value='${cur}'/>" selected><c:out value="${t['drivers.notValid']}"/></option>
                            </c:if>
                        </select>
                    </td>
                </c:forEach>
            </tr>
        </c:forEach>
        </tbody>
    </table>
    </div>
    <p><button type="submit" class="button"><c:out value="${t['drivers.save']}"/></button></p>
</form>

<script src="<c:url value='/js/person-picker.js'/>" defer></script>
<script src="<c:url value='/js/confirm-submit.js'/>" defer></script>
<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
