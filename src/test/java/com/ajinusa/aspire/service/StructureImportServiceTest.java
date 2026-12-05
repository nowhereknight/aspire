package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.TestData;
import com.ajinusa.aspire.TestDb;
import com.ajinusa.aspire.model.ImportResult;
import com.ajinusa.aspire.util.TextDecoding;

/** Structure CSV import: upsert by codes, sublines, bad rows skipped, nothing deactivated. */
class StructureImportServiceTest {

    private static final String HEADER =
            "Line code,Line name,Parent line code,Section code,Section name,Station code,Station name\n";

    private DataSource ds;
    private StructureImportService importer;
    private long adminId;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        importer = new StructureImportService(ds);
        adminId = TestData.employee(ds, "1001", "ADMIN", "ACTIVE", null);
    }

    private ImportResult run(String csv) throws Exception {
        return importer.importCsv(new StringReader(csv), "test.csv", adminId, "UPLOAD");
    }

    // ---- Model / Part type columns

    private static final String LABEL_HEADER =
            "Line code,Line name,Parent line code,Section code,Section name,Model,Part type\n";

    @Test
    void modelAndPartTypeColumnsAreLoaded() throws Exception {
        ImportResult r = run(LABEL_HEADER
                + "FA1,Front apron,,S1,Section 1,MQ4a/MVa,F.APR\n"
                + "FA1,Front apron,,S2,Section 2,,\n"                 // blank = same line, fine
                + "FA1,Front apron,,S3,Section 3,mva / MQ4A,f.apr\n"  // same values, other spelling
                + "FA1-IO,Inner,FA1,S1,Section 1,,\n"
                + "FA1-HS,Housing,FA1-IO,S1,Section 1,MX5a,DASH\n");  // subline model and part type ignored
        assertEquals("OK", r.getStatus(), String.valueOf(r.getProblems()));
        assertEquals("F.APR", TestData.one(ds, "SELECT part_type FROM line WHERE line_code = 'FA1'"));
        assertEquals(2, TestData.count(ds,
                "SELECT COUNT(*) FROM line_model m JOIN line l ON l.line_id = m.line_id WHERE l.line_code = 'FA1'"));
        assertEquals(0, TestData.count(ds,
                "SELECT COUNT(*) FROM line_model m JOIN line l ON l.line_id = m.line_id WHERE l.line_code = 'FA1-IO'"));
        assertEquals(0, TestData.count(ds,
                "SELECT COUNT(*) FROM line_model m JOIN line l ON l.line_id = m.line_id WHERE l.line_code = 'FA1-HS'"));
        assertEquals(null, TestData.one(ds, "SELECT part_type FROM line WHERE line_code = 'FA1-HS'"));
        String notes = String.join("\n", r.getProblems());
        assertTrue(notes.contains("FA1-HS is a subline: its Model \"MX5a\" was ignored")
                && notes.contains("FA1-HS is a subline: its Part type \"DASH\" was ignored"), notes);

        // A file without the columns leaves the values as they are.
        run(HEADER + "FA1,Front apron renamed,,,,,\n");
        assertEquals("F.APR", TestData.one(ds, "SELECT part_type FROM line WHERE line_code = 'FA1'"));
        // A file with the columns replaces them (blank = none).
        run(LABEL_HEADER + "FA1,Front apron,,,,NQ5a,\n");
        assertEquals(null, TestData.one(ds, "SELECT part_type FROM line WHERE line_code = 'FA1'"));
        assertEquals("NQ5a", TestData.one(ds,
                "SELECT m.model FROM line_model m JOIN line l ON l.line_id = m.line_id WHERE l.line_code = 'FA1'"));
    }

    @Test
    void rowsOfOneLineMustAgreeOnModelAndPartType() throws Exception {
        ImportResult r = run(LABEL_HEADER
                + "FA1,Front apron,,S1,Section 1,MQ4a,F.APR\n"
                + "FA1,Front apron,,S2,Section 2,NQ5a,F.APR\n"
                + "FA1,Front apron,,S3,Section 3,MQ4a,DASH\n");
        assertEquals("PARTIAL", r.getStatus());
        String all = String.join("\n", r.getProblems());
        assertTrue(all.contains("Row 3: line FA1 has a different Model than row 2"), all);
        assertTrue(all.contains("Row 4: line FA1 has a different Part type than row 2"), all);
    }

    @Test
    void theProjectStructureFileImportsCleanly() throws Exception {
        java.nio.file.Path file = java.nio.file.Paths.get("aspire-structure-corrected.csv");
        org.junit.jupiter.api.Assumptions.assumeTrue(java.nio.file.Files.exists(file), "no project CSV");
        ImportResult r = importer.importCsv(new StringReader(TextDecoding.decode(java.nio.file.Files.readAllBytes(file))),
                "aspire-structure-corrected.csv", adminId, "UPLOAD");
        assertEquals("OK", r.getStatus(), String.valueOf(r.getProblems()));
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM line WHERE parent_line_id IS NULL AND part_type IS NULL"));
    }

    @Test
    void importsLinesSublinesSectionsAndStations() throws Exception {
        ImportResult r = run(HEADER
                // the subline comes BEFORE its parent line in the file: still fine
                + "FA1-S,Front axle 1 sub,FA1,SUB1,Sub assembly,ST1,Press 1\n"
                + "FA1,Front axle 1,,WELD,Welding,W1,Robot 1\n"
                + "FA1,Front axle 1,,WELD,Welding,W2,Robot 2\n"
                + "FA1,Front axle 1,,PACK,\"Packing, final\",,\n"
                + "RA2,후륜 2라인,,,,,\n");
        assertEquals("OK", r.getStatus(), String.valueOf(r.getProblems()));
        assertEquals(5, r.getRowsRead());
        assertEquals(5, r.getRowsOk());
        assertEquals(3, r.getLinesAdded());
        assertEquals(3, r.getSectionsAdded());
        assertEquals(3, r.getStationsAdded());

        assertEquals("FA1", TestData.one(ds,
                "SELECT p.line_code FROM line l JOIN line p ON p.line_id = l.parent_line_id WHERE l.line_code = 'FA1-S'"));
        assertEquals("Packing, final", TestData.one(ds, "SELECT name FROM section WHERE section_code = 'PACK'"));
        assertEquals("후륜 2라인", TestData.one(ds, "SELECT name FROM line WHERE line_code = 'RA2'"));
        // New rows start active and not critical.
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM section WHERE active_yn <> 'Y'"));
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM station WHERE active_yn <> 'Y' OR critical_yn <> 'N'"));
    }

    @Test
    void everyLineNeedsItsOwnName() throws Exception {
        // Two codes with one name in the same file: the second line is skipped.
        ImportResult r = run(HEADER
                + "MBR-LH,MBR LH,,,,,\n"
                + "MBR-LH-2,mbr lh,,,,,\n");
        assertEquals("PARTIAL", r.getStatus());
        assertTrue(String.join("\n", r.getProblems())
                .contains("Row 3: line name \"mbr lh\" is already used by line MBR-LH"), String.valueOf(r.getProblems()));

        // A name already in the plant is refused too; giving the old line a new name in the same file frees it.
        assertEquals("FAILED", run(HEADER + "OTHER,MBR LH,,,,,\n").getStatus()); // its only row is refused
        ImportResult swap = run(HEADER + "MBR-LH,MBR LH 1,,,,,\nOTHER,MBR LH,,,,,\n");
        assertEquals("OK", swap.getStatus(), String.valueOf(swap.getProblems()));
    }

    @Test
    void secondImportUpdatesNamesWithoutDuplicates() throws Exception {
        run(HEADER + "FA1,Front axle 1,,WELD,Welding,W1,Robot 1\n");
        ImportResult r = run(HEADER + "FA1,Front axle line 1,,WELD,Welding cell,W1,Robot one\n");
        assertEquals("OK", r.getStatus());
        assertEquals(0, r.getLinesAdded() + r.getSectionsAdded() + r.getStationsAdded());
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM line"));
        assertEquals("Front axle line 1", TestData.one(ds, "SELECT name FROM line"));
        assertEquals("Welding cell", TestData.one(ds, "SELECT name FROM section"));
        assertEquals("Robot one", TestData.one(ds, "SELECT name FROM station"));
    }

    @Test
    void sameSectionCodeOnTwoLinesIsTwoSections() throws Exception {
        run(HEADER + "FA1,Front axle 1,,WELD,Welding,,\nFA2,Front axle 2,,WELD,Welding,,\n");
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM section WHERE section_code = 'WELD'"));
    }

    @Test
    void badRowsAreSkippedAndReportedGoodRowsSaved() throws Exception {
        ImportResult r = run(HEADER
                + "FA1,Front axle 1,,WELD,Welding,W1,Robot 1\n"
                + ",No code,,,,,\n"                            // row 3: line code missing
                + "FA2,Front axle 2,,,,W1,Robot\n"             // row 4: station without section
                + "FA3,Front axle 3,,SEC,,,\n"                 // row 5: section name missing
                + "FA4,Sub,NOPE,,,,\n"                         // row 6: unknown parent
                + "FA1,Another name,,,,,\n");                  // row 7: disagrees with row 2
        assertEquals("PARTIAL", r.getStatus());
        assertEquals(6, r.getRowsRead());
        assertEquals(1, r.getRowsOk());
        assertEquals(5, r.getRowsSkipped());
        String all = String.join("\n", r.getProblems());
        assertTrue(all.contains("Row 3: line code is missing"), all);
        assertTrue(all.contains("Row 4: a station needs a section"), all);
        assertTrue(all.contains("Row 5:"), all);
        assertTrue(all.contains("Row 6: parent line NOPE not found"), all);
        assertTrue(all.contains("Row 7: line FA1 has a different name"), all);
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM line"));
    }

    @Test
    void parentLoopIsRefused() throws Exception {
        ImportResult r = run(HEADER + "A,Line A,B,,,,\nB,Line B,A,,,,\n");
        assertEquals("FAILED", r.getStatus());
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM line"));
    }

    @Test
    void parentMayAlreadyExistInThePlant() throws Exception {
        run(HEADER + "FA1,Front axle 1,,,,,\n");
        ImportResult r = run(HEADER + "FA1-S,Sub,FA1,,,,\n");
        assertEquals("OK", r.getStatus(), String.valueOf(r.getProblems()));
    }

    @Test
    void missingRequiredColumnFailsAndSavesNothing() throws Exception {
        ImportResult r = run("Code,Name\nFA1,Front axle\n");
        assertEquals("FAILED", r.getStatus());
        assertTrue(r.getProblems().get(0).startsWith("Missing column(s): Line code, Line name"));
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM line"));
        assertEquals("FAILED", TestData.one(ds, "SELECT status FROM adp_import"));
    }

    @Test
    void emptyFileFails() throws Exception {
        assertEquals("FAILED", run("").getStatus());
        assertEquals("FAILED", run(HEADER).getStatus());
    }

    @Test
    void headersAreMatchedIgnoringCaseSpacesOrderAndExcelMark() throws Exception {
        byte[] excelUtf8 = ("﻿section CODE ,  line   code,Line Name,Section name\nWELD,FA1,Front axle 1,Welding\n")
                .getBytes("UTF-8");
        ImportResult r = importer.importCsv(new StringReader(TextDecoding.decode(excelUtf8)), "x.csv", adminId, "UPLOAD");
        assertEquals("OK", r.getStatus(), String.valueOf(r.getProblems()));
        assertEquals("Welding", TestData.one(ds, "SELECT name FROM section WHERE section_code = 'WELD'"));
    }

    @Test
    void rowsMissingFromTheFileStayAndDeactivatedRowsStayDeactivated() throws Exception {
        run(HEADER + "FA1,Front axle 1,,WELD,Welding,,\nFA1,Front axle 1,,PACK,Packing,,\n");
        TestData.exec(ds, "UPDATE section SET active_yn = 'N' WHERE section_code = 'WELD'");
        run(HEADER + "FA1,Front axle 1,,WELD,Welding,,\n"); // PACK not in this file
        assertEquals("N", TestData.one(ds, "SELECT active_yn FROM section WHERE section_code = 'WELD'"));
        assertEquals("Y", TestData.one(ds, "SELECT active_yn FROM section WHERE section_code = 'PACK'"));
    }

    @Test
    void everyRunIsLoggedInAdpImportAndAuditLog() throws Exception {
        ImportResult r = run(HEADER + "FA1,Front axle 1,,,,,\n,missing,,,,,\n");
        assertEquals("PARTIAL", TestData.one(ds, "SELECT status FROM adp_import WHERE import_id = ?", r.getImportId()));
        assertEquals("STRUCTURE", TestData.one(ds, "SELECT import_kind FROM adp_import"));
        assertEquals("test.csv", TestData.one(ds, "SELECT file_name FROM adp_import"));
        assertTrue(TestData.one(ds, "SELECT message FROM adp_import").contains("Row 3: line code is missing"));
        assertEquals(1, TestData.count(ds,
                "SELECT COUNT(*) FROM audit_log WHERE action = 'STRUCTURE_IMPORT' AND actor_id = ?", adminId));
    }

    @Test
    void tooLongCodeIsSkipped() throws Exception {
        ImportResult r = run(HEADER + "THIS-LINE-CODE-IS-WAY-TOO-LONG-123,Name,,,,,\n");
        assertEquals("FAILED", r.getStatus());
        assertTrue(r.getProblems().get(0).contains("longer than 30"));
    }
}
