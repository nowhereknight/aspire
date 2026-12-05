/*
 * Small helpers for lists (owner, 2026-12-03; daily roster list):
 * - Search box (data-table-filter="<table id>"): hides the rows whose text does not
 *   contain what is typed (ignoring case and accents). An element with
 *   data-filter-empty next to the table shows when nothing matches.
 * - Sorting (table[data-sortable]): tap a column heading button (data-sort-col) to sort
 *   by it, tap again to reverse. A cell's data-sort-value is used when present;
 *   data-sort-num sorts as numbers.
 * Without this script the list still shows, unfiltered, in the server's order.
 */
(function () {
    'use strict';

    function plain(s) {
        return (s || '').toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '').trim();
    }

    document.querySelectorAll('[data-table-filter]').forEach(function (box) {
        var table = document.getElementById(box.getAttribute('data-table-filter'));
        if (!table) {
            return;
        }
        var empty = table.parentNode.querySelector('[data-filter-empty]');
        box.addEventListener('input', function () {
            var q = plain(box.value);
            var shown = 0;
            table.querySelectorAll('tbody tr').forEach(function (tr) {
                var hit = !q || plain(tr.textContent).indexOf(q) >= 0;
                tr.hidden = !hit;
                if (hit) {
                    shown++;
                }
            });
            if (empty) {
                empty.hidden = shown > 0;
            }
        });
    });

    document.querySelectorAll('table[data-sortable]').forEach(function (table) {
        var body = table.tBodies[0];
        table.querySelectorAll('[data-sort-col]').forEach(function (b) {
            b.addEventListener('click', function () {
                var col = Number(b.getAttribute('data-sort-col'));
                var num = b.hasAttribute('data-sort-num');
                var th = b.closest('th');
                var asc = th.getAttribute('aria-sort') !== 'ascending';
                table.querySelectorAll('thead th').forEach(function (h) { h.removeAttribute('aria-sort'); });
                th.setAttribute('aria-sort', asc ? 'ascending' : 'descending');
                var rows = Array.prototype.slice.call(body.rows);
                function key(tr) {
                    var cell = tr.cells[col];
                    var v = cell.hasAttribute('data-sort-value') ? cell.getAttribute('data-sort-value') : cell.textContent;
                    return num ? Number(v) || 0 : plain(v);
                }
                rows.sort(function (a, c) {
                    var x = key(a), y = key(c);
                    var r = num ? x - y : x.localeCompare(y);
                    return asc ? r : -r;
                });
                rows.forEach(function (tr) { body.appendChild(tr); });
            });
        });
    });
})();
