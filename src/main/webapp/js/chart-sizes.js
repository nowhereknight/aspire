/*
 * Chart sizes (2026-12-07; New hires graphs): an element with data-size="42.50" gets that percent as
 * its data-size-prop ("flexBasis" for a part of a split bar, "height" for a column, else "width").
 * Set here because the page allows no inline styles (Content-Security-Policy): style="..." in the
 * HTML is ignored by the browser.
 */
(function () {
    'use strict';
    // "bottom" places a line or label at a height (ILUO ratio chart: healthy line, grid lines).
    var allowed = { flexBasis: true, height: true, width: true, bottom: true };
    document.querySelectorAll('[data-size]').forEach(function (el) {
        var pct = Number(el.getAttribute('data-size'));
        var prop = el.getAttribute('data-size-prop') || 'width';
        if (!allowed[prop] || isNaN(pct)) {
            return;
        }
        el.style[prop] = Math.max(0, Math.min(100, pct)) + '%';
    });

    // "Hires by month" shift list (owner, 2026-12-07): show the block of the shift picked, hide the rest.
    document.querySelectorAll('[data-month-shift]').forEach(function (list) {
        var chart = list.closest('figure') || document;
        list.addEventListener('change', function () {
            chart.querySelectorAll('[data-month-block]').forEach(function (block) {
                block.hidden = block.getAttribute('data-month-block') !== list.value;
            });
        });
    });
})();
