/*
 * Station settings on the section page (owner, 2026-12-01):
 *  - "Is buffing station?", "Is welding/inspecting station?", "Is taping/inspection/
 *    grinding station?" or "Is there CO2 weld inspection?" ticked -> Critical is ticked
 *    and greyed out (those stations are always critical); untick all four and Critical
 *    can be changed again;
 *  - Critical ticked on any other station -> a box asks why (required);
 *    otherwise the box is hidden.
 * The server applies the same rules, so nothing depends on this script.
 */
(function () {
    'use strict';

    // One block per station (all stations are in the page's one form).
    document.querySelectorAll('[data-station-row]').forEach(function (form) {
        var critical = form.querySelector('[data-critical]');
        var forcing = form.querySelectorAll('[data-forces-critical]');
        var reasonBox = form.querySelector('[data-reason]');
        var reason = reasonBox ? reasonBox.querySelector('input') : null;
        if (!critical) {
            return;
        }

        function anyForcing() {
            var on = false;
            forcing.forEach(function (box) { on = on || box.checked; });
            return on;
        }

        function update() {
            var forced = anyForcing();
            if (forced) {
                critical.checked = true;
            }
            critical.disabled = forced;
            if (reasonBox) {
                var needed = critical.checked && !forced;
                reasonBox.hidden = !needed;
                reason.required = needed;
            }
        }

        critical.addEventListener('change', update);
        forcing.forEach(function (box) { box.addEventListener('change', update); });
        update();
    });
})();
