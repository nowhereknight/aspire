package com.ajinusa.aspire.model;

import java.util.Collections;
import java.util.List;

/**
 * One line (or subline) for the plant structure screens.
 *
 * Model and Part type are set on main lines only (import or ADMIN). A line has
 * its OWN values and SHOWN values, worked out in the tree: a subline always
 * shows its main line's model and part type.
 */
public final class LineRow {

    private final long lineId;
    private final String lineCode;
    private final String name;
    private final Long parentLineId;
    private final String parentName;
    private final boolean active;
    private final int sectionCount;
    private final String partType;
    private final List<String> models;
    // Set when the line is placed in the tree (StructureService):
    private final int depth;
    private final String shownPartType;
    private final List<String> shownModels;
    private final boolean context;

    public LineRow(long lineId, String lineCode, String name, Long parentLineId, String parentName,
                   boolean active, int sectionCount, String partType, List<String> models) {
        this(lineId, lineCode, name, parentLineId, parentName, active, sectionCount, partType, models,
                0, partType, models, false);
    }

    private LineRow(long lineId, String lineCode, String name, Long parentLineId, String parentName,
                    boolean active, int sectionCount, String partType, List<String> models,
                    int depth, String shownPartType, List<String> shownModels, boolean context) {
        this.lineId = lineId;
        this.lineCode = lineCode;
        this.name = name;
        this.parentLineId = parentLineId;
        this.parentName = parentName;
        this.active = active;
        this.sectionCount = sectionCount;
        this.partType = partType;
        this.models = models == null ? Collections.<String>emptyList() : Collections.unmodifiableList(models);
        this.depth = depth;
        this.shownPartType = shownPartType;
        this.shownModels = shownModels == null ? Collections.<String>emptyList()
                : Collections.unmodifiableList(shownModels);
        this.context = context;
    }

    /** Same line placed in the tree, with the values it shows (own or inherited). */
    public LineRow placed(int newDepth, String newShownPartType, List<String> newShownModels) {
        return new LineRow(lineId, lineCode, name, parentLineId, parentName, active, sectionCount, partType,
                models, newDepth, newShownPartType, newShownModels, context);
    }

    /** Same line, marked as shown only because a subline under it matches the filter. */
    public LineRow asContext() {
        return new LineRow(lineId, lineCode, name, parentLineId, parentName, active, sectionCount, partType,
                models, depth, shownPartType, shownModels, true);
    }

    public long getLineId() { return lineId; }
    public String getLineCode() { return lineCode; }
    public String getName() { return name; }
    public Long getParentLineId() { return parentLineId; }
    public String getParentName() { return parentName; }
    public boolean isActive() { return active; }
    public int getSectionCount() { return sectionCount; }

    /** This line's own part type (null for sublines and for main lines not set yet). */
    public String getPartType() { return partType; }

    /** This line's own models (empty = uses the parent line's). */
    public List<String> getModels() { return models; }

    /** Own models joined with " / " ("" if none), for forms and lists. */
    public String getModelsText() { return String.join(" / ", models); }

    /** 0 = main line, 1 = subline, 2 = subline of a subline ... (for indenting). */
    public int getDepth() { return depth; }

    /** Part type shown: the main line's. */
    public String getShownPartType() { return shownPartType; }

    /** Models shown: own, else inherited from the parent line. */
    public List<String> getShownModels() { return shownModels; }

    public String getShownModelsText() { return String.join(" / ", shownModels); }

    /** True if the models shown come from a parent line. */
    public boolean isModelsInherited() { return models.isEmpty() && !shownModels.isEmpty(); }

    /** True if shown only because a subline under it matches the filter. */
    public boolean isContext() { return context; }
}
