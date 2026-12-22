# ASPIRE: AJIN Staffing, Placement, Instruction, Records & Evaluation

**Status:** phases 0-6 built and tested (plant structure, sign-in, ADP employee import,
certifications with team leader and supervisor signatures, daily roster with rotations,
lunch cover and end-of-shift questionnaires, management matrix, settings, clock-in import,
coverage finder, single points of failure, reports: line training matrix, expiring
certifications, worker record with days worked), then lines not running and shared crews
(phase 7), overtime planning with the stay-over alarm (phase 8) and the team leader /
supervisor due-diligence report (phase 9) and the worker versatility ranking (phase 10);
both read only, no new tables (phase 10 adds three settings, VERSATILITY_O_PERCENT, VERSATILITY_L_PERCENT and VERSATILITY_I_PERCENT). Not yet deployed: owner review of the MVP first.

## What it does

ASPIRE is an in-house web app for production. It tracks:

- which worker is certified on which **section**, at which ILUO level (I, L, U, O);
- who worked where and when each shift (daily roster, rotations, lunch cover);
- how new hires are doing (end-of-shift questionnaire during their 90-day probation);
- who can cover a critical section during an absence.

It will produce a training matrix per line and a certification record per worker,
both printable for IATF 16949 audits (Phase 6).

- **Users:** team leaders (TL), supervisors (SV), Quality and ADMIN sign in with their
  employee ID and a password. Operators don't sign in.
- **Screen languages:** English, Spanish and Korean.
- **ADP data:** comes in as scheduled CSV reports. No ADP API, no paid services, no SSN
  or birth date stored.

## Technology

| Item | Value |
|---|---|
| Deployable | One WAR file, `aspire.war`, separate from the uniform app (no shared tables or code) |
| Server | The existing Apache Tomcat that hosts AJINUSA MES (target Tomcat 8.5/9, Servlet 3.1, `javax.*`) |
| Java | Built for Java 8 or later |
| Database | **MySQL 8.0 or newer** (IT, 2026-12-19; was planned as Oracle): its own database, InnoDB, **`utf8mb4`** (needed for Korean), plus the people shared with AJIN Connect (see "Database") |
| Libraries in the WAR | jBCrypt 0.4 (password hashing), Apache Taglibs JSTL 1.2.5 (page output escaping), Apache POI 5.2.5 with its dependencies (reads ADP reports sent as Excel .xls / .xlsx; Apache License 2.0, see `WEB-INF/licenses`). Tomcat provides the Servlet API. |
| Front end | Plain HTML, CSS and a little JavaScript, all served from the WAR (no CDNs) |

**To confirm with IT:** the exact Java, Tomcat and MySQL versions. If Tomcat is 10 or
later, the code must switch from `javax.*` to `jakarta.*`.

## Build

You need JDK 8 or later and Maven 3.

```
mvn package
```

The output is `target/aspire.war`. The build runs all automated tests first (196 today)
and stops if any fail. The tests use a temporary in-memory H2 database (MySQL mode), so no
database access is needed to build.

## Database

1. Create ASPIRE's database and its user in Unicode (otherwise Korean names are stored as `?`):

   ```sql
   CREATE DATABASE aspire CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
   CREATE USER 'aspire_app'@'TOMCAT-HOST' IDENTIFIED BY '********';
   GRANT SELECT, INSERT, UPDATE, DELETE ON aspire.* TO 'aspire_app'@'TOMCAT-HOST';
   -- People shared with AJIN Connect (HR & GA portal, /hrga): one database on the same server
   -- for both apps. Create it once (whichever app is installed first); DELETE is needed for roles.
   CREATE DATABASE IF NOT EXISTS hr_common CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
   GRANT SELECT, INSERT, UPDATE, DELETE ON hr_common.* TO 'aspire_app'@'TOMCAT-HOST';
   ```

   `hr_common` holds only the people (names, status, department, hire date, the one password used by both
   apps) and their roles per app. Audit log, settings and import logs stay in each app's own database.

   Server settings: `max_allowed_packet` at least `64M` (part videos up to 20 MB are kept in the database),
   `innodb_redo_log_capacity` at least `512M` (MySQL refuses one file larger than 10% of the redo log; older
   versions: `innodb_log_file_size` x number of files), the same time zone as the Tomcat server,
   `lower_case_table_names` left at the default. Text comparisons follow MySQL's default collation (not case-
   or accent-sensitive), as the app expects.
2. Run the scripts in `db/` in file-name order with a UTF-8 client, for example
   `mysql --default-character-set=utf8mb4 aspire < db\00_shared_people.sql`, then `01_schema_and_seed.sql`.
   `00_shared_people.sql` is the same file in AJIN Connect; it only creates what is missing, so it is safe to
   run again.
3. The script creates tables and reference data only (settings, shifts, lunch windows,
   ILUO levels, void reasons). Plant structure and employees are loaded through the
   app's imports.
4. After the first production run, scripts are never edited. Every change comes as a
   new numbered script (`02_...`, `03_...`) with notes on how to undo it.

### Tables

| Table | Holds |
|---|---|
| `app_setting` | Settings (certification months, probation days, roster confirmation deadline, sign-in cooldown, idle timeout, import timing); ADMIN edits them on the Settings screen |
| `shift`, `shift_break` | Shifts (Day 06:30-18:30, Night 18:30-06:30) and their lunch/break windows |
| `line`, `line_model`, `section`, `station` | Plant structure: lines and sublines (with models and part type), sections, stations (critical, buffing, welding/inspecting, taping/inspection/grinding, descriptor; each tags its section). `section.max_people`: people at a time on a roster (1, or 2 where a second person is allowed). `line.crew_with_line_id`: main lines that share one crew have one roster |
| `area`, `area_supervisor` | Areas (groups of lines by location; `line.area_id`) and each area's supervisor per shift: a supervisor manages the lines in their areas |
| `layout_image`, `layout_spot` | Layout pictures (PNG/JPEG, at most 5 MB each, stored in the database as BLOBs): one per line showing its stations, and one per area showing its building (`area.layout_from_area_id` lets two areas in one building share a picture, `line.layout_from_line_id` two lines on one floor space); `layout_marker` = autoloader symbols (where pallets go in and out, for information only) on line pictures; and the boxes ADMIN drew on them (over a station, or over a line on an area picture) |
| `hr_common.employee`, `hr_common.employee_role` | People shared with AJIN Connect: employees from ADP (name in English letters; a name ADP gives in Korean letters is also kept, for Korean screens), status, the one password, and each person's role per app |
| `aspire_employee` (and view `employee`), `leader_line` | ASPIRE's own details of each person (shift, the SV each TL reports to, home page look, ADP Position ID), and which TL manages each line per shift (management matrix). `employee` is a read-only view joining them with the shared tables |
| `skill_level`, `void_reason` | Reference lists (ILUO levels, reasons for voiding a certification) |
| `certification` | Every assessment and certification (per section, rated on quality, safety, cycle time and standard work), never deleted |
| `signature` | Signatures drawn on screen (PNG, at most 300 KB each): the team leader signs each assessment and the supervisor each approval; one signature can cover a group of certifications |
| `roster_day`, `roster_assignment`, `roster_break_run` | Daily record of who worked where and when (time slots, lunch cover); a roster can be marked "not running" (status NOT_RUN) |
| `overtime_need`, `overtime_swap` | Overtime: sections that need people of the ending shift to stay into the next shift (until its lunch), and swaps (a next-shift person moved there when nobody certified can stay), proposed by one supervisor and confirmed by the next shift's. The people who stay are `roster_assignment` rows with source OVERTIME |
| `roster_crew_plan` | Shared crews (retired 2026-12-04; kept for history): each person's planned place on each line of a shared roster |
| `roster_stop` | Times a line was stopped during a shift (from / to minutes; open = still stopped); nothing is checked while stopped |
| `roster_line_off` | On a roster shared by several lines (roster group), a line that does not run that day; its sections are not checked and take nobody |
| `forklift_driver`, `line_driver`, `roster_driver` | Forklift drivers: the driver pool, the driver of each main line per shift (drivers with no line are spares), and who drove for each line on each roster (time slots; a spare replacing an absent driver from a time) |
| `shift_evaluation` | End-of-shift questionnaires for new hires |
| `adp_import`, `clock_punch` | Import runs (employees, clock-ins, structure) and clock-in punches (each tied to a work date and shift) |
| `audit_log` | Sign-ins and every important action |
| `remember_token` | "Remember me" sign-ins (one day; only a SHA-256 hash of the browser's token) |

## Deployment (Tomcat)

1. Add the connection pool in Tomcat, for example in `conf/context.xml` or
   `conf/Catalina/localhost/aspire.xml`. The credentials stay in Tomcat, never in the WAR.

   ```xml
   <Resource name="jdbc/AspireDB" auth="Container" type="javax.sql.DataSource"
             driverClassName="com.mysql.cj.jdbc.Driver"
             url="jdbc:mysql://DB-HOST:3306/aspire?characterEncoding=UTF-8&amp;connectionTimeZone=LOCAL&amp;sslMode=REQUIRED"
             username="aspire_app" password="..."
             defaultTransactionIsolation="READ_COMMITTED"
             maxTotal="20" maxIdle="5" validationQuery="SELECT 1"/>
   ```

   The MySQL Connector/J jar must be in Tomcat's `lib` folder (the same one AJIN Connect uses).

2. Copy `aspire.war` into Tomcat's `webapps` folder.
3. Open `https://ajinmes.towamc.com:8443/aspire/health`.
   - `status: UP` (HTTP 200) means the app is running and connected to the database.
   - `status: DOWN` (HTTP 503) means the details are in the Tomcat log. The page itself
     shows no technical detail.
4. The app accepts HTTPS only. Plain HTTP requests are redirected to the HTTPS port
   configured in Tomcat. Session cookies are HttpOnly and Secure.
5. **Do not set `aspire/devClock` in production.** It exists only on developers' PCs:
   it lets a tester move the app's time with a slider to test shift deadlines. Without
   it (the normal case) the time bar under the menu only shows the real time.

**To confirm with IT:** that the `/aspire` path is free on this Tomcat.

### First-time setup, in order

1. Run `db/01_schema_and_seed.sql` (above) and deploy the WAR.
2. **Employees:** put the first ADP employee report in the drop folder (see below); no
   sign-in needed.
3. **First administrator:** set one ADMIN's password with the command-line tool (below).
4. Sign in as that ADMIN, then on screen:
   - **Structure import:** load lines, sublines, sections and stations from the
     structure CSV (template on that page; optional Model and Part type columns).
   - **Plant structure:** mark critical stations; set each section's minimum of
     qualified people per shift.
   - **Users:** give TLs, SVs and Quality their role, shift, supervisor and a password.
   - **Areas:** create the areas, pick each area's supervisor per shift, and put every
     line in an area (this is what gives supervisors their lines).
   - **Line leaders:** pick the TL of each line and subline per shift.
   - **Shifts and breaks:** check the lunch windows (seeded as confirmed by production:
     day 10:30-11:15, night 22:30-23:15).
   - **Settings:** check the values (probation 90 days, certification valid 12 months ...).

## ADP imports

ASPIRE reads scheduled ADP reports (CSV). **Birth Date and Tax ID (SSN) columns are never
read or stored.**

- **Employee report** (daily): Associate ID, Payroll Name, Position Status, Hire Date,
  Home Department Description. The shift comes from the department: **AM Assembly** =
  day shift, **PM Assembly** = night shift (other departments: set on the Users screen).
- **Clock-in (punch) report**: twice a day, available by **06:40 and 18:40** at the
  latest (10 minutes after each shift start). Columns: employee ID, clock-in time and
  (optional) date; the accepted column names are listed on the "Clock-in import" page.
  ADP's "Daily Attendance Total" (Excel .xls) is accepted as it is: it names people by
  **Position ID**, so the ADP employee report must also carry a `Position ID` column.
  Both reports may be CSV, .xls or .xlsx, uploaded or dropped in the folder.
  People on a roster who clocked in are marked present; people who clocked in but are on
  no roster are listed for the team leaders. Until it is set up, TLs mark attendance by hand.

Two ways in:
- **Upload** by an ADMIN on the "ADP import" page (file kept in memory only).
- **Drop folder (optional):** set `aspire/adpImportDir` in the Tomcat context:

  ```xml
  <Environment name="aspire/adpImportDir" type="java.lang.String"
               value="D:\adp\aspire-inbox" override="false"/>
  ```

  ASPIRE checks the folder every `IMPORT_POLL_MINUTES` (5, editable on the Settings
  screen). Imported files are deleted; files it cannot import are renamed `.failed`
  (details in the Tomcat log). Use a folder separate from the uniform app's, or give
  each app its own copy of the report: each app deletes the files it imports.

Every run is listed on the ADP import page and recorded in `adp_import` and `audit_log`.

## First administrator

Nobody can sign in until one ADMIN has a password. The employee must exist first
(employee report imported), then IT sets the password once with the command-line tool
in the WAR:

```
set ASPIRE_DB_PASSWORD=...            (database password; never on the command line)
java -cp "WEB-INF\classes;WEB-INF\lib\*;<path to mysql-connector-j jar>" ^
     com.ajinusa.aspire.util.SetUserPassword "jdbc:mysql://DB-HOST:3306/aspire?sslMode=REQUIRED" aspire_app 1234 ADMIN
```

Run it from the unpacked `webapps\aspire` folder. It asks for the new password
twice (hidden), at least 12 characters. It is recorded in `audit_log`. After
that, the ADMIN sets everyone else's role and password on the Users screen.

## Sign-in and security (summary)

- TL, SV, QUALITY and ADMIN sign in with their ADP Associate ID and a personal
  password (bcrypt). Operators never sign in. Only ACTIVE employees get in.
- After 5 failed attempts for one ID within 15 minutes, that ID waits 15 minutes
  (Settings screen). No lockout.
- Sessions are server-side, cookie HttpOnly + Secure, new session ID at sign-in,
  idle timeout 10 minutes (Settings screen; shared floor tablets). Every form has a
  CSRF token.
- Every page re-checks the person on every request (role, ACTIVE, password set), and
  what they may do on which line and shift (management matrix).
- Pages send Content-Security-Policy, X-Frame-Options DENY, nosniff and no-store.
- Every important action is recorded in `audit_log` (sign-ins, assessments, approvals,
  voids, roster confirmations and later edits, questionnaires, imports, ADMIN changes).

## Local development

See `dev\setup-local.ps1`: it builds a local H2 database (`-ResetDatabase` rebuilds it
and deletes local test data), loads FAKE employees (ADMIN 9001, SV 9002, TLs 9003/9020
day and 9021 night, Quality 9004, operators 9005 and 9010-9019) and the full plant from
`aspire-structure-corrected.csv`, and registers ASPIRE in the developer's Tomcat next to
the uniform app (it never changes the uniform app's settings). `dev\sample-structure.csv`
is a small plant to try the structure import.

## Branches and releases (pipeline to be set up with IT)

The repository has three branches (created 2026-12-11):

| Branch | What it holds | Where it should go once the pipeline exists |
|--------|---------------|---------------------------------------------|
| `main` | Day-to-day work by the owner | Nowhere automatically |
| `test` | What is being tried before going live | Test Tomcat + test schema, after every push to `test` |
| `prod` | What runs in the plant | Production Tomcat (`https://ajinmes.towamc.com:8443/aspire`), after every push to `prod` |

Release flow: work is committed on `main`, then `main` is merged into `test` and pushed
(the test server updates). Once checked there, `test` is merged into `prod` and pushed
(production updates). Nothing goes to `prod` without passing through `test`.

**Tool options** (the owner's notes, 2026-12-11; IT chooses):

| Option | How it works | For | Against |
|--------|--------------|-----|---------|
| **GitHub Actions + self-hosted runner** (suggested) | A small GitHub program (the "runner") is installed on an internal server. It connects OUT to GitHub, picks up each push to `test` / `prod`, builds and copies the WAR into that server's Tomcat. The steps live in the repository (`.github/workflows/*.yml`). | The code is already on GitHub; no inbound firewall opening; the history of every deploy is on GitHub; nothing extra to host. | Needs outbound HTTPS to github.com from that server. GitHub has announced, then postponed, a per-minute fee for self-hosted runners: IT should check the current price (the project rule is no paid services without approval). |
| **Jenkins** (free, open source) | Installed on an internal server; checks GitHub for new commits every few minutes (or gets a webhook), then builds and deploys. | Fully internal, free, very common. | One more server application for IT to install, update and secure; the pipeline lives in Jenkins unless kept in a `Jenkinsfile`. |
| **Scheduled script** (Windows Task Scheduler or cron) | Every few minutes a script on the Tomcat server runs `git pull` on the branch; if something changed, `mvn package` and copies the WAR. | No new tool at all; easy to read. | No screen showing past runs or failures; errors only in a log file; IT must look after the script. |

Whichever tool is used, the deploy step is the same: put the new `aspire.war` in Tomcat's
`webapps` (Tomcat redeploys it), or send it through the Tomcat Manager.

**For IT to decide and build:**
- The tool that runs the pipeline (see the options above). Steps on each push:
  `mvn package` (runs the unit tests; a failing test stops the release), then copy
  `target/aspire.war` to that server's `webapps` (keep the previous WAR for rollback).
- A test environment: a Tomcat (or a second context) and its own schema and
  `jdbc/AspireDB` DataSource, never the production schema. `aspire/devClock` must NOT be
  set on test or production.
- Database changes: after the first production run every schema change is a numbered
  migration script (`db/02_...`, `db/03_...`). Decide whether the pipeline runs them or a
  DBA runs them by hand on test first, then prod.
- Protect `prod` on GitHub (Settings > Branches): changes only by merge from `test`, no
  force pushes, and the build must pass.
- Secrets (database passwords, any weather contact) stay in the Tomcat context files on
  the servers, never in the repository or the pipeline's logs.

## Rollback

- **App:** remove `aspire.war` and the `aspire` folder from `webapps`, or put back the
  previous WAR. Other apps are not affected.
- **Database:** each migration script will come with notes on how to undo it. The data
  is never deleted by the app.

## Contacts

- **Owner (production / HR):** _to be filled in_
- **IT contact:** _to be filled in_
