<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<%@ taglib prefix="ui" uri="http://ajinusa.com/aspire/ui" %>
<%-- Users list (ADMIN): search, filters, sortable headings, batches of 10/20/50. --%>
<c:set var="pageTitle" value="${t['users.title']}"/>
<%@ include file="/WEB-INF/jspf/top.jspf" %>

<h1><ic:icon name="users"/><c:out value="${t['users.title']}"/></h1>
<p class="lead"><c:out value="${t['users.intro']}"/></p>

<form method="get" action="<c:url value='/admin/users'/>" class="form filters">
    <div>
        <label for="q"><c:out value="${t['users.search']}"/></label>
        <input id="q" name="q" type="search" maxlength="50" value="<c:out value='${q}'/>">
    </div>
    <div>
        <label for="status"><c:out value="${t['common.status']}"/></label>
        <select id="status" name="status">
            <option value="ACTIVE" ${status == 'ACTIVE' ? 'selected' : ''}><c:out value="${t['status.ACTIVE']}"/></option>
            <option value="TERMINATED" ${status == 'TERMINATED' ? 'selected' : ''}><c:out value="${t['status.TERMINATED']}"/></option>
            <option value="ALL" ${status == 'ALL' ? 'selected' : ''}><c:out value="${t['users.statusAll']}"/></option>
        </select>
    </div>
    <div>
        <label for="dept"><c:out value="${t['users.col.dept']}"/></label>
        <select id="dept" name="dept">
            <option value=""><c:out value="${t['users.allDepartments']}"/></option>
            <c:forEach items="${departments}" var="d">
                <option value="<c:out value='${d}'/>" ${d == dept ? 'selected' : ''}><c:out value="${d}"/></option>
            </c:forEach>
        </select>
    </div>
    <div>
        <label for="role"><c:out value="${t['users.col.role']}"/></label>
        <select id="role" name="role">
            <option value=""><c:out value="${t['users.allRoles']}"/></option>
            <c:forEach items="${roles}" var="r">
                <option value="<c:out value='${r}'/>" ${r == role ? 'selected' : ''}><c:out value="${t['role.'.concat(r)]}"/></option>
            </c:forEach>
        </select>
    </div>
    <label class="check"><input type="checkbox" name="who" value="signin" ${signInOnly ? 'checked' : ''}>
        <c:out value="${t['users.signInOnly']}"/></label>
    <button type="submit" class="button"><c:out value="${t['common.search']}"/></button>
</form>

<c:choose>
    <c:when test="${pg.total == 0}">
        <p class="notice"><c:out value="${t['users.none']}"/></p>
    </c:when>
    <c:otherwise>
        <table class="data">
            <thead>
            <tr>
                <c:forEach items="${['id', 'name', 'dept', 'hired', 'role']}" var="key">
                    <th aria-sort="${pg.sort == key ? (pg.ascending ? 'ascending' : 'descending') : 'none'}">
                        <a class="sort-link" href="<c:out value='${pg.sortUrl(key)}'/>"><c:out value="${t['users.col.'.concat(key)]}"/></a>
                    </th>
                </c:forEach>
                <th><c:out value="${t['users.col.shift']}"/></th>
                <th><c:out value="${t['users.col.lines']}"/></th>
                <th><c:out value="${t['users.col.signIn']}"/></th>
            </tr>
            </thead>
            <tbody>
            <c:forEach items="${pg.rows}" var="u">
                <tr class="${u.active ? '' : 'inactive'}">
                    <td><a href="<c:url value='/admin/user'><c:param name='id' value='${u.employeeId}'/></c:url>"><c:out value="${u.associateId}"/></a></td>
                    <td><c:out value="${u.lastName}"/>, <c:out value="${u.firstName}"/></td>
                    <td><c:out value="${u.department}"/></td>
                    <td class="nowrap"><c:out value="${u.hireDateText}"/></td>
                    <td><c:out value="${t['role.'.concat(u.role)]}"/></td>
                    <td><c:out value="${u.shiftCode}"/></td>
                    <td><c:choose>
                        <c:when test="${u.sv}"><c:out value="${ui:fmt1(t, 'users.teamCount', u.teamSize)}"/></c:when>
                        <c:otherwise><c:out value="${u.lineNames}"/></c:otherwise>
                    </c:choose></td>
                    <td><c:out value="${u.canSignIn ? t['common.yes'] : t['common.no']}"/></td>
                </tr>
            </c:forEach>
            </tbody>
        </table>
    </c:otherwise>
</c:choose>
<%@ include file="/WEB-INF/jspf/pager.jspf" %>

<%@ include file="/WEB-INF/jspf/bottom.jspf" %>
