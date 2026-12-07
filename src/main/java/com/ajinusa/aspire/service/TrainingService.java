package com.ajinusa.aspire.service;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.CertificationDao;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.dao.Settings;
import com.ajinusa.aspire.dao.StructureDao;
import com.ajinusa.aspire.dao.TrainingDao;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.StationRow;
import com.ajinusa.aspire.model.Training;
import com.ajinusa.aspire.model.TrainingCert;
import com.ajinusa.aspire.model.UserRow;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.AssociateIds;
import com.ajinusa.aspire.util.UserException;

/**
 * Trainings (owner, 2026-12-05). The Training Manager (role TRAINING) creates training types
 * "from scratch" with their rules (how long a certificate is valid, the passing score, who
 * approves), then records each person's certificate:
 *
 *   score under the passing score (or "not passed") -> FAILED (kept as a record)
 *   passed, approver NONE  -> ACTIVE at once (the previous ACTIVE one -> SUPERSEDED)
 *   passed, approver set   -> PENDING -> ACTIVE (approver signs) or REJECTED (note needed)
 *   ACTIVE -> VOIDED (Training Manager or QUALITY, note needed)
 *
 * Expires = training date + validity months (blank = never). At most one PENDING and one
 * ACTIVE per person + training. The recorder signs every certificate. Approvers: SV = an SV
 * of the person's shift (or any SV for a person with no shift), QUALITY, or a Training
 * Manager other than the one who recorded it. Nobody records or decides their own.
 *
 * Stations can need trainings (ADMIN, section page): whoever is placed on the section must
 * hold all of them, valid on the work date, AND be U/O on the section (RosterService).
 * Trainings marked "forklift drivers" are needed to be placed as a driver (DriverService).
 * Audited TRAINING_ADD / TRAINING_UPDATE / TRAINING_CERT_ADD / _APPROVE / _REJECT / _VOID /
 * STATION_TRAINING.
 */
public class TrainingService {

    static final int MAX_NAME = 100;
    static final int MAX_NOTE = 1000;

    private final DataSource dataSource;
    private final Clock clock;
    private final TrainingDao dao = new TrainingDao();
    private final EmployeeDao employeeDao = new EmployeeDao();
    private final CertificationDao certDao = new CertificationDao();
    private final StructureDao structureDao = new StructureDao();
    private final AuditDao auditDao;

    public TrainingService(DataSource dataSource) {
        this(dataSource, AppClock.INSTANCE);
    }

    public TrainingService(DataSource dataSource, Clock clock) {
        this.dataSource = dataSource;
        this.clock = clock;
        this.auditDao = new AuditDao(clock);
    }

    /** Creates and changes training types: Training Manager or ADMIN. */
    public static boolean mayManage(CurrentUser u) { return u.isTraining() || u.isAdmin(); }
    /** Records certificates: Training Manager. */
    public static boolean mayRecord(CurrentUser u) { return u.isTraining(); }
    /** Voids a certificate: Training Manager or QUALITY. */
    public static boolean mayVoid(CurrentUser u) { return u.isTraining() || u.isQuality(); }

    // ------------------------------------------------------------------ training types

    public List<Training> trainings() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return dao.list(conn, LocalDate.now(clock));
        }
    }

    /** Active trainings only (pickers). */
    public List<Training> activeTrainings() throws SQLException {
        List<Training> out = new ArrayList<Training>();
        for (Training t : trainings()) {
            if (t.isActive()) {
                out.add(t);
            }
        }
        return out;
    }

    public Training training(long id) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            Training t = dao.find(conn, id);
            if (t == null) {
                throw new UserException("error.notFound.text");
            }
            return t;
        }
    }

    /** What the training form sends (text, checked here). */
    public static final class TrainingForm {
        public Long id;
        public String name;
        public String nameEs;
        public String nameKo;
        public String description;
        public String validityMonths;
        public String passingScore;
        public String approverRole;
        public boolean driver;
        public boolean active = true;
    }

    /** Adds (id null) or changes a training type. Returns its id. */
    public long saveTraining(final CurrentUser user, final TrainingForm f) throws SQLException {
        if (!mayManage(user)) {
            throw new UserException("training.notAllowed");
        }
        final Training t = new Training();
        t.setNameEn(WarningService.text(f.name, MAX_NAME));
        if (t.getNameEn() == null) {
            throw new UserException("training.nameRequired");
        }
        t.setNameEs(WarningService.text(f.nameEs, MAX_NAME));
        t.setNameKo(WarningService.text(f.nameKo, MAX_NAME));
        t.setDescription(WarningService.text(f.description, MAX_NOTE));
        String months = WarningService.text(f.validityMonths, 5);
        if (months != null) {
            try {
                int m = Integer.parseInt(months);
                if (m < 1 || m > 120) {
                    throw new NumberFormatException();
                }
                t.setValidityMonths(m);
            } catch (NumberFormatException e) {
                throw new UserException("training.badValidity");
            }
        }
        String score = WarningService.text(f.passingScore, 8);
        if (score != null) {
            BigDecimal s = score(score);
            if (s == null) {
                throw new UserException("training.badPassing");
            }
            t.setPassingScore(s);
        }
        if (f.approverRole == null || !Training.APPROVERS.contains(f.approverRole)) {
            throw new UserException("training.pickApprover");
        }
        t.setApproverRole(f.approverRole);
        t.setDriver(f.driver);
        t.setActive(f.active);
        return Tx.run(dataSource, new Tx.Work<Long>() {
            @Override
            public Long run(Connection conn) throws SQLException {
                Long same = dao.findByName(conn, t.getNameEn());
                if (same != null && (f.id == null || same.longValue() != f.id)) {
                    throw new UserException("training.nameTaken", t.getNameEn());
                }
                if (f.id == null) {
                    t.setCode(code(conn, t.getNameEn()));
                    long id = dao.insert(conn, t, user.getEmployeeId(), auditDao.now());
                    auditDao.log(conn, user.getEmployeeId(), null, "TRAINING_ADD", "TRAINING", id, describe(t));
                    return id;
                }
                Training old = dao.find(conn, f.id);
                if (old == null) {
                    throw new UserException("error.notFound.text");
                }
                t.setTrainingId(f.id);
                t.setCode(old.getCode());
                dao.update(conn, t);
                auditDao.log(conn, user.getEmployeeId(), null, "TRAINING_UPDATE", "TRAINING", f.id,
                        describe(old) + " -> " + describe(t));
                return f.id;
            }
        });
    }

    /** "CO2 welding" -> "CO2_WELDING" (first free; "_2", "_3"... if taken). */
    private String code(Connection conn, String name) throws SQLException {
        String base = name.toUpperCase(java.util.Locale.ROOT).replaceAll("[^A-Z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (base.isEmpty()) {
            base = "TRAINING";
        }
        base = base.length() > 26 ? base.substring(0, 26) : base;
        String code = base;
        for (int i = 2; dao.codeExists(conn, code); i++) {
            code = base + "_" + i;
        }
        return code;
    }

    private static String describe(Training t) {
        return "\"" + t.getNameEn() + "\" valid " + (t.getValidityMonths() == null ? "forever" : t.getValidityMonths() + " months")
                + ", passing " + (t.getPassingScore() == null ? "pass/fail" : t.getPassingScoreText() + "%")
                + ", approver " + t.getApproverRole() + (t.isDriver() ? ", forklift drivers" : "")
                + (t.isActive() ? "" : ", inactive");
    }

    /** "85" / "85.5" / "85%" -> 0..100, else null. */
    static BigDecimal score(String text) {
        try {
            BigDecimal s = new BigDecimal(text.trim().replace("%", "").replace(',', '.'));
            return s.signum() < 0 || s.compareTo(BigDecimal.valueOf(100)) > 0 ? null : s.setScale(1, java.math.RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ certificates

    /** What the record form sends. */
    public static final class RecordForm {
        public long trainingId;
        public Long pickId;
        public String typed;
        public LocalDate trainedOn;
        public String score;
        /** Pass / fail trainings (no score): ticked = passed. */
        public boolean passed;
        public String trainer;
        public String note;
        public Long signatureId;
    }

    /** Records a certificate. Returns its id. */
    public long record(final CurrentUser user, final RecordForm f) throws SQLException {
        if (!mayRecord(user)) {
            throw new UserException("training.notAllowed");
        }
        return Tx.run(dataSource, new Tx.Work<Long>() {
            @Override
            public Long run(Connection conn) throws SQLException {
                Training t = dao.find(conn, f.trainingId);
                if (t == null || !t.isActive()) {
                    throw new UserException("training.inactive");
                }
                UserRow w = person(conn, f.pickId, f.typed);
                if (w == null || !w.isActive()) {
                    throw new UserException("warning.noPerson");
                }
                if (w.getEmployeeId() == user.getEmployeeId()) {
                    throw new UserException("cert.self");
                }
                LocalDate today = LocalDate.now(clock);
                if (f.trainedOn == null || f.trainedOn.isAfter(today)) {
                    throw new UserException("training.badDate");
                }
                certDao.lockEmployee(conn, w.getEmployeeId());
                TrainingCert c = new TrainingCert();
                c.setTrainingId(t.getTrainingId());
                c.setEmployeeId(w.getEmployeeId());
                c.setTrainedOn(f.trainedOn);
                boolean passed;
                if (t.isScored()) {
                    BigDecimal s = f.score == null || f.score.trim().isEmpty() ? null : score(f.score);
                    if (s == null) {
                        throw new UserException("training.scoreRequired");
                    }
                    c.setScore(s);
                    passed = s.compareTo(t.getPassingScore()) >= 0;
                } else {
                    passed = f.passed;
                }
                c.setTrainerName(WarningService.text(f.trainer, MAX_NAME));
                c.setNote(WarningService.text(f.note, MAX_NOTE));
                c.setExpiresOn(t.getValidityMonths() == null ? null : f.trainedOn.plusMonths(t.getValidityMonths()));
                c.setRecordedBy(user.getEmployeeId());
                c.setRecorderSignatureId(ownSignature(conn, user, f.signatureId));
                Long oldActive = dao.certIn(conn, w.getEmployeeId(), t.getTrainingId(), "ACTIVE");
                if (!passed) {
                    c.setStatus("FAILED");
                } else if (t.isNeedsApproval()) {
                    if (dao.certIn(conn, w.getEmployeeId(), t.getTrainingId(), "PENDING") != null) {
                        throw new UserException("training.pendingExists");
                    }
                    c.setStatus("PENDING");
                } else {
                    c.setStatus("ACTIVE");
                }
                long id = dao.insertCert(conn, c, auditDao.now());
                if ("ACTIVE".equals(c.getStatus()) && oldActive != null) {
                    dao.supersede(conn, oldActive, id);
                }
                auditDao.log(conn, user.getEmployeeId(), null, "TRAINING_CERT_ADD", "EMPLOYEE", w.getEmployeeId(),
                        "Training certificate #" + id + " " + w.getAssociateId() + " \"" + t.getNameEn() + "\" "
                        + c.getTrainedOn() + (c.getScore() == null ? "" : " score " + c.getScoreText()) + " -> "
                        + c.getStatus() + ", signature #" + c.getRecorderSignatureId());
                return id;
            }
        });
    }

    /** Approves (signature needed) or rejects (note needed) a PENDING certificate. */
    public void decide(final CurrentUser user, final long certId, final boolean approve, final String note,
                       final Long signatureId) throws SQLException {
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                TrainingCert c = dao.findCert(conn, certId);
                if (c == null) {
                    throw new UserException("error.notFound.text");
                }
                Training t = dao.find(conn, c.getTrainingId());
                if (!c.isPending()) {
                    throw new UserException("cert.changed");
                }
                if (!mayDecide(conn, user, c, t)) {
                    throw new UserException("training.notAllowed");
                }
                String why = WarningService.text(note, MAX_NOTE);
                certDao.lockEmployee(conn, c.getEmployeeId());
                if (approve) {
                    Long sig = ownSignature(conn, user, signatureId);
                    Long oldActive = dao.certIn(conn, c.getEmployeeId(), c.getTrainingId(), "ACTIVE");
                    if (dao.decide(conn, certId, "ACTIVE", user.getEmployeeId(), why, sig, auditDao.now()) == 0) {
                        throw new UserException("cert.changed");
                    }
                    if (oldActive != null) {
                        dao.supersede(conn, oldActive, certId);
                    }
                } else {
                    if (why == null) {
                        throw new UserException("cert.rejectNote");
                    }
                    if (dao.decide(conn, certId, "REJECTED", user.getEmployeeId(), why, null, auditDao.now()) == 0) {
                        throw new UserException("cert.changed");
                    }
                }
                auditDao.log(conn, user.getEmployeeId(), null, approve ? "TRAINING_CERT_APPROVE" : "TRAINING_CERT_REJECT",
                        "EMPLOYEE", c.getEmployeeId(), "Training certificate #" + certId + " " + c.getAssociateId()
                        + " \"" + t.getNameEn() + "\"" + (why == null ? "" : ": " + why)
                        + (approve ? ", signature #" + signatureId : ""));
                return null;
            }
        });
    }

    public void voidCert(final CurrentUser user, final long certId, final String note) throws SQLException {
        if (!mayVoid(user)) {
            throw new UserException("training.notAllowed");
        }
        final String why = WarningService.text(note, MAX_NOTE);
        if (why == null) {
            throw new UserException("training.voidNeedsNote");
        }
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                TrainingCert c = dao.findCert(conn, certId);
                if (c == null || c.getEmployeeId() == user.getEmployeeId()
                        || dao.voidCert(conn, certId, user.getEmployeeId(), why, auditDao.now()) == 0) {
                    throw new UserException("cert.changed");
                }
                auditDao.log(conn, user.getEmployeeId(), null, "TRAINING_CERT_VOID", "EMPLOYEE", c.getEmployeeId(),
                        "Training certificate #" + certId + " " + c.getAssociateId() + " voided: " + why);
                return null;
            }
        });
    }

    /** May this user approve / reject this PENDING certificate? */
    private boolean mayDecide(Connection conn, CurrentUser user, TrainingCert c, Training t) throws SQLException {
        if (!c.isPending() || c.getEmployeeId() == user.getEmployeeId()) {
            return false;
        }
        switch (t.getApproverRole()) {
            case "SV":
                if (!user.isSv()) {
                    return false;
                }
                UserRow me = employeeDao.findUser(conn, user.getEmployeeId());
                String mine = me == null ? null : me.getShiftCode();
                return mine == null || c.getShiftCode() == null || mine.equals(c.getShiftCode());
            case "QUALITY":
                return user.isQuality();
            case "TRAINING":
                return user.isTraining() && c.getRecordedBy() != user.getEmployeeId();
            default:
                return false;
        }
    }

    private Long ownSignature(Connection conn, CurrentUser user, Long signatureId) throws SQLException {
        if (signatureId == null) {
            throw new UserException("cert.signRequired");
        }
        Long owner = certDao.signatureOwner(conn, signatureId);
        if (owner == null || owner != user.getEmployeeId()) {
            throw new UserException("cert.signatureBad");
        }
        return signatureId;
    }

    // ------------------------------------------------------------------ reading

    /** Certificates of one training, with dates worked out and what this user may do. */
    public List<TrainingCert> certsOf(CurrentUser user, long trainingId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return prepare(conn, user, dao.certs(conn, trainingId, null));
        }
    }

    /** One person's certificates (worker page). */
    public List<TrainingCert> personCerts(CurrentUser user, long employeeId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return prepare(conn, user, dao.certs(conn, null, employeeId));
        }
    }

    /** Certificates waiting for this user's approval. */
    public List<TrainingCert> waitingForMe(CurrentUser user) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            List<TrainingCert> out = new ArrayList<TrainingCert>();
            for (TrainingCert c : prepare(conn, user, dao.pending(conn))) {
                if (c.isCanDecide()) {
                    out.add(c);
                }
            }
            return out;
        }
    }

    public TrainingCert cert(CurrentUser user, long certId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            TrainingCert c = dao.findCert(conn, certId);
            if (c == null) {
                throw new UserException("error.notFound.text");
            }
            return prepare(conn, user, new ArrayList<TrainingCert>(Collections.singletonList(c))).get(0);
        }
    }

    public List<String> stationsNeeding(long trainingId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return dao.stationsNeeding(conn, trainingId);
        }
    }

    private List<TrainingCert> prepare(Connection conn, CurrentUser user, List<TrainingCert> rows) throws SQLException {
        LocalDate today = LocalDate.now(clock);
        int warn = Settings.getInt(conn, Settings.EXPIRY_WARNING_DAYS);
        Map<Long, Training> types = new java.util.HashMap<Long, Training>();
        for (TrainingCert c : rows) {
            c.markDates(today, warn);
            Training t = types.get(c.getTrainingId());
            if (t == null) {
                t = dao.find(conn, c.getTrainingId());
                types.put(c.getTrainingId(), t);
            }
            c.setCanDecide(mayDecide(conn, user, c, t));
            c.setCanVoid(c.isActive() && mayVoid(user) && c.getEmployeeId() != user.getEmployeeId());
        }
        return rows;
    }

    // ------------------------------------------------------------------ stations (ADMIN, section page)

    /** stationId -> training ids set on the stations of a section. */
    public Map<Long, Set<Long>> stationTrainings(long sectionId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return dao.stationTrainings(conn, sectionId);
        }
    }

    /**
     * Sets the trainings each station of a section needs (ADMIN; one Save for all). Stations not
     * of this section are refused. Returns how many stations changed.
     */
    public int saveStationTrainings(final CurrentUser user, final long sectionId, final Map<Long, Set<Long>> wanted)
            throws SQLException {
        if (!user.isAdmin()) {
            throw new UserException("training.notAllowed");
        }
        return Tx.run(dataSource, new Tx.Work<Integer>() {
            @Override
            public Integer run(Connection conn) throws SQLException {
                Map<Long, Set<Long>> now = dao.stationTrainings(conn, sectionId);
                Map<Long, String> names = dao.names(conn);
                int changed = 0;
                for (StationRow st : structureDao.stationsOfSection(conn, sectionId)) {
                    if (!wanted.containsKey(st.getStationId())) {
                        continue; // not on the form (inactive stations): left as they are
                    }
                    Set<Long> want = wanted.get(st.getStationId());
                    Set<Long> have = now.containsKey(st.getStationId()) ? now.get(st.getStationId())
                            : Collections.<Long>emptySet();
                    if (want.equals(have)) {
                        continue;
                    }
                    for (Long id : want) {
                        if (!names.containsKey(id)) {
                            throw new UserException("error.invalidInput");
                        }
                        if (!have.contains(id)) {
                            dao.addStationTraining(conn, st.getStationId(), id);
                        }
                    }
                    for (Long id : have) {
                        if (!want.contains(id)) {
                            dao.removeStationTraining(conn, st.getStationId(), id);
                        }
                    }
                    List<String> list = new ArrayList<String>();
                    for (Long id : want) {
                        list.add(names.get(id));
                    }
                    auditDao.log(conn, user.getEmployeeId(), null, "STATION_TRAINING", "STATION", st.getStationId(),
                            "Station " + st.getStationCode() + " needs: " + (list.isEmpty() ? "nothing" : String.join(", ", list)));
                    changed++;
                }
                return changed;
            }
        });
    }

    // ------------------------------------------------------------------ rosters

    /**
     * The names (English) of trainings a section needs that the person does not hold valid on
     * the date; empty = nothing missing (or the section needs none).
     */
    public static List<String> missing(Connection conn, long sectionId, long employeeId, LocalDate onDate)
            throws SQLException {
        TrainingDao d = new TrainingDao();
        Set<Long> need = d.requiredBySection(conn, Collections.singleton(sectionId)).get(sectionId);
        if (need == null || need.isEmpty()) {
            return Collections.emptyList();
        }
        Set<Long> held = d.held(conn, employeeId, onDate);
        Map<Long, String> names = d.names(conn);
        List<String> out = new ArrayList<String>();
        for (Long id : need) {
            if (!held.contains(id)) {
                out.add(names.get(id));
            }
        }
        return out;
    }

    /** True if the section needs any training. */
    public static boolean needsTrainings(Connection conn, long sectionId) throws SQLException {
        Set<Long> need = new TrainingDao().requiredBySection(conn, Collections.singleton(sectionId)).get(sectionId);
        return need != null && !need.isEmpty();
    }

    /** Names of the driver trainings the person lacks on the date (empty = may drive). */
    public static List<String> missingForDriver(Connection conn, long employeeId, LocalDate onDate) throws SQLException {
        TrainingDao d = new TrainingDao();
        List<Long> need = d.driverTrainings(conn);
        if (need.isEmpty()) {
            return Collections.emptyList();
        }
        Set<Long> held = d.held(conn, employeeId, onDate);
        Map<Long, String> names = d.names(conn);
        List<String> out = new ArrayList<String>();
        for (Long id : new LinkedHashSet<Long>(need)) {
            if (!held.contains(id)) {
                out.add(names.get(id));
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ helpers

    private UserRow person(Connection conn, Long pickId, String typed) throws SQLException {
        if (pickId != null) {
            return employeeDao.findUser(conn, pickId);
        }
        if (typed == null || typed.trim().isEmpty()) {
            return null;
        }
        String t = typed.trim();
        int dot = t.indexOf('·');
        String idPart = dot > 0 ? t.substring(0, dot).trim() : t;
        EmployeeDao.Account account = employeeDao.findAccountByAssociateId(conn, AssociateIds.normalize(idPart));
        return account == null ? null : employeeDao.findUser(conn, account.employeeId);
    }
}
