/*
 * Autoloader symbols on a line picture (owner, 2026-12-02; markup in
 * WEB-INF/jspf/layout-editor.jspf, autoloader-symbol.jspf). For information only.
 *
 * "Add autoloader" (data-marker-add) -> drag a rectangle over it on the picture (drag again
 * to redo it; the arrows show inside), choose which way the IN arrow points
 * (data-marker-dir: right, left, up, down; OUT points the other way) -> "Save symbol"
 * posts #marker-form.
 * The box editor (js/layout-map.js) and this one never run at the same time.
 */
(function () {
    'use strict';

    var form = document.getElementById('marker-form');
    var editMap = document.querySelector('[data-layout-map][data-edit]');
    if (!form || !editMap) {
        return;
    }
    var stage = editMap.querySelector('.layout-stage');
    var preview = editMap.querySelector('[data-marker-preview]');
    var symbol = preview.querySelector('.layout-marker');
    var save = form.querySelector('[data-marker-save]');
    var boxForm = document.getElementById('spot-form');
    var start = null;      // where the drag started, percent of the picture

    function setDir(d) {
        form.elements.direction.value = d;
        ['R', 'L', 'U', 'D'].forEach(function (x) {
            symbol.classList.toggle('dir-' + x, x === d);
        });
        form.querySelectorAll('[data-marker-dir]').forEach(function (b) {
            var on = b.getAttribute('data-marker-dir') === d;
            b.setAttribute('aria-pressed', on ? 'true' : 'false');
            b.classList.toggle('secondary', !on);
        });
    }

    function begin() {
        // Stop drawing a box, if one was being drawn.
        if (boxForm && !boxForm.hidden) {
            boxForm.querySelector('[data-draw-cancel]').click();
        }
        ['x', 'y', 'w', 'h'].forEach(function (n) { form.elements[n].value = ''; });
        start = null;
        preview.hidden = true;
        save.disabled = true;
        form.hidden = false;
        stage.classList.add('placing');
        editMap.scrollIntoView({ behavior: 'smooth', block: 'center' });
    }

    function cancel() {
        form.hidden = true;
        preview.hidden = true;
        stage.classList.remove('placing');
    }

    document.querySelectorAll('[data-marker-add]').forEach(function (b) {
        b.addEventListener('click', begin);
    });
    form.querySelectorAll('[data-marker-dir]').forEach(function (b) {
        b.addEventListener('click', function () { setDir(b.getAttribute('data-marker-dir')); });
    });
    form.querySelector('[data-marker-cancel]').addEventListener('click', cancel);
    // Starting to mark a station box stops placing a symbol.
    document.querySelectorAll('[data-mark-id]').forEach(function (b) {
        b.addEventListener('click', function () {
            if (!form.hidden) {
                cancel();
            }
        });
    });

    // Where the pointer is, in percent of the picture (kept inside it).
    function pct(e) {
        var r = (stage.querySelector('.layout-img') || stage).getBoundingClientRect(); // the picture itself, not its frame
        return {
            x: Math.min(100, Math.max(0, (e.clientX - r.left) / r.width * 100)),
            y: Math.min(100, Math.max(0, (e.clientY - r.top) / r.height * 100))
        };
    }

    // The rectangle from the drag start to p; Save only once it is big enough (the
    // server refuses boxes under 0.5 % either way, like station boxes).
    function drawTo(p) {
        var x = Math.min(start.x, p.x), y = Math.min(start.y, p.y);
        var w = Math.abs(p.x - start.x), h = Math.abs(p.y - start.y);
        preview.style.left = x + '%';
        preview.style.top = y + '%';
        preview.style.width = w + '%';
        preview.style.height = h + '%';
        preview.hidden = false;
        form.elements.x.value = x.toFixed(3);
        form.elements.y.value = y.toFixed(3);
        form.elements.w.value = w.toFixed(3);
        form.elements.h.value = h.toFixed(3);
        save.disabled = w < 0.5 || h < 0.5;
    }

    stage.addEventListener('pointerdown', function (e) {
        if (!stage.classList.contains('placing')) {
            return;
        }
        e.preventDefault();
        stage.setPointerCapture(e.pointerId);
        start = pct(e);
        drawTo(start);
    });
    stage.addEventListener('pointermove', function (e) {
        if (start && stage.classList.contains('placing')) {
            drawTo(pct(e));
        }
    });
    stage.addEventListener('pointerup', function (e) {
        if (start && stage.classList.contains('placing')) {
            drawTo(pct(e));
            start = null;
        }
    });

    setDir('R');
})();
