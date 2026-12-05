package com.ajinusa.aspire.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Result of one import run (also stored in adp_import).
 * Problems are English text (adp_import messages stay English, see CLAUDE.md).
 */
public final class ImportResult {

    private final long importId;
    private final String status;
    private final int rowsRead;
    private final int rowsOk;
    private final int rowsSkipped;
    private final List<String> problems;
    private final int linesAdded;
    private final int sectionsAdded;
    private final int stationsAdded;

    public ImportResult(long importId, String status, int rowsRead, int rowsOk, int rowsSkipped,
                        List<String> problems, int linesAdded, int sectionsAdded, int stationsAdded) {
        this.importId = importId;
        this.status = status;
        this.rowsRead = rowsRead;
        this.rowsOk = rowsOk;
        this.rowsSkipped = rowsSkipped;
        this.problems = Collections.unmodifiableList(new ArrayList<String>(problems));
        this.linesAdded = linesAdded;
        this.sectionsAdded = sectionsAdded;
        this.stationsAdded = stationsAdded;
    }

    public long getImportId() { return importId; }
    /** OK, PARTIAL or FAILED. */
    public String getStatus() { return status; }
    public int getRowsRead() { return rowsRead; }
    public int getRowsOk() { return rowsOk; }
    public int getRowsSkipped() { return rowsSkipped; }
    public List<String> getProblems() { return problems; }
    public int getLinesAdded() { return linesAdded; }
    public int getSectionsAdded() { return sectionsAdded; }
    public int getStationsAdded() { return stationsAdded; }
}
