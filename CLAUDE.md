# ASPIRE: AJIN Staffing, Placement, Instruction, Records & Evaluation

Project name chosen 2026-11-20. Short name `aspire`: WAR file `aspire.war`, URL
`https://ajinmes.towamc.com:8443/aspire` (check with IT that the path is free).
On-screen header: "ASPIRE" (same in English, Spanish and Korean).
Full name changed 2026-12-07 (owner; was "AJIN Skills Proficiency, ILUO Records & Evaluation"):
`app.fullName` in the 3 message files, worded as on the owner's logos (es "AJIN · Sistema de
Personal, Instrucción, Registros y Evaluación", ko "AJIN · 생산 인력 배치·교육·기록·평가 시스템").
New white logo per language (ILUO squares + the full name, first letters yellow): originals
`design/img-originals/aspire-logo-white[-es|-ko]-original-2026-12-07.png`, web copies
`img/brand/aspire-logo-white[-es|-ko].png`, all cut the same and scaled to 1000x270 (faint specks
dropped); the sign-in page picks one by `lang`.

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
  It is a **separate WAR and project** from AJIN Connect (the HR & GA portal, formerly the uniform app, now
  at `/hrga`). **Only the employee and roles tables are shared** (owner decision 2026-12-19, see "Sharing people
  with AJIN Connect" below); every other table, ASPIRE's audit log, settings and ADP import log included, stays
  ASPIRE's own. Copying proven classes such as the ADP CSV parser is fine.
- **Java + plain Servlets/JSP + JDBC.** No Spring, no ORM, no Node, no Python.
- Build with **Maven** (`mvn package` produces the WAR).
- **Versions not yet confirmed by IT.** Until they are, target Java 8 language level,
  Servlet 3.1, **`javax.servlet`** packages (Tomcat 8.5/9). If IT reports Tomcat 10+,
  switch to `jakarta.*`.
- Production database: **MySQL** (IT, 2026-12-19; was assumed Oracle 12c+). Version not confirmed: target
  **MySQL 8.0+**, InnoDB, `utf8mb4` (Korean). ASPIRE's own database, plus the shared people tables (below).
  Connection from a Tomcat **JNDI DataSource** (`java:comp/env/jdbc/AspireDB`) configured by IT. Credentials
  never in code.
- Local development and tests: **H2 in MySQL mode** (`MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=LOW`),
  file `~/aspire-dev/aspirelocal` (the Oracle-mode `aspiredb` of before 2026-12-19 is only a backup).
  **Converted 2026-12-19** (script, Java SQL, tests, dev scripts, local data copied). Keep SQL portable between
  H2 and MySQL 8. H2 also accepts Oracle SQL that MySQL refuses, so `MySqlPortabilityTest` fails on it:
  - Types: `VARCHAR(n)` (sizes are characters), `INT` / `BIGINT` / `DECIMAL(p,s)`, `BIGINT AUTO_INCREMENT` ids,
    `DATETIME(6)` with `DEFAULT CURRENT_TIMESTAMP(6)`, `LONGBLOB` (a MySQL `BLOB` holds only 64 KB), `LONGTEXT`.
  - Links only as `FOREIGN KEY (col) REFERENCES t (c)`: MySQL 8 silently ignores `REFERENCES` on a column.
  - Paging `LIMIT ?, ?` (offset, count) or `LIMIT n`; never `OFFSET .. ROWS` / `FETCH FIRST`.
  - `CONCAT(a, b)`, never `||` (it means OR in MySQL); `GROUP_CONCAT(x ORDER BY y SEPARATOR ', ')`, not `LISTAGG`.
    "Empty last": `(x) IS NULL, x ASC`, never `NULLS LAST`; **MySQL sorts empty values first**, so a sort on a
    column that may be empty needs it. LIKE escapes with `ESCAPE '!'`. New row ids via
    `Statement.RETURN_GENERATED_KEYS` + `Ids.generated`.
  - **Store NULL, never `''`**: Oracle turned `''` into NULL, MySQL keeps it, and `IS NULL` / `COALESCE` checks
    (Korean names, department, shift) then miss it.
  - No Oracle functions (`NVL`, `DECODE`, `TO_CHAR`, `SYSDATE`, `TRUNC`, `LISTAGG`, ...), `CHAR_LENGTH` not
    `LENGTH` (bytes), no date + number arithmetic; no reserved MySQL words as names (`rank`, `lead`, `rows`, ...).
    An `UPDATE` / `DELETE` may not read its own table in a sub-query.
  - Text comparisons in MySQL are not case- or accent-sensitive (`utf8mb4_0900_ai_ci`); H2 is case-sensitive.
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
- `dev\setup-local.ps1` builds ASPIRE's H2 database (`~/aspire-dev/aspirelocal`, MySQL mode) and writes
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

## Sharing people with AJIN Connect (decided 2026-12-19)

ASPIRE and AJIN Connect (`..\Ajin Connect`, `/hrga`) stay separate projects but **share only the employee and
roles tables**. ASPIRE's `audit_log`, `app_setting` and `adp_import` stay ASPIRE's own, never shared. The same
note is in AJIN Connect's `AGENTS.md` ("Sharing people with ASPIRE"); keep the two in step.

Owner's answers (2026-12-19). Management has not decided how user IDs and passwords will work, so this may change:
- **Key**: whatever is easiest for now: the shared employee table keeps ASPIRE's number key (`employee_id`) and
  the unique ADP Associate ID; ASPIRE links by number, AJIN Connect by Associate ID.
- **One password** per person, stored once in the shared table and used by both apps.
- **Both ADP employee imports** may update the shared details (names, department, status, hire date) with one
  agreed set of rules; each app then fills its own extra details (ASPIRE: shift; AJIN Connect: SSN-4 hash,
  birthday, office / floor type).
- **Roles**: one shared table with a role per app: rows (person, app, role), e.g. ASPIRE / ADMIN and
  HRGA / HR_ADMIN. Each app reads only its own roles.

Conflicts found 2026-12-19 that the change must remove: the two `employee` tables differ (keys, roles, password
column, status values, name sizes); both add `plain_tint` with a constraint of the same name
(`ck_employee_plain_tint`) and different values (ASPIRE allows WHITE, AJIN Connect does not); ASPIRE's
`Settings` reads every `app_setting` row (fine once each app has its own table).

**AJIN Connect's side is built (2026-12-19).** The shared tables are defined in AJIN Connect's
`db/00_shared_people.sql`; ASPIRE must keep an **identical copy** (run first, `IF NOT EXISTS`, safe to run twice):
a separate MySQL database `hr_common` with
- `hr_common.employee`: `employee_id` BIGINT AUTO_INCREMENT (ASPIRE links here), `associate_id` VARCHAR(20)
  unique (AJIN links here; **4 digits, zero padded**, as AJIN's import writes them), `first_name` / `last_name`
  VARCHAR(80), `first_name_ko` / `last_name_ko`, `status` ACTIVE / LEAVE / TERMINATED, `department` VARCHAR(100),
  `hire_date` (may be empty), `password_hash` (bcrypt, the one password), `created_at`, `updated_at`;
- `hr_common.employee_role`: (`employee_id`, `app_code` HRGA / ASPIRE, `role_code`); a CHECK allows ASPIRE's
  OPERATOR, TL, SV, QUALITY, ADMIN, HR, TRAINING. ASPIRE reads only its `ASPIRE` rows.
`name_en_typed_yn` is shared too (the names are), so both apps follow ASPIRE's name rule (`KoreanNames`; AJIN
Connect keeps a copy with `forAdp`: keep the two the same).

**ASPIRE's side is built (2026-12-19).** `db/00_shared_people.sql` is the identical copy (run before 01). In 01:
- `aspire_employee`: key `employee_id` = the shared number; `shift_code`, `supervisor_id`, `home_style`,
  `home_background`, `plain_tint`, `created_at`, `updated_at`.
  **One list of employees** (user decision 2026-12-19): everyone in `hr_common.employee` is an ASPIRE employee too,
  also people only AJIN Connect added. Their `aspire_employee` row is **optional**: the view LEFT JOINs it (no row =
  no shift, OPERATOR), and `EmployeeDao.ensureOwn` adds it the first time ASPIRE keeps something about the person.
  **Every ASPIRE link to a person points at `hr_common.employee (employee_id)`**; row locks (`FOR UPDATE`) too.
  Who may use what is a permission per app, never a separate list.
  **Local database shared** (2026-12-19): AJIN Connect's local tables live in this same file
  (`~/aspire-dev/aspirelocal`, schema `hrga`; its URL ends `;SCHEMA=hrga`), so both apps see one `hr_common`.
  Never drop or rebuild `aspirelocal` without that schema in mind; AJIN's `setup-local.ps1 -ResetDatabase` drops
  only `hrga`. AJIN's test people 1001-1008 and 9099 are in `hr_common` too; 9001-9003 are shared testers.
- The role: one `hr_common.employee_role` row per person with `app_code` ASPIRE (`EmployeeDao.setRole` replaces it;
  AJIN Connect's HRGA rows are never touched).
- View `employee` with the old columns (`role_code` = the ASPIRE role, OPERATOR when there is none), so every
  read stayed the same. **A view cannot be written to: every change of a person goes to the real tables, only in
  `EmployeeDao`** (password and names to `hr_common.employee`, shift / supervisor / looks to `aspire_employee`).
- The ADP import updates the shared row if AJIN Connect already added the person, else adds it; then adds
  `aspire_employee` and the OPERATOR role (unless they have an ASPIRE role). A person counts as "added" until
  ASPIRE's own import has seen them (`EmployeeDao.knownToImport`: an `aspire_employee` row).
- Tests add people with `TestData.employee` (or write the real tables); never `INSERT INTO employee`.
  `dev/dev-seed.sql` types people into a work table `seed_people` and copies them over. Local `aspirelocal` was
  moved in place (9,940 people, numbers kept).
Still open: IT creating `hr_common` and granting `aspire_app` on it (README).

## Project files

- `db/00_shared_people.sql`: the people shared with AJIN Connect (identical in both projects; run first).
- `db/01_schema_and_seed.sql`: all tables, reference data (ILUO levels, void reasons,
  shifts, settings), no plant or employee data. Plant structure and employees come in
  through imports, never typed into scripts.

Treat the scripts as the source of truth for the data model; never change data by hand.

- **Until the schema is first run in production:** edit 01 directly (add a dated
  CHANGE LOG note in the script header).
- **After the first production run:** never edit a script that has been run; every
  change is a new numbered migration script (02_..., 03_...).

## Roles and permissions

Roles in `employee.role_code`: OPERATOR (no sign-in), TL, SV, QUALITY, ADMIN, and since
2026-12-05 **HR** (warnings: uploads the attendance file, sees and cancels every warning) and
**TRAINING** (Training manager: training types and certificates). ADMIN and QUALITY are plant-wide. TL and SV scope (owner, 2026-11-24; built):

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
| Warnings: issue + serve (own shift)      | no          | yes         | no      | no (sees all) |
| Trainings: certificates                  | no          | approve if chosen | void, approve if chosen | manage types only |

HR: HR attendance file, sees and cancels every warning. TRAINING: creates training types,
records certificates, voids. TLs, QUALITY and TRAINING never see warnings.
New hires (2026-12-05): TL / SV see their shift's and write their follow-up part; TRAINING, HR
and ADMIN see all and record new-hire training sessions; QUALITY no.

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
   **"Remember me for 1 day"** (owner, 2026-12-21): tick box on the sign-in page (hint "Don’t tick this on a
   shared tablet"). A random 32-byte token in cookie `ASPIRE_REMEMBER` (HttpOnly, Secure, SameSite=Lax, path
   /aspire, 24 h; `web.RememberCookie`); only its SHA-256 hash in table `remember_token` (`RememberDao`,
   `AuthService.remember/signInRemembered/forget`, `REMEMBER_SECONDS`). With no session, `AuthFilter` (and the
   sign-in page) start a new session from it, same checks as every request (ACTIVE, signing role, password);
   audited LOGIN_REMEMBERED (not LOGIN_OK: the cooldown count is untouched). Forgotten at sign-out (`/signout`
   is public now and runs even after the session timed out), when the password is set or removed
   (`EmployeeDao.setPasswordHash`; a password changed in AJIN Connect does NOT clear them), and when unusable.
   A form sent after the idle timeout still gets "form expired" (new session = new CSRF token); pages open fine.
   Local DB: `dev\migrate-local-2026-12-21.sql` (backup `aspirelocal-2026-12-21-before-remember-me.zip`).
   276 unit tests + Tomcat check.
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
  **"Where on the line" on the printout** (owner, 2026-12-11; `CertRecordServlet.places`): after the table,
  the line picture with the section's stations marked (same rule as the cert page, `CertServlet.marked`),
  one per printed page; one certification = its section, the whole record = each section with an ACTIVE or
  PENDING certification, once (my choice).
- **Certification page design** (owner's picture, 2026-12-05; `certs/cert.jsp`,
  `jspf/cert-signatures.jspf`): title "Certification record" + status pill (pending = amber
  "Pending approval" with a clock), "Line · Section" under it, "Print record" (printer icon) on
  the right; two white cards side by side, "Record details" (worker + ID chip, stations, assessed
  level "U · name", assessed by + when, note, decision, dates, void) and "Assessment results" (the
  four ratings as green Good / grey OK / red Needs work pills); then **"Where on the line"** (owner,
  2026-12-10; the line picture with the section's stations dark blue, others faded, live not a copy;
  `layout-map.jspf` param `layMark`; only when the line has a picture with that section's stations
  marked, `CertServlet.marked`); the Approvals list has a "Layout" link per row opening the same
  picture in a pop-up (one per section of the batch, `sectionLayouts`); then a "Signatures" card, two
  columns, each signature in a light box with who + when, a missing one on a pending cert =
  "Awaiting signature" + who must sign (`sign.awaiting*`). No section layout block. Dates stay
  yyyy-MM-dd. Action boxes (sign, approve / reject, void) unchanged below.
- **Worker page design** (owner's picture, 2026-12-05; `certs/worker.jsp`): person icon, name,
  "Employee active" pill (`worker.status.*`), "Employee ID · department · Shift" under it,
  "Record assessment" (clipboard-pen) + "Print record" on the right; a "Current certifications"
  card (award icon; Line, Section with its stations under it, Qualification "O · name", Status,
  Approved, Expires, "View record >"); then "Certification history" (history icon) and "Work
  experience" (days worked, `days-worked.jspf` with `dwNoHeading`) side by side. Dates stay
  yyyy-MM-dd. Icons `history`, `clipboard-pen` added.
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
- **Attendance = ONE daily mark per person; "Confirm roster · Start line"** (owner, 2026-12-10;
  replaces "Complete" / `recordDone` and "present on one line = absent on the others" below; fixes
  people on two rosters being marked twice). A person is (1) **present in the plant** and (2)
  **allocated** to a line:
  - `attendance_mark` holds THE mark per person + work date + shift (PRESENT / ABSENT, `source`
    MANUAL or PUNCH; no row = "Attendance pending"). Every Present / Absent button (roster, driver
    card, attendance list) and the clock-in import write it (`RosterService.markPlant`; audited
    ATTENDANCE_MARK, "(overrides punch)"); the import never changes a MANUAL mark
    (`PunchImportService.applyToMarks`). The attendance list shows each person once.
  - `roster_assignment.attendance` now means ALLOCATED: PRESENT/MANUAL = working on this line;
    ABSENT/MANUAL = "Missing" (working on another line from then); ABSENT/NONE = not allocated.
    COVER / OVERTIME / SWAP slots keep their own value. The state shown is worked out in
    `RosterEntry.applyPlant`: not marked = pending; marked absent = absent; allocated = present;
    on a roster NOT confirmed yet a person marked present counts as present (provisional); on a
    confirmed roster, present in the plant but not allocated = "Waiting" (yellow), Missing = red
    "Missing" with "Working on <line> from <time>" and a **"Working here"** button (`workHere`,
    needs the person marked present: `roster.markPresentFirst`).
  - **"Confirm roster · Start line"** (bottom bar, `roster.confirmStart`, action `confirm` -> back
    to the roster list "Line started"): refused (reason shown in the bar, `getConfirmBlockKey`,
    `RosterService.readiness`) while a section that must be staffed has nobody placed, a forklift
    spot is empty, anyone placed is "Attendance pending" (`roster.pendingBlocks`) or a placed
    section has nobody present (`roster.nobodyPresentOn`). Confirming ALLOCATES everyone marked
    present (from the shift start if before it, else from now) = "Missing" on their other running
    rosters from then (alarm there; audited ROSTER_EDIT "missing from ..."). Overdue = not
    confirmed by the deadline. Someone added (or rotated in) on a confirmed roster and marked
    present works there from now (`putToWorkIfStarted`). Marking someone present from a confirmed
    roster allocates them there. Status texts "Not confirmed" / "Confirmed".
  - Part days still come from planned absences (no times on the mark). Marking attendance is not a
    roster edit in due diligence (it counts under manual absences).
  - Local DB: `dev\migrate-local-2026-12-10.sql` (backup `aspiredb-2026-12-10-before-daily-attendance.zip`).
    243 unit tests + Tomcat page check.
- **Pending at 6:45 = absent** (owner, 2026-12-21): `ShiftStartJob` calls `RosterService.markPendingAbsent`
  every minute; from `ATTENDANCE_ABSENT_MINUTES` (new ADMIN setting, seeded 15, range 1-240, group Rosters,
  example "6:30 AM shift → still pending at 6:45 AM = absent") after the running shift's start until it ends,
  everyone placed on a running roster (sections REGULAR not overtime / swap, or forklift; `AttendanceDao.
  pendingPlaced`) with no mark gets ABSENT through `markPlant`, source **AUTO** (new value of
  `attendance_mark.source`, check `ck_am_src`), by nobody; audit ATTENDANCE_MARK "(still pending after the
  attendance deadline)". TL / SV can still mark them present; a clock-in import still overrides it (only MANUAL
  marks are kept); due diligence's "marked absent" counts MANUAL only. Real time (and the dev slider, which runs
  the same job). Local DB: `dev\migrate-local-2026-12-21b.sql` (backup
  `aspirelocal-2026-12-21-before-auto-absent.zip`); the first run marked 16 people of 2026-12-21 DAY.
- **Roster strip** (owner, 2026-12-21): "People: actual / required" (`RosterView.getActualCount` = different
  people present now on the roster's sections, `getRequiredCount` = active non-optional sections; drivers in
  neither; tooltip `roster.peopleActualTip`); the "Yellow flags: n" count is gone (the per-person "Not
  certified" / "needs supervision" tags stay). 277 unit tests + Tomcat check.
- **Only "Clear roster" empties a roster** (owner, 2026-12-10). "Line won’t start now" (NOT_RUN,
  also from the weekend plan / Cancel production) KEEPS the roster's people and drivers; the paused
  card says so (`roster.pausedKept`). While paused they count as on NO roster
  (`AttendanceDao.RUNNING` in `onAnyRoster`, `onRoster`, the "Employees without a roster" list, the
  grey clock-in list, the coverage finder's placements; the clock-in import does not mark them
  absent) and may be placed on other lines. "Line started · Set roster" (`runsAfterAll`) keeps the
  people already on it (`StartResult.getKept`, `roster.runsKept`); only an empty paused roster is
  filled from the last roster. "Clear roster" also works on a paused roster (`editable(..., true)`).
  Older notes below that say "everyone is taken off" / "removes the roster's drivers" are replaced.
- **Shortcuts** (owner, 2026-12-10): each person on a roster has a white "Remove from today’s
  roster" button under the name (`roster.removeToday`, asks first, POST `/roster/entry` action
  `remove`, same as Change > Remove, audited once confirmed). The roster LIST has a tick box per
  line the user runs (+ "tick every line shown", skips rows hidden by the search) and two buttons
  for the date + shift shown (POST `/roster`, `RosterListServlet.doPost`,
  `RosterService.setRunningMany`, each line on its own, refusals listed with the reason):
  **"Starting now"** = no roster -> started; "won’t start now" -> runs again with its people;
  running -> nothing (it does NOT confirm), and **"Line won’t start now"** (people kept). A button
  may carry its own `data-confirm` now (`js/confirm-submit.js`). 244 unit tests.
- **Start with partial coverage; stop now or later; grey "Not running"** (owner, 2026-12-10;
  replaces the "refused while ..." list in the attendance note above):
  - A SPOT = an active, non-optional section of the line + sublines; covered = someone on it
    present (`RosterService.Coverage`, `coverage()` / `coverageIn()`). "Confirm roster · Start
    line" is refused below `ROSTER_MIN_START_PERCENT` (new ADMIN setting, seeded 50, range
    1-100; `roster.coverageTooLow`, "cannot be marked as started until it has the minimum
    coverage") or while a crew is idle; at or above it with spots not covered (empty, absent,
    attendance pending, or no forklift driver present: drivers are listed but NOT counted in the
    percent) a pop-up `#roster-start-gaps` lists them and asks OK (`confirm(user, roster,
    acceptGaps)`, form `accept=1`; audit "started with gaps agreed: ..."). Bottom bar shows
    "n% covered (x of y spots)". Pending attendance and empty sections are gaps now, not blocks.
  - Bulk **"Starting now"** on the roster list also STARTS (confirms) by that rule: fully covered
    = started; gaps = pop-up `#bulk-start-gaps` on the list (session `rosterBulkGaps`, ticked lines
    OK'd together, action `startGaps` -> `RosterService.confirmMany`); below the minimum = listed,
    roster runs (unpaused / created) but the line is not started (`BulkRunResult.getTooLow`).
  - **Stop line "Now" or "At a future time"** (`stopLine(..., future)`, form `when=now|later`;
    future must be later than now, `roster.stopNotLater`): the line shows running until then
    (`StopView.isPlanned`, `RosterView.getPlannedStop`, menu "Stop planned at ..."); "Cancel the
    planned stop" = restart before it starts (row removed).
  - The roster list's "Not running" tag is grey (`badge grey not-running`); the paused card and
    area-picture box stay light green. Local DB: `dev\migrate-local-2026-12-10b.sql` (backup
    `aspiredb-2026-12-10-before-min-start-percent.zip`). 245 unit tests + Tomcat page check.
- **No "Roster not started", no "Confirm roster"** (owner, 2026-12-05; the "Complete" part is
  replaced by the 2026-12-10 note above; replaces the notes below
  on confirming and on starting only lines with history):
  - At each shift start EVERY active main line gets its roster (`startShiftRosters`; roster
    group members skipped, "won’t start now" rosters left alone), filled with the people of the
    line's last roster on that shift that had people (`RosterDao.lastWithCrewBefore`: not
    NOT_RUN, any status), each person where they were LAST (latest slot, so swaps and moves
    carry over), people marked present first, never more than a section takes; none = empty.
    "Not started" remains only for days with no roster (future days: "Start roster"; past:
    "Roster was not made this day").
  - **Complete** (shown "Complete", else "In progress"; `RosterService.done`): every section
    that must be staffed has someone placed (as the old confirm rule; optional ones may be
    empty), every driver spot has a driver placed, and everyone placed (sections, cover,
    drivers) is marked present or absent (nobody "Attendance pending"). **Overdue** = past the
    deadline (`ROSTER_CONFIRM_MINUTES`) and not complete, worked out live (`late(day, doneNow,
    deadline)`; `OverviewRow/RosterView.isDone`).
  - `ShiftStartJob` also runs `recordDone(yesterday)` every minute: complete DRAFT rosters
    become CONFIRMED by nobody (`confirmed_by` NULL, `confirmed_at` = when complete; audit
    ROSTER_CONFIRM "done ...", "LATE" when late), once. So everything that used confirmed
    rosters (days worked, coverage history, due diligence on time / late, edits audited after)
    keeps working. A complete roster can still be cleared while its shift runs.
  - The Confirm button and servlet action are gone; `RosterService.confirm` stays for the
    unit tests only. Message texts say "complete" instead of "confirmed". 216 unit tests +
    Tomcat page check.
- **Move / Swap** (owner, 2026-12-05: an easier way to change people already placed, also main
  line <-> subline; `RosterService.swap`, action `swap` on `/roster/line`, pop-up `#roster-swap`
  in `roster.jsp`, `js/roster-swap.js`): each placed person has a "Move / Swap" button (TL/SV of
  the section). The pop-up lists every section of the roster the user may change, grouped by line
  (main line, then sublines), with who is on it: "Move here" (sections with room) or tap a person =
  the two trade places in ONE step (room is checked after both moves, so full one-person sections
  can swap). "Starting": **From now** (default while the shift runs; a slot across now is split,
  the earlier part stays as the record, attendance goes with the person) or **Whole shift** (fix a
  placement mistake; default before the shift and after it ends). Critical sections still take U/O
  only (`requireQualified`); audited ROSTER_EDIT once complete. Form field `target` =
  "<section>" (move) or "<section>-<assignment>" (swap). The "..." > Change page stays.
  **Changed (owner, 2026-12-05):** ONE "Move / Swap" button in the SECTION HEAD (white outline; two
  people on the section = the pop-up asks "Who moves?" first). After a move/swap onto a section
  where the person has no certification (non-critical; critical ones are refused), the certify
  pop-up opens as after "Add all" (`SwapResult.moved` -> `toCertify` -> session `rosterAddToCertify`).
  **No overlap (owner, 2026-12-07):** the attendance badges in the head never shrink; Move / Swap and
  the fold arrow are one unit (`.head-actions`); the name keeps at least 180 px, and when the row is
  too narrow the badges / button go to a second row. Section heads are a darker light blue `#e2ebf6`
  (owner, 2026-12-07: they blended with the background).
- **Roster rows (owner, 2026-12-05):** no green U/O level badge for now (the green "O" was taken for
  attendance; L / not certified / pending badges stay). Under each name a white outline button
  "Mark absent" (icon `user-round-minus`), or "Mark present" (`user-check`) once marked absent
  (`roster.markAbsentShort/markPresentShort`); the Present button on the right shows only while
  attendance is pending. The "Place taken..." line under a full section is gone.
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
  **List page design** (owner's picture, 2026-12-07): "Back to roster", title + icon, "Line · Dec 7,
  2026 · Day shift"; white "Questionnaires" card, "n of m answered" on the right; table Team member
  (name, ID under) | Section (stations under) | Questionnaire | Status (amber "To answer") | blue
  "Answer questionnaire ->"; info box "When a questionnaire is needed" (`eval.when1/2`).
  **"Section Certification Form"** (owner's pictures, 2026-12-07; `certForm.title`): the questionnaire
  page AND the roster's certify pop-up share `jspf/cert-form-head.jspf`: clipboard in a light square +
  title, a light blue person card (name, section, stations; grey pill on the right: "No certification
  for this section" / "Assessment waiting for approval" / the questionnaire kind; the questionnaire adds
  "ID · date · shift"), info lines, then "How does this person perform on this job?" as a heading under
  a rule (`.cert-form .rating-help`). Pop-up foot: pending hint as an info line, blue "Save assessment"
  (clipboard-check) + slate "Skip" (`step-forward`); "Close, assess later" slate (`door-exit`, drawn for
  ASPIRE). **One person: no Skip button** (owner: same as Close). Don't put form radios in `.area-card`
  (its input rule styles radios).
  **Signature box** (owner's picture, 2026-12-07; `jspf/signature-pad.jspf`, every signing form): pencil
  in a light square, title + "Sign with your finger or mouse." (`sign.here`), light blue box with a line
  to sign on (CSS only, not in the PNG), "Clear signature" link (`sign.clearLong`) on the right.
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
  the roster's drivers. Audited DRIVER_POOL, DRIVER_LINE, ROSTER_DRIVER. **Driver history** (owner,
  2026-12-10): days driven per line (confirmed roster, the person's daily mark PRESENT;
  `ReportDao.daysDriven`) are rows "Line | Forklift driver" in the worker page's "Work experience"
  and the printed record (`ReportService.daysWorked` merges them). Due diligence: no driver present at
  some time (after the shift) = gap kind DRIVER ("No forklift driver present", counted in empty spots)
  for the TL/SV leading the driver's line (`RosterService.Checked.drivers`). Local DB: `dev\migrate-local-2026-12-04.sql` (backup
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
    **Hidden on screen since 2026-12-05** (owner: "deprecated", keep the logic): the line page no
    longer shows the "Roster group" box; the code (servlet action, service, groups already set,
    the group roster) is unchanged.
    **One line of a group "Won’t run today"** (owner, 2026-12-21: MVa RAIL ROOF and MVa SUNROOF will be
    critical, share MQ4a RAIL ROOF's roster, and some days only 1 or 2 of the three run; table
    `roster_line_off` (roster, main line), `RosterService.setLineRunning`, action `lineOff` with `partLine` /
    `value` Y|N on `/roster/line`): on a group roster each main line's part shows a bar (`.line-off-bar`,
    the line's head kept visible by `js/roster-view.js` only for it) with "Won’t run today" (asks first) /
    "Runs today". A line off (`RosterSection.isLineOff`, its sublines too): not checked (no empty spot,
    critical, unplaced; `isNeeded()` replaces "active and not optional" in coverage %, People required and
    the empty-roster count), sections greyed, no add box, and every way of placing refuses it
    (`requireQualified` / `mayWork`, `roster.lineOffNoPlacing`). Refused while anyone is placed on it
    (`roster.lineOffHasPeople`, names listed: move or remove them first; my choice, not asked) and for the
    last line running (`roster.lineOffLast`: that is "Line won’t start now"). TL/SV of the roster or
    ADMIN; per roster (date + shift), never carried to the next day; audited ROSTER_LINE_OFF. The group's one
    forklift card is unchanged. Local DB: `dev\migrate-local-2026-12-21c.sql` (backup
    `aspirelocal-2026-12-21-before-roster-line-off.zip`). 283 unit tests + Tomcat check.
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
  (`.section-status`, one badge per person, NO names since 2026-12-05 (owner; name = tooltip,
  driver card too); clock-in time under the name),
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
  later updates an existing list mark. Local DB:
  `dev\migrate-local-2026-12-05.sql` (backup `aspiredb-2026-12-05-before-attendance-list.zip`).
  **Second version (owner's design, 2026-12-05; replaces the "Attendance by line" cards below):**
  three sections. (1) **"Regular attendance"** = ONE table of everyone on the user's started
  rosters, Employee | Line (the section's line, sublines by name) | Section | Attendance | Mark
  attendance (Present + Absent); filters Search (employee), Line, Team leaders (the section line's
  TL on the shift, `RosterSection.managerName`; "No team leader"), Attendance status; sortable
  headings (name default, line, section, attendance); all in `js/attendance.js`, no reload, kept
  in the browser tab; a tap comes back to that row (`#att-emp-<id>`). No "Mark all present" button
  on the page any more (servlet action kept). **Forklift drivers** placed on those rosters are
  rows too (the Attendance status column was removed 2026-12-11, owner: the table ran off to the right; the
  filled Present / Absent button and the status filter still show it) (owner, 2026-12-05; `Person.driver`, Section column "Forklift driver" with a truck;
  Line = the line(s) they drive for, listed once per driver; action `markDriver` ->
  `DriverService.setAttendance`, i.e. every roster of the date + shift). **Tick several**
  (owner, 2026-12-10; `js/att-bulk.js`, action `markMany`, `pick` = `a:<assignment>` / `d:<driver
  row>` / `f:<employee>`): a tick box per row (+ "select everyone shown" in the heading, skips rows
  the filters hide) in both tables, bar "n selected · Mark selected present / absent"; each person is
  saved by their own button's rule, refusals listed (`attendance.bulk*`). Employee names stay on
  one line from 1200 px. (2) **"Empty rosters"** = rosters with nobody placed,
  not started or won’t start now: a card each (chevron opens its sections, "Shares roster with",
  tag, white "Open roster"); the Line filter applies. (3) **"Employees without a roster"** as before
  but ONLY the shift's assembly department (AM Assembly = day, PM Assembly = night,
  `AdpEmployeeParser.shiftFromDepartment`; `markUnplaced` refuses others) and no Department
  filter or column (owner, 2026-12-05).
  **Owner's design (2026-12-05):** "Attendance by line" = filters Search (line or employee),
  Roster status (draft / confirmed / not started), Attendance (pending / present / absent) in
  `js/attendance.js` (no reload; kept in the browser tab with the folds); one folding card per
  started roster (chips "n present / n pending / n absent", Open roster, Mark all present) with
  a table Employee | Section | Status | Mark attendance (Present + Absent always shown, the
  current one filled green / red); then "Rosters not started" (and "won’t start now") with Open
  roster. "Employees without a roster" (count) = server-side filters `?fq=` (name or employee
  ID, IDs not shown), `dept` ("none" = no department), `fatt`, Clear filters, sortable Employee /
  Department, batches (`AttendanceServlet.freeList`, pager). Every tap sends `back` = the same
  address, so filters and batch stay. 215 unit tests + Tomcat page check.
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
- **Part produced video** (owner, 2026-12-10: "on the roster page, on top of the layout, not too
  invasive", then "1.5x bigger"): a card (300 px; 225 px below 1100 px) in the top right of the roster's
  picture panel with the MAIN line's spinning 3D part; still until pointed at / tapped, loops, muted;
  minus = shrink to a "Part produced" chip (remembered in the tab; `js/part-video.js`).
  **Upload** (ADMIN, line page card "Part produced", EVERY line, sublines too): table `line_part_video`
  (one per line, BLOB, `content_type`), `PartVideoService` / `PartVideoDao` / `PartVideoServlet`; an MP4
  video ("ftyp" box) or a still PNG / JPEG picture (owner, 2026-12-10: "maybe possible to add simple
  png"), checked by content, at most 20 MB; replace / remove (asks first); audited LINE_PART_VIDEO
  ("part video|picture added|replaced"). A subline without its own shows its main line's
  (`PartVideoService.shown`; its line page says so); on the roster each line picture page gets the card
  of ITS line (`partMedia` map by page line, `js/part-video.js` follows the page shown). A picture is a
  plain `<img>` in the same card. Served at `/parts/video?line=&v=` (stored content type) to anyone
  signed in, WITH byte ranges (206 / 416; iPads only play videos served in pieces), cached a day (v =
  upload time). Local DB: `dev\migrate-local-2026-12-10c.sql` (backup
  `aspiredb-2026-12-10-before-part-videos.zip`), then `-10d.sql` (content_type; backup
  `aspiredb-2026-12-10-before-part-pictures.zip`); DASH No. 1's sample uploaded through the screen.
  252 unit tests + Tomcat page check.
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

## Warnings (owner, 2026-12-05; built, 234 unit tests + Tomcat page check)

`WarningService`, `WarningImportService`, `WarningDao`, `model.Warning`, table `warning`;
`/warnings` (list: search, kind, status, sortable, batches; "n waiting to be served"),
`/warnings/new` (SV), `/warnings/warning?id=` (detail, serve, cancel, print),
`/warnings/signature?id=` (worker's drawing), `/warnings/import` (HR/ADMIN; `?sample=1` = sample
CSV made from 5 active operators). Side-bar group "Warnings" (file-warning) and the home "People"
group / tile are LAST (owner, 2026-12-05: at the bottom of the menu).
- **Kinds:** DISCIPLINARY and NEGLIGENCE (issued by an SV) share ONE ladder; ATTENDANCE (from HR's
  file only) has its own. **Levels fixed** (owner: nobody picks): VERBAL counseling, FIRST, SECOND,
  THIRD written, TERMINATION = the step after the highest non-cancelled warning of that ladder with
  an incident within `WARNING_COUNT_MONTHS` (setting, seeded 12, range 1-60) before the new
  incident; TERMINATION stays TERMINATION.
- **SV scope = shift** (team members have no home line; like planned absences): people of the SV's
  own shift or with no shift. An SV issues to OPERATOR / TL only, never to themselves. Reason, date
  of incident (not future) and plan for improvement required.
- **Serving** (TO_SERVE -> SERVED, guarded): the plan (editable, required); the worker either says
  agree / does not agree (required) + optional comment and signs on the screen (PNG kept in
  `warning.worker_signature`, served only to people who may see the warning), or **refuses to sign
  with a reason** (required); the SV signs (`signature` table, `SignatureParam`). Audited
  WARNING_ADD / WARNING_SERVE / WARNING_CANCEL / WARNING_IMPORT.
- **Cancel** (HR / ADMIN, note required, any status but cancelled): kept, no longer counts.
- **Edit / Delete while TO_SERVE** (owner, 2026-12-07; `WarningService.update/delete`, `mayChange`,
  `Warning.isCanChange`, actions `update` / `delete` on `/warnings/warning`, pop-ups `#edit-dialog` /
  `#delete-dialog`): HR / ADMIN any; an SV one they could serve (own shift or no shift), NOT one from
  HR's file. Edit = kind (disciplinary / negligence; HR's stay attendance), date of incident, reason,
  plan (optional on HR's); the level is worked out again with this warning left out
  (`WarningDao.highestLevel(..., exceptId)`); later warnings keep their levels. Delete = the row is
  REMOVED (only unserved ones; my choice), audit WARNING_DELETE keeps kind, level, date and reason; a
  deleted HR row can be imported again. Audited WARNING_UPDATE (what changed). Served =
  `warning.servedNoChange`. 241 unit tests.
- **No new warning while one waits** (owner, 2026-12-07; `WarningDao.olderToServe`): an SV cannot ADD a
  warning for a person who has one TO_SERVE (`WarningService.issue` refuses `warning.previousNotServed`;
  the issue form shows `warning.previousToServeNew` with a link to the oldest one and its Save button is
  disabled) until it is served, cancelled or deleted. HR's file is not blocked (my choice), so
  **served in order** still applies: a warning cannot be SERVED while an earlier one (smaller id) of the
  person is TO_SERVE (`Warning.getOlderToServeId`; the page shows `warning.previousToServe` + link instead
  of the serve form; service `warning.servePreviousFirst`). 242 unit tests.
- **HR file** (owner: one row = one warning, "may change"): columns in `WarningImportService`
  (`ID_NAMES`, `DATE_NAMES` (ISO, M/d/yyyy, M/d/yy), optional `TYPE_NAMES`, `TEXT_NAMES`); rows
  added oldest incident first at the next attendance step; unknown / terminated IDs skipped and
  listed; a row already imported (SHA-256 fingerprint in `warning.import_key`) creates nothing.
  Logged in `adp_import` (kind WARNINGS). Upload only (no drop folder yet).

## Trainings (owner, 2026-12-05; built)

`TrainingService`, `TrainingDao`, `model.Training`, `model.TrainingCert`, tables `training`,
`training_cert`, `station_training`; `/trainings` (list), `/trainings/training?id=` (rules,
stations, certificates, Edit / Record pop-ups), `/trainings/cert?id=` (detail, approve / reject,
void, print). In the Certifications side-bar group (graduation-cap).
- **Training types** (TRAINING or ADMIN): name (en, optional es / ko), description, valid for
  1-120 months (empty = never expires), passing score 0-100 % (empty = pass / fail), approved by
  NONE (valid at once) / SV (of the person's shift) / QUALITY / TRAINING (another training manager),
  "needed by forklift drivers" (`driver_yn`), active. Code made up from the name. Seeded (01): Forklift
  driving (36 months, drivers), CO2 welding, Brazing inspection, Aluminum buffing, CO2 inspecting
  (12 months), all 80 %, approver NONE. Audited TRAINING_ADD / TRAINING_UPDATE.
- **Score box** (owner's picture, 2026-12-07; `.score-field` in `trainings/training.jsp`, `js/score-check.js`):
  "Enter score" with a "%" end and an info line "Passing score: 80%. Scores below 80% are saved as Not
  passed."; while typing, a score under the passing score turns the box light red with a red warning
  (`training.scoreBelow`: "out of 100, e.g. 100, not 10"). A warning only: it can still be saved.
- **Certificates** (recorded by TRAINING only, who signs): score under the passing score = FAILED
  (kept); passed = ACTIVE, or PENDING when an approver is set (one PENDING per person + training);
  expires = training date + validity; a new ACTIVE supersedes the old one. Approver signs to approve,
  note to reject; nobody decides their own. Void: TRAINING or QUALITY, note. Audited
  TRAINING_CERT_ADD / _APPROVE / _REJECT / _VOID. Worker page shows a "Trainings" card.
  `CertificationService.saveSignature` now also allows QUALITY and TRAINING.
- **Stations need trainings** (owner: "applied to the operator of that section"; ADMIN, section page
  table "Trainings each station needs", `SectionServlet` action `trainings`, audited
  STATION_TRAINING): a section with a station needing a training (`TrainingService.needsTrainings`)
  works like a critical one: only people U/O on the section (`roster.trainedNotQualified`) AND holding
  every needed training valid on the work date (`roster.missingTraining`), in every way of placing
  (`RosterService.requireQualified` / `mayWork`); its add box offers only that pool
  (`RosterDao.qualifiedPool` filters by holders), "No certified people are available" and "Certify
  T/M" as on critical sections.
- **Forklift drivers** need a valid `driver_yn` training: not placed when the roster starts,
  "Place" and spare "Replace" refused (`drivers.noTraining`).
- List (owner, 2026-12-05): an icon per built-in training (`Training.getIcon`: forklift, flame,
  scan-search, disc-3, scan-eye; others graduation-cap), blue "Open" and an "Edit" pop-up on every
  row (TRAINING / ADMIN; `training-form.jspf` takes `tfp` = id prefix), "+ New training" on top.
- **Counted everywhere** (owner, 2026-12-10; `TrainingDao.needs` -> `Needs`): a section needing
  trainings has a minimum like a critical one, and a U/O there counts as qualified only while holding
  every training valid. Coverage finder: such people are listed apart, "Certified U or O, missing a
  training (not counted)" with "Missing training: X"; the section shows "Needs training: X" and a
  "Training needed" tag. Single points of failure: these sections are listed too (graduation-cap tag),
  counts = holders only (`CoverageDao.qualifiedPeople`). Training matrix: column pill with the
  trainings, cell of a U/O without them marked "!" (orange edge, `Cell.isUntrained`, not counted),
  minimum shown for them (`Column.isHasMinimum`). ILUO analysis: "critical sections short" includes
  them, holders only. Versatility ranking and the I/L/U/O counts stay certifications only (my choice).
- Local DB: `dev\migrate-local-2026-12-05d.sql` (backup `aspiredb-2026-12-05-before-warnings-trainings.zip`).
  No HR or Training manager user exists locally: ADMIN sets a role on the Users screen.

## New hires (owner, 2026-12-05; built, 237 unit tests)

`HireService`, `HireDao`, `model.NewHire`, `model.HireFollowup`, `model.HireTraining`, tables
`hire_followup`, `hire_training`, `hire_training_attendee`, `hire_training_file`; `/newhires` (list),
`/newhires/hire?id=` (one person, printable), `/newhires/trainings` (sessions; `?new=1` opens the
New session pop-up, `data-open-on-load` in `js/open-dialog.js`), `/newhires/training?id=` (one session),
`/newhires/file?id=` (a PDF, shown inline). Side-bar group "New hires" (user-plus) just before
Warnings; home "People" group (last) gets "New hires" with "n follow-ups waiting for you"
(`HireService.dueForMe`, TL/SV). Who sees (owner): TL, SV (own shift or no-shift people only),
Training Manager, HR, ADMIN; QUALITY and operators no. Nobody sees their own entry.
- **List** = ACTIVE operators/TLs hired within `NEW_EMPLOYEE_DAYS` (90), plus up to 30 days more
  while a follow-up is still open; **only AM Assembly or PM Assembly hires** (owner, 2026-12-21; ADP
  department, case and extra spaces ignored, `AdpEmployeeParser.shiftFromDepartment` in
  `HireService.list`, so also the report, follow-ups due, home card and training attendee picker; one
  person's page still opens, e.g. from a past training session); filters search, shift, show (all / follow-up due / no training);
  columns 30 / 60 / 90-day follow-up state and initial training (number of sessions).
  **Sortable headings** (owner, 2026-12-07; `?sort=&dir=`, `NewHiresServlet.SORT_KEYS` name, hired
  (default, newest first), shift (no shift last), f30 / f60 / f90 (most urgent first: overdue, due,
  upcoming, done, then date), training (sessions); ties newest hire, then name).
  **"Generate report"** (owner, 2026-12-07; `/newhires/report`, `newhires/report.jsp`): the same
  people, filters and order as ONE landscape table (person, ID, department, shift, hired; each
  follow-up's due date, state and both parts: rating, who, when, comment; training sessions with
  date, topic, PDFs attached); filters used under the title; printed date + printed by; browser
  print / save as PDF (no library). 238 unit tests.
  **Graphs** (owner, 2026-12-07; `model.NewHireStats`, `jspf/hire-report-graphs.jspf`, plain HTML/CSS)
  on the report, first printed page: tiles (people, with initial training + %, follow-ups overdue,
  done), "Follow-ups by status" (one split bar per milestone, done green / due yellow / overdue red /
  upcoming grey, legend), "Ratings given" (bars), "Hires by month" (columns, `hire.monthShort`).
  Follow the report's filters. **Redrawn from the owner's picture (2026-12-07):** heading "New-hire
  training & follow-ups"; 4 white tiles with an icon in a light square (overdue tile light red, red
  number); cards Follow-ups by status (bars Overdue brick red / Due yellow / Upcoming pale grey-blue /
  Done green, numbers centred, legend "Done (0)" when empty), Ratings given (count pills), Hires by
  month (blue columns, "August–December 2026"). Also on the **New hires list** as a folding section
  above the filters (`details.hire-graphs-fold`, OPEN at first (owner, 2026-12-07), a fold by hand
  remembered in the browser tab by `js/details-remember.js`, `graphsInFold` hides the inner heading).
  Print CSS keeps it on page 1. **"Hires by month" shift list** (owner, 2026-12-07): All shifts / each
  shift / No shift (only shifts with hires; hidden when just one), switches column blocks in place
  (`NewHireStats.getMonthsByShift`, same months for every shift, `jspf/hire-month-cols.jspf`,
  `[data-month-shift]` in `js/chart-sizes.js`). "Add people" lists (session page + New session pop-up) show name +
  hire date only (no employee ID), "No training yet" at the right edge.
- **Printed reports: each section on a new page** (owner, 2026-12-07; print class `print-new-page` =
  break before, put on every section after the first): ILUO analysis (header + certified bar, then the
  ratio chart, then each team leader), due diligence per person (each list after the first). The new-hire
  report already breaks after its graphs; the other reports are one table each.
- **Blank first printed page fixed** (2026-12-07): a named landscape page (`page: record` / `matrix` /
  `layouts`) on an inner box made the browser print an empty portrait page 1; now the whole document
  takes that page (`html:has(...)` rule at the end of `css/app.css`), for every landscape printout.
- **Follow-ups at 30, 60, 90 days** (owner: comments + rating + signatures): two parts each,
  **supervisor** (since 2026-12-07, owner: "only those directly linked to that SV" = the AREA SV of a
  line + shift where the person was marked PRESENT in the last 30 days, `HirePage.getSupervisors`,
  refused `hire.notYourSv`, nobody = `hire.noSupervisor`; was any SV of their shift) and **a team
  leader who worked with them** (my choice:
  the effective TL of a line + shift where the person was marked PRESENT on a roster in the last 30
  days, `HireService.RECENT_DAYS`). Each part = rating On track / Needs support / Concern + comment +
  the writer's own drawn signature; written once (guarded `... IS NULL`), audited NEWHIRE_FOLLOWUP.
  Opens 7 days before the day, overdue 7 days after (`HireFollowup.OPEN_DAYS_BEFORE / GRACE_DAYS`;
  my choice). Done = both parts; the pill shows the worse rating. Terminated people: no writing.
- **Home call to action** (owner, 2026-12-07; `jspf/hire-due.jspf`, `HireService.dueList/writeMany`,
  POST `/newhires/followups` = `HireFollowupsServlet`, `js/hire-due.js`): a TL / SV with follow-up parts
  to write gets a "New-hire follow-ups" card under Shift attendance ("n to write", red "n overdue", the
  first 5 people with follow-up + due date, "+ n more"), and "Write follow-ups" opens ONE pop-up with
  every part due (overdue first, then oldest due date): rating + comment per person, ONE signature for
  all. Blank rows stay for later; a half-filled row refuses the whole save (`hire.bulkRowIncomplete`);
  each row is saved through `writeFollowup` (same checks, audit), failures listed (`hire.bulkSavedSome`).
  The servlet works the due list out again (the form never decides who writes what). 243 unit tests.
  **Card layout (owner's picture, 2026-12-07):** icon square, title + grey "n to write" pill, line under
  it, blue "Write follow-ups" (pencil); table Team member | Milestone | Due date ("Nov 12, 2026") |
  white "Write" per row (opens the pop-up at that person, `data-hire-row-target`), grouped under an
  ORANGE "Overdue · n" band (`alarm-clock`) and a light amber "Due · n" band (`calendar-clock`). No red.
  **Folds** (owner, 2026-12-10): the card is a `<details open data-remember="home-hire-due">`; tap the head
  or chevron to hide the table, remembered in the browser tab (`js/details-remember.js`); the Write
  button in the head opens the pop-up without folding.
- **Initial training sessions** (owner: one session, many people; recorded by Training Manager, HR,
  ADMIN): date (may be ahead = a planned slot), topic, trainer (optional), note; attendees ticked from
  the recent hires (no-training ones marked) or looked up (`/roster/people`, HR allowed); PDFs:
  Attendance list / Test results / Other, at most 10 MB, checked by content (`%PDF-`), stored as
  BLOB; removing a file hides it (kept). Untick "Session took place" = cancelled (kept, no longer
  counts). Audited HIRE_TRAINING_ADD / _UPDATE / _ATTENDEE / _FILE.
- Local DB: `dev\migrate-local-2026-12-05e.sql` (backup `aspiredb-2026-12-05-before-new-hires.zip`).

## Quality defects (owner, 2026-12-11; built, 262 unit tests + Tomcat page check)

`QualityService`, `QualityDao`, `model.QualityDefect`, `QualityServlet`, `jsp/quality/*`, tables
`quality_defect`, `quality_defect_line`, `quality_occurrence`, `quality_picture`, `quality_leader_sign`,
`quality_worker_sign`; `/quality` (list: search, line, show mine / to sign, sortable, batches),
`/quality/new`, `/quality/defect?id=`, `/quality/signoff?occurrence=` (tablet), `/quality/picture?id=`,
`/quality/signature?id=`. Side-bar group "Quality defects" (clipboard-x) after Certifications; home item
in "Training & qualifications" ("n defects need your signature").
- **Recorded by QUALITY (or ADMIN)**: category + type (see second round), the line(s) (main lines and sublines; a subline counts only
  its own sections), date it happened, description, pictures. Everyone signed in may look.
- **Recurrences**: "It happened again" = a new occurrence (date, description, pictures) = a NEW sign-off
  round; the defect never closes (owner).
- **Leader signatures, both shifts** (owner): per occurrence × line × shift, the line's effective TL and its
  area SV each sign with their own account and drawn signature (`signature` table, `SignatureParam`);
  "Not assigned" when nobody leads it.
- **Team members sign on the tablet** (owner: both shifts' crews): once the TL/SV signed, "Have team
  members sign" lists the people working NOW on that user's lines (marked present, placed on a section of
  those lines, roster not "won’t start now"), unsigned first; each draws a signature (PNG in
  `quality_worker_sign`, one per person per occurrence). The defect page shows, per line + shift, the crew
  expected (first roster on or after the occurrence's date, within `QualityService.CREW_DAYS` = 14) and who
  still has to sign.
- My choices (not asked): pictures optional, PNG / JPEG, at most 10 × 10 MB, checked by content; title and
  lines editable by QUALITY/ADMIN; a TL/SV must sign before asking workers; anyone working now may sign even
  if not on the expected crew. Audited QUALITY_DEFECT_ADD / _UPDATE, QUALITY_RECURRENCE, QUALITY_PICTURE,
  QUALITY_LEADER_SIGN, QUALITY_WORKER_SIGN.
- **Second round (owner, 2026-12-11; replaces the free title):** **Defect category + Defect type** from fixed
  lists (`QualityDefect.CATEGORIES`, texts `quality.cat.*` / `quality.type.*`; the owner's table with "Misset
  component", "Cold weld nut", "Cold weld stud", spot welding "Cold weld"); the type is the defect's name on
  screen. A **description is always required**. Per occurrence: **"Where was it found?"** (PLANT = at AJIN
  production floor, SALES, CUSTOMER = KGA, HMMA; `quality_occurrence.found_at`) and **"Possible root cause"**
  (required, my reading: only Section was marked optional). Optional **section** (of a line ticked; its
  stations in brackets, "Line: Section 1 (A01, A10)", owner 2026-12-11) then **station** (of that section) on the defect (`js/quality-form.js` narrows the lists; server checks).
  New-defect form order (owner, 2026-12-11): lines, section, station, date, where found, **category + type
  just before the description**, root cause, pictures (`jspf/quality-kind-fields.jspf`, flags `qKindLater` /
  `qKindHere`); the "Edit defect" pop-up keeps category + type at the top.
  Pictures shown big (grid of 340 px tiles). **Edit or discard at any time** (QUALITY / ADMIN): edit the
  defect (category, type, lines, section, station) or an occurrence (date, found, description, root cause),
  remove a picture (hidden, kept), discard a recurrence (note, at least one must stay) or the whole report
  (note; status DISCARDED, kept, nobody asked to sign, list "Show: Discarded reports"); all refused on a
  discarded one. Audited QUALITY_DEFECT_UPDATE / QUALITY_DEFECT_DISCARD / QUALITY_PICTURE. **Printable record**
  `/quality/record?id=` (defect page "Print record") and `?line=` (list page "Print line record" once a line
  is filtered; a main line includes its sublines; only that line's TL / SV places and team members; discarded
  ones left out): landscape, one defect per page, every occurrence with pictures, TL / SV table (line, shift,
  role, who, when, drawing), team members (who, ID, where worked, when, asked by, drawing), still to sign.
  List filter Category; search = number, lines, section, station, descriptions, root causes; sort by type =
  the lists' order. Local DB: `dev\migrate-local-2026-12-11b.sql` (backup
  `aspiredb-2026-12-11-before-defect-categories.zip`; old test defect set to CO2 / Excessive spatter, root
  cause "Not recorded ..."). 264 unit tests + Tomcat page check.
- **Critical defects: later roster additions sign too** (owner, 2026-12-11; built, 265 unit tests):
  `quality_defect.critical_yn`, "Critical defect" tick box on the new / edit form (QUALITY / ADMIN; audited
  "made critical" / "no longer critical"). On the NEWEST occurrence of a critical defect, besides the first
  crews, EVERYONE who worked (present + placed) on its lines from the occurrence's work date until today must
  sign, only on its section when the defect has one (`QualityService.crews(..., newest)`,
  `QualityDao.working(..., sectionId)`); they show "Added later" in "Still to sign" (`Person.isLater`), and the
  TL / SV's home count and tablet page include them. Orange "Critical" tag on the defect page, list and printed
  record. **Roster page notice** (every defect, critical or not; `QualityService.toSignOnRoster`, attribute
  `qualityAsks`, under the roster header): "Quality defects to sign: <type> #n: names" for people on THIS
  roster still to sign the newest occurrence, "Have them sign" (tablet page) for the TL / SV who signed.
  My choices (not asked): no time limit, section only when set, newest occurrence only, critical is a tick
  box (not derived from critical stations). Local DB: `dev\migrate-local-2026-12-11c.sql` (backup
  `aspiredb-2026-12-11-before-critical-defects.zip`).
- Local DB: `dev\migrate-local-2026-12-11.sql` (backup `aspiredb-2026-12-11-before-quality-defects.zip`).
  Test defect #1 (2 occurrences) and #2 (discarded) were entered through the screens.
- **Floor trainings** (owner, 2026-12-11; built, 269 unit tests + Tomcat page check): the side-bar group is now
  "Floor trainings" (icon `hard-hat`, `floor.*` texts) with **Quality** (`/quality`, the defects above, title
  "Quality floor trainings") and **General** (`/quality?kind=GENERAL`, e.g. "No overstacking"), plus "Record a
  defect" / "New general training". Same tables (`quality_defect.kind_code` QUALITY / GENERAL, `title`; category,
  type, `found_at`, `root_cause` empty for GENERAL, DB check `ck_qd_kind`), same flow: lines, optional section /
  station, critical tick, TL / SV signatures, tablet sign-off, "Give the training again" (= recurrence, "Round n"),
  edit, discard, printed record (`?line=&kind=`), roster notice, home item ("Floor trainings"). A general one =
  title (required, 200) + date + description + pictures. **Who records** (owner): QUALITY = QUALITY / ADMIN;
  GENERAL = QUALITY / ADMIN / TRAINING / HR (`QualityService.mayRecord(user, kind)`, checked again on every
  change once the record is read). The kind never changes. Servlet `QualityServlet.kind(req)`; request attribute
  `kind` drives the side-bar current entry; JSPs use `qGeneral`. Local DB: `dev\migrate-local-2026-12-11e.sql`
  (backup `aspiredb-2026-12-11-before-floor-trainings.zip`); general training #3 "No overstacking" entered on
  Cva S/OTR through the screen.
  **Form tweaks (owner, 2026-12-11):** "Select all lines" tick box above the line list (`data-ql-all`,
  `js/quality-lines.js`: ticks the lines shown, half-ticked when some are, then fires a change so the section
  list follows); hint now "Tick every line it concerns." (the subline wording removed); the section / station
  lists no longer run off the screen on an iPad (`.quality-kind select` width 100 %).
- **Factory photos + Picture list** (owner, 2026-12-11): the 3D pictures sit on a light rounded tile (rows
  without a picture get the same tile around their line icon) and the texts are bigger (titles 24 px, lines
  18 px, headings 28 px; smaller below 1100 px). Last blocks of `css/app.css`.
- **Picture list, every background and look** (owner, 2026-12-21): each 3D picture (home rows, Daily roster,
  Shift attendance, Shift overview, follow-ups due) sits on a faint white rounded tile (white 60 %, no more
  "multiply") that hides what is left of a cut-away background; a row with a line icon gets the same tile.
  Factory photos keeps its stronger tile; Simple icons is unchanged. Last block of `css/app.css`.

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
- **ADP "Daily Attendance Total" (owner's sample 2026-12-21, `db/Daily Attendance Total -1day.xls`, real
  people: kept out of git by `.gitignore` `db/*.xls`):** an Excel .xls, one row per clock-in, columns Position ID,
  File Number (blank for temps), Payroll Name, Work Department, Department Description, Shift (630a-315p ...),
  Date, Time In, Time Out, Total Hours, Pay Class, Position Status. **No Associate ID.** Owner's decisions:
  (1) people are found by the **ADP Position ID**: the employee report gets an optional `Position ID` column
  (`AdpEmployeeParser.COL_POSITION_ID`), stored in `aspire_employee.position_id` (unique; blank keeps what is on
  file; a Position ID moving to someone else is taken from the first person, with a note; twice in one file =
  the second row skipped); `AdpPunchParser` uses the Associate ID column when present and filled, else Position
  ID (`EmployeeDao.findByPositionId`); File Number only in the old layout without either. (2) It comes **twice a
  day, same day** (06:40 / 18:40), as planned. (3) **Apache POI 5.2.5** (poi + poi-ooxml, Apache 2.0, licenses in
  `WEB-INF/licenses`) reads .xls / .xlsx: `util/ReportFile` turns the first sheet into CSV text (cells as Excel
  shows them), so both ADP imports (upload pages and drop folder) take .csv, .xls, .xlsx and nothing else
  changed; an unreadable Excel file = `import.badExcel` (folder: `.failed`). `log4j2.component.properties`
  keeps POI's logging quiet. All 384 rows of the sample read, every one by Position ID. Open: the employee
  report must get the Position ID column before clock-ins match anyone.

## Audit log screen (owner, 2026-12-11; built, 268 unit tests + Tomcat page check)

`/admin/audit` (ADMIN, read only; `AuditServlet`, `AuditDao.search/actors/actions`, `model.AuditRow`,
`admin/audit.jsp`; side bar Users > "Audit log", icon `history`): filters User (people who appear in the log,
plus "ASPIRE or not signed in" = actor empty), Action (codes in the log), From / To (default the last 7 days,
inclusive; swapped dates are put the right way round), Search details (details, record kind, typed sign-in ID);
lists and dates send themselves; sortable When (default newest first) / User / Action / Record; batches 10/20/50
in SQL. Columns When | User (name + ID, "Typed ID: X" for failed sign-ins, "ASPIRE (automatic)") | Action |
Record ("ROSTER #3") | Details (English, the record). Test `AuditDaoTest`.

## Reports (read only)

- **ILUO analysis** (owner, 2026-12-07; `/reports/iluo?area=&shift=` (moved from `/certs/analysis` to
  the Reports group the same day), `IluoAnalysisService`, `IluoAnalysisServlet`, `reports/iluo.jsp`,
  `jspf/iluo-bar.jspf` (now unused); everyone signed in, printable). Filters area (0 = lines in no
  area; a subline follows its line) and shift (lists send themselves). **Overall = certified vs not
  certified PEOPLE** (owner): base = ACTIVE operators of the shift chosen + no-shift ones (all when no
  shift); certified = U/O on a section of the lines shown (`Result.getCertified/Uncertified`). Tiles:
  certified, not certified, expiring soon, critical sections short; one bar certified vs not. Then a
  FOLDING SECTION PER TEAM LEADER (per shift; the effective TL from the management matrix, sublines
  follow the line above; "No team leader" last; area SVs named; header = Ratio, lines, critical short)
  with a row per line: I / L / U / O certifications, qualified people, sections, **Ratio = qualified
  people / sections** (owner: "1 person per section", comparable across lines and TLs; a TL = lines
  summed; under 1.00 amber), training matrix link; a Total row. No level bar per line (owner).
  **"Ratio by team leader" chart** (owner, 2026-12-07; above the TL sections): a column per TL section
  (same order), height = ratio, dashed green line at the healthy ratio `IluoAnalysisService.HEALTHY_RATIO`
  = 3 (fixed in code, not a setting); green at or above it, blue below; top = the next whole number
  above the highest ratio, at least 4; a column jumps to that TL's section; scrolls sideways when many.
  Terminated people never count here nor in the training matrix (both read ACTIVE employees only).
  **Header and level columns (owner's pictures, 2026-12-07):** title + subtitle, white outline "Print";
  an "Operator qualifications" card (n active operators; certified + GREEN one-decimal % pill
  "Qualified on at least one section" | not certified + grey pill), an ORANGE "Critical sections short"
  card ("11 of 11", orange only when > 0; the TL header's critical-short tag is orange on this page too),
  and a "How counts are calculated" info box (replaces the intro). The "Expiring soon" tile is gone.
  I / L / U / O columns = letter badges, a light tint down each column, grey zeros, numbers above zero in a
  pill of the level's colour. **Greens since 2026-12-11** (owner's picture; scoped `.iluo-table .lv-*`, last
  blocks of `css/app.css`): I light mint (dark green text), L light green, U green, O dark green, mint row tint.
  **Pie** (owner, 2026-12-11): the first card is "Certified vs. not certified people" with an SVG pie (green /
  grey; `stroke-dasharray` attribute on a circle, pathLength 100) beside the two numbers + percents; the
  separate split bar section was removed. Counted like the versatility
  ranking (ACTIVE certs of ACTIVE operators, active sections and lines, not expired); a line on a
  shift counts that shift's people plus no-shift people, so with every shift shown a no-shift
  person appears under each shift's TL (the plant tiles count each cert once). My choices (not
  asked): who may see, the columns, critical short = U/O people of that shift below `min_qualified`.
  Bars sized by `js/chart-sizes.js`. Test `IluoAnalysisServiceTest`; 240 unit tests.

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
  Printed landscape (`@page matrix`). **Owner's picture (2026-12-07):** full-width page; light blue
  heading rows, line names centred over their sections with a divider between lines (`.mx-start`), a
  Shift column, names blue and bold, striped rows, critical columns cream with an orange "Critical"
  pill (footer pink, red when below), no employee ID column and the Shift column only when all shifts are
  shown, no "people with no shift on record are included" line (owner, 2026-12-11), each level as a pill (`.mx-pill`; O dark green, U light green,
  L yellow, I grey; plain system font so "O" is not drawn small), last column "Qualified sections".
  **Ratio health bar** in the header (`ReportService.Matrix.getRatio/getRatioState/getRatioPercent`):
  people qualified on at least one section shown / sections; bar 0-4 with ticks at 2 and 3; 3 and up
  green "Healthy", 2 to under 3 yellow "Low", under 2 red "Critical" (`RATIO_GOOD/WARN/SCALE`).
  `/reports/expiring?line=` = ACTIVE certs expiring within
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
- (Plain look, owner 2026-12-21: on the solid pills the badge uses `img/critical-plain.svg`, a white gear with the
  "!" in its hole; the colour mark made all white was a blob.)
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
- **Line page design** (owner's picture, 2026-12-05; `admin/line.jsp`, `jspf/layout-editor.jspf`):
  header = name + status pill, "Model: X · Part type: Y" (and the line above), "Print layout" and
  "Edit line" (pencil) on the right; white cards with an icon heading (`.line-card`): Sublines,
  Sections ("+ Add section" on the right), Line layout (also on the area picture page). Line
  layout: "Image source" + "Save image source", "Edit source layout" link when the picture is
  another line's, a colour key (this line's stations blue / other line's grey), and the station
  list per section headed "Section 1 stations · n of m stations marked", "Mark box" / "Move box"
  outline buttons and "Remove box" as quiet text (`.text-button`). Icons `pencil`, `external-link` added.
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
  section ("Show on layout" removed 2026-12-03, owner: deprecated). Pictures are centred; line pictures at most 1100x640 px
  (the frame `.layout-stage` carries the same 1100 px cap, fix 2026-12-05: wide pictures had a
  frame wider than the picture, so boxes drifted to the right; checked in headless Edge;
  hardened 2026-12-07: `js/layout-map.js` `fitStage` sets the frame to the picture's shown width
  on load / resize / zoom, and the editors (`picRect`, `layout-marker.js`) measure on the picture
  itself, not the frame and its border. Cva F.APR's boxes were checked against the original
  picture: they are STORED off to the right (saved before the fix), so they are re-placed
  with "Move box", not by code);
  boxes fairly solid; every box always shows its name on top: station name ("S101") on
  line pictures, line name on area pictures). Roster list (owner, 2026-12-01): area pictures shown open;
  pointing at (or tapping) a line shows a card with its roster status, the same badges as
  the table (`jspf/roster-status.jspf`; every main line, `overview(..., allLines)`), people
  count and "Open roster" (not on greyed-out lines: status only); the card stays while the mouse moves onto it. Corner mark on each
  line box: green tick = roster confirmed (the whole box green too), yellow alert = not yet
  (owner, 2026-12-04: yellow, not red, to keep red rare). **Empty section = yellow box** (owner,
  2026-12-10; `OverviewRow.getEmptyLines`, class `has-empty`): a line (main line or subline box)
  with a section of its own, or of a line under it, empty at some time gets a yellow box and the
  warning mark instead of the tick, even once started. (Until 2026-12-03 the home page pictures did the
  same (owner, 2026-12-01) for the running shift if the person works it, else their first
  led shift today ("Roster status: Day shift, date" above the pictures).
- **Shifts** (confirmed 2026-11-24): Day 06:30-18:30, Night 18:30-06:30.
- **Shifts and breaks screen** (owner's picture, 2026-12-07; `admin/shifts.jsp`, `ShiftsServlet`): a white
  card per shift (sun / moon, name, time pill), ONE table English | Spanish | Korean | Starts | Ends |
  Duration | In use | bin, one "Save day shift" (action `saveShift`, `ShiftService.saveShift`, all or
  nothing, a problem names the break, only changed breaks audited SHIFT_BREAK_UPDATE). "+ Add break"
  opens a pop-up (action `add`). **Delete break** (bin, pop-up; action `delete`,
  `ShiftService.deleteBreak`, row removed, audited SHIFT_BREAK_DELETE) is REFUSED when a roster ran
  through that break (`roster_break_run`, part of that day's record): untick "In use" instead (my choice).
- **Areas screen** (owner's pictures, 2026-12-07; `admin/areas.jsp`, `js/area-lines.js`): amber banners
  (shift assignments needing a supervisor, lines in no area); card "Areas and supervisors" (sun / moon
  headings, names only in the lists, "Unassigned" or a supervisor who left = amber box, "No longer
  active" under it; Layout = green "Uploaded" / "Not uploaded" / "Same as", "Edit layout" link; footer
  hint + Save areas); card "Add area" (one row); card "Lines in each area" (factory icon, search + area
  filter without reload, hidden rows still saved; main lines bold, sublines "└" with "Inherits X" in
  italics; supervisor columns: name, amber "Needs reassignment" when they left, amber "Unassigned";
  footer "Supervisor assignments come from Areas." + Save lines). Same saving as before.
- **Line leaders screen** (owner's picture, 2026-12-07; `admin/leaders.jsp`): one white card; search (no
  reload, `js/row-filter.js`) + area + model lists (these reload as before); sun / moon headings
  (`ShiftService.nightMap`, request attribute `night`); each main line and its sublines boxed together
  (one `tbody.lead-group` each); names only in the lists; empty main line = amber "Unassigned" with a
  person icon; empty subline = "Follow parent line" with a link icon + "Current leader: ..." (amber
  "Unassigned" when none); a subline with its own TL = blue "Assigned directly"; "Supervisor: ..."
  under each (from the area). Icon + amber edge follow the list as it changes (`js/pick-state.js`,
  `.pick-wrap`). Same saving as before.
- **Forklift drivers screen** (owner's pictures, 2026-12-07; `admin/drivers.jsp`): big forklift heading;
  card "Driver pool | n drivers" (add row with search icon, table Driver (name + ID under) | Shift (sun /
  moon) | Assigned lines as chips (or "Spare") | "Remove from pool" in dark red); card "Drivers by
  line" (search + All assignments / Missing a driver / Fully assigned, no reload; empty = amber "No
  driver assigned" with an icon; footer hint + Save drivers). Same saving as before.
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
- **Release pipeline** (owner, 2026-12-11; IT to build it): branches `main` (work), `test` and `prod` on
  GitHub (created from a6b179b). Flow main -> test -> prod by merge + push; each push to `test` / `prod`
  should build and deploy to that server. Plan for IT in README "Branches and releases", with the tool
  options (suggested: GitHub Actions + a self-hosted runner on an internal server; else Jenkins, else a
  scheduled pull script; IT decides and checks runner pricing). Never push to
  `test` or `prod` unless the owner asks.

Settled 2026-12-03 (owner): an SV may approve an assessment they recorded (`ALLOW_SELF_APPROVAL` = Y).
Settled 2026-11-30 (owner): lunch Day 10:30-11:15, Night 22:30-23:15.
Settled 2026-11-24 (owner): shift times; punch report by 06:40 / 18:40; assessments per
section (no station checks); critical per station; probation `NEW_EMPLOYEE_DAYS` = 90.
**Settings screen** (`/admin/settings`, `SettingsService`): ADMIN edits app_setting values,
each checked (range or Y/N), audited `SETTING_UPDATE`; names/help in 3 languages
(`setting.<KEY>`, `.help`). **Owner's picture (2026-12-07):** jump list of groups on the left, a white
card per group (`SettingsService.GROUPS`: Certifications & approvals, Versatility ranking, New hires &
warnings, Rosters & planned absences, Sign-in security (incl. IDLE_TIMEOUT_MINUTES, not in the picture),
ADP & clock-ins), a row per setting: name + tag, help, worked example (first shift's start:
"6:30 AM shift → due at 7:00 AM", absence times, clock-in window; `SettingsService.examples`) | box +
unit (`settings.unit.*`); versatility = I / L / U (100 %, fixed, "Baseline") / O boxes + "An O section
counts 1.5×"; yes/no = Allow / Don’t allow; one "Save changes". **Tags "In use" / "Pending"**
(`Setting.isInUse`): IMPORT_POLL_MINUTES is Pending until IT sets `aspire/adpImportDir`;
PUNCH_EARLY/LATE_MINUTES until a clock-in file was ever imported (`PunchDao.any`); the reason shows
under it. Every other setting is In use. **Settings sits at the bottom of the side bar, just above
the language menu** (ADMIN; no longer in the Users group).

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

Phase 11 (planned absences + weekend schedule) added and built 2026-12-05, see below.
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
     **Trimmed (owner, 2026-12-11):** the "Edits and marks" group (edits, punch overrides, marked absent),
     "Not qualified on critical", "Open questionnaires" and "Signed as TL" are no longer shown (table, person
     page lists and badges); `Row.isAttention` = rosters + gaps other than not-qualified; person page reads
     `getShownGaps` / `getShownCerts`. The service still works them out (unused).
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
11. **Planned absences and weekend line schedule** (owner, 2026-12-05; **built 2026-12-05**, 222 unit
    tests + Tomcat page check; local DB `dev\migrate-local-2026-12-05b.sql`, backup
    `aspiredb-2026-12-05-before-phase11.zip`). Decided (owner):
    - **Weekend per shift** (owner, 2026-12-05): day shift = the Saturday and Sunday day shifts;
      night shift (a shift running past midnight, `PlanDao.isNight`) = the Friday and Saturday night
      shifts (work date = the evening it starts), so Sunday night is a working shift.
      `PlanDao.isWeekend(date, night)`, `isDayOff(conn, date, shift)`. Holidays: both shifts.
    - **Days off** = the shift's weekend and the **plant calendar** (holidays and shutdowns, ADMIN,
      `/admin/calendar`, menu Plant structure > "Plant calendar", `CalendarServlet`,
      `admin/calendar.jsp`, table `plant_day_off`; add a range of at most 60 days with a reason,
      remove = a normal day again; audited PLANT_DAY_OFF). **Per shift with a reason since 2026-12-07**
      (owner: "mark a normal weekday as holiday or cancel production, e.g. severe weather"):
      `plant_day_off` key = work date + shift, `reason_code` HOLIDAY / SHUTDOWN / WEATHER / OUTAGE / OTHER
      (`PlanDao.REASONS`, texts `plan.off.<code>`; OTHER needs the note `reason`), shifts ticked in
      the form (`plan.pickShift`), no past dates (`plan.past`). ADMIN only, also from the weekend plan's
      Day view: **"Cancel production"** on a working day (pop-up: reason, note, shifts; action
      `cancelProduction` -> `PlanService.addHolidays`) and **"Back to normal production"** on such a day
      (action `restore` -> `removeHoliday`, `plan.restored`). Rosters already made for those shifts
      become "won’t start now" unless someone is marked present or the roster is confirmed (left
      running, named, `plan.daysOffLeftRunning`); restoring does NOT restart rosters already paused
      (their TL taps "Line started"). Calendar cells show an orange tag per shift off (one tag when
      every shift shown has the same reason, `CalDay.isAllOffAlike`, sun / moon from `Calendar.night`).
      Local DB: `dev\migrate-local-2026-12-07.sql` (backup `aspiredb-2026-12-07-before-calendar-per-shift.zip`).
      On a day off lines are **not running by
      default**: at the shift start (`startShiftRosters`, `PlanDao.isDayOff`) every line NOT on the
      plan gets a NOT_RUN roster ("won’t start now", no alarms; audit ROSTER_NOT_RUNNING "day off,
      not on the weekend plan"). A line that runs anyway: the TL taps "Line started · Set roster"
      as before (**no flag**).
    - **Weekend plan** (`/roster/weekend?date=&shift=`, menu Daily roster, home item for SV/ADMIN;
      `WeekendPlanServlet`, `roster/weekend.jsp`, `PlanService`, `PlanDao`, table `line_run_plan`):
      the **SV ticks the lines of their areas for their shift** (`user.leads`), ADMIN any main line
      (roster-group members left out). **Calendar** (owner's pictures, 2026-12-05; replaced the date
      box + day-off chips): `?view=month|week|day&date=&shift=<code>|all` (default month; SV = own
      shift, ADMIN = all), toolbar Today / ‹ › / title / shift list / Month-Week-Day / Plant calendar;
      grid Sunday first (`PlanService.calendar`, `CalDay`, `CalEntry`). Per day + shift: blue
      **"Normal Production Day"** when more than half of the user's lines run, else an ORANGE chip
      (month: the names in one line; week: "n lines running" + one name per row) with the running
      lines in the owner's order **LQ2 > NX4a > MQ4a Dash > CVa > MVa**, then A-Z
      (`PlanService.PRIORITY` = words all in the name, e.g. "mq4a"+"dash"); none running = nothing.
      A line runs = its roster runs (not NOT_RUN); no roster yet = every line on a working day, the
      planned ones on a day off. All shifts shown = sun / moon icon before the text. Tap a day (or a
      chip, or the week view's big number) = Day view: one card per shift with the summary and the
      tick boxes (days off only; working day = `plan.workingDay`). **Day view cards (owner's picture,
      2026-12-07):** sun / moon + shift name; a working day = light blue band "All lines run as usual"
      (or "n of m lines running") + blue "Normal production" pill, the planning note under it; a day
      off = "Weekend" or the reason tag, live "n of m lines planned to run", "Select the lines...",
      search box + filter (all / planned / not planned), table Runs / Line / Roster (plain text),
      pages of 10 with Previous / Next and Save (`js/plan-table.js`; hidden rows still sent; the Runs
      heading box ticks the rows shown). **Past days and legend (owner, 2026-12-07):** days before the
      running work date (`CalDay.isPast`, `firstPlannable`) show their chips GREY (read only); the Day
      view title has a "Past day" / "Current day" / "Future day" tag (`isCurrent`); under the calendar a
      legend card (`.cal-legend`): Line schedule (most lines run blue, only listed lines orange, no lines
      run outline, past day grey) | Weekend shifts (each shift shown with sun / moon and its weekend) |
      "Select a day to plan which lines run." `ui:datePattern(t, iso, key)`
      formats dates with a pattern from messages (`plan.cal.monthTitle`, `dow`, `short`,
      `shortYear`). Icons `chevron-left`, `sun`, `moon` added. Only days off (`plan.notDayOff`) and not before the running work date
      (`plan.past`, read only). Saving after the rosters exist: a NOT_RUN roster now planned starts
      (`runsAfterAll`); a running roster un-planned becomes NOT_RUN (`markNotRunning`) unless
      someone is marked present or it is complete (left running, named in the message). Audited
      LINE_RUN_PLAN.
    - **Planned absences** (`/roster/absences`, menu Daily roster + home item, TL/SV/ADMIN see;
      **SV and ADMIN record and cancel**; `AbsencesServlet`, `roster/absences.jsp`,
      `js/absence-form.js`, `AbsenceService`, `AbsenceDao`, `model.PlannedAbsence`, table
      `planned_absence`): kinds **Arrive late** (arrival time), **Leave early** (leaving time),
      **Out and back** (from / back at), each on one work date + shift (default the person's own),
      and **Whole day(s)** (first / last date, at most 60). An SV records people of their own shift
      or with no shift (`absence.otherShift`). Times inside the shift, no past dates, no overlap
      with another absence of the person (`absence.overlap`). Cancel = status CANCELLED (kept).
      Audited ABSENCE_ADD / ABSENCE_CANCEL. List = a week back to 120 days ahead, ACTIVE only.
      **4-hour slots** (owner, 2026-12-05, "may change"): arrive / leave / out / back only every
      `ABSENCE_SLOT_HOURS` (setting, seeded 4, range 1-12) from the shift start, inside the shift
      (days 10:30 AM, 2:30 PM; nights 10:30 PM, 2:30 AM). The form's time boxes are lists
      (value = minutes from the shift start, clock time per shift in `data-t-<shift>`,
      `AbsenceService.slots()`; `js/absence-form.js` relabels on shift change); the shift list
      defaults to the recorder's own shift. Server: `onSlot` -> `absence.badTimes`. **Out and back
      = ONE slot long** (owner, 2026-12-05): one "Time out" list of windows from a slot to the next
      (4 h: only 10:30 AM–2:30 PM days, 10:30 PM–2:30 AM nights, so it is chosen already,
      `data-pick-single`); the server sets back = from + step (any "back" sent is ignored).
      **Excuses** (owner, 2026-12-05; `planned_absence.reason_code`, `PlannedAbsence.REASONS`, texts
      `absence.reason.<code>`): Doctor’s appointment, Immigration appointment, Personal, Other;
      required (`absence.pickReason`); "Other" opens a text box, required (`absence.otherNeedsNote`,
      kept in `note`; other reasons store no note). List column "Reason". Older rows: no reason.
      Local DB: `dev\migrate-local-2026-12-05c.sql` (backup `aspiredb-2026-12-05-before-absence-reasons.zip`).
    - **On the roster: their spot shows empty then** (`RosterService.sections` loads
      `AbsenceDao.forShift` onto `RosterEntry.getAbsences`; `count()` skips people `isAwayAt` the
      time when counting present people; absence edges are cuts in `gaps()`), so the empty-spot and
      critical checks see the gap; "Nobody placed" is not affected. A yellow note under the name
      (`jspf/absence-text.jspf`: "Arrives 9:00 AM", "Leaves 3:00 PM", "Out 10:00 AM–12:00 PM",
      "Day off (planned)"). **Whole days off are left off the copied crew** (`copyCrew`, counted as
      skipped).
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
  the tooltip), Worker / ID, Line / section, Level, Status (centred, smaller tag on one line), Open; the
  Expires column was removed (owner, 2026-12-11)), `/certs/worker`, `/certs/assess` (pick section, then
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
- **Style sheet address carries its version** (2026-12-11: Chrome kept an old `css/app.css`, so the ILUO
  pie drew black): `RequestSetupFilter` sets `cssVersion` = the file's last change time; every `<link>` to
  app.css (`top.jspf`, `signin.jsp`, `error.jsp`) adds `?v=${cssVersion}`. A new page with its own `<head>`
  must do the same. (Scripts are not versioned yet.)
- **No `style="..."` in pages, nor inline `<script>`:** the Content-Security-Policy (`RequestSetupFilter`,
  `default-src 'self'`) makes the browser ignore them. Sizes worked out on the server go in data
  attributes and a script sets them (`js/chart-sizes.js` `data-size` / `data-size-prop`,
  `js/progress-bar.js`). Screenshots of a saved page miss this: add the same policy as a
  `<meta http-equiv="Content-Security-Policy">` to the saved copy before checking (bug found 2026-12-07:
  the new-hire graph bars had no size in the browser).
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
  has no heading (home-head removed) and no alert table any more.
  **Owner's picture 2026-12-05 (second; replaces the cards described next):** "Needs attention" is
  a white STRIP at the bottom of the Daily roster card (`jspf/needs-attention.jspf`, included in
  `.hero-tile` in `home.jsp`, no longer in `top.jspf`): info icon "Needs attention" | "10 overdue
  rosters · 42 unfilled positions" (· "n employees absent"), orange links (roster list / that
  roster), each with a YELLOW icon before it (owner's picture, 2026-12-05: icons only, same layout):
  `calendar-clock`, `scan-user` (new: person in scan corners), `user-round-minus`; the info icon
  yellow too. AJIN logo bigger (2026-12-05): closed side bar mark 44 px wide, open logo 170 px. Nothing wrong (`attentionOk`) = green strip "Congratulations, no alerts". The Daily
  roster button is blue again. "Shift attendance" (`jspf/shift-attendance.jspf`) = smaller white
  card under it, "17 pending" orange / "All marked" green.
  **Owner's picture 2026-12-07:** "Needs attention" wording BLACK, icons orange-gold `#d18b0a`. Shift
  attendance: "n pending" in a light orange pill (green when all marked), "x of y marked on your
  rosters" with the percent at the right, a PROGRESS BAR again (`data-progress`, `js/progress-bar.js`
  now included by the card), then "n of m attendance lists complete:" with a green chip per roster
  where everyone is marked (`AttendanceList.getComplete()` / `getToMark()`, links to the roster; 8
  shown, "+ n more"; "none yet"). **Empty rosters count as absent** (owner, 2026-12-07): a roster
  not started or with nobody on its sections (e.g. cleared; not "won’t start now") adds one ABSENT
  person per non-optional section to the card's total, NEVER to "marked" (owner: Meadows showed 100 %
  with empty rosters), so they show as pending until someone is placed (`AttendanceList.getHomeTotal/
  HomeMarked/HomeAbsent/HomeListCount`, `LineList.getEmptyPlaces`); the empty rosters count in "n of m
  lists complete"; a line "n absent, including m sections on empty rosters" (`attendance.homeEmptyAbsent`). The attendance list page itself is unchanged. The 3D pictures
  overdue.png / absent.png are no longer shown (attendance-list.png still is, styles 2 and 3).
  **Owner's design 2026-12-05 (first, history):** both cards have ORANGE numbers, icons `calendar-clock` (orange)
  and `square-dashed`, white outline buttons "Review rosters" / "View staffing"; "Due at 7:00 AM";
  "6 lines affected · 21 employees absent" (one line = its name). Then a full-width **"Shift
  attendance"** card (`.att-home`, after the two cards, also when nothing needs attention): big
  `user-check` icon | "17 pending" (or "All marked", green), "3 of 20 marked on your rosters", a
  progress bar (`data-progress`, `js/progress-bar.js`) | blue "Mark attendance" (white "Open
  attendance list" when all are marked) -> `/roster/attendance`. **Owner, 2026-12-21:** the bar of the
  Shift overview card (`home-overview.jspf`, `.ov-att`) is in parts (`data-parts`, same script):
  green present, red absent (`AttendanceList.getAbsent`, people only), grey empty spots (sections of
  empty rosters); the bare track = still pending. A key with the three numbers sits under it
  (`.ov-bar-key`, texts `home.barPresent` / `barAbsent` / `barEmpty`), so lists "complete" only
  through absences no longer look all good. CSS: block "Shift attendance bar in parts" at the end of `app.css`.
  **Owner, 2026-12-21 (later):** the Daily roster tiles take the owner's picture colours (overdue pale red,
  dark red icon / number / label; unfilled pale yellow, absent pale blue, both navy; glass backgrounds a
  red / yellow tint). Each card ends with a solid full-width button (`a.ov-cta`, arrow on the right):
  "Check roster" (`home.checkRoster`; TL / SV with overdue rosters: "Review overdue rosters",
  `home.checkOverdue`, to the roster list) and "Review attendance" (`home.reviewAttendance`), which
  replaced the "n of m attendance lists complete" line and its menu. The button colour follows the home
  background (`--ov-btn` / `--ov-btn-ink`): navy by default and Sky, Sunrise orange, Sparky and Factory
  photos logo yellow with navy text, Golden hour coral, Iridescent violet, Sky glass white with blue text,
  Plain look: a deep shade of the page colour picked in the look menu (white = black, Cloud gray slate,
  Sky blue, Lavender violet, Sage green, Warm sand brown). CSS: block "Shift overview buttons" at the end of `app.css`.
  (Older:) The Daily roster card is light
  blue with a white outline "Open roster". In home styles 2 and 3 the overdue, staffing and
  shift attendance cards show the owner's 3D pictures (`img/home/overdue.png`, `absent.png`,
  `attendance-list.png`, originals in `design/img-originals/home/`, replaced by the owner's new
  versions 2026-12-05; web copies trimmed to 260 px high) instead of the line icons (style 1). Icons `printer`, `pencil`, `external-link` added to `icon.tag`. Language menu has a
  globe icon, the "me" menu a person icon; top bar and time bar made shorter (owner, 2026-12-04;
  last block of `css/app.css`).
- **Home page styles, now TWO** (owner, 2026-12-10; replaces the notes below on styles 2, 3 and 4):
  **1 "Simple icons"** (default) and **2 "Picture list"** = what was the style 4 preview (Shift overview
  cards, the owner's new 3D icons, light blue page; CSS keeps the class `icons4`). The old picture list
  and the picture tiles were DISCARDED (code removed from `home.jsp`). `HomeServlet.retired`: a saved 3,
  or `?style=3|4`, now means 2 (no migration; `employee.home_style` CHECK still allows 1-3).
  **Same layout for both** (owner, 2026-12-10: "copy the layout of picture list, the only difference is
  the simple icons"): both get the light blue page, Shift overview cards, the flat New-hire follow-ups
  table (no head button) and the group cards (`home-grid icons4`, plus `simple` for style 1); style 1
  shows line icons in the pictures' places (`team-clock`, `user-check`, `user-plus`, the menu icons;
  `.ov-pic.ov-icon`, `.hire-due-icon.line`). The old Daily roster hero card, Needs attention strip and
  Shift attendance card are no longer shown (`needs-attention.jspf`, `shift-attendance.jspf` unused).
  **Side bar time card (owner's picture, 2026-12-10; `top.jspf`):** open = shift name big on top, the 3D
  sun / moon beside the date and the big time, start | track | end, then a white outlined "Test time";
  closed = the time only (no picture, no clock). Card colour (owner, 2026-12-10): day shift light yellow,
  night shift blue, both with a shadow, in any case (`timebar day|night`; a moved test time only turns
  the "Test time" button orange).
  **Weather on the time card** (owner's picture, 2026-12-10): when the weather is known the card shows the
  sky now (the owner's background picture, day or night by the sun, not the shift), the shift name with
  the temperature in a pill ("58°F"), and the owner's 3D weather icon instead of the sun / moon
  (`top.jspf`, CSS `.timebar.wx` + `wx-day-rain` etc.; night pictures only for thunderstorms and winter,
  other nights = starry sky). Source: National Weather Service, free public API (api.weather.gov, no
  key): `WeatherService` (points -> hourly forecast -> the hour running now; NWS icon code -> 7 kinds
  CLEAR / PARTLY_CLOUDY / CLOUDY / FOG / RAIN / THUNDERSTORMS / WINTER_WEATHER), `WeatherJob` every 15 min,
  kept in memory (pages never call out; older than 3 h = not shown). JSON read by `util.Json.parse` (no
  library). **Off unless Tomcat has `aspire/weatherPoint`** = "lat,lon" (plant 32.7426,-85.2875); optional
  `aspire/weatherContact` goes in the User-Agent. **On locally since 2026-12-10** (owner approved):
  `dev\setup-local.ps1` writes weatherPoint; the contact only with `-WeatherContact` (kept out of the
  repo; set by hand in the local aspire.xml). No wash over the pictures at all (owner, 2026-12-10;
  `--wx-wash` transparent), the white text's shadow gives the contrast. Side bar folded = the time
  only, with no card background of any kind (owner, 2026-12-10).
  Dev preview (aspire/devClock): `?wx=night-rain` (any day-/night-kind; `?wx=off` = real). Pictures: originals
  `design/img-originals/weather/`, web copies `img/weather/` (icons cut out of their white background,
  256 px PNG; backgrounds 640 px JPEG; `Day_Thunderstorms.png` was a sky, so it is the day thunderstorm
  background and "3D Day Thunderstorm Icon-4" the icon). Screenshots `docs/testing/screenshots/2026-12-10-weather-card/`.
  **Page motif** (owner, 2026-12-10: "after choosing home style, a little motif at the top and/or the sides of
  the other pages, not too much"): `top.jspf` puts `<div class="page-motif m-N">` (N = session `homeBg`, set by
  HomeServlet) before `<main>` on every page but home (`isHome` set in `home.jsp`); CSS = a 170 px band at the
  top of the document behind the page (z-index -1, scrolls away), the background's picture or gradient, masked
  to fade downwards and towards the left (strongest top-right, titles stay readable); not printed.
  **Test screenshots** (owner, 2026-12-10): take them to check work, but don't store them in the project for the owner (earlier ones stay in `docs/testing/screenshots/`).
  **Home background pictures** (owner, 2026-12-10; originals `design/background/Style 1/`, web copies
  `img/bg/style1/factory-1..5.jpg`, 1920 px JPEG ~150 KB): fixed behind the home page under a light wash
  (`.home-bg`, z-index -1 inside `main.page`), one picture at a time, the next fades in every 30 s
  (`js/home-background.js`; not when the tab is hidden or "reduce motion" is on; later pictures load only
  when due). Choice in the bottom switch bar "Background: Plain | Factory photos" (`?bg=0|1`), saved on
  the person (`employee.home_background` CHAR(1), CHECK '0'-'3', NULL = default '1';
  `EmployeeDao.homeBackground/setHomeBackground`; `HomeServlet.BACKGROUNDS`). Up to 3 picture sets
  planned: add a folder `img/bg/styleN/`, a map entry and message `home.bgN`. On photo backgrounds (owner,
  2026-12-10: more contrast between the tiles and the photo) the cards get a deeper navy shadow and a
  faint outline; Daily roster + Shift attendance a clearer white-to-blue gradient, New-hire follow-ups a
  lighter one. (A yellow top line was tried and removed.) Same on Sky (gradients + shadow) and Navy
  (gradients; it keeps its own darker shadow). **Magic hour pictures** (owner, 2026-12-10, trial): '7' orange =
  the owner's enhanced `design/background/sunrise.png` (1672x941 -> `img/bg/magic/golden-hour.jpg`; the first
  `sunrise.jpg` is unused), '8' purple = `pink.jpg` (1280 px), web copies `img/bg/magic/`. **Renamed (owner,
  2026-12-10):** '7' = "Golden hour" (es Hora dorada, ko 골든 아워), '8' = "Iridescent" (es Iridiscente, ko
  무지갯빛), keys `home.bg7/8`; the gradients stay under them; headings white with a brown shadow on orange, dark plum on
  pink; look-menu swatches show the pictures. Then (owner, 2026-12-10) the Magic hour cards are frosted white
  glass (about 70 % white, blur 18 px, gradient glossy rim `::after`, top highlight), dark text kept; their 3D
  pictures use the cut-out copies (`homePicDir` includes '7' and '8'). On these three the group cards (Training & qualifications
  ...) take the follow-ups' light gradient too. Sunrise now starts with a warm orange / golden light at
  the top left (owner, 2026-12-10). **'9' Sky glass** (owner, 2026-12-10: "the Sky variant, liquid glass
  UI"): a softer blue with soft pools of light (cyan, white and sky blue only; no purple, no golden,
  owner 2026-12-10) drifting slowly (`.home-bg.grad-9::before`,
  60 s, off with reduce motion); cards = frosted see-through glass (`backdrop-filter` blur + saturate,
  bright 1 px rim, top highlight, diagonal sheen, soft blue shadow), stat tiles tinted glass, the look
  menu glass too; text stays dark navy; the 3D pictures (white backgrounds, blending fails through glass)
  are shown CUT OUT on glass (owner, 2026-12-10: "keep the background removed"; copies with the white
  removed in `img/home/glass/`, 384 px, picked by `homePicDir` set in `home.jsp`, used by `home-item.tag`,
  `home-overview.jspf`, `hire-due.jspf`; soft drop shadow). Simple icons on glass look like iOS app icons
  (owner): white line icon on a coloured rounded square with a gloss, colour per icon (`icon.tag` now puts
  `data-icon` on the svg; CSS `--tile` per `[data-icon]`). Cards on glass have glossier white edges
  (bright 1.5 px border + inset highlights). **Sharper backdrop, blurrier glass** (owner, 2026-12-10): the
  backdrop = hard-edged glossy sky-blue / cyan spheres (radial gradients stopping at 99 -> 100 %), the cards
  blur them (backdrop-filter blur 40 px, stat tiles 24 px) and have a GRADIENT rim (`::after` masked to the
  border: bright top-left and bottom-right, faint sides). **White text + iOS font** (owner, 2026-12-10: "something
  bold"): font = Apple's San Francisco via the system-font names (`-apple-system, BlinkMacSystemFont, "SF Pro..."`;
  the font file may not be served, so Windows shows Segoe UI Variable / Segoe UI), Sky glass page only; the sky is
  a DEEPER blue so white text reads, the glass is tinted (not milky), titles iOS bold 700, secondary text white
  80 %, faint text shadow; pills / bar / tick in iOS green #34c759 and orange #ff9f0a; stat tiles clear glass;
  blue app tiles (roster, attendance, training matrix, users, upload) become white tiles with a blue symbol;
  drop-down menus stay white with navy text. CSS = last blocks of `css/app.css`. **Static background on trial**
  (owner, 2026-12-10: moving bubbles may make floor people dizzy): the owner's picture
  `design/background/Liquid_Blue.png` (1672x941) -> `img/bg/glass/liquid-blue-2.jpg` (JPEG, ~200 KB); the first
  try `liquid-blue.jpg` (554 px, soft) is no longer used,
  no animation; glass tint a bit stronger for the white text. **Replaced the same day by a LAVA LAMP** (owner:
  "back to the bouncing balls, slower, more like a lava lamp"): deep sky-blue gradient + 7 glossy spheres
  (`<span class="lava lN">` in `home.jsp`, Sky glass only), each on its own slow path (45-80 s, alternate),
  rising / sinking and squashing a little, transform only; off with "reduce motion". The Liquid Blue picture
  copies in `img/bg/glass/` are no longer used. Cards later made more see-through (tint rgba(20,70,160,.10),
  blur 20 px). **Navy glass** (owner, 2026-12-10, trial): Navy ('6')
  shares every Sky glass card / text / font rule (`body:has(.home-bg:is(.grad-6, .grad-9))`) and the cut-out
  pictures (`homePicDir`), but keeps its line icons, drawn white (no coloured app tiles; those stay grad-9 only).
  (A frosted WHITE version with dark text was tried the same day and removed: with the sparks picture the owner
  wanted the see-through liquid glass with white text again.)
  Background picture on trial (owner, 2026-12-10): `design/background/Midnight navy glass waves.png` ->
  `img/bg/navy/midnight-waves.jpg` (73 KB); swatch shows it too. **Renamed "Sparky"** (owner, 2026-12-10; es Chispas, ko 불꽃; `home.bg6`). Then the owner's `sparks.png` (welding sparks
  on navy) -> `img/bg/navy/sparks.jpg` (188 KB) replaced it (midnight-waves.jpg kept, unused).
  **Factory photos in glass** (owner, 2026-12-10, trial: "I'll probably regret this"): the photo background div has
  class `photos`; the shared rules read `:is(.grad-6, .grad-9, .photos)`, the app tiles `:is(.grad-9, .photos)`;
  its light wash is now a faint dark navy one (`.home-bg.photos::after`). Factory photos is the DEFAULT background.
  CHECK '0'-'9': `dev\migrate-local-2026-12-10h.sql` (backup
  `aspiredb-2026-12-10-before-sky-glass.zip`). Local DB:
  `dev\migrate-local-2026-12-10e.sql` (backup `aspiredb-2026-12-10-before-home-background.zip`).
  **Gradients** (owner, 2026-12-10: "let's try gradient background"): codes '4' Sky (light blues), '5'
  Sunrise (cream with a logo-yellow glow to light blue), '6' Navy (AJIN navy, white headings outside the
  cards); CSS only (`.home-bg.grad-N`, no wash), `HomeServlet.GRADIENTS`, messages `home.bg4..6`. CHECK
  now '0'-'6': `dev\migrate-local-2026-12-10f.sql` (backup `aspiredb-2026-12-10-before-gradient-backgrounds.zip`).
  **Then (owner, 2026-12-10):** "Plain" removed (brought back 2026-12-11 as the new Plain look, see above); Sunrise's yellow
  stronger; '7' Magic hour orange (peach, amber, coral; dark brown headings) and '8' Magic hour purple
  (violet to plum, pink glow; white headings); CHECK '0'-'8' (`dev\migrate-local-2026-12-10g.sql`, backup
  `aspiredb-2026-12-10-before-magic-hour.zip`). The bottom switch bar is replaced by a **look menu**: a round
  palette button floating in the lower right (`.home-look`, `js/home-look.js`); hover (mouse) or tap
  (tablet; outside tap / Escape closes) opens a panel with Home page style (two pills) and Background
  (a swatch + name per choice, `.look-swatch.sw-N`). Icon `palette` added.
  **"Plain" look** (owner, 2026-12-11: "modern minimalistic, plain white background, grey and round tiles,
  black font, status buttons in this palette"): background code '0' again (`HomeServlet.PLAIN`, first in
  the look menu, `home.bg0`); unlike the others it restyles EVERY page: `top.jspf` adds `body.look-plain`
  when the session's (or page's) homeBg is '0'. CSS = last "Plain look" blocks of `css/app.css`: white
  page, no motif / home picture, cards grey `#f1f2f4` radius 20 px with no border or shadow, white tables
  and inputs inside, black text, links and icons, white side bar with a grey current pill, black main
  button, white outline buttons; status tags solid in the owner's palette: green `#3fb53b` (active,
  confirmed, present), red `#ef4651` (alarms, absent, danger), orange `#fe5e21` (overdue, critical,
  recurred), yellow `#fbbd30` with black text (pending, due), blue `#3a96db` (category, paused), grey
  `#6b7786` (draft, not running, secondary buttons). Home uses the cut-out 3D pictures.
  Font = San Francisco by name (`-apple-system`, "SF Pro ..."; Windows shows Segoe UI Variable). **Plain home
  (owner's picture, 2026-12-11):** each group (`.home-group`) is ONE white card with the heading inside, faint
  edge, soft wide shadow, radius 28 px; each row = icon on a light grey 72 px rounded tile | bold title over a
  grey line | grey chevron; dividers start after the tile; Shift overview / follow-ups cards white the same way.
  **Page colour** (owner's palette, 2026-12-11): while Plain is chosen the look menu shows "Page colour": White
  `#FFFFFF` (default), Cloud gray `#E5E9EF`, Sky blue `#CDDFF4`, Lavender mist `#DDD0F0`, Sage mist `#D5E5D9`,
  Warm sand `#EDE0CA` (`HomeServlet.TINTS`, `/home?tint=CODE&back=`, also switches to Plain); saved on the person
  (`employee.plain_tint`, NULL = WHITE; `EmployeeDao.plainTint/setPlainTint`), session `plainTint`, body class
  `tint-CODE`; on a coloured page the cards turn white. Local DB: `dev\migrate-local-2026-12-11d.sql` (backup
  `aspiredb-2026-12-11-before-plain-tint.zip`).
  **On every page** (owner, 2026-12-11: "keep the style selector hovering in all pages"):
  `jspf/look-menu.jspf`, included by `bottom.jspf` for signed-in pages; `BaseServlet.render` sets
  `lookChoices`, `lookBack` (this page's address) and, once per sign-in, the saved look into the
  session (so the page motif shows even before home is opened). A choice = `/home?bg=|style=&back=`:
  HomeServlet saves it and redirects back (`safeBack`). `js/home-look.js` lifts the button above a
  bar along the bottom of the window (roster "Add all" / "Confirm roster", layout drawing bar).
- **Home page styles** (owner, 2026-12-04, trying three; none discarded; HISTORY, see above): under the Daily roster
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
  **Daily roster and Shift attendance cards fold** (owner, 2026-12-10; `js/home-fold.js`, `data-fold-card`,
  chevron `.fold-toggle` at the top right or a tap on the title, remembered in the browser tab): folded =
  title + Open roster + Needs attention strip (alerts stay visible); attendance = title + pill + button.
  **Buttons pop** (owner, 2026-12-10): "Mark attendance" / "Open attendance list" and "Write follow-ups" are
  big solid buttons with an icon and a lifting shadow; attendance blue while pending, GREEN once all marked.
  Their PICTURES (style 4) sit bigger on a light blue rounded tile; the icons have an opaque white
  background, so no drop shadow (it outlines the rectangle), `mix-blend-mode: multiply` instead.
  **Style 4 = PREVIEW of the owner's new 3D icons** (2026-12-10; `img/home/Daily_Roster.png`,
  `Certifications.png`, ... 512x512 on white, blended into the cards with `mix-blend-mode: multiply`):
  same layout as style 2, `?style=4` kept for the session only (NOT saved: `employee.home_style` allows
  1-3; `HomeServlet.PREVIEW_STYLE`). Light blue page (`#dce7f6`, `body:has(.home-grid.icons4)`) with
  white cards and a soft blue shadow so the tiles pop (owner, 2026-12-10). **Shift overview redrawn
  (owner's second pictures, 2026-12-10):** heading "Shift overview" only (shift name + times removed,
  owner); the owner's 3D sun / moon (`img/home/dayshift.png`, `nightshift.png`; night = a shift ending
  "before" it starts) replaces the clock in the SIDEBAR time card on every page (`top.jspf`,
  `.timebar-shift-pic`; clock when no shift runs); cards white to
  light blue with a soft shadow, no divider after the picture, a big blue double chevron top right
  (`chevrons-right`) = the link; no buttons at the bottom (Open roster / Mark attendance / View lists
  gone); stat tiles keep their colours, get a shadow, icon + number on one row, label under; attendance
  = "x of y marked" + pending pill, bar, "n of m attendance lists complete" (tap = the list of lists).
  New-hire follow-ups picture 140 px high like the Daily roster's. **Top of style 4 = "Shift overview"** (owner's picture, 2026-12-10;
  `jspf/home-overview.jspf`, replaces the Daily roster hero + Shift attendance card there): heading + running
  shift; two cards side by side (roster card 1.18x wider so the tile labels fit): Daily roster (picture,
  "Due by", 3 stat tiles overdue / unfilled / absent for TL/SV linking like the old strip, tinted per kind
  from the owner's picture: peach + orange icon, lavender + purple, light blue + blue; zero = grey number; "n sections on empty rosters" or "no alerts"; Open
  roster) and Shift attendance (picture, pending pill, "x of y marked", bar, "n of m attendance lists
  complete", "View attendance lists" drop-down = every list once, done green / "n pending"; Mark
  attendance). A chevron by the heading folds both. New-hire follow-ups in style 4 = one flat table with a
  Status column (amber "Overdue" / green "Due soon"), short milestone, no head button (rows' Write). Icons trimmed by the owner and shown BIGGER than style 2 (class
`home-grid icons4`: rows 104 x 84 px, hero 200 px high, attendance 130 px; smaller below 1100 px). Plant structure, Users and HR file keep the old pictures (no new ones).
- **Less red** (owner, 2026-12-04: "so it doesn't become overwhelming"): roster status
  (`jspf/roster-status.jspf`, roster list + area picture cards) = status pill, orange clock
  "Overdue · Due at 7:00 AM" (`roster.overdueAt`), then "Empty spots: n | Absent: n" with square-dashed
  / user-minus icons on a yellow highlight, a zero in grey (no red badges). "No certified people are
  available ..." (`.notice.no-certified`) is a yellow warning, not the green notice. Roster list
  panel a bit wider (5:6 with the pictures). The roster list table has no People column (owner,
  2026-12-07): Line | Status | Open; the area-picture cards still show the people count.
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
- **Side bar replaces the top menu** (owner, 2026-12-05; `top.jspf`, CSS block "Side bar", `js/nav-menu.js`):
  the menu is a white bar on the LEFT (248 px, fixed): logo (= home), Home, then the groups
  (Daily roster, Reports, Plant structure, Users), each folding open in place (`details.side-group`;
  the group of the current page is open, the current page a light blue pill). The top bar keeps
  the time bar, language and "me" menus on one row. Below 1280 px the side bar slides in from
  the left with a menu button (☰, icon `menu`) in the top bar; backdrop / Escape close it.
  Hidden when printing. The notes below on the top menu and its tablet rules are history.
  **Round 2 (owner, 2026-12-05): icons only, no top bar.** The time bar (shift, date, progress
  track, clock, dev "Test time") and the language / "me" menus moved INTO the side bar (bottom),
  so there is no top bar any more. Closed = a 72 px strip of icons (AJIN mark, clock + time, menu
  icons, globe, person) at every screen width; open = 312 px OVER the page (was 280: the bigger
  logo cut "ASPIRE", owner 2026-12-05) (the page does not
  move). Laptop: opens while the mouse is on it, closes 0.2 s after it leaves (not while a box
  inside is in use, e.g. the Test time date). iPad: the first tap only opens it (does not follow
  the link); a tap elsewhere or Escape closes it (`js/nav-menu.js`, CSS block "Side bar, round 2").
  The menu button and slide-in backdrop are gone.
  **Certifications group** (owner, 2026-12-05): Certifications, Approvals, Coverage finder and
  Single points of failure moved out of Daily roster into their own side-bar group (`award`,
  `nav.certsGroup`, open on `/certs*` and `/coverage*`, flag `inCerts`). Trainings joined it
  (2026-12-05, `/trainings*`); a "Warnings" group (SV / HR / ADMIN, flag `inWarnings`) holds
  Warnings, Issue warning (SV) and HR attendance file (HR / ADMIN).
- **Info announcements** (owner's picture, 2026-12-07): every plain `.notice` (and `.info-box`, which
  adds a bold title line: `<div class="info-box"><ic:icon name="info"/><div><strong>Title</strong><p>Text</p></div></div>`)
  is a light blue rounded box with a blue info icon on the left (`img/icons/info.svg` via CSS
  `::before`; no inline styles). `.notice.warn` and `.notice.no-certified` keep their colours, no icon.
  User page: "Shift set by ADP" info box; operators get a "Password" card (lock icon, "Operators don’t
  sign in." + how to set one); the "Supervisor and lines led are for team leaders only" note is gone.
- **Page headings with icons** (owner, 2026-12-05): every page `<h1>` starts with its menu icon
  (`<ic:icon name="..."/>` inside the h1, blue, CSS `h1 > svg.icon:first-child`); not on sign-in,
  error, print pages, the roster page and the worker page (own header designs). Table headings
  (`thead`) are a darker blue `#d3e1f3`. Signature pad "Clear" has the `eraser` icon.
- **Planned absences list** (owner, 2026-12-05): filters Search (employee, ID, reason note,
  recorded by), Kind, Reason, Shift (whole days match any shift); sortable When / Employee /
  Absence / Reason / Recorded by (`AbsenceService.SORT_KEYS`, default When); batches 10/20/50
  (`AbsenceService.page`, in memory like `ApprovalList`).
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
  The ASPIRE logo is lined up with the middle of the AJIN USA logo (owner, 2026-12-07;
  `js/signin-align.js`, on load and resize, side-by-side layout only; only moved down, so on
  short screens it stays just under the language buttons).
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
- **IT installation manual** (owner, 2026-12-12; same layout as the uniform app's
  `Ajin_Gear_Installation_Manual.pdf`): source `docs/handoff/ASPIRE_Installation_Manual.html`, PDF printed by
  `docs/handoff/make-pdf.ps1` (Edge, no library). 11 sections + cover with 4 pending decisions (clock-in data,
  test environment + pipeline, weather outbound call, sign-in accounts; my choice of the four). Update it (and
  reprint) when tables, settings, Tomcat entries, jobs or the install steps change.
