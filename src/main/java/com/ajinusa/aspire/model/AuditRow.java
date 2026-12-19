package com.ajinusa.aspire.model;

import java.time.LocalDateTime;

/** One line of the audit log as shown on the Audit log screen (read only). */
public final class AuditRow {

    private final long id;
    private final LocalDateTime loggedAt;
    private final String actorAssociateId; // null = nobody signed in (ASPIRE itself or a failed sign-in)
    private final String actorName;
    private final String typedId;          // ID typed at sign-in, sign-in actions only
    private final String action;
    private final String entity;
    private final Long entityId;
    private final String details;

    public AuditRow(long id, LocalDateTime loggedAt, String actorAssociateId, String actorName, String typedId,
                    String action, String entity, Long entityId, String details) {
        this.id = id;
        this.loggedAt = loggedAt;
        this.actorAssociateId = actorAssociateId;
        this.actorName = actorName;
        this.typedId = typedId;
        this.action = action;
        this.entity = entity;
        this.entityId = entityId;
        this.details = details;
    }

    public long getId() { return id; }
    public LocalDateTime getLoggedAt() { return loggedAt; }
    /** yyyy-MM-dd, as every date on screen. */
    public String getDateText() { return loggedAt.toLocalDate().toString(); }
    /** HH:mm (24-hour; the page shows it as AM/PM). */
    public String getTimeText() { return String.format("%02d:%02d", loggedAt.getHour(), loggedAt.getMinute()); }
    public String getActorAssociateId() { return actorAssociateId; }
    public String getActorName() { return actorName; }
    public boolean isHasActor() { return actorAssociateId != null; }
    public String getTypedId() { return typedId; }
    public String getAction() { return action; }
    public String getEntity() { return entity; }
    public Long getEntityId() { return entityId; }
    public String getDetails() { return details; }
}
