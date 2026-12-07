package com.ajinusa.aspire.model;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.ajinusa.aspire.util.LocalText;

/**
 * One training certificate (owner, 2026-12-05; table training_cert). Statuses: FAILED,
 * PENDING -> ACTIVE / REJECTED, ACTIVE -> VOIDED / SUPERSEDED. "Expired" = ACTIVE with
 * expires_on before today (not a stored status).
 */
public class TrainingCert {

    private long certId;
    private long trainingId;
    private LocalText trainingName;
    private long employeeId;
    private String associateId;
    private String name;
    private String shiftCode;
    private LocalDate trainedOn;
    private BigDecimal score;
    private String trainerName;
    private String note;
    private String status;
    private LocalDate expiresOn;
    private long recordedBy;
    private String recordedByName;
    private String recordedAt;
    private Long recorderSignatureId;
    private String decidedByName;
    private String decidedAt;
    private String decisionNote;
    private Long approverSignatureId;
    private String voidedByName;
    private String voidedAt;
    private String voidNote;
    private boolean expired;
    private boolean expiringSoon;
    private boolean canDecide;
    private boolean canVoid;

    public long getCertId() { return certId; }
    public void setCertId(long v) { certId = v; }
    public long getTrainingId() { return trainingId; }
    public void setTrainingId(long v) { trainingId = v; }
    public LocalText getTrainingName() { return trainingName; }
    public void setTrainingName(LocalText v) { trainingName = v; }
    public long getEmployeeId() { return employeeId; }
    public void setEmployeeId(long v) { employeeId = v; }
    public String getAssociateId() { return associateId; }
    public void setAssociateId(String v) { associateId = v; }
    public String getName() { return name; }
    public void setName(String v) { name = v; }
    public String getShiftCode() { return shiftCode; }
    public void setShiftCode(String v) { shiftCode = v; }
    public LocalDate getTrainedOn() { return trainedOn; }
    public void setTrainedOn(LocalDate v) { trainedOn = v; }
    public String getTrainedOnText() { return trainedOn == null ? "" : trainedOn.toString(); }
    public BigDecimal getScore() { return score; }
    public void setScore(BigDecimal v) { score = v; }
    public String getScoreText() { return score == null ? "" : score.stripTrailingZeros().toPlainString(); }
    public String getTrainerName() { return trainerName; }
    public void setTrainerName(String v) { trainerName = v; }
    public String getNote() { return note; }
    public void setNote(String v) { note = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { status = v; }
    public LocalDate getExpiresOn() { return expiresOn; }
    public void setExpiresOn(LocalDate v) { expiresOn = v; }
    public String getExpiresOnText() { return expiresOn == null ? "" : expiresOn.toString(); }
    public long getRecordedBy() { return recordedBy; }
    public void setRecordedBy(long v) { recordedBy = v; }
    public String getRecordedByName() { return recordedByName; }
    public void setRecordedByName(String v) { recordedByName = v; }
    public String getRecordedAt() { return recordedAt; }
    public void setRecordedAt(String v) { recordedAt = v; }
    public Long getRecorderSignatureId() { return recorderSignatureId; }
    public void setRecorderSignatureId(Long v) { recorderSignatureId = v; }
    public String getDecidedByName() { return decidedByName; }
    public void setDecidedByName(String v) { decidedByName = v; }
    public String getDecidedAt() { return decidedAt; }
    public void setDecidedAt(String v) { decidedAt = v; }
    public String getDecisionNote() { return decisionNote; }
    public void setDecisionNote(String v) { decisionNote = v; }
    public Long getApproverSignatureId() { return approverSignatureId; }
    public void setApproverSignatureId(Long v) { approverSignatureId = v; }
    public String getVoidedByName() { return voidedByName; }
    public void setVoidedByName(String v) { voidedByName = v; }
    public String getVoidedAt() { return voidedAt; }
    public void setVoidedAt(String v) { voidedAt = v; }
    public String getVoidNote() { return voidNote; }
    public void setVoidNote(String v) { voidNote = v; }
    public boolean isExpired() { return expired; }
    public boolean isExpiringSoon() { return expiringSoon; }
    public boolean isCanDecide() { return canDecide; }
    public void setCanDecide(boolean v) { canDecide = v; }
    public boolean isCanVoid() { return canVoid; }
    public void setCanVoid(boolean v) { canVoid = v; }

    public boolean isActive() { return "ACTIVE".equals(status); }
    public boolean isPending() { return "PENDING".equals(status); }
    /** ACTIVE and not expired: counts for rosters. */
    public boolean isValid() { return isActive() && !expired; }

    /** Works out expired / expiring soon for today. */
    public void markDates(LocalDate today, int warningDays) {
        expired = isActive() && expiresOn != null && expiresOn.isBefore(today);
        expiringSoon = isActive() && !expired && expiresOn != null && !expiresOn.isAfter(today.plusDays(warningDays));
    }
}
