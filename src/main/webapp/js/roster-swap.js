/*
 * Move / Swap on the roster page (owner, 2026-12-05; roster.jsp #roster-swap).
 * The "Move / Swap" button in a section's head opens the pop-up for that section's person;
 * with two people on it, the pop-up first asks who moves. Then the person's own section is
 * marked "Now here" (no buttons) and they are not offered as someone to swap with; one tap
 * on a section ("Move here") or on a person (swap) sends the form.
 * The buttons stay hidden without this script (the "..." > Change page still works).
 */
(function () {
    'use strict';
    var dialog = document.getElementById('roster-swap');
    if (!dialog || typeof dialog.showModal !== 'function') {
        return;
    }
    var field = dialog.querySelector('[data-swap-assignment]');
    var title = dialog.querySelector('[data-swap-title]');
    var who = dialog.querySelector('[data-swap-who]');
    var whoList = dialog.querySelector('[data-swap-who-list]');
    var list = dialog.querySelector('.swap-list');
    var when = dialog.querySelector('.swap-when');

    function rowOf(section) {
        return dialog.querySelector('[data-swap-section="' + section + '"]');
    }

    // The people on a section, as the pop-up lists them: {assignment, employee, name}.
    function peopleOn(section) {
        var row = rowOf(section);
        var out = [];
        if (row) {
            row.querySelectorAll('[data-swap-assignment-id]').forEach(function (b) {
                out.push({
                    assignment: b.getAttribute('data-swap-assignment-id'),
                    employee: b.getAttribute('data-swap-employee'),
                    name: b.getAttribute('data-swap-name')
                });
            });
        }
        return out;
    }

    function choose(section, person) {
        field.value = person.assignment;
        title.textContent = title.getAttribute('data-text').replace('{0}', person.name);
        who.hidden = true;
        list.hidden = false;
        when.hidden = false;
        dialog.querySelectorAll('[data-swap-section]').forEach(function (row) {
            var here = row.getAttribute('data-swap-section') === section;
            row.classList.toggle('is-here', here);
            row.querySelector('[data-swap-here]').hidden = !here;
            row.querySelectorAll('button[name="target"]').forEach(function (b) {
                b.hidden = here || b.getAttribute('data-swap-employee') === person.employee;
            });
        });
        var current = dialog.querySelector('.swap-row.is-here');
        if (current) {
            current.scrollIntoView({ block: 'center' });
        }
    }

    function open(section) {
        var people = peopleOn(section);
        if (people.length === 0) {
            return;
        }
        if (!dialog.open) {
            dialog.showModal();
        }
        if (people.length === 1) {
            choose(section, people[0]);
            return;
        }
        // Several people on the section: who moves?
        title.textContent = title.getAttribute('data-text').replace('{0}', '…');
        whoList.textContent = '';
        people.forEach(function (p) {
            var b = document.createElement('button');
            b.type = 'button';
            b.className = 'swap-person';
            b.textContent = p.name;
            b.addEventListener('click', function () { choose(section, p); });
            whoList.appendChild(b);
        });
        who.hidden = false;
        list.hidden = true;
        when.hidden = true;
    }

    document.querySelectorAll('[data-swap-open]').forEach(function (btn) {
        btn.hidden = false;
        btn.addEventListener('click', function () { open(btn.getAttribute('data-section')); });
    });
})();
