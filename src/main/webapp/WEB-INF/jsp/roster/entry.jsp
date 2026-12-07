<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Change one slot of a roster. Sections only: a section's stations are fixed by the
     plant structure and listed after its name.
       1. Section and from-to times of this slot.
       2. Rotation: from a time, this person moves to another section (or leaves the line)
          and/or someone else takes their place until the end of the slot.
       3. Remove the slot.
     Cover slots (people from another line during a break) can only be removed. --%>
<c:set var="pageTitle" value="${v.entry.name}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>
<script src="<c:url value='/js/person-picker.js'/>" defer></script>

<p><a class="back-link" href="<c:url value='${back}'/>"><ic:icon name="arrow-left"/><c:out value="${v.line.name}"/> &middot; <c:out value="${v.day.workDateText}"/></a></p>
<h1><ic:icon name="user"/><c:out value="${v.entry.associateId}"/> &middot; <c:out value="${v.entry.name}"/></h1>
<p class="lead">
    <c:out value="${v.entry.wholeShift ? t['roster.wholeShift'] : ui:ampm(t, v.entry.fromText).concat('–').concat(ui:ampm(t, v.entry.toText))}"/>
    <c:if test="${v.entry.cover}"> &middot; <span class="badge blue"><c:out value="${t['roster.coverTitle']}"/></span></c:if>
</p>

<c:if test="${not v.entry.cover}">
    <%-- ---------- 1. section and times ---------- --%>
    <h2><c:out value="${t['roster.slotTitle']}"/></h2>
    <form method="post" action="<c:url value='/roster/entry'/>" class="form narrow">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <input type="hidden" name="id" value="<c:out value='${v.entry.assignmentId}'/>">
        <input type="hidden" name="action" value="update">

        <label for="section"><c:out value="${t['certs.section']}"/></label>
        <select id="section" name="section">
            <c:forEach items="${v.sections}" var="b">
                <option value="<c:out value='${b.section.sectionId}'/>" ${b.section.sectionId == v.entry.sectionId ? 'selected' : ''}>
                    <c:if test="${b.subline}"><c:out value="${b.lineName}"/> &middot; </c:if><c:out value="${b.section.name}"/><c:if test="${not empty b.section.stationNames}"> (<c:out value="${b.section.stationNames}"/>)</c:if></option>
            </c:forEach>
        </select>

        <div class="time-pair">
            <div>
                <label for="from"><c:out value="${t['roster.from']}"/></label>
                <input id="from" name="from" type="time" value="<c:out value='${v.entry.fromText}'/>" required>
            </div>
            <div>
                <label for="to"><c:out value="${t['roster.to']}"/></label>
                <input id="to" name="to" type="time" value="<c:out value='${v.entry.toText}'/>" required>
            </div>
        </div>
        <p class="hint"><c:out value="${ui:fmt2(t, 'roster.shiftTimes', ui:ampm(t, v.shiftFrom), ui:ampm(t, v.shiftTo))}"/></p>

        <button type="submit" class="button"><c:out value="${t['common.save']}"/></button>
    </form>

    <%-- ---------- 2. rotation ---------- --%>
    <h2><c:out value="${t['roster.rotateTitle']}"/></h2>
    <p class="hint"><c:out value="${t['roster.rotateHelp']}"/></p>
    <form method="post" action="<c:url value='/roster/entry'/>" class="form narrow" id="rotate-form">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <input type="hidden" name="id" value="<c:out value='${v.entry.assignmentId}'/>">
        <input type="hidden" name="action" value="rotate">

        <label for="at"><c:out value="${t['roster.rotateAt']}"/></label>
        <input id="at" name="at" type="time" required>

        <label for="toSection"><c:out value="${ui:fmt1(t, 'roster.rotateMovesTo', v.entry.firstName)}"/></label>
        <select id="toSection" name="toSection">
            <option value=""><c:out value="${t['roster.rotateLeaves']}"/></option>
            <c:forEach items="${v.sections}" var="b">
                <c:if test="${b.section.sectionId != v.entry.sectionId}">
                    <option value="<c:out value='${b.section.sectionId}'/>">
                        <c:if test="${b.subline}"><c:out value="${b.lineName}"/> &middot; </c:if><c:out value="${b.section.name}"/><c:if test="${not empty b.section.stationNames}"> (<c:out value="${b.section.stationNames}"/>)</c:if></option>
                </c:if>
            </c:forEach>
        </select>

        <label for="replacement"><c:out value="${t['roster.rotateReplacement']}"/></label>
        <input type="hidden" id="pick-replacement" name="pick" value="">
        <input id="replacement" name="employee" type="text" maxlength="120" autocomplete="off"
               placeholder="<c:out value="${t['roster.addId']}"/>"
               data-picker-url="<c:url value='/roster/people'><c:param name='roster' value='${v.day.rosterId}'/></c:url>"
               data-pick-field="pick-replacement" data-empty-text="<c:out value="${t['roster.noMatch']}"/>"
               data-picked-text="<c:out value="${t['roster.pickPickedHere']}"/>">
        <p class="hint"><c:out value="${t['roster.rotateReplacementHint']}"/></p>

        <button type="submit" class="button"><c:out value="${t['roster.rotate']}"/></button>
    </form>
</c:if>

<%-- ---------- 3. remove ---------- --%>
<div class="action-box danger">
    <form method="post" action="<c:url value='/roster/entry'/>" class="form narrow">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <input type="hidden" name="id" value="<c:out value='${v.entry.assignmentId}'/>">
        <input type="hidden" name="action" value="remove">
        <p class="hint"><c:out value="${v.entry.cover ? t['roster.removeCoverHint'] : t['roster.removeHint']}"/></p>
        <button type="submit" class="button danger"><c:out value="${t['roster.remove']}"/></button>
    </form>
</div>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
