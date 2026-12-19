/*
 * Line tick boxes of a quality defect (owner, 2026-12-11; jspf/quality-lines.jspf): the search box hides
 * the lines whose name does not match (ticked lines stay ticked and are still sent), and the count of
 * lines ticked is shown under the list ("{0} lines picked").
 */
(function () {
    'use strict';
    var boxes = document.querySelectorAll('[data-quality-lines]');
    Array.prototype.forEach.call(boxes, function (box) {
        var search = box.querySelector('[data-ql-search]');
        var rows = box.querySelectorAll('[data-ql-row]');
        var count = box.querySelector('[data-ql-count]');

        function filter() {
            var q = (search.value || '').trim().toLowerCase();
            Array.prototype.forEach.call(rows, function (row) {
                var input = row.querySelector('input');
                row.hidden = q !== '' && row.getAttribute('data-ql-name').indexOf(q) < 0 && !input.checked;
            });
        }

        var all = box.querySelector('[data-ql-all]');

        function recount() {
            var n = box.querySelectorAll('[data-ql-row] input:checked').length;
            count.textContent = count.getAttribute('data-text').replace('{0}', n);
            // "Select all lines" (owner, 2026-12-11): ticked when every line is, half when some are.
            if (all) {
                all.checked = n > 0 && n === rows.length;
                all.indeterminate = n > 0 && n < rows.length;
            }
        }

        if (all) {
            // Ticks (or unticks) every line shown; lines hidden by the search are left as they are.
            all.addEventListener('change', function () {
                var changed = null;
                Array.prototype.forEach.call(rows, function (row) {
                    var input = row.querySelector('input');
                    if (!row.hidden && input.checked !== all.checked) {
                        input.checked = all.checked;
                        changed = input;
                    }
                });
                recount();
                // Let the section list (js/quality-form.js) follow the lines now ticked.
                if (changed) {
                    changed.dispatchEvent(new Event('change', { bubbles: true }));
                }
            });
        }

        search.addEventListener('input', filter);
        // Enter in the search box must not send the form.
        search.addEventListener('keydown', function (e) {
            if (e.key === 'Enter') { e.preventDefault(); }
        });
        box.addEventListener('change', recount);
        recount();
    });
})();
