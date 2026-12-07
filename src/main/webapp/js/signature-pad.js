/*
 * Signature boxes (owner, 2026-12-01; markup in WEB-INF/jspf/signature-pad.jspf).
 *
 * - Draw with a finger, pen or mouse on the canvas; "Clear" starts again.
 * - When the form is sent, the drawing goes in the hidden "signature" field as a PNG
 *   ("data:image/png;base64,..."). Nothing drawn: the form is not sent and a message
 *   says to sign first.
 * - "Use the signature I drew earlier" (bundles): ticked = the box is hidden and no
 *   new drawing is sent; untick to sign again.
 * - [data-select-all="name"] checkboxes tick / untick every checkbox of that name
 *   (bundle approve / sign on the Approvals page).
 */
(function () {
    'use strict';

    document.querySelectorAll('[data-signature-pad]').forEach(function (pad) {
        var canvas = pad.querySelector('canvas');
        var ctx = canvas.getContext('2d');
        var box = pad.querySelector('[data-pad-box]');
        var hidden = pad.querySelector('input[data-sig-field]') || pad.querySelector('input[name="signature"]');
        var useLast = pad.querySelector('[data-use-last]');
        var msg = pad.querySelector('.signature-msg');
        var form = pad.closest('form');
        var drawing = false;
        var drawn = false;

        ctx.lineWidth = 3.2;
        ctx.lineCap = 'round';
        ctx.lineJoin = 'round';
        ctx.strokeStyle = '#102a43';

        // Pointer position in canvas pixels (the canvas is shown smaller or larger than 600x200).
        function at(e) {
            var r = canvas.getBoundingClientRect();
            return {
                x: (e.clientX - r.left) * canvas.width / r.width,
                y: (e.clientY - r.top) * canvas.height / r.height
            };
        }

        canvas.addEventListener('pointerdown', function (e) {
            e.preventDefault();
            canvas.setPointerCapture(e.pointerId);
            drawing = true;
            var p = at(e);
            ctx.beginPath();
            ctx.moveTo(p.x, p.y);
            ctx.lineTo(p.x + 0.1, p.y + 0.1); // a dot for a single tap
            ctx.stroke();
        });
        canvas.addEventListener('pointermove', function (e) {
            if (!drawing) {
                return;
            }
            var p = at(e);
            ctx.lineTo(p.x, p.y);
            ctx.stroke();
            drawn = true;
            if (msg) {
                msg.hidden = true;
            }
        });
        function stop() {
            drawing = false;
        }
        canvas.addEventListener('pointerup', stop);
        canvas.addEventListener('pointercancel', stop);

        pad.querySelector('[data-pad-clear]').addEventListener('click', function () {
            ctx.clearRect(0, 0, canvas.width, canvas.height);
            drawn = false;
            hidden.value = '';
        });

        function showBox() {
            box.hidden = !!(useLast && useLast.checked);
            var last = pad.querySelector('.signature-last');
            if (last) {
                last.hidden = !(useLast && useLast.checked);
            }
        }
        if (useLast) {
            useLast.addEventListener('change', showBox);
        }
        showBox();

        if (form) {
            form.addEventListener('submit', function (e) {
                // Buttons marked data-no-signature (e.g. Reject) send the form without one.
                var by = e.submitter;
                if (by && by.hasAttribute('data-no-signature')) {
                    hidden.value = '';
                    return;
                }
                if (useLast && useLast.checked) {
                    hidden.value = '';
                    return;
                }
                // A box that is switched off (e.g. the worker refuses to sign) is not needed.
                if (pad.disabled || pad.closest('[hidden]')) {
                    hidden.value = '';
                    return;
                }
                if (!drawn) {
                    e.preventDefault();
                    if (msg) {
                        msg.textContent = pad.getAttribute('data-msg-required');
                        msg.hidden = false;
                    }
                    canvas.scrollIntoView({ behavior: 'smooth', block: 'center' });
                    return;
                }
                hidden.value = canvas.toDataURL('image/png');
            });
        }
    });

    document.querySelectorAll('[data-select-all]').forEach(function (all) {
        var name = all.getAttribute('data-select-all');
        all.addEventListener('change', function () {
            document.querySelectorAll('input[type="checkbox"][name="' + name + '"]').forEach(function (b) {
                if (!b.disabled) {
                    b.checked = all.checked;
                }
            });
        });
    });
})();
