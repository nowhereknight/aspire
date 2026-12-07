/*
 * Attendance list (owner's design, 2026-12-05, second version; roster/attendance.jsp):
 * "Regular attendance" table:
 *  - Search: people whose name contains the text (ignoring case and accents).
 *  - Line: people on a section of that line. Team leaders: people whose section's line that
 *    team leader runs ("-" = no team leader). Attendance status: pending / present / absent.
 *  - Tapping a column heading sorts by it; tapping again reverses.
 * "Empty rosters": the Line filter shows only the roster with that line; the chevron folds a
 * card open to show its sections.
 * Filters, sort and folds are remembered in this browser tab (sessionStorage), so they survive
 * the reload after each Present / Absent tap. Without this script everything is shown, by name.
 */
(function () {
    'use strict';
    var KEY = 'aspire.attendance.filters2';
    var SORT = 'aspire.attendance.sort';
    var FOLD = 'aspire.attendance.folded';

    function load(key, fallback) {
        try {
            return JSON.parse(sessionStorage.getItem(key)) || fallback;
        } catch (e) {
            return fallback;
        }
    }
    function save(key, value) {
        try {
            sessionStorage.setItem(key, JSON.stringify(value));
        } catch (e) { /* private mode: not remembered */ }
    }
    function plain(s) {
        return (s || '').toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '').trim();
    }
    function inList(el, attr, value) {
        var list = (el.getAttribute(attr) || '').split('|');
        return value === '-' ? list.join('') === '' : list.indexOf(value) >= 0;
    }

    // ---------- folding the empty-roster cards (closed unless opened) ----------
    var folded = load(FOLD, {});
    document.querySelectorAll('[data-att-fold]').forEach(function (btn) {
        var card = btn.closest('.att-card');
        var id = card.id;
        function set(open) {
            card.classList.toggle('folded', !open);
            btn.setAttribute('aria-expanded', open ? 'true' : 'false');
        }
        set(folded[id] === false);
        btn.addEventListener('click', function () {
            var open = card.classList.contains('folded');
            set(open);
            folded[id] = !open;
            save(FOLD, folded);
        });
    });

    // ---------- sorting ----------
    var table = document.querySelector('[data-att-table]');
    var body = table ? table.tBodies[0] : null;
    var sort = load(SORT, { by: 'name', asc: true });

    function sortRows() {
        if (!body) {
            return;
        }
        var by = sort.by;
        var rows = Array.prototype.slice.call(body.rows);
        rows.sort(function (a, b) {
            var x = a.getAttribute('data-sort-' + by) || '';
            var y = b.getAttribute('data-sort-' + by) || '';
            var r = by === 'state' ? Number(x) - Number(y) : plain(x).localeCompare(plain(y));
            if (r === 0) { // ties: by name
                r = plain(a.getAttribute('data-sort-name')).localeCompare(plain(b.getAttribute('data-sort-name')));
                return r;
            }
            return sort.asc ? r : -r;
        });
        rows.forEach(function (tr) { body.appendChild(tr); });
        table.querySelectorAll('[data-att-sort]').forEach(function (b) {
            var th = b.closest('th');
            if (b.getAttribute('data-att-sort') === by) {
                th.setAttribute('aria-sort', sort.asc ? 'ascending' : 'descending');
            } else {
                th.removeAttribute('aria-sort');
            }
        });
    }
    if (table) {
        table.querySelectorAll('[data-att-sort]').forEach(function (b) {
            b.addEventListener('click', function () {
                var by = b.getAttribute('data-att-sort');
                sort = { by: by, asc: sort.by === by ? !sort.asc : true };
                save(SORT, sort);
                sortRows();
            });
        });
        sortRows();
    }

    // ---------- filters ----------
    var box = document.querySelector('[data-att-filter]');
    var line = document.querySelector('[data-att-line-filter]');
    var leader = document.querySelector('[data-att-leader]');
    var status = document.querySelector('[data-att-status]');
    var none = document.querySelector('[data-att-nomatch]');
    if (!box || !line || !leader || !status) {
        return;
    }
    var kept = load(KEY, {});
    box.value = kept.q || '';
    // A kept choice that is no longer in the list (line or leader gone) falls back to "all".
    line.value = kept.line || '';
    if (line.value !== (kept.line || '')) { line.value = ''; }
    leader.value = kept.leader || '';
    if (leader.value !== (kept.leader || '')) { leader.value = ''; }
    status.value = kept.status || '';

    function apply() {
        var q = plain(box.value);
        var ln = line.value;
        var tl = leader.value;
        var st = status.value;
        save(KEY, { q: box.value, line: ln, leader: tl, status: st });
        var shown = 0;
        if (body) {
            Array.prototype.forEach.call(body.rows, function (tr) {
                var hit = (!q || plain(tr.getAttribute('data-att-name')).indexOf(q) >= 0)
                        && (!ln || inList(tr, 'data-att-lines', ln))
                        && (!tl || inList(tr, 'data-att-leaders', tl))
                        && (!st || tr.getAttribute('data-att-state') === st);
                tr.hidden = !hit;
                shown += hit ? 1 : 0;
            });
        }
        if (none) {
            none.hidden = shown > 0;
        }
        var empties = document.querySelector('[data-att-empties]');
        if (empties) {
            var left = 0;
            empties.querySelectorAll('[data-att-empty-card]').forEach(function (card) {
                var hit = !ln || inList(card, 'data-att-lines', ln);
                card.hidden = !hit;
                left += hit ? 1 : 0;
            });
            empties.hidden = left === 0;
        }
    }

    box.addEventListener('input', apply);
    line.addEventListener('change', apply);
    leader.addEventListener('change', apply);
    status.addEventListener('change', apply);
    apply();

    // After a tap the page comes back at that person's row: bring it into view.
    if (location.hash && location.hash.indexOf('#att-emp-') === 0) {
        var row = document.getElementById(location.hash.substring(1));
        if (row && !row.hidden) {
            row.scrollIntoView({ block: 'center' });
        }
    }
})();
