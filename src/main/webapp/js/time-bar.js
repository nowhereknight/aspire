/*
 * Time slider in the time bar (DEVELOPMENT servers only; the slider is not on the
 * page elsewhere). While dragging, the time next to the slider follows it; letting
 * go sets that time for this tester's session (same as pressing "Set time").
 */
(function () {
    'use strict';

    var slider = document.getElementById('dev-minute');
    if (!slider) {
        return;
    }
    var text = document.querySelector('.timebar-slider-text');

    /** The time with AM/PM, in the page's language (same pattern as the server: time.clock). */
    function hhmm(minutes) {
        var h = Math.floor(minutes / 60);
        var m = minutes % 60;
        var pattern = (text && text.getAttribute('data-clock')) || '{0}:{1} {2}';
        var half = h < 12 ? text.getAttribute('data-am') : text.getAttribute('data-pm');
        return pattern.replace('{0}', String(h % 12 === 0 ? 12 : h % 12))
                .replace('{1}', (m < 10 ? '0' : '') + m).replace('{2}', half || '');
    }

    slider.addEventListener('input', function () {
        if (text) {
            text.textContent = hhmm(parseInt(slider.value, 10) || 0);
        }
    });

    // Letting go of the slider = "Set time".
    slider.addEventListener('change', function () {
        var set = slider.form.querySelector('button[value="set"]');
        if (set) {
            set.click();
        }
    });
})();
