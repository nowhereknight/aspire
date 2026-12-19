<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- One quality defect (owner, 2026-12-11): category + type, lines, section / station, then every
     occurrence (the first time and each recurrence, newest first) with where it was found, description,
     possible root cause, pictures and signatures: the TL and SV of each line on each shift, then the team
     members. A TL / SV signs here ("Sign" signs every place of theirs on that occurrence) and opens the
     tablet page where the team members working now sign. QUALITY / ADMIN, at any time (owner): edit the
     defect or an occurrence, record a recurrence, add / remove pictures, discard an occurrence or the whole
     report (kept for the record). Everyone: "Print record". --%>
<%-- Floor trainings (owner, 2026-12-11): a GENERAL training shows its title, no category, where found or root
     cause; "Repeat the training" instead of "Record a recurrence". --%>
<c:set var="qGeneral" value="${d.general}"/>
<c:set var="typeText" value="${qGeneral ? d.title : t['quality.type.'.concat(d.typeCode)]}"/>
<c:set var="pageTitle" value="${typeText}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>
<c:set var="canChange" value="${d.canRecord and not d.discarded}"/>

<p class="no-print"><a class="back-link" href="<c:url value='/quality'><c:if test="${qGeneral}"><c:param name='kind' value='GENERAL'/></c:if></c:url>"><ic:icon name="arrow-left"/><c:out value="${qGeneral ? t['floor.generalTitle'] : t['quality.title']}"/></a></p>
<div class="page-head">
    <div>
        <h1><ic:icon name="${qGeneral ? 'hard-hat' : 'clipboard-x'}"/><c:out value="${typeText}"/> <span class="hint inline">#<c:out value="${d.defectId}"/></span>
            <c:if test="${d.recurrences > 0}"><span class="badge recur"><ic:icon name="repeat"/><c:out value="${ui:fmt1(t, qGeneral ? 'floor.repeats' : 'quality.recurrences', d.recurrences)}"/></span></c:if>
            <c:if test="${d.critical}"><span class="badge critical"><c:out value="${t['quality.criticalBadge']}"/></span></c:if>
            <c:if test="${d.discarded}"><span class="badge grey"><c:out value="${t['quality.discardedBadge']}"/></span></c:if></h1>
        <c:if test="${d.critical and not d.discarded}"><p class="hint"><c:out value="${qGeneral ? t['floor.criticalExplain'] : t['quality.criticalExplain']}"/></p></c:if>
        <p class="quality-line-chips">
            <c:if test="${not qGeneral}"><span class="badge quality-cat"><c:out value="${t['quality.cat.'.concat(d.categoryCode)]}"/></span></c:if>
            <c:forEach items="${d.lines}" var="l"><span class="chip"><c:out value="${l.name}"/></span></c:forEach>
        </p>
        <c:if test="${not empty d.sectionName}">
            <p class="quality-place"><strong><c:out value="${t['quality.place']}"/>:</strong>
                <c:out value="${d.sectionLineName}"/>: <c:out value="${d.sectionName}"/><c:if test="${not empty d.stationName}"> &middot; <c:out value="${d.stationName}"/></c:if></p>
        </c:if>
        <p class="hint"><c:out value="${ui:fmt2(t, 'quality.recordedBy', d.createdByName, ui:ampm(t, d.createdAt))}"/></p>
    </div>
    <div class="page-head-actions no-print">
        <a class="button outline" href="<c:url value='/quality/record'><c:param name='id' value='${d.defectId}'/></c:url>"><ic:icon name="printer"/><c:out value="${t['quality.printRecord']}"/></a>
        <c:if test="${canChange}">
            <button type="button" class="button outline" data-open-dialog="edit-dialog"><ic:icon name="pencil"/><c:out value="${qGeneral ? t['floor.edit'] : t['quality.edit']}"/></button>
            <button type="button" class="button" data-open-dialog="recur-dialog"><ic:icon name="repeat"/><c:out value="${qGeneral ? t['floor.repeat'] : t['quality.recordRecurrence']}"/></button>
            <button type="button" class="button outline danger-text" data-open-dialog="discard-dialog"><ic:icon name="trash-2"/><c:out value="${qGeneral ? t['floor.discard'] : t['quality.discard']}"/></button>
        </c:if>
    </div>
</div>
<c:if test="${d.discarded}">
    <p class="notice warn"><c:out value="${ui:fmt3(t, 'quality.discardedBanner', d.discardedByName, ui:ampm(t, d.discardedAt), d.discardNote)}"/></p>
</c:if>

<c:forEach items="${d.occurrences}" var="o">
    <section class="line-card quality-occ ${o.discarded ? 'discarded' : ''}" id="occ-${o.occurrenceId}">
        <div class="line-card-head">
            <h2>
                <c:choose>
                    <c:when test="${o.discarded}"><span class="badge grey"><c:out value="${t['quality.discardedBadge']}"/></span></c:when>
                    <c:when test="${o.number > 1}"><span class="badge recur"><ic:icon name="repeat"/><c:out value="${ui:fmt1(t, qGeneral ? 'floor.roundN' : 'quality.recurrenceN', qGeneral ? o.number : o.number - 1)}"/></span></c:when>
                    <c:otherwise><span class="badge grey"><c:out value="${qGeneral ? t['floor.firstRound'] : t['quality.firstTime']}"/></span></c:otherwise>
                </c:choose>
                <c:out value="${o.occurredOnText}"/>
                <c:if test="${not empty o.foundAt}"><span class="badge found"><ic:icon name="map-pin"/><c:out value="${t['quality.found.'.concat(o.foundAt)]}"/></span></c:if>
            </h2>
            <div class="quality-occ-actions">
                <span class="hint"><c:out value="${ui:fmt2(t, 'quality.recordedBy', o.recordedByName, ui:ampm(t, o.recordedAt))}"/></span>
                <c:if test="${canChange and not o.discarded}">
                    <button type="button" class="button outline small no-print" data-open-dialog="occ-edit-${o.occurrenceId}"><ic:icon name="pencil"/><c:out value="${t['quality.editOccurrence']}"/></button>
                    <c:if test="${d.occurrenceCount > 1}">
                        <button type="button" class="button outline danger-text small no-print" data-open-dialog="occ-discard-${o.occurrenceId}"><ic:icon name="trash-2"/><c:out value="${t['quality.discardOccurrence']}"/></button>
                    </c:if>
                </c:if>
            </div>
        </div>
        <c:if test="${o.discarded}">
            <p class="notice warn"><c:out value="${ui:fmt3(t, 'quality.discardedBanner', o.discardedByName, ui:ampm(t, o.discardedAt), o.discardNote)}"/></p>
        </c:if>
        <dl class="quality-facts">
            <dt><c:out value="${t['quality.description']}"/></dt><dd><c:out value="${o.description}"/></dd>
            <c:if test="${not qGeneral}"><dt><c:out value="${t['quality.rootCause']}"/></dt><dd><c:out value="${o.rootCause}"/></dd></c:if>
        </dl>

        <%-- Pictures (big, owner): tap one to see it full size; QUALITY / ADMIN may remove one (kept). --%>
        <c:if test="${not empty o.pictureIds}">
            <div class="quality-pics">
                <c:forEach items="${o.pictureIds}" var="pid">
                    <figure>
                        <a href="<c:url value='/quality/picture'><c:param name='id' value='${pid}'/></c:url>" target="_blank" rel="noopener">
                            <img src="<c:url value='/quality/picture'><c:param name='id' value='${pid}'/></c:url>" alt="<c:out value="${t['quality.picture']}"/>" loading="lazy">
                        </a>
                        <c:if test="${canChange and not o.discarded}">
                            <form method="post" action="<c:url value='/quality/defect'/>" class="no-print" data-confirm="<c:out value="${t['quality.removePictureConfirm']}"/>">
                                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                <input type="hidden" name="id" value="${d.defectId}">
                                <input type="hidden" name="action" value="removePicture">
                                <input type="hidden" name="occurrence" value="${o.occurrenceId}">
                                <input type="hidden" name="picture" value="${pid}">
                                <button type="submit" class="text-button"><ic:icon name="trash-2"/><c:out value="${t['quality.removePicture']}"/></button>
                            </form>
                            <c:set var="needConfirm" value="${true}"/>
                        </c:if>
                    </figure>
                </c:forEach>
            </div>
        </c:if>
        <c:if test="${canChange and not o.discarded and fn:length(o.pictureIds) < 10}">
            <form method="post" action="<c:url value='/quality/defect'/>" enctype="multipart/form-data" class="quality-addpics no-print">
                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                <input type="hidden" name="id" value="${d.defectId}">
                <input type="hidden" name="action" value="pictures">
                <input type="hidden" name="occurrence" value="${o.occurrenceId}">
                <label class="hint" for="pics-${o.occurrenceId}"><ic:icon name="image"/><c:out value="${t['quality.addPictures']}"/></label>
                <input id="pics-${o.occurrenceId}" name="pictures" type="file" multiple accept="image/png,image/jpeg" required>
                <button type="submit" class="button secondary small"><ic:icon name="upload"/><c:out value="${t['quality.upload']}"/></button>
            </form>
        </c:if>

        <%-- TL and SV signatures: one row per line + shift. --%>
        <h3><ic:icon name="clipboard-check"/><c:out value="${t['quality.leaderSigns']}"/>
            <span class="badge ${o.leadersDone ? 'green' : 'pending-approval'}"><c:out value="${ui:fmt2(t, 'quality.xOfY', o.slotsSigned, o.slotsNeeded)}"/></span></h3>
        <table class="data quality-slots">
            <thead><tr>
                <th><c:out value="${t['quality.line']}"/></th>
                <th><c:out value="${t['quality.shift']}"/></th>
                <th><c:out value="${t['role.TL']}"/></th>
                <th><c:out value="${t['role.SV']}"/></th>
            </tr></thead>
            <tbody>
            <c:forEach items="${o.slots}" var="tl" step="2" varStatus="st">
                <c:set var="sv" value="${o.slots[st.index + 1]}"/>
                <tr>
                    <td><c:out value="${tl.lineName}"/></td>
                    <td><c:out value="${ui:local(t, shiftNames[tl.shiftCode])}"/></td>
                    <c:forEach items="${[tl, sv]}" var="s">
                        <td class="quality-slot">
                            <c:choose>
                                <c:when test="${s.signed}">
                                    <img class="signature-img small" alt="<c:out value="${t['sign.title']}"/>"
                                         src="<c:url value='/certs/signature'><c:param name='id' value='${s.signatureId}'/></c:url>">
                                    <span class="slot-who"><ic:icon name="circle-check"/><c:out value="${s.signedByName}"/></span>
                                    <span class="hint inline"><c:out value="${ui:ampm(t, s.signedAt)}"/></span>
                                </c:when>
                                <c:when test="${s.unassigned}"><span class="hint inline"><c:out value="${s.role == 'TL' ? t['quality.noTl'] : t['quality.noSv']}"/></span></c:when>
                                <c:otherwise>
                                    <span class="badge ${s.canSign ? 'pending-approval' : 'grey'}"><c:out value="${s.canSign ? t['quality.yourSignature'] : t['quality.awaiting']}"/></span>
                                    <span class="slot-who"><c:out value="${s.expectedName}"/></span>
                                </c:otherwise>
                            </c:choose>
                        </td>
                    </c:forEach>
                </tr>
            </c:forEach>
            </tbody>
        </table>

        <c:if test="${o.mySlotOpen}">
            <form method="post" action="<c:url value='/quality/defect'/>" class="form quality-sign no-print">
                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                <input type="hidden" name="id" value="${d.defectId}">
                <input type="hidden" name="action" value="sign">
                <input type="hidden" name="occurrence" value="${o.occurrenceId}">
                <p class="hint"><c:out value="${t['quality.signHelp']}"/></p>
                <c:set var="sigLabel" value="${t['quality.yourSignatureTitle']}"/>
                <%@ include file="/WEB-INF/jspf/signature-pad.jspf" %>
                <div class="certify-actions">
                    <button type="submit" class="button"><ic:icon name="pencil"/><c:out value="${t['quality.signButton']}"/></button>
                </div>
            </form>
            <c:set var="needPad" value="${true}"/>
        </c:if>

        <%-- Team members: who signed, who of the crews asked still has to. --%>
        <div class="quality-workers-head">
            <h3><ic:icon name="users"/><c:out value="${t['quality.workerSigns']}"/>
                <span class="badge ${o.workersToSign == 0 ? 'green' : 'pending-approval'}"><c:out value="${ui:fmt1(t, 'quality.nSigned', o.workersSigned)}"/><c:if test="${o.workersToSign > 0}"> &middot; <c:out value="${ui:fmt1(t, 'quality.nToSign', o.workersToSign)}"/></c:if></span></h3>
            <c:if test="${o.canAskWorkers}">
                <a class="button no-print" href="<c:url value='/quality/signoff'><c:param name='occurrence' value='${o.occurrenceId}'/></c:url>"><ic:icon name="users"/><c:out value="${t['quality.askWorkers']}"/></a>
            </c:if>
        </div>
        <c:if test="${not o.discarded}"><p class="hint"><c:out value="${t['quality.crewsHint']}"/></p></c:if>
        <div class="quality-worker-cols">
            <div>
                <h4><c:out value="${t['quality.stillToSign']}"/></h4>
                <c:choose>
                    <c:when test="${empty o.toSign}"><p class="hint"><c:out value="${t['quality.nobodyToSign']}"/></p></c:when>
                    <c:otherwise>
                        <ul class="quality-people">
                            <c:forEach items="${o.toSign}" var="p">
                                <li><strong><c:out value="${p.name}"/></strong><c:if test="${p.later}"> <span class="badge yellow"><c:out value="${t['quality.later']}"/></span></c:if>
                                    <span class="hint inline"><c:out value="${p.lineName}"/> &middot; <c:out value="${p.sectionName}"/> &middot; <c:out value="${p.workDate}"/> <c:out value="${ui:local(t, shiftNames[p.shiftCode])}"/></span></li>
                            </c:forEach>
                        </ul>
                    </c:otherwise>
                </c:choose>
            </div>
            <div>
                <h4><c:out value="${t['quality.signedList']}"/></h4>
                <c:choose>
                    <c:when test="${empty o.workerSigns}"><p class="hint"><c:out value="${t['quality.nobodySigned']}"/></p></c:when>
                    <c:otherwise>
                        <ul class="quality-people signed">
                            <c:forEach items="${o.workerSigns}" var="w">
                                <li>
                                    <img class="signature-img small" alt="<c:out value="${t['sign.title']}"/>"
                                         src="<c:url value='/quality/signature'><c:param name='id' value='${w.signId}'/></c:url>">
                                    <span><strong><c:out value="${w.name}"/></strong>
                                        <span class="hint inline"><c:out value="${w.lineName}"/> &middot; <c:out value="${ui:ampm(t, w.signedAt)}"/> &middot; <c:out value="${ui:fmt1(t, 'quality.askedBy', w.requestedByName)}"/></span></span>
                                </li>
                            </c:forEach>
                        </ul>
                    </c:otherwise>
                </c:choose>
            </div>
        </div>
    </section>
    <%-- Edit / discard this occurrence (QUALITY / ADMIN). --%>
    <c:if test="${canChange and not o.discarded}">
        <dialog class="popup" id="occ-edit-${o.occurrenceId}" aria-labelledby="occ-edit-title-${o.occurrenceId}">
            <h2 id="occ-edit-title-${o.occurrenceId}"><ic:icon name="pencil"/><c:out value="${qGeneral ? t['floor.editRoundTitle'] : t['quality.editOccTitle']}"/></h2>
            <form method="post" action="<c:url value='/quality/defect'/>" class="form">
                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                <input type="hidden" name="id" value="${d.defectId}">
                <input type="hidden" name="action" value="editOccurrence">
                <input type="hidden" name="occurrence" value="${o.occurrenceId}">
                <c:set var="qop" value="o${o.occurrenceId}"/>
                <c:set var="qOn" value="${o.occurredOnText}"/>
                <c:set var="qFound" value="${o.foundAt}"/>
                <c:set var="qDesc" value="${o.description}"/>
                <c:set var="qCause" value="${o.rootCause}"/>
                <%@ include file="/WEB-INF/jspf/quality-occurrence-fields.jspf" %>
                <div class="certify-actions">
                    <button type="submit" class="button"><c:out value="${t['warning.saveChanges']}"/></button>
                    <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
                </div>
            </form>
        </dialog>
        <c:if test="${d.occurrenceCount > 1}">
            <dialog class="popup" id="occ-discard-${o.occurrenceId}" aria-labelledby="occ-discard-title-${o.occurrenceId}">
                <h2 id="occ-discard-title-${o.occurrenceId}"><ic:icon name="trash-2"/><c:out value="${qGeneral ? t['floor.discardRoundTitle'] : t['quality.discardOccTitle']}"/></h2>
                <p class="hint"><c:out value="${t['quality.discardOccHelp']}"/></p>
                <form method="post" action="<c:url value='/quality/defect'/>" class="form">
                    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                    <input type="hidden" name="id" value="${d.defectId}">
                    <input type="hidden" name="action" value="discardOccurrence">
                    <input type="hidden" name="occurrence" value="${o.occurrenceId}">
                    <label for="od-note-${o.occurrenceId}"><c:out value="${t['quality.discardNote']}"/></label>
                    <textarea id="od-note-${o.occurrenceId}" name="note" rows="3" maxlength="1000" required></textarea>
                    <div class="certify-actions">
                        <button type="submit" class="button danger"><ic:icon name="trash-2"/><c:out value="${t['quality.discardButton']}"/></button>
                        <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
                    </div>
                </form>
            </dialog>
        </c:if>
    </c:if>
</c:forEach>
<c:if test="${needPad}"><script src="<c:url value='/js/signature-pad.js'/>" defer></script></c:if>
<c:if test="${needConfirm}"><script src="<c:url value='/js/confirm-submit.js'/>" defer></script></c:if>

<c:if test="${canChange}">
    <dialog class="popup" id="recur-dialog" aria-labelledby="recur-title">
        <h2 id="recur-title"><ic:icon name="repeat"/><c:out value="${qGeneral ? t['floor.repeat'] : t['quality.recordRecurrence']}"/></h2>
        <p class="hint"><c:out value="${qGeneral ? t['floor.repeatHelp'] : t['quality.recurHelp']}"/></p>
        <form method="post" action="<c:url value='/quality/defect'/>" enctype="multipart/form-data" class="form">
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="id" value="${d.defectId}">
            <input type="hidden" name="action" value="recur">
            <c:set var="qop" value="r"/>
            <c:set var="qOn" value=""/>
            <c:set var="qFound" value=""/>
            <c:set var="qDesc" value=""/>
            <c:set var="qCause" value=""/>
            <%@ include file="/WEB-INF/jspf/quality-occurrence-fields.jspf" %>
            <label for="r-pics"><ic:icon name="image"/><c:out value="${t['quality.pictures']}"/></label>
            <input id="r-pics" name="pictures" type="file" multiple accept="image/png,image/jpeg">
            <p class="hint"><c:out value="${t['quality.picturesHint']}"/></p>
            <div class="certify-actions">
                <button type="submit" class="button"><ic:icon name="check"/><c:out value="${qGeneral ? t['floor.saveRepeat'] : t['quality.saveRecurrence']}"/></button>
                <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
            </div>
        </form>
    </dialog>
    <dialog class="popup" id="edit-dialog" aria-labelledby="edit-title">
        <h2 id="edit-title"><ic:icon name="pencil"/><c:out value="${qGeneral ? t['floor.edit'] : t['quality.edit']}"/></h2>
        <form method="post" action="<c:url value='/quality/defect'/>" class="form">
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="id" value="${d.defectId}">
            <input type="hidden" name="action" value="edit">
            <c:set var="qfp" value="e"/>
            <c:set var="qTitle" value="${d.title}"/>
            <c:set var="qCat" value="${d.categoryCode}"/>
            <c:set var="qType" value="${d.typeCode}"/>
            <c:set var="qSection" value="${d.sectionId}"/>
            <c:set var="qStation" value="${d.stationId}"/>
            <c:set var="qCritical" value="${d.critical}"/>
            <%@ include file="/WEB-INF/jspf/quality-defect-fields.jspf" %>
            <p class="hint"><c:out value="${t['quality.editHint']}"/></p>
            <div class="certify-actions">
                <button type="submit" class="button"><c:out value="${t['warning.saveChanges']}"/></button>
                <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
            </div>
        </form>
    </dialog>
    <dialog class="popup" id="discard-dialog" aria-labelledby="discard-title">
        <h2 id="discard-title"><ic:icon name="trash-2"/><c:out value="${qGeneral ? t['floor.discardTitle'] : t['quality.discardTitle']}"/></h2>
        <p class="hint"><c:out value="${t['quality.discardHelp']}"/></p>
        <form method="post" action="<c:url value='/quality/defect'/>" class="form">
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="id" value="${d.defectId}">
            <input type="hidden" name="action" value="discard">
            <label for="d-note"><c:out value="${t['quality.discardNote']}"/></label>
            <textarea id="d-note" name="note" rows="3" maxlength="1000" required></textarea>
            <div class="certify-actions">
                <button type="submit" class="button danger"><ic:icon name="trash-2"/><c:out value="${t['quality.discardButton']}"/></button>
                <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
            </div>
        </form>
    </dialog>
    <script src="<c:url value='/js/open-dialog.js'/>" defer></script>
</c:if>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
