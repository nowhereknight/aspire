package com.ajinusa.aspire.model;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * Which batch ("page") of a long list to show: page number, rows per page
 * (10, 20 or 50) and the column to sort by. Built from the URL with
 * {@link #parse}, which ignores anything it does not recognise, so a changed
 * URL can never reach the SQL: the sort key must be one of the list's own keys.
 */
public final class PageRequest {

    /** The batch sizes people can choose on screen. */
    public static final List<Integer> SIZES = Collections.unmodifiableList(Arrays.asList(10, 20, 50));
    public static final int DEFAULT_SIZE = 20;

    private final int page;
    private final int size;
    private final String sort;
    private final boolean ascending;

    public PageRequest(int page, int size, String sort, boolean ascending) {
        if (page < 1 || size < 1) {
            throw new IllegalArgumentException("page and size must be at least 1");
        }
        this.page = page;
        this.size = size;
        this.sort = sort;
        this.ascending = ascending;
    }

    /**
     * Reads ?page=&size=&sort=&dir= values.
     *
     * @param sortKeys         the columns this list can be sorted by
     * @param defaultSort      sort column when none (or an unknown one) is given
     * @param defaultAscending direction for the default column when none is given
     */
    public static PageRequest parse(String page, String size, String sort, String dir,
                                    Collection<String> sortKeys, String defaultSort, boolean defaultAscending) {
        int s = toInt(size, DEFAULT_SIZE);
        if (!SIZES.contains(s)) {
            s = DEFAULT_SIZE;
        }
        int p = Math.max(1, toInt(page, 1));
        String key = sort != null && sortKeys.contains(sort) ? sort : defaultSort;
        boolean asc;
        if ("asc".equals(dir)) {
            asc = true;
        } else if ("desc".equals(dir)) {
            asc = false;
        } else {
            asc = key.equals(defaultSort) ? defaultAscending : true;
        }
        return new PageRequest(p, s, key, asc);
    }

    private static int toInt(String value, int fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return fallback; // also too-big numbers
        }
    }

    /** The same request, moved back to the last page if `total` rows do not reach this page. */
    public PageRequest within(long total) {
        long last = Math.max(1, (total + size - 1) / size);
        return page <= last ? this : new PageRequest((int) last, size, sort, ascending);
    }

    /** Rows to skip before this page. */
    public int getOffset() {
        return (page - 1) * size;
    }

    public int getPage() {
        return page;
    }

    public int getSize() {
        return size;
    }

    public String getSort() {
        return sort;
    }

    public boolean isAscending() {
        return ascending;
    }
}
