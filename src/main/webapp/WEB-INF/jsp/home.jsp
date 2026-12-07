<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Home page. A big "Daily roster" card (the running shift, when rosters are due, "Open
     roster"), then the other screens in one of three styles the owner is trying (2026-12-04;
     homeStyle from HomeServlet, small links at the bottom of the page):
       1 (default) = group cards "Training & qualifications" / "Staffing & reports" (+ ADMIN
         "Administration"), one row per screen: simple line icon, title, one-line description;
       2 = the same group cards with the small 3D pictures (/img/home);
       3 = the earlier picture tiles (owner's design, 2026-12-03).
     The area pictures are on the roster list ("Open roster"), not here. --%>
<c:set var="pageTitle" value="${t['nav.home']}"/>
<%-- The whole page scrolls (owner, 2026-12-03), not only a part of it. --%>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<%-- No heading (owner, 2026-12-04: home-head removed). Overdue rosters and staffing alerts
     are the "Needs attention" strip inside the Daily roster card (owner's picture, 2026-12-05;
     jspf/needs-attention.jspf), then the "Shift attendance" card (jspf/shift-attendance.jspf);
     data from HomeServlet. --%>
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

<div class="home-grid">
    <div class="home-main">
        <%-- The big card: today's roster. --%>
        <section class="hero-tile">
            <%-- Simple icons style: a line icon (owner's picture, 2026-12-04); the others: the 3D picture. --%>
            <a class="hero-pic${homeStyle == '1' ? ' hero-icon' : ''}" href="<c:url value='/roster'/>" tabindex="-1" aria-hidden="true">
                <c:choose>
                    <c:when test="${homeStyle == '1'}"><ic:icon name="team-clock"/></c:when>
                    <c:otherwise><img src="<c:url value='/img/home/daily-roster.png'/>" alt="" width="246" height="260"></c:otherwise>
                </c:choose>
            </a>
            <div class="hero-body">
                <h2><c:out value="${t['nav.roster']}"/></h2>
                <c:choose>
                    <c:when test="${not empty moment.shift}">
                        <p class="hero-line"><c:out value="${ui:local(t, moment.shift.name)}"/> &middot;
                            <c:out value="${ui:ampm(t, moment.startText)}"/>&ndash;<c:out value="${ui:ampm(t, moment.endText)}"/></p>
                        <p class="hero-line"><c:out value="${ui:fmt1(t, 'time.confirmBy', ui:ampm(t, moment.confirmByText))}"/></p>
                    </c:when>
                    <c:otherwise><p class="hero-line"><c:out value="${t['time.noShift']}"/></p></c:otherwise>
                </c:choose>
            </div>
            <a class="button hero-cta" href="<c:url value='/roster'/>"><c:out value="${t['layout.openRoster']}"/></a>
            <%@ include file="/WEB-INF/jspf/needs-attention.jspf" %>
        </section>
        <%@ include file="/WEB-INF/jspf/shift-attendance.jspf" %>
        <%-- New-hire follow-ups this TL / SV must write, with one pop-up for all (owner, 2026-12-07). --%>
        <%@ include file="/WEB-INF/jspf/hire-due.jspf" %>

        <c:choose>
            <%-- Styles 1 and 2: group cards, one row per screen (ic:home-item). --%>
            <c:when test="${homeStyle != '3'}">
                <c:set var="pics" value="${homeStyle == '2'}"/>
                <div class="home-groups">
                    <section class="home-group">
                        <h2><c:out value="${t['home.groupTraining']}"/></h2>
                        <div class="home-group-card">
                            <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/certs" icon="award" pic="certification.png"
                                          title="${t['nav.certs']}" sub="${t['home.subCerts']}"/>
                            <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/certs/approvals" icon="clipboard-check" pic="approval.png"
                                          title="${t['nav.approvals']}" sub="${t['home.subApprovals']}"/>
                            <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/reports/matrix" icon="layout-grid" pic="training-matrix.png"
                                          title="${t['report.matrix']}" sub="${t['home.subMatrix']}"/>
                            <%-- Due diligence: ADMIN, SV and TL only (as in the menu). --%>
                            <c:if test="${user.admin or user.sv or user.tl}">
                                <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/reports/diligence" icon="shield-check" pic="due-diligence.png"
                                              title="${t['diligence.title']}" sub="${t['home.subDiligence']}"/>
                            </c:if>
                            <%-- Trainings (owner, 2026-12-05). --%>
                            <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/trainings" icon="graduation-cap" pic="certification.png"
                                          title="${t['training.title']}" sub="${t['home.subTrainings']}"/>
                        </div>
                    </section>
                    <section class="home-group">
                        <h2><c:out value="${t['home.groupStaffing']}"/></h2>
                        <div class="home-group-card">
                            <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/coverage" icon="users" pic="coverage-finder.png"
                                          title="${t['nav.coverage']}" sub="${t['home.subCoverage']}"/>
                            <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/reports/versatility" icon="chart-column" pic="versatility-ranking.png"
                                          title="${t['versatility.title']}" sub="${t['home.subVersatility']}"/>
                            <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/coverage/risks" icon="map-pin" pic="single-points-of-failure.png"
                                          title="${t['nav.risks']}" sub="${t['home.subRisks']}"/>
                            <%-- Phase 11 (owner, 2026-12-05): planned absences (TL/SV/ADMIN), weekend plan (SV/ADMIN). --%>
                            <c:if test="${user.admin or user.sv or user.tl}">
                                <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/roster/absences" icon="calendar-clock" pic="absent.png"
                                              title="${t['nav.absences']}" sub="${t['home.subAbsences']}"/>
                            </c:if>
                            <c:if test="${user.admin or user.sv}">
                                <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/roster/weekend" icon="calendar-check" pic="daily-roster.png"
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
                                <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/newhires" icon="user-plus" pic="employees.png"
                                              title="${t['hire.title']}" sub="${hiresDue > 0 ? ui:fmt1(t, 'hire.dueForMe', hiresDue) : t['home.subNewHires']}"/>
                                <c:if test="${user.sv or user.hr or user.admin}">
                                <ic:home-item pictures="${pics}" href="${pageContext.request.contextPath}/warnings" icon="file-warning" pic="due-diligence.png"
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
            </c:when>
            <c:otherwise>
                <%-- Style 3, tiles: picture, title, arrow (owner's design, 2026-12-03). Reports and coverage
                     added, structure import and ADP import removed (owner, 2026-12-03: still in the top menu). --%>
                <div class="row-tiles three">
                    <a class="row-tile" href="<c:url value='/certs'/>" title="<c:out value="${t['home.certsText']}"/>">
                        <img src="<c:url value='/img/home/certification.png'/>" alt="" width="220" height="260">
                        <strong><c:out value="${t['nav.certs']}"/></strong>
                    </a>
                    <a class="row-tile" href="<c:url value='/certs/approvals'/>" title="<c:out value="${user.sv ? t['home.approvalsText.SV'] : t['home.approvalsText']}"/>">
                        <img src="<c:url value='/img/home/approval.png'/>" alt="" width="235" height="260">
                        <strong><c:out value="${t['nav.approvals']}"/></strong>
                    </a>
                    <a class="row-tile" href="<c:url value='/reports/matrix'/>" title="<c:out value="${t['home.matrixText']}"/>">
                        <img src="<c:url value='/img/home/training-matrix.png'/>" alt="" width="252" height="260">
                        <strong><c:out value="${t['report.matrix']}"/></strong>
                    </a>
                    <a class="row-tile" href="<c:url value='/reports/versatility'/>" title="<c:out value="${t['home.versatilityText']}"/>">
                        <img src="<c:url value='/img/home/versatility-ranking.png'/>" alt="" width="233" height="260">
                        <strong><c:out value="${t['versatility.title']}"/></strong>
                    </a>
                    <a class="row-tile" href="<c:url value='/coverage'/>" title="<c:out value="${t['home.coverageText']}"/>">
                        <img src="<c:url value='/img/home/coverage-finder.png'/>" alt="" width="271" height="260">
                        <strong><c:out value="${t['nav.coverage']}"/></strong>
                    </a>
                    <a class="row-tile" href="<c:url value='/coverage/risks'/>" title="<c:out value="${t['home.risksText']}"/>">
                        <img src="<c:url value='/img/home/single-points-of-failure.png'/>" alt="" width="249" height="260">
                        <strong><c:out value="${t['nav.risks']}"/></strong>
                    </a>                    <c:if test="${user.admin or user.sv or user.tl}">
                        <a class="row-tile" href="<c:url value='/roster/absences'/>" title="<c:out value="${t['home.subAbsences']}"/>">
                            <img src="<c:url value='/img/home/absent.png'/>" alt="" width="198" height="260">
                            <strong><c:out value="${t['nav.absences']}"/></strong>
                        </a>
                    </c:if>
                    <c:if test="${user.admin or user.sv}">
                        <a class="row-tile" href="<c:url value='/roster/weekend'/>" title="<c:out value="${t['home.subWeekend']}"/>">
                            <img src="<c:url value='/img/home/daily-roster.png'/>" alt="" width="246" height="260">
                            <strong><c:out value="${t['nav.weekendPlan']}"/></strong>
                        </a>
                    </c:if>

                    <a class="row-tile" href="<c:url value='/trainings'/>" title="<c:out value="${t['home.subTrainings']}"/>">
                        <img src="<c:url value='/img/home/certification.png'/>" alt="" width="220" height="260">
                        <strong><c:out value="${t['training.title']}"/></strong>
                    </a>
                    <%-- Due diligence: ADMIN, SV and TL only (as in the menu). --%>
                    <c:if test="${user.admin or user.sv or user.tl}">
                        <a class="row-tile" href="<c:url value='/reports/diligence'/>" title="<c:out value="${t['home.diligenceText']}"/>">
                            <img src="<c:url value='/img/home/due-diligence.png'/>" alt="" width="247" height="260">
                            <strong><c:out value="${t['diligence.title']}"/></strong>
                        </a>
                    </c:if>
                    <c:if test="${user.admin}">
                        <a class="row-tile" href="<c:url value='/admin/structure'/>" title="<c:out value="${t['home.structureText']}"/>">
                            <img src="<c:url value='/img/home/plant-structure.png'/>" alt="" width="254" height="260">
                            <strong><c:out value="${t['nav.structure']}"/></strong>
                        </a>
                        <a class="row-tile" href="<c:url value='/admin/users'/>" title="<c:out value="${t['home.usersText']}"/>">
                            <img src="<c:url value='/img/home/employees.png'/>" alt="" width="291" height="200">
                            <strong><c:out value="${t['nav.users']}"/></strong>
                        </a>
                    </c:if>
                    <%-- New hires, then warnings, last (owner, 2026-12-05). --%>
                    <c:if test="${user.tl or user.sv or user.training or user.hr or user.admin}">
                        <a class="row-tile" href="<c:url value='/newhires'/>" title="<c:out value="${t['home.subNewHires']}"/>">
                            <img src="<c:url value='/img/home/employees.png'/>" alt="" width="291" height="200">
                            <strong><c:out value="${t['hire.title']}"/><c:if test="${hiresDue > 0}"> (<c:out value="${hiresDue}"/>)</c:if></strong>
                        </a>
                    </c:if>
                    <c:if test="${user.sv or user.hr or user.admin}">
                        <a class="row-tile" href="<c:url value='/warnings'/>" title="<c:out value="${t['home.subWarnings']}"/>">
                            <img src="<c:url value='/img/home/due-diligence.png'/>" alt="" width="247" height="260">
                            <strong><c:out value="${t['warning.title']}"/><c:if test="${warningsToServe > 0}"> (<c:out value="${warningsToServe}"/>)</c:if></strong>
                        </a>
                    </c:if>
                </div>
            </c:otherwise>
        </c:choose>

        <%-- Discreet style switcher (owner, 2026-12-04: try the three designs, keep all). --%>
        <nav class="home-style-switch" aria-label="<c:out value="${t['home.styleLabel']}"/>">
            <span><c:out value="${t['home.styleLabel']}"/>:</span>
            <c:forEach items="1,2,3" var="sn">
                <c:choose>
                    <c:when test="${homeStyle == sn}"><span class="current" aria-current="true"><c:out value="${t['home.style'.concat(sn)]}"/></span></c:when>
                    <c:otherwise><a href="<c:url value='/home'><c:param name='style' value='${sn}'/></c:url>"><c:out value="${t['home.style'.concat(sn)]}"/></a></c:otherwise>
                </c:choose>
            </c:forEach>
        </nav>
    </div>

</div>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
