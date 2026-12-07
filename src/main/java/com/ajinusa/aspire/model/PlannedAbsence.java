package com.ajinusa.aspire.model;

import java.time.LocalDate;

/**
 * A planned absence (owner, 2026-12-05; Phase 11; table planned_absence): LATE = arrives at
 * toMin, EARLY = leaves at fromMin, OUT = out fromMin..toMin (minutes from the shift start, one
 * date + shift), DAYS = whole days dateFrom..dateTo (any shift). Recorded by an SV or ADMIN.
 */
public class PlannedAbsence {

    public static final String LATE = "LATE";
    public static final String EARLY = "EARLY";
    public static final String OUT = "OUT";
    public static final String DAYS = "DAYS";

    /** Excuses (owner, 2026-12-05), in screen order; OTHER needs the note. Texts: absence.reason.<code>. */
    public static final java.util.List<String> REASONS =
            java.util.Collections.unmodifiableList(java.util.Arrays.asList("DOCTOR", "IMMIGRATION", "PERSONAL", "OTHER"));
    public static final String OTHER = "OTHER";

    private long absenceId;
    private long employeeId;
    private String associateId;
    private String name;
    private String kind;
    private LocalDate dateFrom;
    private LocalDate dateTo;
    private String shiftCode;
    private Integer fromMin;
    private Integer toMin;
    private String reasonCode;
    private String note;
    private String status;
    private String createdByName;
    private String fromText;
    private String toText;

    public long getAbsenceId() { return absenceId; }
    public void setAbsenceId(long absenceId) { this.absenceId = absenceId; }
    public long getEmployeeId() { return employeeId; }
    public void setEmployeeId(long employeeId) { this.employeeId = employeeId; }
    public String getAssociateId() { return associateId; }
    public void setAssociateId(String associateId) { this.associateId = associateId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }
    public LocalDate getDateFrom() { return dateFrom; }
    public void setDateFrom(LocalDate dateFrom) { this.dateFrom = dateFrom; }
    public LocalDate getDateTo() { return dateTo; }
    public void setDateTo(LocalDate dateTo) { this.dateTo = dateTo; }
    public String getDateFromText() { return dateFrom == null ? "" : dateFrom.toString(); }
    public String getDateToText() { return dateTo == null ? "" : dateTo.toString(); }
    /** Whole days over more than one date. */
    public boolean isSeveralDays() { return dateTo != null && !dateTo.equals(dateFrom); }
    public String getShiftCode() { return shiftCode; }
    public void setShiftCode(String shiftCode) { this.shiftCode = shiftCode; }
    public Integer getFromMin() { return fromMin; }
    public void setFromMin(Integer fromMin) { this.fromMin = fromMin; }
    public Integer getToMin() { return toMin; }
    public void setToMin(Integer toMin) { this.toMin = toMin; }
    /** DOCTOR, IMMIGRATION, PERSONAL or OTHER (the note says what); null on older rows. */
    public String getReasonCode() { return reasonCode; }
    public void setReasonCode(String reasonCode) { this.reasonCode = reasonCode; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public boolean isCancelled() { return "CANCELLED".equals(status); }
    public String getCreatedByName() { return createdByName; }
    public void setCreatedByName(String createdByName) { this.createdByName = createdByName; }
    public boolean isLate() { return LATE.equals(kind); }
    public boolean isEarly() { return EARLY.equals(kind); }
    public boolean isOut() { return OUT.equals(kind); }
    public boolean isDays() { return DAYS.equals(kind); }

    /** Clock times "HH:mm" of fromMin / toMin (filled by the service; null for whole days). */
    public String getFromText() { return fromText; }
    public String getToText() { return toText; }
    public void setTimes(String fromText, String toText) {
        this.fromText = fromText;
        this.toText = toText;
    }

    /** Out at this minute of the shift (whole days: always). */
    public boolean covers(int minute) {
        return isDays() || (fromMin != null && toMin != null && minute >= fromMin && minute < toMin);
    }
}
