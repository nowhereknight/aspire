package com.ajinusa.aspire.model;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** A new-hire training session (owner, 2026-12-05): many attendees, PDFs attached. */
public class HireTraining {

    public static final java.util.List<String> FILE_KINDS =
            java.util.Collections.unmodifiableList(java.util.Arrays.asList("ATTENDANCE", "TEST", "OTHER"));

    /** One person who attended. */
    public static final class Attendee {
        private final long employeeId;
        private final String associateId;
        private final String name;
        private final String hireDate;

        public Attendee(long employeeId, String associateId, String name, String hireDate) {
            this.employeeId = employeeId;
            this.associateId = associateId;
            this.name = name;
            this.hireDate = hireDate;
        }

        public long getEmployeeId() { return employeeId; }
        public String getAssociateId() { return associateId; }
        public String getName() { return name; }
        public String getHireDate() { return hireDate; }
    }

    /** One attached PDF (content not loaded). */
    public static final class File {
        private final long fileId;
        private final String kind;
        private final String fileName;
        private final long sizeBytes;
        private final String uploadedByName;
        private final String uploadedAt;

        public File(long fileId, String kind, String fileName, long sizeBytes, String uploadedByName, String uploadedAt) {
            this.fileId = fileId;
            this.kind = kind;
            this.fileName = fileName;
            this.sizeBytes = sizeBytes;
            this.uploadedByName = uploadedByName;
            this.uploadedAt = uploadedAt;
        }

        public long getFileId() { return fileId; }
        public String getKind() { return kind; }
        public String getFileName() { return fileName; }
        public long getSizeBytes() { return sizeBytes; }
        /** "245 KB" / "1.2 MB". */
        public String getSizeText() {
            return sizeBytes < 1024 * 1024 ? Math.max(1, sizeBytes / 1024) + " KB"
                    : String.format(java.util.Locale.ROOT, "%.1f MB", sizeBytes / (1024.0 * 1024.0));
        }
        public String getUploadedByName() { return uploadedByName; }
        public String getUploadedAt() { return uploadedAt; }
    }

    private long sessionId;
    private LocalDate heldOn;
    private String topic;
    private String trainerName;
    private String note;
    private boolean active;
    private String createdByName;
    private String createdAt;
    private int attendeeCount;
    private int fileCount;
    private final List<Attendee> attendees = new ArrayList<Attendee>();
    private final List<File> files = new ArrayList<File>();

    public long getSessionId() { return sessionId; }
    public void setSessionId(long sessionId) { this.sessionId = sessionId; }
    public LocalDate getHeldOn() { return heldOn; }
    public String getHeldOnText() { return heldOn == null ? "" : heldOn.toString(); }
    public void setHeldOn(LocalDate heldOn) { this.heldOn = heldOn; }
    public String getTopic() { return topic; }
    public void setTopic(String topic) { this.topic = topic; }
    public String getTrainerName() { return trainerName; }
    public void setTrainerName(String trainerName) { this.trainerName = trainerName; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public String getCreatedByName() { return createdByName; }
    public void setCreatedByName(String createdByName) { this.createdByName = createdByName; }
    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
    public int getAttendeeCount() { return attendeeCount; }
    public void setAttendeeCount(int attendeeCount) { this.attendeeCount = attendeeCount; }
    public int getFileCount() { return fileCount; }
    public void setFileCount(int fileCount) { this.fileCount = fileCount; }
    public List<Attendee> getAttendees() { return attendees; }
    public List<File> getFiles() { return files; }
    public boolean isHasAttendance() { return hasKind("ATTENDANCE"); }
    public boolean isHasTest() { return hasKind("TEST"); }

    private boolean hasKind(String kind) {
        for (File f : files) {
            if (kind.equals(f.getKind())) {
                return true;
            }
        }
        return false;
    }
}
