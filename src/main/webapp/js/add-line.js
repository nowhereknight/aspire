/*
 * "+ Add line" pop-up (owner, 2026-12-05; admin/structure.jsp): models and part type are for
 * main lines only, so they are hidden while a line above is picked (a subline). The server
 * ignores them for a subline anyway. Without this script both are shown.
 */
(function () {
    'use strict';
    var parent = document.querySelector('[data-line-parent]');
    if (!parent) {
        return;
    }
    var mainOnly = document.querySelector('[data-main-only]');
    var subOnly = document.querySelector('[data-sub-only]');
    function update() {
        var sub = parent.value !== '';
        if (mainOnly) {
            mainOnly.hidden = sub;
        }
        if (subOnly) {
            subOnly.hidden = !sub;
        }
    }
    parent.addEventListener('change', update);
    update();
})();
