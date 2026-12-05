package com.ajinusa.aspire.model;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/**
 * One batch of a long list plus what the page needs to show the pager
 * (WEB-INF/jspf/pager.jspf) and the sortable headings (WEB-INF/tags/sort-th.tag):
 * "Showing 21-40 of 132", Previous / page numbers / Next, 10 / 20 / 50 per page.
 *
 * Links keep the page's filters (e.g. status=OPEN), given as an already
 * encoded query string with {@link #withFilters}.
 */
public final class Page<T> {

    private final List<T> rows;
    private final long total;
    private final PageRequest request;
    private String filters = "";

    public Page(List<T> rows, long total, PageRequest request) {
        this.rows = rows;
        this.total = total;
        this.request = request;
    }

    /** Filters to keep in every link, e.g. {@code Page.query("status", "OPEN")}. Returns this page. */
    public Page<T> withFilters(String encodedQuery) {
        this.filters = encodedQuery == null ? "" : encodedQuery;
        return this;
    }

    /** "name=value&name=value" (URL-encoded); pairs with an empty value are left out. */
    public static String query(String... namesAndValues) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i + 1 < namesAndValues.length; i += 2) {
            String value = namesAndValues[i + 1];
            if (value == null || value.trim().isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(encode(namesAndValues[i])).append('=').append(encode(value));
        }
        return sb.toString();
    }

    private static String encode(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e); // UTF-8 always exists
        }
    }

    // ---------- the rows ----------

    public List<T> getRows() {
        return rows;
    }

    public long getTotal() {
        return total;
    }

    // ---------- where we are ----------

    public int getPage() {
        return request.getPage();
    }

    public int getSize() {
        return request.getSize();
    }

    public String getSort() {
        return request.getSort();
    }

    public boolean isAscending() {
        return request.isAscending();
    }

    /** Number of the first row shown (1-based), 0 when there are none. */
    public long getFrom() {
        return rows.isEmpty() ? 0 : request.getOffset() + 1L;
    }

    /** Number of the last row shown. */
    public long getTo() {
        return request.getOffset() + (long) rows.size();
    }

    public int getPageCount() {
        return (int) Math.max(1, (total + request.getSize() - 1) / request.getSize());
    }

    public boolean isHasPrevious() {
        return getPage() > 1;
    }

    public boolean isHasNext() {
        return getPage() < getPageCount();
    }

    /**
     * Page numbers to show: the first, the last, and two on each side of the
     * current one. 0 marks a gap ("...").  E.g. on page 7 of 20: 1 0 5 6 7 8 9 0 20.
     */
    public List<Integer> getPageLinks() {
        int count = getPageCount();
        int current = getPage();
        List<Integer> links = new ArrayList<>();
        int previous = 0;
        for (int n = 1; n <= count; n++) {
            if (n == 1 || n == count || Math.abs(n - current) <= 2) {
                if (previous != 0 && n - previous > 1) {
                    links.add(0);
                }
                links.add(n);
                previous = n;
            }
        }
        return links;
    }

    public List<Integer> getSizes() {
        return PageRequest.SIZES;
    }

    // ---------- links (relative: "?..." on the same address) ----------

    /** Another page, same size and sort. */
    public String url(int page) {
        return link(page, getSize(), getSort(), isAscending());
    }

    /** Another batch size; back to page 1. */
    public String sizeUrl(int size) {
        return link(1, size, getSort(), isAscending());
    }

    /** Sort by a column: ascending first, the other way if it is already sorted ascending. Page 1. */
    public String sortUrl(String key) {
        boolean asc = !(key.equals(getSort()) && isAscending());
        return link(1, getSize(), key, asc);
    }

    private String link(int page, int size, String sort, boolean asc) {
        StringBuilder sb = new StringBuilder("?");
        if (!filters.isEmpty()) {
            sb.append(filters).append('&');
        }
        sb.append("sort=").append(encode(sort))
                .append("&dir=").append(asc ? "asc" : "desc")
                .append("&size=").append(size)
                .append("&page=").append(page);
        return sb.toString();
    }
}
