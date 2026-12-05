# ASPIRE: AJIN Skills Proficiency, ILUO Records & Evaluation

Project name chosen 2026-11-20. Short name `aspire`: WAR file `aspire.war`, URL
`https://ajinmes.towamc.com:8443/aspire` (check with IT that the path is free).
On-screen header: "ASPIRE" (same in English, Spanish and Korean).

## Purpose (owner, 2026-12-01)

When asked what this system is for, the answer is **accountability**:

1. **Knowing who worked where, at any time.**
2. **Preventing uncertified team members (TMs) from working, especially on critical stations.**

Weigh every feature and design choice against these two goals.

In-house web app for production to track **section proficiency** per worker:
who is certified on which section (ILUO level), who worked where each day, who is
missing at shift start, and who can cover a critical section during an absence.
Outputs: a **training matrix per line** and a **certification record per worker**.

Plant size (Nov 2026): about 62 lines/sublines, ~150 sections (2-4 stations each,
~600 stations), 2 shifts of ~210 employees each.

The project owner works in production/HR, not IT. Explain changes in plain
language, keep code simple and well commented, and prefer small, testable
steps. Ask before adding any new library, tool, or external service.

## Target environment (do not deviate; same stack as the Ajin Gear Uniform System)

- Deploys as a single **WAR file** into the company's existing **Apache Tomcat**
  server (the one hosting the AJINUSA MES at `https://ajinmes.towamc.com:8443`).
  It is a **separate WAR and schema** from the uniform app; no shared tables or code
  at runtime (copying proven classes such as the ADP CSV parser is fine).
- **Java + plain Servlets/JSP + JDBC.** No Spring, no ORM, no Node, no Python.
- Build with **Maven** (`mvn package` produces the WAR).
- **Versions not yet confirmed by IT.** Until they are, target Java 8 language level,
  Servlet 3.1, **`javax.servlet`** packages (Tomcat 8.5/9). If IT reports Tomcat 10+,
  switch to `jakarta.*`.
- Production database: its own schema in the existing database, assumed
  **Oracle 12c+**. Connection from a Tomcat **JNDI DataSource**
  (`java:comp/env/jdbc/AspireDB`) configured by IT. Credentials never in code.
- Local development: **H2 in Oracle compatibility mode**, file-based. Keep SQL
  portable between H2 and Oracle.
- Front end: plain HTML, CSS, JavaScript. **All assets served locally; no CDNs.**
  Used on shared floor tablets and office PCs: large touch targets on floor screens.
- **HTTPS only.**
- **No paid external services.** The ADP API is NOT used (cost decision 2026-11-20);
  ADP data arrives as scheduled CSV reports (see "ADP imports").

## Libraries (approved; same versions as the uniform app)

- In the WAR: jBCrypt 0.4, Apache Taglibs JSTL 1.2.5 (spec + impl).
- Test only: H2 2.2.224, JUnit 5 (junit-jupiter 5.10.3). Servlet API 3.1 is `provided`.
- H2 must stay at the uniform app's version: locally both apps share one H2 jar in Tomcat's `lib`.

## Local development (shared Tomcat with the uniform app)

- One local Tomcat 9.0.98 (`%USERPROFILE%\tools`) serves both apps on HTTPS 8443:
  `https://localhost:8443/uniform` and `https://localhost:8443/aspire`.
- `dev\setup-local.ps1` builds ASPIRE's H2 database (`~/aspire-dev/aspiredb`) and writes
  `conf\Catalina\localhost\aspire.xml`. Tomcat auto-deploys it; no restart needed.
- **Never change `server.xml`, `uniform.xml`, the uniform database or Tomcat's `lib`
  from this project.** HTTPS and the H2 driver are set up by the uniform app's own
  `dev\setup-local.ps1`; ASPIRE's script only checks them.
- Start/stop Tomcat with the uniform project's `dev\tomcat.ps1` (stopping it stops both apps).
- **Blank start for testing** (owner, 2026-12-04): `dev\clear-certs-and-rosters.sql` (H2
  `RunScript`, backup first) empties certifications, signatures, questionnaires, rosters and
  everything on them (drivers placed, stops, lunch cover, overtime); keeps structure, people,
  users, leaders, areas, driver pool, layouts, settings, clock-ins, audit log. Local only.
  Run 2026-12-04 (backup `aspiredb-2026-12-04-before-blank-start.zip`).
- Write files with the Edit/Write tools, not PowerShell 5.1 `Get-Content`/`Set-Content`:
  those read UTF-8 as ANSI and add a BOM, which breaks Korean/Spanish text and `javac`.

## Project files

- `db/01_schema_and_seed.sql`: all tables, reference data (ILUO levels, void reasons,
  shifts, settings), no plant or employee data. Plant structure and employees come in
  through imports, never typed into scripts.

Treat the scripts as the source of truth for the data model; never change data by hand.

- **Until the schema is first run in production:** edit 01 directly (add a dated
  CHANGE LOG note in the script header).
- **After the first production run:** never edit a script that has been run; every
  change is a new numbered migration script (02_..., 03_...).

## Roles and permissions

Roles in `employee.role_code`: OPERATOR (no sign-in), TL, SV, QUALITY, ADMIN.
ADMIN and QUALITY are plant-wide. TL and SV scope (owner, 2026-11-24; built):

- Lines are assigned to **TLs** (`leader_line`, TL rows only). A TL leads them on the TL's
  own shift (`employee.shift_code`), so a TL with lines needs a shift. A line can have a
  different TL on each shift; **one ACTIVE TL per line per shift** (service check).
- Each TL reports to **one SV** (`employee.supervisor_id`; may be blank while setting up).
  Since 2026-11-30 this is the **org chart only**: it gives the SV no lines.
- **Areas** (owner, 2026-11-30; `/admin/areas`, `AreaService`, tables `area`,
  `line.area_id`, `area_supervisor`): lines are grouped by physical location into areas;
  each area has **one SV per shift** (an ACTIVE SV of that shift). Any line or subline can
  be put in an area; a subline left blank follows the line above. **An SV's scope = every
  line in their areas, on that shift**, worked out, never stored (`LineLeaders.supervisor`,
  `scopeOf`). A main line in no area has no SV (flagged on the screen, like areas missing
  an SV). An area with lines cannot be made inactive. An SV in charge of areas cannot
  change role or shift (`user.svHasAreas`). Changes audited (AREA_ADD, AREA_UPDATE,
  AREA_SUPERVISOR, LINE_AREA). Called "Area" on screen (not "section": that is part of a line).
- An SV with TLs reporting to them cannot change role until those TLs are moved.
- Scope checks in `CurrentUser`: `leads(line, shift)` for rosters; `coversWorker(line,
  workerShift)` for certifications = only the TL/SV of the **worker's own shift** on that
  line; a worker with no shift on record = either shift's TL/SV.
- **Management matrix** (owner, 2026-11-24; `/admin/leaders`, `LeadershipService`,
  `model.LineLeaders`): ADMIN picks the TL of every line AND subline per shift (TLs of
  that shift only). A subline left empty follows the line above it; a subline with its
  own TL is that TL's (and their SV's), NOT the main line TL's. `EmployeeDao.scope` uses
  this "effective manager" rule, so no code walks up the line tree any more.
  Rosters (still one per main line): any TL/SV managing a line in the family may open,
  start, confirm and plan cover; people on a section can only be changed by its line's
  manager (`roster.notYourSection`); questionnaires are answered by the section's manager.
  (The roster no longer lists each section's team leader: owner, 2026-12-01.)
  **Filters** (owner, 2026-12-04; `LeadershipService.matrix(model, areaId)`, same rules as the
  structure screen via `StructureService.tree`): Area (0 = no area) and Model, lists send
  themselves; Save changes only the lines shown (hidden ones keep their TLs) and comes back to
  the same filters.

| Action                                   | TL          | SV          | QUALITY | ADMIN |
|------------------------------------------|-------------|-------------|---------|-------|
| Edit / confirm daily roster              | own line+shift | own TLs' line+shift | no | yes |
| Record an assessment (creates PENDING)   | own lines   | own lines   | no      | no    |
| Approve / reject an assessment           | no          | own lines   | no      | no    |
| Void an active certification             | no          | own lines   | all     | no    |
| Coverage finder, matrix, worker record   | yes         | yes         | yes     | yes   |
| Plant structure, areas, imports, users, settings| no   | no          | no      | yes   |

- Self-approval (an SV approving an assessment they recorded themselves) is controlled
  by setting `ALLOW_SELF_APPROVAL`: **allowed** (owner, 2026-12-03; seeded `Y`; ADMIN can
  still set N). The TL signature is still needed first; nobody approves their OWN cert.
- Check permissions on the server for every request, including the line scope.

## Hard security rules

1. **Sign-in (TL, SV, QUALITY, ADMIN)** = employee ID + personal password stored as
   bcrypt in `employee.password_hash`. Operators never sign in. No SSN data in this app.
2. Only **ACTIVE** employees can sign in. Correct credentials but not ACTIVE →
   "You no longer have access to this system." (`signin.noAccess`). Wrong credentials
   always get the same generic message.
3. **Cooldown, not lockout:** after `LOGIN_MAX_FAILED_ATTEMPTS` (5) failures for one typed
   ID within `LOGIN_COOLDOWN_MINUTES` (15), that ID waits; counted from `audit_log`.
4. Server-side `HttpSession` only. Regenerate the session ID on login. Cookies HttpOnly +
   Secure (`web.xml`). Idle timeout `IDLE_TIMEOUT_MINUTES` (shared floor tablets).
5. Every SQL statement uses `PreparedStatement` parameters. No string-built SQL.
6. Never trust hidden fields, cookies, or the URL to decide who the user is or what they may do.
7. Escape all output in JSPs (`<c:out>` / `fn:escapeXml`). CSRF token on every POST.
8. Write `audit_log` entries for logins (success, failure), assessments, approvals,
   rejections, voids, roster confirmations and edits after confirmation, imports, and
   admin changes (structure, users, settings).

## Proficiency levels (ILUO)

Seeded in `skill_level`; the meaning of each level is fixed, the wording is translatable.

| Code | Rank | Meaning                                            | Counts as qualified |
|------|------|----------------------------------------------------|---------------------|
| I    | 1    | In training, cannot work alone                     | no                  |
| L    | 2    | Can perform under supervision                      | no (shown as "with supervision") |
| U    | 3    | Independent, meets quality and cycle time          | **yes**             |
| O    | 4    | Can train others                                   | **yes**             |

- Certification and assessments are per **section** only: **no per-station checks**
  (owner, 2026-11-24; table `certification_station_check` and setting
  `REQUIRE_STATION_CHECKS` removed).

## Certification rules

Statuses: PENDING → ACTIVE, or PENDING → REJECTED; ACTIVE → VOIDED or SUPERSEDED.
"Expired" is not a status: an ACTIVE cert with `expires_on < today` is expired.

- A TL or SV records an assessment (employee, section, level, note) →
  PENDING. At most **one PENDING** per employee + section (service check).
- **Every assessment is rated** (owner, 2026-11-30; required): Quality, Safety, Cycle
  time, Follows standard work, each Good / OK / Needs work (`certification.rating_*`,
  `CertificationService.checkRatings` → `cert.rateAll`; shared form
  `jspf/rating-fields.jspf`). Shown on the certification page to the approver.
  Assessments recorded before then have none.
- An SV of that line approves → ACTIVE, `approved_on` = today,
  `expires_on` = approved_on + `RECERT_MONTHS` (12). Approving supersedes the previous
  ACTIVE cert for the same employee + section (status SUPERSEDED, `superseded_by_id`
  set) in the same transaction, so there is **at most one ACTIVE** per employee + section.
- **Both sign** (owner, 2026-12-01): drawn signature (finger/mouse, `jspf/signature-pad.jspf`,
  `js/signature-pad.js`, checked PNG `util.SignatureImage`) stored once in table `signature`;
  `certification.tl_signature_id` (the worker's TL, on the assessment) and `sv_signature_id`
  (the SV, on the approval). A TL signs when recording (`assessSigned`, also in the roster
  pop-up). **An SV who records an assessment signs it themselves and no TL signature is
  needed** (owner, 2026-12-03): the SV's signature goes in `tl_signature_id` (= "the
  assessment's signature"; shown "Supervisor signature (assessment)" when the signer is an SV,
  `CertRow.isAssessSignedBySv`); the approval still asks for an SV signature (also when the same
  SV approves). An unsigned one (questionnaire answer) is signed by the worker's TL or the SV
  who recorded it (`signAsTl`, cert page "Sign as team leader" / "Sign your assessment").
  Approving needs the assessment signature first
  (`cert.tlSignFirst`; DAO approve guarded `tl_signature_id IS NOT NULL`) and the SV signs.
  **Bundles:** one signature for many: the last signature id is kept in the session
  (`SignatureParam`, "Use the signature I drew earlier", ticked by default); the service
  checks it is the user's own. Approvals page: tick rows, sign once: SV `approveMany`, TL
  `signManyAsTl` (each checked alone; failures listed). Signatures shown at
  `/certs/signature?id=`. Certs from before 2026-12-01 show "Not signed".
  **An SV certifying while filling a roster approves at once** (owner, 2026-12-04;
  `CertificationService.assessAndApproveOnRoster`, `AssessServlet` when `roster` + `back` are
  sent: roster pop-up after Add all, row "Assess", "Certify T/M"): no TL needed; recorded and
  approved in ONE transaction, the SV's one signature in both `tl_signature_id` and
  `sv_signature_id`, ACTIVE from today, the old ACTIVE superseded; audit CERT_APPROVE says
  "while filling the roster". Hint `cert.svApprovesNow` on the form, message
  `cert.approvedOnRoster(Present)`. If ADMIN sets `ALLOW_SELF_APPROVAL` = N it stays PENDING.
  Elsewhere (worker page) an SV's assessment still waits for approval. 214 unit tests. Audited
  CERT_SIGN_TL; CERT_ASSESS / CERT_APPROVE name the signature.
- **Printable record** (owner, 2026-12-01; `/certs/record?cert=` or `?worker=`,
  `certs/record.jsp`, "Print record" on the cert and worker pages): every certification
  with ratings, notes, dates and both signatures, as ONE TABLE (owner, 2026-12-03: one row per
  certification: line / section, level, status, ratings, assessment (by, when, signature),
  approval (by, when, SV signature), valid from / until, notes incl. void; printed landscape,
  `@page record`, headings repeat, rows never split); browser print / save as PDF (no library);
  printed date + printed by.
- Reject needs a note. Recertification = a new assessment → approval (same flow).
- **Void** (SV of that line, or QUALITY): reason from `void_reason` is required
  (QUALITY_ESCAPE, FAILED_QC_TRAINING, PROCESS_CHANGE, OTHER; OTHER needs a note).
- Every status change is guarded (`... WHERE status = ?`) so two people cannot act on
  the same cert at once. Nothing is ever deleted; history stays on the worker record.
- **Current qualified** = ACTIVE, not expired, level U or O. Used everywhere: roster
  flags, coverage finder, matrix coverage counts.
- Terminated employees keep their history but never appear in rosters or coverage.

## Daily roster ("who worked where")

- One `roster_day` per work date + shift + line. Statuses DRAFT → CONFIRMED.
- **Rosters start by themselves at each shift start** (owner, 2026-11-30; `ShiftStartJob`,
  every minute, real time; `RosterService.startShiftRosters`): for the running shift's work
  date, every active main line with a confirmed roster on that shift before gets its new
  roster (copied, everyone ABSENT); `created_by` / `updated_by` blank = ASPIRE. Lines with
  no history still use "Start roster". The earlier roster keeps its marks as the record.
  The dev slider also starts the moved shift's rosters (not for dates before yesterday),
  and on a roster page it drops the date/shift from the address so the page opens the
  shift running at the moved time (`DevClockServlet.followTheClock`, 2026-12-01).
  Roster links without a date open the running shift's work date.
- **Clear roster** (owner, 2026-12-01; `RosterService.clear`, action `clear`, asks "are you
  sure?" via `js/confirm-submit.js`): takes everyone off a DRAFT roster (only sections the
  person may change; audited `ROSTER_CLEAR`). A confirmed roster cannot be cleared.
  Certifications are never touched. Empty sections show a red "Empty" tag only (no times).
  Summary tags have icons: users, flag (red flags), triangle-alert (yellow flags).
- **No confirming while a section has nobody placed** (owner, 2026-11-30): every active
  section needs someone placed (present or not) for the whole shift, outside stopped
  breaks (`RosterSection.isUnplaced`, `roster.sectionsUnplaced`; no override). Subline
  sections are named "Line: Section".
- **Confirmed at the START of the shift** (owner, 2026-11-30): within
  `ROSTER_CONFIRM_MINUTES` (30) of the shift start (07:00 day / 19:00 night). After
  that an unconfirmed (or not started) roster is LATE: red on the roster list, the
  roster page and the home page of the line's TL and SV on the running shift
  (`RosterService.lateRosters`). Confirming late still works; the audit says "LATE".
- Opening a new day **pre-fills from the line's last confirmed roster** for that shift
  (same people, same sections), source COPIED. TL fixes exceptions and confirms.
- **Rosters place people on SECTIONS only** (owner, 2026-11-24): the section → station
  relation is fixed by the plant structure; rosters never pick a station. **Wherever a
  section is shown, its active stations are listed after it, comma-separated**
  ("Section 1 (A10 LH, A11 LH)"): rosters, change page, cover planner, certification pages.
  (Assessments are per section too: no station checks anywhere.)
- Each `roster_assignment` = one employee on one section for a **time slot** of the shift
  (`slot_start`/`slot_end`, minutes from the shift start; whole shift by default), kind
  REGULAR (the line's crew) or COVER (lunch relief from another line), with attendance
  PRESENT / ABSENT / UNKNOWN. **Rotations are arbitrary** (owner, 2026-11-24): a line can be
  run by different people over one shift; planned ahead and corrected later. Rule: a
  person's REGULAR slots never overlap, nor their COVER slots (service, employee row locked).
- **Break windows** (`shift_break`, lunch etc.; fixed per shift, set by ADMIN on
  `/admin/shifts`; lunch confirmed by the owner 2026-11-30: Day 10:30-11:15, Night
  22:30-23:15, seeded in 01). During a break the
  crew is on break: a line stops (not checked), or runs (`roster_break_run`) with COVER
  people from lines that stop. **Lunch cover planner** (`/roster/cover`): the receiving
  line's TL/SV picks lending lines (default all that stop), ASPIRE suggests per place
  (crew size at break start per section; critical: at least `min_qualified`) the best
  free present person: U/O on that section, then L; most recent then most frequent work
  there (confirmed rosters, 12 months). Accepting marks the line running and adds COVER
  slots; the lending roster shows "Covers <line> <time>".
- Confirmed rosters can still be edited (late arrivals, moves); every edit after
  confirmation is audited.
- The confirmed roster is the **record of who worked where**; the worker record shows
  days worked per section in the last 12 months.
- **End-of-shift questionnaires** (owner, 2026-11-24; `EvaluationService`, table
  `shift_evaluation`): for each person on the roster (not absent, cover included) who is
  **hired within `NEW_EMPLOYEE_DAYS` (90 = probation, confirmed) AND not yet U/O** on a section they
  worked: one per person + section + roster. FIRST time on that section: Quality, Safety,
  Cycle time, Follows standard work rated Good / OK / Needs work + ILUO grade + comment;
  the grade becomes a normal PENDING assessment (unless one is already waiting).
  FOLLOWUP: the same four ratings (2026-11-30) + current level (active cert, else last
  questionnaire) → "move up to next level or stay"; MOVE_UP = PENDING assessment at the
  next level with those ratings (not while one is waiting). Answered by the TL/SV who
  manages the section, by the end of the shift. **They no longer block confirming**
  (2026-11-30: rosters are confirmed at the start); open ones stay flagged on the roster.
  Screens: `/roster/questionnaires?roster=`, `/roster/questionnaire?roster=&employee=&section=`.
- **Flags** on the roster screen:
  - RED: critical section with fewer than `section.min_qualified` qualified people present,
    **capped at the people the section takes (1 or 2)** (owner, 2026-12-04;
    `SectionRow.getNeedOnRoster`: min 3 on a one-person section was always red; the minimum
    stays the certified headcount per shift for coverage, risks and the matrix; the roster tag
    "Critical: needs n" and the lunch cover planner use the capped number),
    checked over the whole shift (shown as the times it is short; break windows: cover
    people only if the line runs, not checked if it stops).
  - RED: assigned person ABSENT (from punches or marked by TL).
  - YELLOW: assigned person not qualified on that section (L shown as "needs supervision";
    I, none, or expired shown as "not certified"; with an assessment waiting, "Cert pending
    approval" instead, owner 2026-12-03, `roster.certPendingApproval`, and no "Assess" button).
  - GREY: clocked in (punch import) but not on any roster that shift.
  - **Alert, empty spot or absent** (owner, 2026-11-30): RED for ANY active section
    (critical or not) with nobody counted on it at some time of the shift (absent people
    don't count; same break rules as the critical check), and for anyone marked absent.
    Shown on the roster (box at the top + per section, with the empty times), the roster
    list, and the home page of the line's TL/SV for the running shift
    (`RosterService.alertRosters`). Started rosters only (not started = the late alarm).
    A "spot" = a section: there is no required headcount per section (yet).
- **Critical sections take qualified people only** (owner, 2026-12-03): placing anyone on a
  critical section who is not current qualified there (ACTIVE U/O, not expired on the work
  date; L, I, none or expired = refused) is refused with `roster.criticalNotQualified`,
  whichever way: add / Add all, change section, rotate (mover and replacement), move crew,
  crew places (tabs), lunch cover (planner suggests U/O only there). Copying the last roster
  leaves such people off (counted as skipped), and their crew places. Overtime was U/O only
  already. `RosterService.requireQualified` / `mayWork`. People already placed stay; a
  critical section can still show a YELLOW "not certified" when a cert expires or is voided
  after placement, or a station becomes critical later.
  **The box of a critical section offers only that pool** (owner, 2026-12-03;
  `findPeople(text, roster, section)`, `/roster/people?...&section=`, `RosterDao.qualifiedPool`):
  people certified U/O there; tapping the empty box lists them all (`data-show-pool`), busy
  ones greyed. Nobody of the pool free that date + shift (`RosterSection.certifiedFree` = 0)
  -> no box, red "No certified people are available ... certify someone first"
  (`roster.noCertified`). Every critical section has a **"Certify T/M"** button (TL/SV only):
  pop-up with a look-up of any active person (`data-standalone` picker) -> GET
  `/certs/assess?employee=&section=&back=` (the normal assessment form, back to the roster;
  no pick -> `roster.certifyPick`, not theirs to assess -> `roster.certifyNotYours`). The
  person can be placed once an SV approves it (PENDING does not count).
  **Shared-crew tabs too** (owner, 2026-12-03): a critical section's "Placed here when the
  crew is on this line" box lists only crew members certified U/O there (`findCrew(..., section)`;
  others greyed "Not certified (U or O) on this section", `crew.pickNotCertified`); nobody of
  the crew certified (`RosterSection.crewCertified` = 0) -> no box, `crew.noCertified`; the
  "Certify T/M" button is there too (`jspf/certify-tm.jspf`, shared by both boxes).
- **Forklift drivers** (owner, 2026-12-04; `DriverService`, `DriverDao`, `model.DriverSpot`, tables
  `forklift_driver`, `line_driver`, `roster_driver`; `/admin/drivers` menu Plant structure >
  "Forklift drivers", `DriversServlet`, `admin/drivers.jsp`; roster card `jspf/roster-drivers.jspf`,
  POST `/roster/driver`, `RosterDriverServlet`): a POOL of drivers kept by ADMIN, like the TLs
  (add by look-up / exact ID, take out = off their lines too). ONE driver per MAIN line + shift
  (a driver of that shift; one driver may serve several lines); pool drivers with no line on
  their shift = SPARES (shift = that shift or none, not marked absent that day). **No licence
  data** (owner). When a roster starts (also auto-start, "runs after all") each line's driver is
  placed whole shift, attendance pending (`placeAssigned`); assigned later -> "Place <name>"
  button. Card per line with a driver (top of the section list, `#drivers`): checked **like a
  section** outside break windows: nobody PRESENT at some time = red "No driver present" (counts
  in empty spots / absent on the roster strip, roster list and home); nobody placed = confirm
  refused (`roster.driverUnplaced`). Mark present/absent = that driver on EVERY roster of the
  date + shift; a driver row added LATER (another line's roster starts, shared crew, "Place")
  takes over the mark the driver already has that date + shift (owner, 2026-12-04;
  `DriverDao.insertRow` / `markedAttendance`). **A shared-crew roster has ONE driver card**
  (owner, 2026-12-04: "don't replicate"; `DriverService.spotLines`): the first line of the
  bundle (lead first) with a driver assigned on that shift; only that driver is placed when the
  roster starts; older duplicate rows (same driver, same times) show once. **Replace with spare FROM A TIME** (default now, `replace`): spare PRESENT from
  then to the slot end, on every spot of that driver not present then that the user runs and
  nobody else drives (`hasPresentDriver`); a present driver stops at the time, an absent one stays
  recorded absent. TL/SV of the roster or ADMIN. Clock-in import marks drivers too
  (`DriverDao.applyPunches`); drivers on a roster are not in the GREY list. "Not running" removes
  the roster's drivers. Audited DRIVER_POOL, DRIVER_LINE, ROSTER_DRIVER. Not yet: driver days on
  the worker record, due diligence. Local DB: `dev\migrate-local-2026-12-04.sql` (backup
  `aspiredb-2026-12-04-before-forklift-drivers.zip`). 207 unit tests + Tomcat page check.
- **Shared crews REMOVED; one person may be on several rosters** (owner, 2026-12-04: "getting
  hard to manage and too untangled"; replaces Phase 7's bundles):
  - Every main line has its own roster again. The "Crew shared with" control is gone from the
    line page. Bundle code (`crew_with_line_id`, `bundle()`, tabs, Move crew) stays dormant:
    nothing can set it any more. `StructureService.removeSharedCrews` / CLI
    `util.RemoveSharedCrews JDBC_URL DB_USER` (run once on the local DB 2026-12-04) undid every
    bundle: ended shifts keep the shared roster (the record); the running shift and later ones
    are split by section into each line's own roster (drivers too, `DriverDao.moveRows`).
  - **Roster groups** (owner, 2026-12-04, after the removal; e.g. the ROOF lines): separate main
    lines that stand together are filled in one go. ADMIN, line page "Roster group" > "Roster
    together with" (`LineServlet` action `rosterGroup`, `StructureService.setCrewWith`; reuses
    `line.crew_with_line_id` and the bundle code): ONE roster under the chosen line lists the
    sections of all of them, each line with its own button (like sublines), and ONE Confirm
    confirms them all. NOT the old shared crews: no tabs (`RosterView.isShared()` = false; use
    `isGroup()`), no Move crew / Start on, no crew pool (`isPoolLocked` = false), no idle rule:
    every section is checked as usual (empty spots, critical, confirm refused while one is
    unplaced). Opening any member line opens the group roster; the roster list shows "Same
    roster: ...". Joining moves the member's people of the running shift onto the group roster
    (later drafts emptied); "Its own roster" (or moving to another group) splits them back
    (`splitFromGroup`, also used by `removeSharedCrews`). Audited LINE_CREW. Local groups set
    2026-12-04: LQ2 S.ROOF FRT + RR; MQ4a RAIL ROOF + MVa RAIL ROOF + MVa SUNROOF. 213 unit tests.
  - **Several rosters at once:** REGULAR slots clash on the SAME roster only (`busy()`); COVER
    slots still clash on any roster. Look-ups list people on another line's roster as
    pickable with "Also on the X roster" (`PickPerson.alsoLine`, JSON `also`,
    `roster.pickAlso`); greyed only when already on THIS roster. Name matching (`resolve`),
    "No certified people available" and copying at shift start count THIS roster only.
  - **Present on one line = absent on the others from then** (owner: "only from that time"):
    marking someone PRESENT (`setAttendance` -> `absentElsewhere`) sets their slots on the
    other rosters of that date + shift from NOW (shift start if not started; nothing once ended)
    to ABSENT/MANUAL, so a line running without them alarms. A PRESENT slot running across now
    is split at now (earlier part kept present). NOT_RUN rosters are skipped. Audited
    ROSTER_EDIT on each roster changed. The clock-in import still marks them present everywhere.
  - **Line stopped from a time** (owner: stopped from a time, TL restarts later, no checks
    while stopped; table `roster_stop` from_min / to_min (NULL = still stopped)): Roster actions
    "Stop line" / "Restart line" (pop-up with a time, default now; `stopLine` / `restartLine`,
    TL/SV of the line or ADMIN, audited ROSTER_STOP). A stop is added to the break windows as
    one the line does not run in (`withStops`, negative id) in `sections()` and
    `DriverService.spots`, so empty spots, absences, critical and driver checks skip it.
    Grey "Stopped" badge in the title and "Line stopped since 10:00 AM" / "Line stopped
    10:00 AM-12:00 PM" under the header. Restart at or before the stop time = the stop is undone.
    Local DB: `dev\migrate-local-2026-12-04c.sql` (backup `aspiredb-2026-12-04-before-roster-stop.zip`).
    211 unit tests + Tomcat page check.
- **Roster cards** (owner, 2026-12-04): no employee IDs on the roster page (names only; driver
  card and spare list too); no "Whole shift" text (times shown only for part of the shift);
  Present above Absent (`.att-buttons`); every section card and the driver card FOLDS
  (chevron or tap on the head, `js/section-fold.js`, remembered in the browser tab; a jump to
  `#section-<id>` opens it); no "Find cover" button. **Attendance is in the card's HEAD**
  (`.section-status`, one badge per person, name added when 2; clock-in time under the name),
  so it shows when folded. A card where everyone is PRESENT and nothing is wrong
  (`data-all-present`: no empty spot, not short; driver card: no driver missing now) folds BY
  ITSELF, i.e. as soon as the last person is marked Present. A fold/open by hand is kept for
  the tab until attendance is marked on that card again; a jump to a card with a problem opens it.
  The line buttons (main line / sublines) get a GREEN dot when every section of that line is
  `data-all-present` (red dot still wins; `js/roster-view.js`, `.line-part.all-present`).
- **Assessed from the roster = present** (owner, 2026-12-04; `RosterService.markPresentAfterAssess`,
  `AssessServlet` param `roster`): saving an assessment from the certify pop-up after "Add all" or
  a row's "Assess" marks that person's place on that section of that roster PRESENT (same as the
  Present button: checks, audit, absent elsewhere from now). Not when already present or marked
  ABSENT by hand (the TL's mark wins), nor when the user may not change it. Message
  `cert.recordedPresent`.
- **Attendance list** (owner, 2026-12-05; no ADP API for now: manual attendance, then shuffle
  manpower; `AttendanceService`, `AttendanceDao`, `AttendanceServlet`, `roster/attendance.jsp`,
  `js/attendance.js`, table `attendance_mark`): `/roster/attendance`, menu Daily roster >
  "Attendance list" and a home card "Marked n of m people on your rosters" (`attHome`, for a
  TL/SV running a line on the running shift). TL and SV = the rosters they run on the shift
  running now (`overview` rows `canEdit`, roster groups once); ADMIN = every line. One card per
  roster: each person once (sections listed, clock-in time), status Present / Absent / Attendance
  pending, big Present / Absent buttons saved at once (`RosterService.setAttendance`: same rules
  as the roster page), "Mark all present" (pending people only; marked-absent stay), "Open
  roster". Then "On no roster yet": ACTIVE operators of the shift (or no shift) on no roster and
  driving on none; marked here into `attendance_mark` (audited ATTENDANCE_MARK); placing them
  later carries the mark (`RosterDao.insertEntry`, after a clock-in which wins); a roster mark
  later updates an existing list mark. "Find a person" box filters the page. Local DB:
  `dev\migrate-local-2026-12-05.sql` (backup `aspiredb-2026-12-05-before-attendance-list.zip`).
  214 unit tests + Tomcat page check.
- **"Line won’t start now"** (owner, 2026-12-04): the "not running" button and texts now say the
  line has not started yet and that the TL must come back and set the roster when it starts;
  "The line runs after all" reads "Line started: set the roster" (`roster.notRunning*`,
  `roster.runsButton`). Same NOT_RUN behaviour. In message texts use ’ not ' (MessageFormat).
- **Roster marked "won’t start now"** (owner's design, 2026-12-04; NOT_RUN): one white card
  (`.paused-card`, own icon `clipboard-pause`): "Set the roster when the line starts", alarms off and
  confirmation paused, crew from the last day the line ran, and the button "Line started · Set
  roster" (`roster.runsButton`, action `runs`) on the right. **Paused = super light green**
  (owner, 2026-12-04): the card, the "Not running" tag (`badge paused`, pause icon; roster page and
  roster list) and the line's box on area pictures (`layout-spot ... paused`, green pause mark).
- **Home "Congratulations, no alerts"** (owner, 2026-12-04; `home.attOk*`, `.attention-ok`): HOME
  PAGE ONLY, instead of "Needs attention", when a TL/SV who runs at least one line on the running
  shift has no overdue roster, no empty spot and nobody absent (`HomeServlet` sets `attentionOk`).
- **After "Confirm roster"** (owner, 2026-12-04): back to the roster LIST (`/roster?date=&shift=`
  of that roster) with "Roster created / The X roster is confirmed." (`roster.confirmedList`;
  `RosterService.confirm` returns the line name). A refusal stays on the roster page.
- **Past shift with no roster** (owner, 2026-12-04; `RosterView.isShiftEnded`): the grey box reads
  "Roster was not made this day / Need to confirm if line ran." (`roster.notMade*`) instead of
  "Roster not started"; "Start roster" stays for those allowed.
- **Roster page layout** (owner, 2026-12-04): sections 40% / line picture 60%
  (`.roster-board.with-map` 2fr 3fr); a section's tags sit beside its add box at the bottom
  of the card (`.section-foot`; tags worked out at the top into `sectionTagsHtml`).
- **Whole-screen roster never stuck scrolled** (owner, 2026-12-03): after "Add all" / "Save
  places" the address ends in `#section-<id>`; jumping there used to scroll `.page` too.
  `js/roster-view.js` `unstick()` puts every container outside the section list back to the
  top (only on `fit-screen` with body overflow hidden), on load and on every jump.
- **Certify pop-up after "Add all"** (owner, 2026-11-30): the people just added who have
  NO certification on their section (none, or expired on the work date) get a pop-up,
  **non-critical sections only** (owner, 2026-12-03; uncertified people cannot be placed on
  critical ones at all). With one worker, Skip reads "Skip for now" and closes the
  pop-up (`roster.certifySkipOne`); with several, "Skip, next worker". (`<dialog>`, `js/cert-popup.js`; TL/SV only) with the **assessment form in place, one
  worker per page** and a pager (‹ 1 2 3 … 10 ›, "Worker 2 of 10", done ones ticked):
  Save assessment (POST `/certs/assess` with `from=popup`, back to the roster; a problem
  comes back with `#certify-<emp>-<section>` to reopen that worker), Skip (next worker),
  "Close, assess later" (POST `closeCertify`; Escape too). The list (session
  `rosterAddToCertify`) stays until closed or everyone has an assessment waiting. Their
  rows keep an "Assess" button (or "Assessment waiting for approval"). **Certifications
  are separate from rosters:** they belong to the person + section; removing or moving
  someone on a roster never touches them. `back` addresses: `BaseServlet.safeBack`
  (inside the app only).

## Coverage finder

- Pick section + date + shift → list of employees **qualified** on it (then L, marked
  "with supervision"), each with: present today or not, current assignment, level,
  expiry, last day worked on that section.
- Sort: present and on a non-critical section first, then most recently worked there.
- Plant dashboard: critical sections whose qualified headcount per shift (all active
  certs, regardless of today's attendance) is below `min_qualified`: single points of failure.
- **Built 2026-12-01** (`CoverageService`, `CoverageDao`; menu Daily roster): `/coverage?line=`
  (owner, 2026-12-02: a LINE picker only, main lines; NO date/shift boxes: always today and
  the shift running now (work date); every active section of the line + sublines as a
  collapsible block, opened = the asked `?section=` and critical sections with fewer
  qualified at work than the minimum; "Find cover" on every roster section and risk row
  opens `?section=`) lists U/O then L, not expired on the date,
  ACTIVE employees only. "At work" = PRESENT on a roster or clocked in. Order: at work and on
  no roster, at work on a non-critical section, at work on a critical section, not at work,
  already on this section; then last day worked there (confirmed rosters, present, 12 months),
  then days there. **Layout (owner's design, 2026-12-04; `fit-screen wide`, `js/coverage.js`,
  `jspf/coverage-people.jspf`):** header panel = Line list (sends itself) | date + shift |
  "Currently present" tick (`?present=1`: lists keep only people at work; counts unchanged;
  `CoverageService.forLine(..., presentOnly)`); left panel "Sections" ("n critical below
  minimum", one row per section: Critical tag, "n of min at work" / "n at work"; sublines
  under their line name); right panel = the chosen section (`?section=`, else the first
  critical one short, else the first; switching needs no reload): stations, "n qualified at
  work · Minimum m", "Qualified operators (n)" cards (name, level chip, At work / Not at work,
  where they are or "No roster assignment") each with "Qualification & experience" to open
  (level, expiry, shift, clock-in, last worked, days); "With supervision (n)" folded. No
  employee IDs. The roster's "Find cover" buttons were removed (owner, 2026-12-04); the risk
  list still links here. **Single points of failure filters** (owner, 2026-12-04; `RisksServlet`):
  Show (below the minimum = default / every critical section), "Below the minimum on" a shift
  (only with "below"), area, main line (sublines included; `Risk.mainLineId/areaId`), search
  (line, section or station); lists send themselves; sortable headings (line, section, minimum,
  each shift `s0`/`s1`..., no shift, "Short by" = worst gap, default worst first, ties by line +
  section); batches 10/20/50. `/coverage/risks`: every critical section, qualified count per shift
  (employee.shift_code; no-shift people in their own column), expiring within
  EXPIRY_WARNING_DAYS noted, worst gap first; "Show every critical section" toggle.

## ADP imports (scheduled CSV reports, no API)

Same pattern as the uniform app: two ways in, HR/ADMIN upload (in memory only) or an
optional drop folder (`aspire/adpImportDir`) checked every `IMPORT_POLL_MINUTES` (5).
Processed files deleted; FAILED files renamed `.failed`. Every run logged in `adp_import`
(RUNNING → OK / PARTIAL / FAILED) and `audit_log`. Bad rows skipped and reported.
Column names live only in the parser classes.

1. **Employees** (daily): Associate ID, Payroll Name ("Last, First"), Position Status,
   Hire Date, Home Department Description. Upsert by Associate ID. `Active` → ACTIVE,
   anything else → TERMINATED.
   **No SSN or birth date columns are read**; if present they are ignored, never stored.
   **Shift comes from the department** (owner, 2026-11-30; ADP has no shift column):
   `AM Assembly` = DAY, `PM Assembly` = NIGHT (ignoring case/spaces; constants in
   `AdpEmployeeParser`); every import sets it. Other departments: shift unchanged, set by
   ADMIN. Role is always set by ADMIN.
2. **Punches** (twice a day: the scheduled report is available by **06:40 and 18:40** at
   the latest, owner 2026-11-24; ADP API not used): Associate ID + punch date/time (clock-in). Stored in `clock_punch`,
   mapped to a work date + shift with the shift windows in `shift`
   (`start_time`, `PUNCH_EARLY_MINUTES` before to `PUNCH_LATE_MINUTES` after).
   After import, the roster check runs: assigned with a punch → PRESENT, without → ABSENT
   (TL can override; overrides are audited).
- If ADP cannot schedule the punch report, TLs mark attendance by hand; nothing else changes.
- **Built 2026-12-01 (Phase 5, part 1):** `/admin/punch-import` (ADMIN, menu Users), drop
  folder too (recognised by header). File = employee ID + clock-in time + optional date
  (owner: layout not final; accepted header names in `AdpPunchParser` lists only; no date =
  latest such time before the import; a date inside the time cell works). Window per shift =
  start - PUNCH_EARLY_MINUTES .. start + PUNCH_LATE_MINUTES; outside every window = skipped.
  `PunchImportService` -> `clock_punch` (re-import harmless) -> `PunchDao.applyToRosters` for
  each work date + shift in the file: rows with source NONE/PUNCH become PRESENT/PUNCH or
  ABSENT/PUNCH ("No clock-in"); MANUAL marks (the TL's) never change. `RosterDao.insertEntry`
  marks anyone placed later PRESENT/PUNCH if they clocked in. Roster shows "Clocked in 6:25 AM".
  GREY list (`jspf/clock-ins.jspf`, roster list + roster page): ACTIVE OPERATORs clocked in
  but on no roster that date + shift. Sample: `dev\sample-clock-ins.csv`. Deck note: clock-in
  data could also come from the ADP API (cost; management decides).

## Reports (read only)

- **Line training matrix:** employees (rows) × sections (columns), ILUO symbol per cell,
  expired/pending marked; filter by shift; bottom rows = qualified count vs `min_qualified`.
  Printable (A4/Letter landscape) with print date and printed-by.
- **Worker certification record:** all certs ever (level, dates, assessor, approver,
  voids with reasons), days worked per section. Printable for audits (IATF 16949 §7.2).
- **Expiring:** certs expiring within `EXPIRY_WARNING_DAYS` (30), by line.
- **Pending approvals** queue per SV.
- **Single points of failure:** see coverage finder dashboard.
- **Built 2026-12-02 (Phase 6; `ReportService`, `ReportDao`, `ReportsServlet`, menu "Reports",
  everyone signed in):** `/reports/matrix?line=&shift=` = the owner's "certification matrix per
  line": main line + sublines, columns = active sections (station names under each; line
  names above when there are sublines), rows = ACTIVE employees with an ACTIVE or PENDING
  certification there (shift filter includes no-shift people), cell = level of the ACTIVE cert
  (colour per level; expiring soon = orange edge; expired = struck through + "!"), "→U" = an
  assessment waiting; "Qualified on" per person; footer = qualified count (U/O, not expired) and
  minimum (critical only, red when below). Voided/rejected/superseded certs are history, not shown.
  Printed landscape (`@page matrix`). `/reports/expiring?line=` = ACTIVE certs expiring within
  EXPIRY_WARNING_DAYS or expired (not renewed), by main line, soonest first, "Renewal waiting"
  when a PENDING exists for the same person + section. Worker page and whole printed record
  (`?worker=`) end with **days worked per section, last 12 months** (`jspf/days-worked.jspf`;
  confirmed rosters, present, any slot). Pending approvals = the existing Approvals page.

## Plant structure

- `line` (with optional `parent_line_id` for sublines) → `section` → `station`.
  **Screens show lines by name only** (owner, 2026-11-24: code and name say the same
  thing); so line names must be unique plant-wide too (import refuses a name another
  line uses, ignoring case). Codes stay as the import key and in audit/import records.
  Line codes are unique plant-wide (sublines included); section codes are unique
  within their line, station codes within their section. Nothing is deleted, only `active_yn = 'N'`.
- **Critical is set per STATION** (`station.critical_yn`, ADMIN on the section screen):
  a section is critical when any of its ACTIVE stations is (owner, 2026-11-24; derived in
  SQL, no section column). `section.min_qualified` (per shift) is set by ADMIN; **default 3**
  (owner, 2026-12-01). The section page only SHOWS the minimum and active/inactive; one
  "Edit section" button opens a pop-up with both (`<dialog>`, `js/open-dialog.js`; minimal UI).
- **Kinds of work per station** (owner, 2026-12-01; `station.buffing_yn`, `welding_yn`,
  `taping_yn`, `descriptor`; ADMIN on the section screen: ONE form and ONE Save for all
  stations, with Critical, reason and Active per station, all or nothing;
  `StructureService.saveStations`, problems name the station): "Is buffing station?", "Is welding/
  inspecting station?", "Is taping/inspection/grinding station?" and a descriptor. Like
  critical, one ACTIVE station of a kind tags the whole section (`SectionRow.isWelding`...,
  `jspf/section-tags.jspf`), shown on the line page, section page and roster.
- **"Is there CO2 weld inspection?"** (owner, 2026-12-01; `station.co2_yn`): a fourth kind of
  work, tags the section "CO2 weld inspection" and also makes the station critical.
- **Buffing, welding/inspecting, taping/inspection/grinding and CO2 weld inspection stations
  are always critical** (owner, 2026-12-01; `saveStation` forces it, DB check
  `ck_station_buff_weld_critical`; on screen Critical is ticked and greyed out,
  `js/station-form.js`). Any OTHER critical station needs a reason
  (`station.critical_reason`, `structure.criticalReasonRequired`), shown as "Critical: …".
- **Critical is shown ORANGE with a gear + red "!" mark** (owner, 2026-12-03; `img/critical.svg`,
  drawn for ASPIRE): badge class `badge critical` (icon added by CSS), `.critical-mark` span,
  orange station boxes on layout pictures (icon before the name). Red stays for alarms only:
  the roster's "Critical: needs N" tag turns red (`critical short`) while the section is short.
- **Section and station codes are not shown on screens** (owner, 2026-12-01): import keys
  and audit records only.
- **Adding and renaming on screen** (owner, 2026-12-02; ADMIN): line page "Add section"
  (pop-up, name) -> `StructureService.createSection`, code made up "SEC-1", "SEC-2"... (first
  free on the line), then opens the new section; section page "Add station" -> `createStation`,
  code "ST-1"... Names unique within the line / section (ignoring case), at most 100
  characters. Section name in "Edit section"; each station's name in the one-Save stations
  form (`StationEdit.name`). Audited SECTION_ADD / STATION_ADD; renames in SECTION_UPDATE /
  STATION_UPDATE. Nothing is deleted: "delete" = make inactive. A later structure import
  only matches these by code (made-up codes will not be in the plant CSV).
- **"+ Add line" and layout report** (owner, 2026-12-05): the structure screen's "Structure
  import" button is replaced by **"+ Add line"** (import stays in the menu): pop-up with name,
  "Line above (for a subline)" (blank = main line), area, models + part type (main lines only,
  `js/add-line.js` hides them for a subline) -> `StructureService.createLine` (name unique
  plant-wide, code made up "LINE-1"..., audited LINE_ADD), then opens the new line's page.
  **"Print layouts"** (structure screen, same filters and order) and **"Print layout"** (line
  page, `?line=`) -> `/admin/structure/layouts` (`LayoutPrintServlet`, `admin/layout-print.jsp`,
  ADMIN): one landscape page per ACTIVE line (sublines too; "context" rows skipped): line name,
  parent, area, model, part type, "Same as" when shared, the picture with station boxes
  (critical orange; legend and cards not printed), then a table of the line's own sections
  (Critical / Optional tags) and their stations (critical marked; "not on the picture" when it
  has no box). Lines with no picture get "No layout picture" and still the table. Printed date +
  printed by; browser print / save as PDF. 215 unit tests + Tomcat page check.
- **One person per section on a roster** (owner, 2026-12-03; `section.max_people` 1 or 2,
  default 1, DB check `ck_section_maxp`): a few sections take a second person: quiet
  "+ Add second person" link on the section page (ADMIN; "Remove second person" undoes it;
  `StructureService.setSectionMaxPeople`, audited SECTION_UPDATE "people at a time a -> b";
  people already on rosters stay). Roster: once a section has its people the add box is
  replaced by "has its person" (`RosterSection.isFull`); add / change / rotate / crew places
  are refused when full (`RosterService.requireRoom`, `roster.sectionFull`/`sectionFullTwo`).
  People marked absent free the place; "attendance pending" people hold it. Adding next to
  an overtime stayer places the new person for the free part of the shift (`freeStretch`).
  Local DB: `dev\migrate-local-2026-12-03e.sql` (backup `aspiredb-2026-12-03-before-max-people.zip`).
  193 unit tests + Tomcat page check.
- **Optional sections** (owner, 2026-12-04; `section.optional_yn`, DB check `ck_section_optional`):
  ADMIN ticks "Optional section" in the Edit section pop-up; grey "Optional" tag. On a roster an
  empty optional section raises no alarm: no red "Empty", not counted in empty spots, does not
  block Confirm roster (`RosterService.shortages` skips it); someone placed there = checked as
  usual. A critical section cannot be optional, and a station of an optional section cannot be
  made critical (`structure.optionalCritical` / `optionalNoCritical`). Green line dot ignores
  empty optional cards (`data-optional-empty`). Local DB: `dev\migrate-local-2026-12-04d.sql`
  (backup `aspiredb-2026-12-04-before-optional-sections.zip`). 213 unit tests + Tomcat page check.
- **Deactivated stations hidden** on the section page until "Show deactivated stations (n)"
  (`js/toggle-inactive.js`, table class `hide-inactive`; hidden rows are still saved as they are).
- **"Edit line" models** (owner, 2026-12-02): tick from every model in use (`allModels`) plus
  "Add a new model" box at the end (servlet joins them "A / B" for `editLine`).
- **Layout pictures** (owner, 2026-12-01; `LayoutService`, `LayoutDao`, tables `layout_image`,
  `layout_spot`): each line or subline can have ONE picture of its stations
  (`layout_image.line_id`), and each **area** ONE picture of its building with a box per
  line (`layout_image.area_id`; replaced the single plant map). Areas in one building (Main #1
  and Main #2) share: `area.layout_from_area_id` = "Same as" the area that has the picture;
  the lines of both are marked on that picture; no chains, an area with its own picture
  cannot share. On an area picture, for a TL/SV only THEIR lines are lit (owner, 2026-12-04;
  `areaLayouts(myLines)`, a subline led lights its main line), for ADMIN/QUALITY the area's
  lines are lit and the other area's greyed
  (`LayoutSpot.dim`). Shown on the roster list (one per
  area, mine first); NOT on the home page any more (owner, 2026-12-03: too busy). ADMIN edits from the
  Areas screen (Layout column, "Edit layout" -> `/admin/area-map?area=`). The structure list
  has a Layout column (line picture uploaded, "Same as X", or not).
  **Lines share pictures too** (owner, 2026-12-02; `line.layout_from_line_id`,
  `LayoutService.setLineLayoutFrom`, "Picture: Same as" on the line page of a line with no
  picture of its own; choices = active lines with their own picture, `pictureSources`). The
  sharing line's stations are marked on the other line's page (editor lists every line using
  the picture, "Line: Section"); its own page shows the picture read only, its stations lit,
  the rest greyed. Same rules as areas: no chains, no upload while sharing, a source cannot
  share. Roster: a picture used by several lines of the family is shown once (first line),
  all family lines lit, other lines' stations greyed (no "who is on it"). Audited
  LAYOUT_IMAGE (entity LINE). Local DB: `dev\migrate-local-2026-12-02.sql` (backup
  `aspiredb-2026-12-02-before-line-layout-share.zip`). A sharing line draws its OWN
  stations on its own page (boxes saved on the shared picture, `pictureLineOf`; the other
  lines' boxes greyed and not movable from there, `onlyOwnStations`).
- **Autoloader symbols** (owner, 2026-12-02; for information only; table `layout_marker`,
  `model.LayoutMarker`, `LayoutService.addMarker/removeMarker`, `js/layout-marker.js`,
  `jspf/autoloader-symbol.jspf`): pallets go in and out at the SAME place, so ONE symbol
  (kind AUTOLOADER): a black IN arrow and OUT arrow pointing opposite ways (pure CSS shapes).
  On line pictures, "Add autoloader", DRAG A RECTANGLE over it (owner: rectangle only, no
  shape; x/y/w/h like a station box, `box()` checks), pick which way the IN arrow points
  (right/left/up/down, buttons show the symbol), "Save symbol"; drawn as a black-edged
  rectangle with the arrows centred inside (`.layout-autoloader`); several per line, listed
  under "Autoloaders" with Remove (move = remove + add). Belong to the picture (a sharing line sees and adds
  them too; removed with the picture). Shown wherever the line picture is (roster too), not
  tappable. Audited LAYOUT_MARKER. Local DB: `dev\migrate-local-2026-12-02b.sql` then
  `-02c.sql`, `-02d.sql` (backup `aspiredb-2026-12-02-before-autoloaders.zip`).
  PNG/JPEG, at most 5 MB, checked by the file's content (`ImageIO`,
  JDK); stored as BLOB; served at `/layout/image?id=&v=` to anyone signed in. ADMIN edits on
  the line page (`#layout`) and the area page: "Mark"/"Move", then
  drag a box (percent of the picture), "Save box" (`js/layout-map.js`, `jspf/layout-editor.jspf`).
  **Shapes** (owner, 2026-12-01, for L-shaped lines): the editor has Rectangle / Shape; Shape =
  tap each corner (3-40), "Finish shape" or tap the first corner, "Undo corner". While drawing: numbered corner dots
  (HTML, fixed size), corner 1 big and yellow, pulsing once it can close; tapping within 24 px
  of it closes; a dashed line follows the mouse to the next corner. Guide lines (owner, 2026-12-01): within
  12 px of a placed corner's vertical/horizontal line the point is pulled onto it (last corner
  first) and a pink dashed guide crosses the picture; taps snap the same way.
  `layout_spot.points` = "x,y x,y ..." (percent of the picture; NULL = rectangle), x/y/w/h =
  its outer box (worked out by the server, `LayoutService.polygon`/`outerBox`). Drawn as an
  SVG polygon inside the outer box (`LayoutSpot.getShapePoints`); only the shape is tappable.
  One box per station (or line) is kept by the service (no UNIQUE: Oracle treats
  (picture, empty) twice as a duplicate). Replacing a picture keeps the boxes. Audited
  LAYOUT_IMAGE / LAYOUT_SPOT. Shown (`jspf/layout-map.jspf`) on the **daily roster**, which
  is split by line (owner, 2026-12-01): main line's sections, then each subline's, each part
  headed by the line name and that line's picture (skipped if none; `layoutOf` map); section
  chips light up their stations on hover/tap; a station's card = details + who is on its
  section ("Show on layout" removed 2026-12-03, owner: deprecated). Pictures are centred; line pictures at most 1100x640 px;
  boxes fairly solid; every box always shows its name on top: station name ("S101") on
  line pictures, line name on area pictures). Roster list (owner, 2026-12-01): area pictures shown open;
  pointing at (or tapping) a line shows a card with its roster status, the same badges as
  the table (`jspf/roster-status.jspf`; every main line, `overview(..., allLines)`), people
  count and "Open roster" (not on greyed-out lines: status only); the card stays while the mouse moves onto it. Corner mark on each
  line box: green tick = roster confirmed (the whole box green too), yellow alert = not yet
  (owner, 2026-12-04: yellow, not red, to keep red rare). (Until 2026-12-03 the home page pictures did the
  same (owner, 2026-12-01) for the running shift if the person works it, else their first
  led shift today ("Roster status: Day shift, date" above the pictures).
- **Shifts** (confirmed 2026-11-24): Day 06:30-18:30, Night 18:30-06:30.
- Loaded with a **structure CSV import** (line code, line name, parent line code,
  section code, section name, station code, station name, model, part type); upsert by
  codes; rows missing from the file are NOT deactivated automatically (ADMIN does that on screen).
- **Model and Part type** (owner, 2026-11-24): `line_model` (several models per line,
  written "MQ4a / MVa" in the CSV and on screen) and `line.part_type` (main lines only).
  Both are set on **main lines only**; sublines always show their main line's values and
  cannot be changed (line screen read-only; import ignores them with a note).
  Optional CSV columns: absent = unchanged, present = replaced;
  rows of one line must agree (blank cells are fine). ADMIN can also edit both on the
  line screen: it only SHOWS model, part type and status; one "Edit line" button opens a
  pop-up with them and active (`StructureService.editLine`; sublines: active only).
  The structure list also filters by **area** (owner, 2026-12-01; a subline left blank
  follows its line; "No area" choice) and shows an Area column. Structure screen filters by model and part type (choices = values in use;
  part types from main lines only) and sorts by line name, model or part type, A-Z or
  Z-A, sublines sorted within their line. Line screen lists each section's active
  station names, comma-separated, sorted by name.
- **Local dev seed:** `dev\setup-local.ps1` loads `aspire-structure-corrected.csv` (project
  root; `-StructureCsv` for another file) every time it builds the database, through the
  normal import (`util.ImportStructureFile`). A test checks that file imports with no problems.

## Still open (do not invent answers; leave configurable)

- Which stations are critical and `min_qualified` per section (ADMIN sets them on screen).
- Migration of the existing training matrix (Excel/paper?) as initial certs.
- Exact Java/Tomcat/database versions; schema approval; deployment process.

Settled 2026-12-03 (owner): an SV may approve an assessment they recorded (`ALLOW_SELF_APPROVAL` = Y).
Settled 2026-11-30 (owner): lunch Day 10:30-11:15, Night 22:30-23:15.
Settled 2026-11-24 (owner): shift times; punch report by 06:40 / 18:40; assessments per
section (no station checks); critical per station; probation `NEW_EMPLOYEE_DAYS` = 90.
**Settings screen** (`/admin/settings`, `SettingsService`): ADMIN edits app_setting values,
each checked (range or Y/N), audited `SETTING_UPDATE`; names/help in 3 languages
(`setting.<KEY>`, `.help`).

## Build phases

0. **Skeleton:** Maven WAR project, `web.xml`, H2 setup that runs the db scripts,
   a `/health` page, JUnit tests running.
1. **Structure + sign-in:** structure CSV import, line/section/station screens
   (critical flag, min qualified), user roles and `leader_line`, sign-in with cooldown.
2. **ADP employee import.**
3. **Certifications:** assess, approve/reject, supersede, void, expiry; `CertificationService` with tests (one ACTIVE, one PENDING, guarded updates, line scope).
4. **Daily roster:** pre-fill, edit, confirm, flags.
5. **Punch import + coverage finder** and single-point-of-failure dashboard.
6. **Reports:** line matrix, worker record (print), expiring, pending approvals.

Phases 7-10 (owner, 2026-12-03: the "later" ideas, in this order). Each starts by asking
the owner the open questions listed under it. **Phases 7, 8, 9 and 10 done 2026-12-03.**

7. **Lines not running and shared crews** (owner idea 2026-12-01; **shared crews removed
   2026-12-04**, see "Shared crews REMOVED" under Daily roster: the notes below are history). The roster assumes every
   active line runs all shift with its own crew, which raises false late / empty alarms.
   - A "this line will not run" mark per line + work date + shift: skipped by the late,
     empty-spot and critical checks and not expected to be confirmed (like a stopped break).
   - Shared or half crews: NQ5a QTR runs LH half the shift and RH the other half; the MVa
     Dash crew runs MVa Dash about 4 h, then Cva S.OTR, then Cva QTR. Build on time slots
     (`slot_start`/`slot_end`): a stretch where the crew is elsewhere is not checked.
   - **Decided (owner, 2026-12-03):**
     - "Not running" is set per roster (work date + shift) by the TL/SV of the line or
       ADMIN, ahead or on the day; audited. People already placed are taken off for that day
       only: the roster is skipped, and the next roster copies from the last one that ran.
     - **Shared crews = bundles, set by ADMIN** on the line page ("Crew shared with"; stays
       until undone): the bundled main lines (with their sublines) have ONE roster listing
       all their sections. The crew starts somewhere and is moved with "Move crew"; the TL
       confirms the placements. No running hours.
     - Checks in a bundle: a line with nobody on it at a time is idle then (not flagged);
       while anyone is on a line, its empty sections are flagged as usual; at every moment
       at least one line of the bundle must be staffed.
     - Any TL/SV of any line in the bundle may place people on any of its sections.
   - **Built 2026-12-03** (184 unit tests + Tomcat page check):
     - Not running: roster_day status `NOT_RUN` (`RosterService.markNotRunning`,
       `runsAfterAll`; buttons in `jspf/roster-running.jspf`; audited ROSTER_NOT_RUNNING /
       ROSTER_RUNS). Not started -> created as NOT_RUN; a draft -> everyone off; confirmed ->
       refused; dates before yesterday refused. Never late, no checks, no edits
       (`roster.isNotRunning`), never copied (only CONFIRMED rosters are); "The line runs after
       all" = DRAFT again, crew copied from the last confirmed roster (`copyCrew`). Grey pause
       mark on area pictures, "Not running" badge.
     - Shared crews: `line.crew_with_line_id` (main lines only; `StructureService.setCrewWith`,
       "Crew" on the line page, audited LINE_CREW; no chains). The line's own rosters WITH
       PEOPLE (owner, 2026-12-03: "I shouldn't have to clear yesterday's"): shifts that ended
       are kept (the record); the shift running now, draft OR confirmed (owner, 2026-12-03:
       Iraima was hidden on Cva S/OTR's own confirmed roster, "already on a roster"), has its
       people MOVED to the shared roster (`RosterService.mergeInto`, `RosterDao.moveEntries`,
       shared roster created as a draft if needed; audited ROSTER_MERGE); drafts of shifts not
       started yet are emptied (named in the audit). Leftovers (own roster of a line on the
       roster with people for that date + shift) are shown in red on the shared roster
       (`RosterView.ownRosters`, `roster.ownRosterLeft`) with "Bring them into this roster"
       (action `mergeOwn`, `mergeOwnRosters`); adding such a person says so
       (`roster.onOwnRoster`). In `RosterService`:
       `rosterLineId` (a member opens/starts the lead's roster), `bundle` (lead first, then
       members by name), `rosterLines` (+ sublines) replace `family` for scope, sections,
       copying; `mayChangeSection` = bundle rule. Idle rule in `gaps(..., unit)` and
       `idle()` -> `SectionList.idle`, `RosterView.idleTimes`, `roster.crewIdle` on confirm.
       Roster list: member lines have no row of their own (`OverviewRow.isBundled`), the lead
       row says "Same roster: ..."; area pictures show the lead's status on member lines;
       auto-start skips members; layouts of every bundled line (`familyLayouts(List)`).
       Local DB: `dev\migrate-local-2026-12-03b.sql` (backup `aspiredb-2026-12-03-before-phase7.zip`).
     - **Move crew** (owner, 2026-12-03: nobody knows which line starts first; worst case
       B -> A -> B -> A; the crew mostly moves together, each person usually to the same
       section; recorded as it happens; 185 unit tests + Tomcat page check): on a shared
       roster, "Move crew to <line>" per bundled line (`/roster/crew?roster=&to=&at=`,
       `CrewServlet`, `roster/crew.jsp`). Time box (default now if it is the running shift,
       else the shift start). Lists everyone (REGULAR, slot covering the time) on the OTHER
       lines' sections the user may change, ticked; section suggested = where they worked on
       the target line most recently (confirmed rosters, 12 months, `dao.experience`), else
       the first section nobody else is suggested for. Save (`RosterService.moveCrew`, all
       or nothing): at the slot's own start the slot just changes section; otherwise the slot
       ends at the time and a new ROTATION slot runs to the old slot's end (attendance kept).
       Audited only on a confirmed roster (ROSTER_EDIT, like Rotate).
     - **Confirm the starting crew first, then that crew is the pool** (owner, 2026-12-03;
       up to 4-5 lines per shared roster): before confirming, the buttons are "Start on
       <line>" (same page, always at the shift start, no time box; `CrewMove.isStarting`;
       any other time -> `crew.confirmFirst`). After confirming (`RosterView.isPoolLocked`)
       they are "Move crew to <line>", and nobody new joins: `add` and a Rotate replacement
       who is not on the roster are refused (`crew.poolLocked`); the add boxes and "Add all"
       are hidden. Lunch COVER from other lines is not affected. The order of the lines is
       not planned (owner: only sections; the TL moves the crew when it happens).
     - **One tab per line** (owner, 2026-12-03: on one page a person picked for one line could
       not be picked for the other, "one big roster with 12 open slots"): table
       `roster_crew_plan` (roster + main line + person -> section; one place per person per
       line; `model.CrewPlan`). `/roster/line?...&tab=<main line>`; no tab = the line the crew
       is on now (most people placed at "now" on that shift, else the first line;
       `RosterView.runningLineId/tabLineId/isTabRunning`). Only the tab's sections are shown
       (`RosterSection.unitLineId`); alert links jump to the right tab. The tab the crew is on
       = real placements (add boxes as before). Every other tab = "Placed here when the crew
       is on this line": crew-only boxes (`plan_<section>`, one form `roster-plan-form`,
       "Save places", `RosterService.plan`, list `/roster/people?roster=&crew=<line>` =
       `findCrew`: placed on that line or not in the crew = greyed), "Take off" (`unplan`),
       and **"Move crew to <line>"** (time, default now) / before confirming **"Start on
       <line>"** = `switchCrew`: everyone on the other lines at that time goes to their place
       there in one tap; no place there = stays (named in the message); "Check people and
       sections first" opens the Move crew page (suggests the tab's places first). Places
       are kept by: adding someone (their place on that line), every move (the line they go
       to AND the line they leave), copying the next day's roster (places of the people
       copied). Removed from the roster = their places go too. Audited on a confirmed roster.
       Local DB: `dev\migrate-local-2026-12-03c.sql` (backup
       `aspiredb-2026-12-03-before-crew-tabs.zip`).
8. **Overtime planning and stay-over alarm** (owner 2026-11-30; same rules day->night and
   night->day). Overtime = staying exactly 4 h into the other shift, from its start to its
   lunch (day people 18:30-22:30 on nights, night people 06:30-10:30 on days); they leave
   when lunch starts.
   - Planned before the shift ends by ADMIN and/or the ending shift's SV: where overtime is
     needed (whole family, main line only, or some sublines) and who stays. **Only current
     qualified (U/O) people on those sections.**
   - Nobody certified can stay: alarm, and ASPIRE suggests certified people of the next
     shift to swap in (like the cover planner); **a swap is confirmed by the next shift's SV**.
   - Stayers are placed on the next shift's roster for 0-240 min (they can be picked in its
     add box although they belong to the other shift).
   - Reminder 1 h before they leave (9:30 pm / 9:30 am); alarm when they leave (10:30 pm /
     10:30 am) until someone else is placed on that section from then. Both shown at the
     section on the roster AND on the home page, for the TL and the SV of that line + shift.
   - **Decided (owner, 2026-12-03):** on a swap, the ending-shift person who would have
     stayed takes the swapped person's section for the 4 hours (offered only if certified
     there; otherwise the next shift's TL fills it). Auto-refresh only around the alarms
     (every minute from 1 h before the stayers leave until their sections are filled, never
     while someone is typing or a menu/pop-up is open). Changes after the ending shift ends:
     ADMIN or the next shift's SV; every change audited.
   - **Built 2026-12-03** (191 unit tests + Tomcat page check; `OvertimeService`, `OvertimeDao`,
     `OvertimeServlet`, `roster/overtime.jsp`, tables `overtime_need`, `overtime_swap`,
     `roster_assignment.source` OVERTIME / SWAP): "Plan overtime" in the Roster actions menu of
     the ENDING roster -> `/roster/overtime?roster=`. Window = next shift start to its LUNCH =
     its longest break (short 10-minute breaks are not it; none = 240 min). Tick the sections
     (per line / all; `js/check-all.js`), then "Who stays" per section = people on any roster
     of the ending shift, not marked absent, ACTIVE, U/O not expired on the next shift's date,
     not already on a next-shift roster then (same roster first). A stayer = slot 0..lunch on
     the next shift's roster (started if needed; refused if NOT_RUN), PRESENT, source OVERTIME.
     Who plans: SV/ADMIN only (`canPlan`): the ending shift's SV until it ends, then the next
     shift's, until the stayers leave (then read only, `overtime.over`). Nobody certified:
     red alarm + up to 5 next-shift people (`employee.shift_code`) certified there, free ones
     first, then those starting on another section of THIS roster (people on another line's
     roster are left out), each with the ending-shift people certified on their place;
     "Propose swap" -> PROPOSED; next shift's SV/ADMIN Confirm (P's start slot trimmed to start
     at lunch, P on the section 0..lunch source SWAP, the stayer on P's place 0..lunch OVERTIME;
     checked again, `overtime.swapChanged`) or Refuse; the proposer may Withdraw. Audited
     OVERTIME_NEED, OVERTIME_STAY, OVERTIME_SWAP. Alarms (`rosterFlags`, `homeFlags`): on the
     receiving roster while its shift runs: yellow REMINDER from 1 h before a stayer (or a
     swapped person) leaves, red ALARM from then, both until someone else (not marked absent)
     is placed on that section at that time; also "Overtime needed: nobody stays" / "swap
     waiting" until lunch. Shown in an overtime strip + per section + "Overtime until" on the
     person, and on the home page of the line's TL/SV of that shift; `js/auto-refresh.js`
     (every 60 s) only while a reminder/alarm is on. `copyCrew` never copies OVERTIME slots and
     prefers a person's non-SWAP slot. Local DB: `dev\migrate-local-2026-12-03d.sql` (backup
     `aspiredb-2026-12-03-before-overtime.zip`).
9. **TL/SV due-diligence tracking** (owner idea 2026-12-01): what each TL and SV records on
   manpower, per leader: rosters confirmed on time / late / never, absences marked by hand,
   empty spots or uncertified people left on critical sections, edits after confirmation,
   open questionnaires, assessments recorded and approved. Data mostly exists (`audit_log`
   incl. LATE confirmations, ROSTER_EDIT, ROSTER_CLEAR; `roster_day.created_by` blank =
   ASPIRE; `shift_evaluation`). Ask: which measures matter, who may see it (ADMIN only, or
   an SV for their TLs), over what period.
   - **Decided (owner, 2026-12-03):** all four groups of measures (rosters on time / late /
     never; gaps left; edits and manual marks; training work). ADMIN sees everyone, an SV
     themselves + the TLs leading a line + shift in their scope (`CurrentUser.sharesScope`),
     a TL only themselves; QUALITY/operators no. Period = from/to work dates, default last 30
     days (quick: last 30 days, this week, last week, this month), at most 92. Table + drill-down.
   - **Built 2026-12-03** (195 unit tests + Tomcat page check; `DiligenceService`,
     `DiligenceDao`, `DiligenceServlet`, `reports/diligence.jsp`, `reports/diligence-person.jsp`,
     menu Reports > "Due diligence", TL/SV/ADMIN only): `/reports/diligence?from=&to=` = one
     row per ACTIVE TL/SV (SVs first), red cells for late, not confirmed, empty spots,
     not-qualified-on-critical, open questionnaires; name -> `/reports/diligence/person?id=`
     = the lists behind each number with links (roster, questionnaire, certification). Printable.
     Rules: a roster counts against the TLs/SVs who manage its lines on that shift TODAY
     (assignments keep no history; said on screen); only date + shifts the plant WORKED (a
     roster confirmed or a clock-in) and past the confirm deadline; NOT_RUN skipped; members
     of a shared crew count on the lead's roster. On time = confirmed_at <= deadline. Gaps
     and open questionnaires only once the shift ended, per section to the TL/SV leading
     its line (`RosterService.check` = the roster screen's own checks): empty at some time,
     a present person not U/O on a critical section, a shared crew idle. Edits = ROSTER_EDIT
     by actor (punch overrides = "(overrides punch)"); marked absent = ABSENT/MANUAL rows,
     `updated_by`; assessments recorded (assessed_by), signed as TL (signature owner),
     approved/rejected (decided_by) with average days assessment -> approval.
     **Filters** (owner, 2026-12-03; `DiligenceService.Filter`, `?role=SV|TL&sv=&tl=`): Show
     (supervisors and team leaders / supervisors only / team leaders only), Supervisor (that SV
     AND the TLs leading a line + shift in their scope, `sharesScope`), Team leader (that TL).
     Choices = only people the viewer may see (`Report.supervisors/teamLeaders`); a list with
     one choice is hidden; the filter used is printed under the period.
10. **Worker versatility ranking** (owner idea 2026-11-30): rank workers by how many
    sections they are current qualified on (U/O), with L ("with supervision") shown apart.
    - **Decided (owner, 2026-12-03):** plant-wide with filters shift, area, line (main line +
      sublines) and name/ID search; O counts more than U; everyone signed in; columns
      qualified (U/O), of them O, L, I, expiring soon; operators only. Changed (owner,
      2026-12-03): one column per level, "Independent (U)", "Can train other workers (O)",
      "Works with supervision (L)", "In training (I)", each with what it counts under its
      heading (`versatility.counts`); no "Qualified (U/O)" column. Then (owner, 2026-12-03):
      order O, U, L, I; L counts 0.5 and I 0.25 (ADMIN settings `VERSATILITY_L_PERCENT` 50 and
      `VERSATILITY_I_PERCENT` 25, range 0-100; score = U + (O x o% + L x l% + I x i%) / 100;
      `dev\migrate-local-2026-12-03g.sql`, backup `aspiredb-2026-12-03-before-versatility-weights.zip`);
      each heading shows the level as its ILUO SHAPE (owner's picture: I bar, L, U open box, O closed
      box; `WEB-INF/tags/iluo.tag` = `<ic:iluo level="O"/>`, SVG, no font file).
      Sortable headings (owner, 2026-12-03: "sort by score"; `VersatilityServlet.SORT_KEYS`): rank
      (default), ID, name, score, O, U, L, I, expiring; ranks stay those of the ranking; ties keep
      the ranking order (stable sort).
    - **Built 2026-12-03** (196 unit tests + Tomcat page check; `VersatilityService`,
      `VersatilityDao`, `VersatilityServlet`, `reports/versatility.jsp`, menu Reports >
      "Versatility ranking", next to the training matrix): `/reports/versatility?shift=&line=
      &area=&q=` in batches (10/20/50). Score = U + O x `VERSATILITY_O_PERCENT`/100 (new ADMIN
      setting, seeded 150, range 100-400; `dev\migrate-local-2026-12-03f.sql`, backup
      `aspiredb-2026-12-03-before-versatility.zip`). ACTIVE certs, not expired on today, active
      sections of active lines; ties: more O, then more L, then name; same score + O = same
      rank. Shift filter includes no-shift people. Plant-wide lists every ACTIVE operator
      (0 = "Needs training"); with a line/area only people with a cert there. The search only
      narrows the list (ranks kept). Area = `LineLeaders.area` (subline follows its line).
Finish each phase with passing tests before starting the next. Pilot on 2-3 lines
after phase 4.

**Status:** phases 0, 1 and 2 done (2026-11-20; 75 unit tests + Tomcat smoke tests).
**Phase 3 (certifications) done 2026-11-24**; 105 unit tests + Tomcat smoke test.
**Phase 4 (daily roster) done 2026-11-24**; 113 unit tests + Tomcat smoke test. Next: pilot
on 2-3 lines, then Phase 5 (punch import, GREY flag, coverage finder).
Rotations (time slots), lunch cover planner, shift break windows, sections-only rosters
added 2026-11-24; 124 unit tests + Tomcat smoke test.
End-of-shift questionnaires for new employees added 2026-11-24; 128 unit tests +
Tomcat smoke test (3 languages).
Management matrix (sublines can have their own TL) added 2026-11-24; 131 unit tests +
Tomcat smoke test.
Owner decisions applied (per-section assessments, critical stations, shifts, probation),
settings screen and IT README added 2026-11-24; 134 unit tests + Tomcat smoke test.
Names in English letters on English/Spanish screens added 2026-11-30; 139 unit tests.
Areas (SV scope from areas, not from TLs) added 2026-11-30; 143 unit tests. Dev seed adds
night SV 9022.
Shift from the ADP department, Users filters (department, role), grouped top menu added
2026-11-30; 145 unit tests + Tomcat smoke test.
Time bar + dev time slider, roster confirmation deadline (30 min), ratings on every
assessment added 2026-11-30; 149 unit tests + Tomcat smoke test. Local DB updated in
place with `dev\migrate-local-2026-11-30.sql` (backup first:
`~/aspire-dev/backups/aspiredb-2026-11-30-before-ratings.zip`, H2 `BACKUP TO`).
Empty-spot / absent alerts and the certify pop-up after Add all added 2026-11-30;
151 unit tests + Tomcat smoke test. Absent-unless-marked-present, assessments inside the
pop-up (one worker per page, pager), AM/PM times, hire date on the Users list added
2026-11-30; 152 unit tests + Tomcat smoke test. Rosters start by themselves at each
shift start, no confirming with an empty section (2026-12-01); 153 unit tests + Tomcat
smoke test. Local DB: `dev\migrate-local-2026-11-30b.sql` (backup
`~/aspire-dev/backups/aspiredb-2026-12-01-before-auto-start.zip`).
Station kinds + descriptor, section tags, min qualified 3, no codes on screens
(2026-12-01); 156 unit tests + Tomcat smoke test. Local DB: `dev\migrate-local-2026-12-01.sql`
(run with MODE=Oracle in the URL; backup `aspiredb-2026-12-01-before-station-kinds.zip`).
Kinds of work force critical, reason for other critical stations (2026-12-01); 157 unit
tests + Tomcat smoke test. Local DB: `dev\migrate-local-2026-12-01b.sql` (backup
`aspiredb-2026-12-01-before-critical-rule.zip`). CO2 weld inspection kind: 
`dev\migrate-local-2026-12-01c.sql` (backup `aspiredb-2026-12-01-before-co2.zip`).
Layout pictures (line layouts, plant map) added 2026-12-01; 165 unit tests + Tomcat smoke
test. Local DB: `dev\migrate-local-2026-12-01d.sql` (backup `aspiredb-2026-12-01-before-layouts.zip`).
Area pictures (replace the plant map; shared between areas) + Layout column (2026-12-01);
165 unit tests. Local DB: `dev\migrate-local-2026-12-01e.sql` (backup
`aspiredb-2026-12-01-before-area-layouts.zip`). Shapes (polygons) for layout boxes: 166 unit
tests; `dev\migrate-local-2026-12-01f.sql` (backup `aspiredb-2026-12-01-before-polygons.zip`).
**Pilot (owner, 2026-11-30):** day AND night shift on the MQ4a/MX5a DASH No. 1 family =
one roster per shift: DASH No. 1 + sublines DASH CROSS, MQ4a FRT PILLAR, MX5a FRT PILLAR,
MQ4a COWL and MX5a COWL. MX5a COWL feeds both DASH No. 1 and No. 2; owner chose to place
it under DASH No. 1 (CSV parent changed from MX5A-DASH-NO-2; a line has one parent only).
Phase 5 part 1 (clock-in import, attendance from clock-ins, GREY list) done 2026-12-01; 172
unit tests + Tomcat page check. TL + SV signatures, bundles, printable certification record
(2026-12-01); 174 unit tests. Local DB: `dev\migrate-local-2026-12-01g.sql` (backup
`aspiredb-2026-12-01-before-signatures.zip`).
**Phase 5 done 2026-12-01** (part 2: coverage finder + single points of failure); 176 unit
tests + Tomcat page check. Next: Phase 6 (reports: line training matrix, worker record with
days worked, expiring, pending approvals). Next: part 2 (coverage finder, single-points-of-failure dashboard).
**Phase 6 done 2026-12-02** (reports: training matrix, expiring, days worked on the worker
record); 182 unit tests + Tomcat page check. All 6 phases built; next: owner review of the MVP.
**No pilot for now** (owner, 2026-12-01): ASPIRE is not shown to anyone until the MVP is
finalized; keep building locally (Phase 5, Phase 6, then pilot). A presentation deck will
follow; its Phase 5 slide shows 2 options for clock-in data (manual ATD report vs ADP API). Dev seed: operators 9005, 9010-9019 (some hired Sep-Nov 2026 = "new"),
TLs 9003 + 9020 (day), 9021 (night), all reporting to SV 9002.
- After any change to `db/01_schema_and_seed.sql`, rebuild the local database
  (`dev\setup-local.ps1 -ResetDatabase`, deletes local test data: ask the owner first);
  until then the running app fails with errors such as "Missing app_setting ...".

### Phase 4 decisions (daily roster; made while building, change here if management disagrees)

- **One roster per MAIN line** (owner, 2026-11-24): it lists the sections of the line and
  all its sublines. `roster_day.line_id` is always a main line. Exception (Phase 7): main
  lines sharing a crew have ONE roster under the line they share with, listing all of them.
- Edit/confirm: ADMIN, or a TL/SV with `CurrentUser.leads(mainLine, shift)`. Everyone
  signed in may look (read only). Nothing changes on a GET: "Start roster" is a button.
- Pre-fill copies the last CONFIRMED roster of that line + shift before the date; drafts
  are never copied. Each person once, whole shift, on the section where they started that
  day (rotations and cover are not copied). Skipped: employees no longer ACTIVE, sections
  no longer active (or not in the line any more), people already busy that date + shift.
- Add a person by **employee ID or name** (owner, 2026-11-24): typing shows a "type
  ahead" list of up to 10 active employees matching ID or name (`js/person-picker.js`,
  JSON from `/roster/people`, TL/SV/ADMIN only). Picking fills the hidden `pick` field.
  Without a pick the server takes an exact employee ID, else a name matching exactly one
  active employee; several matches -> `roster.severalMatch`. (Since 2026-12-04 only people on
  THIS roster are busy; another line's roster is a note, see "Shared crews REMOVED".) People already on any roster
  that date + shift (any section, any line) **cannot be picked**: since 2026-12-03 (owner)
  they are still listed, after the free people, greyed out with where they are ("Already
  on the MVa DASH roster" / "Already on this roster", `roster.pickBusy`, `pickBusyHere`;
  JSON `busy` from `RosterService.findPeople` -> `PickPerson`); they are left out of name
  matches; typed by exact ID they are refused with where they are (`roster.alreadyHere` /
  `roster.onOtherLine`). No automatic moves.
- **Only the shift I am at** (owner, 2026-12-04; `findPeople(text, roster, section, shift)`):
  every person look-up list (roster add boxes, Rotate replacement, "Certify T/M" with
  `&shift=` of the roster) lists only people of the roster's shift plus people with no shift
  on record. An exact employee ID typed in a box is still accepted (the TL's exception).
- **A worker is in one place at a time** (owner, 2026-11-24): the list never lets you pick a
  person already picked in another box on the page (greyed out, "Picked in another box on
  this page", `data-picked-text`), nor anyone already on a roster that date + shift.
- **One add form for all sections** (owner, 2026-11-30; replaces per-section forms, which
  reloaded the page and emptied the other boxes): every box (`employee_<sectionId>` /
  `pick_<sectionId>`) belongs to `#roster-add-form` via `form=`; the ONE "Add all" button
  (2026-12-01; sticky bar at the bottom of the screen, shown only while a box has a name:
  `showAddAll` in `js/person-picker.js`) or Enter adds every filled box (`roster.addedSome` / `roster.addedMany`). Boxes that fail
  come back filled in and red (session `rosterAddRetry`, shown once). While other buttons
  reload the page, `js/person-picker.js` keeps typed/picked boxes in sessionStorage.
- **Rotations** (owner, 2026-11-24): "Rotate" on the change page = from a time, the
  person moves to another section (or leaves the line) and/or someone else takes the place
  until the end of the slot (one transaction). Slot times can also be edited directly.
  Attendance applies to all of a person's regular slots on that roster. Days worked count
  any slot that day. Borrowing for lunch: the receiving TL/SV decides (owner).
- **Absent unless marked present** (owner, 2026-11-30; replaces "unmarked = present"):
  everyone placed on a roster (added, copied, rotated in) starts ABSENT with
  `attendance_src` NONE, shown "Attendance pending" (2026-12-01); the TL marks who is
  there. "Mark absent" on a pending person records the TL's mark (source MANUAL).
  Only PRESENT counts for staffing, flags, questionnaires and lunch cover. Confirming
  records any old UNKNOWN row as ABSENT. The punch import (Phase 5) will mark PRESENT.
- Removing a person deletes the assignment row (audited when the roster is confirmed).
  Edits to a confirmed roster (add, move, attendance, remove) are audited as
  `ROSTER_EDIT`; overriding a PUNCH attendance is always audited.
- Flags: certification and expiry judged on the roster's work date; only people marked
  present count for the critical-section check. GREY (clocked in, not on any
  roster) waits for the punch import (Phase 5).
- Screens: `/roster` (date + shift, lines), `/roster/line` (the roster, break bar),
  `/roster/entry` (section + times / rotate / remove), `/roster/cover` (lunch cover
  planner), `/admin/shifts` (break windows, ADMIN).
- Note: never name an EL property or `var` after a Java keyword (e.g. `break`) or an EL
  operator word (`le`, `lt`, `ge`, `gt`, `eq`, `ne`, `and`, `or`, `not`, `div`, `mod`,
  `empty`): Tomcat refuses the page. Unit tests do not compile JSPs, so check new pages on the local Tomcat.

### Phase 3 decisions (certifications; made while building, change here if management disagrees)

- `CertificationService` holds every rule; `CertificationDao` the SQL (guarded updates
  return rows changed; 0 = `cert.changed`). The employee row is locked (`FOR UPDATE`)
  while checking and saving.
- Sublines follow their parent line's TL unless they have their own (management matrix,
  see "Roles and permissions"); the scope no longer walks up `parent_line_id`.
- **Nobody records, approves, rejects or voids their own certification** (`cert.self`).
- An SV sees their own recorded assessments in the queue but cannot approve them while
  `ALLOW_SELF_APPROVAL` = N; rejecting needs a note; approving a note is optional.
- (Station checks were removed 2026-11-24: assessments are per section.)
- Only ACTIVE employees can be assessed or approved; terminated ones keep their history
  (search has "include terminated").
- Screens: `/certs` ("Find a worker" box, then **every certification** (owner, 2026-12-03:
  approved ones leave Approvals): newest first = last change (voided, else decided, else
  recorded); filters find (worker/ID/section/line), main line + sublines, level, status (waiting,
  active, expiring soon, expired, rejected, voided, superseded), shift (no-shift people
  included), include terminated; sortable headings; batches 10/20/50; `CertificationDao.listAll`,
  `LIST_SORT_KEYS`, read only, everyone signed in; owner's design 2026-12-03: title row with
  "Find a worker" (pop-up) + "Approvals"; search + Line + Level + Status lists send themselves,
  blue "Filters" applies, Shift / terminated under "More filters"; columns Last change (who in
  the tooltip), Worker / ID, Line / section, Level, Status, Expires, Open), `/certs/worker`, `/certs/assess` (pick section, then
  level + stations + note), `/certs/cert` (detail; approve / reject / void),
  `/certs/approvals` (SV: to decide; TL: own; QUALITY/ADMIN: all, read only).
  Everyone signed in can look; buttons appear only for those allowed.
- Dates shown as yyyy-MM-dd (same in every language). Expiry = approval date +
  `RECERT_MONTHS`; "expires soon" within `EXPIRY_WARNING_DAYS`.

### Phase 2 decisions (ADP employee import)

- Columns read (constants in `AdpEmployeeParser` only): Associate ID, Payroll Name,
  Position Status, Hire Date, Home Department Description; all five must be in the
  header (catches a wrong file). Hire Date value may be blank. Birth Date / Tax ID
  (SSN) are never read (test checks no value reaches the database).
- Shift from the department (owner, 2026-11-30; replaces the placeholder `Shift`
  column): `AdpEmployeeParser.shiftFromDepartment`. The import follows ADP even when
  ADMIN set another shift (the user page says so for AM/PM Assembly people). When a
  TL with lines or an SV with areas changes shift, the run gets a note (check Line
  leaders / Areas). An area's SV only counts while they work that shift
  (`LeaderDao`: ACTIVE + SV + same shift), so a moved SV loses the old shift's lines
  and the Areas screen flags the area.
- Associate IDs: trimmed, upper case, all-digit IDs under 4 digits get leading zeros
  (`AssociateIds`, as the uniform app). Same rule at sign-in and in the tools.
- New employees = OPERATOR. The import never changes role, password or led lines.
  Employees missing from the file are not changed. Not "Active" = TERMINATED.
- Drop folder: recognises the report by its header; other files become `.failed`.
  One import at a time (`ImportLock`). First check 1 minute after start.

### Phase 1 decisions (made while building; change here if management disagrees)

- Passwords: at least 12 characters, bcrypt cost 12 (same as the uniform app). Password
  boxes (`jspf/password-input.jspf`) have the show/hide eye; new-password forms check
  length and match while typing (`js/password-check.js`, owner 2026-11-30); the server
  checks again.
- Home "My lines" (owner, 2026-11-30) was REMOVED 2026-12-03 (owner: made the card too long);
  the roster list ("Open roster") lists the person's lines instead.
- Cooldown: blocked when the last `LOGIN_MAX_FAILED_ATTEMPTS` failures (since the
  last successful sign-in) all fall within `LOGIN_COOLDOWN_MINUTES`; blocked until
  `LOGIN_COOLDOWN_MINUTES` after the newest failure. Attempts while blocked are
  logged as `LOGIN_COOLDOWN` and do not extend it. Typed IDs compared ignoring case.
- Nobody changes their own role. Setting a role to OPERATOR removes the password.
  Only TLs keep `leader_line` rows and a supervisor. Lines or a supervisor chosen for
  someone who is not a TL are REFUSED (`user.linesTlOnly`, nothing saved); a TL changed to
  another role has them cleared and the message says so (`user.savedTlCleared`); a save
  with no changes says `user.nothingChanged` (owner, 2026-11-30: never "Saved" when
  nothing was saved).
- The user page shows the password form only once the SAVED role signs in (TL, SV,
  QUALITY, ADMIN; owner 2026-12-01); operators get a note instead (server refuses anyway).
  Likewise "Supervisor" and "Lines led" appear only once the person is SAVED as a TL (owner,
  2026-12-03; `user.linesAfterRole` note otherwise): set the role to Team leader, save, then pick.
- First ADMIN: command-line tool `SetUserPassword` (needs the employee row to exist,
  so in production it runs after the first ADP employee import, Phase 2).
- Structure import: codes are case-sensitive and stored as typed; a blank
  "Parent line code" makes the line a main line; rows listing an inactive code do
  not reactivate it; problem lines are English (adp_import message).

## Conventions

- Package root: `com.ajinusa.aspire` (`web`, `service`, `dao`, `model`, `util`).
- DAOs hold SQL; services hold rules and transactions; servlets stay thin.
- Settings live in `app_setting` (seeded in 01); read through one `Settings` class.
- Long lists load in batches (`PageRequest` 10/20/50, default 20;
  `OFFSET ? ROWS FETCH NEXT ? ROWS ONLY`), sorted on the server with fixed sort keys.
- Use sentence case in the UI.
- **Visual style = the uniform app's** (`css/app.css` is based on it): AJIN USA logo
  (`img/brand/`), navy `#1d4e89` / blue `#1546a8` / logo yellow `#fbc707`, white top
  bar (menu on its own row), split navy sign-in page with yellow button, pill
  "back" links, white tiles with 3D pictures (`img/home/`: employees/import copied from
  the uniform app; daily-roster, certification, approval, plant-structure,
  structure-import from the owner's originals in `design/img-originals/home/`, web copies
  trimmed and scaled to 260 px high, about 100-180 KB) or a line icon in a light circle (`WEB-INF/tags/icon.tag`, Lucide; license in
  `WEB-INF/licenses/`). Reuse these for new screens; the uniform shirt picture is
  not used in ASPIRE.
- **Time bar** (owner, 2026-11-30; `top.jspf`, `ClockService`, `model.ShiftMoment`):
  under the menu on every signed-in page: date and time, running shift, time into it
  (progress bar) and "rosters due by". Work date: a night shift after midnight is
  still the previous day's. Services read the time through `util.AppClock`
  (never `LocalDate.now()` / `Clock.systemDefaultZone()`). **Dev only**
  (`aspire/devClock` = true in the Tomcat context, written by `dev\setup-local.ps1`):
  a date + slider (`/dev/clock`, `js/time-bar.js`) moves the time for the tester's own
  session (offset in the session; the bar turns orange "Test time (moved)"). Never set
  `aspire/devClock` in production: there the bar is read-only.
- **Owner's design 2026-12-04 (every page):** top menu = "Home" first, then the groups, each
  heading with an icon (`house`, `calendar-days`, `chart-column`, `factory`, `users`); the page
  you are on = light blue pill. **Time bar** = light blue rounded panel: shift name + long date
  (`ui:longDate`, `time.dateLong`; the work date) | start, a read-only track with a dot (shift
  progress; tooltip = hours in + rosters due by), end | clock + big time | "Test time" drop-down
  (dev only, holds date, slider, Set time). **"Needs attention"** (`jspf/needs-attention.jspf`,
  computed in `HomeServlet` for TL/SV): at the top of the HOME PAGE ONLY (owner, 2026-12-04;
  was every page), collapsible but always OPEN when the page loads (owner, 2026-12-04; closing
  is not remembered, `js/attention.js` removed), two cards: "7 overdue rosters" (red number,
  "Submission deadline was 7:00 AM", "Review overdue rosters" = roster list) and "3 unfilled
  positions" (orange number = empty spots, else people absent; worst line "+ n more lines" and
  absent count; "View line staffing" = that roster, or the list for several lines). The home page
  has no heading (home-head removed) and no alert table any more. Language menu has a
  globe icon, the "me" menu a person icon; top bar and time bar made shorter (owner, 2026-12-04;
  last block of `css/app.css`).
- **Home page styles** (owner, 2026-12-04, trying three; none discarded): under the Daily roster
  card, style **1 (default)** = group cards "Training & qualifications" (Certifications, Approvals,
  Training matrix, Due diligence) and "Staffing & reports" (Coverage finder, Versatility ranking,
  Single points of failure), + "Administration" (Plant structure, Users) for ADMIN; one row per
  screen: simple line icon | title + one-line text (`home.sub*`) | chevron (`WEB-INF/tags/home-item.tag`).
  **2** = the same with the small 3D pictures; **3** = the earlier picture tiles. Discreet links at
  the bottom ("Home page style: ..."), `?style=1|2|3`, saved on the person (owner, 2026-12-04:
  same style at the next sign-in; `employee.home_style`, `EmployeeDao.homeStyle/setHomeStyle`,
  read once per session, not audited; `dev\migrate-local-2026-12-04b.sql`, backup
  `aspiredb-2026-12-04-before-home-style.zip`) (`HomeServlet`). Daily roster card icon in style 1 =
  `team-clock` (owner's picture: three people + clock, drawn as SVG in `icon.tag`, thin lines).
  Screen names kept as in the menu (the mockup's "Find coverage" etc. not used).
- **Less red** (owner, 2026-12-04: "so it doesn't become overwhelming"): roster status
  (`jspf/roster-status.jspf`, roster list + area picture cards) = status pill, orange clock
  "Overdue · Due at 7:00 AM" (`roster.overdueAt`), then "Empty spots: n | Absent: n" with square-dashed
  / user-minus icons on a yellow highlight, a zero in grey (no red badges). "No certified people are
  available ..." (`.notice.no-certified`) is a yellow warning, not the green notice. Roster list
  panel a bit wider (5:6 with the pictures).
- **Sign-in alerts** (owner's design, 2026-12-04; `.signin-alert ok|bad`): coloured bar on the left,
  round green tick / red "!" mark, bold text. **"Caps Lock is on."** (`signin.capsLock`, amber
  `.signin-alert caps`, `js/caps-lock.js`) under the sign-in password and every
  `jspf/password-input.jspf` box while that box is in use (the browser reports Caps Lock on key or
  mouse events only).
- **Times on screen use AM/PM** (owner, 2026-11-30): `${ui:ampm(t, '16:52')}` → "4:52 PM",
  "4:52 p. m.", "오후 4:52" (`time.clock`, `time.am`, `time.pm`; also "date time" texts).
  Wrap every displayed time with it. Code, the database and time BOXES in forms stay
  24-hour "HH:mm". Time into the shift reads "hh:mm hrs into the shift".
- **Whole-screen pages and one-row top bar** (owner, 2026-12-03, from the owner's mockups):
  the top bar is ONE row: logo (= Home; no Home link), menu groups, then a language
  drop-down ("EN") and a "me" drop-down (role, change password, sign out); time bar under it.
  A page sets `bodyClass` = `fit-screen` (and `wide` = full screen width) before `top.jspf`:
  on screens at least 1000x600 the page fits the window and does not scroll, its panels do.
  **Home**: NOT `fit-screen` (owner, 2026-12-03: the whole page scrolls); the "Staffing alerts"
  card folds away (`<details open>`, tap the title; "View all" under the table).
  Alerts first (owner's design, 2026-12-03: the page was too busy): a red line
  "Overdue rosters: n | Due 7:00 AM | View n rosters ->" and a white "Staffing alerts: n" card
  with a Line / Empty spots / Absent table (worst first, 3 rows, "View all n ->" = roster list
  of the running shift); then the big "Daily roster" card (running shift, rosters due by,
  "Open roster" = roster list WITH the area pictures; no list of my lines: owner, 2026-12-03, too long), then a row of
  picture tiles (`row-tile`: picture, title, arrow; descriptions as tooltips; three columns). Tiles
  (owner, 2026-12-03): Certifications, Approvals, Training matrix, Versatility ranking, Coverage finder,
  Single points of failure, Due diligence (ADMIN/SV/TL), then ADMIN: Plant structure, Users. Structure
  import and ADP import are menu-only. Pictures from the owner: originals in
  `design/img-originals/home/*-original.png`, web copies trimmed to 260 px high (`img/home/`;
  `expiring-certifications.png` made too, not used yet). No pictures on home. **Roster list**: date + shift (reload on change,
  `js/auto-submit.js`), "Rosters due by" (running shift only), lines on the left (search box +
  sortable headings, `js/table-tools.js`), area pictures on the right.
  **Area pictures panel** (`jspf/layout-panel.jspf`, `js/map-panel.js`): one picture at a
  time, a tab per area picture to move between plant layouts (remembered per page in the
  browser tab), Fit / - / + zoom (100% = whole picture fits), drag to move with a mouse.
  **Roster page** (owner's mockup, 2026-12-03; `roster.jsp`, `js/roster-view.js`): title row
  (date box, Day/Night buttons, status, "Due"/"Overdue", "Roster actions" menu = questionnaires,
  Clear roster, Line not running), ONE alert strip (people, empty spots, absent, yellow flags,
  "View issues" list, clock-in note), "Staffing" / "Break coverage" tabs, one button per line
  of the family (sections of that line only; overflow under "More"; red dot = a red section),
  section cards left (Find cover; "..." = Change), that line's picture right
  (a line without its own shows the picture its stations are on), bottom bar: "Add all"
  (greyed until a name is typed) + "Confirm roster" (with the reason when it cannot be).
  Compact header (owner, 2026-12-03: it took half the screen; on an iPad "Roster actions"
  wrapped): back link inside the title row; from 1000 px the title row never wraps (line
  name cut with "...", full name on hover); below 1300 px back link and menu are icons only
  (`shrink-text`) and "confirmed by" is in the badge tooltip; Staffing/Break tabs and the
  line buttons share ONE row (`.roster-nav`, line buttons `data-staffing-only`); slimmer
  strips and time bar (`body.roster-page`). Line buttons = one rounded strip, joined
  segments, chosen one light blue; no "More" menu (owner, 2026-12-03): what does not fit
  scrolls sideways with arrows at both ends (shown only then, greyed at the ends), swipe,
  and page dots under it (`.parts-arrow`, `[data-parts-dots]`, `js/roster-view.js`).
  Pointing at or clicking a section's add box lights that section's stations on the
  picture (`data-hover-section`, `js/layout-map.js`); the line picture is sized so the section
  buttons under it show too (`js/map-panel.js` `fitWidth`; owner, 2026-12-03).
  "Add all" / "Save places" are on the Staffing tab only (owner, 2026-12-03: hidden on Break
  coverage; `data-staffing-only`, `js/roster-view.js`; an empty bar is hidden too).
  **Approvals** (owner, 2026-12-03; `service.ApprovalList`): batches of 10/20/50, filters
  (text, line, level, show: waiting for me / waiting for TL signature / TL signed), sortable
  headings; works on the list already cut to what the user may see; a bundle comes back to
  the same batch (`keep`).
  **Roster header panel** (owner's picture, 2026-12-04; `.roster-head` in `roster.jsp`): grey
  rounded panel, "← Daily roster" on its own row, then line name, status (Draft grey), orange
  "Overdue · Due at 7:00 AM" (`badge overdue`), and on the right a date button ("Fri, Dec 4, 2026 ·
  Day") + white "Roster actions". The Day/Night buttons and the date box were REMOVED from the
  title: "See another day" (date button or Roster actions; pop-up `#roster-other-day`, date with
  `max` = today, no future days, shift radio buttons; the limit is only in the date box, the
  server still opens any date, e.g. for planning "Not running" ahead). The alert strip
  (`jspf/roster-strip.jspf`) is a white box inside the panel: "People: n", yellow chips
  "n unfilled positions" / "n employees absent", "View issues", clock-in note with a file-clock
  icon. Sections with an empty spot or short of qualified people are YELLOW-edged now
  (`.roster-section.red` styled yellow; owner, 2026-12-04).
  **Line picture colours on the roster** (owner, 2026-12-04; `RosterSection.getMapState`,
  `layout-map.jspf`): a station box is GREEN when someone on its section is marked present,
  LIGHT YELLOW with the alert mark when nobody is present and someone is marked absent or the
  section has an empty spot. So light yellow = alert, and the highlight (pointing at a station
  or section) is DARK BLUE now (was yellow).
  **Message boxes** (owner's design, 2026-12-04; `top.jspf`, `.flash-box`): every one-time message
  has an icon: green + round tick, or light blue + play for "Roster started" (keys
  `roster.started*`); a bold title above it when the message files have `<key>.title`
  (`ui:msgTitle`, e.g. "Assessment saved" / "Pending supervisor approval."). "Roster not started" =
  grey box with a page-plus icon. Status tags: "Confirmed" light green with a round tick, "Draft"
  grey with a page-and-pencil icon (roster page and roster list); "Cert pending approval" light
  yellow (`badge pending-approval`).
  **Driver card: focus on the present** (owner, 2026-12-04; `DriverSpot.nowGap/nextGap`): while
  the shift runs, "No driver present now" (yellow) or, if a driver is present, "No driver from
  <time>" for the next gap; past gaps are not listed. Another day's roster: "No driver present".
  `[hidden]` always hides (global CSS rule), whatever other styles say.
- **Tablets** (owner, 2026-12-04: the ADMIN menu wrapped to 2 rows on an iPad): headings' words are
  in `span.nav-text` (tooltip = the name); up to 1400 px the menu is tighter (smaller logo, padding,
  "me" name cut at 130 px); below 1100 px icons only (words kept for screen readers).
- **Top menu (owner, 2026-11-30; `top.jspf`):** drop-down buttons
  (`<details>` with a chevron; `js/nav-menu.js` keeps one open and closes on an outside
  tap or Escape): **Daily roster** (everyone: daily roster, certifications, approvals),
  and for ADMIN **Plant structure** (structure, structure import, line leaders, areas,
  shifts and breaks) and **Users** (users, ADP import, settings). New screens go in a group.
  Every entry has a Lucide icon in a light rounded square (owner, 2026-12-02; `.nav-icon`);
  a new entry needs one too.
- **Sign-in page (owner's design, 2026-11-20):** form on white left (AJIN USA logo),
  navy panel right with slanted edge, languages (yellow pill), white ASPIRE logo
  (`img/brand/aspire-logo-white.png`) and `img/signin/signin-hero.png`. Phones and
  any tablet held upright: navy strip on top, no picture. No tagline.
  Web copies are made from the owner's originals in `design/img-originals/`
  (kept out of the WAR); the logo copy has the stray pixels inside U/O removed and
  navy lettering turned white.
- **Employee names in English letters on English and Spanish screens** (owner, 2026-11-30):
  `employee.last_name/first_name` always hold English letters; an ADP name in Korean
  letters is kept in `last_name_ko/first_name_ko` and shown on Korean screens only.
  English spelling = typed by ADMIN on the user page (`name_en_typed_yn`, kept by later
  imports while the Korean name is unchanged), else automatic (`util.KoreanNames`: usual
  surname spellings Kim/Lee/Park..., given names by Revised Romanization). DAOs read
  names through `dao.NameColumns` (language set per request by `RequestSetupFilter`);
  never select `last_name`/`first_name` directly for display. Search matches both spellings.
- **English, Spanish and Korean everywhere on screen.** Never hard-code UI text in JSPs
  or Java. Every key in `messages.properties`, `messages_es.properties`,
  `messages_ko.properties` (UTF-8); `I18nTest` fails if one is missing. Reference data
  has `name_es` / `name_ko` columns. Language = session choice, else browser, else English.
  Korean needs a Unicode (AL32UTF8) production database.
- Stay English (records/technical): `audit_log`, `adp_import` messages, Tomcat logs, `/health`.
- Include a `README.md` for IT: what it does, tables, deployment, rollback, contacts.
