package com.ajinusa.aspire.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Result of one ADP employee import (also stored in adp_import).
 * Problems and notes are English (adp_import messages stay English, see CLAUDE.md).
 */
public final class EmployeeImportResult {

    private final long importId;
    private final String status;
    private final int rowsRead;
    private final int skipped;
    private final int added;
    private final int updated;
    private final int terminated;
    private final int rehired;
    private final int unchanged;
    private final int shiftsChanged;
    private final List<String> problems;
    private final List<String> notes;

    public EmployeeImportResult(long importId, String status, int rowsRead, int skipped, int added, int updated,
                                int terminated, int rehired, int unchanged, int shiftsChanged,
                                List<String> problems, List<String> notes) {
        this.importId = importId;
        this.status = status;
        this.rowsRead = rowsRead;
        this.skipped = skipped;
        this.added = added;
        this.updated = updated;
        this.terminated = terminated;
        this.rehired = rehired;
        this.unchanged = unchanged;
        this.shiftsChanged = shiftsChanged;
        this.problems = Collections.unmodifiableList(new ArrayList<String>(problems));
        this.notes = Collections.unmodifiableList(new ArrayList<String>(notes));
    }

    public long getImportId() { return importId; }
    /** OK, PARTIAL or FAILED. */
    public String getStatus() { return status; }
    public int getRowsRead() { return rowsRead; }
    public int getSkipped() { return skipped; }
    public int getAdded() { return added; }
    public int getUpdated() { return updated; }
    public int getTerminated() { return terminated; }
    public int getRehired() { return rehired; }
    public int getUnchanged() { return unchanged; }
    /** Existing employees whose shift changed because of their department (AM / PM Assembly). */
    public int getShiftsChanged() { return shiftsChanged; }
    /** Rows skipped, with the reason. */
    public List<String> getProblems() { return problems; }
    /** Rows imported with a remark (e.g. a team leader whose shift changed). */
    public List<String> getNotes() { return notes; }

    /** True if the file was read and saved (OK or PARTIAL). */
    public boolean isProcessed() { return !"FAILED".equals(status); }
}
