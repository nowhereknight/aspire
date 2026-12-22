<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Settings (ADMIN). Owner's picture (2026-12-07): a list of the groups on the left (jumps to
     each card), one white card per group with a row per setting (name, "In use" / "Pending" tag,
     help, worked example | box + unit), the versatility weights as I / L / U / O boxes (U = 100,
     fixed), and one "Save changes" at the bottom. Values are checked on the server (whole numbers
     in a range, or yes/no) and take effect at once. Field names = the setting keys. --%>
<c:set var="pageTitle" value="${t['nav.settings']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<h1><ic:icon name="settings"/><c:out value="${t['nav.settings']}"/></h1>
<p class="lead"><c:out value="${t['settings.intro']}"/></p>

<div class="settings-layout">
    <nav class="settings-nav" aria-label="<c:out value="${t['settings.groups']}"/>">
        <c:forEach items="${groups}" var="g">
            <a href="#grp-${g.code}"><ic:icon name="${g.icon}"/><span><c:out value="${t['settings.group.'.concat(g.code)]}"/></span></a>
        </c:forEach>
    </nav>

    <form method="post" action="<c:url value='/admin/settings'/>" class="settings-form">
        <input type="hidden" name="csrf" value="<c:out value='${csrfToken}'/>">
        <c:forEach items="${groups}" var="g">
            <section class="settings-card" id="grp-${g.code}">
                <h2><ic:icon name="${g.icon}"/><c:out value="${t['settings.group.'.concat(g.code)]}"/></h2>
                <c:choose>
                    <%-- Versatility: one row, I / L / U / O; U is the base (100 %, not a setting). --%>
                    <c:when test="${g.code == 'VERSATILITY'}">
                        <div class="setting-row versatility-row">
                            <div class="setting-text">
                                <div class="setting-name"><c:out value="${t['settings.versatilityWeights']}"/>
                                    <span class="setting-tag in-use"><c:out value="${t['settings.inUse']}"/></span></div>
                                <p class="hint"><c:out value="${t['settings.versatilityHelp']}"/></p>
                            </div>
                            <div class="weight-boxes">
                                <c:forEach items="${g.settings}" var="s">
                                    <c:set var="lv" value="${s.key == 'VERSATILITY_I_PERCENT' ? 'I' : (s.key == 'VERSATILITY_L_PERCENT' ? 'L' : 'O')}"/>
                                    <c:if test="${lv == 'O'}">
                                        <div class="weight lv-U">
                                            <span class="lv-badge">U</span>
                                            <span class="setting-input"><input type="number" value="100" disabled aria-label="U"><span class="unit">%</span></span>
                                            <span class="weight-note"><c:out value="${t['settings.baseline']}"/></span>
                                        </div>
                                        <c:set var="oWeight" value="${s.number}"/>
                                    </c:if>
                                    <div class="weight lv-${lv}">
                                        <label class="lv-badge" for="${s.key}"><c:out value="${lv}"/></label>
                                        <span class="setting-input"><input id="${s.key}" name="${s.key}" type="number" inputmode="numeric" required
                                               min="${s.min}" max="${s.max}" value="<c:out value='${s.value}'/>" title="<c:out value="${t['setting.'.concat(s.key)]}"/>"><span class="unit">%</span></span>
                                    </div>
                                </c:forEach>
                            </div>
                            <p class="setting-example"><c:out value="${ui:fmt1(t, 'settings.ex.oWeight', oWeight / 100)}"/></p>
                        </div>
                    </c:when>
                    <c:otherwise>
                        <c:forEach items="${g.settings}" var="s">
                            <div class="setting-row">
                                <div class="setting-text">
                                    <div class="setting-name"><label for="${s.key}"><c:out value="${t['setting.'.concat(s.key)]}"/></label>
                                        <span class="setting-tag ${s.inUse ? 'in-use' : 'pending'}" title="<c:out value="${s.inUse ? '' : t['settings.pendingWhy.'.concat(s.key)]}"/>"><c:out value="${s.inUse ? t['settings.inUse'] : t['settings.pending']}"/></span></div>
                                    <p class="hint"><c:out value="${t['setting.'.concat(s.key).concat('.help')]}"/></p>
                                    <c:if test="${not s.inUse}"><p class="setting-pending-why"><c:out value="${t['settings.pendingWhy.'.concat(s.key)]}"/></p></c:if>
                                    <%-- Worked examples from the first shift's start time. --%>
                                    <c:if test="${examples.ready}">
                                        <c:choose>
                                            <c:when test="${s.key == 'ROSTER_CONFIRM_MINUTES'}">
                                                <p class="setting-example"><c:out value="${ui:fmt2(t, 'settings.ex.roster', ui:ampm(t, examples.shiftStart), ui:ampm(t, examples.dueAt))}"/></p>
                                            </c:when>
                                            <c:when test="${s.key == 'ATTENDANCE_ABSENT_MINUTES'}">
                                                <p class="setting-example"><c:out value="${ui:fmt2(t, 'settings.ex.absentAt', ui:ampm(t, examples.shiftStart), ui:ampm(t, examples.absentAt))}"/></p>
                                            </c:when>
                                            <c:when test="${s.key == 'ABSENCE_SLOT_HOURS' and not empty examples.absenceTimes}">
                                                <c:set var="absTimes" value=""/>
                                                <c:forEach items="${examples.absenceTimes}" var="at" varStatus="st">
                                                    <c:set var="absTimes" value="${absTimes}${st.first ? '' : ', '}${ui:ampm(t, at)}"/>
                                                </c:forEach>
                                                <p class="setting-example"><c:out value="${ui:fmt2(t, 'settings.ex.absence', ui:ampm(t, examples.shiftStart), absTimes)}"/></p>
                                            </c:when>
                                            <c:when test="${s.key == 'PUNCH_LATE_MINUTES'}">
                                                <p class="setting-example"><c:out value="${ui:fmt3(t, 'settings.ex.punch', ui:ampm(t, examples.shiftStart), ui:ampm(t, examples.punchFrom), ui:ampm(t, examples.punchTo))}"/></p>
                                            </c:when>
                                        </c:choose>
                                    </c:if>
                                </div>
                                <div class="setting-input">
                                    <c:choose>
                                        <c:when test="${s.yesNo}">
                                            <select id="${s.key}" name="${s.key}">
                                                <option value="Y" ${s.value == 'Y' ? 'selected' : ''}><c:out value="${t['settings.allow']}"/></option>
                                                <option value="N" ${s.value == 'N' ? 'selected' : ''}><c:out value="${t['settings.dontAllow']}"/></option>
                                            </select>
                                        </c:when>
                                        <c:otherwise>
                                            <input id="${s.key}" name="${s.key}" type="number" inputmode="numeric" required
                                                   min="${s.min}" max="${s.max}" value="<c:out value='${s.value}'/>">
                                            <span class="unit"><c:out value="${t['settings.unit.'.concat(s.unit)]}"/></span>
                                        </c:otherwise>
                                    </c:choose>
                                </div>
                            </div>
                        </c:forEach>
                    </c:otherwise>
                </c:choose>
            </section>
        </c:forEach>
        <div class="settings-foot">
            <p class="hint"><ic:icon name="info"/><c:out value="${t['settings.footHint']}"/></p>
            <button type="submit" class="button"><c:out value="${t['settings.saveChanges']}"/></button>
        </div>
    </form>
</div>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
