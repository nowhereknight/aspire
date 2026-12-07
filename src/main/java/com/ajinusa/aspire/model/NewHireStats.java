package com.ajinusa.aspire.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The numbers behind the graphs on the New hires report (owner, 2026-12-07), worked out from the
 * people on the report (same filters): follow-ups by status per milestone, the ratings written,
 * initial training, and hires per month.
 */
public class NewHireStats {

    /** Follow-up states in the order the bars and the legend show them (owner's picture, 2026-12-07). */
    public static final List<String> STATES = Arrays.asList("OVERDUE", "DUE", "UPCOMING", "DONE");

    /** One milestone's bar: how many follow-ups are in each state. */
    public static final class Milestone {
        private final int milestone;
        private final int[] counts = new int[STATES.size()];

        Milestone(int milestone) {
            this.milestone = milestone;
        }

        public int getMilestone() { return milestone; }
        public int getTotal() {
            int n = 0;
            for (int c : counts) {
                n += c;
            }
            return n;
        }
        /** The parts of the bar, in STATES order (zero parts left out). */
        public List<Part> getParts() {
            List<Part> out = new ArrayList<Part>();
            int total = getTotal();
            for (int i = 0; i < counts.length; i++) {
                if (counts[i] > 0) {
                    out.add(new Part(STATES.get(i), counts[i], total));
                }
            }
            return out;
        }
    }

    /** A labelled count with its share of a whole (percent of the bar / of the largest bar). */
    public static final class Part {
        private final String key;
        private final int count;
        private final double percent;

        Part(String key, int count, int whole) {
            this.key = key;
            this.count = count;
            this.percent = whole == 0 ? 0 : 100.0 * count / whole;
        }

        public String getKey() { return key; }
        public int getCount() { return count; }
        /** Width or height in percent (for CSS). */
        public String getPercent() { return String.format(java.util.Locale.ROOT, "%.2f", percent); }
        /** Whole percent, for labels. */
        public long getRounded() { return Math.round(percent); }
        /** Wide enough to print its number inside (bars) or above (columns): always true for columns. */
        public boolean isRoomy() { return percent >= 7; }
    }

    private int people;
    private int trained;
    private int overdue;
    private int done;
    private int followups;
    private final List<Milestone> milestones = new ArrayList<Milestone>();
    private final List<Part> ratings = new ArrayList<Part>();
    private final List<Part> months = new ArrayList<Part>();
    /** Hires per month for one shift (owner, 2026-12-07): key = shift code, "none" = no shift on record. */
    private final Map<String, List<Part>> monthsByShift = new java.util.LinkedHashMap<String, List<Part>>();

    public static NewHireStats of(List<NewHire> rows) {
        NewHireStats s = new NewHireStats();
        s.people = rows.size();
        for (int ms : HireFollowup.MILESTONES) {
            s.milestones.add(new Milestone(ms));
        }
        int[] ratingCounts = new int[HireFollowup.RATINGS.size()];
        Map<String, Integer> byMonth = new TreeMap<String, Integer>();
        Map<String, Map<String, Integer>> byShiftMonth = new TreeMap<String, Map<String, Integer>>();
        for (NewHire h : rows) {
            s.trained += h.getSessions() > 0 ? 1 : 0;
            if (h.getHireDate() != null) {
                String month = h.getHireDate().toString().substring(0, 7);
                byMonth.merge(month, 1, Integer::sum);
                String shift = h.getShiftCode() == null ? "none" : h.getShiftCode();
                byShiftMonth.computeIfAbsent(shift, k -> new TreeMap<String, Integer>()).merge(month, 1, Integer::sum);
            }
            for (HireFollowup f : h.getFollowups()) {
                int i = STATES.indexOf(f.getState());
                for (Milestone m : s.milestones) {
                    if (m.milestone == f.getMilestone() && i >= 0) {
                        m.counts[i]++;
                    }
                }
                s.followups++;
                s.overdue += f.isOverdue() ? 1 : 0;
                s.done += f.isDone() ? 1 : 0;
                for (HireFollowup.Part p : Arrays.asList(f.getSv(), f.getTl())) {
                    int r = p.isDone() ? HireFollowup.RATINGS.indexOf(p.getRating()) : -1;
                    if (r >= 0) {
                        ratingCounts[r]++;
                    }
                }
            }
        }
        int maxRating = 0;
        for (int c : ratingCounts) {
            maxRating = Math.max(maxRating, c);
        }
        for (int i = 0; i < ratingCounts.length; i++) {
            s.ratings.add(new Part(HireFollowup.RATINGS.get(i), ratingCounts[i], maxRating));
        }
        // Every month from the first hire to the last, empty months included; the same months for each
        // shift, so switching the shift keeps the axis.
        if (!byMonth.isEmpty()) {
            String first = ((TreeMap<String, Integer>) byMonth).firstKey();
            String last = ((TreeMap<String, Integer>) byMonth).lastKey();
            s.months.addAll(monthParts(byMonth, first, last));
            for (Map.Entry<String, Map<String, Integer>> e : byShiftMonth.entrySet()) {
                s.monthsByShift.put(e.getKey(), monthParts(e.getValue(), first, last));
            }
        }
        return s;
    }

    /** One column per month from first to last (yyyy-MM), heights relative to the largest of them. */
    private static List<Part> monthParts(Map<String, Integer> counts, String first, String last) {
        int max = 0;
        for (int c : counts.values()) {
            max = Math.max(max, c);
        }
        List<Part> out = new ArrayList<Part>();
        java.time.YearMonth m = java.time.YearMonth.parse(first);
        java.time.YearMonth end = java.time.YearMonth.parse(last);
        while (!m.isAfter(end)) {
            Integer c = counts.get(m.toString());
            out.add(new Part(m.toString(), c == null ? 0 : c, max));
            m = m.plusMonths(1);
        }
        return out;
    }

    public int getPeople() { return people; }
    public int getTrained() { return trained; }
    public long getTrainedPercent() { return people == 0 ? 0 : Math.round(100.0 * trained / people); }
    public int getOverdue() { return overdue; }
    public int getDone() { return done; }
    public int getFollowups() { return followups; }
    public List<Milestone> getMilestones() { return milestones; }
    public List<Part> getRatings() { return ratings; }
    public boolean isAnyRating() {
        for (Part p : ratings) {
            if (p.getCount() > 0) {
                return true;
            }
        }
        return false;
    }
    public List<Part> getMonths() { return months; }
    /** Hires per month by shift code ("none" = no shift); only shifts with hires on the report. */
    public Map<String, List<Part>> getMonthsByShift() { return monthsByShift; }
    /** First and last month shown (yyyy-MM-01), for "August–December 2026"; null when no hire date. */
    public String getFirstMonth() { return months.isEmpty() ? null : months.get(0).getKey() + "-01"; }
    public String getLastMonth() { return months.isEmpty() ? null : months.get(months.size() - 1).getKey() + "-01"; }
    /** The legend: every state with its total over all milestones (a state with 0 says so). */
    public List<Part> getLegend() {
        List<Part> out = new ArrayList<Part>();
        for (int i = 0; i < STATES.size(); i++) {
            int n = 0;
            for (Milestone m : milestones) {
                n += m.counts[i];
            }
            out.add(new Part(STATES.get(i), n, followups));
        }
        return out;
    }
    /** Overdue follow-ups as a whole percent of all follow-ups. */
    public long getOverduePercent() { return followups == 0 ? 0 : Math.round(100.0 * overdue / followups); }
}
