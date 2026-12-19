package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.PartVideoDao;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.UserException;

/**
 * "Part produced" (owner, 2026-12-10): a short spinning 3D video (MP4) or a still picture (PNG / JPEG) of
 * the part a line makes, shown small over the layout picture on the roster page. Any line may have one
 * (main line or subline); a subline without its own shows its main line's. ADMIN uploads, replaces or
 * removes it on the line page; audited LINE_PART_VIDEO.
 */
public class PartVideoService {

    /** Largest file accepted (the owner's 5-second sample video is 2 MB). */
    public static final long MAX_BYTES = 20L * 1024 * 1024;

    public static final String MP4 = "video/mp4";

    /** What a line shows: whose file it is (the line itself or its main line), its type and version. */
    public static final class Media {
        private final long lineId;
        private final String contentType;
        private final long version;

        Media(long lineId, String contentType, Timestamp uploadedAt) {
            this.lineId = lineId;
            this.contentType = contentType;
            this.version = uploadedAt.getTime();
        }

        /** The line whose file this is (a subline without one: its main line). */
        public long getLineId() { return lineId; }
        public String getContentType() { return contentType; }
        public boolean isVideo() { return MP4.equals(contentType); }
        /** Upload time in milliseconds: goes in the address so a new file is fetched at once. */
        public long getVersion() { return version; }
        public java.time.LocalDateTime getUploadedAt() {
            return new Timestamp(version).toLocalDateTime();
        }
    }

    private final DataSource dataSource;
    private final PartVideoDao dao = new PartVideoDao();
    private final AuditDao auditDao;

    public PartVideoService(DataSource dataSource) {
        this(dataSource, new AuditDao());
    }

    public PartVideoService(DataSource dataSource, AuditDao auditDao) {
        this.dataSource = dataSource;
        this.auditDao = auditDao;
    }

    /** The line's own file, or null. */
    public Media own(long lineId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return own(conn, lineId);
        }
    }

    /** What the line shows: its own file, else (a subline) its main line's, else null. */
    public Media shown(long lineId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            Media own = own(conn, lineId);
            if (own != null) {
                return own;
            }
            Object[] line = dao.line(conn, lineId);
            return line == null || line[1] == null ? null : own(conn, (Long) line[1]);
        }
    }

    private Media own(Connection conn, long lineId) throws SQLException {
        Object[] info = dao.info(conn, lineId);
        return info == null ? null : new Media(lineId, (String) info[0], (Timestamp) info[1]);
    }

    /** Content type and bytes of the line's own file, or null. */
    public Object[] content(long lineId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return dao.content(conn, lineId);
        }
    }

    /** True when the file starts like an MP4 (an "ftyp" box right at the start). */
    static boolean isMp4(byte[] data) {
        return data != null && data.length > 12 && data[4] == 'f' && data[5] == 't' && data[6] == 'y' && data[7] == 'p';
    }

    /** video/mp4, image/png or image/jpeg, judged by the file's content; null for anything else. */
    static String typeOf(byte[] data) {
        if (isMp4(data)) {
            return MP4;
        }
        return LayoutService.typeOf(data);
    }

    /** Uploads (or replaces) the video or picture of a line. */
    public void upload(final long actorId, final long lineId, final byte[] data) throws SQLException {
        if (data == null || data.length == 0) {
            throw new UserException("partVideo.noFile");
        }
        if (data.length > MAX_BYTES) {
            throw new UserException("partVideo.tooBig", MAX_BYTES / (1024 * 1024));
        }
        final String type = typeOf(data);
        if (type == null) {
            throw new UserException("partVideo.notMp4");
        }
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                String name = lineName(conn, lineId);
                boolean replaced = dao.save(conn, lineId, type, data, actorId, Timestamp.from(AppClock.INSTANCE.instant()));
                auditDao.log(conn, actorId, null, "LINE_PART_VIDEO", "LINE", lineId, name + ": part "
                        + (MP4.equals(type) ? "video" : "picture") + " " + (replaced ? "replaced" : "added")
                        + " (" + type + ", " + data.length + " bytes)");
                return null;
            }
        });
    }

    /** Removes the line's own file. False if it had none. */
    public boolean remove(final long actorId, final long lineId) throws SQLException {
        return Tx.run(dataSource, new Tx.Work<Boolean>() {
            @Override
            public Boolean run(Connection conn) throws SQLException {
                String name = lineName(conn, lineId);
                if (!dao.delete(conn, lineId)) {
                    return false;
                }
                auditDao.log(conn, actorId, null, "LINE_PART_VIDEO", "LINE", lineId, name + ": part video removed");
                return true;
            }
        });
    }

    private String lineName(Connection conn, long lineId) throws SQLException {
        Object[] line = dao.line(conn, lineId);
        if (line == null) {
            throw new UserException("partVideo.noLine");
        }
        return (String) line[0];
    }
}
