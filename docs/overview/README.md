# ASPIRE overview pictures (2026-12-07)

Made from the local app and database (test data). Re-made with the scripts kept outside the project;
the HTML files here open in any browser.

| File | What it is |
|------|------------|
| `screens/*.png` | One screenshot per screen, numbered by side-bar group (00 sign-in in en / es / ko, 01 home styles 1-3 plus the SV and TL home, 10-18 daily roster, 20-29 certifications and trainings, 30-35 reports, 40-44 new hires, 50-53 warnings, 60-70 plant structure, 80-85 users and settings) |
| `er-diagram.png` / `.html` | Database tables grouped by subject, primary and foreign keys, a line per link |
| `platform-tree.png` / `.html` | Every screen in the side bar, who can open it and what it does |
| `roles-table.png` / `.html` | What each role (Operator, TL, SV, Quality, Training manager, HR, Admin) can do |

Screens were taken as ADMIN unless the screen belongs to another role: approvals, certification
detail, assessment and warnings as the day SV; trainings as the Training manager.
