package com.ajinusa.aspire.model;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/** A person hired recently, with their 30 / 60 / 90-day follow-ups (owner, 2026-12-05). */
public class NewHire {

    /** Where the person worked recently (roster, marked present), with the team leader there. */
    public static final class RecentWork {
        private final long lineId;
        private final String shiftCode;
        private final String lineName;
        private final String sectionName;
        private final int days;
        private final String lastDate;
        private String teamLeaderName;
        private Long teamLeaderId;

        public RecentWork(long lineId, String shiftCode, String lineName, String sectionName, int days, String lastDate) {
            this.lineId = lineId;
            this.shiftCode = shiftCode;
            this.lineName = lineName;
            this.sectionName = sectionName;
            this.days = days;
            this.lastDate = lastDate;
        }

        public long getLineId() { return lineId; }
        public String getShiftCode() { return shiftCode; }
        public String getLineName() { return lineName; }
        public String getSectionName() { return sectionName; }
        public int getDays() { return days; }
        public String getLastDate() { return lastDate; }
        public String getTeamLeaderName() { return teamLeaderName; }
        public void setTeamLeaderName(String teamLeaderName) { this.teamLeaderName = teamLeaderName; }
        public Long getTeamLeaderId() { return teamLeaderId; }
        public void setTeamLeaderId(Long teamLeaderId) { this.teamLeaderId = teamLeaderId; }
    }

    private long employeeId;
    private String associateId;
    private String name;
    private String shiftCode;
    private String department;
    private LocalDate hireDate;
    private long daysSince;
    private int sessions;
    private final List<HireFollowup> followups = new ArrayList<HireFollowup>();

    public long getEmployeeId() { return employeeId; }
    public void setEmployeeId(long employeeId) { this.employeeId = employeeId; }
    public String getAssociateId() { return associateId; }
    public void setAssociateId(String associateId) { this.associateId = associateId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getShiftCode() { return shiftCode; }
    public void setShiftCode(String shiftCode) { this.shiftCode = shiftCode; }
    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }
    public LocalDate getHireDate() { return hireDate; }
    public String getHireDateText() { return hireDate == null ? "" : hireDate.toString(); }
    public void setHireDate(LocalDate hireDate) { this.hireDate = hireDate; }
    public long getDaysSince() { return daysSince; }
    public int getSessions() { return sessions; }
    public void setSessions(int sessions) { this.sessions = sessions; }
    public List<HireFollowup> getFollowups() { return followups; }

    /** Days since hire and each follow-up's state for today. */
    public void markDates(LocalDate today) {
        daysSince = hireDate == null ? 0 : ChronoUnit.DAYS.between(hireDate, today);
        for (HireFollowup f : followups) {
            f.setDueDate(hireDate == null ? null : hireDate.plusDays(f.getMilestone()));
            f.markState(today);
        }
    }

    /** True while a follow-up is not done. */
    public boolean isOpen() {
        for (HireFollowup f : followups) {
            if (!f.isDone()) {
                return true;
            }
        }
        return false;
    }

    /** Follow-ups open (due or overdue) and not done. */
    public int getDueCount() {
        int n = 0;
        for (HireFollowup f : followups) {
            n += f.isOpen() && !f.isDone() ? 1 : 0;
        }
        return n;
    }

    public boolean isOverdue() {
        for (HireFollowup f : followups) {
            if (f.isOverdue()) {
                return true;
            }
        }
        return false;
    }
}
