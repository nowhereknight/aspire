/*
 * "Caps Lock is on." warning under password boxes (owner, 2026-12-04; sign-in page and
 * jspf/password-input.jspf). Each warning is a hidden element with data-caps-for="<box id>";
 * it shows while that box is in use and Caps Lock is on, and hides when the box is left.
 * The browser tells the Caps Lock state only with a key or mouse event, so it is checked then.
 * Loaded once per include of the password box: the flag below makes it run only once.
 */
(function () {
    'use strict';

    if (window.aspireCapsLock) {
        return;
    }
    window.aspireCapsLock = true;

    function setUp() {
        var warnings = document.querySelectorAll('[data-caps-for]');
        Array.prototype.forEach.call(warnings, function (warning) {
            var box = document.getElementById(warning.getAttribute('data-caps-for'));
            if (!box) {
                return;
            }
            function check(e) {
                if (e && typeof e.getModifierState === 'function') {
                    warning.hidden = !e.getModifierState('CapsLock');
                }
            }
            box.addEventListener('keydown', check);
            box.addEventListener('keyup', check);
            box.addEventListener('mousedown', check);
            box.addEventListener('blur', function () {
                warning.hidden = true;
            });
        });
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', setUp);
    } else {
        setUp();
    }
})();
