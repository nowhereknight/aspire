<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- New-hire training sessions (owner, 2026-12-05): one session, many attendees, PDFs attached
     (attendance list, test results). "New session" (Training Manager, HR, ADMIN): date, topic,
     trainer, note, and the recent hires to tick (those with no training yet first). --%>
<c:set var="pageTitle" value="${t['hire.sessions']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<p class="no-print"><a class="back-link" href="<c:url value='/newhires'/>"><ic:icon name="arrow-left"/><c:out value="${t['hire.title']}"/></a></p>
<div class="page-head">
    <h1><ic:icon name="graduation-cap"/><c:out value="${t['hire.sessions']}"/></h1>
    <c:if test="${canRecord}">
        <div class="page-head-actions">
            <button type="button" class="button" data-open-dialog="session-dialog">+ <c:out value="${t['hire.newSession']}"/></button>
        </div>
    </c:if>
</div>
<p class="lead"><c:out value="${t['hire.sessionsIntro']}"/></p>

<section class="line-card">
    <c:choose>
        <c:when test="${empty sessions}"><p class="hint"><c:out value="${t['hire.noSessions']}"/></p></c:when>
        <c:otherwise>
            <table class="data" data-table-tools>
                <thead><tr>
                    <th><c:out value="${t['hire.date']}"/></th>
                    <th><c:out value="${t['hire.topic']}"/></th>
                    <th><c:out value="${t['hire.trainer']}"/></th>
                    <th class="num"><c:out value="${t['hire.attendees']}"/></th>
                    <th><c:out value="${t['hire.files']}"/></th>
                    <th></th>
                </tr></thead>
                <tbody>
                <c:forEach items="${sessions}" var="s">
                    <tr class="${s.active ? '' : 'inactive'}">
                        <td><c:out value="${s.heldOnText}"/></td>
                        <td><strong><c:out value="${s.topic}"/></strong>
                            <c:if test="${not s.active}"> <span class="badge grey"><c:out value="${t['hire.cancelled']}"/></span></c:if></td>
                        <td><c:out value="${empty s.trainerName ? '-' : s.trainerName}"/></td>
                        <td class="num"><c:out value="${s.attendeeCount}"/></td>
                        <td>
                            <span class="badge ${s.hasAttendance ? 'green' : 'grey'}"><c:out value="${t['hire.file.ATTENDANCE']}"/></span>
                            <span class="badge ${s.hasTest ? 'green' : 'grey'}"><c:out value="${t['hire.file.TEST']}"/></span>
                        </td>
                        <td><a class="button small" href="<c:url value='/newhires/training'><c:param name='id' value='${s.sessionId}'/></c:url>"><c:out value="${t['warning.open']}"/></a></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
        </c:otherwise>
    </c:choose>
</section>

<c:if test="${canRecord}">
    <dialog class="popup" id="session-dialog" aria-labelledby="session-title" ${param['new'] == '1' ? 'data-open-on-load' : ''}>
        <h2 id="session-title"><c:out value="${t['hire.newSession']}"/></h2>
        <form method="post" action="<c:url value='/newhires/trainings'/>" class="form">
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="action" value="save">
            <%@ include file="/WEB-INF/jspf/hire-session-fields.jspf" %>
            <fieldset class="hire-pick">
                <legend><c:out value="${t['hire.whoAttended']}"/></legend>
                <c:choose>
                    <c:when test="${empty hires}"><p class="hint"><c:out value="${t['hire.none']}"/></p></c:when>
                    <c:otherwise>
                        <p class="hint"><c:out value="${t['hire.whoAttendedHint']}"/></p>
                        <div class="hire-pick-list">
                            <c:forEach items="${hires}" var="h">
                                <label class="check"><input type="checkbox" name="employee" value="${h.employeeId}">
                                    <span class="pick-name"><c:out value="${h.name}"/> <span class="hint inline"><c:out value="${h.hireDateText}"/></span></span>
                                    <c:if test="${h.sessions == 0}"><span class="badge pending-approval"><c:out value="${t['hire.noTraining']}"/></span></c:if></label>
                            </c:forEach>
                        </div>
                    </c:otherwise>
                </c:choose>
            </fieldset>
            <div class="certify-actions">
                <button type="submit" class="button"><c:out value="${t['common.save']}"/></button>
                <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
            </div>
        </form>
    </dialog>
    <script src="<c:url value='/js/open-dialog.js'/>" defer></script>
</c:if>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
