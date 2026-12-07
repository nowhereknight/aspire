/*
 * Sign-in page (owner, 2026-12-07): the white ASPIRE logo on the navy panel sits at the
 * same height as the AJIN USA logo on the left. The left form is centred up and down, so
 * its logo moves with the window height; this lines up the middles of the two logos on
 * load and on every resize. Only while the two halves are side by side (on phones the
 * panel is a strip on top and the logo keeps its place). Never moves the logo up.
 */
(function () {
    'use strict';

    var left = document.querySelector('.form-logo');
    var logo = document.querySelector('.panel-logo');
    var main = document.querySelector('.signin-main');
    var panel = document.querySelector('.signin-panel');
    if (!left || !logo || !main || !panel) {
        return;
    }

    function middle(el) {
        var r = el.getBoundingClientRect();
        return r.top + r.height / 2;
    }

    function align() {
        logo.style.marginTop = '';
        // Side by side = the panel starts to the right of the form, not above it.
        if (panel.getBoundingClientRect().left <= main.getBoundingClientRect().left) {
            return;
        }
        var base = parseFloat(getComputedStyle(logo).marginTop) || 0;
        var diff = middle(left) - middle(logo);
        if (diff > 0) {
            logo.style.marginTop = (base + diff) + 'px';
        }
    }

    [left, logo].forEach(function (img) {
        if (!img.complete) {
            img.addEventListener('load', align);
        }
    });
    window.addEventListener('resize', align);
    align();
}());
