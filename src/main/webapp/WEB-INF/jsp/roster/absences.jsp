<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Planned absences (owner, 2026-12-05, Phase 11): arrive late, leave early, out and back, whole
     day(s). TL / SV / ADMIN see the list; SV and ADMIN add (pop-up) and cancel. On the roster the
     person does not count while planned out (their spot shows empty then). --%>
<c:set var="pageTitle" value="${t['nav.absences']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<div class="page-head">
    <h1><ic:icon name="calendar-clock"/><c:out value="${t['nav.absences']}"/></h1>
    <c:if test="${canRecord}">
        <div class="page-head-actions">
            <button type="button" class="button" data-open-dialog="absence-dialog">+ <c:out value="${t['absence.add']}"/></button>
        </div>
    </c:if>
</div>
<p class="lead"><c:out value="${t['absence.intro']}"/></p>

<section class="line-card">
    <div class="line-card-head"><h2><ic:icon name="calendar-clock"/><c:out value="${t['absence.listTitle']}"/></h2></div>
    <%-- Filters (owner, 2026-12-05): search, kind, reason, shift; lists send themselves
         (js/auto-submit.js), the button is for the search box. Sortable headings, batches. --%>
    <c:if test="${allCount > 0}">
        <form method="get" action="<c:url value='/roster/absences'/>" class="form filters approvals-filters" data-auto-submit>
            <div>
                <label for="f-q"><c:out value="${t['common.search']}"/></label>
                <input id="f-q" name="q" type="search" value="<c:out value='${fq}'/>" placeholder="<c:out value="${t['absence.searchHint']}"/>">
            </div>
            <div>
                <label for="f-kind"><c:out value="${t['absence.kind']}"/></label>
                <select id="f-kind" name="kind">
                    <option value=""><c:out value="${t['absence.allKinds']}"/></option>
                    <c:forEach items="${['LATE', 'EARLY', 'OUT', 'DAYS']}" var="k">
                        <option value="${k}" ${k == fkind ? 'selected' : ''}><c:out value="${t['absence.kind.'.concat(k)]}"/></option>
                    </c:forEach>
                </select>
            </div>
            <div>
                <label for="f-reason"><c:out value="${t['absence.reason']}"/></label>
                <select id="f-reason" name="reason">
                    <option value=""><c:out value="${t['absence.allReasons']}"/></option>
                    <c:forEach items="${reasons}" var="rc">
                        <option value="${rc}" ${rc == freason ? 'selected' : ''}><c:out value="${t['absence.reason.'.concat(rc)]}"/></option>
                    </c:forEach>
                </select>
            </div>
            <div>
                <label for="f-shift"><c:out value="${t['plan.shift']}"/></label>
                <select id="f-shift" name="fshift">
                    <option value=""><c:out value="${t['plan.cal.allShifts']}"/></option>
                    <c:forEach items="${shifts}" var="s">
                        <option value="<c:out value='${s.code}'/>" ${s.code == fshift ? 'selected' : ''}><c:out value="${ui:local(t, s.name)}"/></option>
                    </c:forEach>
                </select>
            </div>
            <input type="hidden" name="sort" value="<c:out value='${pg.sort}'/>">
            <input type="hidden" name="dir" value="${pg.ascending ? 'asc' : 'desc'}">
            <input type="hidden" name="size" value="${pg.size}">
            <button type="submit" class="button"><c:out value="${t['structure.apply']}"/></button>
            <c:if test="${not empty fq or not empty fkind or not empty freason or not empty fshift}">
                <a class="button secondary" href="<c:url value='/roster/absences'/>"><c:out value="${t['approvals.clear']}"/></a>
            </c:if>
        </form>
        <script src="<c:url value='/js/auto-submit.js'/>" defer></script>
    </c:if>
    <c:choose>
        <c:when test="${allCount == 0}"><p class="hint"><c:out value="${t['absence.none']}"/></p></c:when>
        <c:when test="${empty absences}"><p class="hint"><c:out value="${t['approvals.noMatch']}"/></p></c:when>
        <c:otherwise>
            <table class="data">
                <thead><tr>
                    <%-- Sortable headings (tap again to reverse). --%>
                    <c:forEach items="${['employee:absence.employee', 'date:absence.when', 'kind:absence.what', 'reason:absence.reason', 'by:absence.recordedBy']}" var="col">
                        <c:set var="key" value="${fn:substringBefore(col, ':')}"/>
                        <th aria-sort="${pg.sort == key ? (pg.ascending ? 'ascending' : 'descending') : 'none'}">
                            <a class="sort-link" href="<c:out value='${pg.sortUrl(key)}'/>"><c:out value="${t[fn:substringAfter(col, ':')]}"/></a>
                        </th>
                    </c:forEach>
                    <c:if test="${canRecord}"><th></th></c:if>
                </tr></thead>
                <tbody>
                <c:forEach items="${absences}" var="a">
                    <tr>
                        <td><c:out value="${a.name}"/> <span class="hint inline"><c:out value="${a.associateId}"/></span></td>
                        <td>
                            <c:out value="${ui:longDate(t, a.dateFromText)}"/>
                            <c:if test="${a.severalDays}"> &ndash; <c:out value="${ui:longDate(t, a.dateToText)}"/></c:if>
                            <c:forEach items="${shifts}" var="s"><c:if test="${s.code == a.shiftCode}"><br><span class="hint inline"><c:out value="${ui:local(t, s.name)}"/></span></c:if></c:forEach>
                        </td>
                        <td><%@ include file="/WEB-INF/jspf/absence-text.jspf" %></td>
                        <td>
                            <c:choose>
                                <c:when test="${a.reasonCode == 'OTHER'}"><c:out value="${t['absence.reason.OTHER']}"/>: <c:out value="${a.note}"/></c:when>
                                <c:when test="${not empty a.reasonCode}"><c:out value="${t['absence.reason.'.concat(a.reasonCode)]}"/></c:when>
                                <c:otherwise><c:out value="${empty a.note ? '-' : a.note}"/></c:otherwise>
                            </c:choose>
                        </td>
                        <td><c:out value="${empty a.createdByName ? '-' : a.createdByName}"/></td>
                        <c:if test="${canRecord}">
                            <td>
                                <form method="post" action="<c:url value='/roster/absences'/>" class="inline" data-confirm="<c:out value="${t['absence.cancelConfirm']}"/>">
                                    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                    <input type="hidden" name="action" value="cancel">
                                    <input type="hidden" name="absence" value="<c:out value='${a.absenceId}'/>">
                                    <button type="submit" class="text-button"><c:out value="${t['absence.cancel']}"/></button>
                                </form>
                            </td>
                        </c:if>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
            <%@ include file="/WEB-INF/jspf/pager.jspf" %>
        </c:otherwise>
    </c:choose>
</section>

<c:if test="${canRecord}">
<dialog class="popup popup-small" id="absence-dialog" aria-labelledby="absence-title">
    <h2 id="absence-title"><c:out value="${t['absence.add']}"/></h2>
    <form method="post" action="<c:url value='/roster/absences'/>" class="form absence-form" data-absence-form>
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <input type="hidden" name="action" value="add">
        <input type="hidden" name="pick" id="absence-pick" value="">
        <label for="absence-who"><c:out value="${t['absence.employee']}"/></label>
        <input id="absence-who" name="who" type="text" maxlength="120" autocomplete="off" required
               placeholder="<c:out value="${t['roster.addId']}"/>" data-standalone
               data-picker-url="<c:url value='/roster/people'/>"
               data-pick-field="absence-pick"
               data-empty-text="<c:out value="${t['roster.noMatch']}"/>">

        <fieldset class="absence-kinds">
            <legend><c:out value="${t['absence.kind']}"/></legend>
            <label class="check"><input type="radio" name="kind" value="LATE" checked> <c:out value="${t['absence.kind.LATE']}"/></label>
            <label class="check"><input type="radio" name="kind" value="EARLY"> <c:out value="${t['absence.kind.EARLY']}"/></label>
            <label class="check"><input type="radio" name="kind" value="OUT"> <c:out value="${t['absence.kind.OUT']}"/></label>
            <label class="check"><input type="radio" name="kind" value="DAYS"> <c:out value="${t['absence.kind.DAYS']}"/></label>
        </fieldset>

        <div class="absence-row">
            <div>
                <label for="absence-from" data-kind-label="DAYS"><c:out value="${t['absence.dateFirst']}"/></label>
                <label for="absence-from" data-kind-label="LATE EARLY OUT"><c:out value="${t['absence.date']}"/></label>
                <input id="absence-from" name="dateFrom" type="date" required min="<c:out value='${firstDate}'/>" value="<c:out value='${firstDate}'/>">
            </div>
            <div data-kind="DAYS">
                <label for="absence-to"><c:out value="${t['absence.dateLast']}"/></label>
                <input id="absence-to" name="dateTo" type="date" min="<c:out value='${firstDate}'/>">
            </div>
            <div data-kind="LATE EARLY OUT">
                <label for="absence-shift"><c:out value="${t['plan.shift']}"/></label>
                <select id="absence-shift" name="shift" data-absence-shift>
                    <c:forEach items="${shifts}" var="s">
                        <option value="<c:out value='${s.code}'/>" <c:if test="${s.code == myShift}">selected</c:if>><c:out value="${ui:local(t, s.name)}"/></option>
                    </c:forEach>
                </select>
            </div>
        </div>
        <%-- Times only every ABSENCE_SLOT_HOURS from the shift start (owner, 2026-12-05): one list
             per box, value = minutes from the shift start, the clock time per shift in data-t-<shift>
             (absence-form.js shows the chosen shift's times). --%>
        <div class="absence-row">
            <c:forEach items="${['arriveAt:LATE:absence.arriveAt', 'leaveAt:EARLY:absence.leaveAt']}" var="box">
                <c:set var="boxParts" value="${fn:split(box, ':')}"/>
                <div data-kind="${boxParts[1]}">
                    <label for="absence-${boxParts[0]}"><c:out value="${t[boxParts[2]]}"/></label>
                    <select id="absence-${boxParts[0]}" name="${boxParts[0]}" data-slot-list>
                        <option value=""><c:out value="${t['absence.pickTime']}"/></option>
                        <c:forEach items="${slots}" var="sl">
                            <option value="${sl.min}"<c:forEach items="${sl.texts}" var="tx"> data-t-${fn:toLowerCase(tx.key)}="<c:out value='${ui:ampm(t, tx.value)}'/>"</c:forEach>><c:forEach items="${sl.texts}" var="tx" end="0"><c:out value="${ui:ampm(t, tx.value)}"/></c:forEach></option>
                        </c:forEach>
                    </select>
                </div>
            </c:forEach>
            <%-- Out and back (owner, 2026-12-05): only one slot long, from a slot time to the next
                 one (4 h: 10:30 AM-2:30 PM on days, 10:30 PM-2:30 AM on nights). One list of
                 windows; with a single window it is chosen already (absence-form.js). --%>
            <div data-kind="OUT" class="absence-window">
                <label for="absence-outFrom"><c:out value="${t['absence.outWindow']}"/></label>
                <select id="absence-outFrom" name="outFrom" data-slot-list data-pick-single>
                    <option value=""><c:out value="${t['absence.pickTime']}"/></option>
                    <c:forEach items="${slots}" var="sl" varStatus="st">
                        <c:if test="${not st.last}">
                            <c:set var="nx" value="${slots[st.index + 1]}"/>
                            <option value="${sl.min}"<c:forEach items="${sl.texts}" var="tx"><c:if test="${not empty nx.texts[tx.key]}"> data-t-${fn:toLowerCase(tx.key)}="<c:out value='${ui:ampm(t, tx.value)}'/> – <c:out value='${ui:ampm(t, nx.texts[tx.key])}'/>"</c:if></c:forEach>><c:forEach items="${sl.texts}" var="tx" end="0"><c:out value="${ui:ampm(t, tx.value)}"/> – <c:out value="${ui:ampm(t, nx.texts[tx.key])}"/></c:forEach></option>
                        </c:if>
                    </c:forEach>
                </select>
            </div>
        </div>
        <p class="hint" data-kind="LATE EARLY OUT"><c:out value="${ui:fmt1(t, 'absence.slotHint', slotHours)}"/></p>

        <label for="absence-reason"><c:out value="${t['absence.reason']}"/></label>
        <select id="absence-reason" name="reason" required data-absence-reason>
            <option value=""><c:out value="${t['absence.pickReasonOption']}"/></option>
            <c:forEach items="${reasons}" var="rc">
                <option value="${rc}"><c:out value="${t['absence.reason.'.concat(rc)]}"/></option>
            </c:forEach>
        </select>
        <div data-reason-other hidden>
            <label for="absence-note"><c:out value="${t['absence.otherWhat']}"/></label>
            <input id="absence-note" name="note" type="text" maxlength="200" placeholder="<c:out value="${t['absence.noteHint']}"/>">
        </div>
        <p class="hint"><c:out value="${t['absence.formHint']}"/></p>
        <div class="certify-actions">
            <button type="submit" class="button"><c:out value="${t['common.save']}"/></button>
            <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
        </div>
    </form>
</dialog>
<script src="<c:url value='/js/open-dialog.js'/>" defer></script>
<script src="<c:url value='/js/person-picker.js'/>" defer></script>
<script src="<c:url value='/js/absence-form.js'/>" defer></script>
<script src="<c:url value='/js/confirm-submit.js'/>" defer></script>
</c:if>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
