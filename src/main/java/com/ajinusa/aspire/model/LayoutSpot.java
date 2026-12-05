package com.ajinusa.aspire.model;

/**
 * A box drawn on a layout picture (owner, 2026-12-01): over a station (line pictures) or
 * over a line (area pictures). Position and size are percentages of the picture, so the box
 * fits the picture at any screen size. The screen fills in the names (setters).
 */
public final class LayoutSpot {

    private final long spotId;
    private final Long stationId;
    private final Long lineId;
    private final double x;
    private final double y;
    private final double w;
    private final double h;

    // What the box is over, filled in for the screens.
    private StationRow station;
    private SectionRow section;
    private LineRow line;
    private long rosterLineId;

    public LayoutSpot(long spotId, Long stationId, Long lineId, double x, double y, double w, double h) {
        this.spotId = spotId;
        this.stationId = stationId;
        this.lineId = lineId;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
    }

    public long getSpotId() { return spotId; }
    /** The station under the box (line pictures), else null. */
    public Long getStationId() { return stationId; }
    /** The line under the box (area pictures), else null. */
    public Long getLineId() { return lineId; }
    public double getX() { return x; }
    public double getY() { return y; }
    public double getW() { return w; }
    public double getH() { return h; }

    public StationRow getStation() { return station; }
    public void setStation(StationRow station) { this.station = station; }
    public SectionRow getSection() { return section; }
    public void setSection(SectionRow section) { this.section = section; }
    public LineRow getLine() { return line; }
    public void setLine(LineRow line) { this.line = line; }
    /** Area picture: the main line whose roster this line is on. */
    public long getRosterLineId() { return rosterLineId; }
    public void setRosterLineId(long rosterLineId) { this.rosterLineId = rosterLineId; }

    private String points;

    /**
     * Polygon corners (owner, 2026-12-01: L-shaped lines), "x,y x,y ..." in percent of the
     * picture; null = a plain rectangle (x, y, w, h). For a polygon, x/y/w/h is its outer box.
     */
    public String getPoints() { return points; }
    public void setPoints(String points) { this.points = points; }
    public boolean isShape() { return points != null && !points.isEmpty(); }

    /**
     * The corners measured inside the outer box (0-100 across and down the box), for
     * drawing the shape in a box-sized SVG (viewBox 0 0 100 100).
     */
    public String getShapePoints() {
        if (!isShape()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String p : points.trim().split("\\s+")) {
            String[] xy = p.split(",");
            double px = (Double.parseDouble(xy[0]) - x) / w * 100;
            double py = (Double.parseDouble(xy[1]) - y) / h * 100;
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(String.format(java.util.Locale.ROOT, "%.2f,%.2f", px, py));
        }
        return sb.toString();
    }

    private boolean dim;

    /** Area picture: greyed out (a line of the other area sharing the picture, or not one of mine). */
    public boolean isDim() { return dim; }
    public void setDim(boolean dim) { this.dim = dim; }
}
