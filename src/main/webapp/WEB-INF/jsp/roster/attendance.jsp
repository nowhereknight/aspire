<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Attendance list (owner, 2026-12-05; no ADP API for now): for the shift running now, the
     people on the rosters of the lines this TL/SV runs (ADMIN: every line), then the shift's
     operators on no roster yet. One tap = present / absent, saved at once (big buttons for
     floor tablets). Then manpower is shuffled on the rosters.
     Three sections (owner's design, 2026-12-05, second version):
       "Regular attendance": ONE table of everyone on a roster, Employee | Line | Section |
         Attendance | Mark attendance; filters Search (employee), Line, Team leaders, Attendance
         status and sortable headings (js/attendance.js, no reload, kept in the browser tab).
       "Empty rosters": rosters with nobody placed (or not started / won't start now), each a
         card with its sections under the chevron and "Open roster".
       "Employees without a roster" (count): Search (name or employee ID),
         Attendance, Clear filters (server side, AttendanceServlet.freeList); table sorted by
         name, in batches (pager). No employee IDs shown. Only the shift's assembly department
         (AM Assembly = day, PM Assembly = night); no department filter or column (owner, 2026-12-05).
     Every tap comes back to the same filters (hidden "back").
     Tick boxes (owner, 2026-12-10): tick several people (or all shown), then "Mark present" /
     "Mark absent" in the bar above the table (action markMany, js/att-bulk.js). --%>
<c:set var="pageTitle" value="${t['attendance.title']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>
<script src="<c:url value='/js/attendance.js'/>" defer></script>
<script src="<c:url value='/js/auto-submit.js'/>" defer></script>
<script src="<c:url value='/js/check-all.js'/>" defer></script>
<script src="<c:url value='/js/att-bulk.js'/>" defer></script>

<p><a class="back-link" href="<c:url value='/roster'/>"><ic:icon name="arrow-left"/><c:out value="${t['nav.roster']}"/></a></p>

<c:choose>
    <c:when test="${not att.shiftRunning}">
        <h1><ic:icon name="user-check"/><c:out value="${t['attendance.regular']}"/></h1>
        <p class="notice"><c:out value="${t['attendance.noShift']}"/></p>
    </c:when>
    <c:otherwise>
        <%-- ===================== Regular attendance: everyone on a roster ===================== --%>
        <div class="att-title">
            <h1><ic:icon name="user-check"/><c:out value="${t['attendance.regular']}"/></h1>
            <span class="att-count-chip" title="<c:out value="${t['attendance.title']}"/>"><ic:icon name="user-check"/><c:out value="${ui:fmt2(t, 'attendance.marked', att.marked, att.total)}"/></span>
        </div>
        <p class="hint att-intro"><c:out value="${ui:fmt2(t, 'attendance.intro', ui:local(t, att.moment.shift.name), ui:longDate(t, att.moment.workDateText))}"/></p>

        <c:choose>
            <c:when test="${empty att.lines}"><p class="notice"><c:out value="${t['attendance.noLines']}"/></p></c:when>
            <c:otherwise>
                <section class="att-card att-regular">
                    <div class="att-filters" data-att-filters>
                        <div>
                            <label for="att-q"><c:out value="${t['attendance.search']}"/></label>
                            <span class="search-box"><ic:icon name="search"/><input id="att-q" type="search" data-att-filter
                                    placeholder="<c:out value="${t['attendance.searchEmployees']}"/>"></span>
                        </div>
                        <div>
                            <label for="att-line"><c:out value="${t['attendance.line']}"/></label>
                            <select id="att-line" data-att-line-filter>
                                <option value=""><c:out value="${t['attendance.allLines']}"/></option>
                                <c:forEach items="${att.lineChoices}" var="ln"><option value="<c:out value='${ln}'/>"><c:out value="${ln}"/></option></c:forEach>
                            </select>
                        </div>
                        <div>
                            <label for="att-tl"><c:out value="${t['attendance.leaders']}"/></label>
                            <select id="att-tl" data-att-leader>
                                <option value=""><c:out value="${t['attendance.allLeaders']}"/></option>
                                <c:forEach items="${att.leaderChoices}" var="tl"><option value="<c:out value='${tl}'/>"><c:out value="${tl}"/></option></c:forEach>
                                <c:if test="${att.someoneWithoutLeader}"><option value="-"><c:out value="${t['attendance.noLeader']}"/></option></c:if>
                            </select>
                        </div>
                        <div>
                            <label for="att-st"><c:out value="${t['attendance.status']}"/></label>
                            <select id="att-st" data-att-status>
                                <option value=""><c:out value="${t['attendance.allStatuses']}"/></option>
                                <option value="pending"><c:out value="${t['attendance.fPending']}"/></option>
                                <option value="present"><c:out value="${t['attendance.fPresent']}"/></option>
                                <option value="absent"><c:out value="${t['attendance.fAbsent']}"/></option>
                            </select>
                        </div>
                    </div>

                    <c:choose>
                        <c:when test="${empty att.people}"><p class="hint att-empty"><c:out value="${t['attendance.nobodyPlaced']}"/></p></c:when>
                        <c:otherwise>
                            <%-- Several at once (owner, 2026-12-10; js/att-bulk.js): tick people, then
                                 "Mark present" / "Mark absent" saves each one by its own rule. --%>
                            <form method="post" action="<c:url value='/roster/attendance'/>" id="att-bulk-reg" class="att-bulk" data-att-bulk>
                                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                <input type="hidden" name="action" value="markMany">
                                <input type="hidden" name="back" value="<c:out value='${freeBack}'/>">
                                <span class="att-bulk-count" data-att-bulk-count data-text="<c:out value="${t['attendance.bulkSelected']}"/>"></span>
                                <button type="submit" name="value" value="PRESENT" class="att-btn present" data-att-bulk-button disabled>
                                    <ic:icon name="check"/><c:out value="${t['attendance.bulkMarkPresent']}"/></button>
                                <button type="submit" name="value" value="ABSENT" class="att-btn absent" data-att-bulk-button disabled>
                                    <ic:icon name="user-minus"/><c:out value="${t['attendance.bulkMarkAbsent']}"/></button>
                            </form>
                            <%-- Sortable headings (js/attendance.js): tap to sort, tap again to reverse. --%>
                            <table class="att-table att-people" data-att-table>
                                <thead>
                                <tr>
                                    <th class="att-pick"><input type="checkbox" data-check-all="att-reg" form="att-bulk-reg"
                                            aria-label="<c:out value="${t['attendance.bulkTickAll']}"/>" title="<c:out value="${t['attendance.bulkTickAll']}"/>"></th>
                                    <th aria-sort="ascending" class="att-name-col"><button type="button" class="sort-button" data-att-sort="name"><c:out value="${t['attendance.colEmployee']}"/></button></th>
                                    <th><button type="button" class="sort-button" data-att-sort="line"><c:out value="${t['attendance.line']}"/></button></th>
                                    <th><button type="button" class="sort-button" data-att-sort="section"><c:out value="${t['attendance.colSection']}"/></button></th>
                                    <th><button type="button" class="sort-button" data-att-sort="state"><c:out value="${t['attendance.attendance']}"/></button></th>
                                    <th><c:out value="${t['attendance.colMark']}"/></th>
                                </tr>
                                </thead>
                                <tbody>
                                <c:forEach items="${att.people}" var="p">
                                    <c:set var="pState" value="${p.present ? 'present' : p.absent ? 'absent' : 'pending'}"/>
                                    <tr id="att-emp-${p.employeeId}" data-att-name="<c:out value='${p.name}'/>" data-att-state="${pState}"
                                        data-att-lines="<c:out value='${p.linesKey}'/>" data-att-leaders="<c:out value='${p.leadersKey}'/>"
                                        data-sort-name="<c:out value='${p.name}'/>" data-sort-line="<c:out value='${p.linesText}'/>"
                                        data-sort-section="<c:out value='${p.driver ? t["attendance.driverRole"] : p.sectionNamesText}'/>" data-sort-state="${pState == 'pending' ? 1 : pState == 'absent' ? 2 : 3}">
                                        <td class="att-pick"><c:if test="${p.editable}"><input type="checkbox" name="pick" form="att-bulk-reg"
                                                data-check-group="att-reg" value="${p.driver ? 'd:' : 'a:'}${p.driver ? p.driverRowId : p.assignmentId}"
                                                aria-label="<c:out value='${p.name}'/>"></c:if></td>
                                        <td>
                                            <span class="att-who"><ic:icon name="user"/><span>
                                                <strong><c:out value="${p.name}"/></strong>
                                                <c:if test="${not empty p.clockIn}"><span class="att-clock"><ic:icon name="clock"/><c:out value="${ui:fmt1(t, 'attendance.clockIn', ui:ampm(t, p.clockIn))}"/></span></c:if>
                                            </span></span>
                                        </td>
                                        <td><c:out value="${p.linesText}"/></td>
                                        <td><c:choose>
                                            <c:when test="${p.driver}"><span class="att-driver"><ic:icon name="truck"/><c:out value="${t['attendance.driverRole']}"/></span></c:when>
                                            <c:otherwise><c:out value="${p.sectionNamesText}"/></c:otherwise>
                                        </c:choose></td>
                                        <td><span class="att-pill ${pState}"><c:out value="${t['attendance.f'.concat(pState == 'present' ? 'Present' : pState == 'absent' ? 'Absent' : 'Pending')]}"/></span></td>
                                        <td>
                                            <c:choose>
                                                <c:when test="${p.editable}">
                                                    <div class="att-tap">
                                                        <c:forEach items="${['PRESENT', 'ABSENT']}" var="a">
                                                            <c:set var="aOn" value="${(a == 'PRESENT' and p.present) or (a == 'ABSENT' and p.absent)}"/>
                                                            <form method="post" action="<c:url value='/roster/attendance'/>" class="inline">
                                                                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                                                <c:choose>
                                                                    <c:when test="${p.driver}">
                                                                        <input type="hidden" name="action" value="markDriver">
                                                                        <input type="hidden" name="driverRow" value="<c:out value='${p.driverRowId}'/>">
                                                                    </c:when>
                                                                    <c:otherwise>
                                                                        <input type="hidden" name="action" value="mark">
                                                                        <input type="hidden" name="assignment" value="<c:out value='${p.assignmentId}'/>">
                                                                    </c:otherwise>
                                                                </c:choose>
                                                                <input type="hidden" name="employee" value="<c:out value='${p.employeeId}'/>">
                                                                <input type="hidden" name="value" value="${a}">
                                                                <input type="hidden" name="back" value="<c:out value='${freeBack}'/>">
                                                                <button type="submit" class="att-btn ${a == 'PRESENT' ? 'present' : 'absent'}${aOn ? ' on' : ''}" ${aOn ? 'disabled aria-pressed="true"' : 'aria-pressed="false"'}>
                                                                    <ic:icon name="${a == 'PRESENT' ? 'check' : 'user-minus'}"/><c:out value="${t[a == 'PRESENT' ? 'attendance.fPresent' : 'attendance.fAbsent']}"/></button>
                                                            </form>
                                                        </c:forEach>
                                                    </div>
                                                </c:when>
                                                <c:otherwise><span class="hint"><c:out value="${t['attendance.notYours']}"/></span></c:otherwise>
                                            </c:choose>
                                        </td>
                                    </tr>
                                </c:forEach>
                                </tbody>
                            </table>
                            <p class="hint att-empty" data-att-nomatch hidden><c:out value="${t['attendance.noMatchFilters']}"/></p>
                        </c:otherwise>
                    </c:choose>
                </section>

                <%-- ===================== Empty rosters ===================== --%>
                <c:if test="${not empty att.emptyRosters}">
                    <section class="att-empty-rosters" data-att-empties>
                        <h2 class="att-section-title"><c:out value="${t['attendance.emptyTitle']}"/></h2>
                        <c:forEach items="${att.emptyRosters}" var="l">
                            <div class="att-card att-empty-card folded" id="att-line-${l.lineId}" data-att-empty-card
                                 data-att-lines="<c:out value='${l.linesKey}|${l.lineName}'/>">
                                <div class="att-card-head">
                                    <c:choose>
                                        <c:when test="${not empty l.sectionsText}">
                                            <button type="button" class="att-fold" data-att-fold aria-expanded="false"
                                                    aria-controls="att-body-${l.lineId}" aria-label="<c:out value="${t['attendance.fold']}"/>"><ic:icon name="chevron-right"/></button>
                                        </c:when>
                                        <c:otherwise><span class="att-fold-space"></span></c:otherwise>
                                    </c:choose>
                                    <div class="att-card-name">
                                        <h3><c:out value="${l.lineName}"/></h3>
                                        <c:if test="${not empty l.crewNames}"><span class="hint"><c:out value="${ui:fmt1(t, 'attendance.sharesWith', l.crewNames)}"/></span></c:if>
                                    </div>
                                    <c:choose>
                                        <c:when test="${l.notRunning}"><span class="badge paused"><ic:icon name="circle-pause"/><c:out value="${t['rosterStatus.NOT_RUN']}"/></span></c:when>
                                        <c:when test="${not l.started}"><span class="att-pill pending"><c:out value="${t['attendance.notStartedTag']}"/></span></c:when>
                                        <c:otherwise><span class="att-pill none"><c:out value="${t['attendance.noOneAssigned']}"/></span></c:otherwise>
                                    </c:choose>
                                    <a class="button secondary att-open" href="<c:url value='/roster/line'><c:param name='line' value='${l.lineId}'/></c:url>"><ic:icon name="user"/><c:out value="${t['attendance.openRoster']}"/></a>
                                </div>
                                <c:if test="${not empty l.sectionsText}">
                                    <div class="att-card-body" id="att-body-${l.lineId}">
                                        <p class="hint"><c:out value="${ui:fmt1(t, 'attendance.emptySections', l.sectionsText)}"/></p>
                                    </div>
                                </c:if>
                            </div>
                        </c:forEach>
                    </section>
                </c:if>
            </c:otherwise>
        </c:choose>
        <%-- ===================== Employees without a roster ===================== --%>
        <section class="att-free" id="att-free">
            <div class="att-title">
                <h2 class="att-free-title"><c:out value="${t['attendance.freeTitle']}"/></h2>
                <span class="att-count-chip plain"><c:out value="${fn:length(att.unplaced)}"/></span>
            </div>
            <p class="hint"><c:out value="${t['attendance.freeSub']}"/></p>

            <form method="get" action="<c:url value='/roster/attendance'/>" class="att-filters" data-auto-submit>
                <div>
                    <label for="att-fq"><c:out value="${t['attendance.search']}"/></label>
                    <span class="search-box"><ic:icon name="search"/><input id="att-fq" name="fq" type="search" value="<c:out value='${fq}'/>"
                            placeholder="<c:out value="${t['attendance.searchFree']}"/>"></span>
                </div>

                <div>
                    <label for="att-fatt"><c:out value="${t['attendance.attendance']}"/></label>
                    <select id="att-fatt" name="fatt">
                        <option value=""><c:out value="${t['attendance.allStatuses']}"/></option>
                        <option value="PENDING" ${fatt == 'PENDING' ? 'selected' : ''}><c:out value="${t['attendance.fPending']}"/></option>
                        <option value="PRESENT" ${fatt == 'PRESENT' ? 'selected' : ''}><c:out value="${t['attendance.fPresent']}"/></option>
                        <option value="ABSENT" ${fatt == 'ABSENT' ? 'selected' : ''}><c:out value="${t['attendance.fAbsent']}"/></option>
                    </select>
                </div>
                <input type="hidden" name="sort" value="<c:out value='${pg.sort}'/>">
                <input type="hidden" name="dir" value="${pg.ascending ? 'asc' : 'desc'}">
                <input type="hidden" name="size" value="<c:out value='${pg.size}'/>">
                <button type="submit" class="button secondary att-apply"><c:out value="${t['structure.apply']}"/></button>
                <c:if test="${freeFiltered}">
                    <a class="att-clear" href="<c:url value='/roster/attendance'/>#att-free"><c:out value="${t['attendance.clearFilters']}"/></a>
                </c:if>
            </form>

            <div class="att-card">
                <c:choose>
                    <c:when test="${empty att.unplaced}"><p class="hint att-empty"><c:out value="${t['attendance.freeNone']}"/></p></c:when>
                    <c:when test="${pg.total == 0}"><p class="hint att-empty"><c:out value="${t['attendance.freeNoMatch']}"/></p></c:when>
                    <c:otherwise>
                        <form method="post" action="<c:url value='/roster/attendance'/>" id="att-bulk-free" class="att-bulk" data-att-bulk>
                            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                            <input type="hidden" name="action" value="markMany">
                            <input type="hidden" name="back" value="<c:out value='${freeBack}'/>#att-free">
                            <span class="att-bulk-count" data-att-bulk-count data-text="<c:out value="${t['attendance.bulkSelected']}"/>"></span>
                            <button type="submit" name="value" value="PRESENT" class="att-btn present" data-att-bulk-button disabled>
                                <ic:icon name="check"/><c:out value="${t['attendance.bulkMarkPresent']}"/></button>
                            <button type="submit" name="value" value="ABSENT" class="att-btn absent" data-att-bulk-button disabled>
                                <ic:icon name="user-minus"/><c:out value="${t['attendance.bulkMarkAbsent']}"/></button>
                        </form>
                        <table class="att-table att-free-table">
                            <thead>
                            <tr>
                                <th class="att-pick"><input type="checkbox" data-check-all="att-free" form="att-bulk-free"
                                        aria-label="<c:out value="${t['attendance.bulkTickAll']}"/>" title="<c:out value="${t['attendance.bulkTickAll']}"/>"></th>
                                <th class="att-name-col" aria-sort="${pg.sort == 'name' ? (pg.ascending ? 'ascending' : 'descending') : 'none'}"><a class="sort-link" href="<c:out value="${pg.sortUrl('name')}"/>#att-free"><c:out value="${t['attendance.colEmployee']}"/></a></th>

                                <th><c:out value="${t['attendance.colStatus']}"/></th>
                                <th><c:out value="${t['attendance.colMark']}"/></th>
                            </tr>
                            </thead>
                            <tbody>
                            <c:forEach items="${pg.rows}" var="u">
                                <c:set var="uState" value="${u.present ? 'present' : u.absent ? 'absent' : 'pending'}"/>
                                <tr>
                                    <td class="att-pick"><input type="checkbox" name="pick" form="att-bulk-free" data-check-group="att-free"
                                            value="f:${u.employeeId}" aria-label="<c:out value='${u.name}'/>"></td>
                                    <td>
                                        <span class="att-who"><ic:icon name="user"/><span>
                                            <strong><c:out value="${u.name}"/></strong>
                                            <c:if test="${not empty u.clockIn}"><span class="att-clock"><ic:icon name="clock"/><c:out value="${ui:fmt1(t, 'attendance.clockIn', ui:ampm(t, u.clockIn))}"/></span></c:if>
                                        </span></span>
                                    </td>

                                    <td><span class="att-pill ${uState}"><c:out value="${t['attendance.f'.concat(uState == 'present' ? 'Present' : uState == 'absent' ? 'Absent' : 'Pending')]}"/></span></td>
                                    <td>
                                        <div class="att-tap">
                                            <c:forEach items="${['PRESENT', 'ABSENT']}" var="a">
                                                <c:set var="aOn" value="${(a == 'PRESENT' and u.present) or (a == 'ABSENT' and u.absent)}"/>
                                                <form method="post" action="<c:url value='/roster/attendance'/>" class="inline">
                                                    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                                    <input type="hidden" name="action" value="markFree">
                                                    <input type="hidden" name="employee" value="<c:out value='${u.employeeId}'/>">
                                                    <input type="hidden" name="value" value="${a}">
                                                    <input type="hidden" name="back" value="<c:out value='${freeBack}'/>">
                                                    <button type="submit" class="att-btn ${a == 'PRESENT' ? 'present' : 'absent'}${aOn ? ' on' : ''}" ${aOn ? 'disabled aria-pressed="true"' : 'aria-pressed="false"'}>
                                                        <ic:icon name="${a == 'PRESENT' ? 'check' : 'user-minus'}"/><c:out value="${t[a == 'PRESENT' ? 'attendance.fPresent' : 'attendance.fAbsent']}"/></button>
                                                </form>
                                            </c:forEach>
                                        </div>
                                    </td>
                                </tr>
                            </c:forEach>
                            </tbody>
                        </table>
                        <%@ include file="/WEB-INF/jspf/pager.jspf" %>
                    </c:otherwise>
                </c:choose>
            </div>
        </section>
    </c:otherwise>
</c:choose>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
