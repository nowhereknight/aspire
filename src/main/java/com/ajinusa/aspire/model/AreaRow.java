package com.ajinusa.aspire.model;

/** One area: a group of lines by physical location (owner, 2026-11-30). */
public final class AreaRow {

    private final long areaId;
    private final String name;
    private final boolean active;
    private final int lineCount;

    /** @param lineCount active lines placed in this area directly (sublines following them not counted) */
    public AreaRow(long areaId, String name, boolean active, int lineCount) {
        this.areaId = areaId;
        this.name = name;
        this.active = active;
        this.lineCount = lineCount;
    }

    public long getAreaId() { return areaId; }
    public String getName() { return name; }
    public boolean isActive() { return active; }
    public int getLineCount() { return lineCount; }
}
