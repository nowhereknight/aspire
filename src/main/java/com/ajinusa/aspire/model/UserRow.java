package com.ajinusa.aspire.model;

/** One employee on the Users screens (never includes the password hash itself). */
public final class UserRow {

    /** The SV a TL reports to. */
    public static final class Supervisor {
        private final long employeeId;
        private final String associateId;
        private final String lastName;
        private final String firstName;
        private final String status;
        private final String role;

        public Supervisor(long employeeId, String associateId, String lastName, String firstName,
                          String status, String role) {
            this.employeeId = employeeId;
            this.associateId = associateId;
            this.lastName = lastName;
            this.firstName = firstName;
            this.status = status;
            this.role = role;
        }

        public long getEmployeeId() { return employeeId; }
        public String getAssociateId() { return associateId; }
        public String getLastName() { return lastName; }
        public String getFirstName() { return firstName; }

        /** False if the SV was terminated or is no longer an SV: ADMIN should pick another. */
        public boolean isValid() {
            return "ACTIVE".equals(status) && Role.SV.equals(role);
        }
    }

    private final long employeeId;
    private final String associateId;
    private final String lastName;
    private final String firstName;
    private final String department;
    private final String status;
    private final String role;
    private final String shiftCode;
    private final boolean passwordSet;
    private final String lineNames;
    private final Supervisor supervisor;
    private final int teamSize;
    private final PersonName spellings;

    /**
     * @param lastName  shown name, in the screen's language (see dao.NameColumns)
     * @param spellings both stored spellings (for the "Name in English letters" form)
     */
    public UserRow(long employeeId, String associateId, String lastName, String firstName, String department,
                   String status, String role, String shiftCode, boolean passwordSet, String lineNames,
                   Supervisor supervisor, int teamSize, PersonName spellings) {
        this.spellings = spellings;
        this.employeeId = employeeId;
        this.associateId = associateId;
        this.lastName = lastName;
        this.firstName = firstName;
        this.department = department;
        this.status = status;
        this.role = role;
        this.shiftCode = shiftCode;
        this.passwordSet = passwordSet;
        this.lineNames = lineNames;
        this.supervisor = supervisor;
        this.teamSize = teamSize;
    }

    public long getEmployeeId() { return employeeId; }
    public String getAssociateId() { return associateId; }
    public String getLastName() { return lastName; }
    public String getFirstName() { return firstName; }
    public String getDepartment() { return department; }

    private java.time.LocalDate hireDate;

    /** Hire date from ADP (null if ADP left it blank). */
    public java.time.LocalDate getHireDate() { return hireDate; }
    public void setHireDate(java.time.LocalDate hireDate) { this.hireDate = hireDate; }
    /** yyyy-MM-dd, or "" if unknown. */
    public String getHireDateText() { return hireDate == null ? "" : hireDate.toString(); }
    public String getStatus() { return status; }
    public String getRole() { return role; }
    public String getShiftCode() { return shiftCode; }
    public boolean isPasswordSet() { return passwordSet; }

    /** Names of the lines this TL leads, comma-separated ("" if none). */
    public String getLineNames() { return lineNames; }

    /** The SV this TL reports to, or null. */
    public Supervisor getSupervisor() { return supervisor; }

    public Long getSupervisorId() { return supervisor == null ? null : supervisor.getEmployeeId(); }

    /** How many TLs report to this person (SVs). */
    public int getTeamSize() { return teamSize; }

    /** Both stored spellings of the name (English letters, Korean original if any). */
    public PersonName getSpellings() { return spellings; }

    public boolean isActive() { return "ACTIVE".equals(status); }
    public boolean isTl() { return Role.TL.equals(role); }
    public boolean isSv() { return Role.SV.equals(role); }

    /** True if the SAVED role signs in (TL, SV, QUALITY, ADMIN): only then can a password be set. */
    public boolean isSignInRole() { return Role.canSignIn(role); }

    /** True if this person can sign in today: right role, ACTIVE, password set. */
    public boolean isCanSignIn() {
        return isActive() && passwordSet && Role.canSignIn(role);
    }
}
