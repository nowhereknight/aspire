<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Plant calendar (ADMIN; owner, 2026-12-05, Phase 11): holidays, shutdowns and cancelled production,
     per shift with a reason (owner, 2026-12-07). Each shift's weekend is always a day off; on any day
     off lines run only when planned on the weekend plan. --%>
<c:set var="pageTitle" value="${t['nav.calendar']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<div class="page-head">
    <h1><ic:icon name="calendar-days"/><c:out value="${t['nav.calendar']}"/></h1>
    <div class="page-head-actions">
        <a class="button secondary" href="<c:url value='/roster/weekend'/>"><ic:icon name="calendar-days"/><c:out value="${t['nav.weekendPlan']}"/></a>
        <button type="button" class="button" data-open-dialog="holiday-dialog">+ <c:out value="${t['plan.addDaysOff']}"/></button>
    </div>
</div>
<p class="lead"><c:out value="${t['plan.calendarIntro']}"/></p>

<section class="line-card">
    <div class="line-card-head"><h2><ic:icon name="calendar-days"/><c:out value="${t['plan.holidays']}"/></h2></div>
    <c:choose>
        <c:when test="${empty holidays}"><p class="hint"><c:out value="${t['plan.noHolidays']}"/></p></c:when>
        <c:otherwise>
            <table class="data">
                <thead><tr>
                    <th><c:out value="${t['plan.date']}"/></th>
                    <th><c:out value="${t['plan.shift']}"/></th>
                    <th><c:out value="${t['plan.reason']}"/></th>
                    <th><c:out value="${t['plan.offNote']}"/></th>
                    <th><c:out value="${t['plan.addedBy']}"/></th>
                    <th></th>
                </tr></thead>
                <tbody>
                <c:forEach items="${holidays}" var="h">
                    <tr>
                        <td><c:out value="${ui:longDate(t, h.dateText)}"/></td>
                        <td><c:forEach items="${shifts}" var="s"><c:if test="${s.code == h.shiftCode}"><c:out value="${ui:local(t, s.name)}"/></c:if></c:forEach></td>
                        <td><c:out value="${t['plan.off.'.concat(h.reasonCode)]}"/></td>
                        <td><c:out value="${empty h.reason ? '-' : h.reason}"/></td>
                        <td><c:out value="${empty h.createdByName ? '-' : h.createdByName}"/></td>
                        <td>
                            <form method="post" action="<c:url value='/admin/calendar'/>" class="inline" data-confirm="<c:out value="${t['plan.removeConfirm']}"/>">
                                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                <input type="hidden" name="action" value="remove">
                                <input type="hidden" name="date" value="<c:out value='${h.dateText}'/>">
                                <input type="hidden" name="shift" value="<c:out value='${h.shiftCode}'/>">
                                <button type="submit" class="text-button"><c:out value="${t['plan.remove']}"/></button>
                            </form>
                        </td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
        </c:otherwise>
    </c:choose>
</section>

<dialog class="popup popup-small" id="holiday-dialog" aria-labelledby="holiday-title">
    <h2 id="holiday-title"><c:out value="${t['plan.addDaysOff']}"/></h2>
    <form method="post" action="<c:url value='/admin/calendar'/>" class="form">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <input type="hidden" name="action" value="add">
        <label for="hol-from"><c:out value="${t['plan.from']}"/></label>
        <input id="hol-from" name="from" type="date" required>
        <label for="hol-to"><c:out value="${t['plan.toOptional']}"/></label>
        <input id="hol-to" name="to" type="date">
        <fieldset class="radio-row plan-reasons">
            <legend><c:out value="${t['plan.reason']}"/></legend>
            <c:forEach items="${reasons}" var="r">
                <label class="check"><input type="radio" name="reasonCode" value="${r}" required> <c:out value="${t['plan.off.'.concat(r)]}"/></label>
            </c:forEach>
        </fieldset>
        <label for="hol-reason"><c:out value="${t['plan.offNote']}"/></label>
        <input id="hol-reason" name="reason" type="text" maxlength="100" placeholder="<c:out value="${t['plan.offNoteHint']}"/>">
        <fieldset class="radio-row">
            <legend><c:out value="${t['plan.whichShifts']}"/></legend>
            <c:forEach items="${shifts}" var="s">
                <label class="check"><input type="checkbox" name="shift" value="<c:out value='${s.code}'/>" checked> <c:out value="${ui:local(t, s.name)}"/></label>
            </c:forEach>
        </fieldset>
        <p class="hint"><c:out value="${t['plan.cancelHint']}"/></p>
        <div class="certify-actions">
            <button type="submit" class="button"><c:out value="${t['common.save']}"/></button>
            <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
        </div>
    </form>
</dialog>
<script src="<c:url value='/js/open-dialog.js'/>" defer></script>
<script src="<c:url value='/js/confirm-submit.js'/>" defer></script>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
