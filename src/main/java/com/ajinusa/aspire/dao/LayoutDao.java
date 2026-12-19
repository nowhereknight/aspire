package com.ajinusa.aspire.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

import com.ajinusa.aspire.model.LayoutImage;
import com.ajinusa.aspire.model.LayoutSpot;

/** SQL for layout pictures (one per line, one plant map) and the boxes drawn on them. */
public class LayoutDao {

    private static final String IMAGE_SELECT =
            "SELECT image_id, line_id, content_type, width_px, height_px, uploaded_at FROM layout_image ";

    /** The picture of a line (lineId) or of an area (areaId; lineId null); null if none. */
    public LayoutImage find(Connection conn, Long lineId, Long areaId) throws SQLException {
        String sql = IMAGE_SELECT + (lineId != null ? "WHERE line_id = ?" : "WHERE area_id = ?");
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, lineId != null ? lineId : areaId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? toImage(rs) : null;
            }
        }
    }

    /** Areas that have their own picture. */
    public java.util.Set<Long> areasWithPicture(Connection conn) throws SQLException {
        java.util.Set<Long> out = new java.util.HashSet<Long>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT area_id FROM layout_image WHERE area_id IS NOT NULL");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(rs.getLong(1));
            }
        }
        return out;
    }

    /** area_id -> the area whose picture it uses (only areas that use another's). */
    public java.util.Map<Long, Long> layoutFrom(Connection conn) throws SQLException {
        java.util.Map<Long, Long> out = new java.util.HashMap<Long, Long>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT area_id, layout_from_area_id FROM area WHERE layout_from_area_id IS NOT NULL");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.put(rs.getLong(1), rs.getLong(2));
            }
        }
        return out;
    }

    /** Makes an area use another area's picture (fromAreaId), or its own (null). */
    public void setLayoutFrom(Connection conn, long areaId, Long fromAreaId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE area SET layout_from_area_id = ? WHERE area_id = ?")) {
            setId(ps, 1, fromAreaId);
            ps.setLong(2, areaId);
            ps.executeUpdate();
        }
    }

    /** line_id -> the line whose picture it uses (only lines that use another's). */
    public java.util.Map<Long, Long> lineLayoutFrom(Connection conn) throws SQLException {
        java.util.Map<Long, Long> out = new java.util.HashMap<Long, Long>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT line_id, layout_from_line_id FROM line WHERE layout_from_line_id IS NOT NULL");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.put(rs.getLong(1), rs.getLong(2));
            }
        }
        return out;
    }

    /** Makes a line use another line's picture (fromLineId), or its own (null). */
    public void setLineLayoutFrom(Connection conn, long lineId, Long fromLineId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE line SET layout_from_line_id = ? WHERE line_id = ?")) {
            setId(ps, 1, fromLineId);
            ps.setLong(2, lineId);
            ps.executeUpdate();
        }
    }

    public LayoutImage findById(Connection conn, long imageId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(IMAGE_SELECT + "WHERE image_id = ?")) {
            ps.setLong(1, imageId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? toImage(rs) : null;
            }
        }
    }

    /** Lines that have a layout picture (structure list "Layout" column). */
    public java.util.Set<Long> linesWithPicture(Connection conn) throws SQLException {
        java.util.Set<Long> out = new java.util.HashSet<Long>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT line_id FROM layout_image WHERE line_id IS NOT NULL");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(rs.getLong(1));
            }
        }
        return out;
    }

    /** The picture's bytes (null if it does not exist). */
    public byte[] bytes(Connection conn, long imageId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT image_data FROM layout_image WHERE image_id = ?")) {
            ps.setLong(1, imageId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getBytes(1) : null;
            }
        }
    }

    /** Stores a new picture for the line (or the area), or replaces the old one (its boxes stay). */
    public long save(Connection conn, Long lineId, Long areaId, String contentType, byte[] data, int width, int height,
                     long by, Timestamp at) throws SQLException {
        LayoutImage old = find(conn, lineId, areaId);
        if (old != null) {
            try (PreparedStatement ps = conn.prepareStatement("UPDATE layout_image SET content_type = ?, "
                    + "image_data = ?, width_px = ?, height_px = ?, uploaded_by = ?, uploaded_at = ? WHERE image_id = ?")) {
                ps.setString(1, contentType);
                ps.setBytes(2, data);
                ps.setInt(3, width);
                ps.setInt(4, height);
                ps.setLong(5, by);
                ps.setTimestamp(6, at);
                ps.setLong(7, old.getImageId());
                ps.executeUpdate();
            }
            return old.getImageId();
        }
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO layout_image (line_id, area_id, content_type, "
                + "image_data, width_px, height_px, uploaded_by, uploaded_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            setId(ps, 1, lineId);
            setId(ps, 2, lineId != null ? null : areaId);
            ps.setString(3, contentType);
            ps.setBytes(4, data);
            ps.setInt(5, width);
            ps.setInt(6, height);
            ps.setLong(7, by);
            ps.setTimestamp(8, at);
            ps.executeUpdate();
            return Ids.generated(ps);
        }
    }

    /** The autoloader symbols on a picture. */
    public List<com.ajinusa.aspire.model.LayoutMarker> markers(Connection conn, long imageId) throws SQLException {
        List<com.ajinusa.aspire.model.LayoutMarker> out = new ArrayList<com.ajinusa.aspire.model.LayoutMarker>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT marker_id, kind, direction, x_pct, y_pct, "
                + "w_pct, h_pct FROM layout_marker WHERE image_id = ? ORDER BY marker_id")) {
            ps.setLong(1, imageId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new com.ajinusa.aspire.model.LayoutMarker(rs.getLong(1), rs.getString(2),
                            rs.getString(3).trim(), rs.getDouble(4), rs.getDouble(5), rs.getDouble(6),
                            rs.getDouble(7)));
                }
            }
        }
        return out;
    }

    /** Adds an autoloader symbol (a rectangle: left, top, width, height in %); returns its id. */
    public long insertMarker(Connection conn, long imageId, String kind, String direction, double x, double y,
                             double w, double h) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO layout_marker (image_id, kind, direction, "
                + "x_pct, y_pct, w_pct, h_pct) VALUES (?, ?, ?, ?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, imageId);
            ps.setString(2, kind);
            ps.setString(3, direction);
            ps.setDouble(4, x);
            ps.setDouble(5, y);
            ps.setDouble(6, w);
            ps.setDouble(7, h);
            ps.executeUpdate();
            return Ids.generated(ps);
        }
    }

    /** Removes one symbol from a picture. Returns rows removed. */
    public int deleteMarker(Connection conn, long imageId, long markerId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM layout_marker WHERE image_id = ? AND marker_id = ?")) {
            ps.setLong(1, imageId);
            ps.setLong(2, markerId);
            return ps.executeUpdate();
        }
    }

    /** Removes a picture, its boxes and its symbols. */
    public void delete(Connection conn, long imageId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM layout_marker WHERE image_id = ?")) {
            ps.setLong(1, imageId);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM layout_spot WHERE image_id = ?")) {
            ps.setLong(1, imageId);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM layout_image WHERE image_id = ?")) {
            ps.setLong(1, imageId);
            ps.executeUpdate();
        }
    }

    /** The boxes of a picture. */
    public List<LayoutSpot> spots(Connection conn, long imageId) throws SQLException {
        List<LayoutSpot> out = new ArrayList<LayoutSpot>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT spot_id, station_id, line_id, x_pct, y_pct, "
                + "w_pct, h_pct, points FROM layout_spot WHERE image_id = ? ORDER BY spot_id")) {
            ps.setLong(1, imageId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long st = rs.getLong(2);
                    Long stationId = rs.wasNull() ? null : st;
                    long ln = rs.getLong(3);
                    Long lineId = rs.wasNull() ? null : ln;
                    LayoutSpot s = new LayoutSpot(rs.getLong(1), stationId, lineId, rs.getDouble(4), rs.getDouble(5),
                            rs.getDouble(6), rs.getDouble(7));
                    s.setPoints(rs.getString(8));
                    out.add(s);
                }
            }
        }
        return out;
    }

    /**
     * Puts the box of one station (or line) on a picture, replacing its earlier box.
     * points = polygon corners ("x,y x,y ..."), null = rectangle.
     */
    public void saveSpot(Connection conn, long imageId, Long stationId, Long lineId, double x, double y, double w,
                         double h, String points) throws SQLException {
        deleteSpot(conn, imageId, stationId, lineId);
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO layout_spot (image_id, station_id, line_id, "
                + "x_pct, y_pct, w_pct, h_pct, points) VALUES (?, ?, ?, ?, ?, ?, ?, ?)")) {
            ps.setString(8, points);
            ps.setLong(1, imageId);
            setId(ps, 2, stationId);
            setId(ps, 3, lineId);
            ps.setDouble(4, x);
            ps.setDouble(5, y);
            ps.setDouble(6, w);
            ps.setDouble(7, h);
            ps.executeUpdate();
        }
    }

    /** Removes the box of one station (or line) from a picture. Returns rows removed. */
    public int deleteSpot(Connection conn, long imageId, Long stationId, Long lineId) throws SQLException {
        String sql = stationId != null ? "DELETE FROM layout_spot WHERE image_id = ? AND station_id = ?"
                : "DELETE FROM layout_spot WHERE image_id = ? AND line_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, imageId);
            ps.setLong(2, stationId != null ? stationId : lineId);
            return ps.executeUpdate();
        }
    }

    private static void setId(PreparedStatement ps, int i, Long id) throws SQLException {
        if (id == null) {
            ps.setNull(i, java.sql.Types.NUMERIC);
        } else {
            ps.setLong(i, id);
        }
    }

    private static LayoutImage toImage(ResultSet rs) throws SQLException {
        long line = rs.getLong(2);
        Long lineId = rs.wasNull() ? null : line;
        Timestamp at = rs.getTimestamp(6);
        return new LayoutImage(rs.getLong(1), lineId, rs.getString(3), rs.getInt(4), rs.getInt(5),
                at == null ? 0 : at.getTime());
    }
}
