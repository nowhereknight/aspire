<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- One new hire (owner, 2026-12-05): the 30 / 60 / 90-day follow-ups (supervisor's part and a
     team leader's part, each a comment + rating + signature, written in a pop-up), where the person
     worked in the last 30 days and with which team leader, and the training sessions they attended.
     Printable. --%>
<c:set var="h" value="${p.hire}"/>
<c:set var="pageTitle" value="${h.name}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<p class="no-print"><a class="back-link" href="<c:url value='/newhires'/>"><ic:icon name="arrow-left"/><c:out value="${t['hire.title']}"/></a></p>
<div class="page-head">
    <div>
        <h1><ic:icon name="user-plus"/><c:out value="${h.name}"/> <span class="chip"><c:out value="${h.associateId}"/></span></h1>
        <p class="hint">
            <c:out value="${ui:fmt1(t, 'hire.hiredOn', h.hireDateText)}"/> &middot; <c:out value="${ui:fmt1(t, 'hire.daysAgo', h.daysSince)}"/>
            <c:forEach items="${shifts}" var="s"><c:if test="${s.code == h.shiftCode}"> &middot; <c:out value="${ui:local(t, s.name)}"/></c:if></c:forEach>
            <c:if test="${not empty h.department}"> &middot; <c:out value="${h.department}"/></c:if>
        </p>
    </div>
    <div class="page-head-actions no-print">
        <a class="button secondary" href="<c:url value='/certs/worker'><c:param name='id' value='${h.employeeId}'/></c:url>"><ic:icon name="award"/><c:out value="${t['nav.certs']}"/></a>
        <button type="button" class="button secondary" data-print><ic:icon name="printer"/><c:out value="${t['record.print']}"/></button>
    </div>
</div>

<div class="hire-followups">
    <c:forEach items="${h.followups}" var="f">
        <section class="line-card hire-followup" id="followup-${f.milestone}">
            <div class="line-card-head">
                <h2><ic:icon name="calendar-check"/><c:out value="${t['hire.followup.'.concat(f.milestone)]}"/></h2>
                <c:choose>
                    <c:when test="${f.done}"><%@ include file="/WEB-INF/jspf/hire-followup-state.jspf" %></c:when>
                    <c:when test="${f.overdue}"><span class="badge red"><c:out value="${t['hire.state.OVERDUE']}"/></span></c:when>
                    <c:when test="${f.open}"><span class="badge pending-approval"><c:out value="${t['hire.state.DUE']}"/></span></c:when>
                </c:choose>
            </div>
            <p class="hint"><c:out value="${ui:fmt1(t, 'hire.dueOn', f.dueDateText)}"/><c:if test="${not f.done and f.partsDone == 1}"> &middot; <c:out value="${t['hire.oneOfTwo']}"/></c:if></p>
            <c:forEach items="${['SV', 'TL']}" var="side">
                <c:set var="part" value="${side == 'SV' ? f.sv : f.tl}"/>
                <c:set var="canWrite" value="${side == 'SV' ? f.canWriteSv : f.canWriteTl}"/>
                <div class="hire-part">
                    <h3><c:out value="${t['hire.part.'.concat(side)]}"/></h3>
                    <c:choose>
                        <c:when test="${part.done}">
                            <span class="badge rating ${fn:toLowerCase(part.rating)}"><c:out value="${t['hire.rating.'.concat(part.rating)]}"/></span>
                            <p class="warning-text"><c:out value="${part.comment}"/></p>
                            <img class="signature-img" alt="<c:out value="${t['sign.title']}"/>"
                                 src="<c:url value='/certs/signature'><c:param name='id' value='${part.signatureId}'/></c:url>">
                            <p class="hint"><c:out value="${part.byName}"/> &middot; <c:out value="${ui:ampm(t, part.at)}"/></p>
                        </c:when>
                        <c:when test="${canWrite}">
                            <button type="button" class="button small no-print" data-open-dialog="write-${f.milestone}-${side}"><ic:icon name="pencil"/><c:out value="${t['hire.write.'.concat(side)]}"/></button>
                        </c:when>
                        <c:when test="${not f.open}">
                            <p class="hint"><c:out value="${t['hire.notYet']}"/></p>
                        </c:when>
                        <c:when test="${side == 'TL' and empty p.teamLeaders}">
                            <p class="hint"><c:out value="${ui:fmt1(t, 'hire.noTeamLeader', recentDays)}"/></p>
                        </c:when>
                        <c:when test="${side == 'TL'}">
                            <p class="hint"><c:out value="${t['hire.awaitingTl']}"/> <c:out value="${p.teamLeadersText}"/></p>
                        </c:when>
                        <%-- Supervisor part (owner, 2026-12-07): the area SV of a line they worked on. --%>
                        <c:when test="${empty p.supervisors}">
                            <p class="hint"><c:out value="${ui:fmt1(t, 'hire.noSupervisor', recentDays)}"/></p>
                        </c:when>
                        <c:otherwise>
                            <p class="hint"><c:out value="${t['hire.awaitingSvName']}"/> <c:out value="${p.supervisorsText}"/></p>
                        </c:otherwise>
                    </c:choose>
                </div>
            </c:forEach>
        </section>
    </c:forEach>
</div>

<div class="warning-cards">
    <section class="line-card">
        <div class="line-card-head"><h2><ic:icon name="history"/><c:out value="${ui:fmt1(t, 'hire.recentWork', recentDays)}"/></h2></div>
        <c:choose>
            <c:when test="${empty p.recentWork}"><p class="hint"><c:out value="${t['hire.noRecentWork']}"/></p></c:when>
            <c:otherwise>
                <table class="data">
                    <thead><tr>
                        <th><c:out value="${t['hire.lineSection']}"/></th>
                        <th class="num"><c:out value="${t['hire.days']}"/></th>
                        <th><c:out value="${t['hire.lastDay']}"/></th>
                        <th><c:out value="${t['hire.teamLeader']}"/></th>
                    </tr></thead>
                    <tbody>
                    <c:forEach items="${p.recentWork}" var="w">
                        <tr>
                            <td><c:out value="${w.lineName}"/> &middot; <c:out value="${w.sectionName}"/></td>
                            <td class="num"><c:out value="${w.days}"/></td>
                            <td><c:out value="${w.lastDate}"/></td>
                            <td><c:out value="${empty w.teamLeaderName ? '-' : w.teamLeaderName}"/></td>
                        </tr>
                    </c:forEach>
                    </tbody>
                </table>
            </c:otherwise>
        </c:choose>
    </section>
    <section class="line-card">
        <div class="line-card-head">
            <h2><ic:icon name="graduation-cap"/><c:out value="${t['hire.initialTraining']}"/></h2>
            <c:if test="${canRecord}"><a class="button small no-print" href="<c:url value='/newhires/trainings'><c:param name='new' value='1'/></c:url>">+ <c:out value="${t['hire.newSession']}"/></a></c:if>
        </div>
        <c:choose>
            <c:when test="${empty p.sessions}"><p class="notice warn"><ic:icon name="triangle-alert"/><c:out value="${t['hire.noTrainingYet']}"/></p></c:when>
            <c:otherwise>
                <table class="data">
                    <thead><tr>
                        <th><c:out value="${t['hire.date']}"/></th>
                        <th><c:out value="${t['hire.topic']}"/></th>
                        <th class="num"><c:out value="${t['hire.files']}"/></th>
                        <th></th>
                    </tr></thead>
                    <tbody>
                    <c:forEach items="${p.sessions}" var="s">
                        <tr>
                            <td><c:out value="${s.heldOnText}"/></td>
                            <td><c:out value="${s.topic}"/><c:if test="${not empty s.trainerName}"><br><span class="hint inline"><c:out value="${s.trainerName}"/></span></c:if></td>
                            <td class="num"><c:out value="${s.fileCount}"/></td>
                            <td><a class="button small" href="<c:url value='/newhires/training'><c:param name='id' value='${s.sessionId}'/></c:url>"><c:out value="${t['warning.open']}"/></a></td>
                        </tr>
                    </c:forEach>
                    </tbody>
                </table>
            </c:otherwise>
        </c:choose>
    </section>
</div>

<%-- The write pop-ups (one per part this user may write). --%>
<c:set var="anyForm" value="${false}"/>
<c:forEach items="${h.followups}" var="f">
    <c:forEach items="${['SV', 'TL']}" var="side">
        <c:if test="${side == 'SV' ? f.canWriteSv : f.canWriteTl}">
            <c:set var="anyForm" value="${true}"/>
            <dialog class="popup" id="write-${f.milestone}-${side}" aria-labelledby="write-title-${f.milestone}-${side}">
                <h2 id="write-title-${f.milestone}-${side}"><c:out value="${t['hire.followup.'.concat(f.milestone)]}"/>: <c:out value="${t['hire.part.'.concat(side)]}"/></h2>
                <p class="hint"><c:out value="${h.name}"/></p>
                <form method="post" action="<c:url value='/newhires/hire'/>" class="form">
                    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                    <input type="hidden" name="id" value="<c:out value='${h.employeeId}'/>">
                    <input type="hidden" name="milestone" value="<c:out value='${f.milestone}'/>">
                    <input type="hidden" name="part" value="${side}">
                    <fieldset class="radio-row">
                        <legend><c:out value="${t['hire.rating']}"/></legend>
                        <c:forEach items="${ratings}" var="r">
                            <label class="check"><input type="radio" name="rating" value="${r}" required> <c:out value="${t['hire.rating.'.concat(r)]}"/></label>
                        </c:forEach>
                    </fieldset>
                    <label for="comment-${f.milestone}-${side}"><c:out value="${t['hire.comment']}"/></label>
                    <textarea id="comment-${f.milestone}-${side}" name="comment" rows="5" maxlength="2000" required
                              placeholder="<c:out value="${t['hire.commentHint']}"/>"></textarea>
                    <c:set var="sigLabel" value="${t['training.yourSignature']}"/>
                    <%@ include file="/WEB-INF/jspf/signature-pad.jspf" %>
                    <div class="certify-actions">
                        <button type="submit" class="button"><c:out value="${t['common.save']}"/></button>
                        <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
                    </div>
                </form>
            </dialog>
        </c:if>
    </c:forEach>
</c:forEach>
<c:if test="${anyForm}">
    <script src="<c:url value='/js/open-dialog.js'/>" defer></script>
    <script src="<c:url value='/js/signature-pad.js'/>" defer></script>
</c:if>
<script src="<c:url value='/js/print-button.js'/>" defer></script>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
