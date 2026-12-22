/*
 * Progress bars (owner's design, 2026-12-05; home "Shift attendance" card): an element with
 * data-progress="3" data-progress-of="20" gets its first child filled to 3/20 of the width.
 * Set here because the page allows no inline styles (Content-Security-Policy).
 */
(function () {
    'use strict';
    // Owner, 2026-12-21: a bar with data-parts="12,5,3" and data-progress-of="25" gets one
    // segment per child, in order (home card: present, absent, empty spots; the rest = pending).
    document.querySelectorAll('[data-parts]').forEach(function (bar) {
        var of = Number(bar.getAttribute('data-progress-of')) || 0;
        var parts = (bar.getAttribute('data-parts') || '').split(',');
        var kids = bar.children;
        for (var i = 0; i < kids.length && i < parts.length; i++) {
            var n = Number(parts[i]) || 0;
            kids[i].style.width = of > 0 ? Math.max(0, Math.min(100, n * 100 / of)) + '%' : '0';
            kids[i].hidden = n <= 0;
        }
    });
    document.querySelectorAll('[data-progress]').forEach(function (bar) {
        var done = Number(bar.getAttribute('data-progress')) || 0;
        var of = Number(bar.getAttribute('data-progress-of')) || 0;
        var fill = bar.firstElementChild;
        if (fill && of > 0) {
            fill.style.width = Math.max(0, Math.min(100, done * 100 / of)) + '%';
        }
    });
})();
