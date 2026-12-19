<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- One line (ADMIN): active switch, its sublines and its sections. --%>
<c:set var="pageTitle" value="${line.name}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<p><a class="back-link" href="<c:url value='/admin/structure'/>"><ic:icon name="arrow-left"/><c:out value="${t['structure.title']}"/></a></p>
<%-- Header (owner's design, 2026-12-05): name + status pill, "Model: X · Part type: Y" (and the
     line above for a subline) under it; "Edit line" (pop-up) and "Print layout" on the right.
     The line's settings are only SHOWN here; "Edit line" changes them (owner, 2026-12-01). --%>
<div class="line-head">
    <div>
        <div class="line-title">
            <h1><ic:icon name="network"/><c:out value="${line.name}"/></h1>
            <span class="badge ${line.active ? 'confirmed' : 'grey'}"><c:out value="${line.active ? t['common.active'] : t['common.inactive']}"/></span>
        </div>
        <p class="line-facts">
            <c:if test="${not empty line.parentName}"><c:out value="${t['structure.parent']}"/>:
                <a href="<c:url value='/admin/line'><c:param name='id' value='${line.parentLineId}'/></c:url>"><c:out value="${line.parentName}"/></a> &middot; </c:if>
            <c:out value="${t['structure.model']}"/>: <c:out value="${empty line.shownModelsText ? '-' : line.shownModelsText}"/>
            &middot; <c:out value="${t['structure.partType']}"/>: <c:out value="${empty line.shownPartType ? '-' : line.shownPartType}"/>
        </p>
    </div>
    <div class="line-head-actions">
        <%-- Layout report of this line (owner, 2026-12-05): picture + sections and stations, printable. --%>
        <a class="button secondary" href="<c:url value='/admin/structure/layouts'><c:param name='line' value='${line.lineId}'/></c:url>"><ic:icon name="clipboard-check"/><c:out value="${t['layoutPrint.lineButton']}"/></a>
        <button type="button" class="button secondary" data-open-dialog="line-dialog"><ic:icon name="pencil"/><c:out value="${t['structure.editLine']}"/></button>
    </div>
</div>
<%-- The pop-up: model and part type (main lines only) and active / inactive. --%>
<dialog class="popup popup-small" id="line-dialog" aria-labelledby="line-dialog-title">
    <h2 id="line-dialog-title"><c:out value="${t['structure.editLine']}"/></h2>
    <p class="hint"><c:out value="${line.name}"/></p>
    <form method="post" action="<c:url value='/admin/line'/>" class="form">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <input type="hidden" name="id" value="<c:out value='${line.lineId}'/>">
        <input type="hidden" name="action" value="edit">
        <c:choose>
            <c:when test="${empty line.parentLineId}">
                <%-- Models (owner, 2026-12-02): tick from the list of models in use; a new one at the end. --%>
                <fieldset class="model-list">
                    <legend><c:out value="${t['structure.model']}"/></legend>
                    <c:forEach items="${allModels}" var="m">
                        <c:set var="mine" value="${false}"/>
                        <c:forEach items="${line.models}" var="lm"><c:if test="${lm == m}"><c:set var="mine" value="${true}"/></c:if></c:forEach>
                        <label class="check"><input type="checkbox" name="model" value="<c:out value='${m}'/>" ${mine ? 'checked' : ''}>
                            <c:out value="${m}"/></label>
                    </c:forEach>
                    <label for="newModel"><c:out value="${t['structure.addModel']}"/></label>
                    <input id="newModel" name="newModel" type="text" maxlength="30" placeholder="<c:out value="${t['structure.addModelHint']}"/>">
                </fieldset>
                <label for="partType"><c:out value="${t['structure.partType']}"/></label>
                <input id="partType" name="partType" type="text" maxlength="30" value="<c:out value='${line.partType}'/>">
            </c:when>
            <c:otherwise>
                <%-- Subline: model and part type always come from the main line. --%>
                <p class="hint"><c:out value="${t['structure.labelsSubline']}"/></p>
            </c:otherwise>
        </c:choose>
        <label class="check"><input type="checkbox" name="active" value="Y" ${line.active ? 'checked' : ''}>
            <c:out value="${t['structure.lineActive']}"/></label>
        <p class="hint"><c:out value="${t['structure.activeHelp']}"/></p>
        <div class="certify-actions">
            <button type="submit" class="button"><c:out value="${t['common.save']}"/></button>
            <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
        </div>
    </form>
</dialog>
<script src="<c:url value='/js/open-dialog.js'/>" defer></script>

<%-- Roster group: no longer shown here (owner, 2026-12-05: deprecated on screen). The logic stays:
     LineServlet action rosterGroup / StructureService.setCrewWith, and groups already set keep working. --%>

<c:if test="${not empty sublines}">
    <section class="line-card">
    <div class="line-card-head"><h2><ic:icon name="network"/><c:out value="${t['structure.sublines']}"/></h2></div>
    <ul class="chips">
        <c:forEach items="${sublines}" var="s">
            <li class="${s.active ? '' : 'inactive'}"><a href="<c:url value='/admin/line'><c:param name='id' value='${s.lineId}'/></c:url>"><c:out value="${s.name}"/></a></li>
        </c:forEach>
    </ul>
    </section>
</c:if>

<section class="line-card" id="sections">
<div class="line-card-head">
    <h2><ic:icon name="layers"/><c:out value="${t['structure.sections']}"/></h2>
    <%-- Add a section (owner, 2026-12-02); its name and the rest are then edited on its own page. --%>
    <button type="button" class="button secondary" data-open-dialog="add-section-dialog">+ <c:out value="${t['structure.addSection']}"/></button>
</div>
<dialog class="popup popup-small" id="add-section-dialog" aria-labelledby="add-section-title">
    <h2 id="add-section-title"><c:out value="${t['structure.addSection']}"/></h2>
    <p class="hint"><c:out value="${line.name}"/></p>
    <form method="post" action="<c:url value='/admin/line'/>" class="form">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <input type="hidden" name="id" value="<c:out value='${line.lineId}'/>">
        <input type="hidden" name="action" value="addSection">
        <label for="newSectionName"><c:out value="${t['common.name']}"/></label>
        <input id="newSectionName" name="name" type="text" maxlength="100" required>
        <p class="hint"><c:out value="${t['structure.addSectionHelp']}"/></p>
        <div class="certify-actions">
            <button type="submit" class="button"><c:out value="${t['structure.addSection']}"/></button>
            <button type="submit" class="button secondary" formmethod="dialog" formnovalidate><c:out value="${t['common.cancel']}"/></button>
        </div>
    </form>
</dialog>
<c:choose>
    <c:when test="${empty sections}">
        <p><c:out value="${t['structure.noSections']}"/></p>
    </c:when>
    <c:otherwise>
        <table class="data">
            <thead>
            <tr>
                <th><c:out value="${t['common.name']}"/></th>
                <th><c:out value="${t['structure.tags']}"/></th>
                <th class="num"><c:out value="${t['structure.minQualified']}"/></th>
                <th class="num"><c:out value="${t['structure.stations']}"/></th>
                <th><c:out value="${t['structure.stationList']}"/></th>
                <th><c:out value="${t['common.status']}"/></th>
            </tr>
            </thead>
            <tbody>
            <c:forEach items="${sections}" var="s">
                <tr class="${s.active ? '' : 'inactive'}">
                    <%-- Codes are for imports only (owner, 2026-12-01): the name is the link. --%>
                    <td><a href="<c:url value='/admin/section'><c:param name='id' value='${s.sectionId}'/></c:url>"><c:out value="${s.name}"/></a></td>
                    <td><c:set var="tagSection" value="${s}"/><c:set var="tagNoCritical" value="${false}"/>
                        <%@ include file="/WEB-INF/jspf/section-tags.jspf" %></td>
                    <td class="num"><c:out value="${s.minQualified}"/></td>
                    <td class="num"><c:out value="${s.stationCount}"/></td>
                    <td><c:out value="${empty s.stationNames ? '-' : s.stationNames}"/></td>
                    <td><c:out value="${s.active ? t['common.active'] : t['common.inactive']}"/></td>
                </tr>
            </c:forEach>
            </tbody>
        </table>
    </c:otherwise>
</c:choose>
</section>

<%-- Part produced (owner, 2026-12-10): the spinning 3D video (MP4) or a still picture (PNG / JPEG) of
     the part this line makes, shown small over the layout picture on the roster page (PartVideoServlet).
     Any line; a subline without its own shows its main line's (said here). --%>
<section class="line-card part-video-admin" id="part-video">
    <div class="line-card-head"><h2><ic:icon name="box"/><c:out value="${t['partVideo.title']}"/></h2></div>
            <div class="part-video-admin-body">
                <c:choose>
                    <c:when test="${not empty partMediaOwn}">
                        <c:url var="pmUrl" value="/parts/video"><c:param name="line" value="${line.lineId}"/><c:param name="v" value="${partMediaOwn.version}"/></c:url>
                        <figure class="part-video-preview">
                            <c:choose>
                                <c:when test="${partMediaOwn.video}"><video src="${pmUrl}#t=0.1" muted loop playsinline controls preload="metadata"></video></c:when>
                                <c:otherwise><img src="${pmUrl}" alt="<c:out value="${t['partVideo.title']}"/>"></c:otherwise>
                            </c:choose>
                            <figcaption><c:out value="${ui:fmt1(t, 'partVideo.uploadedOn', partMediaDate.concat(' ').concat(ui:ampm(t, partMediaTime)))}"/></figcaption>
                        </figure>
                    </c:when>
                    <c:otherwise>
                        <div class="part-video-empty"><ic:icon name="box"/><span><c:out value="${t['partVideo.none']}"/></span>
                            <c:if test="${not empty line.parentLineId}"><small><c:out value="${partMediaInherited ? ui:fmt1(t, 'partVideo.subline', line.parentName) : ui:fmt1(t, 'partVideo.sublineNone', line.parentName)}"/></small></c:if>
                        </div>
                    </c:otherwise>
                </c:choose>
                <div class="part-video-admin-forms">
                    <p class="hint"><c:out value="${t['partVideo.help']}"/></p>
                    <form method="post" action="<c:url value='/admin/part-video'/>" enctype="multipart/form-data" class="form layout-upload">
                        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                        <input type="hidden" name="action" value="upload">
                        <input type="hidden" name="line" value="<c:out value='${line.lineId}'/>">
                        <label for="part-video-file"><c:out value="${empty partMediaOwn ? t['partVideo.upload'] : t['partVideo.replace']}"/></label>
                        <input id="part-video-file" name="file" type="file" accept="video/mp4,image/png,image/jpeg" required>
                        <button type="submit" class="button small"><ic:icon name="upload"/><c:out value="${empty partMediaOwn ? t['partVideo.upload'] : t['partVideo.replace']}"/></button>
                    </form>
                    <c:if test="${not empty partMediaOwn}">
                        <form method="post" action="<c:url value='/admin/part-video'/>" class="inline">
                            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                            <input type="hidden" name="action" value="remove">
                            <input type="hidden" name="line" value="<c:out value='${line.lineId}'/>">
                            <button type="submit" class="text-button" data-confirm="<c:out value="${t['partVideo.removeConfirm']}"/>"><c:out value="${t['partVideo.remove']}"/></button>
                        </form>
                        <script src="<c:url value='/js/confirm-submit.js'/>" defer></script>
                    </c:if>
                </div>
            </div>
</section>

<%-- Layout picture: where each station is (owner, 2026-12-01). --%>
<c:set var="lay" value="${layout}"/>
<%@ include file="/WEB-INF/jspf/layout-editor.jspf" %>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
