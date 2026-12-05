package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.TestData;
import com.ajinusa.aspire.TestDb;
import com.ajinusa.aspire.model.LineRow;
import com.ajinusa.aspire.util.UserException;

/** ADMIN changes to the plant structure, each audited. */
class StructureServiceTest {

    private DataSource ds;
    private StructureService service;
    private long adminId;
    private long weldId;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        service = new StructureService(ds);
        adminId = TestData.employee(ds, "1001", "ADMIN", "ACTIVE", null);
        new StructureImportService(ds).importCsv(new StringReader(
                "Line code,Line name,Parent line code,Section code,Section name,Station code,Station name\n"
                + "B-LINE,Line B,,WELD,Welding,W1,Robot 1\n"
                + "A-LINE,Line A,,,,,\n"
                + "A-SUB,Sub of A,A-LINE,,,,\n"), "s.csv", adminId, "UPLOAD");
        weldId = Long.parseLong(TestData.one(ds, "SELECT section_id FROM section WHERE section_code = 'WELD'"));
    }

    @Test
    void lineTreePutsSublinesUnderTheirLine() throws Exception {
        List<LineRow> tree = service.lineTree();
        assertEquals("A-LINE", tree.get(0).getLineCode());
        assertEquals("A-SUB", tree.get(1).getLineCode());
        assertEquals(1, tree.get(1).getDepth());
        assertEquals("B-LINE", tree.get(2).getLineCode());
        assertEquals(0, tree.get(2).getDepth());
    }

    @Test
    void sectionSettingsAreSavedAndAudited() throws Exception {
        service.updateSection(adminId, weldId, " 2 ", true);
        assertEquals("2", TestData.one(ds, "SELECT min_qualified FROM section WHERE section_id = ?", weldId));
        String details = TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'SECTION_UPDATE'");
        // New sections need 3 qualified per shift unless ADMIN changes it (owner, 2026-12-01).
        assertTrue(details.contains("min qualified 3 -> 2"), details);

        // Saving again without changes writes no new audit row, and says nothing changed.
        assertFalse(service.updateSection(adminId, weldId, "2", true));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'SECTION_UPDATE'"));
    }

    @Test
    void linesAreAddedOnScreen() throws Exception {
        // Owner, 2026-12-05: "+ Add line" on the structure screen replaces the import button.
        long lineB = Long.parseLong(TestData.one(ds, "SELECT line_id FROM line WHERE line_code = 'B-LINE'"));
        String nameB = TestData.one(ds, "SELECT name FROM line WHERE line_id = ?", lineB);
        long main = service.createLine(adminId, "  New   ROOF ", null, null, "MQ4a / MVa", "Roof");
        assertEquals("New ROOF|LINE-1|Y", TestData.one(ds,
                "SELECT name || '|' || line_code || '|' || active_yn FROM line WHERE line_id = ?", main));
        assertEquals("MQ4a / MVa", service.lineWithShownValues(main).getShownModelsText());
        assertEquals("Roof", service.lineWithShownValues(main).getShownPartType());
        // A subline: under the line picked, its models and part type are its main line's.
        long sub = service.createLine(adminId, "New ROOF RH", main, null, "Ignored", "Ignored");
        assertEquals("LINE-2", TestData.one(ds, "SELECT line_code FROM line WHERE line_id = ?", sub));
        assertEquals(String.valueOf(main), TestData.one(ds, "SELECT parent_line_id FROM line WHERE line_id = ?", sub));
        assertEquals("MQ4a / MVa", service.lineWithShownValues(sub).getShownModelsText());
        // Names are unique plant-wide (ignoring case) and required.
        assertEquals("structure.lineNameTaken", key(() -> service.createLine(adminId, nameB.toLowerCase(), null, null, null, null)));
        assertEquals("structure.nameRequired", key(() -> service.createLine(adminId, "  ", null, null, null, null)));
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'LINE_ADD'"));
    }

    @Test
    void sectionsAndStationsAreAddedAndRenamedOnScreen() throws Exception {
        // Owner, 2026-12-02: add sections and stations on screen, rename them.
        long lineB = Long.parseLong(TestData.one(ds, "SELECT line_id FROM line WHERE line_code = 'B-LINE'"));
        long sec = service.createSection(adminId, lineB, "  Final   check ");
        assertEquals("Final check|SEC-1|3", TestData.one(ds,
                "SELECT name || '|' || section_code || '|' || min_qualified FROM section WHERE section_id = ?", sec));
        assertEquals("structure.sectionNameTaken", key(() -> service.createSection(adminId, lineB, "WELDING")));
        assertEquals("structure.nameRequired", key(() -> service.createSection(adminId, lineB, "   ")));
        assertEquals("SEC-2", TestData.one(ds, "SELECT section_code FROM section WHERE section_id = ?",
                service.createSection(adminId, lineB, "Second")));

        long st = service.createStation(adminId, sec, "S101");
        assertEquals("S101|ST-1|Y|N", TestData.one(ds, "SELECT name || '|' || station_code || '|' || active_yn "
                + "|| '|' || critical_yn FROM station WHERE station_id = ?", st));
        assertEquals("structure.stationNameTaken", key(() -> service.createStation(adminId, sec, "s101")));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'STATION_ADD'"));

        // Rename the section (Edit section) and the station (stations form).
        assertTrue(service.updateSection(adminId, sec, "Final inspection", "3", true));
        assertEquals("Final inspection", service.section(sec).getName());
        assertEquals("structure.sectionNameTaken", key(() -> service.updateSection(adminId, sec, "Welding", "3", true)));
        java.util.Map<Long, StructureService.StationEdit> edits = new java.util.HashMap<Long, StructureService.StationEdit>();
        edits.put(st, new StructureService.StationEdit("S101 LH", false, false, false, false, false, true, null, null));
        assertEquals(1, service.saveStations(adminId, sec, edits));
        assertEquals("S101 LH", TestData.one(ds, "SELECT name FROM station WHERE station_id = ?", st));
        assertEquals(0, service.saveStations(adminId, sec, edits)); // nothing changed

        // The model list: every model in use.
        service.editLine(adminId, lineB, "MQ4a / MVa", null, true);
        assertEquals(java.util.Arrays.asList("MQ4a", "MVa"), service.allModels());
    }

    private interface Action {
        void run() throws Exception;
    }

    private static String key(Action a) throws Exception {
        try {
            a.run();
        } catch (UserException e) {
            return e.getMsg().getKey();
        }
        return "(no error)";
    }

    @Test
    void stationKindsTagTheirSection() throws Exception {
        // Owner, 2026-12-01: buffing, welding/inspecting, taping/inspection/grinding and a
        // descriptor per station; one active station of a kind tags the whole section.
        new StructureImportService(ds).importCsv(new StringReader(
                "Line code,Line name,Section code,Section name,Station code,Station name\n"
                + "B-LINE,Line B,WELD,Welding,W2,Robot 2\n"), "w2.csv", adminId, "UPLOAD");
        long w1 = Long.parseLong(TestData.one(ds, "SELECT station_id FROM station WHERE station_code = 'W1'"));
        assertFalse(service.section(weldId).isWelding());

        assertTrue(service.saveStation(adminId, w1, true, false, true, false, null, "  Spot   welding, left side "));
        assertTrue(service.section(weldId).isCritical());
        assertTrue(service.section(weldId).isWelding());
        assertFalse(service.section(weldId).isBuffing() || service.section(weldId).isTaping());
        assertEquals("Spot welding, left side", service.stations(weldId).get(0).getDescriptor());
        assertTrue(TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'STATION_UPDATE'")
                .contains("welding/inspecting N -> Y"));
        assertFalse(service.saveStation(adminId, w1, true, false, true, false, null, "Spot welding, left side")); // no change

        // An inactive station does not tag the section.
        service.setStationActive(adminId, w1, false);
        assertFalse(service.section(weldId).isWelding() || service.section(weldId).isCritical());
        assertThrows(UserException.class, () -> service.saveStation(adminId, w1, false, false, false, false, null,
                new String(new char[201]).replace('\0', 'x')));
    }

    @Test
    void aCriticalActiveStationMakesItsSectionCritical() throws Exception {
        long w1 = Long.parseLong(TestData.one(ds, "SELECT station_id FROM station WHERE station_code = 'W1'"));
        assertFalse(service.section(weldId).isCritical());
        service.saveStation(adminId, w1, true, false, false, false, "Safety part", null);
        assertTrue(service.section(weldId).isCritical());
        assertTrue(service.stations(weldId).get(0).isCritical());
        assertTrue(TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'STATION_UPDATE'")
                .contains("critical N -> Y"));
        // An inactive critical station does not count.
        service.setStationActive(adminId, w1, false);
        assertFalse(service.section(weldId).isCritical());
        service.setStationActive(adminId, w1, true);
        service.saveStation(adminId, w1, false, false, false, false, null, null);
        assertFalse(service.section(weldId).isCritical());
    }

    @Test
    void buffingWeldingAndTapingStationsAreAlwaysCriticalOthersNeedAReason() throws Exception {
        // Owner, 2026-12-01.
        long w1 = Long.parseLong(TestData.one(ds, "SELECT station_id FROM station WHERE station_code = 'W1'"));
        // Welding/inspecting: critical even if "critical" was not sent; no reason kept.
        service.saveStation(adminId, w1, false, false, true, false, "ignored", null);
        assertTrue(service.stations(weldId).get(0).isCritical());
        assertEquals(null, service.stations(weldId).get(0).getCriticalReason());
        // Buffing too.
        service.saveStation(adminId, w1, false, true, false, false, null, null);
        assertTrue(service.stations(weldId).get(0).isCritical());
        // Taping/inspection/grinding too (owner, 2026-12-01).
        service.saveStation(adminId, w1, false, false, false, true, null, null);
        assertTrue(service.stations(weldId).get(0).isCritical());
        // None of the three: not critical unless ticked.
        service.saveStation(adminId, w1, false, false, false, false, null, null);
        assertFalse(service.stations(weldId).get(0).isCritical());
        // Critical for another reason: the reason is required and kept.
        UserException e = assertThrows(UserException.class,
                () -> service.saveStation(adminId, w1, true, false, false, false, "  ", null));
        assertEquals("structure.criticalReasonRequired", e.getMsg().getKey());
        service.saveStation(adminId, w1, true, false, false, false, "Customer complaint 2026", null);
        assertEquals("Customer complaint 2026", service.stations(weldId).get(0).getCriticalReason());
        // The database itself refuses a buffing/welding station that is not critical.
        assertThrows(Exception.class, () -> TestData.exec(ds,
                "UPDATE station SET critical_yn = 'N', welding_yn = 'Y' WHERE station_id = ?", w1));
    }

    @Test
    void minQualifiedMustBeAWholeNumberFrom0To999() {
        for (String bad : new String[] {"-1", "1000", "abc", "", null, "1.5"}) {
            assertThrows(UserException.class, () -> service.updateSection(adminId, weldId, bad, true), bad);
        }
    }

    @Test
    void linesAndStationsCanBeDeactivatedNeverDeleted() throws Exception {
        long lineId = Long.parseLong(TestData.one(ds, "SELECT line_id FROM line WHERE line_code = 'B-LINE'"));
        long stationId = Long.parseLong(TestData.one(ds, "SELECT station_id FROM station"));
        service.setLineActive(adminId, lineId, false);
        service.setStationActive(adminId, stationId, false);
        assertEquals("N", TestData.one(ds, "SELECT active_yn FROM line WHERE line_id = ?", lineId));
        assertEquals("N", TestData.one(ds, "SELECT active_yn FROM station WHERE station_id = ?", stationId));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'LINE_UPDATE'"));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'STATION_UPDATE'"));
    }

    // ---- Model / Part type: inheritance, filters, sorting

    /** Two F.APR lines and a DASH line; sublines inherit unless they have their own models. */
    private void loadLabelledPlant() throws Exception {
        new StructureImportService(ds).importCsv(new StringReader(
                "Line code,Line name,Parent line code,Model,Part type\n"
                + "FA-1,Front apron one,,MQ4a / MVa,F.APR\n"
                + "FA-1-IO,Inner one,FA-1,,\n"
                + "FA-1-HS,Housing one,FA-1-IO,MX5a,\n"
                + "FA-2,Front apron two,,NQ5a,F.APR\n"
                + "DA-1,Dash one,,MVa,DASH\n"), "l.csv", adminId, "UPLOAD");
    }

    private static String codes(List<LineRow> rows) {
        StringBuilder sb = new StringBuilder();
        for (LineRow r : rows) {
            sb.append(sb.length() == 0 ? "" : " ").append(r.isContext() ? "(" + r.getLineCode() + ")" : r.getLineCode());
        }
        return sb.toString();
    }

    @Test
    void sublinesShowTheirParentsModelsAndMainLinesPartType() throws Exception {
        loadLabelledPlant();
        List<LineRow> all = service.structureView(null, null, "name", true).getLines();
        LineRow io = find(all, "FA-1-IO");
        assertEquals("MQ4a / MVa", io.getShownModelsText());
        assertTrue(io.isModelsInherited());
        assertEquals("F.APR", io.getShownPartType());
        LineRow hs = find(all, "FA-1-HS");
        assertEquals("MQ4a / MVa", hs.getShownModelsText()); // "MX5a" in the file is ignored for a subline
        assertTrue(hs.getModels().isEmpty());
        assertEquals("F.APR", hs.getShownPartType());
    }

    @Test
    void filterChoicesComeFromTheLines() throws Exception {
        loadLabelledPlant();
        StructureService.StructureView v = service.structureView(null, null, "name", true);
        assertEquals("[DASH, F.APR]", v.getPartTypes().toString());
        assertEquals("[MQ4a, MVa, NQ5a]", v.getModels().toString());
    }

    @Test
    void filterByPartTypeAndModel() throws Exception {
        loadLabelledPlant();
        assertEquals("FA-1 FA-1-IO FA-1-HS FA-2",
                codes(service.structureView(null, "f.apr", "name", true).getLines()));
        // Sublines always come along with their main line.
        assertEquals("DA-1 FA-1 FA-1-IO FA-1-HS", codes(service.structureView("MVa", null, "name", true).getLines()));
        assertEquals("DA-1", codes(service.structureView("MVa", "DASH", "name", true).getLines()));
        assertEquals("", codes(service.structureView("MX5a", null, "name", true).getLines()));
    }

    @Test
    void sortAscendingAndDescendingKeepsSublinesUnderTheirLine() throws Exception {
        loadLabelledPlant();
        // By name: "Dash one", "Front apron one", "Front apron two", "Line A", "Line B".
        assertEquals("DA-1 FA-1 FA-1-IO FA-1-HS FA-2 A-LINE A-SUB B-LINE",
                codes(service.structureView(null, null, "name", true).getLines()));
        assertEquals("B-LINE A-LINE A-SUB FA-2 FA-1 FA-1-IO FA-1-HS DA-1",
                codes(service.structureView(null, null, "name", false).getLines()));
        // By part type: lines without one go last.
        assertEquals("DA-1 FA-1 FA-1-IO FA-1-HS FA-2 A-LINE A-SUB B-LINE",
                codes(service.structureView(null, null, "part", true).getLines()));
    }

    @Test
    void modelAndPartTypeAreEditedOnScreenAndAudited() throws Exception {
        loadLabelledPlant();
        long fa2 = Long.parseLong(TestData.one(ds, "SELECT line_id FROM line WHERE line_code = 'FA-2'"));
        service.updateLineLabels(adminId, fa2, " NQ5a/ nx4a OB /NQ5A ", "FLR");
        LineRow l = service.lineWithShownValues(fa2);
        assertEquals("[NQ5a, nx4a OB]", l.getModels().toString());
        assertEquals("FLR", l.getPartType());
        String details = TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'LINE_UPDATE'");
        assertTrue(details.contains("models NQ5a -> NQ5a / nx4a OB") && details.contains("part type F.APR -> FLR"), details);

        // A subline cannot be changed: it always uses its main line's model and part type.
        long io = Long.parseLong(TestData.one(ds, "SELECT line_id FROM line WHERE line_code = 'FA-1-IO'"));
        UserException e = assertThrows(UserException.class, () -> service.updateLineLabels(adminId, io, "MX5a", "DASH"));
        assertEquals("structure.labelsSubline", e.getMsg().getKey());
        assertTrue(service.line(io).getModels().isEmpty());
        assertEquals(null, service.line(io).getPartType());
        assertEquals("F.APR", service.lineWithShownValues(io).getShownPartType());

        assertThrows(UserException.class,
                () -> service.updateLineLabels(adminId, fa2, "THIS-MODEL-NAME-IS-FAR-TOO-LONG-123", null));
    }

    private static LineRow find(List<LineRow> rows, String code) {
        for (LineRow r : rows) {
            if (r.getLineCode().equals(code)) {
                return r;
            }
        }
        throw new AssertionError("no line " + code);
    }

    @Test
    void sectionsListTheirActiveStationNames() throws Exception {
        new StructureImportService(ds).importCsv(new StringReader(
                "Line code,Line name,Section code,Section name,Station code,Station name\n"
                + "B-LINE,Line B,WELD,Welding,W3,Robot 3\n"
                + "B-LINE,Line B,WELD,Welding,W2,\"S60, S61\"\n"), "st.csv", adminId, "UPLOAD");
        long lineId = Long.parseLong(TestData.one(ds, "SELECT line_id FROM line WHERE line_code = 'B-LINE'"));
        assertEquals("Robot 1, Robot 3, S60, S61", service.sections(lineId).get(0).getStationNames());

        long w3 = Long.parseLong(TestData.one(ds, "SELECT station_id FROM station WHERE station_code = 'W3'"));
        service.setStationActive(adminId, w3, false);
        assertEquals("Robot 1, S60, S61", service.sections(lineId).get(0).getStationNames());
        assertEquals(3, service.sections(lineId).get(0).getStationCount()); // the count still includes inactive ones
    }

    @Test
    void oneSaveForAllStationsAllOrNothing() throws Exception {
        // Owner, 2026-12-01: the section page has ONE Save for every station.
        new StructureImportService(ds).importCsv(new StringReader(
                "Line code,Line name,Section code,Section name,Station code,Station name\n"
                + "B-LINE,Line B,WELD,Welding,W2,Robot 2\n"), "w2.csv", adminId, "UPLOAD");
        long w1 = Long.parseLong(TestData.one(ds, "SELECT station_id FROM station WHERE station_code = 'W1'"));
        long w2 = Long.parseLong(TestData.one(ds, "SELECT station_id FROM station WHERE station_code = 'W2'"));
        java.util.Map<Long, StructureService.StationEdit> edits = new java.util.LinkedHashMap<Long, StructureService.StationEdit>();
        edits.put(w1, new StructureService.StationEdit(false, false, true, false, false, true, null, "MIG"));
        edits.put(w2, new StructureService.StationEdit(true, false, false, false, false, false, null, null)); // no reason
        UserException e = assertThrows(UserException.class, () -> service.saveStations(adminId, weldId, edits));
        assertEquals("structure.criticalReasonRequiredAt", e.getMsg().getKey());
        assertFalse(service.stations(weldId).get(0).isWelding()); // nothing saved, not even W1

        edits.put(w2, new StructureService.StationEdit(true, false, false, false, false, false, "Customer request", null));
        assertEquals(2, service.saveStations(adminId, weldId, edits));
        assertTrue(service.stations(weldId).get(0).isWelding());
        assertEquals("N", TestData.one(ds, "SELECT active_yn FROM station WHERE station_id = ?", w2)); // deactivated
        assertEquals(0, service.saveStations(adminId, weldId, edits)); // nothing changed

        // "Is there CO2 weld inspection?" also makes the station critical and tags the section.
        edits.put(w1, new StructureService.StationEdit(false, false, false, false, true, true, null, null));
        assertEquals(1, service.saveStations(adminId, weldId, edits));
        assertTrue(service.stations(weldId).get(0).isCo2() && service.stations(weldId).get(0).isCritical());
        assertTrue(service.section(weldId).isCo2());
        assertTrue(TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'STATION_UPDATE' AND details LIKE '%CO2%'")
                .contains("CO2 weld inspection N -> Y"));
    }

    @Test
    void filterByAreaSublinesFollowTheirLine() throws Exception {
        // Owner, 2026-12-01. Line A (and its subline, left blank) in North; Line B in no area.
        long a = Long.parseLong(TestData.one(ds, "SELECT line_id FROM line WHERE line_code = 'A-LINE'"));
        long sv = TestData.employee(ds, "2001", "SV", "ACTIVE", null);
        TestData.area(ds, "North", "DAY", sv, a);
        long north = Long.parseLong(TestData.one(ds, "SELECT area_id FROM area WHERE name = 'North'"));
        StructureService.StructureView v = service.structureView(null, null, north, "name", true);
        assertEquals("A-LINE A-SUB", codes(v.getLines()));
        assertEquals("North", v.getAreaNames().get(a));
        assertEquals(1, v.getAreas().size());
        assertEquals("B-LINE", codes(service.structureView(null, null, StructureService.NO_AREA, "name", true).getLines()));
        assertEquals("A-LINE A-SUB B-LINE", codes(service.structureView(null, null, null, "name", true).getLines()));
    }

    @Test
    void editLineSavesActiveModelsAndPartTypeInOneGo() throws Exception {
        // "Edit line" pop-up (owner, 2026-12-01).
        long a = Long.parseLong(TestData.one(ds, "SELECT line_id FROM line WHERE line_code = 'A-LINE'"));
        long sub = Long.parseLong(TestData.one(ds, "SELECT line_id FROM line WHERE line_code = 'A-SUB'"));
        assertTrue(service.editLine(adminId, a, "MQ4a / MX5a", "DASH", true));
        assertEquals("[MQ4a, MX5a]", service.line(a).getModels().toString());
        assertEquals("DASH", service.line(a).getPartType());
        assertFalse(service.editLine(adminId, a, "MX5a/MQ4a", "DASH", true)); // nothing changed
        assertTrue(service.editLine(adminId, a, "MQ4a / MX5a", "DASH", false));
        assertEquals("N", TestData.one(ds, "SELECT active_yn FROM line WHERE line_id = ?", a));
        // A subline: only "active" counts; its model and part type stay its main line's.
        assertTrue(service.editLine(adminId, sub, "NQ5a", "FLR", false));
        assertTrue(service.line(sub).getModels().isEmpty());
        assertEquals(null, service.line(sub).getPartType());
        assertEquals("N", TestData.one(ds, "SELECT active_yn FROM line WHERE line_id = ?", sub));
    }

    @Test
    void unknownSectionIsRefused() {
        assertThrows(UserException.class, () -> service.updateSection(adminId, 999999L, "0", true));
    }
}
