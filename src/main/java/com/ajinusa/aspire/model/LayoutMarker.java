package com.ajinusa.aspire.model;

/**
 * A symbol on a line picture (owner, 2026-12-02; for information only): an autoloader,
 * where pallets enter and leave the line (the same place). Drawn as a rectangle with an IN
 * arrow and an OUT arrow inside; direction (R, L, U, D) = the way the IN arrow points, OUT
 * points the opposite way. x / y = left / top edge, w / h = size, in percent of the picture.
 */
public class LayoutMarker {

    /** The only kind so far. */
    public static final String AUTOLOADER = "AUTOLOADER";

    private final long markerId;
    private final String kind;
    private final String direction;
    private final double x;
    private final double y;
    private final double w;
    private final double h;

    public LayoutMarker(long markerId, String kind, String direction, double x, double y, double w, double h) {
        this.markerId = markerId;
        this.kind = kind;
        this.direction = direction;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
    }

    public long getMarkerId() { return markerId; }
    public String getKind() { return kind; }
    /** R, L, U or D: the way the IN arrow points (OUT points the opposite way). */
    public String getDirection() { return direction; }
    public double getX() { return x; }
    public double getY() { return y; }
    public double getW() { return w; }
    public double getH() { return h; }
}
