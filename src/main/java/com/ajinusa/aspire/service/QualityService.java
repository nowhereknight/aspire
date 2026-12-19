package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.CertificationDao;
import com.ajinusa.aspire.dao.LeaderDao;
import com.ajinusa.aspire.dao.QualityDao;
import com.ajinusa.aspire.dao.ShiftDao;
import com.ajinusa.aspire.dao.StructureDao;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.LineLeaders;
import com.ajinusa.aspire.model.LineRow;
import com.ajinusa.aspire.model.QualityDefect;
import com.ajinusa.aspire.model.ShiftMoment;
import com.ajinusa.aspire.model.ShiftOption;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.UserException;

/**
 * Quality defects (owner, 2026-12-11).
 *
 *  - QUALITY (or ADMIN) records a defect: category + type (fixed lists), the lines it concerns (main lines
 *    or sublines), an optional section / station, and the first occurrence: date, where found, description,
 *    possible root cause, pictures. Every recurrence is a new occurrence and starts a new round of
 *    signatures (owner). A defect never closes (owner) but can be edited or discarded at any time (kept).
 *  - Signatures of each occurrence (owner: both shifts):
 *     1. the TL and the SV of every line on every shift: the person leading it now (management matrix /
 *        areas) signs with their own drawn signature; "Sign" signs every slot of theirs at once;
 *     2. then a TL / SV who signed asks the team members working NOW on the lines they lead to sign on
 *        the tablet (their drawing is kept).
 *  - Who must sign (owner: both shifts' crews): for each roster line and shift, the crew of the FIRST
 *    roster from the occurrence's work date on (within CREW_DAYS) that has anyone working on the defect's
 *    lines: so the crew working when it was recorded, and the other shift's crew at their next shift.
 *    Anyone else working on the lines now may sign too (not required).
 *  - Everyone signed in may look. Audited QUALITY_DEFECT_ADD / _UPDATE, QUALITY_RECURRENCE,
 *    QUALITY_PICTURE, QUALITY_LEADER_SIGN, QUALITY_WORKER_SIGN.
 *
 * My choices (not asked): pictures optional (added later too), at most 10 per occurrence, 10 MB each,
 * PNG / JPEG; the lines can be changed later (signatures given stay); CREW_DAYS = 14.
 */
public class QualityService {

    public static final int MAX_NOTE = 1000;
    public static final int MAX_TEXT = 2000;
    public static final long MAX_PICTURE_BYTES = 10L * 1024 * 1024;
    public static final int MAX_PICTURES = 10;
    /** How far after the occurrence a shift's first crew is looked for. */
    static final int CREW_DAYS = 14;

    public static final String TL = "TL";
    public static final String SV = "SV";

    private final DataSource dataSource;
    private final Clock clock;
    private final QualityDao dao = new QualityDao();
    private final AuditDao auditDao;

    public QualityService(DataSource dataSource) {
        this(dataSource, AppClock.INSTANCE);
    }

    public QualityService(DataSource dataSource, Clock clock) {
        this.dataSource = dataSource;
        this.clock = clock;
        this.auditDao = new AuditDao(clock);
    }

    /** Quality floor trainings (defects): QUALITY or ADMIN. */
    public static boolean mayRecord(CurrentUser u) { return u.isQuality() || u.isAdmin(); }

    /**
     * Who records (and edits, repeats, discards) a floor training of this kind (owner, 2026-12-11):
     * QUALITY = QUALITY / ADMIN; GENERAL = also the Training manager and HR.
     */
    public static boolean mayRecord(CurrentUser u, String kind) {
        if (QualityDefect.GENERAL.equals(kind)) {
            return mayRecord(u) || u.isTraining() || u.isHr();
        }
        return mayRecord(u);
    }

    /** May record floor trainings of some kind. */
    public static boolean mayRecordAny(CurrentUser u) { return mayRecord(u, QualityDefect.GENERAL); }

    /** Max length of a general training's title. */
    public static final int MAX_TITLE = 200;

    // ------------------------------------------------------------------ recording (QUALITY / ADMIN)

    /** What the defect part of a form sends: category, type, lines, optional section and station. */
    public static class DefectInput {
        /** QUALITY (default) or GENERAL; set when creating only (the kind never changes). */
        public String kind;
        /** GENERAL: the training's name (e.g. "No overstacking"). */
        public String title;
        public String category;
        public String type;
        public Collection<Long> lineIds = new ArrayList<Long>();
        public Long sectionId;
        public Long stationId;
        /** Critical defect: people working on its lines (or section) later must sign too (owner, 2026-12-11). */
        public boolean critical;
    }

    /** What an occurrence form sends (the first time, a recurrence, or an edit). */
    public static final class OccurrenceInput {
        public LocalDate occurredOn;
        public String description;
        public String foundAt;
        public String rootCause;
    }

    /** What the "Record a defect" form sends. */
    public static final class Request extends DefectInput {
        public OccurrenceInput occurrence = new OccurrenceInput();
        public List<byte[]> pictures = new ArrayList<byte[]>();
    }

    /** Records a new defect and its first occurrence. Returns the defect id. */
    public long create(final CurrentUser user, final Request r) throws SQLException {
        final String kind = QualityDefect.GENERAL.equals(r.kind) ? QualityDefect.GENERAL : QualityDefect.QUALITY;
        requireRecorder(user, kind);
        final boolean general = QualityDefect.GENERAL.equals(kind);
        final String title = general ? checkTitle(r.title) : null;
        if (!general) {
            checkKind(r.category, r.type);
        }
        final String category = general ? null : r.category;
        final String type = general ? null : r.type;
        final OccurrenceInput o = checkOccurrence(r.occurrence, general);
        final List<Object[]> pictures = checkPictures(r.pictures, 0);
        final LocalDate workDate = workDate();
        return Tx.run(dataSource, new Tx.Work<Long>() {
            @Override
            public Long run(Connection conn) throws SQLException {
                Map<Long, String> lines = checkLines(conn, r.lineIds);
                String place = checkPlace(conn, lines.keySet(), r.sectionId, r.stationId);
                Timestamp now = auditDao.now();
                long id = dao.insertDefect(conn, kind, title, category, type, r.sectionId,
                        r.sectionId == null ? null : r.stationId, r.critical, user.getEmployeeId(), now);
                for (Long line : lines.keySet()) {
                    dao.addLine(conn, id, line);
                }
                long occ = dao.insertOccurrence(conn, id, 1, o.occurredOn, workDate, o.description, o.foundAt,
                        o.rootCause, user.getEmployeeId(), now);
                savePictures(conn, occ, pictures, user, now);
                auditDao.log(conn, user.getEmployeeId(), null, "QUALITY_DEFECT_ADD", "QUALITY_DEFECT", id,
                        (general ? "General training #" + id + " \"" + title + "\"" : "Defect #" + id + " " + category
                        + " / " + type) + " on " + String.join(", ", lines.values())
                        + place + ", occurred " + o.occurredOn + (general ? "" : ", found at " + o.foundAt) + ", "
                        + pictures.size() + " picture(s)" + (r.critical ? ", CRITICAL" : ""));
                return id;
            }
        });
    }

    /** Records a recurrence (a new round of signatures). Returns its number (2 = first recurrence). */
    public int recur(final CurrentUser user, final long defectId, final OccurrenceInput input, List<byte[]> pictureFiles)
            throws SQLException {
        requireRecorder(user);
        final List<Object[]> pictures = checkPictures(pictureFiles, 0);
        final LocalDate workDate = workDate();
        return Tx.run(dataSource, new Tx.Work<Integer>() {
            @Override
            public Integer run(Connection conn) throws SQLException {
                QualityDefect d = lockOpen(conn, defectId);
                requireRecorder(user, d.getKind());
                OccurrenceInput o = checkOccurrence(input, d.isGeneral());
                int seq = dao.nextSeq(conn, defectId);
                Timestamp now = auditDao.now();
                long occ = dao.insertOccurrence(conn, defectId, seq, o.occurredOn, workDate, o.description,
                        o.foundAt, o.rootCause, user.getEmployeeId(), now);
                savePictures(conn, occ, pictures, user, now);
                auditDao.log(conn, user.getEmployeeId(), null, "QUALITY_RECURRENCE", "QUALITY_DEFECT", defectId,
                        "Defect #" + defectId + " recurrence " + d.getOccurrenceCount() + " (occurrence " + seq
                        + "), occurred " + o.occurredOn + (d.isGeneral() ? "" : ", found at " + o.foundAt) + ", " + pictures.size()
                        + " picture(s)");
                return d.getOccurrenceCount() + 1;
            }
        });
    }

    /** Adds pictures to an occurrence. Returns how many were added. */
    public int addPictures(final CurrentUser user, final long occurrenceId, List<byte[]> files) throws SQLException {
        requireRecorder(user);
        if (files == null || files.isEmpty()) {
            throw new UserException("quality.noPicture");
        }
        return Tx.run(dataSource, new Tx.Work<Integer>() {
            @Override
            public Integer run(Connection conn) throws SQLException {
                Object[] info = openOccurrence(conn, occurrenceId);
                requireRecorderOf(conn, user, (Long) info[0]);
                List<Object[]> pictures = checkPictures(files, dao.pictureCount(conn, occurrenceId));
                savePictures(conn, occurrenceId, pictures, user, auditDao.now());
                auditDao.log(conn, user.getEmployeeId(), null, "QUALITY_PICTURE", "QUALITY_DEFECT", (Long) info[0],
                        "Defect #" + info[0] + " occurrence " + info[1] + ": " + pictures.size() + " picture(s) added");
                return pictures.size();
            }
        });
    }

    /** Removes a picture (hidden, kept). */
    public void removePicture(final CurrentUser user, final long pictureId) throws SQLException {
        requireRecorder(user);
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                Long occ = dao.pictureOccurrence(conn, pictureId);
                if (occ == null) {
                    throw new UserException("error.notFound.text");
                }
                Object[] info = openOccurrence(conn, occ);
                requireRecorderOf(conn, user, (Long) info[0]);
                if (dao.removePicture(conn, pictureId, user.getEmployeeId(), auditDao.now()) == 0) {
                    throw new UserException("cert.changed");
                }
                auditDao.log(conn, user.getEmployeeId(), null, "QUALITY_PICTURE", "QUALITY_DEFECT", (Long) info[0],
                        "Defect #" + info[0] + " occurrence " + info[1] + ": picture #" + pictureId + " removed");
                return null;
            }
        });
    }

    /**
     * Changes category, type, lines, section and station. False when nothing changed. Signatures already
     * given stay (a line taken off keeps its signatures in the record; a line added asks for new ones).
     */
    public boolean edit(final CurrentUser user, final long defectId, final DefectInput in) throws SQLException {
        requireRecorder(user);
        return Tx.run(dataSource, new Tx.Work<Boolean>() {
            @Override
            public Boolean run(Connection conn) throws SQLException {
                QualityDefect d = lockOpen(conn, defectId);
                requireRecorder(user, d.getKind());
                String title = d.isGeneral() ? checkTitle(in.title) : null;
                if (!d.isGeneral()) {
                    checkKind(in.category, in.type);
                }
                String category = d.isGeneral() ? null : in.category;
                String type = d.isGeneral() ? null : in.type;
                Map<Long, String> wanted = checkLines(conn, in.lineIds);
                checkPlace(conn, wanted.keySet(), in.sectionId, in.stationId);
                Long station = in.sectionId == null ? null : in.stationId;
                Set<Long> had = new LinkedHashSet<Long>();
                for (QualityDefect.LineRef l : d.getLines()) {
                    had.add(l.getLineId());
                }
                StringBuilder what = new StringBuilder();
                for (Long line : wanted.keySet()) {
                    if (!had.contains(line)) {
                        dao.addLine(conn, defectId, line);
                        what.append(", line added ").append(wanted.get(line));
                    }
                }
                for (QualityDefect.LineRef l : d.getLines()) {
                    if (!wanted.containsKey(l.getLineId())) {
                        dao.removeLine(conn, defectId, l.getLineId());
                        what.append(", line removed ").append(l.getName());
                    }
                }
                if (d.isGeneral() && !title.equals(d.getTitle())) {
                    what.append(", title \"").append(d.getTitle()).append("\" -> \"").append(title).append('"');
                }
                if (!d.isGeneral() && (!category.equals(d.getCategoryCode()) || !type.equals(d.getTypeCode()))) {
                    what.append(", type ").append(d.getCategoryCode()).append(" / ").append(d.getTypeCode())
                            .append(" -> ").append(in.category).append(" / ").append(in.type);
                }
                if (!java.util.Objects.equals(in.sectionId, d.getSectionId())) {
                    what.append(", section ").append(d.getSectionId()).append(" -> ").append(in.sectionId);
                }
                if (!java.util.Objects.equals(station, d.getStationId())) {
                    what.append(", station ").append(d.getStationId()).append(" -> ").append(station);
                }
                if (in.critical != d.isCritical()) {
                    what.append(in.critical ? ", made critical" : ", no longer critical");
                }
                if (what.length() == 0) {
                    return false;
                }
                dao.updateDefect(conn, defectId, title, category, type, in.sectionId, station, in.critical,
                        user.getEmployeeId(),
                        auditDao.now());
                auditDao.log(conn, user.getEmployeeId(), null, "QUALITY_DEFECT_UPDATE", "QUALITY_DEFECT", defectId,
                        (d.isGeneral() ? "General training #" : "Defect #") + defectId + " edited" + what);
                return true;
            }
        });
    }

    /** Changes an occurrence's date, where found, description and root cause. False when nothing changed. */
    public boolean editOccurrence(final CurrentUser user, final long occurrenceId, final OccurrenceInput input)
            throws SQLException {
        requireRecorder(user);
        return Tx.run(dataSource, new Tx.Work<Boolean>() {
            @Override
            public Boolean run(Connection conn) throws SQLException {
                Object[] info = openOccurrence(conn, occurrenceId);
                QualityDefect d = requireRecorderOf(conn, user, (Long) info[0]);
                OccurrenceInput in = checkOccurrence(input, d.isGeneral());
                QualityDefect.Occurrence o = null;
                for (QualityDefect.Occurrence x : dao.occurrences(conn, (Long) info[0])) {
                    if (x.getOccurrenceId() == occurrenceId) {
                        o = x;
                    }
                }
                StringBuilder what = new StringBuilder();
                if (!in.occurredOn.equals(o.getOccurredOn())) {
                    what.append(", date ").append(o.getOccurredOn()).append(" -> ").append(in.occurredOn);
                }
                if (!java.util.Objects.equals(in.foundAt, o.getFoundAt())) {
                    what.append(", found at ").append(o.getFoundAt()).append(" -> ").append(in.foundAt);
                }
                if (!in.description.equals(o.getDescription())) {
                    what.append(", description was \"").append(cut(o.getDescription())).append('"');
                }
                if (!java.util.Objects.equals(in.rootCause, o.getRootCause())) {
                    what.append(", root cause was \"").append(cut(o.getRootCause())).append('"');
                }
                if (what.length() == 0) {
                    return false;
                }
                dao.updateOccurrence(conn, occurrenceId, in.occurredOn, in.description, in.foundAt, in.rootCause,
                        user.getEmployeeId(), auditDao.now());
                auditDao.log(conn, user.getEmployeeId(), null, "QUALITY_DEFECT_UPDATE", "QUALITY_DEFECT", (Long) info[0],
                        "Defect #" + info[0] + " occurrence " + info[1] + " edited" + what);
                return true;
            }
        });
    }

    /** Discards the whole report (kept with who, when and why; nobody is asked to sign any more). */
    public void discard(final CurrentUser user, final long defectId, String noteText) throws SQLException {
        requireRecorder(user);
        final String note = WarningService.text(noteText, MAX_NOTE);
        if (note == null) {
            throw new UserException("quality.discardNoteRequired");
        }
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                requireRecorder(user, lockOpen(conn, defectId).getKind());
                if (dao.discardDefect(conn, defectId, note, user.getEmployeeId(), auditDao.now()) == 0) {
                    throw new UserException("quality.discardedNoChange");
                }
                auditDao.log(conn, user.getEmployeeId(), null, "QUALITY_DEFECT_DISCARD", "QUALITY_DEFECT", defectId,
                        "Defect #" + defectId + " discarded: " + cut(note));
                return null;
            }
        });
    }

    /** Discards one occurrence (recorded by mistake); at least one must stay, else discard the report. */
    public void discardOccurrence(final CurrentUser user, final long occurrenceId, String noteText) throws SQLException {
        requireRecorder(user);
        final String note = WarningService.text(noteText, MAX_NOTE);
        if (note == null) {
            throw new UserException("quality.discardNoteRequired");
        }
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                Object[] info = openOccurrence(conn, occurrenceId);
                QualityDefect d = requireRecorderOf(conn, user, (Long) info[0]);
                if (d.getOccurrenceCount() <= 1) {
                    throw new UserException("quality.lastOccurrence");
                }
                if (dao.discardOccurrence(conn, occurrenceId, note, user.getEmployeeId(), auditDao.now()) == 0) {
                    throw new UserException("cert.changed");
                }
                auditDao.log(conn, user.getEmployeeId(), null, "QUALITY_DEFECT_DISCARD", "QUALITY_DEFECT", (Long) info[0],
                        "Defect #" + info[0] + " occurrence " + info[1] + " discarded: " + cut(note));
                return null;
            }
        });
    }

    /** Locks the defect; refused when there is none or it was discarded. */
    private QualityDefect lockOpen(Connection conn, long defectId) throws SQLException {
        if (!dao.lock(conn, defectId)) {
            throw new UserException("error.notFound.text");
        }
        QualityDefect d = dao.find(conn, defectId);
        if (d.isDiscarded()) {
            throw new UserException("quality.discardedNoChange");
        }
        return d;
    }

    /** {defect id, seq, ...} of an occurrence, its defect locked; refused when either was discarded. */
    private Object[] openOccurrence(Connection conn, long occurrenceId) throws SQLException {
        Object[] info = dao.occurrenceInfo(conn, occurrenceId);
        if (info == null) {
            throw new UserException("error.notFound.text");
        }
        lockOpen(conn, (Long) info[0]);
        if ((Boolean) info[3]) {
            throw new UserException("quality.discardedNoChange");
        }
        return info;
    }

    // ------------------------------------------------------------------ reading

    /** Every defect, newest first, each with its latest occurrence's signatures worked out. */
    public List<QualityDefect> list(CurrentUser user) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            Context ctx = context(conn, user);
            List<QualityDefect> out = dao.all(conn);
            for (QualityDefect d : out) {
                List<QualityDefect.Occurrence> occ = dao.occurrences(conn, d.getDefectId());
                fill(conn, ctx, d, occ, true);
                d.setLatest(latest(occ));
            }
            return out;
        }
    }

    /** One defect with every occurrence, signatures and who still has to sign. */
    public QualityDefect view(CurrentUser user, long defectId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            QualityDefect d = dao.find(conn, defectId);
            if (d == null) {
                throw new UserException("error.notFound.text");
            }
            Context ctx = context(conn, user);
            fill(conn, ctx, d, dao.occurrences(conn, defectId), false);
            return d;
        }
    }

    /**
     * The printable record of one line (owner: per line, for audits): every report kept that concerns the
     * line (a main line includes its sublines), each occurrence kept with its signatures for those lines
     * only: TL / SV places of those lines, team members who worked on them, who still has to sign there.
     */
    public static final class LineRecord {
        private String lineName;
        private final List<String> lineNames = new ArrayList<String>();
        private final List<QualityDefect> defects = new ArrayList<QualityDefect>();

        public String getLineName() { return lineName; }
        /** The line and its sublines covered. */
        public List<String> getLineNames() { return lineNames; }
        public List<QualityDefect> getDefects() { return defects; }
    }

    public LineRecord lineRecord(CurrentUser user, long lineId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            LineRow line = new StructureDao().findLine(conn, lineId);
            if (line == null) {
                throw new UserException("error.notFound.text");
            }
            LineRecord r = new LineRecord();
            r.lineName = line.getName();
            Set<Long> family = new LinkedHashSet<Long>();
            family.add(lineId);
            r.lineNames.add(line.getName());
            if (line.getParentLineId() == null) {
                for (LineRow l : new StructureDao().allLines(conn)) {
                    if (l.getParentLineId() != null && l.getParentLineId() == lineId) {
                        family.add(l.getLineId());
                        r.lineNames.add(l.getName());
                    }
                }
            }
            Context ctx = context(conn, user);
            for (QualityDefect d : dao.all(conn)) {
                boolean on = false;
                for (QualityDefect.LineRef l : d.getLines()) {
                    on |= family.contains(l.getLineId());
                }
                if (d.isDiscarded() || !on) {
                    continue;
                }
                List<QualityDefect.Occurrence> occ = dao.occurrences(conn, d.getDefectId());
                fill(conn, ctx, d, occ, false);
                java.util.Iterator<QualityDefect.Occurrence> it = d.getOccurrences().iterator();
                while (it.hasNext()) {
                    QualityDefect.Occurrence o = it.next();
                    if (o.isDiscarded()) {
                        it.remove();
                        continue;
                    }
                    o.getSlots().removeIf(s -> !family.contains(s.getLineId()));
                    o.getWorkerSigns().removeIf(w -> !family.contains(w.getLineId()));
                    o.getToSign().removeIf(p -> !family.contains(p.getLineId()));
                }
                r.defects.add(d);
            }
            return r;
        }
    }

    /** What the person signed in has to do (home page): occurrences to sign, team members to sign now. */
    public static final class Due {
        private int toSign;
        private int workersNow;
        private Long firstDefectId;

        public int getToSign() { return toSign; }
        public int getWorkersNow() { return workersNow; }
        public boolean isAny() { return toSign + workersNow > 0; }
        /** Where the card's button goes when there is one thing to do. */
        public Long getFirstDefectId() { return firstDefectId; }
    }

    public Due dueForMe(CurrentUser user) throws SQLException {
        Due due = new Due();
        if (!(user.isTl() || user.isSv())) {
            return due;
        }
        try (Connection conn = dataSource.getConnection()) {
            Context ctx = context(conn, user);
            for (QualityDefect d : dao.all(conn)) {
                if (d.isDiscarded()) {
                    continue;
                }
                List<QualityDefect.Occurrence> occ = dao.occurrences(conn, d.getDefectId());
                fill(conn, ctx, d, occ, false);
                for (QualityDefect.Occurrence o : occ) {
                    boolean mine = false;
                    if (o.isMySlotOpen()) {
                        due.toSign++;
                        mine = true;
                    }
                    if (o.isCanAskWorkers()) {
                        int now = 0;
                        for (QualityDefect.Person p : workingNow(conn, ctx, d, o)) {
                            now += p.isExpected() && !p.isSigned() ? 1 : 0;
                        }
                        due.workersNow += now;
                        mine |= now > 0;
                    }
                    if (mine && due.firstDefectId == null) {
                        due.firstDefectId = d.getDefectId();
                    }
                }
            }
        }
        return due;
    }

    /** A defect with people on one roster who still have to sign its newest occurrence (roster page). */
    public static final class RosterAsk {
        private long defectId;
        private String typeCode;
        private String title;
        private boolean critical;
        private long occurrenceId;
        private boolean canAsk;
        private final List<String> names = new ArrayList<String>();

        public long getDefectId() { return defectId; }
        public String getTypeCode() { return typeCode; }
        /** A general training's title (null for a quality one). */
        public String getTitle() { return title; }
        public boolean isGeneral() { return title != null; }
        public boolean isCritical() { return critical; }
        public long getOccurrenceId() { return occurrenceId; }
        /** The user signed and leads the line now: "Have them sign" goes to the tablet page. */
        public boolean isCanAsk() { return canAsk; }
        public List<String> getNames() { return names; }
        public String getNamesText() { return String.join(", ", names); }
    }

    /**
     * Defects whose newest occurrence still waits for the signature of people working on this roster
     * (owner, 2026-12-11: people added to the roster later sign critical defects too). Roster = main line
     * + work date + shift; people as in "who works on the lines" (present and placed).
     */
    public List<RosterAsk> toSignOnRoster(CurrentUser user, long rosterLineId, LocalDate date, String shift)
            throws SQLException {
        List<RosterAsk> out = new ArrayList<RosterAsk>();
        try (Connection conn = dataSource.getConnection()) {
            Context ctx = context(conn, user);
            for (QualityDefect d : dao.all(conn)) {
                if (d.isDiscarded() || d.getLines().isEmpty()) {
                    continue;
                }
                List<QualityDefect.Occurrence> occ = dao.occurrences(conn, d.getDefectId());
                fill(conn, ctx, d, occ, true);
                QualityDefect.Occurrence o = latest(occ);
                if (o == null || o.getToSign().isEmpty()) {
                    continue;
                }
                Set<Long> waiting = new java.util.HashSet<Long>();
                for (QualityDefect.Person p : o.getToSign()) {
                    waiting.add(p.getEmployeeId());
                }
                List<Long> lines = new ArrayList<Long>();
                for (QualityDefect.LineRef l : d.getLines()) {
                    lines.add(l.getLineId());
                }
                RosterAsk a = new RosterAsk();
                Set<Long> seen = new java.util.HashSet<Long>();
                for (QualityDefect.Person p : dao.working(conn, lines, date, date, shift, -1)) {
                    if (p.getRosterLineId() == rosterLineId && waiting.contains(p.getEmployeeId())
                            && seen.add(p.getEmployeeId())) {
                        a.names.add(p.getName());
                    }
                }
                if (!a.names.isEmpty()) {
                    a.defectId = d.getDefectId();
                    a.typeCode = d.getTypeCode();
                    a.title = d.isGeneral() ? d.getTitle() : null;
                    a.critical = d.isCritical();
                    a.occurrenceId = o.getOccurrenceId();
                    a.canAsk = o.isCanAskWorkers();
                    out.add(a);
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ TL / SV signatures

    /** Signs every slot of this occurrence the person leads now. Returns how many were signed. */
    public int signMine(final CurrentUser user, final long occurrenceId, final Long signatureId) throws SQLException {
        if (!(user.isTl() || user.isSv())) {
            throw new UserException("quality.notAllowed");
        }
        if (signatureId == null) {
            throw new UserException("cert.signRequired");
        }
        return Tx.run(dataSource, new Tx.Work<Integer>() {
            @Override
            public Integer run(Connection conn) throws SQLException {
                Long owner = new CertificationDao().signatureOwner(conn, signatureId);
                if (owner == null || owner != user.getEmployeeId()) {
                    throw new UserException("cert.signatureBad");
                }
                Object[] info = openOccurrence(conn, occurrenceId);
                long defectId = (Long) info[0];
                QualityDefect d = dao.find(conn, defectId);
                Context ctx = context(conn, user);
                List<QualityDefect.Occurrence> occ = dao.occurrences(conn, defectId);
                fill(conn, ctx, d, occ, true);
                Timestamp now = auditDao.now();
                List<String> signed = new ArrayList<String>();
                for (QualityDefect.Occurrence o : occ) {
                    if (o.getOccurrenceId() != occurrenceId) {
                        continue;
                    }
                    for (QualityDefect.LeaderSlot s : o.getSlots()) {
                        if (s.isCanSign() && dao.insertLeaderSign(conn, occurrenceId, s.getLineId(), s.getShiftCode(),
                                s.getRole(), user.getEmployeeId(), signatureId, now) > 0) {
                            signed.add(s.getLineName() + " " + s.getShiftCode() + " " + s.getRole());
                        }
                    }
                }
                if (signed.isEmpty()) {
                    throw new UserException("quality.nothingToSign");
                }
                auditDao.log(conn, user.getEmployeeId(), null, "QUALITY_LEADER_SIGN", "QUALITY_DEFECT", defectId,
                        "Defect #" + defectId + " occurrence " + info[1] + " signed as " + String.join(", ", signed)
                        + " (signature #" + signatureId + ")");
                return signed.size();
            }
        });
    }

    // ------------------------------------------------------------------ team members sign (tablet)

    /** The sign-off page: the occurrence and the people working now on the lines this TL / SV leads. */
    public static final class Signoff {
        private QualityDefect defect;
        private QualityDefect.Occurrence occurrence;
        private List<QualityDefect.Person> now = new ArrayList<QualityDefect.Person>();

        public QualityDefect getDefect() { return defect; }
        public QualityDefect.Occurrence getOccurrence() { return occurrence; }
        /** Working now on the defect's lines that this person leads: who must sign first, signed last. */
        public List<QualityDefect.Person> getNow() { return now; }

        public int getNowToSign() {
            int n = 0;
            for (QualityDefect.Person p : now) {
                n += p.isSigned() ? 0 : 1;
            }
            return n;
        }
    }

    public Signoff signoff(CurrentUser user, long occurrenceId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            Object[] info = dao.occurrenceInfo(conn, occurrenceId);
            if (info == null) {
                throw new UserException("error.notFound.text");
            }
            QualityDefect d = dao.find(conn, (Long) info[0]);
            Context ctx = context(conn, user);
            List<QualityDefect.Occurrence> occ = dao.occurrences(conn, d.getDefectId());
            fill(conn, ctx, d, occ, false);
            Signoff s = new Signoff();
            s.defect = d;
            for (QualityDefect.Occurrence o : occ) {
                if (o.getOccurrenceId() == occurrenceId) {
                    s.occurrence = o;
                }
            }
            if (d.isDiscarded() || s.occurrence.isDiscarded()) {
                throw new UserException("quality.discardedNoChange");
            }
            if (!s.occurrence.isCanAskWorkers()) {
                throw new UserException(s.occurrence.isMySlotOpen() ? "quality.signFirst" : "quality.notYourLines");
            }
            List<QualityDefect.Person> rows = workingNow(conn, ctx, d, s.occurrence);
            // Not signed first (people asked to sign before the others), then signed.
            for (int pass = 0; pass < 2; pass++) {
                for (QualityDefect.Person p : rows) {
                    if (p.isSigned() == (pass == 1)) {
                        s.now.add(p);
                    }
                }
            }
            return s;
        }
    }

    /** A team member signs on the TL / SV's tablet. Returns their name. */
    public String workerSign(final CurrentUser user, final long occurrenceId, final long employeeId,
                             final String drawing) throws SQLException {
        if (drawing == null || drawing.trim().isEmpty()) {
            throw new UserException("quality.workerSignRequired");
        }
        final byte[] png = com.ajinusa.aspire.util.SignatureImage.decode(drawing);
        return Tx.run(dataSource, new Tx.Work<String>() {
            @Override
            public String run(Connection conn) throws SQLException {
                Object[] info = openOccurrence(conn, occurrenceId);
                QualityDefect d = dao.find(conn, (Long) info[0]);
                Context ctx = context(conn, user);
                List<QualityDefect.Occurrence> occ = dao.occurrences(conn, d.getDefectId());
                fill(conn, ctx, d, occ, false);
                QualityDefect.Occurrence o = null;
                for (QualityDefect.Occurrence x : occ) {
                    if (x.getOccurrenceId() == occurrenceId) {
                        o = x;
                    }
                }
                if (o == null || !o.isCanAskWorkers()) {
                    throw new UserException("quality.notYourLines");
                }
                QualityDefect.Person who = null;
                for (QualityDefect.Person p : workingNow(conn, ctx, d, o)) {
                    if (p.getEmployeeId() == employeeId) {
                        who = p;
                    }
                }
                if (who == null) {
                    throw new UserException("quality.notWorkingNow");
                }
                if (dao.insertWorkerSign(conn, occurrenceId, employeeId, who.getLineId(), who.getWorkDate(),
                        who.getShiftCode(), png, user.getEmployeeId(), auditDao.now()) == 0) {
                    throw new UserException("quality.alreadySigned", who.getName());
                }
                auditDao.log(conn, user.getEmployeeId(), null, "QUALITY_WORKER_SIGN", "QUALITY_DEFECT", d.getDefectId(),
                        "Defect #" + d.getDefectId() + " occurrence " + info[1] + " signed by " + who.getAssociateId()
                        + " (" + who.getLineName() + ", " + who.getWorkDate() + " " + who.getShiftCode() + ")"
                        + (who.isExpected() ? "" : ", not on the crews asked"));
                return who.getName();
            }
        });
    }

    // ------------------------------------------------------------------ pictures and drawings

    /** {content type, bytes} of a picture, or null. */
    public Object[] picture(long pictureId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return dao.picture(conn, pictureId);
        }
    }

    /** The defect an occurrence belongs to, or null. */
    public Long defectOf(long occurrenceId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            Object[] info = dao.occurrenceInfo(conn, occurrenceId);
            return info == null ? null : (Long) info[0];
        }
    }

    /** A team member's drawn signature, or null. */
    public byte[] workerSignature(long signId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            Object[] row = dao.workerSignature(conn, signId);
            return row == null ? null : (byte[]) row[1];
        }
    }

    /** Active lines for the line boxes: main lines by name, each followed by its sublines. */
    public List<LineRow> lineChoices() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            List<LineRow> all = new StructureDao().allLines(conn);
            List<LineRow> mains = new ArrayList<LineRow>();
            Map<Long, List<LineRow>> subs = new HashMap<Long, List<LineRow>>();
            for (LineRow l : all) {
                if (!l.isActive()) {
                    continue;
                }
                if (l.getParentLineId() == null) {
                    mains.add(l);
                } else {
                    List<LineRow> list = subs.get(l.getParentLineId());
                    if (list == null) {
                        list = new ArrayList<LineRow>();
                        subs.put(l.getParentLineId(), list);
                    }
                    list.add(l);
                }
            }
            java.util.Comparator<LineRow> byName = java.util.Comparator.comparing(
                    (LineRow l) -> l.getName().toLowerCase(java.util.Locale.ROOT));
            mains.sort(byName);
            List<LineRow> out = new ArrayList<LineRow>();
            for (LineRow m : mains) {
                out.add(m.placed(0, m.getPartType(), m.getModels()));
                List<LineRow> list = subs.get(m.getLineId());
                if (list != null) {
                    list.sort(byName);
                    for (LineRow s : list) {
                        out.add(s.placed(1, s.getPartType(), s.getModels()));
                    }
                }
            }
            return out;
        }
    }

    public List<ShiftOption> shifts() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return new ShiftDao().active(conn);
        }
    }

    // ------------------------------------------------------------------ list: filters, sorting, batches

    public static final List<String> SORT_KEYS = java.util.Collections.unmodifiableList(
            java.util.Arrays.asList("last", "type", "times"));
    public static final String DEFAULT_SORT = "last";
    /**
     * Show: every report kept (default) / waiting for my signature / people still to sign on the latest
     * occurrence / discarded reports only.
     */
    public static final List<String> SHOWS = java.util.Collections.unmodifiableList(
            java.util.Arrays.asList("mine", "toSign", "discarded"));

    /** Text searched: number, lines, section, station, descriptions and root causes kept. */
    private static String searchText(QualityDefect d) {
        StringBuilder b = new StringBuilder("#").append(d.getDefectId()).append(' ').append(d.getLinesText());
        b.append(' ').append(d.getTitle() == null ? "" : d.getTitle());
        b.append(' ').append(d.getSectionName() == null ? "" : d.getSectionName());
        b.append(' ').append(d.getStationName() == null ? "" : d.getStationName());
        for (QualityDefect.Occurrence o : d.getOccurrences()) {
            if (!o.isDiscarded()) {
                b.append(' ').append(o.getDescription()).append(' ').append(o.getRootCause() == null ? "" : o.getRootCause());
            }
        }
        return ApprovalList.plain(b.toString());
    }

    public static com.ajinusa.aspire.model.Page<QualityDefect> page(List<QualityDefect> all, String text, Long lineId,
            String category, String show, com.ajinusa.aspire.model.PageRequest request) {
        return page(all, null, text, lineId, category, show, request);
    }

    /** kind = QUALITY / GENERAL (floor trainings, owner 2026-12-11); null = both. */
    public static com.ajinusa.aspire.model.Page<QualityDefect> page(List<QualityDefect> all, String kind, String text,
            Long lineId, String category, String show, com.ajinusa.aspire.model.PageRequest request) {
        String q = ApprovalList.plain(text);
        List<QualityDefect> rows = new ArrayList<QualityDefect>();
        for (QualityDefect d : all) {
            if (d.isDiscarded() != "discarded".equals(show)) {
                continue;
            }
            if (kind != null && !kind.equals(d.getKind())) {
                continue;
            }
            if (category != null && !category.equals(d.getCategoryCode())) {
                continue;
            }
            if (!q.isEmpty() && !searchText(d).contains(q)) {
                continue;
            }
            if (lineId != null) {
                boolean on = false;
                for (QualityDefect.LineRef l : d.getLines()) {
                    on |= l.getLineId() == lineId;
                }
                if (!on) {
                    continue;
                }
            }
            if ("mine".equals(show) && !d.isMySlotOpen()) {
                continue;
            }
            if ("toSign".equals(show) && (d.getLatest() == null || d.getLatest().getWorkersToSign() == 0)) {
                continue;
            }
            rows.add(d);
        }
        java.util.Comparator<QualityDefect> order;
        switch (request.getSort() == null ? DEFAULT_SORT : request.getSort()) {
            // Quality: the lists' order; general: the title A-Z.
            case "type": order = java.util.Comparator.comparing((QualityDefect d) -> d.isGeneral()
                    ? "1" + d.getTitle().toLowerCase(java.util.Locale.ROOT)
                    : String.format("0%05d", QualityDefect.typeOrder(d.getTypeCode()))); break;
            case "times": order = java.util.Comparator.comparingInt(QualityDefect::getOccurrenceCount); break;
            default: order = java.util.Comparator.comparing((QualityDefect d) -> d.getLastOccurredOn(),
                    java.util.Comparator.nullsFirst(java.util.Comparator.<LocalDate>naturalOrder()));
        }
        if (!request.isAscending()) {
            order = order.reversed();
        }
        order = order.thenComparing(java.util.Comparator.comparingLong(QualityDefect::getDefectId).reversed());
        rows.sort(order);
        com.ajinusa.aspire.model.PageRequest within = request.within(rows.size());
        int from = Math.min(within.getOffset(), rows.size());
        int to = Math.min(from + within.getSize(), rows.size());
        return new com.ajinusa.aspire.model.Page<QualityDefect>(new ArrayList<QualityDefect>(rows.subList(from, to)),
                rows.size(), within);
    }

    // ------------------------------------------------------------------ working it out

    /** What every check needs once per request: the leaders, the shifts, now. */
    private static final class Context {
        CurrentUser user;
        LineLeaders leaders;
        List<ShiftOption> shifts;
        ShiftMoment moment;
    }

    private Context context(Connection conn, CurrentUser user) throws SQLException {
        Context c = new Context();
        c.user = user;
        c.leaders = new LeaderDao().load(conn);
        c.shifts = new ShiftDao().active(conn);
        c.moment = new ClockService(dataSource, clock).now();
        return c;
    }

    /**
     * Fills the defect's occurrences: TL / SV slots (expected + signed, what the user may sign), team
     * members' signatures, who still has to sign (crews; only for the first occurrence when latestOnly)
     * and whether the user may ask team members to sign.
     */
    private void fill(Connection conn, Context ctx, QualityDefect d, List<QualityDefect.Occurrence> occ,
                      boolean latestOnly) throws SQLException {
        d.getOccurrences().clear();
        d.getOccurrences().addAll(occ);
        d.setCanRecord(mayRecord(ctx.user, d.getKind()));
        Map<String, QualityDefect.LeaderSlot> byKey = new HashMap<String, QualityDefect.LeaderSlot>();
        long me = ctx.user.getEmployeeId();
        for (QualityDefect.Occurrence o : occ) {
            for (QualityDefect.LineRef line : d.getLines()) {
                for (ShiftOption s : ctx.shifts) {
                    QualityDefect.LeaderSlot tl = new QualityDefect.LeaderSlot(line.getLineId(), line.getName(),
                            s.getCode(), TL);
                    LineLeaders.Leader l = ctx.leaders.effective(line.getLineId(), s.getCode());
                    if (l != null && l.isActive()) {
                        tl.setExpected(l.getEmployeeId(), l.getName());
                    }
                    QualityDefect.LeaderSlot sv = new QualityDefect.LeaderSlot(line.getLineId(), line.getName(),
                            s.getCode(), SV);
                    LineLeaders.Supervisor v = ctx.leaders.supervisor(line.getLineId(), s.getCode());
                    if (v != null && v.isValid()) {
                        sv.setExpected(v.getEmployeeId(), v.getName());
                    }
                    for (QualityDefect.LeaderSlot slot : new QualityDefect.LeaderSlot[] {tl, sv}) {
                        o.getSlots().add(slot);
                        byKey.put(QualityDao.slotKey(o.getOccurrenceId(), line.getLineId(), s.getCode(),
                                slot.getRole()), slot);
                    }
                }
            }
        }
        dao.loadLeaderSigns(conn, d.getDefectId(), byKey);
        Map<Long, List<QualityDefect.WorkerSign>> signs = dao.workerSigns(conn, d.getDefectId());
        Set<Long> myLines = myLinesNow(ctx, d);
        QualityDefect.Occurrence latest = latest(occ);
        for (int i = 0; i < occ.size(); i++) {
            QualityDefect.Occurrence o = occ.get(i);
            // A discarded report or occurrence is kept for the record: nobody is asked to sign it any more.
            boolean open = !d.isDiscarded() && !o.isDiscarded();
            boolean signedAny = false;
            for (QualityDefect.LeaderSlot slot : o.getSlots()) {
                Long expected = slot.getExpectedId();
                slot.setCanSign(open && !slot.isSigned() && expected != null && expected == me
                        && (ctx.user.isTl() ? TL.equals(slot.getRole()) : ctx.user.isSv() && SV.equals(slot.getRole())));
                signedAny |= slot.isSigned() && slot.getSignedById() == me;
            }
            List<QualityDefect.WorkerSign> ws = signs.get(o.getOccurrenceId());
            if (ws != null) {
                o.getWorkerSigns().addAll(ws);
            }
            o.setCanAskWorkers(open && (ctx.user.isTl() || ctx.user.isSv()) && signedAny && !myLines.isEmpty());
            if (open && (!latestOnly || o == latest)) {
                Set<Long> signedIds = new java.util.HashSet<Long>();
                for (QualityDefect.WorkerSign w : o.getWorkerSigns()) {
                    signedIds.add(w.getEmployeeId());
                }
                for (QualityDefect.Person p : crews(conn, ctx, d, o, o == latest).values()) {
                    if (!signedIds.contains(p.getEmployeeId())) {
                        o.getToSign().add(p);
                    }
                }
            }
        }
    }

    /** The newest occurrence not discarded (occurrences come newest first), or null. */
    private static QualityDefect.Occurrence latest(List<QualityDefect.Occurrence> occ) {
        for (QualityDefect.Occurrence o : occ) {
            if (!o.isDiscarded()) {
                return o;
            }
        }
        return null;
    }

    /** The defect's lines the user leads (TL) or supervises (SV) on the shift running now. */
    private static Set<Long> myLinesNow(Context ctx, QualityDefect d) {
        Set<Long> out = new LinkedHashSet<Long>();
        String shift = ctx.moment.getShiftCode();
        if (shift == null) {
            return out;
        }
        long me = ctx.user.getEmployeeId();
        for (QualityDefect.LineRef line : d.getLines()) {
            if (ctx.user.isTl()) {
                LineLeaders.Leader l = ctx.leaders.effective(line.getLineId(), shift);
                if (l != null && l.getEmployeeId() == me) {
                    out.add(line.getLineId());
                }
            } else if (ctx.user.isSv()) {
                LineLeaders.Supervisor v = ctx.leaders.supervisor(line.getLineId(), shift);
                if (v != null && v.getEmployeeId() == me) {
                    out.add(line.getLineId());
                }
            }
        }
        return out;
    }

    /**
     * The crews asked to sign an occurrence (owner: both shifts): for each roster line and shift, the
     * people working on the defect's lines on the FIRST roster from the occurrence's work date on.
     * Person by employee id (their first such roster).
     * Critical defect, newest occurrence (owner, 2026-12-11): also everyone who worked on its lines (only
     * its section when one is set) from the occurrence's work date until today, so people added to the
     * roster later must sign too (marked "later").
     */
    private Map<Long, QualityDefect.Person> crews(Connection conn, Context ctx, QualityDefect d,
                                                  QualityDefect.Occurrence o, boolean newest) throws SQLException {
        List<Long> lines = new ArrayList<Long>();
        for (QualityDefect.LineRef l : d.getLines()) {
            lines.add(l.getLineId());
        }
        List<QualityDefect.Person> rows = dao.working(conn, lines, o.getWorkDate(),
                o.getWorkDate().plusDays(CREW_DAYS), null, -1);
        Map<String, LocalDate> first = new HashMap<String, LocalDate>();
        for (QualityDefect.Person p : rows) {        // rows come oldest date first
            String key = p.getRosterLineId() + "|" + p.getShiftCode();
            if (!first.containsKey(key)) {
                first.put(key, p.getWorkDate());
            }
        }
        Map<Long, QualityDefect.Person> out = new LinkedHashMap<Long, QualityDefect.Person>();
        for (QualityDefect.Person p : rows) {
            if (p.getWorkDate().equals(first.get(p.getRosterLineId() + "|" + p.getShiftCode()))
                    && !out.containsKey(p.getEmployeeId())) {
                p.setExpected(true);
                out.put(p.getEmployeeId(), p);
            }
        }
        if (d.isCritical() && newest && ctx.moment.getWorkDate() != null) {
            LocalDate to = ctx.moment.getWorkDate().isBefore(o.getWorkDate()) ? o.getWorkDate() : ctx.moment.getWorkDate();
            for (QualityDefect.Person p : dao.working(conn, lines, o.getWorkDate(), to, null, -1, d.getSectionId())) {
                if (!out.containsKey(p.getEmployeeId())) {
                    p.setExpected(true);
                    p.setLater(true);
                    out.put(p.getEmployeeId(), p);
                }
            }
        }
        return out;
    }

    /** People working right now on the defect's lines the user leads, marked signed / asked to sign. */
    private List<QualityDefect.Person> workingNow(Connection conn, Context ctx, QualityDefect d,
                                                  QualityDefect.Occurrence o) throws SQLException {
        Set<Long> mine = myLinesNow(ctx, d);
        List<QualityDefect.Person> out = new ArrayList<QualityDefect.Person>();
        if (mine.isEmpty() || ctx.moment.getShiftCode() == null) {
            return out;
        }
        Set<Long> signed = dao.signedIds(conn, o.getOccurrenceId());
        Set<Long> expected = crews(conn, ctx, d, o, o == latest(d.getOccurrences())).keySet();
        Set<Long> seen = new java.util.HashSet<Long>();
        for (QualityDefect.Person p : dao.working(conn, mine, ctx.moment.getWorkDate(), ctx.moment.getWorkDate(),
                ctx.moment.getShiftCode(), ctx.moment.getMinutesIn())) {
            if (seen.add(p.getEmployeeId())) {
                p.setSigned(signed.contains(p.getEmployeeId()));
                p.setExpected(expected.contains(p.getEmployeeId()));
                out.add(p);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ checks

    /** May record floor trainings of some kind (the exact kind is checked once the record is read). */
    private static void requireRecorder(CurrentUser user) {
        if (!mayRecordAny(user)) {
            throw new UserException("quality.notAllowed");
        }
    }

    private static void requireRecorder(CurrentUser user, String kind) {
        if (!mayRecord(user, kind)) {
            throw new UserException("quality.notAllowed");
        }
    }

    /** The training, after checking the user may record that kind. */
    private QualityDefect requireRecorderOf(Connection conn, CurrentUser user, long defectId) throws SQLException {
        QualityDefect d = dao.find(conn, defectId);
        requireRecorder(user, d.getKind());
        return d;
    }

    /** A general training's name: required, at most MAX_TITLE characters. */
    static String checkTitle(String text) {
        String title = WarningService.text(text, MAX_TITLE);
        if (title == null) {
            throw new UserException("floor.titleRequired");
        }
        return title;
    }

    private LocalDate workDate() throws SQLException {
        return new ClockService(dataSource, clock).now().getWorkDate();
    }

    /** Every field of an occurrence is required (owner: a description in all cases). Returns them cleaned. */
    private OccurrenceInput checkOccurrence(OccurrenceInput in, boolean general) {
        if (in == null || in.occurredOn == null || in.occurredOn.isAfter(LocalDate.now(clock))) {
            throw new UserException("quality.badDate");
        }
        if (general) {
            // A general training: date + description only (no where found, no root cause).
            OccurrenceInput out = new OccurrenceInput();
            out.occurredOn = in.occurredOn;
            out.description = WarningService.text(in.description, MAX_TEXT);
            if (out.description == null) {
                throw new UserException("quality.descriptionRequired");
            }
            return out;
        }
        if (in.foundAt == null || !QualityDefect.FOUND_AT.contains(in.foundAt)) {
            throw new UserException("quality.pickFoundAt");
        }
        OccurrenceInput out = new OccurrenceInput();
        out.occurredOn = in.occurredOn;
        out.foundAt = in.foundAt;
        out.description = WarningService.text(in.description, MAX_TEXT);
        if (out.description == null) {
            throw new UserException("quality.descriptionRequired");
        }
        out.rootCause = WarningService.text(in.rootCause, MAX_TEXT);
        if (out.rootCause == null) {
            throw new UserException("quality.rootCauseRequired");
        }
        return out;
    }

    /** A category and one of its types. */
    static void checkKind(String category, String type) {
        List<String> types = category == null ? null : QualityDefect.CATEGORIES.get(category);
        if (types == null) {
            throw new UserException("quality.pickCategory");
        }
        if (type == null || !types.contains(type)) {
            throw new UserException("quality.pickType");
        }
    }

    /**
     * The optional section (on one of the lines picked, active) and station (of that section, active).
     * Returns " at section X, station Y" for the audit (empty when none).
     */
    private String checkPlace(Connection conn, Set<Long> lineIds, Long sectionId, Long stationId) throws SQLException {
        if (sectionId == null) {
            if (stationId != null) {
                throw new UserException("quality.pickSectionFirst");
            }
            return "";
        }
        Object[] s = dao.sectionInfo(conn, sectionId);
        if (s == null || !(Boolean) s[2]) {
            throw new UserException("quality.badSection");
        }
        if (!lineIds.contains((Long) s[0])) {
            throw new UserException("quality.sectionNotOnLines");
        }
        String out = " at section " + s[1];
        if (stationId != null) {
            Object[] st = dao.stationInfo(conn, stationId);
            if (st == null || !(Boolean) st[2] || !sectionId.equals(st[0])) {
                throw new UserException("quality.badStation");
            }
            out += ", station " + st[1];
        }
        return out;
    }

    /** Sections (with stations) for the form's lists. */
    public List<QualityDefect.SectionChoice> sectionChoices() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return dao.sectionChoices(conn);
        }
    }

    /** {content type, bytes} per picture, each checked; refuses more than MAX_PICTURES in all. */
    static List<Object[]> checkPictures(List<byte[]> files, int already) {
        List<Object[]> out = new ArrayList<Object[]>();
        if (files == null) {
            return out;
        }
        for (byte[] f : files) {
            if (f == null || f.length == 0) {
                continue;
            }
            if (f.length > MAX_PICTURE_BYTES) {
                throw new UserException("quality.pictureTooBig", MAX_PICTURE_BYTES / (1024 * 1024));
            }
            String type = LayoutService.typeOf(f);
            if (type == null || LayoutService.sizeOf(f) == null) {
                throw new UserException("quality.pictureType");
            }
            out.add(new Object[] {type, f});
        }
        if (already + out.size() > MAX_PICTURES) {
            throw new UserException("quality.tooManyPictures", MAX_PICTURES);
        }
        return out;
    }

    private void savePictures(Connection conn, long occurrenceId, List<Object[]> pictures, CurrentUser user,
                              Timestamp at) throws SQLException {
        for (Object[] p : pictures) {
            dao.insertPicture(conn, occurrenceId, (String) p[0], (byte[]) p[1], user.getEmployeeId(), at);
        }
    }

    /** The lines picked: active, at least one. Line id -> name. */
    private static Map<Long, String> checkLines(Connection conn, Collection<Long> ids) throws SQLException {
        Map<Long, String> out = new LinkedHashMap<Long, String>();
        StructureDao structure = new StructureDao();
        if (ids != null) {
            for (Long id : ids) {
                if (id == null) {
                    continue;
                }
                LineRow l = structure.findLine(conn, id);
                if (l == null || !l.isActive()) {
                    throw new UserException("quality.badLine");
                }
                out.put(id, l.getName());
            }
        }
        if (out.isEmpty()) {
            throw new UserException("quality.pickLine");
        }
        return out;
    }

    private static String cut(String s) {
        return s.length() > 120 ? s.substring(0, 120) + "..." : s;
    }
}
