package com.ajinusa.aspire.model;

/**
 * One end-of-shift questionnaire: a NEW employee on one section of one roster
 * (hired within NEW_EMPLOYEE_DAYS and not yet U/O on that section).
 *
 * FIRST  = no earlier questionnaire for this person on this section: ratings + ILUO grade.
 * FOLLOWUP = there was one: "move up to the next level, or stay?".
 */
public final class Questionnaire {

    private final long rosterId;
    private final long employeeId;
    private final String associateId;
    private final String name;
    private final SectionRow section;
    private final String kind;
    private final String currentLevel;
    private final String nextLevel;
    private final String pendingLevel;
    // When answered:
    private final Long evalId;
    private final String answeredLevel;
    private final String decision;

    public Questionnaire(long rosterId, long employeeId, String associateId, String name, SectionRow section,
                         String kind, String currentLevel, String nextLevel, String pendingLevel, Long evalId,
                         String answeredLevel, String decision) {
        this.rosterId = rosterId;
        this.employeeId = employeeId;
        this.associateId = associateId;
        this.name = name;
        this.section = section;
        this.kind = kind;
        this.currentLevel = currentLevel;
        this.nextLevel = nextLevel;
        this.pendingLevel = pendingLevel;
        this.evalId = evalId;
        this.answeredLevel = answeredLevel;
        this.decision = decision;
    }

    public long getRosterId() { return rosterId; }
    public long getEmployeeId() { return employeeId; }
    public String getAssociateId() { return associateId; }
    public String getName() { return name; }
    /** The section (with its stations, fixed by the plant structure). */
    public SectionRow getSection() { return section; }
    /** FIRST or FOLLOWUP. */
    public String getKind() { return kind; }
    public boolean isFirst() { return "FIRST".equals(kind); }
    /** FOLLOWUP: the level today (active certification, else the last questionnaire); null for FIRST. */
    public String getCurrentLevel() { return currentLevel; }
    /** FOLLOWUP: the level "move up" would record (null if already at the top). */
    public String getNextLevel() { return nextLevel; }
    /** Level of an assessment already waiting for approval on this section (null = none). */
    public String getPendingLevel() { return pendingLevel; }
    public boolean isAnswered() { return evalId != null; }
    public Long getEvalId() { return evalId; }
    /** Answered: the grade (FIRST) or the level after the decision (FOLLOWUP). */
    public String getAnsweredLevel() { return answeredLevel; }
    /** Answered FOLLOWUP: MOVE_UP or STAY. */
    public String getDecision() { return decision; }
}
