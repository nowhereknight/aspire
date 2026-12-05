package com.ajinusa.aspire.model;

import java.sql.Timestamp;
import java.time.LocalDate;

import com.ajinusa.aspire.util.LocalText;

/**
 * One certification (assessment) with the names the screens need.
 * Read-only data from the database, plus a few values the service fills in
 * for the person looking at it (expired / expiring soon, what they may do).
 */
public final class CertRow {

    // ---- from the database
    private final long certId;
    private final long employeeId;
    private final String associateId;
    private final String lastName;
    private final String firstName;
    private final String employeeShift;
    private final String employeeStatus;
    private final long sectionId;
    private final String sectionCode;
    private final String sectionName;
    private final long lineId;
    private final String lineName;
    private final String levelCode;
    private final LocalText levelName;
    private final boolean levelQualified;
    private final String status;
    private final long assessedById;
    private final String assessedByName;
    private final Timestamp assessedAt;
    private final String assessmentNote;
    private final String decidedByName;
    private final Timestamp decidedAt;
    private final String decisionNote;
    private final LocalDate approvedOn;
    private final LocalDate expiresOn;
    private final String voidedByName;
    private final Timestamp voidedAt;
    private final LocalText voidReason;
    private final String voidNote;

    // ---- filled in after loading
    private String sectionStations = "";
    private boolean expired;
    private boolean expiringSoon;
    private boolean canApprove;
    private boolean canVoid;

    public CertRow(long certId, long employeeId, String associateId, String lastName, String firstName,
                   String employeeShift, String employeeStatus, long sectionId, String sectionCode,
                   String sectionName, long lineId, String lineName, String levelCode, LocalText levelName,
                   boolean levelQualified, String status, long assessedById, String assessedByName,
                   Timestamp assessedAt, String assessmentNote, String decidedByName, Timestamp decidedAt,
                   String decisionNote, LocalDate approvedOn, LocalDate expiresOn, String voidedByName,
                   Timestamp voidedAt, LocalText voidReason, String voidNote) {
        this.certId = certId;
        this.employeeId = employeeId;
        this.associateId = associateId;
        this.lastName = lastName;
        this.firstName = firstName;
        this.employeeShift = employeeShift;
        this.employeeStatus = employeeStatus;
        this.sectionId = sectionId;
        this.sectionCode = sectionCode;
        this.sectionName = sectionName;
        this.lineId = lineId;
        this.lineName = lineName;
        this.levelCode = levelCode;
        this.levelName = levelName;
        this.levelQualified = levelQualified;
        this.status = status;
        this.assessedById = assessedById;
        this.assessedByName = assessedByName;
        this.assessedAt = assessedAt;
        this.assessmentNote = assessmentNote;
        this.decidedByName = decidedByName;
        this.decidedAt = decidedAt;
        this.decisionNote = decisionNote;
        this.approvedOn = approvedOn;
        this.expiresOn = expiresOn;
        this.voidedByName = voidedByName;
        this.voidedAt = voidedAt;
        this.voidReason = voidReason;
        this.voidNote = voidNote;
    }

    /** Works out "expired" and "expiring soon" (ACTIVE only; expired = expires_on before today). */
    public void markDates(LocalDate today, int warningDays) {
        boolean active = isActive();
        expired = active && expiresOn != null && expiresOn.isBefore(today);
        expiringSoon = active && !expired && expiresOn != null && !expiresOn.isAfter(today.plusDays(warningDays));
    }

    /** The section's active stations, comma-separated (shown after the section name). */
    public void setSectionStations(String names) { this.sectionStations = names == null ? "" : names; }
    public String getSectionStations() { return sectionStations; }

    // How the worker did, rated by the assessor (owner, 2026-11-30): GOOD / OK /
    // NEEDS_WORK, in the order Quality, Safety, Cycle time, Follows standard work.
    // Empty on assessments recorded before ratings existed.
    private java.util.List<String> ratings = java.util.Collections.emptyList();

    public void setRatings(String quality, String safety, String cycle, String standard) {
        this.ratings = quality == null ? java.util.Collections.<String>emptyList()
                : java.util.Arrays.asList(quality, safety, cycle, standard);
    }

    /** The four ratings (Quality, Safety, Cycle time, Standard work), or empty if not rated. */
    public java.util.List<String> getRatings() { return ratings; }
    public boolean isRated() { return !ratings.isEmpty(); }

    // Signatures (owner, 2026-12-01): the TL signs the assessment, the SV the approval.
    private Long tlSignatureId;
    private Timestamp tlSignedAt;
    private String tlSignedBy;
    private Long svSignatureId;
    private Timestamp svSignedAt;
    private String svSignedBy;
    private boolean canSignTl;

    public void setTlSignature(long id, Timestamp at, String by) {
        this.tlSignatureId = id;
        this.tlSignedAt = at;
        this.tlSignedBy = by;
    }

    public void setSvSignature(long id, Timestamp at, String by) {
        this.svSignatureId = id;
        this.svSignedAt = at;
        this.svSignedBy = by;
    }

    /** null = the TL has not signed (yet). */
    public Long getTlSignatureId() { return tlSignatureId; }
    public String getTlSignedBy() { return tlSignedBy; }
    public String getTlSignedAtText() { return text(tlSignedAt); }
    public boolean isTlSigned() { return tlSignatureId != null; }

    // The assessment signature is a supervisor's (owner, 2026-12-03: an SV who records an
    // assessment signs it; no TL signature then). From the signer's role.
    private boolean assessSignedBySv;
    public void setAssessSignedBySv(boolean v) { this.assessSignedBySv = v; }
    public boolean isAssessSignedBySv() { return assessSignedBySv; }
    /** null = the SV has not signed (not approved, or approved before signatures). */
    public Long getSvSignatureId() { return svSignatureId; }
    public String getSvSignedBy() { return svSignedBy; }
    public String getSvSignedAtText() { return text(svSignedAt); }
    public boolean isSvSigned() { return svSignatureId != null; }
    /** PENDING and waiting for the TL's signature before an SV can approve it. */
    public boolean isWaitingTlSignature() { return isPending() && tlSignatureId == null; }
    /** This user (a TL of the worker's line + shift) may sign it now. */
    public boolean isCanSignTl() { return canSignTl; }
    public void setCanSignTl(boolean canSignTl) { this.canSignTl = canSignTl; }

    public void setCanApprove(boolean canApprove) { this.canApprove = canApprove; }
    public void setCanVoid(boolean canVoid) { this.canVoid = canVoid; }

    public long getCertId() { return certId; }
    public long getEmployeeId() { return employeeId; }
    public String getAssociateId() { return associateId; }
    public String getLastName() { return lastName; }
    public String getFirstName() { return firstName; }
    public String getEmployeeShift() { return employeeShift; }
    public String getEmployeeStatus() { return employeeStatus; }
    public long getSectionId() { return sectionId; }
    public String getSectionCode() { return sectionCode; }
    public String getSectionName() { return sectionName; }
    public long getLineId() { return lineId; }
    public String getLineName() { return lineName; }
    public String getLevelCode() { return levelCode; }
    public LocalText getLevelName() { return levelName; }
    public boolean isLevelQualified() { return levelQualified; }
    public String getStatus() { return status; }
    public long getAssessedById() { return assessedById; }
    public String getAssessedByName() { return assessedByName; }
    public Timestamp getAssessedAt() { return assessedAt; }
    public String getAssessmentNote() { return assessmentNote; }
    public String getDecidedByName() { return decidedByName; }
    public Timestamp getDecidedAt() { return decidedAt; }
    public String getDecisionNote() { return decisionNote; }
    public LocalDate getApprovedOn() { return approvedOn; }
    public LocalDate getExpiresOn() { return expiresOn; }
    public String getVoidedByName() { return voidedByName; }
    public Timestamp getVoidedAt() { return voidedAt; }
    public LocalText getVoidReason() { return voidReason; }
    public String getVoidNote() { return voidNote; }

    public boolean isActive() { return "ACTIVE".equals(status); }
    public boolean isPending() { return "PENDING".equals(status); }
    public boolean isExpired() { return expired; }
    public boolean isExpiringSoon() { return expiringSoon; }
    public boolean isCanApprove() { return canApprove; }
    public boolean isCanVoid() { return canVoid; }

    /** "Current qualified" (CLAUDE.md): ACTIVE, not expired, level U or O. */
    public boolean isQualified() { return isActive() && !expired && levelQualified; }

    public String getEmployeeName() { return lastName + ", " + firstName; }

    /** Dates as text for the screens (yyyy-MM-dd, the same in every language). */
    public String getApprovedOnText() { return approvedOn == null ? "" : approvedOn.toString(); }
    public String getExpiresOnText() { return expiresOn == null ? "" : expiresOn.toString(); }
    public String getAssessedAtText() { return text(assessedAt); }
    public String getDecidedAtText() { return text(decidedAt); }
    public String getVoidedAtText() { return text(voidedAt); }

    private static String text(Timestamp t) {
        return t == null ? "" : t.toLocalDateTime().toString().replace('T', ' ').substring(0, 16);
    }
}
