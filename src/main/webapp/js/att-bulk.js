/*
 * Attendance list, several people at once (owner, 2026-12-10; roster/attendance.jsp): each bar
 * (form[data-att-bulk]) shows how many people are ticked ("3 selected") and its Mark present /
 * Mark absent buttons work only while someone is ticked. People hidden by the filters do not
 * count and are not sent (their tick is cleared before sending). The "tick all" box in the
 * heading is js/check-all.js (it skips hidden rows).
 */
(function () {
    'use strict';
    document.querySelectorAll('form[data-att-bulk]').forEach(function (form) {
        var id = form.id;
        var count = form.querySelector('[data-att-bulk-count]');
        var buttons = form.querySelectorAll('[data-att-bulk-button]');
        var all = document.querySelector('[data-check-all][form="' + id + '"]');

        function boxes() {
            return Array.prototype.filter.call(
                document.querySelectorAll('input[name="pick"][form="' + id + '"]'),
                function (b) { return !b.closest('[hidden]'); });
        }
        function update() {
            var shown = boxes();
            var n = shown.filter(function (b) { return b.checked; }).length;
            count.textContent = (count.getAttribute('data-text') || '{0}').replace('{0}', n);
            count.classList.toggle('none', n === 0);
            buttons.forEach(function (b) { b.disabled = n === 0; });
            if (all) {
                all.checked = n > 0 && n === shown.length;
                all.indeterminate = n > 0 && n < shown.length;
            }
        }
        document.addEventListener('change', function (e) {
            var f = e.target.getAttribute && e.target.getAttribute('form');
            if (f === id) {
                update();
            }
        });
        // Filters hide rows without a change event on the boxes: count again after any filter.
        document.querySelectorAll('[data-att-filters] input, [data-att-filters] select').forEach(function (el) {
            el.addEventListener('input', function () { setTimeout(update, 0); });
            el.addEventListener('change', function () { setTimeout(update, 0); });
        });
        form.addEventListener('submit', function () {
            document.querySelectorAll('input[name="pick"][form="' + id + '"]').forEach(function (b) {
                if (b.closest('[hidden]')) {
                    b.checked = false;
                }
            });
        });
        update();
    });
})();
