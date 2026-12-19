package com.ajinusa.aspire.model;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * A quality defect (owner, 2026-12-11): a title, the lines it concerns, and each time it happened
 * (the first time and every recurrence = an {@link Occurrence}). For each occurrence the TL and the SV of
 * every line on every shift sign, then the team members working on those lines sign on the tablet.
 * A defect never closes (owner).
 */
public final class QualityDefect {

    /**
     * Defect categories and their types (owner, 2026-12-11; texts quality.cat.CODE / quality.type.CODE in
     * the message files, in this order on screen). Owner's wording changes: "Misset component" (was
     * Misaligned), "Cold weld nut" + "Cold weld stud" (was Loose nut or stud), "Cold weld" (was Weld
     * separation). Every defect has a description anyway; for OTHER it says what the defect is.
     */
    public static final java.util.Map<String, List<String>> CATEGORIES;
    static {
        java.util.Map<String, List<String>> m = new java.util.LinkedHashMap<String, List<String>>();
        m.put("PARTS", java.util.Arrays.asList("MISSING_COMPONENT", "WRONG_COMPONENT", "REVERSED_COMPONENT",
                "MISSET_COMPONENT", "LOOSE_COMPONENT", "MISSING_NUT_STUD", "COLD_WELD_NUT", "COLD_WELD_STUD",
                "DAMAGED_THREADS"));
        m.put("SPOT", java.util.Arrays.asList("MISSING_SPOT_WELD", "EXTRA_SPOT_WELD", "MISLOCATED_SPOT_WELD",
                "UNDERSIZED_NUGGET", "COLD_WELD", "EXCESSIVE_INDENTATION", "WELD_EXPULSION"));
        m.put("CO2", java.util.Arrays.asList("MISSING_WELD_BEAD", "SHORT_WELD_BEAD", "MISLOCATED_WELD_BEAD",
                "BURN_THROUGH", "POROSITY", "WELD_CRACK", "EXCESSIVE_SPATTER"));
        m.put("SEALER", java.util.Arrays.asList("MISSING_BEAD", "SKIPPED_SECTION", "MISPLACED_BEAD",
                "EXCESS_MATERIAL", "INSUFFICIENT_COVERAGE"));
        m.put("FIT", java.util.Arrays.asList("GAP_OUT", "FLUSHNESS_OUT", "HOLE_MISALIGNMENT", "FLANGE_OUT",
                "FAILS_CHECK_FIXTURE"));
        m.put("SURFACE", java.util.Arrays.asList("DENT", "SCRATCH", "BENT_FLANGE", "DISTORTION", "BURR",
                "CONTAMINATION"));
        m.put("OTHER", java.util.Arrays.asList("OTHER"));
        CATEGORIES = java.util.Collections.unmodifiableMap(m);
    }

    /** Where a defect was found (owner): AJIN production floor, sales, customer (KGA, HMMA). */
    public static final List<String> FOUND_AT = java.util.Collections.unmodifiableList(
            java.util.Arrays.asList("PLANT", "SALES", "CUSTOMER"));

    /** Position of a type in the fixed lists (sorting by type). */
    public static int typeOrder(String type) {
        int i = 0;
        for (List<String> types : CATEGORIES.values()) {
            for (String t : types) {
                if (t.equals(type)) {
                    return i;
                }
                i++;
            }
        }
        return i;
    }

    /** A section a defect may be placed on, with its active stations (the form's lists). */
    public static final class SectionChoice {
        private final long sectionId;
        private final long lineId;
        private final String lineName;
        private final String name;
        private final List<StationChoice> stations = new ArrayList<StationChoice>();

        public SectionChoice(long sectionId, long lineId, String lineName, String name) {
            this.sectionId = sectionId;
            this.lineId = lineId;
            this.lineName = lineName;
            this.name = name;
        }

        public long getSectionId() { return sectionId; }
        public long getLineId() { return lineId; }
        public String getLineName() { return lineName; }
        public String getName() { return name; }
        public List<StationChoice> getStations() { return stations; }
    }

    public static final class StationChoice {
        private final long stationId;
        private final String name;

        public StationChoice(long stationId, String name) {
            this.stationId = stationId;
            this.name = name;
        }

        public long getStationId() { return stationId; }
        public String getName() { return name; }
    }

    /** A line the defect concerns. */
    public static final class LineRef {
        private final long lineId;
        private final String name;

        public LineRef(long lineId, String name) {
            this.lineId = lineId;
            this.name = name;
        }

        public long getLineId() { return lineId; }
        public String getName() { return name; }
    }

    /**
     * One TL or SV signature an occurrence needs: line + shift + role. "Expected" = who leads it now
     * (management matrix / areas); once signed, who signed and when.
     */
    public static final class LeaderSlot {
        private final long lineId;
        private final String lineName;
        private final String shiftCode;
        private final String role;
        private Long expectedId;
        private String expectedName;
        private Long signedById;
        private String signedByName;
        private Long signatureId;
        private String signedAt;
        private boolean canSign;

        public LeaderSlot(long lineId, String lineName, String shiftCode, String role) {
            this.lineId = lineId;
            this.lineName = lineName;
            this.shiftCode = shiftCode;
            this.role = role;
        }

        public long getLineId() { return lineId; }
        public String getLineName() { return lineName; }
        public String getShiftCode() { return shiftCode; }
        /** "TL" or "SV". */
        public String getRole() { return role; }
        public Long getExpectedId() { return expectedId; }
        public String getExpectedName() { return expectedName; }
        public Long getSignedById() { return signedById; }
        public String getSignedByName() { return signedByName; }
        public Long getSignatureId() { return signatureId; }
        public String getSignedAt() { return signedAt; }
        public boolean isSigned() { return signatureId != null; }
        /** Nobody leads it now and nobody signed it: not counted. */
        public boolean isUnassigned() { return !isSigned() && expectedId == null; }
        /** The person signed in is the one who must sign it now. */
        public boolean isCanSign() { return canSign; }

        public void setExpected(Long id, String name) {
            this.expectedId = id;
            this.expectedName = name;
        }

        public void setSigned(long by, String name, long signature, String at) {
            this.signedById = by;
            this.signedByName = name;
            this.signatureId = signature;
            this.signedAt = at;
        }

        public void setCanSign(boolean canSign) { this.canSign = canSign; }
    }

    /** A team member who signed an occurrence. */
    public static final class WorkerSign {
        private final long signId;
        private final long employeeId;
        private final String associateId;
        private final String name;
        private final long lineId;
        private final String lineName;
        private final String shiftCode;
        private final LocalDate workDate;
        private final String requestedByName;
        private final String signedAt;

        public WorkerSign(long signId, long employeeId, String associateId, String name, long lineId,
                          String lineName, String shiftCode, LocalDate workDate, String requestedByName,
                          String signedAt) {
            this.signId = signId;
            this.employeeId = employeeId;
            this.associateId = associateId;
            this.name = name;
            this.lineId = lineId;
            this.lineName = lineName;
            this.shiftCode = shiftCode;
            this.workDate = workDate;
            this.requestedByName = requestedByName;
            this.signedAt = signedAt;
        }

        public long getSignId() { return signId; }
        public long getEmployeeId() { return employeeId; }
        public String getAssociateId() { return associateId; }
        public String getName() { return name; }
        /** The section's line the person worked on when asked. */
        public long getLineId() { return lineId; }
        public String getLineName() { return lineName; }
        public String getShiftCode() { return shiftCode; }
        public LocalDate getWorkDate() { return workDate; }
        public String getRequestedByName() { return requestedByName; }
        public String getSignedAt() { return signedAt; }
    }

    /** A person working on one of the defect's lines on a roster (who should sign, or may sign now). */
    public static final class Person {
        private final long employeeId;
        private final String associateId;
        private final String name;
        private final long lineId;
        private final String lineName;
        private final long rosterLineId;
        private final String sectionName;
        private final LocalDate workDate;
        private final String shiftCode;
        private boolean signed;
        private boolean expected;
        private boolean later;

        public Person(long employeeId, String associateId, String name, long lineId, String lineName,
                      long rosterLineId, String sectionName, LocalDate workDate, String shiftCode) {
            this.employeeId = employeeId;
            this.associateId = associateId;
            this.name = name;
            this.lineId = lineId;
            this.lineName = lineName;
            this.rosterLineId = rosterLineId;
            this.sectionName = sectionName;
            this.workDate = workDate;
            this.shiftCode = shiftCode;
        }

        public long getEmployeeId() { return employeeId; }
        public String getAssociateId() { return associateId; }
        public String getName() { return name; }
        /** The section's line (main line or subline). */
        public long getLineId() { return lineId; }
        public String getLineName() { return lineName; }
        /** The roster's (main) line. */
        public long getRosterLineId() { return rosterLineId; }
        public String getSectionName() { return sectionName; }
        public LocalDate getWorkDate() { return workDate; }
        public String getShiftCode() { return shiftCode; }
        public boolean isSigned() { return signed; }
        public void setSigned(boolean signed) { this.signed = signed; }
        /** One of the crews asked to sign this occurrence (else: may sign, not required). */
        public boolean isExpected() { return expected; }
        public void setExpected(boolean expected) { this.expected = expected; }
        /** Asked because the defect is critical and they worked there after the first crews (owner, 2026-12-11). */
        public boolean isLater() { return later; }
        public void setLater(boolean later) { this.later = later; }
    }

    /** One time the defect happened: seq 1 = the first time, then each recurrence. */
    public static final class Occurrence {
        private final long occurrenceId;
        private final int seq;
        private final LocalDate occurredOn;
        private final LocalDate workDate;
        private final String description;
        private final String foundAt;
        private final String rootCause;
        private final String recordedByName;
        private final String recordedAt;
        private final List<Long> pictureIds = new ArrayList<Long>();
        private final List<LeaderSlot> slots = new ArrayList<LeaderSlot>();
        private final List<WorkerSign> workerSigns = new ArrayList<WorkerSign>();
        private final List<Person> toSign = new ArrayList<Person>();
        private boolean canAskWorkers;
        private int number;
        private boolean discarded;
        private String discardedByName;
        private String discardedAt;
        private String discardNote;

        public Occurrence(long occurrenceId, int seq, LocalDate occurredOn, LocalDate workDate, String description,
                          String foundAt, String rootCause, String recordedByName, String recordedAt) {
            this.occurrenceId = occurrenceId;
            this.seq = seq;
            this.occurredOn = occurredOn;
            this.workDate = workDate;
            this.description = description;
            this.foundAt = foundAt;
            this.rootCause = rootCause;
            this.recordedByName = recordedByName;
            this.recordedAt = recordedAt;
            this.number = seq;
        }

        public long getOccurrenceId() { return occurrenceId; }
        public int getSeq() { return seq; }
        /** 1 = the first time, 2 = the first recurrence ... counting only occurrences not discarded. */
        public int getNumber() { return number; }
        public void setNumber(int number) { this.number = number; }
        public boolean isRecurrence() { return seq > 1; }
        /** PLANT / SALES / CUSTOMER. */
        public String getFoundAt() { return foundAt; }
        public String getRootCause() { return rootCause; }
        public boolean isDiscarded() { return discarded; }
        public String getDiscardedByName() { return discardedByName; }
        public String getDiscardedAt() { return discardedAt; }
        public String getDiscardNote() { return discardNote; }

        public void setDiscarded(String by, String at, String note) {
            this.discarded = true;
            this.discardedByName = by;
            this.discardedAt = at;
            this.discardNote = note;
        }
        public LocalDate getOccurredOn() { return occurredOn; }
        public String getOccurredOnText() { return occurredOn.toString(); }
        public LocalDate getWorkDate() { return workDate; }
        public String getDescription() { return description; }
        public String getRecordedByName() { return recordedByName; }
        public String getRecordedAt() { return recordedAt; }
        public List<Long> getPictureIds() { return pictureIds; }
        public List<LeaderSlot> getSlots() { return slots; }
        public List<WorkerSign> getWorkerSigns() { return workerSigns; }
        /** People of the crews asked to sign who have not signed yet. */
        public List<Person> getToSign() { return toSign; }

        public int getSlotsNeeded() {
            int n = 0;
            for (LeaderSlot s : slots) {
                n += s.isUnassigned() ? 0 : 1;
            }
            return n;
        }

        public int getSlotsSigned() {
            int n = 0;
            for (LeaderSlot s : slots) {
                n += s.isSigned() ? 1 : 0;
            }
            return n;
        }

        public boolean isLeadersDone() { return getSlotsSigned() >= getSlotsNeeded(); }

        public int getWorkersSigned() { return workerSigns.size(); }
        public int getWorkersToSign() { return toSign.size(); }

        /** The person signed in has a signature slot here still to sign. */
        public boolean isMySlotOpen() {
            for (LeaderSlot s : slots) {
                if (s.isCanSign()) {
                    return true;
                }
            }
            return false;
        }

        /** The person signed in signed here and leads one of the lines now: may ask team members to sign. */
        public boolean isCanAskWorkers() { return canAskWorkers; }
        public void setCanAskWorkers(boolean canAskWorkers) { this.canAskWorkers = canAskWorkers; }
    }

    /** Floor training kinds (owner, 2026-12-11): a quality defect, or a general training (e.g. no overstacking). */
    public static final String QUALITY = "QUALITY";
    public static final String GENERAL = "GENERAL";
    public static final List<String> KINDS = java.util.Collections.unmodifiableList(java.util.Arrays.asList(QUALITY, GENERAL));

    private final long defectId;
    private String kind = QUALITY;
    private String title;
    private final String categoryCode;
    private final String typeCode;
    private final String createdByName;
    private final String createdAt;
    private final List<LineRef> lines = new ArrayList<LineRef>();
    private final List<Occurrence> occurrences = new ArrayList<Occurrence>();
    private int occurrenceCount;
    private LocalDate lastOccurredOn;
    private Occurrence latest;
    private boolean canRecord;
    private Long sectionId;
    private String sectionName;
    private String sectionLineName;
    private Long stationId;
    private String stationName;
    private boolean discarded;
    private String discardedByName;
    private String discardedAt;
    private String discardNote;
    private boolean critical;

    public QualityDefect(long defectId, String categoryCode, String typeCode, String createdByName, String createdAt) {
        this.defectId = defectId;
        this.categoryCode = categoryCode;
        this.typeCode = typeCode;
        this.createdByName = createdByName;
        this.createdAt = createdAt;
    }

    public long getDefectId() { return defectId; }
    /** QUALITY or GENERAL. */
    public String getKind() { return kind; }
    public boolean isGeneral() { return GENERAL.equals(kind); }
    /** A general training's name (null for a quality one: its name is the type). */
    public String getTitle() { return title; }

    public void setKind(String kind, String title) {
        this.kind = kind;
        this.title = title;
    }
    /** Code from CATEGORIES (text: quality.cat.CODE). */
    public String getCategoryCode() { return categoryCode; }
    /** Code from CATEGORIES (text: quality.type.CODE); the defect's name on screen. */
    public String getTypeCode() { return typeCode; }
    public Long getSectionId() { return sectionId; }
    public String getSectionName() { return sectionName; }
    /** The section's line (a section belongs to one line). */
    public String getSectionLineName() { return sectionLineName; }
    public Long getStationId() { return stationId; }
    public String getStationName() { return stationName; }

    public void setSection(Long id, String name, String lineName) {
        this.sectionId = id;
        this.sectionName = name;
        this.sectionLineName = lineName;
    }

    public void setStation(Long id, String name) {
        this.stationId = id;
        this.stationName = name;
    }

    /**
     * Critical defect (owner, 2026-12-11; set by QUALITY): besides the first crews, EVERYONE who works on
     * its lines (or only its section, when one is set) from the latest occurrence until today must sign
     * that occurrence too, so people added to the roster later are asked as well.
     */
    public boolean isCritical() { return critical; }
    public void setCritical(boolean critical) { this.critical = critical; }

    /** The report was discarded (kept for the record; no signatures asked any more). */
    public boolean isDiscarded() { return discarded; }
    public String getDiscardedByName() { return discardedByName; }
    public String getDiscardedAt() { return discardedAt; }
    public String getDiscardNote() { return discardNote; }

    public void setDiscarded(String by, String at, String note) {
        this.discarded = true;
        this.discardedByName = by;
        this.discardedAt = at;
        this.discardNote = note;
    }

    public String getCreatedByName() { return createdByName; }
    public String getCreatedAt() { return createdAt; }
    public List<LineRef> getLines() { return lines; }

    public String getLinesText() {
        StringBuilder b = new StringBuilder();
        for (LineRef l : lines) {
            b.append(b.length() == 0 ? "" : ", ").append(l.getName());
        }
        return b.toString();
    }

    /** Newest first. */
    public List<Occurrence> getOccurrences() { return occurrences; }
    public int getOccurrenceCount() { return occurrenceCount; }
    public void setOccurrenceCount(int n) { this.occurrenceCount = n; }
    public int getRecurrences() { return Math.max(0, occurrenceCount - 1); }
    public LocalDate getLastOccurredOn() { return lastOccurredOn; }
    public String getLastOccurredOnText() { return lastOccurredOn == null ? "" : lastOccurredOn.toString(); }
    public void setLastOccurredOn(LocalDate d) { this.lastOccurredOn = d; }
    /** The latest occurrence with its signatures (list page). */
    public Occurrence getLatest() { return latest; }
    public void setLatest(Occurrence latest) { this.latest = latest; }
    /** The person signed in has a signature to give on one of the occurrences. */
    public boolean isMySlotOpen() {
        for (Occurrence o : occurrences) {
            if (o.isMySlotOpen()) {
                return true;
            }
        }
        return false;
    }

    /** QUALITY / ADMIN: may record a recurrence, add pictures, edit the defect. */
    public boolean isCanRecord() { return canRecord; }
    public void setCanRecord(boolean canRecord) { this.canRecord = canRecord; }
}
