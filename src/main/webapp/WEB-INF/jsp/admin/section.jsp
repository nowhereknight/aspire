<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- One section (ADMIN): minimum qualified per shift and active switch; for each station:
     critical, "is buffing station?", "is welding/inspecting station?", "is taping/
     inspection/grinding station?", a descriptor, and active. One active station of a kind
     tags the whole section with it (owner, 2026-11-24 / 2026-12-01). Section and station
     codes are for imports only and are not shown (owner, 2026-12-01). --%>
<c:set var="pageTitle" value="${section.name}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>
<script src="<c:url value='/js/station-form.js'/>" defer></script>

<p><a class="back-link" href="<c:url value='/admin/line'><c:param name='id' value='${line.lineId}'/></c:url>"><ic:icon name="arrow-left"/><c:out value="${line.name}"/></a></p>
<h1><ic:icon name="network"/><c:out value="${section.name}"/></h1>

<%-- The section's settings are only SHOWN here; "Edit section" opens a pop-up to change
     them (owner, 2026-12-01: minimal page). --%>
<p class="section-tags">
    <c:set var="tagSection" value="${section}"/><c:set var="tagNoCritical" value="${false}"/>
    <%@ include file="/WEB-INF/jspf/section-tags.jspf" %>
    <span class="hint inline"><c:out value="${t['structure.tagsFromStations']}"/></span>
</p>
<p class="min-qualified-line">
    <span><c:out value="${t['structure.minQualified']}"/>: <strong><c:out value="${section.minQualified}"/></strong></span>
    <span class="badge ${section.active ? 'green' : 'grey'}"><c:out value="${section.active ? t['common.active'] : t['common.inactive']}"/></span>    <button type="button" class="button secondary small" data-open-dialog="section-dialog"><c:out value="${t['structure.editSection']}"/></button>
</p>
<%-- One person per section on a roster (owner, 2026-12-03). A few sections need a second
     person: a quiet text link, not a button; it can be undone the same way. --%>
<form method="post" action="<c:url value='/admin/section'/>" class="second-person">
    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
    <input type="hidden" name="id" value="<c:out value='${section.sectionId}'/>">
    <input type="hidden" name="action" value="maxPeople">
    <c:choose>
        <c:when test="${section.secondPerson}">
            <span class="hint inline"><ic:icon name="users"/><c:out value="${t['structure.twoPeople']}"/></span>
            <input type="hidden" name="value" value="1">
            <button type="submit" class="link-button"><c:out value="${t['structure.removeSecond']}"/></button>
        </c:when>
        <c:otherwise>
            <span class="hint inline"><c:out value="${t['structure.onePerson']}"/></span>
            <input type="hidden" name="value" value="2">
            <button type="submit" class="link-button"><c:out value="${t['structure.addSecond']}"/></button>
        </c:otherwise>
    </c:choose>
</form>

<%-- The pop-up: minimum qualified per shift and active / inactive. --%>
<dialog class="popup popup-small" id="section-dialog" aria-labelledby="section-dialog-title">
    <h2 id="section-dialog-title"><c:out value="${t['structure.editSection']}"/></h2>
    <p class="hint"><c:out value="${section.name}"/></p>
    <form method="post" action="<c:url value='/admin/section'/>" class="form">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <input type="hidden" name="id" value="<c:out value='${section.sectionId}'/>">
        <input type="hidden" name="action" value="settings">
        <label for="sectionName"><c:out value="${t['common.name']}"/></label>
        <input id="sectionName" name="name" type="text" maxlength="100" required value="<c:out value='${section.name}'/>">
        <label for="minQualified"><c:out value="${t['structure.minQualified']}"/></label>
        <input id="minQualified" name="minQualified" type="number" min="0" max="999" required
               inputmode="numeric" value="<c:out value='${section.minQualified}'/>">
        <p class="hint"><c:out value="${t['structure.minQualifiedHelp']}"/></p>
        <label class="check"><input type="checkbox" name="active" value="Y" ${section.active ? 'checked' : ''}>
            <c:out value="${t['structure.sectionActive']}"/></label>
        <%-- Optional (owner, 2026-12-04): may be left empty on a roster. Not for critical sections. --%>
        <label class="check"><input type="checkbox" name="optional" value="Y" ${section.optional ? 'checked' : ''}
                ${section.critical and not section.optional ? 'disabled' : ''}>
            <c:out value="${t['structure.optional']}"/></label>
        <p class="hint"><c:out value="${section.critical ? t['structure.optionalCriticalHint'] : t['structure.optionalHelp']}"/></p>
        <div class="certify-actions">
            <button type="submit" class="button"><c:out value="${t['common.save']}"/></button>
            <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
        </div>
    </form>
</dialog>
<script src="<c:url value='/js/open-dialog.js'/>" defer></script>

<h2><c:out value="${t['structure.stations']}"/></h2>
<%-- Add a station (owner, 2026-12-02); then set its details below with the others. --%>
<c:set var="inactiveStations" value="${0}"/>
<c:forEach items="${stations}" var="st"><c:if test="${not st.active}"><c:set var="inactiveStations" value="${inactiveStations + 1}"/></c:if></c:forEach>
<p class="button-row">
    <button type="button" class="button secondary small" data-open-dialog="add-station-dialog">+ <c:out value="${t['structure.addStation']}"/></button>
    <%-- Deactivated stations are hidden at first (owner, 2026-12-02). --%>
    <c:if test="${inactiveStations > 0}">
        <button type="button" class="button secondary small" data-toggle-inactive="station-table"
                data-show-text="<c:out value="${ui:fmt1(t, 'structure.showInactiveStations', inactiveStations)}"/>"
                data-hide-text="<c:out value="${t['structure.hideInactiveStations']}"/>"><c:out value="${ui:fmt1(t, 'structure.showInactiveStations', inactiveStations)}"/></button>
    </c:if>
</p>
<dialog class="popup popup-small" id="add-station-dialog" aria-labelledby="add-station-title">
    <h2 id="add-station-title"><c:out value="${t['structure.addStation']}"/></h2>
    <p class="hint"><c:out value="${section.name}"/></p>
    <form method="post" action="<c:url value='/admin/section'/>" class="form">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <input type="hidden" name="id" value="<c:out value='${section.sectionId}'/>">
        <input type="hidden" name="action" value="addStation">
        <label for="newStationName"><c:out value="${t['common.name']}"/></label>
        <input id="newStationName" name="name" type="text" maxlength="100" required>
        <p class="hint"><c:out value="${t['structure.addStationHelp']}"/></p>
        <div class="certify-actions">
            <button type="submit" class="button"><c:out value="${t['structure.addStation']}"/></button>
            <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
        </div>
    </form>
</dialog>
<c:choose>
    <c:when test="${empty stations}">
        <p><c:out value="${t['structure.noStations']}"/></p>
    </c:when>
    <c:otherwise>
        <%-- ONE form and ONE Save for every station (owner, 2026-12-01): fields <name>_<stationId>.
             Buffing / welding-inspecting / taping-inspection-grinding stations are always
             critical: Critical is then ticked and greyed out; Critical without them asks why
             (js/station-form.js; the server applies the same rules). --%>
        <form method="post" action="<c:url value='/admin/section'/>">
            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
            <input type="hidden" name="id" value="<c:out value='${section.sectionId}'/>">
            <input type="hidden" name="action" value="stations">
            <div class="table-wrap">
            <table class="data station-table hide-inactive" id="station-table">
                <thead>
                <tr>
                    <th><c:out value="${t['common.name']}"/></th>
                    <th><c:out value="${t['structure.stationDetails']}"/></th>
                </tr>
                </thead>
                <tbody>
                <c:forEach items="${stations}" var="st">
                    <c:set var="sid" value="${st.stationId}"/>
                    <tr class="${st.active ? '' : 'inactive'}">
                        <td><strong><c:out value="${st.name}"/></strong>
                            <c:if test="${not empty st.descriptor}"><br><span class="hint inline"><c:out value="${st.descriptor}"/></span></c:if>
                            <c:if test="${not empty st.criticalReason}"><br><span class="hint inline"><c:out value="${ui:fmt1(t, 'structure.criticalBecause', st.criticalReason)}"/></span></c:if></td>
                        <td>
                            <div class="station-form" data-station-row>
                                <input type="hidden" name="station" value="${sid}">
                                <%-- The station's name (owner, 2026-12-02: editable). --%>
                                <label for="name-${sid}"><c:out value="${t['common.name']}"/></label>
                                <input id="name-${sid}" name="name_${sid}" type="text" maxlength="100" required
                                       value="<c:out value='${st.name}'/>">
                                <label class="check"><input type="checkbox" name="critical_${sid}" value="Y" ${st.critical ? 'checked' : ''}
                                        ${st.criticalByKind ? 'disabled' : ''} data-critical>
                                    <span class="critical-mark" aria-hidden="true"></span><c:out value="${t['structure.isCritical']}"/></label>
                                <label class="check"><input type="checkbox" name="buffing_${sid}" value="Y" ${st.buffing ? 'checked' : ''} data-forces-critical>
                                    <c:out value="${t['structure.isBuffing']}"/></label>
                                <label class="check"><input type="checkbox" name="welding_${sid}" value="Y" ${st.welding ? 'checked' : ''} data-forces-critical>
                                    <c:out value="${t['structure.isWelding']}"/></label>
                                <label class="check"><input type="checkbox" name="taping_${sid}" value="Y" ${st.taping ? 'checked' : ''} data-forces-critical>
                                    <c:out value="${t['structure.isTaping']}"/></label>
                                <label class="check"><input type="checkbox" name="co2_${sid}" value="Y" ${st.co2 ? 'checked' : ''} data-forces-critical>
                                    <c:out value="${t['structure.isCo2']}"/></label>
                                <span class="critical-reason" data-reason>
                                    <label for="reason-${sid}"><c:out value="${t['structure.criticalReason']}"/></label>
                                    <input id="reason-${sid}" name="reason_${sid}" type="text" maxlength="200"
                                           value="<c:out value='${st.criticalReason}'/>">
                                </span>
                                <label for="desc-${sid}"><c:out value="${t['structure.descriptor']}"/></label>
                                <input id="desc-${sid}" name="descriptor_${sid}" type="text" maxlength="200"
                                       value="<c:out value='${st.descriptor}'/>">
                                <label class="check"><input type="checkbox" name="active_${sid}" value="Y" ${st.active ? 'checked' : ''}>
                                    <c:out value="${t['structure.stationActive']}"/></label>
                            </div>
                        </td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
            </div>
            <p><button type="submit" class="button"><c:out value="${t['common.save']}"/></button></p>
        </form>
    </c:otherwise>
</c:choose>
<script src="<c:url value='/js/toggle-inactive.js'/>" defer></script>

<%-- Trainings each station needs (owner, 2026-12-05): whoever is placed on this section must
     hold every training ticked on any of its active stations AND be U/O on the section. --%>
<c:if test="${not empty stations and not empty trainings}">
    <h2 id="station-trainings"><ic:icon name="graduation-cap"/><c:out value="${t['training.stationNeeds']}"/></h2>
    <p class="hint"><c:out value="${t['training.stationNeedsHelp']}"/></p>
    <form method="post" action="<c:url value='/admin/section'/>">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <input type="hidden" name="id" value="<c:out value='${section.sectionId}'/>">
        <input type="hidden" name="action" value="trainings">
        <div class="table-wrap">
        <table class="data">
            <thead>
            <tr>
                <th><c:out value="${t['training.station']}"/></th>
                <c:forEach items="${trainings}" var="tr"><th><c:out value="${ui:local(t, tr.name)}"/></th></c:forEach>
            </tr>
            </thead>
            <tbody>
            <c:forEach items="${stations}" var="st">
                <c:if test="${st.active}">
                    <tr>
                        <td><strong><c:out value="${st.name}"/></strong><input type="hidden" name="station" value="${st.stationId}"></td>
                        <c:forEach items="${trainings}" var="tr">
                            <c:set var="tick" value="${st.stationId}:${tr.trainingId}"/>
                            <td><label class="check"><input type="checkbox" name="tr_${st.stationId}" value="${tr.trainingId}"
                                    ${trainingTicks.contains(tick) ? 'checked' : ''}
                                    aria-label="<c:out value="${st.name} · ${ui:local(t, tr.name)}"/>"></label></td>
                        </c:forEach>
                    </tr>
                </c:if>
            </c:forEach>
            </tbody>
        </table>
        </div>
        <p><button type="submit" class="button"><c:out value="${t['common.save']}"/></button></p>
    </form>
</c:if>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
