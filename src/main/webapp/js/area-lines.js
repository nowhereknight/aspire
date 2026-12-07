/*
 * Areas screen, "Lines in each area" (owner's picture, 2026-12-07): the search box and the
 * area list hide the rows that do not match, without reloading. Hidden rows stay in the form,
 * so "Save lines" still sends them unchanged. Area filter = the area the line is in (own or
 * followed); "0" = lines in no area.
 */
(function () {
    'use strict';

    var box = document.querySelector('[data-area-filters]');
    if (!box) {
        return;
    }
    var search = box.querySelector('[data-area-search]');
    var area = box.querySelector('[data-area-filter]');
    var none = document.querySelector('[data-area-none]');
    var rows = Array.prototype.slice.call(document.querySelectorAll('tr[data-line-name]'));

    function apply() {
        var text = (search.value || '').trim().toLowerCase();
        var want = area.value;
        var shown = 0;
        rows.forEach(function (row) {
            var ok = (!text || row.getAttribute('data-line-name').indexOf(text) >= 0)
                && (!want || row.getAttribute('data-line-area') === want);
            row.hidden = !ok;
            if (ok) {
                shown++;
            }
        });
        if (none) {
            none.hidden = shown > 0;
        }
    }

    search.addEventListener('input', apply);
    area.addEventListener('change', apply);
    apply();
})();
