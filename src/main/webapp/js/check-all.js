/*
 * "Tick all" boxes (overtime page, Phase 8): a box with data-check-all="g" ticks or unticks
 * every box whose data-check-group lists "g" (space-separated groups). Boxes in rows hidden
 * by a search box are left alone (2026-12-10, roster list: tick all = the lines shown).
 */
(function () {
    'use strict';
    document.querySelectorAll('[data-check-all]').forEach(function (all) {
        var group = all.getAttribute('data-check-all');
        all.addEventListener('change', function () {
            document.querySelectorAll('[data-check-group]').forEach(function (box) {
                if (box.closest('[hidden]')) {
                    return;
                }
                if (box.getAttribute('data-check-group').split(' ').indexOf(group) >= 0) {
                    box.checked = all.checked;
                }
            });
        });
    });
})();
