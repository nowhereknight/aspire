/*
 * Live check of a new password while it is typed (change password, and ADMIN
 * setting someone's password). Under the boxes it says:
 *  - new password: how many more characters are needed, too long, or "long enough";
 *  - typed again: whether the two are the same.
 * The form cannot be sent until both are right (the browser shows the reason).
 * The server checks the same rules again; this only saves a round trip.
 *
 * The form has data-password-check, data-min, data-max-bytes and the texts in
 * data-msg-* (from the page, in the screen's language). The boxes are named
 * "password" and "confirm"; each has a line under it with id "<box id>-status".
 * Nothing is sent anywhere.
 */
(function () {
    'use strict';

    /** Size in bytes (bcrypt only uses the first 72 bytes, so longer is refused). */
    function bytes(text) {
        try {
            return new TextEncoder().encode(text).length;
        } catch (e) {
            return unescape(encodeURIComponent(text)).length;
        }
    }

    document.querySelectorAll('form[data-password-check]').forEach(function (form) {
        var pw = form.querySelector('input[name="password"]');
        var again = form.querySelector('input[name="confirm"]');
        if (!pw || !again) {
            return;
        }
        var min = parseInt(form.getAttribute('data-min'), 10) || 12;
        var maxBytes = parseInt(form.getAttribute('data-max-bytes'), 10) || 72;
        var msg = form.dataset;
        var pwLine = document.getElementById(pw.id + '-status');
        var againLine = document.getElementById(again.id + '-status');

        function say(line, text, ok) {
            if (!line) {
                return;
            }
            line.textContent = text;
            line.className = 'pw-status' + (text ? (ok ? ' ok' : ' bad') : '');
        }

        function check() {
            var p = pw.value;
            var a = again.value;
            var pwProblem = '';
            if (p.length < min) {
                pwProblem = (msg.msgShort || '').replace('{0}', String(min - p.length));
            } else if (bytes(p) > maxBytes) {
                pwProblem = msg.msgTooLong || '';
            }
            var againProblem = a && a !== p ? (msg.msgMismatch || '') : '';
            // The browser will not send the form while a box has a problem.
            pw.setCustomValidity(pwProblem);
            again.setCustomValidity(againProblem);
            // Say nothing about an empty box yet.
            say(pwLine, p ? (pwProblem || msg.msgLongEnough || '') : '', !pwProblem);
            say(againLine, a ? (againProblem || msg.msgSame || '') : '', !againProblem);
        }

        pw.addEventListener('input', check);
        again.addEventListener('input', check);
        check();
    });
})();
