<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- ILUO analysis (owner, 2026-12-07; IluoAnalysisService): how current certifications spread over
     I, L, U and O. Filters area + shift (lists send themselves). Summary tiles and one level bar for
     everything selected; then a folding section per team leader (per shift; "No team leader" last)
     with a row per line they lead (no level bar per line: owner, 2026-12-07): I / L / U / O counts, people, qualified %, expiring soon,
     critical sections short of their minimum, and a link to the line's training matrix.
     Bars sized by js/chart-sizes.js (no inline styles allowed). Printable. --%>
<c:set var="pageTitle" value="${t['analysis.title']}"/>
<c:set var="bodyClass" value="wide"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<%-- Header (owner's picture, 2026-12-07): title + subtitle, white "Print" button, filters, then the
     "Operator qualifications" card, the "Critical sections short" card (orange) and "How counts are calculated". --%>
<div class="page-head iluo-head">
    <div>
        <h1><ic:icon name="chart-column"/><c:out value="${t['analysis.title']}"/></h1>
        <p class="iluo-subtitle"><c:out value="${t['analysis.subtitle']}"/></p>
    </div>
    <div class="page-head-actions no-print">
        <button type="button" class="button outline" data-print><ic:icon name="printer"/><c:out value="${t['record.printNow']}"/></button>
    </div>
</div>

<form method="get" action="<c:url value='/reports/iluo'/>" class="form filters no-print" data-auto-submit>
    <div>
        <label for="area"><c:out value="${t['versatility.area']}"/></label>
        <select id="area" name="area">
            <option value=""><c:out value="${t['versatility.allAreas']}"/></option>
            <c:forEach items="${areas}" var="a">
                <option value="${a.areaId}" ${a.areaId == areaId ? 'selected' : ''}><c:out value="${a.name}"/></option>
            </c:forEach>
            <option value="0" ${areaId != null and areaId == 0 ? 'selected' : ''}><c:out value="${t['structure.noArea']}"/></option>
        </select>
    </div>
    <div>
        <label for="shift"><c:out value="${t['users.col.shift']}"/></label>
        <select id="shift" name="shift">
            <option value=""><c:out value="${t['report.allShifts']}"/></option>
            <c:forEach items="${shifts}" var="s">
                <option value="<c:out value='${s.code}'/>" ${s.code == shift ? 'selected' : ''}><c:out value="${ui:local(t, s.name)}"/></option>
            </c:forEach>
        </select>
    </div>
    <noscript><button type="submit" class="button"><c:out value="${t['report.show']}"/></button></noscript>
</form>
<p class="hint print-note"><c:out value="${ui:fmt2(t, 'record.printed', ui:ampm(t, printedAt), user.displayName)}"/></p>

<%-- Everything selected (owner, 2026-12-07): certified vs not certified people. Base = ACTIVE operators of
     the shift chosen (and those with no shift on record); certified = U or O on a section of the lines selected. --%>
<c:set var="p" value="${result.plant}"/>
<c:set var="critShort" value="0"/>
<c:set var="critAll" value="0"/>
<c:forEach items="${result.groups}" var="g"><c:set var="critShort" value="${critShort + g.criticalShort}"/><c:set var="critAll" value="${critAll + g.criticalSections}"/></c:forEach>
<div class="iluo-cards">
    <%-- Certified vs not certified as a pie (owner, 2026-12-11; replaced the "Operator qualifications" numbers
         and the split bar). An SVG circle drawn with a thick stroke: pathLength 100, so the dash = the percent
         (attributes, not inline styles: allowed by the Content-Security-Policy). Colours are attributes too, so it
         draws right even with an old copy of the style sheet (Chrome, 2026-12-11). --%>
    <section class="iluo-card iluo-ops">
        <div class="iluo-card-head">
            <ic:icon name="users"/>
            <div>
                <h2><c:out value="${t['analysis.certifiedVs']}"/></h2>
                <span class="iluo-card-sub"><c:out value="${ui:fmt1(t, 'analysis.activeOps', result.operators)}"/></span>
            </div>
        </div>
        <div class="iluo-pie-row">
            <svg class="iluo-pie" viewBox="0 0 100 100" role="img"
                 aria-label="<c:out value="${t['analysis.legend.certified']}"/> ${result.certified}, <c:out value="${t['analysis.legend.uncertified']}"/> ${result.uncertified}">
                <circle class="pie-no" cx="50" cy="50" r="25" fill="none" stroke="#c9d0d9" stroke-width="50"/>
                <c:if test="${result.certified > 0}">
                    <circle class="pie-yes" cx="50" cy="50" r="25" fill="none" stroke="#21a064" stroke-width="50" pathLength="100"
                            stroke-dasharray="${result.certifiedWidth} 100" transform="rotate(-90 50 50)"><title><c:out value="${t['analysis.legend.certified']}"/>: ${result.certified}</title></circle>
                </c:if>
            </svg>
            <div class="iluo-ops-nums">
                <div>
                    <span class="iluo-key"><span class="swatch cert-yes"></span><c:out value="${t['analysis.legend.certified']}"/></span>
                    <strong class="iluo-big"><c:out value="${result.certified}"/></strong>
                    <span class="iluo-pct yes"><c:out value="${ui:fmt1(t, 'analysis.pct', result.certifiedPercent1)}"/></span>
                    <p><c:out value="${t['analysis.qualifiedSub']}"/></p>
                </div>
                <div>
                    <span class="iluo-key"><span class="swatch cert-no"></span><c:out value="${t['analysis.legend.uncertified']}"/></span>
                    <strong class="iluo-big"><c:out value="${result.uncertified}"/></strong>
                    <span class="iluo-pct no"><c:out value="${ui:fmt1(t, 'analysis.pct', result.uncertifiedPercent1)}"/></span>
                    <p><c:out value="${t['analysis.notQualifiedSub']}"/></p>
                </div>
            </div>
        </div>
    </section>
    <section class="iluo-card iluo-crit ${critShort > 0 ? 'short' : ''}">
        <div class="iluo-card-head">
            <ic:icon name="shield-alert"/>
            <h2><c:out value="${t['analysis.stat.short']}"/></h2>
        </div>
        <strong class="iluo-big"><c:out value="${ui:fmt2(t, 'analysis.critOf', critShort, critAll)}"/></strong>
        <p><c:out value="${t['analysis.critSub']}"/></p>
    </section>
</div>
<div class="iluo-how">
    <ic:icon name="info"/>
    <div>
        <h2><c:out value="${t['analysis.howTitle']}"/></h2>
        <p><c:out value="${t['analysis.howText']}"/></p>
    </div>
</div>

<%-- The certified vs not certified split bar was here: now the pie in the first card (owner, 2026-12-11). --%>

<%-- Ratio by team leader (owner, 2026-12-07): a column per team leader section below (same order), height =
     ratio, dashed line at the healthy ratio (3); green at or above it, blue below. A column jumps to
     that team leader's section. The tables below are the same numbers as text. --%>
<c:if test="${not empty result.groups}">
<section class="hire-chart iluo-ratio print-new-page">
    <h2 class="iluo-h2"><c:out value="${t['analysis.ratioChart']}"/></h2>
    <div class="ratio-scroll">
        <div class="ratio-inner">
            <div class="ratio-area" role="img" aria-label="<c:out value="${t['analysis.ratioChart']}"/>: <c:forEach items="${result.groups}" var="g" varStatus="st"><c:out value="${empty g.leaderName ? t['analysis.noLeader'] : g.leaderName}"/> <c:out value="${g.ratio}"/>${st.last ? '' : ', '}</c:forEach>">
                <c:forEach items="${result.ticks}" var="tk">
                    <span class="ratio-grid" data-size="${tk.percent}" data-size-prop="bottom"><span class="ratio-tick">${tk.value}</span></span>
                </c:forEach>
                <span class="ratio-healthy" data-size="${result.healthyPercent}" data-size-prop="bottom"><span class="ratio-healthy-label"><c:out value="${ui:fmt1(t, 'analysis.healthyLine', result.healthyRatio)}"/></span></span>
                <div class="ratio-cols">
                    <c:forEach items="${result.groups}" var="g">
                        <c:set var="colShift"><c:forEach items="${shifts}" var="s"><c:if test="${s.code == g.shiftCode}"><c:out value="${ui:local(t, s.name)}"/></c:if></c:forEach></c:set>
                        <a class="ratio-col" href="#tl-${g.anchor}" title="<c:out value="${empty g.leaderName ? t['analysis.noLeader'] : g.leaderName}"/> &middot; ${colShift}: <c:out value="${g.ratio}"/> (${g.ratioPeople} / ${g.ratioSections})">
                            <span class="ratio-bar ${g.ratioHealthy ? 'healthy' : ''}" data-size="${g.chartHeight}" data-size-prop="height"><span class="ratio-value"><c:out value="${g.ratio}"/></span></span>
                        </a>
                    </c:forEach>
                </div>
            </div>
            <div class="ratio-labels">
                <c:forEach items="${result.groups}" var="g">
                    <c:set var="colShift"><c:forEach items="${shifts}" var="s"><c:if test="${s.code == g.shiftCode}"><c:out value="${ui:local(t, s.name)}"/></c:if></c:forEach></c:set>
                    <span class="ratio-label"><c:out value="${empty g.leaderName ? t['analysis.noLeader'] : g.leaderName}"/><br><small>${colShift}</small></span>
                </c:forEach>
            </div>
        </div>
    </div>
    <ul class="chart-legend">
        <li><span class="swatch ratio-ok"></span><c:out value="${ui:fmt1(t, 'analysis.legend.healthy', result.healthyRatio)}"/></li>
        <li><span class="swatch ratio-low"></span><c:out value="${ui:fmt1(t, 'analysis.legend.belowHealthy', result.healthyRatio)}"/></li>
        <li><span class="swatch ratio-line"></span><c:out value="${ui:fmt1(t, 'analysis.healthyLine', result.healthyRatio)}"/></li>
    </ul>
    <p class="hint"><c:out value="${t['analysis.ratioChartHint']}"/></p>
</section>
</c:if>

<%-- One section per team leader (and shift). --%>
<c:if test="${empty result.groups}"><p class="hint"><c:out value="${t['analysis.noLines']}"/></p></c:if>
<c:forEach items="${result.groups}" var="g">
    <c:set var="shiftName"><c:forEach items="${shifts}" var="s"><c:if test="${s.code == g.shiftCode}"><c:out value="${ui:local(t, s.name)}"/></c:if></c:forEach></c:set>
    <details class="line-card iluo-group print-new-page" id="tl-${g.anchor}" open>
        <summary class="iluo-group-head">
            <span class="hire-tile-icon"><ic:icon name="${empty g.leaderName ? 'user-round-minus' : 'user-check'}"/></span>
            <span class="iluo-group-title">
                <strong><c:out value="${empty g.leaderName ? t['analysis.noLeader'] : g.leaderName}"/></strong>
                <span class="hint inline"><c:out value="${t['analysis.teamLeader']}"/> &middot; ${shiftName}<c:if test="${not empty g.supervisors}"> &middot; <c:out value="${ui:fmt1(t, 'analysis.supervisor', g.supervisors)}"/></c:if></span>
            </span>
            <span class="iluo-group-nums">
                <span title="<c:out value="${t['analysis.ratioHint']}"/>"><c:out value="${t['analysis.col.ratio']}"/> <strong class="${g.ratioLow ? 'iluo-warn' : ''}"><c:out value="${g.ratio}"/></strong></span>
                <span><c:out value="${ui:fmt1(t, 'analysis.lineCount', fn:length(g.lines))}"/></span>
                <c:if test="${g.criticalShort > 0}"><span class="badge critical short"><c:out value="${ui:fmt1(t, 'analysis.shortCount', g.criticalShort)}"/></span></c:if>
            </span>
            <span class="fold-chevron"><ic:icon name="chevron-down"/></span>
        </summary>
        <%-- Per line (owner, 2026-12-07): certifications per level, qualified people, and the Ratio =
             qualified people / sections (1.00 = one qualified person per section), so lines and team
             leaders of any size compare. The total row adds the lines up. --%>
        <table class="data iluo-table">
            <thead><tr>
                <th><c:out value="${t['attendance.line']}"/></th>
                <c:forEach items="${levels}" var="lv"><th class="lv lv-${lv}" title="<c:out value="${t['versatility.col.'.concat(fn:toLowerCase(lv))]}"/>"><span class="lv-badge"><c:out value="${lv}"/></span></th></c:forEach>
                <th class="num"><c:out value="${t['analysis.col.qualifiedPeople']}"/></th>
                <th class="num"><c:out value="${t['analysis.col.sections']}"/></th>
                <th class="num" title="<c:out value="${t['analysis.ratioHint']}"/>"><c:out value="${t['analysis.col.ratio']}"/></th>
                <th class="no-print"></th>
            </tr></thead>
            <tbody>
            <c:forEach items="${g.lines}" var="ln">
                <tr>
                    <td class="${ln.subline ? 'iluo-sub' : ''}"><c:out value="${ln.name}"/></td>
                    <c:forEach items="${levels}" var="lv"><c:set var="n" value="${ln[fn:toLowerCase(lv)]}"/>
                        <td class="lv lv-${lv}"><span class="${n > 0 ? 'lv-pill' : 'lv-zero'}">${n}</span></td></c:forEach>
                    <td class="num">${ln.qualifiedPeople}</td>
                    <td class="num">${ln.sections}</td>
                    <td class="num ${ln.ratioLow ? 'iluo-warn' : ''}"><c:out value="${ln.ratio}"/></td>
                    <td class="no-print"><a class="text-button" href="<c:url value='/reports/matrix'><c:param name='line' value='${ln.mainLineId}'/><c:param name='shift' value='${g.shiftCode}'/></c:url>"><c:out value="${t['analysis.openMatrix']}"/></a></td>
                </tr>
            </c:forEach>
            </tbody>
            <tfoot><tr>
                <th><c:out value="${t['analysis.total']}"/></th>
                <c:forEach items="${levels}" var="lv"><c:set var="n" value="${g[fn:toLowerCase(lv)]}"/>
                    <td class="lv lv-${lv}"><span class="${n > 0 ? 'lv-pill' : 'lv-zero'}">${n}</span></td></c:forEach>
                <td class="num">${g.ratioPeople}</td>
                <td class="num">${g.ratioSections}</td>
                <td class="num ${g.ratioLow ? 'iluo-warn' : ''}"><strong><c:out value="${g.ratio}"/></strong></td>
                <td class="no-print"></td>
            </tr></tfoot>
        </table>
    </details>
</c:forEach>

<script src="<c:url value='/js/auto-submit.js'/>" defer></script>
<script src="<c:url value='/js/print-button.js'/>" defer></script>
<script src="<c:url value='/js/chart-sizes.js'/>" defer></script>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
