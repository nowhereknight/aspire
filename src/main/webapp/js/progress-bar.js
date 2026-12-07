/*
 * Progress bars (owner's design, 2026-12-05; home "Shift attendance" card): an element with
 * data-progress="3" data-progress-of="20" gets its first child filled to 3/20 of the width.
 * Set here because the page allows no inline styles (Content-Security-Policy).
 */
(function () {
    'use strict';
    document.querySelectorAll('[data-progress]').forEach(function (bar) {
        var done = Number(bar.getAttribute('data-progress')) || 0;
        var of = Number(bar.getAttribute('data-progress-of')) || 0;
        var fill = bar.firstElementChild;
        if (fill && of > 0) {
            fill.style.width = Math.max(0, Math.min(100, done * 100 / of)) + '%';
        }
    });
})();
