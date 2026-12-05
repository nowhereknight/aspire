package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.dao.OvertimeDao;
import com.ajinusa.aspire.dao.RosterDao;
import com.ajinusa.aspire.dao.ShiftDao;
import com.ajinusa.aspire.dao.StructureDao;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.LineRow;
import com.ajinusa.aspire.model.RosterDay;
import com.ajinusa.aspire.model.RosterEntry;
import com.ajinusa.aspire.model.RosterSection;
import com.ajinusa.aspire.model.SectionRow;
import com.ajinusa.aspire.model.ShiftBreak;
import com.ajinusa.aspire.model.ShiftMoment;
import com.ajinusa.aspire.model.ShiftOption;
import com.ajinusa.aspire.model.UserRow;
import com.ajinusa.aspire.util.ShiftClock;
import com.ajinusa.aspire.util.UserException;

/**
 * Overtime planning and the stay-over alarm (Phase 8, owner 2026-11-30 / 2026-12-03).
 *
 * Overtime = people of the ENDING shift stay into the NEXT shift, from its start to its
 * lunch (4 hours: day people 18:30-22:30 on nights, night people 06:30-10:30 on days),
 * and leave when lunch starts. Same rules day -> night and night -> day.
 *
 *  - Planned on the ending shift's roster (/roster/overtime?roster=): which sections need
 *    overtime ("needs") and who stays. Only people currently qualified (U/O, not expired
 *    on the next shift's date) on that section, who are on a roster of the ending shift
 *    and not marked absent. A stayer = a slot on the next shift's roster, 0 to lunch,
 *    source OVERTIME, present (the next shift's roster is started if needed).
 *  - Who: before the ending shift ends, ADMIN or the ending shift's SV of the line; after
 *    it ends (until the stayers leave), ADMIN or the next shift's SV (owner, 2026-12-03).
 *  - Nobody certified can stay: an alarm, and ASPIRE suggests next-shift people certified on
 *    the section to SWAP in: they go there until lunch; the place they would have started
 *    on is taken by an ending-shift person certified there who stays instead (owner:
 *    "Ending-shift person swaps in"; none = the next shift's TL fills it). A swap is only
 *    proposed; the next shift's SV (or ADMIN) confirms it.
 *  - Reminder 1 hour before the stayers leave and an alarm from when they leave, until
 *    someone else is placed on that section from then; shown at the section on the roster
 *    and on the home page of the TL and SV of that line + shift. The pages refresh by
 *    themselves only while a reminder or alarm is on (owner: "only around the alarms").
 */
public class OvertimeService {

    private static final String NOT_ALLOWED = "roster.notAllowed";
    private static final String REGULAR = "REGULAR";
    /** Overtime ends at the next shift's lunch (its longest break); without breaks, after this long. */
    static final int DEFAULT_MINUTES = 240;
    /** Reminder this long before the stayers leave. */
    static final int REMINDER_MINUTES = 60;
    /** Swap suggestions shown per section. */
    private static final int MAX_SUGGESTIONS = 5;

    private final DataSource dataSource;
    private final Clock clock;
    private final AuditDao auditDao;
    private final RosterService rosters;
    private final RosterDao rosterDao = new RosterDao();
    private final OvertimeDao dao = new OvertimeDao();
    private final ShiftDao shiftDao = new ShiftDao();
    private final StructureDao structureDao = new StructureDao();
    private final EmployeeDao employeeDao = new EmployeeDao();

    public OvertimeService(DataSource dataSource) {
        this(dataSource, com.ajinusa.aspire.util.AppClock.INSTANCE);
    }

    public OvertimeService(DataSource dataSource, Clock clock) {
        this.dataSource = dataSource;
        this.clock = clock;
        this.auditDao = new AuditDao(clock);
        this.rosters = new RosterService(dataSource, clock);
    }

    // ================================================================ the two shifts

    /** An ending shift and the shift after it, with the overtime window on the next one. */
    static final class Hand {
        LocalDate endDate;
        String endShift;
        ShiftClock endClock;
        LocalDate nextDate;
        String nextShift;
        ShiftClock nextClock;
        com.ajinusa.aspire.util.LocalText endName;
        com.ajinusa.aspire.util.LocalText nextName;
        /** Minutes from the next shift's start when overtime ends (its lunch). */
        int until;

        LocalDateTime endsAt() {
            return endDate.atStartOfDay().plusMinutes(endClock.startOfDay() + endClock.length());
        }

        LocalDateTime windowEnd() {
            return nextDate.atStartOfDay().plusMinutes(nextClock.startOfDay() + until);
        }
    }

    /** The shift after this one (shifts in start-time order; after the last comes the first, next day). */
    Hand after(Connection conn, LocalDate date, String shift) throws SQLException {
        List<ShiftOption> shifts = shiftDao.active(conn);
        int i = indexOf(shifts, shift);
        Hand h = new Hand();
        h.endDate = date;
        h.endShift = shift;
        h.nextShift = shifts.get((i + 1) % shifts.size()).getCode();
        h.nextDate = i + 1 < shifts.size() ? date : date.plusDays(1);
        h.endName = shifts.get(i).getName();
        h.nextName = shifts.get((i + 1) % shifts.size()).getName();
        return fill(conn, h);
    }

    /** The shift before this one: this shift is the "next" one of the result. */
    Hand before(Connection conn, LocalDate date, String shift) throws SQLException {
        List<ShiftOption> shifts = shiftDao.active(conn);
        int i = indexOf(shifts, shift);
        Hand h = new Hand();
        h.nextDate = date;
        h.nextShift = shift;
        h.endShift = shifts.get((i - 1 + shifts.size()) % shifts.size()).getCode();
        h.endDate = i > 0 ? date : date.minusDays(1);
        h.nextName = shifts.get(i).getName();
        h.endName = shifts.get((i - 1 + shifts.size()) % shifts.size()).getName();
        return fill(conn, h);
    }

    private static int indexOf(List<ShiftOption> shifts, String shift) {
        for (int i = 0; i < shifts.size(); i++) {
            if (shifts.get(i).getCode().equals(shift)) {
                return i;
            }
        }
        throw new UserException("error.invalidInput");
    }

    private Hand fill(Connection conn, Hand h) throws SQLException {
        h.endClock = shiftDao.clock(conn, h.endShift);
        h.nextClock = shiftDao.clock(conn, h.nextShift);
        h.until = Math.min(DEFAULT_MINUTES, h.nextClock.length());
        // Lunch = the longest break of the shift (the short 10-minute breaks are not it);
        // the earliest one if two are as long.
        int longest = 0;
        for (ShiftBreak b : rosters.usableBreaks(conn, h.nextShift)) {
            int length = b.getEndMin() - b.getStartMin();
            if (b.getStartMin() > 0 && length > longest) {
                longest = length;
                h.until = b.getStartMin();
            }
        }
        return h;
    }

    // ================================================================ who may

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    /**
     * May plan (needs, stayers, propose swaps): until the stayers leave; before the ending
     * shift ends ADMIN or its SV, after that ADMIN or the next shift's SV (owner, 2026-12-03).
     */
    boolean canPlan(Connection conn, CurrentUser user, long rosterLineId, Hand h) throws SQLException {
        LocalDateTime now = now();
        if (!now.isBefore(h.windowEnd()) || !(user.isAdmin() || user.isSv())) {
            return false;
        }
        String shift = now.isBefore(h.endsAt()) ? h.endShift : h.nextShift;
        return rosters.canEditRoster(conn, user, rosterLineId, shift);
    }

    /** May confirm or refuse a swap: ADMIN or the next shift's SV, until the stayers leave. */
    boolean canDecide(Connection conn, CurrentUser user, long rosterLineId, Hand h) throws SQLException {
        if (!now().isBefore(h.windowEnd()) || !(user.isAdmin() || user.isSv())) {
            return false;
        }
        return rosters.canEditRoster(conn, user, rosterLineId, h.nextShift);
    }

    // ================================================================ the planning page

    /** Someone of the ending shift who could stay on a section. */
    public static final class Candidate {
        private final long employeeId;
        private final String associateId;
        private final String name;
        private final String levelCode;
        private final String where;
        private final boolean sameRoster;

        Candidate(long employeeId, String associateId, String name, String levelCode, String where,
                  boolean sameRoster) {
            this.employeeId = employeeId;
            this.associateId = associateId;
            this.name = name;
            this.levelCode = levelCode;
            this.where = where;
            this.sameRoster = sameRoster;
        }

        public long getEmployeeId() { return employeeId; }
        public String getAssociateId() { return associateId; }
        public String getName() { return name; }
        public String getLevelCode() { return levelCode; }
        /** Where they work on the ending shift ("Line: Section"). */
        public String getWhere() { return where; }
        public boolean isSameRoster() { return sameRoster; }
    }

    /** A next-shift person who could swap in, and who of the ending shift could take their place. */
    public static final class SwapOption {
        private final OvertimeDao.Qualified person;
        private final Long fromSectionId;
        private final String fromSection;
        private final List<Candidate> stayers;

        SwapOption(OvertimeDao.Qualified person, Long fromSectionId, String fromSection, List<Candidate> stayers) {
            this.person = person;
            this.fromSectionId = fromSectionId;
            this.fromSection = fromSection;
            this.stayers = stayers;
        }

        public OvertimeDao.Qualified getPerson() { return person; }
        /** Where they start on the next shift (null = not placed yet). */
        public Long getFromSectionId() { return fromSectionId; }
        public String getFromSection() { return fromSection; }
        /** Ending-shift people certified on that place, who could stay there instead. */
        public List<Candidate> getStayers() { return stayers; }
    }

    /** One section of the roster on the planning page. */
    public static final class PlanSection {
        private final RosterSection block;
        private final boolean needed;
        private final List<RosterEntry> stayers = new ArrayList<RosterEntry>();
        private final List<OvertimeDao.Swap> swaps = new ArrayList<OvertimeDao.Swap>();
        private final List<Candidate> candidates = new ArrayList<Candidate>();
        private final List<SwapOption> suggestions = new ArrayList<SwapOption>();

        PlanSection(RosterSection block, boolean needed) {
            this.block = block;
            this.needed = needed;
        }

        public RosterSection getBlock() { return block; }
        public long getSectionId() { return block.getSection().getSectionId(); }
        public boolean isNeeded() { return needed; }
        public List<RosterEntry> getStayers() { return stayers; }
        public List<OvertimeDao.Swap> getSwaps() { return swaps; }
        public List<Candidate> getCandidates() { return candidates; }
        public List<SwapOption> getSuggestions() { return suggestions; }

        private boolean swapped() {
            for (OvertimeDao.Swap w : swaps) {
                if (w.isConfirmed()) {
                    return true;
                }
            }
            return false;
        }

        /** A swap waits for the next shift's SV. */
        public boolean isSwapWaiting() {
            for (OvertimeDao.Swap w : swaps) {
                if (w.isProposed()) {
                    return true;
                }
            }
            return false;
        }

        /** Needs overtime and nobody stays (yet): red. */
        public boolean isNobody() { return needed && stayers.isEmpty() && !swapped(); }
        /** Needs overtime, nobody stays, and nobody certified on the ending shift could: the alarm. */
        public boolean isNobodyCertified() { return isNobody() && candidates.isEmpty(); }
    }

    /** The planning page of one ending roster. */
    public static final class Plan {
        private final RosterDay day;
        private final LineRow line;
        private final String endShift;
        private final String nextShift;
        private final com.ajinusa.aspire.util.LocalText endShiftName;
        private final com.ajinusa.aspire.util.LocalText nextShiftName;
        private final String nextDateText;
        private final String fromText;
        private final String untilText;
        private final boolean canPlan;
        private final boolean canDecide;
        private final boolean over;
        private final RosterDay nextDay;
        private final List<PlanSection> sections = new ArrayList<PlanSection>();
        private final Map<Long, String> sectionNames = new HashMap<Long, String>();

        Plan(RosterDay day, LineRow line, Hand h, boolean canPlan, boolean canDecide, boolean over,
             RosterDay nextDay) {
            this.day = day;
            this.line = line;
            this.endShift = h.endShift;
            this.nextShift = h.nextShift;
            this.endShiftName = h.endName;
            this.nextShiftName = h.nextName;
            this.nextDateText = h.nextDate.toString();
            this.fromText = h.nextClock.text(0);
            this.untilText = h.nextClock.text(h.until);
            this.canPlan = canPlan;
            this.canDecide = canDecide;
            this.over = over;
            this.nextDay = nextDay;
        }

        public RosterDay getDay() { return day; }
        public LineRow getLine() { return line; }
        public String getEndShift() { return endShift; }
        public String getNextShift() { return nextShift; }
        public com.ajinusa.aspire.util.LocalText getEndShiftName() { return endShiftName; }
        public com.ajinusa.aspire.util.LocalText getNextShiftName() { return nextShiftName; }
        public String getNextDateText() { return nextDateText; }
        /** Overtime from (the next shift's start, "18:30") ... */
        public String getFromText() { return fromText; }
        /** ... until (its lunch, "22:30"). */
        public String getUntilText() { return untilText; }
        public boolean isCanPlan() { return canPlan; }
        public boolean isCanDecide() { return canDecide; }
        /** The stayers have left: read only. */
        public boolean isOver() { return over; }
        /** The next shift's roster (null = not started yet). */
        public RosterDay getNextDay() { return nextDay; }
        public boolean isNextNotRunning() { return nextDay != null && nextDay.isNotRunning(); }
        public List<PlanSection> getSections() { return sections; }
        /** Section id -> "Line: Section" (for the swap rows). */
        public Map<Long, String> getSectionNames() { return sectionNames; }

        public int getNeededCount() {
            int n = 0;
            for (PlanSection s : sections) {
                n += s.isNeeded() ? 1 : 0;
            }
            return n;
        }

        public int getNobodyCount() {
            int n = 0;
            for (PlanSection s : sections) {
                n += s.isNobody() ? 1 : 0;
            }
            return n;
        }

        public int getStayerCount() {
            int n = 0;
            for (PlanSection s : sections) {
                n += s.getStayers().size();
            }
            return n;
        }

        /** Main line ids that have sections here, in order (for "tick all of this line"). */
        public List<Long> getUnitIds() {
            List<Long> out = new ArrayList<Long>();
            for (PlanSection s : sections) {
                if (!out.contains(s.getBlock().getSection().getLineId())) {
                    out.add(s.getBlock().getSection().getLineId());
                }
            }
            return out;
        }
    }

    /** The planning page for the shift after this (ending) roster. */
    public Plan plan(CurrentUser user, long rosterId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            RosterDay day = rosterDao.find(conn, rosterId);
            if (day == null) {
                throw new UserException("error.notFound.text");
            }
            Hand h = after(conn, day.getWorkDate(), day.getShiftCode());
            LineRow line = rosters.mainLine(conn, day.getLineId());
            RosterDay next = rosterDao.find(conn, h.nextDate, h.nextShift, day.getLineId());
            boolean over = !now().isBefore(h.windowEnd());
            Plan plan = new Plan(day, line, h, canPlan(conn, user, day.getLineId(), h),
                    canDecide(conn, user, day.getLineId(), h), over, next);

            // The sections (and who is on them on the next shift) as the next roster shows them.
            RosterService.RosterView v = rosters.view(user, day.getLineId(), h.nextDate, h.nextShift);
            Set<Long> needs = dao.needs(conn, h.nextDate, h.nextShift);
            List<OvertimeDao.Swap> swaps = dao.swaps(conn, h.nextDate, h.nextShift);
            Pool pool = pool(conn, day, h, v.getSections());
            Map<Long, RosterEntry> startOfNext = startSlots(conn, h);
            for (RosterSection block : v.getSections()) {
                if (!block.getSection().isActive()) {
                    continue;
                }
                long sectionId = block.getSection().getSectionId();
                plan.sectionNames.put(sectionId, block.getLabel());
                PlanSection ps = new PlanSection(block, needs.contains(sectionId));
                for (RosterEntry e : block.getEntries()) {
                    if (e.isOvertime()) {
                        ps.stayers.add(e);
                    }
                }
                for (OvertimeDao.Swap w : swaps) {
                    if (w.getSectionId() == sectionId && !"REFUSED".equals(w.getStatus())) {
                        ps.swaps.add(w);
                    }
                }
                if (ps.needed) {
                    ps.candidates.addAll(pool.qualifiedOn(sectionId));
                    if (ps.isNobodyCertified() && !ps.isSwapWaiting() && !over) {
                        ps.suggestions.addAll(suggestions(conn, h, sectionId, day.getLineId(), next, pool,
                                startOfNext, swaps, plan.sectionNames, v.getSections()));
                    }
                }
                plan.sections.add(ps);
            }
            return plan;
        }
    }

    /**
     * The people of the ending shift who could stay: on a roster of that shift (any line),
     * not marked absent, ACTIVE, not already on a roster of the next shift during the
     * overtime hours; with their current qualifications on this roster's sections.
     */
    private final class Pool {
        final Map<Long, Candidate> people = new LinkedHashMap<Long, Candidate>();
        final Map<String, String> levels = new HashMap<String, String>(); // "emp:section" -> U/O

        List<Candidate> qualifiedOn(long sectionId) {
            List<Candidate> same = new ArrayList<Candidate>();
            List<Candidate> others = new ArrayList<Candidate>();
            for (Candidate c : people.values()) {
                String level = levels.get(c.getEmployeeId() + ":" + sectionId);
                if (level != null) {
                    Candidate q = new Candidate(c.getEmployeeId(), c.getAssociateId(), c.getName(), level,
                            c.getWhere(), c.isSameRoster());
                    (c.isSameRoster() ? same : others).add(q);
                }
            }
            same.addAll(others);
            return same;
        }
    }

    private Pool pool(Connection conn, RosterDay day, Hand h, List<RosterSection> sections) throws SQLException {
        Pool pool = new Pool();
        Set<Long> busyNext = new HashSet<Long>();
        for (RosterEntry e : rosterDao.slotsOfDay(conn, h.nextDate, h.nextShift)) {
            if (REGULAR.equals(e.getKind()) && e.getSlotStart() < h.until) {
                busyNext.add(e.getEmployeeId());
            }
        }
        Map<Long, RosterDay> days = new HashMap<Long, RosterDay>();
        for (RosterDay d : rosterDao.forDay(conn, h.endDate, h.endShift).values()) {
            days.put(d.getRosterId(), d);
        }
        Map<Long, String> lineNames = rosters.lineNames(conn);
        List<RosterEntry> slots = rosterDao.slotsOfDay(conn, h.endDate, h.endShift);
        // The slot each person is on at the end of the shift (else their latest one).
        Map<Long, RosterEntry> last = new LinkedHashMap<Long, RosterEntry>();
        for (RosterEntry e : slots) {
            if (!REGULAR.equals(e.getKind()) || (e.isAbsent() && !e.isNotMarked())) {
                continue;
            }
            RosterEntry seen = last.get(e.getEmployeeId());
            if (seen == null || e.getSlotEnd() >= seen.getSlotEnd()) {
                last.put(e.getEmployeeId(), e);
            }
        }
        Map<Long, String> sectionNames = new HashMap<Long, String>();
        for (RosterEntry e : last.values()) {
            if (busyNext.contains(e.getEmployeeId())) {
                continue;
            }
            UserRow u = employeeDao.findUser(conn, e.getEmployeeId());
            if (u == null || !u.isActive()) {
                continue;
            }
            String where = sectionNames.get(e.getSectionId());
            if (where == null) {
                SectionRow s = structureDao.findSection(conn, e.getSectionId());
                RosterDay d = days.get(e.getRosterId());
                where = (d == null ? "" : lineNames.get(d.getLineId()) + ": ") + (s == null ? "" : s.getName());
                sectionNames.put(e.getSectionId(), where);
            }
            pool.people.put(e.getEmployeeId(), new Candidate(e.getEmployeeId(), e.getAssociateId(), e.getName(),
                    null, where, e.getRosterId() == day.getRosterId()));
        }
        Set<Long> sectionIds = new LinkedHashSet<Long>();
        for (RosterSection s : sections) {
            sectionIds.add(s.getSection().getSectionId());
        }
        for (RosterDao.ActiveCert c : rosterDao.activeCerts(conn, sectionIds)) {
            boolean current = c.qualified && (c.expiresOn == null || !c.expiresOn.isBefore(h.nextDate));
            if (current && pool.people.containsKey(c.employeeId)) {
                pool.levels.put(c.employeeId + ":" + c.sectionId, c.levelCode);
            }
        }
        return pool;
    }

    /** Each person's REGULAR slot at the start of the next shift (any roster), by employee. */
    private Map<Long, RosterEntry> startSlots(Connection conn, Hand h) throws SQLException {
        Map<Long, RosterEntry> out = new HashMap<Long, RosterEntry>();
        for (RosterEntry e : rosterDao.slotsOfDay(conn, h.nextDate, h.nextShift)) {
            if (REGULAR.equals(e.getKind()) && e.getSlotStart() < h.until) {
                RosterEntry seen = out.get(e.getEmployeeId());
                if (seen == null || e.getSlotStart() < seen.getSlotStart()) {
                    out.put(e.getEmployeeId(), e);
                }
            }
        }
        return out;
    }

    /**
     * Next-shift people certified on the section who could swap in: free ones first (not
     * placed yet), then those starting on another section of this roster (with the
     * ending-shift people certified there who could take their place). People placed on
     * another line's roster, already on this section, or in a waiting swap are left out.
     */
    private List<SwapOption> suggestions(Connection conn, Hand h, long sectionId, long rosterLineId, RosterDay next,
                                         Pool pool, Map<Long, RosterEntry> startOfNext, List<OvertimeDao.Swap> swaps,
                                         Map<Long, String> sectionNames, List<RosterSection> sections)
            throws SQLException {
        Set<Long> inSwap = new HashSet<Long>();
        for (OvertimeDao.Swap w : swaps) {
            if (w.isProposed()) {
                inSwap.add(w.getEmployeeId());
            }
        }
        List<SwapOption> free = new ArrayList<SwapOption>();
        List<SwapOption> placed = new ArrayList<SwapOption>();
        for (OvertimeDao.Qualified q : dao.qualifiedOfShift(conn, sectionId, h.nextShift, h.nextDate)) {
            if (inSwap.contains(q.getEmployeeId())) {
                continue;
            }
            RosterEntry at = startOfNext.get(q.getEmployeeId());
            if (at == null) {
                free.add(new SwapOption(q, null, null, new ArrayList<Candidate>()));
            } else if (next != null && at.getRosterId() == next.getRosterId() && at.getSlotStart() == 0
                    && at.getSectionId() != sectionId) {
                String name = sectionNames.get(at.getSectionId());
                if (name == null) {
                    for (RosterSection s : sections) {
                        if (s.getSection().getSectionId() == at.getSectionId()) {
                            name = s.getLabel();
                        }
                    }
                }
                placed.add(new SwapOption(q, at.getSectionId(), name, pool.qualifiedOn(at.getSectionId())));
            }
        }
        free.addAll(placed);
        return free.size() > MAX_SUGGESTIONS ? new ArrayList<SwapOption>(free.subList(0, MAX_SUGGESTIONS)) : free;
    }

    // ================================================================ planning actions

    /** The ending roster and its hand-over, after checking the user may plan. */
    private RosterDay planning(Connection conn, CurrentUser user, long rosterId, Hand[] hand) throws SQLException {
        RosterDay day = rosterDao.find(conn, rosterId);
        if (day == null) {
            throw new UserException("error.notFound.text");
        }
        Hand h = after(conn, day.getWorkDate(), day.getShiftCode());
        if (!now().isBefore(h.windowEnd())) {
            throw new UserException("overtime.over");
        }
        if (!canPlan(conn, user, day.getLineId(), h)) {
            throw new UserException(NOT_ALLOWED);
        }
        hand[0] = h;
        return day;
    }

    /** An active section of the roster. */
    private SectionRow section(Connection conn, RosterDay day, long sectionId) throws SQLException {
        SectionRow s = structureDao.findSection(conn, sectionId);
        if (s == null || !s.isActive() || !rosters.rosterLines(conn, day.getLineId()).contains(s.getLineId())) {
            throw new UserException("error.invalidInput");
        }
        return s;
    }

    /** The next shift's roster of this line, started if needed (not if the line does not run then). */
    private RosterDay nextRoster(Connection conn, Long actorId, RosterDay day, Hand h) throws SQLException {
        RosterDay next = rosterDao.find(conn, h.nextDate, h.nextShift, day.getLineId());
        if (next == null) {
            rosters.startDay(conn, actorId, rosters.mainLine(conn, day.getLineId()), h.nextDate, h.nextShift);
            next = rosterDao.find(conn, h.nextDate, h.nextShift, day.getLineId());
        }
        rosterDao.lock(conn, next.getRosterId());
        next = rosterDao.find(conn, next.getRosterId());
        if (next.isNotRunning()) {
            throw new UserException("overtime.nextNotRunning");
        }
        return next;
    }

    private String text(Connection conn, Hand h, long rosterLineId) throws SQLException {
        return "Overtime " + structureDao.findLine(conn, rosterLineId).getLineCode() + " " + h.endDate + " "
                + h.endShift + " -> " + h.nextDate + " " + h.nextShift + " " + h.nextClock.text(0) + "-"
                + h.nextClock.text(h.until);
    }

    /**
     * Sets which sections need overtime (the ticked ones; the others are taken off).
     *
     * @return {added, removed}; {0, 0} = nothing changed
     */
    public int[] setNeeds(final CurrentUser user, final long rosterId, final Collection<Long> sectionIds)
            throws SQLException {
        return Tx.run(dataSource, new Tx.Work<int[]>() {
            @Override
            public int[] run(Connection conn) throws SQLException {
                Hand[] hand = new Hand[1];
                RosterDay day = planning(conn, user, rosterId, hand);
                Hand h = hand[0];
                Set<Long> wanted = new TreeSet<Long>();
                for (Long id : sectionIds) {
                    wanted.add(section(conn, day, id).getSectionId());
                }
                Set<Long> roster = new HashSet<Long>();
                for (Long lineId : rosters.rosterLines(conn, day.getLineId())) {
                    for (SectionRow s : structureDao.sectionsOfLine(conn, lineId)) {
                        roster.add(s.getSectionId());
                    }
                }
                Set<Long> current = dao.needs(conn, h.nextDate, h.nextShift);
                List<String> added = new ArrayList<String>();
                List<String> removed = new ArrayList<String>();
                for (Long id : wanted) {
                    if (!current.contains(id)) {
                        dao.addNeed(conn, h.nextDate, h.nextShift, id, user.getEmployeeId(), auditDao.now());
                        added.add(structureDao.findSection(conn, id).getSectionCode());
                    }
                }
                for (Long id : current) {
                    if (roster.contains(id) && !wanted.contains(id)) {
                        dao.deleteNeed(conn, h.nextDate, h.nextShift, id);
                        removed.add(structureDao.findSection(conn, id).getSectionCode());
                    }
                }
                if (!added.isEmpty() || !removed.isEmpty()) {
                    auditDao.log(conn, user.getEmployeeId(), null, "OVERTIME_NEED", "ROSTER", day.getRosterId(),
                            text(conn, h, day.getLineId()) + ": needed on " + (added.isEmpty() ? "-" : String.join(", ", added))
                            + "; no longer needed on " + (removed.isEmpty() ? "-" : String.join(", ", removed)));
                }
                return new int[] {added.size(), removed.size()};
            }
        });
    }

    /** True if this person is on a roster of the ending shift and not marked absent. */
    private boolean onEndingShift(Connection conn, Hand h, long employeeId) throws SQLException {
        for (RosterEntry e : rosterDao.slotsOf(conn, h.endDate, h.endShift, employeeId)) {
            if (REGULAR.equals(e.getKind()) && !(e.isAbsent() && !e.isNotMarked())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Someone of the ending shift stays on a section of the next shift until its lunch
     * (a present OVERTIME slot on the next shift's roster). The section is marked as needing
     * overtime if it was not.
     */
    public void addStayer(final CurrentUser user, final long rosterId, final long sectionId, final long employeeId)
            throws SQLException {
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                Hand[] hand = new Hand[1];
                RosterDay day = planning(conn, user, rosterId, hand);
                Hand h = hand[0];
                SectionRow section = section(conn, day, sectionId);
                UserRow worker = employeeDao.findUser(conn, employeeId);
                if (worker == null || !worker.isActive() || !onEndingShift(conn, h, employeeId)) {
                    throw new UserException("overtime.notOnShift");
                }
                if (dao.qualifiedLevel(conn, employeeId, sectionId, h.nextDate) == null) {
                    throw new UserException("overtime.notQualified", worker.getAssociateId());
                }
                RosterDay next = nextRoster(conn, user.getEmployeeId(), day, h);
                rosters.place(conn, next, employeeId, REGULAR, 0, h.until, null);
                rosterDao.insertEntry(conn, next, employeeId, sectionId, 0, h.until, REGULAR, "PRESENT", "OVERTIME",
                        user.getEmployeeId(), auditDao.now());
                if (!dao.needs(conn, h.nextDate, h.nextShift).contains(sectionId)) {
                    dao.addNeed(conn, h.nextDate, h.nextShift, sectionId, user.getEmployeeId(), auditDao.now());
                }
                auditDao.log(conn, user.getEmployeeId(), null, "OVERTIME_STAY", "ROSTER", next.getRosterId(),
                        text(conn, h, day.getLineId()) + ": employee " + worker.getAssociateId()
                        + " stays on section " + section.getSectionCode());
                return null;
            }
        });
    }

    /** Takes a stayer off (their OVERTIME slot on the next shift's roster). */
    public void removeStayer(final CurrentUser user, final long rosterId, final long assignmentId)
            throws SQLException {
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                Hand[] hand = new Hand[1];
                RosterDay day = planning(conn, user, rosterId, hand);
                Hand h = hand[0];
                RosterDay next = rosterDao.find(conn, h.nextDate, h.nextShift, day.getLineId());
                RosterEntry e = rosterDao.entry(conn, assignmentId);
                if (next == null || e == null || e.getRosterId() != next.getRosterId() || !e.isOvertime()) {
                    throw new UserException("roster.entryGone");
                }
                rosterDao.deleteEntry(conn, assignmentId);
                auditDao.log(conn, user.getEmployeeId(), null, "OVERTIME_STAY", "ROSTER", next.getRosterId(),
                        text(conn, h, day.getLineId()) + ": employee " + e.getAssociateId()
                        + " no longer stays (section " + structureDao.findSection(conn, e.getSectionId()).getSectionCode()
                        + ")");
                return null;
            }
        });
    }

    /**
     * Proposes a swap: next-shift person P goes to the section until lunch; the ending-shift
     * person S (optional, certified on P's place) stays on P's place instead. Waits for the
     * next shift's SV (or ADMIN).
     */
    public long proposeSwap(final CurrentUser user, final long rosterId, final long sectionId, final long employeeId,
                            final Long stayerId) throws SQLException {
        return Tx.run(dataSource, new Tx.Work<Long>() {
            @Override
            public Long run(Connection conn) throws SQLException {
                Hand[] hand = new Hand[1];
                RosterDay day = planning(conn, user, rosterId, hand);
                Hand h = hand[0];
                SectionRow section = section(conn, day, sectionId);
                UserRow p = employeeDao.findUser(conn, employeeId);
                boolean ofNextShift = false;
                for (OvertimeDao.Qualified q : dao.qualifiedOfShift(conn, sectionId, h.nextShift, h.nextDate)) {
                    ofNextShift |= q.getEmployeeId() == employeeId;
                }
                if (p == null || !ofNextShift) {
                    throw new UserException("overtime.notQualified", p == null ? "" : p.getAssociateId());
                }
                for (OvertimeDao.Swap w : dao.swaps(conn, h.nextDate, h.nextShift)) {
                    if (w.isProposed() && w.getEmployeeId() == employeeId) {
                        throw new UserException("overtime.swapExists");
                    }
                }
                Long from = startSection(conn, h, day, employeeId, sectionId);
                String stayerText = "";
                if (stayerId != null) {
                    if (from == null) {
                        throw new UserException("error.invalidInput");
                    }
                    checkStayer(conn, h, stayerId, from);
                    stayerText = ", employee " + employeeDao.findUser(conn, stayerId).getAssociateId()
                            + " stays on section " + structureDao.findSection(conn, from).getSectionCode();
                }
                long id = dao.insertSwap(conn, h.nextDate, h.nextShift, sectionId, employeeId, from, stayerId,
                        user.getEmployeeId(), auditDao.now());
                auditDao.log(conn, user.getEmployeeId(), null, "OVERTIME_SWAP", "ROSTER", day.getRosterId(),
                        text(conn, h, day.getLineId()) + ": swap " + id + " proposed: employee " + p.getAssociateId()
                        + " to section " + section.getSectionCode() + stayerText);
                return id;
            }
        });
    }

    /**
     * Where a next-shift person starts on the next shift: a section of this line's roster
     * (their slot from the shift start), or null = not placed. Placed on another line, or not
     * from the shift start, or already on the section: refused.
     */
    private Long startSection(Connection conn, Hand h, RosterDay day, long employeeId, long sectionId)
            throws SQLException {
        RosterDay next = rosterDao.find(conn, h.nextDate, h.nextShift, day.getLineId());
        RosterEntry at = null;
        for (RosterEntry e : rosterDao.slotsOf(conn, h.nextDate, h.nextShift, employeeId)) {
            if (REGULAR.equals(e.getKind()) && e.getSlotStart() < h.until && (at == null || e.getSlotStart() < at.getSlotStart())) {
                at = e;
            }
        }
        if (at == null) {
            return null;
        }
        if (next == null || at.getRosterId() != next.getRosterId() || at.getSlotStart() != 0
                || at.getSectionId() == sectionId) {
            throw new UserException("overtime.swapNotFree");
        }
        return at.getSectionId();
    }

    /** The ending-shift person who stays on the swapped person's place: certified there, free. */
    private UserRow checkStayer(Connection conn, Hand h, long stayerId, long sectionId) throws SQLException {
        UserRow s = employeeDao.findUser(conn, stayerId);
        if (s == null || !s.isActive() || !onEndingShift(conn, h, stayerId)) {
            throw new UserException("overtime.notOnShift");
        }
        if (dao.qualifiedLevel(conn, stayerId, sectionId, h.nextDate) == null) {
            throw new UserException("overtime.notQualified", s.getAssociateId());
        }
        return s;
    }

    /**
     * The next shift's SV (or ADMIN) confirms a swap: the next-shift person moves to the
     * section until lunch (their own place from lunch on stays), and the ending-shift person
     * stays on their place until lunch. Refusing changes nothing on the rosters; the
     * planners may also withdraw a swap they proposed.
     */
    public void decideSwap(final CurrentUser user, final long rosterId, final long swapId, final boolean confirm)
            throws SQLException {
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                RosterDay day = rosterDao.find(conn, rosterId);
                OvertimeDao.Swap w = dao.swap(conn, swapId);
                if (day == null || w == null) {
                    throw new UserException("error.notFound.text");
                }
                Hand h = after(conn, day.getWorkDate(), day.getShiftCode());
                if (!w.getWorkDate().equals(h.nextDate) || !w.getShiftCode().equals(h.nextShift)) {
                    throw new UserException("error.invalidInput");
                }
                section(conn, day, w.getSectionId());
                if (!now().isBefore(h.windowEnd())) {
                    throw new UserException("overtime.over");
                }
                boolean allowed = canDecide(conn, user, day.getLineId(), h)
                        || (!confirm && canPlan(conn, user, day.getLineId(), h));
                if (!allowed) {
                    throw new UserException(NOT_ALLOWED);
                }
                if (dao.decide(conn, swapId, confirm ? "CONFIRMED" : "REFUSED", user.getEmployeeId(),
                        auditDao.now()) != 1) {
                    throw new UserException("overtime.swapDecided");
                }
                if (confirm) {
                    applySwap(conn, user, day, h, w);
                }
                auditDao.log(conn, user.getEmployeeId(), null, "OVERTIME_SWAP", "ROSTER", day.getRosterId(),
                        text(conn, h, day.getLineId()) + ": swap " + swapId + (confirm ? " confirmed" : " refused"));
                return null;
            }
        });
    }

    private void applySwap(Connection conn, CurrentUser user, RosterDay day, Hand h, OvertimeDao.Swap w)
            throws SQLException {
        RosterDay next = nextRoster(conn, user.getEmployeeId(), day, h);
        if (dao.qualifiedLevel(conn, w.getEmployeeId(), w.getSectionId(), h.nextDate) == null) {
            throw new UserException("overtime.notQualified", w.getAssociateId());
        }
        rosterDao.lockEmployee(conn, w.getEmployeeId());
        Long from;
        try {
            from = startSection(conn, h, day, w.getEmployeeId(), w.getSectionId());
        } catch (UserException e) {
            throw new UserException("overtime.swapChanged");
        }
        if (from == null ? w.getFromSectionId() != null : !from.equals(w.getFromSectionId())) {
            throw new UserException("overtime.swapChanged");
        }
        String attendance = "ABSENT"; // not marked yet, as anyone just placed
        if (from != null) {
            // Their own place from the shift start: from lunch on only (or gone if it ended by then).
            for (RosterEntry e : rosterDao.slotsOf(conn, h.nextDate, h.nextShift, w.getEmployeeId())) {
                if (REGULAR.equals(e.getKind()) && e.getRosterId() == next.getRosterId() && e.getSlotStart() == 0) {
                    attendance = e.isPresent() ? "PRESENT" : "ABSENT";
                    if (e.getSlotEnd() <= h.until) {
                        rosterDao.deleteEntry(conn, e.getAssignmentId());
                    } else {
                        rosterDao.updateSlot(conn, e.getAssignmentId(), e.getSectionId(), h.until, e.getSlotEnd(),
                                user.getEmployeeId(), auditDao.now());
                    }
                }
            }
        }
        rosters.place(conn, next, w.getEmployeeId(), REGULAR, 0, h.until, null);
        rosterDao.insertEntry(conn, next, w.getEmployeeId(), w.getSectionId(), 0, h.until, REGULAR, attendance,
                "SWAP", user.getEmployeeId(), auditDao.now());
        if (w.getStayerId() != null) {
            checkStayer(conn, h, w.getStayerId(), from);
            rosters.place(conn, next, w.getStayerId(), REGULAR, 0, h.until, null);
            rosterDao.insertEntry(conn, next, w.getStayerId(), from, 0, h.until, REGULAR, "PRESENT", "OVERTIME",
                    user.getEmployeeId(), auditDao.now());
        }
    }

    // ================================================================ alarms

    /** What one section of a roster shows about overtime. */
    public static final class Flag {
        /** REMINDER (leaving within the hour), ALARM (left, nobody placed), NEEDED (nobody stays), WAITING (swap waiting). */
        private final String state;
        private final String atText;
        private final String names;
        private final long sectionId;
        private String sectionName;
        private long lineId;
        private String lineName;

        Flag(String state, String atText, String names, long sectionId) {
            this.state = state;
            this.atText = atText;
            this.names = names;
            this.sectionId = sectionId;
        }

        public String getState() { return state; }
        public boolean isReminder() { return "REMINDER".equals(state); }
        public boolean isAlarm() { return "ALARM".equals(state); }
        public boolean isNeeded() { return "NEEDED".equals(state); }
        public boolean isWaiting() { return "WAITING".equals(state); }
        /** When the stayers leave ("22:30"). */
        public String getAtText() { return atText; }
        /** Who leaves ("Lee, Ana; Kim, Bo"). */
        public String getNames() { return names; }
        public long getSectionId() { return sectionId; }
        public String getSectionName() { return sectionName; }
        public long getLineId() { return lineId; }
        public String getLineName() { return lineName; }
    }

    /** Overtime on one (receiving) roster. */
    public static final class RosterFlags {
        private final Map<Long, List<Flag>> bySection = new HashMap<Long, List<Flag>>();
        private final List<Flag> all = new ArrayList<Flag>();
        private Long endingRosterId;
        private String endingShift;
        private com.ajinusa.aspire.util.LocalText endingShiftName;
        private String endingDateText;
        private boolean refresh;

        /** Section id -> its flags. */
        public Map<Long, List<Flag>> getBySection() { return bySection; }
        public List<Flag> getAll() { return all; }
        /** The roster of the shift before (where overtime is planned), or null if there is none. */
        public Long getEndingRosterId() { return endingRosterId; }
        public String getEndingShift() { return endingShift; }
        public com.ajinusa.aspire.util.LocalText getEndingShiftName() { return endingShiftName; }
        public String getEndingDateText() { return endingDateText; }
        /** A reminder or alarm is on: the page reloads itself every minute (owner, 2026-12-03). */
        public boolean isRefresh() { return refresh; }
        public boolean isAny() { return !all.isEmpty(); }

        public int getAlarmCount() {
            int n = 0;
            for (Flag f : all) {
                n += f.isAlarm() || f.isNeeded() ? 1 : 0;
            }
            return n;
        }

        void add(Flag f) {
            all.add(f);
            bySection.computeIfAbsent(f.getSectionId(), k -> new ArrayList<Flag>()).add(f);
            refresh |= f.isReminder() || f.isAlarm();
        }
    }

    /** Overtime flags of a (receiving) roster at this moment. */
    public RosterFlags rosterFlags(RosterDay day, ShiftMoment now) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return flags(conn, day, now);
        }
    }

    private RosterFlags flags(Connection conn, RosterDay day, ShiftMoment now) throws SQLException {
        RosterFlags out = new RosterFlags();
        if (day == null || day.isNotRunning()) {
            return out;
        }
        Hand h = before(conn, day.getWorkDate(), day.getShiftCode());
        RosterDay ending = rosterDao.find(conn, h.endDate, h.endShift, day.getLineId());
        out.endingShift = h.endShift;
        out.endingShiftName = h.endName;
        out.endingDateText = h.endDate.toString();
        boolean running = day.getShiftCode().equals(now.getShiftCode()) && day.getWorkDate().equals(now.getWorkDate());
        LocalDateTime start = day.getWorkDate().atStartOfDay().plusMinutes(h.nextClock.startOfDay());
        boolean before = now.getNow().isBefore(start);
        int minute = running ? now.getMinutesIn() : -1;

        List<RosterEntry> entries = rosterDao.entries(conn, day.getRosterId());
        Set<Long> roster = new HashSet<Long>();
        for (Long lineId : rosters.rosterLines(conn, day.getLineId())) {
            for (SectionRow s : structureDao.sectionsOfLine(conn, lineId)) {
                roster.add(s.getSectionId());
            }
        }
        // People leaving: stayers (OVERTIME) and people swapped in (SWAP), per section and time.
        Map<Long, Map<Integer, List<RosterEntry>>> leaving = new LinkedHashMap<Long, Map<Integer, List<RosterEntry>>>();
        boolean anything = false;
        for (RosterEntry e : entries) {
            if (REGULAR.equals(e.getKind()) && (e.isOvertime() || e.isSwap())) {
                anything = true;
                leaving.computeIfAbsent(e.getSectionId(), k -> new java.util.TreeMap<Integer, List<RosterEntry>>())
                        .computeIfAbsent(e.getSlotEnd(), k -> new ArrayList<RosterEntry>()).add(e);
            }
        }
        if (running) {
            for (Map.Entry<Long, Map<Integer, List<RosterEntry>>> s : leaving.entrySet()) {
                for (Map.Entry<Integer, List<RosterEntry>> at : s.getValue().entrySet()) {
                    int end = at.getKey();
                    if (end >= h.nextClock.length() || minute < end - REMINDER_MINUTES
                            || placedAt(entries, s.getKey(), end)) {
                        continue;
                    }
                    List<String> names = new ArrayList<String>();
                    for (RosterEntry e : at.getValue()) {
                        names.add(e.getName());
                    }
                    out.add(new Flag(minute >= end ? "ALARM" : "REMINDER", h.nextClock.text(end),
                            String.join("; ", names), s.getKey()));
                }
            }
        }
        // Sections that need overtime and nobody stays (until the overtime hours are over).
        boolean open = before || (running && minute < h.until);
        Set<Long> needs = dao.needs(conn, day.getWorkDate(), day.getShiftCode());
        List<OvertimeDao.Swap> swaps = dao.swaps(conn, day.getWorkDate(), day.getShiftCode());
        anything |= !needs.isEmpty() || !swaps.isEmpty();
        if (open) {
            for (Long sectionId : needs) {
                if (!roster.contains(sectionId) || leaving.containsKey(sectionId)) {
                    continue;
                }
                boolean waiting = false;
                for (OvertimeDao.Swap w : swaps) {
                    waiting |= w.getSectionId() == sectionId && w.isProposed();
                }
                out.add(new Flag(waiting ? "WAITING" : "NEEDED", h.nextClock.text(h.until), "", sectionId));
            }
        }
        if (ending != null && anything) {
            out.endingRosterId = ending.getRosterId();
        }
        return out;
    }

    /**
     * Someone other than the leavers is placed on the section from that minute (not marked
     * absent by the TL or the clock-in report).
     */
    private static boolean placedAt(List<RosterEntry> entries, long sectionId, int minute) {
        for (RosterEntry e : entries) {
            if (REGULAR.equals(e.getKind()) && e.getSectionId() == sectionId && e.covers(minute)
                    && !(e.isAbsent() && !e.isNotMarked())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Home page (owner, 2026-11-30): reminders and alarms of the rosters this TL/SV runs on
     * the shift running now. Empty for everyone else.
     */
    public RosterFlags homeFlags(CurrentUser user, ShiftMoment now) throws SQLException {
        RosterFlags out = new RosterFlags();
        if (now.getShift() == null || !(user.isTl() || user.isSv())) {
            return out;
        }
        try (Connection conn = dataSource.getConnection()) {
            Set<Long> withOvertime = new HashSet<Long>();
            for (RosterEntry e : rosterDao.slotsOfDay(conn, now.getWorkDate(), now.getShiftCode())) {
                if (e.isOvertime() || e.isSwap()) {
                    withOvertime.add(e.getRosterId());
                }
            }
            Map<Long, String> lineNames = rosters.lineNames(conn);
            for (RosterDay day : rosterDao.forDay(conn, now.getWorkDate(), now.getShiftCode()).values()) {
                if (!withOvertime.contains(day.getRosterId())
                        || !rosters.canEditRoster(conn, user, day.getLineId(), day.getShiftCode())) {
                    continue;
                }
                for (Flag f : flags(conn, day, now).getAll()) {
                    if (f.isReminder() || f.isAlarm()) {
                        SectionRow s = structureDao.findSection(conn, f.getSectionId());
                        f.sectionName = s.getName();
                        f.lineId = day.getLineId();
                        f.lineName = lineNames.get(day.getLineId());
                        out.add(f);
                    }
                }
            }
        }
        return out;
    }
}
