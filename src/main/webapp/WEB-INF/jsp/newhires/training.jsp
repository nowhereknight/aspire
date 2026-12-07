<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- One new-hire training session (owner, 2026-12-05): details (Edit pop-up), the people who
     attended (add by ticking recent hires or by look-up; remove), and the PDFs attached
     (attendance list, test results, other; at most 10 MB each). Changes: Training Manager, HR,
     ADMIN. Everyone who may see new hires can open the PDFs. --%>
<c:set var="pageTitle" value="${s.topic}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<p class="no-print"><a class="back-link" href="<c:url value='/newhires/trainings'/>"><ic:icon name="arrow-left"/><c:out value="${t['hire.sessions']}"/></a></p>
<div class="page-head">
    <div>
        <h1><ic:icon name="graduation-cap"/><c:out value="${s.topic}"/>
            <c:if test="${not s.active}"> <span class="badge grey"><c:out value="${t['hire.cancelled']}"/></span></c:if></h1>
        <p class="hint"><c:out value="${s.heldOnText}"/><c:if test="${not empty s.trainerName}"> &middot; <c:out value="${ui:fmt1(t, 'hire.trainedBy', s.trainerName)}"/></c:if></p>
    </div>
    <c:if test="${canRecord}">
        <div class="page-head-actions no-print">
            <button type="button" class="button secondary" data-open-dialog="edit-session"><ic:icon name="pencil"/><c:out value="${t['common.edit']}"/></button>
        </div>
    </c:if>
</div>
<c:if test="${not empty s.note}"><p class="warning-text"><c:out value="${s.note}"/></p></c:if>
<p class="hint"><c:out value="${ui:fmt2(t, 'hire.recordedBy', s.createdByName, s.createdAt)}"/></p>

<div class="warning-cards">
    <section class="line-card" id="attendees">
        <div class="line-card-head"><h2><ic:icon name="users"/><c:out value="${t['hire.attendees']}"/> (<c:out value="${fn:length(s.attendees)}"/>)</h2></div>
        <c:choose>
            <c:when test="${empty s.attendees}"><p class="hint"><c:out value="${t['hire.noAttendees']}"/></p></c:when>
            <c:otherwise>
                <table class="data">
                    <thead><tr>
                        <th><c:out value="${t['warning.employee']}"/></th>
                        <th><c:out value="${t['hire.hired']}"/></th>
                        <c:if test="${canRecord}"><th class="no-print"></th></c:if>
                    </tr></thead>
                    <tbody>
                    <c:forEach items="${s.attendees}" var="a">
                        <tr>
                            <td><a href="<c:url value='/newhires/hire'><c:param name='id' value='${a.employeeId}'/></c:url>"><c:out value="${a.name}"/></a>
                                <span class="hint inline"><c:out value="${a.associateId}"/></span></td>
                            <td><c:out value="${a.hireDate}"/></td>
                            <c:if test="${canRecord}">
                                <td class="no-print">
                                    <form method="post" action="<c:url value='/newhires/training'/>" class="inline-form">
                                        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                        <input type="hidden" name="id" value="${s.sessionId}">
                                        <input type="hidden" name="action" value="removePerson">
                                        <input type="hidden" name="employee" value="${a.employeeId}">
                                        <button type="submit" class="text-button"><c:out value="${t['hire.remove']}"/></button>
                                    </form>
                                </td>
                            </c:if>
                        </tr>
                    </c:forEach>
                    </tbody>
                </table>
            </c:otherwise>
        </c:choose>
        <c:if test="${canRecord}">
            <form method="post" action="<c:url value='/newhires/training'/>" class="form hire-add no-print">
                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                <input type="hidden" name="id" value="${s.sessionId}">
                <input type="hidden" name="action" value="addPeople">
                <h3><c:out value="${t['hire.addPeople']}"/></h3>
                <c:if test="${not empty others}">
                    <div class="hire-pick-list">
                        <c:forEach items="${others}" var="h">
                            <label class="check"><input type="checkbox" name="employee" value="${h.employeeId}">
                                <span class="pick-name"><c:out value="${h.name}"/> <span class="hint inline"><c:out value="${h.hireDateText}"/></span></span>
                                <c:if test="${h.sessions == 0}"><span class="badge pending-approval"><c:out value="${t['hire.noTraining']}"/></span></c:if></label>
                        </c:forEach>
                    </div>
                </c:if>
                <label for="hire-look"><c:out value="${t['hire.lookUp']}"/></label>
                <input type="hidden" name="pick" id="hire-pick" value="">
                <input id="hire-look" name="lookup" type="text" maxlength="120" autocomplete="off"
                       placeholder="<c:out value="${t['hire.lookUpHint']}"/>" data-standalone
                       data-picker-url="<c:url value='/roster/people'/>"
                       data-pick-field="hire-pick"
                       data-empty-text="<c:out value="${t['roster.noMatch']}"/>">
                <button type="submit" class="button"><c:out value="${t['hire.addSelected']}"/></button>
            </form>
        </c:if>
    </section>

    <section class="line-card" id="files">
        <div class="line-card-head"><h2><ic:icon name="file-text"/><c:out value="${t['hire.files']}"/></h2></div>
        <c:choose>
            <c:when test="${empty s.files}"><p class="hint"><c:out value="${t['hire.noFiles']}"/></p></c:when>
            <c:otherwise>
                <table class="data">
                    <thead><tr>
                        <th><c:out value="${t['hire.fileKind']}"/></th>
                        <th><c:out value="${t['hire.file']}"/></th>
                        <th><c:out value="${t['hire.uploaded']}"/></th>
                        <c:if test="${canRecord}"><th class="no-print"></th></c:if>
                    </tr></thead>
                    <tbody>
                    <c:forEach items="${s.files}" var="f">
                        <tr>
                            <td><span class="badge"><c:out value="${t['hire.file.'.concat(f.kind)]}"/></span></td>
                            <td><a href="<c:url value='/newhires/file'><c:param name='id' value='${f.fileId}'/></c:url>" target="_blank" rel="noopener"><ic:icon name="file-text"/><c:out value="${f.fileName}"/></a>
                                <span class="hint inline"><c:out value="${f.sizeText}"/></span></td>
                            <td><c:out value="${f.uploadedByName}"/><br><span class="hint inline"><c:out value="${ui:ampm(t, f.uploadedAt)}"/></span></td>
                            <c:if test="${canRecord}">
                                <td class="no-print">
                                    <form method="post" action="<c:url value='/newhires/training'/>" class="inline-form" data-confirm="<c:out value="${t['hire.removeFileConfirm']}"/>">
                                        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                        <input type="hidden" name="id" value="${s.sessionId}">
                                        <input type="hidden" name="action" value="removeFile">
                                        <input type="hidden" name="file" value="${f.fileId}">
                                        <button type="submit" class="text-button"><c:out value="${t['hire.remove']}"/></button>
                                    </form>
                                </td>
                            </c:if>
                        </tr>
                    </c:forEach>
                    </tbody>
                </table>
            </c:otherwise>
        </c:choose>
        <c:if test="${canRecord}">
            <form method="post" action="<c:url value='/newhires/training'/>" enctype="multipart/form-data" class="form hire-add no-print">
                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                <input type="hidden" name="id" value="${s.sessionId}">
                <input type="hidden" name="action" value="addFile">
                <h3><c:out value="${t['hire.attachPdf']}"/></h3>
                <label for="file-kind"><c:out value="${t['hire.fileKind']}"/></label>
                <select id="file-kind" name="kind" required>
                    <c:forEach items="${fileKinds}" var="k">
                        <option value="${k}"><c:out value="${t['hire.file.'.concat(k)]}"/></option>
                    </c:forEach>
                </select>
                <label for="file-pdf"><c:out value="${t['hire.pdfFile']}"/></label>
                <input id="file-pdf" name="file" type="file" accept="application/pdf,.pdf" required>
                <p class="hint"><c:out value="${t['hire.pdfHint']}"/></p>
                <button type="submit" class="button"><ic:icon name="upload"/><c:out value="${t['hire.upload']}"/></button>
            </form>
        </c:if>
    </section>
</div>

<c:if test="${canRecord}">
    <dialog class="popup" id="edit-session" aria-labelledby="edit-session-title">
        <h2 id="edit-session-title"><c:out value="${t['hire.editSession']}"/></h2>
        <form method="post" action="<c:url value='/newhires/training'/>" class="form">
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="id" value="${s.sessionId}">
            <input type="hidden" name="action" value="save">
            <%@ include file="/WEB-INF/jspf/hire-session-fields.jspf" %>
            <label class="check"><input type="checkbox" name="active" value="Y" ${s.active ? 'checked' : ''}> <c:out value="${t['hire.sessionActive']}"/></label>
            <p class="hint"><c:out value="${t['hire.sessionActiveHint']}"/></p>
            <div class="certify-actions">
                <button type="submit" class="button"><c:out value="${t['common.save']}"/></button>
                <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
            </div>
        </form>
    </dialog>
    <script src="<c:url value='/js/open-dialog.js'/>" defer></script>
    <script src="<c:url value='/js/person-picker.js'/>" defer></script>
    <script src="<c:url value='/js/confirm-submit.js'/>" defer></script>
</c:if>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
