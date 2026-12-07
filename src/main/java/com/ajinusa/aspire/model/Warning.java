package com.ajinusa.aspire.model;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * A warning to a team member (owner, 2026-12-05; table warning). Kinds DISCIPLINARY and
 * NEGLIGENCE share one ladder ("conduct"), ATTENDANCE has its own. Levels in ladder order:
 * VERBAL, FIRST, SECOND, THIRD, TERMINATION. Statuses TO_SERVE -> SERVED, or CANCELLED.
 */
public class Warning {

    public static final String DISCIPLINARY = "DISCIPLINARY";
    public static final String NEGLIGENCE = "NEGLIGENCE";
    public static final String ATTENDANCE = "ATTENDANCE";
    /** Kinds an SV issues on screen (attendance ones come from HR's CSV). */
    public static final List<String> SV_KINDS = Collections.unmodifiableList(Arrays.asList(DISCIPLINARY, NEGLIGENCE));
    public static final List<String> KINDS = Collections.unmodifiableList(Arrays.asList(DISCIPLINARY, NEGLIGENCE, ATTENDANCE));
    /** The ladder, lowest first. */
    public static final List<String> LEVELS = Collections.unmodifiableList(
            Arrays.asList("VERBAL", "FIRST", "SECOND", "THIRD", "TERMINATION"));

    public static final String TO_SERVE = "TO_SERVE";
    public static final String SERVED = "SERVED";
    public static final String CANCELLED = "CANCELLED";
    public static final List<String> STATUSES = Collections.unmodifiableList(Arrays.asList(TO_SERVE, SERVED, CANCELLED));

    /** The ladder a kind climbs: "ATTENDANCE" or "CONDUCT". */
    public static String ladderOf(String kind) {
        return ATTENDANCE.equals(kind) ? ATTENDANCE : "CONDUCT";
    }

    /** The step after a level (null = none yet = VERBAL); TERMINATION stays TERMINATION. */
    public static String nextLevel(String highest) {
        int i = highest == null ? -1 : LEVELS.indexOf(highest);
        return LEVELS.get(Math.min(i + 1, LEVELS.size() - 1));
    }

    private long warningId;
    private long employeeId;
    private String associateId;
    private String name;
    private String shiftCode;
    private String department;
    private String kind;
    private String levelCode;
    private LocalDate incidentDate;
    private String reason;
    private String improvementPlan;
    private String status;
    private String source;
    private String createdByName;
    private String createdAt;
    private String servedByName;
    private String servedAt;
    private Long svSignatureId;
    private String workerAgrees;
    private String workerComment;
    private boolean workerRefused;
    private String refusalReason;
    private boolean workerSigned;
    private String cancelledByName;
    private String cancelledAt;
    private String cancelNote;
    private long daysWaiting;
    // What the signed-in person may do (filled by the service).
    private boolean canServe;
    private boolean canCancel;

    public long getWarningId() { return warningId; }
    public void setWarningId(long v) { warningId = v; }
    public long getEmployeeId() { return employeeId; }
    public void setEmployeeId(long v) { employeeId = v; }
    public String getAssociateId() { return associateId; }
    public void setAssociateId(String v) { associateId = v; }
    public String getName() { return name; }
    public void setName(String v) { name = v; }
    public String getShiftCode() { return shiftCode; }
    public void setShiftCode(String v) { shiftCode = v; }
    public String getDepartment() { return department; }
    public void setDepartment(String v) { department = v; }
    public String getKind() { return kind; }
    public void setKind(String v) { kind = v; }
    public String getLevelCode() { return levelCode; }
    public void setLevelCode(String v) { levelCode = v; }
    public LocalDate getIncidentDate() { return incidentDate; }
    public void setIncidentDate(LocalDate v) { incidentDate = v; }
    public String getIncidentDateText() { return incidentDate == null ? "" : incidentDate.toString(); }
    public String getReason() { return reason; }
    public void setReason(String v) { reason = v; }
    public String getImprovementPlan() { return improvementPlan; }
    public void setImprovementPlan(String v) { improvementPlan = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { status = v; }
    public String getSource() { return source; }
    public void setSource(String v) { source = v; }
    public String getCreatedByName() { return createdByName; }
    public void setCreatedByName(String v) { createdByName = v; }
    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String v) { createdAt = v; }
    public String getServedByName() { return servedByName; }
    public void setServedByName(String v) { servedByName = v; }
    public String getServedAt() { return servedAt; }
    public void setServedAt(String v) { servedAt = v; }
    public Long getSvSignatureId() { return svSignatureId; }
    public void setSvSignatureId(Long v) { svSignatureId = v; }
    /** "Y" agrees, "N" does not, null = not asked / refused to sign. */
    public String getWorkerAgrees() { return workerAgrees; }
    public void setWorkerAgrees(String v) { workerAgrees = v; }
    public String getWorkerComment() { return workerComment; }
    public void setWorkerComment(String v) { workerComment = v; }
    public boolean isWorkerRefused() { return workerRefused; }
    public void setWorkerRefused(boolean v) { workerRefused = v; }
    public String getRefusalReason() { return refusalReason; }
    public void setRefusalReason(String v) { refusalReason = v; }
    public boolean isWorkerSigned() { return workerSigned; }
    public void setWorkerSigned(boolean v) { workerSigned = v; }
    public String getCancelledByName() { return cancelledByName; }
    public void setCancelledByName(String v) { cancelledByName = v; }
    public String getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(String v) { cancelledAt = v; }
    public String getCancelNote() { return cancelNote; }
    public void setCancelNote(String v) { cancelNote = v; }
    public long getDaysWaiting() { return daysWaiting; }
    public void setDaysWaiting(long v) { daysWaiting = v; }
    public boolean isCanServe() { return canServe; }
    public void setCanServe(boolean v) { canServe = v; }
    public boolean isCanCancel() { return canCancel; }
    private Long olderToServeId;
    /** An earlier warning of the person still to serve (it must be served or dealt with first). */
    public Long getOlderToServeId() { return olderToServeId; }
    public void setOlderToServeId(Long v) { olderToServeId = v; }
    private boolean canChange;
    /** May edit or delete it (not served yet; owner, 2026-12-07). */
    public boolean isCanChange() { return canChange; }
    public void setCanChange(boolean v) { canChange = v; }
    public void setCanCancel(boolean v) { canCancel = v; }

    public boolean isToServe() { return TO_SERVE.equals(status); }
    public boolean isServed() { return SERVED.equals(status); }
    public boolean isCancelled() { return CANCELLED.equals(status); }
    public boolean isFromHr() { return "HR_IMPORT".equals(source); }
    public String getLadder() { return ladderOf(kind); }
}
