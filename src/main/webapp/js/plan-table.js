/*
 * Weekend plan, day view (owner's picture, 2026-12-07): each shift's table of lines gets a search
 * box, a filter (all / planned to run / not planned), pages of 10 rows with Previous / Next, a
 * "Runs" box in the heading that ticks the rows the search and filter show, and a live
 * "n of m lines planned to run" count. Rows on other pages are only hidden: their boxes are still
 * sent with the form. Without JavaScript the whole list shows and Save works the same.
 */
(function () {
    'use strict';

    function fill(template, a, b) {
        return template.replace('{0}', a).replace('{1}', b);
    }

    document.querySelectorAll('form[data-plan-form]').forEach(function (form) {
        var size = parseInt(form.getAttribute('data-page-size'), 10) || 10;
        var rows = Array.prototype.slice.call(form.querySelectorAll('tr[data-plan-row]'));
        var search = form.querySelector('[data-plan-search]');
        var filter = form.querySelector('[data-plan-filter]');
        var all = form.querySelector('[data-plan-all]');
        var empty = form.querySelector('[data-plan-empty]');
        var showing = form.querySelector('[data-plan-showing]');
        var prev = form.querySelector('[data-plan-prev]');
        var next = form.querySelector('[data-plan-next]');
        var count = document.querySelector('[data-plan-count="' + form.getAttribute('data-plan-form') + '"]');
        var page = 0;

        function box(row) {
            return row.querySelector('[data-plan-box]');
        }

        /** Rows matching the search and the filter (on every page). */
        function matching() {
            var text = search ? search.value.trim().toLowerCase() : '';
            var want = filter ? filter.value : '';
            return rows.filter(function (row) {
                var on = box(row).checked;
                if (want === 'on' && !on) { return false; }
                if (want === 'off' && on) { return false; }
                return !text || row.getAttribute('data-name').indexOf(text) >= 0;
            });
        }

        function draw() {
            var shown = matching();
            var pages = Math.max(1, Math.ceil(shown.length / size));
            page = Math.min(page, pages - 1);
            var from = page * size;
            rows.forEach(function (row) { row.hidden = true; });
            shown.slice(from, from + size).forEach(function (row) { row.hidden = false; });
            if (empty) { empty.hidden = shown.length > 0; }
            if (showing) {
                var onPage = Math.min(size, shown.length - from);
                showing.textContent = fill(showing.getAttribute('data-template'), Math.max(0, onPage), rows.length);
            }
            if (prev) { prev.disabled = page === 0; }
            if (next) { next.disabled = page >= pages - 1; }
            var ticked = rows.filter(function (row) { return box(row).checked; }).length;
            if (count) { count.textContent = fill(count.getAttribute('data-template'), ticked, rows.length); }
            if (all) {
                var onShown = shown.filter(function (row) { return box(row).checked; }).length;
                all.checked = shown.length > 0 && onShown === shown.length;
                all.indeterminate = onShown > 0 && onShown < shown.length;
            }
        }

        if (search) { search.addEventListener('input', function () { page = 0; draw(); }); }
        if (filter) { filter.addEventListener('change', function () { page = 0; draw(); }); }
        if (prev) { prev.addEventListener('click', function () { page--; draw(); }); }
        if (next) { next.addEventListener('click', function () { page++; draw(); }); }
        // Enter in the search box must not send the form.
        if (search) {
            search.addEventListener('keydown', function (e) {
                if (e.key === 'Enter') { e.preventDefault(); }
            });
        }
        rows.forEach(function (row) {
            box(row).addEventListener('change', function () {
                // Keep the row in view even if it no longer matches the filter, until the next change.
                var p = page;
                draw();
                page = p;
            });
        });
        if (all) {
            all.addEventListener('change', function () {
                var shown = matching();
                shown.forEach(function (row) { box(row).checked = all.checked; });
                draw();
            });
        }
        draw();
    });
}());
