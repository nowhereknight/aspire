<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Overtime planning (Phase 8, owner 2026-12-03), opened from the ENDING shift's roster:
     which sections need people to stay into the next shift (until its lunch) and who stays.
     Only people certified U/O on the section. Nobody certified: ASPIRE suggests next-shift
     people to swap in; the next shift's supervisor confirms the swap. --%>
<c:set var="pageTitle" value="${ui:fmt1(t, 'overtime.title', plan.line.name)}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>
<c:set var="endName" value="${ui:local(t, plan.endShiftName)}"/>
<c:set var="nextName" value="${ui:local(t, plan.nextShiftName)}"/>

<p><a class="back-link" href="<c:url value='${back}'/>"><ic:icon name="arrow-left"/><c:out value="${plan.line.name}"/> &middot; <c:out value="${plan.day.workDateText}"/> &middot; <c:out value="${endName}"/></a></p>
<h1><ic:icon name="clock"/><c:out value="${ui:fmt1(t, 'overtime.title', plan.line.name)}"/></h1>
<p class="hint"><c:out value="${ui:fmt3(t, 'overtime.intro', endName, nextName, plan.nextDateText)}"/> <c:out value="${ui:fmt2(t, 'overtime.window', ui:ampm(t, plan.fromText), ui:ampm(t, plan.untilText))}"/></p>

<c:choose>
    <c:when test="${plan.over}"><p class="notice"><c:out value="${t['overtime.over']}"/></p></c:when>
    <c:when test="${not plan.canPlan}"><p class="notice"><c:out value="${t['overtime.readOnly']}"/></p></c:when>
</c:choose>
<c:if test="${plan.nextNotRunning}"><p class="error" role="alert"><c:out value="${t['overtime.nextNotRunning']}"/></p></c:if>

<p class="ot-summary">
    <span class="badge"><c:out value="${ui:fmt2(t, 'overtime.counts', plan.neededCount, plan.stayerCount)}"/></span>
    <c:if test="${plan.nobodyCount > 0}"><span class="badge red"><c:out value="${ui:fmt1(t, 'overtime.nobodyCount', plan.nobodyCount)}"/></span></c:if>
    <c:if test="${not empty plan.nextDay}"><a href="<c:url value='/roster/line'><c:param name='line' value='${plan.line.lineId}'/><c:param name='date' value='${plan.nextDateText}'/><c:param name='shift' value='${plan.nextShift}'/></c:url>"><c:out value="${ui:fmt1(t, 'overtime.openNext', nextName)}"/></a></c:if>
</p>

<%-- 1. Where overtime is needed (whole line, main line only, or some sublines). --%>
<section class="card ot-needs">
    <h2><c:out value="${t['overtime.needsTitle']}"/></h2>
    <c:choose>
        <c:when test="${plan.canPlan}">
            <form method="post" action="<c:url value='/roster/overtime'/>" class="form">
                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                <input type="hidden" name="roster" value="<c:out value='${plan.day.rosterId}'/>">
                <input type="hidden" name="action" value="needs">
                <p class="hint"><c:out value="${t['overtime.needsHint']}"/></p>
                <label class="check"><input type="checkbox" data-check-all="ot-all"> <strong><c:out value="${t['overtime.allSections']}"/></strong></label>
                <c:forEach items="${plan.unitIds}" var="lid">
                    <c:set var="first" value="${null}"/>
                    <c:forEach items="${plan.sections}" var="ps"><c:if test="${empty first and ps.block.section.lineId == lid}"><c:set var="first" value="${ps}"/></c:if></c:forEach>
                    <fieldset class="ot-line">
                        <legend><label class="check"><input type="checkbox" data-check-all="ot-line-${lid}" data-check-group="ot-all"> <c:out value="${ui:fmt1(t, 'overtime.allOf', first.block.lineName)}"/></label></legend>
                        <c:forEach items="${plan.sections}" var="ps">
                            <c:if test="${ps.block.section.lineId == lid}">
                                <label class="check"><input type="checkbox" name="section" value="${ps.sectionId}" data-check-group="ot-line-${lid} ot-all" ${ps.needed ? 'checked' : ''}>
                                    <c:out value="${ps.block.section.name}"/><c:if test="${not empty ps.block.section.stationNames}"> <span class="hint inline">(<c:out value="${ps.block.section.stationNames}"/>)</span></c:if></label>
                            </c:if>
                        </c:forEach>
                    </fieldset>
                </c:forEach>
                <button type="submit" class="button"><ic:icon name="check"/><c:out value="${t['overtime.needsSave']}"/></button>
            </form>
        </c:when>
        <c:when test="${plan.neededCount == 0}"><p class="hint"><c:out value="${t['overtime.noneNeeded']}"/></p></c:when>
        <c:otherwise>
            <ul><c:forEach items="${plan.sections}" var="ps"><c:if test="${ps.needed}"><li><c:out value="${ps.block.label}"/></li></c:if></c:forEach></ul>
        </c:otherwise>
    </c:choose>
</section>

<%-- 2. Who stays, per section that needs it. --%>
<c:forEach items="${plan.sections}" var="ps">
    <c:if test="${ps.needed or not empty ps.stayers or not empty ps.swaps}">
        <section class="card ot-section ${ps.nobody and not ps.swapWaiting ? 'short' : ''}" id="ot-${ps.sectionId}">
            <h2><c:out value="${ps.block.label}"/><c:if test="${not empty ps.block.section.stationNames}"> <span class="hint inline">(<c:out value="${ps.block.section.stationNames}"/>)</span></c:if></h2>

            <c:choose>
                <c:when test="${not empty ps.stayers}">
                    <ul class="ot-stayers">
                        <c:forEach items="${ps.stayers}" var="e">
                            <li><ic:icon name="clock"/> <c:out value="${e.associateId}"/> &middot; <c:out value="${e.name}"/>
                                <span class="hint inline"><c:out value="${ui:fmt1(t, 'overtime.stays', ui:ampm(t, e.toText))}"/></span>
                                <c:if test="${plan.canPlan}">
                                    <form method="post" action="<c:url value='/roster/overtime'/>" class="inline-form">
                                        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                        <input type="hidden" name="roster" value="<c:out value='${plan.day.rosterId}'/>">
                                        <input type="hidden" name="action" value="unstay">
                                        <input type="hidden" name="assignment" value="<c:out value='${e.assignmentId}'/>">
                                        <button type="submit" class="button secondary small"><c:out value="${t['overtime.remove']}"/></button>
                                    </form>
                                </c:if>
                            </li>
                        </c:forEach>
                    </ul>
                </c:when>
                <c:when test="${ps.nobodyCertified}">
                    <p class="error" role="alert"><ic:icon name="triangle-alert"/> <c:out value="${ui:fmt1(t, 'overtime.nobodyCertified', endName)}"/></p>
                </c:when>
                <c:when test="${ps.nobody}">
                    <p class="error"><c:out value="${t['overtime.nobody']}"/></p>
                </c:when>
            </c:choose>

            <%-- Add someone of the ending shift who is certified here. --%>
            <c:if test="${plan.canPlan and not plan.nextNotRunning and not empty ps.candidates}">
                <form method="post" action="<c:url value='/roster/overtime'/>" class="form inline-form">
                    <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                    <input type="hidden" name="roster" value="<c:out value='${plan.day.rosterId}'/>">
                    <input type="hidden" name="action" value="stay">
                    <input type="hidden" name="section" value="<c:out value='${ps.sectionId}'/>">
                    <label for="who-${ps.sectionId}"><c:out value="${t['overtime.whoStays']}"/></label>
                    <select id="who-${ps.sectionId}" name="employee" required>
                        <option value=""></option>
                        <c:forEach items="${ps.candidates}" var="cand">
                            <option value="${cand.employeeId}"><c:out value="${cand.associateId}"/> · <c:out value="${cand.name}"/> (<c:out value="${cand.levelCode}"/>) — <c:out value="${cand.where}"/></option>
                        </c:forEach>
                    </select>
                    <button type="submit" class="button small"><ic:icon name="user-plus"/><c:out value="${t['overtime.addStayer']}"/></button>
                </form>
            </c:if>

            <%-- Swaps proposed for this section. --%>
            <c:forEach items="${ps.swaps}" var="w">
                <div class="ot-swap ${w.proposed ? 'waiting' : ''}">
                    <p><strong><c:out value="${ui:fmt2(t, 'overtime.swapRow', w.name, ui:ampm(t, plan.untilText))}"/></strong>
                        <c:choose>
                            <c:when test="${not empty w.stayerId}"><br><c:out value="${ui:fmt2(t, 'overtime.swapStayer', w.stayerName, plan.sectionNames[w.fromSectionId])}"/></c:when>
                            <c:when test="${not empty w.fromSectionId}"><br><c:out value="${ui:fmt1(t, 'overtime.swapNoStayer', plan.sectionNames[w.fromSectionId])}"/></c:when>
                        </c:choose>
                        <br><span class="hint inline"><c:out value="${ui:fmt1(t, 'overtime.proposedBy', w.proposedByName)}"/></span>
                        <span class="badge ${w.proposed ? 'blue' : 'green'}"><c:out value="${w.proposed ? t['overtime.swapWaiting'] : t['overtime.swapDone']}"/></span></p>
                    <c:if test="${w.proposed and (plan.canDecide or plan.canPlan)}">
                        <form method="post" action="<c:url value='/roster/overtime'/>" class="inline-form">
                            <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                            <input type="hidden" name="roster" value="<c:out value='${plan.day.rosterId}'/>">
                            <input type="hidden" name="swap" value="<c:out value='${w.swapId}'/>">
                            <c:if test="${plan.canDecide}"><button type="submit" name="action" value="confirm" class="button small confirm"><ic:icon name="check"/><c:out value="${t['overtime.confirm']}"/></button></c:if>
                            <button type="submit" name="action" value="refuse" class="button secondary small"><c:out value="${plan.canDecide ? t['overtime.refuse'] : t['overtime.withdraw']}"/></button>
                        </form>
                    </c:if>
                </div>
            </c:forEach>

            <%-- Nobody certified can stay: next-shift people certified here, to swap in. --%>
            <c:if test="${ps.nobodyCertified and not ps.swapWaiting and not plan.over}">
                <h3><c:out value="${ui:fmt1(t, 'overtime.suggestTitle', nextName)}"/></h3>
                <c:choose>
                    <c:when test="${empty ps.suggestions}"><p class="hint"><c:out value="${ui:fmt1(t, 'overtime.noSuggestions', nextName)}"/></p></c:when>
                    <c:otherwise>
                        <div class="table-wrap">
                        <table class="data">
                            <tbody>
                            <c:forEach items="${ps.suggestions}" var="sg">
                                <tr>
                                    <td><c:out value="${sg.person.associateId}"/> &middot; <c:out value="${sg.person.name}"/> (<c:out value="${sg.person.levelCode}"/>)<br>
                                        <span class="hint inline"><c:out value="${empty sg.fromSectionId ? t['overtime.suggestFree'] : ui:fmt1(t, 'overtime.suggestFrom', sg.fromSection)}"/></span></td>
                                    <td>
                                        <c:if test="${plan.canPlan and not plan.nextNotRunning}">
                                            <form method="post" action="<c:url value='/roster/overtime'/>" class="inline-form">
                                                <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
                                                <input type="hidden" name="roster" value="<c:out value='${plan.day.rosterId}'/>">
                                                <input type="hidden" name="action" value="propose">
                                                <input type="hidden" name="section" value="<c:out value='${ps.sectionId}'/>">
                                                <input type="hidden" name="employee" value="<c:out value='${sg.person.employeeId}'/>">
                                                <c:if test="${not empty sg.fromSectionId}">
                                                    <label for="taker-${ps.sectionId}-${sg.person.employeeId}"><c:out value="${ui:fmt1(t, 'overtime.takesPlace', endName)}"/></label>
                                                    <select id="taker-${ps.sectionId}-${sg.person.employeeId}" name="stayer">
                                                        <option value=""><c:out value="${t['overtime.noTaker']}"/></option>
                                                        <c:forEach items="${sg.stayers}" var="cand">
                                                            <option value="${cand.employeeId}"><c:out value="${cand.associateId}"/> · <c:out value="${cand.name}"/> (<c:out value="${cand.levelCode}"/>) — <c:out value="${cand.where}"/></option>
                                                        </c:forEach>
                                                    </select>
                                                </c:if>
                                                <button type="submit" class="button small"><c:out value="${t['overtime.propose']}"/></button>
                                            </form>
                                        </c:if>
                                    </td>
                                </tr>
                            </c:forEach>
                            </tbody>
                        </table>
                        </div>
                    </c:otherwise>
                </c:choose>
            </c:if>
        </section>
    </c:if>
</c:forEach>

<script src="<c:url value='/js/check-all.js'/>"></script>
<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
