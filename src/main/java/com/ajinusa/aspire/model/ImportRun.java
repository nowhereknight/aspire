package com.ajinusa.aspire.model;

import java.sql.Timestamp;

/** One row of adp_import, for the "recent imports" list. */
public final class ImportRun {

    private final long importId;
    private final String importKind;
    private final String source;
    private final String fileName;
    private final String status;
    private final int rowsRead;
    private final int rowsOk;
    private final int rowsSkipped;
    private final Timestamp startedAt;
    private final String startedBy;

    public ImportRun(long importId, String importKind, String source, String fileName, String status,
                     int rowsRead, int rowsOk, int rowsSkipped, Timestamp startedAt, String startedBy) {
        this.importId = importId;
        this.importKind = importKind;
        this.source = source;
        this.fileName = fileName;
        this.status = status;
        this.rowsRead = rowsRead;
        this.rowsOk = rowsOk;
        this.rowsSkipped = rowsSkipped;
        this.startedAt = startedAt;
        this.startedBy = startedBy;
    }

    public long getImportId() { return importId; }
    public String getImportKind() { return importKind; }
    public String getSource() { return source; }
    public String getFileName() { return fileName; }
    public String getStatus() { return status; }
    public int getRowsRead() { return rowsRead; }
    public int getRowsOk() { return rowsOk; }
    public int getRowsSkipped() { return rowsSkipped; }
    public Timestamp getStartedAt() { return startedAt; }
    /** Name of who uploaded it, or null for a drop-folder import. */
    public String getStartedBy() { return startedBy; }
}
