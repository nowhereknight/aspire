/*
 * Home page look menu (owner, 2026-12-10): the round palette button in the lower right.
 * With a mouse the panel opens while pointing at it (CSS :hover). On a tablet a tap on the button
 * opens or closes it (class "open"); a tap elsewhere or Escape closes it.
 */
(function () {
    'use strict';
    var menu = document.querySelector('[data-home-look]');
    if (!menu) { return; }
    var btn = menu.querySelector('[data-home-look-btn]');

    function setOpen(open) {
        menu.classList.toggle('open', open);
        btn.setAttribute('aria-expanded', open ? 'true' : 'false');
    }

    btn.addEventListener('click', function (e) {
        e.stopPropagation();
        setOpen(!menu.classList.contains('open'));
    });
    document.addEventListener('click', function (e) {
        if (!menu.contains(e.target)) { setOpen(false); }
    });
    document.addEventListener('keydown', function (e) {
        if (e.key === 'Escape') { setOpen(false); }
    });

    // The menu is on every page (owner, 2026-12-11): keep it above a bar along the bottom of the
    // window (roster "Add all" / "Confirm roster", layout drawing bar) so it never covers their buttons.
    var GAP = 16, BASE = 22;
    function lift() {
        var bottom = BASE;
        var bars = document.querySelectorAll('.add-all-bar, .layout-drawbar');
        for (var i = 0; i < bars.length; i++) {
            if (bars[i].hidden) { continue; }
            var r = bars[i].getBoundingClientRect();
            if (r.height > 0 && r.bottom >= window.innerHeight - 4 && r.top < window.innerHeight) {
                bottom = Math.max(bottom, window.innerHeight - r.top + GAP);
            }
        }
        menu.style.bottom = bottom + 'px';
    }
    lift();
    window.addEventListener('resize', lift);
    window.addEventListener('scroll', lift, true);
    if (window.MutationObserver) {
        new MutationObserver(lift).observe(document.body, { attributes: true, attributeFilter: ['hidden'], subtree: true });
    }
})();
