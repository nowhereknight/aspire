/*
 * Attendance list (owner, 2026-12-05; roster/attendance.jsp): the "Find a person" box
 * narrows every list on the page to the people whose name contains what is typed
 * (ignoring case). Lines with nobody left are hidden while a name is typed.
 * Without this script every person is listed.
 */
(function () {
    'use strict';
    var box = document.querySelector('[data-att-filter]');
    if (!box) {
        return;
    }
    var none = document.querySelector('[data-att-nomatch]');
    box.addEventListener('input', function () {
        var q = box.value.trim().toLowerCase();
        var shown = 0;
        document.querySelectorAll('.att-line').forEach(function (line) {
            var people = line.querySelectorAll('[data-att-name]');
            var left = 0;
            people.forEach(function (p) {
                var hit = !q || (p.getAttribute('data-att-name') || '').toLowerCase().indexOf(q) >= 0;
                p.hidden = !hit;
                left += hit ? 1 : 0;
            });
            // While searching, a line with nobody matching is hidden (and lines with no people).
            line.hidden = !!q && left === 0;
            shown += left;
        });
        if (none) {
            none.hidden = !q || shown > 0;
        }
    });
})();
