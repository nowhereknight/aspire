<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Shifts and their break windows (ADMIN). During a break the crew of a line is on
     break; a line that keeps running is staffed with lunch cover (roster screen). --%>
<c:set var="pageTitle" value="${t['nav.shifts']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<h1><c:out value="${t['nav.shifts']}"/></h1>
<p class="lead"><c:out value="${t['shifts.intro']}"/></p>

<c:forEach items="${shifts}" var="sv">
    <section class="roster-section">
        <h2><c:out value="${ui:local(t, sv.shift.name)}"/> <span class="hint inline"><c:out value="${ui:ampm(t, sv.startTime)}"/>&ndash;<c:out value="${ui:ampm(t, sv.endTime)}"/></span></h2>

        <c:forEach items="${sv.breaks}" var="b">
            <form method="post" action="<c:url value='/admin/shifts'/>" class="form break-form ${b.active ? '' : 'inactive'}">
                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                <input type="hidden" name="action" value="update">
                <input type="hidden" name="break" value="<c:out value='${b.breakId}'/>">
                <div class="break-fields">
                    <div><label for="en-${b.breakId}"><c:out value="${t['shifts.nameEn']}"/></label>
                        <input id="en-${b.breakId}" name="nameEn" type="text" maxlength="50" required value="<c:out value='${b.name}'/>"></div>
                    <div><label for="es-${b.breakId}"><c:out value="${t['shifts.nameEs']}"/></label>
                        <input id="es-${b.breakId}" name="nameEs" type="text" maxlength="50" value="<c:out value="${b.name.get('es')}"/>"></div>
                    <div><label for="ko-${b.breakId}"><c:out value="${t['shifts.nameKo']}"/></label>
                        <input id="ko-${b.breakId}" name="nameKo" type="text" maxlength="50" value="<c:out value="${b.name.get('ko')}"/>"></div>
                    <div><label for="s-${b.breakId}"><c:out value="${t['roster.from']}"/></label>
                        <input id="s-${b.breakId}" name="start" type="time" required value="<c:out value='${b.startTime}'/>"></div>
                    <div><label for="e-${b.breakId}"><c:out value="${t['roster.to']}"/></label>
                        <input id="e-${b.breakId}" name="end" type="time" required value="<c:out value='${b.endTime}'/>"></div>
                </div>
                <label class="check"><input type="checkbox" name="active" value="Y" ${b.active ? 'checked' : ''}> <c:out value="${t['shifts.active']}"/></label>
                <button type="submit" class="button small"><c:out value="${t['common.save']}"/></button>
            </form>
        </c:forEach>
        <c:if test="${empty sv.breaks}"><p><c:out value="${t['shifts.noBreaks']}"/></p></c:if>

        <h3><c:out value="${t['shifts.addBreak']}"/></h3>
        <form method="post" action="<c:url value='/admin/shifts'/>" class="form break-form">
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="action" value="add">
            <input type="hidden" name="shift" value="<c:out value='${sv.shift.code}'/>">
            <div class="break-fields">
                <div><label for="en-new-${sv.shift.code}"><c:out value="${t['shifts.nameEn']}"/></label>
                    <input id="en-new-${sv.shift.code}" name="nameEn" type="text" maxlength="50" required></div>
                <div><label for="es-new-${sv.shift.code}"><c:out value="${t['shifts.nameEs']}"/></label>
                    <input id="es-new-${sv.shift.code}" name="nameEs" type="text" maxlength="50"></div>
                <div><label for="ko-new-${sv.shift.code}"><c:out value="${t['shifts.nameKo']}"/></label>
                    <input id="ko-new-${sv.shift.code}" name="nameKo" type="text" maxlength="50"></div>
                <div><label for="s-new-${sv.shift.code}"><c:out value="${t['roster.from']}"/></label>
                    <input id="s-new-${sv.shift.code}" name="start" type="time" required></div>
                <div><label for="e-new-${sv.shift.code}"><c:out value="${t['roster.to']}"/></label>
                    <input id="e-new-${sv.shift.code}" name="end" type="time" required></div>
            </div>
            <button type="submit" class="button small"><c:out value="${t['shifts.add']}"/></button>
        </form>
    </section>
</c:forEach>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
