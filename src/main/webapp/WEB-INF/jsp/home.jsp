<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Home page in one of two styles with THE SAME LAYOUT (owner, 2026-12-10; homeStyle from HomeServlet,
     small links at the bottom): light blue page, "Shift overview" cards (jspf/home-overview.jspf), the
     New-hire follow-ups card, then group cards "Training & qualifications" / "Staffing & reports" (+ ADMIN
     "Administration", "People"), one row per screen: icon, title, one-line description. The only
     difference: 1 (default) "Simple icons" = line icons; 2 "Picture list" = the owner's 3D icons
     (/img/home/Certifications.png ...). The area pictures are on the roster list, not here. --%>
<c:set var="pageTitle" value="${t['nav.home']}"/>
<%-- The whole page scrolls (owner, 2026-12-03), not only a part of it. --%>
<c:set var="isHome" value="${true}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<%-- Overtime (Phase 8, owner 2026-12-03): people of the shift before who stay until lunch.
     Yellow 1 hour before they leave, red once they left and nobody else is on their
     section. The page reloads itself every minute while one is on (js/auto-refresh.js). --%>
<c:if test="${otHome.any}">
    <div class="${otHome.alarmCount > 0 ? 'error' : 'notice'} compact" role="alert">
        <strong><c:out value="${t['overtime.homeTitle']}"/></strong>
        <c:forEach items="${otHome.all}" var="f" varStatus="st">
            <a href="<c:url value='/roster/line'><c:param name='line' value='${f.lineId}'/><c:param name='date' value='${moment.workDateText}'/><c:param name='shift' value='${moment.shiftCode}'/></c:url>#section-${f.sectionId}"><c:out value="${f.lineName}"/>: <c:out value="${f.sectionName}"/></a>
            (<c:out value="${f.alarm ? ui:fmt2(t, 'overtime.flagAlarm', f.names, ui:ampm(t, f.atText)) : ui:fmt2(t, 'overtime.flagReminder', f.names, ui:ampm(t, f.atText))}"/>)<c:if test="${not st.last}">,</c:if>
        </c:forEach>
    </div>
    <span hidden data-auto-refresh="60"></span>
    <script src="<c:url value='/js/auto-refresh.js'/>" defer></script>
</c:if>

<%-- n4 = the 3D pictures (style 2). Both styles share the layout classes (.home-grid.icons4, first named
     for the 3D preview); "simple" marks the line-icon style for the icon sizes. --%>
<c:set var="n4" value="${homeStyle == '2'}" scope="request"/>
<%-- Where the 3D pictures come from: on Sky glass (background 9) copies with the white background cut
     away (/img/home/glass/, owner 2026-12-10), so they float on the glass; else the usual ones. --%>
<c:set var="homePicDir" value="${homeBg == '0' || homeBg == '9' || homeBg == '6' || homeBg == '1' || homeBg == '7' || homeBg == '8' ? '/img/home/glass/' : '/img/home/'}" scope="request"/>
<%-- Background pictures (owner, 2026-12-10; homeBgPics from HomeServlet, none = plain light blue): fixed
     behind the page, under a light white wash; they take turns (js/home-background.js). Only the first
     loads with the page; the next one loads just before it is shown. --%>
<c:if test="${not empty homeBgPics}">
    <div class="home-bg photos" data-home-bg aria-hidden="true">
        <c:forEach items="${homeBgPics}" var="bgp" varStatus="bgs">
            <c:choose>
                <c:when test="${bgs.first}"><img class="home-bg-pic on" src="<c:url value='${bgp}'/>" alt=""></c:when>
                <c:otherwise><img class="home-bg-pic" data-src="<c:url value='${bgp}'/>" alt=""></c:otherwise>
            </c:choose>
        </c:forEach>
    </div>
    <script src="<c:url value='/js/home-background.js'/>" defer></script>
</c:if>
<%-- Gradient backgrounds (owner, 2026-12-10): no pictures, the colours come from .home-bg.grad-N. --%>
<c:if test="${homeBgGradient}">
    <div class="home-bg grad grad-${homeBg}" aria-hidden="true"><c:if test="${homeBg == '9'}"><%-- Sky glass: lava-lamp blobs (CSS .lava) --%><span class="lava l1"></span><span class="lava l2"></span><span class="lava l3"></span><span class="lava l4"></span><span class="lava l5"></span><span class="lava l6"></span><span class="lava l7"></span></c:if></div>
</c:if>
<div class="home-grid icons4${n4 ? '' : ' simple'}">
    <div class="home-main">
        <%-- "Shift overview" (owner's picture, 2026-12-10): roster + attendance cards side by side. --%>
        <%@ include file="/WEB-INF/jspf/home-overview.jspf" %>
        <%-- New-hire follow-ups this TL / SV must write, with one pop-up for all (owner, 2026-12-07). --%>
        <%@ include file="/WEB-INF/jspf/hire-due.jspf" %>
        <script src="<c:url value='/js/home-fold.js'/>" defer></script>

                <%-- Group cards, one row per screen (ic:home-item): line icons, or the 3D icons in style 2. --%>
                <c:set var="pics" value="${n4}"/>
                <div class="home-groups">
                    <section class="home-group">
                        <h2><c:out value="${t['home.groupTraining']}"/></h2>
                        <div class="home-group-card">
                            <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/certs" icon="award" pic="Certifications.png"
                                          title="${t['nav.certs']}" sub="${t['home.subCerts']}"/>
                            <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/certs/approvals" icon="clipboard-check" pic="Approvals.png"
                                          title="${t['nav.approvals']}" sub="${t['home.subApprovals']}"/>
                            <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/reports/matrix" icon="layout-grid" pic="Training_Matrix.png"
                                          title="${t['report.matrix']}" sub="${t['home.subMatrix']}"/>
                            <%-- Due diligence: ADMIN, SV and TL only (as in the menu). --%>
                            <c:if test="${user.admin or user.sv or user.tl}">
                                <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/reports/diligence" icon="shield-check" pic="Due_Diligence.png"
                                              title="${t['diligence.title']}" sub="${t['home.subDiligence']}"/>
                            </c:if>
                            <%-- Trainings (owner, 2026-12-05). --%>
                            <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/trainings" icon="graduation-cap" pic="Trainings.png"
                                          title="${t['training.title']}" sub="${t['home.subTrainings']}"/>
                            <%-- Quality defects (owner, 2026-12-11): what waits for this TL / SV, else what it is. --%>
                            <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/quality${qualityDue.any and not empty qualityDue.firstDefectId ? '/defect?id=' += qualityDue.firstDefectId : ''}" icon="hard-hat"
                                          title="${t['floor.title']}" sub="${qualityDue.any ? ui:fmt2(t, 'quality.homeDue', qualityDue.toSign, qualityDue.workersNow) : t['home.subQuality']}"/>
                        </div>
                    </section>
                    <section class="home-group">
                        <h2><c:out value="${t['home.groupStaffing']}"/></h2>
                        <div class="home-group-card">
                            <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/coverage" icon="users" pic="Coverage_Finder.png"
                                          title="${t['nav.coverage']}" sub="${t['home.subCoverage']}"/>
                            <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/reports/versatility" icon="chart-column" pic="Versatility_Ranking.png"
                                          title="${t['versatility.title']}" sub="${t['home.subVersatility']}"/>
                            <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/coverage/risks" icon="map-pin" pic="Single_Points_of_Failure.png"
                                          title="${t['nav.risks']}" sub="${t['home.subRisks']}"/>
                            <%-- Phase 11 (owner, 2026-12-05): planned absences (TL/SV/ADMIN), weekend plan (SV/ADMIN). --%>
                            <c:if test="${user.admin or user.sv or user.tl}">
                                <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/roster/absences" icon="calendar-clock" pic="Planned_Absences.png"
                                              title="${t['nav.absences']}" sub="${t['home.subAbsences']}"/>
                            </c:if>
                            <c:if test="${user.admin or user.sv}">
                                <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/roster/weekend" icon="calendar-check" pic="Weekend_Plan.png"
                                              title="${t['nav.weekendPlan']}" sub="${t['home.subWeekend']}"/>
                            </c:if>
                        </div>
                    </section>
                    <c:if test="${user.admin}">
                        <section class="home-group">
                            <h2><c:out value="${t['home.groupAdmin']}"/></h2>
                            <div class="home-group-card">
                                <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/admin/structure" icon="factory" pic="plant-structure.png"
                                              title="${t['nav.structure']}" sub="${t['home.subStructure']}"/>
                                <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/admin/users" icon="user-check" pic="employees.png"
                                              title="${t['nav.users']}" sub="${t['home.subUsers']}"/>
                            </div>
                        </section>
                    </c:if>
                    <%-- People, last (owner, 2026-12-05): new hires (TL, SV, Training Manager, HR, ADMIN; follow-ups
                         due for me counted), then warnings (SV, HR, ADMIN; an SV sees how many wait to be served). --%>
                    <c:if test="${user.tl or user.sv or user.training or user.hr or user.admin}">
                        <section class="home-group">
                            <h2><c:out value="${t['home.groupPeople']}"/></h2>
                            <div class="home-group-card">
                                <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/newhires" icon="user-plus" pic="New_Hires.png"
                                              title="${t['hire.title']}" sub="${hiresDue > 0 ? ui:fmt1(t, 'hire.dueForMe', hiresDue) : t['home.subNewHires']}"/>
                                <c:if test="${user.sv or user.hr or user.admin}">
                                <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/warnings" icon="file-warning" pic="Warnings.png"
                                              title="${t['warning.title']}" sub="${warningsToServe > 0 ? ui:fmt1(t, 'warning.toServeCount', warningsToServe) : t['home.subWarnings']}"/>
                                </c:if>
                                <c:if test="${user.hr or user.admin}">
                                    <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/warnings/import" icon="upload" pic="structure-import.png"
                                                  title="${t['warning.import']}" sub="${t['home.subWarningImport']}"/>
                                </c:if>
                            </div>
                        </section>
                    </c:if>
                </div>

        <%-- The look menu (palette button) is now on every page: jspf/look-menu.jspf, from bottom.jspf. --%>
    </div>

</div>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
