package com.ajinusa.aspire.service;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import com.ajinusa.aspire.model.CertRow;
import com.ajinusa.aspire.model.CurrentUser;
import com.ajinusa.aspire.model.Page;
import com.ajinusa.aspire.model.PageRequest;

/**
 * The approvals list in batches, with filters and sorting (owner, 2026-12-03).
 * Works on the list {@link CertificationService#pendingFor} already cut down to what the
 * user may see (that rule lives in Java, not SQL), so the filters can never show more.
 *
 * Filters: text (worker name or ID, section, recorded by), line, level, and "what":
 * {@code mine} = the ones I can act on now (SV: approve, TL signature given; TL: sign),
 * {@code waitingTl} = waiting for the team leader's signature, {@code signed} = TL signed.
 * Sort keys: {@link #SORT_KEYS}; default = oldest first.
 */
public final class ApprovalList {

    public static final List<String> SORT_KEYS = Collections.unmodifiableList(
            Arrays.asList("assessed", "worker", "line", "section", "level", "by"));
    public static final String DEFAULT_SORT = "assessed";
    public static final List<String> STATES = Collections.unmodifiableList(
            Arrays.asList("mine", "waitingTl", "signed"));

    /** A line to filter by. */
    public static final class LineChoice {
        private final long lineId;
        private final String name;

        LineChoice(long lineId, String name) {
            this.lineId = lineId;
            this.name = name;
        }

        public long getLineId() { return lineId; }
        public String getName() { return name; }
    }

    private ApprovalList() {
    }

    /** True if this user can act on this row now (tick box on the approvals page). */
    public static boolean canAct(CurrentUser user, CertRow c) {
        return (user.isSv() && c.isCanApprove() && c.isTlSigned()) || (user.isTl() && c.isCanSignTl());
    }

    /** The lines in the list, by name (for the Line filter). */
    public static List<LineChoice> lines(List<CertRow> all) {
        Map<String, LineChoice> byName = new TreeMap<String, LineChoice>(String.CASE_INSENSITIVE_ORDER);
        for (CertRow c : all) {
            byName.put(c.getLineName() + "\u0000" + c.getLineId(), new LineChoice(c.getLineId(), c.getLineName()));
        }
        return new ArrayList<LineChoice>(byName.values());
    }

    /** The levels in the list (for the Level filter). */
    public static List<String> levels(List<CertRow> all) {
        List<String> out = new ArrayList<String>();
        for (CertRow c : all) {
            if (c.getLevelCode() != null && !out.contains(c.getLevelCode())) {
                out.add(c.getLevelCode());
            }
        }
        Collections.sort(out);
        return out;
    }

    /** Filters, sorts and cuts one batch. Unknown filter values are ignored. */
    public static Page<CertRow> page(CurrentUser user, List<CertRow> all, String text, Long lineId,
                                     String level, String state, PageRequest request) {
        String q = plain(text);
        List<CertRow> rows = new ArrayList<CertRow>();
        for (CertRow c : all) {
            if (!q.isEmpty() && !plain(c.getAssociateId() + " " + c.getEmployeeName() + " " + c.getFirstName()
                    + " " + c.getLastName() + " " + c.getSectionName() + " " + c.getAssessedByName()).contains(q)) {
                continue;
            }
            if (lineId != null && c.getLineId() != lineId) {
                continue;
            }
            if (level != null && !level.isEmpty() && !level.equals(c.getLevelCode())) {
                continue;
            }
            if ("mine".equals(state) && !canAct(user, c)
                    || "waitingTl".equals(state) && c.isTlSigned()
                    || "signed".equals(state) && !c.isTlSigned()) {
                continue;
            }
            rows.add(c);
        }
        Comparator<CertRow> order = comparator(request.getSort());
        if (!request.isAscending()) {
            order = order.reversed();
        }
        // Ties: oldest first, then by id, so the batches never overlap.
        order = order.thenComparingLong(ApprovalList::assessedKey).thenComparingLong(CertRow::getCertId);
        Collections.sort(rows, order);
        PageRequest within = request.within(rows.size());
        int from = Math.min(within.getOffset(), rows.size());
        int to = Math.min(from + within.getSize(), rows.size());
        return new Page<CertRow>(new ArrayList<CertRow>(rows.subList(from, to)), rows.size(), within);
    }

    private static Comparator<CertRow> comparator(String key) {
        switch (key == null ? DEFAULT_SORT : key) {
            case "worker": return Comparator.comparing((CertRow c) -> plain(c.getEmployeeName()));
            case "line": return Comparator.comparing((CertRow c) -> plain(c.getLineName()));
            case "section": return Comparator.comparing((CertRow c) -> plain(c.getSectionName()));
            case "level": return Comparator.comparing((CertRow c) -> c.getLevelCode() == null ? "" : c.getLevelCode());
            case "by": return Comparator.comparing((CertRow c) -> plain(c.getAssessedByName()));
            default: return Comparator.comparingLong(ApprovalList::assessedKey);
        }
    }

    private static long assessedKey(CertRow c) {
        return c.getAssessedAt() == null ? 0L : c.getAssessedAt().getTime();
    }

    /** Lower case, no accents, trimmed: "José" matches "jose". */
    static String plain(String s) {
        if (s == null) {
            return "";
        }
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).trim();
    }
}
