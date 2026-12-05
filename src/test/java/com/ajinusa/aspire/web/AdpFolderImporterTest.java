package com.ajinusa.aspire.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ajinusa.aspire.TestData;
import com.ajinusa.aspire.TestDb;
import com.ajinusa.aspire.service.AdpEmployeeImportService;

/** Drop folder: imported files are deleted, bad files renamed .failed, files still copying wait. */
class AdpFolderImporterTest {

    private static final String REPORT = "Associate ID,Payroll Name,Position Status,Hire Date,"
            + "Home Department Description\n1001,\"Test, Alpha\",Active,03/11/2019,AM Assembly\n";

    @TempDir
    Path folder;

    private DataSource ds;
    private AdpEmployeeImportService service;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        service = new AdpEmployeeImportService(ds);
    }

    @Test
    void employeeReportIsImportedThenDeleted() throws Exception {
        Path f = write("adp-employees.csv", REPORT);
        AdpFolderImporter.scanOnce(folder, service, 0);
        assertFalse(Files.exists(f));
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM employee WHERE associate_id = '1001'"));
        assertEquals("FOLDER", TestData.one(ds, "SELECT source FROM adp_import"));
        assertEquals(null, TestData.one(ds, "SELECT started_by FROM adp_import"));
    }

    @Test
    void unknownOrBrokenFilesAreRenamedFailed() throws Exception {
        Path unknown = write("something-else.csv", "Col A,Col B\n1,2\n");
        Path empty = write("empty.csv", "");
        AdpFolderImporter.scanOnce(folder, service, 0);
        assertTrue(Files.exists(folder.resolve("something-else.csv.failed")));
        assertTrue(Files.exists(folder.resolve("empty.csv.failed")));
        assertFalse(Files.exists(unknown));
        assertFalse(Files.exists(empty));
    }

    @Test
    void reportWithNoValidRowsIsRenamedFailed() throws Exception {
        write("bad.csv", "Associate ID,Payroll Name,Position Status,Hire Date,Home Department Description\n"
                + "1001,NoComma,Active,,X\n");
        AdpFolderImporter.scanOnce(folder, service, 0);
        assertTrue(Files.exists(folder.resolve("bad.csv.failed")));
    }

    @Test
    void filesStillBeingCopiedAndOtherFilesAreLeftAlone() throws Exception {
        Path fresh = write("fresh.csv", REPORT);
        Path txt = write("notes.txt", "hello");
        Files.setLastModifiedTime(fresh, FileTime.fromMillis(System.currentTimeMillis()));
        AdpFolderImporter.scanOnce(folder, service, AdpFolderImporter.SETTLE_MILLIS);
        assertTrue(Files.exists(fresh));
        assertTrue(Files.exists(txt));
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM employee"));
    }

    @Test
    void missingFolderDoesNotThrow() {
        AdpFolderImporter.scanOnce(folder.resolve("does-not-exist"), service, 0);
    }

    private Path write(String name, String text) throws Exception {
        Path p = folder.resolve(name);
        Files.write(p, text.getBytes(StandardCharsets.UTF_8));
        return p;
    }
}
