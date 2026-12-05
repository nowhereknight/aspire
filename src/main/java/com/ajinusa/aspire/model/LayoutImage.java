package com.ajinusa.aspire.model;

/**
 * A layout picture (owner, 2026-12-01): one per line (where its stations are) or one per
 * area (lineId null: the building, where each line is). The image bytes are only read
 * when the picture itself is sent to the browser.
 */
public final class LayoutImage {

    private final long imageId;
    private final Long lineId;
    private final String contentType;
    private final int width;
    private final int height;
    private final long version;

    public LayoutImage(long imageId, Long lineId, String contentType, int width, int height, long version) {
        this.imageId = imageId;
        this.lineId = lineId;
        this.contentType = contentType;
        this.width = width;
        this.height = height;
        this.version = version;
    }

    public long getImageId() { return imageId; }
    /** The line it belongs to; null = an area's picture. */
    public Long getLineId() { return lineId; }
    public String getContentType() { return contentType; }
    public int getWidth() { return width; }
    public int getHeight() { return height; }
    /** Changes when a new picture is uploaded (so browsers fetch the new one). */
    public long getVersion() { return version; }
}
