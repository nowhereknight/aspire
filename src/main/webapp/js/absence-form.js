/*
 * Planned absence pop-up (Phase 11, owner 2026-12-05): shows only the boxes the chosen kind
 * uses (arrive late = arrival time; leave early = leaving time; out and back = from / to;
 * whole day(s) = last date) and makes the shown time lists required. The time lists offer only
 * the slots (every ABSENCE_SLOT_HOURS from the shift start); each option carries its clock time
 * per shift (data-t-<shift>), so changing the shift relabels them (and hides times the shift
 * does not have). The excuse "Other" opens a text box (required then). The server checks again.
 */
(function () {
    'use strict';

    document.querySelectorAll('[data-absence-form]').forEach(function (form) {
        var shiftList = form.querySelector('[data-absence-shift]');
        var reason = form.querySelector('[data-absence-reason]');
        var other = form.querySelector('[data-reason-other]');

        function kind() {
            var on = form.querySelector('input[name="kind"]:checked');
            return on ? on.value : 'LATE';
        }

        function show() {
            var k = kind();
            form.querySelectorAll('[data-kind]').forEach(function (box) {
                var mine = box.getAttribute('data-kind').split(' ').indexOf(k) >= 0;
                box.hidden = !mine;
                box.querySelectorAll('select[data-slot-list]').forEach(function (s) {
                    s.required = mine;
                });
            });
            form.querySelectorAll('[data-kind-label]').forEach(function (label) {
                label.hidden = label.getAttribute('data-kind-label').split(' ').indexOf(k) < 0;
            });
        }

        function relabel() {
            var code = shiftList ? shiftList.value.toLowerCase() : '';
            form.querySelectorAll('select[data-slot-list]').forEach(function (s) {
                Array.prototype.forEach.call(s.options, function (o) {
                    if (!o.value) {
                        return;
                    }
                    var text = o.getAttribute('data-t-' + code);
                    o.hidden = text === null;
                    o.disabled = text === null;
                    if (text !== null) {
                        o.textContent = text;
                    } else if (o.selected) {
                        s.value = '';
                    }
                });
                // Out and back: one window only (4-hour slots) = chosen already.
                if (s.hasAttribute('data-pick-single')) {
                    var open = Array.prototype.filter.call(s.options, function (o) {
                        return o.value && !o.disabled;
                    });
                    if (open.length === 1) {
                        s.value = open[0].value;
                    }
                }
            });
        }

        function showOther() {
            if (!reason || !other) {
                return;
            }
            var on = reason.value === 'OTHER';
            other.hidden = !on;
            var box = other.querySelector('input');
            if (box) {
                box.required = on;
                if (on) {
                    box.focus();
                }
            }
        }

        form.querySelectorAll('input[name="kind"]').forEach(function (r) {
            r.addEventListener('change', show);
        });
        if (shiftList) {
            shiftList.addEventListener('change', relabel);
        }
        if (reason) {
            reason.addEventListener('change', showOther);
        }
        show();
        relabel();
        if (reason && other) {
            other.hidden = reason.value !== 'OTHER';
        }
    });
})();
