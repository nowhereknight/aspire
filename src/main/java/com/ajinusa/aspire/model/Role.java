package com.ajinusa.aspire.model;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The roles in employee.role_code (see CLAUDE.md "Roles and permissions"). */
public final class Role {

    public static final String OPERATOR = "OPERATOR";
    public static final String TL = "TL";
    public static final String SV = "SV";
    public static final String QUALITY = "QUALITY";
    public static final String ADMIN = "ADMIN";
    /** HR (owner, 2026-12-05): uploads the attendance CSV, sees and cancels every warning. */
    public static final String HR = "HR";
    /** Training Manager (owner, 2026-12-05): training types and their certificates. */
    public static final String TRAINING = "TRAINING";

    /** All roles, in the order the user screen lists them. */
    public static final List<String> ALL =
            Collections.unmodifiableList(Arrays.asList(OPERATOR, TL, SV, QUALITY, TRAINING, HR, ADMIN));

    private Role() {
    }

    public static boolean isValid(String role) {
        return ALL.contains(role);
    }

    /** Roles that may sign in (operators never do). */
    public static boolean canSignIn(String role) {
        return role != null && !OPERATOR.equals(role) && ALL.contains(role);
    }

    /**
     * Roles that are given lines directly (leader_line): TL only.
     * An SV's lines come from the TLs who report to them.
     */
    public static boolean leadsLines(String role) {
        return TL.equals(role);
    }

    /** Roles whose permissions are limited to a line scope (TL and SV). */
    public static boolean isLineScoped(String role) {
        return TL.equals(role) || SV.equals(role);
    }
}
