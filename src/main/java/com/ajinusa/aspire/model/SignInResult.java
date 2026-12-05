package com.ajinusa.aspire.model;

/** Outcome of a sign-in attempt. */
public final class SignInResult {

    public enum Outcome {
        /** Signed in. */
        OK,
        /** Wrong ID or password, or not allowed to sign in: ONE generic message for all. */
        FAILED,
        /** Right ID and password, but the employee is not ACTIVE (signin.noAccess). */
        INACTIVE,
        /** Too many failures for this ID recently; must wait (signin.cooldown). */
        COOLDOWN
    }

    private final Outcome outcome;
    private final Long employeeId;
    private final int waitMinutes;

    private SignInResult(Outcome outcome, Long employeeId, int waitMinutes) {
        this.outcome = outcome;
        this.employeeId = employeeId;
        this.waitMinutes = waitMinutes;
    }

    public static SignInResult ok(long employeeId) { return new SignInResult(Outcome.OK, employeeId, 0); }
    public static SignInResult failed() { return new SignInResult(Outcome.FAILED, null, 0); }
    public static SignInResult inactive() { return new SignInResult(Outcome.INACTIVE, null, 0); }
    public static SignInResult cooldown(int waitMinutes) {
        return new SignInResult(Outcome.COOLDOWN, null, waitMinutes);
    }

    public Outcome getOutcome() { return outcome; }

    /** Set only when OK. */
    public Long getEmployeeId() { return employeeId; }

    /** Minutes left to wait (rounded up), only for COOLDOWN. */
    public int getWaitMinutes() { return waitMinutes; }
}
