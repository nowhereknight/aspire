/*
 * Layout pictures (owner, 2026-12-01; markup in WEB-INF/jspf/layout-map.jspf).
 *
 * - Places each box over the picture from its data-x/y/w/h (percent of the picture).
 * - Pointing at a section name (data-highlight-section) lights up that section's
 *   stations; tapping it keeps them lit until tapped again (touch tablets).
 * - Pointing at a station box shows its card; tapping keeps it open (x or a tap
 *   elsewhere closes it).
 * - ADMIN editor (data-edit): "Mark"/"Move" (data-mark-id), then drag a box on the
 *   picture (Rectangle), or tap each corner and "Finish shape" (Shape: L-shaped lines),
 *   then "Save box" (the form #spot-form posts it).
 */
(function () {
    'use strict';

    var maps = document.querySelectorAll('[data-layout-map]');
    if (!maps.length) {
        return;
    }

    // ---------------------------------------------------------------- placing the boxes
    document.querySelectorAll('.layout-spot').forEach(function (spot) {
        spot.style.left = spot.getAttribute('data-x') + '%';
        spot.style.top = spot.getAttribute('data-y') + '%';
        spot.style.width = spot.getAttribute('data-w') + '%';
        spot.style.height = spot.getAttribute('data-h') + '%';
    });
    // Autoloader rectangles (owner, 2026-12-02): placed like the boxes.
    document.querySelectorAll('.layout-autoloader[data-x]').forEach(function (m) {
        m.style.left = m.getAttribute('data-x') + '%';
        m.style.top = m.getAttribute('data-y') + '%';
        m.style.width = m.getAttribute('data-w') + '%';
        m.style.height = m.getAttribute('data-h') + '%';
    });

    // ---------------------------------------------------------------- frame = picture
    // The boxes are placed in percent of the frame (.layout-stage), so the frame must be
    // exactly as wide as the picture shown (fix 2026-12-07, owner: boxes drifted right on
    // Cva F.APR). Whenever the picture loads or changes size (window, zoom), the frame is
    // let go, the picture measured, and the frame set to that width.
    function fitStage(stage) {
        var img = stage.querySelector('.layout-img');
        if (!img || !img.complete || !img.naturalWidth) {
            return;
        }
        stage.style.width = '';
        var w = img.getBoundingClientRect().width;
        var cs = getComputedStyle(stage);
        var extra = cs.boxSizing === 'border-box'
            ? parseFloat(cs.borderLeftWidth) + parseFloat(cs.borderRightWidth)
              + parseFloat(cs.paddingLeft) + parseFloat(cs.paddingRight)
            : 0;
        if (Math.abs(stage.clientWidth - w) > 0.5) {
            stage.style.width = (w + extra) + 'px';
        }
    }
    document.querySelectorAll('.layout-stage').forEach(function (stage) {
        var img = stage.querySelector('.layout-img');
        if (!img) {
            return;
        }
        var busy = false;
        function refit() {
            if (busy) {
                return;
            }
            busy = true;
            fitStage(stage);
            busy = false;
        }
        img.addEventListener('load', refit);
        refit();
        if (window.ResizeObserver) {
            new ResizeObserver(function () { requestAnimationFrame(refit); }).observe(img);
        }
        window.addEventListener('resize', refit);
    });

    // ---------------------------------------------------------------- sections light up
    var pinnedSection = null;

    function light(sectionId, on) {
        document.querySelectorAll('.layout-spot[data-section="' + sectionId + '"]').forEach(function (s) {
            s.classList.toggle('lit', on);
        });
        document.querySelectorAll('[data-highlight-section="' + sectionId + '"]').forEach(function (b) {
            b.classList.toggle('lit', on);
        });
    }

    function pinSection(sectionId) {
        if (pinnedSection && pinnedSection !== sectionId) {
            light(pinnedSection, false);
        }
        pinnedSection = pinnedSection === sectionId ? null : sectionId;
        light(sectionId, pinnedSection === sectionId);
    }

    document.querySelectorAll('[data-highlight-section]').forEach(function (b) {
        var id = b.getAttribute('data-highlight-section');
        b.addEventListener('mouseenter', function () { light(id, true); });
        b.addEventListener('mouseleave', function () { if (pinnedSection !== id) { light(id, false); } });
        b.addEventListener('click', function () { pinSection(id); });
    });

    // Roster add boxes (owner, 2026-12-03): pointing at the employee ID / name box, or clicking
    // into it, lights up the stations of its section while the mouse is there / it has focus.
    document.querySelectorAll('[data-hover-section]').forEach(function (box) {
        var id = box.getAttribute('data-hover-section');
        var hovered = false;
        function update() {
            if (pinnedSection !== id) {
                light(id, hovered || document.activeElement === box);
            }
        }
        box.addEventListener('mouseenter', function () { hovered = true; update(); });
        box.addEventListener('mouseleave', function () { hovered = false; update(); });
        box.addEventListener('focus', update);
        box.addEventListener('blur', function () { setTimeout(update, 0); });
    });

    // ---------------------------------------------------------------- station cards
    var pinnedCard = null;

    function card(spot) {
        var id = spot.getAttribute('data-card');
        return id ? document.getElementById(id) : null;
    }

    function showCard(spot) {
        var c = card(spot);
        if (!c) {
            return;
        }
        var map = spot.closest('[data-layout-map]');
        c.hidden = false;
        var m = map.getBoundingClientRect();
        var r = spot.getBoundingClientRect();
        var left = r.right - m.left + 8;
        if (left + c.offsetWidth > m.width) { // no room on the right: put it on the left
            left = Math.max(0, r.left - m.left - c.offsetWidth - 8);
        }
        c.style.left = left + 'px';
        c.style.top = Math.max(0, r.top - m.top) + 'px';
        spot.classList.add('lit');
    }

    function hideCard(spot) {
        var c = card(spot);
        if (c) {
            c.hidden = true;
        }
        // Keep it lit only while its section is pinned (line pictures). Line boxes on area
        // pictures have no section: always switch them off.
        var section = spot.getAttribute('data-section');
        if (!section || section !== pinnedSection) {
            spot.classList.remove('lit');
        }
    }

    function closePinned() {
        if (pinnedCard) {
            var s = pinnedCard;
            pinnedCard = null;
            hideCard(s);
        }
    }

    // Leaving a box hides its card after a short pause, so the mouse can move onto the
    // card (to press "Open roster" on the roster list); entering the card keeps it.
    var hideTimer = null;
    var hoverSpot = null;

    function cancelHide() {
        if (hideTimer) {
            clearTimeout(hideTimer);
            hideTimer = null;
        }
    }

    function hideSoon(spot) {
        cancelHide();
        hideTimer = setTimeout(function () {
            hideTimer = null;
            if (pinnedCard !== spot) {
                hideCard(spot);
                if (hoverSpot === spot) {
                    hoverSpot = null;
                }
            }
        }, 300);
    }

    document.querySelectorAll('[data-layout-map]:not([data-edit]) .layout-spot[data-card]').forEach(function (spot) {
        spot.addEventListener('mouseenter', function () {
            if (pinnedCard) {
                return;
            }
            cancelHide();
            if (hoverSpot && hoverSpot !== spot) {
                hideCard(hoverSpot);
            }
            hoverSpot = spot;
            showCard(spot);
        });
        spot.addEventListener('mouseleave', function () { if (pinnedCard !== spot) { hideSoon(spot); } });
        var c = card(spot);
        if (c) {
            c.addEventListener('mouseenter', cancelHide);
            c.addEventListener('mouseleave', function () { if (pinnedCard !== spot) { hideSoon(spot); } });
        }
        spot.addEventListener('click', function (e) {
            e.stopPropagation();
            var again = pinnedCard === spot;
            closePinned();
            if (!again) {
                pinnedCard = spot;
                showCard(spot);
            }
        });
    });

    document.querySelectorAll('.layout-card').forEach(function (c) {
        c.addEventListener('click', function (e) { e.stopPropagation(); });
        var x = c.querySelector('.layout-card-close');
        if (x) {
            x.addEventListener('click', closePinned);
        }
    });
    document.addEventListener('click', closePinned);
    document.addEventListener('keydown', function (e) {
        if (e.key === 'Escape') {
            closePinned();
        }
    });

    // ---------------------------------------------------------------- ADMIN editor
    var form = document.getElementById('spot-form');
    var editMap = document.querySelector('[data-layout-map][data-edit]');
    if (!form || !editMap) {
        return;
    }
    var stage = editMap.querySelector('.layout-stage');
    // Positions are measured on the PICTURE itself (fix 2026-12-07): the frame has a 1 px
    // border and, if it were ever wider than the picture, boxes would be saved off to one side.
    function picRect() {
        return (stage.querySelector('.layout-img') || stage).getBoundingClientRect();
    }
    var draw = editMap.querySelector('.layout-draw');
    var idField = form.querySelector('[data-draw-id]');
    var text = form.querySelector('[data-draw-text]');
    var save = form.querySelector('[data-draw-save]');
    var undo = form.querySelector('[data-draw-undo]');
    var finish = form.querySelector('[data-draw-finish]');
    var shapeSvg = editMap.querySelector('.layout-draw-shape');
    var shapePoly = shapeSvg.querySelector('polygon');
    var SVG_NS = 'http://www.w3.org/2000/svg';
    // While drawing: an open line through the corners so far (the polygon is only used
    // once the shape is closed) and a "rubber band" from the last corner to the pointer.
    var shapeLine = document.createElementNS(SVG_NS, 'polyline');
    shapeLine.setAttribute('class', 'open');
    shapeSvg.appendChild(shapeLine);
    var rubber = document.createElementNS(SVG_NS, 'line');
    rubber.setAttribute('class', 'rubber');
    shapeSvg.appendChild(rubber);
    // Guide lines (owner, 2026-12-01: keep shapes square): when the pointer is nearly
    // level with, or straight above/below, a corner already placed, it is pulled onto
    // that line and a guide is drawn right across the picture.
    var guideV = document.createElementNS(SVG_NS, 'line');
    guideV.setAttribute('class', 'guide');
    guideV.setAttribute('y1', 0); guideV.setAttribute('y2', 100);
    shapeSvg.insertBefore(guideV, shapeSvg.firstChild);
    var guideH = document.createElementNS(SVG_NS, 'line');
    guideH.setAttribute('class', 'guide');
    guideH.setAttribute('x1', 0); guideH.setAttribute('x2', 100);
    shapeSvg.insertBefore(guideH, shapeSvg.firstChild);
    var GUIDE_PX = 12;     // this close (screen pixels) to a corner's line = pulled onto it
    // Corner dots are HTML, not SVG: the SVG is stretched to the picture, so its circles
    // would come out as small ovals. These keep a fixed size and are numbered.
    var dots = document.createElement('div');
    dots.className = 'layout-draw-dots';
    dots.hidden = true;
    stage.appendChild(dots);
    var SNAP_PX = 24;      // this close (in screen pixels) to corner 1 = close the shape
    var start = null;
    var box = null;
    var mode = 'rect';     // 'rect' = drag a rectangle; 'shape' = tap each corner (L shapes)
    var corners = [];      // shape corners so far, {x, y} in percent of the picture
    var closed = false;    // shape finished
    var targetName = '';

    function showText() {
        var tpl = mode === 'shape' ? 'data-template-shape' : 'data-template';
        text.textContent = text.getAttribute(tpl).replace('{0}', targetName);
    }

    // Forget whatever was drawn (the box or the corners).
    function clearDrawing() {
        start = null;
        box = null;
        corners = [];
        closed = false;
        draw.hidden = true;
        shapeSvg.hidden = true;
        form.elements.points.value = '';
        save.disabled = true;
        drawShape();
    }

    function setMode(m) {
        mode = m;
        form.querySelectorAll('[data-draw-mode]').forEach(function (b) {
            var on = b.getAttribute('data-draw-mode') === m;
            b.setAttribute('aria-pressed', on ? 'true' : 'false');
            b.classList.toggle('secondary', !on);
        });
        undo.hidden = m !== 'shape';
        finish.hidden = m !== 'shape';
        clearDrawing();
        showText();
    }

    function begin(id, name) {
        idField.value = id;
        targetName = name;
        form.hidden = false;
        stage.classList.add('drawing');
        setMode(mode);
        editMap.scrollIntoView({ behavior: 'smooth', block: 'center' });
    }

    function cancel() {
        form.hidden = true;
        stage.classList.remove('drawing');
        clearDrawing();
    }

    form.querySelectorAll('[data-draw-mode]').forEach(function (b) {
        b.addEventListener('click', function () { setMode(b.getAttribute('data-draw-mode')); });
    });

    // ---- shape: corners tapped one by one
    function drawShape() {
        var pts = corners.map(function (c) { return c.x + ',' + c.y; }).join(' ');
        shapePoly.setAttribute('points', closed ? pts : '');
        shapePoly.classList.toggle('closed', closed);
        shapeLine.setAttribute('points', closed ? '' : pts);
        hideRubber();
        while (dots.firstChild) {
            dots.removeChild(dots.firstChild);
        }
        corners.forEach(function (c, i) {
            var dot = document.createElement('span');
            dot.className = 'draw-dot' + (i === 0 ? ' first' : '');
            if (i === 0 && corners.length >= 3 && !closed) {
                dot.className += ' ready'; // tap here to close the shape
            }
            dot.textContent = String(i + 1);
            dot.style.left = c.x + '%';
            dot.style.top = c.y + '%';
            dots.appendChild(dot);
        });
        shapeSvg.hidden = corners.length === 0;
        dots.hidden = corners.length === 0;
        finish.disabled = closed || corners.length < 3;
        undo.disabled = corners.length === 0;
    }

    // Pull a point (percent) onto the vertical and/or horizontal line of a corner already
    // placed, when it is within GUIDE_PX screen pixels of it. The last corner wins over
    // older ones (so each new side comes out straight), then the closest. Returns the
    // point plus which guides it snapped to (gx / gy, or null).
    function snapToGuides(p) {
        var r = picRect();
        var best = { x: null, dx: GUIDE_PX + 1, y: null, dy: GUIDE_PX + 1 };
        for (var i = corners.length - 1; i >= 0; i--) {
            var c = corners[i];
            var bonus = i === corners.length - 1 ? 0.5 : 0; // tie: prefer the last corner
            var dx = Math.abs(p.x - c.x) / 100 * r.width - bonus;
            var dy = Math.abs(p.y - c.y) / 100 * r.height - bonus;
            if (dx <= GUIDE_PX && dx < best.dx) { best.x = c.x; best.dx = dx; }
            if (dy <= GUIDE_PX && dy < best.dy) { best.y = c.y; best.dy = dy; }
        }
        return {
            x: best.x !== null ? best.x : p.x,
            y: best.y !== null ? best.y : p.y,
            gx: best.x, gy: best.y
        };
    }

    function showGuides(s) {
        if (s && s.gx !== null) {
            guideV.setAttribute('x1', s.gx); guideV.setAttribute('x2', s.gx);
            guideV.style.display = '';
        } else {
            guideV.style.display = 'none';
        }
        if (s && s.gy !== null) {
            guideH.setAttribute('y1', s.gy); guideH.setAttribute('y2', s.gy);
            guideH.style.display = '';
        } else {
            guideH.style.display = 'none';
        }
    }

    function hideRubber() {
        rubber.setAttribute('x1', 0); rubber.setAttribute('y1', 0);
        rubber.setAttribute('x2', 0); rubber.setAttribute('y2', 0);
        rubber.style.display = 'none';
        showGuides(null);
        var first = dots.firstChild;
        if (first) {
            first.classList.remove('snap');
        }
    }

    // Is this point (percent) within SNAP_PX screen pixels of corner 1?
    function nearFirst(p) {
        if (corners.length < 3) {
            return false;
        }
        var r = picRect();
        var dx = (p.x - corners[0].x) / 100 * r.width;
        var dy = (p.y - corners[0].y) / 100 * r.height;
        return Math.sqrt(dx * dx + dy * dy) <= SNAP_PX;
    }

    // Shape mode: show the next side from the last corner to the pointer; it snaps to
    // corner 1 (which lights up) when the pointer is close enough to close the shape.
    function showRubber(p) {
        if (closed || corners.length === 0) {
            hideRubber();
            return;
        }
        var snap = nearFirst(p);
        var end = corners[0];
        if (snap) {
            showGuides(null);
        } else {
            end = snapToGuides(p);
            showGuides(end);
        }
        var last = corners[corners.length - 1];
        rubber.setAttribute('x1', last.x); rubber.setAttribute('y1', last.y);
        rubber.setAttribute('x2', end.x); rubber.setAttribute('y2', end.y);
        rubber.style.display = '';
        dots.firstChild.classList.toggle('snap', snap);
    }

    function closeShape() {
        if (corners.length < 3) {
            return;
        }
        var xs = corners.map(function (c) { return c.x; });
        var ys = corners.map(function (c) { return c.y; });
        var minX = Math.min.apply(null, xs), maxX = Math.max.apply(null, xs);
        var minY = Math.min.apply(null, ys), maxY = Math.max.apply(null, ys);
        if (maxX - minX < 0.5 || maxY - minY < 0.5) { // the server refuses smaller shapes too
            return;
        }
        closed = true;
        form.elements.points.value = corners.map(function (c) { return c.x.toFixed(3) + ',' + c.y.toFixed(3); }).join(' ');
        form.elements.x.value = minX.toFixed(3);
        form.elements.y.value = minY.toFixed(3);
        form.elements.w.value = (maxX - minX).toFixed(3);
        form.elements.h.value = (maxY - minY).toFixed(3);
        save.disabled = false;
        drawShape();
    }

    function addCorner(p) {
        if (closed) {
            return;
        }
        // Tapping near the first corner again closes the shape.
        if (nearFirst(p)) {
            closeShape();
            return;
        }
        if (corners.length >= 40) {
            return;
        }
        var s = snapToGuides(p);
        corners.push({ x: s.x, y: s.y });
        drawShape();
    }

    undo.addEventListener('click', function () {
        if (closed) {
            closed = false;
            form.elements.points.value = '';
            save.disabled = true;
        } else {
            corners.pop();
        }
        drawShape();
    });
    finish.addEventListener('click', closeShape);

    document.querySelectorAll('[data-mark-id]').forEach(function (b) {
        b.addEventListener('click', function () {
            begin(b.getAttribute('data-mark-id'), b.getAttribute('data-mark-name'));
        });
    });
    // Tapping a box already on the picture = move it.
    // Greyed-out boxes belong to another line sharing the picture: not movable from here.
    editMap.querySelectorAll('.layout-spot:not(.dim)').forEach(function (spot) {
        spot.addEventListener('click', function () {
            var id = spot.getAttribute('data-station') || spot.getAttribute('data-target');
            var row = document.querySelector('[data-mark-id="' + id + '"]');
            begin(id, row ? row.getAttribute('data-mark-name') : spot.title);
        });
    });
    form.querySelector('[data-draw-cancel]').addEventListener('click', cancel);

    // Where the pointer is, in percent of the picture (kept inside it).
    function pct(e) {
        var r = picRect();
        return {
            x: Math.min(100, Math.max(0, (e.clientX - r.left) / r.width * 100)),
            y: Math.min(100, Math.max(0, (e.clientY - r.top) / r.height * 100))
        };
    }

    function show() {
        draw.style.left = box.x + '%';
        draw.style.top = box.y + '%';
        draw.style.width = box.w + '%';
        draw.style.height = box.h + '%';
        draw.hidden = false;
    }

    stage.addEventListener('pointerdown', function (e) {
        if (!stage.classList.contains('drawing')) {
            return;
        }
        e.preventDefault();
        if (mode === 'shape') {
            addCorner(pct(e));
            return;
        }
        stage.setPointerCapture(e.pointerId);
        start = pct(e);
        box = { x: start.x, y: start.y, w: 0, h: 0 };
        show();
    });
    stage.addEventListener('pointermove', function (e) {
        if (mode === 'shape' && stage.classList.contains('drawing')) {
            showRubber(pct(e));
            return;
        }
        if (!start) {
            return;
        }
        var p = pct(e);
        box = {
            x: Math.min(start.x, p.x), y: Math.min(start.y, p.y),
            w: Math.abs(p.x - start.x), h: Math.abs(p.y - start.y)
        };
        show();
    });
    stage.addEventListener('pointerleave', function () {
        if (mode === 'shape') {
            hideRubber();
        }
    });
    stage.addEventListener('pointerup', function () {
        if (!start) {
            return;
        }
        start = null;
        var ok = box.w >= 0.5 && box.h >= 0.5; // the server refuses smaller boxes too
        form.elements.points.value = ''; // a rectangle
        if (ok) {
            form.elements.x.value = box.x.toFixed(3);
            form.elements.y.value = box.y.toFixed(3);
            form.elements.w.value = box.w.toFixed(3);
            form.elements.h.value = box.h.toFixed(3);
        } else {
            draw.hidden = true;
        }
        save.disabled = !ok;
    });
})();
