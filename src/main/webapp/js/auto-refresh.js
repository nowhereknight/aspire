/*
 * Reloads the page every N seconds (element with data-auto-refresh="N"), only while an
 * overtime reminder or alarm is on (owner, 2026-12-03: "only around the alarms").
 * Never while someone is busy: a box has focus or something typed in it, a pop-up
 * (<dialog>) is open, or a menu (<details>) is open. Then it tries again next time.
 */
(function () {
    'use strict';
    var el = document.querySelector('[data-auto-refresh]');
    if (!el) {
        return;
    }
    var seconds = parseInt(el.getAttribute('data-auto-refresh'), 10);
    if (!(seconds >= 30)) {
        seconds = 60;
    }

    function busy() {
        var a = document.activeElement;
        if (a && /^(INPUT|SELECT|TEXTAREA)$/.test(a.tagName)) {
            return true;
        }
        if (document.querySelector('dialog[open], details[open]')) {
            return true;
        }
        var typed = false;
        document.querySelectorAll('input[type=text], input[type=search], input:not([type]), textarea').forEach(function (i) {
            typed = typed || i.value.trim() !== '';
        });
        return typed;
    }

    setInterval(function () {
        if (!busy()) {
            location.reload();
        }
    }, seconds * 1000);
})();
