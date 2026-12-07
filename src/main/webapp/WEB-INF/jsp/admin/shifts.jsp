<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Shifts and their break windows (ADMIN). During a break the crew of a line is on
     break; a line that keeps running is staffed with lunch cover (roster screen).
     Owner's picture (2026-12-07): one white card per shift (sun / moon, name, time pill), a table
     English | Spanish | Korean | Starts | Ends | Duration | In use | delete, one "Save day shift";
     "+ Add break" and the bin open pop-ups. A break a roster ran through cannot be deleted
     (untick "In use" instead). --%>
<c:set var="pageTitle" value="${t['nav.shifts']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<h1><ic:icon name="circle-pause"/><c:out value="${t['nav.shifts']}"/></h1>
<p class="lead"><c:out value="${t['shifts.intro']}"/></p>

<c:forEach items="${shifts}" var="sv">
    <c:set var="code" value="${sv.shift.code}"/>
    <c:set var="shiftName" value="${ui:local(t, sv.shift.name)}"/>
    <section class="shift-card" id="shift-${code}">
        <div class="shift-card-head">
            <span class="shift-card-icon"><ic:icon name="${sv.night ? 'moon' : 'sun'}"/></span>
            <h2><c:out value="${shiftName}"/></h2>
            <span class="shift-time-pill"><c:out value="${ui:ampm(t, sv.startTime)}"/>&ndash;<c:out value="${ui:ampm(t, sv.endTime)}"/></span>
        </div>

        <form method="post" action="<c:url value='/admin/shifts'/>" id="breaks-${code}">
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="action" value="saveShift">
            <input type="hidden" name="shift" value="<c:out value='${code}'/>">
            <div class="table-wrap">
            <table class="data break-table">
                <thead>
                <tr>
                    <th><c:out value="${t['shifts.col.en']}"/></th>
                    <th><c:out value="${t['shifts.col.es']}"/></th>
                    <th><c:out value="${t['shifts.col.ko']}"/></th>
                    <th><c:out value="${t['shifts.col.starts']}"/></th>
                    <th><c:out value="${t['shifts.col.ends']}"/></th>
                    <th><c:out value="${t['shifts.col.duration']}"/></th>
                    <th class="center"><c:out value="${t['shifts.col.inUse']}"/></th>
                    <th><span class="visually-hidden"><c:out value="${t['shifts.deleteBreak']}"/></span></th>
                </tr>
                </thead>
                <tbody>
                <c:forEach items="${sv.breaks}" var="b">
                    <c:set var="id" value="${b.breakId}"/>
                    <tr class="${b.active ? '' : 'inactive'}">
                        <td><input type="hidden" name="break" value="${id}">
                            <input name="nameEn_${id}" type="text" maxlength="50" required value="<c:out value="${b.name.get('en')}"/>" aria-label="<c:out value="${t['shifts.nameEn']}"/>"></td>
                        <td><input name="nameEs_${id}" type="text" maxlength="50" value="<c:out value="${b.name.get('es')}"/>" aria-label="<c:out value="${t['shifts.nameEs']}"/>"></td>
                        <td><input name="nameKo_${id}" type="text" maxlength="50" value="<c:out value="${b.name.get('ko')}"/>" aria-label="<c:out value="${t['shifts.nameKo']}"/>"></td>
                        <td><input name="start_${id}" type="time" required value="<c:out value='${b.startTime}'/>" aria-label="<c:out value="${t['shifts.col.starts']}"/>"></td>
                        <td><input name="end_${id}" type="time" required value="<c:out value='${b.endTime}'/>" aria-label="<c:out value="${t['shifts.col.ends']}"/>"></td>
                        <td class="break-duration"><c:out value="${b.usable ? ui:fmt1(t, 'shifts.minutes', b.minutes) : '—'}"/></td>
                        <td class="center"><input type="checkbox" class="big-check" name="active_${id}" value="Y" ${b.active ? 'checked' : ''} aria-label="<c:out value="${t['shifts.col.inUse']}"/>"></td>
                        <td class="center"><button type="button" class="icon-button danger-text" data-open-dialog="del-${id}"
                                title="<c:out value="${t['shifts.deleteBreak']}"/>" aria-label="<c:out value="${t['shifts.deleteBreak']}"/>"><ic:icon name="trash-2"/></button></td>
                    </tr>
                </c:forEach>
                <c:if test="${empty sv.breaks}">
                    <tr><td colspan="8"><c:out value="${t['shifts.noBreaks']}"/></td></tr>
                </c:if>
                </tbody>
            </table>
            </div>
        </form>
        <div class="shift-card-foot">
            <button type="button" class="button outline" data-open-dialog="add-${code}"><ic:icon name="plus"/><c:out value="${t['shifts.addBreak']}"/></button>
            <c:if test="${not empty sv.breaks}">
                <button type="submit" form="breaks-${code}" class="button"><c:out value="${ui:fmt1(t, 'shifts.saveShift', fn:toLowerCase(shiftName))}"/></button>
            </c:if>
        </div>
    </section>

    <%-- Add a break to this shift. --%>
    <dialog class="popup" id="add-${code}" aria-labelledby="add-title-${code}">
        <h2 id="add-title-${code}"><c:out value="${ui:fmt1(t, 'shifts.addBreakTo', shiftName)}"/></h2>
        <form method="post" action="<c:url value='/admin/shifts'/>" class="form">
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="action" value="add">
            <input type="hidden" name="shift" value="<c:out value='${code}'/>">
            <label for="en-new-${code}"><c:out value="${t['shifts.nameEn']}"/></label>
            <input id="en-new-${code}" name="nameEn" type="text" maxlength="50" required>
            <label for="es-new-${code}"><c:out value="${t['shifts.nameEs']}"/></label>
            <input id="es-new-${code}" name="nameEs" type="text" maxlength="50">
            <label for="ko-new-${code}"><c:out value="${t['shifts.nameKo']}"/></label>
            <input id="ko-new-${code}" name="nameKo" type="text" maxlength="50">
            <div class="break-times">
                <div><label for="s-new-${code}"><c:out value="${t['shifts.col.starts']}"/></label>
                    <input id="s-new-${code}" name="start" type="time" required></div>
                <div><label for="e-new-${code}"><c:out value="${t['shifts.col.ends']}"/></label>
                    <input id="e-new-${code}" name="end" type="time" required></div>
            </div>
            <p class="hint"><c:out value="${ui:fmt2(t, 'shifts.insideShift', ui:ampm(t, sv.startTime), ui:ampm(t, sv.endTime))}"/></p>
            <div class="certify-actions">
                <button type="submit" class="button"><c:out value="${t['shifts.add']}"/></button>
                <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
            </div>
        </form>
    </dialog>

    <%-- Delete pop-ups, one per break. --%>
    <c:forEach items="${sv.breaks}" var="b">
        <dialog class="popup popup-small" id="del-${b.breakId}" aria-labelledby="del-title-${b.breakId}">
            <h2 id="del-title-${b.breakId}"><c:out value="${t['shifts.deleteBreak']}"/></h2>
            <p><c:out value="${ui:fmt2(t, 'shifts.deleteText', ui:local(t, b.name), shiftName)}"/></p>
            <form method="post" action="<c:url value='/admin/shifts'/>" class="form">
                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                <input type="hidden" name="action" value="delete">
                <input type="hidden" name="shift" value="<c:out value='${code}'/>">
                <input type="hidden" name="break" value="${b.breakId}">
                <div class="certify-actions">
                    <button type="submit" class="button danger"><ic:icon name="trash-2"/><c:out value="${t['shifts.delete']}"/></button>
                    <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
                </div>
            </form>
        </dialog>
    </c:forEach>
</c:forEach>
<script src="<c:url value='/js/open-dialog.js'/>" defer></script>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
