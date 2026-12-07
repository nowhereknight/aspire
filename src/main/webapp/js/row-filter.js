/*
 * Search box + optional list that hide table rows without reloading (owner's pictures,
 * 2026-12-07: Line leaders, Forklift drivers). Markup:
 *   [data-row-filters]                 the filter bar (one per table; data-for = the table's id)
 *     input[data-row-search]           text matched against each row's data-row-text
 *     select[data-row-filter]          optional; "" = all, else a word in the row's data-row-tags
 *   tr[data-row-text]                  the rows (inside the table named by data-for)
 *   tbody[data-row-group]              optional: hidden when none of its rows is shown
 *   [data-row-none]                    optional "no match" note (inside the same card)
 * Hidden rows stay in their form, so saving still sends them unchanged.
 */
(function () {
    'use strict';

    document.querySelectorAll('[data-row-filters]').forEach(function (bar) {
        var table = document.getElementById(bar.getAttribute('data-for'));
        if (!table) {
            return;
        }
        var search = bar.querySelector('[data-row-search]');
        var filter = bar.querySelector('[data-row-filter]');
        var none = bar.parentNode.querySelector('[data-row-none]');
        var rows = Array.prototype.slice.call(table.querySelectorAll('tr[data-row-text]'));
        var groups = Array.prototype.slice.call(table.querySelectorAll('tbody[data-row-group]'));

        function apply() {
            var text = search ? (search.value || '').trim().toLowerCase() : '';
            var want = filter ? filter.value : '';
            var shown = 0;
            rows.forEach(function (row) {
                var tags = ' ' + (row.getAttribute('data-row-tags') || '') + ' ';
                var ok = (!text || row.getAttribute('data-row-text').indexOf(text) >= 0)
                    && (!want || tags.indexOf(' ' + want + ' ') >= 0);
                row.hidden = !ok;
                if (ok) {
                    shown++;
                }
            });
            groups.forEach(function (g) {
                g.hidden = !g.querySelector('tr[data-row-text]:not([hidden])');
            });
            if (none) {
                none.hidden = shown > 0;
            }
        }

        if (search) {
            search.addEventListener('input', apply);
            // Enter in the search box must not send a surrounding form.
            search.addEventListener('keydown', function (e) {
                if (e.key === 'Enter') {
                    e.preventDefault();
                }
            });
        }
        if (filter) {
            filter.addEventListener('change', apply);
        }
        apply();
    });
})();
