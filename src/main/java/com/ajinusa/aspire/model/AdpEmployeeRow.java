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

    public AdpEmployeeRow(int rowNumber, String associateId, String firstName, String lastName, String status,
                          LocalDate hireDate, String department, String shiftCode) {
        this.rowNumber = rowNumber;
        this.associateId = associateId;
        this.firstName = firstName;
        this.lastName = lastName;
        this.status = status;
        this.hireDate = hireDate;
        this.department = department;
        this.shiftCode = shiftCode;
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
}
