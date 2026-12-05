package com.ajinusa.aspire.model;

import java.sql.Timestamp;
import java.time.LocalDate;

/** One roster: a main line on one work date and shift (DRAFT, CONFIRMED or NOT_RUN). */
public final class RosterDay {

    private final long rosterId;
    private final LocalDate workDate;
    private final String shiftCode;
    private final long lineId;
    private final String status;
    private final String createdByName;
    private final Timestamp createdAt;
    private final String confirmedByName;
    private final Timestamp confirmedAt;

    public RosterDay(long rosterId, LocalDate workDate, String shiftCode, long lineId, String status,
                     String createdByName, Timestamp createdAt, String confirmedByName, Timestamp confirmedAt) {
        this.rosterId = rosterId;
        this.workDate = workDate;
        this.shiftCode = shiftCode;
        this.lineId = lineId;
        this.status = status;
        this.createdByName = createdByName;
        this.createdAt = createdAt;
        this.confirmedByName = confirmedByName;
        this.confirmedAt = confirmedAt;
    }

    public long getRosterId() { return rosterId; }
    public LocalDate getWorkDate() { return workDate; }
    public String getWorkDateText() { return workDate.toString(); }
    public String getShiftCode() { return shiftCode; }
    public long getLineId() { return lineId; }
    public String getStatus() { return status; }
    public boolean isConfirmed() { return "CONFIRMED".equals(status); }
    /** The line does not run this date + shift (Phase 7): nobody on it, not late, not checked. */
    public boolean isNotRunning() { return "NOT_RUN".equals(status); }
    public String getCreatedByName() { return createdByName; }
    public Timestamp getCreatedAt() { return createdAt; }
    public String getConfirmedByName() { return confirmedByName; }
    /** null = not confirmed. */
    public Timestamp getConfirmedAt() { return confirmedAt; }
    public String getConfirmedAtText() {
        return confirmedAt == null ? "" : confirmedAt.toLocalDateTime().toString().replace('T', ' ').substring(0, 16);
    }
}
