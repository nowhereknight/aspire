<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%@ taglib prefix="ic" tagdir="/WEB-INF/tags" %>
<%-- Forklift drivers (ADMIN; owner, 2026-12-04): the pool of drivers, like the team leaders,
     and the driver of each main line per shift. Drivers of the pool with no line on their
     shift are the spares: on a roster, an absent driver is replaced by a spare.
     Owner's pictures (2026-12-07): big forklift heading; card "Driver pool | n drivers" (add row,
     table Driver (name + ID) | Shift (sun / moon) | Assigned lines (chips, or "Spare") | "Remove from
     pool"); card "Drivers by line" (search + "All assignments" filter, js/row-filter.js; sun / moon
     headings; empty = amber "No driver assigned" with an icon; footer hint + Save drivers). --%>
<c:set var="pageTitle" value="${t['nav.drivers']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<div class="page-head-big">
    <ic:icon name="forklift"/>
    <div>
        <h1><c:out value="${t['nav.drivers']}"/></h1>
        <p class="lead"><c:out value="${t['drivers.intro']}"/></p>
    </div>
</div>

<section class="area-card">
    <div class="card-title-row">
        <h2><c:out value="${t['drivers.poolTitle']}"/></h2>
        <span class="card-count"><c:out value="${ui:fmt1(t, 'drivers.count', fn:length(d.pool))}"/></span>
    </div>
    <form method="post" action="<c:url value='/admin/drivers'/>" class="area-add">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <input type="hidden" name="action" value="add">
        <input type="hidden" name="pick" id="driver-pick" value="">
        <label for="driver-who"><c:out value="${t['drivers.addWho']}"/></label>
        <span class="search-box driver-search"><ic:icon name="search"/>
            <input id="driver-who" name="who" type="search" maxlength="120" autocomplete="off" required
                   placeholder="<c:out value="${t['roster.addId']}"/>" data-standalone
                   data-picker-url="<c:url value='/roster/people'/>" data-pick-field="driver-pick"
                   data-empty-text="<c:out value="${t['roster.noMatch']}"/>"></span>
        <button type="submit" class="button"><ic:icon name="plus"/><c:out value="${t['drivers.add']}"/></button>
    </form>

    <c:choose>
        <c:when test="${empty d.pool}">
            <p class="notice"><c:out value="${t['drivers.poolEmpty']}"/></p>
        </c:when>
        <c:otherwise>
            <div class="table-wrap">
            <table class="data pool-table">
                <thead>
                <tr>
                    <th><c:out value="${t['drivers.col.driver']}"/></th>
                    <th><c:out value="${t['users.col.shift']}"/></th>
                    <th><c:out value="${t['drivers.col.lines']}"/></th>
                    <th><span class="visually-hidden"><c:out value="${t['drivers.takeOut']}"/></span></th>
                </tr>
                </thead>
                <tbody>
                <c:forEach items="${d.pool}" var="p">
                    <tr>
                        <td><strong class="pool-name"><c:out value="${p.driver.name}"/></strong>
                            <c:if test="${not p.driver.active}"> <span class="badge grey"><c:out value="${t['status.TERMINATED']}"/></span></c:if>
                            <span class="hint pool-id"><c:out value="${p.driver.associateId}"/></span></td>
                        <td class="nowrap">
                            <c:choose>
                                <c:when test="${empty p.driver.shiftCode}"><span class="hint"><c:out value="${t['drivers.noShift']}"/></span></c:when>
                                <c:otherwise>
                                    <span class="th-icon"><ic:icon name="${night[p.driver.shiftCode] ? 'moon' : 'sun'}"/>
                                        <c:forEach items="${d.shifts}" var="s"><c:if test="${s.code == p.driver.shiftCode}"><c:out value="${ui:local(t, s.name)}"/></c:if></c:forEach></span>
                                </c:otherwise>
                            </c:choose>
                        </td>
                        <td>
                            <c:choose>
                                <c:when test="${p.spare}"><span class="badge blue"><c:out value="${t['drivers.spare']}"/></span></c:when>
                                <c:otherwise><span class="line-chips"><c:forEach items="${p.lines}" var="ln"><span class="line-chip"><c:out value="${ln}"/></span></c:forEach></span></c:otherwise>
                            </c:choose>
                        </td>
                        <td class="right">
                            <form method="post" action="<c:url value='/admin/drivers'/>" class="inline" data-confirm="<c:out value="${t['drivers.takeOutConfirm']}"/>">
                                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                <input type="hidden" name="action" value="remove">
                                <input type="hidden" name="employee" value="<c:out value='${p.driver.employeeId}'/>">
                                <button type="submit" class="text-button remove-text"><ic:icon name="user-round-minus"/><c:out value="${t['drivers.takeOut']}"/></button>
                            </form>
                        </td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
            </div>
        </c:otherwise>
    </c:choose>
</section>

<section class="area-card" id="by-line">
    <div class="area-lines-head">
        <ic:icon name="forklift"/>
        <div>
            <h2><c:out value="${t['drivers.linesTitle']}"/></h2>
            <p class="hint"><c:out value="${t['drivers.linesHint']}"/></p>
        </div>
    </div>
    <div class="area-filters" data-row-filters data-for="drivers-table">
        <label class="search-box"><ic:icon name="search"/>
            <span class="visually-hidden"><c:out value="${t['areas.searchLines']}"/></span>
            <input type="search" data-row-search placeholder="<c:out value="${t['areas.searchLines']}"/>"></label>
        <label class="visually-hidden" for="drv-filter"><c:out value="${t['drivers.filter']}"/></label>
        <select id="drv-filter" data-row-filter>
            <option value=""><c:out value="${t['drivers.filter.all']}"/></option>
            <option value="missing"><c:out value="${t['drivers.filter.missing']}"/></option>
            <option value="full"><c:out value="${t['drivers.filter.full']}"/></option>
        </select>
    </div>
    <form method="post" action="<c:url value='/admin/drivers'/>">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <input type="hidden" name="action" value="save">
        <div class="table-wrap">
        <table class="data drivers-table" id="drivers-table">
            <thead>
            <tr>
                <th><c:out value="${t['structure.col.name']}"/></th>
                <c:forEach items="${d.shifts}" var="s">
                    <th><span class="th-icon"><ic:icon name="${night[s.code] ? 'moon' : 'sun'}"/><c:out value="${ui:local(t, s.name)}"/></span></th>
                </c:forEach>
            </tr>
            </thead>
            <tbody>
            <c:forEach items="${d.lines}" var="r">
                <c:set var="missing" value="${false}"/>
                <c:forEach items="${d.shifts}" var="s"><c:if test="${empty r.byShift[s.code]}"><c:set var="missing" value="${true}"/></c:if></c:forEach>
                <tr data-row-text="<c:out value="${fn:toLowerCase(r.line.name)}"/>" data-row-tags="${missing ? 'missing' : 'full'}">
                    <td class="area-mainline"><c:out value="${r.line.name}"/></td>
                    <c:forEach items="${d.shifts}" var="s">
                        <c:set var="cur" value="${r.byShift[s.code]}"/>
                        <td>
                            <span class="pick-wrap warn ${empty cur ? 'empty' : ''}">
                                <span class="pick-icon"><ic:icon name="user-round-minus"/></span>
                                <select id="drv_${r.line.lineId}_${s.code}" name="drv_${r.line.lineId}_${s.code}"
                                        aria-label="<c:out value="${r.line.name}"/>, <c:out value="${ui:local(t, s.name)}"/>">
                                    <option value=""><c:out value="${t['drivers.noDriverAssigned']}"/></option>
                                    <c:set var="listed" value="${false}"/>
                                    <c:forEach items="${d.choices[s.code]}" var="dr">
                                        <c:if test="${dr.employeeId == cur}"><c:set var="listed" value="${true}"/></c:if>
                                        <option value="<c:out value='${dr.employeeId}'/>" ${dr.employeeId == cur ? 'selected' : ''}><c:out value="${dr.name}"/></option>
                                    </c:forEach>
                                    <%-- A driver who no longer fits (left, other shift) still shows while they hold the line. --%>
                                    <c:if test="${not empty cur and not listed}">
                                        <option value="<c:out value='${cur}'/>" selected><c:out value="${t['drivers.notValid']}"/></option>
                                    </c:if>
                                </select>
                            </span>
                        </td>
                    </c:forEach>
                </tr>
            </c:forEach>
            </tbody>
        </table>
        </div>
        <p class="area-no-match" data-row-none hidden><c:out value="${t['areas.noMatch']}"/></p>
        <div class="area-card-foot">
            <p class="hint"><c:out value="${t['drivers.saveHint']}"/></p>
            <button type="submit" class="button"><c:out value="${t['drivers.save']}"/></button>
        </div>
    </form>
</section>

<script src="<c:url value='/js/person-picker.js'/>" defer></script>
<script src="<c:url value='/js/confirm-submit.js'/>" defer></script>
<script src="<c:url value='/js/row-filter.js'/>" defer></script>
<script src="<c:url value='/js/pick-state.js'/>" defer></script>
<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
