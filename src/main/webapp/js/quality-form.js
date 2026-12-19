/*
 * Quality defect forms (owner, 2026-12-11; jspf/quality-defect-fields.jspf): each list shows only what
 * fits what was picked above it:
 *   - Defect type: the types of the category picked;
 *   - Section: the sections of the lines ticked;
 *   - Station: the stations of the section picked (no section = the station list is off).
 * Options are rebuilt from a copy kept at load (iPads ignore "hidden" on options). A choice that no
 * longer fits is cleared. The server checks everything again.
 */
(function () {
    'use strict';

    function setup(form) {
        var cat = form.querySelector('[data-q-cat]');
        var type = form.querySelector('[data-q-type]');
        var section = form.querySelector('[data-q-section]');
        var station = form.querySelector('[data-q-station]');
        if (!cat || !type || !section || !station) {
            return;
        }
        var all = {
            type: Array.prototype.slice.call(type.options),
            section: Array.prototype.slice.call(section.options),
            station: Array.prototype.slice.call(station.options)
        };

        // Rebuilds a list: the first option ("Pick ..." / "No ...") and the options that fit.
        function rebuild(select, options, fits) {
            var keep = select.value;
            while (select.options.length) {
                select.remove(0);
            }
            var still = false;
            options.forEach(function (o, i) {
                if (i === 0 || fits(o)) {
                    select.add(o);
                    still = still || (i > 0 && o.value === keep);
                }
            });
            select.value = still ? keep : '';
        }

        function lines() {
            var out = {};
            Array.prototype.forEach.call(form.querySelectorAll('input[name="line"]:checked'), function (b) {
                out[b.value] = true;
            });
            return out;
        }

        function update() {
            rebuild(type, all.type, function (o) { return o.getAttribute('data-cat') === cat.value; });
            type.disabled = cat.value === '';
            var picked = lines();
            rebuild(section, all.section, function (o) { return picked[o.getAttribute('data-line')]; });
            rebuild(station, all.station, function (o) { return o.getAttribute('data-section') === section.value; });
            station.disabled = section.value === '' || station.options.length < 2;
        }

        cat.addEventListener('change', update);
        section.addEventListener('change', update);
        form.addEventListener('change', function (e) {
            if (e.target && e.target.name === 'line') {
                update();
            }
        });
        update();
    }

    Array.prototype.forEach.call(document.querySelectorAll('form'), function (form) {
        if (form.querySelector('[data-q-cat]') && !form.hasAttribute('data-q-ready')) {
            form.setAttribute('data-q-ready', '');
            setup(form);
        }
    });
})();
