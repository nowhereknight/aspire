package com.ajinusa.aspire.model;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * One 30 / 60 / 90-day follow-up of a new hire (owner, 2026-12-05). Two parts written apart:
 * the supervisor's and that of a team leader who worked with the person recently; each part =
 * comment + rating + drawn signature.
 */
public class HireFollowup {

    public static final List<Integer> MILESTONES = Collections.unmodifiableList(Arrays.asList(30, 60, 90));
    public static final List<String> RATINGS =
            Collections.unmodifiableList(Arrays.asList("ON_TRACK", "NEEDS_SUPPORT", "CONCERN"));
    /** A follow-up can be written from this many days before its day. */
    public static final int OPEN_DAYS_BEFORE = 7;
    /** ...and is overdue this many days after it. */
    public static final int GRACE_DAYS = 7;

    /** UPCOMING (not open yet), DUE (open), OVERDUE, DONE (both parts written). */
    public static final String UPCOMING = "UPCOMING";
    public static final String DUE = "DUE";
    public static final String OVERDUE = "OVERDUE";
    public static final String DONE = "DONE";

    /** One writer's part. */
    public static final class Part {
        private Long byId;
        private String byName;
        private String comment;
        private String rating;
        private Long signatureId;
        private String at;

        public Long getById() { return byId; }
        public void setById(Long byId) { this.byId = byId; }
        public String getByName() { return byName; }
        public void setByName(String byName) { this.byName = byName; }
        public String getComment() { return comment; }
        public void setComment(String comment) { this.comment = comment; }
        public String getRating() { return rating; }
        public void setRating(String rating) { this.rating = rating; }
        public Long getSignatureId() { return signatureId; }
        public void setSignatureId(Long signatureId) { this.signatureId = signatureId; }
        public String getAt() { return at; }
        public void setAt(String at) { this.at = at; }
        public boolean isDone() { return byId != null; }
    }

    private final int milestone;
    private LocalDate dueDate;
    private final Part sv = new Part();
    private final Part tl = new Part();
    private String state = UPCOMING;
    private boolean canWriteSv;
    private boolean canWriteTl;

    public HireFollowup(int milestone) {
        this.milestone = milestone;
    }

    /** Works out the state for today. */
    public void markState(LocalDate today) {
        if (sv.isDone() && tl.isDone()) {
            state = DONE;
        } else if (dueDate == null || today.isBefore(dueDate.minusDays(OPEN_DAYS_BEFORE))) {
            state = UPCOMING;
        } else if (!today.isAfter(dueDate.plusDays(GRACE_DAYS))) {
            state = DUE;
        } else {
            state = OVERDUE;
        }
    }

    public int getMilestone() { return milestone; }
    public LocalDate getDueDate() { return dueDate; }
    public void setDueDate(LocalDate dueDate) { this.dueDate = dueDate; }
    public String getDueDateText() { return dueDate == null ? "" : dueDate.toString(); }
    public Part getSv() { return sv; }
    public Part getTl() { return tl; }
    public String getState() { return state; }
    public boolean isDone() { return DONE.equals(state); }
    public boolean isOpen() { return !UPCOMING.equals(state); }
    public boolean isOverdue() { return OVERDUE.equals(state); }
    /** Parts written (0, 1 or 2). */
    public int getPartsDone() { return (sv.isDone() ? 1 : 0) + (tl.isDone() ? 1 : 0); }
    /** The worse of the two ratings written (CONCERN > NEEDS_SUPPORT > ON_TRACK), null = none. */
    public String getWorstRating() {
        int a = sv.getRating() == null ? -1 : RATINGS.indexOf(sv.getRating());
        int b = tl.getRating() == null ? -1 : RATINGS.indexOf(tl.getRating());
        int w = Math.max(a, b);
        return w < 0 ? null : RATINGS.get(w);
    }
    public boolean isCanWriteSv() { return canWriteSv; }
    public void setCanWriteSv(boolean canWriteSv) { this.canWriteSv = canWriteSv; }
    public boolean isCanWriteTl() { return canWriteTl; }
    public void setCanWriteTl(boolean canWriteTl) { this.canWriteTl = canWriteTl; }
}
