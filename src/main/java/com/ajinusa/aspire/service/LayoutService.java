package com.ajinusa.aspire.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.sql.DataSource;

import com.ajinusa.aspire.dao.AreaDao;
import com.ajinusa.aspire.dao.AuditDao;
import com.ajinusa.aspire.dao.LayoutDao;
import com.ajinusa.aspire.dao.LeaderDao;
import com.ajinusa.aspire.dao.StructureDao;
import com.ajinusa.aspire.model.AreaRow;
import com.ajinusa.aspire.model.LayoutImage;
import com.ajinusa.aspire.model.LayoutSpot;
import com.ajinusa.aspire.model.LineLeaders;
import com.ajinusa.aspire.model.LineRow;
import com.ajinusa.aspire.model.SectionRow;
import com.ajinusa.aspire.model.StationRow;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.UserException;

/**
 * Layout pictures (owner, 2026-12-01).
 *
 * <ul>
 * <li>Each line (or subline) can have ONE picture of how its stations are laid out;
 *     ADMIN drags a box over each station on it.</li>
 * <li>Each area can have ONE picture of its building; ADMIN drags a box over each line on
 *     it. Areas in the same building share one picture: the other area is set to "same
 *     picture as" the first (area.layout_from_area_id), and the lines of both are marked on
 *     that one picture. (Area pictures replaced the single plant map.)</li>
 * </ul>
 *
 * Screens then highlight a section's stations when its name is pointed at or tapped,
 * show a card per station (details + who is on it now), and on area pictures light up
 * the area's lines (or "my lines" on the home page) and grey out the others. Pictures are
 * PNG or JPEG, at most 5 MB; the file itself is checked (not what the browser says it is).
 * Box positions are stored as percentages of the picture. Every change is audited.
 */
public class LayoutService {

    /** Largest picture accepted. */
    public static final int MAX_BYTES = 5 * 1024 * 1024;
    /** Largest width or height accepted (pixels). */
    public static final int MAX_SIDE = 10000;
    /** Smallest box side (percent of the picture), so a stray tap does not make a dot. */
    public static final double MIN_BOX = 0.5;

    private final DataSource dataSource;
    private final LayoutDao dao = new LayoutDao();
    private final StructureDao structureDao = new StructureDao();
    private final AreaDao areaDao = new AreaDao();
    private final AuditDao auditDao;

    public LayoutService(DataSource dataSource) {
        this(dataSource, new AuditDao());
    }

    public LayoutService(DataSource dataSource, AuditDao auditDao) {
        this.dataSource = dataSource;
        this.auditDao = auditDao;
    }

    // ------------------------------------------------------------ what screens show

    /** A picture with its boxes, and what can be marked on it (editor). */
    public static final class Layout {
        private final LineRow line;
        private final AreaRow area;
        private final LayoutImage image;
        private final List<LayoutSpot> spots;
        private final List<SectionRow> sections = new ArrayList<SectionRow>();
        private final Map<Long, List<StationRow>> stations = new LinkedHashMap<Long, List<StationRow>>();
        private final Map<Long, LayoutSpot> spotOf = new HashMap<Long, LayoutSpot>();
        private final List<LineRow> lines = new ArrayList<LineRow>();
        private AreaRow sharedFrom;
        private final List<AreaRow> sharedWith = new ArrayList<AreaRow>();
        private LineRow sharedFromLine;
        private final List<LineRow> sharedWithLines = new ArrayList<LineRow>();
        private final List<SectionRow> legendSections = new ArrayList<SectionRow>();
        private final Map<Long, String> lineNames = new HashMap<Long, String>();
        private final List<com.ajinusa.aspire.model.LayoutMarker> markers =
                new ArrayList<com.ajinusa.aspire.model.LayoutMarker>();

        Layout(LineRow line, AreaRow area, LayoutImage image, List<LayoutSpot> spots) {
            this.line = line;
            this.area = area;
            this.image = image;
            this.spots = spots;
            for (LayoutSpot s : spots) {
                spotOf.put(s.getStationId() != null ? s.getStationId() : s.getLineId(), s);
            }
        }

        /** The line of a line picture; null for an area picture. */
        public LineRow getLine() { return line; }
        /** The area of an area picture; null for a line picture. */
        public AreaRow getArea() { return area; }
        /** The picture (for an area that shares, the other area's); null when none yet. */
        public LayoutImage getImage() { return image; }
        public List<LayoutSpot> getSpots() { return spots; }
        /** Line picture: the line's sections (active ones), for the editor and the legend. */
        public List<SectionRow> getSections() { return sections; }
        /** Line picture: section_id -> its active stations. */
        public Map<Long, List<StationRow>> getStations() { return stations; }
        /** station_id (line picture) or line_id (area picture) -> its box, absent = not marked yet. */
        public Map<Long, LayoutSpot> getSpotOf() { return spotOf; }
        /** Area picture: the active lines that can be marked (lines of every area using the picture). */
        public List<LineRow> getLines() { return lines; }
        /** Area picture: the area whose picture this area uses; null = its own. */
        public AreaRow getSharedFrom() { return sharedFrom; }
        /** Area picture: other areas that use this area's picture. */
        public List<AreaRow> getSharedWith() { return sharedWith; }
        /** Line picture: the line whose picture this line uses; null = its own. */
        public LineRow getSharedFromLine() { return sharedFromLine; }
        /** Line picture: other lines that use this line's picture. */
        public List<LineRow> getSharedWithLines() { return sharedWithLines; }
        /** Line picture: the sections named under the picture (lit lines only, those with boxes are shown). */
        public List<SectionRow> getLegendSections() { return legendSections; }
        /** Line picture: line_id -> name, for every line whose stations can be on the picture. */
        public Map<Long, String> getLineNames() { return lineNames; }
        /** Line picture: autoloader symbols (pallets in / out), for information only. */
        public List<com.ajinusa.aspire.model.LayoutMarker> getMarkers() { return markers; }
    }

    /**
     * The picture of one line with its boxes (image null = none yet), for the line page.
     * A line that uses another line's picture (owner, 2026-12-02) gets that picture with
     * its own stations lit and the other lines' greyed out; on the picture's own line
     * nothing is greyed (the editor marks the stations of every line using it).
     */
    public Layout lineLayout(long lineId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            LineRow line = required(structureDao.findLine(conn, lineId));
            Map<Long, Long> from = dao.lineLayoutFrom(conn);
            Set<Long> lit = from.containsKey(lineId) ? java.util.Collections.singleton(lineId) : null;
            return lineLayout(conn, line, lit, from, structureDao.allLines(conn));
        }
    }

    /**
     * Pictures of a roster's family: the main line and each subline, in that order,
     * only those that have a picture (own or another line's). A picture used by several
     * lines of the family is shown once, under the first of them, with all of their
     * stations lit; stations of lines outside the family are greyed out.
     */
    public List<Layout> familyLayouts(long mainLineId) throws SQLException {
        return familyLayouts(java.util.Collections.singletonList(mainLineId));
    }

    /**
     * As above for a roster of several main lines sharing one crew (Phase 7): each main line
     * followed by its sublines, in the order given; all of them lit.
     */
    public List<Layout> familyLayouts(List<Long> mainLineIds) throws SQLException {
        List<Layout> out = new ArrayList<Layout>();
        try (Connection conn = dataSource.getConnection()) {
            List<LineRow> all = structureDao.allLines(conn);
            Map<Long, Long> from = dao.lineLayoutFrom(conn);
            List<LineRow> family = new ArrayList<LineRow>();
            Set<Long> familyIds = new HashSet<Long>();
            for (Long mainLineId : mainLineIds) {
                int start = family.size();
                for (LineRow l : all) {
                    boolean inFamily = l.getLineId() == mainLineId
                            || (l.getParentLineId() != null && l.getParentLineId().equals(mainLineId));
                    if (inFamily && l.isActive()) {
                        family.add(l.getLineId() == mainLineId ? start : family.size(), l);
                        familyIds.add(l.getLineId());
                    }
                }
            }
            Set<Long> shown = new HashSet<Long>();
            for (LineRow l : family) {
                Long pictureLine = from.get(l.getLineId());
                LayoutImage image = dao.find(conn, pictureLine != null ? pictureLine : l.getLineId(), null);
                if (image != null && shown.add(image.getImageId())) {
                    out.add(lineLayout(conn, l, familyIds, from, all));
                }
            }
        }
        return out;
    }

    /** Lines (and sublines) that have their own layout picture. */
    public Set<Long> linesWithPicture() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return dao.linesWithPicture(conn);
        }
    }

    /** line_id -> name of the line whose picture it uses (structure list). */
    public Map<Long, String> linesSharingPicture() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            Map<Long, String> names = new HashMap<Long, String>();
            for (LineRow l : structureDao.allLines(conn)) {
                names.put(l.getLineId(), l.getName());
            }
            Map<Long, String> out = new HashMap<Long, String>();
            for (Map.Entry<Long, Long> e : dao.lineLayoutFrom(conn).entrySet()) {
                out.put(e.getKey(), names.get(e.getValue()));
            }
            return out;
        }
    }

    /**
     * Lines whose picture another line may use: active, with their own picture, not
     * themselves using another's. Sorted by name (the "Same picture as" list).
     */
    public List<LineRow> pictureSources() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            Set<Long> withPicture = dao.linesWithPicture(conn);
            Map<Long, Long> from = dao.lineLayoutFrom(conn);
            List<LineRow> out = new ArrayList<LineRow>();
            for (LineRow l : structureDao.allLines(conn)) {
                if (l.isActive() && withPicture.contains(l.getLineId()) && !from.containsKey(l.getLineId())) {
                    out.add(l);
                }
            }
            java.util.Collections.sort(out, new java.util.Comparator<LineRow>() {
                @Override
                public int compare(LineRow a, LineRow b) {
                    return a.getName().compareToIgnoreCase(b.getName());
                }
            });
            return out;
        }
    }

    /**
     * An area's picture with a box per line. The area's own lines are lit, the lines of
     * other areas sharing the picture are greyed out.
     */
    public Layout areaLayout(long areaId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            return areaLayout(conn, areaId, null, new Context(conn));
        }
    }

    /**
     * Area pictures for the daily roster list: every active area that has one (own or
     * shared). Areas with one of myLines come first. Each lights its own lines.
     */
    public List<Layout> areaLayouts(Collection<Long> myLines) throws SQLException {
        List<Layout> mine = new ArrayList<Layout>();
        List<Layout> others = new ArrayList<Layout>();
        try (Connection conn = dataSource.getConnection()) {
            Context cx = new Context(conn);
            // A TL/SV (owner, 2026-12-04): only MY lines lit, every other line greyed. A
            // subline I lead lights its main line too. ADMIN/QUALITY (no lines): each
            // area's own lines, as before.
            Set<Long> lit = null;
            if (myLines != null && !myLines.isEmpty()) {
                lit = new HashSet<Long>(myLines);
                for (Long id : myLines) {
                    LineRow l = cx.lineById.get(id);
                    if (l != null && l.getParentLineId() != null) {
                        lit.add(l.getParentLineId());
                    }
                }
            }
            for (AreaRow a : cx.areas.values()) {
                if (!a.isActive()) {
                    continue;
                }
                Layout lay = areaLayout(conn, a.getAreaId(), lit, cx);
                if (lay.getImage() == null) {
                    continue;
                }
                (hasLineIn(cx, a.getAreaId(), myLines) ? mine : others).add(lay);
            }
        }
        mine.addAll(others);
        return mine;
    }

    /** Home page: the pictures of the areas my lines are in, with MY lines lit. */
    public List<Layout> myAreaLayouts(Collection<Long> myLines) throws SQLException {
        List<Layout> out = new ArrayList<Layout>();
        if (myLines == null || myLines.isEmpty()) {
            return out;
        }
        try (Connection conn = dataSource.getConnection()) {
            Context cx = new Context(conn);
            for (AreaRow a : cx.areas.values()) {
                if (a.isActive() && hasLineIn(cx, a.getAreaId(), myLines)) {
                    Layout lay = areaLayout(conn, a.getAreaId(), new HashSet<Long>(myLines), cx);
                    if (lay.getImage() != null) {
                        out.add(lay);
                    }
                }
            }
        }
        return out;
    }

    /** What each area's picture is, for the Areas screen. */
    public static final class AreaPictures {
        private final Set<Long> own;
        private final Map<Long, String> sharedFrom = new HashMap<Long, String>();

        AreaPictures(Set<Long> own) {
            this.own = own;
        }

        /** Areas with their own picture uploaded. */
        public Set<Long> getOwn() { return own; }
        /** area_id -> name of the area whose picture it uses. */
        public Map<Long, String> getSharedFrom() { return sharedFrom; }
    }

    public AreaPictures areaPictures() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            AreaPictures out = new AreaPictures(dao.areasWithPicture(conn));
            Map<Long, String> names = new HashMap<Long, String>();
            for (AreaRow a : areaDao.all(conn)) {
                names.put(a.getAreaId(), a.getName());
            }
            for (Map.Entry<Long, Long> e : dao.layoutFrom(conn).entrySet()) {
                out.sharedFrom.put(e.getKey(), names.get(e.getValue()));
            }
            return out;
        }
    }

    /** The picture's details and bytes, or null if it does not exist. */
    public Object[] picture(long imageId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            LayoutImage image = dao.findById(conn, imageId);
            return image == null ? null : new Object[] {image, dao.bytes(conn, imageId)};
        }
    }

    /** What the area screens need, read once. */
    private final class Context {
        final Map<Long, AreaRow> areas = new LinkedHashMap<Long, AreaRow>();
        final Map<Long, Long> layoutFrom;
        final List<LineRow> lines;
        final Map<Long, LineRow> lineById = new HashMap<Long, LineRow>();
        final LineLeaders leaders;

        Context(Connection conn) throws SQLException {
            for (AreaRow a : areaDao.all(conn)) {
                areas.put(a.getAreaId(), a);
            }
            layoutFrom = dao.layoutFrom(conn);
            lines = StructureService.tree(structureDao.allLines(conn), null, null, "name", true);
            for (LineRow l : lines) {
                lineById.put(l.getLineId(), l);
            }
            leaders = new LeaderDao().load(conn);
        }

        /** The area whose picture this area shows (itself unless it shares). */
        long pictureArea(long areaId) {
            Long from = layoutFrom.get(areaId);
            return from != null ? from : areaId;
        }

        /** The main line whose roster a line is on. */
        long rosterLine(LineRow l) {
            LineRow top = l;
            while (top.getParentLineId() != null && lineById.containsKey(top.getParentLineId())) {
                top = lineById.get(top.getParentLineId());
            }
            return top.getLineId();
        }
    }

    private static boolean hasLineIn(Context cx, long areaId, Collection<Long> lineIds) {
        if (lineIds == null) {
            return false;
        }
        for (Long id : lineIds) {
            Long a = cx.leaders.area(id);
            if (a != null && a == areaId) {
                return true;
            }
        }
        return false;
    }

    /** @param lit lines shown lit (null = the area's own lines) */
    private Layout areaLayout(Connection conn, long areaId, Set<Long> lit, Context cx) throws SQLException {
        AreaRow area = cx.areas.get(areaId);
        if (area == null) {
            throw new UserException("error.notFound.text");
        }
        long pictureArea = cx.pictureArea(areaId);
        // Every area using the same picture: their lines can be marked on it.
        Set<Long> sharing = new HashSet<Long>();
        sharing.add(pictureArea);
        for (Map.Entry<Long, Long> e : cx.layoutFrom.entrySet()) {
            if (e.getValue() == pictureArea) {
                sharing.add(e.getKey());
            }
        }
        LayoutImage image = dao.find(conn, null, pictureArea);
        List<LayoutSpot> shown = new ArrayList<LayoutSpot>();
        if (image != null) {
            for (LayoutSpot s : dao.spots(conn, image.getImageId())) {
                LineRow l = cx.lineById.get(s.getLineId());
                if (l == null || !l.isActive()) {
                    continue; // boxes of inactive lines are kept but not shown
                }
                s.setLine(l);
                s.setRosterLineId(cx.rosterLine(l));
                Long lineArea = cx.leaders.area(l.getLineId());
                s.setDim(lit != null ? !lit.contains(l.getLineId()) : lineArea == null || lineArea != areaId);
                shown.add(s);
            }
        }
        Layout lay = new Layout(null, area, image, shown);
        if (pictureArea != areaId) {
            lay.sharedFrom = cx.areas.get(pictureArea);
        } else {
            for (Long other : sharing) {
                if (other != areaId) {
                    lay.sharedWith.add(cx.areas.get(other));
                }
            }
        }
        for (LineRow l : cx.lines) {
            Long a = cx.leaders.area(l.getLineId());
            if (l.isActive() && a != null && sharing.contains(a)) {
                lay.lines.add(l);
            }
        }
        return lay;
    }

    /**
     * A line's picture: its own, or the one of the line it uses (from). Every line using
     * that picture can have its stations on it: the line asked for first, then the
     * picture's own line, then the others.
     *
     * @param lit lines whose stations are lit; null = all (nothing greyed out)
     */
    private Layout lineLayout(Connection conn, LineRow line, Set<Long> lit, Map<Long, Long> from, List<LineRow> all)
            throws SQLException {
        Long source = from.get(line.getLineId());
        long pictureLineId = source != null ? source : line.getLineId();
        List<LineRow> using = new ArrayList<LineRow>();
        using.add(line);
        LineRow sourceLine = null;
        for (LineRow l : all) {
            if (l.getLineId() == line.getLineId()) {
                continue;
            }
            if (l.getLineId() == pictureLineId) {
                sourceLine = l;
                using.add(1, l);
            } else if (l.isActive() && from.containsKey(l.getLineId()) && from.get(l.getLineId()) == pictureLineId) {
                using.add(l);
            }
        }
        LayoutImage image = dao.find(conn, pictureLineId, null);
        List<LayoutSpot> spots = image == null ? new ArrayList<LayoutSpot>() : dao.spots(conn, image.getImageId());
        Map<Long, StationRow> stationById = new HashMap<Long, StationRow>();
        Map<Long, SectionRow> sectionOfStation = new HashMap<Long, SectionRow>();
        Map<Long, LineRow> lineOfStation = new HashMap<Long, LineRow>();
        List<SectionRow> sections = new ArrayList<SectionRow>();
        List<SectionRow> legend = new ArrayList<SectionRow>();
        Map<Long, List<StationRow>> stations = new LinkedHashMap<Long, List<StationRow>>();
        Map<Long, String> lineNames = new HashMap<Long, String>();
        for (LineRow l : using) {
            lineNames.put(l.getLineId(), l.getName());
            for (SectionRow sec : structureDao.sectionsOfLine(conn, l.getLineId())) {
                if (!sec.isActive()) {
                    continue;
                }
                List<StationRow> active = new ArrayList<StationRow>();
                for (StationRow st : structureDao.stationsOfSection(conn, sec.getSectionId())) {
                    if (st.isActive()) {
                        active.add(st);
                        stationById.put(st.getStationId(), st);
                        sectionOfStation.put(st.getStationId(), sec);
                        lineOfStation.put(st.getStationId(), l);
                    }
                }
                sections.add(sec);
                if (lit == null || lit.contains(l.getLineId())) {
                    legend.add(sec);
                }
                stations.put(sec.getSectionId(), active);
            }
        }
        // Boxes of stations no longer active (or moved away) are kept but not shown.
        List<LayoutSpot> shown = new ArrayList<LayoutSpot>();
        for (LayoutSpot s : spots) {
            StationRow st = stationById.get(s.getStationId());
            if (st != null) {
                LineRow l = lineOfStation.get(st.getStationId());
                s.setStation(st);
                s.setSection(sectionOfStation.get(st.getStationId()));
                s.setLine(l);
                s.setDim(lit != null && !lit.contains(l.getLineId()));
                shown.add(s);
            }
        }
        Layout lay = new Layout(line, null, image, shown);
        lay.sections.addAll(sections);
        lay.legendSections.addAll(legend);
        lay.stations.putAll(stations);
        lay.lineNames.putAll(lineNames);
        if (image != null) {
            lay.markers.addAll(dao.markers(conn, image.getImageId()));
        }
        if (source != null) {
            lay.sharedFromLine = sourceLine;
        } else {
            lay.sharedWithLines.addAll(using.subList(1, using.size()));
        }
        return lay;
    }

    // ------------------------------------------------------------ changes (ADMIN)

    /**
     * Uploads (or replaces) the picture of a line (lineId) or of an area (areaId, lineId
     * null). Boxes already drawn stay where they were (in percent), so a new picture of
     * the same layout keeps them.
     */
    public void upload(final long actorId, final Long lineId, final Long areaId, final byte[] data)
            throws SQLException {
        if (data == null || data.length == 0) {
            throw new UserException("layout.noFile");
        }
        if (data.length > MAX_BYTES) {
            throw new UserException("layout.tooBig", MAX_BYTES / (1024 * 1024));
        }
        final String type = typeOf(data);
        if (type == null) {
            throw new UserException("layout.notPicture");
        }
        final int[] size = sizeOf(data);
        if (size == null) {
            throw new UserException("layout.notPicture");
        }
        if (size[0] > MAX_SIDE || size[1] > MAX_SIDE) {
            throw new UserException("layout.tooLarge", MAX_SIDE);
        }
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                String what = owner(conn, lineId, areaId);
                if (lineId == null && dao.layoutFrom(conn).containsKey(areaId)) {
                    throw new UserException("layout.areaShares");
                }
                if (lineId != null && dao.lineLayoutFrom(conn).containsKey(lineId)) {
                    throw new UserException("layout.lineShares");
                }
                boolean replaced = dao.find(conn, lineId, areaId) != null;
                long id = dao.save(conn, lineId, areaId, type, data, size[0], size[1], actorId,
                        Timestamp.from(AppClock.INSTANCE.instant()));
                auditDao.log(conn, actorId, null, "LAYOUT_IMAGE", "LAYOUT_IMAGE", id,
                        what + ": picture " + (replaced ? "replaced" : "added") + " (" + type + ", "
                                + size[0] + "x" + size[1] + ", " + data.length + " bytes)");
                return null;
            }
        });
    }

    /** Removes the picture of a line (or an area) and its boxes. False if there was none. */
    public boolean removePicture(final long actorId, final Long lineId, final Long areaId) throws SQLException {
        return Tx.run(dataSource, new Tx.Work<Boolean>() {
            @Override
            public Boolean run(Connection conn) throws SQLException {
                String what = owner(conn, lineId, areaId);
                LayoutImage image = dao.find(conn, lineId, areaId);
                if (image == null) {
                    return false;
                }
                dao.delete(conn, image.getImageId());
                auditDao.log(conn, actorId, null, "LAYOUT_IMAGE", "LAYOUT_IMAGE", image.getImageId(),
                        what + ": picture removed");
                return true;
            }
        });
    }

    /**
     * An area uses another area's picture (same building; fromAreaId), or its own again
     * (null). Refused when the area has its own picture (remove it first), when other areas
     * use this area's picture, or when the other area itself uses someone else's.
     * Returns false if nothing changed.
     */
    public boolean setLayoutFrom(final long actorId, final long areaId, final Long fromAreaId) throws SQLException {
        return Tx.run(dataSource, new Tx.Work<Boolean>() {
            @Override
            public Boolean run(Connection conn) throws SQLException {
                AreaRow area = required(areaDao.find(conn, areaId));
                Map<Long, Long> from = dao.layoutFrom(conn);
                Long current = from.get(areaId);
                if (current == null ? fromAreaId == null : current.equals(fromAreaId)) {
                    return false;
                }
                String detail;
                if (fromAreaId == null) {
                    detail = "Area " + area.getName() + ": uses its own picture";
                } else {
                    AreaRow source = required(areaDao.find(conn, fromAreaId));
                    if (fromAreaId == areaId || !source.isActive() || from.containsKey(fromAreaId)) {
                        throw new UserException("layout.cannotShare");
                    }
                    if (dao.find(conn, null, areaId) != null) {
                        throw new UserException("layout.areaHasOwn");
                    }
                    if (from.containsValue(areaId)) {
                        throw new UserException("layout.areaIsSource");
                    }
                    detail = "Area " + area.getName() + ": uses the picture of area " + source.getName();
                }
                dao.setLayoutFrom(conn, areaId, fromAreaId);
                auditDao.log(conn, actorId, null, "LAYOUT_IMAGE", "AREA", areaId, detail);
                return true;
            }
        });
    }

    /**
     * A line uses another line's picture (owner, 2026-12-02: lines sharing one floor space;
     * fromLineId), or its own again (null). Its stations are then marked on that picture,
     * from the other line's page. Refused when the line has its own picture (remove it
     * first), when other lines use this line's picture, or when the other line is
     * inactive, has no picture, or itself uses someone else's. False if nothing changed.
     */
    public boolean setLineLayoutFrom(final long actorId, final long lineId, final Long fromLineId) throws SQLException {
        return Tx.run(dataSource, new Tx.Work<Boolean>() {
            @Override
            public Boolean run(Connection conn) throws SQLException {
                LineRow line = required(structureDao.findLine(conn, lineId));
                Map<Long, Long> from = dao.lineLayoutFrom(conn);
                Long current = from.get(lineId);
                if (current == null ? fromLineId == null : current.equals(fromLineId)) {
                    return false;
                }
                String detail;
                if (fromLineId == null) {
                    detail = "Line " + line.getLineCode() + ": uses its own picture";
                } else {
                    LineRow source = required(structureDao.findLine(conn, fromLineId));
                    if (fromLineId == lineId || !source.isActive() || from.containsKey(fromLineId)
                            || dao.find(conn, fromLineId, null) == null) {
                        throw new UserException("layout.cannotShareLine");
                    }
                    if (dao.find(conn, lineId, null) != null) {
                        throw new UserException("layout.lineHasOwn");
                    }
                    if (from.containsValue(lineId)) {
                        throw new UserException("layout.lineIsSource");
                    }
                    detail = "Line " + line.getLineCode() + ": uses the picture of line " + source.getLineCode();
                }
                dao.setLineLayoutFrom(conn, lineId, fromLineId);
                auditDao.log(conn, actorId, null, "LAYOUT_IMAGE", "LINE", lineId, detail);
                return true;
            }
        });
    }

    /**
     * Draws (or moves) the box of a station on its line's picture, or of a line on an
     * area's picture. Exactly one of stationId / targetLineId is given:
     * <ul>
     * <li>pictureLineId = a line, stationId = one of that line's stations;</li>
     * <li>pictureAreaId = an area with its own picture, targetLineId = a line of that area
     *     (or of an area that shares the picture).</li>
     * </ul>
     * Position and size are percentages of the picture; they are kept inside it.
     */
    public void saveSpot(final long actorId, final Long pictureLineId, final Long pictureAreaId, final Long stationId,
                         final Long targetLineId, double x, double y, double w, double h) throws SQLException {
        saveSpot(actorId, pictureLineId, pictureAreaId, stationId, targetLineId, x, y, w, h, null);
    }

    /**
     * Same, as a polygon (owner, 2026-12-01: L-shaped lines) when pointsText is given:
     * corners "x,y x,y ..." in percent of the picture (3 to MAX_POINTS). The outer box is
     * then worked out from the corners (x, y, w, h are ignored).
     */
    public void saveSpot(final long actorId, final Long pictureLineId, final Long pictureAreaId, final Long stationId,
                         final Long targetLineId, double x, double y, double w, double h, String pointsText)
            throws SQLException {
        final String points = pointsText == null || pointsText.trim().isEmpty() ? null : polygon(pointsText);
        final double[] box = points == null ? box(x, y, w, h) : outerBox(points);
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                Long pictureLine = pictureLineOf(conn, pictureLineId);
                LayoutImage image = dao.find(conn, pictureLine, pictureAreaId);
                if (image == null) {
                    throw new UserException("layout.noPicture");
                }
                String what = target(conn, pictureLine, pictureAreaId, stationId, targetLineId);
                onlyOwnStations(conn, pictureLineId, pictureLine, stationId);
                dao.saveSpot(conn, image.getImageId(), stationId, targetLineId, box[0], box[1], box[2], box[3], points);
                auditDao.log(conn, actorId, null, "LAYOUT_SPOT", "LAYOUT_IMAGE", image.getImageId(),
                        what + " marked at " + fmt(box[0]) + "," + fmt(box[1]) + " size " + fmt(box[2]) + "x"
                                + fmt(box[3]) + " %" + (points == null ? "" : " (shape, "
                                + points.split(" ").length + " corners)"));
                return null;
            }
        });
    }

    /**
     * Puts an autoloader symbol on a line's picture (owner, 2026-12-02; for information
     * only): pallets go in and out at the same place, so one rectangle with an IN arrow and
     * an OUT arrow inside; direction R/L/U/D = the way the IN arrow points (OUT the opposite
     * way); x, y, w, h = the rectangle in percent (kept inside the picture, like a station
     * box). A line using another line's picture puts it on that picture. A line can have
     * several.
     */
    public void addMarker(final long actorId, final long lineId, final String direction,
                          double x, double y, double w, double h) throws SQLException {
        final String kind = com.ajinusa.aspire.model.LayoutMarker.AUTOLOADER;
        if (direction == null || !"RLUD".contains(direction) || direction.length() != 1) {
            throw new UserException("layout.badMarker");
        }
        final double[] b = box(x, y, w, h); // refuses nonsense or a box too small
        final double px = b[0];
        final double py = b[1];
        Tx.run(dataSource, new Tx.Work<Void>() {
            @Override
            public Void run(Connection conn) throws SQLException {
                String what = owner(conn, lineId, null);
                LayoutImage image = dao.find(conn, pictureLineOf(conn, lineId), null);
                if (image == null) {
                    throw new UserException("layout.noPicture");
                }
                long id = dao.insertMarker(conn, image.getImageId(), kind, direction, px, py, b[2], b[3]);
                auditDao.log(conn, actorId, null, "LAYOUT_MARKER", "LAYOUT_IMAGE", image.getImageId(),
                        what + ": autoloader (IN arrow " + direction + ") added at " + fmt(px) + "," + fmt(py)
                                + " size " + fmt(b[2]) + "x" + fmt(b[3]) + " % (symbol " + id + ")");
                return null;
            }
        });
    }

    /** Removes an autoloader symbol from the line's picture. False if it was not there. */
    public boolean removeMarker(final long actorId, final long lineId, final long markerId) throws SQLException {
        return Tx.run(dataSource, new Tx.Work<Boolean>() {
            @Override
            public Boolean run(Connection conn) throws SQLException {
                String what = owner(conn, lineId, null);
                LayoutImage image = dao.find(conn, pictureLineOf(conn, lineId), null);
                if (image == null || dao.deleteMarker(conn, image.getImageId(), markerId) == 0) {
                    return false;
                }
                auditDao.log(conn, actorId, null, "LAYOUT_MARKER", "LAYOUT_IMAGE", image.getImageId(),
                        what + ": autoloader symbol " + markerId + " removed");
                return true;
            }
        });
    }

    /** Removes the box of a station (or of a line on an area picture). False if it had none. */
    public boolean removeSpot(final long actorId, final Long pictureLineId, final Long pictureAreaId,
                              final Long stationId, final Long targetLineId) throws SQLException {
        return Tx.run(dataSource, new Tx.Work<Boolean>() {
            @Override
            public Boolean run(Connection conn) throws SQLException {
                Long pictureLine = pictureLineOf(conn, pictureLineId);
                LayoutImage image = dao.find(conn, pictureLine, pictureAreaId);
                if (image == null) {
                    return false;
                }
                String what = target(conn, pictureLine, pictureAreaId, stationId, targetLineId);
                onlyOwnStations(conn, pictureLineId, pictureLine, stationId);
                if (dao.deleteSpot(conn, image.getImageId(), stationId, targetLineId) == 0) {
                    return false;
                }
                auditDao.log(conn, actorId, null, "LAYOUT_SPOT", "LAYOUT_IMAGE", image.getImageId(),
                        what + " box removed");
                return true;
            }
        });
    }

    /**
     * The line whose picture boxes go on: a line using another line's picture (owner,
     * 2026-12-02) draws its stations on that picture from its own page. Null stays null
     * (area pictures).
     */
    private Long pictureLineOf(Connection conn, Long lineId) throws SQLException {
        if (lineId == null) {
            return null;
        }
        Long from = dao.lineLayoutFrom(conn).get(lineId);
        return from != null ? from : lineId;
    }

    /** From a line using another's picture, only that line's own stations can be marked. */
    private void onlyOwnStations(Connection conn, Long askedLine, Long pictureLine, Long stationId) throws SQLException {
        if (askedLine == null || askedLine.equals(pictureLine)) {
            return;
        }
        SectionRow sec = required(structureDao.findSection(conn,
                required(structureDao.findStation(conn, stationId)).getSectionId()));
        if (sec.getLineId() != askedLine) {
            throw new UserException("layout.notThisLine");
        }
    }

    /** "Line X" / "Area Y" for the audit; refuses a missing line or area. */
    private String owner(Connection conn, Long lineId, Long areaId) throws SQLException {
        if (lineId != null) {
            return "Line " + required(structureDao.findLine(conn, lineId)).getLineCode();
        }
        if (areaId == null) {
            throw new UserException("error.notFound.text");
        }
        return "Area " + required(areaDao.find(conn, areaId)).getName();
    }

    /** Checks what the box is over and returns its name for the audit; refuses a mismatch. */
    private String target(Connection conn, Long pictureLineId, Long pictureAreaId, Long stationId, Long targetLineId)
            throws SQLException {
        if (pictureLineId == null) {
            if (stationId != null || targetLineId == null || pictureAreaId == null) {
                throw new UserException("error.notFound.text");
            }
            LineRow line = required(structureDao.findLine(conn, targetLineId));
            Context cx = new Context(conn);
            Long lineArea = cx.leaders.area(targetLineId);
            if (lineArea == null || cx.pictureArea(lineArea) != pictureAreaId) {
                throw new UserException("layout.notThisArea");
            }
            return owner(conn, null, pictureAreaId) + ": line " + line.getLineCode();
        }
        if (stationId == null || targetLineId != null) {
            throw new UserException("error.notFound.text");
        }
        StationRow st = required(structureDao.findStation(conn, stationId));
        SectionRow sec = required(structureDao.findSection(conn, st.getSectionId()));
        Long usesPictureOf = dao.lineLayoutFrom(conn).get(sec.getLineId());
        if (sec.getLineId() != pictureLineId && (usesPictureOf == null || usesPictureOf != pictureLineId.longValue())) {
            throw new UserException("layout.notThisLine"); // not this line's, nor a line using its picture
        }
        return owner(conn, pictureLineId, null) + ": station " + st.getStationCode();
    }

    // ------------------------------------------------------------ checks (package-visible for tests)

    /** "image/png" or "image/jpeg" from the file's first bytes; null for anything else. */
    static String typeOf(byte[] d) {
        if (d.length >= 8 && (d[0] & 0xFF) == 0x89 && d[1] == 'P' && d[2] == 'N' && d[3] == 'G') {
            return "image/png";
        }
        if (d.length >= 3 && (d[0] & 0xFF) == 0xFF && (d[1] & 0xFF) == 0xD8 && (d[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        return null;
    }

    /** {width, height} read from the picture's header (Java's own image reader); null if unreadable. */
    static int[] sizeOf(byte[] data) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            if (in == null) {
                return null;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                int w = reader.getWidth(0);
                int h = reader.getHeight(0);
                return w > 0 && h > 0 ? new int[] {w, h} : null;
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** The box kept inside the picture, rounded to 3 decimals; refuses nonsense. */
    static double[] box(double x, double y, double w, double h) {
        if (Double.isNaN(x) || Double.isNaN(y) || Double.isNaN(w) || Double.isNaN(h)
                || Double.isInfinite(x) || Double.isInfinite(y) || Double.isInfinite(w) || Double.isInfinite(h)) {
            throw new UserException("layout.badBox");
        }
        x = clamp(x, 0, 100);
        y = clamp(y, 0, 100);
        w = Math.min(w, 100 - x);
        h = Math.min(h, 100 - y);
        if (w < MIN_BOX || h < MIN_BOX) {
            throw new UserException("layout.badBox");
        }
        return new double[] {round(x), round(y), round(w), round(h)};
    }

    /** Most corners a shape may have. */
    public static final int MAX_POINTS = 40;

    /**
     * Polygon corners from the form ("x,y x,y ..." in percent), each kept inside the
     * picture and rounded to 3 decimals; at least 3 corners and an outer box of at least
     * MIN_BOX each way. Returns the cleaned text.
     */
    static String polygon(String text) {
        String[] parts = text.trim().split("\\s+");
        if (parts.length < 3 || parts.length > MAX_POINTS) {
            throw new UserException("layout.badShape", MAX_POINTS);
        }
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            String[] xy = p.split(",");
            double px;
            double py;
            try {
                px = Double.parseDouble(xy[0]);
                py = Double.parseDouble(xy[1]);
            } catch (RuntimeException e) {
                throw new UserException("layout.badShape", MAX_POINTS);
            }
            if (xy.length != 2 || Double.isNaN(px) || Double.isNaN(py) || Double.isInfinite(px) || Double.isInfinite(py)) {
                throw new UserException("layout.badShape", MAX_POINTS);
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(String.format(java.util.Locale.ROOT, "%.3f,%.3f",
                    round(clamp(px, 0, 100)), round(clamp(py, 0, 100))));
        }
        outerBox(sb.toString()); // too small is refused
        return sb.toString();
    }

    /** {x, y, w, h} around the corners; refuses a shape smaller than MIN_BOX either way. */
    static double[] outerBox(String points) {
        double minX = 100;
        double minY = 100;
        double maxX = 0;
        double maxY = 0;
        for (String p : points.split(" ")) {
            String[] xy = p.split(",");
            double px = Double.parseDouble(xy[0]);
            double py = Double.parseDouble(xy[1]);
            minX = Math.min(minX, px);
            minY = Math.min(minY, py);
            maxX = Math.max(maxX, px);
            maxY = Math.max(maxY, py);
        }
        if (maxX - minX < MIN_BOX || maxY - minY < MIN_BOX) {
            throw new UserException("layout.badBox");
        }
        return new double[] {minX, minY, round(maxX - minX), round(maxY - minY)};
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** Rounded DOWN to 3 decimals, so x + w never ends up past 100. */
    private static double round(double v) {
        return Math.floor(v * 1000) / 1000;
    }

    private static String fmt(double v) {
        return String.format(java.util.Locale.ROOT, "%.1f", v);
    }

    private static <T> T required(T row) {
        if (row == null) {
            throw new UserException("error.notFound.text");
        }
        return row;
    }
}
