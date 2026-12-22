package com.ajinusa.aspire.model;

import java.time.LocalDate;

/** One usable row of the ADP employee report (only the fields ASPIRE keeps). */
public final class AdpEmployeeRow {

    public static final String ACTIVE = "ACTIVE";
    public static final String TERMINATED = "TERMINATED";

    private final int rowNumber;
    private final String associateId;
    private final String firstName;
    private final String lastName;
    private final String status;
    private final LocalDate hireDate;
    private final String department;
    private final String shiftCode;
    private final String positionId;

    public AdpEmployeeRow(int rowNumber, String associateId, String firstName, String lastName, String status,
                          LocalDate hireDate, String department, String shiftCode) {
        this(rowNumber, associateId, firstName, lastName, status, hireDate, department, shiftCode, null);
    }

    public AdpEmployeeRow(int rowNumber, String associateId, String firstName, String lastName, String status,
                          LocalDate hireDate, String department, String shiftCode, String positionId) {
        this.rowNumber = rowNumber;
        this.associateId = associateId;
        this.firstName = firstName;
        this.lastName = lastName;
        this.status = status;
        this.hireDate = hireDate;
        this.department = department;
        this.shiftCode = shiftCode;
        this.positionId = positionId;
    }

    public int getRowNumber() { return rowNumber; }
    public String getAssociateId() { return associateId; }
    public String getFirstName() { return firstName; }
    public String getLastName() { return lastName; }
    /** ACTIVE or TERMINATED. */
    public String getStatus() { return status; }
    /** May be null (blank in the file). */
    public LocalDate getHireDate() { return hireDate; }
    /** May be null. */
    public String getDepartment() { return department; }
    /** DAY or NIGHT from the department (AM / PM Assembly); null = the department says nothing (shift unchanged). */
    public String getShiftCode() { return shiftCode; }
    /**
     * ADP Position ID (e.g. HK0000072; owner, 2026-12-21: the clock-in report names people by it).
     * Null = no Position ID column, or blank: what is on file stays.
     */
    public String getPositionId() { return positionId; }
}
