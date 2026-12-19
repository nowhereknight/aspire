package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.sql.Connection;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.TestClock;
import com.ajinusa.aspire.TestData;
import com.ajinusa.aspire.TestDb;
import com.ajinusa.aspire.dao.EmployeeDao;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.util.UserException;

/**
 * Trainings (owner, 2026-12-05): the Training Manager creates training types (validity, passing
 * score, who approves) and records each person's certificate; stations can need trainings.
 */
class TrainingServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 5);

    private DataSource ds;
    private TrainingService trainings;
    private CertificationService certs;
    private long admin;
    private long trainer;
    private long trainer2;
    private long svDay;
    private long svNight;
    private long quality;
    private long w1;
    private long s1;
    private long st1;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        TestClock clock = new TestClock(LocalDateTime.of(2026, 12, 5, 9, 0).atZone(ZoneId.systemDefault()).toInstant());
        trainings = new TrainingService(ds, clock);
        certs = new CertificationService(ds, clock);
        admin = person("1000", "ADMIN", null);
        new StructureImportService(ds).importCsv(new StringReader(
                "Line code,Line name,Parent line code,Section code,Section name,Station code,Station name\n"
                + "L1,Line 1,,S1,Section 1,ST1,Station 1\n"), "p.csv", admin, "UPLOAD");
        s1 = Long.parseLong(TestData.one(ds, "SELECT section_id FROM section WHERE section_code = 'S1'"));
        st1 = Long.parseLong(TestData.one(ds, "SELECT station_id FROM station WHERE station_code = 'ST1'"));
        trainer = person("1200", "TRAINING", null);
        trainer2 = person("1201", "TRAINING", null);
        svDay = person("2001", "SV", "DAY");
        svNight = person("2002", "SV", "NIGHT");
        quality = person("2005", "QUALITY", null);
        w1 = person("3001", "OPERATOR", "DAY");
    }

    private long person(String associateId, String role, String shift) throws Exception {
        long id = TestData.employee(ds, associateId, role, "ACTIVE", null);
        TestData.exec(ds, "UPDATE aspire_employee SET shift_code = ? WHERE employee_id = ?", shift, id);
        return id;
    }

    private CurrentUser user(long employeeId) throws Exception {
        try (Connection c = ds.getConnection()) {
            return new EmployeeDao().loadCurrentUser(c, employeeId);
        }
    }

    private interface Action {
        void run() throws Exception;
    }

    private static String keyOf(Action action) throws Exception {
        try {
            action.run();
        } catch (UserException e) {
            return e.getMsg().getKey();
        }
        return "(no error)";
    }

    private long newTraining(String name, String months, String passing, String approver) throws Exception {
        TrainingService.TrainingForm f = new TrainingService.TrainingForm();
        f.name = name;
        f.validityMonths = months;
        f.passingScore = passing;
        f.approverRole = approver;
        return trainings.saveTraining(user(trainer), f);
    }

    private TrainingService.RecordForm record(long trainingId, String score) throws Exception {
        TrainingService.RecordForm f = new TrainingService.RecordForm();
        f.trainingId = trainingId;
        f.pickId = w1;
        f.trainedOn = TODAY.minusDays(1);
        f.score = score;
        f.signatureId = certs.saveSignature(user(trainer), TestData.signature());
        return f;
    }

    private String status(long certId) throws Exception {
        return TestData.one(ds, "SELECT status FROM training_cert WHERE tcert_id = ?", certId);
    }

    @Test
    void theTrainingManagerCreatesTrainingsWithTheirRules() throws Exception {
        assertEquals(5, trainings.trainings().size()); // seeded: forklift, CO2 welding, ...
        TrainingService.TrainingForm f = new TrainingService.TrainingForm();
        f.name = "Brazing";
        f.approverRole = "NONE";
        assertEquals("training.notAllowed", keyOf(() -> trainings.saveTraining(user(svDay), f)));
        f.validityMonths = "200";
        assertEquals("training.badValidity", keyOf(() -> trainings.saveTraining(user(trainer), f)));
        f.validityMonths = "12";
        f.passingScore = "120";
        assertEquals("training.badPassing", keyOf(() -> trainings.saveTraining(user(trainer), f)));
        f.passingScore = null;
        long id = trainings.saveTraining(user(trainer), f);
        assertEquals(6, trainings.trainings().size());
        f.name = "brazing"; // same name, any case
        assertEquals("training.nameTaken", keyOf(() -> trainings.saveTraining(user(admin), f)));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'TRAINING_ADD' AND entity_id = ?", id));
    }

    @Test
    void aScoreUnderThePassingScoreIsKeptAsNotPassedAndANewPassSupersedesTheOldOne() throws Exception {
        long t = newTraining("Hoist", "12", "80", "NONE");
        assertEquals("training.notAllowed", keyOf(() -> trainings.record(user(admin), record(t, "90"))));
        assertEquals("training.scoreRequired", keyOf(() -> trainings.record(user(trainer), record(t, ""))));
        long failed = trainings.record(user(trainer), record(t, "79.5"));
        assertEquals("FAILED", status(failed));
        long first = trainings.record(user(trainer), record(t, "85"));
        assertEquals("ACTIVE", status(first));
        assertTrue(TestData.one(ds, "SELECT expires_on FROM training_cert WHERE tcert_id = ?", first).startsWith("2027-12-04"));
        long second = trainings.record(user(trainer), record(t, "95"));
        assertEquals("SUPERSEDED", status(first));
        assertEquals("ACTIVE", status(second));
        // Someone else's signature is refused.
        TrainingService.RecordForm f = record(t, "90");
        f.signatureId = certs.saveSignature(user(svDay), TestData.signature());
        assertEquals("cert.signatureBad", keyOf(() -> trainings.record(user(trainer), f)));

        // Void: the Training Manager or QUALITY, with a note.
        assertEquals("training.notAllowed", keyOf(() -> trainings.voidCert(user(svDay), second, "x")));
        assertEquals("training.voidNeedsNote", keyOf(() -> trainings.voidCert(user(quality), second, " ")));
        trainings.voidCert(user(quality), second, "Failed the audit");
        assertEquals("VOIDED", status(second));
    }

    @Test
    void theChosenApproverDecides() throws Exception {
        long bySv = newTraining("Crane", null, null, "SV");
        TrainingService.RecordForm f = record(bySv, null);
        f.passed = true;
        long c = trainings.record(user(trainer), f);
        assertEquals("PENDING", status(c));
        assertEquals("training.pendingExists", keyOf(() -> trainings.record(user(trainer), f)));
        long nightSig = certs.saveSignature(user(svNight), TestData.signature());
        assertEquals("training.notAllowed", keyOf(() -> trainings.decide(user(svNight), c, true, null, nightSig)));
        assertEquals("training.notAllowed", keyOf(() -> trainings.decide(user(quality), c, true, null, null)));
        long daySig = certs.saveSignature(user(svDay), TestData.signature());
        assertEquals("cert.rejectNote", keyOf(() -> trainings.decide(user(svDay), c, false, null, null)));
        assertEquals("cert.signRequired", keyOf(() -> trainings.decide(user(svDay), c, true, null, null)));
        trainings.decide(user(svDay), c, true, null, daySig);
        assertEquals("ACTIVE", status(c));
        assertEquals("cert.changed", keyOf(() -> trainings.decide(user(svDay), c, true, null, daySig)));

        // Approved by another training manager: not the one who recorded it.
        long byTm = newTraining("Laser", null, null, "TRAINING");
        TrainingService.RecordForm g = record(byTm, null);
        g.passed = true;
        long c2 = trainings.record(user(trainer), g);
        long ownSig = certs.saveSignature(user(trainer), TestData.signature());
        assertEquals("training.notAllowed", keyOf(() -> trainings.decide(user(trainer), c2, true, null, ownSig)));
        trainings.decide(user(trainer2), c2, false, "Redo the practical part", null);
        assertEquals("REJECTED", status(c2));
    }

    @Test
    void stationsNeedTrainingsAndThePersonMustHoldThemValid() throws Exception {
        long co2 = Long.parseLong(TestData.one(ds, "SELECT training_id FROM training WHERE code = 'CO2_WELDING'"));
        Map<Long, Set<Long>> wanted = new HashMap<Long, Set<Long>>();
        wanted.put(st1, new HashSet<Long>(Collections.singleton(co2)));
        assertEquals("training.notAllowed", keyOf(() -> trainings.saveStationTrainings(user(trainer), s1, wanted)));
        trainings.saveStationTrainings(user(admin), s1, wanted);
        try (Connection conn = ds.getConnection()) {
            assertTrue(TrainingService.needsTrainings(conn, s1));
            assertEquals(1, TrainingService.missing(conn, s1, w1, TODAY).size());
            TestData.trainingCert(ds, w1, "CO2_WELDING", trainer);
            assertTrue(TrainingService.missing(conn, s1, w1, TODAY).isEmpty());
            // Expired = missing again.
            TestData.exec(ds, "UPDATE training_cert SET expires_on = DATE '2026-12-01' WHERE employee_id = ?", w1);
            assertEquals(1, TrainingService.missing(conn, s1, w1, TODAY).size());
        }
        // Unticked: the section no longer needs it.
        wanted.put(st1, new HashSet<Long>());
        trainings.saveStationTrainings(user(admin), s1, wanted);
        try (Connection conn = ds.getConnection()) {
            assertTrue(!TrainingService.needsTrainings(conn, s1));
        }
    }
}
